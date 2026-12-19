package com.nexpcb.pro

import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.domain.model.LayerId
import com.nexpcb.pro.domain.model.PcbDocument
import com.nexpcb.pro.domain.model.UnitsNm
import com.nexpcb.pro.domain.usecase.PcbAutoRouterUseCase
import com.nexpcb.pro.domain.usecase.PcbDrcEngine
import com.nexpcb.pro.domain.usecase.SyncSchematicToPcbUseCase
import com.nexpcb.pro.engine.CircuitRouter
import com.nexpcb.pro.engine.SpiceSimulator
import com.nexpcb.pro.model.CircuitState
import com.nexpcb.pro.model.ComponentCategory
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.SYMBOL_SCALE
import com.nexpcb.pro.model.WireConnection
import com.nexpcb.pro.model.resolvePcb3D
import com.nexpcb.pro.util.ProjectStorage
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class NexPcbCoreTests {

    @Test
    fun componentLibrary_coversAll9CategoriesAnd3dPackages() {
        val allDefs = ComponentLibrary.catalog.values.flatten()
        assertEquals(10, ComponentCategory.values().size)
        assertTrue("Expected at least 105 standard components, got ${allDefs.size}", allDefs.size >= 105)

        allDefs.forEach { def ->
            assertTrue("${def.typeId} must have >=1 pin", def.pins.isNotEmpty())
            val pkg = def.resolvePcb3D()
            assertTrue("${def.typeId} 3D footprint name blank", pkg.footprintName.isNotBlank())
            assertTrue("${def.typeId} 3D dimensions must be > 0", pkg.lengthMm > 0f && pkg.widthMm > 0f && pkg.heightMm > 0f)
        }
    }

    @Test
    fun drc_detectsMissingGroundAndMissingEndpoints() {
        val vdc = ComponentInstance("V1", ComponentLibrary.findDefinition("VDC"), 100f, 100f)
        val r1 = ComponentInstance("R1", ComponentLibrary.findDefinition("RES"), 300f, 100f)
        val badWire = WireConnection("W1", "V1", "R1", fromPinId = "", toPinId = "1")

        val res = SpiceSimulator.runDrc(listOf(vdc, r1), listOf(badWire))
        assertFalse(res.isValid)
        assertTrue(res.errors.any { it.contains("GND") })
        assertTrue(res.errors.any { it.contains("endpoint") })
    }

    @Test
    fun netlistCompiler_doesNotInjectFakeVccAndEmitsAllPins() {
        val r1 = ComponentInstance("R1", ComponentLibrary.findDefinition("RES"), 100f, 100f, value = "1kΩ")
        val pot = ComponentInstance("VR1", ComponentLibrary.findDefinition("POT"), 300f, 100f, value = "10kΩ")
        val gnd = ComponentInstance("G1", ComponentLibrary.findDefinition("GND"), 300f, 300f)
        val wires = listOf(
            WireConnection("W1", "R1", "VR1", fromPinId = "2", toPinId = "1"),
            WireConnection("W2", "VR1", "G1", fromPinId = "2", toPinId = "1")
        )

        val netlist = SpiceSimulator.compileCanvasNetlist(listOf(r1, pot, gnd), wires)
        assertFalse("Must not inject fake VCC_SYS", netlist.contains("VCC_SYS"))
        assertFalse("First component R1.1 must not be forced to VCC", netlist.contains("R1|RES|1kΩ|VCC,"))
        // POT has 3 pins (1, W, 2) -> must emit 3 comma-separated nodes
        val potLine = netlist.lines().first { it.startsWith("VR1|POT|") }
        assertEquals(3, potLine.split("|")[3].split(",").size)
    }

    @Test
    fun router_validatesEndpointsAndRoutesOrthogonally() {
        val r1 = ComponentInstance("R1", ComponentLibrary.findDefinition("RES"), 200f, 200f)
        val r2 = ComponentInstance("R2", ComponentLibrary.findDefinition("RES"), 500f, 200f)
        val obstacle = ComponentInstance("C1", ComponentLibrary.findDefinition("CAP_POL"), 350f, 200f)
        val comps = listOf(r1, obstacle, r2)

        // Blank pin rejected
        assertFalse(CircuitRouter.validateWireEndpoints("R1", "", "R2", "1", comps, emptyList()).isValid)
        // Self-loop rejected
        assertFalse(CircuitRouter.validateWireEndpoints("R1", "1", "R1", "1", comps, emptyList()).isValid)
        // Valid endpoints accepted
        assertTrue(CircuitRouter.validateWireEndpoints("R1", "2", "R2", "1", comps, emptyList()).isValid)

        val pA = r1.getPinAnchor("2", SYMBOL_SCALE)
        val pB = r2.getPinAnchor("1", SYMBOL_SCALE)
        val path = CircuitRouter.routeOrthogonal(pA, pB, comps)
        assertTrue(path.size >= 2)
        for (i in 0 until path.size - 1) {
            val dx = abs(path[i].x - path[i + 1].x)
            val dy = abs(path[i].y - path[i + 1].y)
            assertTrue("Segment must be orthogonal", dx < 1f || dy < 1f)
        }
    }

    @Test
    fun spiceCirExport_producesValidSpice3Format() {
        val v1 = ComponentInstance("V1", ComponentLibrary.findDefinition("VDC"), 100f, 100f, voltageStr = "12V")
        val r1 = ComponentInstance("R1", ComponentLibrary.findDefinition("RES"), 300f, 100f, value = "1kΩ")
        val g1 = ComponentInstance("G1", ComponentLibrary.findDefinition("GND"), 300f, 300f)
        val wires = listOf(
            WireConnection("W1", "V1", "R1", fromPinId = "2", toPinId = "1"),
            WireConnection("W2", "V1", "G1", fromPinId = "1", toPinId = "1"),
            WireConnection("W3", "R1", "G1", fromPinId = "2", toPinId = "1")
        )
        val state = CircuitState("TestDivider", listOf(v1, r1, g1), wires)
        val netlist = SpiceSimulator.compileCanvasNetlist(state.components, state.wires)
        val cir = ProjectStorage.generateStandardSpiceCir(state, netlist)

        assertTrue(cir.contains(".tran 1m 50m"))
        assertTrue(cir.contains(".end"))
        assertTrue(cir.contains("V1 "))
        assertTrue(cir.contains("R1 "))
        assertFalse("SPICE3 .cir must not contain Unicode Ohm symbol", cir.contains("Ω"))
        assertEquals("1k", ProjectStorage.normalizeSpice3Value("1kΩ"))
        assertEquals("10u", ProjectStorage.normalizeSpice3Value("10µF"))
        assertEquals("10MEG", ProjectStorage.normalizeSpice3Value("10MΩ"))
    }

    @Test
    fun drc_detectsShortedSourceAndPartialPinWarning() {
        val v1 = ComponentInstance("V1", ComponentLibrary.findDefinition("VDC"), 100f, 100f)
        val g1 = ComponentInstance("G1", ComponentLibrary.findDefinition("GND"), 100f, 300f)
        val r1 = ComponentInstance("R1", ComponentLibrary.findDefinition("RES"), 300f, 100f)
        val wires = listOf(
            WireConnection("W1", "V1", "G1", fromPinId = "2", toPinId = "1"),
            WireConnection("W2", "V1", "G1", fromPinId = "1", toPinId = "1"),
            WireConnection("W3", "V1", "R1", fromPinId = "2", toPinId = "1")
        )
        val drc = SpiceSimulator.runDrc(listOf(v1, g1, r1), wires)
        assertFalse(drc.isValid)
        assertTrue(drc.errors.any { it.contains("chập") })
        assertTrue(drc.warnings.any { it.contains("R1") && it.contains("1/2") })
    }

    @Test
    fun intelHexValidator_acceptsValidAvrBlinkAndRejectsCorruptChecksum() {
        val (ok, msg) = SpiceSimulator.validateIntelHex(SpiceSimulator.SAMPLE_AVR_BLINK_HEX)
        assertTrue("Sample AVR Blink HEX must pass checksum: $msg", ok)

        val badChecksum = ":10000000259A219A2D9A299A0FEF0A95F1F72D9800\n:00000001FF\n"
        val (badOk, badMsg) = SpiceSimulator.validateIntelHex(badChecksum)
        assertFalse(badOk)
        assertTrue(badMsg.contains("checksum"))
    }

    @Test
    fun router_neverTunnelsUnderSourceOrTargetComponentBody() {
        // Exact user bug reproduction: C2 (1540, 520, rot=90) Pin 1 (UP) -> R1 (1780, 480, rot=90) Pin 1 (UP)
        val c2 = ComponentInstance("C2", ComponentLibrary.findDefinition("CAP_CER"), 1540f, 520f, rotation = 90, value = "100nF")
        val r1 = ComponentInstance("R1", ComponentLibrary.findDefinition("RES"), 1780f, 480f, rotation = 90, value = "330Ω")
        val comps = listOf(c2, r1)

        val pC2 = c2.getPinAnchor("1", SYMBOL_SCALE)
        val pR1 = r1.getPinAnchor("1", SYMBOL_SCALE)
        val path = CircuitRouter.routeOrthogonal(pC2, pR1, comps)

        assertTrue("Expected multi-segment U-channel above R1, got $path", path.size >= 3)
        // Must leave C2.1 going strictly UP (smaller Y)
        assertTrue("First segment must go UP from C2.1 (${pC2.worldY}), got ${path[1]}", path[1].y < pC2.worldY - 10f)
        // Must enter R1.1 strictly from ABOVE (smaller Y than R1.1 tip, NEVER from inside R1's zig-zag body!)
        val preEnd = path[path.size - 2]
        assertEquals(pR1.worldX, preEnd.x, 0.5f)
        assertTrue("Last segment must approach R1.1 (${pR1.worldY}) from ABOVE, got $preEnd", preEnd.y < pR1.worldY - 10f)

        // Verify none of the horizontal segments cut across R1's or C2's body box
        val r1Box = r1.getBoundingBox(SYMBOL_SCALE)
        for (i in 0 until path.size - 1) {
            val a = path[i]; val b = path[i + 1]
            if (abs(a.y - b.y) < 1f) {
                assertFalse(
                    "Horizontal wire y=${a.y} must never pass inside R1 body [${r1Box.top}..${r1Box.bottom}]",
                    a.y >= r1Box.top && a.y <= r1Box.bottom && maxOf(a.x, b.x) >= r1Box.left && minOf(a.x, b.x) <= r1Box.right
                )
            }
        }
    }

    @Test
    fun pcbAutoRouter_poursGndShieldPlane_usesWidePowerTraces_andPassesZeroDrc() {
        val psuState = ComponentLibrary.buildTemplateCircuit("rectifier_filter", "PSU_Test")
        val doc = ProjectRepository.fromLegacyCircuitState(psuState)
        val synced = SyncSchematicToPcbUseCase.execute(doc.schematic, PcbDocument()).updatedPcb

        val routed = PcbAutoRouterUseCase.executeCompactAutoRoute(synced, includeGndPour = true)
        val drc = PcbDrcEngine.analyze(routed)

        // 1. B.Cu Ground Shielding Plane must exist
        assertTrue("Expected B.Cu GND shielding zone", routed.zones.any { it.layer == LayerId.B_CU && it.netName == "0" })
        // 2. Power traces (+15V_RAW, +5V_REG) must be wide (1.15mm) vs Signal (LED_ANODE = 0.45mm)
        val pwrTrack = routed.tracks.first { it.netName == "+15V_RAW" }
        val sigTrack = routed.tracks.first { it.netName == "LED_ANODE" }
        assertEquals(UnitsNm.mm(1.15), pwrTrack.widthNm)
        assertEquals(UnitsNm.mm(0.45), sigTrack.widthNm)
        assertTrue("Power trace must be >2.5x wider than signal trace", pwrTrack.widthNm > sigTrack.widthNm * 2)
        // 3. Zero unrouted airwires and zero DRC errors
        assertEquals("Expected 0 unrouted airwires, got ${drc.ratsnest}", 0, drc.ratsnest.size)
        assertEquals("Expected 0 DRC errors, got ${drc.markers}", 0, drc.errorCount)
    }

    @Test
    fun router_sameComponentPins_routesAroundOwnBody_withoutRemoteDetour() {
        val q1 = ComponentInstance("Q1", ComponentLibrary.findDefinition("BJT_NPN"), 500f, 300f)
        val base = q1.getPinAnchor("B", SYMBOL_SCALE)
        val collector = q1.getPinAnchor("C", SYMBOL_SCALE)
        val path = CircuitRouter.routeOrthogonal(base, collector, listOf(q1))

        assertTrue("same-component pin short needs a perimeter route", path.size >= 4)
        val box = q1.getBoundingBox(SYMBOL_SCALE)
        assertTrue(
            "route must leave the Q1 body before joining the other pin: $path",
            path.drop(1).dropLast(1).any {
                it.x < box.left - 10f || it.x > box.right + 10f ||
                    it.y < box.top - 10f || it.y > box.bottom + 10f
            }
        )
    }

    @Test
    fun solverAwareDrc_reportsBjtBaseSupplyAndMotorFlybackGuidance() {
        val vcc = ComponentInstance("VCC1", ComponentLibrary.findDefinition("VCC"), 100f, 100f)
        val q1 = ComponentInstance("Q1", ComponentLibrary.findDefinition("BJT_NPN"), 300f, 100f)
        val motor = ComponentInstance("M1", ComponentLibrary.findDefinition("MOTOR_DC"), 500f, 100f)
        val gnd = ComponentInstance("G1", ComponentLibrary.findDefinition("GND"), 500f, 300f)
        val result = SpiceSimulator.runDrc(
            listOf(vcc, q1, motor, gnd),
            listOf(
                WireConnection("W1", "VCC1", "Q1", fromPinId = "1", toPinId = "B"),
                WireConnection("W2", "Q1", "M1", fromPinId = "C", toPinId = "1"),
                WireConnection("W3", "Q1", "G1", fromPinId = "E", toPinId = "1"),
                WireConnection("W4", "M1", "G1", fromPinId = "2", toPinId = "1")
            )
        )
        assertTrue(result.diagnostics.any { it.code == "BJT_BASE_DIRECT_SUPPLY" && it.componentId == "Q1" })
        assertTrue(result.diagnostics.any { it.code == "MOTOR_MISSING_FLYBACK_DIODE" && it.componentId == "M1" })
        assertTrue(result.warnings.any { it.contains("base") })
        assertTrue(result.warnings.any { it.contains("flyback") })
    }
}
