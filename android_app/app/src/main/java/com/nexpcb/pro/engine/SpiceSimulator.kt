package com.nexpcb.pro.engine

import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.TelemetryData
import com.nexpcb.pro.model.WireConnection
import com.nexpcb.pro.model.withUnit
import org.json.JSONObject

data class DrcResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val diagnostics: List<SolverDiagnostic> = emptyList()
)

data class SolverDiagnostic(
    val code: String,
    val title: String,
    val cause: String,
    val fix: String,
    val componentId: String? = null,
    val severity: String = "ERROR"
)

object SpiceSimulator {

    var nativeLoaded: Boolean = false
        private set

    /** Complete set of component typeIds explicitly implemented in SpiceEngine.cpp / netlist compiler (223 standard parts). */
    val SUPPORTED_SIMULATION_TYPES: Set<String> = setOf(
        // Sources (13)
        "VCC", "GND", "VDC", "VAC", "BATTERY", "VPULSE", "VCLOCK", "IDC",
        "BATTERY_18650", "BATTERY_CR2032", "SOLAR_PANEL", "VREF_2V5", "VSINE_GEN",
        // Passives & Protection (26)
        "RES", "JUMPER_0R", "POT", "CAP", "CAP_POL", "CAP_CER", "CAP_TANTALUM",
        "IND", "IND_FERRITE", "CRYSTAL", "FUSE", "PTC_POLYFUSE", "FERRITE_BEAD",
        "THERMISTOR", "VARISTOR",
        "RES_ARRAY_4X", "TRIMMER_POT", "SHUNT_RES", "NTC_10K", "RES_HIGH_POWER",
        "CAP_FILM", "CAP_SUPER", "COMMON_MODE_CHOKE", "TRANSFORMER_CT", "GDT_SURGE", "MOV_275V",
        // Semiconductors (40)
        "BJT_NPN", "BJT_PNP", "MOSFET_N", "MOSFET_P", "JFET_N", "IGBT",
        "DIODE", "DIODE_SCHOTTKY", "ZENER", "TVS_DIODE", "BRIDGE_RECT",
        "LED", "LED_RGB", "PHOTODIODE", "SCR", "TRIAC", "DIAC", "OPTOCOUPLER", "TL431",
        "DIODE_1N4148", "DIODE_1N5819", "DIODE_1N5822", "DIODE_UF4007", "DIODE_MBR20100",
        "ZENER_3V3", "ZENER_12V", "LED_IR",
        "BJT_BC547", "BJT_BC557", "BJT_2N2222", "BJT_TIP122", "BJT_TIP127", "BJT_2N3055",
        "MOSFET_2N7000", "MOSFET_IRLZ44N", "MOSFET_IRF3205", "MOSFET_AO3400", "MOSFET_AO3401",
        "JFET_P", "OPTO_4N35", "OPTO_MOC3021",
        // Electromechanical & Loads (24)
        "SWITCH_SPST", "SWITCH_SPDT", "SWITCH_DPDT", "PUSH_BUTTON", "RELAY",
        "TRANSFORMER", "BUZZER", "SPEAKER", "LAMP", "MOTOR_DC", "MOTOR_3PH",
        "STEPPER_MOTOR", "SERVO_MOTOR", "VFD_INVERTER",
        "RELAY_DPDT", "RELAY_SSR", "SOLENOID", "FAN_DC_12V", "PELTIER_TEC",
        "ROTARY_ENCODER", "DIP_SW_4P", "TACT_SW_4P", "MIC_ELECTRET", "PIEZO_DISC",
        // Analog & Power ICs (33)
        "NE555", "OPAMP", "OPAMP_TL072", "OPAMP_LM741", "OPAMP_NE5532", "COMP_LM393",
        "REG_7805", "REG_7905", "REG_LM317", "REG_AMS1117_3V3",
        "BUCK_LM2596", "BOOST_MT3608", "STEP_DRIVER", "IR2110", "L298N",
        "REG_7812", "REG_7809", "REG_7912", "REG_AMS1117_5V",
        "BUCK_XL4015", "CHARGER_TP4056", "CURR_INA219", "CURR_ACS712",
        "OPAMP_LM324", "OPAMP_MCP6002", "OPAMP_OP07", "OPAMP_INA128", "COMP_LM339",
        "AUDIO_LM386", "AUDIO_TDA2030", "PWM_UC3842", "DAC_MCP4725", "ADC_ADS1115",
        // Digital & Interface ICs (32)
        "GATE_AND", "GATE_OR", "GATE_NOT", "GATE_NAND", "GATE_NOR", "GATE_XOR",
        "IC_74HC00", "IC_74HC02", "IC_74HC04", "IC_74HC08", "IC_74HC14",
        "IC_74HC32", "IC_74HC86", "IC_74HC74", "IC_74HC138", "IC_74HC595", "IC_CD4017",
        "IC_74HC164", "IC_74HC165", "IC_74HC245", "IC_74HC573",
        "IC_CD4011", "IC_CD4013", "IC_CD4066", "IC_ULN2003",
        "IC_MAX232", "IC_MAX485", "IC_MCP2515", "IC_CH340G", "IC_PCF8574", "IC_DS1307", "IC_AT24C256",
        // Displays, Sensors & RF Modules (19)
        "SEG7_CC", "LCD_1602", "SENSOR_MQ2", "SENSOR_LDR", "SENSOR_DHT11",
        "OLED_SSD1306", "LED_WS2812B", "SEG7_CA",
        "SENSOR_LM35", "SENSOR_DS18B20", "SENSOR_BMP280", "SENSOR_MPU6050",
        "SENSOR_HC_SR04", "SENSOR_PIR_SR501", "SENSOR_HALL_A3144", "SENSOR_IR_RX",
        "MODULE_NRF24L01", "MODULE_HC05_BT", "MODULE_LORA_SX1278",
        // MCUs (12)
        "ATMEGA328P", "ATMEGA2560", "AT89C51", "ESP32", "STM32F103",
        "ATTINY85", "ARDUINO_UNO", "ARDUINO_NANO", "ESP8266_12E", "ESP32_S3", "RP2040_PICO", "PIC16F877A",
        // Connectors & Mechanical (20)
        "PIN_HDR_1X2", "PIN_HDR_1X4", "PIN_HDR_2X3",
        "SCREW_TERM_2P", "SCREW_TERM_3P", "JST_XH_2P", "JST_XH_4P",
        "USB_C", "DC_BARREL_JACK", "TEST_POINT", "MOUNTING_HOLE_M3",
        "USB_MICRO_B", "RJ45_ETH", "DB9_RS232", "AUDIO_JACK_3V5", "SMA_RF",
        "PIN_HDR_1X6", "PIN_HDR_1X8", "PIN_HDR_2X5", "JST_PH_2P",
        // Virtual Probes & Instruments (4)
        "OSC_4CH", "DMM", "LOGIC_ANALYZER", "SPECTRUM_ANALYZER"
    )

