package com.nexpcb.pro

import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.LayerId
import com.nexpcb.pro.domain.model.ZoneFillStyle
import com.nexpcb.pro.domain.usecase.PcbAutoRouterUseCase
import com.nexpcb.pro.domain.usecase.PcbDrcEngine
import com.nexpcb.pro.domain.usecase.SyncSchematicToPcbUseCase
import com.nexpcb.pro.engine.CircuitRouter
import com.nexpcb.pro.engine.SpiceSimulator
import com.nexpcb.pro.export.fab.GerberExporter
import com.nexpcb.pro.model.SYMBOL_SCALE
import com.nexpcb.pro.model.CircuitState
import com.nexpcb.pro.model.ComponentCategory
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.ProductionPartLibrary
import com.nexpcb.pro.model.WireConnection
import com.nexpcb.pro.ui.gl3d.Model3dLoader
import com.nexpcb.pro.util.ExportManager
import com.nexpcb.pro.util.PedLanguage
import com.nexpcb.pro.util.PedLocalization
import com.nexpcb.pro.util.ProjectStorage
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Comprehensive production-readiness regression test suite covering every P0/P1/P2 audit requirement:
 * - Standard component library (111 parts, 10 categories, JEDEC footprints, 37 production MPNs)
 * - Clean blank canvas for new projects + zero DRC errors across all 13 verified templates
 * - Anti-overlap placement/rotation + anti-duplicate / anti-redundant-loop wire validation + clean routing
 * - Atomic project persistence, .bak corruption recovery, list/rename/delete
 * - Valid SPICE3 .cir generation and syntax validation
 * - Export fit-to-content math (no clipping on wide circuits)
 * - Safe 3D glTF/GLB/STL/OBJ bounds validation (anti-OOM, anti-path-traversal)
 * - Transitive DRC checks + explicit unsupported-component blocking + AVR-only firmware gate
 */
class ProductionReadinessRegressionTests {

    private fun makeInstance(id: String, typeId: String, x: Float, y: Float, value: String? = null): ComponentInstance {
        val def = ComponentLibrary.findDefinition(typeId)
        return ComponentInstance(
            id = id,
            def = def,
            x = x,
            y = y,
            value = value ?: def.defaultValue,
            footprintId = def.defaultFootprintId
        )
    }

    private fun findAnyOverlaps(components: List<ComponentInstance>): List<String> {
        val pairs = mutableListOf<String>()
        for (c in components) {
            val hits = CircuitRouter.findOverlappingComponentIds(c, components)
            for (h in hits) {
                val key = if (c.id < h) "${c.id}<->${h}" else "${h}<->${c.id}"
                if (key !in pairs) pairs.add(key)
            }
        }
        return pairs
    }

    // ==================== 1. STANDARD LIBRARY & FOOTPRINT INTEGRITY ====================

    @Test
    fun library_containsAtLeast111StandardPartsAcross10Categories() {
        assertEquals(10, ComponentCategory.entries.size)
        val allDefs = ComponentLibrary.catalog.values.flatten()
        assertTrue("Catalog must have >= 111 parts, got ${allDefs.size}", allDefs.size >= 111)
        val uniqueIds = allDefs.map { it.typeId }.toSet()
        assertEquals("Every typeId in catalog must be unique", allDefs.size, uniqueIds.size)
        for (cat in ComponentCategory.entries) {
            val count = ComponentLibrary.catalog[cat]?.size ?: 0
            assertTrue("Category $cat must have >= 1 component", count >= 1)
        }
    }

    @Test
    fun library_everyPartSupportedBySimulationSolver() {
        val missing = ComponentLibrary.catalog.values.flatten()
            .map { it.typeId }
            .filter { !SpiceSimulator.isSimulationSupported(it) }
        assertTrue("Every catalog part must be supported by SpiceSimulator, missing=$missing", missing.isEmpty())
    }

    @Test
    fun library_everyFootprintReferencedByCatalogExistsAndHasValidPads() {
        for (def in ComponentLibrary.catalog.values.flatten()) {
            val fpId = def.defaultFootprintId ?: continue
            val fp = FootprintLibrary.findById(fpId)
            assertNotNull("Default footprint '$fpId' for '${def.typeId}' must exist in FootprintLibrary", fp)
            assertTrue("Footprint '$fpId' must define pads", fp!!.pads.isNotEmpty())
        }
    }

    @Test
    fun library_productionMpnCatalogHasAtLeast35VerifiedParts() {
        val parts = ProductionPartLibrary.parts
        assertTrue("Expected >= 35 verified MPNs, got ${parts.size}", parts.size >= 35)
        for (p in parts) {
            assertTrue("MPN must not be blank", p.mpn.isNotBlank())
            assertTrue("Manufacturer must not be blank", p.manufacturer.isNotBlank())
            assertNotNull("Footprint '${p.footprintId}' for MPN ${p.mpn} must exist", FootprintLibrary.findById(p.footprintId))
        }
    }

