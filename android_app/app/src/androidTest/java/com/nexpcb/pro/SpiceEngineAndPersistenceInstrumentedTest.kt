package com.nexpcb.pro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.engine.CircuitRouter
import com.nexpcb.pro.engine.SpiceSimulator
import com.nexpcb.pro.model.CircuitState
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.WireConnection
import com.nexpcb.pro.util.ExportManager
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * End-to-end Android instrumented verification of:
 * 1. Native C++ MNA SPICE engine (libnexpcb_spice_engine.so) across ALL 13 demo templates.
 * 2. Physical verification of BJT motor driver, overload fault, and NE555 PWM oscillation.
 * 3. AVR-only firmware HEX enforcement across MCU types.
 * 4. Atomic ProjectRepository persistence + .bak corruption recovery + rename/delete.
 * 5. Schematic PNG export fit-to-content (1600x1000, zero clipping on wide circuits).
 */
@RunWith(AndroidJUnit4::class)
class SpiceEngineAndPersistenceInstrumentedTest {

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun all13DemoTemplates_passDrcAndConvergeInNativeCppEngine() {
        assertTrue("Native libnexpcb_spice_engine.so must be loaded", SpiceSimulator.nativeLoaded)
        val templates = listOf(
            "bjt_driver", "buck_12v", "stepper_a4988", "servo_sg90",
            "vfd_inverter_3ph", "astable_multi", "ne555_pwm", "h_bridge",
            "opamp_amp", "stm32_qfp_555", "overload_fault", "rectifier_filter",
            "k33_nonplanar_1layer"
        )
        for (tplId in templates) {
            SpiceSimulator.stopSimulation()
            SpiceSimulator.resetEngineNative()
            val circuit = ComponentLibrary.buildTemplateCircuit(tplId, "Inst_$tplId")
            val drc = SpiceSimulator.runDrc(circuit.components, circuit.wires)
            assertTrue(
                "Template '$tplId' must have 0 DRC errors, got: ${drc.errors}",
                drc.isValid && drc.errors.isEmpty()
            )
            val netlist = SpiceSimulator.compileCanvasNetlist(circuit.components, circuit.wires)
            assertTrue("Template '$tplId' netlist must be non-empty", netlist.isNotBlank())
            val loaded = SpiceSimulator.loadNetlist(netlist)
            assertTrue("Template '$tplId' must load into C++ engine", loaded)

            SpiceSimulator.startSimulation()
            repeat(25) { SpiceSimulator.stepSimulation(0.001) }
            val converged = SpiceSimulator.hasConverged()
            val lastErr = SpiceSimulator.getLastError()
            val allJson = SpiceSimulator.getAllTelemetryJson()
            SpiceSimulator.stopSimulation()

            assertTrue("Template '$tplId' must converge in C++ MNA engine, err=$lastErr", converged)
            assertTrue("Template '$tplId' must return JSON telemetry", allJson.length > 2)
        }
    }

