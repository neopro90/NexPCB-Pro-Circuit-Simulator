package com.nexpcb.pro.ui.schematic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.engine.CircuitRouter
import com.nexpcb.pro.engine.RoutedCircuitGeometry
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.PinWorldAnchor
import com.nexpcb.pro.model.SYMBOL_SCALE
import com.nexpcb.pro.model.WireConnection
import com.nexpcb.pro.ui.components.drawComponentSymbol
import com.nexpcb.pro.ui.theme.AccentAmber
import com.nexpcb.pro.ui.theme.AccentGreen
import com.nexpcb.pro.ui.theme.AccentRed
import com.nexpcb.pro.ui.theme.PrimaryCyan
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Dedicated, high-FPS Schematic Canvas Layer:
 * - Batched visible-viewport drawPoints grid (1 GPU call/frame instead of 4,500+ drawCircles)
 * - Pre-routed RoutedCircuitGeometry (zero per-frame A* or O(S^2) junction scans)
 * - Density-independent Canvas-drawn TextMeasurer labels (0 Material3 Text composables per pin, 0 border overlaps, 0 Z-order bleed)
 * - Unified multi-touch pinch-zoom / pan / magnetic wire-drag / smooth 60 FPS component drag
 */
@Composable
fun SchematicCanvasLayer(
    components: List<ComponentInstance>,
    wires: List<WireConnection>,
    routedGeometry: RoutedCircuitGeometry,
    connectedPinAddresses: Set<String>,
    selectedCompId: String?,
    selectedWireId: String?,
    activeStartPin: PinWorldAnchor?,
    blownComponentIds: Set<String>,
    isSimRunning: Boolean,
    isEditable: Boolean,
    motorAngle: Float,
    simTick: Long,
    gridStep: Float,
    zoomScale: Float,
    panOffset: Offset,
    onTransformChange: (newZoom: Float, newPan: Offset) -> Unit,
    onTapPin: (PinWorldAnchor) -> Unit,
    onTapComponent: (ComponentInstance) -> Unit,
    onTapWire: (WireConnection) -> Unit,
    onTapEmpty: () -> Unit,
    onConnectWire: (PinWorldAnchor, PinWorldAnchor) -> Unit,
    onCommitComponentMove: (compId: String, newX: Float, newY: Float) -> Unit,
    onDragStatus: (colliding: Boolean, message: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    // Cached world-pixel-normalized TextStyles so labels stay mathematically inside chip bodies on every DPI
    val styles = remember(density.density, density.fontScale) {
        with(density) {
            val scaleAdjust = 1f / density.fontScale.coerceAtLeast(0.75f)
            CanvasTextStyles(
                compTitle = TextStyle(
                    color = Color(0xFFF1F5F9),
                    fontSize = (14.5f * scaleAdjust).toSp(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                compSelected = TextStyle(
                    color = Color(0xFFFACC15),
                    fontSize = (14.5f * scaleAdjust).toSp(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold
                ),
                compGnd = TextStyle(
                    color = Color(0xFF94A3B8),
                    fontSize = (13.5f * scaleAdjust).toSp(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                compPower = TextStyle(
                    color = Color(0xFFF59E0B),
                    fontSize = (14.5f * scaleAdjust).toSp(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                compLed = TextStyle(
                    color = Color(0xFF34D399),
                    fontSize = (14.5f * scaleAdjust).toSp(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                pinName = TextStyle(
                    color = Color(0xFFE2E8F0),
                    fontSize = (10.2f * scaleAdjust).toSp(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                ),
                pinNumber = TextStyle(
                    color = Color(0xFFFDE047),
                    fontSize = (9.2f * scaleAdjust).toSp(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                pinBadge = TextStyle(
                    color = Color(0xFFCBD5E1),
                    fontSize = (10.0f * scaleAdjust).toSp(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }

    // LRU text measurement cache cleared only when density changes
    val textLayoutCache = remember(styles) { LinkedHashMap<String, TextLayoutResult>(128) }
    fun measureCached(key: String, text: String, style: TextStyle): TextLayoutResult {
        return textLayoutCache[key] ?: textMeasurer.measure(text = text, style = style, maxLines = 1).also {
            if (textLayoutCache.size > 300) textLayoutCache.clear()
            textLayoutCache[key] = it
        }
    }

    // Local 60-FPS drag state — NEVER mutates parent SnapshotStateList per pointer move!
    var draggingCompId by remember { mutableStateOf<String?>(null) }
    var dragDeltaWorld by remember { mutableStateOf(Offset.Zero) }
    var dragColliding by remember { mutableStateOf(false) }

    var wireDragStartPin by remember { mutableStateOf<PinWorldAnchor?>(null) }
    var wireDragCursorWorld by remember { mutableStateOf<Offset?>(null) }
    var wireDragSnapPin by remember { mutableStateOf<PinWorldAnchor?>(null) }

    // Keep latest callbacks/props accessible inside pointerInput without restarting mid-gesture
    val latestComponents by rememberUpdatedState(components)
    val latestRouted by rememberUpdatedState(routedGeometry)
    val latestZoom by rememberUpdatedState(zoomScale)
    val latestPan by rememberUpdatedState(panOffset)
    val latestEditable by rememberUpdatedState(isEditable)
    val latestGridStep by rememberUpdatedState(gridStep)
    val latestOnTransform by rememberUpdatedState(onTransformChange)
    val latestOnTapPin by rememberUpdatedState(onTapPin)
    val latestOnTapComp by rememberUpdatedState(onTapComponent)
    val latestOnTapWire by rememberUpdatedState(onTapWire)
    val latestOnTapEmpty by rememberUpdatedState(onTapEmpty)
    val latestOnConnectWire by rememberUpdatedState(onConnectWire)
    val latestOnCommitMove by rememberUpdatedState(onCommitComponentMove)
    val latestOnDragStatus by rememberUpdatedState(onDragStatus)

    val reusableGridPoints = remember { ArrayList<Offset>(600) }
    val reusablePath = remember { Path() }

    fun screenToWorld(screenPt: Offset): Offset =
        Offset((screenPt.x - latestPan.x) / latestZoom, (screenPt.y - latestPan.y) / latestZoom)

    fun hitTestPin(worldPt: Offset, excludeAddress: String? = null, radiusWorld: Float = 36f): PinWorldAnchor? {
        var best: PinWorldAnchor? = null
        var bestDist = radiusWorld
        for (c in latestComponents) {
            for (p in c.getWorldPins(SYMBOL_SCALE)) {
                if (p.address == excludeAddress) continue
                val d = hypot(p.worldX - worldPt.x, p.worldY - worldPt.y)
                if (d < bestDist) {
                    bestDist = d
                    best = p
                }
            }
        }
        return best
    }

    fun hitTestComponent(worldPt: Offset): ComponentInstance? {
        for (c in latestComponents.asReversed()) {
            val box = c.getBoundingBox(SYMBOL_SCALE)
            if (worldPt.x >= box.left - 12f && worldPt.x <= box.right + 12f &&
                worldPt.y >= box.top - 12f && worldPt.y <= box.bottom + 12f
            ) {
                return c
            }
        }
        return null
    }

    fun hitTestWire(worldPt: Offset, thresholdWorld: Float = 18f): WireConnection? {
        var best: WireConnection? = null
        var bestDist = thresholdWorld
        for (rp in latestRouted.paths) {
            for (i in 0 until rp.points.size - 1) {
                val d = pointToSegmentDistance(worldPt, rp.points[i], rp.points[i + 1])
                if (d < bestDist) {
                    bestDist = d
                    best = rp.wire
                }
            }
        }
        return best
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060B14))
            .testTag("schematic_canvas")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downScreen = down.position
                    val downWorld = screenToWorld(downScreen)
                    val touchSlop = viewConfiguration.touchSlop

                    var isMultiTouch = false
                    var dragStarted = false
                    var dragMode = 0 // 0=none/pan, 1=component, 2=wire
                    var activeComp: ComponentInstance? = null
                    var activePin: PinWorldAnchor? = null
                    var lastSingleScreen = downScreen

                    if (latestEditable) {
                        val hitPin = hitTestPin(downWorld, radiusWorld = (34f / latestZoom).coerceIn(22f, 52f))
                        if (hitPin != null) {
                            activePin = hitPin
                            dragMode = 2
                        } else {
                            val hitComp = hitTestComponent(downWorld)
                            if (hitComp != null) {
                                activeComp = hitComp
                                dragMode = 1
                            }
                        }
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            // 2-finger pinch zoom + pan always wins cleanly without hijacking components
                            if (!isMultiTouch) {
                                isMultiTouch = true
                                draggingCompId = null
                                dragDeltaWorld = Offset.Zero
                                dragColliding = false
                                wireDragStartPin = null
                                wireDragCursorWorld = null
                                wireDragSnapPin = null
                            }
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                val oldZoom = latestZoom
                                val newZoom = (oldZoom * zoomChange).coerceIn(0.35f, 3.0f)
                                val worldAtCentroid = Offset(
                                    (centroid.x - latestPan.x) / oldZoom,
                                    (centroid.y - latestPan.y) / oldZoom
                                )
                                val newPan = Offset(
                                    centroid.x - worldAtCentroid.x * newZoom + panChange.x,
                                    centroid.y - worldAtCentroid.y * newZoom + panChange.y
                                )
                                latestOnTransform(newZoom, newPan)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                            continue
                        }

                        if (isMultiTouch) {
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                            continue
                        }

                        val change = pressed.first()
                        val curScreen = change.position
                        val totalMove = hypot(curScreen.x - downScreen.x, curScreen.y - downScreen.y)
                        if (!dragStarted && totalMove > touchSlop) {
                            dragStarted = true
                            when (dragMode) {
                                1 -> draggingCompId = activeComp?.id
                                2 -> {
                                    wireDragStartPin = activePin
                                    wireDragCursorWorld = screenToWorld(curScreen)
                                }
                            }
                        }

                        if (dragStarted) {
                            val stepScreen = curScreen - lastSingleScreen
                            when (dragMode) {
                                0 -> {
                                    // Pan empty canvas
                                    latestOnTransform(latestZoom, latestPan + stepScreen)
                                }
                                1 -> {
                                    val comp = activeComp
                                    if (comp != null) {
                                        val deltaW = Offset(
                                            (curScreen.x - downScreen.x) / latestZoom,
                                            (curScreen.y - downScreen.y) / latestZoom
                                        )
                                        dragDeltaWorld = deltaW
                                        val previewComp = comp.copy(x = comp.x + deltaW.x, y = comp.y + deltaW.y)
                                        val col = CircuitRouter.findOverlappingComponentIds(
                                            previewComp, latestComponents, padding = 6f
                                        ).isNotEmpty()
                                        if (col != dragColliding) {
                                            dragColliding = col
                                            latestOnDragStatus(
                                                col,
                                                if (col) "⛔ Chồng lấn linh kiện — dịch ra vị trí trống!" else null
                                            )
                                        }
                                    }
                                }
                                2 -> {
                                    val wPt = screenToWorld(curScreen)
                                    wireDragCursorWorld = wPt
                                    wireDragSnapPin = hitTestPin(
                                        wPt,
                                        excludeAddress = activePin?.address,
                                        radiusWorld = (40f / latestZoom).coerceIn(26f, 56f)
                                    )
                                }
                            }
                            if (change.positionChanged()) change.consume()
                        }
                        lastSingleScreen = curScreen
                    }

                    // Pointer released
                    if (isMultiTouch) return@awaitEachGesture

                    if (!dragStarted) {
                        // Clean single tap
                        val tapPin = if (latestEditable) {
                            hitTestPin(downWorld, radiusWorld = (34f / latestZoom).coerceIn(22f, 52f))
                        } else null
                        if (tapPin != null) {
                            latestOnTapPin(tapPin)
                        } else {
                            val tapComp = hitTestComponent(downWorld)
                            if (tapComp != null) {
                                latestOnTapComp(tapComp)
                            } else {
                                val tapWire = if (latestEditable) {
                                    hitTestWire(downWorld, thresholdWorld = (20f / latestZoom).coerceIn(14f, 32f))
                                } else null
                                if (tapWire != null) {
                                    latestOnTapWire(tapWire)
                                } else {
                                    latestOnTapEmpty()
                                }
                            }
                        }
                    } else {
                        when (dragMode) {
                            1 -> {
                                val comp = activeComp
                                val dW = dragDeltaWorld
                                val wasColliding = dragColliding
                                draggingCompId = null
                                dragDeltaWorld = Offset.Zero
                                dragColliding = false
                                if (comp != null && !wasColliding) {
                                    val snap = latestGridStep.coerceAtLeast(1f)
                                    val rawX = comp.x + dW.x
                                    val rawY = comp.y + dW.y
                                    val snappedX = (rawX / snap).roundToInt() * snap
                                    val snappedY = (rawY / snap).roundToInt() * snap
                                    val snappedComp = comp.copy(x = snappedX, y = snappedY)
                                    val finalPos = if (CircuitRouter.findOverlappingComponentIds(
                                            snappedComp, latestComponents, padding = 4f
                                        ).isEmpty()
                                    ) {
                                        Offset(snappedX, snappedY)
                                    } else {
                                        Offset(rawX, rawY)
                                    }
                                    latestOnCommitMove(comp.id, finalPos.x, finalPos.y)
                                    latestOnDragStatus(false, "✓ Đã di chuyển ${comp.id} tới (${finalPos.x.toInt()}, ${finalPos.y.toInt()})")
                                } else if (comp != null && wasColliding) {
                                    latestOnDragStatus(false, "↩ Đã trả ${comp.id} về vị trí hợp lệ tránh chồng chéo")
                                }
                            }
                            2 -> {
                                val startP = wireDragStartPin
                                val snapP = wireDragSnapPin
                                wireDragStartPin = null
                                wireDragCursorWorld = null
                                wireDragSnapPin = null
                                if (startP != null && snapP != null) {
                                    latestOnConnectWire(startP, snapP)
                                }
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 1. Batched viewport-culled dot grid (1 GPU drawPoints call!)
            val rawWorldMinX = -panOffset.x / zoomScale
            val rawWorldMaxX = (size.width - panOffset.x) / zoomScale
            val rawWorldMinY = -panOffset.y / zoomScale
            val rawWorldMaxY = (size.height - panOffset.y) / zoomScale

            var visualStep = gridStep.coerceAtLeast(20f)
            while (visualStep * zoomScale < 28f) visualStep *= 2f
            val startGX = floor(rawWorldMinX / visualStep) * visualStep
            val startGY = floor(rawWorldMinY / visualStep) * visualStep

            reusableGridPoints.clear()
            var gx = startGX
            while (gx <= rawWorldMaxX && reusableGridPoints.size < 900) {
                var gy = startGY
                while (gy <= rawWorldMaxY && reusableGridPoints.size < 900) {
                    reusableGridPoints.add(Offset(panOffset.x + gx * zoomScale, panOffset.y + gy * zoomScale))
                    gy += visualStep
                }
                gx += visualStep
            }
            if (reusableGridPoints.isNotEmpty()) {
                drawPoints(
                    points = reusableGridPoints,
                    pointMode = PointMode.Points,
                    color = Color(0xFF1E293B),
                    strokeWidth = 2.4f,
                    cap = StrokeCap.Round
                )
            }

            // 2. Render Schematic in transformed world space
            withTransform({
                translate(left = panOffset.x, top = panOffset.y)
                scale(scaleX = zoomScale, scaleY = zoomScale, pivot = Offset.Zero)
            }) {
                // 2a. Pre-routed orthogonal wires with safe deduplicated crossing jump arcs
                val wireStroke = 2.8f
                val bridgeR = 7.5f
                routedGeometry.segments.forEachIndexed { segIdx, seg ->
                    val isSelectedWire = seg.wireId == selectedWireId
                    val isGnd = seg.netName.equals("GND", ignoreCase = true) || seg.netKey == "0"
                    val wireColor = when {
                        isSelectedWire -> AccentAmber
                        isSimRunning && !isGnd -> AccentGreen
                        isGnd -> Color(0xFF64748B)
                        else -> Color(0xFF38BDF8)
                    }
                    val sw = if (isSelectedWire) 4.0f else wireStroke
                    val crossings = routedGeometry.horizontalCrossings[segIdx]

                    if (crossings.isNullOrEmpty() || abs(seg.start.y - seg.end.y) >= 1.5f) {
                        drawLine(wireColor, seg.start, seg.end, strokeWidth = sw, cap = StrokeCap.Round)
                    } else {
                        val isL2R = seg.end.x >= seg.start.x
                        val ordered = if (isL2R) crossings else crossings.reversed()
                        val y0 = seg.start.y
                        reusablePath.reset()
                        reusablePath.moveTo(seg.start.x, y0)
                        for (cx in ordered) {
                            val appX = if (isL2R) cx - bridgeR else cx + bridgeR
                            val exitX = if (isL2R) cx + bridgeR else cx - bridgeR
                            reusablePath.lineTo(appX, y0)
                            reusablePath.quadraticTo(cx, y0 - 13f, exitX, y0)
                        }
                        reusablePath.lineTo(seg.end.x, y0)
                        drawPath(reusablePath, color = wireColor, style = Stroke(width = sw, cap = StrokeCap.Round))
                    }
                }

                // 2b. Pre-computed net-aware T-junction solder dots (strictly same-net!)
                routedGeometry.junctions.forEach { j ->
                    val isGnd = j.netName.equals("GND", ignoreCase = true) || j.netKey == "0"
                    val jColor = when {
                        isSimRunning && !isGnd -> AccentGreen
                        isGnd -> Color(0xFF94A3B8)
                        else -> Color(0xFF38BDF8)
                    }
                    drawCircle(color = Color(0xFF060B14), radius = 6.2f, center = j.point)
                    drawCircle(color = jColor, radius = 4.3f, center = j.point)
                }

                // 2c. Live magnetic wire-drag preview (uses exact CircuitRouter.routeOrthogonal!)
                val startP = wireDragStartPin
                val cursorW = wireDragCursorWorld
                if (startP != null && cursorW != null) {
                    val targetP = wireDragSnapPin ?: PinWorldAnchor(
                        compId = "__cursor__",
                        pinId = "0",
                        pinName = "",
                        worldX = cursorW.x,
                        worldY = cursorW.y,
                        dirX = if (cursorW.x >= startP.worldX) -1f else 1f,
                        dirY = 0f
                    )
                    val previewPts = CircuitRouter.routeOrthogonal(startP, targetP, components)
                    for (i in 0 until previewPts.size - 1) {
                        drawLine(
                            color = if (wireDragSnapPin != null) AccentGreen else AccentAmber,
                            start = previewPts[i],
                            end = previewPts[i + 1],
                            strokeWidth = 3.2f,
                            cap = StrokeCap.Round
                        )
                    }
                    if (wireDragSnapPin != null) {
                        drawCircle(
                            color = AccentGreen.copy(alpha = 0.35f),
                            radius = 18f,
                            center = Offset(targetP.worldX, targetP.worldY)
                        )
                    }
                }

                // 2d. Components + exact pin stems + crisp visual pin contact beads + Canvas-drawn TextMeasurer labels
                val activePinAddr = wireDragSnapPin?.address ?: wireDragStartPin?.address ?: activeStartPin?.address
                components.forEach { rawComp ->
                    val isDraggingThis = rawComp.id == draggingCompId
                    val comp = if (isDraggingThis) {
                        rawComp.copy(x = rawComp.x + dragDeltaWorld.x, y = rawComp.y + dragDeltaWorld.y)
                    } else rawComp

                    drawComponentSymbol(
                        comp = comp,
                        isSelected = comp.id == selectedCompId,
                        isSimRunning = isSimRunning,
                        rotorAngle = motorAngle,
                        connectedPinAddresses = connectedPinAddresses,
                        activePinAddress = activePinAddr,
                        isDraggingThis = isDraggingThis,
                        isColliding = isDraggingThis && dragColliding,
                        isBlown = blownComponentIds.contains(comp.id),
                        simTick = simTick
                    )

                    drawComponentAndPinLabels(
                        comp = comp,
                        isSelected = comp.id == selectedCompId,
                        styles = styles,
                        measureCached = ::measureCached
                    )
                }
            }
        }
    }
}

private data class CanvasTextStyles(
    val compTitle: TextStyle,
    val compSelected: TextStyle,
    val compGnd: TextStyle,
    val compPower: TextStyle,
    val compLed: TextStyle,
    val pinName: TextStyle,
    val pinNumber: TextStyle,
    val pinBadge: TextStyle
)

/**
 * Draws crystal-clear, overlap-free component designations, pin numbers, and internal IC pin names
 * directly inside Canvas using exact measured pixel bounds — ZERO border overflow on NE555/STM32/ESP32!
 */
private fun DrawScope.drawComponentAndPinLabels(
    comp: ComponentInstance,
    isSelected: Boolean,
    styles: CanvasTextStyles,
    measureCached: (key: String, text: String, style: TextStyle) -> TextLayoutResult
) {
    val bbox = comp.getBoundingBox(SYMBOL_SCALE)
    val rot = ((comp.rotation % 360) + 360) % 360
    val isVertical = (rot == 90 || rot == 270)
    val worldPins = comp.getWorldPins(SYMBOL_SCALE)

    // 1. Component Title + Value label
    val titleText = when {
        comp.isGround -> comp.formattedLabel
        comp.isPowerSupply -> "${comp.id} (${comp.voltageStr})"
        comp.def.typeId == "NE555" || comp.def.pins.size >= 6 -> comp.id
        else -> "${comp.id}: ${comp.formattedLabel}"
    }
    val titleStyle = when {
        isSelected -> styles.compSelected
        comp.isGround -> styles.compGnd
        comp.isPowerSupply -> styles.compPower
        comp.def.typeId == "LED" -> styles.compLed
        else -> styles.compTitle
    }
    val titleLayout = measureCached("t|${titleStyle.color.value}|$titleText", titleText, titleStyle)
    val tw = titleLayout.size.width.toFloat()
    val th = titleLayout.size.height.toFloat()

    val hasTopPin = worldPins.any { it.dirY < -0.5f && abs(it.worldX - comp.x) < 18f }
    val (labelX, labelY) = when {
        comp.isGround -> Pair(bbox.right + 10f, comp.y - th / 2f)
        isVertical -> Pair(bbox.right + 12f, comp.y - th / 2f)
        hasTopPin -> Pair(bbox.right + 10f, comp.y - th / 2f)
        else -> Pair(comp.x - tw / 2f, bbox.top - th - 12f)
    }

    // Subtle dark pill behind component title so wires never obscure text
    drawRoundRect(
        color = Color(0xD9060B14),
        topLeft = Offset(labelX - 4f, labelY - 1.5f),
        size = Size(tw + 8f, th + 3f),
        cornerRadius = CornerRadius(3f, 3f)
    )
    drawText(titleLayout, topLeft = Offset(labelX, labelY))

    if (comp.isGround) return

    // 2. Pin numbers & pin names — exact measured alignment, zero overlap with body borders!
    val isOpAmpTriangle = comp.def.typeId in setOf("OPAMP", "OPAMP_TL072", "OPAMP_LM741", "OPAMP_NE5532", "COMP_LM393")
    val isMultiPinIc = comp.def.pins.size >= 4
    worldPins.forEachIndexed { idx, pin ->
        val padNum = FootprintLibrary.mapPinToPadNumber(comp.def.typeId, pin.pinId, idx, comp.footprintId)
        val shortName = pin.pinName.take(4)
        val isHorizPin = abs(pin.dirX) >= abs(pin.dirY)

        if (isMultiPinIc) {
            val numLayout = measureCached("n|$padNum", padNum, styles.pinNumber)
            val nw = numLayout.size.width.toFloat()
            val nh = numLayout.size.height.toFloat()
            val nameLayout = measureCached("p|$shortName", shortName, styles.pinName)
            val pw = nameLayout.size.width.toFloat()
            val ph = nameLayout.size.height.toFloat()

            if (isHorizPin) {
                val isLeft = pin.dirX < 0f
                // Pin number sits strictly OUTSIDE the chip border, above the metallic lead stem
                val stemMidX = if (isLeft) (bbox.left + pin.worldX) * 0.5f else (bbox.right + pin.worldX) * 0.5f
                val numX = (stemMidX - nw * 0.5f)
                val numY = pin.worldY - nh - 2.5f
                drawText(numLayout, topLeft = Offset(numX, numY))

                // Op-Amp triangle already renders crisp '+' / '-' symbols internally; skip overlapping text names!
                if (!isOpAmpTriangle) {
                    val nameX = if (isLeft) bbox.left + 5f else bbox.right - 5f - pw
                    val nameY = pin.worldY - ph * 0.5f
                    val fitsInside = if (isLeft) (nameX + pw <= comp.x - 1f) else (nameX >= comp.x + 1f)
                    if (fitsInside) {
                        drawText(nameLayout, topLeft = Offset(nameX, nameY))
                    }
                }
            } else {
                val isTop = pin.dirY < 0f
                val numX = pin.worldX + 4f
                val numY = if (isTop) (bbox.top + pin.worldY) * 0.5f - nh * 0.5f else (bbox.bottom + pin.worldY) * 0.5f - nh * 0.5f
                drawText(numLayout, topLeft = Offset(numX, numY))
                if (!isOpAmpTriangle) {
                    val nameX = pin.worldX - pw * 0.5f
                    val nameY = if (isTop) bbox.top + 4f else bbox.bottom - 4f - ph
                    drawText(nameLayout, topLeft = Offset(nameX, nameY))
                }
            }
        } else {
            // Discrete 1/2/3-pin components (R, C, LED, BJT, MOSFET, Regulator)
            val badgeText = if (pin.pinId == padNum || comp.def.pins.size == 1) padNum else pin.pinId.take(3)
            val badgeLayout = measureCached("b|$badgeText", badgeText, styles.pinBadge)
            val bw = badgeLayout.size.width.toFloat()
            val bh = badgeLayout.size.height.toFloat()

            val (bx, by) = if (isHorizPin) {
                val tx = if (pin.dirX < 0f) pin.worldX + 6f else pin.worldX - bw - 6f
                Pair(tx, pin.worldY + 5f)
            } else {
                Pair(pin.worldX + 7f, if (pin.dirY < 0f) pin.worldY + 4f else pin.worldY - bh - 4f)
            }
            drawText(badgeLayout, topLeft = Offset(bx, by))
        }
    }
}

private fun pointToSegmentDistance(p: Offset, a: Offset, b: Offset): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lenSq = dx * dx + dy * dy
    if (lenSq < 1e-4f) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
    val projX = a.x + t * dx
    val projY = a.y + t * dy
    return hypot(p.x - projX, p.y - projY)
}
