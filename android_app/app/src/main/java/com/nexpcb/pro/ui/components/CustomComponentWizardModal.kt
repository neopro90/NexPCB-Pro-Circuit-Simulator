package com.nexpcb.pro.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexpcb.pro.data.CustomComponentEntry
import com.nexpcb.pro.data.CustomLibraryRepository
import com.nexpcb.pro.data.CustomPinSpec
import com.nexpcb.pro.domain.footprint.Ipc7351FootprintGenerator
import com.nexpcb.pro.domain.footprint.Ipc7351Recipe
import com.nexpcb.pro.domain.footprint.IpcDensityLevel
import com.nexpcb.pro.domain.footprint.IpcPackageFamily
import com.nexpcb.pro.domain.model.PadShape
import com.nexpcb.pro.domain.model.PadType
import com.nexpcb.pro.domain.model.UnitsNm
import com.nexpcb.pro.model.ComponentCategory
import com.nexpcb.pro.ui.theme.AccentAmber
import com.nexpcb.pro.ui.theme.PrimaryCyan
import kotlin.math.max
import kotlin.math.min

private data class IpcWizardPreset(
    val label: String,
    val typeId: String,
    val displayName: String,
    val category: ComponentCategory,
    val prefix: String,
    val value: String,
    val quad4Row: Boolean,
    val recipe: Ipc7351Recipe,
    val samplePinNames: List<String>
)

