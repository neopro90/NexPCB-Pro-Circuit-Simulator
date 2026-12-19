package com.nexpcb.pro.domain.footprint

import com.nexpcb.pro.domain.model.*
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

enum class IpcPackageFamily(val title: String) {
    CHIP_2P("Chip SMD 2 Chân (0402..2512)"),
    SOIC_TSSOP_2ROW("IC Dán 2 Hàng (SOIC / TSSOP / MSOP)"),
    LQFP_TQFP_4ROW("IC Dán 4 Hàng Chân Gull-Wing (LQFP / TQFP)"),
    QFN_DFN_THERMAL("IC QFN / DFN Kèm Pad Tản Nhiệt Đáy (EP)"),
    SOT_DPAK("Bán Dẫn Công Suất (SOT-23-5/6 / DPAK / D2PAK)"),
    DIP_THT_2ROW("IC Chân Cắm 2 Hàng (DIP / Header THT)")
}

enum class IpcDensityLevel(val code: String, val toeAddMm: Double, val heelAddMm: Double, val sideAddMm: Double, val courtyardAddMm: Double) {
    LEAST("L (Mật độ siêu cao)", 0.15, 0.20, 0.00, 0.15),
    NOMINAL("N (Tiêu chuẩn IPC)", 0.30, 0.30, 0.05, 0.25),
    MOST("M (Hàn tay dễ dàng)", 0.45, 0.40, 0.10, 0.50)
}

data class Ipc7351Recipe(
    val footprintId: String,
    val displayName: String,
    val family: IpcPackageFamily,
    val density: IpcDensityLevel = IpcDensityLevel.NOMINAL,
    val pinCount: Int = 2,
    val pitchMm: Double = 1.27,
    val leadSpanMm: Double = 5.40,       // Outer-to-outer or pad-center span
    val bodyWidthMm: Double = 3.90,
    val bodyLengthMm: Double = 4.90,
    val bodyHeightMm: Double = 1.50,
    val leadWidthMm: Double = 0.42,
    val leadLengthMm: Double = 0.75,
    val hasThermalPad: Boolean = false,
    val thermalPadWidthMm: Double = 3.10,
    val thermalPadLengthMm: Double = 3.10,
    val drillDiameterMm: Double = 0.80,
    val custom3dModelPath: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("footprintId", footprintId)
        put("displayName", displayName)
        put("family", family.name)
        put("density", density.name)
        put("pinCount", pinCount)
        put("pitchMm", pitchMm)
        put("leadSpanMm", leadSpanMm)
        put("bodyWidthMm", bodyWidthMm)
        put("bodyLengthMm", bodyLengthMm)
        put("bodyHeightMm", bodyHeightMm)
        put("leadWidthMm", leadWidthMm)
        put("leadLengthMm", leadLengthMm)
        put("hasThermalPad", hasThermalPad)
        put("thermalPadWidthMm", thermalPadWidthMm)
        put("thermalPadLengthMm", thermalPadLengthMm)
        put("drillDiameterMm", drillDiameterMm)
        if (!custom3dModelPath.isNullOrBlank()) put("custom3dModelPath", custom3dModelPath)
    }

    companion object {
        fun fromJson(o: JSONObject): Ipc7351Recipe = Ipc7351Recipe(
            footprintId = o.getString("footprintId"),
            displayName = o.optString("displayName", o.getString("footprintId")),
            family = runCatching { IpcPackageFamily.valueOf(o.optString("family", "CHIP_2P")) }.getOrDefault(IpcPackageFamily.CHIP_2P),
            density = runCatching { IpcDensityLevel.valueOf(o.optString("density", "NOMINAL")) }.getOrDefault(IpcDensityLevel.NOMINAL),
            pinCount = o.optInt("pinCount", 2),
            pitchMm = o.optDouble("pitchMm", 1.27),
            leadSpanMm = o.optDouble("leadSpanMm", 5.40),
            bodyWidthMm = o.optDouble("bodyWidthMm", 3.90),
            bodyLengthMm = o.optDouble("bodyLengthMm", 4.90),
            bodyHeightMm = o.optDouble("bodyHeightMm", 1.50),
            leadWidthMm = o.optDouble("leadWidthMm", 0.42),
            leadLengthMm = o.optDouble("leadLengthMm", 0.75),
            hasThermalPad = o.optBoolean("hasThermalPad", false),
            thermalPadWidthMm = o.optDouble("thermalPadWidthMm", 3.10),
            thermalPadLengthMm = o.optDouble("thermalPadLengthMm", 3.10),
            drillDiameterMm = o.optDouble("drillDiameterMm", 0.80),
            custom3dModelPath = o.optString("custom3dModelPath", "").takeIf { it.isNotBlank() }
        )
    }
}

