package com.nexpcb.pro.domain

import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.domain.usecase.*
import org.junit.Assert.*
import org.junit.Test

class Phase2SyncAndErcTests {

    private fun buildRcSchematic(): SchematicDocument {
        val v1 = SymbolInstance("V1", "V1", "VDC", "5V", "HDR_1x02_P2.54mm", 10_000L, 20_000L)
        val r1 = SymbolInstance("R1", "R1", "RES", "1k", "RES_AXIAL_0400", 30_000L, 20_000L)
        val c1 = SymbolInstance("C1", "C1", "CAP_CER", "100nF", "CAP_DISC_P5mm", 50_000L, 30_000L)
        val g1 = SymbolInstance("G1", "G1", "GND", "0V", null, 50_000L, 50_000L)

        val wires = listOf(
            SchematicWire("W1", "V1", "2", "R1", "1", netLabel = "+5V"),
            SchematicWire("W2", "R1", "2", "C1", "1", netLabel = "RC_OUT"),
            SchematicWire("W3", "C1", "2", "G1", "1"),
            SchematicWire("W4", "V1", "1", "G1", "1")
        )
        return SchematicDocument(symbols = listOf(v1, r1, c1, g1), wires = wires)
    }

    @Test
    fun syncSchematicToPcb_rcCircuit_preservesUserPlacementAndFlagsEcoChangesWithoutDeletingTracks() {
        val sch = buildRcSchematic()

        // 1. Initial ERC & Netlist
        val erc = RunSchematicErcUseCase.execute(sch)
        assertTrue("Clean RC circuit must have 0 ERC errors, got $erc", erc.none { it.severity == ErcSeverity.ERROR })

        // 2. First sync -> initializes PCB with 3 physical footprints (V1, R1, C1; G1 is virtual)
        val sync1 = SyncSchematicToPcbUseCase.execute(sch, PcbDocument())
        assertTrue(sync1.updatedPcb.initialized)
        assertEquals(3, sync1.updatedPcb.footprints.size)
        assertEquals(listOf("V1", "R1", "C1"), sync1.eco.addedFootprints)
        assertTrue(sync1.eco.unassignedSchematicSymbols.isEmpty())

        // Verify R1 pad mapping: Pad 1 -> "+5V", Pad 2 -> "RC_OUT"
        val r1Fp = sync1.updatedPcb.footprints.first { it.refDes == "R1" }
        assertEquals("+5V", r1Fp.padNets["1"])
        assertEquals("RC_OUT", r1Fp.padNets["2"])

        // 3. User moves R1 on PCB independently and routes a user track on RC_OUT touching R1 Pad 2
        val movedXNm = UnitsNm.mm(42.0)
        val movedYNm = UnitsNm.mm(28.0)
        val movedR1 = r1Fp.copy(xNm = movedXNm, yNm = movedYNm)
        val pad2WorldX = movedXNm + UnitsNm.mm(5.08) // RES_AXIAL_0400 pad 2 relX = +5.08mm
        val userTrack = TrackSegment(
            id = "TR_USER_1",
            netName = "RC_OUT",
            layer = LayerId.F_CU,
            startXNm = pad2WorldX,
            startYNm = movedYNm,
            endXNm = UnitsNm.mm(55.0),
            endYNm = movedYNm,
            widthNm = UnitsNm.mm(0.25)
        )
        val pcbAfterUserEdit = sync1.updatedPcb.copy(
            footprints = sync1.updatedPcb.footprints.map { if (it.refDes == "R1") movedR1 else it },
            tracks = listOf(userTrack)
        )

        // 4. Modify schematic: rewire R1.2 directly to GND ("0"), delete C1, add unassigned R2 (null footprint)
        val r2Unassigned = SymbolInstance("R2", "R2", "RES", "4.7k", null, 60_000L, 20_000L)
        val modifiedSch = sch.copy(
            symbols = sch.symbols.filter { it.id != "C1" } + r2Unassigned,
            wires = listOf(
                SchematicWire("W1", "V1", "2", "R1", "1", netLabel = "+5V"),
                SchematicWire("W2_NEW", "R1", "2", "G1", "1"),
                SchematicWire("W4", "V1", "1", "G1", "1")
            )
        )

        // 5. Second sync -> ECO preserves moved R1 position, keeps user track (marked conflicted!), flags orphaned C1 & unassigned R2
        val sync2 = SyncSchematicToPcbUseCase.execute(modifiedSch, pcbAfterUserEdit, removeOrphanedFootprints = false)

        val r1AfterSync2 = sync2.updatedPcb.footprints.first { it.refDes == "R1" }
        assertEquals("PCB footprint X must remain independent of schematic", movedXNm, r1AfterSync2.xNm)
        assertEquals("PCB footprint Y must remain independent of schematic", movedYNm, r1AfterSync2.yNm)
        assertEquals("0", r1AfterSync2.padNets["2"])

        assertEquals(listOf("C1"), sync2.eco.orphanedFootprints)
        assertTrue(sync2.updatedPcb.footprints.first { it.refDes == "C1" }.isOrphanedFromSchematic)
        assertEquals(listOf("R2"), sync2.eco.unassignedSchematicSymbols)

        // User track was NOT deleted, and is flagged as conflicted because R1.2 changed from RC_OUT to "0"
        assertEquals(1, sync2.updatedPcb.tracks.size)
        assertTrue(sync2.updatedPcb.tracks.first().hasNetConflict)
        assertEquals(listOf("TR_USER_1"), sync2.eco.conflictedTrackIds)
    }

