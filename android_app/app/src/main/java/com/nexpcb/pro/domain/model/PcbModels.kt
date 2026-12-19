package com.nexpcb.pro.domain.model

import kotlin.math.max
import kotlin.math.min

enum class LayerId(val canonicalName: String, val isCopper: Boolean) {
    F_CU("F.Cu", true),
    B_CU("B.Cu", true),
    F_MASK("F.Mask", false),
    B_MASK("B.Mask", false),
    F_SILKS("F.SilkS", false),
    B_SILKS("B.SilkS", false),
    EDGE_CUTS("Edge.Cuts", false);

    fun flipped(): LayerId = when (this) {
        F_CU -> B_CU
        B_CU -> F_CU
        F_MASK -> B_MASK
        B_MASK -> F_MASK
        F_SILKS -> B_SILKS
        B_SILKS -> F_SILKS
        EDGE_CUTS -> EDGE_CUTS
    }

    companion object {
        fun fromName(name: String): LayerId =
            entries.find { it.name == name || it.canonicalName.equals(name, ignoreCase = true) } ?: F_CU
    }
}

enum class BoardSide {
    TOP,
    BOTTOM;

    fun flipped(): BoardSide = if (this == TOP) BOTTOM else TOP
}

data class LayerDefinition(
    val id: LayerId,
    val canonicalName: String = id.canonicalName,
    val copperOrder: Int? = null,
    val thicknessNm: Long = 35_000L
)

data class LayerStack(
    val boardThicknessNm: Long = UnitsNm.mm(1.6),
    val layers: List<LayerDefinition> = defaultLayers()
) {
    companion object {
        fun defaultLayers(): List<LayerDefinition> = listOf(
            LayerDefinition(LayerId.F_SILKS, "F.SilkS", null, 15_000L),
            LayerDefinition(LayerId.F_MASK, "F.Mask", null, 20_000L),
            LayerDefinition(LayerId.F_CU, "F.Cu", 0, 35_000L),
            LayerDefinition(LayerId.B_CU, "B.Cu", 1, 35_000L),
            LayerDefinition(LayerId.B_MASK, "B.Mask", null, 20_000L),
            LayerDefinition(LayerId.B_SILKS, "B.SilkS", null, 15_000L),
            LayerDefinition(LayerId.EDGE_CUTS, "Edge.Cuts", null, 0L)
        )
    }
}

sealed class OutlinePrimitive {
    abstract val id: String
    abstract val isCutout: Boolean

    data class Line(
        override val id: String,
        val startXNm: Long,
        val startYNm: Long,
        val endXNm: Long,
        val endYNm: Long,
        override val isCutout: Boolean = false
    ) : OutlinePrimitive()

    data class Arc(
        override val id: String,
        val centerXNm: Long,
        val centerYNm: Long,
        val radiusNm: Long,
        val startAngleDeciDeg: Int,
        val sweepAngleDeciDeg: Int,
        override val isCutout: Boolean = false
    ) : OutlinePrimitive()
}

data class BoardOutline(
    val primitives: List<OutlinePrimitive> = emptyList()
) {
    fun boundsNm(): BoxNm {
        if (primitives.isEmpty()) {
            return BoxNm(0L, 0L, UnitsNm.mm(80), UnitsNm.mm(60))
        }
        var minX = Long.MAX_VALUE
        var minY = Long.MAX_VALUE
        var maxX = Long.MIN_VALUE
        var maxY = Long.MIN_VALUE
        primitives.filter { !it.isCutout }.forEach { prim ->
            when (prim) {
                is OutlinePrimitive.Line -> {
                    minX = min(minX, min(prim.startXNm, prim.endXNm))
                    minY = min(minY, min(prim.startYNm, prim.endYNm))
                    maxX = max(maxX, max(prim.startXNm, prim.endXNm))
                    maxY = max(maxY, max(prim.startYNm, prim.endYNm))
                }
                is OutlinePrimitive.Arc -> {
                    minX = min(minX, prim.centerXNm - prim.radiusNm)
                    minY = min(minY, prim.centerYNm - prim.radiusNm)
                    maxX = max(maxX, prim.centerXNm + prim.radiusNm)
                    maxY = max(maxY, prim.centerYNm + prim.radiusNm)
                }
            }
        }
        return if (minX == Long.MAX_VALUE) {
            BoxNm(0L, 0L, UnitsNm.mm(80), UnitsNm.mm(60))
        } else {
            BoxNm(minX, minY, maxX, maxY)
        }
    }

    companion object {
        fun rectangle(
            originXNm: Long = 0L,
            originYNm: Long = 0L,
            widthNm: Long = UnitsNm.mm(80),
            heightNm: Long = UnitsNm.mm(60)
        ): BoardOutline {
            val x2 = originXNm + widthNm
            val y2 = originYNm + heightNm
            return BoardOutline(
                listOf(
                    OutlinePrimitive.Line("OUT_TOP", originXNm, originYNm, x2, originYNm),
                    OutlinePrimitive.Line("OUT_RIGHT", x2, originYNm, x2, y2),
                    OutlinePrimitive.Line("OUT_BOTTOM", x2, y2, originXNm, y2),
                    OutlinePrimitive.Line("OUT_LEFT", originXNm, y2, originXNm, originYNm)
                )
            )
        }
    }
}

