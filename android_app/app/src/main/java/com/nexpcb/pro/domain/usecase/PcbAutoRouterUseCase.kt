package com.nexpcb.pro.domain.usecase

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Compact Connectivity-Driven PCB Placer + Fine-Grid (0.635mm / 25mil) 1-Layer (0 Via) & 2-Layer Auto-Router:
 * - Packs components tightly by actual courtyard dimensions (eliminating bloated 28x22mm grid cells).
 * - Optimizes component ordering + 0°/90°/180°/270° rotations to minimize net wirelength & planar crossings.
 * - Supports true Single-Layer (`singleLayerOnly = true`, 0 Vias) routing by threading traces cleanly
 *   underneath 2-pad THT/SMD resistors & capacitors and around a compact perimeter channel.
 * - Supports 2-Layer (`singleLayerOnly = false`) routing with B.Cu Ground Shielding Plane (EMI immunity).
 */
object PcbAutoRouterUseCase {

    private const val GRID_NM = 635_000L // 0.635 mm (25 mil) fine octilinear routing grid
    private const val MAX_ASTAR_STEPS = 4_800

    enum class GroundPourMode(val labelVi: String) {
        OFF("Tắt"),
        BOTTOM_SOLID("B.Cu Đáy"),
        DUAL_SOLID("2 Mặt F+B"),
        DUAL_HATCHED("Lưới EMI 2M")
    }

    fun detectGroundNet(pcb: PcbDocument): String {
        val allPads = pcb.footprints.flatMap { fp ->
            FootprintLibrary.findById(fp.footprintId)?.let { fp.resolvePads(it) } ?: emptyList()
        }
        return allPads.map { it.netName }.firstOrNull { it == "0" }
            ?: allPads.map { it.netName }.firstOrNull { it.equals("GND", ignoreCase = true) }
            ?: allPads.map { it.netName }.firstOrNull {
                val u = it.uppercase()
                u == "VSS" || u == "AGND" || u == "DGND" || u.startsWith("GND")
            }
            ?: "0"
    }

    fun isGroundZone(zone: CopperZone): Boolean {
        val u = zone.netName.uppercase()
        return u == "0" || u == "GND" || u == "VSS" || u == "AGND" || u == "DGND" || u.startsWith("GND")
    }

    fun currentGroundPourMode(pcb: PcbDocument): GroundPourMode {
        val gndZones = pcb.zones.filter { isGroundZone(it) }
        val hasF = gndZones.any { it.layer == LayerId.F_CU }
        val hasB = gndZones.any { it.layer == LayerId.B_CU }
        val isHatched = gndZones.any { it.fillStyle == ZoneFillStyle.HATCHED }
        return when {
            hasF && hasB && isHatched -> GroundPourMode.DUAL_HATCHED
            hasF && hasB -> GroundPourMode.DUAL_SOLID
            hasB || hasF -> GroundPourMode.BOTTOM_SOLID
            else -> GroundPourMode.OFF
        }
    }

    fun buildGroundZone(
        boardOutline: BoardOutline,
        layer: LayerId,
        gndNetName: String = "0",
        fillStyle: ZoneFillStyle = ZoneFillStyle.SOLID
    ): CopperZone {
        val b = boardOutline.boundsNm()
        val inset = UnitsNm.mm(0.60)
        val x1 = b.minXNm + inset
        val y1 = b.minYNm + inset
        val x2 = max(x1 + UnitsNm.mm(2.0), b.maxXNm - inset)
        val y2 = max(y1 + UnitsNm.mm(2.0), b.maxYNm - inset)
        return CopperZone(
            id = if (layer == LayerId.F_CU) "ZONE_GND_FCU" else "ZONE_GND_BCU",
            netName = gndNetName,
            layer = layer,
            outlineVerticesNm = listOf(
                PointNm(x1, y1),
                PointNm(x2, y1),
                PointNm(x2, y2),
                PointNm(x1, y2)
            ),
            clearanceNm = UnitsNm.mm(0.35),
            minThicknessNm = UnitsNm.mm(0.28),
            fillStyle = fillStyle,
            hatchPitchNm = UnitsNm.mm(1.35),
            thermalSpokeWidthNm = UnitsNm.mm(0.45),
            thermalGapNm = UnitsNm.mm(0.32)
        )
    }

    fun buildBottomGroundZone(boardOutline: BoardOutline, gndNetName: String = "0"): CopperZone =
        buildGroundZone(boardOutline, LayerId.B_CU, gndNetName, ZoneFillStyle.SOLID)

    fun applyGroundPourMode(pcb: PcbDocument, mode: GroundPourMode): PcbDocument {
        val nonGndZones = pcb.zones.filterNot { isGroundZone(it) }
        val gndNet = detectGroundNet(pcb)
        val newZones = when (mode) {
            GroundPourMode.OFF -> emptyList()
            GroundPourMode.BOTTOM_SOLID -> listOf(
                buildGroundZone(pcb.boardOutline, LayerId.B_CU, gndNet, ZoneFillStyle.SOLID)
            )
            GroundPourMode.DUAL_SOLID -> listOf(
                buildGroundZone(pcb.boardOutline, LayerId.B_CU, gndNet, ZoneFillStyle.SOLID),
                buildGroundZone(pcb.boardOutline, LayerId.F_CU, gndNet, ZoneFillStyle.SOLID)
            )
            GroundPourMode.DUAL_HATCHED -> listOf(
                buildGroundZone(pcb.boardOutline, LayerId.B_CU, gndNet, ZoneFillStyle.HATCHED),
                buildGroundZone(pcb.boardOutline, LayerId.F_CU, gndNet, ZoneFillStyle.HATCHED)
            )
        }
        return pcb.copy(zones = nonGndZones + newZones)
    }

    fun cycleGroundPourMode(pcb: PcbDocument): Pair<PcbDocument, GroundPourMode> {
        val next = when (currentGroundPourMode(pcb)) {
            GroundPourMode.OFF -> GroundPourMode.BOTTOM_SOLID
            GroundPourMode.BOTTOM_SOLID -> GroundPourMode.DUAL_SOLID
            GroundPourMode.DUAL_SOLID -> GroundPourMode.DUAL_HATCHED
            GroundPourMode.DUAL_HATCHED -> GroundPourMode.OFF
        }
        return applyGroundPourMode(pcb, next) to next
    }

    fun toggleBottomGroundZone(pcb: PcbDocument): PcbDocument {
        val existing = pcb.zones.any { it.layer == LayerId.B_CU && isGroundZone(it) }
        if (existing) {
            return pcb.copy(zones = pcb.zones.filterNot { it.layer == LayerId.B_CU && isGroundZone(it) })
        }
        val gndNet = detectGroundNet(pcb)
        return pcb.copy(zones = pcb.zones + buildBottomGroundZone(pcb.boardOutline, gndNet))
    }

    fun hasGroundViaStitching(pcb: PcbDocument): Boolean =
        pcb.vias.any { it.id.startsWith("VIA_STITCH_") }

    fun removeGroundViaStitching(pcb: PcbDocument): PcbDocument =
        pcb.copy(vias = pcb.vias.filterNot { it.id.startsWith("VIA_STITCH_") })

