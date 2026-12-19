package com.nexpcb.pro.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.PinWorldAnchor
import com.nexpcb.pro.model.SYMBOL_SCALE
import com.nexpcb.pro.ui.theme.AccentAmber
import com.nexpcb.pro.ui.theme.AccentGreen
import com.nexpcb.pro.ui.theme.AccentPurple
import com.nexpcb.pro.ui.theme.PrimaryCyan
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

fun DrawScope.drawComponentSymbol(
    comp: ComponentInstance,
    isSelected: Boolean,
    isSimRunning: Boolean,
    rotorAngle: Float,
    connectedPinAddresses: Set<String> = emptySet(),
    activePinAddress: String? = null,
    isDraggingThis: Boolean = false,
    isColliding: Boolean = false,
    isBlown: Boolean = false,
    simTick: Long = 0L
) {
    val center = Offset(comp.x, comp.y)
    val bbox = comp.getBoundingBox(SYMBOL_SCALE)

    // 0. Vẽ "Vùng Bao SafeBox" (Bounding Box) khi kéo thả hoặc chọn
    if (isDraggingThis || isColliding) {
        val fillColor = if (isColliding) Color(0x52EF4444) else Color(0x3822C55E)
        val borderColor = if (isColliding) Color(0xFFEF4444) else Color(0xFF22C55E)
        drawRoundRect(
            color = fillColor,
            topLeft = Offset(bbox.left, bbox.top),
            size = Size(bbox.width, bbox.height),
            cornerRadius = CornerRadius(6f, 6f)
        )
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(bbox.left, bbox.top),
            size = Size(bbox.width, bbox.height),
            cornerRadius = CornerRadius(6f, 6f),
            style = Stroke(width = 2.4f)
        )
    } else if (isBlown) {
        drawRoundRect(
            color = Color(0x33DC2626),
            topLeft = Offset(bbox.left - 4f, bbox.top - 4f),
            size = Size(bbox.width + 8f, bbox.height + 8f),
            cornerRadius = CornerRadius(6f, 6f)
        )
        drawRoundRect(
            color = Color(0xFFEF4444),
            topLeft = Offset(bbox.left - 4f, bbox.top - 4f),
            size = Size(bbox.width + 8f, bbox.height + 8f),
            cornerRadius = CornerRadius(6f, 6f),
            style = Stroke(width = 2.2f)
        )
    } else if (isSelected) {
        drawRoundRect(
            color = Color(0x18FACC15),
            topLeft = Offset(bbox.left, bbox.top),
            size = Size(bbox.width, bbox.height),
            cornerRadius = CornerRadius(5f, 5f)
        )
        drawRoundRect(
            color = Color(0xFFFACC15),
            topLeft = Offset(bbox.left, bbox.top),
            size = Size(bbox.width, bbox.height),
            cornerRadius = CornerRadius(5f, 5f),
            style = Stroke(width = 1.6f)
        )
    }

    val baseColor = when {
        isBlown -> Color(0xFF475569)
        isColliding -> Color(0xFFF87171)
        isSelected -> Color(0xFFFACC15)
        comp.def.typeId in listOf("LED", "LED_RGB", "LED_IR", "LED_WS2812B") -> AccentGreen
        comp.def.typeId.startsWith("OPAMP") || comp.def.typeId.startsWith("COMP_") ||
            comp.def.typeId.startsWith("AUDIO_") || comp.def.typeId.startsWith("IC_") ||
            comp.def.typeId.startsWith("GATE_") || comp.def.typeId in listOf(
            "NE555", "PWM_UC3842", "CHARGER_TP4056", "CURR_INA219", "CURR_ACS712",
            "DAC_MCP4725", "ADC_ADS1115", "ATMEGA328P", "ATMEGA2560", "AT89C51",
            "STM32F103", "ATTINY85", "ARDUINO_UNO", "ARDUINO_NANO", "RP2040_PICO", "PIC16F877A"
        ) -> AccentPurple
        comp.def.typeId in listOf("OSC_4CH", "DMM", "LOGIC_ANALYZER", "SPECTRUM_ANALYZER") -> AccentAmber
        comp.def.typeId in listOf(
            "RES", "RES_ARRAY_4X", "SHUNT_RES", "NTC_10K", "RES_HIGH_POWER",
            "CAP", "CAP_POL", "CAP_CER", "CAP_TANTALUM", "CAP_FILM", "CAP_SUPER",
            "IND", "IND_FERRITE", "COMMON_MODE_CHOKE", "POT", "TRIMMER_POT",
            "CRYSTAL", "FUSE", "PTC_POLYFUSE", "FERRITE_BEAD", "THERMISTOR",
            "VARISTOR", "MOV_275V", "GDT_SURGE", "SENSOR_LDR"
        ) -> Color(0xFFE2E8F0)
        comp.def.typeId.startsWith("PIN_HDR_") || comp.def.typeId.startsWith("SCREW_TERM_") ||
            comp.def.typeId.startsWith("JST_") || comp.def.typeId in listOf(
            "USB_C", "USB_MICRO_B", "RJ45_ETH", "DB9_RS232", "AUDIO_JACK_3V5", "SMA_RF",
            "DC_BARREL_JACK", "TEST_POINT", "MOUNTING_HOLE_M3"
        ) -> AccentAmber
        comp.def.typeId == "GND" -> Color(0xFF94A3B8)
        else -> PrimaryCyan
    }

    // 1. Vẽ thân ký hiệu linh kiện + chân nối thực vươn vượt khỏi SafeBox
    withTransform({
        rotate(degrees = comp.rotation.toFloat(), pivot = center)
        val sx = if (comp.isFlipped) -SYMBOL_SCALE else SYMBOL_SCALE
        scale(scaleX = sx, scaleY = SYMBOL_SCALE, pivot = center)
    }) {
        when (comp.def.typeId) {
            "BJT_NPN", "BJT_BC547", "BJT_2N2222", "BJT_TIP122", "BJT_2N3055" -> drawBjtTransistor(center, baseColor, isPnp = false)
            "BJT_PNP", "BJT_BC557", "BJT_TIP127" -> drawBjtTransistor(center, baseColor, isPnp = true)
            "MOSFET_N", "MOSFET_P", "MOSFET_2N7000", "MOSFET_IRLZ44N", "MOSFET_IRF3205",
            "MOSFET_AO3400", "MOSFET_AO3401", "IGBT", "JFET_N", "JFET_P" -> drawMosfetSymbol(center, baseColor)
            "JUMPER_0R" -> drawJumper0RSymbol(center, AccentAmber)
            "RES", "THERMISTOR", "NTC_10K", "SHUNT_RES", "RES_HIGH_POWER", "VARISTOR", "MOV_275V", "GDT_SURGE", "SENSOR_LDR" -> drawResistor(center, baseColor)
            "FERRITE_BEAD" -> drawFerriteBeadSymbol(center, baseColor)
            "POT", "TRIMMER_POT" -> drawPotentiometerSymbol(center, baseColor)
            "CAP", "CAP_POL", "CAP_SUPER" -> drawPolarizedCapacitorSymbol(center, baseColor)
            "CAP_TANTALUM" -> drawPolarizedCapacitorSymbol(center, baseColor, pinReach = 24f)
            "CAP_CER", "CAP_FILM" -> drawCeramicCapacitorSymbol(center, baseColor)
            "IND", "SOLENOID" -> drawInductorSymbol(center, baseColor)
            "IND_FERRITE" -> drawFerriteInductorSymbol(center, baseColor)
            "CRYSTAL" -> drawCrystalSymbol(center, baseColor)
            "FUSE", "PTC_POLYFUSE" -> drawFuseSymbol(center, baseColor)
            "TRANSFORMER" -> drawTransformerSymbol(comp, center, baseColor)
            "LED", "LED_IR" -> {
                val ledBaseColor = when {
                    comp.def.typeId == "LED_IR" -> Color(0xFFA855F7)
                    comp.value.contains("Green", ignoreCase = true) -> Color(0xFF10B981)
                    comp.value.contains("Blue", ignoreCase = true) -> Color(0xFF3B82F6)
                    comp.value.contains("Yellow", ignoreCase = true) -> Color(0xFFFBBF24)
                    comp.value.contains("White", ignoreCase = true) -> Color(0xFFF8FAFC)
                    comp.value.contains("Red", ignoreCase = true) -> Color(0xFFEF4444)
                    else -> Color(0xFF10B981)
                }
                val isLedLit = isSimRunning && !isBlown
                drawLed(
                    center = center,
                    color = if (isBlown) Color(0xFF334155) else ledBaseColor,
                    isGlowing = isLedLit
                )
            }
            "LED_RGB", "LED_WS2812B" -> drawParametricIcPackage(comp, center, baseColor)
            "DIODE", "DIODE_SCHOTTKY", "ZENER", "PHOTODIODE",
            "DIODE_1N4148", "DIODE_1N5819", "DIODE_1N5822", "DIODE_UF4007", "DIODE_MBR20100",
            "ZENER_3V3", "ZENER_12V" -> drawDiodeSymbol(center, baseColor, isZener = comp.def.typeId.startsWith("ZENER"))
            "TVS_DIODE", "DIAC" -> drawTvsDiodeSymbol(center, baseColor, pinReach = if (comp.def.typeId == "TVS_DIODE") 26f else 24f)
            "SCR" -> drawScrSymbol(center, baseColor)
            "TRIAC" -> drawTriacSymbol(center, baseColor)
            "BRIDGE_RECT" -> drawBridgeRectSymbol(center, baseColor)
            "SWITCH_SPST", "PUSH_BUTTON", "TACT_SW_4P" -> drawSwitchSymbol(center, baseColor)
            "SWITCH_SPDT" -> drawSpdtSwitchSymbol(center, baseColor)
            "RELAY" -> drawRelaySymbol(comp, center, baseColor)
            "BUZZER", "LAMP", "PIEZO_DISC", "MIC_ELECTRET" -> drawBuzzerOrLampSymbol(center, baseColor, isLamp = comp.def.typeId == "LAMP")
            "MOTOR_DC", "FAN_DC_12V" -> drawMotor(center, baseColor, isRunning = isSimRunning && !isBlown, rotorAngle = rotorAngle)
            "MOTOR_3PH" -> drawMotor3PhSymbol(comp, center, baseColor, isRunning = isSimRunning && !isBlown, rotorAngle = rotorAngle)
            "STEPPER_MOTOR" -> drawStepperMotor(comp, center, baseColor, isRunning = isSimRunning && !isBlown, stepAngle = rotorAngle)
            "SERVO_MOTOR" -> drawServoMotor(comp, center, baseColor, angleDeg = (rotorAngle % 180f))
            "STEP_DRIVER" -> drawStepDriver(comp, center, baseColor)
            "ESP32", "ESP32_S3", "ESP8266_12E" -> drawEsp32(comp, center, baseColor)
            "VFD_INVERTER" -> drawVfdInverter(comp, center, baseColor, isRunning = isSimRunning && !isBlown)
            "OPAMP", "OPAMP_TL072", "OPAMP_LM741", "OPAMP_NE5532",
            "OPAMP_LM324", "OPAMP_MCP6002", "OPAMP_OP07", "OPAMP_INA128",
            "COMP_LM393", "COMP_LM339", "AUDIO_LM386", "AUDIO_TDA2030" -> drawOpAmpSymbol(center, baseColor)
            "GATE_AND", "GATE_NAND" -> drawLogicGateSymbol(center, baseColor, isAnd = true, isInverted = comp.def.typeId == "GATE_NAND")
            "GATE_OR", "GATE_NOR", "GATE_XOR" -> drawLogicGateSymbol(center, baseColor, isAnd = false, isInverted = comp.def.typeId == "GATE_NOR")
            "GATE_NOT" -> drawNotGateSymbol(center, baseColor)
            "SEG7_CC", "SEG7_CA" -> drawSevenSegSymbol(comp, center, baseColor)
            "LCD_1602", "OLED_SSD1306" -> drawLcdSymbol(comp, center, baseColor)
            "OSC_4CH", "DMM", "LOGIC_ANALYZER", "SPECTRUM_ANALYZER" -> drawInstrumentSymbol(comp, center, baseColor)
            "TEST_POINT" -> drawTestPointSymbol(center, baseColor)
            "MOUNTING_HOLE_M3" -> drawMountingHoleSymbol(center, baseColor)
            "GND" -> drawGround(center, baseColor)
            "VCC", "VCLOCK" -> drawVccTerminalSymbol(center, baseColor, isAc = comp.supplyMode == "AC")
            "VDC", "VAC", "BATTERY", "VPULSE", "IDC",
            "BATTERY_18650", "BATTERY_CR2032", "SOLAR_PANEL", "VREF_2V5", "VSINE_GEN" ->
                drawVoltageSourceSymbol(center, baseColor, isAc = comp.supplyMode == "AC" || comp.def.typeId in listOf("VAC", "VPULSE", "VSINE_GEN"))
            else -> drawParametricIcPackage(comp, center, baseColor)
        }
    }

    // 1b. Hiệu ứng Cháy Nổ khi quá tải
    if (isBlown) {
        val flRadius = ((bbox.width + bbox.height) / 2f) * 0.55f
        val sparkLen = flRadius * 1.5f
        val angles = listOf(15f, 60f, 105f, 150f, 195f, 240f, 285f, 330f)
        for ((idx, deg) in angles.withIndex()) {
            val rad = Math.toRadians(deg.toDouble()).toFloat()
            val pInner = Offset(center.x + cos(rad) * (flRadius * 0.4f), center.y + sin(rad) * (flRadius * 0.4f))
            val pOuter = Offset(center.x + cos(rad) * sparkLen, center.y + sin(rad) * sparkLen)
            drawLine(
                color = if (idx % 2 == 0) Color(0xFFEF4444) else Color(0xFFFBBF24),
                start = pInner,
                end = pOuter,
                strokeWidth = 3.2f
            )
        }
    }

    // 2. Vẽ Điểm Tiếp Xúc Vi Chân (Pin Contact Terminals) — tiếp xúc trực quan chuẩn EDA
    val worldPins: List<PinWorldAnchor> = comp.getWorldPins(SYMBOL_SCALE)
    val contactFill = if (isSimRunning) Color(0xFF10B981) else Color(0xFF38BDF8)
    worldPins.forEach { pin ->
        val pinCenter = Offset(pin.worldX, pin.worldY)
        val isPinActive = activePinAddress == pin.address
        val isPinConnected = connectedPinAddresses.contains(pin.address)

        when {
            isPinActive -> {
                drawCircle(color = Color(0x55F59E0B), radius = 16f, center = pinCenter)
                drawCircle(color = AccentAmber, radius = 7.6f, center = pinCenter)
                drawCircle(color = Color.White, radius = 3.2f, center = pinCenter)
            }
            isPinConnected -> {
                // Điểm tiếp xúc hàn trực quan tại đúng đầu chân linh kiện (không hở mạch, không lơ lửng)
                drawCircle(color = Color(0xFF060B14), radius = 4.6f, center = pinCenter)
                drawCircle(color = contactFill, radius = 3.3f, center = pinCenter)
                drawCircle(color = Color.White.copy(alpha = 0.85f), radius = 1.2f, center = pinCenter)
            }
            else -> {
                drawCircle(color = Color(0xFF0B1120), radius = 5.4f, center = pinCenter)
                drawCircle(
                    color = Color(0xFF38BDF8),
                    radius = 5.0f,
                    center = pinCenter,
                    style = Stroke(width = 1.9f)
                )
            }
        }
    }
}

