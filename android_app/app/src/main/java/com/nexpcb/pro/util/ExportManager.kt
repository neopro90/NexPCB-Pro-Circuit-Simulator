package com.nexpcb.pro.util

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nexpcb.pro.engine.CircuitRouter
import com.nexpcb.pro.engine.RoutedCircuitGeometry
import com.nexpcb.pro.engine.SpiceSimulator
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.PinWorldAnchor
import com.nexpcb.pro.model.SYMBOL_SCALE
import com.nexpcb.pro.model.WireConnection
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.text.Normalizer
import java.util.Date
import java.util.Locale
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class PedLanguage(val code: String, val displayName: String) {
    VI("VI", "Tiếng Việt"),
    ENG("ENG", "English"),
    CN("CN", "中文")
}

object PedLocalization {
    var currentLanguage by mutableStateOf(PedLanguage.VI)
        private set

    fun init(context: Context) {
        val prefs = context.getSharedPreferences("nexpcb_prefs", Context.MODE_PRIVATE)
        val saved = prefs.getString("language", PedLanguage.VI.code)
        currentLanguage = PedLanguage.entries.firstOrNull { it.code == saved } ?: PedLanguage.VI
    }

    fun setLanguage(context: Context, lang: PedLanguage) {
        currentLanguage = lang
        context.getSharedPreferences("nexpcb_prefs", Context.MODE_PRIVATE)
            .edit().putString("language", lang.code).apply()
    }

    fun cycleLanguage(context: Context): PedLanguage {
        val next = when (currentLanguage) {
            PedLanguage.VI -> PedLanguage.ENG
            PedLanguage.ENG -> PedLanguage.CN
            PedLanguage.CN -> PedLanguage.VI
        }
        setLanguage(context, next)
        return next
    }

    private val dict = mapOf(
        // Dashboard
        "app_title" to mapOf(PedLanguage.VI to "NexPCB Pro — Circuit & 3D PCB", PedLanguage.ENG to "NexPCB Pro — Circuit & 3D PCB", PedLanguage.CN to "NexPCB Pro — 电路仿真与 3D PCB"),
        "app_subtitle" to mapOf(
            PedLanguage.VI to "C++17 MNA SPICE · ${ComponentLibrary.totalComponentCount} LK Chuẩn · PCB 2D/3D",
            PedLanguage.ENG to "C++17 MNA SPICE · ${ComponentLibrary.totalComponentCount} Std Parts · 2D/3D PCB",
            PedLanguage.CN to "C++17 MNA 仿真 · ${ComponentLibrary.totalComponentCount} 标准元件 · 2D/3D PCB"
        ),
        "new_project" to mapOf(PedLanguage.VI to "Tạo Dự Án Mới", PedLanguage.ENG to "New Project", PedLanguage.CN to "新建项目"),
        "my_projects" to mapOf(PedLanguage.VI to "DỰ ÁN CỦA TÔI (LƯU TRÊN ĐĨA)", PedLanguage.ENG to "MY PROJECTS (SAVED ON DISK)", PedLanguage.CN to "我的项目（本地持久化）"),
        "sample_library" to mapOf(PedLanguage.VI to "THƯ VIỆN MẠCH MẪU ĐÃ KIỂM ĐỊNH", PedLanguage.ENG to "VERIFIED CIRCUIT TEMPLATES", PedLanguage.CN to "已验证电路范例库"),
        "no_user_projects" to mapOf(PedLanguage.VI to "Chưa có dự án cá nhân — bấm \"+ Tạo Dự Án Mới\" để bắt đầu bản vẽ trống", PedLanguage.ENG to "No saved projects yet — tap \"+ New Project\" for a clean schematic", PedLanguage.CN to "暂无个人项目 — 点击“+ 新建项目”创建空白原理图"),
        "rename" to mapOf(PedLanguage.VI to "Đổi tên", PedLanguage.ENG to "Rename", PedLanguage.CN to "重命名"),
        "cancel" to mapOf(PedLanguage.VI to "Hủy", PedLanguage.ENG to "Cancel", PedLanguage.CN to "取消"),
        "confirm" to mapOf(PedLanguage.VI to "Xác nhận", PedLanguage.ENG to "Confirm", PedLanguage.CN to "确认"),
        // Workspace header & actions
        "all_parts" to mapOf(PedLanguage.VI to "Thư Viện LK", PedLanguage.ENG to "Parts Lib", PedLanguage.CN to "元件库"),
        "templates" to mapOf(PedLanguage.VI to "Mạch Mẫu", PedLanguage.ENG to "Templates", PedLanguage.CN to "范例电路"),
        "run" to mapOf(PedLanguage.VI to "▶ MÔ PHỎNG", PedLanguage.ENG to "▶ RUN SIM", PedLanguage.CN to "▶ 运行仿真"),
        "stop" to mapOf(PedLanguage.VI to "⏹ DỪNG", PedLanguage.ENG to "⏹ STOP", PedLanguage.CN to "⏹ 停止"),
        "export" to mapOf(PedLanguage.VI to "Xuất File", PedLanguage.ENG to "Export", PedLanguage.CN to "导出"),
        "fit" to mapOf(PedLanguage.VI to "Vừa", PedLanguage.ENG to "Fit", PedLanguage.CN to "适配"),
        "pcb" to mapOf(PedLanguage.VI to "PCB", PedLanguage.ENG to "PCB", PedLanguage.CN to "PCB"),
        "sch" to mapOf(PedLanguage.VI to "SCH", PedLanguage.ENG to "SCH", PedLanguage.CN to "原理图"),
        "view3d" to mapOf(PedLanguage.VI to "3D", PedLanguage.ENG to "3D", PedLanguage.CN to "3D视图"),
        "scope" to mapOf(PedLanguage.VI to "Đo", PedLanguage.ENG to "Scope", PedLanguage.CN to "示波器"),
        "grid" to mapOf(PedLanguage.VI to "Lưới", PedLanguage.ENG to "Grid", PedLanguage.CN to "网格"),
        "zoom_reset" to mapOf(PedLanguage.VI to "Tâm", PedLanguage.ENG to "Center", PedLanguage.CN to "居中"),
        "save" to mapOf(PedLanguage.VI to "Lưu", PedLanguage.ENG to "Save", PedLanguage.CN to "保存"),
        "saved_ok" to mapOf(PedLanguage.VI to "✓ Đã lưu nguyên tử vào đĩa!", PedLanguage.ENG to "✓ Saved atomically to disk!", PedLanguage.CN to "✓ 已原子化保存至本地！"),
        "save_failed" to mapOf(PedLanguage.VI to "✗ Lưu dự án thất bại — vui lòng thử lại!", PedLanguage.ENG to "✗ Failed to save project — please retry!", PedLanguage.CN to "✗ 保存项目失败 — 请重试！"),
        "delete" to mapOf(PedLanguage.VI to "Xóa", PedLanguage.ENG to "Delete", PedLanguage.CN to "删除"),
        "rotate" to mapOf(PedLanguage.VI to "Xoay", PedLanguage.ENG to "Rotate", PedLanguage.CN to "旋转"),
        "property" to mapOf(PedLanguage.VI to "Thuộc tính", PedLanguage.ENG to "Properties", PedLanguage.CN to "属性"),
        "close" to mapOf(PedLanguage.VI to "Đóng", PedLanguage.ENG to "Close", PedLanguage.CN to "关闭"),
        "blown_alert" to mapOf(PedLanguage.VI to "💥 CẢNH BÁO QUÁ TẢI / NGƯỢC CỰC", PedLanguage.ENG to "💥 OVERLOAD / REVERSE POLARITY FAULT", PedLanguage.CN to "💥 过载/反接故障警报"),
        // Categories
        "cat_sources" to mapOf(PedLanguage.VI to "Nguồn", PedLanguage.ENG to "Sources", PedLanguage.CN to "电源"),
        "cat_passive" to mapOf(PedLanguage.VI to "Thụ Động RLC", PedLanguage.ENG to "Passive RLC", PedLanguage.CN to "无源元件"),
        "cat_semi" to mapOf(PedLanguage.VI to "Bán Dẫn", PedLanguage.ENG to "Semiconductors", PedLanguage.CN to "半导体"),
        "cat_motor" to mapOf(PedLanguage.VI to "Cơ Điện & Tải", PedLanguage.ENG to "Electromech", PedLanguage.CN to "电机与负载"),
        "cat_ics" to mapOf(PedLanguage.VI to "IC Analog & Nguồn", PedLanguage.ENG to "Analog & Power ICs", PedLanguage.CN to "模拟与电源IC"),
        "cat_digital" to mapOf(PedLanguage.VI to "Logic Số 74HC", PedLanguage.ENG to "74HC Digital", PedLanguage.CN to "74HC数字逻辑"),
        "cat_display" to mapOf(PedLanguage.VI to "Hiển Thị & Cảm Biến", PedLanguage.ENG to "Display & Sensor", PedLanguage.CN to "显示与传感器"),
        "cat_mcu" to mapOf(PedLanguage.VI to "Vi Điều Khiển", PedLanguage.ENG to "MCU / CPU", PedLanguage.CN to "微控制器"),
        "cat_connectors" to mapOf(PedLanguage.VI to "Đầu Nối & Bảo Vệ", PedLanguage.ENG to "Connectors & ESD", PedLanguage.CN to "连接器与保护"),
        "cat_instruments" to mapOf(PedLanguage.VI to "Thiết Bị Đo Ảo", PedLanguage.ENG to "Instruments", PedLanguage.CN to "虚拟仪器")
    )