    @Test
    fun nativeCppEngine_verifiesPhysicalBehaviorOnCoreTemplates() {
        assertTrue(SpiceSimulator.nativeLoaded)

        // 1. BJT Motor Driver: motor M1 must receive drive voltage/RPM
        SpiceSimulator.resetEngineNative()
        val bjt = ComponentLibrary.buildTemplateCircuit("bjt_driver", "Inst_Bjt")
        assertTrue(SpiceSimulator.loadNetlist(SpiceSimulator.compileCanvasNetlist(bjt.components, bjt.wires)))
        SpiceSimulator.startSimulation()
        repeat(20) { SpiceSimulator.stepSimulation(0.001) }
        assertTrue("bjt_driver must converge", SpiceSimulator.hasConverged())
        val m1 = SpiceSimulator.getComponentTelemetry("M1")
        SpiceSimulator.stopSimulation()
        val m1V = m1.values["Vdc(V)"] ?: m1.values["V"] ?: 0.0
        val m1Rpm = m1.values["RPM"] ?: m1.values["rpm"] ?: 0.0
        assertTrue("Motor M1 must be driven (V=$m1V, RPM=$m1Rpm, raw=${m1.values})", abs(m1V) > 2.0 && m1Rpm > 5.0)

        // 2. Overload Fault: electrolytic capacitor C1 must enter BLOWN and resistor R1 OVERHEAT
        SpiceSimulator.resetEngineNative()
        val fault = ComponentLibrary.buildTemplateCircuit("overload_fault", "Inst_Fault")
        assertTrue(SpiceSimulator.loadNetlist(SpiceSimulator.compileCanvasNetlist(fault.components, fault.wires)))
        SpiceSimulator.startSimulation()
        repeat(20) { SpiceSimulator.stepSimulation(0.001) }
        val faultArr = JSONArray(SpiceSimulator.getAllTelemetryJson())
        SpiceSimulator.stopSimulation()
        var foundCapBlown = false
        var foundResOverheat = false
        for (i in 0 until faultArr.length()) {
            val item = faultArr.getJSONObject(i)
            val id = item.optString("id", "")
            val st = item.optString("status", "")
            if (id == "C1" && st == "BLOWN") foundCapBlown = true
            if (id == "R1" && st == "OVERHEAT") foundResOverheat = true
        }
        assertTrue("overload_fault C1 must be BLOWN and R1 OVERHEAT, got=$faultArr", foundCapBlown && foundResOverheat)

        // 3. NE555 PWM: output voltage must toggle dynamically across steps
        SpiceSimulator.resetEngineNative()
        val ne555 = ComponentLibrary.buildTemplateCircuit("ne555_pwm", "Inst_555")
        assertTrue(SpiceSimulator.loadNetlist(SpiceSimulator.compileCanvasNetlist(ne555.components, ne555.wires)))
        SpiceSimulator.startSimulation()
        var minOut = Double.POSITIVE_INFINITY
        var maxOut = Double.NEGATIVE_INFINITY
        repeat(80) {
            SpiceSimulator.stepSimulation(0.0002)
            assertTrue("NE555 step must converge", SpiceSimulator.hasConverged())
            val u1 = SpiceSimulator.getComponentTelemetry("U1")
            val vOut = u1.values["Vout(V)"] ?: u1.values["Vout"] ?: u1.values["V_OUT"] ?: 0.0
            if (vOut < minOut) minOut = vOut
            if (vOut > maxOut) maxOut = vOut
        }
        SpiceSimulator.stopSimulation()
        assertTrue("NE555 PWM output must oscillate (min=$minOut, max=$maxOut)", (maxOut - minOut) > 1.5)
    }

    @Test
    fun avrFirmwareGate_acceptsAvrAndRejectsStm32() {
        assertTrue(SpiceSimulator.supportsAvrFirmware("ATMEGA328P"))
        assertFalse(SpiceSimulator.supportsAvrFirmware("STM32F103"))

        SpiceSimulator.resetEngineNative()
        val stmCircuit = ComponentLibrary.buildTemplateCircuit("stm32_qfp_555", "Inst_Stm")
        assertTrue(SpiceSimulator.loadNetlist(SpiceSimulator.compileCanvasNetlist(stmCircuit.components, stmCircuit.wires)))
        val (stmOk, stmMsg) = SpiceSimulator.loadMcuHex("U1", SpiceSimulator.SAMPLE_AVR_BLINK_HEX, "STM32F103")
        assertFalse("STM32F103 must NOT accept AVR Intel HEX firmware (msg=$stmMsg)", stmOk)
    }

