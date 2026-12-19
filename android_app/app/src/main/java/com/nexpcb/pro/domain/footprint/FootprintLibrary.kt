package com.nexpcb.pro.domain.footprint

import com.nexpcb.pro.domain.model.FootprintDefinition
import com.nexpcb.pro.domain.model.PadDefinition
import com.nexpcb.pro.domain.model.PadShape
import com.nexpcb.pro.domain.model.PadType
import com.nexpcb.pro.domain.model.SilkLineNm
import com.nexpcb.pro.domain.model.UnitsNm

/**
 * Canonical PCB Footprint catalog in exact nanometres (nm) supporting both Through-Hole (THT)
 * and Surface-Mount (SMD: 0603/0805/1206, SOD-123, SMA, SOT-23, SOT-223, SOIC, 4-Row QFP).
 * Also defines deterministic symbol-pin -> physical footprint-pad number mapping.
 */
object FootprintLibrary {

    private fun rectSilk(halfW: Long, halfH: Long): List<SilkLineNm> = listOf(
        SilkLineNm(-halfW, -halfH, halfW, -halfH),
        SilkLineNm(halfW, -halfH, halfW, halfH),
        SilkLineNm(halfW, halfH, -halfW, halfH),
        SilkLineNm(-halfW, halfH, -halfW, -halfH)
    )

    private fun thtPad(
        num: String,
        xMm: Double,
        yMm: Double,
        diaMm: Double = 1.6,
        drillMm: Double = 0.8,
        shape: PadShape = if (num == "1") PadShape.RECT else PadShape.CIRCLE
    ): PadDefinition = PadDefinition(
        number = num,
        type = PadType.THT,
        shape = shape,
        relXNm = UnitsNm.mm(xMm),
        relYNm = UnitsNm.mm(yMm),
        sizeXNm = UnitsNm.mm(diaMm),
        sizeYNm = UnitsNm.mm(diaMm),
        drillNm = UnitsNm.mm(drillMm)
    )

    private fun smdPad(
        num: String,
        xMm: Double,
        yMm: Double,
        wMm: Double,
        hMm: Double
    ): PadDefinition = PadDefinition(
        number = num,
        type = PadType.SMD,
        shape = PadShape.ROUNDRECT,
        relXNm = UnitsNm.mm(xMm),
        relYNm = UnitsNm.mm(yMm),
        sizeXNm = UnitsNm.mm(wMm),
        sizeYNm = UnitsNm.mm(hMm),
        drillNm = 0L
    )

    private fun dipFootprint(id: String, name: String, pinCount: Int, rowSpanMm: Double = 7.62): FootprintDefinition {
        val halfPins = pinCount / 2
        val pads = mutableListOf<PadDefinition>()
        val yOffset = (halfPins - 1) * 2.54 / 2.0
        for (i in 0 until halfPins) {
            // Left column: 1..halfPins top-to-bottom
            pads.add(thtPad("${i + 1}", -rowSpanMm / 2.0, -yOffset + i * 2.54, 1.55, 0.8))
        }
        for (i in 0 until halfPins) {
            // Right column: halfPins+1..pinCount bottom-to-top (JEDEC DIP counter-clockwise)
            pads.add(thtPad("${halfPins + 1 + i}", rowSpanMm / 2.0, yOffset - i * 2.54, 1.55, 0.8))
        }
        val bodyHalfW = UnitsNm.mm((rowSpanMm - 2.2) / 2.0)
        val bodyHalfH = UnitsNm.mm(yOffset + 1.15)
        return FootprintDefinition(
            footprintId = id,
            displayName = name,
            description = "Through-hole DIP-$pinCount (${rowSpanMm}mm row spacing)",
            pads = pads,
            courtyardWidthNm = UnitsNm.mm(rowSpanMm + 2.2),
            courtyardHeightNm = UnitsNm.mm(yOffset * 2.0 + 2.8),
            bodyHeightNm = UnitsNm.mm(3.8),
            hasExact3dModel = false,
            silkLines = rectSilk(bodyHalfW, bodyHalfH)
        )
    }

    private fun soicFootprint(
        id: String,
        name: String,
        pinCount: Int,
        pitchMm: Double = 1.27,
        spanMm: Double = 5.40
    ): FootprintDefinition {
        val halfPins = pinCount / 2
        val pads = mutableListOf<PadDefinition>()
        val yOffset = (halfPins - 1) * pitchMm / 2.0
        for (i in 0 until halfPins) {
            // Left column: 1..halfPins top-to-bottom
            pads.add(smdPad("${i + 1}", -spanMm / 2.0, -yOffset + i * pitchMm, 1.55, 0.62))
        }
        for (i in 0 until halfPins) {
            // Right column: halfPins+1..pinCount bottom-to-top (JEDEC SOIC counter-clockwise)
            pads.add(smdPad("${halfPins + 1 + i}", spanMm / 2.0, yOffset - i * pitchMm, 1.55, 0.62))
        }
        val bodyHalfW = UnitsNm.mm(1.95)
        val bodyHalfH = UnitsNm.mm(yOffset + 0.75)
        return FootprintDefinition(
            footprintId = id,
            displayName = name,
            description = "SMD SOIC-$pinCount (${pitchMm}mm pitch)",
            pads = pads,
            courtyardWidthNm = UnitsNm.mm(spanMm + 2.0),
            courtyardHeightNm = UnitsNm.mm(yOffset * 2.0 + 2.0),
            bodyHeightNm = UnitsNm.mm(1.65),
            hasExact3dModel = false,
            silkLines = rectSilk(bodyHalfW, bodyHalfH)
        )
    }

    private fun qfp4RowFootprint(
        id: String,
        name: String,
        pinsPerSide: Int = 4,
        pitchMm: Double = 1.27,
        spanMm: Double = 8.40
    ): FootprintDefinition {
        val pads = mutableListOf<PadDefinition>()
        val offset = (pinsPerSide - 1) * pitchMm / 2.0
        val halfSpan = spanMm / 2.0
        // Row 1 (Left side, top-to-bottom): 1..pinsPerSide
        for (i in 0 until pinsPerSide) {
            pads.add(smdPad("${i + 1}", -halfSpan, -offset + i * pitchMm, 1.45, 0.62))
        }
        // Row 2 (Bottom side, left-to-right): pinsPerSide+1..2*pinsPerSide
        for (i in 0 until pinsPerSide) {
            pads.add(smdPad("${pinsPerSide + 1 + i}", -offset + i * pitchMm, halfSpan, 0.62, 1.45))
        }
        // Row 3 (Right side, bottom-to-top): 2*pinsPerSide+1..3*pinsPerSide
        for (i in 0 until pinsPerSide) {
            pads.add(smdPad("${pinsPerSide * 2 + 1 + i}", halfSpan, offset - i * pitchMm, 1.45, 0.62))
        }
        // Row 4 (Top side, right-to-left): 3*pinsPerSide+1..4*pinsPerSide
        for (i in 0 until pinsPerSide) {
            pads.add(smdPad("${pinsPerSide * 3 + 1 + i}", offset - i * pitchMm, -halfSpan, 0.62, 1.45))
        }
        val bodyHalf = UnitsNm.mm(halfSpan - 1.05)
        return FootprintDefinition(
            footprintId = id,
            displayName = name,
            description = "Quad Flat Package 4-Row SMD (${pinsPerSide * 4} gull-wing pads)",
            pads = pads,
            courtyardWidthNm = UnitsNm.mm(spanMm + 2.0),
            courtyardHeightNm = UnitsNm.mm(spanMm + 2.0),
            bodyHeightNm = UnitsNm.mm(1.40),
            hasExact3dModel = false,
            silkLines = rectSilk(bodyHalf, bodyHalf)
        )
    }

    private fun dualRowHeader(id: String, name: String, pinIds: List<String>, colSpanMm: Double = 15.24): FootprintDefinition {
        val leftCount = (pinIds.size + 1) / 2
        val rightCount = pinIds.size - leftCount
        val pads = mutableListOf<PadDefinition>()
        val yOffL = (leftCount - 1) * 2.54 / 2.0
        for (i in 0 until leftCount) {
            pads.add(thtPad("${i + 1}", -colSpanMm / 2.0, -yOffL + i * 2.54, 1.65, 0.85))
        }
        val yOffR = (rightCount - 1) * 2.54 / 2.0
        for (i in 0 until rightCount) {
            pads.add(thtPad("${leftCount + 1 + i}", colSpanMm / 2.0, -yOffR + i * 2.54, 1.65, 0.85))
        }
        val maxSpanY = maxOf(yOffL, yOffR) * 2.0 + 3.2
        return FootprintDefinition(
            footprintId = id,
            displayName = name,
            description = "Dual-row module header (${pinIds.size} pins)",
            pads = pads,
            courtyardWidthNm = UnitsNm.mm(colSpanMm + 2.6),
            courtyardHeightNm = UnitsNm.mm(maxSpanY + 1.2),
            bodyHeightNm = UnitsNm.mm(5.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(colSpanMm / 2.0 - 1.3), UnitsNm.mm(maxSpanY / 2.0))
        )
    }