/**
 * Vẽ tự động tất cả chân kết nối thực trong không gian cục bộ (local unscaled space) bên trong `withTransform`:
 * khớp 100.0% với tọa độ `comp.getWorldPins(SYMBOL_SCALE)` sau phép xoay/lật/tỉ lệ (sửa triệt để lỗi phóng đại 3.61x!).
 */
private fun DrawScope.drawPinStemsFromBody(
    comp: ComponentInstance,
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.0f
) {
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    val leadColor = Color(0xFFCBD5E1)
    comp.def.pins.forEach { pin ->
        val exceedX = abs(pin.offsetX) - halfW
        val exceedY = abs(pin.offsetY) - halfH
        val start = if (exceedX >= exceedY) {
            Offset(center.x + if (pin.offsetX >= 0f) halfW else -halfW, center.y + pin.offsetY)
        } else {
            Offset(center.x + pin.offsetX, center.y + if (pin.offsetY >= 0f) halfH else -halfH)
        }
        val end = Offset(center.x + pin.offsetX, center.y + pin.offsetY)
        drawLine(leadColor, start, end, strokeWidth, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(color, radius = 1.4f, center = start)
    }
}

/**
 * Vẽ IC / Linh kiện nhiều chân chuẩn EDA (2 hàng DIP/SOIC, 4 hàng SMD QFP/TQFP, hoặc ổn áp 3 chân TO-220/SOT-223):
 * - Thân vỏ khớp tuyệt đối với SafeBox (bodyWidth x bodyHeight)
 * - Đánh dấu chuẩn Pin 1 (khuyết bán nguyệt + chấm tròn Pin 1 cho 2 hàng; vát góc 45° + chấm Pin 1 cho QFP 4 hàng)
 * - Mọi chân đều vươn dài vượt ra ngoài SafeBox đúng 12 đơn vị cơ sở (~23px).
 */
fun DrawScope.drawParametricIcPackage(
    comp: ComponentInstance,
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.2f
) {
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    val hasTopPins = comp.def.pins.any { (abs(it.offsetY) - halfH) > (abs(it.offsetX) - halfW) && it.offsetY < 0f }
    val hasBottomPins = comp.def.pins.any { (abs(it.offsetY) - halfH) > (abs(it.offsetX) - halfW) && it.offsetY > 0f }
    val hasLeftPins = comp.def.pins.any { (abs(it.offsetX) - halfW) >= (abs(it.offsetY) - halfH) && it.offsetX < 0f }
    val hasRightPins = comp.def.pins.any { (abs(it.offsetX) - halfW) >= (abs(it.offsetY) - halfH) && it.offsetX > 0f }
    val isQuadSmd = hasTopPins && hasBottomPins && hasLeftPins && hasRightPins
    val isRegulator = comp.def.typeId in listOf("REG_7805", "REG_7905", "REG_LM317", "REG_AMS1117_3V3")

    // 1. Vẽ các chân kim loại vươn vượt khỏi SafeBox trước để mép vỏ đè sắc nét
    drawPinStemsFromBody(comp, center, color, strokeWidth)

    if (isQuadSmd) {
        // Vỏ SMD QFP / TQFP 4 Hàng: Vát góc Pin-1 (Top-Left Chamfer) + Die trung tâm chuẩn JEDEC
        val chamfer = 6f
        val qfpPath = Path().apply {
            moveTo(center.x - halfW + chamfer, center.y - halfH)
            lineTo(center.x + halfW, center.y - halfH)
            lineTo(center.x + halfW, center.y + halfH)
            lineTo(center.x - halfW, center.y + halfH)
            lineTo(center.x - halfW, center.y - halfH + chamfer)
            close()
        }
        drawPath(qfpPath, color = Color(0xFF17153B))
        drawPath(qfpPath, color = color, style = Stroke(width = strokeWidth))

        // Khung nhân Silicon trung tâm
        val dieHalf = minOf(halfW, halfH) * 0.48f
        drawRect(
            color = Color(0xFF312E81),
            topLeft = Offset(center.x - dieHalf, center.y - dieHalf),
            size = Size(dieHalf * 2f, dieHalf * 2f)
        )
        drawRect(
            color = color.copy(alpha = 0.55f),
            topLeft = Offset(center.x - dieHalf, center.y - dieHalf),
            size = Size(dieHalf * 2f, dieHalf * 2f),
            style = Stroke(width = 1.2f)
        )
        // Chấm tròn định vị Pin 1 ở góc trên-trái
        drawCircle(
            color = Color(0xFFFACC15),
            radius = 2.6f,
            center = Offset(center.x - halfW + 7.5f, center.y - halfH + 7.5f)
        )
    } else if (isRegulator) {
        // IC Ổn Áp Tuyến Tính 3 Chân (TO-220 / SOT-223): Thanh tản nhiệt kim loại phía trên + vỏ đen
        drawRoundRect(
            color = Color(0xFF94A3B8),
            topLeft = Offset(center.x - halfW + 2f, center.y - halfH - 3.5f),
            size = Size(comp.def.bodyWidth - 4f, 4.5f),
            cornerRadius = CornerRadius(2f, 2f)
        )
        drawRoundRect(
            color = Color(0xFF0F172A),
            topLeft = Offset(center.x - halfW, center.y - halfH),
            size = Size(comp.def.bodyWidth, comp.def.bodyHeight),
            cornerRadius = CornerRadius(3f, 3f)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(center.x - halfW, center.y - halfH),
            size = Size(comp.def.bodyWidth, comp.def.bodyHeight),
            cornerRadius = CornerRadius(3f, 3f),
            style = Stroke(width = strokeWidth)
        )
    } else {
        // IC 2 Hàng Chuẩn DIP / SOIC / Module
        drawRoundRect(
            color = Color(0xFF1E1B4B),
            topLeft = Offset(center.x - halfW, center.y - halfH),
            size = Size(comp.def.bodyWidth, comp.def.bodyHeight),
            cornerRadius = CornerRadius(3.5f, 3.5f)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(center.x - halfW, center.y - halfH),
            size = Size(comp.def.bodyWidth, comp.def.bodyHeight),
            cornerRadius = CornerRadius(3.5f, 3.5f),
            style = Stroke(width = strokeWidth)
        )
        // Khuyết bán nguyệt định hướng đầu IC + Chấm tròn Pin 1
        val notchPath = Path().apply {
            moveTo(center.x - 5f, center.y - halfH)
            quadraticTo(center.x, center.y - halfH + 6.5f, center.x + 5f, center.y - halfH)
        }
        drawPath(notchPath, color = color, style = Stroke(width = 1.8f))
        drawCircle(
            color = Color(0xFFFACC15),
            radius = 2.2f,
            center = Offset(center.x - halfW + 5.5f, center.y - halfH + 5.5f)
        )
    }
}

fun DrawScope.drawVccTerminalSymbol(
    center: Offset,
    color: Color,
    isAc: Boolean = false,
    strokeWidth: Float = 2.4f
) {
    val headCenter = Offset(center.x - 1f, center.y)
    drawCircle(color = Color(0xFF0F172A), radius = 9.5f, center = headCenter)
    drawCircle(color = color, radius = 9.5f, center = headCenter, style = Stroke(width = strokeWidth))
    if (isAc) {
        val wave = Path().apply {
            moveTo(headCenter.x - 5f, headCenter.y)
            quadraticTo(headCenter.x - 2.5f, headCenter.y - 4f, headCenter.x, headCenter.y)
            quadraticTo(headCenter.x + 2.5f, headCenter.y + 4f, headCenter.x + 5f, headCenter.y)
        }
        drawPath(wave, color = AccentAmber, style = Stroke(width = 2.0f))
    } else {
        drawLine(color, Offset(headCenter.x - 4f, headCenter.y), Offset(headCenter.x + 4f, headCenter.y), 2.0f)
        drawLine(color, Offset(headCenter.x, headCenter.y - 4f), Offset(headCenter.x, headCenter.y + 4f), 2.0f)
    }
    // Chân ghim vươn dài vượt SafeBox tới (+22, 0)
    drawLine(color, Offset(headCenter.x + 9.5f, center.y), Offset(center.x + 22f, center.y), strokeWidth)
}

fun DrawScope.drawPolarizedCapacitorSymbol(
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.4f,
    pinReach: Float = 22f
) {
    drawLine(color, Offset(center.x - pinReach, center.y), Offset(center.x - 3.5f, center.y), strokeWidth)
    drawLine(color, Offset(center.x - 3.5f, center.y - 10.5f), Offset(center.x - 3.5f, center.y + 10.5f), strokeWidth + 0.5f)

    val plusColor = Color(0xFFFACC15)
    drawLine(plusColor, Offset(center.x - 9.5f, center.y - 8f), Offset(center.x - 5.5f, center.y - 8f), 2.0f)
    drawLine(plusColor, Offset(center.x - 7.5f, center.y - 10f), Offset(center.x - 7.5f, center.y - 6f), 2.0f)

    val curvedPlate = Path().apply {
        moveTo(center.x + 6.5f, center.y - 10.5f)
        quadraticTo(center.x + 1.0f, center.y, center.x + 6.5f, center.y + 10.5f)
    }
    drawPath(curvedPlate, color = color, style = Stroke(width = strokeWidth + 0.5f))
    drawLine(color, Offset(center.x + 3.5f, center.y), Offset(center.x + pinReach, center.y), strokeWidth)
}

fun DrawScope.drawFerriteBeadSymbol(center: Offset, color: Color, strokeWidth: Float = 2.2f) {
    drawLine(color, Offset(center.x - 26f, center.y), Offset(center.x - 11f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 11f, center.y), Offset(center.x + 26f, center.y), strokeWidth)
    drawRoundRect(Color(0xFF334155), Offset(center.x - 11f, center.y - 6f), Size(22f, 12f), CornerRadius(3f, 3f))
    drawRoundRect(color, Offset(center.x - 11f, center.y - 6f), Size(22f, 12f), CornerRadius(3f, 3f), style = Stroke(strokeWidth))
    drawLine(AccentAmber, Offset(center.x - 5f, center.y + 6f), Offset(center.x + 5f, center.y - 6f), 1.8f)
}

fun DrawScope.drawTvsDiodeSymbol(center: Offset, color: Color, pinReach: Float = 26f, strokeWidth: Float = 2.2f) {
    drawLine(color, Offset(center.x - pinReach, center.y), Offset(center.x - 9f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 9f, center.y), Offset(center.x + pinReach, center.y), strokeWidth)
    val leftTri = Path().apply {
        moveTo(center.x - 9f, center.y - 7f)
        lineTo(center.x, center.y)
        lineTo(center.x - 9f, center.y + 7f)
        close()
    }
    val rightTri = Path().apply {
        moveTo(center.x + 9f, center.y - 7f)
        lineTo(center.x, center.y)
        lineTo(center.x + 9f, center.y + 7f)
        close()
    }
    drawPath(leftTri, color, style = Stroke(strokeWidth))
    drawPath(rightTri, color, style = Stroke(strokeWidth))
    drawLine(color, Offset(center.x, center.y - 8f), Offset(center.x, center.y + 8f), strokeWidth)
    drawLine(color, Offset(center.x, center.y - 8f), Offset(center.x - 3f, center.y - 10f), strokeWidth)
    drawLine(color, Offset(center.x, center.y + 8f), Offset(center.x + 3f, center.y + 10f), strokeWidth)
}

fun DrawScope.drawMotor3PhSymbol(
    comp: ComponentInstance,
    center: Offset,
    color: Color,
    isRunning: Boolean,
    rotorAngle: Float,
    strokeWidth: Float = 2.2f
) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val r = 15f
    drawCircle(Color(0xFF0F172A), radius = r, center = center)
    drawCircle(color, radius = r, center = center, style = Stroke(strokeWidth))
    val mColor = if (isRunning) Color(0xFF10B981) else Color.White
    drawLine(mColor, Offset(center.x - 5f, center.y + 5f), Offset(center.x - 5f, center.y - 5f), 2f)
    drawLine(mColor, Offset(center.x - 5f, center.y - 5f), Offset(center.x, center.y), 2f)
    drawLine(mColor, Offset(center.x, center.y), Offset(center.x + 5f, center.y - 5f), 2f)
    drawLine(mColor, Offset(center.x + 5f, center.y - 5f), Offset(center.x + 5f, center.y + 5f), 2f)
    if (isRunning) {
        val rad = Math.toRadians(rotorAngle.toDouble())
        drawCircle(Color(0xFF38BDF8), radius = 2.4f, center = Offset(center.x + (r - 4f) * cos(rad).toFloat(), center.y + (r - 4f) * sin(rad).toFloat()))
    }
}