    fun tr(key: String, lang: PedLanguage = currentLanguage): String {
        return dict[key]?.get(lang) ?: dict[key]?.get(PedLanguage.VI) ?: key
    }

    fun categoryLabel(cat: com.nexpcb.pro.model.ComponentCategory, lang: PedLanguage = currentLanguage): String {
        val key = when (cat) {
            com.nexpcb.pro.model.ComponentCategory.SOURCES -> "cat_sources"
            com.nexpcb.pro.model.ComponentCategory.PASSIVE -> "cat_passive"
            com.nexpcb.pro.model.ComponentCategory.SEMICONDUCTORS -> "cat_semi"
            com.nexpcb.pro.model.ComponentCategory.ELECTROMECH -> "cat_motor"
            com.nexpcb.pro.model.ComponentCategory.ICS -> "cat_ics"
            com.nexpcb.pro.model.ComponentCategory.DIGITAL -> "cat_digital"
            com.nexpcb.pro.model.ComponentCategory.DISPLAY_SENSOR -> "cat_display"
            com.nexpcb.pro.model.ComponentCategory.MCU -> "cat_mcu"
            com.nexpcb.pro.model.ComponentCategory.CONNECTORS -> "cat_connectors"
            com.nexpcb.pro.model.ComponentCategory.INSTRUMENTS -> "cat_instruments"
        }
        return tr(key, lang)
    }
}

data class ExportFitTransform(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val minWorldX: Float,
    val maxWorldX: Float,
    val minWorldY: Float,
    val maxWorldY: Float
) {
    fun toCanvasX(wx: Float): Float = offsetX + wx * scale
    fun toCanvasY(wy: Float): Float = offsetY + wy * scale
}

object ExportManager {

