package com.nexpcb.pro.domain.usecase

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import kotlin.math.max
import kotlin.math.min

data class RatsnestAirwire(
    val netName: String,
    val fromAddress: String,
    val toAddress: String,
    val fromXNm: Long,
    val fromYNm: Long,
    val toXNm: Long,
    val toYNm: Long
)

data class PcbDrcReport(
    val markers: List<DrcMarker>,
    val ratsnest: List<RatsnestAirwire>
) {
    val errorCount: Int get() = markers.count { it.severity == DrcSeverity.ERROR }
    val warningCount: Int get() = markers.count { it.severity == DrcSeverity.WARNING }
    val infoCount: Int get() = markers.count { it.severity == DrcSeverity.INFO }
    val hasBlockingErrors: Boolean get() = errorCount > 0
}

/**
 * Full Geometric PCB Design Rule Checker & Physical Copper Connectivity / Ratsnest Solver.
 * Implements all 9 required rules in exact nanometre (Long) arithmetic:
 * 1. UNCONNECTED_NET (open ratsnest islands)
 * 2. SHORT_CIRCUIT (copper overlap between different nets)
 * 3. CLEARANCE (copper-to-copper spacing < rule / net-class clearance)
 * 4. TRACK_WIDTH (width < minTrackWidthNm or net-class width)
 * 5. VIA_GEOMETRY (drill, diameter, annular ring)
 * 6. BOARD_EDGE_CLEARANCE (copper outside or too close to Edge.Cuts)
 * 7. COURTYARD_OVERLAP (same-side footprint courtyard collision)
 * 8. SILK_OVER_PAD (silkscreen line/text overlapping exposed solder-masked pad)
 * 9. DANGLING_TRACK & INVALID_GEOMETRY
 */
object PcbDrcEngine {

    private sealed class CopperPrim {
        abstract val uid: String
        abstract val entityId: String
        abstract val netName: String
        abstract val layers: Set<LayerId>
        abstract val centerXNm: Long
        abstract val centerYNm: Long

        data class PadPrim(val pad: ResolvedPad) : CopperPrim() {
            override val uid = "PAD:${pad.footprintInstanceId}:${pad.padNumber}"
            override val entityId = "${pad.refDes}.${pad.padNumber}"
            override val netName = pad.netName
            override val layers = pad.layers.filter { it.isCopper }.toSet()
            override val centerXNm = pad.worldXNm
            override val centerYNm = pad.worldYNm
        }

        data class TrackPrim(val track: TrackSegment) : CopperPrim() {
            override val uid = "TRK:${track.id}"
            override val entityId = track.id
            override val netName = track.netName
            override val layers = setOf(track.layer)
            override val centerXNm = (track.startXNm + track.endXNm) / 2L
            override val centerYNm = (track.startYNm + track.endYNm) / 2L
        }

        data class ViaPrim(val via: Via) : CopperPrim() {
            override val uid = "VIA:${via.id}"
            override val entityId = via.id
            override val netName = via.netName
            override val layers = setOf(via.startLayer, via.endLayer)
            override val centerXNm = via.xNm
            override val centerYNm = via.yNm
        }
    }