/**
 * IPC-7351B Compliant Parametric Footprint Land-Pattern Generator in exact nanometres (UnitsNm).
 * Supports 0402..2512 Chips, SOIC/TSSOP/MSOP, LQFP-32/48/64, QFN/DFN with central Exposed Thermal Pad (EP),
 * SOT/DPAK, and THT DIP/Headers.
 */
object Ipc7351FootprintGenerator {

    private fun rectSilk(halfW: Long, halfH: Long, bevelPin1TopLeft: Boolean = false): List<SilkLineNm> {
        if (!bevelPin1TopLeft) {
            return listOf(
                SilkLineNm(-halfW, -halfH, halfW, -halfH),
                SilkLineNm(halfW, -halfH, halfW, halfH),
                SilkLineNm(halfW, halfH, -halfW, halfH),
                SilkLineNm(-halfW, halfH, -halfW, -halfH)
            )
        }
        val b = minOf(halfW, halfH) / 4L
        return listOf(
            SilkLineNm(-halfW + b, -halfH, halfW, -halfH),
            SilkLineNm(halfW, -halfH, halfW, halfH),
            SilkLineNm(halfW, halfH, -halfW, halfH),
            SilkLineNm(-halfW, halfH, -halfW, -halfH + b),
            SilkLineNm(-halfW, -halfH + b, -halfW + b, -halfH)
        )
    }

