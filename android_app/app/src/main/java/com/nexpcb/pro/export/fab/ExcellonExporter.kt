package com.nexpcb.pro.export.fab

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.PadType
import com.nexpcb.pro.domain.model.PcbDocument
import com.nexpcb.pro.domain.model.UnitsNm
import java.util.Locale

/**
 * Generates standard Excellon 2 metric drill files, strictly separating
 * plated through-holes (PTH: THT pads + Vias) and non-plated through-holes (NPTH).
 */
object ExcellonExporter {

    private data class DrillHit(
        val xNm: Long,
        val yNm: Long,
        val drillNm: Long
    )

    fun exportPth(pcb: PcbDocument): String = exportHits(pcb, plated = true)
    fun exportNpth(pcb: PcbDocument): String = exportHits(pcb, plated = false)

    private fun exportHits(pcb: PcbDocument, plated: Boolean): String {
        val bounds = pcb.boardOutline.boundsNm()
        fun dxMm(xNm: Long): String = String.format(Locale.US, "%.4f", UnitsNm.toMm(xNm - bounds.minXNm))
        fun dyMm(yNm: Long): String = String.format(Locale.US, "%.4f", UnitsNm.toMm(bounds.maxYNm - yNm))

        val hits = mutableListOf<DrillHit>()
        pcb.footprints.forEach { fp ->
            val def = FootprintLibrary.findById(fp.footprintId) ?: return@forEach
            fp.resolvePads(def).forEach { pad ->
                if (pad.drillNm > 0L) {
                    if (plated && pad.type == PadType.THT) {
                        hits.add(DrillHit(pad.worldXNm, pad.worldYNm, pad.drillNm))
                    } else if (!plated && pad.type == PadType.NPTH) {
                        hits.add(DrillHit(pad.worldXNm, pad.worldYNm, pad.drillNm))
                    }
                }
            }
        }
        if (plated) {
            pcb.vias.filter { it.drillNm > 0L }.forEach { via ->
                hits.add(DrillHit(via.xNm, via.yNm, via.drillNm))
            }
        }

        val byDiameter = hits.groupBy { it.drillNm }.toSortedMap()

        val sb = StringBuilder()
        sb.appendLine("M48")
        sb.appendLine("; NexPCB Pro Excellon Drill File (${if (plated) "PTH" else "NPTH"})")
        sb.appendLine("FMAT,2")
        sb.appendLine("METRIC,TZ")

        val toolCodes = linkedMapOf<Long, String>()
        var toolIdx = 1
        for (diaNm in byDiameter.keys) {
            val code = String.format(Locale.US, "T%02d", toolIdx++)
            toolCodes[diaNm] = code
            val diaMm = String.format(Locale.US, "%.3f", UnitsNm.toMm(diaNm))
            sb.appendLine("${code}C${diaMm}")
        }
        sb.appendLine("%")
        sb.appendLine("G90")
        sb.appendLine("G05")

        for ((diaNm, groupHits) in byDiameter) {
            sb.appendLine(toolCodes[diaNm])
            groupHits.forEach { h ->
                sb.appendLine("X${dxMm(h.xNm)}Y${dyMm(h.yNm)}")
            }
        }

        sb.appendLine("M30")
        return sb.toString()
    }
}
