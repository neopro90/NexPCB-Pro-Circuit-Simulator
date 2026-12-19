package com.nexpcb.pro.export.fab

import com.nexpcb.pro.domain.model.BoardSide
import com.nexpcb.pro.domain.model.PcbDocument
import com.nexpcb.pro.domain.model.ProjectDocument
import com.nexpcb.pro.domain.model.UnitsNm
import com.nexpcb.pro.model.ComponentLibrary
import java.util.Locale

/**
 * Exports standard RFC-4180 CSV Bill of Materials (BOM) and Pick-and-Place / Centroid (CPL) files.
 */
object BomAndCentroidExporter {

    private fun csvCell(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return if (escaped.contains(',') || escaped.contains('"') || escaped.contains('\n')) {
            "\"$escaped\""
        } else {
            escaped
        }
    }

    fun exportBomCsv(doc: ProjectDocument): String {
        val sb = StringBuilder()
        sb.appendLine("Item,Quantity,References,Value,Footprint")

        val physicalSymbols = doc.schematic.symbols.filter { sym ->
            ComponentLibrary.findDefinition(sym.typeId).isPcbCapable
        }
        val grouped = physicalSymbols.groupBy { "${it.value.trim()}|${it.footprintId.orEmpty()}" }

        var itemIdx = 1
        for ((_, group) in grouped) {
            val refs = group.map { it.refDes }.sorted().joinToString(" ")
            val sample = group.first()
            sb.appendLine(
                listOf(
                    "$itemIdx",
                    "${group.size}",
                    csvCell(refs),
                    csvCell(sample.value),
                    csvCell(sample.footprintId ?: "UNASSIGNED")
                ).joinToString(",")
            )
            itemIdx++
        }
        return sb.toString()
    }

    fun exportCentroidCsv(pcb: PcbDocument): String {
        val bounds = pcb.boardOutline.boundsNm()
        val sb = StringBuilder()
        sb.appendLine("Ref,Val,Package,PosX(mm),PosY(mm),Rot,Side")

        pcb.footprints
            .filter { !it.isOrphanedFromSchematic }
            .sortedBy { it.refDes }
            .forEach { fp ->
                val xMm = String.format(Locale.US, "%.4f", UnitsNm.toMm(fp.xNm - bounds.minXNm))
                val yMm = String.format(Locale.US, "%.4f", UnitsNm.toMm(bounds.maxYNm - fp.yNm))
                val rotDeg = String.format(Locale.US, "%.1f", ((fp.rotationDeciDeg % 3600 + 3600) % 3600) / 10.0)
                val sideStr = if (fp.side == BoardSide.BOTTOM) "Bottom" else "Top"
                sb.appendLine(
                    listOf(
                        csvCell(fp.refDes),
                        csvCell(fp.value),
                        csvCell(fp.footprintId),
                        xMm,
                        yMm,
                        rotDeg,
                        sideStr
                    ).joinToString(",")
                )
            }
        return sb.toString()
    }
}