    fun generate(recipe: Ipc7351Recipe): FootprintDefinition {
        val d = recipe.density
        val hasCustomModel = !recipe.custom3dModelPath.isNullOrBlank()

        return when (recipe.family) {
            IpcPackageFamily.CHIP_2P -> {
                // IPC-7351B Chip: L = bodyLengthMm, W = bodyWidthMm, T = leadLengthMm
                val landX = max(0.45, recipe.leadLengthMm + d.toeAddMm + d.heelAddMm * 0.5)
                val landY = max(0.45, recipe.bodyWidthMm + d.sideAddMm * 2.0)
                val centerX = max(landX * 0.62, (recipe.bodyLengthMm - recipe.leadLengthMm) / 2.0 + d.toeAddMm * 0.5)
                val pads = listOf(
                    PadDefinition("1", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(-centerX), 0L, UnitsNm.mm(landX), UnitsNm.mm(landY)),
                    PadDefinition("2", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(centerX), 0L, UnitsNm.mm(landX), UnitsNm.mm(landY))
                )
                val cw = (centerX * 2.0 + landX) + d.courtyardAddMm * 2.0
                val ch = max(landY, recipe.bodyWidthMm) + d.courtyardAddMm * 2.0
                val silkHalfX = max(0.15, centerX - landX / 2.0 - 0.20)
                val silkHalfY = recipe.bodyWidthMm / 2.0 + 0.12
                FootprintDefinition(
                    footprintId = recipe.footprintId,
                    displayName = recipe.displayName,
                    description = "IPC-7351 ${d.name} Chip (${recipe.bodyLengthMm}x${recipe.bodyWidthMm}mm)",
                    pads = pads,
                    courtyardWidthNm = UnitsNm.mm(cw),
                    courtyardHeightNm = UnitsNm.mm(ch),
                    bodyHeightNm = UnitsNm.mm(recipe.bodyHeightMm),
                    hasExact3dModel = hasCustomModel,
                    custom3dModelPath = recipe.custom3dModelPath,
                    silkLines = listOf(
                        SilkLineNm(UnitsNm.mm(-silkHalfX), UnitsNm.mm(-silkHalfY), UnitsNm.mm(silkHalfX), UnitsNm.mm(-silkHalfY)),
                        SilkLineNm(UnitsNm.mm(-silkHalfX), UnitsNm.mm(silkHalfY), UnitsNm.mm(silkHalfX), UnitsNm.mm(silkHalfY))
                    )
                )
            }

            IpcPackageFamily.SOIC_TSSOP_2ROW -> {
                val nPins = max(4, if (recipe.pinCount % 2 == 0) recipe.pinCount else recipe.pinCount + 1)
                val half = nPins / 2
                val padLen = max(0.85, recipe.leadLengthMm + d.toeAddMm + d.heelAddMm)
                val padWid = max(0.28, (recipe.leadWidthMm + d.sideAddMm).coerceAtMost(recipe.pitchMm * 0.62))
                val padCenterX = (recipe.leadSpanMm - recipe.leadLengthMm) / 2.0 + (d.toeAddMm - d.heelAddMm) * 0.5
                val yOff = (half - 1) * recipe.pitchMm / 2.0
                val pads = ArrayList<PadDefinition>(nPins + 1)
                for (i in 0 until half) {
                    pads.add(PadDefinition("${i + 1}", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(-padCenterX), UnitsNm.mm(-yOff + i * recipe.pitchMm), UnitsNm.mm(padLen), UnitsNm.mm(padWid)))
                }
                for (i in 0 until half) {
                    pads.add(PadDefinition("${half + 1 + i}", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(padCenterX), UnitsNm.mm(yOff - i * recipe.pitchMm), UnitsNm.mm(padLen), UnitsNm.mm(padWid)))
                }
                if (recipe.hasThermalPad) {
                    pads.add(
                        PadDefinition(
                            "${nPins + 1}", PadType.SMD, PadShape.RECT, 0L, 0L,
                            UnitsNm.mm(recipe.thermalPadWidthMm), UnitsNm.mm(recipe.thermalPadLengthMm)
                        )
                    )
                }
                val cw = padCenterX * 2.0 + padLen + d.courtyardAddMm * 2.0
                val ch = max(recipe.bodyLengthMm, yOff * 2.0 + padWid) + d.courtyardAddMm * 2.0
                FootprintDefinition(
                    footprintId = recipe.footprintId,
                    displayName = recipe.displayName,
                    description = "IPC-7351 2-Row SMD ($nPins pins, pitch ${recipe.pitchMm}mm)",
                    pads = pads,
                    courtyardWidthNm = UnitsNm.mm(cw),
                    courtyardHeightNm = UnitsNm.mm(ch),
                    bodyHeightNm = UnitsNm.mm(recipe.bodyHeightMm),
                    hasExact3dModel = hasCustomModel,
                    custom3dModelPath = recipe.custom3dModelPath,
                    isExposedPadPackage = recipe.hasThermalPad,
                    silkLines = rectSilk(UnitsNm.mm(recipe.bodyWidthMm / 2.0), UnitsNm.mm(recipe.bodyLengthMm / 2.0), bevelPin1TopLeft = true)
                )
            }

            IpcPackageFamily.LQFP_TQFP_4ROW, IpcPackageFamily.QFN_DFN_THERMAL -> {
                val isQfn = recipe.family == IpcPackageFamily.QFN_DFN_THERMAL
                val pinsPerSide = max(2, (recipe.pinCount + 3) / 4)
                val totalPerimeterPins = pinsPerSide * 4
                val padLen = max(0.65, recipe.leadLengthMm + d.toeAddMm + (if (isQfn) 0.05 else d.heelAddMm))
                val padWid = max(0.24, (recipe.leadWidthMm + d.sideAddMm).coerceAtMost(recipe.pitchMm * 0.58))
                val halfSpan = if (isQfn) {
                    recipe.bodyWidthMm / 2.0 - recipe.leadLengthMm / 2.0 + d.toeAddMm * 0.5
                } else {
                    (recipe.leadSpanMm - recipe.leadLengthMm) / 2.0 + (d.toeAddMm - d.heelAddMm) * 0.5
                }
                val offset = (pinsPerSide - 1) * recipe.pitchMm / 2.0
                val pads = ArrayList<PadDefinition>(totalPerimeterPins + 1)

                // Row 1: Left (top -> bottom)
                for (i in 0 until pinsPerSide) {
                    pads.add(PadDefinition("${i + 1}", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(-halfSpan), UnitsNm.mm(-offset + i * recipe.pitchMm), UnitsNm.mm(padLen), UnitsNm.mm(padWid)))
                }
                // Row 2: Bottom (left -> right)
                for (i in 0 until pinsPerSide) {
                    pads.add(PadDefinition("${pinsPerSide + 1 + i}", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(-offset + i * recipe.pitchMm), UnitsNm.mm(halfSpan), UnitsNm.mm(padWid), UnitsNm.mm(padLen)))
                }
                // Row 3: Right (bottom -> top)
                for (i in 0 until pinsPerSide) {
                    pads.add(PadDefinition("${pinsPerSide * 2 + 1 + i}", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(halfSpan), UnitsNm.mm(offset - i * recipe.pitchMm), UnitsNm.mm(padLen), UnitsNm.mm(padWid)))
                }
                // Row 4: Top (right -> left)
                for (i in 0 until pinsPerSide) {
                    pads.add(PadDefinition("${pinsPerSide * 3 + 1 + i}", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(offset - i * recipe.pitchMm), UnitsNm.mm(-halfSpan), UnitsNm.mm(padWid), UnitsNm.mm(padLen)))
                }

                // Central Exposed Thermal Pad (EP) for QFN / Thermally-Enhanced TQFP!
                val includeEp = isQfn || recipe.hasThermalPad
                if (includeEp) {
                    val maxSafeEp = max(1.0, (halfSpan - padLen / 2.0 - 0.35) * 2.0)
                    val epW = recipe.thermalPadWidthMm.coerceAtMost(maxSafeEp)
                    val epH = recipe.thermalPadLengthMm.coerceAtMost(maxSafeEp)
                    pads.add(
                        PadDefinition(
                            number = "${totalPerimeterPins + 1}",
                            type = PadType.SMD,
                            shape = PadShape.RECT,
                            relXNm = 0L,
                            relYNm = 0L,
                            sizeXNm = UnitsNm.mm(epW),
                            sizeYNm = UnitsNm.mm(epH)
                        )
                    )
                }

                val outerSpan = max(recipe.bodyWidthMm, halfSpan * 2.0 + padLen) + d.courtyardAddMm * 2.0
                val innerSafeSilkHalf = (halfSpan - padLen / 2.0 - 0.30).coerceAtLeast(0.60)
                val silkHalf = UnitsNm.mm(min(recipe.bodyWidthMm / 2.0, innerSafeSilkHalf))
                // For QFN where pads sit right at body edge, draw corner bracket ticks strictly outside pad span & pad row extent (0 SILK_OVER_PAD!)
                val silk = if (isQfn) {
                    val cMm = max(recipe.bodyWidthMm / 2.0 + 0.25, halfSpan + padLen / 2.0 + 0.28)
                    val safeArmMaxMm = (cMm - (offset + padWid / 2.0 + 0.28)).coerceAtLeast(0.22)
                    val armMm = min(0.55, safeArmMaxMm)
                    val c = UnitsNm.mm(cMm)
                    val arm = UnitsNm.mm(armMm)
                    listOf(
                        SilkLineNm(-c, -c + arm, -c + arm, -c), // Pin-1 chamfered top-left bracket
                        SilkLineNm(c - arm, -c, c, -c), SilkLineNm(c, -c, c, -c + arm),
                        SilkLineNm(c, c - arm, c, c), SilkLineNm(c - arm, c, c, c),
                        SilkLineNm(-c, c - arm, -c, c), SilkLineNm(-c, c, -c + arm, c)
                    )
                } else {
                    rectSilk(silkHalf, silkHalf, bevelPin1TopLeft = true)
                }

                FootprintDefinition(
                    footprintId = recipe.footprintId,
                    displayName = recipe.displayName,
                    description = if (isQfn) "IPC-7351 QFN-$totalPerimeterPins + Exposed Thermal Pad (${recipe.pitchMm}mm pitch)"
                    else "IPC-7351 LQFP-$totalPerimeterPins 4-Row (${recipe.pitchMm}mm pitch)",
                    pads = pads,
                    courtyardWidthNm = UnitsNm.mm(outerSpan),
                    courtyardHeightNm = UnitsNm.mm(outerSpan),
                    bodyHeightNm = UnitsNm.mm(recipe.bodyHeightMm),
                    hasExact3dModel = hasCustomModel,
                    custom3dModelPath = recipe.custom3dModelPath,
                    isExposedPadPackage = includeEp,
                    silkLines = silk
                )
            }

            IpcPackageFamily.SOT_DPAK -> {
                // SOT-23-5 / SOT-23-6 / TO-252 DPAK
                val n = recipe.pinCount.coerceIn(3, 6)
                val pads = ArrayList<PadDefinition>(n)
                if (n == 3) {
                    // TO-252 DPAK: 2 front leads + large rear Drain tab
                    pads.add(PadDefinition("1", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(-2.28), UnitsNm.mm(4.20), UnitsNm.mm(1.20), UnitsNm.mm(2.20)))
                    pads.add(PadDefinition("2", PadType.SMD, PadShape.RECT, 0L, UnitsNm.mm(-1.80), UnitsNm.mm(5.60), UnitsNm.mm(5.80)))
                    pads.add(PadDefinition("3", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(2.28), UnitsNm.mm(4.20), UnitsNm.mm(1.20), UnitsNm.mm(2.20)))
                } else {
                    // SOT-23-5 or SOT-23-6 (0.95mm pitch)
                    pads.add(PadDefinition("1", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(-0.95), UnitsNm.mm(1.30), UnitsNm.mm(0.62), UnitsNm.mm(1.05)))
                    pads.add(PadDefinition("2", PadType.SMD, PadShape.ROUNDRECT, 0L, UnitsNm.mm(1.30), UnitsNm.mm(0.62), UnitsNm.mm(1.05)))
                    pads.add(PadDefinition("3", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(0.95), UnitsNm.mm(1.30), UnitsNm.mm(0.62), UnitsNm.mm(1.05)))
                    pads.add(PadDefinition("4", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(0.95), UnitsNm.mm(-1.30), UnitsNm.mm(0.62), UnitsNm.mm(1.05)))
                    if (n == 5) {
                        pads.add(PadDefinition("5", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(-0.95), UnitsNm.mm(-1.30), UnitsNm.mm(0.62), UnitsNm.mm(1.05)))
                    } else {
                        pads.add(PadDefinition("5", PadType.SMD, PadShape.ROUNDRECT, 0L, UnitsNm.mm(-1.30), UnitsNm.mm(0.62), UnitsNm.mm(1.05)))
                        pads.add(PadDefinition("6", PadType.SMD, PadShape.ROUNDRECT, UnitsNm.mm(-0.95), UnitsNm.mm(-1.30), UnitsNm.mm(0.62), UnitsNm.mm(1.05)))
                    }
                }
                val cw = if (n == 3) 7.4 else 3.6
                val ch = if (n == 3) 10.8 else 3.8
                FootprintDefinition(
                    footprintId = recipe.footprintId,
                    displayName = recipe.displayName,
                    description = "IPC-7351 SOT/DPAK-$n",
                    pads = pads,
                    courtyardWidthNm = UnitsNm.mm(cw),
                    courtyardHeightNm = UnitsNm.mm(ch),
                    bodyHeightNm = UnitsNm.mm(recipe.bodyHeightMm),
                    hasExact3dModel = hasCustomModel,
                    custom3dModelPath = recipe.custom3dModelPath,
                    silkLines = listOf(
                        SilkLineNm(UnitsNm.mm(-1.55), UnitsNm.mm(-0.65), UnitsNm.mm(-1.55), UnitsNm.mm(0.65)),
                        SilkLineNm(UnitsNm.mm(1.55), UnitsNm.mm(-0.65), UnitsNm.mm(1.55), UnitsNm.mm(0.65))
                    )
                )
            }

            IpcPackageFamily.DIP_THT_2ROW -> {
                val n = max(2, if (recipe.pinCount % 2 == 0) recipe.pinCount else recipe.pinCount + 1)
                val half = n / 2
                val dia = max(recipe.drillDiameterMm + 0.65, 1.55)
                val yOff = (half - 1) * recipe.pitchMm / 2.0
                val pads = ArrayList<PadDefinition>(n)
                for (i in 0 until half) {
                    pads.add(
                        PadDefinition(
                            "${i + 1}", PadType.THT, if (i == 0) PadShape.RECT else PadShape.CIRCLE,
                            UnitsNm.mm(-recipe.leadSpanMm / 2.0), UnitsNm.mm(-yOff + i * recipe.pitchMm),
                            UnitsNm.mm(dia), UnitsNm.mm(dia), UnitsNm.mm(recipe.drillDiameterMm)
                        )
                    )
                }
                for (i in 0 until half) {
                    pads.add(
                        PadDefinition(
                            "${half + 1 + i}", PadType.THT, PadShape.CIRCLE,
                            UnitsNm.mm(recipe.leadSpanMm / 2.0), UnitsNm.mm(yOff - i * recipe.pitchMm),
                            UnitsNm.mm(dia), UnitsNm.mm(dia), UnitsNm.mm(recipe.drillDiameterMm)
                        )
                    )
                }
                FootprintDefinition(
                    footprintId = recipe.footprintId,
                    displayName = recipe.displayName,
                    description = "IPC THT Dual-Row ($n pins, ${recipe.pitchMm}mm pitch)",
                    pads = pads,
                    courtyardWidthNm = UnitsNm.mm(recipe.leadSpanMm + dia + 1.0),
                    courtyardHeightNm = UnitsNm.mm(yOff * 2.0 + dia + 1.4),
                    bodyHeightNm = UnitsNm.mm(recipe.bodyHeightMm),
                    hasExact3dModel = hasCustomModel,
                    custom3dModelPath = recipe.custom3dModelPath,
                    silkLines = rectSilk(UnitsNm.mm(max(1.2, (recipe.leadSpanMm - dia - 0.8) / 2.0)), UnitsNm.mm(yOff + 1.0), bevelPin1TopLeft = true)
                )
            }
        }
    }