    @Test
    fun footprints_jedecPinoutMappingCorrectPerPackage() {
        // SOT-23-3 NPN BJT: 1=B, 2=E, 3=C
        assertEquals("1", FootprintLibrary.mapPinToPadNumber("BJT_NPN", "B", 0, "SOT-23-3"))
        assertEquals("2", FootprintLibrary.mapPinToPadNumber("BJT_NPN", "E", 2, "SOT-23-3"))
        assertEquals("3", FootprintLibrary.mapPinToPadNumber("BJT_NPN", "C", 1, "SOT-23-3"))

        // TO-92-3 NPN BJT (2N2222 / 2N3904): 1=E, 2=B, 3=C
        assertEquals("1", FootprintLibrary.mapPinToPadNumber("BJT_NPN", "E", 2, "TO-92-3"))
        assertEquals("2", FootprintLibrary.mapPinToPadNumber("BJT_NPN", "B", 0, "TO-92-3"))
        assertEquals("3", FootprintLibrary.mapPinToPadNumber("BJT_NPN", "C", 1, "TO-92-3"))

        // SOT-23-3 MOSFET: 1=G, 2=S, 3=D
        assertEquals("1", FootprintLibrary.mapPinToPadNumber("MOSFET_N", "G", 0, "SOT-23-3"))
        assertEquals("2", FootprintLibrary.mapPinToPadNumber("MOSFET_N", "S", 2, "SOT-23-3"))
        assertEquals("3", FootprintLibrary.mapPinToPadNumber("MOSFET_N", "D", 1, "SOT-23-3"))

        // TO-220-3 LM317: 1=ADJ, 2=OUT, 3=IN
        assertEquals("1", FootprintLibrary.mapPinToPadNumber("REG_LM317", "ADJ", 1, "TO-220-3"))
        assertEquals("2", FootprintLibrary.mapPinToPadNumber("REG_LM317", "OUT", 2, "TO-220-3"))
        assertEquals("3", FootprintLibrary.mapPinToPadNumber("REG_LM317", "IN", 0, "TO-220-3"))

        // LM741 DIP-8: 6=OUT, 7=V+
        assertEquals("6", FootprintLibrary.mapPinToPadNumber("OPAMP_LM741", "OUT", 2, "DIP-8_W7.62mm"))
        assertEquals("7", FootprintLibrary.mapPinToPadNumber("OPAMP_LM741", "V+", 3, "DIP-8_W7.62mm"))
    }

    @Test
    fun footprints_fixedPhysicalGeometryForCapRadAndPotAndSot23() {
        val cap = FootprintLibrary.findById("CAP_RAD_D8mm_P3.5mm")!!
        val pitchNm = abs(cap.pads[1].relXNm - cap.pads[0].relXNm)
        assertEquals(3_500_000L, pitchNm)

        val pot = FootprintLibrary.findById("POT_3296W")!!
        assertEquals(3, pot.pads.size)
        // Inline Bourns 3296W: all 3 pads share same Y coordinate
        assertEquals(pot.pads[0].relYNm, pot.pads[1].relYNm)
        assertEquals(pot.pads[1].relYNm, pot.pads[2].relYNm)

        val sot23 = FootprintLibrary.findById("SOT-23-3")!!
        val p1 = sot23.pads.first { it.number == "1" }
        val p2 = sot23.pads.first { it.number == "2" }
        val p3 = sot23.pads.first { it.number == "3" }
        assertTrue("SOT-23-3 pad 1 & 2 share bottom Y", p1.relYNm == p2.relYNm)
        assertTrue("SOT-23-3 pad 3 is on opposite side", p3.relYNm != p1.relYNm)
    }

    // ==================== 2. BLANK NEW PROJECTS & 13 VERIFIED DEMO TEMPLATES ====================

    @Test
    fun newUserProject_startsWithCleanBlankCanvas() {
        val fresh = ComponentLibrary.getOrCreateCircuit("BrandNewUserProject_${System.nanoTime()}")
        assertTrue("New user project must start blank (0 components)", fresh.components.isEmpty())
        assertTrue("New user project must start with 0 wires", fresh.wires.isEmpty())
    }

    @Test
    fun all13DemoTemplates_passDrcWithZeroErrorsAndMatchProjectListCounts() {
        assertEquals(13, ComponentLibrary.projectList.size)
        for (item in ComponentLibrary.projectList) {
            val circuit = ComponentLibrary.buildTemplateCircuit(item.templateId, item.name)
            assertEquals(
                "ProjectItem '${item.name}' componentCount mismatch",
                item.componentCount,
                circuit.components.size
            )
            val drc = SpiceSimulator.runDrc(circuit.components, circuit.wires)
            assertTrue(
                "Template '${item.templateId}' must pass DRC with 0 errors, got=${drc.errors}",
                drc.isValid && drc.errors.isEmpty()
            )
            // Verify zero fake AI marketing labels
            assertFalse("No fake AI Copilot copy in '${item.name}'", item.name.contains("AI Copilot", true))
            assertFalse("No fake AI Copilot copy in subtitle of '${item.name}'", item.subtitle.contains("AI Copilot", true))
        }
    }

    @Test
    fun all13DemoTemplates_haveZeroComponentOverlapsAndValidWireEndpoints() {
        for (item in ComponentLibrary.projectList) {
            val circuit = ComponentLibrary.buildTemplateCircuit(item.templateId, item.name)
            val overlaps = findAnyOverlaps(circuit.components)
            assertTrue(
                "Template '${item.templateId}' must have 0 overlapping components, got=$overlaps",
                overlaps.isEmpty()
            )
            val compMap = circuit.components.associateBy { it.id }
            for (w in circuit.wires) {
                val c1 = compMap[w.fromCompId]
                val c2 = compMap[w.toCompId]
                assertNotNull("Wire ${w.id} in ${item.templateId} missing fromComp ${w.fromCompId}", c1)
                assertNotNull("Wire ${w.id} in ${item.templateId} missing toComp ${w.toCompId}", c2)
                assertTrue("Wire ${w.id} missing pin ${w.fromPinId}", c1!!.def.pins.any { it.id == w.fromPinId })
                assertTrue("Wire ${w.id} missing pin ${w.toPinId}", c2!!.def.pins.any { it.id == w.toPinId })
            }
        }
    }

    // ==================== 3. ANTI-OVERLAP, ANTI-DUPLICATE & CLEAN WIRE ROUTING ====================