    /** Only AVR family MCUs execute Intel .HEX firmware in the embedded AvrVm. */
    val AVR_FIRMWARE_TYPES: Set<String> = setOf("ATMEGA328P", "ATMEGA2560")

    fun isSimulationSupported(typeId: String): Boolean = typeId in SUPPORTED_SIMULATION_TYPES

    fun supportsAvrFirmware(typeId: String): Boolean = typeId in AVR_FIRMWARE_TYPES

    init {
        try {
            System.loadLibrary("nexpcb_spice_engine")
            nativeLoaded = true
        } catch (_: UnsatisfiedLinkError) {
            nativeLoaded = false
        }
    }

    external fun loadNetlist(netlistContent: String): Boolean
    external fun startSimulation()
    external fun stopSimulation()
    external fun stepSimulation(dt: Double)
    external fun getNodeVoltage(nodeName: String): Double
    external fun hasConverged(): Boolean
    external fun getLastError(): String
    external fun getSimTime(): Double
    external fun getComponentTelemetryJson(compId: String): String
    external fun getAllTelemetryJson(): String
    external fun loadMcuHexNative(compId: String, hexContent: String): String
    external fun isNgSpiceLoaded(): Boolean
    external fun getNgSpiceStatus(): String
    external fun resetEngineNative()

    // Real AVR ATmega328P Intel HEX firmware: sets PB5 (D13) & PB1 (D9) as outputs and toggles PORTB in a loop
    const val SAMPLE_AVR_BLINK_HEX =
        ":10000000259A219A2D9A299A0FEF0A95F1F72D98A2\n" +
        ":0A00100029980FEF0A95F1F7F5CFDC\n" +
        ":00000001FF\n"

