package com.nexpcb.pro.export.fab

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Generates standard RS-274X Extended Gerber files in metric 4.6 format (%FSLAX46Y46*% + %MOMM*%),
 * where 1 unit = 10^-6 mm = 1 nanometre (1:1 lossless mapping from canonical Long nm!).
 */
object GerberExporter {

    private const val SOLDER_MASK_EXPANSION_NM = 100_000L // 0.10 mm total (+0.05mm per side)

    private data class ApertureKey(
        val kind: String, // "C", "R", or "O" (RS-274X Obround)
        val sizeXNm: Long,
        val sizeYNm: Long
    )

    fun exportLayer(pcb: PcbDocument, layer: LayerId, projectSlug: String = "board"): String {
        val bounds = pcb.boardOutline.boundsNm()
        val refMaxYNm = bounds.maxYNm

        // Flip Y from top-down CAD space into standard bottom-up Cartesian Gerber space
        fun gx(xNm: Long): Long = xNm - bounds.minXNm
        fun gy(yNm: Long): Long = refMaxYNm - yNm

        val apertures = linkedMapOf<ApertureKey, Int>()
        var nextDCode = 10
        fun apertureFor(kind: String, sxNm: Long, syNm: Long = sxNm): Int {
            val clampedX = sxNm.coerceAtLeast(10_000L)
            val clampedY = syNm.coerceAtLeast(10_000L)
            val key = ApertureKey(kind, clampedX, clampedY)
            return apertures.getOrPut(key) { nextDCode++ }
        }

        val body = StringBuilder()
        var currentDCode = -1
        fun selectAperture(dCode: Int) {
            if (currentDCode != dCode) {
                body.appendLine("D$dCode*")
                currentDCode = dCode
            }
        }

        // Resolve all pads
        val resolvedPads = pcb.footprints.flatMap { fp ->
            val def = FootprintLibrary.findById(fp.footprintId) ?: return@flatMap emptyList()
            fp.resolvePads(def)
        }

        when (layer) {
            LayerId.F_CU, LayerId.B_CU -> {
                // 1. Copper Zones (SOLID G36*..G37* or HATCHED 45° EMI mesh + %LPC*% foreign anti-pads + 4-spoke thermal reliefs)
                val layerZones = pcb.zones.filter { it.layer == layer && it.outlineVerticesNm.size >= 3 }
                layerZones.forEach { zone ->
                    body.appendLine("%LPD*%")
                    currentDCode = -1
                    if (zone.fillStyle == ZoneFillStyle.HATCHED) {
                        // Frame border + 45° cross-hatched EMI copper mesh clipped to zone rectangle
                        val zMinX = zone.outlineVerticesNm.minOf { it.xNm }
                        val zMaxX = zone.outlineVerticesNm.maxOf { it.xNm }
                        val zMinY = zone.outlineVerticesNm.minOf { it.yNm }
                        val zMaxY = zone.outlineVerticesNm.maxOf { it.yNm }
                        val hatchW = zone.minThicknessNm.coerceAtLeast(UnitsNm.mm(0.25))
                        val pitch = zone.hatchPitchNm.coerceAtLeast(UnitsNm.mm(0.80))
                        val dHatch = apertureFor("C", hatchW)
                        selectAperture(dHatch)

                        // Zone perimeter copper ring
                        val first = zone.outlineVerticesNm.first()
                        body.appendLine("X${gx(first.xNm)}Y${gy(first.yNm)}D02*")
                        for (i in 1 until zone.outlineVerticesNm.size) {
                            val pt = zone.outlineVerticesNm[i]
                            body.appendLine("X${gx(pt.xNm)}Y${gy(pt.yNm)}D01*")
                        }
                        body.appendLine("X${gx(first.xNm)}Y${gy(first.yNm)}D01*")

                        // +45° diagonal copper traces (y - x = c)
                        val spanW = zMaxX - zMinX
                        val spanH = zMaxY - zMinY
                        var d = -spanH
                        while (d <= spanW) {
                            val x1 = (zMinX + d).coerceIn(zMinX, zMaxX)
                            val y1 = zMinY + (x1 - (zMinX + d))
                            val x2 = (zMinX + d + spanH).coerceIn(zMinX, zMaxX)
                            val y2 = zMinY + (x2 - (zMinX + d))
                            if (x1 != x2 || y1 != y2) {
                                body.appendLine("X${gx(x1)}Y${gy(y1)}D02*")
                                body.appendLine("X${gx(x2)}Y${gy(y2)}D01*")
                            }
                            d += pitch
                        }
                        // -45° diagonal copper traces (y + x = c)
                        var s = 0L
                        while (s <= spanW + spanH) {
                            val x1 = (zMinX + s).coerceIn(zMinX, zMaxX)
                            val y1 = zMinY + (s - (x1 - zMinX))
                            val x2 = (zMinX + s - spanH).coerceIn(zMinX, zMaxX)
                            val y2 = zMinY + (s - (x2 - zMinX))
                            if (x1 != x2 || y1 != y2) {
                                body.appendLine("X${gx(x1)}Y${gy(y1)}D02*")
                                body.appendLine("X${gx(x2)}Y${gy(y2)}D01*")
                            }
                            s += pitch
                        }
                    } else {
                        body.appendLine("G36*")
                        val first = zone.outlineVerticesNm.first()
                        body.appendLine("X${gx(first.xNm)}Y${gy(first.yNm)}D02*")
                        for (i in 1 until zone.outlineVerticesNm.size) {
                            val pt = zone.outlineVerticesNm[i]
                            body.appendLine("X${gx(pt.xNm)}Y${gy(pt.yNm)}D01*")
                        }
                        body.appendLine("X${gx(first.xNm)}Y${gy(first.yNm)}D01*")
                        body.appendLine("G37*")
                    }

                    // Clear-polarity anti-pads, track moats, and thermal-relief gaps
                    body.appendLine("%LPC*%")
                    currentDCode = -1
                    val clr2 = zone.clearanceNm * 2L
                    resolvedPads.filter { it.type != PadType.NPTH && layer in it.layers && it.netName != zone.netName }.forEach { pad ->
                        val dClear = if (pad.shape == PadShape.CIRCLE) {
                            apertureFor("C", pad.sizeXNm + clr2)
                        } else {
                            apertureFor("R", pad.sizeXNm + clr2, pad.sizeYNm + clr2)
                        }
                        selectAperture(dClear)
                        body.appendLine("X${gx(pad.worldXNm)}Y${gy(pad.worldYNm)}D03*")
                    }
                    // Same-net GND pads get clean thermal-relief isolation ring before adding 4 spokes
                    val tGap2 = zone.thermalGapNm.coerceAtLeast(UnitsNm.mm(0.25)) * 2L
                    val sameNetPads = resolvedPads.filter { it.type != PadType.NPTH && layer in it.layers && it.netName == zone.netName }
                    sameNetPads.forEach { pad ->
                        val dThermalClear = if (pad.shape == PadShape.CIRCLE) {
                            apertureFor("C", pad.sizeXNm + tGap2)
                        } else {
                            apertureFor("R", pad.sizeXNm + tGap2, pad.sizeYNm + tGap2)
                        }
                        selectAperture(dThermalClear)
                        body.appendLine("X${gx(pad.worldXNm)}Y${gy(pad.worldYNm)}D03*")
                    }
                    pcb.vias.filter { (it.startLayer == layer || it.endLayer == layer) && it.netName != zone.netName }.forEach { via ->
                        val dClear = apertureFor("C", via.diameterNm + clr2)
                        selectAperture(dClear)
                        body.appendLine("X${gx(via.xNm)}Y${gy(via.yNm)}D03*")
                    }
                    pcb.tracks.filter { it.layer == layer && it.netName != zone.netName }.forEach { tr ->
                        val dClear = apertureFor("C", tr.widthNm + clr2)
                        selectAperture(dClear)
                        body.appendLine("X${gx(tr.startXNm)}Y${gy(tr.startYNm)}D02*")
                        body.appendLine("X${gx(tr.endXNm)}Y${gy(tr.endYNm)}D01*")
                    }

                    // Restore Dark Polarity and draw 4-spoke '+' thermal relief bridges on same-net GND pads
                    body.appendLine("%LPD*%")
                    currentDCode = -1
                    if (sameNetPads.isNotEmpty()) {
                        val spokeW = zone.thermalSpokeWidthNm.coerceAtLeast(UnitsNm.mm(0.35))
                        val dSpoke = apertureFor("C", spokeW)
                        selectAperture(dSpoke)
                        sameNetPads.forEach { pad ->
                            val rx = pad.sizeXNm / 2L + zone.thermalGapNm + UnitsNm.mm(0.22)
                            val ry = pad.sizeYNm / 2L + zone.thermalGapNm + UnitsNm.mm(0.22)
                            body.appendLine("X${gx(pad.worldXNm - rx)}Y${gy(pad.worldYNm)}D02*")
                            body.appendLine("X${gx(pad.worldXNm + rx)}Y${gy(pad.worldYNm)}D01*")
                            body.appendLine("X${gx(pad.worldXNm)}Y${gy(pad.worldYNm - ry)}D02*")
                            body.appendLine("X${gx(pad.worldXNm)}Y${gy(pad.worldYNm + ry)}D01*")
                        }
                    }
                }

                // 2. Pads on this copper layer
                resolvedPads.filter { it.type != PadType.NPTH && layer in it.layers }.forEach { pad ->
                    val dCode = when (pad.shape) {
                        PadShape.CIRCLE -> apertureFor("C", pad.sizeXNm)
                        PadShape.OVAL -> apertureFor("O", pad.sizeXNm, pad.sizeYNm)
                        else -> apertureFor("R", pad.sizeXNm, pad.sizeYNm)
                    }
                    selectAperture(dCode)
                    body.appendLine("X${gx(pad.worldXNm)}Y${gy(pad.worldYNm)}D03*")
                }

                // 3. Vias touching this copper layer
                pcb.vias.filter { it.startLayer == layer || it.endLayer == layer }.forEach { via ->
                    val dCode = apertureFor("C", via.diameterNm)
                    selectAperture(dCode)
                    body.appendLine("X${gx(via.xNm)}Y${gy(via.yNm)}D03*")
                }

                // 4. Track Segments
                pcb.tracks.filter { it.layer == layer }.forEach { tr ->
                    val dCode = apertureFor("C", tr.widthNm)
                    selectAperture(dCode)
                    body.appendLine("X${gx(tr.startXNm)}Y${gy(tr.startYNm)}D02*")
                    body.appendLine("X${gx(tr.endXNm)}Y${gy(tr.endYNm)}D01*")
                }

                // 4b. Pad-to-Track Teardrop Copper Fillets (RS-274X G36*..G37* region polygons)
                pcb.teardrops.filter { it.layer == layer && it.verticesNm.size >= 3 }.forEach { td ->
                    body.appendLine("%LPD*%")
                    body.appendLine("G36*")
                    val first = td.verticesNm.first()
                    body.appendLine("X${gx(first.xNm)}Y${gy(first.yNm)}D02*")
                    for (i in 1 until td.verticesNm.size) {
                        val pt = td.verticesNm[i]
                        body.appendLine("X${gx(pt.xNm)}Y${gy(pt.yNm)}D01*")
                    }
                    body.appendLine("X${gx(first.xNm)}Y${gy(first.yNm)}D01*")
                    body.appendLine("G37*")
                    currentDCode = -1
                }

                // 5. Track Arcs (tessellated cleanly for deterministic compatibility)
                pcb.arcs.filter { it.layer == layer }.forEach { arc ->
                    val dCode = apertureFor("C", arc.widthNm)
                    selectAperture(dCode)
                    emitPolylineArc(
                        body, arc.centerXNm, arc.centerYNm, arc.radiusNm,
                        arc.startAngleDeciDeg, arc.sweepAngleDeciDeg, ::gx, ::gy
                    )
                }
            }

            LayerId.F_MASK, LayerId.B_MASK -> {
                resolvedPads.filter { layer in it.layers }.forEach { pad ->
                    val sx = pad.sizeXNm + SOLDER_MASK_EXPANSION_NM
                    val sy = pad.sizeYNm + SOLDER_MASK_EXPANSION_NM
                    val dCode = when (pad.shape) {
                        PadShape.CIRCLE -> apertureFor("C", sx)
                        PadShape.OVAL -> apertureFor("O", sx, sy)
                        else -> apertureFor("R", sx, sy)
                    }
                    selectAperture(dCode)
                    body.appendLine("X${gx(pad.worldXNm)}Y${gy(pad.worldYNm)}D03*")
                }
            }

            LayerId.F_SILKS, LayerId.B_SILKS -> {
                pcb.footprints.forEach { fp ->
                    val targetSilk = if (fp.side == BoardSide.BOTTOM) LayerId.B_SILKS else LayerId.F_SILKS
                    if (targetSilk != layer) return@forEach
                    val def = FootprintLibrary.findById(fp.footprintId) ?: return@forEach
                    val mirror = (fp.side == BoardSide.BOTTOM)
                    def.silkLines.forEach { sl ->
                        val dCode = apertureFor("C", sl.widthNm)
                        selectAperture(dCode)
                        val p1 = UnitsNm.transformRelative(sl.x1Nm, sl.y1Nm, fp.rotationDeciDeg, mirror)
                        val p2 = UnitsNm.transformRelative(sl.x2Nm, sl.y2Nm, fp.rotationDeciDeg, mirror)
                        body.appendLine("X${gx(fp.xNm + p1.xNm)}Y${gy(fp.yNm + p1.yNm)}D02*")
                        body.appendLine("X${gx(fp.xNm + p2.xNm)}Y${gy(fp.yNm + p2.yNm)}D01*")
                    }
                }
                // User texts on silk layer (rendered as reference baseline bar so non-empty vector exists)
                pcb.texts.filter { it.layer == layer && it.text.isNotBlank() }.forEach { txt ->
                    val dCode = apertureFor("C", txt.strokeWidthNm)
                    selectAperture(dCode)
                    val halfW = (txt.text.length * txt.heightNm * 3L) / 10L
                    body.appendLine("G04 Silk Text: ${txt.text.replace("*", "")}*")
                    body.appendLine("X${gx(txt.xNm - halfW)}Y${gy(txt.yNm)}D02*")
                    body.appendLine("X${gx(txt.xNm + halfW)}Y${gy(txt.yNm)}D01*")
                }
            }

            LayerId.EDGE_CUTS -> {
                val edgeDCode = apertureFor("C", UnitsNm.mm(0.10))
                selectAperture(edgeDCode)
                pcb.boardOutline.primitives.forEach { prim ->
                    when (prim) {
                        is OutlinePrimitive.Line -> {
                            body.appendLine("X${gx(prim.startXNm)}Y${gy(prim.startYNm)}D02*")
                            body.appendLine("X${gx(prim.endXNm)}Y${gy(prim.endYNm)}D01*")
                        }
                        is OutlinePrimitive.Arc -> {
                            emitPolylineArc(
                                body, prim.centerXNm, prim.centerYNm, prim.radiusNm,
                                prim.startAngleDeciDeg, prim.sweepAngleDeciDeg, ::gx, ::gy
                            )
                        }
                    }
                }
            }
        }

        val header = StringBuilder()
        header.appendLine("G04 NexPCB Pro Gerber RS-274X*")
        header.appendLine("G04 Project: ${projectSlug.replace("*", "")} | Layer: ${layer.canonicalName}*")
        header.appendLine("%FSLAX46Y46*%")
        header.appendLine("%MOMM*%")
        header.appendLine("%LPD*%")
        header.appendLine("G01*")
        header.appendLine("G75*")

        for ((key, code) in apertures) {
            val sxMm = fmtMm6(key.sizeXNm)
            val syMm = fmtMm6(key.sizeYNm)
            when (key.kind) {
                "C" -> header.appendLine("%ADD${code}C,${sxMm}*%")
                "O" -> header.appendLine("%ADD${code}O,${sxMm}X${syMm}*%")
                else -> header.appendLine("%ADD${code}R,${sxMm}X${syMm}*%")
            }
        }

        header.append(body)
        header.appendLine("M02*")
        return header.toString()
    }

    private fun emitPolylineArc(
        sb: StringBuilder,
        cxNm: Long,
        cyNm: Long,
        rNm: Long,
        startDeciDeg: Int,
        sweepDeciDeg: Int,
        gx: (Long) -> Long,
        gy: (Long) -> Long
    ) {
        val steps = 16
        for (i in 0..steps) {
            val deg = (startDeciDeg + (sweepDeciDeg * i) / steps) / 10.0
            val rad = Math.toRadians(deg)
            val px = cxNm + (rNm * cos(rad)).roundToLong()
            val py = cyNm + (rNm * sin(rad)).roundToLong()
            val op = if (i == 0) "D02*" else "D01*"
            sb.appendLine("X${gx(px)}Y${gy(py)}$op")
        }
    }

    private fun fmtMm6(nm: Long): String =
        String.format(Locale.US, "%.6f", UnitsNm.toMm(nm))
}
