package com.nexpcb.pro

import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.FootprintInstance
import com.nexpcb.pro.domain.model.UnitsNm
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.ui.pcb.PcbEditorScreen
import com.nexpcb.pro.viewmodel.PcbEditorTool
import com.nexpcb.pro.viewmodel.ProjectWorkspaceViewModel
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.max
import kotlin.math.min

/**
 * Phase 8 Compose touch tests on the real PcbEditorScreen + ProjectWorkspaceViewModel (device/emulator):
 * box selection, footprint drag (placement), one-finger pan, pinch zoom and pad-to-pad track routing.
 * Screen <-> nm mapping replicates the editor's documented auto-fit (board centred, px/mm = fit).
 */
@RunWith(AndroidJUnit4::class)
class PcbTouchGestureInstrumentedTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var vm: ProjectWorkspaceViewModel
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        val name = "UiTest_${System.nanoTime()}"
        vm = ProjectWorkspaceViewModel()
        var loaded = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            vm.loadProject(ctx, name) { loaded = true }
        }
        compose.waitUntil(10_000) { loaded }
        val tpl = ComponentLibrary.buildTemplateCircuit("ne555_pwm", name)
        var synced = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            vm.syncSchematicStateFromCanvas(ctx, tpl.components, tpl.wires)
            vm.updatePcbFromSchematic(ctx) { synced = true }
        }
        compose.waitUntil(10_000) { synced }
        compose.setContent { PcbEditorScreen(viewModel = vm, onOpen3dViewer = {}) }
        compose.waitForIdle()
        compose.waitUntil(10_000) { vm.uiState.value.drcReport.ratsnest.isNotEmpty() }
    }

    /** Same formula as PcbEditorScreen's first-open auto-fit. */
    private inner class Mapper {
        val canvas = compose.onNodeWithTag("pcb_editor_canvas").fetchSemanticsNode().size
        val b = vm.uiState.value.document.pcb.boardOutline.boundsNm()
        val fit = min(
            (canvas.width - 140f) / max(18.0, UnitsNm.toMm(b.widthNm)).toFloat(),
            (canvas.height - 120f) / max(14.0, UnitsNm.toMm(b.heightNm)).toFloat()
        ).coerceIn(3.5f, 28f)
        val pan = Offset(
            canvas.width / 2f - UnitsNm.toMm(b.centerXNm).toFloat() * fit,
            canvas.height / 2f - UnitsNm.toMm(b.centerYNm).toFloat() * fit
        )
        fun toPx(xNm: Long, yNm: Long) = Offset(
            pan.x + UnitsNm.toMm(xNm).toFloat() * fit,
            pan.y + UnitsNm.toMm(yNm).toFloat() * fit
        )
    }

    private fun largestFootprint(): FootprintInstance = vm.uiState.value.document.pcb.footprints.maxBy {
        val d = FootprintLibrary.findById(it.footprintId)!!
        d.courtyardWidthNm * d.courtyardHeightNm
    }

    private fun canvas() = compose.onNodeWithTag("pcb_editor_canvas")

    @Test
    fun boxSelect_selectsAllFootprintsInsideRectangle() {
        compose.onNodeWithText("⬚ Quét Khối").performScrollTo().performClick()
        compose.waitUntil(3_000) { vm.uiState.value.activeTool == PcbEditorTool.BOX_SELECT }
        canvas().performTouchInput { swipe(Offset(2f, 2f), Offset(width - 2f, height - 2f), 600) }
        compose.waitForIdle()
        val all = vm.uiState.value.document.pcb.footprints.map { it.id }.toSet()
        assertEquals(all, vm.uiState.value.selectedFootprintIds)
    }

    @Test
    fun dragFootprint_movesPcbPlacementOnly_snappedToGrid() {
        val m = Mapper()
        val fp = largestFootprint()
        val start = m.toPx(fp.xNm, fp.yNm)
        val schBefore = vm.uiState.value.document.schematic
        canvas().performTouchInput { swipe(start, start + Offset(120f, 0f), 700) }
        compose.waitForIdle()
        val after = vm.uiState.value.document.pcb.footprints.first { it.id == fp.id }
        assertTrue("footprint must move right (before=${fp.xNm}, after=${after.xNm})", after.xNm > fp.xNm + UnitsNm.mm(3.0))
        assertEquals("move must snap to grid", 0L, after.xNm % vm.uiState.value.gridStepNm)
        assertEquals("schematic must be untouched by PCB placement", schBefore, vm.uiState.value.document.schematic)
        assertTrue(vm.uiState.value.canUndo)
    }

    @Test
    fun oneFingerPan_onEmptyArea_shiftsViewport() {
        val m = Mapper()
        val fp = largestFootprint()
        val old = m.toPx(fp.xNm, fp.yNm)
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
        val delta = Offset(0f, 220f)
        // Start outside the board (top-left margin) so the drag pans instead of moving a footprint
        canvas().performTouchInput { swipe(Offset(4f, 4f), Offset(4f, 4f) + delta, 600) }
        compose.waitForIdle()
        canvas().performTouchInput { click(old) }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        assertFalse("old screen position must no longer hit the footprint after pan",
            fp.id in vm.uiState.value.selectedFootprintIds)
        canvas().performTouchInput { click(old + Offset(0f, delta.y - slop)) }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        assertTrue("footprint must be hit at its panned position", fp.id in vm.uiState.value.selectedFootprintIds)
    }

    @Test
    fun pinchZoomOut_keepsBoardVisibleAndInteractive() {
        canvas().performTouchInput {
            pinch(center + Offset(-200f, 0f), center + Offset(-40f, 0f), center + Offset(200f, 0f), center + Offset(40f, 0f), 500)
        }
        compose.waitForIdle()
        compose.onNodeWithText("⬚ Quét Khối").performScrollTo().performClick()
        compose.waitUntil(3_000) { vm.uiState.value.activeTool == PcbEditorTool.BOX_SELECT }
        canvas().performTouchInput { swipe(Offset(2f, 2f), Offset(width - 2f, height - 2f), 600) }
        compose.waitForIdle()
        assertEquals(vm.uiState.value.document.pcb.footprints.size, vm.uiState.value.selectedFootprintIds.size)
    }

    @Test
    fun routeTrack_padToPad_assignsNetAndRemovesAirwire() {
        val m = Mapper()
        val before = vm.uiState.value.drcReport.ratsnest
        val air = before.first()
        compose.onNodeWithText("╱ Đi Mạch").performScrollTo().performClick()
        compose.waitUntil(3_000) { vm.uiState.value.activeTool == PcbEditorTool.ROUTE_TRACK }
        canvas().performTouchInput { click(m.toPx(air.fromXNm, air.fromYNm)) }
        compose.mainClock.advanceTimeBy(600)
        canvas().performTouchInput { click(m.toPx(air.toXNm, air.toYNm)) }
        compose.mainClock.advanceTimeBy(600)
        compose.waitUntil(5_000) { vm.uiState.value.document.pcb.tracks.isNotEmpty() }
        val tracks = vm.uiState.value.document.pcb.tracks
        assertTrue("all new segments carry the pad net", tracks.all { it.netName == air.netName })
        val first = tracks.first()
        assertEquals(air.fromXNm, first.startXNm)
        assertEquals(air.fromYNm, first.startYNm)
        assertEquals(air.toXNm, tracks.last().endXNm)
        assertEquals(air.toYNm, tracks.last().endYNm)
        compose.waitUntil(5_000) { vm.uiState.value.drcReport.ratsnest.size < before.size }
    }
}