    fun validateIntelHex(hexContent: String): Pair<Boolean, String> {
        val lines = hexContent.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return false to "File .hex rỗng"
        var hasData = false
        for ((idx, line) in lines.withIndex()) {
            if (!line.startsWith(":")) return false to "Dòng ${idx + 1}: thiếu ':' đầu bản ghi Intel HEX"
            val hex = line.substring(1)
            if (hex.length < 10 || hex.length % 2 != 0) return false to "Dòng ${idx + 1}: độ dài bản ghi không hợp lệ"
            val bytes = try {
                hex.chunked(2).map { it.toInt(16) }
            } catch (_: Exception) {
                return false to "Dòng ${idx + 1}: chứa ký tự hex không hợp lệ"
            }
            val count = bytes[0]
            if (bytes.size != count + 5) return false to "Dòng ${idx + 1}: sai số byte dữ liệu"
            val sum = bytes.sum() and 0xFF
            if (sum != 0) return false to "Dòng ${idx + 1}: sai checksum Intel HEX"
            if (bytes[3] == 0x00 && count > 0) hasData = true
        }
        return if (hasData) true to "OK" else false to "Không có dữ liệu mã máy trong file .hex"
    }

    fun loadMcuHex(compId: String, hexContent: String, compTypeId: String? = null): Pair<Boolean, String> {
        if (compTypeId != null && !supportsAvrFirmware(compTypeId)) {
            return false to "Firmware AVR .HEX chỉ hỗ trợ họ ATmega328P / ATmega2560 (không hỗ trợ nạp cho $compTypeId)."
        }
        val (valid, msg) = validateIntelHex(hexContent)
        if (!valid) return false to msg
        if (!nativeLoaded) return false to "Chưa nạp được libnexpcb_spice_engine.so"
        val res = loadMcuHexNative(compId, hexContent)
        return (res == "OK") to res
    }

    /** Build pin-level electrical equivalence map (Union-Find) for transitive DRC checks. */
    private fun buildPinNetMap(
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): Map<String, String> {
        val parent = mutableMapOf<String, String>()
        fun findRoot(x: String): String {
            val p = parent.getOrPut(x) { x }
            if (p == x) return x
            val root = findRoot(p)
            parent[x] = root
            return root
        }
        fun union(a: String, b: String) {
            val ra = findRoot(a)
            val rb = findRoot(b)
            if (ra != rb) {
                if (ra == "0" || rb == "0") {
                    parent[ra] = "0"
                    parent[rb] = "0"
                } else {
                    parent[rb] = ra
                }
            }
        }
        components.forEach { comp ->
            comp.def.pins.forEach { pin ->
                val addr = "${comp.id}.${pin.id}"
                parent[addr] = addr
            }
            if (comp.def.typeId == "GND") {
                comp.def.pins.forEach { pin ->
                    union("${comp.id}.${pin.id}", comp.groundNodeName)
                }
            }
        }
        val compMap = components.associateBy { it.id }
        wires.forEach { w ->
            if (w.fromPinId.isBlank() || w.toPinId.isBlank()) return@forEach
            val c1 = compMap[w.fromCompId] ?: return@forEach
            val c2 = compMap[w.toCompId] ?: return@forEach
            if (c1.def.pins.none { it.id == w.fromPinId }) return@forEach
            if (c2.def.pins.none { it.id == w.toPinId }) return@forEach
            union("${c1.id}.${w.fromPinId}", "${c2.id}.${w.toPinId}")
        }
        return parent.keys.associateWith { findRoot(it) }
    }

    /**
     * Design Rule Check (DRC) trước khi biên dịch & chạy mô phỏng, chuẩn SPICE EDA.
     * Kiểm tra: linh kiện chưa hỗ trợ solver, mạch rỗng, thiếu GND 0V, endpoint lỗi,
     * chập BJT B-C gián tiếp qua nhiều dây, chập nguồn áp gián tiếp xuống GND, linh kiện treo.
     */
    fun runDrc(
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): DrcResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val diagnostics = mutableListOf<SolverDiagnostic>()

        if (components.isEmpty()) {
            errors.add("Bản vẽ trống: chưa có linh kiện nào.")
            diagnostics += SolverDiagnostic(
                code = "EMPTY_SCHEMATIC",
                title = "Bản vẽ chưa có linh kiện",
                cause = "Dự án trống chưa đặt linh kiện hoặc nguồn.",
                fix = "Mở thư viện linh kiện để đặt nguồn, tải và chân GND."
            )
            return DrcResult(false, errors, warnings, diagnostics)
        }

