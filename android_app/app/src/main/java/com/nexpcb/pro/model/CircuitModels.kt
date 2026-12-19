package com.nexpcb.pro.model

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import kotlin.math.abs
import kotlin.math.hypot

const val SYMBOL_SCALE = 1.9f

/** Gắn đơn vị nếu người dùng chỉ nhập số (vd "24" -> "24V"). */
fun withUnit(raw: String, unit: String): String {
    val s = raw.trim()
    if (s.isEmpty()) return "0$unit"
    val last = s.last()
    return if (last.isDigit() || last == '.') s + unit else s
}

enum class ComponentCategory(val title: String, val icon: String) {
    SOURCES("Nguồn", "⚡"),
    PASSIVE("Thụ Động RLC", "🎛️"),
    SEMICONDUCTORS("Bán Dẫn", "💡"),
    ELECTROMECH("Cơ Điện & Tải", "🔌"),
    ICS("IC Analog & Nguồn", "📟"),
    DIGITAL("Logic Số 74HC", "🔲"),
    DISPLAY_SENSOR("Hiển Thị & Cảm Biến", "🖥️"),
    MCU("Vi Điều Khiển", "💻"),
    CONNECTORS("Đầu Nối & Bảo Vệ", "🔗"),
    INSTRUMENTS("Thiết Bị Đo Ảo", "📊")
}

data class Pin(
    val id: String,
    val name: String,
    val offsetX: Float,
    val offsetY: Float,
    val isOutput: Boolean = false
)

/**
 * Địa chỉ vật lý & tọa độ thực trên Canvas của từng chân linh kiện (ví dụ: "C1.1", "C1.2", "L1.2").
 * Tự động xoay theo góc rotation (0, 90, 180, 270) và lật gương (isFlipped).
 */
data class PinWorldAnchor(
    val compId: String,
    val pinId: String,
    val pinName: String,
    val worldX: Float,
    val worldY: Float,
    val dirX: Float,
    val dirY: Float
) {
    val address: String get() = "$compId.$pinId"
}

/**
 * Vùng bao hình chữ nhật (Bounding Box) ôm vừa khít thân linh kiện trên Canvas.
 * Hỗ trợ kiểm tra chồng lấn (intersects) khi kéo thả linh kiện.
 */
data class ComponentBoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun intersects(other: ComponentBoundingBox, padding: Float = 2f): Boolean {
        return (left - padding < other.right) &&
                (right + padding > other.left) &&
                (top - padding < other.bottom) &&
                (bottom + padding > other.top)
    }
}

data class ComponentDefinition(
    val typeId: String,
    val displayName: String,
    val category: ComponentCategory,
    val icon: String,
    val defaultValue: String,
    val idPrefix: String = "U",
    val presetValues: List<String> = listOf(defaultValue),
    // Kích thước cơ sở của vùng bao thân linh kiện (chưa nhân SYMBOL_SCALE)
    val bodyWidth: Float = 38f,
    val bodyHeight: Float = 26f,
    val pins: List<Pin> = emptyList(),
    // Explicit canonical PCB footprint assignment (null for virtual-only symbols like GND/VCC/Oscilloscope)
    val defaultFootprintId: String? = FootprintLibrary.defaultFootprintForType(typeId)
) {
    val isPcbCapable: Boolean get() = typeId !in setOf("GND", "VCC", "VCLOCK", "OSC_4CH", "DMM", "LOGIC_ANALYZER", "SPECTRUM_ANALYZER")
}