    /**
     * Edge-to-edge copper gap in nm between two CopperPrims (<= 0 means touching/overlapping).
     */
    private fun copperGapNm(a: CopperPrim, b: CopperPrim): Long {
        return when (a) {
            is CopperPrim.ViaPrim -> when (b) {
                is CopperPrim.ViaPrim -> {
                    val d = PcbGeometry.distancePointToPointNm(a.via.xNm, a.via.yNm, b.via.xNm, b.via.yNm)
                    d - (a.via.diameterNm / 2L + b.via.diameterNm / 2L)
                }
                is CopperPrim.TrackPrim -> {
                    val d = PcbGeometry.distancePointToSegmentNm(
                        a.via.xNm, a.via.yNm,
                        b.track.startXNm, b.track.startYNm, b.track.endXNm, b.track.endYNm
                    )
                    d - (a.via.diameterNm / 2L + b.track.widthNm / 2L)
                }
                is CopperPrim.PadPrim -> padToCircleGapNm(b.pad, a.via.xNm, a.via.yNm, a.via.diameterNm / 2L)
            }
            is CopperPrim.TrackPrim -> when (b) {
                is CopperPrim.ViaPrim -> copperGapNm(b, a)
                is CopperPrim.TrackPrim -> {
                    val d = PcbGeometry.distanceSegmentToSegmentNm(
                        a.track.startXNm, a.track.startYNm, a.track.endXNm, a.track.endYNm,
                        b.track.startXNm, b.track.startYNm, b.track.endXNm, b.track.endYNm
                    )
                    d - (a.track.widthNm / 2L + b.track.widthNm / 2L)
                }
                is CopperPrim.PadPrim -> padToTrackGapNm(b.pad, a.track)
            }
            is CopperPrim.PadPrim -> when (b) {
                is CopperPrim.ViaPrim -> copperGapNm(b, a)
                is CopperPrim.TrackPrim -> copperGapNm(b, a)
                is CopperPrim.PadPrim -> padToPadGapNm(a.pad, b.pad)
            }
        }
    }

    private fun padToCircleGapNm(pad: ResolvedPad, cx: Long, cy: Long, r: Long): Long {
        return if (pad.shape == PadShape.CIRCLE) {
            val d = PcbGeometry.distancePointToPointNm(pad.worldXNm, pad.worldYNm, cx, cy)
            d - (pad.sizeXNm / 2L + r)
        } else {
            val box = pad.boundsNm()
            if (box.contains(PointNm(cx, cy))) -r
            else PcbGeometry.distancePointToBoxNm(cx, cy, box) - r
        }
    }

    private fun padToTrackGapNm(pad: ResolvedPad, tr: TrackSegment): Long {
        val halfW = tr.widthNm / 2L
        return if (pad.shape == PadShape.CIRCLE) {
            val d = PcbGeometry.distancePointToSegmentNm(
                pad.worldXNm, pad.worldYNm,
                tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm
            )
            d - (pad.sizeXNm / 2L + halfW)
        } else {
            val d = PcbGeometry.distanceSegmentToBoxNm(
                tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm,
                pad.boundsNm()
            )
            d - halfW
        }
    }

    private fun padToPadGapNm(a: ResolvedPad, b: ResolvedPad): Long {
        if (a.shape == PadShape.CIRCLE && b.shape == PadShape.CIRCLE) {
            val d = PcbGeometry.distancePointToPointNm(a.worldXNm, a.worldYNm, b.worldXNm, b.worldYNm)
            return d - (a.sizeXNm / 2L + b.sizeXNm / 2L)
        }
        if (a.shape == PadShape.CIRCLE) {
            return padToCircleGapNm(b, a.worldXNm, a.worldYNm, a.sizeXNm / 2L)
        }
        if (b.shape == PadShape.CIRCLE) {
            return padToCircleGapNm(a, b.worldXNm, b.worldYNm, b.sizeXNm / 2L)
        }
        return PcbGeometry.distanceBoxToBoxNm(a.boundsNm(), b.boundsNm())
    }

