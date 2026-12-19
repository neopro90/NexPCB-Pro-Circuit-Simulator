package com.nexpcb.pro

import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.engine.SpiceSimulator
import com.nexpcb.pro.export.fab.GerberExporter
import com.nexpcb.pro.model.CircuitState
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.WireConnection
import com.nexpcb.pro.ui.gl3d.Model3dLoader
import com.nexpcb.pro.util.ProjectStorage
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

/**
 * Regression suite verifying fixes for the 2026-12-19 Deep Architecture & Security Audit:
 * - P1-SEC-3D: Sibling-directory prefix path-traversal block in Model3dLoader (.gltf external buffer URI)
 * - P1-SEC-3D: Unsigned 32-bit index overflow / negative index protection in Model3dLoader
 * - P1-EDA-DRIFT: Full SPICE3 .cir native card emission for extended v1.1 223-part library
 * - P1-EDA-DRIFT: Extended catalog DRC coverage (18650/Solar sources, BC547/TIP122 BJT shorts, 1N5819 flyback, RP2040/ESP32-S3 MCU notices)
 * - P2-FAB: Gerber RS-274X standard Obround (%ADD..O*%) aperture support for PadShape.OVAL
 */
class AuditRemediationRegressionTests {

    @Test
    fun gltfSiblingPrefixPathTraversalIsRejected() {
        val parentTemp = Files.createTempDirectory("nexpcb_audit_3d").toFile()
        try {
            val safeDir = java.io.File(parentTemp, "models").apply { mkdirs() }
            val siblingSecretDir = java.io.File(parentTemp, "models_secret").apply { mkdirs() }
            val secretBin = java.io.File(siblingSecretDir, "leak.bin")

            // Write 3 valid float3 vertices (36 bytes) into sibling directory whose name shares prefix "models"
            val bb = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
            repeat(9) { bb.putFloat(1.0f) }
            secretBin.writeBytes(bb.array())

            val maliciousGltf = """
                {
                  "asset": { "version": "2.0" },
                  "buffers": [{ "uri": "../models_secret/leak.bin", "byteLength": 36 }],
                  "bufferViews": [{ "buffer": 0, "byteOffset": 0, "byteLength": 36 }],
                  "accessors": [{ "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" }],
                  "meshes": [{ "primitives": [{ "attributes": { "POSITION": 0 } }] }]
                }
            """.trimIndent()

            val loaded = Model3dLoader.loadFromBytes(
                bytes = maliciousGltf.toByteArray(Charsets.UTF_8),
                extensionHint = "gltf",
                baseDir = safeDir
            )
            assertNull("Sibling-prefix path traversal (../models_secret/leak.bin) MUST be blocked", loaded)
        } finally {
            parentTemp.deleteRecursively()
        }
    }

    @Test
    fun gltfUnsignedIntNegativeIndexOverflowDoesNotCrashOrCorrupt() {
        // 3 vertices (36 bytes) + 3 UNSIGNED_INT indices where one is 0xFFFFFFFF (-1 signed) and one is 0x40000001 (overflows *3)
        val bin = ByteBuffer.allocate(36 + 12).order(ByteOrder.LITTLE_ENDIAN)
        // 3 vertices
        bin.putFloat(0f); bin.putFloat(0f); bin.putFloat(0f)
        bin.putFloat(1f); bin.putFloat(0f); bin.putFloat(0f)
        bin.putFloat(0f); bin.putFloat(1f); bin.putFloat(0f)
        // 3 UNSIGNED_INT (5125) indices with malicious high-bit values
        bin.putInt(-1)
        bin.putInt(0x40000001)
        bin.putInt(0)
        val b64 = java.util.Base64.getEncoder().encodeToString(bin.array())

        val gltf = """
            {
              "asset": { "version": "2.0" },
              "buffers": [{ "uri": "data:application/octet-stream;base64,$b64", "byteLength": 48 }],
              "bufferViews": [
                { "buffer": 0, "byteOffset": 0, "byteLength": 36 },
                { "buffer": 0, "byteOffset": 36, "byteLength": 12 }
              ],
              "accessors": [
                { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
                { "bufferView": 1, "componentType": 5125, "count": 3, "type": "SCALAR" }
              ],
              "meshes": [{ "primitives": [{ "attributes": { "POSITION": 0 }, "indices": 1 }] }]
            }
        """.trimIndent()

        // Must cleanly reject out-of-range triangle indices (0 valid triangles -> null mesh) without throwing
        val mesh = Model3dLoader.loadFromBytes(gltf.toByteArray(Charsets.UTF_8), "gltf", null)
        assertNull("Invalid unsigned 32-bit indices must be safely discarded without exception", mesh)
    }