private val IPC_PRESETS = listOf(
    IpcWizardPreset(
        label = "QFN-32 + Thermal Pad",
        typeId = "MCU_QFN32_EP",
        displayName = "IC QFN-32 (5x5mm + Pad Tản Nhiệt)",
        category = ComponentCategory.MCU,
        prefix = "U",
        value = "ESP32-PICO / STM32G0",
        quad4Row = true,
        recipe = Ipc7351Recipe(
            footprintId = "IPC_QFN-32_5x5mm_EP",
            displayName = "IPC QFN-32 + EP (5x5mm)",
            family = IpcPackageFamily.QFN_DFN_THERMAL,
            pinCount = 32,
            pitchMm = 0.50,
            leadSpanMm = 5.00,
            bodyWidthMm = 5.00,
            bodyLengthMm = 5.00,
            bodyHeightMm = 0.85,
            leadWidthMm = 0.25,
            leadLengthMm = 0.45,
            hasThermalPad = true,
            thermalPadWidthMm = 3.10,
            thermalPadLengthMm = 3.10
        ),
        samplePinNames = (1..32).map { "IO$it" } + listOf("EP_GND")
    ),
    IpcWizardPreset(
        label = "LQFP-48 (0.5mm)",
        typeId = "MCU_LQFP48",
        displayName = "IC LQFP-48 (7x7mm, Pitch 0.5mm)",
        category = ComponentCategory.MCU,
        prefix = "U",
        value = "STM32F103C8T6-48",
        quad4Row = true,
        recipe = Ipc7351Recipe(
            footprintId = "IPC_LQFP-48_7x7mm",
            displayName = "IPC LQFP-48 (7x7mm, P0.5mm)",
            family = IpcPackageFamily.LQFP_TQFP_4ROW,
            pinCount = 48,
            pitchMm = 0.50,
            leadSpanMm = 9.00,
            bodyWidthMm = 7.00,
            bodyLengthMm = 7.00,
            bodyHeightMm = 1.40,
            leadWidthMm = 0.22,
            leadLengthMm = 0.60
        ),
        samplePinNames = (1..48).map { "P$it" }
    ),
    IpcWizardPreset(
        label = "LQFP-64 (10x10)",
        typeId = "MCU_LQFP64",
        displayName = "IC LQFP-64 (10x10mm, Pitch 0.5mm)",
        category = ComponentCategory.MCU,
        prefix = "U",
        value = "STM32F405RGT6",
        quad4Row = true,
        recipe = Ipc7351Recipe(
            footprintId = "IPC_LQFP-64_10x10mm",
            displayName = "IPC LQFP-64 (10x10mm)",
            family = IpcPackageFamily.LQFP_TQFP_4ROW,
            pinCount = 64,
            pitchMm = 0.50,
            leadSpanMm = 12.00,
            bodyWidthMm = 10.00,
            bodyLengthMm = 10.00,
            bodyHeightMm = 1.40,
            leadWidthMm = 0.22,
            leadLengthMm = 0.60
        ),
        samplePinNames = (1..64).map { "P$it" }
    ),
    IpcWizardPreset(
        label = "TSSOP-20 (0.65mm)",
        typeId = "IC_TSSOP20",
        displayName = "IC TSSOP-20 (2 Hàng P0.65mm)",
        category = ComponentCategory.ICS,
        prefix = "U",
        value = "STM8S003F3P6",
        quad4Row = false,
        recipe = Ipc7351Recipe(
            footprintId = "IPC_TSSOP-20_P0.65mm",
            displayName = "IPC TSSOP-20 (P0.65mm)",
            family = IpcPackageFamily.SOIC_TSSOP_2ROW,
            pinCount = 20,
            pitchMm = 0.65,
            leadSpanMm = 6.40,
            bodyWidthMm = 4.40,
            bodyLengthMm = 6.50,
            bodyHeightMm = 1.10,
            leadWidthMm = 0.25,
            leadLengthMm = 0.60
        ),
        samplePinNames = (1..20).map { "PIN$it" }
    ),
    IpcWizardPreset(
        label = "SMD 0402",
        typeId = "RES_SMD_0402",
        displayName = "Điện Trở Siêu Nhỏ SMD 0402",
        category = ComponentCategory.PASSIVE,
        prefix = "R",
        value = "10kΩ",
        quad4Row = false,
        recipe = Ipc7351Recipe(
            footprintId = "IPC_SMD_0402",
            displayName = "IPC Chip 0402 (1005 Metric)",
            family = IpcPackageFamily.CHIP_2P,
            pinCount = 2,
            bodyLengthMm = 1.00,
            bodyWidthMm = 0.50,
            bodyHeightMm = 0.35,
            leadLengthMm = 0.25
        ),
        samplePinNames = listOf("1", "2")
    ),
    IpcWizardPreset(
        label = "SMD 2512 (1W)",
        typeId = "RES_SHUNT_2512",
        displayName = "Trở Shunt Công Suất SMD 2512 (1W)",
        category = ComponentCategory.PASSIVE,
        prefix = "R",
        value = "0.1Ω",
        quad4Row = false,
        recipe = Ipc7351Recipe(
            footprintId = "IPC_SMD_2512",
            displayName = "IPC Chip 2512 (6332 Metric 1W)",
            family = IpcPackageFamily.CHIP_2P,
            pinCount = 2,
            bodyLengthMm = 6.30,
            bodyWidthMm = 3.20,
            bodyHeightMm = 0.75,
            leadLengthMm = 0.65
        ),
        samplePinNames = listOf("1", "2")
    )
)