fun DrawScope.drawTestPointSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawLine(color, Offset(center.x - 18f, center.y), Offset(center.x - 7f, center.y), strokeWidth)
    drawCircle(Color(0xFF0F172A), radius = 7f, center = center)
    drawCircle(color, radius = 7f, center = center, style = Stroke(strokeWidth))
    drawCircle(color, radius = 2.5f, center = center)
}

fun DrawScope.drawMountingHoleSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawLine(color, Offset(center.x - 20f, center.y), Offset(center.x - 9f, center.y), strokeWidth)
    drawCircle(Color(0xFF0F172A), radius = 9f, center = center)
    drawCircle(color, radius = 9f, center = center, style = Stroke(strokeWidth))
    drawCircle(Color(0xFF334155), radius = 4.5f, center = center, style = Stroke(1.6f))
}

fun DrawScope.drawCeramicCapacitorSymbol(
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.4f
) {
    drawLine(color, Offset(center.x - 22f, center.y), Offset(center.x - 3.5f, center.y), strokeWidth)
    drawLine(color, Offset(center.x - 3.5f, center.y - 10f), Offset(center.x - 3.5f, center.y + 10f), strokeWidth + 0.5f)
    drawLine(color, Offset(center.x + 3.5f, center.y - 10f), Offset(center.x + 3.5f, center.y + 10f), strokeWidth + 0.5f)
    drawLine(color, Offset(center.x + 3.5f, center.y), Offset(center.x + 22f, center.y), strokeWidth)
}