data class ComponentInstance(
    val id: String,
    val def: ComponentDefinition,
    val x: Float,
    val y: Float,
    val rotation: Int = 0, // 0, 90, 180, 270
    val isFlipped: Boolean = false,
    val value: String = def.defaultValue,
    // Thuộc tính chuyên sâu cho ký hiệu Nguồn VCC / VDC / VAC khi chạm giữ
    val supplyMode: String = if (def.typeId == "VAC") "AC" else "DC", // "DC" hoặc "AC"
    val voltageStr: String = "12V",
    val currentLimitStr: String = "2A",
    val frequencyStr: String = "50Hz",
    // Chỉ dùng cho ký hiệu GND: "" = GND chung (mọi GND trống đều nối nhau); "1","2".. = net cách ly GNDx
    val gndNet: String = "",
    // Explicit per-instance PCB footprint ID (user-assignable; defaults to def.defaultFootprintId)
    val footprintId: String? = def.defaultFootprintId,
    // Optional manufacturer-specific production part selected for this instance.
    // Generic/educational symbols remain valid when this is null.
    val productionPartId: String? = null
) {
    val isPowerSupply: Boolean
        get() = def.typeId in listOf("VCC", "VDC", "VAC")

    val isGround: Boolean
        get() = def.typeId == "GND"

    /** Tên nút điện thế của ký hiệu GND: "0" (chung) hoặc "GNDNET_x" (cách ly). */
    val groundNodeName: String
        get() = if (gndNet.isBlank()) "0" else "GNDNET_${gndNet.trim()}"

    val formattedLabel: String
        get() = when {
            isGround -> "GND${gndNet.trim()}"
            isPowerSupply -> {
                val v = withUnit(voltageStr, "V")
                val a = withUnit(currentLimitStr, "A")
                if (supplyMode == "AC") "AC $v/$a (${withUnit(frequencyStr, "Hz")})" else "DC $v/$a"
            }
            else -> value
        }

    /**
     * Tính toán Vùng Bao (Bounding Box) thực tế trên Canvas theo kích thước linh kiện và góc xoay 0/90/180/270.
     * Lưu ý: Vùng bao chỉ ôm vừa đủ thân linh kiện để các chân Pin ở rìa vẫn có thể chạm vào chân linh kiện kế bên!
     */
    fun getBoundingBox(scale: Float = SYMBOL_SCALE): ComponentBoundingBox {
        val rot = ((rotation % 360) + 360) % 360
        val isRotated90 = (rot == 90 || rot == 270)
        val halfW = ((if (isRotated90) def.bodyHeight else def.bodyWidth) * scale) / 2f
        val halfH = ((if (isRotated90) def.bodyWidth else def.bodyHeight) * scale) / 2f
        return ComponentBoundingBox(
            left = x - halfW,
            top = y - halfH,
            right = x + halfW,
            bottom = y + halfH
        )
    }

    /**
     * Tính toán danh sách tọa độ thực (worldX, worldY) và hướng thoát dây (dirX, dirY)
     * cho tất cả các chân của linh kiện sau khi áp dụng lật gương và xoay 90°/180°/270°.
     */
    fun getWorldPins(scale: Float = SYMBOL_SCALE): List<PinWorldAnchor> {
        val rot = ((rotation % 360) + 360) % 360
        val halfW = def.bodyWidth / 2f
        val halfH = def.bodyHeight / 2f
        return def.pins.map { pin ->
            val fx = if (isFlipped) -pin.offsetX else pin.offsetX
            val fy = pin.offsetY

            // Determine local outward exit normal from whichever SafeBox edge the pin protrudes past
            val exceedX = abs(fx) - halfW
            val exceedY = abs(fy) - halfH
            val (localDx, localDy) = if (exceedX >= exceedY) {
                Pair(if (fx >= 0f) 1f else -1f, 0f)
            } else {
                Pair(0f, if (fy >= 0f) 1f else -1f)
            }

            val (rx, ry) = when (rot) {
                90 -> Pair(-fy, fx)
                180 -> Pair(-fx, -fy)
                270 -> Pair(fy, -fx)
                else -> Pair(fx, fy)
            }

            val (dx, dy) = when (rot) {
                90 -> Pair(-localDy, localDx)
                180 -> Pair(-localDx, -localDy)
                270 -> Pair(localDy, -localDx)
                else -> Pair(localDx, localDy)
            }

            val wx = x + rx * scale
            val wy = y + ry * scale

            PinWorldAnchor(
                compId = id,
                pinId = pin.id,
                pinName = pin.name,
                worldX = wx,
                worldY = wy,
                dirX = dx,
                dirY = dy
            )
        }
    }

    fun getPinAnchor(pinId: String?, scale: Float = SYMBOL_SCALE): PinWorldAnchor {
        val all = getWorldPins(scale)
        if (pinId != null) {
            all.find { it.pinId.equals(pinId, ignoreCase = true) }?.let { return it }
        }
        return all.firstOrNull() ?: PinWorldAnchor(id, "1", "1", x, y, 1f, 0f)
    }
}

/**
 * Đường kết nối Net chính xác từ Chân [fromPinId] của [fromCompId] tới Chân [toPinId] của [toCompId].
 */
data class WireConnection(
    val id: String,
    val fromCompId: String,
    val toCompId: String,
    val netName: String = "NET",
    val fromPinId: String = "",
    val toPinId: String = ""
) {
    val fromAddress: String get() = if (fromPinId.isNotEmpty()) "$fromCompId.$fromPinId" else fromCompId
    val toAddress: String get() = if (toPinId.isNotEmpty()) "$toCompId.$toPinId" else toCompId
}