    /**
     * Generates a professional DRC-safe GND Via Stitching fence along the board perimeter
     * plus open interior copper fields to suppress EMI/RFI and tie F.Cu & B.Cu ground planes together.
     */
    fun addGroundViaStitching(pcb: PcbDocument, spacingMm: Double = 5.5): PcbDocument {
        val cleaned = removeGroundViaStitching(pcb)
        val gndNet = detectGroundNet(cleaned)
        val rules = cleaned.rules
        val b = cleaned.boardOutline.boundsNm()
        val viaDiaNm = max(rules.minViaDiameterNm, UnitsNm.mm(0.85))
        val viaDrillNm = max(rules.minViaDrillNm, UnitsNm.mm(0.40))
        val halfV = viaDiaNm / 2L
        val spacingNm = UnitsNm.mm(spacingMm.coerceIn(3.0, 12.0))
        val edgeInsetNm = max(UnitsNm.mm(1.55), rules.minEdgeClearanceNm + halfV + UnitsNm.mm(0.45))

        if (b.widthNm <= edgeInsetNm * 2L + viaDiaNm || b.heightNm <= edgeInsetNm * 2L + viaDiaNm) {
            return cleaned
        }

        val allPads = cleaned.footprints.flatMap { fp ->
            FootprintLibrary.findById(fp.footprintId)?.let { fp.resolvePads(it) } ?: emptyList()
        }
        val fpBoxes = cleaned.footprints.mapNotNull { fp ->
            FootprintLibrary.findById(fp.footprintId)?.let { fp.courtyardBoxNm(it) }
        }
        val gndClr = max(rules.minClearanceNm, rules.classForNet(gndNet).clearanceNm)
        val safetyPadNm = UnitsNm.mm(0.32)

        val placed = ArrayList<Via>()
        var nextIdx = 1

        fun canPlaceStitchVia(vx: Long, vy: Long): Boolean {
            if (vx < b.minXNm + edgeInsetNm || vx > b.maxXNm - edgeInsetNm ||
                vy < b.minYNm + edgeInsetNm || vy > b.maxYNm - edgeInsetNm
            ) return false

            // Keep stitching vias cleanly outside all component pads (any net)
            for (pad in allPads) {
                val reqClr = max(gndClr, rules.classForNet(pad.netName).clearanceNm) + halfV + safetyPadNm
                if (PcbGeometry.distancePointToBoxNm(vx, vy, pad.boundsNm()) < reqClr) return false
            }
            // Keep stitching vias cleanly outside component courtyards so they frame the board neatly
            for (box in fpBoxes) {
                if (PcbGeometry.distancePointToBoxNm(vx, vy, box) < halfV + UnitsNm.mm(0.35)) return false
            }
            // Respect clearance against all tracks on both copper layers
            for (tr in cleaned.tracks) {
                val reqClr = max(gndClr, rules.classForNet(tr.netName).clearanceNm) + halfV + tr.widthNm / 2L + UnitsNm.mm(0.25)
                if (PcbGeometry.distancePointToSegmentNm(vx, vy, tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm) < reqClr) {
                    return false
                }
            }
            // Respect spacing against existing signal/power vias
            for (v in cleaned.vias) {
                val reqClr = max(gndClr, rules.classForNet(v.netName).clearanceNm) + halfV + v.diameterNm / 2L + UnitsNm.mm(0.35)
                if (PcbGeometry.distancePointToPointNm(vx, vy, v.xNm, v.yNm) < reqClr) return false
            }
            // Maintain clean even spacing between stitching vias themselves
            for (sv in placed) {
                if (PcbGeometry.distancePointToPointNm(vx, vy, sv.xNm, sv.yNm) < (spacingNm * 75L) / 100L) return false
            }
            return true
        }

        val xStart = b.minXNm + edgeInsetNm
        val xEnd = b.maxXNm - edgeInsetNm
        val yStart = b.minYNm + edgeInsetNm
        val yEnd = b.maxYNm - edgeInsetNm

        fun addIfValid(x: Long, y: Long) {
            if (canPlaceStitchVia(x, y)) {
                placed.add(Via("VIA_STITCH_${nextIdx++}", gndNet, x, y, viaDiaNm, viaDrillNm, LayerId.F_CU, LayerId.B_CU))
            }
        }

        // 1. Perimeter Faraday-cage via ring (top, bottom, left, right edges)
        val xCount = max(2, ((xEnd - xStart) / spacingNm).toInt() + 1)
        val yCount = max(2, ((yEnd - yStart) / spacingNm).toInt() + 1)
        for (i in 0..xCount) {
            val x = xStart + ((xEnd - xStart) * i) / xCount
            addIfValid(x, yStart)
            addIfValid(x, yEnd)
        }
        for (j in 1 until yCount) {
            val y = yStart + ((yEnd - yStart) * j) / yCount
            addIfValid(xStart, y)
            addIfValid(xEnd, y)
        }

        // 2. Open interior field stitching vias (grid inside board)
        val innerStep = max(UnitsNm.mm(6.5), spacingNm)
        var ix = xStart + innerStep
        while (ix <= xEnd - innerStep) {
            var iy = yStart + innerStep
            while (iy <= yEnd - innerStep) {
                addIfValid(ix, iy)
                iy += innerStep
            }
            ix += innerStep
        }

        // Ensure at least a ground zone exists so stitching vias tie copper planes together
        val withPour = if (currentGroundPourMode(cleaned) == GroundPourMode.OFF) {
            applyGroundPourMode(cleaned, GroundPourMode.DUAL_SOLID)
        } else {
            cleaned
        }
        return withPour.copy(vias = withPour.vias + placed)
    }

    fun toggleGroundViaStitching(pcb: PcbDocument): Pair<PcbDocument, Int> {
        return if (hasGroundViaStitching(pcb)) {
            removeGroundViaStitching(pcb) to 0
        } else {
            val next = addGroundViaStitching(pcb)
            val added = next.vias.count { it.id.startsWith("VIA_STITCH_") }
            next to added
        }
    }

