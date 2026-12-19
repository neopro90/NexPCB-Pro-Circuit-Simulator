package com.nexpcb.pro.domain

import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.model.CircuitState
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.WireConnection
import org.junit.Assert.*
import org.junit.Test

class Phase1DomainModelTests {

    @Test
    fun unitsNm_exactIntegerConversionsAndRotation() {
        assertEquals(1_000_000L, UnitsNm.mm(1))
        assertEquals(2_540_000L, UnitsNm.mil(100.0))
        assertEquals(25.4, UnitsNm.toMm(UnitsNm.NM_PER_INCH), 1e-6)

        val p90 = UnitsNm.transformRelative(UnitsNm.mm(5.0), 0L, 900, mirrorX = false)
        assertEquals(0L, p90.xNm)
        assertEquals(UnitsNm.mm(5.0), p90.yNm)

        val pMirrored = UnitsNm.transformRelative(UnitsNm.mm(2.54), UnitsNm.mm(1.0), 0, mirrorX = true)
        assertEquals(UnitsNm.mm(-2.54), pMirrored.xNm)
        assertEquals(UnitsNm.mm(1.0), pMirrored.yNm)
    }

    @Test
    fun allPcbCapableCatalogComponents_haveExplicitFootprintsInCatalog() {
        val allDefs = ComponentLibrary.catalog.values.flatten()
        for (def in allDefs) {
            if (def.isPcbCapable) {
                assertNotNull("${def.typeId} is PCB-capable and must have explicit defaultFootprintId", def.defaultFootprintId)
                val fp = FootprintLibrary.findById(def.defaultFootprintId)
                assertNotNull("Footprint ${def.defaultFootprintId} for ${def.typeId} must exist in FootprintLibrary", fp)
                assertTrue(
                    "Footprint ${fp!!.footprintId} has ${fp.pads.size} pads, but ${def.typeId} needs ${def.pins.size}",
                    fp.pads.size >= def.pins.size
                )
            } else {
                assertNull("${def.typeId} is virtual-only and should have null footprintId", def.defaultFootprintId)
            }
        }
    }

    @Test
    fun projectRepository_v3SerializationRoundTrip_preservesExactNanometreValuesAndStableIds() {
        val fp = FootprintInstance(
            id = "FP_R1",
            symbolId = "R1",
            refDes = "R1",
            value = "10k",
            footprintId = "RES_AXIAL_0400",
            xNm = 25_400_123L,
            yNm = 18_750_456L,
            rotationDeciDeg = 900,
            side = BoardSide.BOTTOM,
            padNets = mapOf("1" to "VCC_5V", "2" to "NODE_A")
        )
        val track = TrackSegment(
            id = "TR_1",
            netName = "VCC_5V",
            layer = LayerId.F_CU,
            startXNm = 10_000_000L,
            startYNm = 12_000_000L,
            endXNm = 25_400_123L,
            endYNm = 18_750_456L,
            widthNm = 800_000L
        )
        val via = Via(
            id = "VIA_1",
            netName = "NODE_A",
            xNm = 30_000_000L,
            yNm = 20_000_000L,
            diameterNm = 800_000L,
            drillNm = 400_000L
        )
        val zone = CopperZone(
            id = "ZN_GND",
            netName = "0",
            layer = LayerId.B_CU,
            outlineVerticesNm = listOf(
                PointNm(0L, 0L),
                PointNm(80_000_000L, 0L),
                PointNm(80_000_000L, 60_000_000L),
                PointNm(0L, 60_000_000L)
            )
        )
        val doc = ProjectDocument(
            projectId = "proj_test_01",
            projectName = "Test RC Board",
            schematic = SchematicDocument(
                symbols = listOf(
                    SymbolInstance("R1", "R1", "RES", "10k", "RES_AXIAL_0400", 20_000L, 30_000L, 0, false)
                )
            ),
            pcb = PcbDocument(
                initialized = true,
                boardOutline = BoardOutline.rectangle(0L, 0L, UnitsNm.mm(80), UnitsNm.mm(60)),
                footprints = listOf(fp),
                tracks = listOf(track),
                vias = listOf(via),
                zones = listOf(zone)
            )
        )

        val json = ProjectRepository.serializeToJson(doc)
        val restored = ProjectRepository.deserializeFromJson(json)

        assertEquals(ProjectDocument.CURRENT_SCHEMA_VERSION, restored.schemaVersion)
        assertEquals("proj_test_01", restored.projectId)
        assertEquals(1, restored.pcb.footprints.size)
        val rFp = restored.pcb.footprints.first()
        assertEquals(25_400_123L, rFp.xNm)
        assertEquals(18_750_456L, rFp.yNm)
        assertEquals(BoardSide.BOTTOM, rFp.side)
        assertEquals("VCC_5V", rFp.padNets["1"])
        assertEquals(800_000L, restored.pcb.tracks.first().widthNm)
        assertEquals(400_000L, restored.pcb.vias.first().drillNm)
        assertEquals(4, restored.pcb.zones.first().outlineVerticesNm.size)
    }

    @Test
    fun projectRepository_migratesLegacyV2JsonSafelyWithoutDataLoss() {
        val legacyJson = """
            {
              "version": 2,
              "projectName": "Legacy RC",
              "components": [
                {"id": "V1", "typeId": "VDC", "x": 120.0, "y": 200.0, "rotation": 0, "isFlipped": false, "value": "5V", "voltageStr": "5V"},
                {"id": "R1", "typeId": "RES", "x": 320.0, "y": 200.0, "rotation": 90, "isFlipped": false, "value": "1kΩ"},
                {"id": "G1", "typeId": "GND", "x": 320.0, "y": 400.0, "rotation": 0, "isFlipped": false, "value": "0V"}
              ],
              "wires": [
                {"id": "W1", "fromCompId": "V1", "toCompId": "R1", "netName": "+5V", "fromPinId": "2", "toPinId": "1"},
                {"id": "W2", "fromCompId": "R1", "toCompId": "G1", "netName": "GND", "fromPinId": "2", "toPinId": "1"}
              ]
            }
        """.trimIndent()

        val migrated = ProjectRepository.deserializeFromJson(legacyJson)
        assertEquals(3, migrated.schemaVersion)
        assertEquals(3, migrated.schematic.symbols.size)
        assertEquals("RES_AXIAL_0400", migrated.schematic.symbols.first { it.id == "R1" }.footprintId)
        assertNull(migrated.schematic.symbols.first { it.id == "G1" }.footprintId)
        assertFalse("Migrated legacy project starts with uninitialized PCB until first sync", migrated.pcb.initialized)

        val backToLegacy: CircuitState = ProjectRepository.toLegacyCircuitState(migrated)
        assertEquals(3, backToLegacy.components.size)
        assertEquals(2, backToLegacy.wires.size)
    }
}