    val definitions: Map<String, FootprintDefinition> = listOf(
        // === PASSIVES: THT & SMD ===
        FootprintDefinition(
            footprintId = "RES_AXIAL_0400",
            displayName = "THT Axial 10.16mm (1/4W)",
            description = "Axial resistor / thermistor / fuse (10.16mm / 400mil pitch)",
            pads = listOf(thtPad("1", -5.08, 0.0), thtPad("2", 5.08, 0.0)),
            courtyardWidthNm = UnitsNm.mm(11.8),
            courtyardHeightNm = UnitsNm.mm(3.0),
            bodyHeightNm = UnitsNm.mm(2.4),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(3.1), UnitsNm.mm(1.15))
        ),
        FootprintDefinition(
            footprintId = "SMD_0603",
            displayName = "SMD 0603 (1608 Metric)",
            description = "Ultra-compact surface-mount passive 0603",
            pads = listOf(smdPad("1", -0.80, 0.0, 0.90, 0.95), smdPad("2", 0.80, 0.0, 0.90, 0.95)),
            courtyardWidthNm = UnitsNm.mm(2.8),
            courtyardHeightNm = UnitsNm.mm(1.5),
            bodyHeightNm = UnitsNm.mm(0.55),
            hasExact3dModel = false,
            silkLines = listOf(
                SilkLineNm(UnitsNm.mm(-0.25), UnitsNm.mm(-0.60), UnitsNm.mm(0.25), UnitsNm.mm(-0.60)),
                SilkLineNm(UnitsNm.mm(-0.25), UnitsNm.mm(0.60), UnitsNm.mm(0.25), UnitsNm.mm(0.60))
            )
        ),
        FootprintDefinition(
            footprintId = "SMD_0805",
            displayName = "SMD 0805 (2012 Metric)",
            description = "Surface-mount passive 0805",
            pads = listOf(smdPad("1", -1.05, 0.0, 0.95, 1.30), smdPad("2", 1.05, 0.0, 0.95, 1.30)),
            courtyardWidthNm = UnitsNm.mm(3.4),
            courtyardHeightNm = UnitsNm.mm(1.9),
            bodyHeightNm = UnitsNm.mm(0.75),
            hasExact3dModel = false,
            silkLines = listOf(
                SilkLineNm(UnitsNm.mm(-0.3), UnitsNm.mm(-0.75), UnitsNm.mm(0.3), UnitsNm.mm(-0.75)),
                SilkLineNm(UnitsNm.mm(-0.3), UnitsNm.mm(0.75), UnitsNm.mm(0.3), UnitsNm.mm(0.75))
            )
        ),
        FootprintDefinition(
            footprintId = "SMD_1206",
            displayName = "SMD 1206 (3216 Metric)",
            description = "1/4W surface-mount passive 1206",
            pads = listOf(smdPad("1", -1.55, 0.0, 1.15, 1.75), smdPad("2", 1.55, 0.0, 1.15, 1.75)),
            courtyardWidthNm = UnitsNm.mm(4.5),
            courtyardHeightNm = UnitsNm.mm(2.3),
            bodyHeightNm = UnitsNm.mm(0.85),
            hasExact3dModel = false,
            silkLines = listOf(
                SilkLineNm(UnitsNm.mm(-0.6), UnitsNm.mm(-0.95), UnitsNm.mm(0.6), UnitsNm.mm(-0.95)),
                SilkLineNm(UnitsNm.mm(-0.6), UnitsNm.mm(0.95), UnitsNm.mm(0.6), UnitsNm.mm(0.95))
            )
        ),
        FootprintDefinition(
            footprintId = "CAP_RAD_D8mm_P3.5mm",
            displayName = "THT Radial Cap D8mm P3.5mm",
            description = "Polarized electrolytic radial capacitor (3.5mm pitch)",
            pads = listOf(thtPad("1", -1.75, 0.0, 1.6, 0.80, PadShape.RECT), thtPad("2", 1.75, 0.0, 1.6, 0.80, PadShape.CIRCLE)),
            courtyardWidthNm = UnitsNm.mm(8.4),
            courtyardHeightNm = UnitsNm.mm(8.4),
            bodyHeightNm = UnitsNm.mm(11.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(3.9), UnitsNm.mm(3.9))
        ),
        FootprintDefinition(
            footprintId = "CAP_SMD_D6.3",
            displayName = "SMD Electrolytic V-Chip D5mm",
            description = "Surface-mount aluminum electrolytic capacitor",
            pads = listOf(smdPad("1", -1.80, 0.0, 1.90, 1.40), smdPad("2", 1.80, 0.0, 1.90, 1.40)),
            courtyardWidthNm = UnitsNm.mm(6.0),
            courtyardHeightNm = UnitsNm.mm(5.4),
            bodyHeightNm = UnitsNm.mm(5.2),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.6), UnitsNm.mm(2.5))
        ),
        FootprintDefinition(
            footprintId = "CAP_DISC_P5mm",
            displayName = "THT Ceramic Disc P5.08mm",
            description = "Non-polarized disc capacitor / varistor / crystal",
            pads = listOf(thtPad("1", -2.54, 0.0), thtPad("2", 2.54, 0.0)),
            courtyardWidthNm = UnitsNm.mm(7.0),
            courtyardHeightNm = UnitsNm.mm(3.4),
            bodyHeightNm = UnitsNm.mm(4.2),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(1.2), UnitsNm.mm(1.4))
        ),
        FootprintDefinition(
            footprintId = "IND_RAD_D10mm_P5mm",
            displayName = "THT Radial Inductor P5.08mm",
            description = "Power radial inductor",
            pads = listOf(thtPad("1", -2.54, 0.0, 1.7, 0.85), thtPad("2", 2.54, 0.0, 1.7, 0.85)),
            courtyardWidthNm = UnitsNm.mm(8.8),
            courtyardHeightNm = UnitsNm.mm(8.8),
            bodyHeightNm = UnitsNm.mm(6.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(4.0), UnitsNm.mm(4.0))
        ),
        FootprintDefinition(
            footprintId = "IND_SMD_CD54",
            displayName = "SMD Power Inductor CD54",
            description = "Shielded surface-mount power inductor 5.8x5.2mm",
            pads = listOf(smdPad("1", -2.10, 0.0, 1.70, 4.00), smdPad("2", 2.10, 0.0, 1.70, 4.00)),
            courtyardWidthNm = UnitsNm.mm(6.4),
            courtyardHeightNm = UnitsNm.mm(5.6),
            bodyHeightNm = UnitsNm.mm(4.2),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.9), UnitsNm.mm(2.6))
        ),
        FootprintDefinition(
            footprintId = "POT_3296W",
            displayName = "THT Trimpot 3296W 3-Pin Inline",
            description = "3-pin inline 2.54mm pitch precision trimmer potentiometer",
            pads = listOf(
                thtPad("1", -2.54, 0.0),
                thtPad("2", 0.0, 0.0),
                thtPad("3", 2.54, 0.0)
            ),
            courtyardWidthNm = UnitsNm.mm(9.8),
            courtyardHeightNm = UnitsNm.mm(5.4),
            bodyHeightNm = UnitsNm.mm(10.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(4.6), UnitsNm.mm(2.4))
        ),
        FootprintDefinition(
            footprintId = "POT_SMD_3mm",
            displayName = "SMD Trimpot 3x3mm",
            description = "3-pad miniature SMD trimmer potentiometer",
            pads = listOf(
                smdPad("1", -1.0, 1.35, 0.9, 1.1),
                smdPad("2", 0.0, -1.35, 1.4, 1.1),
                smdPad("3", 1.0, 1.35, 0.9, 1.1)
            ),
            courtyardWidthNm = UnitsNm.mm(4.0),
            courtyardHeightNm = UnitsNm.mm(4.2),
            bodyHeightNm = UnitsNm.mm(1.6),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(1.6), UnitsNm.mm(1.6))
        ),

        // === SEMICONDUCTORS: THT & SMD ===
        FootprintDefinition(
            footprintId = "DO-41",
            displayName = "THT Diode DO-41 (7.62mm)",
            description = "Axial rectifier / Zener / Schottky diode",
            pads = listOf(thtPad("1", -3.81, 0.0, 1.55, 0.8, PadShape.CIRCLE), thtPad("2", 3.81, 0.0, 1.55, 0.8, PadShape.RECT)),
            courtyardWidthNm = UnitsNm.mm(9.6),
            courtyardHeightNm = UnitsNm.mm(3.2),
            bodyHeightNm = UnitsNm.mm(2.6),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.4), UnitsNm.mm(1.2))
        ),
        FootprintDefinition(
            footprintId = "SOD-123",
            displayName = "SMD Diode SOD-123",
            description = "Small-signal / Zener SMD diode (1N4148W / BZT52)",
            pads = listOf(smdPad("1", -1.65, 0.0, 1.10, 1.20), smdPad("2", 1.65, 0.0, 1.10, 1.20)),
            courtyardWidthNm = UnitsNm.mm(4.4),
            courtyardHeightNm = UnitsNm.mm(2.1),
            bodyHeightNm = UnitsNm.mm(1.15),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(1.35), UnitsNm.mm(0.85))
        ),
        FootprintDefinition(
            footprintId = "SMA_DO214AC",
            displayName = "SMD Diode SMA (DO-214AC)",
            description = "Power rectifier / Schottky SMD diode (SS34 / M7)",
            pads = listOf(smdPad("1", -2.00, 0.0, 1.50, 1.80), smdPad("2", 2.00, 0.0, 1.50, 1.80)),
            courtyardWidthNm = UnitsNm.mm(5.6),
            courtyardHeightNm = UnitsNm.mm(2.9),
            bodyHeightNm = UnitsNm.mm(2.10),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.15), UnitsNm.mm(1.30))
        ),
        FootprintDefinition(
            footprintId = "LED_THT_5mm",
            displayName = "THT LED 5mm",
            description = "5mm radial LED (Pad 1=Anode, Pad 2=Cathode)",
            pads = listOf(thtPad("1", -1.27, 0.0, 1.45, 0.75, PadShape.CIRCLE), thtPad("2", 1.27, 0.0, 1.45, 0.75, PadShape.RECT)),
            courtyardWidthNm = UnitsNm.mm(5.6),
            courtyardHeightNm = UnitsNm.mm(5.6),
            bodyHeightNm = UnitsNm.mm(6.8),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.5), UnitsNm.mm(2.5))
        ),
        FootprintDefinition(
            footprintId = "LED_SMD_0805",
            displayName = "SMD LED 0805",
            description = "Surface-mount 0805 LED (Pad 1=Anode, Pad 2=Cathode)",
            pads = listOf(smdPad("1", -1.05, 0.0, 1.00, 1.30), smdPad("2", 1.05, 0.0, 1.00, 1.30)),
            courtyardWidthNm = UnitsNm.mm(3.4),
            courtyardHeightNm = UnitsNm.mm(1.9),
            bodyHeightNm = UnitsNm.mm(0.95),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(1.0), UnitsNm.mm(0.65))
        ),
        FootprintDefinition(
            footprintId = "LED_RGB_5mm_4P",
            displayName = "THT LED RGB 4-Pin",
            description = "4-pin inline RGB LED",
            pads = listOf(
                thtPad("1", -2.85, 0.0, 1.3, 0.7),
                thtPad("2", -0.95, 0.0, 1.3, 0.7),
                thtPad("3", 0.95, 0.0, 1.3, 0.7),
                thtPad("4", 2.85, 0.0, 1.3, 0.7)
            ),
            courtyardWidthNm = UnitsNm.mm(8.6),
            courtyardHeightNm = UnitsNm.mm(5.6),
            bodyHeightNm = UnitsNm.mm(7.2),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(3.9), UnitsNm.mm(2.5))
        ),
        FootprintDefinition(
            footprintId = "PLCC-4_RGB",
            displayName = "SMD RGB LED 5050 (PLCC-4)",
            description = "Surface-mount 5050 RGB LED",
            pads = listOf(
                smdPad("1", -2.2, -1.6, 1.5, 1.1),
                smdPad("2", -2.2, 1.6, 1.5, 1.1),
                smdPad("3", 2.2, 1.6, 1.5, 1.1),
                smdPad("4", 2.2, -1.6, 1.5, 1.1)
            ),
            courtyardWidthNm = UnitsNm.mm(6.2),
            courtyardHeightNm = UnitsNm.mm(5.4),
            bodyHeightNm = UnitsNm.mm(1.6),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.5), UnitsNm.mm(2.5))
        ),
        FootprintDefinition(
            footprintId = "TO-92-3",
            displayName = "THT TO-92 Inline 3-Pin",
            description = "Small-signal BJT / MOSFET TO-92",
            pads = listOf(thtPad("1", -1.905, 0.0, 1.35, 0.70), thtPad("2", 0.0, 0.0, 1.35, 0.70), thtPad("3", 1.905, 0.0, 1.35, 0.70)),
            courtyardWidthNm = UnitsNm.mm(6.6),
            courtyardHeightNm = UnitsNm.mm(4.4),
            bodyHeightNm = UnitsNm.mm(4.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.9), UnitsNm.mm(1.8))
        ),
        FootprintDefinition(
            footprintId = "SOT-23-3",
            displayName = "SMD SOT-23-3 JEDEC (BC847B/MMBT3904/AO3400)",
            description = "JEDEC TO-236AB 3-lead SMD (Pad 1=BL, Pad 2=BR, Pad 3=Top)",
            pads = listOf(
                smdPad("1", -0.95, 1.10, 0.75, 0.95),
                smdPad("2", 0.95, 1.10, 0.75, 0.95),
                smdPad("3", 0.0, -1.10, 0.80, 0.95)
            ),
            courtyardWidthNm = UnitsNm.mm(3.4),
            courtyardHeightNm = UnitsNm.mm(3.4),
            bodyHeightNm = UnitsNm.mm(1.10),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(1.45), UnitsNm.mm(0.75))
        ),
        FootprintDefinition(
            footprintId = "TO-220-3",
            displayName = "THT TO-220-3 Vertical",
            description = "Power MOSFET / Regulator / SCR / Triac TO-220",
            pads = listOf(thtPad("1", -2.54, 0.0, 1.75, 0.95), thtPad("2", 0.0, 0.0, 1.75, 0.95), thtPad("3", 2.54, 0.0, 1.75, 0.95)),
            courtyardWidthNm = UnitsNm.mm(10.6),
            courtyardHeightNm = UnitsNm.mm(5.0),
            bodyHeightNm = UnitsNm.mm(11.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(5.0), UnitsNm.mm(2.2))
        ),
        FootprintDefinition(
            footprintId = "SOT-223-3",
            displayName = "SMD SOT-223 (AMS1117/Power)",
            description = "Surface-mount power regulator / MOSFET with heatsink tab",
            pads = listOf(
                smdPad("1", -2.30, 3.10, 1.05, 1.60),
                smdPad("2", 0.0, -3.10, 3.20, 1.80),
                smdPad("3", 2.30, 3.10, 1.05, 1.60)
            ),
            courtyardWidthNm = UnitsNm.mm(7.0),
            courtyardHeightNm = UnitsNm.mm(8.2),
            bodyHeightNm = UnitsNm.mm(1.75),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(3.25), UnitsNm.mm(1.80))
        ),
        FootprintDefinition(
            footprintId = "KBP-4_BRIDGE",
            displayName = "THT Bridge Rectifier KBP-4",
            description = "Single-in-line 4-pin diode bridge",
            pads = listOf(
                thtPad("1", -5.715, 0.0, 1.8, 1.0),
                thtPad("2", -1.905, 0.0, 1.8, 1.0),
                thtPad("3", 1.905, 0.0, 1.8, 1.0),
                thtPad("4", 5.715, 0.0, 1.8, 1.0)
            ),
            courtyardWidthNm = UnitsNm.mm(14.8),
            courtyardHeightNm = UnitsNm.mm(4.8),
            bodyHeightNm = UnitsNm.mm(9.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(7.0), UnitsNm.mm(2.1))
        ),
        FootprintDefinition(
            footprintId = "MBS_SMD_BRIDGE",
            displayName = "SMD Bridge Rectifier MB10S",
            description = "Compact 4-pad SOIC-4 SMD diode bridge",
            pads = listOf(
                smdPad("1", -1.27, -2.90, 1.10, 1.40),
                smdPad("2", 1.27, -2.90, 1.10, 1.40),
                smdPad("3", -1.27, 2.90, 1.10, 1.40),
                smdPad("4", 1.27, 2.90, 1.10, 1.40)
            ),
            courtyardWidthNm = UnitsNm.mm(5.2),
            courtyardHeightNm = UnitsNm.mm(7.4),
            bodyHeightNm = UnitsNm.mm(2.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.35), UnitsNm.mm(2.05))
        ),
        dipFootprint("DIP-4_W7.62mm", "THT DIP-4 Optocoupler", 4, 7.62),
        FootprintDefinition(
            footprintId = "SOP-4_OPTO",
            displayName = "SMD SOP-4 Optocoupler (PC817C)",
            description = "4-pad SMD optocoupler",
            pads = listOf(
                smdPad("1", -3.40, -1.27, 1.60, 0.90),
                smdPad("2", -3.40, 1.27, 1.60, 0.90),
                smdPad("3", 3.40, 1.27, 1.60, 0.90),
                smdPad("4", 3.40, -1.27, 1.60, 0.90)
            ),
            courtyardWidthNm = UnitsNm.mm(8.8),
            courtyardHeightNm = UnitsNm.mm(4.8),
            bodyHeightNm = UnitsNm.mm(2.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.3), UnitsNm.mm(2.1))
        ),

        // === ICs & MCUs: THT DIP & SMD SOIC / 4-ROW QFP ===
        dipFootprint("DIP-8_W7.62mm", "THT DIP-8 IC (NE555/OpAmp)", 8, 7.62),
        soicFootprint("SOIC-8_P1.27mm", "SMD SOIC-8 IC (1.27mm)", 8, 1.27, 5.40),
        soicFootprint("SOIC-10_P1.27mm", "SMD MSOP/SOIC-10 (1.27mm)", 10, 1.27, 5.40),
        dipFootprint("DIP-14_W7.62mm", "THT DIP-14 Logic IC", 14, 7.62),
        soicFootprint("SOIC-14_P1.27mm", "SMD SOIC-14 Logic IC", 14, 1.27, 5.40),
        dipFootprint("DIP-16_W7.62mm", "THT DIP-16 Logic/MCU IC", 16, 7.62),
        soicFootprint("SOIC-16_P1.27mm", "SMD SOIC-16 Logic IC", 16, 1.27, 5.40),
        qfp4RowFootprint("QFP-16_4ROW", "SMD LQFP/TQFP 4-Row (16-Pad)", 4, 1.27, 8.40),

        FootprintDefinition(
            footprintId = "TO-263-5_THT5",
            displayName = "THT 5-Pin Power IC (LM2596)",
            description = "5-pin through-hole power converter package",
            pads = (0 until 5).map { i -> thtPad("${i + 1}", (-2 + i) * 1.70, 0.0, 1.35, 0.75) },
            courtyardWidthNm = UnitsNm.mm(10.6),
            courtyardHeightNm = UnitsNm.mm(8.8),
            bodyHeightNm = UnitsNm.mm(4.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(5.0), UnitsNm.mm(4.2))
        ),
        FootprintDefinition(
            footprintId = "TO-263-5_SMD",
            displayName = "SMD TO-263-5 / D2PAK-5 (LM2596S)",
            description = "5-pad surface-mount buck/boost regulator",
            pads = (0 until 5).map { i -> smdPad("${i + 1}", (-2 + i) * 1.70, 3.80, 0.95, 2.10) },
            courtyardWidthNm = UnitsNm.mm(10.6),
            courtyardHeightNm = UnitsNm.mm(10.2),
            bodyHeightNm = UnitsNm.mm(4.4),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(5.0), UnitsNm.mm(4.4))
        ),

        // === ELECTROMECHANICAL & HEADERS ===
        FootprintDefinition(
            footprintId = "RELAY_SRD_5P",
            displayName = "Relay SRD-05VDC 5-Pin",
            description = "SPDT power PCB relay",
            pads = listOf(
                thtPad("1", -6.0, -6.0, 1.9, 1.1),
                thtPad("2", -6.0, 6.0, 1.9, 1.1),
                thtPad("3", -8.0, 0.0, 1.9, 1.1),
                thtPad("4", 6.0, -6.0, 1.9, 1.1),
                thtPad("5", 6.0, 6.0, 1.9, 1.1)
            ),
            courtyardWidthNm = UnitsNm.mm(19.2),
            courtyardHeightNm = UnitsNm.mm(15.6),
            bodyHeightNm = UnitsNm.mm(14.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(9.2), UnitsNm.mm(7.4))
        ),
        FootprintDefinition(
            footprintId = "XFMR_4P_P15mm",
            displayName = "PCB Transformer 4-Pin",
            description = "4-pin isolation transformer",
            pads = listOf(
                thtPad("1", -7.5, -5.0, 2.0, 1.1),
                thtPad("2", -7.5, 5.0, 2.0, 1.1),
                thtPad("3", 7.5, -5.0, 2.0, 1.1),
                thtPad("4", 7.5, 5.0, 2.0, 1.1)
            ),
            courtyardWidthNm = UnitsNm.mm(19.0),
            courtyardHeightNm = UnitsNm.mm(14.8),
            bodyHeightNm = UnitsNm.mm(15.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(9.0), UnitsNm.mm(6.8))
        ),
        FootprintDefinition(
            footprintId = "HDR_1x02_P2.54mm",
            displayName = "Pin Header / Terminal 1x2",
            description = "2-pin 2.54mm connector (Power/Switch/Motor/Buzzer)",
            pads = listOf(thtPad("1", -1.27, 0.0, 1.65, 0.95), thtPad("2", 1.27, 0.0, 1.65, 0.95)),
            courtyardWidthNm = UnitsNm.mm(5.4),
            courtyardHeightNm = UnitsNm.mm(3.0),
            bodyHeightNm = UnitsNm.mm(6.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.54), UnitsNm.mm(1.27))
        ),
        FootprintDefinition(
            footprintId = "SMD_BTN_2P",
            displayName = "SMD Tact Switch / Connector 2-Pad",
            description = "Compact 2-pad SMD switch / JST pad",
            pads = listOf(smdPad("1", -2.20, 0.0, 1.40, 1.80), smdPad("2", 2.20, 0.0, 1.40, 1.80)),
            courtyardWidthNm = UnitsNm.mm(6.2),
            courtyardHeightNm = UnitsNm.mm(3.6),
            bodyHeightNm = UnitsNm.mm(2.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.5), UnitsNm.mm(1.5))
        ),
        FootprintDefinition(
            footprintId = "HDR_1x03_P2.54mm",
            displayName = "Pin Header 1x3 (Servo/Sensor/SPDT)",
            description = "3-pin 2.54mm header",
            pads = listOf(thtPad("1", -2.54, 0.0, 1.65, 0.95), thtPad("2", 0.0, 0.0, 1.65, 0.95), thtPad("3", 2.54, 0.0, 1.65, 0.95)),
            courtyardWidthNm = UnitsNm.mm(8.0),
            courtyardHeightNm = UnitsNm.mm(3.0),
            bodyHeightNm = UnitsNm.mm(6.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(3.81), UnitsNm.mm(1.27))
        ),
        FootprintDefinition(
            footprintId = "HDR_1x04_P2.54mm",
            displayName = "Pin Header 1x4 (Stepper/Sensor)",
            description = "4-pin 2.54mm header",
            pads = (0 until 4).map { i -> thtPad("${i + 1}", (-1.5 + i) * 2.54, 0.0, 1.65, 0.95) },
            courtyardWidthNm = UnitsNm.mm(10.5),
            courtyardHeightNm = UnitsNm.mm(3.0),
            bodyHeightNm = UnitsNm.mm(6.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(5.08), UnitsNm.mm(1.27))
        ),
        dualRowHeader("HDR_2x04_P2.54mm", "Display/LCD 8-Pin Header", (1..8).map { "$it" }, 10.16),
        dualRowHeader("MOD_MCU_8P", "MCU Breakout 8-Pin", (1..8).map { "$it" }, 15.24),
        dualRowHeader("MOD_MCU_9P", "MCU/Driver Breakout 9-Pin", (1..9).map { "$it" }, 15.24),
        dualRowHeader("MOD_MCU_10P", "MCU/ESP32 Breakout 10-Pin", (1..10).map { "$it" }, 15.24),
        dualRowHeader("MOD_VFD_7P", "Power Module 7-Pin", (1..7).map { "$it" }, 15.24),
        FootprintDefinition(
            footprintId = "JUMPER_THT_P7.62mm",
            displayName = "Dây Câu Cầu Nhảy THT 0Ω (7.62mm)",
            description = "1-Layer tinned wire jumper link (7.62mm / 300mil span)",
            pads = listOf(thtPad("1", -3.81, 0.0, 1.50, 0.80, PadShape.CIRCLE), thtPad("2", 3.81, 0.0, 1.50, 0.80, PadShape.CIRCLE)),
            courtyardWidthNm = UnitsNm.mm(9.2),
            courtyardHeightNm = UnitsNm.mm(2.4),
            bodyHeightNm = UnitsNm.mm(1.8),
            hasExact3dModel = false,
            silkLines = listOf(SilkLineNm(UnitsNm.mm(-2.6), 0L, UnitsNm.mm(2.6), 0L, UnitsNm.mm(0.20)))
        ),
        // === Extended Production JEDEC / IPC Standard Footprints ===
        FootprintDefinition(
            footprintId = "SOT-223-4",
            displayName = "SMD SOT-223-4 (AMS1117/LM1117)",
            description = "JEDEC TO-261AA 3-lead + thermal tab (1=GND/ADJ, 2=OUT, 3=IN, 4=TAB)",
            pads = listOf(
                smdPad("1", -2.30, 3.10, 1.05, 1.60),
                smdPad("2", 0.0, 3.10, 1.05, 1.60),
                smdPad("3", 2.30, 3.10, 1.05, 1.60),
                smdPad("4", 0.0, -3.10, 3.20, 1.80)
            ),
            courtyardWidthNm = UnitsNm.mm(7.0),
            courtyardHeightNm = UnitsNm.mm(8.2),
            bodyHeightNm = UnitsNm.mm(1.75),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(3.25), UnitsNm.mm(1.80))
        ),
        FootprintDefinition(
            footprintId = "SOT-23-6",
            displayName = "SMD SOT-23-6 (MT3608/Boost)",
            description = "6-lead miniature SMD switching regulator / logic",
            pads = listOf(
                smdPad("1", -0.95, 1.15, 0.60, 0.95),
                smdPad("2", 0.0, 1.15, 0.60, 0.95),
                smdPad("3", 0.95, 1.15, 0.60, 0.95),
                smdPad("4", 0.95, -1.15, 0.60, 0.95),
                smdPad("5", 0.0, -1.15, 0.60, 0.95),
                smdPad("6", -0.95, -1.15, 0.60, 0.95)
            ),
            courtyardWidthNm = UnitsNm.mm(3.4),
            courtyardHeightNm = UnitsNm.mm(3.5),
            bodyHeightNm = UnitsNm.mm(1.15),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(1.50), UnitsNm.mm(0.80))
        ),
        FootprintDefinition(
            footprintId = "TO-247-3",
            displayName = "THT TO-247-3 Power IGBT/MOSFET",
            description = "High-power TO-247AC package (5.45mm pitch)",
            pads = listOf(
                thtPad("1", -5.45, 0.0, 2.40, 1.35, PadShape.RECT),
                thtPad("2", 0.0, 0.0, 2.40, 1.35),
                thtPad("3", 5.45, 0.0, 2.40, 1.35)
            ),
            courtyardWidthNm = UnitsNm.mm(16.4),
            courtyardHeightNm = UnitsNm.mm(6.0),
            bodyHeightNm = UnitsNm.mm(21.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(7.9), UnitsNm.mm(2.6))
        ),
        FootprintDefinition(
            footprintId = "SMB_DO214AA",
            displayName = "SMD SMB DO-214AA (TVS/Schottky)",
            description = "Medium power SMD TVS / Schottky diode package",
            pads = listOf(smdPad("1", -2.15, 0.0, 1.80, 2.20), smdPad("2", 2.15, 0.0, 1.80, 2.20)),
            courtyardWidthNm = UnitsNm.mm(6.5),
            courtyardHeightNm = UnitsNm.mm(4.2),
            bodyHeightNm = UnitsNm.mm(2.4),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(2.3), UnitsNm.mm(1.8))
        ),
        FootprintDefinition(
            footprintId = "HC-49US",
            displayName = "THT Crystal HC-49US (4.88mm)",
            description = "Low-profile quartz crystal resonator",
            pads = listOf(thtPad("1", -2.44, 0.0, 1.50, 0.75), thtPad("2", 2.44, 0.0, 1.50, 0.75)),
            courtyardWidthNm = UnitsNm.mm(11.6),
            courtyardHeightNm = UnitsNm.mm(5.0),
            bodyHeightNm = UnitsNm.mm(3.8),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(5.5), UnitsNm.mm(2.3))
        ),
        FootprintDefinition(
            footprintId = "CAP_RAD_D10mm_P5mm",
            displayName = "THT Radial Cap D10mm P5.0mm",
            description = "Large bulk aluminum electrolytic capacitor",
            pads = listOf(thtPad("1", -2.50, 0.0, 1.80, 0.90, PadShape.RECT), thtPad("2", 2.50, 0.0, 1.80, 0.90)),
            courtyardWidthNm = UnitsNm.mm(10.6),
            courtyardHeightNm = UnitsNm.mm(10.6),
            bodyHeightNm = UnitsNm.mm(16.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(5.0), UnitsNm.mm(5.0))
        ),
        FootprintDefinition(
            footprintId = "TERM_BLOCK_2P_5.08mm",
            displayName = "Screw Terminal Block 2P 5.08mm",
            description = "KF301 2-pin 5.08mm pitch power screw terminal",
            pads = listOf(thtPad("1", -2.54, 0.0, 2.50, 1.30, PadShape.RECT), thtPad("2", 2.54, 0.0, 2.50, 1.30)),
            courtyardWidthNm = UnitsNm.mm(10.8),
            courtyardHeightNm = UnitsNm.mm(8.0),
            bodyHeightNm = UnitsNm.mm(10.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(5.1), UnitsNm.mm(3.8))
        ),
        FootprintDefinition(
            footprintId = "TERM_BLOCK_3P_5.08mm",
            displayName = "Screw Terminal Block 3P 5.08mm",
            description = "KF301 3-pin 5.08mm pitch power screw terminal",
            pads = listOf(
                thtPad("1", -5.08, 0.0, 2.50, 1.30, PadShape.RECT),
                thtPad("2", 0.0, 0.0, 2.50, 1.30),
                thtPad("3", 5.08, 0.0, 2.50, 1.30)
            ),
            courtyardWidthNm = UnitsNm.mm(15.8),
            courtyardHeightNm = UnitsNm.mm(8.0),
            bodyHeightNm = UnitsNm.mm(10.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(7.6), UnitsNm.mm(3.8))
        ),
        FootprintDefinition(
            footprintId = "JST_XH_2P_2.5mm",
            displayName = "JST-XH 2-Pin Connector 2.50mm",
            description = "Shrouded wire-to-board 2-pin JST-XH header",
            pads = listOf(thtPad("1", -1.25, 0.0, 1.65, 0.90, PadShape.RECT), thtPad("2", 1.25, 0.0, 1.65, 0.90)),
            courtyardWidthNm = UnitsNm.mm(7.8),
            courtyardHeightNm = UnitsNm.mm(6.0),
            bodyHeightNm = UnitsNm.mm(7.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(3.7), UnitsNm.mm(2.8))
        ),
        FootprintDefinition(
            footprintId = "JST_XH_4P_2.5mm",
            displayName = "JST-XH 4-Pin Connector 2.50mm",
            description = "Shrouded wire-to-board 4-pin JST-XH header",
            pads = (0 until 4).map { i ->
                thtPad("${i + 1}", (-1.5 + i) * 2.50, 0.0, 1.65, 0.90, if (i == 0) PadShape.RECT else PadShape.CIRCLE)
            },
            courtyardWidthNm = UnitsNm.mm(12.8),
            courtyardHeightNm = UnitsNm.mm(6.0),
            bodyHeightNm = UnitsNm.mm(7.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(6.2), UnitsNm.mm(2.8))
        ),
        FootprintDefinition(
            footprintId = "USB_C_16P",
            displayName = "USB Type-C Receptacle (Power+USB2)",
            description = "SMD USB-C 2.0 receptacle (VBUS, GND, D+, D-, CC1, CC2)",
            pads = listOf(
                smdPad("1", -2.50, -2.50, 0.70, 1.20),
                smdPad("2", -1.50, -2.50, 0.70, 1.20),
                smdPad("3", -0.50, -2.50, 0.50, 1.20),
                smdPad("4", 0.50, -2.50, 0.50, 1.20),
                smdPad("5", 1.50, -2.50, 0.50, 1.20),
                smdPad("6", 2.50, -2.50, 0.50, 1.20)
            ),
            courtyardWidthNm = UnitsNm.mm(9.6),
            courtyardHeightNm = UnitsNm.mm(7.8),
            bodyHeightNm = UnitsNm.mm(3.2),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(4.5), UnitsNm.mm(3.6))
        ),
        FootprintDefinition(
            footprintId = "BARREL_JACK_5.5x2.1mm",
            displayName = "DC Power Barrel Jack 5.5x2.1mm",
            description = "Standard THT DC power jack (1=Center+, 2=Sleeve-, 3=Switch)",
            pads = listOf(
                thtPad("1", 0.0, -4.50, 2.80, 1.50, PadShape.RECT),
                thtPad("2", 0.0, 1.50, 2.80, 1.50),
                thtPad("3", 4.70, -1.50, 2.60, 1.40)
            ),
            courtyardWidthNm = UnitsNm.mm(11.0),
            courtyardHeightNm = UnitsNm.mm(14.5),
            bodyHeightNm = UnitsNm.mm(11.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(4.5), UnitsNm.mm(7.0))
        ),
        dualRowHeader("HDR_2x03_P2.54mm", "ISP Pin Header 2x3 (2.54mm)", (1..6).map { "$it" }, 5.08),
        FootprintDefinition(
            footprintId = "TEST_POINT_1.5mm",
            displayName = "SMD Test Point 1.5mm",
            description = "Circular oscilloscope/DMM probe test pad",
            pads = listOf(smdPad("1", 0.0, 0.0, 1.50, 1.50)),
            courtyardWidthNm = UnitsNm.mm(2.2),
            courtyardHeightNm = UnitsNm.mm(2.2),
            bodyHeightNm = UnitsNm.mm(0.2),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(1.0), UnitsNm.mm(1.0))
        ),
        FootprintDefinition(
            footprintId = "MOUNT_HOLE_M3",
            displayName = "Mounting Hole M3 (3.2mm Drill)",
            description = "M3 mechanical mounting hole with 6.0mm annular ring",
            pads = listOf(thtPad("1", 0.0, 0.0, 5.80, 3.20, PadShape.CIRCLE)),
            courtyardWidthNm = UnitsNm.mm(6.4),
            courtyardHeightNm = UnitsNm.mm(6.4),
            bodyHeightNm = UnitsNm.mm(0.2),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(3.1), UnitsNm.mm(3.1))
        ),
        dipFootprint("DIP-28_W7.62mm", "THT DIP-28 Narrow (ATmega328P-PU)", 28, 7.62),
        dipFootprint("DIP-40_W15.24mm", "THT DIP-40 Wide (AT89C51)", 40, 15.24),
        dualRowHeader("SW_DPDT_6P", "THT DPDT Slide Switch 6-Pin", (1..6).map { "$it" }, 5.08),
        // === Extended Standard Footprints (v1.1 Library Expansion: 223+ Parts) ===
        dipFootprint("DIP-6_W7.62mm", "THT DIP-6 Optocoupler (4N35 / MOC3021)", 6, 7.62),
        FootprintDefinition(
            footprintId = "TO-3_3P",
            displayName = "Power Transistor TO-3 (2N3055)",
            description = "High-power metal can TO-3 (1=B, 2=E, 3=Case/C)",
            pads = listOf(
                thtPad("1", -5.45, -2.54, 2.40, 1.30, PadShape.RECT),
                thtPad("2", 5.45, -2.54, 2.40, 1.30),
                thtPad("3", 0.0, 8.20, 3.80, 2.20)
            ),
            courtyardWidthNm = UnitsNm.mm(26.0),
            courtyardHeightNm = UnitsNm.mm(22.0),
            bodyHeightNm = UnitsNm.mm(11.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(12.5), UnitsNm.mm(10.5))
        ),
        FootprintDefinition(
            footprintId = "HOLDER_18650",
            displayName = "18650 Li-Ion Battery Holder",
            description = "PCB mount single-cell 18650 battery holder",
            pads = listOf(
                thtPad("1", -36.0, 0.0, 3.20, 1.60, PadShape.RECT),
                thtPad("2", 36.0, 0.0, 3.20, 1.60)
            ),
            courtyardWidthNm = UnitsNm.mm(78.0),
            courtyardHeightNm = UnitsNm.mm(22.0),
            bodyHeightNm = UnitsNm.mm(20.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(38.0), UnitsNm.mm(10.5))
        ),
        FootprintDefinition(
            footprintId = "HOLDER_CR2032",
            displayName = "CR2032 Coin Cell Holder (SMD)",
            description = "20mm lithium coin cell battery holder",
            pads = listOf(
                smdPad("1", -11.5, 0.0, 3.20, 4.00),
                smdPad("2", 11.5, 0.0, 3.20, 4.00)
            ),
            courtyardWidthNm = UnitsNm.mm(26.5),
            courtyardHeightNm = UnitsNm.mm(22.0),
            bodyHeightNm = UnitsNm.mm(5.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(11.0), UnitsNm.mm(10.5))
        ),
        FootprintDefinition(
            footprintId = "USB_MICRO_B_5P",
            displayName = "USB Micro-B 5-Pin SMD Receptacle",
            description = "Standard 5-pin Micro-USB receptacle",
            pads = (0 until 5).map { i ->
                smdPad("${i + 1}", (-2.0 + i) * 0.65, -2.0, 0.42, 1.30)
            },
            courtyardWidthNm = UnitsNm.mm(8.6),
            courtyardHeightNm = UnitsNm.mm(6.4),
            bodyHeightNm = UnitsNm.mm(2.8),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(4.0), UnitsNm.mm(3.0))
        ),
        dualRowHeader("RJ45_8P_ETH", "RJ45 8P8C Ethernet Jack", (1..8).map { "$it" }, 5.08),
        FootprintDefinition(
            footprintId = "DB9_RS232_5P",
            displayName = "DB9 RS232 Right-Angle Connector",
            description = "Industrial DB9 serial interface header (TX/RX/RTS/CTS/GND)",
            pads = (0 until 5).map { i ->
                thtPad("${i + 1}", (-2.0 + i) * 2.77, 0.0, 1.80, 1.00, if (i == 0) PadShape.RECT else PadShape.CIRCLE)
            },
            courtyardWidthNm = UnitsNm.mm(18.0),
            courtyardHeightNm = UnitsNm.mm(10.0),
            bodyHeightNm = UnitsNm.mm(12.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(8.6), UnitsNm.mm(4.6))
        ),
        FootprintDefinition(
            footprintId = "AUDIO_JACK_3V5",
            displayName = "3.5mm Stereo Audio Jack (PJ-320A)",
            description = "3-pin TRS 3.5mm audio jack",
            pads = listOf(
                thtPad("1", -4.5, 0.0, 1.90, 1.10, PadShape.RECT),
                thtPad("2", 0.0, -2.5, 1.90, 1.10),
                thtPad("3", 4.5, 0.0, 1.90, 1.10)
            ),
            courtyardWidthNm = UnitsNm.mm(13.0),
            courtyardHeightNm = UnitsNm.mm(7.0),
            bodyHeightNm = UnitsNm.mm(5.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(6.2), UnitsNm.mm(3.2))
        ),
        FootprintDefinition(
            footprintId = "SMA_EDGE_2P",
            displayName = "SMA 50Ω RF Edge Connector",
            description = "RF SMA bulkhead/edge connector (SIG + GND)",
            pads = listOf(
                smdPad("1", 0.0, 0.0, 1.60, 3.80),
                smdPad("2", 3.20, 0.0, 1.80, 3.80)
            ),
            courtyardWidthNm = UnitsNm.mm(9.6),
            courtyardHeightNm = UnitsNm.mm(8.0),
            bodyHeightNm = UnitsNm.mm(7.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(4.6), UnitsNm.mm(3.8))
        ),
        FootprintDefinition(
            footprintId = "HDR_1x05_P2.54mm",
            displayName = "Pin Header 1x5 (2.54mm)",
            description = "Single-row 5-pin 2.54mm header",
            pads = (0 until 5).map { i ->
                thtPad("${i + 1}", (-2.0 + i) * 2.54, 0.0, 1.70, 1.00, if (i == 0) PadShape.RECT else PadShape.CIRCLE)
            },
            courtyardWidthNm = UnitsNm.mm(13.6),
            courtyardHeightNm = UnitsNm.mm(3.4),
            bodyHeightNm = UnitsNm.mm(8.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(6.5), UnitsNm.mm(1.4))
        ),
        FootprintDefinition(
            footprintId = "HDR_1x06_P2.54mm",
            displayName = "Pin Header 1x6 (2.54mm)",
            description = "Single-row 6-pin 2.54mm FTDI/SPI header",
            pads = (0 until 6).map { i ->
                thtPad("${i + 1}", (-2.5 + i) * 2.54, 0.0, 1.70, 1.00, if (i == 0) PadShape.RECT else PadShape.CIRCLE)
            },
            courtyardWidthNm = UnitsNm.mm(16.2),
            courtyardHeightNm = UnitsNm.mm(3.4),
            bodyHeightNm = UnitsNm.mm(8.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(7.8), UnitsNm.mm(1.4))
        ),
        FootprintDefinition(
            footprintId = "HDR_1x08_P2.54mm",
            displayName = "Pin Header 1x8 (2.54mm)",
            description = "Single-row 8-pin 2.54mm bus header",
            pads = (0 until 8).map { i ->
                thtPad("${i + 1}", (-3.5 + i) * 2.54, 0.0, 1.70, 1.00, if (i == 0) PadShape.RECT else PadShape.CIRCLE)
            },
            courtyardWidthNm = UnitsNm.mm(21.2),
            courtyardHeightNm = UnitsNm.mm(3.4),
            bodyHeightNm = UnitsNm.mm(8.5),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(10.3), UnitsNm.mm(1.4))
        ),
        dualRowHeader("HDR_2x05_P2.54mm", "JTAG/SWD Pin Header 2x5 (2.54mm)", (1..10).map { "$it" }, 5.08),
        FootprintDefinition(
            footprintId = "JST_PH_2P_2.0mm",
            displayName = "JST-PH 2-Pin Li-Po Connector (2.0mm)",
            description = "2.0mm pitch Li-Po battery connector",
            pads = listOf(
                thtPad("1", -1.00, 0.0, 1.45, 0.80, PadShape.RECT),
                thtPad("2", 1.00, 0.0, 1.45, 0.80)
            ),
            courtyardWidthNm = UnitsNm.mm(6.4),
            courtyardHeightNm = UnitsNm.mm(5.4),
            bodyHeightNm = UnitsNm.mm(6.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(3.0), UnitsNm.mm(2.5))
        ),
        dualRowHeader("RELAY_DPDT_8P", "THT DPDT Power Relay 8-Pin", (1..8).map { "$it" }, 7.62),
        FootprintDefinition(
            footprintId = "ROTARY_ENC_5P",
            displayName = "EC11 Rotary Encoder (5-Pin)",
            description = "EC11 incremental encoder with push switch",
            pads = listOf(
                thtPad("1", -2.50, 7.0, 1.70, 1.00, PadShape.RECT),
                thtPad("2", 0.0, 7.0, 1.70, 1.00),
                thtPad("3", 2.50, 7.0, 1.70, 1.00),
                thtPad("4", -2.50, -7.0, 1.70, 1.00),
                thtPad("5", 2.50, -7.0, 1.70, 1.00)
            ),
            courtyardWidthNm = UnitsNm.mm(13.5),
            courtyardHeightNm = UnitsNm.mm(16.5),
            bodyHeightNm = UnitsNm.mm(18.0),
            hasExact3dModel = false,
            silkLines = rectSilk(UnitsNm.mm(6.2), UnitsNm.mm(6.2))
        )
    ).plus(Ipc7351FootprintGenerator.builtInExtendedFootprints()).associateBy { it.footprintId }

    private val customDefinitions = LinkedHashMap<String, FootprintDefinition>()
    private val customTypeDefaultFootprint = LinkedHashMap<String, String>()

    @Synchronized
    fun registerCustomFootprint(def: FootprintDefinition, forSymbolTypeId: String? = null) {
        customDefinitions[def.footprintId] = def
        if (!forSymbolTypeId.isNullOrBlank()) {
            customTypeDefaultFootprint[forSymbolTypeId] = def.footprintId
        }
    }

    @Synchronized
    fun allDefinitions(): Map<String, FootprintDefinition> = definitions + customDefinitions

    @Synchronized
    fun findById(footprintId: String?): FootprintDefinition? {
        if (footprintId.isNullOrBlank()) return null
        return customDefinitions[footprintId] ?: definitions[footprintId]
    }

    fun isSmdFootprint(footprintId: String?): Boolean {
        val def = findById(footprintId) ?: return false
        return def.pads.isNotEmpty() && def.pads.all { it.type == PadType.SMD }
    }

    /**
     * Explicit canonical default footprint assignment per component typeId (null for virtual-only symbols).
     * Note: High-pin QFP MCUs (`STM32F103`, `ATMEGA2560`) default directly to `QFP-16_4ROW` SMD!
     */
    fun defaultFootprintForType(typeId: String): String? = when (typeId) {
        // Virtual-only schematic symbols (power rails & virtual lab instruments)
        "GND", "VCC", "VCLOCK", "OSC_4CH", "DMM", "LOGIC_ANALYZER", "SPECTRUM_ANALYZER" -> null

        // Physical connectors for board-level power inputs
        "VDC", "VAC", "BATTERY", "VPULSE", "IDC", "SOLAR_PANEL", "VREF_2V5", "VSINE_GEN" -> "HDR_1x02_P2.54mm"
        "BATTERY_18650" -> "HOLDER_18650"
        "BATTERY_CR2032" -> "HOLDER_CR2032"

        // Passives & 0-Ohm Jumpers
        "JUMPER_0R" -> "JUMPER_THT_P7.62mm"
        "RES", "FUSE", "PTC_POLYFUSE", "FERRITE_BEAD", "THERMISTOR", "SENSOR_LDR",
        "SHUNT_RES", "NTC_10K", "RES_HIGH_POWER", "GDT_SURGE" -> "RES_AXIAL_0400"
        "RES_ARRAY_4X" -> "DIP-8_W7.62mm"
        "CAP_POL", "CAP", "CAP_TANTALUM", "CAP_SUPER" -> "CAP_RAD_D8mm_P3.5mm"
        "CAP_CER", "CAP_FILM", "VARISTOR", "MOV_275V" -> "CAP_DISC_P5mm"
        "CRYSTAL" -> "HC-49US"
        "IND", "IND_FERRITE" -> "IND_RAD_D10mm_P5mm"
        "COMMON_MODE_CHOKE" -> "XFMR_4P_P15mm"
        "TRANSFORMER_CT" -> "HDR_1x05_P2.54mm"
        "POT", "TRIMMER_POT" -> "POT_3296W"

        // Semiconductors
        "DIODE", "DIODE_SCHOTTKY", "ZENER", "DIAC", "PHOTODIODE",
        "DIODE_1N4148", "DIODE_1N5819", "DIODE_1N5822", "DIODE_UF4007",
        "ZENER_3V3", "ZENER_12V" -> "DO-41"
        "DIODE_MBR20100" -> "TO-220-3"
        "TVS_DIODE" -> "SMB_DO214AA"
        "LED", "LED_IR" -> "LED_THT_5mm"
        "LED_RGB", "LED_WS2812B" -> "LED_RGB_5mm_4P"
        "BJT_NPN", "BJT_PNP", "JFET_N", "JFET_P", "TL431",
        "BJT_BC547", "BJT_BC557", "BJT_2N2222", "MOSFET_2N7000" -> "TO-92-3"
        "MOSFET_AO3400", "MOSFET_AO3401" -> "SOT-23-3"
        "BJT_2N3055" -> "TO-3_3P"
        "IGBT" -> "TO-247-3"
        "MOSFET_N", "MOSFET_P", "MOSFET_IRLZ44N", "MOSFET_IRF3205",
        "BJT_TIP122", "BJT_TIP127", "SCR", "TRIAC",
        "REG_7805", "REG_7812", "REG_7809", "REG_7905", "REG_7912", "REG_LM317" -> "TO-220-3"
        "REG_AMS1117_3V3", "REG_AMS1117_5V" -> "SOT-223-4"
        "BRIDGE_RECT" -> "KBP-4_BRIDGE"
        "OPTOCOUPLER" -> "DIP-4_W7.62mm"
        "OPTO_4N35", "OPTO_MOC3021" -> "DIP-6_W7.62mm"

        // Electromechanical
        "SWITCH_SPST", "PUSH_BUTTON", "TACT_SW_4P", "BUZZER", "SPEAKER", "LAMP",
        "MOTOR_DC", "SOLENOID", "FAN_DC_12V", "PELTIER_TEC", "MIC_ELECTRET", "PIEZO_DISC" -> "HDR_1x02_P2.54mm"
        "SWITCH_SPDT", "SERVO_MOTOR", "SENSOR_DHT11", "MOTOR_3PH",
        "SENSOR_LM35", "SENSOR_DS18B20", "SENSOR_PIR_SR501", "SENSOR_HALL_A3144", "SENSOR_IR_RX" -> "HDR_1x03_P2.54mm"
        "SWITCH_DPDT" -> "SW_DPDT_6P"
        "ROTARY_ENCODER" -> "ROTARY_ENC_5P"
        "DIP_SW_4P" -> "DIP-8_W7.62mm"
        "STEPPER_MOTOR", "SENSOR_MQ2", "RELAY_SSR", "OLED_SSD1306", "SENSOR_BMP280",
        "SENSOR_HC_SR04", "MODULE_HC05_BT" -> "HDR_1x04_P2.54mm"
        "SENSOR_MPU6050" -> "HDR_1x05_P2.54mm"
        "MODULE_NRF24L01", "MODULE_LORA_SX1278" -> "HDR_1x08_P2.54mm"
        "RELAY" -> "RELAY_SRD_5P"
        "RELAY_DPDT" -> "RELAY_DPDT_8P"
        "TRANSFORMER" -> "XFMR_4P_P15mm"
        "VFD_INVERTER" -> "MOD_VFD_7P"

        // Analog & Digital ICs
        "NE555", "OPAMP", "OPAMP_TL072", "OPAMP_LM741", "OPAMP_NE5532", "COMP_LM393", "IR2110",
        "OPAMP_MCP6002", "OPAMP_OP07", "OPAMP_INA128", "AUDIO_LM386", "AUDIO_TDA2030",
        "PWM_UC3842", "CHARGER_TP4056", "CURR_INA219", "CURR_ACS712", "DAC_MCP4725", "ADC_ADS1115",
        "IC_MAX485", "IC_DS1307", "IC_AT24C256" -> "DIP-8_W7.62mm"
        "BUCK_LM2596", "BUCK_XL4015" -> "TO-263-5_THT5"
        "BOOST_MT3608" -> "SOT-23-6"
        "STEP_DRIVER" -> "MOD_MCU_10P"
        "L298N" -> "DIP-16_W7.62mm"
        "OPAMP_LM324", "COMP_LM339",
        "GATE_AND", "GATE_OR", "GATE_NOT", "GATE_NAND", "GATE_NOR", "GATE_XOR",
        "IC_74HC00", "IC_74HC02", "IC_74HC04", "IC_74HC08", "IC_74HC14",
        "IC_74HC32", "IC_74HC86", "IC_74HC74", "IC_74HC164",
        "IC_CD4011", "IC_CD4013", "IC_CD4066" -> "DIP-14_W7.62mm"
        "IC_74HC138", "IC_74HC595", "IC_CD4017", "IC_74HC165", "IC_74HC245", "IC_74HC573",
        "IC_ULN2003", "IC_MAX232", "IC_MCP2515", "IC_CH340G", "IC_PCF8574" -> "DIP-16_W7.62mm"

        // Connectors & Mechanical
        "PIN_HDR_1X2" -> "HDR_1x02_P2.54mm"
        "PIN_HDR_1X4" -> "HDR_1x04_P2.54mm"
        "PIN_HDR_1X6" -> "HDR_1x06_P2.54mm"
        "PIN_HDR_1X8" -> "HDR_1x08_P2.54mm"
        "PIN_HDR_2X3" -> "HDR_2x03_P2.54mm"
        "PIN_HDR_2X5" -> "HDR_2x05_P2.54mm"
        "SCREW_TERM_2P" -> "TERM_BLOCK_2P_5.08mm"
        "SCREW_TERM_3P" -> "TERM_BLOCK_3P_5.08mm"
        "JST_XH_2P" -> "JST_XH_2P_2.5mm"
        "JST_XH_4P" -> "JST_XH_4P_2.5mm"
        "JST_PH_2P" -> "JST_PH_2P_2.0mm"
        "USB_C" -> "USB_C_16P"
        "USB_MICRO_B" -> "USB_MICRO_B_5P"
        "RJ45_ETH" -> "RJ45_8P_ETH"
        "DB9_RS232" -> "DB9_RS232_5P"
        "AUDIO_JACK_3V5" -> "AUDIO_JACK_3V5"
        "SMA_RF" -> "SMA_EDGE_2P"
        "DC_BARREL_JACK" -> "BARREL_JACK_5.5x2.1mm"
        "TEST_POINT" -> "TEST_POINT_1.5mm"
        "MOUNTING_HOLE_M3" -> "MOUNT_HOLE_M3"

        // Displays & MCUs
        "SEG7_CC", "SEG7_CA", "LCD_1602" -> "HDR_2x04_P2.54mm"
        "ATMEGA328P", "ATTINY85" -> "DIP-8_W7.62mm"
        "ARDUINO_UNO", "ARDUINO_NANO", "ESP8266_12E", "RP2040_PICO", "PIC16F877A" -> "HDR_2x04_P2.54mm"
        "AT89C51", "ESP32", "ESP32_S3" -> "MOD_MCU_10P"
        "STM32F103", "ATMEGA2560" -> "QFP-16_4ROW"

        else -> customTypeDefaultFootprint[typeId] ?: "HDR_1x02_P2.54mm"
    }

    /**
     * Preferred footprint when switching the board or component between SMD and THT technology.
     */
    fun preferredFootprintForMode(typeId: String, preferSmd: Boolean): String? {
        if (defaultFootprintForType(typeId) == null) return null
        if (!preferSmd) {
            return when (typeId) {
                "JUMPER_0R" -> "JUMPER_THT_P7.62mm"
                "STM32F103", "ATMEGA2560" -> "DIP-16_W7.62mm"
                else -> defaultFootprintForType(typeId)
            }
        }
        return when (typeId) {
            "JUMPER_0R" -> "SMD_0805"
            "RES", "FUSE", "PTC_POLYFUSE", "FERRITE_BEAD", "THERMISTOR", "SENSOR_LDR",
            "SHUNT_RES", "NTC_10K", "RES_HIGH_POWER", "GDT_SURGE", "CAP_CER", "CAP_FILM", "CRYSTAL", "VARISTOR", "MOV_275V" -> "SMD_0805"
            "CAP_POL", "CAP", "CAP_TANTALUM", "CAP_SUPER" -> "CAP_SMD_D6.3"
            "IND", "IND_FERRITE" -> "IND_SMD_CD54"
            "POT", "TRIMMER_POT" -> "POT_SMD_3mm"
            "DIODE", "DIODE_1N4148", "DIODE_UF4007", "ZENER", "ZENER_3V3", "ZENER_12V", "DIAC", "PHOTODIODE" -> "SOD-123"
            "DIODE_SCHOTTKY", "DIODE_1N5819", "DIODE_1N5822", "TVS_DIODE" -> "SMB_DO214AA"
            "LED", "LED_IR" -> "LED_SMD_0805"
            "LED_RGB", "LED_WS2812B" -> "PLCC-4_RGB"
            "BJT_NPN", "BJT_PNP", "BJT_BC547", "BJT_BC557", "BJT_2N2222", "MOSFET_2N7000", "JFET_N", "JFET_P", "TL431" -> "SOT-23-3"
            "MOSFET_N", "MOSFET_P", "MOSFET_IRLZ44N", "MOSFET_IRF3205", "BJT_TIP122", "BJT_TIP127",
            "IGBT", "SCR", "TRIAC", "REG_7805", "REG_7812", "REG_7809", "REG_7905", "REG_7912",
            "REG_LM317", "REG_AMS1117_3V3", "REG_AMS1117_5V" -> "SOT-223-4"
            "BRIDGE_RECT" -> "MBS_SMD_BRIDGE"
            "OPTOCOUPLER", "OPTO_4N35", "OPTO_MOC3021" -> "SOP-4_OPTO"
            "NE555", "OPAMP", "OPAMP_TL072", "OPAMP_LM741", "OPAMP_NE5532", "COMP_LM393", "IR2110",
            "OPAMP_MCP6002", "OPAMP_OP07", "OPAMP_INA128", "AUDIO_LM386", "AUDIO_TDA2030",
            "PWM_UC3842", "CHARGER_TP4056", "CURR_INA219", "CURR_ACS712", "DAC_MCP4725", "ADC_ADS1115",
            "IC_MAX485", "IC_DS1307", "IC_AT24C256", "RES_ARRAY_4X", "ATMEGA328P", "ATTINY85" -> "SOIC-8_P1.27mm"
            "OPAMP_LM324", "COMP_LM339",
            "GATE_AND", "GATE_OR", "GATE_NOT", "GATE_NAND", "GATE_NOR", "GATE_XOR",
            "IC_74HC00", "IC_74HC02", "IC_74HC04", "IC_74HC08", "IC_74HC14",
            "IC_74HC32", "IC_74HC86", "IC_74HC74", "IC_74HC164", "IC_CD4011", "IC_CD4013", "IC_CD4066" -> "SOIC-14_P1.27mm"
            "IC_74HC138", "IC_74HC595", "IC_CD4017", "IC_74HC165", "IC_74HC245", "IC_74HC573",
            "IC_ULN2003", "IC_MAX232", "IC_MCP2515", "IC_CH340G", "IC_PCF8574", "STEP_DRIVER", "L298N" -> "SOIC-16_P1.27mm"
            "BUCK_LM2596", "BUCK_XL4015" -> "TO-263-5_SMD"
            "BOOST_MT3608" -> "SOT-23-6"
            "AT89C51", "ESP32", "ESP32_S3" -> "SOIC-10_P1.27mm"
            "STM32F103", "ATMEGA2560" -> "QFP-16_4ROW"
            "SWITCH_SPST", "PUSH_BUTTON", "TACT_SW_4P" -> "SMD_BTN_2P"
            else -> defaultFootprintForType(typeId)
        }
    }

    /**
     * User-selectable THT + SMD footprint candidates for a symbol type.
     * Always ends with `null` (= "no footprint / schematic-only") for PCB-capable types.
     */
    fun candidateFootprintsForType(typeId: String): List<String?> {
        val default = defaultFootprintForType(typeId) ?: return listOf(null)
        val rawOptions = when (typeId) {
            "JUMPER_0R" ->
                listOf("JUMPER_THT_P7.62mm", "SMD_0805", "SMD_1206")
            "RES", "FUSE", "THERMISTOR", "SENSOR_LDR" ->
                listOf("RES_AXIAL_0400", "SMD_0402", "SMD_0603", "SMD_0805", "SMD_1206", "SMD_2512")
            "CAP_CER", "CRYSTAL", "VARISTOR" ->
                listOf("CAP_DISC_P5mm", "SMD_0402", "SMD_0603", "SMD_0805", "SMD_1206")
            "CAP_POL", "CAP" ->
                listOf("CAP_RAD_D8mm_P3.5mm", "CAP_SMD_D6.3", "SMD_1206")
            "IND", "IND_FERRITE" ->
                listOf("IND_RAD_D10mm_P5mm", "IND_SMD_CD54", "SMD_1206")
            "POT" ->
                listOf("POT_3296W", "POT_SMD_3mm")
            "DIODE", "ZENER" ->
                listOf("DO-41", "SOD-123", "SMA_DO214AC")
            "DIODE_SCHOTTKY" ->
                listOf("DO-41", "SMA_DO214AC", "SOD-123")
            "LED" ->
                listOf("LED_THT_5mm", "LED_SMD_0805", "SMD_0603")
            "LED_RGB" ->
                listOf("LED_RGB_5mm_4P", "PLCC-4_RGB")
            "BJT_NPN", "BJT_PNP" ->
                listOf("TO-92-3", "SOT-23-3", "SOT-223-3")
            "MOSFET_N", "MOSFET_P", "IGBT", "SCR", "TRIAC", "REG_7805", "REG_LM317" ->
                listOf("TO-220-3", "SOT-223-3", "SOT-23-3")
            "BRIDGE_RECT" ->
                listOf("KBP-4_BRIDGE", "MBS_SMD_BRIDGE")
            "OPTOCOUPLER" ->
                listOf("DIP-4_W7.62mm", "SOP-4_OPTO")
            "NE555", "OPAMP", "OPAMP_TL072", "OPAMP_LM741", "OPAMP_NE5532", "COMP_LM393" ->
                listOf("DIP-8_W7.62mm", "SOIC-8_P1.27mm")
            "ATMEGA328P" ->
                listOf("DIP-8_W7.62mm", "SOIC-8_P1.27mm", "MOD_MCU_8P")
            "GATE_AND", "GATE_OR", "GATE_NOT", "GATE_NAND", "GATE_NOR", "GATE_XOR",
            "IC_74HC00", "IC_74HC04", "IC_74HC08", "IC_74HC74" ->
                listOf("DIP-14_W7.62mm", "SOIC-14_P1.27mm")
            "IC_74HC138", "IC_74HC595", "IC_CD4017" ->
                listOf("DIP-16_W7.62mm", "SOIC-16_P1.27mm")
            "STEP_DRIVER" ->
                listOf("MOD_MCU_9P", "SOIC-16_P1.27mm")
            "BUCK_LM2596", "BOOST_MT3608" ->
                listOf("TO-263-5_THT5", "TO-263-5_SMD")
            "AT89C51", "ESP32" ->
                listOf("MOD_MCU_10P", "SOIC-10_P1.27mm")
            "STM32F103", "ATMEGA2560" ->
                listOf("QFP-16_4ROW", "DIP-16_W7.62mm")
            "SWITCH_SPST", "PUSH_BUTTON" ->
                listOf("HDR_1x02_P2.54mm", "SMD_BTN_2P")
            else -> listOf(default)
        }
        val allDefs = allDefinitions()
        val ordered = (listOf(default) + rawOptions).distinct().filter { allDefs.containsKey(it) }
        return ordered + listOf(null)
    }

    /**
     * Deterministic mapping between a symbol's pin order/pinId and the physical footprint pad number.
     * Matches datasheet pinouts across DIP, SOIC, SOT, TO, and QFP-4ROW packages.
     */
    fun mapPinToPadNumber(
        typeId: String,
        pinId: String,
        pinOrderIndex: Int,
        footprintId: String? = null
    ): String {
        val isSot23 = footprintId == "SOT-23-3"
        return when (typeId) {
            "DIODE", "DIODE_SCHOTTKY", "ZENER", "LED", "LED_IR", "TVS_DIODE", "PHOTODIODE",
            "DIODE_1N4148", "DIODE_1N5819", "DIODE_1N5822", "DIODE_UF4007", "DIODE_MBR20100",
            "ZENER_3V3", "ZENER_12V" -> when (pinId.uppercase()) {
                "A", "1", "+" -> "1"
                "K", "2", "-" -> "2"
                else -> "${pinOrderIndex + 1}"
            }
            "POT", "TRIMMER_POT" -> when (pinId.uppercase()) {
                "1" -> "1"
                "W" -> "2"
                "2" -> "3"
                else -> "${pinOrderIndex + 1}"
            }
            "BJT_NPN", "BJT_PNP", "BJT_BC547", "BJT_BC557", "BJT_2N2222", "BJT_TIP122", "BJT_TIP127", "BJT_2N3055" -> if (isSot23) {
                // JEDEC SOT-23 (BC847B / MMBT3904): 1=B (BL), 2=E (BR), 3=C (Top)
                when (pinId.uppercase()) {
                    "B" -> "1"
                    "E" -> "2"
                    "C" -> "3"
                    else -> "${pinOrderIndex + 1}"
                }
            } else {
                // JEDEC TO-92 / TO-220 (2N3904 / BC547 / TIP122): 1=E/B, 2=B/C, 3=C/E
                when (pinId.uppercase()) {
                    "E" -> "1"
                    "B" -> "2"
                    "C" -> "3"
                    else -> "${pinOrderIndex + 1}"
                }
            }
            "JFET_N", "JFET_P" -> when (pinId.uppercase()) {
                "D" -> "1"
                "S" -> "2"
                "G" -> "3"
                else -> "${pinOrderIndex + 1}"
            }
            "TL431" -> when (pinId.uppercase()) {
                "REF" -> "1"
                "A" -> "2"
                "K" -> "3"
                else -> "${pinOrderIndex + 1}"
            }
            "MOSFET_N", "MOSFET_P", "MOSFET_2N7000", "MOSFET_IRLZ44N", "MOSFET_IRF3205",
            "MOSFET_AO3400", "MOSFET_AO3401", "IGBT" -> if (isSot23) {
                // JEDEC SOT-23 MOSFET (AO3400A): 1=G (BL), 2=S (BR), 3=D (Top)
                when (pinId.uppercase()) {
                    "G" -> "1"
                    "S", "E" -> "2"
                    "D", "C" -> "3"
                    else -> "${pinOrderIndex + 1}"
                }
            } else {
                // JEDEC TO-220 / TO-247 (IRFZ44N / IRLZ44N / IRF3205 / FGA25N120): 1=G, 2=D/C, 3=S/E
                when (pinId.uppercase()) {
                    "G" -> "1"
                    "D", "C" -> "2"
                    "S", "E" -> "3"
                    else -> "${pinOrderIndex + 1}"
                }
            }
            "SCR" -> when (pinId.uppercase()) {
                "K" -> "1"
                "A" -> "2"
                "G" -> "3"
                else -> "${pinOrderIndex + 1}"
            }
            "TRIAC" -> when (pinId.uppercase()) {
                "MT1" -> "1"
                "MT2" -> "2"
                "G" -> "3"
                else -> "${pinOrderIndex + 1}"
            }
            "REG_7805", "REG_7812", "REG_7809" -> when (pinId.uppercase()) {
                "IN" -> "1"
                "GND" -> "2"
                "OUT" -> "3"
                else -> "${pinOrderIndex + 1}"
            }
            "REG_7905", "REG_7912" -> when (pinId.uppercase()) {
                "GND" -> "1"
                "IN" -> "2"
                "OUT" -> "3"
                else -> "${pinOrderIndex + 1}"
            }
            "REG_LM317", "REG_AMS1117_3V3", "REG_AMS1117_5V" -> when (pinId.uppercase()) {
                // Exact JEDEC datasheet pinout: 1=ADJ/GND, 2=OUT(Tab), 3=IN
                "ADJ", "GND" -> "1"
                "OUT" -> "2"
                "IN" -> "3"
                else -> "${pinOrderIndex + 1}"
            }
            "OPTOCOUPLER", "OPTO_4N35", "OPTO_MOC3021" -> when (pinId.uppercase()) {
                "A" -> "1"
                "K" -> "2"
                "E", "MT1" -> "3"
                "C", "MT2" -> "4"
                else -> "${pinOrderIndex + 1}"
            }
            "BRIDGE_RECT" -> when (pinId.uppercase()) {
                "AC1" -> "1"
                "AC2" -> "2"
                "+" -> "3"
                "-" -> "4"
                else -> "${pinOrderIndex + 1}"
            }
            "BUCK_LM2596", "BOOST_MT3608" -> when (pinId.uppercase()) {
                "VIN" -> "1"
                "OUT", "SW" -> "2"
                "GND" -> "3"
                "FB" -> "4"
                "ON", "EN" -> "5"
                else -> "${pinOrderIndex + 1}"
            }
            "NE555" -> when (pinId.uppercase()) {
                "GND" -> "1"
                "TRIG" -> "2"
                "OUT" -> "3"
                "RST" -> "4"
                "CTRL" -> "5"
                "THRES" -> "6"
                "DIS" -> "7"
                "VCC" -> "8"
                else -> "${pinOrderIndex + 1}"
            }
            "OPAMP_LM741" -> when (pinId.uppercase()) {
                // Single op-amp LM741 DIP-8 exact datasheet pinout
                "IN-" -> "2"
                "IN+" -> "3"
                "V-" -> "4"
                "OUT" -> "6"
                "V+" -> "7"
                else -> "${pinOrderIndex + 1}"
            }
            "OPAMP", "OPAMP_TL072", "OPAMP_NE5532", "COMP_LM393" -> when (pinId.uppercase()) {
                "OUT" -> "1"
                "IN-" -> "2"
                "IN+" -> "3"
                "V-" -> "4"
                "V+" -> "8"
                else -> "${pinOrderIndex + 1}"
            }
            "IC_74HC00", "IC_74HC02", "IC_74HC08", "IC_74HC32", "IC_74HC86" -> when (pinId.uppercase()) {
                "1A" -> "1"
                "1B" -> "2"
                "1Y" -> "3"
                "GND" -> "7"
                "VCC" -> "14"
                else -> "${pinOrderIndex + 1}"
            }
            "IC_74HC04", "IC_74HC14" -> when (pinId.uppercase()) {
                "1A" -> "1"
                "1Y" -> "2"
                "2A" -> "3"
                "2Y" -> "4"
                "GND" -> "7"
                "VCC" -> "14"
                else -> "${pinOrderIndex + 1}"
            }
            "IC_74HC74" -> when (pinId.uppercase()) {
                "CLR" -> "1"
                "D" -> "2"
                "CLK" -> "3"
                "Q" -> "5"
                "QN" -> "6"
                "GND" -> "7"
                "VCC" -> "14"
                else -> "${pinOrderIndex + 1}"
            }
            "IC_74HC138" -> when (pinId.uppercase()) {
                "A" -> "1"
                "B" -> "2"
                "C" -> "3"
                "GND" -> "8"
                "Y3" -> "12"
                "Y2" -> "13"
                "Y1" -> "14"
                "Y0" -> "15"
                "VCC" -> "16"
                else -> "${pinOrderIndex + 1}"
            }
            "IC_74HC595" -> when (pinId.uppercase()) {
                "Q1" -> "1"
                "Q2" -> "2"
                "GND" -> "8"
                "Q7S" -> "9"
                "SHCP" -> "11"
                "STCP" -> "12"
                "DS" -> "14"
                "Q0" -> "15"
                "VCC" -> "16"
                else -> "${pinOrderIndex + 1}"
            }
            "IC_CD4017" -> when (pinId.uppercase()) {
                "Q1" -> "2"
                "Q0" -> "3"
                "Q2" -> "4"
                "Q3" -> "7"
                "GND" -> "8"
                "EN" -> "13"
                "CLK" -> "14"
                "RST" -> "15"
                "VCC" -> "16"
                else -> "${pinOrderIndex + 1}"
            }
            "TRANSFORMER" -> when (pinId) {
                "1" -> "1"
                "3" -> "2"
                "2" -> "3"
                "4" -> "4"
                else -> "${pinOrderIndex + 1}"
            }
            else -> "${pinOrderIndex + 1}"
        }
    }
}