    /**
     * Tidies footprint layout after manual drags:
     * - Groups footprints into clean horizontal rows preserving user's approximate visual ordering.
     * - Aligns centers along clean X/Y rows snapped to 1.27mm (50mil) grid with zero courtyard overlap.
     * - Refits board outline and active copper zones cleanly around the aligned layout.
     */
    fun alignFootprintsNeatly(pcb: PcbDocument): PcbDocument {
        if (pcb.footprints.isEmpty()) return pcb
        val activeFps = pcb.footprints.filter { FootprintLibrary.findById(it.footprintId) != null }
        if (activeFps.isEmpty()) return pcb

        val snapStep = UnitsNm.mm(1.27)
        val allSmd = activeFps.all { FootprintLibrary.isSmdFootprint(it.footprintId) }
        val gapNm = UnitsNm.mm(if (allSmd) 3.0 else 4.2)
        val marginNm = UnitsNm.mm(if (allSmd) 5.5 else 6.5)

        // Preserve user's vertical rows (cluster by Y within ~8mm), then sort each row left-to-right by X
        val sortedByY = activeFps.sortedBy { it.yNm }
        val rowClusters = mutableListOf<MutableList<FootprintInstance>>()
        for (fp in sortedByY) {
            val lastRow = rowClusters.lastOrNull()
            val def = FootprintLibrary.findById(fp.footprintId)!!
            val fpH = fp.courtyardBoxNm(def).heightNm
            if (lastRow == null) {
                rowClusters.add(mutableListOf(fp))
            } else {
                val avgY = lastRow.map { it.yNm }.average().roundToLong()
                if (abs(fp.yNm - avgY) <= max(UnitsNm.mm(7.0), fpH / 2L)) {
                    lastRow.add(fp)
                } else {
                    rowClusters.add(mutableListOf(fp))
                }
            }
        }

        val aligned = ArrayList<FootprintInstance>(activeFps.size)
        var curY = marginNm
        var maxRight = UnitsNm.mm(22.0)

        for (row in rowClusters) {
            row.sortBy { it.xNm }
            val rowH = row.maxOf { fp ->
                val def = FootprintLibrary.findById(fp.footprintId)!!
                fp.courtyardBoxNm(def).heightNm
            }
            var curX = marginNm
            val rowCenterY = UnitsNm.snapToGrid(curY + rowH / 2L, snapStep)
            for (fp in row) {
                val def = FootprintLibrary.findById(fp.footprintId)!!
                val cBox = fp.copy(xNm = 0L, yNm = 0L).courtyardBoxNm(def)
                val cx = UnitsNm.snapToGrid(curX + cBox.widthNm / 2L, snapStep)
                aligned.add(fp.copy(xNm = cx, yNm = rowCenterY))
                curX = cx + cBox.widthNm / 2L + gapNm
                if (curX > maxRight) maxRight = curX
            }
            curY = rowCenterY + rowH / 2L + gapNm
        }

        val boardW = max(UnitsNm.mm(24.0), UnitsNm.snapToGrid(maxRight - gapNm + marginNm, snapStep))
        val boardH = max(UnitsNm.mm(20.0), UnitsNm.snapToGrid(curY - gapNm + marginNm, snapStep))
        val newOutline = BoardOutline.rectangle(0L, 0L, boardW, boardH)
        val prevPourMode = currentGroundPourMode(pcb)
        val hadStitch = hasGroundViaStitching(pcb)

        var updated = pcb.copy(
            boardOutline = newOutline,
            footprints = aligned,
            zones = pcb.zones.filterNot { isGroundZone(it) }
        )
        if (prevPourMode != GroundPourMode.OFF) {
            updated = applyGroundPourMode(updated, prevPourMode)
        }
        if (hadStitch) {
            updated = addGroundViaStitching(updated)
        }
        return updated
    }

