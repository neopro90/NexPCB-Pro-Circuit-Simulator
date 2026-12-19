package com.nexpcb.pro.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexpcb.pro.data.CustomLibraryRepository
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.engine.CircuitRouter
import com.nexpcb.pro.engine.RoutedCircuitGeometry
import com.nexpcb.pro.engine.SolverDiagnostic
import com.nexpcb.pro.engine.SpiceSimulator
import com.nexpcb.pro.model.*
import com.nexpcb.pro.ui.components.CustomComponentWizardModal
import com.nexpcb.pro.ui.components.InstrumentsPanel
import com.nexpcb.pro.ui.components.Pcb3dView
import com.nexpcb.pro.ui.pcb.PcbEditorScreen
import com.nexpcb.pro.ui.schematic.SchematicCanvasLayer
import com.nexpcb.pro.ui.schematic.SchematicExportModal
import com.nexpcb.pro.ui.theme.*
import com.nexpcb.pro.util.PedLocalization
import com.nexpcb.pro.viewmodel.ProjectWorkspaceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import kotlin.math.abs

enum class WorkspaceMode {
    DRAWING,
    SIMULATOR,
    PCB_2D,
    PCB_3D
}

private data class SchematicSnapshot(
    val components: List<ComponentInstance>,
    val wires: List<WireConnection>
)

