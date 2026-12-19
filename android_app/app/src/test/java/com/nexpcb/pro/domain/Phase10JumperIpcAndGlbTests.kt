package com.nexpcb.pro.domain

import androidx.compose.ui.graphics.Color
import com.nexpcb.pro.data.CustomComponentEntry
import com.nexpcb.pro.data.CustomPinSpec
import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.footprint.Ipc7351FootprintGenerator
import com.nexpcb.pro.domain.footprint.Ipc7351Recipe
import com.nexpcb.pro.domain.footprint.IpcDensityLevel
import com.nexpcb.pro.domain.footprint.IpcPackageFamily
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.domain.usecase.PcbAutoRouterUseCase
import com.nexpcb.pro.domain.usecase.PcbDrcEngine
import com.nexpcb.pro.domain.usecase.PcbSingleLayerJumperPlanner
import com.nexpcb.pro.domain.usecase.SyncSchematicToPcbUseCase
import com.nexpcb.pro.export.fab.GerberExporter
import com.nexpcb.pro.model.ComponentCategory
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.ui.gl3d.Model3dLoader
import com.nexpcb.pro.ui.gl3d.PcbGl3dSceneBuilder
import com.nexpcb.pro.ui.util.ResistorColorCode
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class Phase10JumperIpcAndGlbTests {

    @Test
    fun k33NonPlanarCircuit_autoInserts0OhmJumper_backAnnotatesSchematic_andGeneratesDrcCleanTeardrops() {
        val circuit = ComponentLibrary.buildTemplateCircuit("k33_nonplanar_1layer", "K33 NonPlanar Test")
        val initialDoc = ProjectRepository.fromLegacyCircuitState(circuit)
        val synced = SyncSchematicToPcbUseCase.execute(initialDoc.schematic, initialDoc.pcb)
        val docReady = initialDoc.copy(pcb = synced.updatedPcb)

        // 1. Pure 1-Layer route WITHOUT jumpers must leave >= 1 unrouted airwire (K_{3,3} is non-planar!)
        val pure1Layer = PcbAutoRouterUseCase.executeCompactAutoRoute(
            pcb = docReady.pcb,
            includeGndPour = false,
            singleLayerOnly = true,
            repackPlacement = true
        )
        val pureDrc = PcbDrcEngine.analyze(pure1Layer)
        assertTrue("K_{3,3} without jumpers cannot be 100% routed on 1 layer", pureDrc.ratsnest.isNotEmpty())

        // 2. Run Single-Layer 0Ω Jumper + Teardrop Planner
        val res = PcbSingleLayerJumperPlanner.executeSingleLayerWithJumpersAndTeardrops(
            doc = docReady,
            repackPlacement = true,
            enableTeardrops = true,
            maxJumpers = 8
        )
        assertTrue(
            "Expected >=1 jumper; pureRats=${pureDrc.ratsnest.map { "${it.netName}:${it.fromAddress}->${it.toAddress}" }}; " +
                "resRats=${res.drcReport.ratsnest.map { "${it.netName}:${it.fromAddress}->${it.toAddress}" }}; " +
                "resTracks=${res.document.pcb.tracks.size}; resMarkers=${res.drcReport.markers}",
            res.insertedJumpers.isNotEmpty()
        )
        assertEquals("0 Vias strictly enforced on 1-layer board", 0, res.document.pcb.vias.size)
        assertEquals(
            "Expected 0 unrouted ratsnest airwires after 0Ω jumper insertion, got: ${res.drcReport.ratsnest}",
            0,
            res.drcReport.ratsnest.size
        )
        assertEquals(
            "Expected 0 DRC errors after jumper & teardrop generation, got: ${res.drcReport.markers}",
            0,
            res.drcReport.errorCount
        )

        // 3. Verify Schematic Back-Annotation of RJ1 (JUMPER_0R) + 0Ω color/EIA markings
        val rjSym = res.document.schematic.symbols.firstOrNull { it.id == res.insertedJumpers.first() }
        assertNotNull("RJ1 must be back-annotated into SchematicDocument.symbols", rjSym)
        assertEquals("JUMPER_0R", rjSym!!.typeId)
        assertEquals("000", ResistorColorCode.encodeSmd3Digit("0Ω"))
        assertTrue(ResistorColorCode.isZeroOhm("0R"))

        // 4. Verify Teardrops exist and export as RS-274X G36*..G37* copper polygons
        assertTrue("Expected non-empty DRC-safe pad teardrops", res.document.pcb.teardrops.isNotEmpty())
        val fCuGerber = GerberExporter.exportLayer(res.document.pcb, LayerId.F_CU)
        assertTrue("F.Cu Gerber must include G36* polygon regions for teardrops", fCuGerber.contains("G36*"))

        // 5. Verify idempotent stripAutoJumpersFromSchematic restores original symbol count
        val strippedSch = PcbSingleLayerJumperPlanner.stripAutoJumpersFromSchematic(res.document.schematic)
        assertEquals(docReady.schematic.symbols.size, strippedSch.symbols.size)
        assertFalse(strippedSch.symbols.any { it.typeId == "JUMPER_0R" })
    }

    @Test
    fun ipc7351FootprintGenerator_andCustomLibraryJson_support0402To2512_Qfp64_andQfnThermalPad() {
        val requiredIds = listOf(
            "SMD_0402", "SMD_2010", "SMD_2512",
            "TSSOP-14_P0.65mm", "TSSOP-20_P0.65mm",
            "LQFP-32_7x7mm_P0.8mm", "LQFP-48_7x7mm_P0.5mm", "LQFP-64_10x10mm_P0.5mm",
            "QFN-20_4x4mm_EP", "QFN-32_5x5mm_EP",
            "SOT-23-5", "TO-252_DPAK"
        )
        for (fpId in requiredIds) {
            assertNotNull("Missing extended IPC-7351 footprint $fpId", FootprintLibrary.findById(fpId))
        }

        val qfn32 = FootprintLibrary.findById("QFN-32_5x5mm_EP")!!
        assertTrue(qfn32.isExposedPadPackage)
        assertEquals("32 perimeter leads + 1 central Exposed Thermal Pad = 33 pads", 33, qfn32.pads.size)
        val epPad = qfn32.pads.last()
        assertEquals(0L, epPad.relXNm)
        assertEquals(0L, epPad.relYNm)

        // Custom Component + IPC-7351 Recipe JSON Round-Trip & DRC silkscreen safety check
        val recipe = Ipc7351Recipe(
            footprintId = "IPC_CUSTOM_QFN24_EP",
            displayName = "Custom QFN-24 4x4mm + EP",
            family = IpcPackageFamily.QFN_DFN_THERMAL,
            density = IpcDensityLevel.NOMINAL,
            pinCount = 24,
            pitchMm = 0.50,
            leadSpanMm = 4.00,
            bodyWidthMm = 4.00,
            bodyLengthMm = 4.00,
            bodyHeightMm = 0.85,
            leadWidthMm = 0.25,
            leadLengthMm = 0.40,
            hasThermalPad = true,
            thermalPadWidthMm = 2.45,
            thermalPadLengthMm = 2.45
        )
        val pins = (1..24).map { CustomPinSpec("$it", "IO$it", "IO$it") } + CustomPinSpec("25", "EP", "EP")
        val entry = CustomComponentEntry(
            typeId = "CUSTOM_QFN24_MCU",
            displayName = "Custom QFN-24 MCU",
            category = ComponentCategory.MCU,
            idPrefix = "U",
            defaultValue = "STM32G4",
            isQuad4RowSymbol = true,
            pins = pins,
            ipcRecipe = recipe
        )

        val restored = CustomComponentEntry.fromJson(entry.toJson())
        assertEquals(entry.typeId, restored.typeId)
        assertEquals(25, restored.pins.size)
        assertTrue(restored.ipcRecipe.hasThermalPad)

        val fpDef = Ipc7351FootprintGenerator.generate(restored.ipcRecipe)
        FootprintLibrary.registerCustomFootprint(fpDef, restored.typeId)
        val compDef = restored.buildComponentDefinition()
        ComponentLibrary.registerCustomComponent(compDef)

        val testPcb = PcbDocument(
            initialized = true,
            boardOutline = BoardOutline.rectangle(0L, 0L, UnitsNm.mm(30.0), UnitsNm.mm(30.0)),
            footprints = listOf(
                FootprintInstance(
                    id = "FP_U1",
                    symbolId = "U1",
                    refDes = "U1",
                    value = "STM32G4",
                    footprintId = fpDef.footprintId,
                    xNm = UnitsNm.mm(15.0),
                    yNm = UnitsNm.mm(15.0),
                    padNets = (1..25).associate { "$it" to "NET_$it" }
                )
            )
        )
        val drc = PcbDrcEngine.analyze(testPcb)
        val silkViolations = drc.markers.filter { it.ruleCode == DrcRuleCode.SILK_OVER_PAD }
        assertTrue("IPC-7351 silkscreen must have 0 SILK_OVER_PAD violations, got: $silkViolations", silkViolations.isEmpty())
    }

    @Test
    fun model3dLoader_parsesBinaryGlb_asciiObj_stl_andIntegratesIntoOpenGlPbrScene() {
        val tmpDir = createTempDirectory("ped_3d_test").toFile()
        try {
            // 1. Binary glTF 2.0 (.glb) write + parse round-trip
            val glbFile = Model3dLoader.writeSampleManufacturerGlb(
                targetFile = File(tmpDir, "Shielded_MCU.glb"),
                bodyWMm = 7.0f,
                bodyLMm = 7.0f,
                bodyHMm = 1.8f
            )
            assertTrue(glbFile.exists() && glbFile.length() > 128L)
            val glbMesh = Model3dLoader.loadFromFile(glbFile)
            assertNotNull("Binary .glb must parse cleanly", glbMesh)
            assertEquals("glTF 2.0", glbMesh!!.formatName)
            assertTrue("Expected >= 60 triangles in multi-box PBR .glb, got ${glbMesh.triangleCount}", glbMesh.triangleCount >= 60)

            // 2. Wavefront .obj parse
            val objText = """
                v -1.0 0.0 -1.0
                v  1.0 0.0 -1.0
                v  1.0 1.5 -1.0
                v -1.0 1.5 -1.0
                f 1 2 3 4
            """.trimIndent()
            val objMesh = Model3dLoader.loadFromBytes(objText.toByteArray(Charsets.UTF_8), "obj")
            assertNotNull(objMesh)
            assertEquals(2, objMesh!!.triangleCount)

            // 3. ASCII .stl parse
            val stlText = """
                solid chip
                facet normal 0 0 1
                  outer loop
                    vertex 0 0 0
                    vertex 2 0 0
                    vertex 0 2 0
                  endloop
                endfacet
                endsolid chip
            """.trimIndent()
            val stlMesh = Model3dLoader.loadFromBytes(stlText.toByteArray(Charsets.UTF_8), "stl")
            assertNotNull(stlMesh)
            assertEquals(1, stlMesh!!.triangleCount)

            // 4. Integrate .glb into PcbGl3dSceneBuilder PBR scene
            val pcb = PcbDocument(
                initialized = true,
                boardOutline = BoardOutline.rectangle(0L, 0L, UnitsNm.mm(30.0), UnitsNm.mm(25.0)),
                footprints = listOf(
                    FootprintInstance(
                        id = "FP_U1",
                        symbolId = "U1",
                        refDes = "U1",
                        value = "STM32F103",
                        footprintId = "LQFP-48_7x7mm_P0.5mm",
                        xNm = UnitsNm.mm(15.0),
                        yNm = UnitsNm.mm(12.5),
                        custom3dModelPath = glbFile.absolutePath
                    )
                )
            )
            val scene = PcbGl3dSceneBuilder.buildScene(pcb, Color(0xFF0B4627), showBodies = true)
            assertEquals(1, scene.customModelCount)
            assertTrue(scene.mesh.triangleCount > 200)
            assertTrue(scene.labels.any { it.isExact3dModel && it.text.contains("[glTF 2.0]") })
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