    /**
     * Connectivity-driven compact footprint placement + rotation optimizer:
     * 1. Clusters components sharing signal nets via greedy adjacency ordering.
     * 2. Packs shelves tightly using real courtyard boxes + minimal routing channels.
     * 3. Optimizes pairwise ordering & 0°/90°/180°/270° rotations to minimize HPWL + planar net crossings!
     */
    fun compactPlaceFootprints(pcb: PcbDocument, extraMarginMm: Double = 0.0): PcbDocument {
        if (pcb.footprints.isEmpty()) return pcb
        val activeFps = pcb.footprints.filter { FootprintLibrary.findById(it.footprintId) != null }
        if (activeFps.isEmpty()) return pcb

        val allSmd = activeFps.all { FootprintLibrary.isSmdFootprint(it.footprintId) }
        val maxPadsOnAnyFp = activeFps.maxOfOrNull { fp ->
            FootprintLibrary.findById(fp.footprintId)?.pads?.size ?: 2
        } ?: 2
        val baseGapMm = when {
            maxPadsOnAnyFp >= 12 -> 6.8 + extraMarginMm * 0.6
            maxPadsOnAnyFp >= 8 -> 4.8 + extraMarginMm * 0.4
            allSmd -> 2.8
            else -> 3.4
        }
        val channelGapNm = UnitsNm.mm(baseGapMm)
        val marginNm = UnitsNm.mm((if (maxPadsOnAnyFp >= 12) 6.8 else if (allSmd) 5.2 else 6.2) + extraMarginMm)
        val cols = max(2, ceil(sqrt(activeFps.size.toDouble() * 1.25)).toInt())

        // Build signal adjacency weights between footprints (down-weight global VCC/GND rails so local stages group tightly)
        fun isRail(net: String): Boolean =
            net == "0" || net.equals("GND", true) || net.startsWith("VCC", true) || net.startsWith("+")

        val adj = HashMap<Pair<Int, Int>, Double>()
        for (i in activeFps.indices) {
            val netsI = activeFps[i].padNets.values.filter { it.isNotBlank() }.toSet()
            for (j in i + 1 until activeFps.size) {
                val netsJ = activeFps[j].padNets.values.filter { it.isNotBlank() }.toSet()
                var w = 0.0
                for (n in netsI.intersect(netsJ)) {
                    w += if (isRail(n)) 0.25 else 3.0
                }
                if (w > 0.0) {
                    adj[i to j] = w
                    adj[j to i] = w
                }
            }
        }

        // Greedy connectivity chain starting from the multi-pin hub (IC / Transistor)
        val remainingIdx = activeFps.indices.toMutableList()
        val orderedIdx = ArrayList<Int>(activeFps.size)
        val startHub = remainingIdx.maxByOrNull { idx ->
            activeFps[idx].padNets.size * 2.0 + remainingIdx.sumOf { other -> adj[idx to other] ?: 0.0 }
        } ?: 0
        orderedIdx.add(startHub)
        remainingIdx.remove(startHub)

        while (remainingIdx.isNotEmpty()) {
            val next = remainingIdx.maxByOrNull { cand ->
                orderedIdx.mapIndexed { pos, placed ->
                    val recency = 1.0 / (orderedIdx.size - pos).toDouble()
                    (adj[cand to placed] ?: 0.0) * (1.0 + recency)
                }.sum()
            } ?: remainingIdx.first()
            orderedIdx.add(next)
            remainingIdx.remove(next)
        }

        fun packOrder(order: List<Int>, rotations: IntArray): Pair<List<FootprintInstance>, BoardOutline> {
            val placed = ArrayList<FootprintInstance>(order.size)
            var curX = marginNm
            var curY = marginNm
            var rowH = 0L
            var maxRight = UnitsNm.mm(20.0)
            var col = 0

            // Pre-compute row heights so centers in each shelf row align cleanly
            val rows = order.chunked(cols)
            for (rowIndices in rows) {
                rowH = rowIndices.maxOf { idx ->
                    val fp = activeFps[idx]
                    val def = FootprintLibrary.findById(fp.footprintId)!!
                    val rot = rotations[idx]
                    val dummy = fp.copy(xNm = 0L, yNm = 0L, rotationDeciDeg = rot)
                    dummy.courtyardBoxNm(def).heightNm
                }
                curX = marginNm
                for (idx in rowIndices) {
                    val fp = activeFps[idx]
                    val def = FootprintLibrary.findById(fp.footprintId)!!
                    val rot = rotations[idx]
                    val dummy = fp.copy(xNm = 0L, yNm = 0L, rotationDeciDeg = rot)
                    val cBox = dummy.courtyardBoxNm(def)
                    val cw = cBox.widthNm
                    val cx = UnitsNm.snapToGrid(curX + cw / 2L, GRID_NM)
                    val cy = UnitsNm.snapToGrid(curY + rowH / 2L, GRID_NM)
                    placed.add(fp.copy(xNm = cx, yNm = cy, rotationDeciDeg = rot))
                    curX = cx + cw / 2L + channelGapNm
                    if (curX > maxRight) maxRight = curX
                }
                curY += rowH + channelGapNm
                col++
            }
            val boardW = max(UnitsNm.mm(22.0), UnitsNm.snapToGrid(maxRight - channelGapNm + marginNm, GRID_NM))
            val boardH = max(UnitsNm.mm(18.0), UnitsNm.snapToGrid(curY - channelGapNm + marginNm, GRID_NM))
            return placed to BoardOutline.rectangle(0L, 0L, boardW, boardH)
        }

        fun segmentsCrossStrictly(ax: Long, ay: Long, bx: Long, by: Long, cx: Long, cy: Long, dx: Long, dy: Long): Boolean {
            fun ccw(px: Long, py: Long, qx: Long, qy: Long, rx: Long, ry: Long): Int {
                val v = (qy - py).toDouble() * (rx - px).toDouble() - (qx - px).toDouble() * (ry - py).toDouble()
                return when {
                    v > 1e6 -> 1
                    v < -1e6 -> -1
                    else -> 0
                }
            }
            if ((ax == cx && ay == cy) || (ax == dx && ay == dy) || (bx == cx && by == cy) || (bx == dx && by == dy)) return false
            val d1 = ccw(ax, ay, bx, by, cx, cy)
            val d2 = ccw(ax, ay, bx, by, dx, dy)
            val d3 = ccw(cx, cy, dx, dy, ax, ay)
            val d4 = ccw(cx, cy, dx, dy, bx, by)
            return (d1 * d2 < 0) && (d3 * d4 < 0)
        }

        fun evaluateLayoutCost(fps: List<FootprintInstance>): Double {
            val pads = fps.flatMap { fp ->
                FootprintLibrary.findById(fp.footprintId)?.let { fp.resolvePads(it) } ?: emptyList()
            }.filter { it.netName.isNotBlank() }
            val byNet = pads.groupBy { it.netName }
            var hpwlMm = 0.0
            val mstEdges = ArrayList< LongArray >()

            for ((net, ps) in byNet) {
                if (ps.size < 2) continue
                val spanMm = UnitsNm.toMm(
                    (ps.maxOf { it.worldXNm } - ps.minOf { it.worldXNm }) +
                        (ps.maxOf { it.worldYNm } - ps.minOf { it.worldYNm })
                )
                hpwlMm += spanMm * (if (isRail(net)) 0.7 else 1.2)

                // Nearest-neighbor tree edges for crossing estimation
                val conn = ArrayList<ResolvedPad>(ps.size)
                val rem = ps.toMutableList()
                conn.add(rem.removeAt(0))
                while (rem.isNotEmpty()) {
                    var bA = conn[0]; var bB = rem[0]; var bD = Long.MAX_VALUE
                    for (a in conn) for (b in rem) {
                        val d = abs(a.worldXNm - b.worldXNm) + abs(a.worldYNm - b.worldYNm)
                        if (d < bD) { bD = d; bA = a; bB = b }
                    }
                    rem.remove(bB)
                    conn.add(bB)
                    mstEdges.add(longArrayOf(bA.worldXNm, bA.worldYNm, bB.worldXNm, bB.worldYNm))
                }
            }

            var crossings = 0
            for (i in mstEdges.indices) {
                val e1 = mstEdges[i]
                for (j in i + 1 until mstEdges.size) {
                    val e2 = mstEdges[j]
                    if (segmentsCrossStrictly(e1[0], e1[1], e1[2], e1[3], e2[0], e2[1], e2[2], e2[3])) {
                        crossings++
                    }
                }
            }
            return hpwlMm + crossings * 18.0
        }

        val bestOrder = orderedIdx.toMutableList()
        val bestRot = IntArray(activeFps.size) { idx ->
            // Prefer vertical orientation (900) for axial 2-pad passives when > 6 components so shelves stay compact & symmetric
            val id = activeFps[idx].footprintId
            if (activeFps.size >= 6 && id == "RES_AXIAL_0400") 900 else 0
        }
        var bestEval = evaluateLayoutCost(packOrder(bestOrder, bestRot).first)

        // Pass 1: Optimize pairwise swaps of component slots
        if (activeFps.size in 2..20) {
            for (pass in 0..1) {
                for (i in bestOrder.indices) {
                    for (j in i + 1 until bestOrder.size) {
                        val tmp = bestOrder[i]
                        bestOrder[i] = bestOrder[j]
                        bestOrder[j] = tmp
                        val c = evaluateLayoutCost(packOrder(bestOrder, bestRot).first)
                        if (c + 0.05 < bestEval) {
                            bestEval = c
                        } else {
                            val t2 = bestOrder[i]
                            bestOrder[i] = bestOrder[j]
                            bestOrder[j] = t2
                        }
                    }
                }
            }
            // Pass 2: Optimize individual 0°/90°/180°/270° rotations to untangle pad orientations
            for (pass in 0..1) {
                for (idx in activeFps.indices) {
                    val origRot = bestRot[idx]
                    var localBestRot = origRot
                    for (candRot in intArrayOf(0, 900, 1800, 2700)) {
                        if (candRot == localBestRot) continue
                        bestRot[idx] = candRot
                        val c = evaluateLayoutCost(packOrder(bestOrder, bestRot).first)
                        if (c + 0.05 < bestEval) {
                            bestEval = c
                            localBestRot = candRot
                        }
                    }
                    bestRot[idx] = localBestRot
                }
            }
        }

        val (packedFps, newOutline) = packOrder(bestOrder, bestRot)
        val byId = packedFps.associateBy { it.id }
        val finalFootprints = pcb.footprints.map { byId[it.id] ?: it }

        return pcb.copy(
            boardOutline = newOutline,
            footprints = finalFootprints,
            tracks = emptyList(),
            vias = emptyList(),
            zones = emptyList()
        )
    }

    fun executeCompactAutoRoute(
        pcb: PcbDocument,
        includeGndPour: Boolean = true,
        singleLayerOnly: Boolean = false,
        repackPlacement: Boolean = false,
        preserveExistingTracks: Boolean = false
    ): PcbDocument {
        if (!pcb.initialized || pcb.footprints.isEmpty()) return pcb

        var workingPcb = if (repackPlacement) {
            compactPlaceFootprints(pcb)
        } else if (preserveExistingTracks) {
            pcb
        } else {
            // Tighten board outline around current footprints without excessively bloating margins
            val fpBoxes = pcb.footprints.mapNotNull { fp ->
                FootprintLibrary.findById(fp.footprintId)?.let { fp.courtyardBoxNm(it) }
            }
            if (fpBoxes.isNotEmpty()) {
                val allSmd = pcb.footprints.all { FootprintLibrary.isSmdFootprint(it.footprintId) }
                val margin = UnitsNm.mm(if (allSmd) 5.2 else 6.5)
                val minX = min(0L, fpBoxes.minOf { it.minXNm } - margin)
                val minY = min(0L, fpBoxes.minOf { it.minYNm } - margin)
                val maxX = fpBoxes.maxOf { it.maxXNm } + margin
                val maxY = fpBoxes.maxOf { it.maxYNm } + margin
                val outline = BoardOutline.rectangle(
                    minX,
                    minY,
                    max(UnitsNm.mm(22.0), maxX - minX),
                    max(UnitsNm.mm(18.0), maxY - minY)
                )
                pcb.copy(boardOutline = outline)
            } else {
                pcb
            }
        }

        // In Single-Layer mode, disable B.Cu GND plane & vias completely (100% single-sided planar copper!)
        val effectiveGndPour = includeGndPour && !singleLayerOnly

        var bestResult = tryRouteBoardOnce(workingPcb, effectiveGndPour, singleLayerOnly, preserveExistingTracks)

        // If Single-Layer mode had a perimeter congestion miss on ultra-tight margin, expand outer perimeter ring slightly and retry
        if (singleLayerOnly && bestResult.second > 0) {
            val expandedPcb = if (repackPlacement) {
                compactPlaceFootprints(pcb, extraMarginMm = 2.6)
            } else {
                val b = workingPcb.boardOutline.boundsNm()
                val extra = UnitsNm.mm(2.8)
                workingPcb.copy(
                    boardOutline = BoardOutline.rectangle(
                        b.minXNm - extra,
                        b.minYNm - extra,
                        b.widthNm + extra * 2L,
                        b.heightNm + extra * 2L
                    )
                )
            }
            val retryRes = tryRouteBoardOnce(expandedPcb, effectiveGndPour = false, singleLayerOnly = true, preserveExistingTracks = preserveExistingTracks)
            if (retryRes.second < bestResult.second) {
                bestResult = retryRes
            }
        }

        return bestResult.first
    }

