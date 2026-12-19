package com.nexpcb.pro.domain

import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.domain.usecase.PcbAutoRouterUseCase
import com.nexpcb.pro.domain.usecase.PcbDrcEngine
import com.nexpcb.pro.domain.usecase.SyncSchematicToPcbUseCase
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.ProductionPartLibrary
import com.nexpcb.pro.ui.util.ResistorColorCode
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class Phase9LibraryAndCompactPcbTests {

    // IEC 60062 reference colors (ARGB) to compare against decode4Bands output
    private val black = 0xFF000000.toInt()

    @Test
    fun resistorColorCode_decodesIecBandsAndEiaSmdCodes() {
        assertEquals("331", ResistorColorCode.encodeSmd3Digit("330Ω"))
        assertEquals("471", ResistorColorCode.encodeSmd3Digit("470Ω"))
        assertEquals("223", ResistorColorCode.encodeSmd3Digit("22kΩ"))
        assertEquals("472", ResistorColorCode.encodeSmd3Digit("4k7"))
        assertEquals("102", ResistorColorCode.encodeSmd3Digit("1kΩ"))

        val b22k = ResistorColorCode.decode4Bands("22kΩ")
        val b470 = ResistorColorCode.decode4Bands("470Ω")
        assertEquals(4, b22k.size)
        // 22k = Red-Red-Orange-Gold: digit1 == digit2
        assertEquals(b22k[0], b22k[1])
        assertNotEquals(b22k[0], b22k[2])
        // 470 = Yellow-Violet-Brown-Gold: tolerance band identical across values (Gold)
        assertEquals(b22k[3], b470[3])
        assertNotEquals(b470[0], b470[1])
        assertEquals(22000.0, ResistorColorCode.parseOhms("22kΩ")!!, 1e-6)
        assertEquals(4700.0, ResistorColorCode.parseOhms("4k7")!!, 1e-6)
    }

    @Test
    fun everyCatalogPin_protrudesOutsideSafeBox_andIcPinsUseTwoOrFourRows() {
        val all = ComponentLibrary.catalog.values.flatten()
        for (def in all) {
            val halfW = def.bodyWidth / 2f
            val halfH = def.bodyHeight / 2f
            for (pin in def.pins) {
                val outX = abs(pin.offsetX) - halfW
                val outY = abs(pin.offsetY) - halfH
                assertTrue(
                    "${def.typeId}.${pin.id} (${pin.offsetX},${pin.offsetY}) must extend >= 4 units outside SafeBox ${def.bodyWidth}x${def.bodyHeight}",
                    maxOf(outX, outY) >= 4f
                )
            }
            assertEquals("${def.typeId} pin ids must be unique", def.pins.size, def.pins.map { it.id }.toSet().size)
        }
        // 2-row DIP/SOIC ICs: every pin on left/right edge only
        for (t in listOf("NE555", "ATMEGA328P", "IC_74HC595", "AT89C51", "ESP32", "STEP_DRIVER", "LCD_1602")) {
            val d = ComponentLibrary.findDefinition(t)
            assertTrue("$t must be strictly 2-row", d.pins.all { abs(it.offsetX) > d.bodyWidth / 2f })
        }
        // 4-row QFP MCUs: pins on all 4 sides, 4 per side, matching QFP-16_4ROW pad count
        for (t in listOf("STM32F103", "ATMEGA2560")) {
            val d = ComponentLibrary.findDefinition(t)
            val h = d.bodyWidth / 2f
            assertEquals(4, d.pins.count { it.offsetX < -h })
            assertEquals(4, d.pins.count { it.offsetX > h })
            assertEquals(4, d.pins.count { it.offsetY < -h })
            assertEquals(4, d.pins.count { it.offsetY > h })
            assertEquals(16, FootprintLibrary.findById("QFP-16_4ROW")!!.pads.size)
        }
        // Simulator-critical pin ORDER preserved (SpiceEngine reads nodes by index)
        assertEquals(listOf("TRIG", "THRES", "DIS", "OUT", "CTRL", "VCC", "RST", "GND"), ComponentLibrary.findDefinition("NE555").pins.map { it.id })
        assertEquals(listOf("IN", "RX", "TX", "PWM", "D13", "D2", "VCC", "GND"), ComponentLibrary.findDefinition("ATMEGA328P").pins.map { it.id })
        assertEquals(listOf("IN", "GND", "OUT"), ComponentLibrary.findDefinition("REG_7805").pins.map { it.id })
    }

    @Test
    fun worldPinDirection_pointsOutwardFromSafeBox_forRotatedRegulator() {
        val reg = ComponentInstance("REG1", ComponentLibrary.findDefinition("REG_7805"), 500f, 400f)
        val pins = reg.getWorldPins().associateBy { it.pinId }
        assertEquals(-1f, pins["IN"]!!.dirX, 0f)
        assertEquals(1f, pins["OUT"]!!.dirX, 0f)
        assertEquals(1f, pins["GND"]!!.dirY, 0f)
        val bbox = reg.getBoundingBox()
        assertTrue(pins["IN"]!!.worldX < bbox.left - 5f)
        assertTrue(pins["OUT"]!!.worldX > bbox.right + 5f)
        assertTrue(pins["GND"]!!.worldY > bbox.bottom + 5f)
    }

    @Test
    fun footprintLibrary_offersThtAndSmdForCommonParts() {
        for (t in listOf("RES", "CAP_POL", "CAP_CER", "DIODE", "LED", "BJT_NPN", "MOSFET_N", "REG_7805", "BRIDGE_RECT", "NE555", "IC_74HC00", "STM32F103")) {
            val cands = FootprintLibrary.candidateFootprintsForType(t).filterNotNull()
            assertTrue("$t needs a THT option: $cands", cands.any { !FootprintLibrary.isSmdFootprint(it) })
            assertTrue("$t needs an SMD option: $cands", cands.any { FootprintLibrary.isSmdFootprint(it) })
            val smd = FootprintLibrary.preferredFootprintForMode(t, preferSmd = true)!!
            val def = ComponentLibrary.findDefinition(t)
            assertTrue("$t SMD footprint $smd must cover ${def.pins.size} pins", FootprintLibrary.findById(smd)!!.pads.size >= def.pins.size)
        }
    }

    @Test
    fun everyPcbCapableCatalogPart_hasResolvableDefaultFootprintAndPadCoverage() {
        val virtualTypes = setOf("GND", "VCC", "VCLOCK", "OSC_4CH", "DMM", "LOGIC_ANALYZER", "SPECTRUM_ANALYZER")
        for (def in ComponentLibrary.catalog.values.flatten()) {
            if (def.typeId in virtualTypes) {
                assertNull("${def.typeId} is virtual and must not have a PCB footprint", def.defaultFootprintId)
                continue
            }

            val footprintId = def.defaultFootprintId
            assertNotNull("${def.typeId} must declare a default footprint", footprintId)
            val footprint = FootprintLibrary.findById(footprintId)
            assertNotNull("${def.typeId} default footprint $footprintId must resolve", footprint)
            assertTrue(
                "${def.typeId} has ${def.pins.size} pins but $footprintId has only ${footprint!!.pads.size} pads",
                footprint.pads.size >= def.pins.size
            )

            val mappedPads = def.pins.mapIndexed {
                index, pin -> FootprintLibrary.mapPinToPadNumber(def.typeId, pin.id, index)
            }
            assertEquals("${def.typeId} pin-to-pad mapping must be unique", mappedPads.size, mappedPads.toSet().size)
            assertTrue(
                "${def.typeId} maps outside $footprintId: $mappedPads",
                mappedPads.all { pad -> footprint.pads.any { it.number == pad } }
            )
        }
    }

    @Test
    fun productionPartLibrary_hasUniqueMpnsAndProductionFootprintCoverage() {
        val parts = ProductionPartLibrary.parts
        assertTrue("Production catalog must contain a useful initial set", parts.size >= 12)
        assertEquals("Production part IDs must be unique", parts.size, parts.map { it.partId }.toSet().size)
        assertEquals("Production MPNs must be unique", parts.size, parts.map { it.mpn }.toSet().size)
        for (part in parts) {
            assertTrue("${part.partId} must resolve ${part.footprintId}", part.footprintResolves())
            val footprint = FootprintLibrary.findById(part.footprintId)!!
            assertTrue(
                "${part.partId} has ${part.pinCount} pins but ${part.footprintId} has ${footprint.pads.size} pads",
                footprint.pads.size >= part.pinCount
            )
            assertTrue("${part.partId} needs a vendor datasheet", part.datasheetUrl.startsWith("https://"))
            assertTrue("${part.partId} needs at least one rating", part.ratings.isNotEmpty())
        }
        assertEquals("ATmega328P production option must be findable", 1, ProductionPartLibrary.forGenericType("ATMEGA328P").size)
        assertEquals("STM32F103 production option must be findable", 1, ProductionPartLibrary.forGenericType("STM32F103").size)
        // Educational MCU symbols are intentionally not allowed to expose a
        // production MPN with a different physical pin count.
        assertTrue(
            "Educational ATMEGA328P symbol must not expose the 32-pin TQFP part",
            ProductionPartLibrary.forComponent(ComponentLibrary.findDefinition("ATMEGA328P")).isEmpty()
        )
    }

    private fun astablePcb(preferSmd: Boolean): PcbDocument {
        val st = ComponentLibrary.buildTemplateCircuit("astable_multi", "BJT_Test")
        val doc = ProjectRepository.fromLegacyCircuitState(st)
        val sch = doc.schematic.copy(symbols = doc.schematic.symbols.map { s ->
            if (!ComponentLibrary.findDefinition(s.typeId).isPcbCapable) s
            else s.copy(footprintId = FootprintLibrary.preferredFootprintForMode(s.typeId, preferSmd))
        })
        return SyncSchematicToPcbUseCase.execute(sch, PcbDocument()).updatedPcb
    }

    private fun areaMm2(p: PcbDocument): Double {
        val b = p.boardOutline.boundsNm()
        return UnitsNm.toMm(b.widthNm) * UnitsNm.toMm(b.heightNm)
    }

    @Test
    fun bjtAstable_tht_routesOnSingleLayer_zeroVias_zeroRatsnest_zeroDrcErrors() {
        val pcb = astablePcb(preferSmd = false)
        assertEquals(10, pcb.footprints.size)
        val routed = PcbAutoRouterUseCase.executeCompactAutoRoute(pcb, includeGndPour = false, singleLayerOnly = true, repackPlacement = true)
        val drc = PcbDrcEngine.analyze(routed)
        assertEquals("1-Layer must have 0 vias", 0, routed.vias.size)
        assertEquals("1-Layer must use exactly one copper layer", 1, routed.tracks.map { it.layer }.distinct().size)
        assertEquals("Ratsnest: ${drc.ratsnest}", 0, drc.ratsnest.size)
        assertEquals("DRC: ${drc.markers.filter { it.severity == DrcSeverity.ERROR }}", 0, drc.errorCount)
        println("THT 1-layer board area = ${areaMm2(routed)} mm2 (old 110x68 = 7480 mm2)")
        assertTrue("THT board must be far smaller than legacy 110x68mm", areaMm2(routed) < 7480.0 * 0.5)
    }

    @Test
    fun bjtAstable_smd_routesOnSingleLayer_andIsMuchSmallerThanTht() {
        val tht = PcbAutoRouterUseCase.executeCompactAutoRoute(astablePcb(false), includeGndPour = false, singleLayerOnly = true, repackPlacement = true)
        val smdIn = astablePcb(preferSmd = true)
        assertTrue(smdIn.footprints.all { FootprintLibrary.isSmdFootprint(it.footprintId) })
        val smd = PcbAutoRouterUseCase.executeCompactAutoRoute(smdIn, includeGndPour = false, singleLayerOnly = true, repackPlacement = true)
        val drc = PcbDrcEngine.analyze(smd)
        assertEquals(0, smd.vias.size)
        assertTrue(smd.tracks.all { it.layer == LayerId.F_CU })
        assertEquals("Ratsnest: ${drc.ratsnest}", 0, drc.ratsnest.size)
        assertEquals("DRC: ${drc.markers.filter { it.severity == DrcSeverity.ERROR }}", 0, drc.errorCount)
        println("SMD 1-layer area = ${areaMm2(smd)} mm2 vs THT ${areaMm2(tht)} mm2")
        assertTrue("SMD board must be smaller than THT board", areaMm2(smd) < areaMm2(tht))
    }
}