enum class PadType {
    THT,
    SMD,
    NPTH
}

enum class PadShape {
    CIRCLE,
    RECT,
    ROUNDRECT,
    OVAL
}

data class SilkLineNm(
    val x1Nm: Long,
    val y1Nm: Long,
    val x2Nm: Long,
    val y2Nm: Long,
    val widthNm: Long = UnitsNm.mm(0.15)
)

data class PadDefinition(
    val number: String,
    val type: PadType,
    val shape: PadShape,
    val relXNm: Long,
    val relYNm: Long,
    val sizeXNm: Long,
    val sizeYNm: Long,
    val drillNm: Long = 0L,
    val layers: Set<LayerId> = when (type) {
        PadType.THT -> setOf(LayerId.F_CU, LayerId.B_CU, LayerId.F_MASK, LayerId.B_MASK)
        PadType.SMD -> setOf(LayerId.F_CU, LayerId.F_MASK)
        PadType.NPTH -> setOf(LayerId.F_MASK, LayerId.B_MASK)
    }
)

data class FootprintDefinition(
    val footprintId: String,
    val displayName: String,
    val description: String,
    val pads: List<PadDefinition>,
    val courtyardWidthNm: Long,
    val courtyardHeightNm: Long,
    val bodyHeightNm: Long = UnitsNm.mm(3.0),
    val hasExact3dModel: Boolean = false,
    val silkLines: List<SilkLineNm> = emptyList(),
    val custom3dModelPath: String? = null,
    val isExposedPadPackage: Boolean = false
)

data class FootprintInstance(
    val id: String,
    val symbolId: String?,
    val refDes: String,
    val value: String,
    val footprintId: String,
    val xNm: Long,
    val yNm: Long,
    val rotationDeciDeg: Int = 0,
    val side: BoardSide = BoardSide.TOP,
    val padNets: Map<String, String> = emptyMap(),
    val isOrphanedFromSchematic: Boolean = false,
    val isAutoJumper0R: Boolean = false,
    val custom3dModelPath: String? = null
) {
    fun resolvePads(def: FootprintDefinition): List<ResolvedPad> {
        val mirror = (side == BoardSide.BOTTOM)
        return def.pads.map { pad ->
            val rotPt = UnitsNm.transformRelative(pad.relXNm, pad.relYNm, rotationDeciDeg, mirror)
            val normRot = ((rotationDeciDeg % 1800) + 1800) % 1800
            val swapAxes = (normRot == 900)
            val effLayers = if (mirror) pad.layers.map { it.flipped() }.toSet() else pad.layers
            ResolvedPad(
                footprintInstanceId = id,
                refDes = refDes,
                padNumber = pad.number,
                netName = padNets[pad.number] ?: "",
                type = pad.type,
                shape = pad.shape,
                worldXNm = xNm + rotPt.xNm,
                worldYNm = yNm + rotPt.yNm,
                sizeXNm = if (swapAxes) pad.sizeYNm else pad.sizeXNm,
                sizeYNm = if (swapAxes) pad.sizeXNm else pad.sizeYNm,
                drillNm = pad.drillNm,
                layers = effLayers
            )
        }
    }

    fun courtyardBoxNm(def: FootprintDefinition): BoxNm {
        val normRot = ((rotationDeciDeg % 1800) + 1800) % 1800
        val swap = (normRot == 900)
        val halfW = (if (swap) def.courtyardHeightNm else def.courtyardWidthNm) / 2L
        val halfH = (if (swap) def.courtyardWidthNm else def.courtyardHeightNm) / 2L
        return BoxNm(xNm - halfW, yNm - halfH, xNm + halfW, yNm + halfH)
    }
}

