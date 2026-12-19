package com.nexpcb.pro.integration

import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.domain.usecase.CommandHistory
import com.nexpcb.pro.domain.usecase.FunctionalCadCommand
import com.nexpcb.pro.domain.usecase.PcbDrcEngine
import com.nexpcb.pro.domain.usecase.SyncSchematicToPcbUseCase
import com.nexpcb.pro.export.fab.FabExportResult
import com.nexpcb.pro.export.fab.FabPackageExporter
import com.nexpcb.pro.viewmodel.ProjectWorkspaceViewModel
import com.nexpcb.pro.viewmodel.TrackPosture
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Phase 8 Definition-of-Done integration test:
 * schematic (RC network) -> footprint assignment -> Update PCB from schematic -> independent placement ->
 * 2-layer routing (F.Cu + via + B.Cu) with ratsnest decreasing to 0 -> DRC open/short/clearance/edge ->
 * clean DRC -> fabrication ZIP -> JSON save/reload round-trip -> undo/redo.
 */
class Phase8EndToEndPipelineTests {

    private val vm = ProjectWorkspaceViewModel() // only pure routing geometry (computeRoutedSegments) is used

    private fun rcSchematic(): SchematicDocument = SchematicDocument(
        symbols = listOf(
            SymbolInstance("R1", "R1", "RES", "10k", FootprintLibrary.defaultFootprintForType("RES"), 10_000L, 10_000L),
            SymbolInstance("C1", "C1", "CAP_CER", "100nF", FootprintLibrary.defaultFootprintForType("CAP_CER"), 30_000L, 10_000L),
            SymbolInstance("R2", "R2", "RES", "4k7", FootprintLibrary.defaultFootprintForType("RES"), 30_000L, 30_000L)
        ),
        wires = listOf(
            SchematicWire("W1", "R1", "2", "C1", "1", netLabel = "RC_OUT"),
            SchematicWire("W2", "C1", "2", "R2", "1", netLabel = "RC_MID"),
            SchematicWire("W3", "R2", "2", "R1", "1", netLabel = "RC_IN")
        )
    )

    private fun pad(pcb: PcbDocument, ref: String, num: String): ResolvedPad {
        val fp = pcb.footprints.first { it.refDes == ref }
        return fp.resolvePads(FootprintLibrary.findById(fp.footprintId)!!).first { it.padNumber == num }
    }

    private fun p(xMm: Double, yMm: Double) = PointNm(UnitsNm.mm(xMm), UnitsNm.mm(yMm))

    /** Places footprints on the PCB (independently of schematic coordinates) on a 60x50 mm board. */
    private fun placedPcb(): Pair<SchematicDocument, PcbDocument> {
        val sch = rcSchematic()
        val sync = SyncSchematicToPcbUseCase.execute(sch, PcbDocument())
        assertTrue(sync.updatedPcb.initialized)
        assertEquals(setOf("R1", "C1", "R2"), sync.updatedPcb.footprints.map { it.refDes }.toSet())
        assertTrue("All PCB-capable symbols must have footprints", sync.eco.unassignedSchematicSymbols.isEmpty())

        val pos = mapOf("R1" to (20.0 to 20.0), "C1" to (40.0 to 20.0), "R2" to (40.0 to 35.0))
        val pcb = sync.updatedPcb.copy(
            boardOutline = BoardOutline.rectangle(0L, 0L, UnitsNm.mm(60), UnitsNm.mm(50)),
            footprints = sync.updatedPcb.footprints.map { fp ->
                val (x, y) = pos.getValue(fp.refDes)
                fp.copy(xNm = UnitsNm.mm(x), yNm = UnitsNm.mm(y))
            }
        )
        return sch to pcb
    }

    private fun seg(net: String, layer: LayerId, w: Long, vararg pts: PointNm): List<TrackSegment> =
        pts.toList().zipWithNext().mapIndexed { i, (a, b) ->
            TrackSegment("T_${net}_${layer.name}_$i", net, layer, a.xNm, a.yNm, b.xNm, b.yNm, w)
        }