    @Test
    fun wireValidation_blocksSelfLoopTwoPinShortDirectDuplicateAndTransitiveLoop() {
        val r1 = makeInstance("R1", "RES", 200f, 200f)
        val r2 = makeInstance("R2", "RES", 420f, 200f)
        val r3 = makeInstance("R3", "RES", 640f, 200f)
        val comps = listOf(r1, r2, r3)

        // 1. Same pin self-loop
        val selfLoop = CircuitRouter.validateWireEndpoints("R1", "1", "R1", "1", comps, emptyList())
        assertFalse("Self-loop must be rejected", selfLoop.isValid)

        // 2. 2-pin component self-short (R1.1 -> R1.2)
        val selfShort = CircuitRouter.validateWireEndpoints("R1", "1", "R1", "2", comps, emptyList())
        assertFalse("2-pin self-short must be rejected", selfShort.isValid)

        // 3. Valid first wire R1.2 -> R2.1
        val w1Valid = CircuitRouter.validateWireEndpoints("R1", "2", "R2", "1", comps, emptyList())
        assertTrue("Valid wire must be accepted", w1Valid.isValid)
        val w1 = WireConnection("W1", "R1", "R2", "N1", "2", "1")

        // 4. Direct duplicate (same direction & reversed direction)
        assertFalse("Exact duplicate must be rejected",
            CircuitRouter.validateWireEndpoints("R1", "2", "R2", "1", comps, listOf(w1)).isValid)
        assertFalse("Reversed duplicate must be rejected",
            CircuitRouter.validateWireEndpoints("R2", "1", "R1", "2", comps, listOf(w1)).isValid)

        // 5. Redundant transitive loop: R1.2--R2.1 and R2.1--R3.1 already connect R1.2 to R3.1!
        val w2 = WireConnection("W2", "R2", "R3", "N1", "1", "1")
        val transitiveLoop = CircuitRouter.validateWireEndpoints("R1", "2", "R3", "1", comps, listOf(w1, w2))
        assertFalse("Transitive redundant same-net loop must be rejected", transitiveLoop.isValid)

        // 6. Different net wire R2.2 -> R3.2 must still be allowed
        assertTrue("Independent net connection must succeed",
            CircuitRouter.validateWireEndpoints("R2", "2", "R3", "2", comps, listOf(w1, w2)).isValid)
    }

    @Test
    fun antiOverlapPlacement_spawning20ComponentsAtSamePointYieldsZeroOverlaps() {
        val placed = mutableListOf<ComponentInstance>()
        val types = listOf("RES", "CAP", "NE555", "BJT_NPN", "LED", "OPAMP", "MOSFET_N", "IND", "DIODE", "VCC")
        for (i in 0 until 20) {
            val typeId = types[i % types.size]
            val candidate = makeInstance("C$i", typeId, 400f, 300f)
            val pos = CircuitRouter.findNonOverlappingPosition(candidate, placed)
            placed.add(candidate.copy(x = pos.x, y = pos.y))
        }
        val overlaps = findAnyOverlaps(placed)
        assertTrue("20 sequentially placed components must have ZERO overlaps, got=$overlaps", overlaps.isEmpty())
    }

    @Test
    fun rotateSafely90_resolvesOverlapWhenICRotatesNextToNeighbor() {
        val u1 = makeInstance("U1", "NE555", 400f, 300f)
        val r1 = makeInstance("R1", "RES", 540f, 300f)
        val rotated = CircuitRouter.rotateSafely90(u1, listOf(u1, r1))
        assertEquals(90, rotated.rotation)
        val overlaps = findAnyOverlaps(listOf(rotated, r1))
        assertTrue("Rotated IC must not overlap neighbor", overlaps.isEmpty())
    }

    @Test
    fun routing_producesStrictlyOrthogonalPathsWithValidSameNetJunctions() {
        val circuits = listOf("bjt_driver", "ne555_pwm", "opamp_amp", "h_bridge")
        for (tpl in circuits) {
            val state = ComponentLibrary.buildTemplateCircuit(tpl, tpl)
            val geo = CircuitRouter.routeAllWires(state.components, state.wires)
            assertEquals("Every wire in $tpl must have a routed path", state.wires.size, geo.paths.size)
            for (seg in geo.segments) {
                val dx = abs(seg.start.x - seg.end.x)
                val dy = abs(seg.start.y - seg.end.y)
                assertTrue(
                    "Segment in $tpl (${seg.wireId}) must be strictly orthogonal (dx=$dx, dy=$dy)",
                    dx < 0.5f || dy < 0.5f
                )
            }
            // Verify every crossing X list is sorted and has deduplicated gap >= 14px
            for ((_, xs) in geo.horizontalCrossings) {
                for (i in 1 until xs.size) {
                    assertTrue("Crossing hops must be sorted & deduplicated (gap >= 14px)", xs[i] - xs[i - 1] >= 13.5f)
                }
            }
        }
    }

    // ==================== 4. ATOMIC PERSISTENCE & RECOVERY ====================