data class ResolvedPad(
    val footprintInstanceId: String,
    val refDes: String,
    val padNumber: String,
    val netName: String,
    val type: PadType,
    val shape: PadShape,
    val worldXNm: Long,
    val worldYNm: Long,
    val sizeXNm: Long,
    val sizeYNm: Long,
    val drillNm: Long,
    val layers: Set<LayerId>
) {
    val address: String get() = "$refDes.$padNumber"

    fun boundsNm(): BoxNm = BoxNm(
        worldXNm - sizeXNm / 2L,
        worldYNm - sizeYNm / 2L,
        worldXNm + sizeXNm / 2L,
        worldYNm + sizeYNm / 2L
    )
}

data class TrackSegment(
    val id: String,
    val netName: String,
    val layer: LayerId,
    val startXNm: Long,
    val startYNm: Long,
    val endXNm: Long,
    val endYNm: Long,
    val widthNm: Long,
    val hasNetConflict: Boolean = false
)

data class TrackArc(
    val id: String,
    val netName: String,
    val layer: LayerId,
    val centerXNm: Long,
    val centerYNm: Long,
    val radiusNm: Long,
    val startAngleDeciDeg: Int,
    val sweepAngleDeciDeg: Int,
    val widthNm: Long
)

data class Via(
    val id: String,
    val netName: String,
    val xNm: Long,
    val yNm: Long,
    val diameterNm: Long = UnitsNm.mm(0.8),
    val drillNm: Long = UnitsNm.mm(0.4),
    val startLayer: LayerId = LayerId.F_CU,
    val endLayer: LayerId = LayerId.B_CU,
    val hasNetConflict: Boolean = false
)

enum class ZoneFillStyle {
    SOLID,
    HATCHED
}

data class CopperZone(
    val id: String,
    val netName: String,
    val layer: LayerId,
    val outlineVerticesNm: List<PointNm>,
    val clearanceNm: Long = UnitsNm.mm(0.32),
    val minThicknessNm: Long = UnitsNm.mm(0.25),
    val fillStyle: ZoneFillStyle = ZoneFillStyle.SOLID,
    val hatchPitchNm: Long = UnitsNm.mm(1.35),
    val thermalSpokeWidthNm: Long = UnitsNm.mm(0.45),
    val thermalGapNm: Long = UnitsNm.mm(0.32)
)

data class PcbText(
    val id: String,
    val text: String,
    val layer: LayerId = LayerId.F_SILKS,
    val xNm: Long,
    val yNm: Long,
    val heightNm: Long = UnitsNm.mm(1.2),
    val strokeWidthNm: Long = UnitsNm.mm(0.15),
    val rotationDeciDeg: Int = 0
)

data class NetClass(
    val name: String,
    val trackWidthNm: Long,
    val clearanceNm: Long,
    val viaDiameterNm: Long = UnitsNm.mm(0.8),
    val viaDrillNm: Long = UnitsNm.mm(0.4)
)