@Composable
fun CustomComponentWizardModal(
    onDismiss: () -> Unit,
    onComponentCreatedAndPlace: (CustomComponentEntry) -> Unit,
    onPick3dFileRequest: ((onPathPicked: (String) -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current

    var selectedPresetIdx by remember { mutableStateOf(0) }
    val initPreset = IPC_PRESETS[0]

    var typeId by remember { mutableStateOf(initPreset.typeId) }
    var displayName by remember { mutableStateOf(initPreset.displayName) }
    var idPrefix by remember { mutableStateOf(initPreset.prefix) }
    var defaultValue by remember { mutableStateOf(initPreset.value) }
    var category by remember { mutableStateOf(initPreset.category) }
    var isQuad4Row by remember { mutableStateOf(initPreset.quad4Row) }

    var family by remember { mutableStateOf(initPreset.recipe.family) }
    var density by remember { mutableStateOf(IpcDensityLevel.NOMINAL) }
    var pinCountStr by remember { mutableStateOf(initPreset.recipe.pinCount.toString()) }
    var pitchStr by remember { mutableStateOf(initPreset.recipe.pitchMm.toString()) }
    var spanStr by remember { mutableStateOf(initPreset.recipe.leadSpanMm.toString()) }
    var bodyWStr by remember { mutableStateOf(initPreset.recipe.bodyWidthMm.toString()) }
    var bodyLStr by remember { mutableStateOf(initPreset.recipe.bodyLengthMm.toString()) }
    var bodyHStr by remember { mutableStateOf(initPreset.recipe.bodyHeightMm.toString()) }
    var hasThermalPad by remember { mutableStateOf(initPreset.recipe.hasThermalPad) }
    var epSizeStr by remember { mutableStateOf(initPreset.recipe.thermalPadWidthMm.toString()) }
    var custom3dPath by remember { mutableStateOf<String?>(null) }
    var statusNote by remember { mutableStateOf("Chọn mẫu IPC-7351 hoặc nhập thông số cơ khí (mm) để xem trước trực tiếp.") }

    fun applyPreset(idx: Int) {
        selectedPresetIdx = idx
        val p = IPC_PRESETS[idx]
        typeId = p.typeId
        displayName = p.displayName
        idPrefix = p.prefix
        defaultValue = p.value
        category = p.category
        isQuad4Row = p.quad4Row
        family = p.recipe.family
        pinCountStr = p.recipe.pinCount.toString()
        pitchStr = p.recipe.pitchMm.toString()
        spanStr = p.recipe.leadSpanMm.toString()
        bodyWStr = p.recipe.bodyWidthMm.toString()
        bodyLStr = p.recipe.bodyLengthMm.toString()
        bodyHStr = p.recipe.bodyHeightMm.toString()
        hasThermalPad = p.recipe.hasThermalPad
        epSizeStr = p.recipe.thermalPadWidthMm.toString()
    }

    val liveRecipe = remember(typeId, displayName, family, density, pinCountStr, pitchStr, spanStr, bodyWStr, bodyLStr, bodyHStr, hasThermalPad, epSizeStr, custom3dPath) {
        val pCnt = pinCountStr.toIntOrNull()?.coerceIn(2, 100) ?: 8
        val pitch = pitchStr.toDoubleOrNull()?.coerceIn(0.35, 5.08) ?: 0.50
        val span = spanStr.toDoubleOrNull()?.coerceIn(0.8, 30.0) ?: 5.00
        val bw = bodyWStr.toDoubleOrNull()?.coerceIn(0.4, 28.0) ?: 5.00
        val bl = bodyLStr.toDoubleOrNull()?.coerceIn(0.4, 28.0) ?: 5.00
        val bh = bodyHStr.toDoubleOrNull()?.coerceIn(0.2, 20.0) ?: 1.20
        val ep = epSizeStr.toDoubleOrNull()?.coerceIn(0.8, 15.0) ?: 3.00
        Ipc7351Recipe(
            footprintId = "IPC_${typeId.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "_")}",
            displayName = "$displayName (${family.name})",
            family = family,
            density = density,
            pinCount = pCnt,
            pitchMm = pitch,
            leadSpanMm = span,
            bodyWidthMm = bw,
            bodyLengthMm = bl,
            bodyHeightMm = bh,
            leadWidthMm = (pitch * 0.46).coerceIn(0.18, 0.90),
            leadLengthMm = if (family == IpcPackageFamily.QFN_DFN_THERMAL) 0.45 else 0.60,
            hasThermalPad = hasThermalPad || family == IpcPackageFamily.QFN_DFN_THERMAL,
            thermalPadWidthMm = ep,
            thermalPadLengthMm = ep,
            custom3dModelPath = custom3dPath
        )
    }

    val previewFp = remember(liveRecipe) { Ipc7351FootprintGenerator.generate(liveRecipe) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC020617))
            .clickable(enabled = true, onClick = {})
            .testTag("ipc_wizard_modal"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.90f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0B1120))
                .border(1.2.dp, PrimaryCyan, RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🧩 Trình Tạo Linh Kiện & Footprint Chuẩn IPC-7351 (JSON + 3D .glb/.stl)",
                    color = PrimaryCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WizardBtn("📤 Xuất JSON", Color(0xFF0EA5E9)) {
                        val out = CustomLibraryRepository.exportToDownloads(context)
                        statusNote = "✓ Đã xuất thư viện JSON (${CustomLibraryRepository.currentEntries().size} LK) tại: ${out.name}"
                    }
                    WizardBtn("✕ Đóng", Color(0xFFEF4444), onDismiss)
                }
            }

            // Quick IPC-7351 Presets Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IPC_PRESETS.forEachIndexed { idx, p ->
                    val sel = selectedPresetIdx == idx
                    Text(
                        text = p.label,
                        color = if (sel) Color(0xFF06090F) else Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) AccentAmber else Color(0xFF1E293B))
                            .clickable { applyPreset(idx) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Body: Left Parameter Form | Right Dual Live Preview (Symbol + IPC Footprint)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // LEFT: Parameters
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompactInput("Mã TypeID", typeId, Modifier.weight(1f)) { typeId = it }
                        CompactInput("Ký hiệu (U/R)", idPrefix, Modifier.width(72.dp)) { idPrefix = it }
                        CompactInput("Giá trị", defaultValue, Modifier.weight(1f)) { defaultValue = it }
                    }
                    CompactInput("Tên hiển thị", displayName, Modifier.fillMaxWidth()) { displayName = it }

                    // Package Family selector
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IpcPackageFamily.entries.forEach { fam ->
                            val active = family == fam
                            Text(
                                text = fam.name.substringBefore('_'),
                                color = if (active) Color(0xFF06090F) else Color(0xFFCBD5E1),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (active) PrimaryCyan else Color(0xFF1E293B))
                                    .clickable {
                                        family = fam
                                        isQuad4Row = fam in setOf(IpcPackageFamily.LQFP_TQFP_4ROW, IpcPackageFamily.QFN_DFN_THERMAL)
                                    }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompactInput("Số chân", pinCountStr, Modifier.weight(1f)) { pinCountStr = it }
                        CompactInput("Pitch (mm)", pitchStr, Modifier.weight(1f)) { pitchStr = it }
                        CompactInput("Span (mm)", spanStr, Modifier.weight(1f)) { spanStr = it }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompactInput("Rộng W (mm)", bodyWStr, Modifier.weight(1f)) { bodyWStr = it }
                        CompactInput("Dài L (mm)", bodyLStr, Modifier.weight(1f)) { bodyLStr = it }
                        CompactInput("Cao H (mm)", bodyHStr, Modifier.weight(1f)) { bodyHStr = it }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WizardBtn(
                            label = if (isQuad4Row) "Symbol: 4 Hàng QFP/QFN" else "Symbol: 2 Hàng DIP/SOIC",
                            accent = Color(0xFFA855F7)
                        ) { isQuad4Row = !isQuad4Row }

                        WizardBtn(
                            label = if (hasThermalPad || family == IpcPackageFamily.QFN_DFN_THERMAL) "✓ Thermal Pad EP" else "+ Thermal Pad EP",
                            accent = Color(0xFF10B981)
                        ) { hasThermalPad = !hasThermalPad }

                        CompactInput("EP (mm)", epSizeStr, Modifier.width(68.dp)) { epSizeStr = it }
                    }

                    // IPC Density Level (L / N / M) + 3D Model attachment
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        IpcDensityLevel.entries.forEach { dl ->
                            WizardBtn(
                                label = "IPC-${dl.name.first()}",
                                accent = if (density == dl) AccentAmber else Color(0xFF475569)
                            ) { density = dl }
                        }
                        if (onPick3dFileRequest != null) {
                            WizardBtn("📦 Gắn .glb/.stl", Color(0xFF38BDF8)) {
                                onPick3dFileRequest { picked ->
                                    custom3dPath = picked
                                    statusNote = "✓ Đã gắn mô hình 3D nhà sản xuất: ${picked.substringAfterLast('/')}"
                                }
                            }
                        }
                    }
                }

                // RIGHT: Live IPC-7351 Footprint Preview Canvas
                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF070B12))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    Text(
                        text = "🔍 Xem Trước Footprint IPC-7351: ${previewFp.pads.size} Pads | Courtyard ${"%.1f".format(java.util.Locale.US, UnitsNm.toMm(previewFp.courtyardWidthNm))}×${"%.1f".format(java.util.Locale.US, UnitsNm.toMm(previewFp.courtyardHeightNm))} mm",
                        color = AccentAmber,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cwMm = max(2.0, UnitsNm.toMm(previewFp.courtyardWidthNm)).toFloat()
                        val chMm = max(2.0, UnitsNm.toMm(previewFp.courtyardHeightNm)).toFloat()
                        val scale = min((size.width - 28f) / cwMm, (size.height - 28f) / chMm)
                        val cx = size.width / 2f
                        val cy = size.height / 2f

                        // Courtyard dashed frame
                        drawRoundRect(
                            color = Color(0xFFFACC15).copy(alpha = 0.5f),
                            topLeft = Offset(cx - cwMm * scale / 2f, cy - chMm * scale / 2f),
                            size = Size(cwMm * scale, chMm * scale),
                            cornerRadius = CornerRadius(4f, 4f),
                            style = Stroke(1.3f)
                        )
                        // Silkscreen lines
                        previewFp.silkLines.forEach { sl ->
                            drawLine(
                                color = Color.White,
                                start = Offset(cx + UnitsNm.toMm(sl.x1Nm).toFloat() * scale, cy + UnitsNm.toMm(sl.y1Nm).toFloat() * scale),
                                end = Offset(cx + UnitsNm.toMm(sl.x2Nm).toFloat() * scale, cy + UnitsNm.toMm(sl.y2Nm).toFloat() * scale),
                                strokeWidth = 1.6f
                            )
                        }
                        // Pads (including central Exposed Thermal Pad EP!)
                        previewFp.pads.forEach { pad ->
                            val px = cx + UnitsNm.toMm(pad.relXNm).toFloat() * scale
                            val py = cy + UnitsNm.toMm(pad.relYNm).toFloat() * scale
                            val pw = max(3f, UnitsNm.toMm(pad.sizeXNm).toFloat() * scale)
                            val ph = max(3f, UnitsNm.toMm(pad.sizeYNm).toFloat() * scale)
                            val col = if (pad.type == PadType.THT) Color(0xFFFBBF24) else Color(0xFFEF4444)
                            if (pad.shape == PadShape.CIRCLE) {
                                drawCircle(col, radius = pw / 2f, center = Offset(px, py))
                            } else {
                                drawRoundRect(col, Offset(px - pw / 2f, py - ph / 2f), Size(pw, ph), CornerRadius(2f, 2f))
                            }
                        }
                    }
                }
            }

            // Bottom Action Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = statusNote, color = Color(0xFF94A3B8), fontSize = 8.5.sp, modifier = Modifier.weight(1f))
                WizardBtn("✅ Lưu Vào Thư Viện JSON & Đặt Lên Mạch", Color(0xFF22C55E)) {
                    val cleanType = typeId.trim().ifEmpty { "CUSTOM_IC" }
                    val totalPads = previewFp.pads.size
                    val pins = (1..totalPads).map { i ->
                        val isEp = previewFp.isExposedPadPackage && i == totalPads
                        val pid = if (isEp) "EP" else if (totalPads == 2) "$i" else "P$i"
                        CustomPinSpec(padNumber = "$i", id = pid, name = if (isEp) "EP_GND" else pid)
                    }
                    val entry = CustomComponentEntry(
                        typeId = cleanType,
                        displayName = displayName.trim().ifEmpty { cleanType },
                        category = category,
                        idPrefix = idPrefix.trim().ifEmpty { "U" },
                        defaultValue = defaultValue.trim().ifEmpty { cleanType },
                        isQuad4RowSymbol = isQuad4Row && totalPads >= 8,
                        pins = pins,
                        ipcRecipe = liveRecipe
                    )
                    CustomLibraryRepository.saveEntry(context, entry)
                    onComponentCreatedAndPlace(entry)
                }
            }
        }
    }
}

@Composable
private fun CompactInput(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    Column(modifier = modifier) {
        Text(text = label, color = Color(0xFF94A3B8), fontSize = 7.5.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(PrimaryCyan),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFF1E293B))
                .border(0.8.dp, Color(0xFF334155), RoundedCornerShape(5.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun WizardBtn(label: String, accent: Color, onClick: () -> Unit) {
    Text(
        text = label,
        color = Color(0xFF06090F),
        fontSize = 9.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
    )
}