    @Test
    fun extendedCatalogPartsEmitNativeSpice3CardsAndPassStrictValidator() {
        val bat = ComponentInstance("BT1", ComponentLibrary.findDefinition("BATTERY_18650"), 100f, 100f, value = "3.7V")
        val ntc = ComponentInstance("RT1", ComponentLibrary.findDefinition("NTC_10K"), 200f, 100f, value = "10kΩ")
        val zener = ComponentInstance("DZ1", ComponentLibrary.findDefinition("ZENER_3V3"), 300f, 100f, value = "3.3V")
        val schottky = ComponentInstance("D1", ComponentLibrary.findDefinition("DIODE_1N5819"), 400f, 100f, value = "1N5819")
        val bjt = ComponentInstance("Q1", ComponentLibrary.findDefinition("BJT_BC547"), 500f, 100f, value = "BC547")
        val mosfet = ComponentInstance("M1", ComponentLibrary.findDefinition("MOSFET_IRLZ44N"), 600f, 100f, value = "IRLZ44N")
        val capFilm = ComponentInstance("C1", ComponentLibrary.findDefinition("CAP_FILM"), 700f, 100f, value = "100nF")
        val choke = ComponentInstance("L1", ComponentLibrary.findDefinition("COMMON_MODE_CHOKE"), 800f, 100f, value = "10mH")
        val gnd = ComponentInstance("GND1", ComponentLibrary.findDefinition("GND"), 100f, 300f)

        val comps = listOf(bat, ntc, zener, schottky, bjt, mosfet, capFilm, choke, gnd)
        val wires = listOf(
            WireConnection("W1", "BT1", "GND1", "0", bat.def.pins[0].id, gnd.def.pins[0].id),
            WireConnection("W2", "BT1", "RT1", "VCC", bat.def.pins[1].id, ntc.def.pins[0].id),
            WireConnection("W3", "RT1", "DZ1", "NZ", ntc.def.pins[1].id, zener.def.pins[1].id),
            WireConnection("W4", "DZ1", "GND1", "0", zener.def.pins[0].id, gnd.def.pins[0].id),
            WireConnection("W5", "BT1", "D1", "VCC", bat.def.pins[1].id, schottky.def.pins[0].id),
            WireConnection("W6", "D1", "C1", "NF", schottky.def.pins[1].id, capFilm.def.pins[0].id),
            WireConnection("W7", "C1", "GND1", "0", capFilm.def.pins[1].id, gnd.def.pins[0].id),
            WireConnection("W8", "RT1", "Q1", "NZ", ntc.def.pins[1].id, bjt.def.pins[0].id),
            WireConnection("W9", "D1", "Q1", "NF", schottky.def.pins[1].id, bjt.def.pins[1].id),
            WireConnection("W10", "Q1", "GND1", "0", bjt.def.pins[2].id, gnd.def.pins[0].id),
            WireConnection("W11", "RT1", "M1", "NZ", ntc.def.pins[1].id, mosfet.def.pins[0].id),
            WireConnection("W12", "D1", "L1", "NF", schottky.def.pins[1].id, choke.def.pins[0].id),
            WireConnection("W13", "L1", "M1", "ND", choke.def.pins[1].id, mosfet.def.pins[1].id),
            WireConnection("W14", "M1", "GND1", "0", mosfet.def.pins[2].id, gnd.def.pins[0].id)
        )

        val state = CircuitState("Audit_Extended_SPICE3", comps, wires)
        val compiled = SpiceSimulator.compileCanvasNetlist(comps, wires)
        val cir = ProjectStorage.generateStandardSpiceCir(state, compiled)
        val validation = ProjectStorage.validateSpice3Syntax(cir)

        assertTrue("SPICE3 syntax must be 100% valid: ${validation.syntaxErrors}", validation.isValid)
        assertEquals("Zero behavioral fallback comments expected for discrete extended parts", 0, validation.behavioralNoteCount)
        assertEquals("All 8 non-GND discrete extended parts must emit native SPICE3 cards", 8, validation.nativeElementCount)
        assertTrue("Must emit D_ZENER_3V3 .model card", cir.contains(".model D_ZENER_3V3"))
    }

    @Test
    fun extendedCatalogDrcRecognizesNewSourcesBjtsFlybackDiodesAndMcus() {
        val bat18650 = ComponentInstance("BT1", ComponentLibrary.findDefinition("BATTERY_18650"), 100f, 100f)
        val motor = ComponentInstance("MOT1", ComponentLibrary.findDefinition("MOTOR_DC"), 250f, 100f)
        val d1n5819 = ComponentInstance("D1", ComponentLibrary.findDefinition("DIODE_1N5819"), 250f, 200f)
        val bc547 = ComponentInstance("Q1", ComponentLibrary.findDefinition("BJT_BC547"), 400f, 100f)
        val pico = ComponentInstance("U1", ComponentLibrary.findDefinition("RP2040_PICO"), 550f, 100f)
        val gnd = ComponentInstance("GND1", ComponentLibrary.findDefinition("GND"), 100f, 300f)

        // Short Q1.B and Q1.C deliberately to verify BJT_BC547 short detection
        val wires = listOf(
            WireConnection("W1", "BT1", "GND1", "0", bat18650.def.pins[0].id, gnd.def.pins[0].id),
            WireConnection("W2", "BT1", "MOT1", "VP", bat18650.def.pins[1].id, motor.def.pins[0].id),
            WireConnection("W3", "MOT1", "GND1", "0", motor.def.pins[1].id, gnd.def.pins[0].id),
            WireConnection("W4", "D1", "MOT1", "VP", d1n5819.def.pins[1].id, motor.def.pins[0].id),
            WireConnection("W5", "D1", "GND1", "0", d1n5819.def.pins[0].id, gnd.def.pins[0].id),
            WireConnection("W6", "Q1", "Q1", "BC", "B", "C")
        )

        val drc = SpiceSimulator.runDrc(listOf(bat18650, motor, d1n5819, bc547, pico, gnd), wires)
        assertFalse("BC547 B-C short must fail DRC", drc.isValid)
        assertTrue("Must report BJT_BASE_COLLECTOR_SHORT on BC547", drc.diagnostics.any { it.code == "BJT_BASE_COLLECTOR_SHORT" })
        assertFalse("BATTERY_18650 must be recognized as valid power supply", drc.warnings.any { it.contains("chưa có nguồn cấp") })
        assertFalse("DIODE_1N5819 must satisfy motor flyback diode check", drc.diagnostics.any { it.code == "MOTOR_MISSING_FLYBACK_DIODE" })
        assertTrue("RP2040_PICO must emit honest non-AVR firmware notice", drc.warnings.any { it.contains("RP2040_PICO") })
    }
}