data class PcbRuleSet(
    val minClearanceNm: Long = UnitsNm.mm(0.20),
    val minTrackWidthNm: Long = UnitsNm.mm(0.20),
    val minViaDiameterNm: Long = UnitsNm.mm(0.60),
    val minViaDrillNm: Long = UnitsNm.mm(0.30),
    val minAnnularRingNm: Long = UnitsNm.mm(0.125),
    val minEdgeClearanceNm: Long = UnitsNm.mm(0.30),
    val silkToPadClearanceNm: Long = UnitsNm.mm(0.10),
    val netClasses: Map<String, NetClass> = defaultNetClasses()
) {
    fun classForNet(netName: String): NetClass {
        val upper = netName.uppercase()
        val isGnd = upper == "GND" || upper == "0" || upper == "VSS" ||
            upper == "AGND" || upper == "DGND" || upper == "PGND" || upper.startsWith("GND")
        if (isGnd) {
            return netClasses["GND"] ?: NetClass(
                name = "GND",
                trackWidthNm = UnitsNm.mm(1.40),
                clearanceNm = UnitsNm.mm(0.25),
                viaDiameterNm = UnitsNm.mm(1.25),
                viaDrillNm = UnitsNm.mm(0.60)
            )
        }
        val isPower = upper.startsWith("VCC") || upper.startsWith("VDD") ||
            upper.startsWith("+") || upper.startsWith("-") ||
            upper.contains("PWR") || upper.contains("5V") || upper.contains("9V") ||
            upper.contains("12V") || upper.contains("15V") || upper.contains("24V") ||
            upper.startsWith("AC_") || upper.startsWith("SEC_") || upper.startsWith("DC_") ||
            upper.contains("VMOT") || upper == "OUT_A" || upper == "OUT_B" ||
            upper.contains("RECT") || upper.startsWith("PHASE_")
        return if (isPower) {
            netClasses["POWER"] ?: NetClass(
                name = "POWER",
                trackWidthNm = UnitsNm.mm(1.15),
                clearanceNm = UnitsNm.mm(0.25),
                viaDiameterNm = UnitsNm.mm(1.15),
                viaDrillNm = UnitsNm.mm(0.55)
            )
        } else {
            netClasses["DEFAULT"] ?: NetClass("DEFAULT", UnitsNm.mm(0.30), UnitsNm.mm(0.20))
        }
    }

    companion object {
        fun defaultNetClasses(): Map<String, NetClass> = mapOf(
            "DEFAULT" to NetClass(
                name = "DEFAULT",
                trackWidthNm = UnitsNm.mm(0.30),
                clearanceNm = UnitsNm.mm(0.20),
                viaDiameterNm = UnitsNm.mm(0.85),
                viaDrillNm = UnitsNm.mm(0.40)
            ),
            "POWER" to NetClass(
                name = "POWER",
                trackWidthNm = UnitsNm.mm(1.15),
                clearanceNm = UnitsNm.mm(0.25),
                viaDiameterNm = UnitsNm.mm(1.15),
                viaDrillNm = UnitsNm.mm(0.55)
            ),
            "GND" to NetClass(
                name = "GND",
                trackWidthNm = UnitsNm.mm(1.40),
                clearanceNm = UnitsNm.mm(0.25),
                viaDiameterNm = UnitsNm.mm(1.25),
                viaDrillNm = UnitsNm.mm(0.60)
            )
        )
    }
}

enum class DrcSeverity {
    ERROR,
    WARNING,
    INFO
}

enum class DrcRuleCode {
    UNCONNECTED_NET,
    SHORT_CIRCUIT,
    CLEARANCE,
    TRACK_WIDTH,
    VIA_GEOMETRY,
    BOARD_EDGE_CLEARANCE,
    COURTYARD_OVERLAP,
    SILK_OVER_PAD,
    DANGLING_TRACK,
    INVALID_GEOMETRY
}

data class DrcMarker(
    val id: String,
    val ruleCode: DrcRuleCode,
    val severity: DrcSeverity,
    val message: String,
    val xNm: Long,
    val yNm: Long,
    val layer: LayerId? = null,
    val entityIds: List<String> = emptyList()
)

data class TeardropFillet(
    val id: String,
    val netName: String,
    val layer: LayerId,
    val padXNm: Long,
    val padYNm: Long,
    val verticesNm: List<PointNm>
)

data class PcbDocument(
    val initialized: Boolean = false,
    val boardOutline: BoardOutline = BoardOutline.rectangle(),
    val layerStack: LayerStack = LayerStack(),
    val footprints: List<FootprintInstance> = emptyList(),
    val tracks: List<TrackSegment> = emptyList(),
    val arcs: List<TrackArc> = emptyList(),
    val vias: List<Via> = emptyList(),
    val zones: List<CopperZone> = emptyList(),
    val teardrops: List<TeardropFillet> = emptyList(),
    val texts: List<PcbText> = emptyList(),
    val rules: PcbRuleSet = PcbRuleSet(),
    val drcMarkers: List<DrcMarker> = emptyList()
)

data class ProjectDocument(
    val projectId: String,
    val projectName: String,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val schematic: SchematicDocument = SchematicDocument(),
    val pcb: PcbDocument = PcbDocument()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 3
    }
}
