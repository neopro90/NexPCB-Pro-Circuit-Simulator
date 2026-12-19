package com.nexpcb.pro.export

import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.domain.usecase.SyncSchematicToPcbUseCase
import com.nexpcb.pro.export.fab.FabExportResult
import com.nexpcb.pro.export.fab.FabPackageExporter
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class Phase5FabExportAndParserTests {

    private fun buildRoutedRcFixture(withWarningTrack: Boolean = false): ProjectDocument {
        val r1Sym = SymbolInstance("R1", "R1", "RES", "1k", "RES_AXIAL_0400", 20_000L, 20_000L)
        val c1Sym = SymbolInstance("C1", "C1", "CAP_CER", "100nF", "CAP_DISC_P5mm", 50_000L, 20_000L)
        val gndSym = SymbolInstance("G1", "G1", "GND", "0V", null, 50_000L, 40_000L)
        val sch = SchematicDocument(
            symbols = listOf(r1Sym, c1Sym, gndSym),
            wires = listOf(
                SchematicWire("W1", "R1", "2", "C1", "1", netLabel = "SIG_RC"),
                SchematicWire("W2", "C1", "2", "G1", "1")
            )
        )

        val synced = SyncSchematicToPcbUseCase.execute(sch, PcbDocument())
        val r1Fp = synced.updatedPcb.footprints.first { it.refDes == "R1" }.copy(xNm = UnitsNm.mm(20.0), yNm = UnitsNm.mm(25.0))
        val c1Fp = synced.updatedPcb.footprints.first { it.refDes == "C1" }.copy(xNm = UnitsNm.mm(45.0), yNm = UnitsNm.mm(25.0))

        // R1 pad 2 worldX = 20 + 5.08 = 25.08mm; C1 pad 1 worldX = 45 - 2.54 = 42.46mm
        val routeTrack = TrackSegment(
            id = "TR_RC",
            netName = "SIG_RC",
            layer = LayerId.F_CU,
            startXNm = UnitsNm.mm(25.08),
            startYNm = UnitsNm.mm(25.0),
            endXNm = UnitsNm.mm(42.46),
            endYNm = UnitsNm.mm(25.0),
            widthNm = UnitsNm.mm(0.30)
        )

        val extraTracks = if (withWarningTrack) {
            // Dangling track triggers WARNING (not ERROR)
            listOf(
                TrackSegment("TR_DANGLE", "SIG_RC", LayerId.B_CU, UnitsNm.mm(25.08), UnitsNm.mm(25.0), UnitsNm.mm(30.0), UnitsNm.mm(35.0), UnitsNm.mm(0.30))
            )
        } else emptyList()

        val pcb = synced.updatedPcb.copy(
            boardOutline = BoardOutline.rectangle(0L, 0L, UnitsNm.mm(70), UnitsNm.mm(50)),
            footprints = listOf(r1Fp, c1Fp),
            tracks = listOf(routeTrack) + extraTracks,
            vias = listOf(
                Via("V1", "SIG_RC", UnitsNm.mm(33.0), UnitsNm.mm(25.0), diameterNm = UnitsNm.mm(0.8), drillNm = UnitsNm.mm(0.4))
            )
        )

        return ProjectDocument(
            projectId = "rc_fixture",
            projectName = "RC_Filter_Fixture",
            schematic = sch,
            pcb = pcb
        )
    }

    @Test
    fun fabExport_blocksWhenUnroutedOrDrcHasErrors_andRequiresConfirmationOnWarnings() {
        val cleanDoc = buildRoutedRcFixture(withWarningTrack = false)

        // 1. Delete connecting track -> UNCONNECTED_NET DRC Error -> must BLOCK export!
        val unroutedDoc = cleanDoc.copy(pcb = cleanDoc.pcb.copy(tracks = emptyList(), vias = emptyList()))
        val blocked = FabPackageExporter.buildFabZip(unroutedDoc)
        assertTrue("Unrouted board must be blocked by DRC error gate", blocked is FabExportResult.BlockedByDrcErrors)

        // 2. Board with DRC Warning -> requires explicit allowWarnings confirmation!
        val warnDoc = buildRoutedRcFixture(withWarningTrack = true)
        val needConfirm = FabPackageExporter.buildFabZip(warnDoc, allowWarnings = false)
        assertTrue(needConfirm is FabExportResult.RequiresWarningConfirmation)

        val confirmed = FabPackageExporter.buildFabZip(warnDoc, allowWarnings = true)
        assertTrue(confirmed is FabExportResult.Success)
    }

    @Test
    fun fabExport_cleanDesignProducesValidGerberRs274xExcellonBomCentroidAndReadme() {
        val doc = buildRoutedRcFixture(withWarningTrack = false)
        val res = FabPackageExporter.buildFabZip(doc)
        assertTrue("Expected Success, got $res", res is FabExportResult.Success)
        val success = res as FabExportResult.Success
        assertEquals(12, success.fileNames.size)

        // Unzip and validate every generated file
        val unzipped = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(success.zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                unzipped[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                entry = zis.nextEntry
            }
        }
        assertEquals(12, unzipped.size)

        // Validate all 7 Gerber RS-274X layers
        val gerberSuffixes = listOf("F_Cu.gbr", "B_Cu.gbr", "F_Mask.gbr", "B_Mask.gbr", "F_SilkS.gbr", "B_SilkS.gbr", "Edge_Cuts.gbr")
        for (suffix in gerberSuffixes) {
            val gbr = unzipped.entries.first { it.key.endsWith(suffix) }.value
            assertTrue("$suffix missing %FSLAX46Y46*%", gbr.contains("%FSLAX46Y46*%"))
            assertTrue("$suffix missing %MOMM*%", gbr.contains("%MOMM*%"))
            assertTrue("$suffix missing M02* EOF", gbr.trimEnd().endsWith("M02*"))
        }

        // Top copper must contain aperture definitions, pad/via flashes (D03*), and track draws (D01*)
        val fCu = unzipped.entries.first { it.key.endsWith("F_Cu.gbr") }.value
        assertTrue(fCu.contains("%ADD10"))
        assertTrue(fCu.contains("D03*"))
        assertTrue(fCu.contains("D01*"))

        // Validate PTH & NPTH Excellon drill files
        val pth = unzipped.entries.first { it.key.endsWith("PTH.drl") }.value
        assertTrue(pth.startsWith("M48"))
        assertTrue(pth.contains("METRIC,TZ"))
        assertTrue(pth.contains("T01C0.400")) // 0.4mm via drill
        assertTrue(pth.contains("T02C0.800")) // 0.8mm THT pad drill
        assertTrue(pth.trimEnd().endsWith("M30"))

        val npth = unzipped.entries.first { it.key.endsWith("NPTH.drl") }.value
        assertTrue(npth.startsWith("M48"))
        assertTrue(npth.trimEnd().endsWith("M30"))

        // Validate BOM & Centroid CSVs
        val bom = unzipped.entries.first { it.key.endsWith("BOM.csv") }.value
        assertTrue(bom.startsWith("Item,Quantity,References,Value,Footprint"))
        assertTrue(bom.contains("R1"))
        assertTrue(bom.contains("RES_AXIAL_0400"))

        val cpl = unzipped.entries.first { it.key.endsWith("CPL.csv") }.value
        assertTrue(cpl.startsWith("Ref,Val,Package,PosX(mm),PosY(mm),Rot,Side"))
        assertTrue(cpl.contains("R1,1k,RES_AXIAL_0400,20.0000,25.0000,0.0,Top"))

        // Validate README honesty (no false KiCad-compatible or manufacturer-ready claims)
        val readme = unzipped["README.txt"]!!
        assertFalse(readme.contains("KiCad compatible", ignoreCase = true))
        assertFalse(readme.contains("manufacturer-ready", ignoreCase = true))
    }
}