    @Test
    fun atomicPersistence_saveReloadRenameDeleteAndBackupRecovery() {
        val testDir = File(ctx.cacheDir, "inst_repo_${System.nanoTime()}").apply { mkdirs() }
        val legacyDir = File(ctx.cacheDir, "inst_legacy_${System.nanoTime()}").apply { mkdirs() }
        try {
            val name = "Atomic_Test_${System.nanoTime()}"
            val blank = CircuitState(projectName = name, components = emptyList(), wires = emptyList())
            val doc = ProjectRepository.fromLegacyCircuitState(blank)

            // Write twice so .bak exists
            assertTrue(ProjectRepository.saveToFile(testDir, doc))
            val bjtState = ComponentLibrary.buildTemplateCircuit("bjt_driver", name)
            val docV2 = ProjectRepository.fromLegacyCircuitState(bjtState)
            assertTrue(ProjectRepository.saveToFile(testDir, docV2))

            val loaded = ProjectRepository.loadFromFile(testDir, name)
            assertNotNull(loaded)
            assertEquals(bjtState.components.size, loaded!!.schematic.symbols.size)

            // Corrupt primary file and verify .bak fallback recovers cleanly
            val primaryFile = File(testDir, "${ProjectRepository.stableIdFromName(name)}.json")
            assertTrue(primaryFile.exists())
            primaryFile.writeText("{corrupted-json-truncated", Charsets.UTF_8)
            val recovered = ProjectRepository.loadFromFile(testDir, name)
            assertNotNull("Corrupted primary JSON must recover from .bak", recovered)

            // Restore clean primary, then verify listing, rename, and delete
            assertTrue(ProjectRepository.saveToFile(testDir, docV2))
            val listed = ProjectRepository.listProjects(testDir, legacyDir)
            assertEquals(1, listed.size)
            assertEquals(name, listed.first().projectName)

            val newName = "${name}_Renamed"
            assertTrue(ProjectRepository.renameProject(testDir, name, newName, legacyDir))
            val afterRename = ProjectRepository.listProjects(testDir, legacyDir)
            assertEquals(1, afterRename.size)
            assertEquals(newName, afterRename.first().projectName)

            assertTrue(ProjectRepository.deleteProject(testDir, newName, legacyDir))
            assertTrue(ProjectRepository.listProjects(testDir, legacyDir).isEmpty())
        } finally {
            testDir.deleteRecursively()
            legacyDir.deleteRecursively()
        }
    }

    @Test
    fun exportToPng_wideCircuit_fitsInside1600x1000WithoutClipping() {
        val circuit = ComponentLibrary.buildTemplateCircuit("bjt_driver", "WideExportTest")
        val outFile = ExportManager.exportToPng(ctx, "WideExportTest", circuit.components, circuit.wires)
        assertTrue("Exported PNG file must exist and be non-empty", outFile.exists() && outFile.length() > 4096L)

        val bmp = BitmapFactory.decodeFile(outFile.absolutePath)
        assertNotNull("Exported PNG must decode cleanly", bmp)
        assertEquals(1600, bmp.width)
        assertEquals(1000, bmp.height)

        // Verify fit transform maps every component strictly within canvas bounds
        val routed = CircuitRouter.routeAllWires(circuit.components, circuit.wires)
        val fit = ExportManager.computeExportFitTransform(circuit.components, routed, 1600f, 1000f)
        for (c in circuit.components) {
            val sx = fit.toCanvasX(c.x)
            val sy = fit.toCanvasY(c.y)
            assertTrue("Component ${c.id} X=$sx must be inside [20, 1580]", sx in 20f..1580f)
            assertTrue("Component ${c.id} Y=$sy must be inside [20, 980]", sy in 20f..980f)
        }
        bmp.recycle()
        outFile.delete()
    }

    @Test
    fun exportToPdf_andPng_ne555AndBjtRenderCrisplyThroughAndroidPdfRenderer() {
        val ne555 = ComponentLibrary.buildTemplateCircuit("ne555_pwm", "VisualVerify_NE555")
        val pngFile = ExportManager.exportToPng(ctx, "VisualVerify_NE555", ne555.components, ne555.wires)
        val pdfFile = ExportManager.exportToPdf(ctx, "VisualVerify_NE555", ne555.components, ne555.wires)
        assertTrue("PNG must exist", pngFile.exists() && pngFile.length() > 8192L)
        assertTrue("PDF must exist", pdfFile.exists() && pdfFile.length() > 2048L)

        // Render PDF page 0 via Android PdfRenderer and verify crisp non-blank technical drawing
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                assertEquals("PDF must have 1 landscape A4 page", 1, renderer.pageCount)
                renderer.openPage(0).use { page ->
                    assertEquals(842, page.width)
                    assertEquals(595, page.height)
                    val renderBmp = Bitmap.createBitmap(1684, 1190, Bitmap.Config.ARGB_8888)
                    val c = Canvas(renderBmp)
                    c.drawColor(Color.WHITE)
                    page.render(renderBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    // Sample schematic drawing area [60..1000, 60..960] to prove non-white ink rendered cleanly
                    var darkInkPixels = 0
                    for (y in 80 until 960 step 6) {
                        for (x in 80 until 1000 step 6) {
                            val px = renderBmp.getPixel(x, y)
                            if (Color.red(px) < 220 || Color.green(px) < 220 || Color.blue(px) < 220) {
                                darkInkPixels++
                            }
                        }
                    }
                    assertTrue("Rendered PDF schematic region must have crisp ink strokes (count=$darkInkPixels)", darkInkPixels > 120)

                    // Save rasterized PDF preview inside app export dir for visual audit inspection
                    val pdfPreview = File(pdfFile.parentFile, "VisualVerify_NE555_PDF_Rendered.png")
                    pdfPreview.outputStream().use { renderBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    renderBmp.recycle()
                }
            }
        }

        // Also export BJT Driver PNG for visual pin-wire continuity verification
        val bjt = ComponentLibrary.buildTemplateCircuit("bjt_driver", "VisualVerify_BJT")
        val bjtPng = ExportManager.exportToPng(ctx, "VisualVerify_BJT", bjt.components, bjt.wires)
        assertTrue("BJT PNG must exist", bjtPng.exists() && bjtPng.length() > 8192L)
    }

