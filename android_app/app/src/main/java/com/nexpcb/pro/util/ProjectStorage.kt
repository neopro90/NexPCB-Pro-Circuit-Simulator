package com.nexpcb.pro.util

import android.content.Context
import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.model.CircuitState
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.WireConnection
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class SpiceExportValidation(
    val isValid: Boolean,
    val nativeElementCount: Int,
    val behavioralNoteCount: Int,
    val syntaxErrors: List<String>
)

object ProjectStorage {

    private fun projectsDir(context: Context): File {
        val dir = File(context.filesDir, "ped_projects")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun safeFileName(projectName: String): String {
        val md = MessageDigest.getInstance("SHA-256")
            .digest(projectName.toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it) }
        val ascii = projectName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24)
        return "${ascii}_$md.json"
    }

    fun saveProjectToDisk(context: Context, state: CircuitState): Boolean {
        return try {
            val root = JSONObject()
            root.put("version", 2)
            root.put("projectName", state.projectName)
            root.put("updatedAtEpochMs", System.currentTimeMillis())

            val compsArr = JSONArray()
            state.components.forEach { c ->
                val obj = JSONObject()
                obj.put("id", c.id)
                obj.put("typeId", c.def.typeId)
                obj.put("x", c.x.toDouble())
                obj.put("y", c.y.toDouble())
                obj.put("rotation", c.rotation)
                obj.put("isFlipped", c.isFlipped)
                obj.put("value", c.value)
                obj.put("supplyMode", c.supplyMode)
                obj.put("voltageStr", c.voltageStr)
                obj.put("currentLimitStr", c.currentLimitStr)
                obj.put("frequencyStr", c.frequencyStr)
                obj.put("gndNet", c.gndNet)
                if (!c.footprintId.isNullOrBlank()) obj.put("footprintId", c.footprintId)
                if (!c.productionPartId.isNullOrBlank()) obj.put("productionPartId", c.productionPartId)
                compsArr.put(obj)
            }
            root.put("components", compsArr)

            val wiresArr = JSONArray()
            state.wires.forEach { w ->
                val obj = JSONObject()
                obj.put("id", w.id)
                obj.put("fromCompId", w.fromCompId)
                obj.put("toCompId", w.toCompId)
                obj.put("netName", w.netName)
                obj.put("fromPinId", w.fromPinId)
                obj.put("toPinId", w.toPinId)
                wiresArr.put(obj)
            }
            root.put("wires", wiresArr)

            val file = File(projectsDir(context), safeFileName(state.projectName))
            ProjectRepository.atomicWriteUtf8(file, root.toString(2))
        } catch (_: Exception) {
            false
        }
    }

    fun loadProjectFromDisk(context: Context, projectName: String): CircuitState? {
        return try {
            val file = File(projectsDir(context), safeFileName(projectName))
            if (!file.exists()) return null
            val root = JSONObject(file.readText(Charsets.UTF_8))

            val comps = mutableListOf<ComponentInstance>()
            val compsArr = root.getJSONArray("components")
            for (i in 0 until compsArr.length()) {
                val obj = compsArr.getJSONObject(i)
                val def = ComponentLibrary.findDefinition(obj.getString("typeId"))
                comps.add(
                    ComponentInstance(
                        id = obj.getString("id"),
                        def = def,
                        x = obj.getDouble("x").toFloat(),
                        y = obj.getDouble("y").toFloat(),
                        rotation = obj.optInt("rotation", 0),
                        isFlipped = obj.optBoolean("isFlipped", false),
                        value = obj.optString("value", def.defaultValue),
                        supplyMode = obj.optString("supplyMode", "DC"),
                        voltageStr = obj.optString("voltageStr", "12V"),
                        currentLimitStr = obj.optString("currentLimitStr", "2A"),
                        frequencyStr = obj.optString("frequencyStr", "50Hz"),
                        gndNet = obj.optString("gndNet", ""),
                        footprintId = obj.optString("footprintId", "").takeIf { it.isNotBlank() } ?: def.defaultFootprintId,
                        productionPartId = obj.optString("productionPartId", "").takeIf { it.isNotBlank() }
                    )
                )
            }

            val wires = mutableListOf<WireConnection>()
            val wiresArr = root.getJSONArray("wires")
            for (i in 0 until wiresArr.length()) {
                val obj = wiresArr.getJSONObject(i)
                wires.add(
                    WireConnection(
                        id = obj.getString("id"),
                        fromCompId = obj.getString("fromCompId"),
                        toCompId = obj.getString("toCompId"),
                        netName = obj.optString("netName", "NET"),
                        fromPinId = obj.optString("fromPinId", ""),
                        toPinId = obj.optString("toPinId", "")
                    )
                )
            }

            CircuitState(projectName = projectName, components = comps, wires = wires)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Chuẩn hóa trị số kỹ thuật sang token số SPICE3 hợp lệ (ngspice / LTspice):
     * - "1kΩ" -> "1k", "10µF/25V" -> "10u", "10MΩ" -> "10MEG", "220V" -> "220", "100mA" -> "100m"
     * - Tuyệt đối không phá hỏng tên linh kiện hay sinh khoảng trắng bên trong token.
     */
    fun normalizeSpice3Value(raw: String, fallback: String = "1k"): String {
        val cleaned = raw.trim().substringBefore('/').trim()
        val match = Regex("([+-]?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)\\s*([A-Za-zµμΩ%]*)").find(cleaned)
            ?: return fallback
        val num = match.groupValues[1]
        val suffixRaw = match.groupValues[2]
        val suffixUp = suffixRaw.uppercase(Locale.US)
        val unit = when {
            suffixUp.startsWith("MEG") || suffixUp.startsWith("MHZ") ||
                suffixRaw.startsWith("MΩ") || suffixUp.startsWith("MOHM") -> "MEG"
            suffixUp.startsWith("G") -> "G"
            suffixUp.startsWith("K") -> "k"
            suffixRaw.startsWith("m") -> "m"
            suffixRaw.startsWith("M") && suffixRaw.length == 1 -> "MEG"
            suffixRaw.startsWith("µ") || suffixRaw.startsWith("μ") || suffixUp.startsWith("U") -> "u"
            suffixUp.startsWith("N") -> "n"
            suffixUp.startsWith("P") -> "p"
            suffixRaw.startsWith("f") -> "f"
            else -> ""
        }
        return "$num$unit"
    }

    private fun parseFrequencyHz(raw: String, defaultHz: Double = 50.0): Double {
        val m = Regex("(\\d+(?:\\.\\d+)?)\\s*([kKmMgG]?)[hH][zZ]").find(raw)
        if (m != null) {
            val base = m.groupValues[1].toDoubleOrNull() ?: defaultHz
            return when (m.groupValues[2].uppercase(Locale.US)) {
                "K" -> base * 1e3
                "M" -> base * 1e6
                "G" -> base * 1e9
                else -> base
            }
        }
        return defaultHz
    }

    private fun sanitizeSpiceIdentifier(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9_]"), "_").ifBlank { "N0" }

    /**
     * Xuất SPICE3 Netlist chuẩn công nghiệp (.cir) tương thích ngspice / LTspice / SPICE3F5:
     * - VCC luôn phát 2 node (n+ 0 DC V)
     * - BJT sắp đúng thứ tự SPICE3 [nc nb ne] và phân biệt Q_NPN / Q_PNP (không chèn trị số thành node!)
     * - MOSFET sắp đúng thứ tự SPICE3 4 chân [nd ng ns nb] và phân biệt M_NMOS / M_PMOS
     * - Diode/LED/Schottky/Zener phát đúng cú pháp Dname nA nK model (không chèn nhãn màu trước model!)
     * - VAC/VPULSE phát đúng SIN(0 Vamp Freq) / PULSE(0 Vhi 0 1u 1u Pw Per)
     */
    fun generateStandardSpiceCir(state: CircuitState, compiledNetlist: String): String {
        val sb = StringBuilder()
        sb.appendLine("* NexPCB Pro v1.0.0 - Standard SPICE3 Netlist: ${state.projectName}")
        sb.appendLine("* Compatible with ngspice / LTspice / SPICE3F5")
        sb.appendLine()

        val usedModels = linkedSetOf<String>()

        compiledNetlist.lines().filter { it.isNotBlank() }.forEach { line ->
            val parts = line.split("|")
            if (parts.size < 4) return@forEach
            val rawId = sanitizeSpiceIdentifier(parts[0])
            val type = parts[1].trim()
            val rawVal = parts[2].trim()
            val nodes = parts[3].split(",").map { sanitizeSpiceIdentifier(it.trim()) }

            fun prefixed(prefix: String): String =
                if (rawId.startsWith(prefix, ignoreCase = true)) rawId else "${prefix}_$rawId"

            when (type) {
                "RES", "THERMISTOR", "SENSOR_LDR", "FERRITE_BEAD",
                "NTC_10K", "RES_HIGH_POWER", "SHUNT_RES", "MIC_ELECTRET", "SOLENOID", "PELTIER_TEC" -> {
                    if (nodes.size >= 2) {
                        val fallback = when (type) {
                            "NTC_10K" -> "10k"
                            "SHUNT_RES" -> "10m"
                            "RES_HIGH_POWER" -> "10"
                            "FERRITE_BEAD" -> "0.2"
                            "SOLENOID" -> "12"
                            "PELTIER_TEC" -> "2.2"
                            else -> "1k"
                        }
                        val v = normalizeSpice3Value(rawVal, fallback)
                        sb.appendLine("${prefixed("R")} ${nodes[0]} ${nodes[1]} $v")
                    }
                }
                "RES_ARRAY_4X" -> {
                    val v = normalizeSpice3Value(rawVal, "10k")
                    var pair = 0
                    while (pair * 2 + 1 < nodes.size && pair < 4) {
                        sb.appendLine("R${rawId}_${pair + 1} ${nodes[pair * 2]} ${nodes[pair * 2 + 1]} $v")
                        pair++
                    }
                }
                "JUMPER_0R" -> {
                    if (nodes.size >= 2) sb.appendLine("${prefixed("R")} ${nodes[0]} ${nodes[1]} 0.005")
                }
                "FUSE", "PTC_POLYFUSE" -> {
                    if (nodes.size >= 2) sb.appendLine("${prefixed("R")} ${nodes[0]} ${nodes[1]} 0.05")
                }
                "SWITCH_SPST", "PUSH_BUTTON", "TACT_SW_4P", "DIP_SW_4P" -> {
                    if (nodes.size >= 2) {
                        val closed = rawVal.contains("CLOSED", true) || rawVal.contains("PRESSED", true) || rawVal.contains("ON", true)
                        sb.appendLine("${prefixed("R")} ${nodes[0]} ${nodes[1]} ${if (closed) "0.1" else "1G"}")
                    }
                }
                "POT", "TRIMMER_POT" -> {
                    if (nodes.size >= 3) {
                        val rNorm = normalizeSpice3Value(rawVal, "10k")
                        sb.appendLine("R${rawId}_TOP ${nodes[0]} ${nodes[1]} $rNorm")
                        sb.appendLine("R${rawId}_BOT ${nodes[1]} ${nodes[2]} $rNorm")
                    }
                }
                "CAP", "CAP_POL", "CAP_CER", "CAP_TANTALUM", "CAP_FILM", "CAP_SUPER" -> {
                    if (nodes.size >= 2) {
                        val fallback = if (type == "CAP_SUPER") "1" else "100n"
                        val v = normalizeSpice3Value(rawVal, fallback)
                        sb.appendLine("${prefixed("C")} ${nodes[0]} ${nodes[1]} $v")
                    }
                }
                "IND", "IND_FERRITE", "COMMON_MODE_CHOKE" -> {
                    if (nodes.size >= 2) {
                        val fallback = if (type == "COMMON_MODE_CHOKE") "10m" else "33u"
                        val v = normalizeSpice3Value(rawVal, fallback)
                        sb.appendLine("${prefixed("L")} ${nodes[0]} ${nodes[1]} $v")
                    }
                }
                "VCC" -> {
                    val nPos = nodes.firstOrNull() ?: "0"
                    if (rawVal.contains("Hz", ignoreCase = true)) {
                        val vAmp = normalizeSpice3Value(rawVal, "12")
                        val freq = parseFrequencyHz(rawVal, 50.0)
                        sb.appendLine("${prefixed("V")} $nPos 0 SIN(0 $vAmp ${formatSpiceNum(freq)})")
                    } else {
                        val vDc = normalizeSpice3Value(rawVal, "12")
                        sb.appendLine("${prefixed("V")} $nPos 0 DC $vDc")
                    }
                }
                "VDC", "BATTERY", "BATTERY_18650", "BATTERY_CR2032", "SOLAR_PANEL", "VREF_2V5" -> {
                    if (nodes.size >= 2) {
                        // Pin0=(-), Pin1=(+) => SPICE3 syntax: Vname n+ n- DC val
                        val defDc = when (type) {
                            "BATTERY_18650" -> "3.7"
                            "BATTERY_CR2032" -> "3.0"
                            "SOLAR_PANEL" -> "6.0"
                            "VREF_2V5" -> "2.5"
                            else -> "12"
                        }
                        val vDc = normalizeSpice3Value(rawVal, defDc)
                        sb.appendLine("${prefixed("V")} ${nodes[1]} ${nodes[0]} DC $vDc")
                    }
                }
                "VAC", "VSINE_GEN" -> {
                    if (nodes.size >= 2) {
                        val defAmp = if (type == "VSINE_GEN") "5" else "12"
                        val defFreq = if (type == "VSINE_GEN") 1000.0 else 50.0
                        val vAmp = normalizeSpice3Value(rawVal, defAmp)
                        val freq = parseFrequencyHz(rawVal, defFreq)
                        sb.appendLine("${prefixed("V")} ${nodes[1]} ${nodes[0]} SIN(0 $vAmp ${formatSpiceNum(freq)})")
                    }
                }
                "VPULSE", "VCLOCK" -> {
                    val nPos = if (type == "VCLOCK") nodes.firstOrNull() ?: "0" else nodes.getOrElse(1) { "0" }
                    val nNeg = if (type == "VCLOCK") "0" else nodes.getOrElse(0) { "0" }
                    val vHi = if (type == "VCLOCK") "5" else normalizeSpice3Value(rawVal, "5")
                    val freq = parseFrequencyHz(rawVal, 1000.0).coerceAtLeast(0.5)
                    val per = 1.0 / freq
                    val pw = per * 0.5
                    sb.appendLine(
                        "${prefixed("V")} $nPos $nNeg PULSE(0 $vHi 0 1u 1u ${formatSpiceNum(pw)} ${formatSpiceNum(per)})"
                    )
                }
                "IDC" -> {
                    if (nodes.size >= 2) {
                        val iDc = normalizeSpice3Value(rawVal, "10m")
                        sb.appendLine("${prefixed("I")} ${nodes[0]} ${nodes[1]} DC $iDc")
                    }
                }
                "DIODE", "PHOTODIODE", "DIODE_1N4148", "DIODE_UF4007" -> {
                    if (nodes.size >= 2) {
                        usedModels.add("D_STD")
                        sb.appendLine("${prefixed("D")} ${nodes[0]} ${nodes[1]} D_STD")
                    }
                }
                "DIODE_SCHOTTKY", "DIODE_1N5819", "DIODE_1N5822", "DIODE_MBR20100" -> {
                    if (nodes.size >= 2) {
                        usedModels.add("D_SCHOTTKY")
                        sb.appendLine("${prefixed("D")} ${nodes[0]} ${nodes[1]} D_SCHOTTKY")
                    }
                }
                "LED", "LED_IR" -> {
                    if (nodes.size >= 2) {
                        usedModels.add("D_LED")
                        sb.appendLine("${prefixed("D")} ${nodes[0]} ${nodes[1]} D_LED")
                    }
                }
                "ZENER", "ZENER_3V3", "ZENER_12V", "TVS_DIODE" -> {
                    if (nodes.size >= 2) {
                        val zModel = when (type) {
                            "ZENER_3V3" -> "D_ZENER_3V3"
                            "ZENER_12V" -> "D_ZENER_12V"
                            else -> "D_ZENER"
                        }
                        usedModels.add(zModel)
                        sb.appendLine("${prefixed("D")} ${nodes[0]} ${nodes[1]} $zModel")
                    }
                }
                "BJT_NPN", "BJT_BC547", "BJT_2N2222", "BJT_TIP122", "BJT_2N3055" -> {
                    // Internal pin order: [0=B, 1=C, 2=E] -> SPICE3 exact order: [nc nb ne model]
                    if (nodes.size >= 3) {
                        usedModels.add("Q_NPN")
                        sb.appendLine("${prefixed("Q")} ${nodes[1]} ${nodes[0]} ${nodes[2]} Q_NPN")
                    }
                }
                "BJT_PNP", "BJT_BC557", "BJT_TIP127" -> {
                    if (nodes.size >= 3) {
                        usedModels.add("Q_PNP")
                        sb.appendLine("${prefixed("Q")} ${nodes[1]} ${nodes[0]} ${nodes[2]} Q_PNP")
                    }
                }
                "MOSFET_N", "MOSFET_2N7000", "MOSFET_IRLZ44N", "MOSFET_IRF3205", "MOSFET_AO3400" -> {
                    // Internal pin order: [0=G, 1=D, 2=S] -> SPICE3 exact 4-node order: [nd ng ns nb model]
                    if (nodes.size >= 3) {
                        usedModels.add("M_NMOS")
                        sb.appendLine("${prefixed("M")} ${nodes[1]} ${nodes[0]} ${nodes[2]} ${nodes[2]} M_NMOS")
                    }
                }
                "MOSFET_P", "MOSFET_AO3401" -> {
                    if (nodes.size >= 3) {
                        usedModels.add("M_PMOS")
                        sb.appendLine("${prefixed("M")} ${nodes[1]} ${nodes[0]} ${nodes[2]} ${nodes[2]} M_PMOS")
                    }
                }
                "JFET_N", "JFET_P" -> {
                    if (nodes.size >= 3) {
                        val jModel = if (type == "JFET_P") "J_PJFET" else "J_NJFET"
                        usedModels.add(jModel)
                        sb.appendLine("${prefixed("J")} ${nodes[1]} ${nodes[0]} ${nodes[2]} $jModel")
                    }
                }
                else -> {
                    sb.appendLine("* BEHAVIORAL_ELEMENT $rawId type=$type nodes=${nodes.joinToString(",")} value=\"$rawVal\"")
                }
            }
        }

        sb.appendLine()
        if ("D_STD" in usedModels) sb.appendLine(".model D_STD D(Is=1e-12 N=1.25 Rs=0.2 BV=1000)")
        if ("D_SCHOTTKY" in usedModels) sb.appendLine(".model D_SCHOTTKY D(Is=1e-6 N=1.1 Rs=0.05 BV=40)")
        if ("D_LED" in usedModels) sb.appendLine(".model D_LED D(Is=1e-18 N=2.0 Rs=2.0)")
        if ("D_ZENER" in usedModels) sb.appendLine(".model D_ZENER D(Is=1e-12 N=1.2 BV=5.1 IBV=5m)")
        if ("D_ZENER_3V3" in usedModels) sb.appendLine(".model D_ZENER_3V3 D(Is=1e-12 N=1.2 BV=3.3 IBV=5m)")
        if ("D_ZENER_12V" in usedModels) sb.appendLine(".model D_ZENER_12V D(Is=1e-12 N=1.2 BV=12.0 IBV=5m)")
        if ("Q_NPN" in usedModels) sb.appendLine(".model Q_NPN NPN(Is=1e-14 Bf=150 Vaf=100)")
        if ("Q_PNP" in usedModels) sb.appendLine(".model Q_PNP PNP(Is=1e-14 Bf=120 Vaf=100)")
        if ("M_NMOS" in usedModels) sb.appendLine(".model M_NMOS NMOS(Vto=2.2 Kp=0.85)")
        if ("M_PMOS" in usedModels) sb.appendLine(".model M_PMOS PMOS(Vto=-2.2 Kp=0.65)")
        if ("J_NJFET" in usedModels) sb.appendLine(".model J_NJFET NJF(Vto=-3.0 Beta=1.1m)")
        if ("J_PJFET" in usedModels) sb.appendLine(".model J_PJFET PJF(Vto=-3.0 Beta=1.1m)")
        sb.appendLine()
        sb.appendLine(".tran 1m 50m")
        sb.appendLine(".end")
        return sb.toString()
    }

    private fun formatSpiceNum(v: Double): String {
        return if (v == v.toLong().toDouble()) v.toLong().toString()
        else String.format(Locale.US, "%.6g", v)
    }

    /**
     * Independent strict SPICE3F5 syntax validator verifying every non-comment element card.
     */
    fun validateSpice3Syntax(cirText: String): SpiceExportValidation {
        val errors = mutableListOf<String>()
        var nativeCount = 0
        var behavioralCount = 0
        val definedModels = mutableSetOf<String>()

        val lines = cirText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { it.equals(".end", ignoreCase = true) }) {
            errors.add("Missing .end directive")
        }
        lines.forEach { ln ->
            if (ln.startsWith(".model ", ignoreCase = true)) {
                val toks = ln.split(Regex("\\s+"))
                if (toks.size >= 3) definedModels.add(toks[1])
            }
        }

        val numPattern = Regex("^[+-]?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?(?:MEG|[Gkmunpf])?$", RegexOption.IGNORE_CASE)
        lines.forEachIndexed { idx, ln ->
            if (idx == 0 && ln.startsWith("*")) return@forEachIndexed
            if (ln.startsWith("*")) {
                if (ln.contains("BEHAVIORAL_ELEMENT")) behavioralCount++
                return@forEachIndexed
            }
            if (ln.startsWith(".")) return@forEachIndexed
            if (ln.contains("Ω") || ln.contains("µ")) {
                errors.add("Line ${idx + 1}: illegal Unicode unit in SPICE3 card: $ln")
            }
            val toks = ln.split(Regex("\\s+"))
            val cardType = toks[0].first().uppercaseChar()
            nativeCount++
            when (cardType) {
                'R', 'C', 'L' -> {
                    if (toks.size != 4 || !numPattern.matches(toks[3])) {
                        errors.add("Line ${idx + 1}: invalid $cardType card (expected 4 tokens with SPICE value): $ln")
                    }
                }
                'V', 'I' -> {
                    if (toks.size < 4) {
                        errors.add("Line ${idx + 1}: invalid $cardType source (missing 2 nodes + spec): $ln")
                    }
                }
                'D' -> {
                    if (toks.size != 4 || toks[3] !in definedModels) {
                        errors.add("Line ${idx + 1}: invalid D card (expected Dname n+ n- model): $ln")
                    }
                }
                'Q' -> {
                    if (toks.size != 5 || toks[4] !in definedModels) {
                        errors.add("Line ${idx + 1}: invalid Q card (expected Qname nc nb ne model): $ln")
                    }
                }
                'M' -> {
                    if (toks.size != 6 || toks[5] !in definedModels) {
                        errors.add("Line ${idx + 1}: invalid M card (expected Mname nd ng ns nb model): $ln")
                    }
                }
                'J' -> {
                    if (toks.size != 5 || toks[4] !in definedModels) {
                        errors.add("Line ${idx + 1}: invalid J card (expected Jname nd ng ns model): $ln")
                    }
                }
            }
        }
        return SpiceExportValidation(errors.isEmpty(), nativeCount, behavioralCount, errors)
    }
}