@Composable
fun WorkspaceScreen(
    projectName: String,
    onClose: () -> Unit,
    pcbViewModel: ProjectWorkspaceViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lang = PedLocalization.currentLanguage
    val pcbUiState by pcbViewModel.uiState.collectAsState()

    var workspaceMode by rememberSaveable { mutableStateOf(WorkspaceMode.DRAWING) }
    val components = remember { mutableStateListOf<ComponentInstance>() }
    val wires = remember { mutableStateListOf<WireConnection>() }

    var schematicRevision by remember { mutableStateOf(0) }
    var routedGeometry by remember { mutableStateOf(RoutedCircuitGeometry(emptyList(), emptyList(), emptyList(), emptyMap())) }

    var selectedCompId by remember { mutableStateOf<String?>(null) }
    var selectedWireId by remember { mutableStateOf<String?>(null) }
    var activeStartPin by remember { mutableStateOf<PinWorldAnchor?>(null) }

    var zoomScale by remember { mutableStateOf(1.0f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var canvasPixelSize by remember { mutableStateOf(IntSize(1920, 900)) }
    var gridStep by remember { mutableStateOf(20f) }

    var isSimRunning by remember { mutableStateOf(false) }
    var simulationHealth by remember { mutableStateOf("READY") } // READY, RUNNING, CONVERGED, NO_CONVERGENCE
    var simTimeSec by remember { mutableStateOf(0.0) }
    var simTick by remember { mutableStateOf(0L) }
    var motorAngle by remember { mutableStateOf(0f) }
    var activeTelemetry by remember { mutableStateOf<TelemetryData?>(null) }
    var blownComponentIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activeDiagnostic by remember { mutableStateOf<SolverDiagnostic?>(null) }

    val oscSamples = remember { mutableStateListOf<Float>() }
    var showInstruments by remember { mutableStateOf(false) }
    var showLibraryDrawer by remember { mutableStateOf(false) }
    var activeLibraryCategory by remember { mutableStateOf<ComponentCategory?>(null) }
    var showTemplateModal by remember { mutableStateOf(false) }
    var showExportModal by remember { mutableStateOf(false) }
    var showIpcWizard by remember { mutableStateOf(false) }
    var pendingIpc3dCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }

    var dragColliding by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("NexPCB Pro — Sẵn sàng thiết kế ($projectName)") }

    val undoStack = remember { mutableStateListOf<SchematicSnapshot>() }
    val redoStack = remember { mutableStateListOf<SchematicSnapshot>() }

    val connectedPinAddresses by remember(schematicRevision) {
        derivedStateOf {
            buildSet {
                wires.forEach { w ->
                    if (w.fromPinId.isNotBlank()) add("${w.fromCompId}.${w.fromPinId}")
                    if (w.toPinId.isNotBlank()) add("${w.toCompId}.${w.toPinId}")
                }
            }
        }
    }

    val selectedComp = components.firstOrNull { it.id == selectedCompId }
    val selectedWire = wires.firstOrNull { it.id == selectedWireId }

    fun pushUndoSnapshot() {
        undoStack.add(SchematicSnapshot(components.toList(), wires.toList()))
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun fitCircuitToViewport(targetComps: List<ComponentInstance> = components) {
        if (targetComps.isEmpty() || canvasPixelSize.width <= 0 || canvasPixelSize.height <= 0) {
            zoomScale = 1.0f
            panOffset = Offset.Zero
            return
        }
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        targetComps.forEach { c ->
            val b = CircuitRouter.getExpandedPlacementBox(c, SYMBOL_SCALE, pad = 42f)
            if (b.left < minX) minX = b.left
            if (b.right > maxX) maxX = b.right
            if (b.top < minY) minY = b.top
            if (b.bottom > maxY) maxY = b.bottom
        }
        val cw = (maxX - minX).coerceAtLeast(240f)
        val ch = (maxY - minY).coerceAtLeast(180f)
        val availW = (canvasPixelSize.width - 96f).coerceAtLeast(200f)
        val availH = (canvasPixelSize.height - 96f).coerceAtLeast(150f)
        val newZoom = minOf(availW / cw, availH / ch).coerceIn(0.45f, 1.35f)
        val midWorldX = (minX + maxX) * 0.5f
        val midWorldY = (minY + maxY) * 0.5f
        zoomScale = newZoom
        panOffset = Offset(
            canvasPixelSize.width * 0.5f - midWorldX * newZoom,
            canvasPixelSize.height * 0.5f - midWorldY * newZoom
        )
    }

    // Off-main-thread routing whenever schematicRevision changes
    LaunchedEffect(schematicRevision) {
        val compsSnap = components.toList()
        val wiresSnap = wires.toList()
        routedGeometry = withContext(Dispatchers.Default) {
            CircuitRouter.routeAllWires(compsSnap, wiresSnap)
        }
    }

    // Load project from persistent disk / template on entry
    LaunchedEffect(projectName) {
        isSimRunning = false
        simulationHealth = "READY"
        activeDiagnostic = null
        blownComponentIds = emptySet()
        oscSamples.clear()
        undoStack.clear()
        redoStack.clear()

        pcbViewModel.loadProject(context, projectName) { loadedState ->
            components.clear()
            components.addAll(loadedState.components)
            wires.clear()
            wires.addAll(loadedState.wires)
            schematicRevision++
            selectedCompId = null
            selectedWireId = null
            activeStartPin = null
            fitCircuitToViewport(loadedState.components)
            statusMessage = if (loadedState.components.isEmpty()) {
                "✨ Bản vẽ trống — mở Thư Viện LK để thêm linh kiện chuẩn!"
            } else {
                "✓ Đã mở '$projectName' (${loadedState.components.size} LK | ${loadedState.wires.size} Nets)"
            }
        }
    }

    // Re-fit once real canvasPixelSize is measured on initial layout
    var initialFitDone by remember(projectName) { mutableStateOf(false) }
    LaunchedEffect(canvasPixelSize, components.size) {
        if (!initialFitDone && canvasPixelSize.width > 100 && components.isNotEmpty()) {
            fitCircuitToViewport(components)
            initialFitDone = true
        }
    }

    // Debounced schematic sync to ViewModel + atomic disk persistence
    LaunchedEffect(projectName) {
        snapshotFlow { schematicRevision }
            .collectLatest { rev ->
                if (rev > 0) {
                    delay(500L)
                    pcbViewModel.syncSchematicStateFromCanvas(
                        context = context,
                        components = components.toList(),
                        wires = wires.toList()
                    )
                }
            }
    }

    // Off-main-thread native C++17 simulation loop (batched 4x0.25ms sub-steps, 12.5 Hz UI refresh -> zero idle/jank overhead!)
    val simStepDt = 0.00025 // 0.25 ms sub-step resolves 1.4 kHz NE555 PWM & 100 Hz Op-Amp cleanly
    LaunchedEffect(isSimRunning) {
        if (!isSimRunning) {
            withContext(Dispatchers.Default) {
                if (SpiceSimulator.nativeLoaded) SpiceSimulator.stopSimulation()
            }
            if (simulationHealth == "RUNNING") simulationHealth = "READY"
            return@LaunchedEffect
        }

        val compsSnap = components.toList()
        val hasMotor = compsSnap.any {
            it.def.typeId in setOf("MOTOR_DC", "MOTOR_3PH", "STEPPER_MOTOR", "SERVO_MOTOR")
        }
        val activePriorityTypes = setOf(
            "NE555", "OPAMP", "OPAMP_TL072", "OPAMP_LM741", "OPAMP_NE5532", "COMP_LM393",
            "MOTOR_DC", "MOTOR_3PH", "STEPPER_MOTOR", "SERVO_MOTOR",
            "REG_7805", "REG_LM317", "REG_AMS1117_3V3", "BUCK_LM2596", "BOOST_MT3608", "LED"
        )
        val railFallbackTypes = setOf("VCC", "VDC", "VAC", "VPULSE")
        oscSamples.clear()

        while (isSimRunning) {
            val probeTargetId = selectedCompId
                ?: compsSnap.firstOrNull { it.def.typeId in activePriorityTypes }?.id
                ?: compsSnap.firstOrNull { it.def.typeId in railFallbackTypes }?.id
                ?: compsSnap.firstOrNull()?.id

            val stepResult = withContext(Dispatchers.Default) {
                if (!SpiceSimulator.nativeLoaded) {
                    return@withContext null
                }
                val batchSamples = ArrayList<Float>(4)
                var converged = true
                var err = ""
                var lastTel: TelemetryData? = null
                for (sub in 0 until 4) {
                    SpiceSimulator.stepSimulation(simStepDt)
                    converged = SpiceSimulator.hasConverged()
                    if (!converged) {
                        err = SpiceSimulator.getLastError()
                        break
                    }
                    if (probeTargetId != null) {
                        val t = SpiceSimulator.getComponentTelemetry(probeTargetId)
                        lastTel = t
                        val sampleV = (t.values["Vout(V)"] ?: t.values["Vc(V)"] ?: t.values["VF(V)"]
                            ?: t.values["Vdc(V)"] ?: t.values["VR(V)"] ?: t.values.values.firstOrNull())?.toFloat()
                        if (sampleV != null) batchSamples.add(sampleV)
                    }
                }
                val tSec = SpiceSimulator.getSimTime()
                val allJson = if (converged) SpiceSimulator.getAllTelemetryJson() else "[]"
                val blownSet = mutableSetOf<String>()
                runCatching {
                    val arr = JSONArray(allJson)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val st = o.optString("status", "")
                        if (st == "BLOWN" || st == "OVERHEAT") {
                            blownSet.add(o.getString("id"))
                        }
                    }
                }
                SimTickResult(converged, err, tSec, lastTel, blownSet, batchSamples)
            }

            if (stepResult == null) {
                simulationHealth = "NO_CONVERGENCE"
                activeDiagnostic = SolverDiagnostic(
                    code = "NATIVE_MISSING",
                    title = "Chưa nạp bộ giải C++17",
                    cause = "Không tìm thấy thư viện libnexpcb_spice_engine.so.",
                    fix = "Cài đặt lại bản APK đúng kiến trúc CPU (arm64-v8a / x86_64)."
                )
                break
            }

            if (!stepResult.converged) {
                simulationHealth = "NO_CONVERGENCE"
                activeTelemetry = null
                activeDiagnostic = SolverDiagnostic(
                    code = "SIM_NO_CONVERGENCE",
                    title = "Solver không hội tụ",
                    cause = stepResult.error.ifBlank { "Newton-Raphson did not converge" },
                    fix = "Kiểm tra node hở, nguồn chập, GND và trị số linh kiện rồi chạy lại DRC."
                )
                statusMessage = "⛔ Lỗi hội tụ SPICE: ${stepResult.error}"
                break
            }

            simulationHealth = "CONVERGED"
            simTimeSec = stepResult.simTimeSec
            if (stepResult.blownIds.isNotEmpty()) {
                simTick++
            }
            activeTelemetry = stepResult.telemetry
            if (stepResult.blownIds != blownComponentIds) {
                blownComponentIds = stepResult.blownIds
                if (stepResult.blownIds.isNotEmpty()) {
                    statusMessage = "${PedLocalization.tr("blown_alert", lang)}: ${stepResult.blownIds.joinToString(", ")}"
                }
            }
            if (hasMotor) {
                motorAngle = (motorAngle + 28f) % 360f
            }

            if (stepResult.oscBatch.isNotEmpty()) {
                oscSamples.addAll(stepResult.oscBatch)
                while (oscSamples.size > 160) oscSamples.removeAt(0)
            }

            delay(80L)
        }
    }

    // Off-main-thread .HEX file picker for AVR MCUs
    val hexPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val comp = selectedComp
        if (uri != null && comp != null) {
            scope.launch {
                val (ok, msg) = withContext(Dispatchers.IO) {
                    val text = runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull() ?: return@withContext (false to "Không đọc được file .HEX")
                    SpiceSimulator.loadMcuHex(comp.id, text, comp.def.typeId)
                }
                statusMessage = if (ok) "✓ Đã nạp firmware .HEX vào ${comp.id}" else "⛔ Lỗi nạp .HEX: $msg"
            }
        }
    }

    // 3D model picker for IPC-7351 wizard
    val ipc3dPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val cb = pendingIpc3dCallback
        if (uri != null && cb != null) {
            scope.launch {
                val path = withContext(Dispatchers.IO) {
                    runCatching {
                        val outDir = File(context.filesDir, "models3d").apply { mkdirs() }
                        val dest = File(outDir, "custom_${System.currentTimeMillis()}.glb")
                        context.contentResolver.openInputStream(uri)?.use { inp ->
                            dest.outputStream().use { out -> inp.copyTo(out) }
                        }
                        dest.absolutePath
                    }.getOrNull()
                }
                if (path != null) cb(path)
                pendingIpc3dCallback = null
            }
        }
    }

    fun startSimulationAsync() {
        val compsSnap = components.toList()
        val wiresSnap = wires.toList()
        scope.launch {
            val (drc, netlist) = withContext(Dispatchers.Default) {
                val d = SpiceSimulator.runDrc(compsSnap, wiresSnap)
                val n = if (d.isValid) SpiceSimulator.compileCanvasNetlist(compsSnap, wiresSnap) else ""
                d to n
            }
            if (!drc.isValid) {
                activeDiagnostic = drc.diagnostics.firstOrNull() ?: SolverDiagnostic(
                    code = "DRC_ERROR",
                    title = "Lỗi kiểm tra mạch (DRC)",
                    cause = drc.errors.firstOrNull() ?: "Mạch không hợp lệ",
                    fix = "Khắc phục lỗi dây/chân/GND trước khi bấm Mô Phỏng."
                )
                statusMessage = "⛔ DRC chặn mô phỏng: ${drc.errors.firstOrNull()}"
                return@launch
            }
            activeDiagnostic = drc.diagnostics.firstOrNull { it.severity == "WARNING" }
            val loadedOk = withContext(Dispatchers.Default) {
                if (!SpiceSimulator.nativeLoaded) return@withContext false
                val ok = SpiceSimulator.loadNetlist(netlist)
                if (ok) SpiceSimulator.startSimulation()
                ok
            }
            if (!loadedOk) {
                val err = withContext(Dispatchers.Default) {
                    if (SpiceSimulator.nativeLoaded) SpiceSimulator.getLastError() else "Native solver not loaded"
                }
                simulationHealth = "NO_CONVERGENCE"
                activeDiagnostic = SolverDiagnostic(
                    code = "SIM_NO_CONVERGENCE",
                    title = "Solver không hội tụ",
                    cause = err,
                    fix = "Kiểm tra ngắn mạch, nguồn hoặc cấu trúc mạch."
                )
                isSimRunning = true
                workspaceMode = WorkspaceMode.SIMULATOR
                statusMessage = "⛔ Lỗi hội tụ SPICE: $err"
                return@launch
            }
            if (selectedCompId == null) {
                selectedCompId = compsSnap.firstOrNull {
                    it.def.typeId in setOf("VCC", "VDC", "NE555", "OPAMP", "LED", "MOTOR_DC")
                }?.id ?: compsSnap.firstOrNull()?.id
            }
            simulationHealth = "RUNNING"
            blownComponentIds = emptySet()
            isSimRunning = true
            workspaceMode = WorkspaceMode.SIMULATOR
            statusMessage = "▶ Đang mô phỏng C++17 MNA — chạm linh kiện để đo hoặc bật 📈 Đo"
        }
    }

    fun stopSimulation() {
        isSimRunning = false
        workspaceMode = WorkspaceMode.DRAWING
        activeTelemetry = null
        blownComponentIds = emptySet()
        simulationHealth = "READY"
        statusMessage = "⏹ Đã dừng mô phỏng — chế độ chỉnh sửa sơ đồ"
    }

    fun spawnComponent(def: ComponentDefinition) {
        if (workspaceMode != WorkspaceMode.DRAWING) {
            statusMessage = "🔒 Chuyển về chế độ sơ đồ (SCH) để thêm linh kiện"
            return
        }
        pushUndoSnapshot()
        var idx = 1
        val usedIds = components.map { it.id }.toSet()
        while ("${def.idPrefix}$idx" in usedIds) idx++
        val newId = "${def.idPrefix}$idx"

        val centerWorldX = (canvasPixelSize.width * 0.5f - panOffset.x) / zoomScale
        val centerWorldY = (canvasPixelSize.height * 0.5f - panOffset.y) / zoomScale
        val draft = ComponentInstance(
            id = newId,
            def = def,
            x = centerWorldX.coerceIn(140f, 2200f),
            y = centerWorldY.coerceIn(140f, 1200f)
        )
        val cleanPos = CircuitRouter.findNonOverlappingPosition(draft, components, gridStep = gridStep)
        val placed = draft.copy(x = cleanPos.x, y = cleanPos.y)
        components.add(placed)
        selectedCompId = placed.id
        selectedWireId = null
        activeStartPin = null
        schematicRevision++
        statusMessage = "✓ Đã đặt ${placed.id} (${def.displayName}) — tự động tránh chồng chéo"
    }

    fun connectPins(fromPin: PinWorldAnchor, toPin: PinWorldAnchor) {
        val check = CircuitRouter.validateWireEndpoints(
            fromCompId = fromPin.compId,
            fromPinId = fromPin.pinId,
            toCompId = toPin.compId,
            toPinId = toPin.pinId,
            components = components,
            existingWires = wires
        )
        if (!check.isValid) {
            statusMessage = "⛔ ${check.reason}"
            activeStartPin = null
            return
        }
        pushUndoSnapshot()
        var wIdx = wires.size + 1
        val usedWireIds = wires.map { it.id }.toSet()
        while ("W$wIdx" in usedWireIds) wIdx++
        val isGndWire = components.any {
            (it.id == fromPin.compId || it.id == toPin.compId) && it.def.typeId == "GND"
        }
        val netName = if (isGndWire) "GND" else "NET_${fromPin.compId}_${fromPin.pinId}"
        wires.add(
            WireConnection(
                id = "W$wIdx",
                fromCompId = fromPin.compId,
                toCompId = toPin.compId,
                netName = netName,
                fromPinId = fromPin.pinId,
                toPinId = toPin.pinId
            )
        )
        activeStartPin = null
        schematicRevision++
        statusMessage = "✓ Đã nối Net vuông góc 90° từ [${fromPin.address}] tới [${toPin.address}]"
    }

    fun openPcbMode(target: WorkspaceMode) {
        if (isSimRunning) stopSimulation()
        pcbViewModel.syncSchematicStateFromCanvas(context, components.toList(), wires.toList())
        pcbViewModel.updatePcbFromSchematic(context) {
            workspaceMode = target
            statusMessage = if (target == WorkspaceMode.PCB_2D) {
                "📐 PCB 2D Editor — đã đồng bộ ECO từ Schematic"
            } else {
                "🧊 OpenGL ES 3.0 3D PCB Viewer"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
    ) {
        // 1. ERGONOMIC, MODULAR TOP HEADER
        WorkspaceTopHeader(
            workspaceMode = workspaceMode,
            isSimRunning = isSimRunning,
            showLibraryDrawer = showLibraryDrawer,
            showInstruments = showInstruments,
            canUndo = undoStack.isNotEmpty() && workspaceMode == WorkspaceMode.DRAWING,
            canRedo = redoStack.isNotEmpty() && workspaceMode == WorkspaceMode.DRAWING,
            lang = lang,
            onToggleLibrary = {
                if (workspaceMode != WorkspaceMode.DRAWING) {
                    statusMessage = "🔒 Dừng mô phỏng / quay lại SCH để thêm linh kiện"
                } else {
                    showLibraryDrawer = !showLibraryDrawer
                }
            },
            onOpenTemplates = {
                if (isSimRunning) stopSimulation()
                showTemplateModal = true
            },
            onUndo = {
                if (undoStack.isNotEmpty() && workspaceMode == WorkspaceMode.DRAWING) {
                    redoStack.add(SchematicSnapshot(components.toList(), wires.toList()))
                    val prev = undoStack.removeAt(undoStack.lastIndex)
                    components.clear(); components.addAll(prev.components)
                    wires.clear(); wires.addAll(prev.wires)
                    selectedCompId = null; selectedWireId = null; activeStartPin = null
                    schematicRevision++
                    statusMessage = "↶ Đã hoàn tác"
                }
            },
            onRedo = {
                if (redoStack.isNotEmpty() && workspaceMode == WorkspaceMode.DRAWING) {
                    undoStack.add(SchematicSnapshot(components.toList(), wires.toList()))
                    val next = redoStack.removeAt(redoStack.lastIndex)
                    components.clear(); components.addAll(next.components)
                    wires.clear(); wires.addAll(next.wires)
                    selectedCompId = null; selectedWireId = null; activeStartPin = null
                    schematicRevision++
                    statusMessage = "↷ Đã làm lại"
                }
            },
            onZoomIn = { zoomScale = (zoomScale * 1.2f).coerceAtMost(2.8f) },
            onZoomOut = { zoomScale = (zoomScale / 1.2f).coerceAtLeast(0.35f) },
            onFit = { fitCircuitToViewport() },
            onCycleLang = {
                val nextLang = PedLocalization.cycleLanguage(context)
                statusMessage = "🌐 ${nextLang.displayName}"
            },
            onExport = { showExportModal = true },
            onTogglePcb2d = {
                if (workspaceMode == WorkspaceMode.PCB_2D) {
                    workspaceMode = WorkspaceMode.DRAWING
                    statusMessage = "✏️ Chế độ Sơ Đồ Nguyên Lý (Schematic)"
                } else {
                    openPcbMode(WorkspaceMode.PCB_2D)
                }
            },
            onTogglePcb3d = {
                if (workspaceMode == WorkspaceMode.PCB_3D) {
                    workspaceMode = WorkspaceMode.DRAWING
                    statusMessage = "✏️ Chế độ Sơ Đồ Nguyên Lý (Schematic)"
                } else if (pcbUiState.document.pcb.initialized) {
                    workspaceMode = WorkspaceMode.PCB_3D
                    statusMessage = "🧊 PCB 3D PBR Viewer (OpenGL ES 3.0) — kéo để xoay, chụm để zoom"
                } else {
                    openPcbMode(WorkspaceMode.PCB_3D)
                    statusMessage = "🧊 PCB 3D PBR Viewer (OpenGL ES 3.0) — kéo để xoay, chụm để zoom"
                }
            },
            onToggleScope = { showInstruments = !showInstruments },
            onToggleRun = {
                if (isSimRunning) stopSimulation() else startSimulationAsync()
            },
            onSave = {
                pcbViewModel.saveExplicitly(context, projectName, components.toList(), wires.toList()) { ok ->
                    statusMessage = PedLocalization.tr(if (ok) "saved_ok" else "save_failed", lang)
                }
            },
            onClose = {
                if (isSimRunning) stopSimulation()
                pcbViewModel.saveExplicitly(context, projectName, components.toList(), wires.toList())
                onClose()
            }
        )

        // 2. MAIN VIEWPORT CONTAINER (STRICT MODE ISOLATION — NO SHARED GRAPHICSLAYER!)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { canvasPixelSize = it }
        ) {
            when (workspaceMode) {
                WorkspaceMode.DRAWING, WorkspaceMode.SIMULATOR -> {
                    SchematicCanvasLayer(
                        components = components,
                        wires = wires,
                        routedGeometry = routedGeometry,
                        connectedPinAddresses = connectedPinAddresses,
                        selectedCompId = selectedCompId,
                        selectedWireId = selectedWireId,
                        activeStartPin = activeStartPin,
                        blownComponentIds = blownComponentIds,
                        isSimRunning = isSimRunning,
                        isEditable = workspaceMode == WorkspaceMode.DRAWING,
                        motorAngle = motorAngle,
                        simTick = if (blownComponentIds.isNotEmpty()) simTick else 0L,
                        gridStep = gridStep,
                        zoomScale = zoomScale,
                        panOffset = panOffset,
                        onTransformChange = { z, p -> zoomScale = z; panOffset = p },
                        onTapPin = { pin ->
                            val start = activeStartPin
                            if (start == null) {
                                activeStartPin = pin
                                selectedCompId = null
                                selectedWireId = null
                                statusMessage = "🔌 Chọn chân đích để nối từ [${pin.address}] (hoặc kéo trực tiếp)"
                            } else if (start.address == pin.address) {
                                activeStartPin = null
                                statusMessage = "Đã hủy chọn chân [${pin.address}]"
                            } else {
                                connectPins(start, pin)
                            }
                        },
                        onTapComponent = { comp ->
                            selectedCompId = comp.id
                            selectedWireId = null
                            activeStartPin = null
                            if (isSimRunning) {
                                scope.launch {
                                    val tel = withContext(Dispatchers.Default) {
                                        SpiceSimulator.getComponentTelemetry(comp.id)
                                    }
                                    activeTelemetry = tel
                                    statusMessage = "📊 Đo ${comp.id} (${comp.formattedLabel}): ${tel.status}"
                                }
                            } else {
                                statusMessage = "Đã chọn ${comp.id} (${comp.def.displayName})"
                            }
                        },
                        onTapWire = { wire ->
                            selectedWireId = wire.id
                            selectedCompId = null
                            activeStartPin = null
                            statusMessage = "Đã chọn Net [${wire.netName}]: ${wire.fromAddress} ↔ ${wire.toAddress}"
                        },
                        onTapEmpty = {
                            selectedCompId = null
                            selectedWireId = null
                            activeStartPin = null
                        },
                        onConnectWire = { a, b -> connectPins(a, b) },
                        onCommitComponentMove = { compId, nx, ny ->
                            val idx = components.indexOfFirst { it.id == compId }
                            if (idx >= 0) {
                                pushUndoSnapshot()
                                components[idx] = components[idx].copy(x = nx, y = ny)
                                schematicRevision++
                            }
                        },
                        onDragStatus = { col, msg ->
                            dragColliding = col
                            if (msg != null) statusMessage = msg
                        }
                    )

                    // Empty-canvas helpful prompt for brand-new blank projects
                    if (components.isEmpty() && workspaceMode == WorkspaceMode.DRAWING) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xD90F172A))
                                .border(1.dp, PrimaryCyan.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 24.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("⚡ $projectName", color = PrimaryCyan, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Bản vẽ nguyên lý trống — Chọn linh kiện chuẩn (${ComponentLibrary.totalComponentCount} LK) hoặc nạp Mạch Mẫu để bắt đầu.",
                                color = TextSub,
                                fontSize = 12.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(PrimaryDim)
                                        .clickable { showLibraryDrawer = true }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("📦 ${PedLocalization.tr("all_parts", lang)}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BgCard)
                                        .border(1.dp, PrimaryCyan, RoundedCornerShape(8.dp))
                                        .clickable { showTemplateModal = true }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("📚 ${PedLocalization.tr("templates", lang)}", color = PrimaryCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // DOCKED NON-OVERLAPPING DIAGNOSTIC BANNER (always ABOVE canvas, NEVER covers telemetry HUD!)
                    activeDiagnostic?.let { diag ->
                        DockedDiagnosticBanner(
                            diagnostic = diag,
                            onDismiss = { activeDiagnostic = null },
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp, start = 12.dp, end = 12.dp)
                        )
                    }

                    // PROPERTY PANEL HUD (bottom-left, cleanly docked above footer)
                    if (workspaceMode == WorkspaceMode.DRAWING) {
                        if (selectedComp != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 12.dp, bottom = 10.dp)
                            ) {
                                PropertyPanel(
                                    comp = selectedComp,
                                    onUpdate = { updated ->
                                        val idx = components.indexOfFirst { it.id == updated.id }
                                        if (idx >= 0) {
                                            pushUndoSnapshot()
                                            components[idx] = updated
                                            schematicRevision++
                                        }
                                    },
                                    onRotate = {
                                        val idx = components.indexOfFirst { it.id == selectedComp.id }
                                        if (idx >= 0) {
                                            pushUndoSnapshot()
                                            components[idx] = CircuitRouter.rotateSafely90(components[idx], components)
                                            schematicRevision++
                                            statusMessage = "↻ Đã xoay ${selectedComp.id} 90° (tự tránh chồng chéo)"
                                        }
                                    },
                                    onDelete = {
                                        pushUndoSnapshot()
                                        val delId = selectedComp.id
                                        components.removeAll { it.id == delId }
                                        wires.removeAll { it.fromCompId == delId || it.toCompId == delId }
                                        selectedCompId = null
                                        schematicRevision++
                                        statusMessage = "🗑 Đã xóa $delId và các dây liên quan"
                                    },
                                    onClose = { selectedCompId = null },
                                    onPickHex = if (SpiceSimulator.supportsAvrFirmware(selectedComp.def.typeId)) {
                                        { hexPickerLauncher.launch(arrayOf("*/*")) }
                                    } else null,
                                    onLoadSampleHex = if (SpiceSimulator.supportsAvrFirmware(selectedComp.def.typeId)) {
                                        {
                                            scope.launch {
                                                val (ok, msg) = withContext(Dispatchers.Default) {
                                                    SpiceSimulator.loadMcuHex(selectedComp.id, SpiceSimulator.SAMPLE_AVR_BLINK_HEX, selectedComp.def.typeId)
                                                }
                                                statusMessage = if (ok) "⚡ Đã nạp AVR Blink .HEX vào ${selectedComp.id}" else "⛔ $msg"
                                            }
                                        }
                                    } else null
                                )
                            }
                        } else if (selectedWire != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 12.dp, bottom = 10.dp)
                            ) {
                                WirePropertyHUD(
                                    wire = selectedWire,
                                    onDelete = {
                                        pushUndoSnapshot()
                                        wires.removeAll { it.id == selectedWire.id }
                                        selectedWireId = null
                                        schematicRevision++
                                        statusMessage = "🗑 Đã xóa dây ${selectedWire.id}"
                                    },
                                    onClose = { selectedWireId = null }
                                )
                            }
                        }
                    }

                    // SIMULATION TELEMETRY HUD (bottom-right)
                    WorkspaceSimulationOverlay(
                        isSimRunning = isSimRunning,
                        simulationInvalid = simulationHealth == "NO_CONVERGENCE",
                        telemetry = activeTelemetry,
                        selectedComponent = selectedComp
                    )

                    // OSCILLOSCOPE / DMM / LOGIC ANALYZER (top-right)
                    if (showInstruments) {
                        InstrumentsPanel(
                            telemetry = activeTelemetry,
                            samples = oscSamples.toList(),
                            simTimeSec = simTimeSec,
                            sampleDtSec = simStepDt,
                            onClose = { showInstruments = false },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 12.dp)
                        )
                    }

                    // COMPONENT LIBRARY DRAWER (10 Categories, 223 Standard Components + Search + IPC-7351 Wizard)
                    if (showLibraryDrawer) {
                        ComponentLibraryDrawer(
                            activeCategory = activeLibraryCategory,
                            lang = lang,
                            onSelectCategory = { activeLibraryCategory = it },
                            onPickComponent = { def ->
                                spawnComponent(def)
                                showLibraryDrawer = false
                            },
                            onOpenIpcWizard = {
                                showLibraryDrawer = false
                                showIpcWizard = true
                            },
                            onClose = { showLibraryDrawer = false },
                            modifier = Modifier.align(Alignment.CenterStart)
                        )
                    }
                }

                WorkspaceMode.PCB_2D -> {
                    PcbEditorScreen(
                        viewModel = pcbViewModel,
                        onOpen3dViewer = { workspaceMode = WorkspaceMode.PCB_3D },
                        onOpenIpcWizard = { showIpcWizard = true },
                        onSchematicChanged = { updatedCircuit ->
                            components.clear(); components.addAll(updatedCircuit.components)
                            wires.clear(); wires.addAll(updatedCircuit.wires)
                            schematicRevision++
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                WorkspaceMode.PCB_3D -> {
                    Pcb3dView(
                        pcb = pcbUiState.document.pcb,
                        onBackTo2dEditor = { workspaceMode = WorkspaceMode.PCB_2D },
                        onAttachCustom3dModel = { filePath ->
                            val targetFp = pcbUiState.selectedFootprintIds.firstOrNull()
                                ?: pcbUiState.document.pcb.footprints.firstOrNull()?.id
                            if (targetFp != null) {
                                pcbViewModel.attachCustom3dModelToFootprint(context, targetFp, filePath)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // MODALS (always render cleanly above all modes!)
            if (showExportModal) {
                SchematicExportModal(
                    projectName = projectName,
                    components = components.toList(),
                    wires = wires.toList(),
                    onDismiss = { showExportModal = false },
                    onStatus = { statusMessage = it }
                )
            }

            if (showTemplateModal) {
                TemplateLibraryModal(
                    onDismiss = { showTemplateModal = false },
                    onLoadTemplate = { template ->
                        pushUndoSnapshot()
                        val built = ComponentLibrary.buildTemplateCircuit(template.id, projectName)
                        components.clear(); components.addAll(built.components)
                        wires.clear(); wires.addAll(built.wires)
                        selectedCompId = null; selectedWireId = null; activeStartPin = null
                        activeDiagnostic = null
                        schematicRevision++
                        showTemplateModal = false
                        fitCircuitToViewport(built.components)
                        statusMessage = "✓ Đã nạp mạch mẫu: ${template.title} (${built.components.size} LK)"
                    }
                )
            }

            if (showIpcWizard) {
                CustomComponentWizardModal(
                    onDismiss = { showIpcWizard = false },
                    onComponentCreatedAndPlace = { entry ->
                        scope.launch {
                            withContext(Dispatchers.IO) { CustomLibraryRepository.saveEntry(context, entry) }
                            val fpDef = com.nexpcb.pro.domain.footprint.Ipc7351FootprintGenerator.generate(entry.ipcRecipe)
                            FootprintLibrary.registerCustomFootprint(fpDef, entry.typeId)
                            val compDef = entry.buildComponentDefinition()
                            ComponentLibrary.registerCustomComponent(compDef)
                            showIpcWizard = false
                            if (workspaceMode == WorkspaceMode.DRAWING) {
                                spawnComponent(compDef)
                            } else {
                                statusMessage = "✓ Đã lưu linh kiện IPC-7351: ${entry.displayName}"
                            }
                        }
                    },
                    onPick3dFileRequest = { cb ->
                        pendingIpc3dCallback = cb
                        ipc3dPickerLauncher.launch(arrayOf("*/*"))
                    }
                )
            }
        }

        // 3. CLEAN FOOTER BAR
        WorkspaceFooter(
            statusMessage = statusMessage,
            colliding = dragColliding,
            pinSelected = activeStartPin != null,
            isSimRunning = isSimRunning,
            simulationInvalid = simulationHealth == "NO_CONVERGENCE",
            solverLabel = "C++17 MNA",
            componentCount = components.size,
            wireCount = wires.size,
            simTimeScaleNote = if (isSimRunning) "dt=0.25ms (1/80× RT)" else ""
        )
    }

    // Hardware / gesture Back closes open overlays first, then returns cleanly to Dashboard with atomic save!
    BackHandler {
        when {
            showExportModal -> showExportModal = false
            showTemplateModal -> showTemplateModal = false
            showIpcWizard -> showIpcWizard = false
            showLibraryDrawer -> showLibraryDrawer = false
            workspaceMode == WorkspaceMode.PCB_3D -> {
                workspaceMode = WorkspaceMode.PCB_2D
                statusMessage = "📐 PCB 2D Editor"
            }
            workspaceMode == WorkspaceMode.PCB_2D -> {
                workspaceMode = WorkspaceMode.DRAWING
                statusMessage = "✏️ Chế độ Sơ Đồ Nguyên Lý (Schematic)"
            }
            else -> {
                if (isSimRunning) stopSimulation()
                pcbViewModel.saveExplicitly(context, projectName, components.toList(), wires.toList())
                onClose()
            }
        }
    }
}

private data class SimTickResult(
    val converged: Boolean,
    val error: String,
    val simTimeSec: Double,
    val telemetry: TelemetryData?,
    val blownIds: Set<String>,
    val oscBatch: List<Float> = emptyList()
)

@Composable
private fun WorkspaceTopHeader(
    workspaceMode: WorkspaceMode,
    isSimRunning: Boolean,
    showLibraryDrawer: Boolean,
    showInstruments: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    lang: com.nexpcb.pro.util.PedLanguage,
    onToggleLibrary: () -> Unit,
    onOpenTemplates: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onFit: () -> Unit,
    onCycleLang: () -> Unit,
    onExport: () -> Unit,
    onTogglePcb2d: () -> Unit,
    onTogglePcb3d: () -> Unit,
    onToggleScope: () -> Unit,
    onToggleRun: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .background(Color(0xFF0A0F1C))
            .border(1.dp, Color(0xFF1E293B))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Scrollable core toolbar cluster
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            HeaderButton("📦 ${PedLocalization.tr("all_parts", lang)}", showLibraryDrawer, PrimaryCyan, onToggleLibrary, "Parts Library")
            HeaderButton("📚 ${PedLocalization.tr("templates", lang)}", false, Color(0xFFA855F7), onOpenTemplates, "Circuit Templates")

            HeaderButton("↶", false, if (canUndo) PrimaryCyan else TextDim, onUndo, "Undo")
            HeaderButton("↷", false, if (canRedo) PrimaryCyan else TextDim, onRedo, "Redo")

            HeaderButton("−", false, Color.White, onZoomOut, "Zoom Out")
            HeaderButton(PedLocalization.tr("fit", lang), false, PrimaryCyan, onFit, "Fit to Screen")
            HeaderButton("+", false, Color.White, onZoomIn, "Zoom In")

            HeaderButton("🌐 ${lang.code}", false, PrimaryCyan, onCycleLang, "Language")
            HeaderButton("📤 ${PedLocalization.tr("export", lang)}", false, Color(0xFF0284C7), onExport, "Export", filled = true)

            HeaderButton(
                label = if (workspaceMode == WorkspaceMode.PCB_2D) "✏️ ${PedLocalization.tr("sch", lang)}" else "📐 ${PedLocalization.tr("pcb", lang)}",
                active = workspaceMode == WorkspaceMode.PCB_2D,
                accent = AccentAmber,
                onClick = onTogglePcb2d,
                contentDesc = "Toggle PCB 2D"
            )
            HeaderButton(
                label = "🧊 ${PedLocalization.tr("view3d", lang)}",
                active = workspaceMode == WorkspaceMode.PCB_3D,
                accent = PrimaryCyan,
                onClick = onTogglePcb3d,
                contentDesc = "Toggle PCB 3D"
            )
            HeaderButton(
                label = "📈 ${PedLocalization.tr("scope", lang)}",
                active = showInstruments,
                accent = AccentGreen,
                onClick = onToggleScope,
                contentDesc = "Oscilloscope"
            )
        }

        // Fixed right action cluster: RUN/STOP + SAVE + CLOSE (NEVER clipped on any screen width!)
        HeaderButton(
            label = if (isSimRunning) PedLocalization.tr("stop", lang) else PedLocalization.tr("run", lang),
            active = true,
            accent = if (isSimRunning) AccentRed else AccentGreen,
            onClick = onToggleRun,
            contentDesc = if (isSimRunning) "Stop Simulation" else "Run Simulation",
            filled = true
        )
        HeaderButton("💾", false, AccentGreen, onSave, "Save Project")
        HeaderButton("✕", false, AccentRed, onClose, "Close Workspace")
    }
}

@Composable
private fun HeaderButton(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    contentDesc: String,
    filled: Boolean = false
) {
    val bg = when {
        filled -> accent
        active -> accent.copy(alpha = 0.28f)
        else -> BgCard
    }
    val fg = if (filled) Color.White else if (active) accent else TextMain
    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .border(1.dp, if (active || filled) accent else BorderSubtle, RoundedCornerShape(7.dp))
            .semantics { contentDescription = contentDesc }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun DockedDiagnosticBanner(
    diagnostic: SolverDiagnostic,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (diagnostic.severity == "WARNING") AccentAmber else AccentRed
    Row(
        modifier = modifier
            .widthIn(max = 520.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xF5111827))
            .border(1.4.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "${if (diagnostic.severity == "WARNING") "⚠" else "⛔"} ${diagnostic.code}: ${diagnostic.title}",
                color = borderColor,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Text(text = diagnostic.cause, color = TextMain, fontSize = 11.sp)
            Text(text = "→ ${diagnostic.fix}", color = AccentAmber, fontSize = 10.5.sp)
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF1E293B))
                .semantics { contentDescription = "Dismiss Diagnostic" }
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Text("✕", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ComponentLibraryDrawer(
    activeCategory: ComponentCategory?,
    lang: com.nexpcb.pro.util.PedLanguage,
    onSelectCategory: (ComponentCategory?) -> Unit,
    onPickComponent: (ComponentDefinition) -> Unit,
    onOpenIpcWizard: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    val allComponents = remember(activeCategory, ComponentLibrary.customComponents.size) {
        if (activeCategory == null) {
            ComponentCategory.entries.flatMap { ComponentLibrary.getComponentsForCategory(it) }
        } else {
            ComponentLibrary.getComponentsForCategory(activeCategory)
        }
    }
    val filtered = remember(allComponents, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) allComponents
        else allComponents.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.typeId.contains(q, ignoreCase = true) ||
                it.defaultValue.contains(q, ignoreCase = true)
        }
    }

    Column(
        modifier = modifier
            .width(420.dp)
            .fillMaxHeight()
            .background(Color(0xFA0B1120))
            .border(1.2.dp, PrimaryCyan.copy(alpha = 0.7f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "📦 ${PedLocalization.tr("all_parts", lang)} (${allComponents.size} LK chuẩn)",
                color = PrimaryCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF14532D))
                        .clickable(onClick = onOpenIpcWizard)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+ IPC-7351", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1E293B))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✕", color = AccentRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Search input
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF030712))
                .border(1.dp, BorderSubtle, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (searchQuery.isEmpty()) {
                Text("🔍 Tìm linh kiện (vd: TP4056, IRLZ44N, OLED, MAX485, NE555...)", color = TextDim, fontSize = 11.sp)
            }
            BasicTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(PrimaryCyan),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Category pills (10 categories + All)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CategoryPill("Tất cả", activeCategory == null) { onSelectCategory(null) }
            ComponentCategory.entries.forEach { cat ->
                CategoryPill("${cat.icon} ${PedLocalization.categoryLabel(cat, lang)}", activeCategory == cat) {
                    onSelectCategory(cat)
                }
            }
        }

        // 2-Column Component Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(filtered, key = { it.typeId }) { def ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(BgCard)
                        .border(0.9.dp, BorderSubtle, RoundedCornerShape(8.dp))
                        .clickable { onPickComponent(def) }
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${def.icon} ${def.typeId}", color = PrimaryCyan, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("${def.pins.size}P", color = TextDim, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                    Text(def.displayName, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(def.defaultValue, color = AccentAmber, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun CategoryPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) PrimaryCyan else Color(0xFF1E293B))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFF060B14) else TextMain,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun TemplateLibraryModal(
    onDismiss: () -> Unit,
    onLoadTemplate: (LabTemplate) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD9000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .heightIn(max = 440.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BgCard)
                .border(1.2.dp, PrimaryCyan, RoundedCornerShape(12.dp))
                .clickable(enabled = false) {}
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "📚 THƯ VIỆN MẠCH MẪU ĐÃ KIỂM ĐỊNH (${ComponentLibrary.labTemplates.size} Mạch)",
                    color = PrimaryCyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✕", color = AccentRed, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ComponentLibrary.labTemplates, key = { it.id }) { tpl ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0A1020))
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                            .clickable { onLoadTemplate(tpl) }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(tpl.title, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(tpl.category, color = AccentAmber, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                        Text(tpl.subtitle, color = PrimaryCyan, fontSize = 11.sp)
                        Text(tpl.aiDiagnosis, color = TextSub, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}