    /**
     * Attempts routing across multiple net-ordering strategies and returns (BestRoutedPcb, UnroutedConnectionsCount).
     */
    private fun tryRouteBoardOnce(
        pcb: PcbDocument,
        effectiveGndPour: Boolean,
        singleLayerOnly: Boolean,
        preserveExistingTracks: Boolean = false
    ): Pair<PcbDocument, Int> {
        val boardBounds = pcb.boardOutline.boundsNm()
        val allPads = pcb.footprints.flatMap { fp ->
            FootprintLibrary.findById(fp.footprintId)?.let { fp.resolvePads(it) } ?: emptyList()
        }
        val gndNet = allPads.map { it.netName }.firstOrNull { it == "0" }
            ?: allPads.map { it.netName }.firstOrNull { it.uppercase() == "GND" }

        val zones = if (effectiveGndPour && gndNet != null) {
            listOf(
                buildGroundZone(pcb.boardOutline, LayerId.B_CU, gndNet, ZoneFillStyle.SOLID),
                buildGroundZone(pcb.boardOutline, LayerId.F_CU, gndNet, ZoneFillStyle.SOLID)
            )
        } else {
            emptyList()
        }

        // Shrunk interior boxes of multi-pin ICs (4+ pads) to keep routes neatly outside IC bodies whenever possible
        val icBodyBoxes: List<BoxNm> = pcb.footprints.mapNotNull { fp ->
            val def = FootprintLibrary.findById(fp.footprintId) ?: return@mapNotNull null
            if (def.pads.size < 4) return@mapNotNull null
            val box = fp.courtyardBoxNm(def)
            val shrinkX = min(UnitsNm.mm(1.2), box.widthNm / 4L)
            val shrinkY = min(UnitsNm.mm(1.2), box.heightNm / 4L)
            BoxNm(
                box.minXNm + shrinkX,
                box.minYNm + shrinkY,
                box.maxXNm - shrinkX,
                box.maxYNm - shrinkY
            )
        }

        val unroutedNetsFilter: Set<String>? = if (preserveExistingTracks && pcb.tracks.isNotEmpty()) {
            PcbDrcEngine.analyze(pcb).ratsnest.map { it.netName }.toSet()
        } else {
            null
        }
        val lockedTracks = if (unroutedNetsFilter != null) {
            pcb.tracks.filterNot { it.netName in unroutedNetsFilter }
        } else {
            emptyList()
        }

        val padsByNet = allPads
            .filter { it.netName.isNotBlank() && !(effectiveGndPour && it.netName == gndNet) }
            .filter { unroutedNetsFilter == null || it.netName in unroutedNetsFilter }
            .groupBy { it.netName }
            .filter { it.value.size >= 2 }

        val rules = pcb.rules
        fun netSpan(ps: List<ResolvedPad>): Long =
            (ps.maxOf { it.worldXNm } - ps.minOf { it.worldXNm }) + (ps.maxOf { it.worldYNm } - ps.minOf { it.worldYNm })

        val baseShortFirst = padsByNet.entries.sortedBy { netSpan(it.value) }
        val powerFirst = padsByNet.entries.sortedWith(
            compareByDescending<Map.Entry<String, List<ResolvedPad>>> { rules.classForNet(it.key).name != "DEFAULT" }
                .thenBy { netSpan(it.value) }
        )
        val signalFirst = padsByNet.entries.sortedWith(
            compareBy<Map.Entry<String, List<ResolvedPad>>> { rules.classForNet(it.key).name != "DEFAULT" }
                .thenBy { netSpan(it.value) }
        )
        val longSignalFirst = padsByNet.entries.sortedWith(
            compareBy<Map.Entry<String, List<ResolvedPad>>> { rules.classForNet(it.key).name != "DEFAULT" }
                .thenByDescending { netSpan(it.value) }
        )

        val candidateOrders = when {
            preserveExistingTracks -> listOf(baseShortFirst, signalFirst)
            singleLayerOnly -> listOf(baseShortFirst, signalFirst, powerFirst)
            else -> listOf(powerFirst, baseShortFirst)
        }

        var bestPcb: PcbDocument? = null
        var bestMisses = Int.MAX_VALUE

        for (netOrder in candidateOrders) {
            val tracks = lockedTracks.toMutableList()
            val vias = mutableListOf<Via>()
            var nextId = if (lockedTracks.isEmpty()) 1 else (lockedTracks.size * 10 + 1000)
            var misses = 0

            // If 2-Layer GND pour is active on B.Cu, connect any SMD F.Cu-only GND pad via a clean stitching Via
            if (effectiveGndPour && gndNet != null) {
                val gndCls = rules.classForNet(gndNet)
                allPads.filter { it.netName == gndNet && LayerId.B_CU !in it.layers }.forEach { smdPad ->
                    val offsets = listOf(
                        UnitsNm.mm(1.6) to 0L,
                        -UnitsNm.mm(1.6) to 0L,
                        0L to UnitsNm.mm(1.6),
                        0L to -UnitsNm.mm(1.6)
                    )
                    val chosen = offsets.map { (ox, oy) -> (smdPad.worldXNm + ox) to (smdPad.worldYNm + oy) }
                        .firstOrNull { (vx, vy) ->
                            allPads.none { p ->
                                p.netName != gndNet &&
                                    PcbGeometry.distancePointToBoxNm(vx, vy, p.boundsNm()) < gndCls.viaDiameterNm / 2L + UnitsNm.mm(0.25)
                            }
                        } ?: ((smdPad.worldXNm + UnitsNm.mm(1.8)) to smdPad.worldYNm)
                    val via = Via("VIA_GND_${nextId++}", gndNet, chosen.first, chosen.second, gndCls.viaDiameterNm, gndCls.viaDrillNm)
                    vias.add(via)
                    tracks.add(
                        TrackSegment(
                            "TR_GND_${nextId++}",
                            gndNet,
                            LayerId.F_CU,
                            smdPad.worldXNm,
                            smdPad.worldYNm,
                            chosen.first,
                            chosen.second,
                            min(gndCls.trackWidthNm, UnitsNm.mm(0.65))
                        )
                    )
                }
            }

            fun isSegmentClean(
                x1: Long,
                y1: Long,
                x2: Long,
                y2: Long,
                layer: LayerId,
                netName: String,
                widthNm: Long
            ): Boolean {
                if (x1 == x2 && y1 == y2) return true
                val halfW = widthNm / 2L
                val segMinX = min(x1, x2)
                val segMaxX = max(x1, x2)
                val segMinY = min(y1, y2)
                val segMaxY = max(y1, y2)
                val edgeMargin = rules.minEdgeClearanceNm + halfW
                if (segMinX < boardBounds.minXNm + edgeMargin || segMaxX > boardBounds.maxXNm - edgeMargin ||
                    segMinY < boardBounds.minYNm + edgeMargin || segMaxY > boardBounds.maxYNm - edgeMargin
                ) {
                    return false
                }

                val netClr = max(rules.minClearanceNm, rules.classForNet(netName).clearanceNm)
                val maxPossibleRuleClr = netClr + halfW + UnitsNm.mm(1.8)

                for (pad in allPads) {
                    if (layer !in pad.layers || pad.netName == netName) continue
                    // Fast integer AABB reject before exact geometry
                    if (pad.worldXNm + maxPossibleRuleClr < segMinX || pad.worldXNm - maxPossibleRuleClr > segMaxX ||
                        pad.worldYNm + maxPossibleRuleClr < segMinY || pad.worldYNm - maxPossibleRuleClr > segMaxY
                    ) continue
                    val reqClr = max(netClr, rules.classForNet(pad.netName).clearanceNm) + halfW
                    if (pad.shape == PadShape.CIRCLE) {
                        val d = PcbGeometry.distancePointToSegmentNm(pad.worldXNm, pad.worldYNm, x1, y1, x2, y2)
                        if (d - pad.sizeXNm / 2L < reqClr) return false
                    } else {
                        if (PcbGeometry.distanceSegmentToBoxNm(x1, y1, x2, y2, pad.boundsNm()) < reqClr) return false
                    }
                }

                for (tr in tracks) {
                    if (tr.layer != layer || tr.netName == netName) continue
                    val reqClr = max(netClr, rules.classForNet(tr.netName).clearanceNm) + halfW + tr.widthNm / 2L
                    if (max(tr.startXNm, tr.endXNm) + reqClr < segMinX || min(tr.startXNm, tr.endXNm) - reqClr > segMaxX ||
                        max(tr.startYNm, tr.endYNm) + reqClr < segMinY || min(tr.startYNm, tr.endYNm) - reqClr > segMaxY
                    ) continue
                    val dist = PcbGeometry.distanceSegmentToSegmentNm(
                        x1, y1, x2, y2,
                        tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm
                    )
                    if (dist < reqClr) return false
                }

                for (v in vias) {
                    if (v.netName == netName) continue
                    val reqClr = max(netClr, rules.classForNet(v.netName).clearanceNm) + halfW + v.diameterNm / 2L
                    if (PcbGeometry.distancePointToSegmentNm(v.xNm, v.yNm, x1, y1, x2, y2) < reqClr) return false
                }
                return true
            }

            fun isViaClean(vx: Long, vy: Long, netName: String, viaDiaNm: Long): Boolean {
                val halfV = viaDiaNm / 2L
                val edgeMargin = rules.minEdgeClearanceNm + halfV
                if (vx < boardBounds.minXNm + edgeMargin || vx > boardBounds.maxXNm - edgeMargin ||
                    vy < boardBounds.minYNm + edgeMargin || vy > boardBounds.maxYNm - edgeMargin
                ) {
                    return false
                }
                val netClr = max(rules.minClearanceNm, rules.classForNet(netName).clearanceNm)
                for (pad in allPads) {
                    if (pad.netName == netName) continue
                    val reqClr = max(netClr, rules.classForNet(pad.netName).clearanceNm) + halfV
                    if (PcbGeometry.distancePointToBoxNm(vx, vy, pad.boundsNm()) < reqClr) return false
                }
                for (tr in tracks) {
                    if (tr.netName == netName) continue
                    val reqClr = max(netClr, rules.classForNet(tr.netName).clearanceNm) + halfV + tr.widthNm / 2L
                    if (PcbGeometry.distancePointToSegmentNm(vx, vy, tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm) < reqClr) {
                        return false
                    }
                }
                for (v in vias) {
                    if (v.netName == netName) continue
                    val reqClr = max(netClr, rules.classForNet(v.netName).clearanceNm) + halfV + v.diameterNm / 2L
                    if (PcbGeometry.distancePointToPointNm(vx, vy, v.xNm, v.yNm) < reqClr) return false
                }
                return true
            }

            fun direct45Candidates(a: PointNm, b: PointNm): List<List<PointNm>> {
                val dx = b.xNm - a.xNm
                val dy = b.yNm - a.yNm
                if (dx == 0L || dy == 0L) {
                    return listOf(listOf(a, b))
                }
                if (singleLayerOnly) {
                    if (abs(dx) == abs(dy)) return listOf(listOf(a, b))
                    val diag = min(abs(dx), abs(dy))
                    val knee1 = if (abs(dx) >= abs(dy)) {
                        PointNm(b.xNm - diag * dx.sign, a.yNm)
                    } else {
                        PointNm(a.xNm, b.yNm - diag * dy.sign)
                    }
                    val knee2 = if (abs(dx) >= abs(dy)) {
                        PointNm(a.xNm + diag * dx.sign, b.yNm)
                    } else {
                        PointNm(b.xNm, a.yNm + diag * dy.sign)
                    }
                    return listOf(listOf(a, knee1, b), listOf(a, knee2, b))
                }
                val ortho1 = listOf(a, PointNm(b.xNm, a.yNm), b)
                val ortho2 = listOf(a, PointNm(a.xNm, b.yNm), b)
                if (abs(dx) == abs(dy)) {
                    return listOf(ortho1, ortho2, listOf(a, b))
                }
                val diag = min(abs(dx), abs(dy))
                val knee1 = if (abs(dx) >= abs(dy)) {
                    PointNm(b.xNm - diag * dx.sign, a.yNm)
                } else {
                    PointNm(a.xNm, b.yNm - diag * dy.sign)
                }
                val knee2 = if (abs(dx) >= abs(dy)) {
                    PointNm(a.xNm + diag * dx.sign, b.yNm)
                } else {
                    PointNm(b.xNm, a.yNm + diag * dy.sign)
                }
                val cands = listOf(listOf(a, knee1, b), listOf(a, knee2, b), ortho1, ortho2)
                // Prefer candidates that do NOT slash straight through a multi-pin IC body interior
                fun crossesIcBody(poly: List<PointNm>): Boolean {
                    if (icBodyBoxes.isEmpty()) return false
                    for (k in 0 until poly.size - 1) {
                        val p1 = poly[k]; val p2 = poly[k + 1]
                        for (box in icBodyBoxes) {
                            if (PcbGeometry.distanceSegmentToBoxNm(p1.xNm, p1.yNm, p2.xNm, p2.yNm, box) == 0L) {
                                return true
                            }
                        }
                    }
                    return false
                }
                return cands.sortedBy { if (crossesIcBody(it)) 1 else 0 }
            }

            for ((netName, pads) in netOrder) {
                val netCls = rules.classForNet(netName)
                val primaryWidthNm = if (netCls.name == "DEFAULT") {
                    max(netCls.trackWidthNm, UnitsNm.mm(0.45))
                } else {
                    netCls.trackWidthNm
                }
                // Candidate widths: prefer full Power/GND width (1.15mm/1.40mm), with clean 0.45mm fallback for fine-pitch SMD pads!
                val candidateWidths = if (primaryWidthNm > UnitsNm.mm(0.50)) {
                    listOf(primaryWidthNm, UnitsNm.mm(0.55), UnitsNm.mm(0.35))
                } else {
                    listOf(primaryWidthNm, UnitsNm.mm(0.32))
                }

                val connected = mutableListOf(pads.first())
                val remaining = pads.drop(1).toMutableList()

                while (remaining.isNotEmpty()) {
                    var bestA = connected.first()
                    var bestB = remaining.first()
                    var bestDist = Long.MAX_VALUE
                    for (ca in connected) {
                        for (rb in remaining) {
                            val d = PcbGeometry.distancePointToPointNm(ca.worldXNm, ca.worldYNm, rb.worldXNm, rb.worldYNm)
                            if (d < bestDist) {
                                bestDist = d
                                bestA = ca
                                bestB = rb
                            }
                        }
                    }
                    remaining.remove(bestB)
                    connected.add(bestB)

                    val ptA = PointNm(bestA.worldXNm, bestA.worldYNm)
                    val ptB = PointNm(bestB.worldXNm, bestB.worldYNm)

                    var connectionDone = false

                    for (wNm in candidateWidths) {
                        if (connectionDone) break

                        // Stage 1: Direct 45° chamfered route on F.Cu (or B.Cu when 2-layer allowed)
                        val directLayers = buildList {
                            if (LayerId.F_CU in bestA.layers && LayerId.F_CU in bestB.layers) add(LayerId.F_CU)
                            if (!singleLayerOnly && LayerId.B_CU in bestA.layers && LayerId.B_CU in bestB.layers) add(LayerId.B_CU)
                        }
                        for (lyr in directLayers) {
                            if (connectionDone) break
                            for (poly in direct45Candidates(ptA, ptB)) {
                                // Skip ugly diagonal slashes straight through an IC body on Pass 1 so A* routes cleanly around pins
                                val slashesIc = icBodyBoxes.any { box ->
                                    (0 until poly.size - 1).any { k ->
                                        PcbGeometry.distanceSegmentToBoxNm(
                                            poly[k].xNm, poly[k].yNm, poly[k + 1].xNm, poly[k + 1].yNm, box
                                        ) == 0L
                                    }
                                }
                                if (slashesIc && !singleLayerOnly) continue
                                val ok = (0 until poly.size - 1).all { k ->
                                    isSegmentClean(poly[k].xNm, poly[k].yNm, poly[k + 1].xNm, poly[k + 1].yNm, lyr, netName, wNm)
                                }
                                if (ok) {
                                    for (k in 0 until poly.size - 1) {
                                        if (poly[k] != poly[k + 1]) {
                                            tracks.add(
                                                TrackSegment(
                                                    id = "TR_AUTO_${nextId++}",
                                                    netName = netName,
                                                    layer = lyr,
                                                    startXNm = poly[k].xNm,
                                                    startYNm = poly[k].yNm,
                                                    endXNm = poly[k + 1].xNm,
                                                    endYNm = poly[k + 1].yNm,
                                                    widthNm = wNm
                                                )
                                            )
                                        }
                                    }
                                    connectionDone = true
                                    break
                                }
                            }
                        }
                        if (connectionDone) break

                        // Stage 2: Fine-grid (0.635mm) Octilinear A* (Planar F.Cu-only when singleLayerOnly = true!)
                        val astarResult = routeOctilinearAStar(
                            padA = bestA,
                            padB = bestB,
                            netName = netName,
                            widthNm = wNm,
                            viaDiaNm = netCls.viaDiameterNm,
                            viaDrillNm = netCls.viaDrillNm,
                            boardBounds = boardBounds,
                            singleLayerOnly = singleLayerOnly,
                            icBodyBoxes = icBodyBoxes,
                            isSegmentClean = ::isSegmentClean,
                            isViaClean = ::isViaClean,
                            nextIdProvider = { nextId++ }
                        )
                        if (astarResult != null) {
                            tracks.addAll(astarResult.first)
                            vias.addAll(astarResult.second)
                            connectionDone = true
                        }
                    }

                    if (!connectionDone) {
                        misses++
                    }
                }
            }

            val routedRaw = pcb.copy(
                zones = zones,
                tracks = tracks,
                vias = vias
            )
            val candidatePcb = if (effectiveGndPour && gndNet != null) {
                addGroundViaStitching(routedRaw, spacingMm = 6.0)
            } else {
                routedRaw
            }
            if (misses < bestMisses) {
                bestMisses = misses
                bestPcb = candidatePcb
                if (misses == 0) break
            }
        }

        return (bestPcb ?: pcb) to bestMisses
    }

