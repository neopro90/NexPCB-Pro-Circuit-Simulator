package com.nexpcb.pro.export.fab

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.nexpcb.pro.domain.model.LayerId
import com.nexpcb.pro.domain.model.ProjectDocument
import com.nexpcb.pro.domain.usecase.PcbDrcEngine
import com.nexpcb.pro.domain.usecase.PcbDrcReport
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

sealed class FabExportResult {
    data class Success(
        val zipBytes: ByteArray,
        val fileNames: List<String>,
        val drcReport: PcbDrcReport,
        val savedPath: String? = null
    ) : FabExportResult()

    data class BlockedByDrcErrors(
        val drcReport: PcbDrcReport
    ) : FabExportResult()

    data class RequiresWarningConfirmation(
        val drcReport: PcbDrcReport
    ) : FabExportResult()
}

/**
 * Bundles full 2-layer PCB fabrication package (.zip) with mandatory full DRC gate:
 * - Blocks export if full DRC has any ERRORs.
 * - Requires explicit confirmation if full DRC has WARNINGs.
 * - Produces 7 RS-274X Gerbers, PTH + NPTH Excellon drills, BOM CSV, Centroid CSV, and README.txt.
 */
object FabPackageExporter {

    fun buildFabZip(
        doc: ProjectDocument,
        allowWarnings: Boolean = false,
        outputFile: File? = null
    ): FabExportResult {
        val drcReport = PcbDrcEngine.analyze(doc.pcb)
        if (drcReport.hasBlockingErrors) {
            return FabExportResult.BlockedByDrcErrors(drcReport)
        }
        if (drcReport.warningCount > 0 && !allowWarnings) {
            return FabExportResult.RequiresWarningConfirmation(drcReport)
        }

        val slug = doc.projectName
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .trim('_')
            .ifEmpty { "pcb_project" }

        val entries = linkedMapOf<String, String>()
        entries["${slug}-F_Cu.gbr"] = GerberExporter.exportLayer(doc.pcb, LayerId.F_CU, slug)
        entries["${slug}-B_Cu.gbr"] = GerberExporter.exportLayer(doc.pcb, LayerId.B_CU, slug)
        entries["${slug}-F_Mask.gbr"] = GerberExporter.exportLayer(doc.pcb, LayerId.F_MASK, slug)
        entries["${slug}-B_Mask.gbr"] = GerberExporter.exportLayer(doc.pcb, LayerId.B_MASK, slug)
        entries["${slug}-F_SilkS.gbr"] = GerberExporter.exportLayer(doc.pcb, LayerId.F_SILKS, slug)
        entries["${slug}-B_SilkS.gbr"] = GerberExporter.exportLayer(doc.pcb, LayerId.B_SILKS, slug)
        entries["${slug}-Edge_Cuts.gbr"] = GerberExporter.exportLayer(doc.pcb, LayerId.EDGE_CUTS, slug)
        entries["${slug}-PTH.drl"] = ExcellonExporter.exportPth(doc.pcb)
        entries["${slug}-NPTH.drl"] = ExcellonExporter.exportNpth(doc.pcb)
        entries["${slug}-BOM.csv"] = BomAndCentroidExporter.exportBomCsv(doc)
        entries["${slug}-CPL.csv"] = BomAndCentroidExporter.exportCentroidCsv(doc.pcb)
        entries["README.txt"] = buildReadme(doc, slug, drcReport)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        val zipBytes = baos.toByteArray()

        var savedPath: String? = null
        if (outputFile != null) {
            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(zipBytes)
            savedPath = outputFile.absolutePath
        }

        return FabExportResult.Success(
            zipBytes = zipBytes,
            fileNames = entries.keys.toList(),
            drcReport = drcReport,
            savedPath = savedPath
        )
    }

    /**
     * Scoped-storage safe export on Android 10+ (MediaStore.Downloads) with app-specific fallback.
     */
    fun exportToDeviceDownloads(
        context: Context,
        doc: ProjectDocument,
        allowWarnings: Boolean = false
    ): FabExportResult {
        val res = buildFabZip(doc, allowWarnings = allowWarnings)
        if (res !is FabExportResult.Success) return res

        val slug = doc.projectName
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .trim('_')
            .ifEmpty { "pcb_project" }
        val zipFileName = "${slug}_FAB_Package.zip"

        val savedLocation = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, zipFileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/NexPCB")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(res.zipBytes) }
                    "Downloads/NexPCB/$zipFileName"
                } else null
            } else null
        } catch (_: Exception) {
            null
        } ?: run {
            val fallbackDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "fabrication")
            fallbackDir.mkdirs()
            val out = File(fallbackDir, zipFileName)
            out.writeBytes(res.zipBytes)
            out.absolutePath
        }

        return res.copy(savedPath = savedLocation)
    }

    private fun buildReadme(doc: ProjectDocument, slug: String, drc: PcbDrcReport): String {
        return buildString {
            appendLine("NexPCB Pro — 2-Layer PCB Fabrication Package")
            appendLine("================================================")
            appendLine("Project: ${doc.projectName}")
            appendLine("Schema Version: ${doc.schemaVersion}")
            appendLine("DRC Summary: ${drc.errorCount} Errors, ${drc.warningCount} Warnings")
            appendLine()
            appendLine("Included Files:")
            appendLine("  - ${slug}-F_Cu.gbr      : Top Copper (Gerber RS-274X, mm 4.6)")
            appendLine("  - ${slug}-B_Cu.gbr      : Bottom Copper (Gerber RS-274X, mm 4.6)")
            appendLine("  - ${slug}-F_Mask.gbr    : Top Solder Mask Openings (+0.10mm expansion)")
            appendLine("  - ${slug}-B_Mask.gbr    : Bottom Solder Mask Openings (+0.10mm expansion)")
            appendLine("  - ${slug}-F_SilkS.gbr   : Top Silkscreen")
            appendLine("  - ${slug}-B_SilkS.gbr   : Bottom Silkscreen")
            appendLine("  - ${slug}-Edge_Cuts.gbr : Board Outline & Cutouts")
            appendLine("  - ${slug}-PTH.drl       : Plated Through-Hole Drills (Excellon 2 Metric)")
            appendLine("  - ${slug}-NPTH.drl      : Non-Plated Through-Hole Drills (Excellon 2 Metric)")
            appendLine("  - ${slug}-BOM.csv       : Bill of Materials (CSV)")
            appendLine("  - ${slug}-CPL.csv       : Pick-and-Place Centroid Coordinates (CSV)")
            appendLine()
            appendLine("Note: Inspect all Gerber and Excellon layers in a standalone Gerber viewer before ordering boards.")
        }
    }
}