    /**
     * Built-in extended IPC-7351B standard footprints (0402..2512, TSSOP, LQFP-32/48/64, QFN-20/32 + EP, SOT-23-5/6, DPAK).
     */
    fun builtInExtendedFootprints(): List<FootprintDefinition> = listOf(
        generate(Ipc7351Recipe("SMD_0402", "SMD 0402 (1005 Metric)", IpcPackageFamily.CHIP_2P, pinCount = 2, bodyLengthMm = 1.00, bodyWidthMm = 0.50, bodyHeightMm = 0.35, leadLengthMm = 0.25)),
        generate(Ipc7351Recipe("SMD_2010", "SMD 2010 (5025 Metric 3/4W)", IpcPackageFamily.CHIP_2P, pinCount = 2, bodyLengthMm = 5.00, bodyWidthMm = 2.50, bodyHeightMm = 0.65, leadLengthMm = 0.60)),
        generate(Ipc7351Recipe("SMD_2512", "SMD 2512 (6332 Metric 1W)", IpcPackageFamily.CHIP_2P, pinCount = 2, bodyLengthMm = 6.30, bodyWidthMm = 3.20, bodyHeightMm = 0.75, leadLengthMm = 0.65)),
        generate(Ipc7351Recipe("SOT-23-5", "SMD SOT-23-5 (LDO/OpAmp)", IpcPackageFamily.SOT_DPAK, pinCount = 5, bodyHeightMm = 1.15)),
        generate(Ipc7351Recipe("SOT-23-6", "SMD SOT-23-6 (PWM/GateDrv)", IpcPackageFamily.SOT_DPAK, pinCount = 6, bodyHeightMm = 1.15)),
        generate(Ipc7351Recipe("TO-252_DPAK", "SMD TO-252 / DPAK Power", IpcPackageFamily.SOT_DPAK, pinCount = 3, bodyHeightMm = 2.30)),
        generate(Ipc7351Recipe("TSSOP-14_P0.65mm", "SMD TSSOP-14 (0.65mm pitch)", IpcPackageFamily.SOIC_TSSOP_2ROW, pinCount = 14, pitchMm = 0.65, leadSpanMm = 6.40, bodyWidthMm = 4.40, bodyLengthMm = 5.00, bodyHeightMm = 1.10, leadWidthMm = 0.25, leadLengthMm = 0.60)),
        generate(Ipc7351Recipe("TSSOP-20_P0.65mm", "SMD TSSOP-20 (0.65mm pitch)", IpcPackageFamily.SOIC_TSSOP_2ROW, pinCount = 20, pitchMm = 0.65, leadSpanMm = 6.40, bodyWidthMm = 4.40, bodyLengthMm = 6.50, bodyHeightMm = 1.10, leadWidthMm = 0.25, leadLengthMm = 0.60)),
        generate(Ipc7351Recipe("LQFP-32_7x7mm_P0.8mm", "SMD LQFP-32 (7x7mm, P0.8mm)", IpcPackageFamily.LQFP_TQFP_4ROW, pinCount = 32, pitchMm = 0.80, leadSpanMm = 9.00, bodyWidthMm = 7.00, bodyLengthMm = 7.00, bodyHeightMm = 1.40, leadWidthMm = 0.37, leadLengthMm = 0.60)),
        generate(Ipc7351Recipe("LQFP-48_7x7mm_P0.5mm", "SMD LQFP-48 (7x7mm, P0.5mm)", IpcPackageFamily.LQFP_TQFP_4ROW, pinCount = 48, pitchMm = 0.50, leadSpanMm = 9.00, bodyWidthMm = 7.00, bodyLengthMm = 7.00, bodyHeightMm = 1.40, leadWidthMm = 0.22, leadLengthMm = 0.60)),
        generate(Ipc7351Recipe("LQFP-64_10x10mm_P0.5mm", "SMD LQFP-64 (10x10mm, P0.5mm)", IpcPackageFamily.LQFP_TQFP_4ROW, pinCount = 64, pitchMm = 0.50, leadSpanMm = 12.00, bodyWidthMm = 10.00, bodyLengthMm = 10.00, bodyHeightMm = 1.40, leadWidthMm = 0.22, leadLengthMm = 0.60)),
        generate(Ipc7351Recipe("QFN-20_4x4mm_EP", "SMD QFN-20 + Thermal Pad (4x4mm)", IpcPackageFamily.QFN_DFN_THERMAL, pinCount = 20, pitchMm = 0.50, leadSpanMm = 4.00, bodyWidthMm = 4.00, bodyLengthMm = 4.00, bodyHeightMm = 0.85, leadWidthMm = 0.25, leadLengthMm = 0.45, hasThermalPad = true, thermalPadWidthMm = 2.40, thermalPadLengthMm = 2.40)),
        generate(Ipc7351Recipe("QFN-32_5x5mm_EP", "SMD QFN-32 + Thermal Pad (5x5mm)", IpcPackageFamily.QFN_DFN_THERMAL, pinCount = 32, pitchMm = 0.50, leadSpanMm = 5.00, bodyWidthMm = 5.00, bodyLengthMm = 5.00, bodyHeightMm = 0.85, leadWidthMm = 0.25, leadLengthMm = 0.45, hasThermalPad = true, thermalPadWidthMm = 3.10, thermalPadLengthMm = 3.10))
    )
}