    @Test
    fun erc_detectsOutputConflictAndPowerShortToGnd() {
        val u1 = SymbolInstance("G_AND1", "U1", "GATE_AND", "AND", "DIP-14_W7.62mm", 10_000L, 10_000L)
        val u2 = SymbolInstance("G_OR1", "U2", "GATE_OR", "OR", "DIP-14_W7.62mm", 10_000L, 30_000L)
        val vcc = SymbolInstance("VCC1", "VCC1", "VCC", "5V", null, 0L, 0L, properties = mapOf("voltageStr" to "5V"))
        val gnd = SymbolInstance("GND1", "GND1", "GND", "0V", null, 0L, 40_000L)

        val sch = SchematicDocument(
            symbols = listOf(u1, u2, vcc, gnd),
            wires = listOf(
                SchematicWire("W_SHORT_OUT", "G_AND1", "Y", "G_OR1", "Y"),
                SchematicWire("W_SHORT_PWR", "VCC1", "1", "GND1", "1")
            )
        )

        val markers = RunSchematicErcUseCase.execute(sch)
        assertTrue(markers.any { it.code == "OUTPUT_CONFLICT" && it.severity == ErcSeverity.ERROR })
        assertTrue(markers.any { it.code == "POWER_SHORT_TO_GND" && it.severity == ErcSeverity.ERROR })
    }

    @Test
    fun commandHistory_executesUndoesAndRedoesDeterministically() {
        val history = CommandHistory()
        val initial = ProjectDocument(projectId = "p1", projectName = "Test")

        val cmd1 = FunctionalCadCommand("Add Track") { doc ->
            doc.copy(
                pcb = doc.pcb.copy(
                    tracks = doc.pcb.tracks + TrackSegment("T1", "N1", LayerId.F_CU, 0L, 0L, UnitsNm.mm(10), 0L, UnitsNm.mm(0.25))
                )
            )
        }
        val after1 = history.execute(initial, cmd1)
        assertEquals(1, after1.pcb.tracks.size)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)

        val undone = history.undo(after1)!!
        assertEquals(0, undone.pcb.tracks.size)
        assertTrue(history.canRedo)

        val redone = history.redo(undone)!!
        assertEquals(1, redone.pcb.tracks.size)
    }
}
