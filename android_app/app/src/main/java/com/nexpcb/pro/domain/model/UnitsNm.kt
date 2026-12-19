package com.nexpcb.pro.domain.model

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Exact 64-bit integer physical unit system in nanometres (nm).
 * 1 mm = 1_000_000 nm | 1 um = 1_000 nm | 1 mil = 25_400 nm.
 * Never use Float as canonical CAD storage.
 */
object UnitsNm {
    const val NM_PER_UM: Long = 1_000L
    const val NM_PER_MM: Long = 1_000_000L
    const val NM_PER_MIL: Long = 25_400L
    const val NM_PER_INCH: Long = 25_400_000L

    fun mm(value: Double): Long = (value * NM_PER_MM).roundToLong()
    fun mm(value: Int): Long = value.toLong() * NM_PER_MM
    fun um(value: Long): Long = value * NM_PER_UM
    fun mil(value: Double): Long = (value * NM_PER_MIL).roundToLong()

    fun toMm(nm: Long): Double = nm.toDouble() / NM_PER_MM.toDouble()
    fun toUm(nm: Long): Long = nm / NM_PER_UM
    fun toMil(nm: Long): Double = nm.toDouble() / NM_PER_MIL.toDouble()

    fun snapToGrid(valueNm: Long, gridStepNm: Long): Long {
        if (gridStepNm <= 1L) return valueNm
        val half = gridStepNm / 2L
        return if (valueNm >= 0L) {
            ((valueNm + half) / gridStepNm) * gridStepNm
        } else {
            ((valueNm - half) / gridStepNm) * gridStepNm
        }
    }

    /**
     * Rotates relative point (relXNm, relYNm) by [rotationDeciDeg] (0..3599, e.g. 900 = 90°)
     * after optional X-mirroring (for BOTTOM board side).
     */
    fun transformRelative(
        relXNm: Long,
        relYNm: Long,
        rotationDeciDeg: Int,
        mirrorX: Boolean
    ): PointNm {
        val mx = if (mirrorX) -relXNm else relXNm
        val my = relYNm
        val norm = ((rotationDeciDeg % 3600) + 3600) % 3600
        return when (norm) {
            0 -> PointNm(mx, my)
            900 -> PointNm(-my, mx)
            1800 -> PointNm(-mx, -my)
            2700 -> PointNm(my, -mx)
            else -> {
                val rad = Math.toRadians(norm / 10.0)
                val c = cos(rad)
                val s = sin(rad)
                PointNm(
                    (mx * c - my * s).roundToLong(),
                    (mx * s + my * c).roundToLong()
                )
            }
        }
    }
}

data class PointNm(
    val xNm: Long,
    val yNm: Long
)

data class BoxNm(
    val minXNm: Long,
    val minYNm: Long,
    val maxXNm: Long,
    val maxYNm: Long
) {
    val widthNm: Long get() = max(0L, maxXNm - minXNm)
    val heightNm: Long get() = max(0L, maxYNm - minYNm)
    val centerXNm: Long get() = (minXNm + maxXNm) / 2L
    val centerYNm: Long get() = (minYNm + maxYNm) / 2L

    fun intersects(other: BoxNm, clearanceNm: Long = 0L): Boolean {
        return (minXNm - clearanceNm < other.maxXNm) &&
            (maxXNm + clearanceNm > other.minXNm) &&
            (minYNm - clearanceNm < other.maxYNm) &&
            (maxYNm + clearanceNm > other.minYNm)
    }

    fun contains(p: PointNm): Boolean =
        p.xNm in minXNm..maxXNm && p.yNm in minYNm..maxYNm

    fun expand(marginNm: Long): BoxNm = BoxNm(
        minXNm - marginNm,
        minYNm - marginNm,
        maxXNm + marginNm,
        maxYNm + marginNm
    )

    companion object {
        fun fromPoints(a: PointNm, b: PointNm): BoxNm = BoxNm(
            min(a.xNm, b.xNm),
            min(a.yNm, b.yNm),
            max(a.xNm, b.xNm),
            max(a.yNm, b.yNm)
        )
    }
}