    private data class Node3D(val gx: Int, val gy: Int, val lyr: Int)

    private data class SearchEntry(
        val node: Node3D,
        val g: Double,
        val f: Double,
        val dx: Int,
        val dy: Int
    ) : Comparable<SearchEntry> {
        override fun compareTo(other: SearchEntry): Int = f.compareTo(other.f)
    }

    private fun routeOctilinearAStar(
        padA: ResolvedPad,
        padB: ResolvedPad,
        netName: String,
        widthNm: Long,
        viaDiaNm: Long,
        viaDrillNm: Long,
        boardBounds: BoxNm,
        singleLayerOnly: Boolean,
        icBodyBoxes: List<BoxNm> = emptyList(),
        isSegmentClean: (Long, Long, Long, Long, LayerId, String, Long) -> Boolean,
        isViaClean: (Long, Long, String, Long) -> Boolean,
        nextIdProvider: () -> Int
    ): Pair<List<TrackSegment>, List<Via>>? {
        val originX = boardBounds.minXNm
        val originY = boardBounds.minYNm
        val maxGx = max(3, ((boardBounds.widthNm) / GRID_NM).toInt())
        val maxGy = max(3, ((boardBounds.heightNm) / GRID_NM).toInt())

        fun toWorldX(gx: Int): Long = originX + gx * GRID_NM
        fun toWorldY(gy: Int): Long = originY + gy * GRID_NM
        fun toGridX(xNm: Long): Int = ((xNm - originX).toDouble() / GRID_NM.toDouble()).roundToLong().toInt().coerceIn(1, maxGx - 1)
        fun toGridY(yNm: Long): Int = ((yNm - originY).toDouble() / GRID_NM.toDouble()).roundToLong().toInt().coerceIn(1, maxGy - 1)
        fun layerOf(idx: Int): LayerId = if (idx == 0) LayerId.F_CU else LayerId.B_CU

        val sgx = toGridX(padA.worldXNm)
        val sgy = toGridY(padA.worldYNm)
        val ggx = toGridX(padB.worldXNm)
        val ggy = toGridY(padB.worldYNm)

        fun octileH(x1: Int, y1: Int, x2: Int, y2: Int): Double {
            val dx = abs(x2 - x1).toDouble()
            val dy = abs(y2 - y1).toDouble()
            return max(dx, dy) + 0.41421356 * min(dx, dy)
        }

        val open = PriorityQueue<SearchEntry>()
        val gScore = HashMap<Node3D, Double>()
        val cameFrom = HashMap<Node3D, Node3D>()
        val closed = HashSet<Node3D>()

        val maxLayerIdx = if (singleLayerOnly) 0 else 1
        // Seed start from exact pad grid or 1-step adjacent grid cells (for off-grid fine-pitch SMD pads like SOT-23 / SOIC)
        val seedOffsets = listOf(0 to 0, 1 to 0, -1 to 0, 0 to 1, 0 to -1)
        for (lIdx in 0..maxLayerIdx) {
            val lyr = layerOf(lIdx)
            if (lyr !in padA.layers) continue
            for ((ox, oy) in seedOffsets) {
                val gx = (sgx + ox).coerceIn(1, maxGx - 1)
                val gy = (sgy + oy).coerceIn(1, maxGy - 1)
                val wx = toWorldX(gx); val wy = toWorldY(gy)
                if (!isSegmentClean(padA.worldXNm, padA.worldYNm, wx, wy, lyr, netName, widthNm)) continue
                val startNode = Node3D(gx, gy, lIdx)
                val initCost = (if (lIdx == 0) 0.0 else 0.8) + (if (ox == 0 && oy == 0) 0.0 else 0.5)
                if (initCost < (gScore[startNode] ?: Double.MAX_VALUE)) {
                    gScore[startNode] = initCost
                    open.add(SearchEntry(startNode, initCost, initCost + octileH(gx, gy, ggx, ggy), 0, 0))
                }
            }
        }

        val dirs8 = listOf(
            1 to 0, -1 to 0, 0 to 1, 0 to -1,
            1 to 1, 1 to -1, -1 to 1, -1 to -1
        )

        var steps = 0
        var goalReached: Node3D? = null

        while (open.isNotEmpty() && steps < MAX_ASTAR_STEPS) {
            val cur = open.poll() ?: break
            val cn = cur.node
            if (!closed.add(cn)) continue
            steps++

            if (abs(cn.gx - ggx) <= 1 && abs(cn.gy - ggy) <= 1) {
                val endLyr = layerOf(cn.lyr)
                if (endLyr in padB.layers &&
                    isSegmentClean(toWorldX(cn.gx), toWorldY(cn.gy), padB.worldXNm, padB.worldYNm, endLyr, netName, widthNm)
                ) {
                    goalReached = cn
                    break
                }
            }

            val cwx = toWorldX(cn.gx)
            val cwy = toWorldY(cn.gy)
            val cLayer = layerOf(cn.lyr)

            for ((dx, dy) in dirs8) {
                val nx = cn.gx + dx
                val ny = cn.gy + dy
                if (nx < 1 || nx >= maxGx || ny < 1 || ny >= maxGy) continue
                val nextNode = Node3D(nx, ny, cn.lyr)
                if (nextNode in closed) continue

                val nwx = toWorldX(nx)
                val nwy = toWorldY(ny)
                if (!isSegmentClean(cwx, cwy, nwx, nwy, cLayer, netName, widthNm)) continue

                val baseMove = if (dx != 0 && dy != 0) 1.41421356 else 1.0
                val turnPen = if ((cur.dx != 0 || cur.dy != 0) && (cur.dx != dx || cur.dy != dy)) 0.25 else 0.0
                val bCuPen = if (cn.lyr == 1) 0.12 else 0.0
                val icPen = if (!singleLayerOnly && icBodyBoxes.any { it.contains(PointNm(nwx, nwy)) }) 2.4 else 0.0
                val tentative = cur.g + baseMove + turnPen + bCuPen + icPen
                if (tentative < (gScore[nextNode] ?: Double.MAX_VALUE)) {
                    cameFrom[nextNode] = cn
                    gScore[nextNode] = tentative
                    open.add(SearchEntry(nextNode, tentative, tentative + octileH(nx, ny, ggx, ggy), dx, dy))
                }
            }

            // Via transition ONLY allowed when singleLayerOnly == false!
            if (!singleLayerOnly) {
                val otherLyr = 1 - cn.lyr
                val viaNode = Node3D(cn.gx, cn.gy, otherLyr)
                if (viaNode !in closed && isViaClean(cwx, cwy, netName, viaDiaNm)) {
                    val tentative = cur.g + 9.0 // Prefer staying on 1 layer unless truly blocked
                    if (tentative < (gScore[viaNode] ?: Double.MAX_VALUE)) {
                        cameFrom[viaNode] = cn
                        gScore[viaNode] = tentative
                        open.add(SearchEntry(viaNode, tentative, tentative + octileH(cn.gx, cn.gy, ggx, ggy), 0, 0))
                    }
                }
            }
        }

        val endNode = goalReached ?: return null

        val chain = ArrayList<Node3D>()
        var ptr: Node3D? = endNode
        while (ptr != null) {
            chain.add(ptr)
            ptr = cameFrom[ptr]
        }
        chain.reverse()

        val outTracks = ArrayList<TrackSegment>()
        val outVias = ArrayList<Via>()

        val firstN = chain.first()
        val fwx = toWorldX(firstN.gx); val fwy = toWorldY(firstN.gy)
        if (padA.worldXNm != fwx || padA.worldYNm != fwy) {
            outTracks.add(TrackSegment("TR_AUTO_${nextIdProvider()}", netName, layerOf(firstN.lyr), padA.worldXNm, padA.worldYNm, fwx, fwy, widthNm))
        }

        var runStartX = fwx
        var runStartY = fwy
        var runLayer = firstN.lyr
        var prevX = fwx
        var prevY = fwy

        for (i in 1 until chain.size) {
            val n = chain[i]
            val wx = toWorldX(n.gx)
            val wy = toWorldY(n.gy)
            if (n.lyr != runLayer) {
                if (runStartX != prevX || runStartY != prevY) {
                    outTracks.add(TrackSegment("TR_AUTO_${nextIdProvider()}", netName, layerOf(runLayer), runStartX, runStartY, prevX, prevY, widthNm))
                }
                outVias.add(Via("VIA_AUTO_${nextIdProvider()}", netName, prevX, prevY, viaDiaNm, viaDrillNm))
                runLayer = n.lyr
                runStartX = wx
                runStartY = wy
            } else {
                val dx1 = prevX - runStartX
                val dy1 = prevY - runStartY
                val dx2 = wx - prevX
                val dy2 = wy - prevY
                val collinear = (dx1 == 0L && dy1 == 0L) || (dx1 * dy2 == dy1 * dx2 && (dx1 * dx2 >= 0L && dy1 * dy2 >= 0L))
                if (!collinear) {
                    outTracks.add(TrackSegment("TR_AUTO_${nextIdProvider()}", netName, layerOf(runLayer), runStartX, runStartY, prevX, prevY, widthNm))
                    runStartX = prevX
                    runStartY = prevY
                }
            }
            prevX = wx
            prevY = wy
        }

        if (runStartX != prevX || runStartY != prevY) {
            outTracks.add(TrackSegment("TR_AUTO_${nextIdProvider()}", netName, layerOf(runLayer), runStartX, runStartY, prevX, prevY, widthNm))
        }

        val lastN = chain.last()
        if (prevX != padB.worldXNm || prevY != padB.worldYNm) {
            outTracks.add(TrackSegment("TR_AUTO_${nextIdProvider()}", netName, layerOf(lastN.lyr), prevX, prevY, padB.worldXNm, padB.worldYNm, widthNm))
        }

        return outTracks to outVias
    }
}
