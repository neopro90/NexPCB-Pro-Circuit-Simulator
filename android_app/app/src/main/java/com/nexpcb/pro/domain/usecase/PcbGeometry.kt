package com.nexpcb.pro.domain.usecase

import com.nexpcb.pro.domain.model.BoxNm
import com.nexpcb.pro.domain.model.PointNm
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Exact high-precision 2D CAD geometry primitives operating on nanometre (Long) coordinates.
 * Uses IEEE-754 Double hypot (53-bit mantissa -> sub-picometre precision on boards up to >10m)
 * without Int64 squaring overflow.
 */
object PcbGeometry {

    fun distancePointToPointNm(ax: Long, ay: Long, bx: Long, by: Long): Long {
        return hypot((bx - ax).toDouble(), (by - ay).toDouble()).roundToLong()
    }

    fun distancePointToSegmentNm(
        px: Long, py: Long,
        x1: Long, y1: Long,
        x2: Long, y2: Long
    ): Long {
        val dx = (x2 - x1).toDouble()
        val dy = (y2 - y1).toDouble()
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 1e-6) {
            return hypot((px - x1).toDouble(), (py - y1).toDouble()).roundToLong()
        }
        val t = (((px - x1).toDouble() * dx + (py - y1).toDouble() * dy) / lenSq).coerceIn(0.0, 1.0)
        val projX = x1 + t * dx
        val projY = y1 + t * dy
        return hypot(px - projX, py - projY).roundToLong()
    }

    fun segmentsProperlyOrTouchIntersect(
        ax1: Long, ay1: Long, ax2: Long, ay2: Long,
        bx1: Long, by1: Long, bx2: Long, by2: Long
    ): Boolean {
        val boxA = BoxNm(min(ax1, ax2), min(ay1, ay2), max(ax1, ax2), max(ay1, ay2))
        val boxB = BoxNm(min(bx1, bx2), min(by1, by2), max(bx1, bx2), max(by1, by2))
        if (!boxA.intersects(boxB, clearanceNm = 1L)) return false

        fun orient(px: Long, py: Long, qx: Long, qy: Long, rx: Long, ry: Long): Int {
            val v = (qy - py).toDouble() * (rx - qx).toDouble() -
                (qx - px).toDouble() * (ry - qy).toDouble()
            return when {
                abs(v) < 1.0 -> 0
                v > 0.0 -> 1
                else -> -1
            }
        }

        fun onSeg(px: Long, py: Long, qx: Long, qy: Long, rx: Long, ry: Long): Boolean =
            qx in min(px, rx)..max(px, rx) && qy in min(py, ry)..max(py, ry)

        val o1 = orient(ax1, ay1, ax2, ay2, bx1, by1)
        val o2 = orient(ax1, ay1, ax2, ay2, bx2, by2)
        val o3 = orient(bx1, by1, bx2, by2, ax1, ay1)
        val o4 = orient(bx1, by1, bx2, by2, ax2, ay2)

        if (o1 != o2 && o3 != o4) return true
        if (o1 == 0 && onSeg(ax1, ay1, bx1, by1, ax2, ay2)) return true
        if (o2 == 0 && onSeg(ax1, ay1, bx2, by2, ax2, ay2)) return true
        if (o3 == 0 && onSeg(bx1, by1, ax1, ay1, bx2, by2)) return true
        if (o4 == 0 && onSeg(bx1, by1, ax2, ay2, bx2, by2)) return true
        return false
    }

    /** Centerline-to-centerline minimum distance between two line segments in nm. */
    fun distanceSegmentToSegmentNm(
        ax1: Long, ay1: Long, ax2: Long, ay2: Long,
        bx1: Long, by1: Long, bx2: Long, by2: Long
    ): Long {
        if (segmentsProperlyOrTouchIntersect(ax1, ay1, ax2, ay2, bx1, by1, bx2, by2)) {
            return 0L
        }
        val d1 = distancePointToSegmentNm(ax1, ay1, bx1, by1, bx2, by2)
        val d2 = distancePointToSegmentNm(ax2, ay2, bx1, by1, bx2, by2)
        val d3 = distancePointToSegmentNm(bx1, by1, ax1, ay1, ax2, ay2)
        val d4 = distancePointToSegmentNm(bx2, by2, ax1, ay1, ax2, ay2)
        return min(min(d1, d2), min(d3, d4))
    }

    /** Minimum distance from a line segment to an axis-aligned rectangle (0 if intersecting/inside). */
    fun distanceSegmentToBoxNm(
        x1: Long, y1: Long, x2: Long, y2: Long,
        box: BoxNm
    ): Long {
        if (box.contains(PointNm(x1, y1)) || box.contains(PointNm(x2, y2))) return 0L
        val eTop = distanceSegmentToSegmentNm(x1, y1, x2, y2, box.minXNm, box.minYNm, box.maxXNm, box.minYNm)
        val eRight = distanceSegmentToSegmentNm(x1, y1, x2, y2, box.maxXNm, box.minYNm, box.maxXNm, box.maxYNm)
        val eBot = distanceSegmentToSegmentNm(x1, y1, x2, y2, box.minXNm, box.maxYNm, box.maxXNm, box.maxYNm)
        val eLeft = distanceSegmentToSegmentNm(x1, y1, x2, y2, box.minXNm, box.minYNm, box.minXNm, box.maxYNm)
        return min(min(eTop, eRight), min(eBot, eLeft))
    }

    /** Minimum distance from point to axis-aligned box (0 if inside). */
    fun distancePointToBoxNm(px: Long, py: Long, box: BoxNm): Long {
        val dx = max(0L, max(box.minXNm - px, px - box.maxXNm))
        val dy = max(0L, max(box.minYNm - py, py - box.maxYNm))
        return hypot(dx.toDouble(), dy.toDouble()).roundToLong()
    }

    /** Edge-to-edge distance between two axis-aligned boxes (<=0 if touching/overlapping). */
    fun distanceBoxToBoxNm(a: BoxNm, b: BoxNm): Long {
        val dx = max(0L, max(a.minXNm - b.maxXNm, b.minXNm - a.maxXNm))
        val dy = max(0L, max(a.minYNm - b.maxYNm, b.minYNm - a.maxYNm))
        if (dx == 0L && dy == 0L) {
            // Overlapping or touching
            val overlapX = min(a.maxXNm, b.maxXNm) - max(a.minXNm, b.minXNm)
            val overlapY = min(a.maxYNm, b.maxYNm) - max(a.minYNm, b.minYNm)
            return if (overlapX > 0L && overlapY > 0L) -min(overlapX, overlapY) else 0L
        }
        return hypot(dx.toDouble(), dy.toDouble()).roundToLong()
    }
}
