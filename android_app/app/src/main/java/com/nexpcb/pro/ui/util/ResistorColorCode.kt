package com.nexpcb.pro.ui.util

import androidx.compose.ui.graphics.Color
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Decodes resistor value strings (e.g. "330Ω", "470Ω", "4.7kΩ", "22k", "1MΩ", "10Ω", "0.22Ω")
 * into standard IEC 60062 4-band color rings [Digit1, Digit2, Multiplier, Tolerance(Gold ±5%)]
 * AND 3-digit EIA SMD resistor marking codes (e.g. 330Ω -> "331", 4.7kΩ -> "472", 22kΩ -> "223").
 */
object ResistorColorCode {

    private val digitColors: List<Color> = listOf(
        Color(0xFF111827), // 0: Black
        Color(0xFF78350F), // 1: Brown
        Color(0xFFDC2626), // 2: Red
        Color(0xFFF97316), // 3: Orange
        Color(0xFFFACC15), // 4: Yellow
        Color(0xFF16A34A), // 5: Green
        Color(0xFF2563EB), // 6: Blue
        Color(0xFF9333EA), // 7: Violet
        Color(0xFF6B7280), // 8: Grey
        Color(0xFFF8FAFC)  // 9: White
    )

    val goldColor = Color(0xFFEAB308)
    val silverColor = Color(0xFFCBD5E1)

    fun isZeroOhm(raw: String): Boolean {
        val cleaned = raw.trim()
            .replace("Ω", "", ignoreCase = true)
            .replace("ohm", "", ignoreCase = true)
            .replace(" ", "")
        return cleaned.equals("0", true) || cleaned.equals("0R", true) || cleaned.equals("0.0", true) || cleaned.equals("000", true)
    }

    fun parseOhms(raw: String): Double? {
        if (isZeroOhm(raw)) return 0.0
        val cleaned = raw.trim()
            .replace("Ω", "", ignoreCase = true)
            .replace("ohm", "", ignoreCase = true)
            .replace(" ", "")
        if (cleaned.isEmpty()) return null

        // Handle "4k7", "2R2", "1M5" notation
        val rNotation = Regex("^(\\d+)[rR](\\d+)$").matchEntire(cleaned)
        if (rNotation != null) {
            return "${rNotation.groupValues[1]}.${rNotation.groupValues[2]}".toDoubleOrNull()
        }
        val kNotation = Regex("^(\\d+)[kK](\\d+)$").matchEntire(cleaned)
        if (kNotation != null) {
            return "${kNotation.groupValues[1]}.${kNotation.groupValues[2]}".toDoubleOrNull()?.times(1_000.0)
        }
        val mNotation = Regex("^(\\d+)[mM](\\d+)$").matchEntire(cleaned)
        if (mNotation != null) {
            return "${mNotation.groupValues[1]}.${mNotation.groupValues[2]}".toDoubleOrNull()?.times(1_000_000.0)
        }

        val match = Regex("^([0-9]+(?:\\.[0-9]+)?)([a-zA-Zµμ]*)$").matchEntire(cleaned) ?: return null
        val num = match.groupValues[1].toDoubleOrNull() ?: return null
        val unit = match.groupValues[2]
        val mult = when {
            unit.startsWith("M", ignoreCase = false) || unit.equals("meg", ignoreCase = true) -> 1_000_000.0
            unit.equals("k", ignoreCase = true) -> 1_000.0
            unit.equals("m", ignoreCase = false) -> 0.001
            else -> 1.0
        }
        val ohms = num * mult
        return if (ohms > 0.0 && ohms.isFinite()) ohms else null
    }

    /**
     * Returns 4 IEC 60062 color bands [Band1, Band2, Multiplier, Gold(±5%)].
     */
    fun decode4Bands(valueStr: String): List<Color> {
        if (isZeroOhm(valueStr)) {
            val clear = Color(0x00000000)
            return listOf(clear, digitColors[0], clear, clear) // Single central Black ring for 0Ω jumper!
        }
        val ohms = parseOhms(valueStr)?.takeIf { it > 0.0 } ?: return listOf(
            digitColors[1], digitColors[0], digitColors[2], goldColor // Default 1kΩ: Brown-Black-Red-Gold
        )
        val exp = floor(log10(ohms)).toInt()
        // Normalize into two significant digits [10..99] -> ohms = twoDigits * 10^(exp - 1)
        var multPow = exp - 1
        var twoDigits = (ohms / 10.0.pow(multPow.toDouble())).roundToInt()
        if (twoDigits >= 100) {
            twoDigits /= 10
            multPow += 1
        } else if (twoDigits < 10) {
            twoDigits *= 10
            multPow -= 1
        }
        val d1 = (twoDigits / 10).coerceIn(0, 9)
        val d2 = (twoDigits % 10).coerceIn(0, 9)
        val multColor = when (multPow) {
            -2 -> silverColor
            -1 -> goldColor
            in 0..9 -> digitColors[multPow]
            else -> digitColors[9]
        }
        return listOf(digitColors[d1], digitColors[d2], multColor, goldColor)
    }

    /**
     * Returns standard 3-digit EIA SMD resistor code (e.g. 330Ω -> "331", 4.7k -> "472", 22k -> "223", 4.7Ω -> "4R7").
     */
    fun encodeSmd3Digit(valueStr: String): String {
        if (isZeroOhm(valueStr)) return "000"
        val ohms = parseOhms(valueStr)?.takeIf { it > 0.0 } ?: return "102"
        if (ohms < 10.0) {
            val tenths = (ohms * 10.0).roundToInt().coerceIn(1, 99)
            return "${tenths / 10}R${tenths % 10}"
        }
        val exp = floor(log10(ohms)).toInt()
        var multPow = exp - 1
        var twoDigits = (ohms / 10.0.pow(multPow.toDouble())).roundToInt()
        if (twoDigits >= 100) {
            twoDigits /= 10
            multPow += 1
        }
        return String.format(Locale.US, "%02d%d", twoDigits.coerceIn(10, 99), multPow.coerceIn(0, 9))
    }
}