fun DrawScope.drawBjtTransistor(
    center: Offset,
    color: Color,
    isPnp: Boolean = false,
    strokeWidth: Float = 2.4f
) {
    val r = 13f
    drawCircle(color = Color(0xFF0F172A), radius = r, center = center)
    drawCircle(color = Color(0xFF475569), radius = r, center = center, style = Stroke(width = 1.5f))

    // Base stem (-25, 0) -> (-4, 0)
    drawLine(color, Offset(center.x - 25f, center.y), Offset(center.x - 4f, center.y), strokeWidth)
    drawLine(color, Offset(center.x - 4f, center.y - 9f), Offset(center.x - 4f, center.y + 9f), strokeWidth + 0.4f)

    // Collector path -> (10, -11) -> stem up to (10, -25)
    drawLine(color, Offset(center.x - 4f, center.y - 5f), Offset(center.x + 10f, center.y - 11f), strokeWidth)
    drawLine(color, Offset(center.x + 10f, center.y - 11f), Offset(center.x + 10f, center.y - 25f), strokeWidth)

    // Emitter path -> (10, +11) -> stem down to (10, +25)
    val eBase = Offset(center.x - 4f, center.y + 5f)
    val eKnee = Offset(center.x + 10f, center.y + 11f)
    drawLine(color, eBase, eKnee, strokeWidth)
    drawLine(color, eKnee, Offset(center.x + 10f, center.y + 25f), strokeWidth)

    val arrowPath = Path().apply {
        if (!isPnp) {
            moveTo(eKnee.x, eKnee.y)
            lineTo(eKnee.x - 7.5f, eKnee.y - 0.5f)
            lineTo(eKnee.x - 4.5f, eKnee.y - 5.5f)
        } else {
            moveTo(eBase.x + 1f, eBase.y + 0.5f)
            lineTo(eBase.x + 8.5f, eBase.y + 1f)
            lineTo(eBase.x + 5.5f, eBase.y + 6f)
        }
        close()
    }
    drawPath(arrowPath, color = color)
}

