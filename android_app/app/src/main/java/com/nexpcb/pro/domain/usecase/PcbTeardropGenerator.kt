package com.nexpcb.pro.domain.usecase

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Generates smooth DRC-safe tangent Pad-to-Track & Via-to-Track Copper Teardrop Fillets
 * in exact nanometre (Long) coordinates. Strengthens single-layer THT/SMD pad necks against
 * thermal/drill peel-off and eliminates acid traps.
 */
object PcbTeardropGenerator {

    fun generate(pcb: PcbDocument): List<TeardropFillet> {
        if (!pcb.initialized || pcb.tracks.isEmpty()) return emptyList()

        val allPads = pcb.footprints.flatMap { fp ->
            FootprintLibrary.findById(fp.footprintId)?.let { fp.resolvePads(it) } ?: emptyList()
        }
        val rules = pcb.rules
        val out = ArrayList<TeardropFillet>()
        var nextId = 1

        fun isTriangleClean(
            p0: PointNm,
            p1: PointNm,
            p2: PointNm,
            layer: LayerId,
            netName: String
        ): Boolean {
            val edges = listOf(p0 to p1, p1 to p2, p2 to p0)
            val netClr = max(rules.minClearanceNm, rules.classForNet(netName).clearanceNm)

            for (pad in allPads) {
                if (layer !in pad.layers || pad.netName == netName) continue
                val req = max(netClr, rules.classForNet(pad.netName).clearanceNm)
                val box = pad.boundsNm()
                for ((a, b) in edges) {
                    if (PcbGeometry.distanceSegmentToBoxNm(a.xNm, a.yNm, b.xNm, b.yNm, box) < req) return false
                }
            }
            for (tr in pcb.tracks) {
                if (tr.layer != layer || tr.netName == netName) continue
                val req = max(netClr, rules.classForNet(tr.netName).clearanceNm) + tr.widthNm / 2L
                for ((a, b) in edges) {
                    if (PcbGeometry.distanceSegmentToSegmentNm(a.xNm, a.yNm, b.xNm, b.yNm, tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm) < req) {
                        return false
                    }
                }
            }
            for (v in pcb.vias) {
                if (v.netName == netName) continue
                val req = max(netClr, rules.classForNet(v.netName).clearanceNm) + v.diameterNm / 2L
                for ((a, b) in edges) {
                    if (PcbGeometry.distancePointToSegmentNm(v.xNm, v.yNm, a.xNm, a.yNm, b.xNm, b.yNm) < req) return false
                }
            }
            return true
        }

        fun tryEmitTeardrop(
            anchorX: Long,
            anchorY: Long,
            anchorRadiusNm: Long,
            farX: Long,
            farY: Long,
            trackWidthNm: Long,
            layer: LayerId,
            netName: String
        ) {
            val halfTrk = trackWidthNm / 2L
            // Only needed when pad/via radius measurably exceeds half track width
            if (anchorRadiusNm <= halfTrk + UnitsNm.mm(0.08)) return

            val dx = (farX - anchorX).toDouble()
            val dy = (farY - anchorY).toDouble()
            val segLen = hypot(dx, dy)
            if (segLen < anchorRadiusNm * 0.9) return

            val ux = dx / segLen
            val uy = dy / segLen
            val nx = -uy
            val ny = ux

            val wingRadius = (anchorRadiusNm * 0.88).coerceAtLeast(halfTrk + 60_000.0)
            val neckDist = min(segLen * 0.72, anchorRadiusNm * 1.85)
            if (neckDist <= anchorRadiusNm * 0.75) return

            val pLeftWing = PointNm(
                (anchorX + ux * (anchorRadiusNm * 0.18) + nx * wingRadius).roundToLong(),
                (anchorY + uy * (anchorRadiusNm * 0.18) + ny * wingRadius).roundToLong()
            )
            val pRightWing = PointNm(
                (anchorX + ux * (anchorRadiusNm * 0.18) - nx * wingRadius).roundToLong(),
                (anchorY + uy * (anchorRadiusNm * 0.18) - ny * wingRadius).roundToLong()
            )
            val pNeckLeft = PointNm(
                (anchorX + ux * neckDist + nx * halfTrk).roundToLong(),
                (anchorY + uy * neckDist + ny * halfTrk).roundToLong()
            )
            val pNeckRight = PointNm(
                (anchorX + ux * neckDist - nx * halfTrk).roundToLong(),
                (anchorY + uy * neckDist - ny * halfTrk).roundToLong()
            )
            val pNeckCenter = PointNm(
                (anchorX + ux * neckDist).roundToLong(),
                (anchorY + uy * neckDist).roundToLong()
            )

            if (isTriangleClean(pLeftWing, pRightWing, pNeckCenter, layer, netName)) {
                out.add(
                    TeardropFillet(
                        id = "TD_${nextId++}",
                        netName = netName,
                        layer = layer,
                        padXNm = anchorX,
                        padYNm = anchorY,
                        verticesNm = listOf(pLeftWing, pNeckLeft, pNeckRight, pRightWing)
                    )
                )
            }
        }

        // 1. Pad teardrops
        for (pad in allPads) {
            if (pad.netName.isBlank() || pad.type == PadType.NPTH) continue
            val effRadius = min(pad.sizeXNm, pad.sizeYNm) / 2L
            val touchTol = max(UnitsNm.mm(0.15), effRadius / 2L)
            for (tr in pcb.tracks) {
                if (tr.netName != pad.netName || tr.layer !in pad.layers) continue
                val dStart = PcbGeometry.distancePointToPointNm(pad.worldXNm, pad.worldYNm, tr.startXNm, tr.startYNm)
                val dEnd = PcbGeometry.distancePointToPointNm(pad.worldXNm, pad.worldYNm, tr.endXNm, tr.endYNm)
                if (dStart <= touchTol) {
                    tryEmitTeardrop(pad.worldXNm, pad.worldYNm, effRadius, tr.endXNm, tr.endYNm, tr.widthNm, tr.layer, pad.netName)
                } else if (dEnd <= touchTol) {
                    tryEmitTeardrop(pad.worldXNm, pad.worldYNm, effRadius, tr.startXNm, tr.startYNm, tr.widthNm, tr.layer, pad.netName)
                }
            }
        }

        // 2. Via teardrops
        for (via in pcb.vias) {
            if (via.netName.isBlank()) continue
            val effRadius = via.diameterNm / 2L
            val touchTol = UnitsNm.mm(0.15)
            for (tr in pcb.tracks) {
                if (tr.netName != via.netName || (tr.layer != via.startLayer && tr.layer != via.endLayer)) continue
                val dStart = PcbGeometry.distancePointToPointNm(via.xNm, via.yNm, tr.startXNm, tr.startYNm)
                val dEnd = PcbGeometry.distancePointToPointNm(via.xNm, via.yNm, tr.endXNm, tr.endYNm)
                if (dStart <= touchTol) {
                    tryEmitTeardrop(via.xNm, via.yNm, effRadius, tr.endXNm, tr.endYNm, tr.widthNm, tr.layer, via.netName)
                } else if (dEnd <= touchTol) {
                    tryEmitTeardrop(via.xNm, via.yNm, effRadius, tr.startXNm, tr.startYNm, tr.widthNm, tr.layer, via.netName)
                }
            }
        }

        return out
    }
}
