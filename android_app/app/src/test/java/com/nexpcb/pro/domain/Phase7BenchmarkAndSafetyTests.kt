package com.nexpcb.pro.domain

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.domain.usecase.PcbDrcEngine
import com.nexpcb.pro.domain.usecase.SyncSchematicToPcbUseCase
import com.nexpcb.pro.export.fab.GerberExporter
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * Phase 7: Basic editor-pipeline benchmarks for 50 / 100 / 250 footprints, plus footprint assignment safety.
 * Measures the CPU work the PCB editor performs off the main thread on each edit:
 * Update-PCB-from-Schematic (ECO), pad resolution (render input), full DRC + ratsnest and Gerber F.Cu export.
 * Results are written to build/reports/benchmarks/pcb_pipeline_benchmark.txt for docs/TEST_REPORT.md.
 */
class Phase7BenchmarkAndSafetyTests {

    private fun chainSchematic(n: Int): SchematicDocument {
        val symbols = (1..n).map { i ->
            SymbolInstance("R$i", "R$i", "RES", "1k", "RES_AXIAL_0400", i * 10_000L, 10_000L)
        }
        val wires = (1 until n).map { i ->
            SchematicWire("W$i", "R$i", "2", "R${i + 1}", "1")
        }
        return SchematicDocument(symbols = symbols, wires = wires)
    }

    private data class BenchRow(val n: Int, val syncMs: Double, val padsMs: Double, val drcMs: Double, val gerberMs: Double, val pads: Int, val airwires: Int)

    private fun timeMs(block: () -> Unit): Double {
        val t0 = System.nanoTime()
        block()
        return (System.nanoTime() - t0) / 1_000_000.0
    }

    private fun runBench(n: Int): BenchRow {
        val sch = chainSchematic(n)
        lateinit var pcb: PcbDocument
        // warm-up (JIT) on the same input, not counted
        SyncSchematicToPcbUseCase.execute(sch, PcbDocument())

        val syncMs = timeMs { pcb = SyncSchematicToPcbUseCase.execute(sch, PcbDocument()).updatedPcb }
        assertEquals(n, pcb.footprints.size)

        var padCount = 0
        val padsMs = timeMs {
            padCount = pcb.footprints.sumOf { fp ->
                fp.resolvePads(FootprintLibrary.findById(fp.footprintId)!!).size
            }
        }
        assertEquals(2 * n, padCount)

        PcbDrcEngine.analyze(pcb) // warm-up
        var airwires = 0
        val drcMs = timeMs { airwires = PcbDrcEngine.analyze(pcb).ratsnest.size }
        // A chain of n resistors has n-1 two-pin nets, each unrouted -> exactly n-1 MST airwires.
        assertEquals(n - 1, airwires)

        var gbr = ""
        val gerberMs = timeMs { gbr = GerberExporter.exportLayer(pcb, LayerId.F_CU) }
        assertTrue(gbr.trimEnd().endsWith("M02*"))

        return BenchRow(n, syncMs, padsMs, drcMs, gerberMs, padCount, airwires)
    }

    @Test
    fun benchmark_50_100_250_footprints_pipelineCompletesWithinBudget() {
        val rows = listOf(50, 100, 250).map { runBench(it) }
        val report = buildString {
            appendLine("PCB pipeline benchmark (JVM unit test host, single thread, ms)")
            appendLine("footprints | pads | airwires | sync(ECO) | resolvePads | DRC+ratsnest | Gerber F.Cu")
            rows.forEach { r ->
                appendLine(String.format(java.util.Locale.US, "%10d | %4d | %8d | %9.2f | %11.2f | %12.2f | %11.2f",
                    r.n, r.pads, r.airwires, r.syncMs, r.padsMs, r.drcMs, r.gerberMs))
            }
        }
        println(report)
        val out = File("build/reports/benchmarks").apply { mkdirs() }
        File(out, "pcb_pipeline_benchmark.txt").writeText(report)

        // Generous budget so the test is stable on CI, but catches accidental O(n^3)+ regressions.
        rows.forEach { r ->
            assertTrue("DRC for ${r.n} footprints took ${r.drcMs} ms", r.drcMs < 20_000.0)
            assertTrue("Sync for ${r.n} footprints took ${r.syncMs} ms", r.syncMs < 10_000.0)
        }
    }

    @Test
    fun footprintCandidates_areExplicitAndPadCountCompatible() {
        val res = FootprintLibrary.candidateFootprintsForType("RES")
        assertEquals("RES_AXIAL_0400", res.first())
        assertTrue(res.contains("SMD_0805"))
        assertNull("Last candidate must be 'None'", res.last())

        // NE555 (8-pin) must only be offered 8-pad THT/SMD footprints, never a 2-pad footprint
        val ne555 = FootprintLibrary.candidateFootprintsForType("NE555")
        assertEquals(listOf("DIP-8_W7.62mm", "SOIC-8_P1.27mm", null), ne555)
        assertTrue(ne555.filterNotNull().all { FootprintLibrary.findById(it)!!.pads.size == 8 })

        // Virtual symbols are never PCB-placed
        assertEquals(listOf<String?>(null), FootprintLibrary.candidateFootprintsForType("GND"))
    }

    @Test
    fun symbolWithoutFootprint_isReportedUnassigned_andNotPlaced() {
        val sch = SchematicDocument(
            symbols = listOf(
                SymbolInstance("R1", "R1", "RES", "1k", null, 0L, 0L),
                SymbolInstance("R2", "R2", "RES", "1k", "SMD_0805", 10_000L, 0L)
            ),
            wires = listOf(SchematicWire("W1", "R1", "2", "R2", "1"))
        )
        val res = SyncSchematicToPcbUseCase.execute(sch, PcbDocument())
        assertEquals(listOf("R2"), res.updatedPcb.footprints.map { it.refDes })
        assertTrue(res.eco.unassignedSchematicSymbols.any { it.contains("R1") })
    }
}
