package com.nexpcb.pro.ui.components

import android.net.Uri
import android.opengl.GLSurfaceView
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nexpcb.pro.domain.model.PcbDocument
import com.nexpcb.pro.domain.model.UnitsNm
import com.nexpcb.pro.ui.gl3d.Model3dLoader
import com.nexpcb.pro.ui.gl3d.PcbGl3dRenderer
import com.nexpcb.pro.ui.gl3d.PcbGl3dSceneBuilder
import com.nexpcb.pro.ui.theme.AccentAmber
import com.nexpcb.pro.ui.theme.PrimaryCyan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max

/**
 * Hardware-Accelerated OpenGL ES 3.0 Cook-Torrance PBR 3D PCB Viewer + Direct Manufacturer 3D Importer (.glb / .gltf / .obj / .stl).
 * Strictly driven by canonical PcbDocument (Long nm): BoardOutline, CopperZone, TeardropFillet, TrackSegment, Via, Pad, and 3D Packages.
 */
@Composable
fun Pcb3dView(
    pcb: PcbDocument,
    onBackTo2dEditor: (() -> Unit)? = null,
    onAttachCustom3dModel: ((filePath: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var yawDeg by remember { mutableStateOf(-28f) }
    var pitchDeg by remember { mutableStateOf(54f) }
    var zoom3d by remember { mutableStateOf(1.10f) }
    var maskIndex by remember { mutableStateOf(0) }
    var showGenericBodies by remember { mutableStateOf(true) }
    var showLabels by remember { mutableStateOf(true) }
    var importBanner by remember { mutableStateOf<String?>(null) }
    var mvpSyncTick by remember { mutableStateOf(0) }

    val maskColors = remember {
        listOf(
            "Solder Xanh Lá" to Color(0xFF0B4627),
            "Đen Nhám" to Color(0xFF141820),
            "Xanh Dương" to Color(0xFF172F6E),
            "Đỏ" to Color(0xFF6B1818)
        )
    }
    val textMeasurer = rememberTextMeasurer()

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && onAttachCustom3dModel != null) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    runCatching {
                        val rawName = queryDisplayName(context.contentResolver, uri) ?: "model_${System.currentTimeMillis()}.glb"
                        val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val outDir = File(context.filesDir, "models3d").apply { mkdirs() }
                        val dest = File(outDir, safeName)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val buf = ByteArray(8192)
                            var total = 0L
                            dest.outputStream().use { out ->
                                while (true) {
                                    val r = input.read(buf)
                                    if (r <= 0) break
                                    total += r
                                    if (total > Model3dLoader.MAX_FILE_BYTES) {
                                        throw IllegalArgumentException("3D file exceeds 16 MB limit")
                                    }
                                    out.write(buf, 0, r)
                                }
                            }
                        }
                        val parsed = Model3dLoader.loadFromFile(dest)
                        if (parsed != null) dest to parsed else null
                    }.getOrNull()
                }
                if (copied != null) {
                    val (destFile, mesh) = copied
                    onAttachCustom3dModel(destFile.absolutePath)
                    importBanner = "✓ Đã nạp ${mesh.formatName} (${destFile.name}, ${mesh.triangleCount} tam giác PBR)"
                } else {
                    importBanner = "⛔ Định dạng 3D không hợp lệ — Hỗ trợ .glb, .gltf, .obj, .stl"
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06090F))
            .testTag("pcb_3d_viewer")
    ) {
        if (!pcb.initialized) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Chưa khởi tạo tài liệu PCB cho dự án này.",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                if (onBackTo2dEditor != null) {
                    Text(
                        text = "📐 Mở PCB 2D Editor & Đồng bộ từ Schematic",
                        color = Color(0xFF06090F),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(PrimaryCyan)
                            .clickable(onClick = onBackTo2dEditor)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
            return@Box
        }

        val bounds = pcb.boardOutline.boundsNm()
        val boardWMm = max(10.0, UnitsNm.toMm(bounds.widthNm)).toFloat()
        val boardHMm = max(10.0, UnitsNm.toMm(bounds.heightNm)).toFloat()
        val thicknessMm = max(0.8, UnitsNm.toMm(pcb.layerStack.boardThicknessNm)).toFloat()

        val activeMaskColor = maskColors[maskIndex].second
        val sceneState by produceState<com.nexpcb.pro.ui.gl3d.BuiltPcbScene3d?>(
            initialValue = null,
            key1 = pcb,
            key2 = maskIndex,
            key3 = showGenericBodies
        ) {
            value = withContext(Dispatchers.Default) {
                PcbGl3dSceneBuilder.buildScene(
                    pcb = pcb,
                    solderMaskColor = activeMaskColor,
                    showBodies = showGenericBodies
                )
            }
        }
        val scene = sceneState
        if (scene == null) {
            Text(
                text = "⏳ Đang dựng mô hình 3D PBR...",
                color = PrimaryCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
            return@Box
        }

        val renderer = remember { PcbGl3dRenderer() }
        var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }

        LaunchedEffect(scene) {
            renderer.updateScene(scene)
            glViewRef?.requestRender()
            delay(50)
            glViewRef?.requestRender()
            mvpSyncTick++
            delay(120)
            glViewRef?.requestRender()
            mvpSyncTick++
        }

        LaunchedEffect(yawDeg, pitchDeg, zoom3d) {
            renderer.yawDeg = yawDeg
            renderer.pitchDeg = pitchDeg
            renderer.zoomFactor = zoom3d
            glViewRef?.requestRender()
            delay(24)
            mvpSyncTick++
        }

        DisposableEffect(Unit) {
            onDispose {
                glViewRef?.onPause()
            }
        }

        // 1. Hardware OpenGL ES 3.0 Surface — RENDERMODE_WHEN_DIRTY eliminates idle GPU jank
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                    preserveEGLContextOnPause = true
                    renderer.yawDeg = yawDeg
                    renderer.pitchDeg = pitchDeg
                    renderer.zoomFactor = zoom3d
                    renderer.updateScene(scene)
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    glViewRef = this
                }
            },
            update = { view ->
                renderer.yawDeg = yawDeg
                renderer.pitchDeg = pitchDeg
                renderer.zoomFactor = zoom3d
                view.requestRender()
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Unified Transform + Orbit Gesture + Synchronized MVP 3D Labels
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (zoom != 1f) {
                            zoom3d = (zoom3d * zoom).coerceIn(0.45f, 3.5f)
                        }
                        if (pan != Offset.Zero) {
                            yawDeg = (yawDeg + pan.x * 0.36f) % 360f
                            pitchDeg = (pitchDeg + pan.y * 0.30f).coerceIn(10f, 85f)
                        }
                    }
                }
        ) {
            // Read mvpSyncTick + camera state so Compose invalidates this overlay in lockstep with GL MVP
            @Suppress("UNUSED_VARIABLE")
            val syncRead = mvpSyncTick + yawDeg.toInt() + pitchDeg.toInt() + (zoom3d * 100f).toInt()

            for (lbl in scene.labels) {
                if (!showLabels && !lbl.isSmdMarking) continue
                val screenPt = renderer.projectWorldToScreen(lbl.xMm, lbl.yMm, lbl.zMm) ?: continue

                if (lbl.isSmdMarking) {
                    val m = textMeasurer.measure(
                        text = lbl.text,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 6.2.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                    drawRoundRect(
                        color = Color(0xB8090D16),
                        topLeft = Offset(screenPt.x - m.size.width / 2f - 2f, screenPt.y - m.size.height / 2f - 1f),
                        size = Size(m.size.width + 4f, m.size.height + 2f),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                    drawText(m, topLeft = Offset(screenPt.x - m.size.width / 2f, screenPt.y - m.size.height / 2f))
                } else {
                    val fg = if (lbl.isExact3dModel) AccentAmber else Color(0xFFE2E8F0)
                    val m = textMeasurer.measure(
                        text = lbl.text,
                        style = TextStyle(
                            color = fg,
                            fontSize = 7.6.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    val bx = screenPt.x - m.size.width / 2f
                    val by = screenPt.y - m.size.height - 2f
                    drawRoundRect(
                        color = if (lbl.isExact3dModel) Color(0xDD1E1B4B) else Color(0xAA06090F),
                        topLeft = Offset(bx - 3f, by - 1f),
                        size = Size(m.size.width + 6f, m.size.height + 2f),
                        cornerRadius = CornerRadius(3f, 3f)
                    )
                    drawText(m, topLeft = Offset(bx, by))
                }
            }
        }

        // 3. Top HUD Bar: OpenGL ES 3.0 PBR Telemetry + .glb/.stl Manufacturer 3D Importer
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xE60F172A))
                        .border(0.8.dp, PrimaryCyan.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    val jumperCnt = pcb.footprints.count { it.isAutoJumper0R }
                    val extra = buildString {
                        if (pcb.teardrops.isNotEmpty()) append(" | Teardrop=${pcb.teardrops.size}")
                        if (jumperCnt > 0) append(" | 0Ω=$jumperCnt")
                        if (scene.customModelCount > 0) append(" | glTF=${scene.customModelCount}")
                    }
                    Text(
                        text = "🧊 3D PBR | ${boardWMm.toInt()}×${boardHMm.toInt()}mm | ${scene.mesh.triangleCount} Tris$extra",
                        color = PrimaryCyan,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (onAttachCustom3dModel != null) {
                    ViewerChip("📦 Nhập .glb/.stl", false, AccentAmber) {
                        modelPickerLauncher.launch(arrayOf("*/*"))
                    }
                    ViewerChip("✨ Mẫu .glb PBR", scene.customModelCount > 0, Color(0xFF10B981)) {
                        scope.launch {
                            val glbFile = withContext(Dispatchers.IO) {
                                val outDir = File(context.filesDir, "models3d").apply { mkdirs() }
                                Model3dLoader.writeSampleManufacturerGlb(
                                    targetFile = File(outDir, "Manufacturer_Shielded_IC_PBR.glb"),
                                    bodyWMm = 6.8f,
                                    bodyLMm = 6.8f,
                                    bodyHMm = 1.85f
                                )
                            }
                            onAttachCustom3dModel(glbFile.absolutePath)
                            importBanner = "✨ Đã gắn model chuẩn Binary glTF 2.0 (${glbFile.name}) — Ánh sáng kim loại PBR GGX!"
                        }
                    }
                }

                ViewerChip("🎨 ${maskColors[maskIndex].first}", false, Color(0xFF38BDF8)) {
                    maskIndex = (maskIndex + 1) % maskColors.size
                }
                ViewerChip("📦 Thân LK", showGenericBodies, PrimaryCyan) {
                    showGenericBodies = !showGenericBodies
                }
                ViewerChip("🏷️ Nhãn", showLabels, PrimaryCyan) {
                    showLabels = !showLabels
                }
                ViewerChip("🎯 Góc Chuẩn", false, Color.White) {
                    yawDeg = -28f
                    pitchDeg = 54f
                    zoom3d = 1.10f
                }
                if (onBackTo2dEditor != null) {
                    ViewerChip("📐 Về 2D PCB", true, PrimaryCyan, onClick = onBackTo2dEditor)
                }
            }

            if (importBanner != null) {
                Text(
                    text = importBanner!!,
                    color = AccentAmber,
                    fontSize = 8.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xE60F172A))
                        .border(0.8.dp, AccentAmber.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun ViewerChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) accent else Color(0xE61E293B))
            .border(0.9.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) Color(0xFF06090F) else Color(0xFFE2E8F0),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

private fun queryDisplayName(resolver: android.content.ContentResolver, uri: Uri): String? = runCatching {
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()