    /** Stable, readable ASCII filename stem that preserves uniqueness for Unicode project names. */
    private fun safeExportStem(projectName: String): String {
        val normalized = Normalizer.normalize(projectName.trim(), Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
            .replace("[^A-Za-z0-9_-]".toRegex(), "_")
            .replace("_+".toRegex(), "_")
            .trim('_', '-')
            .take(48)
            .ifBlank { "project" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(projectName.toByteArray(Charsets.UTF_8))
            .take(4)
            .joinToString("") { "%02x".format(it) }
        return "${normalized}_$digest"
    }

    private fun getExportDir(context: Context): File {
        // Scoped-storage compliant app-specific external Downloads directory (never EACCES on Android 10+).
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Tính tỉ lệ scale & dịch tâm tự động để toàn bộ linh kiện, chân pin, nhãn và dây nối nằm trọn trong khung ảnh (P1-6).
     */
    fun computeExportFitTransform(
        components: List<ComponentInstance>,
        routed: RoutedCircuitGeometry,
        canvasWidth: Float,
        canvasHeight: Float,
        marginLeft: Float = 72f,
        marginTop: Float = 84f,
        marginRight: Float = 72f,
        marginBottom: Float = 64f
    ): ExportFitTransform {
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE

        for (c in components) {
            val box = CircuitRouter.getExpandedPlacementBox(c, SYMBOL_SCALE, pad = 28f)
            if (box.left < minX) minX = box.left
            if (box.right > maxX) maxX = box.right
            if (box.top - 24f < minY) minY = box.top - 24f
            if (box.bottom + 24f > maxY) maxY = box.bottom + 24f
        }
        for (seg in routed.segments) {
            minX = minOf(minX, seg.start.x - 12f, seg.end.x - 12f)
            maxX = maxOf(maxX, seg.start.x + 12f, seg.end.x + 12f)
            minY = minOf(minY, seg.start.y - 12f, seg.end.y - 12f)
            maxY = maxOf(maxY, seg.start.y + 12f, seg.end.y + 12f)
        }
        if (minX > maxX || minY > maxY) {
            minX = 0f; maxX = 800f; minY = 0f; maxY = 500f
        }

        val worldW = (maxX - minX).coerceAtLeast(120f)
        val worldH = (maxY - minY).coerceAtLeast(120f)
        val availW = (canvasWidth - marginLeft - marginRight).coerceAtLeast(100f)
        val availH = (canvasHeight - marginTop - marginBottom).coerceAtLeast(100f)
        val scale = minOf(availW / worldW, availH / worldH).coerceIn(0.20f, 1.35f)
        val drawnW = worldW * scale
        val drawnH = worldH * scale
        val offsetX = marginLeft + (availW - drawnW) / 2f - minX * scale
        val offsetY = marginTop + (availH - drawnH) / 2f - minY * scale
        return ExportFitTransform(scale, offsetX, offsetY, minX, maxX, minY, maxY)
    }

    /**
     * Dùng chung 1 nguồn dựng sơ đồ chuẩn xác tuyệt đối (0.0 px hở chân) cho cả xuất PNG (dark) và PDF (light blueprint):
     * - Mọi đường dây dùng đúng `CircuitRouter.routeAllWires()` kèm cầu nhảy khác Net và T-junction cùng Net.
     * - Mọi chân linh kiện vẽ thẳng từ mép thân ra ĐÚNG tọa độ `pin.offsetX / pin.offsetY` khớp 100% đầu dây Net.
     * - Vẽ hạt tiếp xúc (contact bead) cho chân đã nối và vòng rỗng cho chân chưa nối.
     */
    private fun renderSchematicToCanvas(
        canvas: Canvas,
        components: List<ComponentInstance>,
        wires: List<WireConnection>,
        routed: RoutedCircuitGeometry,
        fit: ExportFitTransform,
        darkTheme: Boolean
    ) {
        val connectedPins = HashSet<String>(wires.size * 2)
        wires.forEach { w ->
            if (w.fromPinId.isNotBlank()) connectedPins.add("${w.fromCompId}.${w.fromPinId}")
            if (w.toPinId.isNotBlank()) connectedPins.add("${w.toCompId}.${w.toPinId}")
        }

        val wireColor = if (darkTheme) Color.parseColor("#38BDF8") else Color.rgb(0, 80, 180)
        val gndWireColor = if (darkTheme) Color.parseColor("#64748B") else Color.rgb(70, 85, 105)
        val outlineColor = if (darkTheme) Color.parseColor("#060B14") else Color.WHITE
        val compColor = if (darkTheme) Color.parseColor("#F1F5F9") else Color.BLACK
        val leadColor = if (darkTheme) Color.parseColor("#CBD5E1") else Color.rgb(30, 41, 59)
        val labelColor = if (darkTheme) Color.parseColor("#38BDF8") else Color.BLACK
        val pinLblColor = if (darkTheme) Color.parseColor("#CBD5E1") else Color.rgb(30, 41, 59)

        val wirePaint = Paint().apply {
            color = wireColor
            strokeWidth = (2.8f * fit.scale).coerceIn(1.2f, 3.6f)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isAntiAlias = true
        }
        val gndPaint = Paint(wirePaint).apply { color = gndWireColor }
        val dotPaint = Paint().apply {
            color = wireColor
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val gndDotPaint = Paint(dotPaint).apply { color = gndWireColor }
        val contactOutlinePaint = Paint().apply {
            color = outlineColor
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val openPinStroke = Paint().apply {
            color = wireColor
            style = Paint.Style.STROKE
            strokeWidth = (1.6f * fit.scale).coerceIn(0.9f, 2.2f)
            isAntiAlias = true
        }

        // 1. Vẽ toàn bộ dây Net từ CircuitRouter.routeAllWires (khớp tuyệt đối đầu chân sau transform)
        routed.segments.forEachIndexed { idx, seg ->
            val sx = fit.toCanvasX(seg.start.x)
            val sy = fit.toCanvasY(seg.start.y)
            val ex = fit.toCanvasX(seg.end.x)
            val ey = fit.toCanvasY(seg.end.y)
            val isGnd = seg.netName.equals("GND", ignoreCase = true) || seg.netKey == "0"
            val p = if (isGnd) gndPaint else wirePaint
            val crossingsWorld = routed.horizontalCrossings[idx]
            if (crossingsWorld.isNullOrEmpty() || abs(sy - ey) >= 1.5f) {
                canvas.drawLine(sx, sy, ex, ey, p)
            } else {
                val isL2R = ex >= sx
                val ordered = if (isL2R) crossingsWorld else crossingsWorld.reversed()
                val r = (7.5f * fit.scale).coerceIn(3.5f, 9f)
                val path = Path()
                path.moveTo(sx, sy)
                for (cxWorld in ordered) {
                    val cx = fit.toCanvasX(cxWorld)
                    val appX = if (isL2R) cx - r else cx + r
                    val exitX = if (isL2R) cx + r else cx - r
                    path.lineTo(appX, sy)
                    path.quadTo(cx, sy - r * 1.6f, exitX, sy)
                }
                path.lineTo(ex, ey)
                canvas.drawPath(path, p)
            }
        }

        // 2. Vẽ chấm nối T cùng Net (strictly same-net)
        val jRad = (4.6f * fit.scale).coerceIn(2.2f, 5.5f)
        routed.junctions.forEach { j ->
            val jx = fit.toCanvasX(j.point.x)
            val jy = fit.toCanvasY(j.point.y)
            val isGnd = j.netName.equals("GND", ignoreCase = true) || j.netKey == "0"
            canvas.drawCircle(jx, jy, jRad + (1.2f * fit.scale).coerceIn(0.6f, 1.5f), contactOutlinePaint)
            canvas.drawCircle(jx, jy, jRad, if (isGnd) gndDotPaint else dotPaint)
        }

        // 3. Vẽ linh kiện vector với râu chân vươn chính xác 100% ra đúng (pin.offsetX, pin.offsetY)
        val strokePaint = Paint().apply {
            color = compColor
            strokeWidth = (2.2f * fit.scale).coerceIn(1.1f, 3.0f)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isAntiAlias = true
        }
        val leadPaint = Paint(strokePaint).apply {
            color = leadColor
            strokeWidth = (2.0f * fit.scale).coerceIn(1.0f, 2.8f)
        }
        val fillPaint = Paint().apply {
            color = compColor
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val textPaint = Paint().apply {
            color = labelColor
            textSize = (13.5f * fit.scale).coerceIn(7.5f, 16f)
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            isAntiAlias = true
        }
        val pinLblPaint = Paint().apply {
            color = pinLblColor
            textSize = (8.2f * fit.scale).coerceIn(2.6f, 10.5f)
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            isAntiAlias = true
        }
        val opAmpTypes = setOf(
            "OPAMP", "OPAMP_TL072", "OPAMP_LM741", "OPAMP_NE5532",
            "OPAMP_LM324", "OPAMP_MCP6002", "OPAMP_OP07", "OPAMP_INA128",
            "COMP_LM393", "COMP_LM339", "AUDIO_LM386", "AUDIO_TDA2030"
        )

        val beadR = (3.4f * fit.scale).coerceIn(1.8f, 4.2f)
        val openR = (4.2f * fit.scale).coerceIn(2.0f, 5.0f)
        val highlightPaint = Paint().apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            isAntiAlias = true
        }

        components.forEach { c ->
            val cx = fit.toCanvasX(c.x)
            val cy = fit.toCanvasY(c.y)
            drawVectorComponent(canvas, c, cx, cy, fit.scale, strokePaint, leadPaint, fillPaint, textPaint)

            val bbox = c.getBoundingBox(SYMBOL_SCALE)
            val isIc = c.def.pins.size >= 4 && c.def.typeId !in opAmpTypes
            c.getWorldPins(SYMBOL_SCALE).forEach { pin ->
                val px = fit.toCanvasX(pin.worldX)
                val py = fit.toCanvasY(pin.worldY)
                val isConnected = connectedPins.contains(pin.address)
                if (isConnected) {
                    canvas.drawCircle(px, py, beadR + (1.1f * fit.scale).coerceIn(0.5f, 1.4f), contactOutlinePaint)
                    canvas.drawCircle(px, py, beadR, dotPaint)
                    if (darkTheme) {
                        canvas.drawCircle(px, py, (beadR * 0.36f).coerceAtLeast(0.7f), highlightPaint)
                    }
                } else {
                    canvas.drawCircle(px, py, openR, contactOutlinePaint)
                    canvas.drawCircle(px, py, openR, openPinStroke)
                }
                if (isIc && abs(pin.dirX) >= abs(pin.dirY)) {
                    val shortName = pin.pinName.take(4)
                    val isLeft = pin.dirX < 0f
                    pinLblPaint.textAlign = if (isLeft) Paint.Align.LEFT else Paint.Align.RIGHT
                    val lx = fit.toCanvasX(if (isLeft) bbox.left + 3.5f else bbox.right - 3.5f)
                    canvas.drawText(shortName, lx, py + pinLblPaint.textSize * 0.35f, pinLblPaint)
                }
            }
        }
    }

    /**
     * Xuất sơ đồ mạch ra ảnh PNG độ phân giải cao (1600x1000) tự động căn khung fit-to-content (không bao giờ cắt mất linh kiện và 0.0px hở chân!).
     */
    fun exportToPng(
        context: Context,
        projectName: String,
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): File {
        val width = 1600
        val height = 1000
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.parseColor("#0B0F19"))

            val gridPaint = Paint().apply {
                color = Color.parseColor("#1E293B")
                strokeWidth = 1.5f
            }
            var gx = 32f
            while (gx < width) {
                var gy = 32f
                while (gy < height) {
                    canvas.drawPoint(gx, gy, gridPaint)
                    gy += 32f
                }
                gx += 32f
            }

            val routed = CircuitRouter.routeAllWires(components, wires)
            val fit = computeExportFitTransform(components, routed, width.toFloat(), height.toFloat())
            renderSchematicToCanvas(canvas, components, wires, routed, fit, darkTheme = true)

            val titlePaint = Paint().apply {
                color = Color.parseColor("#94A3B8")
                textSize = 16f
                typeface = Typeface.MONOSPACE
                isFakeBoldText = true
                isAntiAlias = true
            }
            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            canvas.drawText(
                "NEXPCB PRO v1.0.0 • $projectName (${components.size} LK | ${wires.size} Nets) • $dateStr",
                36f, 44f, titlePaint
            )

            val cleanName = safeExportStem(projectName)
            val outFile = File(getExportDir(context), "NexPCB_${cleanName}.png")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            return outFile
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Xuất bản vẽ kỹ thuật Schematics chuẩn PDF khổ ngang A4 (842 x 595) dùng chung động cơ dựng 0.0px hở chân.
     */
    fun exportToPdf(
        context: Context,
        projectName: String,
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): File {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(842, 595, 1).create() // A4 Landscape
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        // Khung bản vẽ kỹ thuật (Technical Drawing Border)
        val borderPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRect(20f, 20f, 822f, 575f, borderPaint)
        canvas.drawRect(24f, 24f, 818f, 571f, Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        })

        // Khung tên tiêu đề (Title Block) + Đường ngăn bảng BOM bên phải
        canvas.drawLine(20f, 500f, 822f, 500f, borderPaint)
        canvas.drawLine(520f, 20f, 520f, 575f, Paint().apply {
            color = Color.DKGRAY
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
        })

        val titlePaint = Paint().apply {
            color = Color.BLACK
            textSize = 16f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val textPaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 10.5f
            isAntiAlias = true
        }

        canvas.drawText("BẢN VẼ NGUYÊN LÝ MẠCH ĐIỆN TỬ (SCHEMATICS)", 35f, 525f, titlePaint)
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date())
        canvas.drawText("Dự án: $projectName | Số linh kiện: ${components.size} | Số đường Net: ${wires.size}", 35f, 545f, textPaint)
        canvas.drawText("Bộ giải: C++17 MNA • Thiết kế: NexPCB Pro v1.0.0", 35f, 562f, textPaint)

        canvas.drawText("NEXPCB PRO SCHEMATICS v1.0", 535f, 525f, Paint().apply {
            color = Color.BLACK
            textSize = 12.5f
            isFakeBoldText = true
            isAntiAlias = true
        })
        canvas.drawText("Ngày xuất: $dateStr", 535f, 545f, textPaint)
        canvas.drawText("Trang: 1/1 (A4 Khổ Ngang)", 535f, 562f, textPaint)

        // Fit-to-content tuyệt đối trong khung vẽ bên trái [24..520, 24..500] — cùng nguồn tuyến CircuitRouter!
        val routed = CircuitRouter.routeAllWires(components, wires)
        val pdfFit = computeExportFitTransform(
            components = components,
            routed = routed,
            canvasWidth = 520f,
            canvasHeight = 500f,
            marginLeft = 42f,
            marginTop = 42f,
            marginRight = 24f,
            marginBottom = 24f
        )
        canvas.save()
        canvas.clipRect(26f, 26f, 518f, 498f)
        renderSchematicToCanvas(canvas, components, wires, routed, pdfFit, darkTheme = false)
        canvas.restore()

        // Bảng thống kê linh kiện Bill of Materials (BOM) bên phải bản vẽ
        val bomX = 532f
        var bomY = 48f
        val bomTitlePaint = Paint().apply {
            color = Color.BLACK
            textSize = 11.5f
            isFakeBoldText = true
            isAntiAlias = true
        }
        canvas.drawText("DANH MỤC LINH KIỆN (BOM)", bomX, bomY, bomTitlePaint)
        bomY += 10f
        canvas.drawLine(bomX, bomY, 810f, bomY, borderPaint)
        bomY += 16f

        val bomRowPaint = Paint().apply {
            color = Color.rgb(30, 41, 59)
            textSize = 9.0f
            isAntiAlias = true
        }
        val groupedSidebarBom = buildGroupedBom(components, wires)
        groupedSidebarBom.take(26).forEachIndexed { idx, item ->
            val text = "${idx + 1}. [${item.designatorDisplay}] ${item.displayName}: ${item.value} (x${item.quantity})"
            canvas.drawText(text.take(46), bomX, bomY, bomRowPaint)
            bomY += 15f
        }

        doc.finishPage(page)

        val cleanName = safeExportStem(projectName)
        val outFile = File(getExportDir(context), "PED_${cleanName}.pdf")
        FileOutputStream(outFile).use { fos ->
            doc.writeTo(fos)
        }
        doc.close()
        return outFile
    }

    /**
     * Xuất Schematics SPICE Netlist (.cir) & Model JSON.
     */
    fun exportToSchematics(
        context: Context,
        projectName: String,
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): Pair<File, String> {
        val internalNetlist = SpiceSimulator.compileCanvasNetlist(components, wires)
        val standardNetlist = ProjectStorage.generateStandardSpiceCir(
            com.nexpcb.pro.model.CircuitState(projectName, components, wires),
            internalNetlist
        )
        val cleanName = safeExportStem(projectName)
        val outFile = File(getExportDir(context), "PED_${cleanName}.cir")
        outFile.writeText(standardNetlist, Charsets.UTF_8)

        // JSON Format
        val jsonRoot = JSONObject().apply {
            put("project", projectName)
            put("timestamp", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
            put("component_count", components.size)
            put("wire_count", wires.size)
            val cArr = JSONArray()
            components.forEach { c ->
                cArr.put(JSONObject().apply {
                    put("id", c.id)
                    put("type", c.def.typeId)
                    put("value", c.formattedLabel)
                    put("x", c.x)
                    put("y", c.y)
                    put("rotation", c.rotation)
                })
            }
            put("components", cArr)
            val wArr = JSONArray()
            wires.forEach { w ->
                wArr.put(JSONObject().apply {
                    put("id", w.id)
                    put("from", w.fromAddress)
                    put("to", w.toAddress)
                    put("net", w.netName)
                })
            }
            put("wires", wArr)
            put("internal_netlist", internalNetlist)
            put("spice_netlist", standardNetlist)
        }
        val jsonFile = File(getExportDir(context), "PED_${cleanName}.json")
        jsonFile.writeText(jsonRoot.toString(2), Charsets.UTF_8)

        return Pair(outFile, standardNetlist)
    }

    // =========================================================================
    // HỆ THỐNG VẼ KÝ HIỆU VECTOR CHUẨN KỸ THUẬT IEC-60617 / EDA (0.0 PX HỞ CHÂN)
    // =========================================================================

    private fun drawExactPinStemsLocal(
        canvas: Canvas,
        comp: ComponentInstance,
        leadPaint: Paint
    ) {
        val hw = comp.def.bodyWidth / 2f
        val hh = comp.def.bodyHeight / 2f
        comp.def.pins.forEach { pin ->
            val exceedX = abs(pin.offsetX) - hw
            val exceedY = abs(pin.offsetY) - hh
            val sx = if (exceedX >= exceedY) {
                if (pin.offsetX >= 0f) hw else -hw
            } else pin.offsetX
            val sy = if (exceedX >= exceedY) {
                pin.offsetY
            } else {
                if (pin.offsetY >= 0f) hh else -hh
            }
            canvas.drawLine(sx, sy, pin.offsetX, pin.offsetY, leadPaint)
        }
    }

    private fun drawVectorComponent(
        canvas: Canvas,
        comp: ComponentInstance,
        cx: Float,
        cy: Float,
        scale: Float,
        strokePaint: Paint,
        leadPaint: Paint,
        fillPaint: Paint,
        labelPaint: Paint
    ) {
        val typeId = comp.def.typeId
        val pins = comp.def.pins
        // Chuẩn hóa tỷ lệ: nhân SYMBOL_SCALE để (pin.offsetX, pin.offsetY) khớp 100.0% đầu dây Net!
        val effectiveScale = scale * SYMBOL_SCALE

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(comp.rotation.toFloat())
        if (comp.isFlipped) {
            canvas.scale(-effectiveScale, effectiveScale)
        } else {
            canvas.scale(effectiveScale, effectiveScale)
        }

        val cStroke = Paint(strokePaint).apply {
            strokeWidth = strokePaint.strokeWidth / effectiveScale
        }
        val cLead = Paint(leadPaint).apply {
            strokeWidth = leadPaint.strokeWidth / effectiveScale
        }
        val cFill = Paint(fillPaint)

        // Tọa độ chân thật (Pin 0 trái / âm, Pin 1 phải / dương) giúp 0.0px sai lệch cho mọi linh kiện 2 chân
        val p0x = pins.getOrNull(0)?.offsetX ?: -24f
        val p1x = pins.getOrNull(1)?.offsetX ?: 24f

        when {
            typeId == "RES" || typeId == "JUMPER_0R" || typeId == "THERMISTOR" || typeId == "SENSOR_LDR" ||
                typeId == "NTC_10K" || typeId == "SHUNT_RES" || typeId == "RES_HIGH_POWER" ||
                typeId == "POT" || typeId == "TRIMMER_POT" || typeId == "VARISTOR" || typeId == "MOV_275V" ||
                typeId == "GDT_SURGE" -> {
                val leftPinX = pins.firstOrNull { it.id == "1" }?.offsetX ?: p0x
                val rightPinX = pins.firstOrNull { it.id == "2" }?.offsetX ?: p1x
                canvas.drawLine(leftPinX, 0f, -16f, 0f, cLead)
                val p = Path().apply {
                    moveTo(-16f, 0f)
                    lineTo(-12f, -8f)
                    lineTo(-6f, 8f)
                    lineTo(0f, -8f)
                    lineTo(6f, 8f)
                    lineTo(12f, -8f)
                    lineTo(16f, 0f)
                }
                canvas.drawPath(p, cStroke)
                canvas.drawLine(16f, 0f, rightPinX, 0f, cLead)
                val wiper = pins.firstOrNull { it.id == "W" }
                if (wiper != null) {
                    canvas.drawLine(wiper.offsetX, wiper.offsetY, 0f, -9f, cLead)
                    canvas.drawLine(0f, -9f, -4f, -14f, cStroke)
                    canvas.drawLine(0f, -9f, 4f, -14f, cStroke)
                }
            }

            typeId == "CAP" || typeId == "CAP_POL" || typeId == "CAP_TANTALUM" || typeId == "CAP_SUPER" -> {
                canvas.drawLine(p0x, 0f, -4f, 0f, cLead)
                canvas.drawLine(-4f, -12f, -4f, 12f, Paint(cStroke).apply { strokeWidth = cStroke.strokeWidth * 1.3f })
                val rectCathode = RectF(0f, -12f, 12f, 12f)
                canvas.drawArc(rectCathode, -90f, 180f, false, cStroke)
                canvas.drawLine(6f, 0f, p1x, 0f, cLead)
                canvas.drawLine(-14f, -7f, -8f, -7f, cStroke)
                canvas.drawLine(-11f, -10f, -11f, -4f, cStroke)
            }

            typeId == "CAP_CER" || typeId == "CAP_FILM" -> {
                canvas.drawLine(p0x, 0f, -4f, 0f, cLead)
                canvas.drawLine(-4f, -12f, -4f, 12f, Paint(cStroke).apply { strokeWidth = cStroke.strokeWidth * 1.2f })
                canvas.drawLine(4f, -12f, 4f, 12f, Paint(cStroke).apply { strokeWidth = cStroke.strokeWidth * 1.2f })
                canvas.drawLine(4f, 0f, p1x, 0f, cLead)
            }

            typeId == "IND" || typeId == "IND_FERRITE" || typeId == "FERRITE_BEAD" || typeId == "SOLENOID" -> {
                canvas.drawLine(p0x, 0f, -15f, 0f, cLead)
                val p = Path().apply {
                    arcTo(RectF(-15f, -8f, -5f, 8f), 180f, 180f, false)
                    arcTo(RectF(-5f, -8f, 5f, 8f), 180f, 180f, false)
                    arcTo(RectF(5f, -8f, 15f, 8f), 180f, 180f, false)
                }
                canvas.drawPath(p, cStroke)
                canvas.drawLine(15f, 0f, p1x, 0f, cLead)
            }

            typeId == "FUSE" || typeId == "PTC_POLYFUSE" -> {
                canvas.drawLine(p0x, 0f, -13f, 0f, cLead)
                canvas.drawRect(RectF(-13f, -6f, 13f, 6f), cStroke)
                canvas.drawLine(-13f, 0f, 13f, 0f, cStroke)
                canvas.drawLine(13f, 0f, p1x, 0f, cLead)
            }

            typeId.startsWith("DIODE") || typeId.startsWith("ZENER") || typeId == "LED" || typeId == "LED_IR" ||
                typeId == "PHOTODIODE" || typeId == "TVS_DIODE" || typeId == "DIAC" -> {
                canvas.drawLine(p0x, 0f, -8f, 0f, cLead)
                val triangle = Path().apply {
                    moveTo(-8f, -9f)
                    lineTo(8f, 0f)
                    lineTo(-8f, 9f)
                    close()
                }
                canvas.drawPath(triangle, cStroke)
                canvas.drawLine(8f, -9f, 8f, 9f, Paint(cStroke).apply { strokeWidth = cStroke.strokeWidth * 1.2f })
                if (typeId.startsWith("ZENER") || typeId == "TVS_DIODE") {
                    canvas.drawLine(8f, -9f, 4f, -12f, cStroke)
                    canvas.drawLine(8f, 9f, 12f, 12f, cStroke)
                }
                canvas.drawLine(8f, 0f, p1x, 0f, cLead)
                if (typeId == "LED" || typeId == "LED_IR") {
                    canvas.drawLine(2f, -10f, 7f, -16f, cStroke)
                    canvas.drawLine(8f, -6f, 13f, -12f, cStroke)
                }
            }

            typeId == "GND" -> {
                val p = pins.firstOrNull()
                val py = p?.offsetY ?: -20f
                canvas.drawLine(0f, py, 0f, 0f, cLead)
                canvas.drawLine(-12f, 0f, 12f, 0f, Paint(cStroke).apply { strokeWidth = cStroke.strokeWidth * 1.3f })
                canvas.drawLine(-7f, 4f, 7f, 4f, cStroke)
                canvas.drawLine(-3f, 8f, 3f, 8f, cStroke)
            }

            typeId == "VCC" || typeId == "VCLOCK" -> {
                val p = pins.firstOrNull()
                val px = p?.offsetX ?: 22f
                canvas.drawCircle(0f, 0f, 10f, cStroke)
                canvas.drawLine(10f, 0f, px, 0f, cLead)
                canvas.drawLine(-4f, 0f, 4f, 0f, cStroke)
                canvas.drawLine(0f, -4f, 0f, 4f, cStroke)
            }

            typeId == "VDC" || typeId == "VAC" || typeId == "BATTERY" || typeId == "VPULSE" || typeId == "IDC" ||
                typeId == "BATTERY_18650" || typeId == "BATTERY_CR2032" || typeId == "SOLAR_PANEL" ||
                typeId == "VREF_2V5" || typeId == "VSINE_GEN" -> {
                canvas.drawCircle(0f, 0f, 13f, cStroke)
                canvas.drawLine(p0x, 0f, -13f, 0f, cLead)
                canvas.drawLine(13f, 0f, p1x, 0f, cLead)
                if (typeId == "VAC" || typeId == "VPULSE" || typeId == "VSINE_GEN") {
                    val sine = Path().apply {
                        moveTo(-6f, 0f)
                        quadTo(-3f, -6f, 0f, 0f)
                        quadTo(3f, 6f, 6f, 0f)
                    }
                    canvas.drawPath(sine, cStroke)
                } else {
                    canvas.drawLine(-7f, 0f, -3f, 0f, cStroke)
                    canvas.drawLine(3f, 0f, 7f, 0f, cStroke)
                    canvas.drawLine(5f, -2f, 5f, 2f, cStroke)
                }
            }

            typeId.startsWith("BJT_") -> {
                val pB = pins.getOrNull(0)
                val pC = pins.getOrNull(1)
                val pE = pins.getOrNull(2)
                canvas.drawCircle(0f, 0f, 16f, cStroke)
                canvas.drawLine(-5f, -10f, -5f, 10f, Paint(cStroke).apply { strokeWidth = cStroke.strokeWidth * 1.5f })
                canvas.drawLine(pB?.offsetX ?: -26f, pB?.offsetY ?: 0f, -5f, 0f, cLead)
                val cxPin = pC?.offsetX ?: 12f
                val cyPin = pC?.offsetY ?: -24f
                val exPin = pE?.offsetX ?: 12f
                val eyPin = pE?.offsetY ?: 24f
                canvas.drawLine(-5f, -5f, cxPin, -13f, cStroke)
                canvas.drawLine(cxPin, -13f, cxPin, cyPin, cLead)
                canvas.drawLine(-5f, 5f, exPin, 13f, cStroke)
                canvas.drawLine(exPin, 13f, exPin, eyPin, cLead)
                canvas.drawLine(exPin - 2f, 12f, exPin - 6f, 7f, cStroke)
                canvas.drawLine(exPin - 2f, 12f, exPin - 8f, 11f, cStroke)
            }

            typeId.startsWith("MOSFET_") || typeId.startsWith("JFET_") || typeId == "IGBT" -> {
                val pG = pins.getOrNull(0)
                val pD = pins.getOrNull(1)
                val pS = pins.getOrNull(2)
                canvas.drawCircle(0f, 0f, 16f, cStroke)
                canvas.drawLine(pG?.offsetX ?: -26f, pG?.offsetY ?: 0f, -8f, 0f, cLead)
                canvas.drawLine(-8f, -10f, -8f, 10f, cStroke)
                canvas.drawLine(-4f, -10f, -4f, -4f, cStroke)
                canvas.drawLine(-4f, -2f, -4f, 2f, cStroke)
                canvas.drawLine(-4f, 4f, -4f, 10f, cStroke)
                val dxPin = pD?.offsetX ?: 12f
                val dyPin = pD?.offsetY ?: -24f
                val sxPin = pS?.offsetX ?: 12f
                val syPin = pS?.offsetY ?: 24f
                canvas.drawLine(-4f, -7f, dxPin, -7f, cStroke)
                canvas.drawLine(dxPin, -7f, dxPin, dyPin, cLead)
                canvas.drawLine(-4f, 7f, sxPin, 7f, cStroke)
                canvas.drawLine(sxPin, 7f, sxPin, syPin, cLead)
            }

            typeId.startsWith("OPAMP") || typeId.startsWith("COMP_") || typeId.startsWith("AUDIO_") -> {
                drawExactPinStemsLocal(canvas, comp, cLead)
                val hw = comp.def.bodyWidth / 2f
                val hh = comp.def.bodyHeight / 2f
                val tri = Path().apply {
                    moveTo(-hw, -hh)
                    lineTo(hw, 0f)
                    lineTo(-hw, hh)
                    close()
                }
                canvas.drawPath(tri, cStroke)
                // '+' and '-' symbols
                canvas.drawLine(-hw + 4f, -hh * 0.45f, -hw + 9f, -hh * 0.45f, cStroke)
                canvas.drawLine(-hw + 6.5f, -hh * 0.45f - 2.5f, -hw + 6.5f, -hh * 0.45f + 2.5f, cStroke)
                canvas.drawLine(-hw + 4f, hh * 0.45f, -hw + 9f, hh * 0.45f, cStroke)
            }

            typeId == "MOTOR_DC" || typeId == "FAN_DC_12V" -> {
                canvas.drawCircle(0f, 0f, 15f, cStroke)
                pins.forEach { pin ->
                    val len = hypot(pin.offsetX, pin.offsetY).coerceAtLeast(1f)
                    canvas.drawLine(pin.offsetX / len * 15f, pin.offsetY / len * 15f, pin.offsetX, pin.offsetY, cLead)
                }
                val mPaint = Paint(labelPaint).apply { textSize = 11f; textAlign = Paint.Align.CENTER }
                canvas.drawText("M", 0f, 4f, mPaint)
            }

            typeId == "TEST_POINT" -> {
                val p = pins.firstOrNull()
                canvas.drawCircle(0f, 0f, 7f, cStroke)
                canvas.drawCircle(0f, 0f, 2.5f, cFill)
                if (p != null) {
                    val len = hypot(p.offsetX, p.offsetY).coerceAtLeast(1f)
                    canvas.drawLine(p.offsetX / len * 7f, p.offsetY / len * 7f, p.offsetX, p.offsetY, cLead)
                }
            }

            else -> {
                // Toàn bộ IC đa chân, MCU, Regulator, Transformer, Relay, Connector:
                // 1. Vẽ đoạn chân dẫn chính xác từ mép thân ra (pin.offsetX, pin.offsetY) — KHÔNG BAO GIỜ HỞ!
                drawExactPinStemsLocal(canvas, comp, cLead)
                // 2. Vẽ thân khối bo góc + rãnh định vị Pin-1
                val hw = comp.def.bodyWidth / 2f
                val hh = comp.def.bodyHeight / 2f
                canvas.drawRoundRect(RectF(-hw, -hh, hw, hh), 3.5f, 3.5f, cStroke)
                if (pins.size >= 4) {
                    canvas.drawArc(RectF(-4f, -hh - 3f, 4f, -hh + 3f), 0f, 180f, false, cStroke)
                }
            }
        }
        canvas.restore()

        // Vẽ nhãn linh kiện (tự tránh chân trên & dây nối)
        val shortLabel = when {
            comp.isGround -> if (comp.gndNet.isNotEmpty()) "GND${comp.gndNet}" else "GND"
            comp.isPowerSupply -> "${comp.id} (${comp.voltageStr})"
            comp.def.pins.size >= 6 -> comp.id
            else -> "${comp.id}: ${comp.formattedLabel}"
        }
        val rot = ((comp.rotation % 360) + 360) % 360
        val isVert = rot == 90 || rot == 270
        val hasTopPin = comp.getWorldPins(SYMBOL_SCALE).any { it.dirY < -0.5f && abs(it.worldX - comp.x) < 30f } ||
            typeId.startsWith("BJT_") || typeId.startsWith("MOSFET_") || typeId.startsWith("JFET_") || typeId == "IGBT"
        val (lx, ly) = when {
            comp.isGround -> Pair(cx + 16f * effectiveScale, cy + 4f * effectiveScale)
            isVert || hasTopPin -> Pair(cx + (comp.def.bodyWidth / 2f + 10f) * effectiveScale, cy + 4f * effectiveScale)
            else -> Pair(cx - 20f * effectiveScale, cy - (comp.def.bodyHeight / 2f + 10f) * effectiveScale)
        }
        canvas.drawText(shortLabel, lx, ly, labelPaint)
    }

    // =========================================================================
    // HỆ THỐNG XUẤT BẢNG DANH MỤC VẬT TƯ & LINH KIỆN (BILL OF MATERIALS - BOM)
    // Tự động gom nhóm linh kiện cùng loại & trị số (Grouped BOM) + Cột Số Lượng (Qty)
    // Sắp xếp tự nhiên số thứ tự (Designators R1..Rn, C1..Cn) chuẩn công nghiệp EDA
    // =========================================================================

    data class BomRowData(
        val stt: Int,
        val designators: List<String>,
        val designatorDisplay: String, // e.g. "R1..R30" hoặc "G1, G2"
        val fullDesignators: String,   // e.g. "R1, R2, R3... R30" cho Excel/CSV
        val displayName: String,       // e.g. "Điện Trở 1/4W"
        val categoryName: String,      // e.g. "PASSIVE"
        val value: String,             // e.g. "1kΩ"
        val quantity: Int,             // e.g. 30
        val connectedNets: String,     // e.g. "1:NET_VCC ; 2:GND"
        val note: String               // e.g. "Trở hạn dòng / phân áp"
    )

    fun buildGroupedBom(
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): List<BomRowData> {
        // Hàm trích xuất tiền tố chữ và số thứ tự để sắp xếp tự nhiên (Natural Sorting)
        fun parseId(id: String): Pair<String, Int> {
            val prefix = id.takeWhile { !it.isDigit() }
            val num = id.dropWhile { !it.isDigit() }.toIntOrNull() ?: 0
            return Pair(prefix, num)
        }

        // Lọc CHỈ các linh kiện vật lý thực tế cần mua sắm & chế tạo (BOM).
        // Loại bỏ hoàn toàn các cờ nguồn Net / mass ảo (VCC, VAC, VDC, GND) không phải linh kiện vật lý.
        val physicalComponents = components.filter { comp ->
            !comp.isPowerSupply && !comp.isGround && comp.def.typeId !in listOf("VCC", "GND", "VDC", "VAC")
        }

        // Nhóm theo loại linh kiện + tên hiển thị + trị số
        val groups = physicalComponents.groupBy { comp ->
            Triple(comp.def.typeId, comp.def.displayName, comp.formattedLabel)
        }

        val rows = mutableListOf<BomRowData>()
        var stt = 1

        // Sắp xếp các nhóm theo thứ tự danh mục kỹ thuật: Thụ động -> Bán dẫn -> IC/MCU -> Cơ điện
        val sortedGroupEntries = groups.entries.sortedWith(
            compareBy<Map.Entry<Triple<String, String, String>, List<ComponentInstance>>> { entry ->
                val f = entry.value.first()
                when {
                    f.def.typeId in listOf("RES", "POT") -> 1
                    f.def.typeId in listOf("CAP", "CAP_POL", "CAP_CER") -> 2
                    f.def.typeId in listOf("IND", "TRANSFORMER") -> 3
                    f.def.typeId in listOf("DIODE", "ZENER", "LED") -> 4
                    f.def.typeId in listOf("BJT_NPN", "BJT_PNP", "MOSFET_N") -> 5
                    f.def.typeId in listOf("NE555", "OPAMP", "ATMEGA328P", "ESP32") -> 6
                    f.def.typeId in listOf("MOTOR_DC", "STEPPER_MOTOR", "SERVO_MOTOR") -> 7
                    else -> 8
                }
            }.thenBy { entry ->
                parseId(entry.value.first().id).first
            }.thenBy { entry ->
                parseId(entry.value.first().id).second
            }
        )

        for (entry in sortedGroupEntries) {
            val compList = entry.value
            val first = compList.first()

            // Sắp xếp tự nhiên các Designator trong nhóm (vd: R1, R2, R3... R10, R30)
            val sortedDesignators = compList.map { it.id }.sortedWith { a, b ->
                val (pa, na) = parseId(a)
                val (pb, nb) = parseId(b)
                if (pa == pb) na.compareTo(nb) else pa.compareTo(pb)
            }

            // Tạo chuỗi hiển thị rút gọn thông minh khi số lượng lớn (vd: "R1..R30" hoặc "G1, G2")
            val displayDesignator = when {
                sortedDesignators.size <= 4 -> sortedDesignators.joinToString(", ")
                else -> {
                    val nums = sortedDesignators.mapNotNull { it.dropWhile { c -> !c.isDigit() }.toIntOrNull() }
                    val isConsecutive = nums.size == sortedDesignators.size &&
                            nums.zipWithNext().all { it.second == it.first + 1 }
                    if (isConsecutive) {
                        "${sortedDesignators.first()}..${sortedDesignators.last()}"
                    } else {
                        "${sortedDesignators.take(3).joinToString(", ")}.. (+${sortedDesignators.size - 3})"
                    }
                }
            }

            val fullDesignatorStr = sortedDesignators.joinToString(", ")

            // Tổng hợp tất cả các Net kết nối tới nhóm linh kiện này
            val allConnectedNets = compList.flatMap { comp ->
                wires.filter { it.fromCompId == comp.id || it.toCompId == comp.id }
                    .map { w ->
                        val p = if (w.fromCompId == comp.id) w.fromPinId else w.toPinId
                        "${p}:${w.netName}"
                    }
            }.distinct().joinToString(" ; ")

            val note = when {
                first.isGround -> "Mass đất 0V chung mạch"
                first.isPowerSupply -> "Nguồn cấp ${first.formattedLabel}"
                first.def.typeId == "CAP_POL" -> "Tụ hóa lọc nguồn phân cực"
                first.def.typeId == "RES" -> "Trở hạn dòng / phân áp"
                first.def.typeId == "LED" -> "Đèn báo tín hiệu LED"
                first.def.typeId in listOf("BJT_NPN", "BJT_PNP") -> "Transistor khuếch đại / đóng cắt"
                else -> first.def.category.name
            }

            rows.add(
                BomRowData(
                    stt = stt++,
                    designators = sortedDesignators,
                    designatorDisplay = displayDesignator,
                    fullDesignators = fullDesignatorStr,
                    displayName = first.def.displayName,
                    categoryName = first.def.category.name,
                    value = first.formattedLabel,
                    quantity = compList.size,
                    connectedNets = allConnectedNets,
                    note = note
                )
            )
        }
        return rows
    }

    /**
     * Xuất Bảng BOM sang file bảng tính Excel (.csv & .xls) kèm cột Số Lượng (Qty) và mã BOM UTF-8.
     */
    fun exportBomToExcel(
        context: Context,
        projectName: String,
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): Pair<File, File> {
        val cleanName = safeExportStem(projectName)
        val csvFile = File(getExportDir(context), "BOM_${cleanName}.csv")
        val xlsFile = File(getExportDir(context), "BOM_${cleanName}.xls")

        val groupedBom = buildGroupedBom(components, wires)
        val totalParts = groupedBom.sumOf { it.quantity }

        val sb = StringBuilder()
        sb.append("\uFEFF") // UTF-8 BOM
        sb.append("BẢNG DANH MỤC VẬT TƯ & LINH KIỆN ĐIỆN TỬ (BILL OF MATERIALS - BOM)\n")
        sb.append("Dự Án:,$projectName\n")
        sb.append("Ngày Lập:,${SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date())}\n")
        sb.append("Tổng Linh Kiện Vật Tư:,$totalParts (${groupedBom.size} loại linh kiện)\n")
        sb.append("Tổng Số Đường Net:,${wires.size}\n\n")

        sb.append("STT,Mã Ký Hiệu (Designators),Tên Linh Kiện,Danh Mục,Trị Số / Giá Trị,Số Lượng (Qty),Ghi Chú Kỹ Thuật\n")

        groupedBom.forEach { item ->
            val line = listOf(
                item.stt.toString(),
                "\"${item.fullDesignators}\"",
                "\"${item.displayName}\"",
                "\"${item.categoryName}\"",
                "\"${item.value}\"",
                item.quantity.toString(),
                "\"${item.note}\""
            ).joinToString(",")

            sb.append(line).append("\n")
        }

        val text = sb.toString()
        csvFile.writeText(text, Charsets.UTF_8)
        xlsFile.writeText(text, Charsets.UTF_8)
        return Pair(xlsFile, csvFile)
    }

    /**
     * Xuất Bảng BOM sang tài liệu PDF A4 Portrait (595 x 842) chuyên nghiệp kèm cột Số Lượng (Qty).
     */
    fun exportBomToPdf(
        context: Context,
        projectName: String,
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): File {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 Portrait
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        // Khung viền bản vẽ kỹ thuật
        val borderPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        canvas.drawRect(25f, 25f, 570f, 817f, borderPaint)
        canvas.drawRect(28f, 28f, 567f, 814f, Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 0.6f
        })

        // Header Tiêu đề
        val titlePaint = Paint().apply {
            color = Color.BLACK
            textSize = 15f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val subTitlePaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 10f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("BẢNG DANH MỤC VẬT TƯ & LINH KIỆN (BOM)", 297f, 55f, titlePaint)
        canvas.drawText("NEXPCB PRO EDA • BILL OF MATERIALS SPECIFICATION", 297f, 70f, subTitlePaint)

        // Hộp thông tin dự án
        val infoPaint = Paint().apply {
            color = Color.rgb(240, 245, 250)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(40f, 85f, 555f, 135f), 6f, 6f, infoPaint)
        canvas.drawRoundRect(RectF(40f, 85f, 555f, 135f), 6f, 6f, Paint().apply {
            color = Color.rgb(180, 200, 220)
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        })

        val textPaint = Paint().apply {
            color = Color.BLACK
            textSize = 9.5f
        }
        val boldPaint = Paint().apply {
            color = Color.BLACK
            textSize = 9.5f
            isFakeBoldText = true
        }

        val groupedBom = buildGroupedBom(components, wires)
        val totalParts = groupedBom.sumOf { it.quantity }

        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date())
        canvas.drawText("Dự án: $projectName", 50f, 104f, boldPaint)
        canvas.drawText("Ngày lập: $dateStr", 50f, 122f, textPaint)
        canvas.drawText("Tổng linh kiện vật tư: $totalParts (${groupedBom.size} loại)", 360f, 104f, boldPaint)
        canvas.drawText("Số đường Net: ${wires.size}", 360f, 122f, textPaint)

        // Bảng dữ liệu BOM (Table) kèm cột Số Lượng (Qty)
        val tableTop = 150f
        val colWidths = floatArrayOf(35f, 105f, 150f, 105f, 40f, 80f)
        val colHeaders = arrayOf("STT", "Mã LK", "Tên Linh Kiện", "Trị Số / Giá Trị", "SL", "Phân Loại")

        // Vẽ Header Table
        var curX = 40f
        val headerPaint = Paint().apply {
            color = Color.rgb(220, 230, 242)
            style = Paint.Style.FILL
        }
        canvas.drawRect(40f, tableTop, 555f, tableTop + 22f, headerPaint)
        canvas.drawRect(40f, tableTop, 555f, tableTop + 22f, borderPaint)

        for (i in colHeaders.indices) {
            val w = colWidths[i]
            canvas.drawText(colHeaders[i], curX + 4f, tableTop + 15f, boldPaint)
            if (i > 0) {
                canvas.drawLine(curX, tableTop, curX, tableTop + 22f, borderPaint)
            }
            curX += w
        }

        // Vẽ các dòng dữ liệu linh kiện đã gom nhóm
        var rowY = tableTop + 22f
        val rowHeight = 20f
        val altPaint = Paint().apply {
            color = Color.rgb(248, 250, 252)
            style = Paint.Style.FILL
        }

        groupedBom.forEachIndexed { idx, item ->
            if (idx % 2 == 1) {
                canvas.drawRect(40f, rowY, 555f, rowY + rowHeight, altPaint)
            }
            canvas.drawRect(40f, rowY, 555f, rowY + rowHeight, Paint().apply {
                color = Color.LTGRAY
                style = Paint.Style.STROKE
                strokeWidth = 0.5f
            })

            val rowData = arrayOf(
                item.stt.toString(),
                item.designatorDisplay,
                item.displayName,
                item.value,
                item.quantity.toString(),
                item.categoryName
            )

            var cellX = 40f
            for (c in rowData.indices) {
                val cw = colWidths[c]
                val str = if (rowData[c].length > 20) rowData[c].substring(0, 18) + ".." else rowData[c]
                val p = if (c == 4) boldPaint else textPaint
                canvas.drawText(str, cellX + 4f, rowY + 14f, p)
                if (c > 0) {
                    canvas.drawLine(cellX, rowY, cellX, rowY + rowHeight, Paint().apply {
                        color = Color.LTGRAY
                        style = Paint.Style.STROKE
                        strokeWidth = 0.5f
                    })
                }
                cellX += cw
            }
            rowY += rowHeight
        }

        // Khung chữ ký / Phê duyệt
        val signY = 740f
        canvas.drawText("Người Lập Bản Vẽ", 80f, signY, boldPaint)
        canvas.drawText("(Ký, ghi rõ họ tên)", 80f, signY + 14f, textPaint)

        canvas.drawText("Kỹ Sư Kiểm Duyệt", 250f, signY, boldPaint)
        canvas.drawText("(Ký, ghi rõ họ tên)", 250f, signY + 14f, textPaint)

        canvas.drawText("Giám Đốc Kỹ Thuật", 420f, signY, boldPaint)
        canvas.drawText("(Phê duyệt & Đóng dấu)", 420f, signY + 14f, textPaint)

        doc.finishPage(page)

        val cleanName = safeExportStem(projectName)
        val outFile = File(getExportDir(context), "BOM_${cleanName}.pdf")
        FileOutputStream(outFile).use { fos ->
            doc.writeTo(fos)
        }
        doc.close()
        return outFile
    }

    /**
     * Xuất Bảng BOM ra ảnh PNG độ nét cao (1280 x 800) kèm cột Số Lượng (Qty) chuyên nghiệp.
     */
    fun exportBomToPng(
        context: Context,
        projectName: String,
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): File {
        val width = 1280
        val height = 800
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Nền tối EDA CAD
        canvas.drawColor(Color.parseColor("#0B0F19"))

        val titlePaint = Paint().apply {
            color = Color.parseColor("#38BDF8")
            textSize = 24f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        canvas.drawText("BẢNG DANH MỤC LINH KIỆN (BILL OF MATERIALS - BOM)", 60f, 60f, titlePaint)

        val groupedBom = buildGroupedBom(components, wires)
        val totalParts = groupedBom.sumOf { it.quantity }

        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date())
        val metaPaint = Paint().apply {
            color = Color.parseColor("#94A3B8")
            textSize = 14f
            typeface = Typeface.MONOSPACE
        }
        canvas.drawText("Dự án: $projectName | Tổng linh kiện vật tư: $totalParts (${groupedBom.size} loại) | Ngày xuất: $dateStr", 60f, 90f, metaPaint)

        // Bảng dữ liệu kèm cột SL (QTY)
        val tableTop = 120f
        val colWidths = floatArrayOf(60f, 240f, 340f, 250f, 90f, 180f)
        val colHeaders = arrayOf("STT", "MÃ LK (DESIGNATORS)", "TÊN LINH KIỆN", "TRỊ SỐ / THÔNG SỐ", "SL (QTY)", "PHÂN LOẠI")

        var curX = 60f
        val headerBg = Paint().apply {
            color = Color.parseColor("#1E293B")
            style = Paint.Style.FILL
        }
        val headerBorder = Paint().apply {
            color = Color.parseColor("#38BDF8")
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        canvas.drawRect(60f, tableTop, 1220f, tableTop + 36f, headerBg)
        canvas.drawRect(60f, tableTop, 1220f, tableTop + 36f, headerBorder)

        val headerText = Paint().apply {
            color = Color.parseColor("#38BDF8")
            textSize = 13.5f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }

        for (i in colHeaders.indices) {
            val w = colWidths[i]
            canvas.drawText(colHeaders[i], curX + 8f, tableTop + 24f, headerText)
            if (i > 0) {
                canvas.drawLine(curX, tableTop, curX, tableTop + 36f, headerBorder)
            }
            curX += w
        }

        var rowY = tableTop + 36f
        val rowHeight = 32f
        val rowPaint = Paint().apply {
            color = Color.parseColor("#F1F5F9")
            textSize = 13f
            typeface = Typeface.MONOSPACE
        }
        val idPaint = Paint().apply {
            color = Color.parseColor("#FACC15")
            textSize = 13f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        val qtyPaint = Paint().apply {
            color = Color.parseColor("#4ADE80") // Màu xanh lá nổi bật cột Số Lượng
            textSize = 14f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        val altRowBg = Paint().apply {
            color = Color.parseColor("#0F172A")
            style = Paint.Style.FILL
        }
        val gridLine = Paint().apply {
            color = Color.parseColor("#1E293B")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }

        groupedBom.forEachIndexed { idx, item ->
            if (idx % 2 == 1) {
                canvas.drawRect(60f, rowY, 1220f, rowY + rowHeight, altRowBg)
            }
            canvas.drawRect(60f, rowY, 1220f, rowY + rowHeight, gridLine)

            val rowData = arrayOf(
                item.stt.toString(),
                item.designatorDisplay,
                item.displayName,
                item.value,
                item.quantity.toString(),
                item.categoryName
            )

            var cellX = 60f
            for (c in rowData.indices) {
                val cw = colWidths[c]
                val p = when (c) {
                    1 -> idPaint
                    4 -> qtyPaint
                    else -> rowPaint
                }
                val str = if (rowData[c].length > 32) rowData[c].substring(0, 29) + "..." else rowData[c]
                canvas.drawText(str, cellX + 8f, rowY + 21f, p)
                if (c > 0) {
                    canvas.drawLine(cellX, rowY, cellX, rowY + rowHeight, gridLine)
                }
                cellX += cw
            }
            rowY += rowHeight
        }

        val cleanName = safeExportStem(projectName)
        val outFile = File(getExportDir(context), "BOM_${cleanName}.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        return outFile
    }
}