    private fun fullyRouted(pcb: PcbDocument): PcbDocument {
        val r1p1 = pad(pcb, "R1", "1"); val r1p2 = pad(pcb, "R1", "2")
        val c1p1 = pad(pcb, "C1", "1"); val c1p2 = pad(pcb, "C1", "2")
        val r2p1 = pad(pcb, "R2", "1"); val r2p2 = pad(pcb, "R2", "2")
        assertEquals(r1p2.netName, c1p1.netName)
        assertEquals(c1p2.netName, r2p1.netName)
        assertEquals(r2p2.netName, r1p1.netName)
        val netOut = r1p2.netName; val netMid = c1p2.netName; val netIn = r1p1.netName
        val w = { n: String -> pcb.rules.classForNet(n).trackWidthNm }

        // Net 1: straight F.Cu
        val t1 = vm.computeRoutedSegments(PointNm(r1p2.worldXNm, r1p2.worldYNm), PointNm(c1p1.worldXNm, c1p1.worldYNm),
            netOut, LayerId.F_CU, w(netOut), TrackPosture.DEG_45)
        // Net 2: F.Cu down to a via, then B.Cu with a 90° knee into R2.1
        val viaPt = PointNm(c1p2.worldXNm, UnitsNm.mm(28.0))
        val t2a = vm.computeRoutedSegments(PointNm(c1p2.worldXNm, c1p2.worldYNm), viaPt, netMid, LayerId.F_CU, w(netMid), TrackPosture.DEG_90)
        val t2b = vm.computeRoutedSegments(viaPt, PointNm(r2p1.worldXNm, r2p1.worldYNm), netMid, LayerId.B_CU, w(netMid), TrackPosture.DEG_90)
        val via = Via("V_MID", netMid, viaPt.xNm, viaPt.yNm,
            pcb.rules.classForNet(netMid).viaDiameterNm, pcb.rules.classForNet(netMid).viaDrillNm)
        // Net 3: B.Cu loop under the board
        val t3 = seg(netIn, LayerId.B_CU, w(netIn),
            PointNm(r2p2.worldXNm, r2p2.worldYNm), PointNm(r2p2.worldXNm, UnitsNm.mm(42.0)),
            PointNm(r1p1.worldXNm, UnitsNm.mm(42.0)), PointNm(r1p1.worldXNm, r1p1.worldYNm))
        return pcb.copy(tracks = t1 + t2a + t2b + t3, vias = listOf(via))
    }

    @Test
    fun definitionOfDone_schematicToPcbToRouteToDrcToFabToReload() {
        val (sch, placed) = placedPcb()

        // --- ratsnest drops monotonically while routing 2 layers ---
        val initial = PcbDrcEngine.analyze(placed)
        assertEquals(3, initial.ratsnest.size)
        assertTrue(initial.markers.any { it.ruleCode == DrcRuleCode.UNCONNECTED_NET && it.severity == DrcSeverity.ERROR })

        val routed = fullyRouted(placed)
        val netOut = pad(placed, "R1", "2").netName
        val netMid = pad(placed, "C1", "2").netName
        val stage1 = routed.copy(tracks = routed.tracks.filter { it.netName == netOut }, vias = emptyList())
        val stage2 = routed.copy(tracks = routed.tracks.filter { it.netName == netOut || it.netName == netMid })
        assertEquals(2, PcbDrcEngine.analyze(stage1).ratsnest.size)
        assertEquals(1, PcbDrcEngine.analyze(stage2).ratsnest.size)
        val clean = PcbDrcEngine.analyze(routed)
        assertEquals("Fully routed board must have 0 airwires", 0, clean.ratsnest.size)
        assertEquals("Clean board must have 0 DRC errors: ${clean.markers}", 0, clean.errorCount)
        assertEquals("Clean board must have 0 DRC warnings: ${clean.markers}", 0, clean.warningCount)
        assertTrue(routed.tracks.any { it.layer == LayerId.F_CU } && routed.tracks.any { it.layer == LayerId.B_CU })

        // --- DRC detects open / short / clearance / board edge ---
        val open = routed.copy(tracks = routed.tracks.filterNot { it.netName == netOut })
        assertTrue(PcbDrcEngine.analyze(open).markers.any { it.ruleCode == DrcRuleCode.UNCONNECTED_NET })

        val netIn = pad(placed, "R1", "1").netName
        val y20 = UnitsNm.mm(20.0)
        val short = routed.copy(tracks = routed.tracks +
            TrackSegment("T_SHORT", netIn, LayerId.F_CU, UnitsNm.mm(30.0), UnitsNm.mm(18.0), UnitsNm.mm(30.0), UnitsNm.mm(22.0), UnitsNm.mm(0.25)))
        assertTrue(PcbDrcEngine.analyze(short).markers.any { it.ruleCode == DrcRuleCode.SHORT_CIRCUIT && it.severity == DrcSeverity.ERROR })

        val trackW = routed.tracks.first { it.netName == netOut }.widthNm
        val gapY = y20 + trackW + UnitsNm.mm(0.10) // edge-to-edge gap = 0.10 mm + half-widths difference < 0.20 mm rule
        val clearance = routed.copy(tracks = routed.tracks +
            TrackSegment("T_CLR", netIn, LayerId.F_CU, UnitsNm.mm(29.0), gapY, UnitsNm.mm(33.0), gapY, trackW))
        assertTrue(PcbDrcEngine.analyze(clearance).markers.any { it.ruleCode == DrcRuleCode.CLEARANCE })

        val edge = routed.copy(vias = routed.vias + Via("V_EDGE", netIn, UnitsNm.mm(0.2), UnitsNm.mm(25.0)))
        assertTrue(PcbDrcEngine.analyze(edge).markers.any { it.ruleCode == DrcRuleCode.BOARD_EDGE_CLEARANCE })

        // --- fabrication package ---
        val doc = ProjectDocument(projectId = "dod_rc", projectName = "DoD_RC", schematic = sch, pcb = routed.copy(drcMarkers = clean.markers))
        assertTrue(FabPackageExporter.buildFabZip(doc.copy(pcb = open)) is FabExportResult.BlockedByDrcErrors)
        val fab = FabPackageExporter.buildFabZip(doc)
        assertTrue("Expected Success, got $fab", fab is FabExportResult.Success)
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream((fab as FabExportResult.Success).zipBytes)).use { z ->
            var e = z.nextEntry
            while (e != null) { names += e.name; e = z.nextEntry }
        }
        assertEquals(12, names.size)
        listOf("F_Cu.gbr", "B_Cu.gbr", "F_Mask.gbr", "B_Mask.gbr", "F_SilkS.gbr", "B_SilkS.gbr", "Edge_Cuts.gbr",
            "PTH.drl", "NPTH.drl").forEach { suf -> assertTrue("missing $suf in $names", names.any { it.endsWith(suf) }) }
        assertTrue(names.any { it.endsWith("-BOM.csv") })
        assertTrue("centroid / pick-and-place file missing", names.any { it.endsWith("-CPL.csv") })
        assertTrue(names.any { it == "README.txt" })
        assertTrue(names.any { it.endsWith("-NPTH.drl") } && names.count { it.endsWith("PTH.drl") } == 2)