/**
 * Tự động chọn cặp chân đối diện có khoảng cách hợp lý nhất giữa 2 linh kiện khi nối nhanh.
 */
fun selectBestPinPair(
    fromComp: ComponentInstance,
    toComp: ComponentInstance,
    existingWires: List<WireConnection> = emptyList()
): Pair<PinWorldAnchor, PinWorldAnchor> {
    val fromPins = fromComp.getWorldPins()
    val toPins = toComp.getWorldPins()

    var bestFrom = fromPins.first()
    var bestTo = toPins.first()
    var bestScore = Float.MAX_VALUE

    for (fp in fromPins) {
        val fpUsed = existingWires.count {
            (it.fromCompId == fromComp.id && it.fromPinId == fp.pinId) ||
                    (it.toCompId == fromComp.id && it.toPinId == fp.pinId)
        }
        for (tp in toPins) {
            val tpUsed = existingWires.count {
                (it.fromCompId == toComp.id && it.fromPinId == tp.pinId) ||
                        (it.toCompId == toComp.id && it.toPinId == tp.pinId)
            }
            val dist = hypot(tp.worldX - fp.worldX, tp.worldY - fp.worldY)
            val penalty = (fpUsed + tpUsed) * 45f
            val score = dist + penalty
            if (score < bestScore) {
                bestScore = score
                bestFrom = fp
                bestTo = tp
            }
        }
    }
    return Pair(bestFrom, bestTo)
}

data class LabTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val specs: List<String>,
    val aiDiagnosis: String,
    val category: String = "ALL" // "POWER", "MOTOR", "OSC", "ANALOG", "MCU"
)

data class ProjectItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val componentCount: Int,
    val lastModified: String,
    val icon: String = "⚡",
    val templateId: String = "buck_12v",
    val category: String = "ALL"
)

data class CircuitState(
    val projectName: String,
    val components: List<ComponentInstance>,
    val wires: List<WireConnection>
)

data class TelemetryData(
    val id: String,
    val type: String,
    val status: String,
    val values: Map<String, Double>
)

enum class Package3DType {
    AXIAL,
    RADIAL_CAP,
    DIP,
    SMD_CHIP,
    TO220,
    MODULE_BOARD,
    CYLINDER_MOTOR,
    TRANSFORMER_BLOCK,
    RELAY_BOX,
    HEADER_PIN,
    DISPLAY_LCD,
    DISPLAY_7SEG,
    LED_5MM
}

data class PcbPackage3D(
    val footprintName: String,
    val bodyType: Package3DType,
    val lengthMm: Float,
    val widthMm: Float,
    val heightMm: Float,
    val bodyColorHex: Long,
    val hasHeatsink: Boolean = false
)