        // 1. Explicit solver support check: NEVER allow silent skipping
        components.filter { !isSimulationSupported(it.def.typeId) }.forEach { unsupported ->
            errors.add("Linh kiện ${unsupported.id} (${unsupported.def.typeId}) chưa có model trong bộ giải MNA.")
            diagnostics += SolverDiagnostic(
                code = "UNSUPPORTED_COMPONENT",
                title = "Linh kiện chưa hỗ trợ mô phỏng: ${unsupported.id}",
                cause = "Loại ${unsupported.def.typeId} chưa được hỗ trợ bởi bộ giải C++17 MNA.",
                fix = "Thay bằng linh kiện chuẩn có hỗ trợ hoặc xóa trước khi chạy mô phỏng.",
                componentId = unsupported.id,
                severity = "ERROR"
            )
        }

        val hasGround = components.any { it.def.typeId == "GND" && it.gndNet.isBlank() }
        if (!hasGround) {
            errors.add("Thiếu điểm tham chiếu Mass chung (GND 0V). Hãy đặt ít nhất 1 chân GND.")
            diagnostics += SolverDiagnostic(
                code = "MISSING_GND",
                title = "Thiếu chân tham chiếu GND (0V)",
                cause = "Mạch SPICE bắt buộc có ít nhất 1 điểm tham chiếu 0V.",
                fix = "Thêm ký hiệu GND từ nhóm Nguồn và nối vào cực âm mạch."
            )
        }

        val twoPinVoltageSources = setOf(
            "VDC", "VAC", "BATTERY", "VPULSE",
            "BATTERY_18650", "BATTERY_CR2032", "SOLAR_PANEL", "VREF_2V5", "VSINE_GEN"
        )
        val singlePinVoltageSources = setOf("VCC", "VCLOCK")
        val sourceTypes = twoPinVoltageSources + singlePinVoltageSources + setOf("IDC")
        val hasSource = components.any { it.def.typeId in sourceTypes }
        if (!hasSource) {
            warnings.add("Mạch chưa có nguồn cấp (VCC/VDC/VAC/Battery).")
        }

        // 2. Endpoint validation
        val compMap = components.associateBy { it.id }
        wires.forEach { w ->
            if (w.fromPinId.isBlank() || w.toPinId.isBlank()) {
                errors.add("Dây ${w.id} chưa xác định rõ chân kết nối (endpoint).")
            } else {
                val c1 = compMap[w.fromCompId]
                val c2 = compMap[w.toCompId]
                if (c1 == null || c2 == null) {
                    errors.add("Dây ${w.id} tham chiếu tới linh kiện không tồn tại.")
                } else {
                    if (c1.def.pins.none { it.id == w.fromPinId }) {
                        errors.add("Dây ${w.id}: chân ${w.fromCompId}.${w.fromPinId} không hợp lệ.")
                    }
                    if (c2.def.pins.none { it.id == w.toPinId }) {
                        errors.add("Dây ${w.id}: chân ${w.toCompId}.${w.toPinId} không hợp lệ.")
                    }
                }
            }
        }

        val pinNetMap = buildPinNetMap(components, wires)
        val supplyNets = components
            .filter { it.def.typeId in (twoPinVoltageSources + singlePinVoltageSources) }
            .mapNotNull { src ->
                val outPin = if (src.def.typeId in singlePinVoltageSources) src.def.pins.firstOrNull()?.id
                else src.def.pins.getOrNull(1)?.id ?: src.def.pins.firstOrNull()?.id
                outPin?.let { pinNetMap["${src.id}.$it"] }
            }.toSet()

