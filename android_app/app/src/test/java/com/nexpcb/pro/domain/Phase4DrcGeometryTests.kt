package com.nexpcb.pro.domain

import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.domain.usecase.PcbDrcEngine
import org.junit.Assert.*
import org.junit.Test

class Phase4DrcGeometryTests {

    private fun baseBoard(): BoardOutline =
        BoardOutline.rectangle(0L, 0L, UnitsNm.mm(80), UnitsNm.mm(60))

    @Test
    fun rule1_unconnectedNet_clearedWhen2LayerRouteWithViaCompletesContinuity() {
        // R1 at (20, 30), R2 at (50, 30); RES_AXIAL_0400 pad 1 is at relX = -5.08mm -> worldX = 14.92mm and 44.92mm
        val r1 = FootprintInstance("FP1", "R1", "R1", "1k", "RES_AXIAL_0400", UnitsNm.mm(20.0), UnitsNm.mm(30.0), padNets = mapOf("1" to "SIG_A"))
        val r2 = FootprintInstance("FP2", "R2", "R2", "1k", "RES_AXIAL_0400", UnitsNm.mm(50.0), UnitsNm.mm(30.0), padNets = mapOf("1" to "SIG_A"))

        val unrouted = PcbDocument(initialized = true, boardOutline = baseBoard(), footprints = listOf(r1, r2))
        val rep1 = PcbDrcEngine.analyze(unrouted)
        assertEquals(1, rep1.ratsnest.size)
        assertTrue(rep1.markers.any { it.ruleCode == DrcRuleCode.UNCONNECTED_NET })

        // Route F.Cu from R1.1 (14.92, 30) -> Via (30, 20) -> B.Cu -> R2.1 (44.92, 30)
        val tTop = TrackSegment("T1", "SIG_A", LayerId.F_CU, UnitsNm.mm(14.92), UnitsNm.mm(30.0), UnitsNm.mm(30.0), UnitsNm.mm(20.0), UnitsNm.mm(0.25))
        val via = Via("V1", "SIG_A", UnitsNm.mm(30.0), UnitsNm.mm(20.0), diameterNm = UnitsNm.mm(0.8), drillNm = UnitsNm.mm(0.4))
        val tBot = TrackSegment("T2", "SIG_A", LayerId.B_CU, UnitsNm.mm(30.0), UnitsNm.mm(20.0), UnitsNm.mm(44.92), UnitsNm.mm(30.0), UnitsNm.mm(0.25))

        val routed = unrouted.copy(tracks = listOf(tTop, tBot), vias = listOf(via))
        val rep2 = PcbDrcEngine.analyze(routed)
        assertEquals("Ratsnest must shrink to 0 after F.Cu + Via + B.Cu routing", 0, rep2.ratsnest.size)
        assertFalse(rep2.markers.any { it.ruleCode == DrcRuleCode.UNCONNECTED_NET })
        assertEquals("Cleanly routed board must have 0 DRC errors", 0, rep2.errorCount)
    }

    @Test
    fun rule2_and_rule3_shortCircuitAndClearanceBoundaryCases() {
        // Two parallel horizontal tracks of width 0.20mm (halfWidth = 0.10mm), minClearance = 0.20mm:
        // Required centerline spacing = 0.10 + 0.10 + 0.20 = 0.40mm.
        val tA = TrackSegment("TA", "NET_A", LayerId.F_CU, UnitsNm.mm(10), UnitsNm.mm(20.00), UnitsNm.mm(30), UnitsNm.mm(20.00), UnitsNm.mm(0.20))

        // Case A: Crossing / touching -> SHORT_CIRCUIT
        val tShort = TrackSegment("TB_S", "NET_B", LayerId.F_CU, UnitsNm.mm(20), UnitsNm.mm(15.00), UnitsNm.mm(20), UnitsNm.mm(25.00), UnitsNm.mm(0.20))
        val repShort = PcbDrcEngine.analyze(PcbDocument(true, baseBoard(), tracks = listOf(tA, tShort)))
        assertTrue(repShort.markers.any { it.ruleCode == DrcRuleCode.SHORT_CIRCUIT })

        // Case B: Centerline delta = 0.399mm -> gap = 0.199mm < 0.200mm -> CLEARANCE violation
        val tTooClose = TrackSegment("TB_C", "NET_B", LayerId.F_CU, UnitsNm.mm(10), UnitsNm.mm(20.399), UnitsNm.mm(30), UnitsNm.mm(20.399), UnitsNm.mm(0.20))
        val repClose = PcbDrcEngine.analyze(PcbDocument(true, baseBoard(), tracks = listOf(tA, tTooClose)))
        assertTrue(repClose.markers.any { it.ruleCode == DrcRuleCode.CLEARANCE })

        // Case C: Exact boundary centerline delta = 0.400mm -> gap = 0.200mm == minClearance -> PASS!
        val tExact = TrackSegment("TB_OK", "NET_B", LayerId.F_CU, UnitsNm.mm(10), UnitsNm.mm(20.400), UnitsNm.mm(30), UnitsNm.mm(20.400), UnitsNm.mm(0.20))
        val repExact = PcbDrcEngine.analyze(PcbDocument(true, baseBoard(), tracks = listOf(tA, tExact)))
        assertFalse(repExact.markers.any { it.ruleCode == DrcRuleCode.CLEARANCE || it.ruleCode == DrcRuleCode.SHORT_CIRCUIT })

        // Case D: Crossing on DIFFERENT layers (F.Cu vs B.Cu) without via -> PASS!
        val tBottom = tShort.copy(layer = LayerId.B_CU)
        val repDiffLayer = PcbDrcEngine.analyze(PcbDocument(true, baseBoard(), tracks = listOf(tA, tBottom)))
        assertFalse(repDiffLayer.markers.any { it.ruleCode == DrcRuleCode.SHORT_CIRCUIT || it.ruleCode == DrcRuleCode.CLEARANCE })
    }