    @Test
    fun repository_atomicSaveLoadBakRecoveryListRenameDelete() {
        val tmpRoot = java.nio.file.Files.createTempDirectory("nexpcb_repo_test").toFile()
        val v3Dir = File(tmpRoot, "v3").apply { mkdirs() }
        val legacyDir = File(tmpRoot, "legacy").apply { mkdirs() }
        try {
            val state1 = ComponentLibrary.buildTemplateCircuit("ne555_pwm", "Mạch Nguồn 5V")
            val doc1 = ProjectRepository.fromLegacyCircuitState(state1)
            assertTrue(ProjectRepository.saveToFile(v3Dir, doc1))

            // Second write populates .bak
            val state2 = ComponentLibrary.buildTemplateCircuit("bjt_driver", "Mạch Nguồn 5V")
            val doc2 = ProjectRepository.fromLegacyCircuitState(state2)
            assertTrue(ProjectRepository.saveToFile(v3Dir, doc2))

            // Corrupt primary file -> must transparently fall back to .bak!
            val primary = File(v3Dir, "${ProjectRepository.stableIdFromName("Mạch Nguồn 5V")}.json")
            primary.writeText("{BROKEN_TRUNCATED_JSON", Charsets.UTF_8)
            val recovered = ProjectRepository.loadFromFile(v3Dir, "Mạch Nguồn 5V")
            assertNotNull("Must recover from .bak when primary is corrupted", recovered)
            assertEquals(state1.components.size, recovered!!.schematic.symbols.size)

            // Re-save clean, verify list/rename/unique-name/delete
            assertTrue(ProjectRepository.saveToFile(v3Dir, doc2))
            val list1 = ProjectRepository.listProjects(v3Dir, legacyDir)
            assertEquals(1, list1.size)
            assertEquals("Mạch Nguồn 5V", list1.first().projectName)

            val unique = ProjectRepository.generateUniqueProjectName(v3Dir, "Mạch Nguồn", legacyDir)
            assertTrue(unique.startsWith("Mạch Nguồn #"))

            assertTrue(ProjectRepository.renameProject(v3Dir, "Mạch Nguồn 5V", "Mạch Motor 12V", legacyDir))
            val list2 = ProjectRepository.listProjects(v3Dir, legacyDir)
            assertEquals(1, list2.size)
            assertEquals("Mạch Motor 12V", list2.first().projectName)

            assertTrue(ProjectRepository.deleteProject(v3Dir, "Mạch Motor 12V", legacyDir))
            assertTrue(ProjectRepository.listProjects(v3Dir, legacyDir).isEmpty())
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    // ==================== 5. SPICE3 EXPORT SYNTAX VALIDATION ====================

    @Test
    fun spice3Export_normalizeValuesHandlesOmegaMegaMicroAndRatedCaps() {
        assertEquals("1k", ProjectStorage.normalizeSpice3Value("1kΩ"))
        assertEquals("10u", ProjectStorage.normalizeSpice3Value("10µF/25V"))
        assertEquals("10MEG", ProjectStorage.normalizeSpice3Value("10MΩ"))
        assertEquals("100n", ProjectStorage.normalizeSpice3Value("100nF"))
        assertEquals("220", ProjectStorage.normalizeSpice3Value("220V"))
        assertEquals("100m", ProjectStorage.normalizeSpice3Value("100mA"))
    }

    @Test
    fun spice3Export_all13TemplatesPassStrictSpice3SyntaxValidation() {
        for (item in ComponentLibrary.projectList) {
            val state = ComponentLibrary.buildTemplateCircuit(item.templateId, item.name)
            val compiled = SpiceSimulator.compileCanvasNetlist(state.components, state.wires)
            val cir = ProjectStorage.generateStandardSpiceCir(state, compiled)
            val report = ProjectStorage.validateSpice3Syntax(cir)
            assertTrue(
                "Template '${item.templateId}' SPICE3 export must pass syntax check, errors=${report.syntaxErrors}\n$cir",
                report.isValid && report.syntaxErrors.isEmpty()
            )
            val activeStatements = cir.lines().filter { it.isNotBlank() && !it.trimStart().startsWith("*") }
            assertTrue("SPICE3 active cards must never contain Unicode Ω", activeStatements.none { it.contains("Ω") })
            assertTrue("SPICE3 active cards must never contain Unicode µ", activeStatements.none { it.contains("µ") })
        }
    }

    @Test
    fun spice3Export_bjtMosfetDiodeVccHaveExactStandardPinOrderAndModels() {
        val vcc = makeInstance("VCC1", "VCC", 100f, 100f).copy(voltageStr = "12V")
        val gnd = makeInstance("GND1", "GND", 100f, 400f)
        val q1 = makeInstance("Q1", "BJT_NPN", 300f, 200f, "2N2222")
        val m1 = makeInstance("M1", "MOSFET_N", 500f, 200f, "IRF540N")
        val d1 = makeInstance("D1", "LED", 700f, 200f, "Green")
        val state = CircuitState("SyntaxTest", listOf(vcc, gnd, q1, m1, d1), emptyList())
        val compiled = SpiceSimulator.compileCanvasNetlist(state.components, state.wires)
        val cir = ProjectStorage.generateStandardSpiceCir(state, compiled)
        val report = ProjectStorage.validateSpice3Syntax(cir)
        assertTrue("Syntax errors: ${report.syntaxErrors}\n$cir", report.isValid)
        assertTrue("VCC must emit 2 nodes + DC 12", cir.lines().any { it.startsWith("V") && it.contains(" 0 DC 12") })
        assertTrue("BJT must emit Q_NPN without value token", cir.lines().any { it.startsWith("Q") && it.endsWith("Q_NPN") && !it.contains("2N2222") })
        assertTrue("MOSFET must emit 4 nodes + M_NMOS", cir.lines().any { it.startsWith("M") && it.split(" ").size == 6 && it.endsWith("M_NMOS") })
        assertTrue("LED must emit D_LED without 'Green' token", cir.lines().any { it.startsWith("D") && it.endsWith("D_LED") && !it.contains("Green") })
    }

    // ==================== 6. PNG EXPORT FIT-TO-CONTENT ====================

    @Test
    fun exportFitTransform_wideCircuitBeyond1900pxFitsCleanlyInside1600x1000() {
        val wide = CircuitState(
            projectName = "UltraWide",
            components = listOf(
                makeInstance("V1", "VCC", 40f, 80f),
                makeInstance("R1", "RES", 1980f, 1180f)
            ),
            wires = listOf(WireConnection("W1", "V1", "R1", "VCC", "1", "1"))
        )
        val routed = CircuitRouter.routeAllWires(wide.components, wide.wires)
        val fit = ExportManager.computeExportFitTransform(wide.components, routed, 1600f, 1000f)
        for (c in wide.components) {
            val sx = fit.toCanvasX(c.x)
            val sy = fit.toCanvasY(c.y)
            assertTrue("Wide component ${c.id} X=$sx clipped!", sx in 30f..1570f)
            assertTrue("Wide component ${c.id} Y=$sy clipped!", sy in 30f..970f)
        }
    }

    // ==================== 7. 3D MODEL LOADER HARDENING ====================

    @Test
    fun model3dLoader_safelyRejectsMalformedOversizedAndPathTraversalInputs() {
        // 1. Oversized buffer > 16MB rejected without OOM
        val tooBig = ByteArray((Model3dLoader.MAX_FILE_BYTES + 64).toInt())
        assertNull("Oversized buffer must return null", Model3dLoader.loadFromBytes(tooBig, "glb"))

        // 2. Corrupt binary STL claiming 200 million triangles must NOT throw OOM!
        val badStl = ByteArray(100)
        ByteBuffer.wrap(badStl, 80, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(200_000_000)
        assertNull("Malicious STL triangle count must return null safely", Model3dLoader.loadFromBytes(badStl, "stl"))

        // 3. glTF path-traversal URI ("../../etc/passwd") must be rejected
        val tmpDir = java.nio.file.Files.createTempDirectory("gltf_sec").toFile()
        try {
            val traversalGltf = """
                {
                  "asset": {"version": "2.0"},
                  "buffers": [{"uri": "../../secret.bin", "byteLength": 36}],
                  "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 36}],
                  "accessors": [{"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3"}],
                  "meshes": [{"primitives": [{"attributes": {"POSITION": 0}}]}]
                }
            """.trimIndent()
            assertNull(
                "glTF path traversal URI must be rejected",
                Model3dLoader.loadFromBytes(traversalGltf.toByteArray(), "gltf", tmpDir)
            )
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    // ==================== 8. TRANSITIVE DRC, UNSUPPORTED BLOCKING & LOCALIZATION ====================

    @Test
    fun drc_detectsTransitiveVoltageSourceShortAndBjtBaseCollectorShort() {
        // Transitive multi-wire VDC short: V1.2(+) -> TP1.1 -> GND1.1 <-> V1.1(-)
        val v1 = makeInstance("V1", "VDC", 100f, 200f)
        val gnd = makeInstance("GND1", "GND", 100f, 380f)
        val tp = makeInstance("TP1", "TEST_POINT", 250f, 200f)
        val shortWires = listOf(
            WireConnection("W1", "V1", "GND1", "0", "1", "1"),
            WireConnection("W2", "V1", "TP1", "S1", "2", "1"),
            WireConnection("W3", "TP1", "GND1", "0", "1", "1")
        )
        val drcShort = SpiceSimulator.runDrc(listOf(v1, gnd, tp), shortWires)
        assertFalse("Transitive VDC short must fail DRC", drcShort.isValid)
        assertTrue(
            "Expected VOLTAGE_SOURCE_SHORT diagnostic, got=${drcShort.diagnostics.map { it.code }}",
            drcShort.diagnostics.any { it.code == "VOLTAGE_SOURCE_SHORT" }
        )

        // Transitive multi-wire BJT B-C short: Q1.B -> TP1.1 -> Q1.C
        val q1 = makeInstance("Q1", "BJT_NPN", 400f, 200f)
        val bjtWires = listOf(
            WireConnection("W1", "Q1", "TP1", "BC", "B", "1"),
            WireConnection("W2", "TP1", "Q1", "BC", "1", "C")
        )
        val drcBjt = SpiceSimulator.runDrc(listOf(gnd, q1, tp), bjtWires)
        assertFalse("Transitive BJT B-C short must fail DRC", drcBjt.isValid)
        assertTrue(
            "Expected BJT_BASE_COLLECTOR_SHORT diagnostic, got=${drcBjt.diagnostics.map { it.code }}",
            drcBjt.diagnostics.any { it.code == "BJT_BASE_COLLECTOR_SHORT" }
        )
    }

    @Test
    fun drc_blocksUnknownComponentExplicitlyAndAvrGateRejectsNonAvr() {
        val gnd = makeInstance("GND1", "GND", 100f, 300f)
        val alien = gnd.copy(id = "X1", def = gnd.def.copy(typeId = "QUANTUM_FLUX_CAPACITOR"))
        val drc = SpiceSimulator.runDrc(listOf(gnd, alien), emptyList())
        assertFalse("Unknown component must be blocked as ERROR", drc.isValid)
        assertTrue(drc.diagnostics.any { it.code == "UNSUPPORTED_COMPONENT" })

        assertTrue(SpiceSimulator.supportsAvrFirmware("ATMEGA328P"))
        assertTrue(SpiceSimulator.supportsAvrFirmware("ATMEGA2560"))
        assertFalse(SpiceSimulator.supportsAvrFirmware("STM32F103"))
        assertFalse(SpiceSimulator.supportsAvrFirmware("ESP32"))
        val (ok, _) = SpiceSimulator.loadMcuHex("U1", SpiceSimulator.SAMPLE_AVR_BLINK_HEX, "ESP32")
        assertFalse("ESP32 must reject AVR .HEX", ok)
    }

    @Test
    fun localization_translatesCoreKeysAcrossViEngCn() {
        assertEquals("Tạo Dự Án Mới", PedLocalization.tr("new_project", PedLanguage.VI))
        assertEquals("New Project", PedLocalization.tr("new_project", PedLanguage.ENG))
        assertEquals("新建项目", PedLocalization.tr("new_project", PedLanguage.CN))
        assertEquals("Connectors & ESD", PedLocalization.categoryLabel(ComponentCategory.CONNECTORS, PedLanguage.ENG))
        for (cat in ComponentCategory.entries) {
            for (lang in PedLanguage.entries) {
                assertTrue(PedLocalization.categoryLabel(cat, lang).isNotBlank())
            }
        }
    }

    @Test
    fun netlistCompiler_preservesCapPolCapTantalumAndExpandsBridgeRect() {
        val cPol = makeInstance("C1", "CAP_POL", 100f, 100f, "100uF/16V")
        val cTant = makeInstance("C2", "CAP_TANTALUM", 200f, 100f, "10uF/25V")
        val br = makeInstance("BR1", "BRIDGE_RECT", 320f, 100f, "MB6S")
        val gnd = makeInstance("G1", "GND", 100f, 260f)
        val compiled = SpiceSimulator.compileCanvasNetlist(listOf(cPol, cTant, br, gnd), emptyList())
        assertTrue("CAP_POL must be preserved for polarity/overvoltage checks", compiled.contains("C1|CAP_POL|100uF/16V|"))
        assertTrue("CAP_TANTALUM must be preserved for polarity checks", compiled.contains("C2|CAP_TANTALUM|10uF/25V|"))
        assertTrue("BRIDGE_RECT must expand to 4 diodes", compiled.contains("BR1_D1|DIODE|") && compiled.contains("BR1_D4|DIODE|"))
    }

    @Test
    fun intelHexValidator_acceptsValidBlinkAndRejectsCorruptChecksum() {
        val (ok, _) = SpiceSimulator.validateIntelHex(SpiceSimulator.SAMPLE_AVR_BLINK_HEX)
        assertTrue("Sample AVR blink HEX must validate", ok)

        val badChecksum = ":020000000000FF\n:00000001FF\n"
        val (badOk, _) = SpiceSimulator.validateIntelHex(badChecksum)
        assertFalse("Corrupted checksum HEX must be rejected", badOk)

        val emptyHex = ""
        assertFalse("Empty HEX must be rejected", SpiceSimulator.validateIntelHex(emptyHex).first)
    }

    @Test
    fun footprintLibrary_containsAllNewlyAddedStandardPackages() {
        val expectedIds = listOf(
            "SOT-223-4", "SOT-23-6", "TO-247-3", "SMB_DO214AA", "HC-49US",
            "CAP_RAD_D10mm_P5mm", "TERM_BLOCK_2P_5.08mm", "TERM_BLOCK_3P_5.08mm",
            "JST_XH_2P_2.5mm", "JST_XH_4P_2.5mm", "USB_C_16P", "BARREL_JACK_5.5x2.1mm",
            "HDR_2x03_P2.54mm", "TEST_POINT_1.5mm", "MOUNT_HOLE_M3",
            "DIP-28_W7.62mm", "DIP-40_W15.24mm", "SW_DPDT_6P"
        )
        for (id in expectedIds) {
            val fp = FootprintLibrary.findById(id)
            assertNotNull("Expected new standard footprint '$id'", fp)
            assertTrue("Footprint '$id' must have >= 1 pad", fp!!.pads.isNotEmpty())
        }
    }

    @Test
    fun model3dLoader_sampleManufacturerGlbRoundTripsCleanlyAndCaches() {
        val tmpDir = java.nio.file.Files.createTempDirectory("glb_rt").toFile()
        try {
            val f = File(tmpDir, "test_ic.glb")
            Model3dLoader.writeSampleManufacturerGlb(f, 6.8f, 6.8f, 2.2f)
            assertTrue(f.exists() && f.length() > 128L)
            Model3dLoader.clearCache()
            val mesh1 = Model3dLoader.loadFromFile(f)
            assertNotNull("Generated sample GLB must parse cleanly", mesh1)
            assertTrue("Sample GLB must have > 10 triangles", mesh1!!.triangleCount > 10)
            val mesh2 = Model3dLoader.loadFromFile(f)
            assertSame("Second load should hit LRU cache", mesh1, mesh2)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun spice3Export_vacVpulsePotAndJfetEmitValidCards() {
        val vac = makeInstance("V1", "VAC", 100f, 100f).copy(supplyMode = "AC", voltageStr = "12V", frequencyStr = "50Hz")
        val vp = makeInstance("V2", "VPULSE", 100f, 260f, "5V 1kHz")
        val pot = makeInstance("RV1", "POT", 300f, 100f, "10kΩ")
        val jf = makeInstance("J1", "JFET_N", 300f, 260f, "2N5457")
        val gnd = makeInstance("G1", "GND", 100f, 400f)
        val state = CircuitState("AnalogCards", listOf(vac, vp, pot, jf, gnd), emptyList())
        val cir = ProjectStorage.generateStandardSpiceCir(state, SpiceSimulator.compileCanvasNetlist(state.components, state.wires))
        val rep = ProjectStorage.validateSpice3Syntax(cir)
        assertTrue("Expected valid SPICE3 cards, errors=${rep.syntaxErrors}\n$cir", rep.isValid)
        assertTrue("VAC should emit SIN(...)", cir.contains("SIN(0 12 50)"))
        assertTrue("VPULSE should emit PULSE(...)", cir.contains("PULSE(0 5 0 1u 1u"))
        assertTrue("POT should expand to R*_TOP and R*_BOT", cir.contains("RRV1_TOP") && cir.contains("RRV1_BOT"))
        assertTrue("JFET should emit J_NJFET model", cir.contains("J_NJFET") && cir.contains(".model J_NJFET NJF"))
    }

    @Test
    fun repository_v2MigrationPreservesFootprintAndProductionPartIds() {
        val legacyJson = """
            {
              "version": 2,
              "projectName": "LegacyProd",
              "components": [
                {
                  "id": "R1", "typeId": "RES", "x": 120.0, "y": 140.0,
                  "rotation": 0, "isFlipped": false, "value": "10kΩ",
                  "footprintId": "SMD_0603", "productionPartId": "YAGEO_RC0603FR-0710KL"
                }
              ],
              "wires": []
            }
        """.trimIndent()
        val migrated = ProjectRepository.deserializeFromJson(legacyJson)
        assertNotNull("Legacy v2 JSON must migrate cleanly", migrated)
        val sym = migrated!!.schematic.symbols.first()
        assertEquals("SMD_0603", sym.footprintId)
        assertEquals("YAGEO_RC0603FR-0710KL", sym.properties["productionPartId"])
    }

    @Test
    fun drc_detectsDirectVccShortToGndAndFloatingWarnings() {
        val vcc = makeInstance("VCC1", "VCC", 100f, 100f)
        val gnd = makeInstance("G1", "GND", 100f, 220f)
        val rFloat = makeInstance("R1", "RES", 300f, 150f)
        val wires = listOf(WireConnection("W1", "VCC1", "G1", "SHORT", "1", "1"))
        val drc = SpiceSimulator.runDrc(listOf(vcc, gnd, rFloat), wires)
        assertFalse("VCC shorted to GND must fail DRC", drc.isValid)
        assertTrue(drc.diagnostics.any { it.code == "VCC_SHORT_TO_GND" })
        assertTrue("Floating resistor R1 should emit warning", drc.warnings.any { it.contains("R1") })
    }

    @Test
    fun circuitRouter_validatesInvalidPinsAndBlankEndpoints() {
        val r1 = makeInstance("R1", "RES", 100f, 100f)
        val r2 = makeInstance("R2", "RES", 300f, 100f)
        assertFalse(CircuitRouter.validateWireEndpoints("R1", "", "R2", "1", listOf(r1, r2), emptyList()).isValid)
        assertFalse(CircuitRouter.validateWireEndpoints("R1", "NO_SUCH_PIN", "R2", "1", listOf(r1, r2), emptyList()).isValid)
        assertFalse(CircuitRouter.validateWireEndpoints("MISSING", "1", "R2", "1", listOf(r1, r2), emptyList()).isValid)
    }

    @Test
    fun drc_stepperDriverA4988TemplateHas10PinsAndZeroErrors() {
        val def = ComponentLibrary.findDefinition("STEP_DRIVER")
        assertEquals("A4988 STEP_DRIVER must have all 10 pins including 2B", 10, def.pins.size)
        assertTrue(def.pins.any { it.id == "2B" })
        val stepper = ComponentLibrary.buildTemplateCircuit("stepper_a4988", "StepperCheck")
        val drc = SpiceSimulator.runDrc(stepper.components, stepper.wires)
        assertTrue("stepper_a4988 must have 0 DRC errors, got=${drc.errors}", drc.isValid)
    }

    @Test
    fun drc_vfdInverterTemplateUsesReal3PhaseMotor() {
        val vfd = ComponentLibrary.buildTemplateCircuit("vfd_inverter_3ph", "VfdCheck")
        assertTrue("VFD template must use MOTOR_3PH", vfd.components.any { it.def.typeId == "MOTOR_3PH" })
        val drc = SpiceSimulator.runDrc(vfd.components, vfd.wires)
        assertTrue("vfd_inverter_3ph must have 0 DRC errors, got=${drc.errors}", drc.isValid)
    }

    @Test
    fun circuitRouter_parallelDistinctNetsMaintainSeparation() {
        val r1 = makeInstance("R1", "RES", 100f, 160f)
        val r2 = makeInstance("R2", "RES", 500f, 160f)
        val r3 = makeInstance("R3", "RES", 100f, 200f)
        val r4 = makeInstance("R4", "RES", 500f, 200f)
        val wires = listOf(
            WireConnection("W1", "R1", "R2", "NET_A", "2", "1"),
            WireConnection("W2", "R3", "R4", "NET_B", "2", "1")
        )
        val geo = CircuitRouter.routeAllWires(listOf(r1, r2, r3, r4), wires)
        assertEquals(2, geo.paths.size)
        assertTrue("Distinct nets must never share a junction dot", geo.junctions.isEmpty())
    }

    @Test
    fun circuitRouter_sameNetBranchProducesCleanJunctionDot() {
        val r1 = makeInstance("R1", "RES", 100f, 200f)
        val r2 = makeInstance("R2", "RES", 400f, 200f)
        val r3 = makeInstance("R3", "RES", 260f, 360f)
        val wires = listOf(
            WireConnection("W1", "R1", "R2", "BUS", "2", "1"),
            WireConnection("W2", "R1", "R3", "BUS", "2", "1")
        )
        val geo = CircuitRouter.routeAllWires(listOf(r1, r2, r3), wires)
        assertEquals(2, geo.paths.size)
        // Both wires share R1.2 -> routed cleanly with same netKey
        assertEquals(geo.paths[0].netKey, geo.paths[1].netKey)
    }

    // ==================== 9. VISUAL FIXES v1.1 REGRESSION (ZERO-GAP EXPORT, EMI POUR, 200+ LIBRARY) ====================

    @Test
    fun library_v11ExpandedToOver200StandardPartsAnd55VerifiedMpns() {
        val allDefs = ComponentLibrary.catalog.values.flatten()
        assertTrue("Expected >= 200 standard parts, got ${allDefs.size}", allDefs.size >= 200)
        assertEquals(allDefs.size, ComponentLibrary.totalComponentCount)
        assertTrue("Expected >= 55 verified production MPNs, got ${ProductionPartLibrary.parts.size}", ProductionPartLibrary.parts.size >= 55)
        // Every PCB-capable component's default footprint must have enough pads for every schematic pin
        for (def in allDefs) {
            val fpId = def.defaultFootprintId ?: continue
            val fp = FootprintLibrary.findById(fpId)
            assertNotNull("Footprint $fpId for ${def.typeId} must exist", fp)
            assertTrue(
                "Footprint $fpId (${fp!!.pads.size} pads) for ${def.typeId} must have >= ${def.pins.size} pads",
                fp.pads.size >= def.pins.size
            )
        }
    }

    @Test
    fun export_pngAndPdfFitTransformsAlignWireEndpointsToExactPinsWithZeroGap() {
        val templates = listOf("ne555_pwm", "bjt_driver", "opamp_amp", "rectifier_filter")
        for (tpl in templates) {
            val circuit = ComponentLibrary.buildTemplateCircuit(tpl, "Cont_$tpl")
            val routed = CircuitRouter.routeAllWires(circuit.components, circuit.wires)
            val pinByAddr = circuit.components.flatMap { it.getWorldPins(SYMBOL_SCALE) }.associateBy { it.address }

            val pngFit = ExportManager.computeExportFitTransform(circuit.components, routed, 1600f, 1000f)
            val pdfFit = ExportManager.computeExportFitTransform(
                circuit.components, routed, 520f, 500f,
                marginLeft = 34f, marginTop = 34f, marginRight = 16f, marginBottom = 20f
            )

            for ((idx, path) in routed.paths.withIndex()) {
                val wire = circuit.wires[idx]
                val fromPin = pinByAddr[wire.fromAddress]
                val toPin = pinByAddr[wire.toAddress]
                assertNotNull("$tpl wire ${wire.id} fromPin ${wire.fromAddress} must exist", fromPin)
                assertNotNull("$tpl wire ${wire.id} toPin ${wire.toAddress} must exist", toPin)
                val firstPt = path.points.first()
                val lastPt = path.points.last()

                // Verify 0.001px gap in both PNG and PDF canvas coordinate spaces
                assertEquals(pngFit.toCanvasX(fromPin!!.worldX), pngFit.toCanvasX(firstPt.x), 0.001f)
                assertEquals(pngFit.toCanvasY(fromPin.worldY), pngFit.toCanvasY(firstPt.y), 0.001f)
                assertEquals(pngFit.toCanvasX(toPin!!.worldX), pngFit.toCanvasX(lastPt.x), 0.001f)
                assertEquals(pngFit.toCanvasY(toPin.worldY), pngFit.toCanvasY(lastPt.y), 0.001f)

                assertEquals(pdfFit.toCanvasX(fromPin.worldX), pdfFit.toCanvasX(firstPt.x), 0.001f)
                assertEquals(pdfFit.toCanvasY(fromPin.worldY), pdfFit.toCanvasY(firstPt.y), 0.001f)
                assertEquals(pdfFit.toCanvasX(toPin.worldX), pdfFit.toCanvasX(lastPt.x), 0.001f)
                assertEquals(pdfFit.toCanvasY(toPin.worldY), pdfFit.toCanvasY(lastPt.y), 0.001f)
            }
        }
    }

    @Test
    fun pcb_dualSolidAndHatchedEmiPourWithViaStitchingPassDrcAndExportThermalReliefGerber() {
        val circuit = ComponentLibrary.buildTemplateCircuit("ne555_pwm", "EmiPourTest")
        val doc = ProjectRepository.fromLegacyCircuitState(circuit)
        val synced = SyncSchematicToPcbUseCase.execute(doc.schematic, doc.pcb).updatedPcb

        // 1. 2-Layer Auto-Route includes Dual-Layer Solid EMI GND Pour + Perimeter Via Stitching with 0 DRC errors
        val routed2L = PcbAutoRouterUseCase.executeCompactAutoRoute(synced, includeGndPour = true, singleLayerOnly = false, repackPlacement = true)
        assertEquals(PcbAutoRouterUseCase.GroundPourMode.DUAL_SOLID, PcbAutoRouterUseCase.currentGroundPourMode(routed2L))
        assertTrue("Expected perimeter GND via stitching", PcbAutoRouterUseCase.hasGroundViaStitching(routed2L))
        val drcSolid = PcbDrcEngine.analyze(routed2L)
        assertEquals("Dual Solid EMI pour + stitching vias must have 0 DRC errors: ${drcSolid.markers}", 0, drcSolid.errorCount)

        // 2. Switch to Dual Hatched EMI Ground Mesh + verify 0 DRC errors + RS-274X Gerber thermal relief & hatch strokes
        val hatchedPcb = PcbAutoRouterUseCase.applyGroundPourMode(routed2L, PcbAutoRouterUseCase.GroundPourMode.DUAL_HATCHED)
        assertEquals(PcbAutoRouterUseCase.GroundPourMode.DUAL_HATCHED, PcbAutoRouterUseCase.currentGroundPourMode(hatchedPcb))
        assertTrue(hatchedPcb.zones.all { it.fillStyle == ZoneFillStyle.HATCHED })
        val drcHatched = PcbDrcEngine.analyze(hatchedPcb)
        assertEquals("Dual Hatched EMI pour must have 0 DRC errors", 0, drcHatched.errorCount)

        val fCuGerber = GerberExporter.exportLayer(hatchedPcb, LayerId.F_CU, "emi_test")
        assertTrue("Hatched Gerber must emit clear-polarity anti-pads/thermal moats", fCuGerber.contains("%LPC*%"))
        assertTrue("Hatched Gerber must restore dark polarity for 4-spoke thermal bridges", fCuGerber.contains("%LPD*%"))

        // 3. Verify lossless JSON persistence of ZoneFillStyle.HATCHED and thermal relief params
        val savedJson = ProjectRepository.serializeToJson(doc.copy(pcb = hatchedPcb))
        val restored = ProjectRepository.deserializeFromJson(savedJson)
        assertNotNull(restored)
        assertEquals(2, restored!!.pcb.zones.size)
        assertTrue(restored.pcb.zones.all { it.fillStyle == ZoneFillStyle.HATCHED })
        assertEquals(hatchedPcb.zones.first().thermalSpokeWidthNm, restored.pcb.zones.first().thermalSpokeWidthNm)
    }

    @Test
    fun pcb_alignFootprintsNeatlyResolvesMessyDragOverlaps() {
        val circuit = ComponentLibrary.buildTemplateCircuit("bjt_driver", "TidyAlignTest")
        val doc = ProjectRepository.fromLegacyCircuitState(circuit)
        val synced = SyncSchematicToPcbUseCase.execute(doc.schematic, doc.pcb).updatedPcb

        // Deliberately pile all footprints on top of each other to simulate messy manual dragging
        val messy = synced.copy(
            footprints = synced.footprints.mapIndexed { idx, fp ->
                fp.copy(xNm = 12_000_000L + idx * 500_000L, yNm = 12_000_000L + (idx % 2) * 400_000L)
            }
        )
        val messyDrc = PcbDrcEngine.analyze(messy)
        assertTrue("Messy piled footprints must trigger courtyard overlap errors", messyDrc.errorCount > 0)

        val tidied = PcbAutoRouterUseCase.alignFootprintsNeatly(messy)
        val tidiedDrc = PcbDrcEngine.analyze(tidied)
        val overlapErrors = tidiedDrc.markers.filter { it.ruleCode == com.nexpcb.pro.domain.model.DrcRuleCode.COURTYARD_OVERLAP }
        assertTrue("alignFootprintsNeatly must eliminate all courtyard overlaps, got=$overlapErrors", overlapErrors.isEmpty())
    }
}
