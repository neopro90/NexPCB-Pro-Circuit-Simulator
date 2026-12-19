package com.nexpcb.pro.model

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf

object ComponentLibrary {

    val voltageOptions = listOf("3.3V", "5V", "9V", "12V", "15V", "24V", "48V", "220V")
    val currentLimitOptions = listOf("0.5A", "1A", "2A", "3A", "5A", "10A")
    val frequencyOptions = listOf("50Hz", "60Hz", "400Hz", "1kHz", "10kHz")

    private val baseCatalog: Map<ComponentCategory, List<ComponentDefinition>> = mapOf(
        ComponentCategory.SOURCES to listOf(
            ComponentDefinition(
                typeId = "VCC",
                displayName = "Chân Nguồn VCC (Ghim Net)",
                category = ComponentCategory.SOURCES,
                icon = "🔌",
                defaultValue = "DC 12V/2A",
                idPrefix = "VCC",
                presetValues = listOf("3.3V", "5V", "9V", "12V", "15V", "24V", "48V", "220V"),
                bodyWidth = 20f,
                bodyHeight = 20f,
                pins = listOf(
                    Pin("1", "OUT", 22f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "GND",
                displayName = "Chân Mass GND (Ghim Chân)",
                category = ComponentCategory.SOURCES,
                icon = "⏚",
                defaultValue = "0V",
                idPrefix = "G",
                presetValues = listOf("0V"),
                bodyWidth = 22f,
                bodyHeight = 16f,
                pins = listOf(
                    Pin("1", "GND", 0f, -20f, false)
                )
            ),
            ComponentDefinition(
                typeId = "VDC",
                displayName = "Nguồn Độc Lập DC",
                category = ComponentCategory.SOURCES,
                icon = "🔋",
                defaultValue = "12V",
                idPrefix = "V",
                presetValues = listOf("3.3V", "5V", "9V", "12V", "24V", "48V"),
                bodyWidth = 28f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("1", "-", -26f, 0f, false),
                    Pin("2", "+", 26f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "VAC",
                displayName = "Nguồn Xoay Chiều AC",
                category = ComponentCategory.SOURCES,
                icon = "⚡",
                defaultValue = "220V 50Hz",
                idPrefix = "AC",
                presetValues = listOf("12V", "24V", "110V", "220V"),
                bodyWidth = 28f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("1", "~1", -26f, 0f, false),
                    Pin("2", "~2", 26f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "BATTERY",
                displayName = "Pin / Ắc-quy DC",
                category = ComponentCategory.SOURCES,
                icon = "🪫",
                defaultValue = "9V",
                idPrefix = "BAT",
                presetValues = listOf("1.5V AA", "3.7V Li-Ion", "9V", "12V 7Ah", "24V"),
                bodyWidth = 28f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("1", "-", -26f, 0f, false),
                    Pin("2", "+", 26f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "VPULSE",
                displayName = "Nguồn Xung Vuông / PWM",
                category = ComponentCategory.SOURCES,
                icon = "⎍",
                defaultValue = "5V 1kHz 50%",
                idPrefix = "VP",
                presetValues = listOf("5V 1kHz 50%", "5V 10kHz 25%", "12V 20kHz 75%", "3.3V 50Hz 10%"),
                bodyWidth = 28f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("1", "-", -26f, 0f, false),
                    Pin("2", "OUT", 26f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "VCLOCK",
                displayName = "Xung Nhịp Clock Số",
                category = ComponentCategory.SOURCES,
                icon = "⏱️",
                defaultValue = "1Hz TTL",
                idPrefix = "CLK",
                presetValues = listOf("1Hz TTL", "10Hz TTL", "1kHz TTL", "1MHz TTL"),
                bodyWidth = 20f,
                bodyHeight = 20f,
                pins = listOf(
                    Pin("1", "CLK", 22f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "IDC",
                displayName = "Nguồn Dòng Điện DC",
                category = ComponentCategory.SOURCES,
                icon = "⇶",
                defaultValue = "10mA",
                idPrefix = "I",
                presetValues = listOf("1mA", "10mA", "20mA", "100mA", "1A"),
                bodyWidth = 28f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("1", "-", -26f, 0f, false),
                    Pin("2", "+", 26f, 0f, true)
                )
            )
        ),

        ComponentCategory.PASSIVE to listOf(
            ComponentDefinition(
                typeId = "RES",
                displayName = "Điện Trở 1/4W",
                category = ComponentCategory.PASSIVE,
                icon = "∿",
                defaultValue = "1kΩ",
                idPrefix = "R",
                presetValues = listOf("0Ω", "100Ω", "220Ω", "330Ω", "470Ω", "1kΩ", "4.7kΩ", "10kΩ", "22kΩ", "100kΩ", "1MΩ"),
                bodyWidth = 28f,
                bodyHeight = 16f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("2", "2", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "JUMPER_0R",
                displayName = "Cầu Nhảy Jumper 0Ω (1-Layer)",
                category = ComponentCategory.PASSIVE,
                icon = "교",
                defaultValue = "0Ω",
                idPrefix = "RJ",
                presetValues = listOf("0Ω", "0R"),
                bodyWidth = 24f,
                bodyHeight = 14f,
                pins = listOf(
                    Pin("1", "1", -24f, 0f),
                    Pin("2", "2", 24f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "POT",
                displayName = "Biến Trở 3 Chân (Chiết Áp)",
                category = ComponentCategory.PASSIVE,
                icon = "🎛️",
                defaultValue = "10kΩ",
                idPrefix = "VR",
                presetValues = listOf("1kΩ", "5kΩ", "10kΩ", "50kΩ", "100kΩ"),
                bodyWidth = 28f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("W", "Wiper", 0f, -21f),
                    Pin("2", "2", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "CAP_POL",
                displayName = "Tụ Hóa (Phân Cực +/-)",
                category = ComponentCategory.PASSIVE,
                icon = "⫴+",
                defaultValue = "4700µF",
                idPrefix = "C",
                presetValues = listOf("10µF", "47µF", "100µF", "470µF", "1000µF", "2200µF", "4700µF"),
                bodyWidth = 18f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("1", "+", -22f, 0f),
                    Pin("2", "-", 22f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "CAP_CER",
                displayName = "Tụ Gốm / Mica (Không Cực)",
                category = ComponentCategory.PASSIVE,
                icon = "||",
                defaultValue = "100nF",
                idPrefix = "C",
                presetValues = listOf("22pF", "100pF", "1nF", "10nF", "100nF", "1µF"),
                bodyWidth = 18f,
                bodyHeight = 22f,
                pins = listOf(
                    Pin("1", "1", -22f, 0f),
                    Pin("2", "2", 22f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "IND",
                displayName = "Cuộn Cảm Xung",
                category = ComponentCategory.PASSIVE,
                icon = "⌇",
                defaultValue = "33µH",
                idPrefix = "L",
                presetValues = listOf("10µH", "33µH", "100µH", "470µH", "1mH"),
                bodyWidth = 28f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("2", "2", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "IND_FERRITE",
                displayName = "Cuộn Cảm Lõi Ferrite",
                category = ComponentCategory.PASSIVE,
                icon = "⌇═",
                defaultValue = "100µH",
                idPrefix = "L",
                presetValues = listOf("47µH", "100µH", "220µH", "1mH", "10mH"),
                bodyWidth = 28f,
                bodyHeight = 20f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("2", "2", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "CRYSTAL",
                displayName = "Thạch Anh Dao Động XTAL",
                category = ComponentCategory.PASSIVE,
                icon = "💎",
                defaultValue = "16MHz",
                idPrefix = "Y",
                presetValues = listOf("32.768kHz", "4MHz", "8MHz", "12MHz", "16MHz", "20MHz"),
                bodyWidth = 20f,
                bodyHeight = 22f,
                pins = listOf(
                    Pin("1", "X1", -22f, 0f),
                    Pin("2", "X2", 22f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "FUSE",
                displayName = "Cầu Chì Bảo Vệ",
                category = ComponentCategory.PASSIVE,
                icon = "⏛",
                defaultValue = "2A 250V",
                idPrefix = "F",
                presetValues = listOf("0.5A", "1A", "2A", "5A", "10A"),
                bodyWidth = 28f,
                bodyHeight = 16f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("2", "2", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "THERMISTOR",
                displayName = "Nhiệt Trở NTC / PTC",
                category = ComponentCategory.PASSIVE,
                icon = "🌡️",
                defaultValue = "10kΩ NTC",
                idPrefix = "TH",
                presetValues = listOf("10kΩ NTC", "100kΩ NTC", "5Ω PTC"),
                bodyWidth = 28f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("2", "2", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "VARISTOR",
                displayName = "Varistor Chống Quá Áp (MOV)",
                category = ComponentCategory.PASSIVE,
                icon = "🛡️",
                defaultValue = "14D471K",
                idPrefix = "RV",
                presetValues = listOf("10D271K", "14D471K", "20D471K"),
                bodyWidth = 28f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("2", "2", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "CAP_TANTALUM",
                displayName = "Tụ Tantalum Phân Cực (+/-)",
                category = ComponentCategory.PASSIVE,
                icon = "🔋",
                defaultValue = "10µF/16V",
                idPrefix = "C",
                presetValues = listOf("1µF/16V", "4.7µF/16V", "10µF/16V", "22µF/25V", "47µF/16V"),
                bodyWidth = 24f,
                bodyHeight = 20f,
                pins = listOf(
                    Pin("1", "+", -24f, 0f),
                    Pin("2", "-", 24f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "FERRITE_BEAD",
                displayName = "Hạt Lọc Nhiễu Ferrite Bead",
                category = ComponentCategory.PASSIVE,
                icon = "🧲",
                defaultValue = "220Ω@100MHz",
                idPrefix = "FB",
                presetValues = listOf("60Ω@100MHz", "120Ω@100MHz", "220Ω@100MHz", "600Ω@100MHz"),
                bodyWidth = 28f,
                bodyHeight = 16f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("2", "2", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "PTC_POLYFUSE",
                displayName = "Cầu Chì Tự Phục Hồi (PTC)",
                category = ComponentCategory.PASSIVE,
                icon = "🛡️",
                defaultValue = "500mA",
                idPrefix = "F",
                presetValues = listOf("250mA", "500mA", "1A", "2A", "3A"),
                bodyWidth = 28f,
                bodyHeight = 16f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("2", "2", 26f, 0f)
                )
            )
        ),

        ComponentCategory.SEMICONDUCTORS to listOf(
            ComponentDefinition(
                typeId = "BJT_NPN",
                displayName = "Transistor NPN",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "⧿",
                defaultValue = "2N3904",
                idPrefix = "Q",
                presetValues = listOf("2N3904", "2SC1815", "BC547", "TIP41C", "2N2222"),
                bodyWidth = 26f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("B", "Base", -25f, 0f),
                    Pin("C", "Collector", 10f, -25f),
                    Pin("E", "Emitter", 10f, 25f)
                )
            ),
            ComponentDefinition(
                typeId = "BJT_PNP",
                displayName = "Transistor PNP",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "⧿",
                defaultValue = "2N3906",
                idPrefix = "Q",
                presetValues = listOf("2N3906", "2SA1015", "BC557", "TIP42C"),
                bodyWidth = 26f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("B", "Base", -25f, 0f),
                    Pin("C", "Collector", 10f, -25f),
                    Pin("E", "Emitter", 10f, 25f)
                )
            ),
            ComponentDefinition(
                typeId = "MOSFET_N",
                displayName = "Power MOSFET Kênh N",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "⚡",
                defaultValue = "IRFZ44N",
                idPrefix = "M",
                presetValues = listOf("IRFZ44N", "IRF540N", "2N7000", "AO3400"),
                bodyWidth = 26f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("G", "Gate", -25f, 0f),
                    Pin("D", "Drain", 10f, -25f),
                    Pin("S", "Source", 10f, 25f)
                )
            ),
            ComponentDefinition(
                typeId = "MOSFET_P",
                displayName = "Power MOSFET Kênh P",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "⚡",
                defaultValue = "IRF9540N",
                idPrefix = "M",
                presetValues = listOf("IRF9540N", "IRF5305", "AO3401"),
                bodyWidth = 26f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("G", "Gate", -25f, 0f),
                    Pin("D", "Drain", 10f, -25f),
                    Pin("S", "Source", 10f, 25f)
                )
            ),
            ComponentDefinition(
                typeId = "IGBT",
                displayName = "IGBT Công Suất Cao",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "⚡",
                defaultValue = "FGA25N120",
                idPrefix = "Q",
                presetValues = listOf("FGA25N120", "IRGP4063D", "G4PC50U"),
                bodyWidth = 26f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("G", "Gate", -25f, 0f),
                    Pin("C", "Collector", 10f, -25f),
                    Pin("E", "Emitter", 10f, 25f)
                )
            ),
            ComponentDefinition(
                typeId = "DIODE",
                displayName = "Diode Chỉnh Lưu",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "▷|",
                defaultValue = "1N4007",
                idPrefix = "D",
                presetValues = listOf("1N4148", "1N4007", "1N5408", "UF4007"),
                bodyWidth = 22f,
                bodyHeight = 20f,
                pins = listOf(
                    Pin("A", "Anode", -23f, 0f),
                    Pin("K", "Cathode", 23f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "DIODE_SCHOTTKY",
                displayName = "Diode Schottky Xung",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "▷⎋",
                defaultValue = "SS34",
                idPrefix = "D",
                presetValues = listOf("1N5819", "SS34", "1N5822", "MBR20100"),
                bodyWidth = 22f,
                bodyHeight = 20f,
                pins = listOf(
                    Pin("A", "Anode", -23f, 0f),
                    Pin("K", "Cathode", 23f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "ZENER",
                displayName = "Diode Zener Ổn Áp",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "▷|",
                defaultValue = "5.1V",
                idPrefix = "ZD",
                presetValues = listOf("3.3V", "5.1V", "9.1V", "12V", "15V"),
                bodyWidth = 22f,
                bodyHeight = 20f,
                pins = listOf(
                    Pin("A", "Anode", -23f, 0f),
                    Pin("K", "Cathode", 23f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "BRIDGE_RECT",
                displayName = "Cầu Diode Chỉnh Lưu 4 Chân",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "◇",
                defaultValue = "KBP307 3A",
                idPrefix = "BR",
                presetValues = listOf("MB10S 0.8A", "KBP307 3A", "GBJ1510 15A", "KBPC3510 35A"),
                bodyWidth = 32f,
                bodyHeight = 32f,
                pins = listOf(
                    Pin("AC1", "~1", -28f, -10f),
                    Pin("AC2", "~2", -28f, 10f),
                    Pin("+", "+", 28f, -10f),
                    Pin("-", "-", 28f, 10f)
                )
            ),
            ComponentDefinition(
                typeId = "LED",
                displayName = "Đèn LED 5mm / SMD",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "💡",
                defaultValue = "Green",
                idPrefix = "LED",
                presetValues = listOf("Green", "Red", "Blue", "Yellow", "White"),
                bodyWidth = 22f,
                bodyHeight = 20f,
                pins = listOf(
                    Pin("A", "Anode", -23f, 0f),
                    Pin("K", "Cathode", 23f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "LED_RGB",
                displayName = "Đèn LED RGB 4 Chân",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "🌈",
                defaultValue = "Common Cathode",
                idPrefix = "RGB",
                presetValues = listOf("Common Cathode", "Common Anode"),
                bodyWidth = 30f,
                bodyHeight = 34f,
                pins = listOf(
                    Pin("R", "R", -27f, -11f),
                    Pin("G", "G", -27f, 0f),
                    Pin("B", "B", -27f, 11f),
                    Pin("COM", "COM", 27f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "SCR",
                displayName = "Thyristor (SCR)",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "▷|\\",
                defaultValue = "BT151",
                idPrefix = "SCR",
                presetValues = listOf("MCR100", "BT151", "TYN612"),
                bodyWidth = 24f,
                bodyHeight = 22f,
                pins = listOf(
                    Pin("A", "Anode", -24f, 0f),
                    Pin("K", "Cathode", 24f, 0f),
                    Pin("G", "Gate", 6f, 23f)
                )
            ),
            ComponentDefinition(
                typeId = "TRIAC",
                displayName = "Triac Điều Khiển AC",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "⧓",
                defaultValue = "BT136",
                idPrefix = "TR",
                presetValues = listOf("BT136", "BTA16-600B", "MAC97A6"),
                bodyWidth = 24f,
                bodyHeight = 22f,
                pins = listOf(
                    Pin("MT1", "MT1", -24f, 0f),
                    Pin("MT2", "MT2", 24f, 0f),
                    Pin("G", "Gate", 8f, 23f)
                )
            ),
            ComponentDefinition(
                typeId = "OPTOCOUPLER",
                displayName = "Opto Cách Ly Quang PC817",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "🔆",
                defaultValue = "PC817",
                idPrefix = "OP",
                presetValues = listOf("PC817", "4N35", "TLP250", "MOC3021"),
                bodyWidth = 36f,
                bodyHeight = 32f,
                pins = listOf(
                    Pin("A", "A", -30f, -8f),
                    Pin("K", "K", -30f, 8f),
                    Pin("C", "C", 30f, -8f),
                    Pin("E", "E", 30f, 8f)
                )
            ),
            ComponentDefinition(
                typeId = "TVS_DIODE",
                displayName = "Diode TVS Chống Sét / ESD",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "⚡",
                defaultValue = "15V TVS",
                idPrefix = "D",
                presetValues = listOf("5V TVS", "12V TVS", "15V TVS", "24V TVS", "33V TVS"),
                bodyWidth = 28f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("A", "A", -26f, 0f),
                    Pin("K", "K", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "JFET_N",
                displayName = "Transistor JFET Kênh N",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "⧿",
                defaultValue = "2N5457",
                idPrefix = "J",
                presetValues = listOf("2N5457", "J201", "BF245A", "2SK170"),
                bodyWidth = 28f,
                bodyHeight = 30f,
                pins = listOf(
                    Pin("G", "G", -24f, 0f),
                    Pin("D", "D", 12f, -24f),
                    Pin("S", "S", 12f, 24f)
                )
            ),
            ComponentDefinition(
                typeId = "DIAC",
                displayName = "Diode Hai Chiều DIAC (DB3)",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "↔️",
                defaultValue = "DB3 32V",
                idPrefix = "D",
                presetValues = listOf("DB3 32V", "DB4 40V"),
                bodyWidth = 26f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("1", "1", -24f, 0f),
                    Pin("2", "2", 24f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "TL431",
                displayName = "IC Tham Chiếu Áp TL431 (2.5V)",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "📐",
                defaultValue = "TL431 2.5V",
                idPrefix = "U",
                presetValues = listOf("TL431 2.5V", "TLV431 1.24V"),
                bodyWidth = 28f,
                bodyHeight = 28f,
                pins = listOf(
                    Pin("REF", "REF", -24f, 0f),
                    Pin("A", "A", 12f, 24f),
                    Pin("K", "K", 12f, -24f)
                )
            ),
            ComponentDefinition(
                typeId = "PHOTODIODE",
                displayName = "Photodiode Cảm Biến Quang",
                category = ComponentCategory.SEMICONDUCTORS,
                icon = "☀️",
                defaultValue = "BPW34",
                idPrefix = "D",
                presetValues = listOf("BPW34", "SFH203", "BPV10"),
                bodyWidth = 26f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("A", "A", -24f, 0f),
                    Pin("K", "K", 24f, 0f)
                )
            )
        ),

        ComponentCategory.ELECTROMECH to listOf(
            ComponentDefinition(
                typeId = "SWITCH_SPST",
                displayName = "Công Tắc Đơn SPST",
                category = ComponentCategory.ELECTROMECH,
                icon = "⏻",
                defaultValue = "OPEN",
                idPrefix = "SW",
                presetValues = listOf("OPEN", "CLOSED"),
                bodyWidth = 24f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("1", "1", -24f, 0f),
                    Pin("2", "2", 24f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "SWITCH_SPDT",
                displayName = "Công Tắc Chuyển Mạch SPDT",
                category = ComponentCategory.ELECTROMECH,
                icon = "🔀",
                defaultValue = "POS_A",
                idPrefix = "SW",
                presetValues = listOf("POS_A", "POS_B"),
                bodyWidth = 26f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("COM", "COM", -25f, 0f),
                    Pin("NO", "A", 25f, -9f),
                    Pin("NC", "B", 25f, 9f)
                )
            ),
            ComponentDefinition(
                typeId = "PUSH_BUTTON",
                displayName = "Nút Nhấn Tạm Thời (NO)",
                category = ComponentCategory.ELECTROMECH,
                icon = "🔘",
                defaultValue = "MOMENTARY",
                idPrefix = "BTN",
                presetValues = listOf("MOMENTARY", "PRESSED"),
                bodyWidth = 24f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("1", "1", -24f, 0f),
                    Pin("2", "2", 24f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "RELAY",
                displayName = "Rơ-le Tiếp Điểm SPDT",
                category = ComponentCategory.ELECTROMECH,
                icon = "🧲",
                defaultValue = "5V SPDT",
                idPrefix = "RL",
                presetValues = listOf("5V SPDT", "12V SPDT", "24V SPDT"),
                bodyWidth = 40f,
                bodyHeight = 36f,
                pins = listOf(
                    Pin("COIL1", "L+", -32f, -10f),
                    Pin("COIL2", "L-", -32f, 10f),
                    Pin("COM", "COM", 32f, 0f),
                    Pin("NO", "NO", 32f, -12f),
                    Pin("NC", "NC", 32f, 12f)
                )
            ),
            ComponentDefinition(
                typeId = "TRANSFORMER",
                displayName = "Biến Áp Cách Ly 4 Chân",
                category = ComponentCategory.ELECTROMECH,
                icon = "🌀",
                defaultValue = "220V/15V",
                idPrefix = "TR",
                presetValues = listOf("220V/12V", "220V/15V", "220V/24V", "110V/12V"),
                bodyWidth = 32f,
                bodyHeight = 32f,
                pins = listOf(
                    Pin("1", "PRI+", -28f, -10f),
                    Pin("3", "PRI-", -28f, 10f),
                    Pin("2", "SEC+", 28f, -10f),
                    Pin("4", "SEC-", 28f, 10f)
                )
            ),
            ComponentDefinition(
                typeId = "BUZZER",
                displayName = "Còi Chip Báo Động (Buzzer)",
                category = ComponentCategory.ELECTROMECH,
                icon = "🔊",
                defaultValue = "5V Active",
                idPrefix = "BZ",
                presetValues = listOf("5V Active", "12V Active", "Passive 2.7kHz"),
                bodyWidth = 24f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("1", "+", -24f, 0f),
                    Pin("2", "-", 24f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "LAMP",
                displayName = "Bóng Đèn Sợi Đốt",
                category = ComponentCategory.ELECTROMECH,
                icon = "🔆",
                defaultValue = "12V 5W",
                idPrefix = "LMP",
                presetValues = listOf("6V 3W", "12V 5W", "24V 10W", "220V 40W"),
                bodyWidth = 24f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("1", "1", -24f, 0f),
                    Pin("2", "2", 24f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "MOTOR_DC",
                displayName = "Động Cơ 12V DC",
                category = ComponentCategory.ELECTROMECH,
                icon = "⚙️",
                defaultValue = "2450 RPM",
                idPrefix = "M",
                presetValues = listOf("1200 RPM", "2450 RPM", "3600 RPM", "5000 RPM"),
                bodyWidth = 34f,
                bodyHeight = 32f,
                pins = listOf(
                    Pin("1", "+", -29f, 0f),
                    Pin("2", "-", 29f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "STEPPER_MOTOR",
                displayName = "Động Cơ Bước NEMA 17",
                category = ComponentCategory.ELECTROMECH,
                icon = "⚙️",
                defaultValue = "1.8° 4-Wire",
                idPrefix = "STP",
                presetValues = listOf("0.9° Step", "1.8° Step", "3.6° Step"),
                bodyWidth = 40f,
                bodyHeight = 40f,
                pins = listOf(
                    Pin("A+", "A+", -32f, -12f),
                    Pin("A-", "A-", -32f, 12f),
                    Pin("B+", "B+", 32f, -12f),
                    Pin("B-", "B-", 32f, 12f)
                )
            ),
            ComponentDefinition(
                typeId = "SERVO_MOTOR",
                displayName = "Động Cơ Servo SG90",
                category = ComponentCategory.ELECTROMECH,
                icon = "🦾",
                defaultValue = "0° - 180°",
                idPrefix = "SRV",
                presetValues = listOf("0° - 180°", "0° - 270°", "360° Continuous"),
                bodyWidth = 36f,
                bodyHeight = 30f,
                pins = listOf(
                    Pin("PWM", "PWM", -30f, -10f),
                    Pin("VCC", "5V", -30f, 0f),
                    Pin("GND", "GND", -30f, 10f)
                )
            ),
            ComponentDefinition(
                typeId = "VFD_INVERTER",
                displayName = "Biến Tần VFD 3-Pha",
                category = ComponentCategory.ELECTROMECH,
                icon = "⚡",
                defaultValue = "3-Phase 0-60Hz",
                idPrefix = "VFD",
                presetValues = listOf("3-Phase 50Hz", "3-Phase 60Hz", "0-400Hz HighSpeed"),
                bodyWidth = 48f,
                bodyHeight = 52f,
                pins = listOf(
                    Pin("DC+", "DC+", -36f, -18f),
                    Pin("DC-", "DC-", -36f, -6f),
                    Pin("FWD", "FWD", -36f, 6f),
                    Pin("U", "U", 36f, -14f),
                    Pin("V", "V", 36f, 0f),
                    Pin("W", "W", 36f, 14f),
                    Pin("GND", "GND", -36f, 18f)
                )
            ),
            ComponentDefinition(
                typeId = "MOTOR_3PH",
                displayName = "Động Cơ Không Đồng Bộ 3 Pha",
                category = ComponentCategory.ELECTROMECH,
                icon = "⚙️",
                defaultValue = "1500 RPM 3PH",
                idPrefix = "M",
                presetValues = listOf("1500 RPM 3PH", "3000 RPM 3PH", "750 RPM 3PH"),
                bodyWidth = 36f,
                bodyHeight = 36f,
                pins = listOf(
                    Pin("U", "U", -30f, -12f),
                    Pin("V", "V", -30f, 0f),
                    Pin("W", "W", -30f, 12f)
                )
            ),
            ComponentDefinition(
                typeId = "SWITCH_DPDT",
                displayName = "Công Tắc 2 Cực 2 Ngả (DPDT)",
                category = ComponentCategory.ELECTROMECH,
                icon = "🔀",
                defaultValue = "POS1_NC",
                idPrefix = "SW",
                presetValues = listOf("POS1_NC", "POS2_NO"),
                bodyWidth = 38f,
                bodyHeight = 40f,
                pins = listOf(
                    Pin("COM1", "C1", -30f, -10f),
                    Pin("NO1", "NO1", 30f, -16f),
                    Pin("NC1", "NC1", 30f, -4f),
                    Pin("COM2", "C2", -30f, 10f),
                    Pin("NO2", "NO2", 30f, 6f),
                    Pin("NC2", "NC2", 30f, 16f)
                )
            ),
            ComponentDefinition(
                typeId = "SPEAKER",
                displayName = "Loa Động 8Ω / 4Ω",
                category = ComponentCategory.ELECTROMECH,
                icon = "🔊",
                defaultValue = "8Ω 2W",
                idPrefix = "SPK",
                presetValues = listOf("4Ω 3W", "8Ω 2W", "8Ω 5W", "16Ω 1W"),
                bodyWidth = 28f,
                bodyHeight = 28f,
                pins = listOf(
                    Pin("1", "+", -24f, -8f),
                    Pin("2", "-", -24f, 8f)
                )
            )
        ),

        ComponentCategory.ICS to listOf(
            ComponentDefinition(
                typeId = "NE555",
                displayName = "IC NE555 Timer (DIP-8 / SOIC-8)",
                category = ComponentCategory.ICS,
                icon = "📟",
                defaultValue = "1kHz",
                idPrefix = "U",
                presetValues = listOf("100Hz", "500Hz", "1kHz", "5kHz", "20kHz"),
                bodyWidth = 42f,
                bodyHeight = 52f,
                pins = listOf(
                    // Preserves exact SPICE node index order [0..7] while arranging strictly in 2 rows!
                    Pin("TRIG", "TRIG", -33f, -6f),
                    Pin("THRES", "THRS", -33f, 6f),
                    Pin("DIS", "DIS", -33f, -18f),
                    Pin("OUT", "OUT", 33f, 6f, true),
                    Pin("CTRL", "CTRL", 33f, 18f),
                    Pin("VCC", "VCC", 33f, -18f),
                    Pin("RST", "RST", 33f, -6f),
                    Pin("GND", "GND", -33f, 18f)
                )
            ),
            ComponentDefinition(
                typeId = "OPAMP",
                displayName = "Op-Amp LM358",
                category = ComponentCategory.ICS,
                icon = "⊳",
                defaultValue = "LM358",
                idPrefix = "U",
                presetValues = listOf("LM358", "LM324", "MCP6002"),
                bodyWidth = 32f,
                bodyHeight = 28f,
                pins = listOf(
                    Pin("IN+", "IN+", -28f, -8f),
                    Pin("IN-", "IN-", -28f, 8f),
                    Pin("OUT", "OUT", 28f, 0f, true),
                    Pin("V+", "VCC", 0f, -26f),
                    Pin("V-", "GND", 0f, 26f)
                )
            ),
            ComponentDefinition(
                typeId = "OPAMP_TL072",
                displayName = "Op-Amp JFET TL072",
                category = ComponentCategory.ICS,
                icon = "⊳",
                defaultValue = "TL072",
                idPrefix = "U",
                presetValues = listOf("TL072", "TL074", "TL082"),
                bodyWidth = 32f,
                bodyHeight = 28f,
                pins = listOf(
                    Pin("IN+", "IN+", -28f, -8f),
                    Pin("IN-", "IN-", -28f, 8f),
                    Pin("OUT", "OUT", 28f, 0f, true),
                    Pin("V+", "VCC+", 0f, -26f),
                    Pin("V-", "VCC-", 0f, 26f)
                )
            ),
            ComponentDefinition(
                typeId = "OPAMP_LM741",
                displayName = "Op-Amp Chuẩn LM741",
                category = ComponentCategory.ICS,
                icon = "⊳",
                defaultValue = "LM741",
                idPrefix = "U",
                presetValues = listOf("LM741", "uA741"),
                bodyWidth = 32f,
                bodyHeight = 28f,
                pins = listOf(
                    Pin("IN+", "IN+", -28f, -8f),
                    Pin("IN-", "IN-", -28f, 8f),
                    Pin("OUT", "OUT", 28f, 0f, true),
                    Pin("V+", "VCC+", 0f, -26f),
                    Pin("V-", "VCC-", 0f, 26f)
                )
            ),
            ComponentDefinition(
                typeId = "OPAMP_NE5532",
                displayName = "Op-Amp Audio NE5532",
                category = ComponentCategory.ICS,
                icon = "⊳",
                defaultValue = "NE5532",
                idPrefix = "U",
                presetValues = listOf("NE5532", "OPA2134"),
                bodyWidth = 32f,
                bodyHeight = 28f,
                pins = listOf(
                    Pin("IN+", "IN+", -28f, -8f),
                    Pin("IN-", "IN-", -28f, 8f),
                    Pin("OUT", "OUT", 28f, 0f, true),
                    Pin("V+", "VCC+", 0f, -26f),
                    Pin("V-", "VCC-", 0f, 26f)
                )
            ),
            ComponentDefinition(
                typeId = "COMP_LM393",
                displayName = "IC So Sánh Comparator LM393",
                category = ComponentCategory.ICS,
                icon = "⊵",
                defaultValue = "LM393",
                idPrefix = "U",
                presetValues = listOf("LM393", "LM339"),
                bodyWidth = 32f,
                bodyHeight = 28f,
                pins = listOf(
                    Pin("IN+", "IN+", -28f, -8f),
                    Pin("IN-", "IN-", -28f, 8f),
                    Pin("OUT", "OUT", 28f, 0f, true),
                    Pin("V+", "VCC", 0f, -26f),
                    Pin("V-", "GND", 0f, 26f)
                )
            ),
            ComponentDefinition(
                typeId = "REG_7805",
                displayName = "IC Ổn Áp Tuyến Tính LM78xx",
                category = ComponentCategory.ICS,
                icon = "🔋",
                defaultValue = "LM7805 (5V)",
                idPrefix = "REG",
                presetValues = listOf("LM7805 (5V)", "LM7809 (9V)", "LM7812 (12V)", "AMS1117-3.3"),
                bodyWidth = 34f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("IN", "IN", -29f, 0f),
                    Pin("GND", "GND", 0f, 24f),
                    Pin("OUT", "OUT", 29f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "REG_LM317",
                displayName = "IC Ổn Áp Chỉnh Áp LM317",
                category = ComponentCategory.ICS,
                icon = "🎚️",
                defaultValue = "LM317 (1.25-37V)",
                idPrefix = "REG",
                presetValues = listOf("LM317 (1.25-37V)", "LM337 Negative"),
                bodyWidth = 34f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("IN", "IN", -29f, 0f),
                    Pin("ADJ", "ADJ", 0f, 24f),
                    Pin("OUT", "OUT", 29f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "BUCK_LM2596",
                displayName = "IC Nguồn Xung Buck LM2596",
                category = ComponentCategory.ICS,
                icon = "📉",
                defaultValue = "LM2596-ADJ 3A",
                idPrefix = "U",
                presetValues = listOf("LM2596-5.0", "LM2596-12", "LM2596-ADJ 3A"),
                bodyWidth = 42f,
                bodyHeight = 42f,
                pins = listOf(
                    Pin("VIN", "VIN", -33f, -12f),
                    Pin("ON", "ON/OFF", -33f, 0f),
                    Pin("OUT", "SW_OUT", 33f, -8f, true),
                    Pin("FB", "FB", 33f, 8f),
                    Pin("GND", "GND", -33f, 12f)
                )
            ),
            ComponentDefinition(
                typeId = "BOOST_MT3608",
                displayName = "IC Nguồn Xung Boost MT3608",
                category = ComponentCategory.ICS,
                icon = "📈",
                defaultValue = "MT3608 2A",
                idPrefix = "U",
                presetValues = listOf("MT3608 2A", "XL6009 4A"),
                bodyWidth = 42f,
                bodyHeight = 42f,
                pins = listOf(
                    Pin("VIN", "VIN", -33f, -12f),
                    Pin("EN", "EN", -33f, 0f),
                    Pin("SW", "SW", 33f, -8f, true),
                    Pin("FB", "FB", 33f, 8f),
                    Pin("GND", "GND", -33f, 12f)
                )
            ),
            ComponentDefinition(
                typeId = "STEP_DRIVER",
                displayName = "Driver Bước A4988 (2 Hàng)",
                category = ComponentCategory.ICS,
                icon = "🎛️",
                defaultValue = "1/16 Microstep",
                idPrefix = "DRV",
                presetValues = listOf("Full Step", "1/2 Step", "1/8 Step", "1/16 Microstep"),
                bodyWidth = 46f,
                bodyHeight = 64f,
                pins = listOf(
                    Pin("EN", "EN", -35f, -24f),
                    Pin("DIR", "DIR", -35f, -12f),
                    Pin("STP", "STP", -35f, 0f),
                    Pin("VDD", "VDD", -35f, 12f),
                    Pin("GND", "GND", -35f, 24f),
                    Pin("VM", "VMOT", 35f, -24f),
                    Pin("1A", "1A", 35f, -12f, true),
                    Pin("1B", "1B", 35f, 0f, true),
                    Pin("2A", "2A", 35f, 12f, true),
                    Pin("2B", "2B", 35f, 24f, true)
                )
            ),
            ComponentDefinition(
                typeId = "REG_AMS1117_3V3",
                displayName = "IC Ổn Áp LDO AMS1117-3.3",
                category = ComponentCategory.ICS,
                icon = "🔋",
                defaultValue = "3.3V 800mA",
                idPrefix = "U",
                presetValues = listOf("3.3V 800mA", "5.0V 800mA", "1.8V 800mA"),
                bodyWidth = 34f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("IN", "VIN", -28f, 0f),
                    Pin("GND", "GND", 0f, 24f),
                    Pin("OUT", "VOUT", 28f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "REG_7905",
                displayName = "IC Ổn Áp Âm LM7905 (-5V/-12V)",
                category = ComponentCategory.ICS,
                icon = "🔋",
                defaultValue = "-5V",
                idPrefix = "U",
                presetValues = listOf("-5V", "-9V", "-12V", "-15V"),
                bodyWidth = 34f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("GND", "GND", 0f, 24f),
                    Pin("IN", "IN-", -28f, 0f),
                    Pin("OUT", "OUT-", 28f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "IR2110",
                displayName = "IC Kích Cổng MOSFET IR2110",
                category = ComponentCategory.ICS,
                icon = "⚡",
                defaultValue = "IR2110 500V",
                idPrefix = "U",
                presetValues = listOf("IR2110 500V", "IR2104 Half-Bridge"),
                bodyWidth = 44f,
                bodyHeight = 46f,
                pins = listOf(
                    Pin("VCC", "VCC", -34f, -15f),
                    Pin("HIN", "HIN", -34f, -5f),
                    Pin("LIN", "LIN", -34f, 5f),
                    Pin("GND", "COM", -34f, 15f),
                    Pin("VB", "VB", 34f, -15f),
                    Pin("HO", "HO", 34f, -5f, true),
                    Pin("VS", "VS", 34f, 5f),
                    Pin("LO", "LO", 34f, 15f, true)
                )
            ),
            ComponentDefinition(
                typeId = "L298N",
                displayName = "IC Cầu H Kép L298N (2A)",
                category = ComponentCategory.ICS,
                icon = "🤖",
                defaultValue = "L298N Dual H",
                idPrefix = "U",
                presetValues = listOf("L298N Dual H", "L293D 600mA"),
                bodyWidth = 46f,
                bodyHeight = 56f,
                pins = listOf(
                    Pin("VS", "VS", -35f, -20f),
                    Pin("IN1", "IN1", -35f, -10f),
                    Pin("IN2", "IN2", -35f, 0f),
                    Pin("ENA", "ENA", -35f, 10f),
                    Pin("GND", "GND", -35f, 20f),
                    Pin("OUT1", "OUT1", 35f, -15f, true),
                    Pin("OUT2", "OUT2", 35f, -5f, true),
                    Pin("OUT3", "OUT3", 35f, 5f, true),
                    Pin("OUT4", "OUT4", 35f, 15f, true)
                )
            )
        ),

        ComponentCategory.DIGITAL to listOf(
            ComponentDefinition(
                typeId = "GATE_AND",
                displayName = "Cổng Logic AND",
                category = ComponentCategory.DIGITAL,
                icon = "&",
                defaultValue = "AND 2-In",
                idPrefix = "G",
                presetValues = listOf("AND 2-In", "CMOS 5V", "TTL 5V"),
                bodyWidth = 26f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("A", "A", -25f, -7f),
                    Pin("B", "B", -25f, 7f),
                    Pin("Y", "Y", 25f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "GATE_OR",
                displayName = "Cổng Logic OR",
                category = ComponentCategory.DIGITAL,
                icon = "≥1",
                defaultValue = "OR 2-In",
                idPrefix = "G",
                presetValues = listOf("OR 2-In", "CMOS 5V", "TTL 5V"),
                bodyWidth = 26f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("A", "A", -25f, -7f),
                    Pin("B", "B", -25f, 7f),
                    Pin("Y", "Y", 25f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "GATE_NOT",
                displayName = "Cổng Đảo NOT",
                category = ComponentCategory.DIGITAL,
                icon = "1o",
                defaultValue = "NOT",
                idPrefix = "G",
                presetValues = listOf("NOT", "Schmitt Trigger"),
                bodyWidth = 26f,
                bodyHeight = 22f,
                pins = listOf(
                    Pin("A", "A", -25f, 0f),
                    Pin("Y", "Y", 25f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "GATE_NAND",
                displayName = "Cổng Logic NAND",
                category = ComponentCategory.DIGITAL,
                icon = "&o",
                defaultValue = "NAND 2-In",
                idPrefix = "G",
                presetValues = listOf("NAND 2-In"),
                bodyWidth = 28f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("A", "A", -26f, -7f),
                    Pin("B", "B", -26f, 7f),
                    Pin("Y", "Y", 26f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "GATE_NOR",
                displayName = "Cổng Logic NOR",
                category = ComponentCategory.DIGITAL,
                icon = "≥1o",
                defaultValue = "NOR 2-In",
                idPrefix = "G",
                presetValues = listOf("NOR 2-In"),
                bodyWidth = 28f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("A", "A", -26f, -7f),
                    Pin("B", "B", -26f, 7f),
                    Pin("Y", "Y", 26f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "GATE_XOR",
                displayName = "Cổng Logic XOR",
                category = ComponentCategory.DIGITAL,
                icon = "=1",
                defaultValue = "XOR 2-In",
                idPrefix = "G",
                presetValues = listOf("XOR 2-In"),
                bodyWidth = 26f,
                bodyHeight = 24f,
                pins = listOf(
                    Pin("A", "A", -25f, -7f),
                    Pin("B", "B", -25f, 7f),
                    Pin("Y", "Y", 25f, 0f, true)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC00",
                displayName = "74HC00 (Quad NAND 2-Hàng)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC00",
                idPrefix = "U",
                presetValues = listOf("74HC00", "74LS00"),
                bodyWidth = 40f,
                bodyHeight = 42f,
                pins = listOf(
                    Pin("1A", "1A", -32f, -12f),
                    Pin("1B", "1B", -32f, 0f),
                    Pin("1Y", "1Y", 32f, 8f, true),
                    Pin("VCC", "VCC", 32f, -10f),
                    Pin("GND", "GND", -32f, 12f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC04",
                displayName = "74HC04 (Hex Inverter 2-Hàng)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC04",
                idPrefix = "U",
                presetValues = listOf("74HC04", "74LS04"),
                bodyWidth = 40f,
                bodyHeight = 42f,
                pins = listOf(
                    Pin("1A", "1A", -32f, -12f),
                    Pin("2A", "2A", -32f, 0f),
                    Pin("1Y", "1Y", 32f, 0f, true),
                    Pin("2Y", "2Y", 32f, 12f, true),
                    Pin("VCC", "VCC", 32f, -12f),
                    Pin("GND", "GND", -32f, 12f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC08",
                displayName = "74HC08 (Quad AND 2-Hàng)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC08",
                idPrefix = "U",
                presetValues = listOf("74HC08", "74LS08"),
                bodyWidth = 40f,
                bodyHeight = 42f,
                pins = listOf(
                    Pin("1A", "1A", -32f, -12f),
                    Pin("1B", "1B", -32f, 0f),
                    Pin("1Y", "1Y", 32f, 8f, true),
                    Pin("VCC", "VCC", 32f, -10f),
                    Pin("GND", "GND", -32f, 12f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC74",
                displayName = "74HC74 (Dual D-FF 2-Hàng)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC74",
                idPrefix = "U",
                presetValues = listOf("74HC74", "74LS74"),
                bodyWidth = 42f,
                bodyHeight = 50f,
                pins = listOf(
                    Pin("D", "D", -33f, -6f),
                    Pin("CLK", "CLK", -33f, 6f),
                    Pin("CLR", "CLR", -33f, -18f),
                    Pin("Q", "Q", 33f, 0f, true),
                    Pin("QN", "Q̄", 33f, 12f, true),
                    Pin("VCC", "VCC", 33f, -12f),
                    Pin("GND", "GND", -33f, 18f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC138",
                displayName = "74HC138 (3-to-8 Decoder 2-Hàng)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC138",
                idPrefix = "U",
                presetValues = listOf("74HC138"),
                bodyWidth = 44f,
                bodyHeight = 60f,
                pins = listOf(
                    Pin("A", "A0", -34f, -18f),
                    Pin("B", "A1", -34f, -6f),
                    Pin("C", "A2", -34f, 6f),
                    Pin("Y0", "Y0", 34f, -11f, true),
                    Pin("Y1", "Y1", 34f, 0f, true),
                    Pin("Y2", "Y2", 34f, 11f, true),
                    Pin("Y3", "Y3", 34f, 22f, true),
                    Pin("VCC", "VCC", 34f, -22f),
                    Pin("GND", "GND", -34f, 18f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC595",
                displayName = "74HC595 (Shift Register 2-Hàng)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC595",
                idPrefix = "U",
                presetValues = listOf("74HC595"),
                bodyWidth = 44f,
                bodyHeight = 60f,
                pins = listOf(
                    Pin("DS", "SER", -34f, -18f),
                    Pin("SHCP", "SRCLK", -34f, -6f),
                    Pin("STCP", "RCLK", -34f, 6f),
                    Pin("Q0", "Q0", 34f, -11f, true),
                    Pin("Q1", "Q1", 34f, 0f, true),
                    Pin("Q2", "Q2", 34f, 11f, true),
                    Pin("Q7S", "QH'", 34f, 22f, true),
                    Pin("VCC", "VCC", 34f, -22f),
                    Pin("GND", "GND", -34f, 18f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_CD4017",
                displayName = "CD4017 (Bộ Đếm Thập Phân 2-Hàng)",
                category = ComponentCategory.DIGITAL,
                icon = "🔟",
                defaultValue = "CD4017",
                idPrefix = "U",
                presetValues = listOf("CD4017BE"),
                bodyWidth = 44f,
                bodyHeight = 60f,
                pins = listOf(
                    Pin("CLK", "CLK", -34f, -18f),
                    Pin("EN", "EN", -34f, -6f),
                    Pin("RST", "RST", -34f, 6f),
                    Pin("Q0", "Q0", 34f, -11f, true),
                    Pin("Q1", "Q1", 34f, 0f, true),
                    Pin("Q2", "Q2", 34f, 11f, true),
                    Pin("Q3", "Q3", 34f, 22f, true),
                    Pin("VCC", "VDD", 34f, -22f),
                    Pin("GND", "VSS", -34f, 18f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC02",
                displayName = "74HC02 (Quad 2-Input NOR)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC02",
                idPrefix = "U",
                presetValues = listOf("74HC02", "74LS02"),
                bodyWidth = 40f,
                bodyHeight = 40f,
                pins = listOf(
                    Pin("1A", "1A", -32f, -10f),
                    Pin("1B", "1B", -32f, 2f),
                    Pin("1Y", "1Y", 32f, 4f, true),
                    Pin("VCC", "VCC", 32f, -12f),
                    Pin("GND", "GND", -32f, 14f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC14",
                displayName = "74HC14 (Hex Schmitt Inverter)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC14",
                idPrefix = "U",
                presetValues = listOf("74HC14", "74HCT14"),
                bodyWidth = 40f,
                bodyHeight = 44f,
                pins = listOf(
                    Pin("1A", "1A", -32f, -12f),
                    Pin("2A", "2A", -32f, 0f),
                    Pin("1Y", "1Y", 32f, -2f, true),
                    Pin("2Y", "2Y", 32f, 12f, true),
                    Pin("VCC", "VCC", 32f, -14f),
                    Pin("GND", "GND", -32f, 14f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC32",
                displayName = "74HC32 (Quad 2-Input OR)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC32",
                idPrefix = "U",
                presetValues = listOf("74HC32", "74LS32"),
                bodyWidth = 40f,
                bodyHeight = 40f,
                pins = listOf(
                    Pin("1A", "1A", -32f, -10f),
                    Pin("1B", "1B", -32f, 2f),
                    Pin("1Y", "1Y", 32f, 4f, true),
                    Pin("VCC", "VCC", 32f, -12f),
                    Pin("GND", "GND", -32f, 14f)
                )
            ),
            ComponentDefinition(
                typeId = "IC_74HC86",
                displayName = "74HC86 (Quad 2-Input XOR)",
                category = ComponentCategory.DIGITAL,
                icon = "🔲",
                defaultValue = "74HC86",
                idPrefix = "U",
                presetValues = listOf("74HC86", "74LS86"),
                bodyWidth = 40f,
                bodyHeight = 40f,
                pins = listOf(
                    Pin("1A", "1A", -32f, -10f),
                    Pin("1B", "1B", -32f, 2f),
                    Pin("1Y", "1Y", 32f, 4f, true),
                    Pin("VCC", "VCC", 32f, -12f),
                    Pin("GND", "GND", -32f, 14f)
                )
            )
        ),

        ComponentCategory.DISPLAY_SENSOR to listOf(
            ComponentDefinition(
                typeId = "SEG7_CC",
                displayName = "LED 7 Thanh (7-Segment 2-Hàng)",
                category = ComponentCategory.DISPLAY_SENSOR,
                icon = "8️⃣",
                defaultValue = "Common Cathode",
                idPrefix = "SEG",
                presetValues = listOf("Common Cathode", "Common Anode"),
                bodyWidth = 38f,
                bodyHeight = 50f,
                pins = listOf(
                    Pin("A", "A", -31f, -18f),
                    Pin("B", "B", -31f, -6f),
                    Pin("C", "C", -31f, 6f),
                    Pin("D", "D", -31f, 18f),
                    Pin("E", "E", 31f, -18f),
                    Pin("F", "F", 31f, -6f),
                    Pin("G", "G", 31f, 6f),
                    Pin("COM", "COM", 31f, 18f)
                )
            ),
            ComponentDefinition(
                typeId = "LCD_1602",
                displayName = "Màn Hình LCD 16x2 (2-Hàng)",
                category = ComponentCategory.DISPLAY_SENSOR,
                icon = "📺",
                defaultValue = "1602A Green",
                idPrefix = "LCD",
                presetValues = listOf("1602A Green", "1602A Blue I2C", "2004A"),
                bodyWidth = 52f,
                bodyHeight = 50f,
                pins = listOf(
                    Pin("VCC", "VCC", -38f, -18f),
                    Pin("GND", "GND", -38f, -6f),
                    Pin("SDA", "RS/SDA", -38f, 6f),
                    Pin("SCL", "E/SCL", -38f, 18f),
                    Pin("D4", "D4", 38f, -18f),
                    Pin("D5", "D5", 38f, -6f),
                    Pin("D6", "D6", 38f, 6f),
                    Pin("D7", "D7", 38f, 18f)
                )
            ),
            ComponentDefinition(
                typeId = "SENSOR_MQ2",
                displayName = "Cảm Biến Khí Gas MQ-2",
                category = ComponentCategory.DISPLAY_SENSOR,
                icon = "💨",
                defaultValue = "300ppm",
                idPrefix = "MQ",
                presetValues = listOf("100ppm Clean", "300ppm", "1000ppm Alarm"),
                bodyWidth = 38f,
                bodyHeight = 34f,
                pins = listOf(
                    Pin("VCC", "VCC", -31f, -9f),
                    Pin("GND", "GND", -31f, 9f),
                    Pin("AO", "AO", 31f, -9f, true),
                    Pin("DO", "DO", 31f, 9f, true)
                )
            ),
            ComponentDefinition(
                typeId = "SENSOR_LDR",
                displayName = "Quang Trở Cảm Biến Sáng LDR",
                category = ComponentCategory.DISPLAY_SENSOR,
                icon = "☀️",
                defaultValue = "500 Lux",
                idPrefix = "LDR",
                presetValues = listOf("10 Lux Dark", "500 Lux Indoor", "10000 Lux Sun"),
                bodyWidth = 28f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("1", "1", -26f, 0f),
                    Pin("2", "2", 26f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "SENSOR_DHT11",
                displayName = "Cảm Biến Nhiệt & Ẩm DHT11",
                category = ComponentCategory.DISPLAY_SENSOR,
                icon = "💧",
                defaultValue = "25°C 60%",
                idPrefix = "DHT",
                presetValues = listOf("25°C 60%", "30°C 80%", "DHT22"),
                bodyWidth = 36f,
                bodyHeight = 32f,
                pins = listOf(
                    Pin("VCC", "VCC", -30f, -9f),
                    Pin("DATA", "DATA", 30f, 0f, true),
                    Pin("GND", "GND", -30f, 9f)
                )
            )
        ),

        ComponentCategory.MCU to listOf(
            ComponentDefinition(
                typeId = "ATMEGA328P",
                displayName = "Arduino ATmega328P (2-Hàng)",
                category = ComponentCategory.MCU,
                icon = "💻",
                defaultValue = "16MHz",
                idPrefix = "MCU",
                presetValues = listOf("8MHz", "16MHz", "20MHz"),
                bodyWidth = 44f,
                bodyHeight = 52f,
                pins = listOf(
                    // Exact AVR VM order preserved [0:IN, 1:RX, 2:TX, 3:PWM, 4:D13, 5:D2, 6:VCC, 7:GND]
                    Pin("IN", "A0", -34f, -6f),
                    Pin("RX", "D0/RX", -34f, 6f),
                    Pin("TX", "D1/TX", -34f, 18f, true),
                    Pin("PWM", "D9/PWM", 34f, -18f, true),
                    Pin("D13", "D13/LED", 34f, -6f, true),
                    Pin("D2", "D2", 34f, 6f, true),
                    Pin("VCC", "5V", -34f, -18f),
                    Pin("GND", "GND", 34f, 18f)
                )
            ),
            ComponentDefinition(
                typeId = "ATMEGA2560",
                displayName = "ATmega2560 TQFP (SMD 4-Hàng)",
                category = ComponentCategory.MCU,
                icon = "💻",
                defaultValue = "16MHz 256KB",
                idPrefix = "MEGA",
                presetValues = listOf("16MHz 256KB"),
                bodyWidth = 68f,
                bodyHeight = 68f,
                pins = listOf(
                    // JEDEC 4-Row Quad-SMD QFP-16 counter-clockwise pinout (4 Left, 4 Bottom, 4 Right, 4 Top)
                    // Row 1 (Left top->bottom: Pads 1..4)
                    Pin("A0", "PF0/A0", -49f, -21f),
                    Pin("A1", "PF1/A1", -49f, -7f),
                    Pin("RX0", "PE0/RX0", -49f, 7f),
                    Pin("TX0", "PE1/TX0", -49f, 21f, true),
                    // Row 2 (Bottom left->right: Pads 5..8)
                    Pin("D2", "PE4/PWM2", -21f, 49f, true),
                    Pin("D3", "PE5/PWM3", -7f, 49f, true),
                    Pin("GND", "GND", 7f, 49f),
                    Pin("AREF", "AREF", 21f, 49f),
                    // Row 3 (Right bottom->top: Pads 9..12)
                    Pin("D20", "PD1/SDA", 49f, 21f),
                    Pin("D21", "PD0/SCL", 49f, 7f),
                    Pin("D13", "PB7/D13", 49f, -7f, true),
                    Pin("D12", "PB6/MISO", 49f, -21f),
                    // Row 4 (Top right->left: Pads 13..16)
                    Pin("VCC", "VCC_5V", 21f, -49f),
                    Pin("RST", "RESET", 7f, -49f),
                    Pin("XTAL1", "XTAL1", -7f, -49f),
                    Pin("XTAL2", "XTAL2", -21f, -49f)
                )
            ),
            ComponentDefinition(
                typeId = "AT89C51",
                displayName = "Vi Điều Khiển 8051 (2-Hàng)",
                category = ComponentCategory.MCU,
                icon = "🖥️",
                defaultValue = "11.0592MHz",
                idPrefix = "U",
                presetValues = listOf("11.0592MHz", "12MHz", "24MHz"),
                bodyWidth = 46f,
                bodyHeight = 62f,
                pins = listOf(
                    Pin("P1.0", "P1.0", -35f, -22f),
                    Pin("P1.1", "P1.1", -35f, -11f),
                    Pin("P3.0", "RXD", -35f, 0f),
                    Pin("P3.1", "TXD", -35f, 11f, true),
                    Pin("P2.0", "P2.0", 35f, -11f, true),
                    Pin("P2.1", "P2.1", 35f, 0f, true),
                    Pin("P0.0", "P0.0", 35f, 11f, true),
                    Pin("RST", "RST", 35f, 22f),
                    Pin("VCC", "VCC", 35f, -22f),
                    Pin("GND", "GND", -35f, 22f)
                )
            ),
            ComponentDefinition(
                typeId = "ESP32",
                displayName = "Module ESP32-WROOM (2-Hàng)",
                category = ComponentCategory.MCU,
                icon = "📶",
                defaultValue = "240MHz Wi-Fi/BLE",
                idPrefix = "ESP",
                presetValues = listOf("240MHz Wi-Fi/BLE", "ESP32-S3 AI Core", "ESP32-C3 RISC-V"),
                bodyWidth = 48f,
                bodyHeight = 62f,
                pins = listOf(
                    Pin("3V3", "3V3", -36f, -22f),
                    Pin("EN", "EN", -36f, -11f),
                    Pin("D2", "GPIO2", -36f, 0f, true),
                    Pin("D4", "GPIO4", -36f, 11f, true),
                    Pin("D18", "GPIO18", 36f, -22f, true),
                    Pin("D19", "GPIO19", 36f, -11f, true),
                    Pin("D21", "GPIO21", 36f, 0f, true),
                    Pin("D22", "GPIO22", 36f, 11f, true),
                    Pin("GND", "GND", -36f, 22f),
                    Pin("VIN", "VIN_5V", 36f, 22f)
                )
            ),
            ComponentDefinition(
                typeId = "STM32F103",
                displayName = "STM32F103C8 LQFP (SMD 4-Hàng)",
                category = ComponentCategory.MCU,
                icon = "🟦",
                defaultValue = "72MHz ARM M3",
                idPrefix = "STM",
                presetValues = listOf("72MHz ARM M3", "STM32F411 100MHz"),
                bodyWidth = 68f,
                bodyHeight = 68f,
                pins = listOf(
                    // JEDEC 4-Row Quad-SMD LQFP counter-clockwise pinout (Pads 1..16)
                    // Row 1 (Left top->bottom: Pads 1..4)
                    Pin("PA0", "PA0/WKUP", -49f, -21f),
                    Pin("PA1", "PA1/ADC1", -49f, -7f),
                    Pin("PA2", "PA2/TX2", -49f, 7f, true),
                    Pin("PA3", "PA3/RX2", -49f, 21f),
                    // Row 2 (Bottom left->right: Pads 5..8)
                    Pin("PB0", "PB0/TIM3", -21f, 49f, true),
                    Pin("PB1", "PB1/ADC9", -7f, 49f),
                    Pin("GND", "VSS/GND", 7f, 49f),
                    Pin("BOOT0", "BOOT0", 21f, 49f),
                    // Row 3 (Right bottom->top: Pads 9..12)
                    Pin("PB7", "PB7/SDA1", 49f, 21f),
                    Pin("PB6", "PB6/SCL1", 49f, 7f),
                    Pin("PA10", "PA10/RX1", 49f, -7f),
                    Pin("PA9", "PA9/TX1", 49f, -21f, true),
                    // Row 4 (Top right->left: Pads 13..16)
                    Pin("3V3", "VDD_3V3", 21f, -49f),
                    Pin("NRST", "NRST", 7f, -49f),
                    Pin("PC13", "PC13/LED", -7f, -49f, true),
                    Pin("VBAT", "VBAT", -21f, -49f)
                )
            )
        ),

        ComponentCategory.INSTRUMENTS to listOf(
            ComponentDefinition(
                typeId = "OSC_4CH",
                displayName = "Máy Hiện Sóng 4 Kênh",
                category = ComponentCategory.INSTRUMENTS,
                icon = "📈",
                defaultValue = "1ms/div 5V/div",
                idPrefix = "OSC",
                presetValues = listOf("1ms/div 5V/div", "100µs/div 2V/div", "10ms/div 10V/div"),
                bodyWidth = 42f,
                bodyHeight = 46f,
                pins = listOf(
                    Pin("CH1", "CH1", -33f, -16f),
                    Pin("CH2", "CH2", -33f, -5f),
                    Pin("CH3", "CH3", -33f, 6f),
                    Pin("CH4", "CH4", -33f, 17f),
                    Pin("GND", "GND", 33f, 12f)
                )
            ),
            ComponentDefinition(
                typeId = "DMM",
                displayName = "Đồng Hồ Vạn Năng DMM",
                category = ComponentCategory.INSTRUMENTS,
                icon = "📟",
                defaultValue = "DC Voltmeter",
                idPrefix = "DMM",
                presetValues = listOf("DC Voltmeter", "AC Voltmeter", "Ammeter", "Ohmmeter"),
                bodyWidth = 36f,
                bodyHeight = 28f,
                pins = listOf(
                    Pin("+", "V/Ω+", -30f, 0f),
                    Pin("-", "COM-", 30f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "LOGIC_ANALYZER",
                displayName = "Máy Phân Tích Logic 8 Kênh",
                category = ComponentCategory.INSTRUMENTS,
                icon = "📊",
                defaultValue = "24MHz 8-CH",
                idPrefix = "LA",
                presetValues = listOf("24MHz 8-CH", "100MHz 8-CH"),
                bodyWidth = 42f,
                bodyHeight = 50f,
                pins = listOf(
                    Pin("D0", "D0", -33f, -18f),
                    Pin("D1", "D1", -33f, -6f),
                    Pin("D2", "D2", -33f, 6f),
                    Pin("D3", "D3", -33f, 18f),
                    Pin("D4", "D4", 33f, -18f),
                    Pin("D5", "D5", 33f, -6f),
                    Pin("D6", "D6", 33f, 6f),
                    Pin("D7", "D7", 33f, 18f)
                )
            )
        ),

        ComponentCategory.CONNECTORS to listOf(
            ComponentDefinition(
                typeId = "PIN_HDR_1X2",
                displayName = "Header 1x2 (2.54mm)",
                category = ComponentCategory.CONNECTORS,
                icon = "🔗",
                defaultValue = "HDR 1x2",
                idPrefix = "J",
                presetValues = listOf("HDR 1x2", "PWR 2P"),
                bodyWidth = 24f,
                bodyHeight = 26f,
                pins = listOf(
                    Pin("1", "1", -24f, -6f),
                    Pin("2", "2", -24f, 6f)
                )
            ),
            ComponentDefinition(
                typeId = "PIN_HDR_1X4",
                displayName = "Header I2C/UART 1x4 (2.54mm)",
                category = ComponentCategory.CONNECTORS,
                icon = "🔗",
                defaultValue = "I2C 1x4",
                idPrefix = "J",
                presetValues = listOf("I2C 1x4", "UART 1x4", "HDR 1x4"),
                bodyWidth = 28f,
                bodyHeight = 44f,
                pins = listOf(
                    Pin("1", "1", -26f, -15f),
                    Pin("2", "2", -26f, -5f),
                    Pin("3", "3", -26f, 5f),
                    Pin("4", "4", -26f, 15f)
                )
            ),
            ComponentDefinition(
                typeId = "PIN_HDR_2X3",
                displayName = "Header Nạp AVR ISP 2x3",
                category = ComponentCategory.CONNECTORS,
                icon = "🔗",
                defaultValue = "ISP 2x3",
                idPrefix = "J",
                presetValues = listOf("ISP 2x3", "SPI 2x3"),
                bodyWidth = 40f,
                bodyHeight = 38f,
                pins = listOf(
                    Pin("1", "MISO", -32f, -10f),
                    Pin("3", "SCK", -32f, 0f),
                    Pin("5", "RST", -32f, 10f),
                    Pin("2", "VCC", 32f, -10f),
                    Pin("4", "MOSI", 32f, 0f),
                    Pin("6", "GND", 32f, 10f)
                )
            ),
            ComponentDefinition(
                typeId = "SCREW_TERM_2P",
                displayName = "Domino Bắt Vít 2P (5.08mm)",
                category = ComponentCategory.CONNECTORS,
                icon = "🔩",
                defaultValue = "KF301-2P",
                idPrefix = "J",
                presetValues = listOf("KF301-2P 15A", "TB-2P 24V"),
                bodyWidth = 28f,
                bodyHeight = 30f,
                pins = listOf(
                    Pin("1", "1", -26f, -7f),
                    Pin("2", "2", -26f, 7f)
                )
            ),
            ComponentDefinition(
                typeId = "SCREW_TERM_3P",
                displayName = "Domino Bắt Vít 3P (5.08mm)",
                category = ComponentCategory.CONNECTORS,
                icon = "🔩",
                defaultValue = "KF301-3P",
                idPrefix = "J",
                presetValues = listOf("KF301-3P 15A", "AC L-N-PE"),
                bodyWidth = 28f,
                bodyHeight = 38f,
                pins = listOf(
                    Pin("1", "1", -26f, -11f),
                    Pin("2", "2", -26f, 0f),
                    Pin("3", "3", -26f, 11f)
                )
            ),
            ComponentDefinition(
                typeId = "JST_XH_2P",
                displayName = "Giắc Nguồn JST-XH 2 Chân",
                category = ComponentCategory.CONNECTORS,
                icon = "🔌",
                defaultValue = "JST-XH 2P",
                idPrefix = "J",
                presetValues = listOf("JST-XH 2P", "LiPo 2P"),
                bodyWidth = 26f,
                bodyHeight = 28f,
                pins = listOf(
                    Pin("1", "+", -25f, -6f),
                    Pin("2", "-", -25f, 6f)
                )
            ),
            ComponentDefinition(
                typeId = "JST_XH_4P",
                displayName = "Giắc Tín Hiệu JST-XH 4 Chân",
                category = ComponentCategory.CONNECTORS,
                icon = "🔌",
                defaultValue = "JST-XH 4P",
                idPrefix = "J",
                presetValues = listOf("JST-XH 4P", "Stepper 4P"),
                bodyWidth = 28f,
                bodyHeight = 44f,
                pins = listOf(
                    Pin("1", "1", -26f, -15f),
                    Pin("2", "2", -26f, -5f),
                    Pin("3", "3", -26f, 5f),
                    Pin("4", "4", -26f, 15f)
                )
            ),
            ComponentDefinition(
                typeId = "USB_C",
                displayName = "Cổng USB Type-C (5V/USB 2.0)",
                category = ComponentCategory.CONNECTORS,
                icon = "🔌",
                defaultValue = "USB-C 5V",
                idPrefix = "J",
                presetValues = listOf("USB-C 5V", "USB-C PD 20V"),
                bodyWidth = 42f,
                bodyHeight = 52f,
                pins = listOf(
                    Pin("VBUS", "VBUS", 34f, -20f),
                    Pin("GND", "GND", 34f, -12f),
                    Pin("DP", "D+", 34f, -4f),
                    Pin("DN", "D-", 34f, 4f),
                    Pin("CC1", "CC1", 34f, 12f),
                    Pin("CC2", "CC2", 34f, 20f)
                )
            ),
            ComponentDefinition(
                typeId = "DC_BARREL_JACK",
                displayName = "Giắc Nguồn Tròn DC 5.5x2.1mm",
                category = ComponentCategory.CONNECTORS,
                icon = "🔌",
                defaultValue = "DC-005 12V",
                idPrefix = "J",
                presetValues = listOf("DC-005 12V", "DC-005 9V", "DC-005 24V"),
                bodyWidth = 34f,
                bodyHeight = 32f,
                pins = listOf(
                    Pin("1", "VIN+", 28f, -10f),
                    Pin("2", "GND-", 28f, 0f),
                    Pin("3", "SW", 28f, 10f)
                )
            ),
            ComponentDefinition(
                typeId = "TEST_POINT",
                displayName = "Điểm Đo Kiểm (Test Point)",
                category = ComponentCategory.CONNECTORS,
                icon = "🎯",
                defaultValue = "TP 1.5mm",
                idPrefix = "TP",
                presetValues = listOf("TP 1.5mm", "TP_VCC", "TP_GND"),
                bodyWidth = 18f,
                bodyHeight = 18f,
                pins = listOf(
                    Pin("1", "TP", -18f, 0f)
                )
            ),
            ComponentDefinition(
                typeId = "MOUNTING_HOLE_M3",
                displayName = "Lỗ Bắt Ốc Cơ Khí M3",
                category = ComponentCategory.CONNECTORS,
                icon = "⭕",
                defaultValue = "M3 3.2mm",
                idPrefix = "H",
                presetValues = listOf("M3 3.2mm", "M2.5 2.7mm"),
                bodyWidth = 22f,
                bodyHeight = 22f,
                pins = listOf(
                    Pin("1", "SHD", -20f, 0f)
                )
            )
        )
    )

    val catalog: Map<ComponentCategory, List<ComponentDefinition>> = ComponentCategory.entries.associateWith { cat ->
        baseCatalog[cat].orEmpty() + StandardComponentCatalogExtension.extraCatalog[cat].orEmpty()
    }

    val totalComponentCount: Int
        get() = catalog.values.sumOf { it.size }

    val customComponents = mutableStateListOf<ComponentDefinition>()

    fun registerCustomComponent(def: ComponentDefinition) {
        val idx = customComponents.indexOfFirst { it.typeId == def.typeId }
        if (idx >= 0) {
            customComponents[idx] = def
        } else {
            customComponents.add(def)
        }
    }

    fun getComponentsForCategory(category: ComponentCategory): List<ComponentDefinition> {
        val base = catalog[category].orEmpty()
        val extra = customComponents.filter { it.category == category }
        return base + extra
    }

    fun findDefinition(typeId: String): ComponentDefinition {
        customComponents.firstOrNull { it.typeId == typeId }?.let { return it }
        catalog.values.flatten().forEach { def ->
            if (def.typeId == typeId) return def
        }
        if (typeId == "CAP") {
            catalog.values.flatten().find { it.typeId == "CAP_POL" }?.let { return it }
        }
        return catalog[ComponentCategory.PASSIVE]!!.first()
    }

    val labTemplates: List<LabTemplate> = listOf(
        // === 1. NGUỒN & BIẾN ĐỔI (POWER) ===
        LabTemplate(
            id = "buck_12v",
            title = "Nguồn Xung Buck LM2596 15V -> 12VDC",
            subtitle = "LM2596-12V + L1 33µH + Tụ Hóa C1 470µF/25V + LED Báo Nguồn",
            category = "POWER",
            specs = listOf(
                "• Nguồn đầu vào: VCC1 (DC 15V/3A) cấp vào chân VIN của LM2596",
                "• Tầng hạ áp & lọc LC: LM2596.OUT -> L1 (33µH) -> tụ lọc C1 (470µF/25V)",
                "• Tải chỉ thị an toàn: R1 (470Ω) hạn dòng chuẩn cho LED1 (~21 mA)"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Mạch Buck ổn áp 12V có điện trở hạn dòng LED và tụ lọc đầu ra chịu áp 25V."
        ),
        LabTemplate(
            id = "rectifier_filter",
            title = "Nắn Cầu Diode & Ổn Áp LM7805 (220VAC -> 5VDC)",
            subtitle = "Biến Áp 220V/15V + Cầu Diode KBP307 + Tụ 2200µF + LM7805",
            category = "POWER",
            specs = listOf(
                "• Nguồn AC: AC1 220V 50Hz cấp vào biến áp hạ áp TR1 (220V/15V)",
                "• Tầng nắn & lọc: Cầu Diode KBP307 + tụ hóa C1 (2200µF) giảm gợn sóng",
                "• Ổn áp tuyến tính: LM7805 xuất 5VDC ổn định qua tụ C2 (100nF) và LED báo"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Bộ nguồn tuyến tính kinh điển đã qua kiểm định DRC và auto-route PCB 0 lỗi."
        ),
        LabTemplate(
            id = "vfd_inverter_3ph",
            title = "Biến Tần VFD 3 Pha 0-60Hz & Động Cơ 3 Pha",
            subtitle = "DC Bus 310V -> Module VFD 3 Pha -> Động Cơ KĐB 3 Pha U-V-W",
            category = "POWER",
            specs = listOf(
                "• Nguồn DC Bus: VCC_DC (310V) cấp vào DC+, DC- nối Mass chung",
                "• Nghịch lưu 3 pha: Xuất 3 pha U, V, W lệch pha 120° tần số 50Hz",
                "• Tải động lực: Động cơ 3 pha M3P nối đủ 3 dây pha U-V-W"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Mô hình biến tần 3 pha cân bằng lệch góc 120° kéo tải động cơ 3 pha."
        ),

        // === 2. ĐỘNG CƠ & ROBOTICS (MOTOR) ===
        LabTemplate(
            id = "stepper_a4988",
            title = "Driver Bước A4988 & ESP32 Điều Khiển NEMA17",
            subtitle = "Xung STEP 100Hz + ESP32 DIR -> A4988 (24V) -> NEMA17 4 Dây",
            category = "MOTOR",
            specs = listOf(
                "• Xung bước: Nguồn xung VP1 (5V 100Hz) kích chân STP, ESP32 cấp tín hiệu DIR",
                "• Driver công suất: A4988 nhận VMOT 24V và VDD 5V, xuất đủ 4 cực 1A/1B/2A/2B",
                "• Động cơ bước: NEMA17 2 pha lưỡng cực bước 1.8° chuẩn xác"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Đã nối đủ 2 cuộn pha A+/A- và B+/B- cùng nguồn logic VDD và VMOT."
        ),
        LabTemplate(
            id = "servo_sg90",
            title = "Điều Khiển Góc Quay Servo SG90 (PWM 50Hz)",
            subtitle = "Nguồn 5V + Xung PWM 50Hz -> Servo SG90 (0°-180°)",
            category = "MOTOR",
            specs = listOf(
                "• Tín hiệu PWM: Xung điều khiển 50Hz kích vào chân PWM của Servo",
                "• Nguồn cấp: VCC1 (DC 5V/2A) cấp chung cho Servo và ESP32",
                "• Nối đất: Mass chung G1/G2 đảm bảo tham chiếu logic ổn định"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Mạch kiểm thử góc quay Servo theo độ rộng xung điều khiển 50Hz."
        ),
        LabTemplate(
            id = "h_bridge",
            title = "Cầu H 4-MOSFET Đảo Chiều Động Cơ DC",
            subtitle = "2x PMOS IRF9540N + 2x NMOS IRFZ44N + Diode Flyback + Motor 12V",
            category = "MOTOR",
            specs = listOf(
                "• Cặp nhánh thuận: PMOS M1 (Gate=0V dẫn) + NMOS M4 (Gate=12V dẫn)",
                "• Chống trùng dẫn (Shoot-through): M3 (Gate=12V ngắt) + M2 (Gate=0V ngắt)",
                "• Bảo vệ cảm kháng: Diode D1 (1N4007) dập xung ngược bảo vệ MOSFET"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Phân cực đúng cực tính Gate cho PMOS/NMOS, loại bỏ hoàn toàn trùng dẫn nguồn."
        ),
        LabTemplate(
            id = "bjt_driver",
            title = "Mạch Điều Tốc BJT 2N3904 + Motor DC & Flyback",
            subtitle = "VCC 12V + Rbase 2.2kΩ + 2N3904 + Diode 1N4007 + LED + Motor",
            category = "MOTOR",
            specs = listOf(
                "• Hạn dòng cực nền: RB (2.2kΩ) cấp dòng Ib ≈ 5 mA đưa Q1 vào bão hòa",
                "• Tải động lực: Motor DC mắc từ VCC xuống cực C, có diode dập xung D1 song song",
                "• Chỉ thị trạng thái: Nhánh R1 (470Ω) + LED1 báo tải đang hoạt động"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Mạch đóng cắt tải cảm cực thu hở (low-side) đúng chuẩn bảo vệ transistor."
        ),

        // === 3. DAO ĐỘNG & TẠO XUNG (OSC) ===
        LabTemplate(
            id = "astable_multi",
            title = "Mạch Đa Hài Transistor BJT 2 Pha",
            subtitle = "2x 2N3904 + 2x LED Đỏ/Xanh + 2x C 10µF + 4x R (f ≈ 3.3 Hz)",
            category = "OSC",
            specs = listOf(
                "• Cặp khóa Transistor: Q1 & Q2 (2N3904 NPN) dẫn/ngắt chéo luân phiên",
                "• Bất đối xứng khởi kích: R2 = 22kΩ, R3 = 21.5kΩ (sai số 2%) giúp tự dao động ngay",
                "• Hạn dòng LED: R1 & R4 (470Ω) bảo vệ cặp LED Red & Green"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Mạch đa hài phi ổn kinh điển, tối ưu auto-route PCB 1 lớp 0 via."
        ),
        LabTemplate(
            id = "ne555_pwm",
            title = "Mạch Tạo Xung Vuông NE555 Astable ~1.4 kHz",
            subtitle = "IC NE555 + R1 1kΩ + R2 4.7kΩ + C1 100nF + LED Báo",
            category = "OSC",
            specs = listOf(
                "• Mạng định thời RC: R1=1kΩ, R2=4.7kΩ, C1=100nF -> f ≈ 1.38 kHz",
                "• Kết nối chuẩn: TRIG nối THRES tại C1, RST kéo lên VCC (+9V)",
                "• Ngõ ra: Chân OUT kéo nhánh R3 (470Ω) + LED1 hiển thị xung trực quan"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Tần số xung vuông ~1.38 kHz quan sát rõ chu kỳ trên Oscilloscope tích hợp."
        ),

        // === 4. KHUẾCH ĐẠI & ANALOG (ANALOG) ===
        LabTemplate(
            id = "opamp_amp",
            title = "Mạch Khuếch Đại Không Đảo Op-Amp LM358 (K=11)",
            subtitle = "LM358 Nguồn Đôi ±12V + AC 0.5V 100Hz + Rf 10kΩ / Rin 1kΩ",
            category = "ANALOG",
            specs = listOf(
                "• Nguồn đối xứng: V+ = +12V, V- = -12V cho phép khuếch đại sóng sin hai bán kỳ",
                "• Hồi tiếp âm: K = 1 + Rf/Rin = 1 + 10k/1k = 11 lần (0.5V -> 5.5V đỉnh)",
                "• Bộ giải MNA: Jacobian giải tích hội tụ chính xác tại mọi điểm làm việc tuyến tính"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Biên độ ngõ ra ±5.5V nằm hoàn toàn trong vùng tuyến tính, không méo bão hòa."
        ),

        // === 5. SỰ CỐ & KIỂM THỬ PCB ===
        LabTemplate(
            id = "overload_fault",
            title = "Thử Nghiệm Sự Cố: Nổ Tụ Hóa & Quá Tải Trở",
            subtitle = "VCC 24V -> Tụ Hóa C1 Ngược Cực (16V) + Điện Trở R1 (2Ω Quá Công Suất)",
            category = "POWER",
            specs = listOf(
                "• Tụ hóa C1 (1000µF/16V): Nối ngược cực (+ xuống GND, - lên +24V) -> trạng thái BLOWN",
                "• Điện trở R1 (2Ω): Công suất P = V²/R = 288W >> 0.5W -> trạng thái OVERHEAT",
                "• Bộ giải MNA C++17: Tự động phát hiện quá áp/ngược cực và cảnh báo trực quan trên sơ đồ"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Bài kiểm thử phát hiện lỗi cực tính tụ hóa và quá nhiệt điện trở."
        ),
        LabTemplate(
            id = "stm32_qfp_555",
            title = "STM32 QFP 4-Hàng & Xung Nhịp NE555",
            subtitle = "AMS1117-3.3 + NE555 Astable -> STM32F103 LQFP-16",
            category = "MCU",
            specs = listOf(
                "• Ổn áp 3.3V: AMS1117-3.3 hạ 9V xuống 3.3V cấp chung cho NE555 và STM32",
                "• Bộ dao động: NE555 tạo xung clock nối vào chân PA0 của STM32",
                "• Lưu ý MCU: Firmware .HEX chỉ hỗ trợ họ AVR (ATmega328P/2560); STM32 mô phỏng mức chân nguồn/tải"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Mẫu kiểm thử ký hiệu QFP 4 hàng chân và phân phối nguồn 3.3V."
        ),
        LabTemplate(
            id = "k33_nonplanar_1layer",
            title = "Mạch Giao Cắt Không Phẳng K3,3 (Jumper 0Ω)",
            subtitle = "STM32F103 + ATmega2560 -> Tự Chèn Cầu Nhảy 0Ω + Teardrop",
            category = "DIGITAL",
            specs = listOf(
                "• Topo không phẳng: 2 MCU QFP 4 hàng nối bus chéo bắt buộc phải dùng cầu nhảy khi đi 1 lớp",
                "• Bộ lập kế hoạch PCB: Tự động chèn điện trở Jumper 0Ω (RJ1..) và đồng bộ ngược về sơ đồ",
                "• Kiểm tra DRC: Đạt 0 lỗi DRC và 0 airwire sau khi auto-route 1 lớp"
            ),
            aiDiagnosis = "Ghi chú kỹ thuật: Chuẩn kiểm thử thuật toán đi mạch PCB 1 lớp với Jumper 0Ω và Teardrop."
        )
    )

    val projectList = mutableStateListOf(
        ProjectItem("proj_overload", "Sự Cố Quá Tải Cháy Nổ", "Tụ Ngược Cực + Trở Cháy Khói", 5, "Demo Lỗi", "💥", "overload_fault", "POWER"),
        ProjectItem("proj_1", "Điều Tốc BJT & Motor", "2N3904 + Rbase + Flyback + Motor", 9, "Chuẩn DRC", "⚙️", "bjt_driver", "MOTOR"),
        ProjectItem("proj_2", "Nguồn Buck 12V", "LM2596 15V->12V + Lọc LC + LED", 9, "Chuẩn DRC", "🔌", "buck_12v", "POWER"),
        ProjectItem("proj_3", "Động Cơ Bước NEMA17", "ESP32 + A4988 10-Chân + NEMA17", 8, "Chuẩn DRC", "🤖", "stepper_a4988", "MOTOR"),
        ProjectItem("proj_4", "Servo SG90 PWM", "PWM 50Hz + ESP32 + Servo SG90", 6, "Chuẩn DRC", "🦾", "servo_sg90", "MOTOR"),
        ProjectItem("proj_5", "Biến Tần 3 Pha VFD", "DC 310V -> VFD -> Động Cơ 3 Pha", 4, "Chuẩn DRC", "⚡", "vfd_inverter_3ph", "POWER"),
        ProjectItem("proj_6", "Mạch Đa Hài BJT", "2N3904 x2 + LED Kép Nhấp Nháy", 13, "Chuẩn DRC", "💡", "astable_multi", "OSC"),
        ProjectItem("proj_7", "Dao Động 555 PWM", "NE555 Astable ~1.4 kHz + LED", 9, "Chuẩn DRC", "📟", "ne555_pwm", "OSC"),
        ProjectItem("proj_8", "Cầu H MOSFET", "4-MOSFET + Flyback + Motor DC", 11, "Chuẩn DRC", "⚡", "h_bridge", "MOTOR"),
        ProjectItem("proj_9", "Khuếch Đại LM358", "Op-Amp Không Đảo ±12V (K=11)", 8, "Chuẩn DRC", "🎛️", "opamp_amp", "ANALOG"),
        ProjectItem("proj_10", "Nguồn Ổn Áp 7805 5V", "220VAC -> Cầu Diode -> LM7805", 14, "Chuẩn DRC", "🔋", "rectifier_filter", "POWER"),
        ProjectItem("proj_11", "STM32 QFP 4-Hàng & NE555", "AMS1117-3.3 + NE555 + LQFP-16", 13, "IC Chuẩn EDA", "🟦", "stm32_qfp_555", "MCU"),
        ProjectItem("proj_12", "Mạch Giao Cắt K3,3 (Jumper 0Ω)", "Đồ Thị Không Phẳng -> Cầu 0Ω + Teardrop", 7, "1-Layer PCB", "🌉", "k33_nonplanar_1layer", "DIGITAL")
    )

    private val savedCircuits = mutableStateMapOf<String, CircuitState>()

    fun buildBlankCircuit(projectName: String): CircuitState =
        CircuitState(projectName = projectName, components = emptyList(), wires = emptyList())

    fun buildTemplateCircuit(templateId: String, projectName: String): CircuitState {
        return when (templateId) {
            "blank" -> buildBlankCircuit(projectName)
            "buck_12v" -> {
                val vcc1 = ComponentInstance(
                    id = "VCC1",
                    def = findDefinition("VCC"),
                    x = 180f,
                    y = 320f,
                    value = "DC 15V/3A",
                    supplyMode = "DC",
                    voltageStr = "15V",
                    currentLimitStr = "3A",
                    frequencyStr = "50Hz"
                )
                val u1 = ComponentInstance("U1", findDefinition("BUCK_LM2596"), 520f, 320f, value = "LM2596-12V")
                val gnd1 = ComponentInstance("G1", findDefinition("GND"), 520f, 560f, value = "0V")
                val l1 = ComponentInstance("L1", findDefinition("IND"), 920f, 300f, value = "33µH")
                val c1 = ComponentInstance("C1", findDefinition("CAP_POL"), 1220f, 480f, rotation = 90, value = "470µF/25V")
                val gnd2 = ComponentInstance("G2", findDefinition("GND"), 1220f, 680f, value = "0V")
                val r1 = ComponentInstance("R1", findDefinition("RES"), 1500f, 300f, value = "470Ω")
                val led1 = ComponentInstance("LED1", findDefinition("LED"), 1800f, 300f, value = "Green")
                val gnd3 = ComponentInstance("G3", findDefinition("GND"), 1960f, 520f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vcc1, u1, gnd1, l1, c1, gnd2, r1, led1, gnd3),
                    wires = listOf(
                        WireConnection("W1", "VCC1", "U1", "VIN_15V", fromPinId = "1", toPinId = "VIN"),
                        WireConnection("W2", "U1", "G1", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W3", "U1", "G1", "GND", fromPinId = "ON", toPinId = "1"),
                        WireConnection("W4", "U1", "L1", "SW_OUT", fromPinId = "OUT", toPinId = "1"),
                        WireConnection("W5", "L1", "C1", "+12V_OUT", fromPinId = "2", toPinId = "1"),
                        WireConnection("W6", "L1", "U1", "+12V_OUT", fromPinId = "2", toPinId = "FB"),
                        WireConnection("W7", "L1", "R1", "+12V_OUT", fromPinId = "2", toPinId = "1"),
                        WireConnection("W8", "R1", "LED1", "LED_A", fromPinId = "2", toPinId = "A"),
                        WireConnection("W9", "C1", "G2", "GND", fromPinId = "2", toPinId = "1"),
                        WireConnection("W10", "LED1", "G3", "GND", fromPinId = "K", toPinId = "1")
                    )
                )
            }
            "ne555_pwm" -> {
                // Mạch Tạo Xung Vuông NE555 Astable ~1.38 kHz (R1=1k, R2=4.7k, C1=100nF)
                val vcc1 = ComponentInstance(
                    id = "VCC1",
                    def = findDefinition("VCC"),
                    x = 180f,
                    y = 200f,
                    value = "DC 9V/1A",
                    supplyMode = "DC",
                    voltageStr = "9V",
                    currentLimitStr = "1A"
                )
                val r1 = ComponentInstance("R1", findDefinition("RES"), 460f, 220f, rotation = 90, value = "1kΩ")
                val r2 = ComponentInstance("R2", findDefinition("RES"), 460f, 400f, rotation = 90, value = "4.7kΩ")
                val c1 = ComponentInstance("C1", findDefinition("CAP_CER"), 460f, 580f, rotation = 90, value = "100nF")
                val gnd1 = ComponentInstance("G1", findDefinition("GND"), 460f, 760f, value = "0V")
                val u1 = ComponentInstance("U1", findDefinition("NE555"), 920f, 400f, value = "NE555 1.4kHz")
                val r3 = ComponentInstance("R3", findDefinition("RES"), 1340f, 400f, value = "470Ω")
                val led1 = ComponentInstance("LED1", findDefinition("LED"), 1660f, 400f, value = "Red")
                val gnd2 = ComponentInstance("G2", findDefinition("GND"), 1840f, 580f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vcc1, r1, r2, c1, gnd1, u1, r3, led1, gnd2),
                    wires = listOf(
                        WireConnection("W1", "VCC1", "R1", "VCC", fromPinId = "1", toPinId = "1"),
                        WireConnection("W2", "VCC1", "U1", "VCC", fromPinId = "1", toPinId = "VCC"),
                        WireConnection("W3", "U1", "U1", "VCC", fromPinId = "VCC", toPinId = "RST"),
                        WireConnection("W4", "R1", "U1", "DISCH", fromPinId = "2", toPinId = "DIS"),
                        WireConnection("W5", "R1", "R2", "DISCH", fromPinId = "2", toPinId = "1"),
                        WireConnection("W6", "R2", "C1", "RC_TIMING", fromPinId = "2", toPinId = "1"),
                        WireConnection("W7", "C1", "U1", "RC_TIMING", fromPinId = "1", toPinId = "THRES"),
                        WireConnection("W8", "C1", "U1", "RC_TIMING", fromPinId = "1", toPinId = "TRIG"),
                        WireConnection("W9", "C1", "G1", "GND", fromPinId = "2", toPinId = "1"),
                        WireConnection("W10", "U1", "G1", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W11", "U1", "R3", "NE555_OUT", fromPinId = "OUT", toPinId = "1"),
                        WireConnection("W12", "R3", "LED1", "LED_A", fromPinId = "2", toPinId = "A"),
                        WireConnection("W13", "LED1", "G2", "GND", fromPinId = "K", toPinId = "1")
                    )
                )
            }
            "astable_multi" -> {
                // Mạch Dao Động Đa Hài BJT 2 Pha Tự Kích (R2=22k vs R3=21.5k breaks symmetric DC equilibrium)
                val vcc1 = ComponentInstance("VCC1", findDefinition("VCC"), 200f, 188f, value = "DC 9V", voltageStr = "9V", currentLimitStr = "1A")
                val r2 = ComponentInstance("R2", findDefinition("RES"), 380f, 270f, value = "22kΩ", rotation = 90)
                val r1 = ComponentInstance("R1", findDefinition("RES"), 512f, 270f, value = "470Ω", rotation = 90)
                val led1 = ComponentInstance("LED1", findDefinition("LED"), 512f, 370f, value = "Red", rotation = 90)
                val q1 = ComponentInstance("Q1", findDefinition("BJT_NPN"), 489f, 580f, value = "2N3904", rotation = 0)
                val g1 = ComponentInstance("G1", findDefinition("GND"), 512f, 700f, value = "0V")

                val c1 = ComponentInstance("C1", findDefinition("CAP_POL"), 730f, 440f, value = "10µF/25V", rotation = 0)
                val c2 = ComponentInstance("C2", findDefinition("CAP_POL"), 870f, 510f, value = "10µF/25V", rotation = 180)

                val r4 = ComponentInstance("R4", findDefinition("RES"), 1088f, 270f, value = "470Ω", rotation = 90)
                val led2 = ComponentInstance("LED2", findDefinition("LED"), 1088f, 370f, value = "Green", rotation = 90)
                val q2 = ComponentInstance("Q2", findDefinition("BJT_NPN"), 1111f, 580f, value = "2N3904", rotation = 0, isFlipped = true)
                val g2 = ComponentInstance("G2", findDefinition("GND"), 1088f, 700f, value = "0V")
                val r3 = ComponentInstance("R3", findDefinition("RES"), 1220f, 270f, value = "21.5kΩ", rotation = 90)

                CircuitState(
                    projectName = projectName,
                    components = listOf(vcc1, r2, r1, led1, q1, g1, c1, c2, r4, led2, q2, g2, r3),
                    wires = listOf(
                        WireConnection("W1", "VCC1", "R2", "NET_VCC", fromPinId = "1", toPinId = "1"),
                        WireConnection("W2", "R2", "R1", "NET_VCC", fromPinId = "1", toPinId = "1"),
                        WireConnection("W3", "R1", "R4", "NET_VCC", fromPinId = "1", toPinId = "1"),
                        WireConnection("W4", "R4", "R3", "NET_VCC", fromPinId = "1", toPinId = "1"),
                        WireConnection("W5", "R1", "LED1", "NET_LED1", fromPinId = "2", toPinId = "A"),
                        WireConnection("W6", "LED1", "Q1", "NET_Q1C", fromPinId = "K", toPinId = "C"),
                        WireConnection("W7", "R4", "LED2", "NET_LED2", fromPinId = "2", toPinId = "A"),
                        WireConnection("W8", "LED2", "Q2", "NET_Q2C", fromPinId = "K", toPinId = "C"),
                        WireConnection("W9", "R2", "Q1", "NET_Q1B", fromPinId = "2", toPinId = "B"),
                        WireConnection("W10", "R3", "Q2", "NET_Q2B", fromPinId = "2", toPinId = "B"),
                        WireConnection("W11", "Q1", "C1", "NET_Q1C", fromPinId = "C", toPinId = "1"),
                        WireConnection("W12", "C1", "R3", "NET_Q2B", fromPinId = "2", toPinId = "2"),
                        WireConnection("W13", "Q2", "C2", "NET_Q2C", fromPinId = "C", toPinId = "1"),
                        WireConnection("W14", "C2", "R2", "NET_Q1B", fromPinId = "2", toPinId = "2"),
                        WireConnection("W15", "Q1", "G1", "GND", fromPinId = "E", toPinId = "1"),
                        WireConnection("W16", "Q2", "G2", "GND", fromPinId = "E", toPinId = "1")
                    )
                )
            }
            "stepper_a4988" -> {
                // Điều Khiển Động Cơ Bước với Driver A4988 10-Chân & Xung STEP 100Hz + ESP32
                val esp = ComponentInstance("ESP1", findDefinition("ESP32"), 340f, 420f, value = "240MHz")
                val vp = ComponentInstance("VP1", findDefinition("VPULSE"), 640f, 220f, value = "5V 100Hz 50%")
                val vcc5 = ComponentInstance("VCC5", findDefinition("VCC"), 340f, 180f, value = "DC 5V/1A", voltageStr = "5V", currentLimitStr = "1A")
                val vmot = ComponentInstance("VCC_M", findDefinition("VCC"), 1180f, 180f, value = "DC 24V/3A", voltageStr = "24V", currentLimitStr = "3A")
                val drv = ComponentInstance("DRV1", findDefinition("STEP_DRIVER"), 960f, 440f, value = "A4988 1/16")
                val stp = ComponentInstance("STP1", findDefinition("STEPPER_MOTOR"), 1540f, 440f, value = "NEMA17 1.8°")
                val gnd1 = ComponentInstance("G1", findDefinition("GND"), 340f, 700f, value = "0V")
                val gnd2 = ComponentInstance("G2", findDefinition("GND"), 960f, 720f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(esp, vp, vcc5, vmot, drv, stp, gnd1, gnd2),
                    wires = listOf(
                        WireConnection("W1", "VCC5", "ESP1", "+5V_LOGIC", fromPinId = "1", toPinId = "VIN"),
                        WireConnection("W2", "VCC5", "DRV1", "+5V_LOGIC", fromPinId = "1", toPinId = "VDD"),
                        WireConnection("W3", "VP1", "DRV1", "STEP_PULSE", fromPinId = "2", toPinId = "STP"),
                        WireConnection("W4", "VP1", "G1", "GND", fromPinId = "1", toPinId = "1"),
                        WireConnection("W5", "ESP1", "DRV1", "DIR_LEVEL", fromPinId = "D19", toPinId = "DIR"),
                        WireConnection("W6", "VCC_M", "DRV1", "POWER_VMOT", fromPinId = "1", toPinId = "VM"),
                        WireConnection("W7", "DRV1", "STP1", "COIL_1A", fromPinId = "1A", toPinId = "A+"),
                        WireConnection("W8", "DRV1", "STP1", "COIL_1B", fromPinId = "1B", toPinId = "A-"),
                        WireConnection("W9", "DRV1", "STP1", "COIL_2A", fromPinId = "2A", toPinId = "B+"),
                        WireConnection("W10", "DRV1", "STP1", "COIL_2B", fromPinId = "2B", toPinId = "B-"),
                        WireConnection("W11", "ESP1", "G1", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W12", "DRV1", "G2", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W13", "DRV1", "G2", "GND", fromPinId = "EN", toPinId = "1")
                    )
                )
            }
            "servo_sg90" -> {
                val esp = ComponentInstance("ESP1", findDefinition("ESP32"), 340f, 420f, value = "240MHz")
                val vcc5v = ComponentInstance("VCC1", findDefinition("VCC"), 760f, 180f, value = "DC 5V/2A", voltageStr = "5V", currentLimitStr = "2A")
                val vp = ComponentInstance("VP1", findDefinition("VPULSE"), 760f, 420f, value = "5V 50Hz 10%")
                val srv = ComponentInstance("SRV1", findDefinition("SERVO_MOTOR"), 1200f, 420f, value = "SG90 0°-180°")
                val gnd1 = ComponentInstance("G1", findDefinition("GND"), 340f, 680f, value = "0V")
                val gnd2 = ComponentInstance("G2", findDefinition("GND"), 1200f, 680f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(esp, vcc5v, vp, srv, gnd1, gnd2),
                    wires = listOf(
                        WireConnection("W1", "VCC1", "ESP1", "+5V_SYS", fromPinId = "1", toPinId = "VIN"),
                        WireConnection("W2", "VCC1", "SRV1", "+5V_SYS", fromPinId = "1", toPinId = "VCC"),
                        WireConnection("W3", "VP1", "SRV1", "PWM_50HZ", fromPinId = "2", toPinId = "PWM"),
                        WireConnection("W4", "VP1", "G1", "GND", fromPinId = "1", toPinId = "1"),
                        WireConnection("W5", "ESP1", "G1", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W6", "SRV1", "G2", "GND", fromPinId = "GND", toPinId = "1")
                    )
                )
            }
            "vfd_inverter_3ph" -> {
                val vccDc = ComponentInstance("VCC_DC", findDefinition("VCC"), 260f, 340f, value = "DC 310V/10A", voltageStr = "310V", currentLimitStr = "10A")
                val vfd = ComponentInstance("VFD1", findDefinition("VFD_INVERTER"), 820f, 380f, value = "3-Phase 50Hz")
                val m3p = ComponentInstance("M3P", findDefinition("MOTOR_3PH"), 1420f, 380f, value = "1500 RPM 3PH")
                val gnd1 = ComponentInstance("G1", findDefinition("GND"), 820f, 680f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vccDc, vfd, m3p, gnd1),
                    wires = listOf(
                        WireConnection("W1", "VCC_DC", "VFD1", "DC_BUS+", fromPinId = "1", toPinId = "DC+"),
                        WireConnection("W2", "VCC_DC", "VFD1", "DC_BUS+", fromPinId = "1", toPinId = "FWD"),
                        WireConnection("W3", "VFD1", "G1", "GND", fromPinId = "DC-", toPinId = "1"),
                        WireConnection("W4", "VFD1", "G1", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W5", "VFD1", "M3P", "PHASE_U", fromPinId = "U", toPinId = "U"),
                        WireConnection("W6", "VFD1", "M3P", "PHASE_V", fromPinId = "V", toPinId = "V"),
                        WireConnection("W7", "VFD1", "M3P", "PHASE_W", fromPinId = "W", toPinId = "W")
                    )
                )
            }
            "opamp_amp" -> {
                // Mạch Khuếch Đại Không Đảo Op-Amp LM358 Nguồn Đôi ±12V (K = 1 + 10k/1k = 11)
                val vcc1 = ComponentInstance("VCC1", findDefinition("VCC"), 240f, 220f, value = "DC +12V/1A", voltageStr = "12V", currentLimitStr = "1A")
                val vee1 = ComponentInstance("VEE1", findDefinition("VCC"), 1020f, 640f, value = "DC -12V/1A", voltageStr = "-12V", currentLimitStr = "1A")
                val vac1 = ComponentInstance(
                    id = "VAC1",
                    def = findDefinition("VAC"),
                    x = 240f,
                    y = 440f,
                    value = "0.5V 100Hz",
                    supplyMode = "AC",
                    voltageStr = "0.5V",
                    currentLimitStr = "1A",
                    frequencyStr = "100Hz"
                )
                val u1 = ComponentInstance("U1", findDefinition("OPAMP"), 760f, 440f, value = "LM358 Non-Inv")
                val rf = ComponentInstance("RF", findDefinition("RES"), 760f, 220f, value = "10kΩ")
                val rin = ComponentInstance("RIN", findDefinition("RES"), 760f, 640f, rotation = 90, value = "1kΩ")
                val gnd1 = ComponentInstance("G1", findDefinition("GND"), 240f, 680f, value = "0V")
                val gnd2 = ComponentInstance("G2", findDefinition("GND"), 760f, 820f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vcc1, vee1, vac1, u1, rf, rin, gnd1, gnd2),
                    wires = listOf(
                        WireConnection("W1", "VAC1", "U1", "SIG_IN", fromPinId = "2", toPinId = "IN+"),
                        WireConnection("W2", "VCC1", "U1", "VCC+", fromPinId = "1", toPinId = "V+"),
                        WireConnection("W3", "VEE1", "U1", "VEE-", fromPinId = "1", toPinId = "V-"),
                        WireConnection("W4", "U1", "RF", "FB_OUT", fromPinId = "OUT", toPinId = "2"),
                        WireConnection("W5", "RF", "U1", "FB_IN", fromPinId = "1", toPinId = "IN-"),
                        WireConnection("W6", "U1", "RIN", "FB_IN", fromPinId = "IN-", toPinId = "1"),
                        WireConnection("W7", "RIN", "G2", "GND", fromPinId = "2", toPinId = "1"),
                        WireConnection("W8", "VAC1", "G1", "GND", fromPinId = "1", toPinId = "1")
                    )
                )
            }
            "rectifier_filter" -> {
                val vac = ComponentInstance(
                    id = "AC1",
                    def = findDefinition("VAC"),
                    x = 200f,
                    y = 381f,
                    rotation = 0,
                    value = "220V 50Hz",
                    supplyMode = "AC",
                    voltageStr = "220V",
                    currentLimitStr = "2A",
                    frequencyStr = "50Hz"
                )
                val gndPri = ComponentInstance("GP1", findDefinition("GND"), 120f, 680f, value = "0V")
                val tr = ComponentInstance("TR1", findDefinition("TRANSFORMER"), 470f, 400f, value = "220V/15V")
                val br = ComponentInstance("BR1", findDefinition("BRIDGE_RECT"), 780f, 400f, value = "KBP307 3A")
                val gndBr = ComponentInstance("G1", findDefinition("GND"), 880f, 680f, value = "0V")
                val c1 = ComponentInstance("C1", findDefinition("CAP_POL"), 1040f, 520f, rotation = 90, value = "2200µF/35V")
                val gndC1 = ComponentInstance("G2", findDefinition("GND"), 1040f, 680f, value = "0V")
                val reg = ComponentInstance("REG1", findDefinition("REG_7805"), 1300f, 381f, value = "LM7805 (5V)")
                val gndReg = ComponentInstance("G3", findDefinition("GND"), 1300f, 680f, value = "0V")
                val c2 = ComponentInstance("C2", findDefinition("CAP_CER"), 1540f, 520f, rotation = 90, value = "100nF")
                val gndC2 = ComponentInstance("G4", findDefinition("GND"), 1540f, 680f, value = "0V")
                val r1 = ComponentInstance("R1", findDefinition("RES"), 1780f, 480f, rotation = 90, value = "330Ω")
                val led1 = ComponentInstance("LED1", findDefinition("LED"), 1780f, 620f, rotation = 90, value = "Green 5V")
                val gndLed = ComponentInstance("G5", findDefinition("GND"), 1780f, 750f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vac, gndPri, tr, br, gndBr, c1, gndC1, reg, gndReg, c2, gndC2, r1, led1, gndLed),
                    wires = listOf(
                        WireConnection("W1", "AC1", "TR1", "AC_L", fromPinId = "2", toPinId = "1"),
                        WireConnection("W2", "AC1", "TR1", "AC_N", fromPinId = "1", toPinId = "3"),
                        WireConnection("W3", "AC1", "GP1", "AC_N", fromPinId = "1", toPinId = "1"),
                        WireConnection("W4", "TR1", "BR1", "SEC_AC1", fromPinId = "2", toPinId = "AC1"),
                        WireConnection("W5", "TR1", "BR1", "SEC_AC2", fromPinId = "4", toPinId = "AC2"),
                        WireConnection("W6", "BR1", "C1", "+15V_RAW", fromPinId = "+", toPinId = "1"),
                        WireConnection("W7", "C1", "REG1", "+15V_RAW", fromPinId = "1", toPinId = "IN"),
                        WireConnection("W8", "REG1", "C2", "+5V_REG", fromPinId = "OUT", toPinId = "1"),
                        WireConnection("W9", "C2", "R1", "+5V_REG", fromPinId = "1", toPinId = "1"),
                        WireConnection("W10", "R1", "LED1", "LED_ANODE", fromPinId = "2", toPinId = "A"),
                        WireConnection("W11", "BR1", "G1", "GND", fromPinId = "-", toPinId = "1"),
                        WireConnection("W12", "C1", "G2", "GND", fromPinId = "2", toPinId = "1"),
                        WireConnection("W13", "REG1", "G3", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W14", "C2", "G4", "GND", fromPinId = "2", toPinId = "1"),
                        WireConnection("W15", "LED1", "G5", "GND", fromPinId = "K", toPinId = "1")
                    )
                )
            }
            "h_bridge" -> {
                // Mạch Cầu H 4-MOSFET Chuẩn Cực Tính (Không Trùng Dẫn) + Diode Dập Xung
                val vcc1 = ComponentInstance(
                    id = "VCC1",
                    def = findDefinition("VCC"),
                    x = 200f,
                    y = 180f,
                    value = "DC 12V/5A",
                    supplyMode = "DC",
                    voltageStr = "12V",
                    currentLimitStr = "5A"
                )
                val sw1 = ComponentInstance("SW1", findDefinition("SWITCH_SPST"), 360f, 320f, value = "CLOSED")
                val sw2 = ComponentInstance("SW2", findDefinition("SWITCH_SPST"), 360f, 620f, value = "CLOSED")

                val m1 = ComponentInstance("M1", findDefinition("MOSFET_P"), 660f, 320f, value = "IRF9540N")
                val m2 = ComponentInstance("M2", findDefinition("MOSFET_N"), 660f, 620f, value = "IRFZ44N")
                val g1 = ComponentInstance("G1", findDefinition("GND"), 683f, 780f, value = "0V")

                val mtr = ComponentInstance("MTR1", findDefinition("MOTOR_DC"), 1020f, 470f, value = "2450 RPM")
                val d1 = ComponentInstance("D1", findDefinition("DIODE"), 1020f, 340f, rotation = 180, value = "1N4007")

                val m3 = ComponentInstance("M3", findDefinition("MOSFET_P"), 1380f, 320f, isFlipped = true, value = "IRF9540N")
                val m4 = ComponentInstance("M4", findDefinition("MOSFET_N"), 1380f, 620f, isFlipped = true, value = "IRFZ44N")
                val g2 = ComponentInstance("G2", findDefinition("GND"), 1357f, 780f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vcc1, sw1, sw2, m1, m2, g1, mtr, d1, m3, m4, g2),
                    wires = listOf(
                        WireConnection("W1", "VCC1", "M1", "VCC_12V", fromPinId = "1", toPinId = "S"),
                        WireConnection("W2", "VCC1", "M3", "VCC_12V", fromPinId = "1", toPinId = "S"),
                        WireConnection("W3", "VCC1", "SW1", "VCC_12V", fromPinId = "1", toPinId = "1"),
                        // Leg Left Gate = LOW (SW2->GND): M1(PMOS) ON, M2(NMOS) OFF -> OUT_A = +12V
                        WireConnection("W4", "SW2", "M1", "GATE_LEFT", fromPinId = "2", toPinId = "G"),
                        WireConnection("W5", "SW2", "M2", "GATE_LEFT", fromPinId = "2", toPinId = "G"),
                        // Leg Right Gate = HIGH (SW1->+12V): M3(PMOS) OFF, M4(NMOS) ON -> OUT_B = 0V
                        WireConnection("W6", "SW1", "M3", "GATE_RIGHT", fromPinId = "2", toPinId = "G"),
                        WireConnection("W7", "SW1", "M4", "GATE_RIGHT", fromPinId = "2", toPinId = "G"),
                        WireConnection("W8", "M1", "M2", "OUT_A", fromPinId = "D", toPinId = "D"),
                        WireConnection("W9", "M1", "MTR1", "OUT_A", fromPinId = "D", toPinId = "1"),
                        WireConnection("W10", "M3", "M4", "OUT_B", fromPinId = "D", toPinId = "D"),
                        WireConnection("W11", "M3", "MTR1", "OUT_B", fromPinId = "D", toPinId = "2"),
                        WireConnection("W12", "D1", "MTR1", "OUT_B", fromPinId = "A", toPinId = "2"),
                        WireConnection("W13", "D1", "MTR1", "OUT_A", fromPinId = "K", toPinId = "1"),
                        WireConnection("W14", "M2", "G1", "GND", fromPinId = "S", toPinId = "1"),
                        WireConnection("W15", "M4", "G2", "GND", fromPinId = "S", toPinId = "1"),
                        WireConnection("W16", "SW2", "G1", "GND", fromPinId = "1", toPinId = "1")
                    )
                )
            }
            "overload_fault" -> {
                val vcc1 = ComponentInstance("VCC1", findDefinition("VCC"), 240f, 320f, value = "DC 24V", supplyMode = "DC", voltageStr = "24V", currentLimitStr = "10A")
                val c1 = ComponentInstance("C1", findDefinition("CAP_POL"), 600f, 440f, value = "1000µF/16V", rotation = 270)
                val r1 = ComponentInstance("R1", findDefinition("RES"), 960f, 440f, value = "2Ω", rotation = 90)
                val gnd1 = ComponentInstance("G1", findDefinition("GND"), 600f, 580f, value = "0V")
                val gnd2 = ComponentInstance("G2", findDefinition("GND"), 960f, 580f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vcc1, c1, r1, gnd1, gnd2),
                    wires = listOf(
                        WireConnection("W0", "VCC1", "C1", "NET_VCC", fromPinId = "1", toPinId = "2"),
                        WireConnection("W1", "C1", "R1", "NET_VCC", fromPinId = "2", toPinId = "1"),
                        WireConnection("W2", "C1", "G1", "GND", fromPinId = "1", toPinId = "1"),
                        WireConnection("W3", "R1", "G2", "GND", fromPinId = "2", toPinId = "1")
                    )
                )
            }
            "stm32_qfp_555" -> {
                val vcc9 = ComponentInstance("VCC1", findDefinition("VCC"), 160f, 240f, value = "DC 9V/1A", voltageStr = "9V", currentLimitStr = "1A")
                val reg1 = ComponentInstance("REG1", findDefinition("REG_AMS1117_3V3"), 400f, 240f, value = "3.3V 800mA")
                val gReg = ComponentInstance("G1", findDefinition("GND"), 400f, 430f, value = "0V")

                val r1 = ComponentInstance("R1", findDefinition("RES"), 610f, 160f, rotation = 90, value = "10kΩ")
                val r1b = ComponentInstance("R1B", findDefinition("RES"), 610f, 320f, rotation = 90, value = "47kΩ")
                val c1 = ComponentInstance("C1", findDefinition("CAP_CER"), 610f, 480f, rotation = 90, value = "100nF")
                val g555 = ComponentInstance("G2", findDefinition("GND"), 610f, 640f, value = "0V")
                val u1 = ComponentInstance("U1", findDefinition("NE555"), 880f, 340f, value = "NE555 2-Row")

                val stm = ComponentInstance("STM1", findDefinition("STM32F103"), 1300f, 340f, value = "STM32 LQFP-16")
                val gStm = ComponentInstance("G3", findDefinition("GND"), 1309f, 580f, value = "0V")
                val rLed = ComponentInstance("R2", findDefinition("RES"), 1600f, 300f, value = "330Ω")
                val led1 = ComponentInstance("LED1", findDefinition("LED"), 1820f, 300f, value = "Green")
                val gLed = ComponentInstance("G4", findDefinition("GND"), 1960f, 460f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vcc9, reg1, gReg, r1, r1b, c1, g555, u1, stm, gStm, rLed, led1, gLed),
                    wires = listOf(
                        WireConnection("W1", "VCC1", "REG1", "VIN_9V", fromPinId = "1", toPinId = "IN"),
                        WireConnection("W2", "REG1", "G1", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W3", "REG1", "R1", "+3V3", fromPinId = "OUT", toPinId = "1"),
                        WireConnection("W4", "REG1", "U1", "+3V3", fromPinId = "OUT", toPinId = "VCC"),
                        WireConnection("W5", "U1", "U1", "+3V3", fromPinId = "VCC", toPinId = "RST"),
                        WireConnection("W6", "REG1", "STM1", "+3V3", fromPinId = "OUT", toPinId = "3V3"),
                        WireConnection("W7", "R1", "U1", "N_DIS", fromPinId = "2", toPinId = "DIS"),
                        WireConnection("W8", "R1", "R1B", "N_DIS", fromPinId = "2", toPinId = "1"),
                        WireConnection("W9", "R1B", "C1", "N_TRIG", fromPinId = "2", toPinId = "1"),
                        WireConnection("W10", "C1", "U1", "N_TRIG", fromPinId = "1", toPinId = "TRIG"),
                        WireConnection("W11", "C1", "U1", "N_TRIG", fromPinId = "1", toPinId = "THRES"),
                        WireConnection("W12", "C1", "G2", "GND", fromPinId = "2", toPinId = "1"),
                        WireConnection("W13", "U1", "G2", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W14", "U1", "STM1", "CLK_555", fromPinId = "OUT", toPinId = "PA0"),
                        WireConnection("W15", "STM1", "G3", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("W16", "STM1", "R2", "UART_TX", fromPinId = "PA9", toPinId = "1"),
                        WireConnection("W17", "R2", "LED1", "LED_DRV", fromPinId = "2", toPinId = "A"),
                        WireConnection("W18", "LED1", "G4", "GND", fromPinId = "K", toPinId = "1")
                    )
                )
            }
            "k33_nonplanar_1layer" -> {
                val vcc1 = ComponentInstance("VCC1", findDefinition("VCC"), 220f, 160f, value = "DC 3.3V", supplyMode = "DC", voltageStr = "3.3V", currentLimitStr = "1A")
                val stm1 = ComponentInstance("STM1", findDefinition("STM32F103"), 480f, 400f, value = "STM32F103C8")
                val mega1 = ComponentInstance("MEGA1", findDefinition("ATMEGA2560"), 980f, 400f, value = "ATmega2560")
                val r1 = ComponentInstance("R1", findDefinition("RES"), 1340f, 340f, value = "330Ω")
                val led1 = ComponentInstance("LED1", findDefinition("LED"), 1340f, 520f, rotation = 90, value = "Green")
                val g1 = ComponentInstance("G1", findDefinition("GND"), 480f, 680f, value = "0V")
                val g2 = ComponentInstance("G2", findDefinition("GND"), 1340f, 680f, value = "0V")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vcc1, stm1, mega1, r1, led1, g1, g2),
                    wires = listOf(
                        WireConnection("NP1", "VCC1", "STM1", "+3V3", fromPinId = "1", toPinId = "3V3"),
                        WireConnection("NP2", "STM1", "MEGA1", "+3V3", fromPinId = "3V3", toPinId = "VCC"),
                        WireConnection("NP3", "STM1", "MEGA1", "GND", fromPinId = "GND", toPinId = "GND"),
                        WireConnection("NP4", "STM1", "G1", "GND", fromPinId = "GND", toPinId = "1"),
                        WireConnection("NP5", "STM1", "MEGA1", "OUTER_SYNC", fromPinId = "PA0", toPinId = "D12"),
                        WireConnection("NP6", "STM1", "MEGA1", "OUTER_CLK", fromPinId = "VBAT", toPinId = "D20"),
                        WireConnection("NP7", "STM1", "MEGA1", "CROSS_A", fromPinId = "PA9", toPinId = "D2"),
                        WireConnection("NP8", "STM1", "MEGA1", "CROSS_B", fromPinId = "PB7", toPinId = "A0"),
                        WireConnection("NP9", "STM1", "MEGA1", "CROSS_C", fromPinId = "BOOT0", toPinId = "TX0"),
                        WireConnection("NP10", "MEGA1", "R1", "STATUS_IO", fromPinId = "D13", toPinId = "1"),
                        WireConnection("NP11", "R1", "LED1", "LED_AN", fromPinId = "2", toPinId = "A"),
                        WireConnection("NP12", "LED1", "G2", "GND", fromPinId = "K", toPinId = "1")
                    )
                )
            }
            else -> {
                // Fixed textbook low-side NPN Motor + LED Driver with Rbase (2.2kΩ) & Flyback Diode (1N4007)
                val vcc1 = ComponentInstance(
                    id = "VCC1",
                    def = findDefinition("VCC"),
                    x = 200f,
                    y = 240f,
                    value = "DC 12V/2A",
                    supplyMode = "DC",
                    voltageStr = "12V",
                    currentLimitStr = "2A"
                )
                val rb = ComponentInstance("RB", findDefinition("RES"), 460f, 520f, value = "2.2kΩ")
                val q1 = ComponentInstance("Q1", findDefinition("BJT_NPN"), 760f, 520f, value = "2N3904")
                val m1 = ComponentInstance("M1", findDefinition("MOTOR_DC"), 783f, 240f, rotation = 90, value = "2450 RPM")
                val d1 = ComponentInstance("D1", findDefinition("DIODE"), 1020f, 240f, rotation = 270, value = "1N4007")
                val r1 = ComponentInstance("R1", findDefinition("RES"), 1260f, 240f, rotation = 90, value = "470Ω")
                val led1 = ComponentInstance("LED1", findDefinition("LED"), 1260f, 400f, rotation = 90, value = "Green")
                val gnd1 = ComponentInstance("G1", findDefinition("GND"), 783f, 740f, value = "0V")
                val j1 = ComponentInstance("J1", findDefinition("TEST_POINT"), 1440f, 520f, value = "TP_COLL")

                CircuitState(
                    projectName = projectName,
                    components = listOf(vcc1, rb, q1, m1, d1, r1, led1, gnd1, j1),
                    wires = listOf(
                        WireConnection("W0", "VCC1", "RB", "VCC_12V", fromPinId = "1", toPinId = "1"),
                        WireConnection("W1", "RB", "Q1", "N_BASE", fromPinId = "2", toPinId = "B"),
                        WireConnection("W2", "VCC1", "M1", "VCC_12V", fromPinId = "1", toPinId = "1"),
                        WireConnection("W3", "M1", "Q1", "N_COLL", fromPinId = "2", toPinId = "C"),
                        WireConnection("W4", "D1", "Q1", "N_COLL", fromPinId = "A", toPinId = "C"),
                        WireConnection("W5", "D1", "VCC1", "VCC_12V", fromPinId = "K", toPinId = "1"),
                        WireConnection("W6", "VCC1", "R1", "VCC_12V", fromPinId = "1", toPinId = "1"),
                        WireConnection("W7", "R1", "LED1", "N_LED", fromPinId = "2", toPinId = "A"),
                        WireConnection("W8", "LED1", "Q1", "N_COLL", fromPinId = "K", toPinId = "C"),
                        WireConnection("W9", "Q1", "G1", "GND", fromPinId = "E", toPinId = "1"),
                        WireConnection("W10", "Q1", "J1", "N_COLL", fromPinId = "C", toPinId = "1")
                    )
                )
            }
        }
    }

    fun getOrCreateCircuit(projectName: String): CircuitState {
        savedCircuits[projectName]?.let { return it }
        val matchedProj = projectList.find { it.name == projectName }
        val initial = if (matchedProj != null) {
            buildTemplateCircuit(matchedProj.templateId, projectName)
        } else {
            // New user projects MUST start with a clean empty canvas (Audit P0-1)
            buildBlankCircuit(projectName)
        }
        savedCircuits[projectName] = initial
        return initial
    }

    fun saveCircuit(
        projectName: String,
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ) {
        val state = CircuitState(projectName, components.toList(), wires.toList())
        savedCircuits[projectName] = state

        val existingIdx = projectList.indexOfFirst { it.name == projectName }
        val summary = components.take(3).joinToString(" + ") { "${it.id}(${it.formattedLabel})" }
        if (existingIdx >= 0) {
            val old = projectList[existingIdx]
            projectList[existingIdx] = old.copy(
                subtitle = if (summary.isNotEmpty()) summary else old.subtitle,
                componentCount = components.size,
                lastModified = "Vừa lưu"
            )
        } else if (projectList.size < 19) {
            projectList.add(
                0,
                ProjectItem(
                    id = "proj_${projectList.size + 1}",
                    name = projectName,
                    subtitle = if (summary.isNotEmpty()) summary else "Mạch Tùy Chỉnh",
                    componentCount = components.size,
                    lastModified = "Vừa lưu",
                    icon = "⚡"
                )
            )
        }
    }
}