        // 3. Transitive BJT topology checks (multi-wire net-aware across all BJT catalog variants)
        val bjtTypes = setOf(
            "BJT_NPN", "BJT_PNP",
            "BJT_BC547", "BJT_BC557", "BJT_2N2222", "BJT_TIP122", "BJT_TIP127", "BJT_2N3055"
        )
        val resistorTypes = setOf("RES", "RES_HIGH_POWER", "SHUNT_RES", "NTC_10K", "THERMISTOR", "POT", "TRIMMER_POT")
        components.filter { it.def.typeId in bjtTypes }.forEach { bjt ->
            val netB = pinNetMap["${bjt.id}.B"]
            val netC = pinNetMap["${bjt.id}.C"]
            val netE = pinNetMap["${bjt.id}.E"]
            if (netB != null && netB == netC) {
                diagnostics += SolverDiagnostic(
                    code = "BJT_BASE_COLLECTOR_SHORT",
                    title = "BJT bị nối tắt B–C",
                    cause = "${bjt.id}.B và ${bjt.id}.C đang thuộc cùng một net ($netB).",
                    fix = "Tách dây giữa B và C; đặt điện trở hạn dòng vào B và nối C về tải.",
                    componentId = bjt.id
                )
                errors += "${bjt.id}: BJT base-collector short"
            } else if (netB != null && netB in supplyNets) {
                val basePinConnectedToRes = components.any { c ->
                    c.def.typeId in resistorTypes &&
                        (pinNetMap["${c.id}.1"] == netB || pinNetMap["${c.id}.2"] == netB) &&
                        !(pinNetMap["${c.id}.1"] in supplyNets && pinNetMap["${c.id}.2"] in supplyNets)
                }
                if (!basePinConnectedToRes) {
                    val severity = if (netE == "0") "WARNING" else "WARNING"
                    diagnostics += SolverDiagnostic(
                        code = "BJT_BASE_DIRECT_SUPPLY",
                        title = "BJT.B nối trực tiếp nguồn",
                        cause = "${bjt.id}.B nối trực tiếp vào nguồn không qua điện trở hạn dòng base.",
                        fix = "Thêm Rbase 1k–4.7k giữa nguồn kích và ${bjt.id}.B; C nối tải, E nối GND.",
                        componentId = bjt.id,
                        severity = severity
                    )
                    warnings += "${bjt.id}: base không có điện trở hạn dòng"
                }
            }
        }

        // 4. Motor flyback guidance (accepts any standard rectifier/Schottky/fast/TVS diode)
        val flybackDiodeTypes = setOf(
            "DIODE", "DIODE_SCHOTTKY", "TVS_DIODE",
            "DIODE_1N4148", "DIODE_1N5819", "DIODE_1N5822", "DIODE_UF4007", "DIODE_MBR20100"
        )
        components.filter { it.def.typeId == "MOTOR_DC" || it.def.typeId == "FAN_DC_12V" || it.def.typeId == "SOLENOID" }.forEach { motor ->
            val hasFlyback = components.any { it.def.typeId in flybackDiodeTypes }
            if (!hasFlyback) {
                diagnostics += SolverDiagnostic(
                    code = "MOTOR_MISSING_FLYBACK_DIODE",
                    title = "Motor thiếu diode flyback",
                    cause = "${motor.id} là tải cảm nhưng schematic chưa có diode dập xung bảo vệ.",
                    fix = "Thêm diode song song ngược chiều với motor để triệt xung cảm kháng.",
                    componentId = motor.id,
                    severity = "WARNING"
                )
                warnings += "${motor.id}: thiếu diode flyback"
            }
        }

        // 5. Floating / partially connected components
        val connectedPins = mutableSetOf<String>()
        wires.forEach { w ->
            connectedPins.add("${w.fromCompId}.${w.fromPinId}")
            connectedPins.add("${w.toCompId}.${w.toPinId}")
        }
        components.forEach { comp ->
            if (comp.def.typeId == "MOUNTING_HOLE_M3") return@forEach
            val countConnected = comp.def.pins.count { p -> connectedPins.contains("${comp.id}.${p.id}") }
            if (countConnected == 0) {
                warnings.add("Linh kiện ${comp.id} (${comp.def.displayName}) chưa được nối dây.")
            } else if (comp.def.pins.size >= 2 && countConnected == 1) {
                warnings.add("Linh kiện ${comp.id} mới nối 1/${comp.def.pins.size} chân (hở mạch).")
            }
        }

        // 6. Transitive voltage source short check (multi-wire net-aware)
        components.filter { it.def.typeId in twoPinVoltageSources }.forEach { src ->
            val p0 = src.def.pins.getOrNull(0)?.id ?: return@forEach
            val p1 = src.def.pins.getOrNull(1)?.id ?: return@forEach
            val n0 = pinNetMap["${src.id}.$p0"]
            val n1 = pinNetMap["${src.id}.$p1"]
            if (n0 != null && n0 == n1) {
                errors.add("Nguồn ${src.id} bị đấu chập trực tiếp cực (+) xuống cực (-) / GND!")
                diagnostics += SolverDiagnostic(
                    code = "VOLTAGE_SOURCE_SHORT",
                    title = "Chập nguồn ${src.id}",
                    cause = "Hai cực của nguồn ${src.id} nối cùng một net điện ($n0).",
                    fix = "Xóa đường nối tắt giữa hai cực nguồn trước khi mô phỏng.",
                    componentId = src.id
                )
            }
        }
        components.filter { it.def.typeId in singlePinVoltageSources }.forEach { vcc ->
            val p0 = vcc.def.pins.firstOrNull()?.id ?: return@forEach
            if (pinNetMap["${vcc.id}.$p0"] == "0") {
                errors.add("Nguồn ${vcc.id} bị đấu chập trực tiếp xuống GND (0V)!")
                diagnostics += SolverDiagnostic(
                    code = "VCC_SHORT_TO_GND",
                    title = "Chập nguồn ${vcc.id} xuống GND",
                    cause = "Chân nguồn ${vcc.id} đang nối thẳng vào điểm 0V.",
                    fix = "Tách đường dây nối tắt xuống GND.",
                    componentId = vcc.id
                )
            }
        }