        // --- save / reload preserves board outline, placement, tracks, vias, nets and rules ---
        val reloaded = ProjectRepository.deserializeFromJson(ProjectRepository.serializeToJson(doc))
        assertEquals(doc.pcb.boardOutline, reloaded.pcb.boardOutline)
        assertEquals(doc.pcb.footprints, reloaded.pcb.footprints)
        assertEquals(doc.pcb.tracks, reloaded.pcb.tracks)
        assertEquals(doc.pcb.vias, reloaded.pcb.vias)
        assertEquals(doc.pcb.rules, reloaded.pcb.rules)
        assertEquals(PcbDrcEngine.analyze(doc.pcb).ratsnest, PcbDrcEngine.analyze(reloaded.pcb).ratsnest)
    }

    @Test
    fun placementIsIndependent_andResyncKeepsUserCopperAndPositions() {
        val (sch, placed) = placedPcb()
        val routed = fullyRouted(placed)

        // Move schematic symbols far away -> PCB placement must NOT follow schematic coordinates
        val movedSch = sch.copy(symbols = sch.symbols.map { it.copy(xUm = it.xUm + 500_000L, yUm = it.yUm + 500_000L) })
        val resync = SyncSchematicToPcbUseCase.execute(movedSch, routed)
        routed.footprints.forEach { before ->
            val after = resync.updatedPcb.footprints.first { it.refDes == before.refDes }
            assertEquals(before.xNm, after.xNm); assertEquals(before.yNm, after.yNm)
            assertEquals(before.padNets, after.padNets)
        }
        assertEquals(routed.tracks.map { it.id }.toSet(), resync.updatedPcb.tracks.map { it.id }.toSet())
        assertEquals(routed.vias, resync.updatedPcb.vias)

        // Moving a footprint on the PCB never changes the schematic document
        val moved = routed.copy(footprints = routed.footprints.map { if (it.refDes == "R2") it.copy(xNm = it.xNm + UnitsNm.mm(3.0)) else it })
        assertNotEquals(routed.footprints, moved.footprints)
        assertEquals(sch, rcSchematic())

        // Deleting a schematic wire must NOT delete user tracks; they get flagged as conflicts instead
        val brokenSch = sch.copy(wires = sch.wires.filterNot { it.id == "W1" })
        val eco = SyncSchematicToPcbUseCase.execute(brokenSch, routed)
        assertEquals(routed.tracks.size, eco.updatedPcb.tracks.size)
        assertTrue("Removed net should mark track conflicts", eco.eco.conflictedTrackIds.isNotEmpty())
    }

    @Test
    fun undoRedo_restoresExactPcbState() {
        val (sch, placed) = placedPcb()
        val history = CommandHistory()
        val doc0 = ProjectDocument("u", "Undo", schematic = sch, pcb = placed)
        val doc1 = history.execute(doc0, FunctionalCadCommand("route") { it.copy(pcb = fullyRouted(it.pcb)) })
        assertTrue(doc1.pcb.tracks.isNotEmpty())
        val undone = history.undo(doc1)!!
        assertEquals(doc0, undone)
        val redone = history.redo(undone)!!
        assertEquals(doc1, redone)
    }
}
