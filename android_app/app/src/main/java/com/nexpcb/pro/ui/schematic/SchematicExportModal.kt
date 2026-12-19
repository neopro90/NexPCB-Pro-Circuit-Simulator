package com.nexpcb.pro.ui.schematic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.WireConnection
import com.nexpcb.pro.ui.theme.*
import com.nexpcb.pro.util.ExportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Phase 7: Schematic document export modal (PNG / PDF / SPICE-style netlist / BOM).
 * Extracted from WorkspaceScreen. All file I/O runs on Dispatchers.IO (never on the main thread).
 * PCB fabrication outputs (Gerber/Excellon/Centroid) live in the PCB editor, not here.
 */
@Composable
fun SchematicExportModal(
    projectName: String,
    components: List<ComponentInstance>,
    wires: List<WireConnection>,
    onDismiss: () -> Unit,
    onStatus: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportedMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun runExport(label: String, block: suspend () -> Pair<String, String>) {
        if (busy) return
        busy = true
        exportedMessage = "⏳ Đang xuất $label..."
        scope.launch {
            try {
                val (detail, status) = withContext(Dispatchers.IO) { block() }
                exportedMessage = detail
                onStatus(status)
            } catch (e: Exception) {
                exportedMessage = "⚠️ Lỗi xuất $label: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    // Immutable snapshots: the IO lambdas never read Compose snapshot state off the main thread.
    val comps = components.toList()
    val ws = wires.toList()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD9000000))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .heightIn(max = 420.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BgCard)
                .border(1.2.dp, PrimaryCyan, RoundedCornerShape(12.dp))
                .clickable(enabled = false) {}
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "📤 XUẤT BẢN VẼ NGUYÊN LÝ (SCHEMATIC EXPORT)",
                    color = PrimaryCyan,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "✕",
                    color = AccentRed,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onDismiss() }
                )
            }
            Text(
                text = "Gerber/Excellon/Centroid: mở 📐 PCB → nút Fab ZIP (yêu cầu DRC sạch lỗi).",
                color = TextSub,
                fontSize = 8.sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            exportedMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 105.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF070A12))
                        .border(1.dp, Color(0xFF22C55E), RoundedCornerShape(6.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp)
                ) {
                    Text(text = msg, color = Color(0xFF4ADE80), fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                ExportItemButton("📷", "Ảnh Sơ Đồ PNG (Fit-to-Content)", "Tự động căn giữa toàn mạch độ phân giải cao 1600×1000", Color(0xFF0369A1)) {
                    runExport("PNG") {
                        val file = ExportManager.exportToPng(context, projectName, comps, ws)
                        "✓ Đã xuất PNG (Fit-to-Content): ${file.name}\n${file.absolutePath}" to "✓ Đã lưu file ảnh PNG: ${file.name}"
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                ExportItemButton("📄", "Bản Vẽ PDF (A4 Ngang)", "Khung tên, sơ đồ nguyên lý & bảng BOM", Color(0xFF15803D)) {
                    runExport("PDF") {
                        val file = ExportManager.exportToPdf(context, projectName, comps, ws)
                        "✓ Đã xuất PDF: ${file.name}\n${file.absolutePath}" to "✓ Đã lưu bản vẽ PDF: ${file.name}"
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                ExportItemButton("⚡", "Standard SPICE3 (.cir) & JSON", "Chuẩn ngspice/LTspice (VCC 2-node, BJT nc/nb/ne, MOS 4-pin, kiểm định cú pháp)", Color(0xFF6D28D9)) {
                    runExport("SPICE3 .cir") {
                        val (file, netlist) = ExportManager.exportToSchematics(context, projectName, comps, ws)
                        val check = com.nexpcb.pro.util.ProjectStorage.validateSpice3Syntax(netlist)
                        val badge = if (check.isValid) "SPICE3 SYNTAX: PASS (${check.nativeElementCount} elements)" else "SPICE3 WARN: ${check.syntaxErrors.firstOrNull()}"
                        "✓ $badge\n${file.name}\n\n$netlist" to "✓ Đã lưu SPICE3 Netlist: ${file.name}"
                    }
                }
                Spacer(modifier = Modifier.height(5.dp))
                ExportItemButton("📊", "BOM Excel (.xls & .csv)", "Bảng tính UTF-8 kèm thông số & Net đấu nối", Color(0xFF0F766E)) {
                    runExport("BOM Excel") {
                        val (xlsFile, csvFile) = ExportManager.exportBomToExcel(context, projectName, comps, ws)
                        "✓ Đã xuất BOM Excel: ${xlsFile.name}\n${xlsFile.absolutePath}\n✓ File CSV: ${csvFile.name}" to
                            "✓ Đã lưu BOM Excel & CSV: ${xlsFile.name}"
                    }
                }
                Spacer(modifier = Modifier.height(5.dp))
                ExportItemButton("📋", "BOM Kỹ Thuật (PDF & PNG)", "Tài liệu A4 dọc & ảnh bảng kê vật tư", Color(0xFFB45309)) {
                    runExport("BOM PDF/PNG") {
                        val pdfFile = ExportManager.exportBomToPdf(context, projectName, comps, ws)
                        val pngFile = ExportManager.exportBomToPng(context, projectName, comps, ws)
                        "✓ Đã xuất BOM PDF: ${pdfFile.name}\n✓ Đã xuất BOM PNG: ${pngFile.name}" to
                            "✓ Đã lưu BOM PDF & PNG: ${pdfFile.name}"
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportItemButton(
    icon: String,
    title: String,
    subtitle: String,
    bgColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(BgCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(bgColor),
                contentAlignment = Alignment.Center
            ) {
                Text(text = icon, fontSize = 15.sp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = subtitle, color = TextSub, fontSize = 8.sp)
            }
            Text(text = "▶", color = PrimaryCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}