    @Test
    fun rule4_and_rule5_trackWidthAndViaGeometryViolations() {
        val thinErr = TrackSegment("T_THIN", "SIG", LayerId.F_CU, UnitsNm.mm(10), UnitsNm.mm(10), UnitsNm.mm(20), UnitsNm.mm(10), UnitsNm.mm(0.12))
        val powerNarrowWarn = TrackSegment("T_PWR", "VCC_12V", LayerId.F_CU, UnitsNm.mm(10), UnitsNm.mm(15), UnitsNm.mm(20), UnitsNm.mm(15), UnitsNm.mm(0.30))
        val badVia = Via("V_BAD", "SIG", UnitsNm.mm(25), UnitsNm.mm(25), diameterNm = UnitsNm.mm(0.50), drillNm = UnitsNm.mm(0.40)) // ring = 0.05mm < 0.125mm

        val rep = PcbDrcEngine.analyze(PcbDocument(true, baseBoard(), tracks = listOf(thinErr, powerNarrowWarn), vias = listOf(badVia)))
        assertTrue(rep.markers.any { it.ruleCode == DrcRuleCode.TRACK_WIDTH && it.severity == DrcSeverity.ERROR })
        assertTrue(rep.markers.any { it.ruleCode == DrcRuleCode.TRACK_WIDTH && it.severity == DrcSeverity.WARNING })
        assertTrue(rep.markers.any { it.ruleCode == DrcRuleCode.VIA_GEOMETRY && it.severity == DrcSeverity.ERROR })
    }

    @Test
    fun rule6_7_8_9_edgeClearanceCourtyardSilkOverPadDanglingAndZeroLength() {
        // Near top board edge (y = 0.15mm with width 0.20mm -> gap = 0.05mm < 0.30mm edge rule)
        val edgeTrack = TrackSegment("T_EDGE", "N1", LayerId.F_CU, UnitsNm.mm(10), UnitsNm.mm(0.15), UnitsNm.mm(20), UnitsNm.mm(0.15), UnitsNm.mm(0.20))
        val zeroTrack = TrackSegment("T_ZERO", "N1", LayerId.F_CU, UnitsNm.mm(15), UnitsNm.mm(15), UnitsNm.mm(15), UnitsNm.mm(15), UnitsNm.mm(0.25))

        // Overlapping courtyards on TOP side (SMD_0805 courtyardWidth = 3.4mm)
        val fp1 = FootprintInstance("F1", "R1", "R1", "1k", "SMD_0805", UnitsNm.mm(30.0), UnitsNm.mm(30.0))
        val fp2Overlap = FootprintInstance("F2", "R2", "R2", "1k", "SMD_0805", UnitsNm.mm(32.0), UnitsNm.mm(30.0))
        // Opposite side does NOT collide
        val fp3Bottom = FootprintInstance("F3", "R3", "R3", "1k", "SMD_0805", UnitsNm.mm(30.0), UnitsNm.mm(30.0), side = BoardSide.BOTTOM)

        // Silkscreen text placed directly over fp1 pad 1 at (29.0mm, 30.0mm)
        val silkOnPad = PcbText("TXT1", "SILK_HIT", LayerId.F_SILKS, UnitsNm.mm(29.0), UnitsNm.mm(30.0))

        val rep = PcbDrcEngine.analyze(
            PcbDocument(
                initialized = true,
                boardOutline = baseBoard(),
                footprints = listOf(fp1, fp2Overlap, fp3Bottom),
                tracks = listOf(edgeTrack, zeroTrack),
                texts = listOf(silkOnPad)
            )
        )

        assertTrue(rep.markers.any { it.ruleCode == DrcRuleCode.BOARD_EDGE_CLEARANCE })
        assertTrue(rep.markers.any { it.ruleCode == DrcRuleCode.INVALID_GEOMETRY })
        assertTrue(rep.markers.any { it.ruleCode == DrcRuleCode.DANGLING_TRACK })
        assertTrue(rep.markers.any { it.ruleCode == DrcRuleCode.COURTYARD_OVERLAP && it.entityIds.containsAll(listOf("F1", "F2")) })
        assertFalse(rep.markers.any { it.ruleCode == DrcRuleCode.COURTYARD_OVERLAP && it.entityIds.contains("F3") })
        assertTrue(rep.markers.any { it.ruleCode == DrcRuleCode.SILK_OVER_PAD })
    }
}
