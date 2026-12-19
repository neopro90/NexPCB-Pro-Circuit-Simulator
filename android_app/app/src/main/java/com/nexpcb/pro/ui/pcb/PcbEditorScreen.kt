package com.nexpcb.pro.ui.pcb

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.domain.usecase.PcbAutoRouterUseCase
import com.nexpcb.pro.domain.usecase.PcbGeometry
import com.nexpcb.pro.ui.theme.PrimaryCyan
import com.nexpcb.pro.ui.util.ResistorColorCode
import com.nexpcb.pro.viewmodel.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Phase 3 & 4: Dedicated 2D Touch PCB Layout Editor operating strictly on canonical PcbDocument (Long nm).
 * Float is used exclusively for screen viewport projection.
 */
@Composable
fun PcbEditorScreen(
    viewModel: ProjectWorkspaceViewModel,
    onOpen3dViewer: () -> Unit,
    onSchematicChanged: ((com.nexpcb.pro.model.CircuitState) -> Unit)? = null,
    onOpenIpcWizard: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val uiState by viewModel.uiState.collectAsState()
    val pcb = uiState.document.pcb
    val textMeasurer = rememberTextMeasurer()
    val textCache = remember { HashMap<String, TextLayoutResult>(192) }
    fun cachedText(text: String, style: TextStyle): TextLayoutResult {
        val key = "$text|${style.fontSize.value}|${style.color.value}"
        if (textCache.size > 320) textCache.clear()
        return textCache.getOrPut(key) { textMeasurer.measure(text = text, style = style) }
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    // Viewport scale: pixels per millimetre (default 10 px/mm)
    var pxPerMm by remember { mutableStateOf(9.5f) }
    var panOffsetPx by remember { mutableStateOf(Offset(140f, 80f)) }
    var hasAutoCentered by remember(uiState.document.projectId) { mutableStateOf(false) }

    // Interactive routing state (start anchor in nm + active netName)
    var routeAnchorNm by remember { mutableStateOf<PointNm?>(null) }
    var routeNetName by remember { mutableStateOf("") }
    var routeHoverNm by remember { mutableStateOf<PointNm?>(null) }

    // Box selection drag rectangle in screen px
    var boxSelectStartPx by remember { mutableStateOf<Offset?>(null) }
    var boxSelectEndPx by remember { mutableStateOf<Offset?>(null) }
    // Live footprint drag flag (enables X/Y alignment snap guides & live courtyard collision visual feedback)
    var isDraggingFootprintLive by remember { mutableStateOf(false) }

    // Panels
    var showDrcDrawer by remember { mutableStateOf(false) }
    var showOutlineDialog by remember { mutableStateOf(false) }

    // Auto-fit board into viewport on first open or when board outline dimensions change (e.g., THT <-> SMD or Compact Repack)
    val curOutlineBounds = pcb.boardOutline.boundsNm()
    var lastFitOutlineKey by remember(uiState.document.projectId) { mutableStateOf("") }
    LaunchedEffect(viewportSize, pcb.initialized, curOutlineBounds.widthNm, curOutlineBounds.heightNm) {
        val nextKey = "${curOutlineBounds.widthNm}_${curOutlineBounds.heightNm}"
        if ((!hasAutoCentered || nextKey != lastFitOutlineKey) && viewportSize.width > 0 && viewportSize.height > 0 && pcb.initialized) {
            val wMm = max(18.0, UnitsNm.toMm(curOutlineBounds.widthNm)).toFloat()
            val hMm = max(14.0, UnitsNm.toMm(curOutlineBounds.heightNm)).toFloat()
            val fit = min(
                (viewportSize.width - 140f) / wMm,
                (viewportSize.height - 120f) / hMm
            ).coerceIn(3.5f, 28f)
            pxPerMm = fit
            val cxPx = (UnitsNm.toMm(curOutlineBounds.centerXNm).toFloat()) * fit
            val cyPx = (UnitsNm.toMm(curOutlineBounds.centerYNm).toFloat()) * fit
            panOffsetPx = Offset(viewportSize.width / 2f - cxPx, viewportSize.height / 2f - cyPx)
            hasAutoCentered = true
            lastFitOutlineKey = nextKey
        }
    }

    // Zoom-to-Error camera focus
    LaunchedEffect(uiState.focusTargetNm) {
        val target = uiState.focusTargetNm ?: return@LaunchedEffect
        if (viewportSize.width > 0 && viewportSize.height > 0) {
            pxPerMm = max(pxPerMm, 16f)
            val txPx = UnitsNm.toMm(target.first).toFloat() * pxPerMm
            val tyPx = UnitsNm.toMm(target.second).toFloat() * pxPerMm
            panOffsetPx = Offset(viewportSize.width / 2f - txPx, viewportSize.height / 2f - tyPx)
        }
    }

    fun nmToScreen(xNm: Long, yNm: Long): Offset = Offset(
        x = panOffsetPx.x + (xNm.toDouble() / 1_000_000.0).toFloat() * pxPerMm,
        y = panOffsetPx.y + (yNm.toDouble() / 1_000_000.0).toFloat() * pxPerMm
    )

    fun screenToNm(px: Offset): PointNm {
        val xMm = (px.x - panOffsetPx.x) / pxPerMm
        val yMm = (px.y - panOffsetPx.y) / pxPerMm
        return PointNm(
            xNm = (xMm.toDouble() * 1_000_000.0).roundToLong(),
            yNm = (yMm.toDouble() * 1_000_000.0).roundToLong()
        )
    }

    // Pre-resolve all pads for fast hit-testing & magnetic pad snapping
    val allResolvedPads = remember(pcb.footprints) {
        pcb.footprints.flatMap { fp ->
            val def = FootprintLibrary.findById(fp.footprintId) ?: return@flatMap emptyList()
            fp.resolvePads(def)
        }
    }

    // Always-fresh state holders for unified gesture recognizer (prevents stale closures & gesture cancellation)
    val latestUiState by rememberUpdatedState(uiState)
    val latestPcb by rememberUpdatedState(pcb)
    val latestResolvedPads by rememberUpdatedState(allResolvedPads)

    fun snapAndHitAnchor(rawNm: PointNm, snapRadiusNm: Long): Pair<PointNm, String> {
        val pads = latestResolvedPads
        val curPcb = latestPcb
        val curUi = latestUiState
        // 1. Magnetic snap to nearest Pad
        val nearPad = pads.minByOrNull {
            PcbGeometry.distancePointToPointNm(rawNm.xNm, rawNm.yNm, it.worldXNm, it.worldYNm)
        }
        if (nearPad != null &&
            PcbGeometry.distancePointToPointNm(rawNm.xNm, rawNm.yNm, nearPad.worldXNm, nearPad.worldYNm) <= snapRadiusNm
        ) {
            return PointNm(nearPad.worldXNm, nearPad.worldYNm) to nearPad.netName
        }

        // 2. Magnetic snap to nearest Via
        val nearVia = curPcb.vias.minByOrNull {
            PcbGeometry.distancePointToPointNm(rawNm.xNm, rawNm.yNm, it.xNm, it.yNm)
        }
        if (nearVia != null &&
            PcbGeometry.distancePointToPointNm(rawNm.xNm, rawNm.yNm, nearVia.xNm, nearVia.yNm) <= snapRadiusNm
        ) {
            return PointNm(nearVia.xNm, nearVia.yNm) to nearVia.netName
        }

        // 3. Snap to configured PCB grid
        val step = curUi.gridStepNm
        return PointNm(
            UnitsNm.snapToGrid(rawNm.xNm, step),
            UnitsNm.snapToGrid(rawNm.yNm, step)
        ) to ""
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF070B12))
            .testTag("pcb_editor_root")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ==================== PCB 2D TOOLBAR ====================
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0F172A))
                    .border(0.8.dp, Color(0xFF1E293B))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolChip("✥ Chọn/Kéo", uiState.activeTool == PcbEditorTool.SELECT_MOVE, PrimaryCyan) {
                    routeAnchorNm = null
                    viewModel.setTool(PcbEditorTool.SELECT_MOVE)
                }
                ToolChip("╱ Đi Mạch", uiState.activeTool == PcbEditorTool.ROUTE_TRACK, Color(0xFF22C55E)) {
                    viewModel.setTool(PcbEditorTool.ROUTE_TRACK)
                }
                ToolChip("⬚ Quét Khối", uiState.activeTool == PcbEditorTool.BOX_SELECT, PrimaryCyan) {
                    routeAnchorNm = null
                    viewModel.setTool(PcbEditorTool.BOX_SELECT)
                }
                ToolChip("◉ Đặt Via", uiState.activeTool == PcbEditorTool.PLACE_VIA, Color(0xFFF59E0B)) {
                    viewModel.setTool(PcbEditorTool.PLACE_VIA)
                }
                ToolChip("⚡ Đi 2 Lớp", false, Color(0xFF14B8A6)) {
                    routeAnchorNm = null
                    viewModel.autoRouteCompactPcb(
                        context = context,
                        singleLayerOnly = false,
                        repackPlacement = true,
                        onSchematicChanged = onSchematicChanged
                    )
                }
                ToolChip("⚡ Đi 1 Lớp", false, Color(0xFF10B981)) {
                    routeAnchorNm = null
                    viewModel.autoRouteCompactPcb(
                        context = context,
                        singleLayerOnly = true,
                        repackPlacement = true,
                        onSchematicChanged = onSchematicChanged
                    )
                }
                ToolChip("📐 Xếp Gọn", false, Color(0xFF06B6D4)) {
                    routeAnchorNm = null
                    viewModel.alignBoardLayoutNeatly(context)
                }
                val smdRatio = pcb.footprints.count { FootprintLibrary.isSmdFootprint(it.footprintId) }
                val mostlySmd = pcb.footprints.isNotEmpty() && smdRatio * 2 >= pcb.footprints.size
                ToolChip(
                    label = if (mostlySmd) "🔀 Sang THT" else "🔀 Sang SMD",
                    active = mostlySmd,
                    accent = Color(0xFFF59E0B)
                ) {
                    routeAnchorNm = null
                    viewModel.switchBoardPackageTechnology(context)
                }
                ToolChip(
                    label = if (pcb.teardrops.isNotEmpty()) "💧 Teardrop (${pcb.teardrops.size})" else "💧 Teardrop",
                    active = pcb.teardrops.isNotEmpty(),
                    accent = Color(0xFF38BDF8)
                ) {
                    viewModel.toggleTeardrops(context)
                }
                if (onOpenIpcWizard != null) {
                    ToolChip("🧩 Tạo LK (IPC)", false, Color(0xFFEAB308)) {
                        onOpenIpcWizard()
                    }
                }
                val pourMode = PcbAutoRouterUseCase.currentGroundPourMode(pcb)
                val pourLabel = when (pourMode) {
                    PcbAutoRouterUseCase.GroundPourMode.OFF -> "🛡️ Phủ GND: Tắt"
                    PcbAutoRouterUseCase.GroundPourMode.BOTTOM_SOLID -> "🛡️ Phủ GND: B.Cu"
                    PcbAutoRouterUseCase.GroundPourMode.DUAL_SOLID -> "🛡️ Phủ GND: 2 Mặt"
                    PcbAutoRouterUseCase.GroundPourMode.DUAL_HATCHED -> "🛡️ Phủ GND: Lưới EMI"
                }
                ToolChip(pourLabel, pourMode != PcbAutoRouterUseCase.GroundPourMode.OFF, Color(0xFF0EA5E9)) {
                    viewModel.cycleGroundPourMode(context)
                }
                val stitchCount = pcb.vias.count { it.id.startsWith("VIA_STITCH_") }
                ToolChip(
                    label = if (stitchCount > 0) "⚡ Via GND ($stitchCount)" else "⚡ Khâu Via GND",
                    active = stitchCount > 0,
                    accent = Color(0xFFF59E0B)
                ) {
                    viewModel.toggleGroundViaStitching(context)
                }

                // Active Copper Layer Switcher (also inserts Via mid-route if routing!)
                val isTop = uiState.activeCopperLayer == LayerId.F_CU
                ToolChip(
                    label = if (isTop) "● F.Cu (Top)" else "● B.Cu (Bot)",
                    active = true,
                    accent = if (isTop) Color(0xFFEF4444) else Color(0xFF3B82F6)
                ) {
                    val nextLayer = if (isTop) LayerId.B_CU else LayerId.F_CU
                    val anchor = routeAnchorNm
                    if (uiState.activeTool == PcbEditorTool.ROUTE_TRACK && anchor != null && routeNetName.isNotBlank()) {
                        viewModel.placeVia(context, anchor.xNm, anchor.yNm, routeNetName)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    viewModel.setActiveLayer(nextLayer)
                }

                // 45° / 90° Posture
                ToolChip(
                    label = if (uiState.trackPosture == TrackPosture.DEG_45) "∠45°" else "∟90°",
                    active = false,
                    accent = Color.White
                ) { viewModel.toggleTrackPosture() }

                // Grid Unit & Step
                val gridLabel = if (uiState.gridUnit == PcbGridUnit.MM) {
                    "▦ ${"%.2f".format(java.util.Locale.US, UnitsNm.toMm(uiState.gridStepNm))}mm"
                } else {
                    "▦ ${UnitsNm.toMil(uiState.gridStepNm).toInt()}mil"
                }
                ToolChip(gridLabel, false, Color.White) { viewModel.toggleGridUnitAndStep() }

                // Layer Visibility Pills
                ToolChip("Silk", LayerId.F_SILKS in uiState.visibleLayers, Color(0xFFE2E8F0)) {
                    viewModel.toggleLayerVisibility(LayerId.F_SILKS)
                    viewModel.toggleLayerVisibility(LayerId.B_SILKS)
                }
                ToolChip("Viền Bo", false, Color(0xFFEAB308)) { showOutlineDialog = !showOutlineDialog }

                // Undo / Redo
                ToolChip("↩", uiState.canUndo, PrimaryCyan) { viewModel.undo(context, onSchematicChanged) }
                ToolChip("↪", uiState.canRedo, PrimaryCyan) { viewModel.redo(context, onSchematicChanged) }

                // Sync ECO, DRC, Fab ZIP, 3D View
                ToolChip("🔄 Sync ECO", false, Color(0xFF38BDF8)) {
                    viewModel.updatePcbFromSchematic(context)
                }
                val drcColor = if (uiState.drcReport.errorCount > 0) Color(0xFFEF4444) else Color(0xFF22C55E)
                ToolChip("🛡️ DRC (${uiState.drcReport.errorCount})", showDrcDrawer, drcColor) {
                    viewModel.runFullDrc(context)
                    showDrcDrawer = !showDrcDrawer
                }
                ToolChip("🏭 Gerber ZIP", false, Color(0xFF10B981)) {
                    viewModel.exportFabricationPackage(context, allowWarnings = false)
                }
                ToolChip("🧊 Xem 3D", false, Color(0xFFA855F7)) {
                    onOpen3dViewer()
                }
            }

            // ==================== PCB 2D INTERACTIVE CANVAS ====================
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { viewportSize = it }
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("pcb_editor_canvas")
                        .semantics { contentDescription = "pcb_editor_canvas" }
                        // Unified multi-touch & single-finger gesture handler (eliminates pinch vs drag conflict and stale closures)
                        .pointerInput(Unit) {
                            var lastTapTimeMs = 0L
                            var lastTapPos = Offset.Zero
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                val downPos = firstDown.position
                                val downTime = firstDown.uptimeMillis
                                val touchSlop = viewConfiguration.touchSlop

                                var isMultiTouch = false
                                var isDragging = false
                                var draggingFootprint = false
                                var lastDragPos = downPos

                                fun cancelInFlightSingleDrag() {
                                    if (draggingFootprint) {
                                        draggingFootprint = false
                                        isDraggingFootprintLive = false
                                        viewModel.endFootprintDrag(context)
                                    }
                                    boxSelectStartPx = null
                                    boxSelectEndPx = null
                                    routeHoverNm = null
                                }

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }

                                    if (pressed.isEmpty()) {
                                        // All pointers lifted
                                        if (!isMultiTouch) {
                                            val curUi = latestUiState
                                            val curPcb = latestPcb
                                            if (isDragging) {
                                                when {
                                                    curUi.activeTool == PcbEditorTool.BOX_SELECT -> {
                                                        val s = boxSelectStartPx
                                                        val e = boxSelectEndPx
                                                        if (s != null && e != null) {
                                                            val boxNm = BoxNm.fromPoints(screenToNm(s), screenToNm(e))
                                                            val fps = curPcb.footprints.filter { boxNm.contains(PointNm(it.xNm, it.yNm)) }.map { it.id }.toSet()
                                                            val trs = curPcb.tracks.filter {
                                                                boxNm.contains(PointNm(it.startXNm, it.startYNm)) &&
                                                                    boxNm.contains(PointNm(it.endXNm, it.endYNm))
                                                            }.map { it.id }.toSet()
                                                            val vs = curPcb.vias.filter { boxNm.contains(PointNm(it.xNm, it.yNm)) }.map { it.id }.toSet()
                                                            viewModel.setSelection(fps, trs, vs)
                                                        }
                                                        boxSelectStartPx = null
                                                        boxSelectEndPx = null
                                                    }
                                                    curUi.activeTool == PcbEditorTool.ROUTE_TRACK -> {
                                                        val s = routeAnchorNm
                                                        val e = routeHoverNm
                                                        if (s != null && e != null && s != e) {
                                                            val hitRadiusNm = ((24f / pxPerMm).toDouble() * 1_000_000.0).roundToLong()
                                                            val (snappedEnd, endNet) = snapAndHitAnchor(e, hitRadiusNm)
                                                            val effNet = routeNetName.ifBlank { endNet }
                                                            if (effNet.isNotBlank()) {
                                                                viewModel.commitRoutedTrack(context, s, snappedEnd, effNet)
                                                            }
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            routeAnchorNm = null
                                                            routeHoverNm = null
                                                        }
                                                    }
                                                    draggingFootprint -> {
                                                        draggingFootprint = false
                                                        isDraggingFootprintLive = false
                                                        viewModel.endFootprintDrag(context)
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                }
                                            } else {
                                                // Single tap or double tap
                                                val isDoubleTap = (downTime - lastTapTimeMs) in 1L..viewConfiguration.doubleTapTimeoutMillis &&
                                                    hypot(downPos.x - lastTapPos.x, downPos.y - lastTapPos.y) <= 48f
                                                lastTapTimeMs = downTime
                                                lastTapPos = downPos

                                                if (isDoubleTap && curUi.activeTool == PcbEditorTool.ROUTE_TRACK && routeAnchorNm != null) {
                                                    routeAnchorNm = null
                                                    routeHoverNm = null
                                                } else {
                                                    val rawNm = screenToNm(downPos)
                                                    val hitRadiusNm = ((24f / pxPerMm).toDouble() * 1_000_000.0).roundToLong()
                                                    when (curUi.activeTool) {
                                                        PcbEditorTool.ROUTE_TRACK -> {
                                                            val (snappedPt, hitNet) = snapAndHitAnchor(rawNm, hitRadiusNm)
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            val curAnchor = routeAnchorNm
                                                            if (curAnchor == null) {
                                                                if (hitNet.isBlank()) {
                                                                    viewModel.setStatusBanner("⚠ Hãy bắt đầu đi mạch từ pad/via đã có net")
                                                                } else {
                                                                    routeAnchorNm = snappedPt
                                                                    routeNetName = hitNet
                                                                    routeHoverNm = snappedPt
                                                                }
                                                            } else {
                                                                val effNet = routeNetName.ifBlank { hitNet }
                                                                if (effNet.isNotBlank()) {
                                                                    viewModel.commitRoutedTrack(
                                                                        context = context,
                                                                        startNm = curAnchor,
                                                                        endNm = snappedPt,
                                                                        netName = effNet
                                                                    )
                                                                }
                                                                if (hitNet.isNotBlank() && curAnchor != snappedPt) {
                                                                    routeAnchorNm = null
                                                                    routeHoverNm = null
                                                                } else {
                                                                    routeAnchorNm = snappedPt
                                                                    if (routeNetName.isBlank()) routeNetName = effNet
                                                                }
                                                            }
                                                        }

                                                        PcbEditorTool.PLACE_VIA -> {
                                                            val (snappedPt, hitNet) = snapAndHitAnchor(rawNm, hitRadiusNm)
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            val netForVia = hitNet.ifBlank {
                                                                curPcb.tracks.firstOrNull { tr ->
                                                                    PcbGeometry.distancePointToSegmentNm(
                                                                        snappedPt.xNm, snappedPt.yNm,
                                                                        tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm
                                                                    ) <= tr.widthNm + hitRadiusNm / 2L
                                                                }?.netName.orEmpty()
                                                            }
                                                            viewModel.placeVia(context, snappedPt.xNm, snappedPt.yNm, netForVia)
                                                        }

                                                        else -> {
                                                            val hitVia = curPcb.vias.minByOrNull {
                                                                PcbGeometry.distancePointToPointNm(rawNm.xNm, rawNm.yNm, it.xNm, it.yNm)
                                                            }?.takeIf {
                                                                PcbGeometry.distancePointToPointNm(rawNm.xNm, rawNm.yNm, it.xNm, it.yNm) <= max(it.diameterNm, hitRadiusNm)
                                                            }
                                                            if (hitVia != null) {
                                                                viewModel.setSelection(viaIds = setOf(hitVia.id))
                                                            } else {
                                                                val hitTrack = curPcb.tracks.minByOrNull { tr ->
                                                                    PcbGeometry.distancePointToSegmentNm(
                                                                        rawNm.xNm, rawNm.yNm,
                                                                        tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm
                                                                    )
                                                                }?.takeIf { tr ->
                                                                    PcbGeometry.distancePointToSegmentNm(
                                                                        rawNm.xNm, rawNm.yNm,
                                                                        tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm
                                                                    ) <= max(tr.widthNm, hitRadiusNm)
                                                                }
                                                                if (hitTrack != null) {
                                                                    viewModel.setSelection(trackIds = setOf(hitTrack.id))
                                                                } else {
                                                                    val hitFp = curPcb.footprints.firstOrNull { fp ->
                                                                        val def = FootprintLibrary.findById(fp.footprintId) ?: return@firstOrNull false
                                                                        fp.courtyardBoxNm(def).expand(hitRadiusNm / 2L).contains(rawNm)
                                                                    }
                                                                    if (hitFp != null) {
                                                                        viewModel.setSelection(footprintIds = setOf(hitFp.id))
                                                                    } else {
                                                                        viewModel.setSelection()
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        break
                                    }

                                    // Multi-touch Pinch-to-Zoom & 2-Finger Pan
                                    if (pressed.size >= 2) {
                                        if (!isMultiTouch) {
                                            isMultiTouch = true
                                            cancelInFlightSingleDrag()
                                        }
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val centroid = event.calculateCentroid(useCurrent = true)
                                        if (centroid != Offset.Unspecified && (zoom != 1f || pan != Offset.Zero)) {
                                            val oldScale = pxPerMm
                                            val newScale = (oldScale * zoom).coerceIn(2.0f, 55.0f)
                                            val ratio = newScale / oldScale
                                            panOffsetPx = Offset(
                                                centroid.x - (centroid.x - panOffsetPx.x) * ratio + pan.x,
                                                centroid.y - (centroid.y - panOffsetPx.y) * ratio + pan.y
                                            )
                                            pxPerMm = newScale
                                        }
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        continue
                                    }

                                    // If we already transitioned to multi-touch, wait until all fingers lift
                                    if (isMultiTouch) {
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        continue
                                    }

                                    // Single-finger tracking
                                    val change = pressed.first()
                                    val curPos = change.position
                                    val curUi = latestUiState
                                    val curPcb = latestPcb

                                    if (!isDragging) {
                                        val dx = curPos.x - downPos.x
                                        val dy = curPos.y - downPos.y
                                        val dist = hypot(dx, dy)
                                        if (dist > touchSlop) {
                                            isDragging = true
                                            lastDragPos = Offset(
                                                downPos.x + (dx / dist) * touchSlop,
                                                downPos.y + (dy / dist) * touchSlop
                                            )
                                            val rawStartNm = screenToNm(downPos)
                                            val hitRadiusNm = ((22f / pxPerMm).toDouble() * 1_000_000.0).roundToLong()
                                            when (curUi.activeTool) {
                                                PcbEditorTool.BOX_SELECT -> {
                                                    boxSelectStartPx = downPos
                                                    boxSelectEndPx = curPos
                                                }
                                                PcbEditorTool.ROUTE_TRACK -> {
                                                    val (snapped, hitNet) = snapAndHitAnchor(rawStartNm, hitRadiusNm)
                                                    if (routeAnchorNm == null && hitNet.isNotBlank()) {
                                                        routeAnchorNm = snapped
                                                        routeNetName = hitNet
                                                    }
                                                    routeHoverNm = snapAndHitAnchor(screenToNm(curPos), hitRadiusNm).first
                                                }
                                                else -> {
                                                    val hitFp = curPcb.footprints.firstOrNull { fp ->
                                                        val def = FootprintLibrary.findById(fp.footprintId) ?: return@firstOrNull false
                                                        fp.courtyardBoxNm(def).expand(hitRadiusNm / 3L).contains(rawStartNm)
                                                    }
                                                    if (hitFp != null) {
                                                        draggingFootprint = true
                                                        isDraggingFootprintLive = true
                                                        if (hitFp.id !in curUi.selectedFootprintIds) {
                                                            viewModel.setSelection(footprintIds = setOf(hitFp.id))
                                                        }
                                                        viewModel.beginFootprintDrag()
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else {
                                                        draggingFootprint = false
                                                        isDraggingFootprintLive = false
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (isDragging) {
                                        val dragDelta = curPos - lastDragPos
                                        lastDragPos = curPos
                                        change.consume()
                                        when {
                                            curUi.activeTool == PcbEditorTool.BOX_SELECT -> {
                                                boxSelectEndPx = curPos
                                            }
                                            curUi.activeTool == PcbEditorTool.ROUTE_TRACK -> {
                                                val rawNm = screenToNm(curPos)
                                                val hitRadiusNm = ((22f / pxPerMm).toDouble() * 1_000_000.0).roundToLong()
                                                routeHoverNm = snapAndHitAnchor(rawNm, hitRadiusNm).first
                                            }
                                            draggingFootprint -> {
                                                val dxNm = ((dragDelta.x / pxPerMm).toDouble() * 1_000_000.0).roundToLong()
                                                val dyNm = ((dragDelta.y / pxPerMm).toDouble() * 1_000_000.0).roundToLong()
                                                viewModel.dragSelectedFootprintsBy(dxNm, dyNm)
                                            }
                                            else -> {
                                                panOffsetPx += dragDelta
                                            }
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    val boardBounds = pcb.boardOutline.boundsNm()

                    // 1. Draw PCB Grid (batched single GPU drawPoints call)
                    val gridStepPx = (UnitsNm.toMm(uiState.gridStepNm).toFloat() * pxPerMm)
                    if (gridStepPx >= 9f) {
                        val bTopLeft = nmToScreen(boardBounds.minXNm - UnitsNm.mm(10), boardBounds.minYNm - UnitsNm.mm(10))
                        val bBotRight = nmToScreen(boardBounds.maxXNm + UnitsNm.mm(10), boardBounds.maxYNm + UnitsNm.mm(10))
                        val minX = max(0f, bTopLeft.x)
                        val maxX = min(size.width, bBotRight.x)
                        val minY = max(0f, bTopLeft.y)
                        val maxY = min(size.height, bBotRight.y)
                        val gridPoints = ArrayList<Offset>(256)
                        var gx = minX
                        while (gx <= maxX && gridPoints.size < 4000) {
                            var gy = minY
                            while (gy <= maxY && gridPoints.size < 4000) {
                                gridPoints.add(Offset(gx, gy))
                                gy += gridStepPx
                            }
                            gx += gridStepPx
                        }
                        if (gridPoints.isNotEmpty()) {
                            drawPoints(
                                points = gridPoints,
                                pointMode = PointMode.Points,
                                color = Color(0xFF1E293B),
                                strokeWidth = 2.2f,
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    // 2. Draw Board Substrate & Edge.Cuts Outline
                    val outTopLeft = nmToScreen(boardBounds.minXNm, boardBounds.minYNm)
                    val outBotRight = nmToScreen(boardBounds.maxXNm, boardBounds.maxYNm)
                    drawRect(
                        color = Color(0xFF0A2E1C),
                        topLeft = outTopLeft,
                        size = Size(
                            max(1f, outBotRight.x - outTopLeft.x),
                            max(1f, outBotRight.y - outTopLeft.y)
                        )
                    )
                    if (LayerId.EDGE_CUTS in uiState.visibleLayers) {
                        pcb.boardOutline.primitives.forEach { prim ->
                            when (prim) {
                                is OutlinePrimitive.Line -> {
                                    drawLine(
                                        color = Color(0xFFEAB308),
                                        start = nmToScreen(prim.startXNm, prim.startYNm),
                                        end = nmToScreen(prim.endXNm, prim.endYNm),
                                        strokeWidth = 2.4f
                                    )
                                }
                                is OutlinePrimitive.Arc -> {
                                    val c = nmToScreen(prim.centerXNm, prim.centerYNm)
                                    val rPx = UnitsNm.toMm(prim.radiusNm).toFloat() * pxPerMm
                                    drawArc(
                                        color = Color(0xFFEAB308),
                                        startAngle = prim.startAngleDeciDeg / 10f,
                                        sweepAngle = prim.sweepAngleDeciDeg / 10f,
                                        useCenter = false,
                                        topLeft = Offset(c.x - rPx, c.y - rPx),
                                        size = Size(rPx * 2f, rPx * 2f),
                                        style = Stroke(2.4f)
                                    )
                                }
                            }
                        }
                    }

                    // Helper to render one Anti-EMI Copper Zone with SOLID or 45° HATCHED mesh,
                    // crisp foreign-net anti-pad/track/via isolation moats, and 4-spoke thermal reliefs!
                    fun drawCopperZoneLayer(targetLayer: LayerId) {
                        if (targetLayer !in uiState.visibleLayers) return
                        pcb.zones.filter { it.layer == targetLayer && it.outlineVerticesNm.size >= 3 }.forEach { zone ->
                            val zPath = Path()
                            zone.outlineVerticesNm.forEachIndexed { idx, pt ->
                                val sp = nmToScreen(pt.xNm, pt.yNm)
                                if (idx == 0) zPath.moveTo(sp.x, sp.y) else zPath.lineTo(sp.x, sp.y)
                            }
                            zPath.close()

                            val isBot = targetLayer == LayerId.B_CU
                            val zoneBaseFill = if (isBot) Color(0xFF0369A1).copy(alpha = 0.42f) else Color(0xFFB91C1C).copy(alpha = 0.28f)
                            val zoneHatchCol = if (isBot) Color(0xFF38BDF8).copy(alpha = 0.56f) else Color(0xFFF87171).copy(alpha = 0.48f)
                            val zoneBorder = if (isBot) Color(0xFF38BDF8).copy(alpha = 0.92f) else Color(0xFFFCA5A5).copy(alpha = 0.88f)
                            val spokeCol = if (isBot) Color(0xFF38BDF8) else Color(0xFFF87171)

                            val zMinX = zone.outlineVerticesNm.minOf { nmToScreen(it.xNm, it.yNm).x }
                            val zMaxX = zone.outlineVerticesNm.maxOf { nmToScreen(it.xNm, it.yNm).x }
                            val zMinY = zone.outlineVerticesNm.minOf { nmToScreen(it.xNm, it.yNm).y }
                            val zMaxY = zone.outlineVerticesNm.maxOf { nmToScreen(it.xNm, it.yNm).y }

                            if (zone.fillStyle == ZoneFillStyle.HATCHED) {
                                // Subtle underlay + crisp 45° cross-hatched EMI copper mesh clipped inside zone
                                drawPath(zPath, zoneBaseFill.copy(alpha = 0.14f))
                                clipPath(zPath) {
                                    val pitchPx = max(7.5f, UnitsNm.toMm(zone.hatchPitchNm).toFloat() * pxPerMm)
                                    val strokePx = max(1.6f, UnitsNm.toMm(zone.minThicknessNm).toFloat() * pxPerMm * 0.85f)
                                    val spanW = zMaxX - zMinX
                                    val spanH = zMaxY - zMinY
                                    var d = -spanH
                                    while (d <= spanW) {
                                        drawLine(zoneHatchCol, Offset(zMinX + d, zMinY), Offset(zMinX + d + spanH, zMaxY), strokeWidth = strokePx)
                                        d += pitchPx
                                    }
                                    var s = 0f
                                    while (s <= spanW + spanH) {
                                        drawLine(zoneHatchCol, Offset(zMinX + s, zMinY), Offset(zMinX + s - spanH, zMaxY), strokeWidth = strokePx)
                                        s += pitchPx
                                    }
                                }
                                drawPath(zPath, zoneBorder, style = Stroke(width = 2.0f))
                            } else {
                                // Rich solid copper pour + subtle metallic diagonal sheen + crisp copper border
                                drawPath(zPath, zoneBaseFill)
                                clipPath(zPath) {
                                    val sheenPitch = max(16f, 2.2f * pxPerMm)
                                    val spanW = zMaxX - zMinX
                                    val spanH = zMaxY - zMinY
                                    val sheenCol = zoneBorder.copy(alpha = 0.14f)
                                    var d = -spanH
                                    while (d <= spanW) {
                                        drawLine(sheenCol, Offset(zMinX + d, zMinY), Offset(zMinX + d + spanH, zMaxY), strokeWidth = 1.0f)
                                        d += sheenPitch
                                    }
                                }
                                drawPath(zPath, zoneBorder, style = Stroke(width = 1.8f))
                            }

                            // Crisp substrate isolation moats (clearance cutouts) around ALL foreign-net tracks, pads, & vias
                            val clrPx = max(3.6f, UnitsNm.toMm(zone.clearanceNm).toFloat() * pxPerMm)
                            val moatCol = Color(0xFF0A2E1C)

                            pcb.tracks.filter { it.layer == targetLayer && it.netName != zone.netName }.forEach { tr ->
                                val moatW = max(2.6f, UnitsNm.toMm(tr.widthNm).toFloat() * pxPerMm) + clrPx * 2f
                                drawLine(moatCol, nmToScreen(tr.startXNm, tr.startYNm), nmToScreen(tr.endXNm, tr.endYNm), strokeWidth = moatW, cap = StrokeCap.Round)
                            }
                            pcb.vias.filter { (it.startLayer == targetLayer || it.endLayer == targetLayer) && it.netName != zone.netName }.forEach { via ->
                                val vc = nmToScreen(via.xNm, via.yNm)
                                val vr = max(4.5f, (UnitsNm.toMm(via.diameterNm).toFloat() * pxPerMm) / 2f)
                                drawCircle(moatCol, radius = vr + clrPx, center = vc)
                            }
                            allResolvedPads.filter { targetLayer in it.layers }.forEach { pad ->
                                val pc = nmToScreen(pad.worldXNm, pad.worldYNm)
                                val pw = max(6f, UnitsNm.toMm(pad.sizeXNm).toFloat() * pxPerMm)
                                val ph = max(6f, UnitsNm.toMm(pad.sizeYNm).toFloat() * pxPerMm)
                                if (pad.netName != zone.netName) {
                                    if (pad.shape == PadShape.CIRCLE) {
                                        drawCircle(moatCol, radius = max(pw, ph) / 2f + clrPx, center = pc)
                                    } else {
                                        drawRoundRect(
                                            color = moatCol,
                                            topLeft = Offset(pc.x - pw / 2f - clrPx, pc.y - ph / 2f - clrPx),
                                            size = Size(pw + clrPx * 2f, ph + clrPx * 2f),
                                            cornerRadius = CornerRadius(max(3f, clrPx * 0.7f), max(3f, clrPx * 0.7f))
                                        )
                                    }
                                } else {
                                    // True 4-spoke '+' thermal relief connecting same-net GND pad to the anti-EMI copper plane
                                    val tGapPx = max(3.2f, UnitsNm.toMm(zone.thermalGapNm).toFloat() * pxPerMm)
                                    val spokeW = max(2.6f, UnitsNm.toMm(zone.thermalSpokeWidthNm).toFloat() * pxPerMm)
                                    val spokeRX = pw / 2f + tGapPx + 1.8f
                                    val spokeRY = ph / 2f + tGapPx + 1.8f
                                    if (pad.shape == PadShape.CIRCLE) {
                                        drawCircle(moatCol, radius = max(pw, ph) / 2f + tGapPx, center = pc)
                                    } else {
                                        drawRoundRect(
                                            color = moatCol,
                                            topLeft = Offset(pc.x - pw / 2f - tGapPx, pc.y - ph / 2f - tGapPx),
                                            size = Size(pw + tGapPx * 2f, ph + tGapPx * 2f),
                                            cornerRadius = CornerRadius(max(2.5f, tGapPx * 0.6f), max(2.5f, tGapPx * 0.6f))
                                        )
                                    }
                                    drawLine(spokeCol, Offset(pc.x - spokeRX, pc.y), Offset(pc.x + spokeRX, pc.y), strokeWidth = spokeW, cap = StrokeCap.Butt)
                                    drawLine(spokeCol, Offset(pc.x, pc.y - spokeRY), Offset(pc.x, pc.y + spokeRY), strokeWidth = spokeW, cap = StrokeCap.Butt)
                                }
                            }
                        }
                    }

                    // 2b. Bottom Copper Plane (B.Cu Shielding Pour) -> underneath B.Cu tracks
                    drawCopperZoneLayer(LayerId.B_CU)

                    // 3. Draw Bottom Copper Tracks & Teardrops (B.Cu - Blue)
                    if (LayerId.B_CU in uiState.visibleLayers) {
                        pcb.teardrops.filter { it.layer == LayerId.B_CU && it.verticesNm.size >= 3 }.forEach { td ->
                            val tdPath = Path()
                            td.verticesNm.forEachIndexed { i, pt ->
                                val sp = nmToScreen(pt.xNm, pt.yNm)
                                if (i == 0) tdPath.moveTo(sp.x, sp.y) else tdPath.lineTo(sp.x, sp.y)
                            }
                            tdPath.close()
                            drawPath(tdPath, Color(0xFF3B82F6).copy(alpha = 0.90f))
                        }
                        pcb.tracks.filter { it.layer == LayerId.B_CU }.forEach { tr ->
                            val isSel = tr.id in uiState.selectedTrackIds
                            val wPx = max(2.2f, UnitsNm.toMm(tr.widthNm).toFloat() * pxPerMm)
                            val col = when {
                                isSel -> Color(0xFFFACC15)
                                tr.hasNetConflict -> Color(0xFFF97316)
                                else -> Color(0xFF38BDF8).copy(alpha = 0.92f)
                            }
                            drawLine(
                                color = col,
                                start = nmToScreen(tr.startXNm, tr.startYNm),
                                end = nmToScreen(tr.endXNm, tr.endYNm),
                                strokeWidth = wPx,
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    // 3b. Top Copper Plane (F.Cu Shielding Pour) -> layered cleanly above B.Cu and beneath F.Cu tracks!
                    drawCopperZoneLayer(LayerId.F_CU)

                    // 4. Draw Top Copper Tracks & Teardrops (F.Cu - Red)
                    if (LayerId.F_CU in uiState.visibleLayers) {
                        pcb.teardrops.filter { it.layer == LayerId.F_CU && it.verticesNm.size >= 3 }.forEach { td ->
                            val tdPath = Path()
                            td.verticesNm.forEachIndexed { i, pt ->
                                val sp = nmToScreen(pt.xNm, pt.yNm)
                                if (i == 0) tdPath.moveTo(sp.x, sp.y) else tdPath.lineTo(sp.x, sp.y)
                            }
                            tdPath.close()
                            drawPath(tdPath, Color(0xFFEF4444).copy(alpha = 0.94f))
                        }
                        pcb.tracks.filter { it.layer == LayerId.F_CU }.forEach { tr ->
                            val isSel = tr.id in uiState.selectedTrackIds
                            val wPx = max(2.2f, UnitsNm.toMm(tr.widthNm).toFloat() * pxPerMm)
                            val col = when {
                                isSel -> Color(0xFFFACC15)
                                tr.hasNetConflict -> Color(0xFFF97316)
                                else -> Color(0xFFEF4444).copy(alpha = 0.92f)
                            }
                            drawLine(
                                color = col,
                                start = nmToScreen(tr.startXNm, tr.startYNm),
                                end = nmToScreen(tr.endXNm, tr.endYNm),
                                strokeWidth = wPx,
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    // 5. Draw Live Track Preview while routing
                    val rStart = routeAnchorNm
                    val rHover = routeHoverNm
                    if (uiState.activeTool == PcbEditorTool.ROUTE_TRACK && rStart != null && rHover != null) {
                        val previewWidthNm = pcb.rules.classForNet(routeNetName).trackWidthNm
                        val previewSegs = viewModel.computeRoutedSegments(
                            rStart, rHover, routeNetName, uiState.activeCopperLayer, previewWidthNm, uiState.trackPosture
                        )
                        val pColor = if (uiState.activeCopperLayer == LayerId.F_CU) Color(0xFFFCA5A5) else Color(0xFF93C5FD)
                        val wPx = max(2.4f, UnitsNm.toMm(previewWidthNm).toFloat() * pxPerMm)
                        previewSegs.forEach { seg ->
                            drawLine(
                                color = pColor,
                                start = nmToScreen(seg.startXNm, seg.startYNm),
                                end = nmToScreen(seg.endXNm, seg.endYNm),
                                strokeWidth = wPx,
                                cap = StrokeCap.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 6f), 0f)
                            )
                        }
                    }

                    // 6. Draw Vias (Signal/Power Vias + Perimeter EMI GND Stitching Vias)
                    pcb.vias.forEach { via ->
                        val isSel = via.id in uiState.selectedViaIds
                        val isStitch = via.id.startsWith("VIA_STITCH_")
                        val center = nmToScreen(via.xNm, via.yNm)
                        val rOuter = max(4.5f, (UnitsNm.toMm(via.diameterNm).toFloat() * pxPerMm) / 2f)
                        val rInner = max(2.0f, (UnitsNm.toMm(via.drillNm).toFloat() * pxPerMm) / 2f)
                        if (isStitch) {
                            drawCircle(Color(0xFF38BDF8).copy(alpha = 0.35f), radius = rOuter + 1.8f, center = center)
                        }
                        drawCircle(
                            color = when {
                                isSel -> Color(0xFFFACC15)
                                isStitch -> Color(0xFFF59E0B)
                                else -> Color(0xFFD97706)
                            },
                            radius = rOuter,
                            center = center
                        )
                        drawCircle(Color(0xFF070B12), radius = rInner, center = center)
                    }

                    // 6b. Live Smart Alignment Snap Guides (X/Y cyan dashed lines) while dragging footprints
                    if (isDraggingFootprintLive && uiState.selectedFootprintIds.isNotEmpty()) {
                        val alignTolNm = UnitsNm.mm(0.95)
                        val draggedFps = pcb.footprints.filter { it.id in uiState.selectedFootprintIds }
                        val otherFps = pcb.footprints.filterNot { it.id in uiState.selectedFootprintIds }
                        val dashGuide = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
                        for (dfp in draggedFps) {
                            val dScreen = nmToScreen(dfp.xNm, dfp.yNm)
                            val alignedX = otherFps.any { abs(it.xNm - dfp.xNm) <= alignTolNm }
                            val alignedY = otherFps.any { abs(it.yNm - dfp.yNm) <= alignTolNm }
                            if (alignedX) {
                                drawLine(
                                    color = Color(0xFF22D3EE).copy(alpha = 0.85f),
                                    start = Offset(dScreen.x, outTopLeft.y - 16f),
                                    end = Offset(dScreen.x, outBotRight.y + 16f),
                                    strokeWidth = 1.6f,
                                    pathEffect = dashGuide
                                )
                            }
                            if (alignedY) {
                                drawLine(
                                    color = Color(0xFF22D3EE).copy(alpha = 0.85f),
                                    start = Offset(outTopLeft.x - 16f, dScreen.y),
                                    end = Offset(outBotRight.x + 16f, dScreen.y),
                                    strokeWidth = 1.6f,
                                    pathEffect = dashGuide
                                )
                            }
                        }
                    }

                    // 7. Draw Footprints (Courtyard on select / collision warning, Silkscreen, Pads, RefDes, Net names)
                    pcb.footprints.forEach { fp ->
                        val def = FootprintLibrary.findById(fp.footprintId) ?: return@forEach
                        val isSel = fp.id in uiState.selectedFootprintIds
                        val mirror = (fp.side == BoardSide.BOTTOM)
                        val silkLayer = if (mirror) LayerId.B_SILKS else LayerId.F_SILKS

                        val cBox = fp.courtyardBoxNm(def)
                        val hasLiveCollision = isSel && (
                            cBox.minXNm < boardBounds.minXNm || cBox.maxXNm > boardBounds.maxXNm ||
                                cBox.minYNm < boardBounds.minYNm || cBox.maxYNm > boardBounds.maxYNm ||
                                pcb.footprints.any { other ->
                                    other.id != fp.id && other.side == fp.side &&
                                        FootprintLibrary.findById(other.footprintId)?.let { oDef ->
                                            cBox.intersects(other.courtyardBoxNm(oDef), clearanceNm = 0L)
                                        } == true
                                }
                            )

                        if (isSel || fp.isOrphanedFromSchematic) {
                            val tl = nmToScreen(cBox.minXNm, cBox.minYNm)
                            val br = nmToScreen(cBox.maxXNm, cBox.maxYNm)
                            val boxSz = Size(max(2f, br.x - tl.x), max(2f, br.y - tl.y))
                            if (hasLiveCollision) {
                                drawRoundRect(
                                    color = Color(0xFFEF4444).copy(alpha = 0.22f),
                                    topLeft = tl,
                                    size = boxSz,
                                    cornerRadius = CornerRadius(4f, 4f)
                                )
                            }
                            drawRoundRect(
                                color = when {
                                    hasLiveCollision -> Color(0xFFEF4444)
                                    fp.isOrphanedFromSchematic -> Color(0xFFF97316)
                                    else -> Color(0xFFFACC15)
                                },
                                topLeft = tl,
                                size = boxSz,
                                cornerRadius = CornerRadius(4f, 4f),
                                style = Stroke(width = if (hasLiveCollision) 2.2f else 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f)))
                            )
                        }

                        val resolvedFpPads = fp.resolvePads(def)

                        if (silkLayer in uiState.visibleLayers) {
                            val silkCol = if (mirror) Color(0xFF60A5FA).copy(alpha = 0.85f) else Color(0xFFF8FAFC).copy(alpha = 0.88f)
                            val isWireJumper = fp.footprintId.startsWith("JUMPER_THT") && resolvedFpPads.size == 2
                            val isAxialRes = fp.footprintId == "RES_AXIAL_0400" && fp.refDes.startsWith("R", ignoreCase = true) && resolvedFpPads.size == 2
                            val isSmdRes = fp.footprintId.startsWith("SMD_") &&
                                (fp.refDes.startsWith("R", ignoreCase = true) || fp.isAutoJumper0R) &&
                                resolvedFpPads.size == 2

                            if (isWireJumper) {
                                // THT 0Ω Wire Jumper Link (silver tinned wire bridge + central black 0Ω marker)
                                val p1 = nmToScreen(resolvedFpPads[0].worldXNm, resolvedFpPads[0].worldYNm)
                                val p2 = nmToScreen(resolvedFpPads[1].worldXNm, resolvedFpPads[1].worldYNm)
                                drawLine(Color(0xFF0F172A), p1, p2, strokeWidth = max(4.2f, 0.90f * pxPerMm), cap = StrokeCap.Round)
                                drawLine(Color(0xFFE2E8F0), p1, p2, strokeWidth = max(2.6f, 0.58f * pxPerMm), cap = StrokeCap.Round)
                                val mid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
                                drawCircle(Color(0xFF090D16), radius = max(3.5f, 0.55f * pxPerMm), center = mid)
                                drawCircle(Color(0xFF38BDF8), radius = max(3.5f, 0.55f * pxPerMm), center = mid, style = Stroke(1.3f))
                            } else if (isAxialRes) {
                                // Lifelike 2D Contoured Dog-Bone Resistor + Tinned Leads + 4 IEC 60062 Color Bands!
                                val p1 = nmToScreen(resolvedFpPads[0].worldXNm, resolvedFpPads[0].worldYNm)
                                val p2 = nmToScreen(resolvedFpPads[1].worldXNm, resolvedFpPads[1].worldYNm)
                                val dx = p2.x - p1.x
                                val dy = p2.y - p1.y
                                val len = max(4f, hypot(dx, dy))
                                val ux = dx / len
                                val uy = dy / len
                                val nx = -uy
                                val ny = ux
                                val midX = (p1.x + p2.x) / 2f
                                val midY = (p1.y + p2.y) / 2f

                                // Tinned leads from pads into resistor end caps
                                drawLine(Color(0xFFCBD5E1), p1, p2, strokeWidth = max(1.8f, 0.45f * pxPerMm), cap = StrokeCap.Round)

                                val halfBody = len * 0.31f
                                val rBulb = max(3.6f, 1.15f * pxPerMm)
                                val rWaist = rBulb * 0.80f

                                // Dog-bone contoured outline: 2 rounded end bulbs + central waist
                                val dogBone = Path().apply {
                                    fun pt(s: Float, r: Float) = Offset(midX + ux * s + nx * r, midY + uy * s + ny * r)
                                    val pA = pt(-halfBody, rBulb * 0.55f)
                                    moveTo(pA.x, pA.y)
                                    lineTo(pt(-halfBody * 0.82f, rBulb).x, pt(-halfBody * 0.82f, rBulb).y)
                                    lineTo(pt(-halfBody * 0.50f, rBulb).x, pt(-halfBody * 0.50f, rBulb).y)
                                    lineTo(pt(-halfBody * 0.34f, rWaist).x, pt(-halfBody * 0.34f, rWaist).y)
                                    lineTo(pt(halfBody * 0.34f, rWaist).x, pt(halfBody * 0.34f, rWaist).y)
                                    lineTo(pt(halfBody * 0.50f, rBulb).x, pt(halfBody * 0.50f, rBulb).y)
                                    lineTo(pt(halfBody * 0.82f, rBulb).x, pt(halfBody * 0.82f, rBulb).y)
                                    lineTo(pt(halfBody, rBulb * 0.55f).x, pt(halfBody, rBulb * 0.55f).y)
                                    lineTo(pt(halfBody, -rBulb * 0.55f).x, pt(halfBody, -rBulb * 0.55f).y)
                                    lineTo(pt(halfBody * 0.82f, -rBulb).x, pt(halfBody * 0.82f, -rBulb).y)
                                    lineTo(pt(halfBody * 0.50f, -rBulb).x, pt(halfBody * 0.50f, -rBulb).y)
                                    lineTo(pt(halfBody * 0.34f, -rWaist).x, pt(halfBody * 0.34f, -rWaist).y)
                                    lineTo(pt(-halfBody * 0.34f, -rWaist).x, pt(-halfBody * 0.34f, -rWaist).y)
                                    lineTo(pt(-halfBody * 0.50f, -rBulb).x, pt(-halfBody * 0.50f, -rBulb).y)
                                    lineTo(pt(-halfBody * 0.82f, -rBulb).x, pt(-halfBody * 0.82f, -rBulb).y)
                                    lineTo(pt(-halfBody, -rBulb * 0.55f).x, pt(-halfBody, -rBulb * 0.55f).y)
                                    close()
                                }
                                drawPath(dogBone, Color(0xFFE5C595))
                                drawPath(dogBone, Color(0xFF78350F), style = Stroke(width = 1.2f))

                                // 4 IEC 60062 Color Bands matching Schematic Value
                                val bands = ResistorColorCode.decode4Bands(fp.value)
                                val bOffsets = floatArrayOf(-halfBody * 0.66f, -halfBody * 0.24f, halfBody * 0.10f, halfBody * 0.64f)
                                val bandStroke = max(2.0f, halfBody * 0.18f)
                                for (bi in 0..3) {
                                    val s = bOffsets[bi]
                                    val rB = (if (bi == 0 || bi == 3) rBulb else rWaist) * 0.92f
                                    drawLine(
                                        color = bands[bi],
                                        start = Offset(midX + ux * s - nx * rB, midY + uy * s - ny * rB),
                                        end = Offset(midX + ux * s + nx * rB, midY + uy * s + ny * rB),
                                        strokeWidth = bandStroke
                                    )
                                }
                            } else {
                                def.silkLines.forEach { sl ->
                                    val p1 = UnitsNm.transformRelative(sl.x1Nm, sl.y1Nm, fp.rotationDeciDeg, mirror)
                                    val p2 = UnitsNm.transformRelative(sl.x2Nm, sl.y2Nm, fp.rotationDeciDeg, mirror)
                                    drawLine(
                                        color = silkCol,
                                        start = nmToScreen(fp.xNm + p1.xNm, fp.yNm + p1.yNm),
                                        end = nmToScreen(fp.xNm + p2.xNm, fp.yNm + p2.yNm),
                                        strokeWidth = 1.5f
                                    )
                                }
                                if (isSmdRes && pxPerMm >= 8.0f) {
                                    val p1 = nmToScreen(resolvedFpPads[0].worldXNm, resolvedFpPads[0].worldYNm)
                                    val p2 = nmToScreen(resolvedFpPads[1].worldXNm, resolvedFpPads[1].worldYNm)
                                    val mid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
                                    val isHoriz = abs(p2.x - p1.x) >= abs(p2.y - p1.y)
                                    val bodyW = if (isHoriz) max(8f, abs(p2.x - p1.x) * 0.56f) else max(6f, 1.1f * pxPerMm)
                                    val bodyH = if (isHoriz) max(6f, 1.1f * pxPerMm) else max(8f, abs(p2.y - p1.y) * 0.56f)
                                    drawRect(Color(0xFF111827), topLeft = Offset(mid.x - bodyW / 2f, mid.y - bodyH / 2f), size = Size(bodyW, bodyH))
                                    val eia = cachedText(
                                        text = ResistorColorCode.encodeSmd3Digit(fp.value),
                                        style = TextStyle(color = Color.White, fontSize = 5.6.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold)
                                    )
                                    drawText(eia, topLeft = Offset(mid.x - eia.size.width / 2f, mid.y - eia.size.height / 2f))
                                }
                            }

                            val cBoxRot = fp.courtyardBoxNm(def)
                            val fpLabelAnchor = nmToScreen(fp.xNm, cBoxRot.minYNm - UnitsNm.mm(0.6))
                            val lbl = cachedText(
                                text = "${fp.refDes} (${fp.value})",
                                style = TextStyle(color = silkCol, fontSize = 7.8.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                            )
                            drawText(lbl, topLeft = Offset(fpLabelAnchor.x - lbl.size.width / 2f, fpLabelAnchor.y - lbl.size.height))
                        }

                        // Pads (with collision-free zoom-LOD Pin:Net labels)
                        val distinctPadY = resolvedFpPads.map { it.worldYNm / 100_000L }.distinct().size
                        val isDualColumnVertical = resolvedFpPads.size >= 4 && distinctPadY >= 2

                        resolvedFpPads.forEachIndexed { padIdx, pad ->
                            val pc = nmToScreen(pad.worldXNm, pad.worldYNm)
                            val pw = max(6f, UnitsNm.toMm(pad.sizeXNm).toFloat() * pxPerMm)
                            val ph = max(6f, UnitsNm.toMm(pad.sizeYNm).toFloat() * pxPerMm)
                            val padColor = when (pad.type) {
                                PadType.THT -> Color(0xFFFBBF24) // Gold plated through-hole
                                PadType.SMD -> if (LayerId.F_CU in pad.layers) Color(0xFFEF4444) else Color(0xFF3B82F6)
                                PadType.NPTH -> Color(0xFF64748B)
                            }
                            if (pad.shape == PadShape.CIRCLE) {
                                drawCircle(padColor, radius = pw / 2f, center = pc)
                            } else {
                                drawRoundRect(
                                    color = padColor,
                                    topLeft = Offset(pc.x - pw / 2f, pc.y - ph / 2f),
                                    size = Size(pw, ph),
                                    cornerRadius = if (pad.shape == PadShape.ROUNDRECT) CornerRadius(3f, 3f) else CornerRadius.Zero
                                )
                            }
                            if (pad.drillNm > 0L) {
                                val drPx = max(2.2f, (UnitsNm.toMm(pad.drillNm).toFloat() * pxPerMm) / 2f)
                                drawCircle(Color(0xFF070B12), radius = drPx, center = pc)
                            }

                            if (pxPerMm >= 5.2f) {
                                val shortNet = when {
                                    pxPerMm >= 18f -> pad.netName
                                    pad.netName.length <= 6 && !pad.netName.startsWith("Net-(") -> pad.netName
                                    else -> ""
                                }
                                val tag = if (shortNet.isNotBlank()) "${pad.padNumber}:$shortNet" else pad.padNumber
                                val tRes = cachedText(
                                    text = tag,
                                    style = TextStyle(color = Color(0xFFE2E8F0), fontSize = 6.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                )
                                val labelOffset = if (isDualColumnVertical) {
                                    if (pad.worldXNm <= fp.xNm) {
                                        Offset(pc.x - pw / 2f - tRes.size.width - 4f, pc.y - tRes.size.height / 2f)
                                    } else {
                                        Offset(pc.x + pw / 2f + 4f, pc.y - tRes.size.height / 2f)
                                    }
                                } else {
                                    val rowShift = if (resolvedFpPads.size >= 2 && padIdx % 2 == 1) (tRes.size.height + 1f) else 0f
                                    Offset(pc.x - tRes.size.width / 2f, pc.y + ph / 2f + 2f + rowShift)
                                }
                                drawText(tRes, topLeft = labelOffset)
                            }
                        }
                    }

                    // 8. Draw Ratsnest Unrouted Airwires
                    uiState.drcReport.ratsnest.forEach { air ->
                        drawLine(
                            color = Color(0xFF38BDF8).copy(alpha = 0.85f),
                            start = nmToScreen(air.fromXNm, air.fromYNm),
                            end = nmToScreen(air.toXNm, air.toYNm),
                            strokeWidth = 1.6f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                    }

                    // 9. Draw DRC Violation Rings (skip UNCONNECTED_NET rings so ratsnest stays clean; draw geometric violations!)
                    uiState.drcReport.markers
                        .filter { it.ruleCode != DrcRuleCode.UNCONNECTED_NET }
                        .forEach { m ->
                            val mc = nmToScreen(m.xNm, m.yNm)
                            val col = if (m.severity == DrcSeverity.ERROR) Color(0xFFEF4444) else Color(0xFFF59E0B)
                            drawCircle(col.copy(alpha = 0.25f), radius = 14f, center = mc)
                            drawCircle(col, radius = 14f, center = mc, style = Stroke(2.2f))
                        }

                    // 10. Box Selection Overlay
                    val bsStart = boxSelectStartPx
                    val bsEnd = boxSelectEndPx
                    if (bsStart != null && bsEnd != null) {
                        val tl = Offset(min(bsStart.x, bsEnd.x), min(bsStart.y, bsEnd.y))
                        val sz = Size(kotlin.math.abs(bsEnd.x - bsStart.x), kotlin.math.abs(bsEnd.y - bsStart.y))
                        drawRect(PrimaryCyan.copy(alpha = 0.15f), topLeft = tl, size = sz)
                        drawRect(PrimaryCyan, topLeft = tl, size = sz, style = Stroke(1.5f))
                    }
                }

                // ==================== CONTEXTUAL SELECTION INSPECTOR BAR ====================
                val hasSelection = uiState.selectedFootprintIds.isNotEmpty() ||
                    uiState.selectedTrackIds.isNotEmpty() ||
                    uiState.selectedViaIds.isNotEmpty()

                if (hasSelection) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xF00F172A))
                            .border(1.dp, PrimaryCyan, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (uiState.selectedFootprintIds.isNotEmpty()) {
                            val fp = pcb.footprints.firstOrNull { it.id in uiState.selectedFootprintIds }
                            Text(
                                text = fp?.let { "${it.refDes} [${it.footprintId}] (${it.side})" }
                                    ?: "${uiState.selectedFootprintIds.size} Footprints",
                                color = PrimaryCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            ToolChip("📦 Đổi Footprint", false, Color(0xFFF59E0B)) { viewModel.cycleSelectedFootprintPackage(context) }
                            ToolChip("↻ Xoay 90°", false, Color.White) { viewModel.rotateSelectedFootprints(context) }
                            ToolChip("⇄ Lật Mặt", false, Color(0xFF38BDF8)) { viewModel.flipSelectedFootprints(context) }
                            if (fp?.isOrphanedFromSchematic == true) {
                                ToolChip("🗑️ Xóa Thừa", false, Color(0xFFEF4444)) { viewModel.deleteSelectedPcbItems(context) }
                            }
                        }
                        if (uiState.selectedTrackIds.isNotEmpty()) {
                            Text("Track (${uiState.selectedTrackIds.size}):", color = PrimaryCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            listOf(0.25, 0.50, 0.80, 1.20).forEach { wMm ->
                                ToolChip("${wMm}mm", false, Color.White) {
                                    viewModel.updateSelectedTrackWidth(context, UnitsNm.mm(wMm))
                                }
                            }
                            ToolChip("🗑️ Xóa", false, Color(0xFFEF4444)) { viewModel.deleteSelectedPcbItems(context) }
                        }
                        if (uiState.selectedViaIds.isNotEmpty()) {
                            Text("Via (${uiState.selectedViaIds.size})", color = PrimaryCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            ToolChip("🗑️ Xóa Via", false, Color(0xFFEF4444)) { viewModel.deleteSelectedPcbItems(context) }
                        }
                        ToolChip("✕", false, Color(0xFF94A3B8)) { viewModel.setSelection() }
                    }
                }

                // ==================== DRC MARKERS & ZOOM-TO-ERROR DRAWER ====================
                if (showDrcDrawer) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(8.dp)
                            .width(290.dp)
                            .fillMaxHeight(0.85f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xF20B1120))
                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(10.dp))
                            .padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🛡️ PCB DRC (${uiState.drcReport.errorCount} Err / ${uiState.drcReport.warningCount} Warn)",
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "✕",
                                color = Color(0xFFF87171),
                                fontSize = 12.sp,
                                modifier = Modifier.clickable { showDrcDrawer = false }.padding(4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (uiState.drcReport.markers.isEmpty()) {
                                Text(
                                    text = "✓ Không có vi phạm DRC! Bo mạch sẵn sàng xuất Gerber.",
                                    color = Color(0xFF22C55E),
                                    fontSize = 10.sp
                                )
                            } else {
                                uiState.drcReport.markers.forEach { m ->
                                    val badgeCol = if (m.severity == DrcSeverity.ERROR) Color(0xFFEF4444) else Color(0xFFF59E0B)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF1E293B))
                                            .clickable { viewModel.zoomToDrcMarker(m) }
                                            .padding(6.dp)
                                    ) {
                                        Text(
                                            text = "[${m.severity}] ${m.ruleCode} (Chạm để Zoom)",
                                            color = badgeCol,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = m.message,
                                            color = Color(0xFFCBD5E1),
                                            fontSize = 8.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ==================== BOARD OUTLINE QUICK RESIZE PANEL ====================
                if (showOutlineDialog) {
                    val curB = pcb.boardOutline.boundsNm()
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xF20F172A))
                            .border(1.dp, Color(0xFFEAB308), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "📐 Kích thước Edge.Cuts (Hiện tại: ${UnitsNm.toMm(curB.widthNm).toInt()}×${UnitsNm.toMm(curB.heightNm).toInt()} mm)",
                            color = Color(0xFFEAB308),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(50.0 to 40.0, 80.0 to 60.0, 100.0 to 80.0, 140.0 to 100.0).forEach { (w, h) ->
                                ToolChip("${w.toInt()}×${h.toInt()}mm", false, Color.White) {
                                    viewModel.resizeBoardRectangle(context, w, h)
                                    showOutlineDialog = false
                                }
                            }
                            ToolChip("Đóng", false, Color(0xFFF87171)) { showOutlineDialog = false }
                        }
                    }
                }

                // ==================== ECO CONFLICT / UNASSIGNED DIALOG ====================
                val eco = uiState.lastEco
                if (uiState.showEcoDialog && eco != null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(360.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xF50F172A))
                            .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("🔄 Báo cáo Đồng bộ Schematic → PCB (ECO)", color = Color(0xFFF59E0B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        if (eco.unassignedSchematicSymbols.isNotEmpty()) {
                            Text("• Chưa gán Footprint: ${eco.unassignedSchematicSymbols.joinToString(", ")}", color = Color(0xFFF87171), fontSize = 9.5.sp)
                        }
                        if (eco.orphanedFootprints.isNotEmpty()) {
                            Text("• Footprint dư (đã xóa khỏi Schematic): ${eco.orphanedFootprints.joinToString(", ")}", color = Color(0xFFFBBF24), fontSize = 9.5.sp)
                        }
                        if (eco.conflictedTrackIds.isNotEmpty()) {
                            Text("• Track xung đột Net (được giữ lại để bạn kiểm tra): ${eco.conflictedTrackIds.size} đoạn", color = Color(0xFFF97316), fontSize = 9.5.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (eco.orphanedFootprints.isNotEmpty()) {
                                ToolChip("🗑️ Dọn Footprint Dư", true, Color(0xFFEF4444)) {
                                    viewModel.updatePcbFromSchematic(context, removeOrphanedFootprints = true)
                                    viewModel.dismissEcoDialog()
                                }
                            }
                            ToolChip("Đã hiểu", true, PrimaryCyan) { viewModel.dismissEcoDialog() }
                        }
                    }
                }

                // ==================== DRC WARNING EXPORT CONFIRMATION ====================
                val warnRep = uiState.pendingWarningExportReport
                if (warnRep != null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(340.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xF50F172A))
                            .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "⚠️ Xác nhận xuất Gerber với ${warnRep.warningCount} cảnh báo DRC",
                            color = Color(0xFFF59E0B),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Không có lỗi nghiêm trọng (0 Errors), nhưng có ${warnRep.warningCount} cảnh báo. Bạn có muốn xuất gói ZIP sản xuất không?",
                            color = Color(0xFFCBD5E1),
                            fontSize = 9.5.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ToolChip("✓ Vẫn Xuất ZIP", true, Color(0xFF10B981)) {
                                viewModel.exportFabricationPackage(context, allowWarnings = true)
                            }
                            ToolChip("Hủy", false, Color(0xFFF87171)) {
                                viewModel.dismissWarningExportPrompt()
                            }
                        }
                    }
                }
            }

            // ==================== BOTTOM PCB STATUS BAR ====================
            val bBounds = pcb.boardOutline.boundsNm()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0B1120))
                    .border(0.8.dp, Color(0xFF1E293B))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = uiState.statusBanner,
                    color = PrimaryCyan,
                    fontSize = 8.5.sp,
                    maxLines = 1
                )
                Text(
                    text = "Bo: ${UnitsNm.toMm(bBounds.widthNm).toInt()}×${UnitsNm.toMm(bBounds.heightNm).toInt()}mm | FP: ${pcb.footprints.size} | Track: ${pcb.tracks.size} | Via: ${pcb.vias.size} | Ratsnest: ${uiState.drcReport.ratsnest.size}",
                    color = Color(0xFF94A3B8),
                    fontSize = 8.5.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun ToolChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (active) Color(0xFF070B12) else Color(0xFFE2E8F0),
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) accent else Color(0xFF1E293B))
            .border(0.8.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    )
}