fun DrawScope.drawMosfetSymbol(
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.4f
) {
    drawCircle(color = Color(0xFF0F172A), radius = 13f, center = center)
    drawCircle(color = Color(0xFF475569), radius = 13f, center = center, style = Stroke(width = 1.5f))
    // Gate (-25, 0) -> (-7, 0)
    drawLine(color, Offset(center.x - 25f, center.y), Offset(center.x - 7f, center.y), strokeWidth)
    drawLine(color, Offset(center.x - 7f, center.y - 9f), Offset(center.x - 7f, center.y + 9f), strokeWidth)
    drawLine(color, Offset(center.x - 3f, center.y - 10f), Offset(center.x - 3f, center.y + 10f), strokeWidth)
    // Drain -> (10, -25)
    drawLine(color, Offset(center.x - 3f, center.y - 7f), Offset(center.x + 10f, center.y - 7f), strokeWidth)
    drawLine(color, Offset(center.x + 10f, center.y - 7f), Offset(center.x + 10f, center.y - 25f), strokeWidth)
    // Source -> (10, +25)
    drawLine(color, Offset(center.x - 3f, center.y + 7f), Offset(center.x + 10f, center.y + 7f), strokeWidth)
    drawLine(color, Offset(center.x + 10f, center.y + 7f), Offset(center.x + 10f, center.y + 25f), strokeWidth)
}

fun DrawScope.drawJumper0RSymbol(
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.4f
) {
    // Chân nối tới ±24, thân cầu nhảy 0Ω có vạch đen đặc trưng ở chính giữa
    drawLine(color, Offset(center.x - 24f, center.y), Offset(center.x - 10f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 10f, center.y), Offset(center.x + 24f, center.y), strokeWidth)
    drawRoundRect(
        color = Color(0xFFE5C595),
        topLeft = Offset(center.x - 10f, center.y - 5f),
        size = Size(20f, 10f),
        cornerRadius = CornerRadius(3f, 3f)
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x - 10f, center.y - 5f),
        size = Size(20f, 10f),
        cornerRadius = CornerRadius(3f, 3f),
        style = Stroke(width = 1.8f)
    )
    // Vạch đen trung tâm chuẩn điện trở cầu nhảy 0Ω (IEC 60062)
    drawLine(Color(0xFF0F172A), Offset(center.x, center.y - 4.8f), Offset(center.x, center.y + 4.8f), strokeWidth = 3.6f)
}

fun DrawScope.drawResistor(
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.4f
) {
    // Zigzag nằm gọn trong [-13, +13] (SafeBox ±14), 2 chân dẫn thẳng vươn dài tới ±26!
    val path = Path().apply {
        moveTo(center.x - 26f, center.y)
        lineTo(center.x - 13f, center.y)
        lineTo(center.x - 9.5f, center.y - 6.8f)
        lineTo(center.x - 3.2f, center.y + 6.8f)
        lineTo(center.x + 3.2f, center.y - 6.8f)
        lineTo(center.x + 9.5f, center.y + 6.8f)
        lineTo(center.x + 13f, center.y)
        lineTo(center.x + 26f, center.y)
    }
    drawPath(path, color = color, style = Stroke(width = strokeWidth))
}

fun DrawScope.drawInductorSymbol(
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.4f
) {
    drawLine(color, Offset(center.x - 26f, center.y), Offset(center.x - 13.5f, center.y), strokeWidth)
    drawCircle(color, radius = 4.5f, center = Offset(center.x - 9f, center.y - 2.5f), style = Stroke(width = strokeWidth))
    drawCircle(color, radius = 4.5f, center = Offset(center.x, center.y - 2.5f), style = Stroke(width = strokeWidth))
    drawCircle(color, radius = 4.5f, center = Offset(center.x + 9f, center.y - 2.5f), style = Stroke(width = strokeWidth))
    drawLine(color, Offset(center.x + 13.5f, center.y), Offset(center.x + 26f, center.y), strokeWidth)
}

fun DrawScope.drawDiodeSymbol(
    center: Offset,
    color: Color,
    isZener: Boolean = false,
    strokeWidth: Float = 2.4f
) {
    val path = Path().apply {
        moveTo(center.x - 8f, center.y - 8.5f)
        lineTo(center.x + 6f, center.y)
        lineTo(center.x - 8f, center.y + 8.5f)
        close()
    }
    drawPath(path, color = color, style = Stroke(width = strokeWidth))
    drawLine(color, Offset(center.x + 6f, center.y - 9f), Offset(center.x + 6f, center.y + 9f), strokeWidth)
    if (isZener) {
        drawLine(color, Offset(center.x + 6f, center.y - 9f), Offset(center.x + 2.5f, center.y - 11.5f), strokeWidth)
        drawLine(color, Offset(center.x + 6f, center.y + 9f), Offset(center.x + 9.5f, center.y + 11.5f), strokeWidth)
    }
    drawLine(color, Offset(center.x - 23f, center.y), Offset(center.x - 8f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 6f, center.y), Offset(center.x + 23f, center.y), strokeWidth)
}

fun DrawScope.drawScrSymbol(center: Offset, color: Color, strokeWidth: Float = 2.2f) {
    val path = Path().apply {
        moveTo(center.x - 8f, center.y - 8.5f)
        lineTo(center.x + 6f, center.y)
        lineTo(center.x - 8f, center.y + 8.5f)
        close()
    }
    drawPath(path, color, style = Stroke(strokeWidth))
    drawLine(color, Offset(center.x + 6f, center.y - 9f), Offset(center.x + 6f, center.y + 9f), strokeWidth)
    drawLine(color, Offset(center.x - 24f, center.y), Offset(center.x - 8f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 6f, center.y), Offset(center.x + 24f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 6f, center.y + 5f), Offset(center.x + 6f, center.y + 23f), strokeWidth)
}