    @Test
    fun extendedLibrary223Parts_convergeInNativeAndroidCppEngine() {
        assertTrue(SpiceSimulator.nativeLoaded)
        assertTrue("Catalog must contain >= 200 parts", ComponentLibrary.totalComponentCount >= 200)

        SpiceSimulator.stopSimulation()
        SpiceSimulator.resetEngineNative()
        val vcc = ComponentInstance("VCC1", ComponentLibrary.findDefinition("VCC"), 120f, 200f, value = "DC 16V/2A", voltageStr = "16V")
        val reg12 = ComponentInstance("REG1", ComponentLibrary.findDefinition("REG_7812"), 360f, 200f, value = "12V 1.5A")
        val dSch = ComponentInstance("D1", ComponentLibrary.findDefinition("DIODE_1N5819"), 600f, 200f, value = "1N5819")
        val rLoad = ComponentInstance("R1", ComponentLibrary.findDefinition("RES"), 820f, 200f, value = "100Ω")
        val qMos = ComponentInstance("Q1", ComponentLibrary.findDefinition("MOSFET_IRLZ44N"), 820f, 400f, value = "IRLZ44N")
        val vGate = ComponentInstance("VG1", ComponentLibrary.findDefinition("VCC"), 580f, 400f, value = "DC 5V/1A", voltageStr = "5V")
        val g1 = ComponentInstance("G1", ComponentLibrary.findDefinition("GND"), 360f, 480f, value = "0V")
        val comps = listOf(vcc, reg12, dSch, rLoad, qMos, vGate, g1)
        val wires = listOf(
            WireConnection("W1", "VCC1", "REG1", "VIN_16V", "1", "IN"),
            WireConnection("W2", "REG1", "G1", "GND", "GND", "1"),
            WireConnection("W3", "REG1", "D1", "V_12V", "OUT", "A"),
            WireConnection("W4", "D1", "R1", "V_SCH", "K", "1"),
            WireConnection("W5", "R1", "Q1", "N_DRAIN", "2", "D"),
            WireConnection("W6", "VG1", "Q1", "V_GATE", "1", "G"),
            WireConnection("W7", "Q1", "G1", "GND", "S", "1")
        )
        val drc = SpiceSimulator.runDrc(comps, wires)
        assertTrue("Extended library circuit must pass DRC, errs=${drc.errors}", drc.isValid)
        val netlist = SpiceSimulator.compileCanvasNetlist(comps, wires)
        assertTrue("Extended circuit must load in native C++17 engine", SpiceSimulator.loadNetlist(netlist))
        SpiceSimulator.startSimulation()
        repeat(15) { SpiceSimulator.stepSimulation(0.001) }
        val ok = SpiceSimulator.hasConverged()
        val regTel = SpiceSimulator.getComponentTelemetry("REG1")
        val mosTel = SpiceSimulator.getComponentTelemetry("Q1")
        SpiceSimulator.stopSimulation()
        assertTrue("Extended circuit must converge", ok)
        val v12 = regTel.values["Vout(V)"] ?: regTel.values["Vout"] ?: 0.0
        val vDs = mosTel.values["Vds(V)"] ?: mosTel.values["Vds"] ?: 99.0
        assertTrue("LM7812 must output ~12V (got $v12, raw=${regTel.values})", v12 in 11.4..12.5)
        assertTrue("IRLZ44N must switch ON when 5V gate applied (Vds=$vDs, raw=${mosTel.values})", abs(vDs) < 2.5)
    }
}