    fun analyze(pcb: PcbDocument): PcbDrcReport {
        val markers = mutableListOf<DrcMarker>()
        val rules = pcb.rules

        // 0. Validate board outline geometry
        val outlineBounds = pcb.boardOutline.boundsNm()
        val outerLines = pcb.boardOutline.primitives.filterIsInstance<OutlinePrimitive.Line>().filter { !it.isCutout }
        if (pcb.boardOutline.primitives.isEmpty() || outlineBounds.widthNm <= 0L || outlineBounds.heightNm <= 0L) {
            markers.add(
                DrcMarker(
                    id = "DRC_OUTLINE_INVALID",
                    ruleCode = DrcRuleCode.INVALID_GEOMETRY,
                    severity = DrcSeverity.ERROR,
                    message = "Board outline (Edge.Cuts) is empty or has zero area.",
                    xNm = 0L,
                    yNm = 0L,
                    layer = LayerId.EDGE_CUTS
                )
            )
        }

        // Resolve all pads & courtyards
        val resolvedPads = mutableListOf<ResolvedPad>()
        val fpDefs = mutableMapOf<String, FootprintDefinition>()
        pcb.footprints.forEach { fp ->
            val def = FootprintLibrary.findById(fp.footprintId)
            if (def == null) {
                markers.add(
                    DrcMarker(
                        id = "DRC_MISSING_FP_${fp.id}",
                        ruleCode = DrcRuleCode.INVALID_GEOMETRY,
                        severity = DrcSeverity.ERROR,
                        message = "Footprint '${fp.footprintId}' for ${fp.refDes} not found in library.",
                        xNm = fp.xNm,
                        yNm = fp.yNm
                    )
                )
            } else {
                fpDefs[fp.id] = def
                resolvedPads.addAll(fp.resolvePads(def))
            }
        }

        // Build copper primitive list
        val copperPrims = mutableListOf<CopperPrim>()
        resolvedPads.filter { it.type != PadType.NPTH }.forEach { copperPrims.add(CopperPrim.PadPrim(it)) }

        // Check Track Width & Invalid Zero-Length Tracks
        pcb.tracks.forEach { tr ->
            val len = PcbGeometry.distancePointToPointNm(tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm)
            if (len == 0L || tr.widthNm <= 0L) {
                markers.add(
                    DrcMarker(
                        id = "DRC_ZERO_TRK_${tr.id}",
                        ruleCode = DrcRuleCode.INVALID_GEOMETRY,
                        severity = DrcSeverity.ERROR,
                        message = "Track ${tr.id} has zero length or non-positive width.",
                        xNm = tr.startXNm,
                        yNm = tr.startYNm,
                        layer = tr.layer,
                        entityIds = listOf(tr.id)
                    )
                )
                return@forEach
            }
            copperPrims.add(CopperPrim.TrackPrim(tr))

            if (tr.widthNm < rules.minTrackWidthNm) {
                markers.add(
                    DrcMarker(
                        id = "DRC_TW_MIN_${tr.id}",
                        ruleCode = DrcRuleCode.TRACK_WIDTH,
                        severity = DrcSeverity.ERROR,
                        message = "Track ${tr.id} width (${fmtMm(tr.widthNm)}mm) < min rule (${fmtMm(rules.minTrackWidthNm)}mm).",
                        xNm = (tr.startXNm + tr.endXNm) / 2L,
                        yNm = (tr.startYNm + tr.endYNm) / 2L,
                        layer = tr.layer,
                        entityIds = listOf(tr.id)
                    )
                )
            } else {
                val netClass = rules.classForNet(tr.netName)
                if (tr.netName.isNotBlank() && tr.widthNm < netClass.trackWidthNm) {
                    markers.add(
                        DrcMarker(
                            id = "DRC_TW_CLS_${tr.id}",
                            ruleCode = DrcRuleCode.TRACK_WIDTH,
                            severity = DrcSeverity.WARNING,
                            message = "Track ${tr.id} on '${tr.netName}' (${fmtMm(tr.widthNm)}mm) narrower than ${netClass.name} class (${fmtMm(netClass.trackWidthNm)}mm).",
                            xNm = (tr.startXNm + tr.endXNm) / 2L,
                            yNm = (tr.startYNm + tr.endYNm) / 2L,
                            layer = tr.layer,
                            entityIds = listOf(tr.id)
                        )
                    )
                }
            }
        }

        // Check Via Geometry
        pcb.vias.forEach { via ->
            copperPrims.add(CopperPrim.ViaPrim(via))
            val annular = (via.diameterNm - via.drillNm) / 2L
            if (via.drillNm <= 0L || via.diameterNm <= via.drillNm ||
                via.drillNm < rules.minViaDrillNm ||
                via.diameterNm < rules.minViaDiameterNm ||
                annular < rules.minAnnularRingNm
            ) {
                markers.add(
                    DrcMarker(
                        id = "DRC_VIA_${via.id}",
                        ruleCode = DrcRuleCode.VIA_GEOMETRY,
                        severity = DrcSeverity.ERROR,
                        message = "Via ${via.id} invalid geometry (dia=${fmtMm(via.diameterNm)}mm, drill=${fmtMm(via.drillNm)}mm, ring=${fmtMm(annular)}mm).",
                        xNm = via.xNm,
                        yNm = via.yNm,
                        entityIds = listOf(via.id)
                    )
                )
            }
        }

        // Physical Connectivity Union-Find + Short & Clearance Pairwise Check
        val parent = HashMap<String, String>()
        fun find(k: String): String {
            val p = parent.getOrPut(k) { k }
            if (p == k) return k
            val r = find(p)
            parent[k] = r
            return r
        }
        fun union(a: String, b: String) {
            val ra = find(a); val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }
        copperPrims.forEach { parent[it.uid] = it.uid }

        // CopperZone continuity: all same-net pads/vias/tracks inside a CopperZone on its layer are connected via the plane
        pcb.zones.filter { it.netName.isNotBlank() && it.outlineVerticesNm.size >= 3 }.forEach { zone ->
            val zMinX = zone.outlineVerticesNm.minOf { it.xNm }
            val zMaxX = zone.outlineVerticesNm.maxOf { it.xNm }
            val zMinY = zone.outlineVerticesNm.minOf { it.yNm }
            val zMaxY = zone.outlineVerticesNm.maxOf { it.yNm }
            val zoneBox = BoxNm(zMinX, zMinY, zMaxX, zMaxY)
            val connectedInZone = copperPrims.filter { prim ->
                zone.layer in prim.layers &&
                    prim.netName == zone.netName &&
                    zoneBox.contains(PointNm(prim.centerXNm, prim.centerYNm))
            }
            for (k in 1 until connectedInZone.size) {
                union(connectedInZone[0].uid, connectedInZone[k].uid)
            }
        }

        // Touch tolerance for physical continuity (1 um = 1_000 nm)
        val touchTolNm = 1_000L

        for (i in 0 until copperPrims.size) {
            val a = copperPrims[i]
            for (j in i + 1 until copperPrims.size) {
                val b = copperPrims[j]
                // Ignore two pads of the same footprint unless they have different nets
                val sharedLayers = a.layers.intersect(b.layers)
                if (sharedLayers.isEmpty()) continue

                val gap = copperGapNm(a, b)
                val sameNet = a.netName.isNotBlank() && a.netName == b.netName
                val sameFootprintPads = (a is CopperPrim.PadPrim && b is CopperPrim.PadPrim &&
                    a.pad.footprintInstanceId == b.pad.footprintInstanceId)

                if (sameNet) {
                    if (gap <= touchTolNm) {
                        union(a.uid, b.uid)
                    }
                } else if (a.netName.isNotBlank() || b.netName.isNotBlank()) {
                    val reqClearance = max(
                        rules.minClearanceNm,
                        max(rules.classForNet(a.netName).clearanceNm, rules.classForNet(b.netName).clearanceNm)
                    )
                    val layer = sharedLayers.first()
                    val mx = (a.centerXNm + b.centerXNm) / 2L
                    val my = (a.centerYNm + b.centerYNm) / 2L

                    if (gap <= 0L) {
                        markers.add(
                            DrcMarker(
                                id = "DRC_SHORT_${a.entityId}_${b.entityId}",
                                ruleCode = DrcRuleCode.SHORT_CIRCUIT,
                                severity = DrcSeverity.ERROR,
                                message = "Short circuit between ${a.entityId} ('${a.netName}') and ${b.entityId} ('${b.netName}') on ${layer.canonicalName}.",
                                xNm = mx,
                                yNm = my,
                                layer = layer,
                                entityIds = listOf(a.entityId, b.entityId)
                            )
                        )
                    } else if (!sameFootprintPads && gap < reqClearance) {
                        markers.add(
                            DrcMarker(
                                id = "DRC_CLR_${a.entityId}_${b.entityId}",
                                ruleCode = DrcRuleCode.CLEARANCE,
                                severity = DrcSeverity.ERROR,
                                message = "Clearance violation (${fmtMm(gap)}mm < ${fmtMm(reqClearance)}mm) between ${a.entityId} and ${b.entityId} on ${layer.canonicalName}.",
                                xNm = mx,
                                yNm = my,
                                layer = layer,
                                entityIds = listOf(a.entityId, b.entityId)
                            )
                        )
                    }
                }
            }
        }

        // Rule 1: Compute Ratsnest & UNCONNECTED_NET markers
        val padsByNet = copperPrims.filterIsInstance<CopperPrim.PadPrim>()
            .filter { it.netName.isNotBlank() }
            .groupBy { it.netName }

        val ratsnest = mutableListOf<RatsnestAirwire>()
        for ((netName, netPads) in padsByNet) {
            if (netPads.size < 2) continue
            val islands = netPads.groupBy { find(it.uid) }.values.toList()
            if (islands.size <= 1) continue

            // Prim's MST over disconnected copper islands
            val connectedIslands = mutableSetOf(0)
            while (connectedIslands.size < islands.size) {
                var bestDist = Long.MAX_VALUE
                var bestFrom: ResolvedPad? = null
                var bestTo: ResolvedPad? = null
                var bestIslandIdx = -1

                for (ci in connectedIslands) {
                    for ( candIdx in islands.indices) {
                        if (candIdx in connectedIslands) continue
                        for (pFrom in islands[ci]) {
                            for (pTo in islands[candIdx]) {
                                val d = PcbGeometry.distancePointToPointNm(
                                    pFrom.pad.worldXNm, pFrom.pad.worldYNm,
                                    pTo.pad.worldXNm, pTo.pad.worldYNm
                                )
                                if (d < bestDist) {
                                    bestDist = d
                                    bestFrom = pFrom.pad
                                    bestTo = pTo.pad
                                    bestIslandIdx = candIdx
                                }
                            }
                        }
                    }
                }
                if (bestFrom != null && bestTo != null && bestIslandIdx >= 0) {
                    connectedIslands.add(bestIslandIdx)
                    val air = RatsnestAirwire(
                        netName = netName,
                        fromAddress = bestFrom.address,
                        toAddress = bestTo.address,
                        fromXNm = bestFrom.worldXNm,
                        fromYNm = bestFrom.worldYNm,
                        toXNm = bestTo.worldXNm,
                        toYNm = bestTo.worldYNm
                    )
                    ratsnest.add(air)
                    markers.add(
                        DrcMarker(
                            id = "DRC_OPEN_${netName}_${bestFrom.address}_${bestTo.address}",
                            ruleCode = DrcRuleCode.UNCONNECTED_NET,
                            severity = DrcSeverity.ERROR,
                            message = "Unconnected net '$netName' between ${bestFrom.address} and ${bestTo.address}.",
                            xNm = (bestFrom.worldXNm + bestTo.worldXNm) / 2L,
                            yNm = (bestFrom.worldYNm + bestTo.worldYNm) / 2L,
                            entityIds = listOf(bestFrom.address, bestTo.address)
                        )
                    )
                } else {
                    break
                }
            }
        }

        // Rule 6: Board Edge Clearance (Edge.Cuts)
        if (outerLines.isNotEmpty()) {
            copperPrims.forEach { prim ->
                val insideBoard = outlineBounds.contains(PointNm(prim.centerXNm, prim.centerYNm))
                var minEdgeGap = Long.MAX_VALUE
                for (edge in outerLines) {
                    val gap = when (prim) {
                        is CopperPrim.ViaPrim -> {
                            PcbGeometry.distancePointToSegmentNm(
                                prim.via.xNm, prim.via.yNm,
                                edge.startXNm, edge.startYNm, edge.endXNm, edge.endYNm
                            ) - prim.via.diameterNm / 2L
                        }
                        is CopperPrim.TrackPrim -> {
                            PcbGeometry.distanceSegmentToSegmentNm(
                                prim.track.startXNm, prim.track.startYNm, prim.track.endXNm, prim.track.endYNm,
                                edge.startXNm, edge.startYNm, edge.endXNm, edge.endYNm
                            ) - prim.track.widthNm / 2L
                        }
                        is CopperPrim.PadPrim -> {
                            PcbGeometry.distanceSegmentToBoxNm(
                                edge.startXNm, edge.startYNm, edge.endXNm, edge.endYNm,
                                prim.pad.boundsNm()
                            )
                        }
                    }
                    minEdgeGap = min(minEdgeGap, gap)
                }
                if (!insideBoard || minEdgeGap < rules.minEdgeClearanceNm) {
                    markers.add(
                        DrcMarker(
                            id = "DRC_EDGE_${prim.entityId}",
                            ruleCode = DrcRuleCode.BOARD_EDGE_CLEARANCE,
                            severity = DrcSeverity.ERROR,
                            message = "${prim.entityId} violates board edge clearance (${fmtMm(minEdgeGap)}mm < ${fmtMm(rules.minEdgeClearanceNm)}mm).",
                            xNm = prim.centerXNm,
                            yNm = prim.centerYNm,
                            layer = LayerId.EDGE_CUTS,
                            entityIds = listOf(prim.entityId)
                        )
                    )
                }
            }
        }

        // Rule 7: Footprint Courtyard Overlap (same side)
        for (i in 0 until pcb.footprints.size) {
            val fpA = pcb.footprints[i]
            val defA = fpDefs[fpA.id] ?: continue
            val boxA = fpA.courtyardBoxNm(defA)
            for (j in i + 1 until pcb.footprints.size) {
                val fpB = pcb.footprints[j]
                if (fpA.side != fpB.side) continue
                val defB = fpDefs[fpB.id] ?: continue
                val boxB = fpB.courtyardBoxNm(defB)
                // Strictly overlapping interiors (clearance = 0 -> touching edges allowed)
                if (boxA.intersects(boxB, clearanceNm = 0L)) {
                    markers.add(
                        DrcMarker(
                            id = "DRC_CTYD_${fpA.refDes}_${fpB.refDes}",
                            ruleCode = DrcRuleCode.COURTYARD_OVERLAP,
                            severity = DrcSeverity.ERROR,
                            message = "Courtyard collision between ${fpA.refDes} and ${fpB.refDes} on ${fpA.side}.",
                            xNm = (fpA.xNm + fpB.xNm) / 2L,
                            yNm = (fpA.yNm + fpB.yNm) / 2L,
                            entityIds = listOf(fpA.id, fpB.id)
                        )
                    )
                }
            }
        }

        // Rule 8: Silkscreen Over Exposed Pad
        // Check footprint silk lines + user PcbText on F_SILKS / B_SILKS against exposed pads
        data class WorldSilkSeg(val ownerId: String, val layer: LayerId, val x1: Long, val y1: Long, val x2: Long, val y2: Long, val halfW: Long)
        val silkSegs = mutableListOf<WorldSilkSeg>()

        pcb.footprints.forEach { fp ->
            val def = fpDefs[fp.id] ?: return@forEach
            val mirror = (fp.side == BoardSide.BOTTOM)
            val silkLayer = if (mirror) LayerId.B_SILKS else LayerId.F_SILKS
            def.silkLines.forEachIndexed { idx, sl ->
                val p1 = UnitsNm.transformRelative(sl.x1Nm, sl.y1Nm, fp.rotationDeciDeg, mirror)
                val p2 = UnitsNm.transformRelative(sl.x2Nm, sl.y2Nm, fp.rotationDeciDeg, mirror)
                silkSegs.add(
                    WorldSilkSeg("${fp.refDes}_silk$idx", silkLayer, fp.xNm + p1.xNm, fp.yNm + p1.yNm, fp.xNm + p2.xNm, fp.yNm + p2.yNm, sl.widthNm / 2L)
                )
            }
        }
        pcb.texts.filter { it.layer == LayerId.F_SILKS || it.layer == LayerId.B_SILKS }.forEach { txt ->
            val approxHalfLen = max(UnitsNm.mm(0.5), (txt.text.length * txt.heightNm * 3L) / 10L)
            silkSegs.add(
                WorldSilkSeg(txt.id, txt.layer, txt.xNm - approxHalfLen, txt.yNm, txt.xNm + approxHalfLen, txt.yNm, txt.heightNm / 2L)
            )
        }

        for (silk in silkSegs) {
            val maskLayer = if (silk.layer == LayerId.F_SILKS) LayerId.F_MASK else LayerId.B_MASK
            for (pad in resolvedPads) {
                if (maskLayer !in pad.layers) continue
                val d = PcbGeometry.distanceSegmentToBoxNm(silk.x1, silk.y1, silk.x2, silk.y2, pad.boundsNm()) - silk.halfW
                if (d < rules.silkToPadClearanceNm) {
                    markers.add(
                        DrcMarker(
                            id = "DRC_SILK_${silk.ownerId}_${pad.address}",
                            ruleCode = DrcRuleCode.SILK_OVER_PAD,
                            severity = DrcSeverity.WARNING,
                            message = "Silkscreen '${silk.ownerId}' overlaps/too close to exposed pad ${pad.address}.",
                            xNm = pad.worldXNm,
                            yNm = pad.worldYNm,
                            layer = silk.layer,
                            entityIds = listOf(silk.ownerId, pad.address)
                        )
                    )
                    break
                }
            }
        }

        // Rule 9: Dangling Track (endpoint not touching any pad, via, or other track on same layer)
        pcb.tracks.forEach { tr ->
            val len = PcbGeometry.distancePointToPointNm(tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm)
            if (len == 0L) return@forEach
            val endpoints = listOf(PointNm(tr.startXNm, tr.startYNm), PointNm(tr.endXNm, tr.endYNm))
            for ((epIdx, ep) in endpoints.withIndex()) {
                val touchesPad = resolvedPads.any { p ->
                    tr.layer in p.layers && PcbGeometry.distancePointToBoxNm(ep.xNm, ep.yNm, p.boundsNm()) <= touchTolNm
                }
                val touchesVia = pcb.vias.any { v ->
                    (tr.layer == v.startLayer || tr.layer == v.endLayer) &&
                        PcbGeometry.distancePointToPointNm(ep.xNm, ep.yNm, v.xNm, v.yNm) <= v.diameterNm / 2L + touchTolNm
                }
                val touchesOtherTrack = pcb.tracks.any { other ->
                    other.id != tr.id && other.layer == tr.layer &&
                        PcbGeometry.distancePointToSegmentNm(
                            ep.xNm, ep.yNm,
                            other.startXNm, other.startYNm, other.endXNm, other.endYNm
                        ) <= other.widthNm / 2L + touchTolNm
                }
                if (!touchesPad && !touchesVia && !touchesOtherTrack) {
                    markers.add(
                        DrcMarker(
                            id = "DRC_DANGLE_${tr.id}_$epIdx",
                            ruleCode = DrcRuleCode.DANGLING_TRACK,
                            severity = DrcSeverity.WARNING,
                            message = "Track ${tr.id} has an unconnected dangling endpoint on ${tr.layer.canonicalName}.",
                            xNm = ep.xNm,
                            yNm = ep.yNm,
                            layer = tr.layer,
                            entityIds = listOf(tr.id)
                        )
                    )
                }
            }
        }

        return PcbDrcReport(markers = markers, ratsnest = ratsnest)
    }

    private fun fmtMm(nm: Long): String = "%.3f".format(java.util.Locale.US, UnitsNm.toMm(nm))
}