fun DrawScope.drawVoltageSourceSymbol(
    center: Offset,
    color: Color,
    isAc: Boolean = false,
    strokeWidth: Float = 2.4f
) {
    drawCircle(color = Color(0xFF0F172A), radius = 12.5f, center = center)
    drawCircle(color = color, radius = 12.5f, center = center, style = Stroke(width = strokeWidth))
    if (isAc) {
        val wave = Path().apply {
            moveTo(center.x - 6.5f, center.y)
            quadraticTo(center.x - 3.2f, center.y - 5.5f, center.x, center.y)
            quadraticTo(center.x + 3.2f, center.y + 5.5f, center.x + 6.5f, center.y)
        }
        drawPath(wave, color = AccentAmber, style = Stroke(width = 2.2f))
    } else {
        drawLine(color, Offset(center.x + 4f, center.y - 3f), Offset(center.x + 4f, center.y + 3f), 2f)
        drawLine(color, Offset(center.x + 1f, center.y), Offset(center.x + 7f, center.y), 2f)
        drawLine(color, Offset(center.x - 6f, center.y - 3f), Offset(center.x - 6f, center.y + 3f), 2f)
    }
    drawLine(color, Offset(center.x - 26f, center.y), Offset(center.x - 12.5f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 12.5f, center.y), Offset(center.x + 26f, center.y), strokeWidth)
}

fun DrawScope.drawLed(
    center: Offset,
    color: Color,
    isGlowing: Boolean,
    strokeWidth: Float = 2.4f
) {
    if (isGlowing) {
        drawCircle(color = color.copy(alpha = 0.40f), radius = 30f, center = center)
        drawCircle(color = color.copy(alpha = 0.18f), radius = 46f, center = center)
    }
    val path = Path().apply {
        moveTo(center.x - 8.5f, center.y - 8.5f)
        lineTo(center.x + 6f, center.y)
        lineTo(center.x - 8.5f, center.y + 8.5f)
        close()
    }
    drawPath(path, color = if (isGlowing) color else color.copy(alpha = 0.35f))
    drawLine(
        color = if (isGlowing) color else color.copy(alpha = 0.55f),
        start = Offset(center.x + 6f, center.y - 9.5f),
        end = Offset(center.x + 6f, center.y + 9.5f),
        strokeWidth = strokeWidth
    )
    drawLine(
        color = if (isGlowing) color else Color(0xFF94A3B8),
        start = Offset(center.x - 23f, center.y),
        end = Offset(center.x - 8.5f, center.y),
        strokeWidth = strokeWidth
    )
    drawLine(
        color = if (isGlowing) color else Color(0xFF94A3B8),
        start = Offset(center.x + 6f, center.y),
        end = Offset(center.x + 23f, center.y),
        strokeWidth = strokeWidth
    )
    if (isGlowing) {
        drawLine(color, Offset(center.x + 1f, center.y - 9.5f), Offset(center.x + 7.5f, center.y - 16f), 2.0f)
        drawLine(color, Offset(center.x + 6.5f, center.y - 6.5f), Offset(center.x + 13f, center.y - 13f), 2.0f)
    }
}

fun DrawScope.drawMotor(
    center: Offset,
    color: Color,
    isRunning: Boolean,
    rotorAngle: Float,
    strokeWidth: Float = 2.4f
) {
    val r = 14f
    drawCircle(color = Color(0xFF0F172A), radius = r, center = center)
    drawCircle(color = color, radius = r, center = center, style = Stroke(width = strokeWidth))

    val mColor = if (isRunning) Color(0xFF38BDF8) else Color.White
    val mw = 4.5f
    val mh = 5.5f
    drawLine(mColor, Offset(center.x - mw, center.y + mh), Offset(center.x - mw, center.y - mh), 2f)
    drawLine(mColor, Offset(center.x - mw, center.y - mh), Offset(center.x, center.y + 1f), 2f)
    drawLine(mColor, Offset(center.x, center.y + 1f), Offset(center.x + mw, center.y - mh), 2f)
    drawLine(mColor, Offset(center.x + mw, center.y - mh), Offset(center.x + mw, center.y + mh), 2f)

    drawRect(color = color, topLeft = Offset(center.x - r - 3f, center.y - 3f), size = Size(3f, 6f))
    drawRect(color = color, topLeft = Offset(center.x + r, center.y - 3f), size = Size(3f, 6f))

    if (isRunning) {
        val sweepRad = Math.toRadians(rotorAngle.toDouble())
        val dotX = center.x + (r - 3.5f) * cos(sweepRad).toFloat()
        val dotY = center.y + (r - 3.5f) * sin(sweepRad).toFloat()
        drawCircle(color = Color(0xFF10B981), radius = 2.4f, center = Offset(dotX, dotY))
    }

    drawLine(color, Offset(center.x - 29f, center.y), Offset(center.x - r - 3f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + r + 3f, center.y), Offset(center.x + 29f, center.y), strokeWidth)
}

fun DrawScope.drawStepperMotor(
    comp: ComponentInstance,
    center: Offset,
    color: Color,
    isRunning: Boolean,
    stepAngle: Float,
    strokeWidth: Float = 2.2f
) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF1E293B), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(5f, 5f))
    drawRoundRect(color, Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(5f, 5f), style = Stroke(strokeWidth))
    drawCircle(color = Color(0xFF0F172A), radius = 11f, center = center)
    drawCircle(color = Color(0xFF64748B), radius = 11f, center = center, style = Stroke(1.5f))
    val rad = Math.toRadians(stepAngle.toDouble())
    val cx = cos(rad).toFloat() * 7f
    val cy = sin(rad).toFloat() * 7f
    drawLine(if (isRunning) Color(0xFF38BDF8) else Color.White, Offset(center.x - cx, center.y - cy), Offset(center.x + cx, center.y + cy), 2.5f)
}

fun DrawScope.drawServoMotor(
    comp: ComponentInstance,
    center: Offset,
    color: Color,
    angleDeg: Float,
    strokeWidth: Float = 2.2f
) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF1E3A8A), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f))
    drawRoundRect(color, Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f), style = Stroke(strokeWidth))
    val shaftCenter = Offset(center.x + 6f, center.y)
    drawCircle(color = Color.White, radius = 5.2f, center = shaftCenter)
    val hornRad = Math.toRadians(angleDeg.toDouble())
    val hx = shaftCenter.x + 10.5f * cos(hornRad).toFloat()
    val hy = shaftCenter.y + 10.5f * sin(hornRad).toFloat()
    drawLine(Color(0xFFFACC15), shaftCenter, Offset(hx, hy), 3f)
}

fun DrawScope.drawStepDriver(
    comp: ComponentInstance,
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.2f
) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF7F1D1D), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f))
    drawRoundRect(color, Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f), style = Stroke(strokeWidth))
    drawRect(color = Color(0xFF0F172A), topLeft = Offset(center.x - 8f, center.y - 8f), size = Size(16f, 16f))
    drawCircle(color = Color(0xFFCBD5E1), radius = 3.5f, center = Offset(center.x + 10f, center.y - 16f))
    drawCircle(color = Color(0xFFFACC15), radius = 2.2f, center = Offset(center.x - halfW + 5f, center.y - halfH + 5f))
}

fun DrawScope.drawEsp32(
    comp: ComponentInstance,
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.2f
) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF0F172A), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f))
    drawRoundRect(color, Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f), style = Stroke(strokeWidth))
    // PCB Antenna at top
    val antColor = Color(0xFFF59E0B)
    drawRect(color = Color(0xFF1E293B), topLeft = Offset(center.x - halfW + 4f, center.y - halfH + 3f), size = Size(comp.def.bodyWidth - 8f, 10f))
    drawLine(antColor, Offset(center.x - 14f, center.y - halfH + 6f), Offset(center.x + 14f, center.y - halfH + 6f), 1.5f)
    // RF Shield
    drawRoundRect(Color(0xFF334155), Offset(center.x - halfW + 5f, center.y - halfH + 15f), Size(comp.def.bodyWidth - 10f, comp.def.bodyHeight - 20f), CornerRadius(2f, 2f))
    drawCircle(color = Color(0xFFFACC15), radius = 2.2f, center = Offset(center.x - halfW + 5f, center.y - halfH + 5f))
}