fun ComponentDefinition.resolvePcb3D(): PcbPackage3D {
    return when (typeId) {
        "RES", "FUSE", "PTC_POLYFUSE", "FERRITE_BEAD", "THERMISTOR", "VARISTOR", "SENSOR_LDR" ->
            PcbPackage3D("AXIAL-0.4", Package3DType.AXIAL, 9.0f, 3.2f, 3.2f, 0xFFD97706)
        "DIODE", "DIODE_SCHOTTKY", "ZENER", "TVS_DIODE", "DIAC", "PHOTODIODE" ->
            PcbPackage3D("DO-41", Package3DType.AXIAL, 7.5f, 3.0f, 3.0f, 0xFF1E293B)
        "CAP", "CAP_POL", "CAP_TANTALUM" ->
            PcbPackage3D("RAD-ELEC-10MM", Package3DType.RADIAL_CAP, 10.0f, 10.0f, 14.0f, 0xFF1D4ED8)
        "CAP_CER" ->
            PcbPackage3D("RAD-0.2", Package3DType.RADIAL_CAP, 5.0f, 3.0f, 5.5f, 0xFFB45309)
        "IND", "IND_FERRITE" ->
            PcbPackage3D("IND-TOROID-12", Package3DType.RADIAL_CAP, 12.0f, 12.0f, 8.0f, 0xFF334155)
        "POT" ->
            PcbPackage3D("POT-3296W", Package3DType.RELAY_BOX, 9.5f, 9.5f, 10.0f, 0xFF0284C7)
        "CRYSTAL" ->
            PcbPackage3D("HC49-US", Package3DType.AXIAL, 11.0f, 4.6f, 4.0f, 0xFF94A3B8)
        "LED", "LED_RGB" ->
            PcbPackage3D("LED-5MM", Package3DType.LED_5MM, 5.0f, 5.0f, 8.6f, 0xFF10B981)
        "BJT_NPN", "BJT_PNP", "JFET_N", "TL431" ->
            PcbPackage3D("TO-92", Package3DType.TO220, 4.8f, 3.8f, 4.8f, 0xFF0F172A)
        "MOSFET_N", "MOSFET_P", "IGBT", "SCR", "TRIAC", "REG_7805", "REG_7905", "REG_LM317", "REG_AMS1117_3V3" ->
            PcbPackage3D("TO-220AB", Package3DType.TO220, 10.2f, 4.5f, 15.0f, 0xFF0F172A, hasHeatsink = true)
        "BRIDGE_RECT" ->
            PcbPackage3D("KBP-4", Package3DType.DIP, 14.5f, 4.0f, 11.0f, 0xFF1E293B)
        "RELAY" ->
            PcbPackage3D("RELAY-SRD-5V", Package3DType.RELAY_BOX, 19.0f, 15.5f, 15.8f, 0xFF2563EB)
        "TRANSFORMER" ->
            PcbPackage3D("EI-35-PCB", Package3DType.TRANSFORMER_BLOCK, 36.0f, 30.0f, 26.0f, 0xFFF59E0B)
        "MOTOR_DC", "MOTOR_3PH", "STEPPER_MOTOR", "SERVO_MOTOR" ->
            PcbPackage3D("MTR-MOUNT", Package3DType.CYLINDER_MOTOR, 28.0f, 28.0f, 22.0f, 0xFF64748B)
        "NE555", "OPAMP", "OPAMP_TL072", "OPAMP_LM741", "OPAMP_NE5532", "COMP_LM393", "OPTOCOUPLER", "IR2110" ->
            PcbPackage3D("DIP-8", Package3DType.DIP, 9.8f, 6.4f, 4.5f, 0xFF0F172A)
        "IC_74HC00", "IC_74HC02", "IC_74HC04", "IC_74HC08", "IC_74HC14", "IC_74HC32", "IC_74HC86",
        "IC_74HC74", "IC_74HC138", "IC_74HC595", "IC_CD4017", "L298N",
        "GATE_AND", "GATE_OR", "GATE_NOT", "GATE_NAND", "GATE_NOR", "GATE_XOR" ->
            PcbPackage3D("DIP-14/16", Package3DType.DIP, 19.0f, 7.6f, 4.5f, 0xFF0F172A)
        "ESP32", "ATMEGA328P", "ATMEGA2560", "AT89C51", "STM32F103", "STEP_DRIVER", "BUCK_LM2596", "BOOST_MT3608", "VFD_INVERTER" ->
            PcbPackage3D("MODULE-${typeId}", Package3DType.MODULE_BOARD, 26.0f, 18.0f, 6.5f, 0xFF1E293B)
        "LCD_1602" ->
            PcbPackage3D("LCD-16x2", Package3DType.DISPLAY_LCD, 36.0f, 18.0f, 10.0f, 0xFF15803D)
        "SEG7_CC" ->
            PcbPackage3D("7SEG-0.56", Package3DType.DISPLAY_7SEG, 12.6f, 19.0f, 8.0f, 0xFF1E293B)
        "SWITCH_SPST", "SWITCH_SPDT", "SWITCH_DPDT", "PUSH_BUTTON", "BUZZER", "SPEAKER", "LAMP" ->
            PcbPackage3D("THT-SW-6MM", Package3DType.RELAY_BOX, 8.0f, 8.0f, 6.5f, 0xFF334155)
        "USB_C", "DC_BARREL_JACK", "SCREW_TERM_2P", "SCREW_TERM_3P", "JST_XH_2P", "JST_XH_4P" ->
            PcbPackage3D("CONN-${typeId}", Package3DType.RELAY_BOX, 10.0f, 8.0f, 7.0f, 0xFF475569)
        "PIN_HDR_1X2", "PIN_HDR_1X4", "PIN_HDR_2X3", "TEST_POINT", "MOUNTING_HOLE_M3" ->
            PcbPackage3D("HDR-${typeId}", Package3DType.HEADER_PIN, 6.0f, 3.0f, 8.5f, 0xFF334155)
        else ->
            PcbPackage3D("HDR-1x2", Package3DType.HEADER_PIN, 6.0f, 3.0f, 8.5f, 0xFF334155)
    }
}
