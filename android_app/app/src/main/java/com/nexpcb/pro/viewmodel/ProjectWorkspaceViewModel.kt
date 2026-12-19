package com.nexpcb.pro.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexpcb.pro.data.CustomLibraryRepository
import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.domain.usecase.*
import com.nexpcb.pro.export.fab.FabExportResult
import com.nexpcb.pro.export.fab.FabPackageExporter
import com.nexpcb.pro.model.CircuitState
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.WireConnection
import com.nexpcb.pro.util.ProjectStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

enum class PcbEditorTool {
    SELECT_MOVE,
    BOX_SELECT,
    ROUTE_TRACK,
    PLACE_VIA,
    BOARD_OUTLINE
}

enum class PcbGridUnit {
    MM,
    MIL
}

enum class TrackPosture {
    DEG_45,
    DEG_90
}

data class PcbUiState(
    val document: ProjectDocument = ProjectDocument("init", "Untitled"),
    val ercMarkers: List<ErcMarker> = emptyList(),
    val drcReport: PcbDrcReport = PcbDrcReport(emptyList(), emptyList()),
    val lastEco: EngineeringChangeOrder? = null,
    val showEcoDialog: Boolean = false,
    val activeTool: PcbEditorTool = PcbEditorTool.SELECT_MOVE,
    val activeCopperLayer: LayerId = LayerId.F_CU,
    val visibleLayers: Set<LayerId> = LayerId.entries.toSet(),
    val gridUnit: PcbGridUnit = PcbGridUnit.MM,
    val gridStepNm: Long = UnitsNm.mm(1.0), // 1.0mm default (or 50mil)
    val trackPosture: TrackPosture = TrackPosture.DEG_45,
    val selectedFootprintIds: Set<String> = emptySet(),
    val selectedTrackIds: Set<String> = emptySet(),
    val selectedViaIds: Set<String> = emptySet(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isBusyDrcOrExport: Boolean = false,
    val pendingWarningExportReport: PcbDrcReport? = null,
    val statusBanner: String = "Sẵn sàng",
    // Camera focus request for Zoom-to-Error (xNm, yNm, nonce)
    val focusTargetNm: Triple<Long, Long, Long>? = null
)

class ProjectWorkspaceViewModel : ViewModel() {

    private val history = CommandHistory(maxDepth = 50)
    private val _uiState = MutableStateFlow(PcbUiState())
    val uiState: StateFlow<PcbUiState> = _uiState.asStateFlow()

    private var drcJob: Job? = null
    private var loadedProjectName: String? = null
    private var preDragSnapshotRecorded = false

    private fun repoDir(context: Context): File = File(context.filesDir, "ped_projects_v3")

    fun loadProject(context: Context, projectName: String, onSchematicLoaded: (CircuitState) -> Unit) {
        if (loadedProjectName == projectName) {
            onSchematicLoaded(ProjectRepository.toLegacyCircuitState(_uiState.value.document))
            return
        }
        loadedProjectName = projectName
        history.clear()

        viewModelScope.launch {
            val doc = withContext(Dispatchers.IO) {
                CustomLibraryRepository.loadAndRegisterAll(context)
                val existing = ProjectRepository.loadFromFile(repoDir(context), projectName)
                    ?: ProjectStorage.loadProjectFromDisk(context, projectName)?.let { legacy ->
                        ProjectRepository.fromLegacyCircuitState(legacy)
                    }
                if (existing != null) {
                    existing
                } else {
                    val created = ProjectRepository.fromLegacyCircuitState(ComponentLibrary.getOrCreateCircuit(projectName))
                    // Immediately persist brand-new user projects to disk so they appear on Dashboard even after restart (P0-2)
                    if (ComponentLibrary.projectList.none { it.name == projectName }) {
                        ProjectRepository.saveToFile(repoDir(context), created)
                    }
                    created
                }
            }

            val erc = withContext(Dispatchers.Default) {
                RunSchematicErcUseCase.execute(doc.schematic)
            }
            val drc = withContext(Dispatchers.Default) {
                if (doc.pcb.initialized) PcbDrcEngine.analyze(doc.pcb) else PcbDrcReport(emptyList(), emptyList())
            }

            _uiState.update {
                it.copy(
                    document = doc.copy(
                        schematic = doc.schematic.copy(ercMarkers = erc),
                        pcb = doc.pcb.copy(drcMarkers = drc.markers)
                    ),
                    ercMarkers = erc,
                    drcReport = drc,
                    canUndo = false,
                    canRedo = false,
                    selectedFootprintIds = emptySet(),
                    selectedTrackIds = emptySet(),
                    selectedViaIds = emptySet(),
                    statusBanner = "Đã tải dự án '$projectName' (Schema v${doc.schemaVersion})"
                )
            }
            onSchematicLoaded(ProjectRepository.toLegacyCircuitState(doc))
        }
    }

    fun syncSchematicStateFromCanvas(
        context: Context,
        components: List<ComponentInstance>,
        wires: List<WireConnection>,
        recordUndo: Boolean = false
    ) {
        val curDoc = _uiState.value.document
        val converted = ProjectRepository.fromLegacyCircuitState(
            CircuitState(curDoc.projectName, components, wires),
            existingPcb = curDoc.pcb
        )
        val nextDocFromCanvas = converted.copy(
            projectId = curDoc.projectId,
            createdAtEpochMs = curDoc.createdAtEpochMs,
            schematic = converted.schematic.copy(
                junctions = curDoc.schematic.junctions,
                netLabels = curDoc.schematic.netLabels,
                sheetMetadata = curDoc.schematic.sheetMetadata
            )
        )

        val finalDoc = if (recordUndo) {
            history.execute(curDoc, FunctionalCadCommand("Edit Schematic") { nextDocFromCanvas })
        } else {
            nextDocFromCanvas
        }

        _uiState.update {
            it.copy(
                document = finalDoc,
                canUndo = history.canUndo,
                canRedo = history.canRedo
            )
        }

        viewModelScope.launch {
            val erc = withContext(Dispatchers.Default) {
                RunSchematicErcUseCase.execute(finalDoc.schematic)
            }
            _uiState.update { it.copy(ercMarkers = erc) }
            val savedOk = withContext(Dispatchers.IO + NonCancellable) {
                ProjectRepository.saveToFile(repoDir(context), finalDoc)
            }
            if (!savedOk) {
                _uiState.update { it.copy(statusBanner = "⚠ Lỗi lưu dự án vào đĩa!") }
            }
        }
    }

    /**
     * Lưu nguyên tử tường minh không bị hủy khi đóng màn hình, trả kết quả thật `Boolean` cho UI (P0-2 / P2-5).
     */
    fun saveExplicitly(
        context: Context,
        projectName: String,
        components: List<ComponentInstance>,
        wires: List<WireConnection>,
        onResult: (Boolean) -> Unit = {}
    ) {
        val appCtx = context.applicationContext
        val curDoc = _uiState.value.document
        val converted = ProjectRepository.fromLegacyCircuitState(
            CircuitState(projectName, components, wires),
            existingPcb = curDoc.pcb
        )
        val finalDoc = converted.copy(
            projectId = ProjectRepository.stableIdFromName(projectName),
            createdAtEpochMs = curDoc.createdAtEpochMs,
            schematic = converted.schematic.copy(
                junctions = curDoc.schematic.junctions,
                netLabels = curDoc.schematic.netLabels,
                sheetMetadata = curDoc.schematic.sheetMetadata
            )
        )
        _uiState.update { it.copy(document = finalDoc) }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO + NonCancellable) {
                val okV3 = ProjectRepository.saveToFile(repoDir(appCtx), finalDoc)
                val okV2 = ProjectStorage.saveProjectToDisk(appCtx, CircuitState(projectName, components, wires))
                okV3 && okV2
            }
            onResult(ok)
        }
    }

    fun assignFootprintToSymbol(context: Context, symbolId: String, newFootprintId: String?) {
        applyCommand(context, "Assign Footprint $symbolId -> ${newFootprintId ?: "None"}") { doc ->
            doc.copy(
                schematic = doc.schematic.copy(
                    symbols = doc.schematic.symbols.map { s ->
                        if (s.id == symbolId) s.copy(footprintId = newFootprintId) else s
                    }
                )
            )
        }
    }

    /**
     * Phase 2 Use Case: "Update PCB from Schematic" (generates EngineeringChangeOrder & preserves user tracks/placements).
     */
    fun updatePcbFromSchematic(
        context: Context,
        removeOrphanedFootprints: Boolean = false,
        onComplete: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyDrcOrExport = true, statusBanner = "Đang đồng bộ Schematic → PCB (ECO)...") }
            val curDoc = _uiState.value.document
            val syncRes = withContext(Dispatchers.Default) {
                SyncSchematicToPcbUseCase.execute(curDoc.schematic, curDoc.pcb, removeOrphanedFootprints)
            }
            val drc = withContext(Dispatchers.Default) {
                PcbDrcEngine.analyze(syncRes.updatedPcb)
            }

            val nextDoc = history.execute(
                curDoc,
                FunctionalCadCommand("Update PCB from Schematic") {
                    it.copy(pcb = syncRes.updatedPcb.copy(drcMarkers = drc.markers))
                }
            )
            withContext(Dispatchers.IO) {
                ProjectRepository.saveToFile(repoDir(context), nextDoc)
            }

            val eco = syncRes.eco
            val summary = "ECO: +${eco.addedFootprints.size} mới, ~${eco.updatedFootprints.size} cập nhật, " +
                "${eco.netCount} nets, ${drc.ratsnest.size} airwires"
            _uiState.update {
                it.copy(
                    document = nextDoc,
                    drcReport = drc,
                    lastEco = eco,
                    showEcoDialog = eco.hasIssues,
                    isBusyDrcOrExport = false,
                    canUndo = history.canUndo,
                    canRedo = history.canRedo,
                    statusBanner = summary
                )
            }
            onComplete?.invoke()
        }
    }

    fun dismissEcoDialog() {
        _uiState.update { it.copy(showEcoDialog = false) }
    }

    fun setTool(tool: PcbEditorTool) {
        _uiState.update { it.copy(activeTool = tool) }
    }

    fun setActiveLayer(layer: LayerId) {
        if (layer.isCopper) {
            _uiState.update { it.copy(activeCopperLayer = layer, visibleLayers = it.visibleLayers + layer) }
        }
    }

    fun toggleLayerVisibility(layer: LayerId) {
        _uiState.update { state ->
            val next = if (layer in state.visibleLayers) state.visibleLayers - layer else state.visibleLayers + layer
            state.copy(visibleLayers = next)
        }
    }

    fun toggleGridUnitAndStep() {
        _uiState.update { state ->
            when {
                state.gridUnit == PcbGridUnit.MM && state.gridStepNm == UnitsNm.mm(1.0) ->
                    state.copy(gridStepNm = UnitsNm.mm(0.5), statusBanner = "Grid: 0.50 mm")
                state.gridUnit == PcbGridUnit.MM && state.gridStepNm == UnitsNm.mm(0.5) ->
                    state.copy(gridStepNm = UnitsNm.mm(2.54), statusBanner = "Grid: 2.54 mm")
                state.gridUnit == PcbGridUnit.MM ->
                    state.copy(gridUnit = PcbGridUnit.MIL, gridStepNm = UnitsNm.mil(50.0), statusBanner = "Grid: 50 mil")
                state.gridUnit == PcbGridUnit.MIL && state.gridStepNm == UnitsNm.mil(50.0) ->
                    state.copy(gridStepNm = UnitsNm.mil(25.0), statusBanner = "Grid: 25 mil")
                else ->
                    state.copy(gridUnit = PcbGridUnit.MM, gridStepNm = UnitsNm.mm(1.0), statusBanner = "Grid: 1.00 mm")
            }
        }
    }

    fun toggleTrackPosture() {
        _uiState.update { state ->
            val next = if (state.trackPosture == TrackPosture.DEG_45) TrackPosture.DEG_90 else TrackPosture.DEG_45
            state.copy(trackPosture = next, statusBanner = "Góc đi mạch: ${if (next == TrackPosture.DEG_45) "45°" else "90°"}")
        }
    }

    fun setSelection(
        footprintIds: Set<String> = emptySet(),
        trackIds: Set<String> = emptySet(),
        viaIds: Set<String> = emptySet()
    ) {
        _uiState.update {
            it.copy(
                selectedFootprintIds = footprintIds,
                selectedTrackIds = trackIds,
                selectedViaIds = viaIds
            )
        }
    }

    fun beginFootprintDrag() {
        if (!preDragSnapshotRecorded) {
            history.recordBeforeMutation("Move Footprint", _uiState.value.document)
            preDragSnapshotRecorded = true
        }
    }

    fun dragSelectedFootprintsBy(deltaXNm: Long, deltaYNm: Long) {
        val sel = _uiState.value.selectedFootprintIds
        if (sel.isEmpty()) return
        _uiState.update { state ->
            val nextFps = state.document.pcb.footprints.map { fp ->
                if (fp.id in sel) fp.copy(xNm = fp.xNm + deltaXNm, yNm = fp.yNm + deltaYNm) else fp
            }
            state.copy(
                document = state.document.copy(pcb = state.document.pcb.copy(footprints = nextFps)),
                canUndo = history.canUndo,
                canRedo = history.canRedo
            )
        }
    }

    fun endFootprintDrag(context: Context) {
        preDragSnapshotRecorded = false
        val sel = _uiState.value.selectedFootprintIds
        val step = _uiState.value.gridStepNm
        var warningMsg: String? = null
        if (sel.isNotEmpty()) {
            _uiState.update { state ->
                val snappedFps = state.document.pcb.footprints.map { fp ->
                    if (fp.id in sel) {
                        fp.copy(
                            xNm = UnitsNm.snapToGrid(fp.xNm, step),
                            yNm = UnitsNm.snapToGrid(fp.yNm, step)
                        )
                    } else fp
                }
                val boardBounds = state.document.pcb.boardOutline.boundsNm()
                val overlaps = mutableListOf<String>()
                var outOfBounds = false
                for (fp in snappedFps.filter { it.id in sel }) {
                    val defA = FootprintLibrary.findById(fp.footprintId) ?: continue
                    val boxA = fp.courtyardBoxNm(defA)
                    if (boxA.minXNm < boardBounds.minXNm || boxA.maxXNm > boardBounds.maxXNm ||
                        boxA.minYNm < boardBounds.minYNm || boxA.maxYNm > boardBounds.maxYNm
                    ) {
                        outOfBounds = true
                    }
                    for (other in snappedFps) {
                        if (other.id == fp.id || other.side != fp.side) continue
                        val defB = FootprintLibrary.findById(other.footprintId) ?: continue
                        if (boxA.intersects(other.courtyardBoxNm(defB), clearanceNm = 0L)) {
                            overlaps.add("${fp.refDes}×${other.refDes}")
                        }
                    }
                }
                warningMsg = when {
                    overlaps.isNotEmpty() -> "⚠ Chồng lấn khung linh kiện (${overlaps.distinct().joinToString(", ")}) — Bấm '📐 Xếp Gọn' để căn chỉnh!"
                    outOfBounds -> "⚠ Linh kiện vượt viền Edge.Cuts — Bấm '📐 Xếp Gọn' để tự căn bo!"
                    else -> null
                }
                state.copy(
                    document = state.document.copy(pcb = state.document.pcb.copy(footprints = snappedFps)),
                    statusBanner = warningMsg ?: state.statusBanner
                )
            }
        }
        persistAndScheduleIncrementalDrc(context)
    }

    fun rotateSelectedFootprints(context: Context) {
        val sel = _uiState.value.selectedFootprintIds
        if (sel.isEmpty()) return
        applyCommand(context, "Rotate Footprint 90°") { doc ->
            doc.copy(
                pcb = doc.pcb.copy(
                    footprints = doc.pcb.footprints.map { fp ->
                        if (fp.id in sel) fp.copy(rotationDeciDeg = (fp.rotationDeciDeg + 900) % 3600) else fp
                    }
                )
            )
        }
    }

    fun flipSelectedFootprints(context: Context) {
        val sel = _uiState.value.selectedFootprintIds
        if (sel.isEmpty()) return
        applyCommand(context, "Flip Footprint Side") { doc ->
            doc.copy(
                pcb = doc.pcb.copy(
                    footprints = doc.pcb.footprints.map { fp ->
                        if (fp.id in sel) fp.copy(side = fp.side.flipped()) else fp
                    }
                )
            )
        }
    }

    fun resizeBoardRectangle(context: Context, widthMm: Double, heightMm: Double) {
        val wNm = UnitsNm.mm(widthMm.coerceIn(20.0, 500.0))
        val hNm = UnitsNm.mm(heightMm.coerceIn(20.0, 500.0))
        applyCommand(context, "Resize Board ${widthMm}x${heightMm}mm") { doc ->
            val bounds = doc.pcb.boardOutline.boundsNm()
            doc.copy(
                pcb = doc.pcb.copy(
                    boardOutline = BoardOutline.rectangle(bounds.minXNm, bounds.minYNm, wNm, hNm)
                )
            )
        }
    }

    /**
     * Computes 45°-mitered or 90°-orthogonal track segments between [startNm] and [endNm].
     */
    fun computeRoutedSegments(
        startNm: PointNm,
        endNm: PointNm,
        netName: String,
        layer: LayerId,
        widthNm: Long,
        posture: TrackPosture
    ): List<TrackSegment> {
        if (startNm == endNm) return emptyList()
        val dx = endNm.xNm - startNm.xNm
        val dy = endNm.yNm - startNm.yNm
        val baseId = "TR_${System.nanoTime()}"

        if (dx == 0L || dy == 0L) {
            return listOf(TrackSegment("${baseId}_1", netName, layer, startNm.xNm, startNm.yNm, endNm.xNm, endNm.yNm, widthNm))
        }

        val knee: PointNm = when (posture) {
            TrackPosture.DEG_90 -> PointNm(endNm.xNm, startNm.yNm)
            TrackPosture.DEG_45 -> {
                val diag = min(abs(dx), abs(dy))
                if (abs(dx) >= abs(dy)) {
                    PointNm(endNm.xNm - diag * dx.sign, startNm.yNm)
                } else {
                    PointNm(startNm.xNm, endNm.yNm - diag * dy.sign)
                }
            }
        }

        val segs = mutableListOf<TrackSegment>()
        if (knee != startNm) {
            segs.add(TrackSegment("${baseId}_1", netName, layer, startNm.xNm, startNm.yNm, knee.xNm, knee.yNm, widthNm))
        }
        if (knee != endNm) {
            segs.add(TrackSegment("${baseId}_2", netName, layer, knee.xNm, knee.yNm, endNm.xNm, endNm.yNm, widthNm))
        }
        return segs
    }

    fun commitRoutedTrack(
        context: Context,
        startNm: PointNm,
        endNm: PointNm,
        netName: String,
        layer: LayerId = _uiState.value.activeCopperLayer,
        posture: TrackPosture = _uiState.value.trackPosture,
        overrideWidthNm: Long? = null
    ) {
        if (netName.isBlank()) {
            _uiState.update { it.copy(statusBanner = "⚠ Chưa chọn pad/net có tên — không tạo đường mạch rỗng") }
            return
        }
        if (startNm == endNm) return
        val rules = _uiState.value.document.pcb.rules
        val cls = rules.classForNet(netName)
        val defaultCleanWidth = if (cls.name == "DEFAULT") kotlin.math.max(cls.trackWidthNm, UnitsNm.mm(0.45)) else cls.trackWidthNm
        val widthNm = overrideWidthNm ?: defaultCleanWidth
        val newSegs = computeRoutedSegments(startNm, endNm, netName, layer, widthNm, posture)
        if (newSegs.isEmpty()) return

        applyCommand(context, "Route Track ($netName)") { doc ->
            doc.copy(pcb = doc.pcb.copy(tracks = doc.pcb.tracks + newSegs))
        }
    }

    fun placeVia(context: Context, xNm: Long, yNm: Long, netName: String) {
        if (netName.isBlank()) {
            _uiState.update { it.copy(statusBanner = "⚠ Via phải thuộc một net đã xác định") }
            return
        }
        val cls = _uiState.value.document.pcb.rules.classForNet(netName)
        val via = Via(
            id = "VIA_${System.nanoTime()}",
            netName = netName,
            xNm = xNm,
            yNm = yNm,
            diameterNm = cls.viaDiameterNm,
            drillNm = cls.viaDrillNm
        )
        applyCommand(context, "Place Via ($netName)") { doc ->
            doc.copy(pcb = doc.pcb.copy(vias = doc.pcb.vias + via))
        }
    }

    fun toggleBottomGndPour(context: Context) {
        cycleGroundPourMode(context)
    }

    fun cycleGroundPourMode(context: Context) {
        val nextMode = PcbAutoRouterUseCase.cycleGroundPourMode(_uiState.value.document.pcb).second
        applyCommand(context, "🛡️ Phủ Đồng Chống Nhiễu GND: ${nextMode.labelVi}") { doc ->
            val updated = PcbAutoRouterUseCase.applyGroundPourMode(doc.pcb, nextMode)
            doc.copy(pcb = updated)
        }
    }

    fun toggleGroundViaStitching(context: Context) {
        val alreadyStitched = PcbAutoRouterUseCase.hasGroundViaStitching(_uiState.value.document.pcb)
        if (alreadyStitched) {
            applyCommand(context, "⚡ Đã gỡ hàng Via Khâu GND chống nhiễu") { doc ->
                doc.copy(pcb = PcbAutoRouterUseCase.removeGroundViaStitching(doc.pcb))
            }
        } else {
            val preview = PcbAutoRouterUseCase.addGroundViaStitching(_uiState.value.document.pcb)
            val count = preview.vias.count { it.id.startsWith("VIA_STITCH_") }
            applyCommand(context, "⚡ Đã khâu $count Via GND chống nhiễu (Faraday Shielding)") { doc ->
                doc.copy(pcb = PcbAutoRouterUseCase.addGroundViaStitching(doc.pcb))
            }
        }
    }

    fun alignBoardLayoutNeatly(context: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyDrcOrExport = true, statusBanner = "📐 Đang căn hàng thẳng lối & chống chồng lấn linh kiện...") }
            val curDoc = _uiState.value.document
            val (nextDoc, drc) = withContext(Dispatchers.Default) {
                val alignedPcb = PcbAutoRouterUseCase.alignFootprintsNeatly(curDoc.pcb)
                val hadTracks = curDoc.pcb.tracks.isNotEmpty()
                val prevMode = PcbAutoRouterUseCase.currentGroundPourMode(curDoc.pcb)
                val hadStitch = PcbAutoRouterUseCase.hasGroundViaStitching(curDoc.pcb)
                val isSingleLayer = hadTracks && curDoc.pcb.tracks.none { it.layer == LayerId.B_CU } && curDoc.pcb.vias.isEmpty()

                val finalPcb = if (hadTracks) {
                    val routed = PcbAutoRouterUseCase.executeCompactAutoRoute(
                        pcb = alignedPcb.copy(tracks = emptyList(), vias = emptyList(), teardrops = emptyList()),
                        includeGndPour = prevMode != PcbAutoRouterUseCase.GroundPourMode.OFF && !isSingleLayer,
                        singleLayerOnly = isSingleLayer,
                        repackPlacement = false
                    )
                    val withMode = if (!isSingleLayer && prevMode != PcbAutoRouterUseCase.GroundPourMode.OFF) {
                        PcbAutoRouterUseCase.applyGroundPourMode(routed, prevMode)
                    } else {
                        routed
                    }
                    val withStitch = if (!isSingleLayer && hadStitch && !PcbAutoRouterUseCase.hasGroundViaStitching(withMode)) {
                        PcbAutoRouterUseCase.addGroundViaStitching(withMode)
                    } else {
                        withMode
                    }
                    withStitch.copy(teardrops = PcbTeardropGenerator.generate(withStitch))
                } else {
                    alignedPcb
                }
                val rep = PcbDrcEngine.analyze(finalPcb)
                curDoc.copy(pcb = finalPcb.copy(drcMarkers = rep.markers)) to rep
            }
            val recorded = history.execute(curDoc, FunctionalCadCommand("Align PCB Layout Neatly") { nextDoc })
            withContext(Dispatchers.IO) {
                ProjectRepository.saveToFile(repoDir(context), recorded)
            }
            val b = recorded.pcb.boardOutline.boundsNm()
            _uiState.update {
                it.copy(
                    document = recorded,
                    drcReport = drc,
                    isBusyDrcOrExport = false,
                    canUndo = history.canUndo,
                    canRedo = history.canRedo,
                    statusBanner = "✓ Đã căn gọn bo ${UnitsNm.toMm(b.widthNm).toInt()}×${UnitsNm.toMm(b.heightNm).toInt()}mm | ${recorded.pcb.tracks.size} Trk | ${recorded.pcb.vias.size} Via | DRC=${drc.errorCount} Err"
                )
            }
        }
    }

    /**
     * Cycles the footprint of the currently selected PCB footprint across THT / SMD candidates.
     */
    fun cycleSelectedFootprintPackage(context: Context) {
        val selId = _uiState.value.selectedFootprintIds.firstOrNull() ?: return
        val curDoc = _uiState.value.document
        val fp = curDoc.pcb.footprints.firstOrNull { it.id == selId } ?: return
        val sym = curDoc.schematic.symbols.firstOrNull { it.id == fp.symbolId } ?: return
        val candidates = FootprintLibrary.candidateFootprintsForType(sym.typeId).filterNotNull()
        if (candidates.size < 2) return
        val idx = candidates.indexOf(fp.footprintId)
        val nextFpId = candidates[(idx + 1) % candidates.size]

        applyCommand(context, "Switch ${fp.refDes} Footprint -> $nextFpId") { doc ->
            val updSch = doc.schematic.copy(
                symbols = doc.schematic.symbols.map { s ->
                    if (s.id == sym.id) s.copy(footprintId = nextFpId) else s
                }
            )
            val sync = SyncSchematicToPcbUseCase.execute(updSch, doc.pcb)
            doc.copy(schematic = updSch, pcb = sync.updatedPcb)
        }
    }

    /**
     * Switches all PCB-capable components on the board between Through-Hole (THT) and Surface-Mount (SMD),
     * then re-packs footprints compactly according to their new THT/SMD courtyards!
     */
    fun switchBoardPackageTechnology(
        context: Context,
        preferSmd: Boolean? = null,
        onComplete: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            val curDoc = _uiState.value.document
            val curSmdCount = curDoc.pcb.footprints.count { FootprintLibrary.isSmdFootprint(it.footprintId) }
            val targetSmd = preferSmd ?: (curSmdCount * 2 < curDoc.pcb.footprints.size.coerceAtLeast(1))
            val modeLabel = if (targetSmd) "SMD Nhỏ Gọn" else "THT Chân Cắm"

            _uiState.update {
                it.copy(isBusyDrcOrExport = true, statusBanner = "🔀 Đang chuyển đổi toàn bộ bo mạch sang Footprint $modeLabel...")
            }

            val updatedDoc = withContext(Dispatchers.Default) {
                val nextSch = curDoc.schematic.copy(
                    symbols = curDoc.schematic.symbols.map { sym ->
                        val def = ComponentLibrary.findDefinition(sym.typeId)
                        if (!def.isPcbCapable) sym
                        else sym.copy(footprintId = FootprintLibrary.preferredFootprintForMode(sym.typeId, targetSmd))
                    }
                )
                val freshSync = SyncSchematicToPcbUseCase.execute(
                    nextSch,
                    curDoc.pcb.copy(footprints = emptyList(), tracks = emptyList(), vias = emptyList(), zones = emptyList())
                )
                val packedPcb = PcbAutoRouterUseCase.compactPlaceFootprints(freshSync.updatedPcb)
                val drc = PcbDrcEngine.analyze(packedPcb)
                curDoc.copy(
                    schematic = nextSch,
                    pcb = packedPcb.copy(drcMarkers = drc.markers)
                ) to drc
            }

            val (finalDoc, drc) = updatedDoc
            val recordedDoc = history.execute(
                curDoc,
                FunctionalCadCommand("Switch Board to $modeLabel") { finalDoc }
            )
            withContext(Dispatchers.IO) {
                ProjectRepository.saveToFile(repoDir(context), recordedDoc)
            }
            val b = recordedDoc.pcb.boardOutline.boundsNm()
            _uiState.update {
                it.copy(
                    document = recordedDoc,
                    drcReport = drc,
                    isBusyDrcOrExport = false,
                    canUndo = history.canUndo,
                    canRedo = history.canRedo,
                    selectedFootprintIds = emptySet(),
                    selectedTrackIds = emptySet(),
                    selectedViaIds = emptySet(),
                    statusBanner = "✓ Đã chuyển sang $modeLabel (${UnitsNm.toMm(b.widthNm).toInt()}×${UnitsNm.toMm(b.heightNm).toInt()}mm) — Bấm '⚡ Đi 1 Lớp' hoặc '⚡ Đi 2 Lớp' để nối mạch!"
                )
            }
            onComplete?.invoke()
        }
    }

    fun autoRouteCompactPcb(
        context: Context,
        singleLayerOnly: Boolean = false,
        repackPlacement: Boolean = true,
        onSchematicChanged: ((CircuitState) -> Unit)? = null,
        onComplete: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            val modeDesc = if (singleLayerOnly) "1 Lớp Tinh Gọn (Jumper 0Ω + Teardrop)" else "2 Lớp + Phủ GND + Teardrop"
            _uiState.update { it.copy(isBusyDrcOrExport = true, statusBanner = "⚡ Đang xếp gọn linh kiện & đi mạch $modeDesc...") }
            val curDoc = _uiState.value.document

            val (computedDoc, insertedJumpers, drc) = withContext(Dispatchers.Default) {
                if (singleLayerOnly) {
                    val jRes = PcbSingleLayerJumperPlanner.executeSingleLayerWithJumpersAndTeardrops(
                        doc = curDoc,
                        repackPlacement = repackPlacement,
                        enableTeardrops = true
                    )
                    Triple(jRes.document, jRes.insertedJumpers, jRes.drcReport)
                } else {
                    val cleanSch = PcbSingleLayerJumperPlanner.stripAutoJumpersFromSchematic(curDoc.schematic)
                    val basePcb = if (cleanSch != curDoc.schematic || curDoc.pcb.footprints.any { it.isAutoJumper0R }) {
                        SyncSchematicToPcbUseCase.execute(
                            cleanSch,
                            curDoc.pcb.copy(
                                footprints = curDoc.pcb.footprints.filterNot { it.isAutoJumper0R },
                                tracks = emptyList(),
                                vias = emptyList(),
                                zones = emptyList(),
                                teardrops = emptyList()
                            ),
                            removeOrphanedFootprints = true
                        ).updatedPcb
                    } else {
                        curDoc.pcb
                    }
                    val routedBase = PcbAutoRouterUseCase.executeCompactAutoRoute(
                        pcb = basePcb,
                        includeGndPour = true,
                        singleLayerOnly = false,
                        repackPlacement = repackPlacement
                    )
                    val withTd = routedBase.copy(teardrops = PcbTeardropGenerator.generate(routedBase))
                    val rep = PcbDrcEngine.analyze(withTd)
                    val updDoc = curDoc.copy(
                        schematic = cleanSch,
                        pcb = withTd.copy(drcMarkers = rep.markers)
                    )
                    Triple(updDoc, emptyList(), rep)
                }
            }

            val schematicMutated = computedDoc.schematic != curDoc.schematic
            val nextDoc = history.execute(
                curDoc,
                FunctionalCadCommand("Compact Auto-Route ($modeDesc)") { computedDoc }
            )
            withContext(Dispatchers.IO) {
                ProjectRepository.saveToFile(repoDir(context), nextDoc)
            }
            val routedPcb = nextDoc.pcb
            val b = routedPcb.boardOutline.boundsNm()
            val jumperTag = if (insertedJumpers.isNotEmpty()) " | Jumper 0Ω: ${insertedJumpers.joinToString(",")}" else ""
            val tdTag = if (routedPcb.teardrops.isNotEmpty()) " | Teardrop=${routedPcb.teardrops.size}" else ""
            _uiState.update {
                it.copy(
                    document = nextDoc,
                    drcReport = drc,
                    isBusyDrcOrExport = false,
                    canUndo = history.canUndo,
                    canRedo = history.canRedo,
                    statusBanner = "✓ Bo ${UnitsNm.toMm(b.widthNm).toInt()}×${UnitsNm.toMm(b.heightNm).toInt()}mm | ${routedPcb.tracks.size} Trk | ${routedPcb.vias.size} Via$jumperTag$tdTag | Ratsnest=${drc.ratsnest.size} | DRC=${drc.errorCount} Err"
                )
            }
            if (schematicMutated) {
                onSchematicChanged?.invoke(ProjectRepository.toLegacyCircuitState(nextDoc))
            }
            onComplete?.invoke()
        }
    }

    fun toggleTeardrops(context: Context) {
        val hasTd = _uiState.value.document.pcb.teardrops.isNotEmpty()
        applyCommand(context, if (hasTd) "Tắt Pad Teardrops" else "Tạo Pad Teardrops (DRC-Safe)") { doc ->
            val nextTd = if (hasTd) emptyList() else PcbTeardropGenerator.generate(doc.pcb)
            doc.copy(pcb = doc.pcb.copy(teardrops = nextTd))
        }
    }

    fun attachCustom3dModelToFootprint(
        context: Context,
        filePath: String,
        targetFootprintId: String? = null
    ) {
        val curPcb = _uiState.value.document.pcb
        if (curPcb.footprints.isEmpty()) return
        val preferredTarget = targetFootprintId?.let { tid -> curPcb.footprints.firstOrNull { it.id == tid } }
            ?: _uiState.value.selectedFootprintIds.firstOrNull()?.let { sid -> curPcb.footprints.firstOrNull { it.id == sid } }
            ?: curPcb.footprints.firstOrNull {
                it.refDes.startsWith("U", ignoreCase = true) ||
                    it.refDes.startsWith("STM", ignoreCase = true) ||
                    it.refDes.startsWith("MCU", ignoreCase = true) ||
                    it.refDes.startsWith("REG", ignoreCase = true) ||
                    it.refDes.startsWith("Q", ignoreCase = true)
            }
            ?: curPcb.footprints.first()

        val fName = File(filePath).name
        applyCommand(context, "✓ Đã gắn 3D ($fName) vào ${preferredTarget.refDes} [${preferredTarget.footprintId}]") { doc ->
            doc.copy(
                pcb = doc.pcb.copy(
                    footprints = doc.pcb.footprints.map { fp ->
                        if (fp.id == preferredTarget.id) fp.copy(custom3dModelPath = filePath) else fp
                    }
                )
            )
        }
    }

    fun updateSelectedTrackWidth(context: Context, newWidthNm: Long) {
        val sel = _uiState.value.selectedTrackIds
        if (sel.isEmpty()) return
        applyCommand(context, "Update Track Width") { doc ->
            doc.copy(
                pcb = doc.pcb.copy(
                    tracks = doc.pcb.tracks.map { tr ->
                        if (tr.id in sel) tr.copy(widthNm = newWidthNm) else tr
                    }
                )
            )
        }
    }

    fun deleteSelectedPcbItems(context: Context) {
        val state = _uiState.value
        val selTr = state.selectedTrackIds
        val selVia = state.selectedViaIds
        val selFp = state.selectedFootprintIds
        if (selTr.isEmpty() && selVia.isEmpty() && selFp.isEmpty()) return

        applyCommand(context, "Delete Selected PCB Items") { doc ->
            doc.copy(
                pcb = doc.pcb.copy(
                    tracks = doc.pcb.tracks.filterNot { it.id in selTr },
                    vias = doc.pcb.vias.filterNot { it.id in selVia },
                    // Only delete footprints from PCB if orphaned or explicitly selected
                    footprints = doc.pcb.footprints.filterNot { it.id in selFp && it.isOrphanedFromSchematic }
                )
            )
        }
        setSelection()
    }

    fun undo(context: Context, onSchematicChanged: ((CircuitState) -> Unit)? = null) {
        val cur = _uiState.value.document
        val prev = history.undo(cur) ?: return
        _uiState.update {
            it.copy(
                document = prev,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                statusBanner = "↩ Hoàn tác"
            )
        }
        onSchematicChanged?.invoke(ProjectRepository.toLegacyCircuitState(prev))
        persistAndScheduleIncrementalDrc(context)
    }

    fun redo(context: Context, onSchematicChanged: ((CircuitState) -> Unit)? = null) {
        val cur = _uiState.value.document
        val next = history.redo(cur) ?: return
        _uiState.update {
            it.copy(
                document = next,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                statusBanner = "↪ Làm lại"
            )
        }
        onSchematicChanged?.invoke(ProjectRepository.toLegacyCircuitState(next))
        persistAndScheduleIncrementalDrc(context)
    }

    fun zoomToDrcMarker(marker: DrcMarker) {
        _uiState.update {
            it.copy(
                focusTargetNm = Triple(marker.xNm, marker.yNm, System.nanoTime()),
                statusBanner = "🔍 DRC [${marker.ruleCode}]: ${marker.message}"
            )
        }
    }

    fun runFullDrc(context: Context) {
        persistAndScheduleIncrementalDrc(context, announce = true)
    }

    fun setStatusBanner(message: String) {
        _uiState.update { it.copy(statusBanner = message) }
    }

    fun exportFabricationPackage(context: Context, allowWarnings: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyDrcOrExport = true, pendingWarningExportReport = null, statusBanner = "Đang kiểm tra Full DRC & xuất gói sản xuất...") }
            val doc = _uiState.value.document
            val res = withContext(Dispatchers.IO) {
                FabPackageExporter.exportToDeviceDownloads(context, doc, allowWarnings = allowWarnings)
            }
            when (res) {
                is FabExportResult.BlockedByDrcErrors -> {
                    _uiState.update {
                        it.copy(
                            isBusyDrcOrExport = false,
                            drcReport = res.drcReport,
                            statusBanner = "⛔ Chặn xuất file sản xuất: Phát hiện ${res.drcReport.errorCount} lỗi DRC! Hãy sửa hết lỗi đỏ trước."
                        )
                    }
                }
                is FabExportResult.RequiresWarningConfirmation -> {
                    _uiState.update {
                        it.copy(
                            isBusyDrcOrExport = false,
                            drcReport = res.drcReport,
                            pendingWarningExportReport = res.drcReport,
                            statusBanner = "⚠️ Có ${res.drcReport.warningCount} cảnh báo DRC — Xác nhận để tiếp tục xuất ZIP."
                        )
                    }
                }
                is FabExportResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusyDrcOrExport = false,
                            drcReport = res.drcReport,
                            pendingWarningExportReport = null,
                            statusBanner = "✓ Đã xuất gói sản xuất ZIP (${res.fileNames.size} files) tại: ${res.savedPath}"
                        )
                    }
                }
            }
        }
    }

    fun dismissWarningExportPrompt() {
        _uiState.update { it.copy(pendingWarningExportReport = null) }
    }

    private fun applyCommand(
        context: Context,
        description: String,
        transform: (ProjectDocument) -> ProjectDocument
    ) {
        val cur = _uiState.value.document
        val next = history.execute(cur, FunctionalCadCommand(description, transform))
        _uiState.update {
            it.copy(
                document = next,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                statusBanner = description
            )
        }
        persistAndScheduleIncrementalDrc(context)
    }

    private fun persistAndScheduleIncrementalDrc(context: Context, announce: Boolean = false) {
        drcJob?.cancel()
        val snapshotDoc = _uiState.value.document
        drcJob = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                ProjectRepository.saveToFile(repoDir(context), snapshotDoc)
            }
            if (snapshotDoc.pcb.initialized) {
                val report = withContext(Dispatchers.Default) {
                    PcbDrcEngine.analyze(snapshotDoc.pcb)
                }
                _uiState.update { state ->
                    val updatedDoc = state.document.copy(
                        pcb = state.document.pcb.copy(drcMarkers = report.markers)
                    )
                    state.copy(
                        document = updatedDoc,
                        drcReport = report,
                        statusBanner = if (announce) {
                            "DRC: ${report.errorCount} Errors, ${report.warningCount} Warnings, ${report.ratsnest.size} Airwires"
                        } else state.statusBanner
                    )
                }
            }
        }
    }
}