fun DrawScope.drawVfdInverter(
    comp: ComponentInstance,
    center: Offset,
    color: Color,
    isRunning: Boolean,
    strokeWidth: Float = 2.2f
) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF1E293B), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f))
    drawRoundRect(color, Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f), style = Stroke(strokeWidth))
    drawRect(color = Color(0xFF020617), topLeft = Offset(center.x - 15f, center.y - 14f), size = Size(30f, 12f))
    drawRect(color = if (isRunning) Color(0xFF10B981) else Color(0xFFEF4444), topLeft = Offset(center.x - 13f, center.y - 12f), size = Size(26f, 8f), style = Stroke(1f))
}

fun DrawScope.drawGround(
    center: Offset,
    color: Color,
    strokeWidth: Float = 2.2f
) {
    // Pin at (0, -20), SafeBox top at -8
    drawLine(color, Offset(center.x, center.y - 20f), Offset(center.x, center.y - 2f), strokeWidth)
    drawLine(color, Offset(center.x - 10.5f, center.y - 2f), Offset(center.x + 10.5f, center.y - 2f), strokeWidth)
    drawLine(color, Offset(center.x - 6.5f, center.y + 2.5f), Offset(center.x + 6.5f, center.y + 2.5f), strokeWidth)
    drawLine(color, Offset(center.x - 3f, center.y + 7f), Offset(center.x + 3f, center.y + 7f), strokeWidth)
}

fun DrawScope.drawPotentiometerSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawResistor(center, color, strokeWidth)
    drawLine(color, Offset(center.x, center.y - 21f), Offset(center.x, center.y - 5f), strokeWidth)
    drawLine(color, Offset(center.x - 3.8f, center.y - 8.5f), Offset(center.x, center.y - 5f), strokeWidth)
    drawLine(color, Offset(center.x + 3.8f, center.y - 8.5f), Offset(center.x, center.y - 5f), strokeWidth)
}

fun DrawScope.drawFerriteInductorSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawInductorSymbol(center, color, strokeWidth)
    drawLine(color, Offset(center.x - 13f, center.y - 8.5f), Offset(center.x + 13f, center.y - 8.5f), 1.6f)
}

fun DrawScope.drawCrystalSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawLine(color, Offset(center.x - 22f, center.y), Offset(center.x - 8f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 8f, center.y), Offset(center.x + 22f, center.y), strokeWidth)
    drawLine(color, Offset(center.x - 8f, center.y - 9.5f), Offset(center.x - 8f, center.y + 9.5f), strokeWidth)
    drawLine(color, Offset(center.x + 8f, center.y - 9.5f), Offset(center.x + 8f, center.y + 9.5f), strokeWidth)
    drawRect(color, Offset(center.x - 4f, center.y - 7.5f), Size(8f, 15f), style = Stroke(strokeWidth))
}

fun DrawScope.drawFuseSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawLine(color, Offset(center.x - 26f, center.y), Offset(center.x - 13f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 13f, center.y), Offset(center.x + 26f, center.y), strokeWidth)
    drawRect(color, Offset(center.x - 13f, center.y - 6.5f), Size(26f, 13f), style = Stroke(strokeWidth))
    drawLine(color, Offset(center.x - 13f, center.y), Offset(center.x + 13f, center.y), 1.4f)
}

fun DrawScope.drawTransformerSymbol(comp: ComponentInstance, center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF0F172A), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(3f, 3f))
    drawRoundRect(color.copy(alpha = 0.4f), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(3f, 3f), style = Stroke(1.4f))
    drawLine(color, Offset(center.x - 2f, center.y - 12f), Offset(center.x - 2f, center.y + 12f), 1.6f)
    drawLine(color, Offset(center.x + 2f, center.y - 12f), Offset(center.x + 2f, center.y + 12f), 1.6f)
    for (dy in listOf(-8f, 0f, 8f)) {
        drawCircle(color, radius = 3.8f, center = Offset(center.x - 9f, center.y + dy), style = Stroke(strokeWidth))
        drawCircle(color, radius = 3.8f, center = Offset(center.x + 9f, center.y + dy), style = Stroke(strokeWidth))
    }
}

fun DrawScope.drawTriacSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawLine(color, Offset(center.x - 24f, center.y), Offset(center.x + 24f, center.y), strokeWidth)
    val p1 = Path().apply {
        moveTo(center.x - 8f, center.y - 8f)
        lineTo(center.x + 8f, center.y - 1.5f)
        lineTo(center.x - 8f, center.y + 5f)
        close()
    }
    drawPath(p1, color, style = Stroke(strokeWidth))
    drawLine(color, Offset(center.x + 8f, center.y - 9f), Offset(center.x + 8f, center.y + 9f), strokeWidth)
    drawLine(color, Offset(center.x + 8f, center.y + 6f), Offset(center.x + 8f, center.y + 23f), strokeWidth)
}

fun DrawScope.drawBridgeRectSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawRoundRect(Color(0xFF0F172A), Offset(center.x - 16f, center.y - 16f), Size(32f, 32f), CornerRadius(3f, 3f))
    drawRoundRect(color.copy(alpha = 0.45f), Offset(center.x - 16f, center.y - 16f), Size(32f, 32f), CornerRadius(3f, 3f), style = Stroke(1.3f))
    val diamond = Path().apply {
        moveTo(center.x, center.y - 13.5f)
        lineTo(center.x + 13.5f, center.y)
        lineTo(center.x, center.y + 13.5f)
        lineTo(center.x - 13.5f, center.y)
        close()
    }
    drawPath(diamond, color, style = Stroke(strokeWidth))
    drawLine(color, Offset(center.x - 28f, center.y - 10f), Offset(center.x - 16f, center.y - 10f), strokeWidth)
    drawLine(color, Offset(center.x - 28f, center.y + 10f), Offset(center.x - 16f, center.y + 10f), strokeWidth)
    drawLine(color, Offset(center.x + 16f, center.y - 10f), Offset(center.x + 28f, center.y - 10f), strokeWidth)
    drawLine(color, Offset(center.x + 16f, center.y + 10f), Offset(center.x + 28f, center.y + 10f), strokeWidth)
}

fun DrawScope.drawSwitchSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawLine(color, Offset(center.x - 24f, center.y), Offset(center.x - 9f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 9f, center.y), Offset(center.x + 24f, center.y), strokeWidth)
    drawCircle(color, radius = 2.4f, center = Offset(center.x - 9f, center.y))
    drawCircle(color, radius = 2.4f, center = Offset(center.x + 9f, center.y))
    drawLine(color, Offset(center.x - 9f, center.y), Offset(center.x + 7f, center.y - 8f), strokeWidth)
}

fun DrawScope.drawSpdtSwitchSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawLine(color, Offset(center.x - 25f, center.y), Offset(center.x - 9f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 9f, center.y - 9f), Offset(center.x + 25f, center.y - 9f), strokeWidth)
    drawLine(color, Offset(center.x + 9f, center.y + 9f), Offset(center.x + 25f, center.y + 9f), strokeWidth)
    drawCircle(color, radius = 2.3f, center = Offset(center.x - 9f, center.y))
    drawCircle(color, radius = 2.3f, center = Offset(center.x + 9f, center.y - 9f))
    drawCircle(color, radius = 2.3f, center = Offset(center.x + 9f, center.y + 9f))
    drawLine(color, Offset(center.x - 9f, center.y), Offset(center.x + 8f, center.y - 8f), strokeWidth)
}