        // 7. Honest notice for non-AVR MCUs (informational warning, never silent)
        val nonAvrMcuTypes = setOf(
            "STM32F103", "ESP32", "AT89C51",
            "ATTINY85", "ARDUINO_UNO", "ARDUINO_NANO", "ESP8266_12E", "ESP32_S3", "RP2040_PICO", "PIC16F877A"
        )
        components.filter { it.def.typeId in nonAvrMcuTypes }.forEach { mcu ->
            warnings.add("${mcu.id} (${mcu.def.typeId}): mô phỏng phần cứng mức chân nguồn/tải; nạp firmware .HEX chỉ hỗ trợ họ AVR (ATmega328P/2560).")
        }

        return DrcResult(isValid = errors.isEmpty(), errors = errors, warnings = warnings, diagnostics = diagnostics)
    }

    /**
     * Biên dịch Netlist cấp độ Vi Chân (Pin-Level Union-Find) không gán cứng VCC giả.
     * Bảo toàn CAP_POL / CAP_TANTALUM để bộ giải C++ phát hiện đúng ngược cực / quá áp.
     */
    fun compileCanvasNetlist(
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): String {
        if (components.isEmpty()) return ""

        val pinNetMap = buildPinNetMap(components, wires)
        val sb = StringBuilder()
        components.forEach { comp ->
            if (comp.def.typeId == "GND") return@forEach

            val pinNodes = comp.def.pins.map { pin ->
                (pinNetMap["${comp.id}.${pin.id}"] ?: "${comp.id}.${pin.id}").replace(".", "_")
            }

            if (comp.def.typeId == "BRIDGE_RECT" && pinNodes.size >= 4) {
                val (nAc1, nAc2, nPos, nNeg) = pinNodes
                sb.appendLine("${comp.id}_D1|DIODE|1N4007|$nAc1,$nPos")
                sb.appendLine("${comp.id}_D2|DIODE|1N4007|$nAc2,$nPos")
                sb.appendLine("${comp.id}_D3|DIODE|1N4007|$nNeg,$nAc1")
                sb.appendLine("${comp.id}_D4|DIODE|1N4007|$nNeg,$nAc2")
                return@forEach
            }

            // Preserve CAP_POL and CAP_TANTALUM so C++ solver enforces polarity & voltage rating!
            val spiceType = when (comp.def.typeId) {
                "CAP_CER" -> "CAP"
                else -> comp.def.typeId
            }
            val spiceVal = when {
                comp.isPowerSupply && comp.supplyMode == "AC" ->
                    "${withUnit(comp.voltageStr, "V")} ${withUnit(comp.frequencyStr, "Hz")}"
                comp.isPowerSupply -> withUnit(comp.voltageStr, "V")
                else -> comp.value
            }

            val nodesCsv = if (pinNodes.isEmpty()) "0,0,0" else pinNodes.joinToString(",")
            sb.appendLine("${comp.id}|$spiceType|$spiceVal|$nodesCsv")
        }

        return sb.toString()
    }

    fun getComponentTelemetry(compId: String): TelemetryData {
        if (!nativeLoaded) {
            return TelemetryData(id = compId, type = "OFFLINE", status = "NO_ENGINE", values = emptyMap())
        }
        return try {
            val jsonStr = getComponentTelemetryJson(compId)
            val json = JSONObject(jsonStr)
            val valuesJson = json.getJSONObject("values")
            val valuesMap = linkedMapOf<String, Double>()
            val keys = valuesJson.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                valuesMap[key] = valuesJson.getDouble(key)
            }
            TelemetryData(
                id = json.getString("id"),
                type = json.getString("type"),
                status = json.getString("status"),
                values = valuesMap
            )
        } catch (_: Exception) {
            TelemetryData(
                id = compId,
                type = "ERROR",
                status = "PARSE_ERROR",
                values = emptyMap()
            )
        }
    }
}