fun DrawScope.drawRelaySymbol(comp: ComponentInstance, center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF0F172A), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(3f, 3f))
    drawRoundRect(color, Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(3f, 3f), style = Stroke(strokeWidth))
    drawRect(color, Offset(center.x - 15f, center.y - 10f), Size(9f, 20f), style = Stroke(1.5f))
    drawLine(color, Offset(center.x + 2f, center.y), Offset(center.x + 15f, center.y - 9f), strokeWidth)
}

fun DrawScope.drawBuzzerOrLampSymbol(center: Offset, color: Color, isLamp: Boolean, strokeWidth: Float = 2.0f) {
    drawLine(color, Offset(center.x - 24f, center.y), Offset(center.x - 11f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 11f, center.y), Offset(center.x + 24f, center.y), strokeWidth)
    drawCircle(Color(0xFF0F172A), radius = 11f, center = center)
    drawCircle(color, radius = 11f, center = center, style = Stroke(strokeWidth))
    if (isLamp) {
        drawLine(color, Offset(center.x - 7.5f, center.y - 7.5f), Offset(center.x + 7.5f, center.y + 7.5f), 1.6f)
        drawLine(color, Offset(center.x - 7.5f, center.y + 7.5f), Offset(center.x + 7.5f, center.y - 7.5f), 1.6f)
    } else {
        drawLine(color, Offset(center.x - 5f, center.y - 4.5f), Offset(center.x - 5f, center.y + 4.5f), 1.8f)
        drawLine(color, Offset(center.x + 2f, center.y - 6.5f), Offset(center.x + 2f, center.y + 6.5f), 1.8f)
    }
}

fun DrawScope.drawOpAmpSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    val tri = Path().apply {
        moveTo(center.x - 15f, center.y - 13.5f)
        lineTo(center.x + 15f, center.y)
        lineTo(center.x - 15f, center.y + 13.5f)
        close()
    }
    drawPath(tri, Color(0xFF1E1B4B))
    drawPath(tri, color, style = Stroke(strokeWidth))
    drawLine(color, Offset(center.x - 28f, center.y - 8f), Offset(center.x - 15f, center.y - 8f), strokeWidth)
    drawLine(color, Offset(center.x - 28f, center.y + 8f), Offset(center.x - 15f, center.y + 8f), strokeWidth)
    drawLine(color, Offset(center.x + 15f, center.y), Offset(center.x + 28f, center.y), strokeWidth)
    drawLine(color, Offset(center.x, center.y - 26f), Offset(center.x, center.y - 6.8f), 1.6f)
    drawLine(color, Offset(center.x, center.y + 6.8f), Offset(center.x, center.y + 26f), 1.6f)
}

fun DrawScope.drawLogicGateSymbol(center: Offset, color: Color, isAnd: Boolean, isInverted: Boolean, strokeWidth: Float = 2.0f) {
    val leftPinX = if (isInverted) -26f else -25f
    val rightPinX = if (isInverted) 26f else 25f
    drawLine(color, Offset(center.x + leftPinX, center.y - 7f), Offset(center.x - 12f, center.y - 7f), strokeWidth)
    drawLine(color, Offset(center.x + leftPinX, center.y + 7f), Offset(center.x - 12f, center.y + 7f), strokeWidth)
    drawRoundRect(
        color = Color(0xFF1E1B4B),
        topLeft = Offset(center.x - 12f, center.y - 11f),
        size = Size(23f, 22f),
        cornerRadius = if (isAnd) CornerRadius(10f, 11f) else CornerRadius(6f, 11f)
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x - 12f, center.y - 11f),
        size = Size(23f, 22f),
        cornerRadius = if (isAnd) CornerRadius(10f, 11f) else CornerRadius(6f, 11f),
        style = Stroke(strokeWidth)
    )
    if (isInverted) {
        drawCircle(color, radius = 2.8f, center = Offset(center.x + 14f, center.y), style = Stroke(1.8f))
        drawLine(color, Offset(center.x + 16.8f, center.y), Offset(center.x + rightPinX, center.y), strokeWidth)
    } else {
        drawLine(color, Offset(center.x + 11f, center.y), Offset(center.x + rightPinX, center.y), strokeWidth)
    }
}

fun DrawScope.drawNotGateSymbol(center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    val tri = Path().apply {
        moveTo(center.x - 12f, center.y - 9.5f)
        lineTo(center.x + 7f, center.y)
        lineTo(center.x - 12f, center.y + 9.5f)
        close()
    }
    drawPath(tri, Color(0xFF1E1B4B))
    drawPath(tri, color, style = Stroke(strokeWidth))
    drawCircle(color, radius = 2.8f, center = Offset(center.x + 10f, center.y), style = Stroke(1.8f))
    drawLine(color, Offset(center.x - 25f, center.y), Offset(center.x - 12f, center.y), strokeWidth)
    drawLine(color, Offset(center.x + 12.8f, center.y), Offset(center.x + 25f, center.y), strokeWidth)
}

fun DrawScope.drawSevenSegSymbol(comp: ComponentInstance, center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF0F172A), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(3f, 3f))
    drawRoundRect(color, Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(3f, 3f), style = Stroke(strokeWidth))
    val segColor = Color(0xFFEF4444)
    drawLine(segColor, Offset(center.x - 7f, center.y - 12f), Offset(center.x + 7f, center.y - 12f), 2.5f)
    drawLine(segColor, Offset(center.x - 7f, center.y), Offset(center.x + 7f, center.y), 2.5f)
    drawLine(segColor, Offset(center.x - 7f, center.y + 12f), Offset(center.x + 7f, center.y + 12f), 2.5f)
    drawLine(segColor, Offset(center.x - 8f, center.y - 11f), Offset(center.x - 8f, center.y + 11f), 2.5f)
    drawLine(segColor, Offset(center.x + 8f, center.y - 11f), Offset(center.x + 8f, center.y + 11f), 2.5f)
}

fun DrawScope.drawLcdSymbol(comp: ComponentInstance, center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF14532D), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(3f, 3f))
    drawRoundRect(color, Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(3f, 3f), style = Stroke(strokeWidth))
    drawRect(Color(0xFF22C55E).copy(alpha = 0.25f), Offset(center.x - halfW + 5f, center.y - halfH + 6f), Size(comp.def.bodyWidth - 10f, comp.def.bodyHeight - 12f))
}

fun DrawScope.drawInstrumentSymbol(comp: ComponentInstance, center: Offset, color: Color, strokeWidth: Float = 2.0f) {
    drawPinStemsFromBody(comp, center, color, strokeWidth)
    val halfW = comp.def.bodyWidth / 2f
    val halfH = comp.def.bodyHeight / 2f
    drawRoundRect(Color(0xFF0F172A), Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f))
    drawRoundRect(color, Offset(center.x - halfW, center.y - halfH), Size(comp.def.bodyWidth, comp.def.bodyHeight), CornerRadius(4f, 4f), style = Stroke(strokeWidth))
    drawLine(Color(0xFF22C55E), Offset(center.x - 13f, center.y), Offset(center.x - 6.5f, center.y - 8f), 1.6f)
    drawLine(Color(0xFF22C55E), Offset(center.x - 6.5f, center.y - 8f), Offset(center.x + 6.5f, center.y + 8f), 1.6f)
    drawLine(Color(0xFF22C55E), Offset(center.x + 6.5f, center.y + 8f), Offset(center.x + 13f, center.y), 1.6f)
}
