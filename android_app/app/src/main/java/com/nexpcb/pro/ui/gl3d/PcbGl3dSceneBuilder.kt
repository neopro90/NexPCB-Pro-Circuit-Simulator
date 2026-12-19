package com.nexpcb.pro.ui.gl3d

import androidx.compose.ui.graphics.Color
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.ui.util.ResistorColorCode
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class LabelAnchor3d(
    val text: String,
    val xMm: Float,
    val yMm: Float,
    val zMm: Float,
    val isSmdMarking: Boolean = false,
    val isExact3dModel: Boolean = false
)

data class BuiltPcbScene3d(
    val mesh: PbrMesh3d,
    val labels: List<LabelAnchor3d>,
    val centerXMm: Float,
    val centerYMm: Float,
    val boardWMm: Float,
    val boardHMm: Float,
    val customModelCount: Int
)

/**
 * Converts a canonical PcbDocument (Long nm) into an OpenGL ES 3.0 PBR triangle mesh
 * (Cook-Torrance metallic/roughness attributes per vertex) + synchronized 3D label anchors.
 * Loads real manufacturer .glb / .gltf / .obj / .stl meshes via Model3dLoader whenever attached!
 */
object PcbGl3dSceneBuilder {

    fun buildScene(
        pcb: PcbDocument,
        solderMaskColor: Color,
        showBodies: Boolean
    ): BuiltPcbScene3d {
        val bounds = pcb.boardOutline.boundsNm()
        val bMinX = UnitsNm.toMm(bounds.minXNm).toFloat()
        val bMaxX = UnitsNm.toMm(bounds.maxXNm).toFloat()
        val bMinY = UnitsNm.toMm(bounds.minYNm).toFloat()
        val bMaxY = UnitsNm.toMm(bounds.maxYNm).toFloat()
        val boardW = max(10f, bMaxX - bMinX)
        val boardH = max(10f, bMaxY - bMinY)
        val cx = (bMinX + bMaxX) * 0.5f
        val cy = (bMinY + bMaxY) * 0.5f
        val thickness = max(0.8f, UnitsNm.toMm(pcb.layerStack.boardThicknessNm).toFloat())

        val mb = MeshBuilder(initialCapacityFloats = 65536)
        val labels = ArrayList<LabelAnchor3d>()
        var custom3dLoaded = 0

        // 1. FR-4 Core + Top & Bottom Solder Mask Layers
        val coreInset = 0.04f
        mb.addBox(bMinX, bMaxX, bMinY, bMaxY, -thickness + coreInset, -coreInset, 0.64f, 0.50f, 0.28f, 1f, metallic = 0.05f, roughness = 0.72f)
        mb.addBox(bMinX, bMaxX, bMinY, bMaxY, -coreInset, 0.0f, solderMaskColor.red, solderMaskColor.green, solderMaskColor.blue, 1f, metallic = 0.10f, roughness = 0.36f)
        mb.addBox(bMinX, bMaxX, bMinY, bMaxY, -thickness, -thickness + coreInset, solderMaskColor.red * 0.9f, solderMaskColor.green * 0.9f, solderMaskColor.blue * 0.9f, 1f, metallic = 0.10f, roughness = 0.38f)

        // Gold Edge.Cuts rim bezel
        val rimW = 0.28f
        mb.addBox(bMinX, bMaxX, bMinY, bMinY + rimW, -thickness, 0.03f, 0.92f, 0.75f, 0.18f, 1f, metallic = 0.85f, roughness = 0.25f)
        mb.addBox(bMinX, bMaxX, bMaxY - rimW, bMaxY, -thickness, 0.03f, 0.92f, 0.75f, 0.18f, 1f, metallic = 0.85f, roughness = 0.25f)
        mb.addBox(bMinX, bMinX + rimW, bMinY, bMaxY, -thickness, 0.03f, 0.92f, 0.75f, 0.18f, 1f, metallic = 0.85f, roughness = 0.25f)
        mb.addBox(bMaxX - rimW, bMaxX, bMinY, bMaxY, -thickness, 0.03f, 0.92f, 0.75f, 0.18f, 1f, metallic = 0.85f, roughness = 0.25f)

        // 2. Copper Zones (B.Cu / F.Cu Anti-EMI Shielding Planes — Solid solder-mask-tinted copper or 45° Hatched Copper Grid)
        pcb.zones.forEach { zone ->
            if (zone.outlineVerticesNm.size >= 3) {
                val zxMin = zone.outlineVerticesNm.minOf { UnitsNm.toMm(it.xNm).toFloat() }
                val zxMax = zone.outlineVerticesNm.maxOf { UnitsNm.toMm(it.xNm).toFloat() }
                val zyMin = zone.outlineVerticesNm.minOf { UnitsNm.toMm(it.yNm).toFloat() }
                val zyMax = zone.outlineVerticesNm.maxOf { UnitsNm.toMm(it.yNm).toFloat() }
                val isTop = zone.layer == LayerId.F_CU
                val z0 = if (isTop) 0.004f else -thickness - 0.024f
                val z1 = if (isTop) 0.024f else -thickness - 0.004f
                // Realistic PCB look: copper underneath solder mask shows a rich metallic sheen blended with solder mask
                val mr = (solderMaskColor.red * 0.52f + (if (isTop) 0.44f else 0.16f)).coerceIn(0f, 1f)
                val mg = (solderMaskColor.green * 0.58f + (if (isTop) 0.34f else 0.36f)).coerceIn(0f, 1f)
                val mbCol = (solderMaskColor.blue * 0.55f + (if (isTop) 0.12f else 0.44f)).coerceIn(0f, 1f)

                if (zone.fillStyle == ZoneFillStyle.HATCHED) {
                    val pitchMm = max(1.2f, UnitsNm.toMm(zone.hatchPitchNm).toFloat())
                    val barW = max(0.24f, UnitsNm.toMm(zone.minThicknessNm).toFloat())
                    // Perimeter shield rail
                    addExtrudedSegment3d(mb, zxMin, zyMin, zxMax, zyMin, barW, z0, z1, mr, mg, mbCol, metallic = 0.80f, roughness = 0.28f)
                    addExtrudedSegment3d(mb, zxMax, zyMin, zxMax, zyMax, barW, z0, z1, mr, mg, mbCol, metallic = 0.80f, roughness = 0.28f)
                    addExtrudedSegment3d(mb, zxMax, zyMax, zxMin, zyMax, barW, z0, z1, mr, mg, mbCol, metallic = 0.80f, roughness = 0.28f)
                    addExtrudedSegment3d(mb, zxMin, zyMax, zxMin, zyMin, barW, z0, z1, mr, mg, mbCol, metallic = 0.80f, roughness = 0.28f)
                    // 45° cross-hatched EMI mesh strips (capped count to keep GPU vertex budget light)
                    val spanW = zxMax - zxMin
                    val spanH = zyMax - zyMin
                    val step = max(pitchMm, (spanW + spanH) / 36f)
                    var d = -spanH
                    while (d <= spanW) {
                        val x1 = (zxMin + d).coerceIn(zxMin, zxMax)
                        val y1 = zyMin + (x1 - (zxMin + d))
                        val x2 = (zxMin + d + spanH).coerceIn(zxMin, zxMax)
                        val y2 = zyMin + (x2 - (zxMin + d))
                        if (kotlin.math.hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()) > 0.3) {
                            addExtrudedSegment3d(mb, x1, y1, x2, y2, barW, z0, z1, mr, mg, mbCol, metallic = 0.80f, roughness = 0.28f)
                        }
                        d += step
                    }
                    var s = 0f
                    while (s <= spanW + spanH) {
                        val x1 = (zxMin + s).coerceIn(zxMin, zxMax)
                        val y1 = zyMin + (s - (x1 - zxMin))
                        val x2 = (zxMin + s - spanH).coerceIn(zxMin, zxMax)
                        val y2 = zyMin + (s - (x2 - zxMin))
                        if (kotlin.math.hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()) > 0.3) {
                            addExtrudedSegment3d(mb, x1, y1, x2, y2, barW, z0, z1, mr, mg, mbCol, metallic = 0.80f, roughness = 0.28f)
                        }
                        s += step
                    }
                } else {
                    mb.addBox(zxMin, zxMax, zyMin, zyMax, z0, z1, mr, mg, mbCol, 1f, metallic = 0.65f, roughness = 0.30f)
                    // Subtle border highlight around pour edge so edge clearance inset is visibly crisp
                    val br = if (isTop) 0.88f else 0.24f
                    val bg = if (isTop) 0.58f else 0.72f
                    val bb = if (isTop) 0.18f else 0.92f
                    addExtrudedSegment3d(mb, zxMin, zyMin, zxMax, zyMin, 0.22f, z0, z1 + 0.004f, br, bg, bb, metallic = 0.85f, roughness = 0.24f)
                    addExtrudedSegment3d(mb, zxMax, zyMin, zxMax, zyMax, 0.22f, z0, z1 + 0.004f, br, bg, bb, metallic = 0.85f, roughness = 0.24f)
                    addExtrudedSegment3d(mb, zxMax, zyMax, zxMin, zyMax, 0.22f, z0, z1 + 0.004f, br, bg, bb, metallic = 0.85f, roughness = 0.24f)
                    addExtrudedSegment3d(mb, zxMin, zyMax, zxMin, zyMin, 0.22f, z0, z1 + 0.004f, br, bg, bb, metallic = 0.85f, roughness = 0.24f)
                }
            }
        }

        // 3. 3D Extruded Copper Tracks (F.Cu gleaming copper-gold, B.Cu bottom copper)
        pcb.tracks.forEach { tr ->
            val x1 = UnitsNm.toMm(tr.startXNm).toFloat()
            val y1 = UnitsNm.toMm(tr.startYNm).toFloat()
            val x2 = UnitsNm.toMm(tr.endXNm).toFloat()
            val y2 = UnitsNm.toMm(tr.endYNm).toFloat()
            val w = max(0.22f, UnitsNm.toMm(tr.widthNm).toFloat())
            val isTop = tr.layer == LayerId.F_CU
            val z0 = if (isTop) 0.005f else -thickness - 0.075f
            val z1 = if (isTop) 0.075f else -thickness - 0.005f
            val isPower = w >= 0.90f
            val r = if (isTop) (if (isPower) 0.96f else 0.88f) else 0.22f
            val g = if (isTop) (if (isPower) 0.68f else 0.50f) else 0.65f
            val b = if (isTop) (if (isPower) 0.18f else 0.14f) else 0.92f
            addExtrudedSegment3d(mb, x1, y1, x2, y2, w, z0, z1, r, g, b, metallic = 0.92f, roughness = 0.22f)
        }

        // 4. 3D Extruded Pad Teardrop Fillets!
        pcb.teardrops.forEach { td ->
            if (td.verticesNm.size >= 3) {
                val isTop = td.layer == LayerId.F_CU
                val zTop = if (isTop) 0.076f else -thickness - 0.076f
                val r = if (isTop) 0.94f else 0.22f
                val g = if (isTop) 0.64f else 0.65f
                val b = if (isTop) 0.16f else 0.92f
                val v0 = td.verticesNm[0]
                for (i in 1 until td.verticesNm.size - 1) {
                    val v1 = td.verticesNm[i]
                    val v2 = td.verticesNm[i + 1]
                    mb.addTriangleAutoNormal(
                        UnitsNm.toMm(v0.xNm).toFloat(), UnitsNm.toMm(v0.yNm).toFloat(), zTop,
                        UnitsNm.toMm(v1.xNm).toFloat(), UnitsNm.toMm(v1.yNm).toFloat(), zTop,
                        UnitsNm.toMm(v2.xNm).toFloat(), UnitsNm.toMm(v2.yNm).toFloat(), zTop,
                        r, g, b, 1f, metallic = 0.93f, roughness = 0.20f
                    )
                }
            }
        }

        // 5. Vias (ENIG gold annular barrel)
        pcb.vias.forEach { v ->
            val vx = UnitsNm.toMm(v.xNm).toFloat()
            val vy = UnitsNm.toMm(v.yNm).toFloat()
            val rad = max(0.32f, UnitsNm.toMm(v.diameterNm).toFloat() * 0.5f)
            addVerticalCylinder(mb, vx, vy, rad, -thickness - 0.08f, 0.09f, 0.95f, 0.78f, 0.22f, metallic = 0.94f, roughness = 0.18f, segs = 12)
            val dr = max(0.14f, UnitsNm.toMm(v.drillNm).toFloat() * 0.5f)
            addVerticalCylinder(mb, vx, vy, dr, -thickness - 0.09f, 0.095f, 0.06f, 0.08f, 0.11f, metallic = 0.1f, roughness = 0.8f, segs = 10)
        }

        // 6. Pads, Silkscreen & 3D Component Packages (Procedural PBR + Imported .glb/.gltf/.obj/.stl!)
        pcb.footprints.forEach { fp ->
            val def = FootprintLibrary.findById(fp.footprintId) ?: return@forEach
            val mirror = fp.side == BoardSide.BOTTOM
            val signZ = if (mirror) -1f else 1f
            val surfZ = if (mirror) -thickness else 0f
            val fpX = UnitsNm.toMm(fp.xNm).toFloat()
            val fpY = UnitsNm.toMm(fp.yNm).toFloat()
            val pads = fp.resolvePads(def)

            // Silkscreen strips
            val zSilk = surfZ + signZ * 0.025f
            def.silkLines.forEach { sl ->
                val p1 = UnitsNm.transformRelative(sl.x1Nm, sl.y1Nm, fp.rotationDeciDeg, mirror)
                val p2 = UnitsNm.transformRelative(sl.x2Nm, sl.y2Nm, fp.rotationDeciDeg, mirror)
                addExtrudedSegment3d(
                    mb,
                    fpX + UnitsNm.toMm(p1.xNm).toFloat(), fpY + UnitsNm.toMm(p1.yNm).toFloat(),
                    fpX + UnitsNm.toMm(p2.xNm).toFloat(), fpY + UnitsNm.toMm(p2.yNm).toFloat(),
                    0.14f, min(surfZ, zSilk), max(surfZ, zSilk),
                    0.95f, 0.97f, 0.99f, metallic = 0.05f, roughness = 0.65f
                )
            }

            // Pads (ENIG Gold / HASL Silver)
            pads.forEach { pad ->
                val px = UnitsNm.toMm(pad.worldXNm).toFloat()
                val py = UnitsNm.toMm(pad.worldYNm).toFloat()
                val sx = max(0.28f, UnitsNm.toMm(pad.sizeXNm).toFloat())
                val sy = max(0.28f, UnitsNm.toMm(pad.sizeYNm).toFloat())
                if (pad.type == PadType.SMD) {
                    val z0 = if (mirror) -thickness - 0.085f else 0.005f
                    val z1 = if (mirror) -thickness - 0.005f else 0.085f
                    mb.addBox(px - sx * 0.5f, px + sx * 0.5f, py - sy * 0.5f, py + sy * 0.5f, z0, z1, 0.90f, 0.88f, 0.82f, 1f, metallic = 0.94f, roughness = 0.18f)
                } else {
                    addVerticalCylinder(mb, px, py, sx * 0.5f, -thickness - 0.08f, 0.085f, 0.96f, 0.78f, 0.20f, metallic = 0.94f, roughness = 0.18f, segs = 12)
                    if (pad.drillNm > 0L && !showBodies) {
                        val dr = UnitsNm.toMm(pad.drillNm).toFloat() * 0.5f
                        addVerticalCylinder(mb, px, py, dr, -thickness - 0.09f, 0.09f, 0.05f, 0.07f, 0.10f, metallic = 0.1f, roughness = 0.8f, segs = 10)
                    } else if (pad.type == PadType.THT && showBodies) {
                        // THT protruding lead tail underneath PCB
                        addVerticalCylinder(mb, px, py, 0.28f, -thickness - 1.15f, -thickness, 0.82f, 0.85f, 0.90f, metallic = 0.90f, roughness = 0.22f, segs = 8)
                    }
                }
            }

            if (!showBodies) return@forEach

            // Check if an explicit manufacturer 3D model (.glb / .gltf / .obj / .stl) is attached!
            val customPath = fp.custom3dModelPath ?: def.custom3dModelPath
            val importedMesh = customPath?.let { Model3dLoader.loadFromFile(File(it)) }
            if (importedMesh != null) {
                custom3dLoaded++
                appendTransformedMesh(
                    mb = mb,
                    src = importedMesh,
                    targetX = fpX,
                    targetY = fpY,
                    surfZ = surfZ + signZ * 0.08f,
                    signZ = signZ,
                    rotationDeciDeg = fp.rotationDeciDeg,
                    fitFootprintBox = fp.courtyardBoxNm(def)
                )
                labels.add(
                    LabelAnchor3d(
                        text = "${fp.refDes} [${importedMesh.formatName}]",
                        xMm = fpX,
                        yMm = fpY,
                        zMm = surfZ + signZ * (importedMesh.sizeZ + 1.0f),
                        isExact3dModel = true
                    )
                )
                return@forEach
            }

            // Procedural PBR 3D Component Packages
            val id = fp.footprintId
            val zLabel = buildProceduralPackagePbr(mb, labels, fp, def, pads, fpX, fpY, surfZ + signZ * 0.08f, signZ)
            val tag = if (def.hasExact3dModel) fp.refDes else "${fp.refDes} (generic model)"
            labels.add(LabelAnchor3d(tag, fpX, fpY, zLabel + signZ * 0.85f))
        }

        val builtMesh = mb.build("PCB_SCENE") ?: PbrMesh3d(FloatArray(36), 1, 0f, 1f, 0f, 1f, 0f, 1f, "EMPTY")
        return BuiltPcbScene3d(
            mesh = builtMesh,
            labels = labels,
            centerXMm = cx,
            centerYMm = cy,
            boardWMm = boardW,
            boardHMm = boardH,
            customModelCount = custom3dLoaded
        )
    }

    private fun appendTransformedMesh(
        mb: MeshBuilder,
        src: PbrMesh3d,
        targetX: Float,
        targetY: Float,
        surfZ: Float,
        signZ: Float,
        rotationDeciDeg: Int,
        fitFootprintBox: BoxNm
    ) {
        val midX = (src.minX + src.maxX) * 0.5f
        val midY = (src.minY + src.maxY) * 0.5f
        val baseZ = src.minZ

        // Auto-fit if imported CAD model was exported in metres (size < 0.1) or huge units (> 60mm)
        val fpMaxMm = max(UnitsNm.toMm(fitFootprintBox.widthNm), UnitsNm.toMm(fitFootprintBox.heightNm)).toFloat() * 0.88f
        val srcMaxSpan = max(src.sizeX, src.sizeY)
        val scale = when {
            srcMaxSpan < 0.08f -> 1000f // Metres -> Millimetres (standard glTF 2.0 unit!)
            srcMaxSpan > fpMaxMm * 2.2f -> fpMaxMm / srcMaxSpan
            else -> 1f
        }

        val rad = Math.toRadians((rotationDeciDeg / 10.0)).toFloat()
        val c = cos(rad)
        val s = sin(rad)
        val vd = src.vertexData
        var i = 0
        while (i + 11 < vd.size) {
            val lx = (vd[i] - midX) * scale
            val ly = (vd[i + 1] - midY) * scale
            val lz = (vd[i + 2] - baseZ) * scale * signZ

            val rx = lx * c - ly * s + targetX
            val ry = lx * s + ly * c + targetY
            val rz = surfZ + lz

            val nx = vd[i + 3] * c - vd[i + 4] * s
            val ny = vd[i + 3] * s + vd[i + 4] * c
            val nz = vd[i + 5] * signZ

            mb.pushVertex(rx, ry, rz, nx, ny, nz, vd[i + 6], vd[i + 7], vd[i + 8], vd[i + 9], vd[i + 10], vd[i + 11])
            i += 12
        }
    }

    private fun buildProceduralPackagePbr(
        mb: MeshBuilder,
        labels: MutableList<LabelAnchor3d>,
        fp: FootprintInstance,
        def: FootprintDefinition,
        pads: List<ResolvedPad>,
        fpX: Float,
        fpY: Float,
        surfZ: Float,
        signZ: Float
    ): Float {
        val id = fp.footprintId

        fun addThtPinWithFillet(px: Float, py: Float, zTop: Float) {
            // Shiny conical solder meniscus
            addVerticalCone(mb, px, py, 0.55f, 0.22f, surfZ, surfZ + signZ * 0.55f, 0.86f, 0.89f, 0.93f, metallic = 0.92f, roughness = 0.18f)
            // Tinned vertical lead shaft
            addVerticalCylinder(mb, px, py, 0.24f, min(surfZ, zTop), max(surfZ, zTop), 0.90f, 0.93f, 0.96f, metallic = 0.94f, roughness = 0.16f, segs = 8)
        }

        fun addSmdGullWing(px: Float, py: Float, edgeX: Float, edgeY: Float, zShoulder: Float, widthMm: Float = 0.30f) {
            val kx = px + (edgeX - px) * 0.45f
            val ky = py + (edgeY - py) * 0.45f
            addExtrudedSegment3d(mb, px, py, kx, ky, widthMm, min(surfZ, surfZ + signZ * 0.14f), max(surfZ, surfZ + signZ * 0.14f), 0.91f, 0.94f, 0.97f, metallic = 0.95f, roughness = 0.16f)
            addBoxSafe(mb, kx - widthMm * 0.5f, kx + widthMm * 0.5f, ky - widthMm * 0.5f, ky + widthMm * 0.5f, surfZ + signZ * 0.10f, zShoulder, 0.91f, 0.94f, 0.97f, metallic = 0.95f, roughness = 0.16f)
            addExtrudedSegment3d(mb, kx, ky, edgeX, edgeY, widthMm, min(zShoulder - signZ * 0.10f, zShoulder), max(zShoulder - signZ * 0.10f, zShoulder), 0.91f, 0.94f, 0.97f, metallic = 0.95f, roughness = 0.16f)
        }

        return when {
            // 0. 1-Layer THT Wire Jumper Link (JUMPER_THT_P7.62mm): gleaming silver staple arch!
            id == "JUMPER_THT_P7.62mm" && pads.size == 2 -> {
                val p1x = UnitsNm.toMm(pads[0].worldXNm).toFloat(); val p1y = UnitsNm.toMm(pads[0].worldYNm).toFloat()
                val p2x = UnitsNm.toMm(pads[1].worldXNm).toFloat(); val p2y = UnitsNm.toMm(pads[1].worldYNm).toFloat()
                val zArch = surfZ + signZ * 1.65f
                addThtPinWithFillet(p1x, p1y, zArch)
                addThtPinWithFillet(p2x, p2y, zArch)
                addHorizontalCylinder(mb, p1x, p1y, p2x, p2y, zArch, 0.34f, 0.34f, 0.92f, 0.95f, 0.98f, metallic = 0.96f, roughness = 0.14f)
                zArch + signZ * 0.35f
            }

            // 1. Lifelike Dog-Bone Axial Resistor (with 4 PBR IEC 60062 Color Bands + Metallic Gold Band!) or DO-41 Diode
            (id == "RES_AXIAL_0400" || id == "DO-41") && pads.size == 2 -> {
                val p1x = UnitsNm.toMm(pads[0].worldXNm).toFloat(); val p1y = UnitsNm.toMm(pads[0].worldYNm).toFloat()
                val p2x = UnitsNm.toMm(pads[1].worldXNm).toFloat(); val p2y = UnitsNm.toMm(pads[1].worldYNm).toFloat()
                val dx = p2x - p1x; val dy = p2y - p1y
                val span = max(2.0f, hypot(dx, dy))
                val ux = dx / span; val uy = dy / span
                val zAxis = surfZ + signZ * 1.85f

                addThtPinWithFillet(p1x, p1y, zAxis)
                addThtPinWithFillet(p2x, p2y, zAxis)
                addHorizontalCylinder(mb, p1x, p1y, p2x, p2y, zAxis, 0.25f, 0.25f, 0.90f, 0.93f, 0.96f, metallic = 0.94f, roughness = 0.16f)

                val halfB = min(2.85f, span * 0.32f)
                fun ptX(s: Float) = fpX + ux * s
                fun ptY(s: Float) = fpY + uy * s

                val isRes = id == "RES_AXIAL_0400" && (fp.refDes.startsWith("R", true) || fp.refDes.startsWith("RJ", true))
                if (isRes) {
                    val rBulb = 1.12f
                    val rWaist = 0.90f
                    val br = 0.89f; val bg = 0.77f; val bb = 0.58f
                    // Contoured dog-bone 7-slice lathed ceramic body
                    val knots = floatArrayOf(-halfB, -halfB * 0.85f, -halfB * 0.52f, -halfB * 0.35f, halfB * 0.35f, halfB * 0.52f, halfB * 0.85f, halfB)
                    val radii = floatArrayOf(rBulb * 0.55f, rBulb, rBulb, rWaist, rWaist, rBulb, rBulb, rBulb * 0.55f)
                    for (k in 0 until knots.size - 1) {
                        addHorizontalCylinder(mb, ptX(knots[k]), ptY(knots[k]), ptX(knots[k + 1]), ptY(knots[k + 1]), zAxis, radii[k], radii[k + 1], br, bg, bb, metallic = 0.08f, roughness = 0.42f)
                    }

                    // 4 Raised IEC 60062 Color Rings (or 1 central Black ring for 0Ω!)
                    val bands = ResistorColorCode.decode4Bands(fp.value)
                    val bPos = floatArrayOf(-halfB * 0.68f, -halfB * 0.24f, halfB * 0.10f, halfB * 0.64f)
                    val bw = halfB * 0.10f
                    for (bi in 0..3) {
                        val c = bands[bi]
                        if (c.alpha < 0.1f) continue
                        val rb = (if (bi == 0 || bi == 3) rBulb else rWaist) + 0.045f
                        val isMetallicBand = (bi == 3) // Gold tolerance ring gleams metallically under PBR!
                        addHorizontalCylinder(
                            mb, ptX(bPos[bi] - bw), ptY(bPos[bi] - bw), ptX(bPos[bi] + bw), ptY(bPos[bi] + bw),
                            zAxis, rb, rb, c.red, c.green, c.blue,
                            metallic = if (isMetallicBand) 0.90f else 0.10f,
                            roughness = if (isMetallicBand) 0.20f else 0.36f
                        )
                    }
                    zAxis + signZ * 1.20f
                } else {
                    addHorizontalCylinder(mb, ptX(-halfB), ptY(-halfB), ptX(halfB), ptY(halfB), zAxis, 1.02f, 1.02f, 0.12f, 0.15f, 0.20f, metallic = 0.12f, roughness = 0.48f)
                    if (id == "DO-41") {
                        addHorizontalCylinder(mb, ptX(halfB * 0.42f), ptY(halfB * 0.42f), ptX(halfB * 0.74f), ptY(halfB * 0.74f), zAxis, 1.06f, 1.06f, 0.90f, 0.92f, 0.95f, metallic = 0.85f, roughness = 0.22f)
                    }
                    zAxis + signZ * 1.15f
                }
            }

            // 2. SMD Chips (0402..2512, LED_SMD_0805, SOD-123, SMA, IND_SMD)
            (id.startsWith("SMD_") || id.startsWith("IPC_SMD_") || id in setOf("LED_SMD_0805", "SOD-123", "SMA_DO214AC", "IND_SMD_CD54")) && pads.size == 2 -> {
                val p1x = UnitsNm.toMm(pads[0].worldXNm).toFloat(); val p1y = UnitsNm.toMm(pads[0].worldYNm).toFloat()
                val p2x = UnitsNm.toMm(pads[1].worldXNm).toFloat(); val p2y = UnitsNm.toMm(pads[1].worldYNm).toFloat()
                val isHoriz = abs(p2x - p1x) >= abs(p2y - p1y)
                val hChip = max(0.40f, UnitsNm.toMm(def.bodyHeightNm).toFloat())
                val zTop = surfZ + signZ * hChip
                val span = max(0.8f, hypot(p2x - p1x, p2y - p1y))
                val halfLen = span * 0.48f
                val halfWid = max(0.28f, min(UnitsNm.toMm(pads[0].sizeXNm).toFloat(), UnitsNm.toMm(pads[0].sizeYNm).toFloat()) * 0.48f)
                val hx = if (isHoriz) halfLen else halfWid
                val hy = if (isHoriz) halfWid else halfLen
                val cap = 0.24f

                if (isHoriz) {
                    addBoxSafe(mb, fpX - hx, fpX - hx * (1f - cap * 2f), fpY - hy, fpY + hy, surfZ, zTop, 0.92f, 0.94f, 0.97f, metallic = 0.94f, roughness = 0.16f)
                    addBoxSafe(mb, fpX + hx * (1f - cap * 2f), fpX + hx, fpY - hy, fpY + hy, surfZ, zTop, 0.92f, 0.94f, 0.97f, metallic = 0.94f, roughness = 0.16f)
                } else {
                    addBoxSafe(mb, fpX - hx, fpX + hx, fpY - hy, fpY - hy * (1f - cap * 2f), surfZ, zTop, 0.92f, 0.94f, 0.97f, metallic = 0.94f, roughness = 0.16f)
                    addBoxSafe(mb, fpX - hx, fpX + hx, fpY + hy * (1f - cap * 2f), fpY + hy, surfZ, zTop, 0.92f, 0.94f, 0.97f, metallic = 0.94f, roughness = 0.16f)
                }

                val isSmdRes = (fp.refDes.startsWith("R", true) || fp.refDes.startsWith("RJ", true)) && (id.startsWith("SMD_") || id.startsWith("IPC_SMD_"))
                val isSmdCap = fp.refDes.startsWith("C", true) && (id.startsWith("SMD_") || id.startsWith("IPC_SMD_"))
                val isSmdLed = id == "LED_SMD_0805"
                val (cr, cg, cb) = when {
                    isSmdRes -> Triple(0.08f, 0.10f, 0.14f)
                    isSmdCap -> Triple(0.76f, 0.55f, 0.34f)
                    isSmdLed && fp.value.contains("Red", true) -> Triple(0.92f, 0.18f, 0.18f)
                    isSmdLed -> Triple(0.14f, 0.82f, 0.38f)
                    else -> Triple(0.14f, 0.17f, 0.22f)
                }
                val cx0 = if (isHoriz) fpX - hx * (1f - cap * 2f) else fpX - hx
                val cx1 = if (isHoriz) fpX + hx * (1f - cap * 2f) else fpX + hx
                val cy0 = if (isHoriz) fpY - hy else fpY - hy * (1f - cap * 2f)
                val cy1 = if (isHoriz) fpY + hy else fpY + hy * (1f - cap * 2f)
                addBoxSafe(mb, cx0, cx1, cy0, cy1, surfZ, zTop, cr, cg, cb, metallic = 0.12f, roughness = 0.38f)

                if (isSmdRes) {
                    labels.add(LabelAnchor3d(ResistorColorCode.encodeSmd3Digit(fp.value), fpX, fpY, zTop + signZ * 0.06f, isSmdMarking = true))
                }
                zTop
            }

            // 3. SMD QFN / LQFP / SOIC / TSSOP / SOT / DPAK
            FootprintLibrary.isSmdFootprint(id) && id != "CAP_SMD_D6.3" -> {
                val bodyH = max(0.80f, UnitsNm.toMm(def.bodyHeightNm).toFloat())
                val zBot = surfZ + signZ * (if (def.isExposedPadPackage) 0.04f else 0.14f)
                val zTop = surfZ + signZ * bodyH
                val zShoulder = surfZ + signZ * (bodyH * 0.52f)
                val cBox = fp.courtyardBoxNm(def)
                val isQfn = def.isExposedPadPackage && (id.contains("QFN", true) || id.contains("DFN", true))
                val insetX = if (isQfn) 0.45f else min(1.85f, UnitsNm.toMm(cBox.widthNm).toFloat() * 0.22f)
                val insetY = if (isQfn) 0.45f else min(1.85f, UnitsNm.toMm(cBox.heightNm).toFloat() * 0.22f)
                val minX = UnitsNm.toMm(cBox.minXNm).toFloat() + insetX
                val maxX = max(minX + 1.0f, UnitsNm.toMm(cBox.maxXNm).toFloat() - insetX)
                val minY = UnitsNm.toMm(cBox.minYNm).toFloat() + insetY
                val maxY = max(minY + 1.0f, UnitsNm.toMm(cBox.maxYNm).toFloat() - insetY)

                if (!isQfn) {
                    val gw = if (pads.size >= 32) 0.18f else 0.28f
                    pads.forEach { pad ->
                        val px = UnitsNm.toMm(pad.worldXNm).toFloat()
                        val py = UnitsNm.toMm(pad.worldYNm).toFloat()
                        // Skip central thermal pad for gull-wing legs
                        if (abs(px - fpX) < 0.2f && abs(py - fpY) < 0.2f && pads.size > 4) return@forEach
                        addSmdGullWing(px, py, px.coerceIn(minX, maxX), py.coerceIn(minY, maxY), zShoulder, gw)
                    }
                }
                addBoxSafe(mb, minX, maxX, minY, maxY, zBot, zTop, 0.13f, 0.15f, 0.19f, metallic = 0.14f, roughness = 0.46f)
                // Gold/Yellow Pin-1 laser dot
                addVerticalCylinder(mb, minX + 0.55f, minY + 0.55f, 0.24f, min(zTop, zTop + signZ * 0.04f), max(zTop, zTop + signZ * 0.04f), 0.98f, 0.82f, 0.15f, metallic = 0.85f, roughness = 0.22f, segs = 8)
                zTop
            }

            // 4. SMD V-Chip Electrolytic Capacitor (CAP_SMD_D6.3)
            id == "CAP_SMD_D6.3" -> {
                val zBase = surfZ + signZ * 0.75f
                val zCan = surfZ + signZ * 4.8f
                addBoxSafe(mb, fpX - 2.4f, fpX + 2.4f, fpY - 2.4f, fpY + 2.4f, surfZ, zBase, 0.12f, 0.14f, 0.18f, metallic = 0.10f, roughness = 0.55f)
                addVerticalCylinder(mb, fpX, fpY, 2.25f, min(zBase, zCan), max(zBase, zCan), 0.85f, 0.88f, 0.93f, metallic = 0.90f, roughness = 0.20f, segs = 16)
                zCan
            }

            // 5. THT TO-92-3 Transistor
            id == "TO-92-3" -> {
                val zStandoff = surfZ + signZ * 1.5f
                val zTop = surfZ + signZ * 4.7f
                pads.forEach { pad ->
                    addThtPinWithFillet(UnitsNm.toMm(pad.worldXNm).toFloat(), UnitsNm.toMm(pad.worldYNm).toFloat(), zStandoff + signZ * 0.3f)
                }
                addVerticalCylinder(mb, fpX, fpY, 1.85f, min(zStandoff, zTop), max(zStandoff, zTop), 0.14f, 0.17f, 0.22f, metallic = 0.15f, roughness = 0.45f, segs = 14)
                zTop
            }

            // 6. THT TO-220-3 Power MOSFET / Regulator (Brushed aluminum heatsink tab + black epoxy case)
            id == "TO-220-3" -> {
                val zStandoff = surfZ + signZ * 2.1f
                val zEpoxy = surfZ + signZ * 7.0f
                val zTab = surfZ + signZ * 10.0f
                pads.forEach { pad ->
                    addThtPinWithFillet(UnitsNm.toMm(pad.worldXNm).toFloat(), UnitsNm.toMm(pad.worldYNm).toFloat(), zStandoff + signZ * 0.4f)
                }
                val cBox = fp.courtyardBoxNm(def)
                val minX = UnitsNm.toMm(cBox.minXNm).toFloat() + 0.6f
                val maxX = UnitsNm.toMm(cBox.maxXNm).toFloat() - 0.6f
                val minY = UnitsNm.toMm(cBox.minYNm).toFloat() + 0.6f
                val maxY = UnitsNm.toMm(cBox.maxYNm).toFloat() - 0.6f
                val tabD = max(0.7f, (maxY - minY) * 0.24f)
                addBoxSafe(mb, minX + 0.2f, maxX - 0.2f, minY, minY + tabD, zStandoff, zTab, 0.86f, 0.90f, 0.94f, metallic = 0.92f, roughness = 0.18f)
                addBoxSafe(mb, minX, maxX, minY + tabD, maxY, zStandoff, zEpoxy, 0.15f, 0.18f, 0.23f, metallic = 0.14f, roughness = 0.48f)
                zTab
            }

            // 7. THT Radial Cap / Inductor / LED
            id in setOf("CAP_RAD_D8mm_P3.5mm", "IND_RAD_D10mm_P5mm", "LED_THT_5mm", "LED_RGB_5mm_4P", "CAP_DISC_P5mm") -> {
                val zStandoff = surfZ + signZ * 1.1f
                val bodyH = max(2.8f, UnitsNm.toMm(def.bodyHeightNm).toFloat() * 0.68f)
                val zTop = zStandoff + signZ * bodyH
                pads.forEach { pad ->
                    addThtPinWithFillet(UnitsNm.toMm(pad.worldXNm).toFloat(), UnitsNm.toMm(pad.worldYNm).toFloat(), zStandoff + signZ * 0.3f)
                }
                val isLed = id.startsWith("LED")
                val isCap = id.startsWith("CAP_RAD")
                val rad = when {
                    isLed -> 2.1f
                    id == "CAP_DISC_P5mm" -> 1.9f
                    isCap -> 2.75f
                    else -> 3.4f
                }
                val (r, g, b) = when {
                    isLed && (fp.value.contains("Red", true) || fp.refDes == "LED1") -> Triple(0.90f, 0.16f, 0.16f)
                    isLed -> Triple(0.12f, 0.78f, 0.36f)
                    id == "CAP_DISC_P5mm" -> Triple(0.85f, 0.52f, 0.10f)
                    isCap -> Triple(0.12f, 0.26f, 0.62f)
                    else -> Triple(0.20f, 0.24f, 0.30f)
                }
                addVerticalCylinder(mb, fpX, fpY, rad, min(zStandoff, zTop), max(zStandoff, zTop), r, g, b, metallic = if (isCap) 0.25f else 0.10f, roughness = if (isLed) 0.18f else 0.40f, segs = 16)
                if (isCap) {
                    // Brushed aluminum top K-vent cap
                    addVerticalCylinder(mb, fpX, fpY, rad * 0.88f, min(zTop, zTop + signZ * 0.08f), max(zTop, zTop + signZ * 0.08f), 0.88f, 0.91f, 0.95f, metallic = 0.92f, roughness = 0.18f, segs = 16)
                }
                zTop
            }

            // 8. THT DIP ICs, Headers, Transformers, Relays & Modules
            else -> {
                val isHdr = id.startsWith("HDR_")
                val zStandoff = surfZ + signZ * (if (isHdr) 0.7f else 1.4f)
                val bodyH = if (isHdr) 2.2f else max(2.2f, UnitsNm.toMm(def.bodyHeightNm).toFloat() * 0.68f)
                val zTop = zStandoff + signZ * bodyH
                pads.forEach { pad ->
                    val px = UnitsNm.toMm(pad.worldXNm).toFloat(); val py = UnitsNm.toMm(pad.worldYNm).toFloat()
                    addThtPinWithFillet(px, py, zStandoff + signZ * 0.5f)
                    if (isHdr) {
                        addVerticalCylinder(mb, px, py, 0.30f, min(zTop, zTop + signZ * 3.8f), max(zTop, zTop + signZ * 3.8f), 0.96f, 0.78f, 0.18f, metallic = 0.95f, roughness = 0.15f, segs = 6)
                    }
                }
                val cBox = fp.courtyardBoxNm(def)
                val inX = if (id.startsWith("DIP-")) UnitsNm.toMm(cBox.widthNm).toFloat() * 0.22f else 0.65f
                val inY = 0.65f
                val minX = UnitsNm.toMm(cBox.minXNm).toFloat() + inX
                val maxX = max(minX + 0.9f, UnitsNm.toMm(cBox.maxXNm).toFloat() - inX)
                val minY = UnitsNm.toMm(cBox.minYNm).toFloat() + inY
                val maxY = max(minY + 0.9f, UnitsNm.toMm(cBox.maxYNm).toFloat() - inY)
                addBoxSafe(mb, minX, maxX, minY, maxY, zStandoff, zTop, 0.15f, 0.18f, 0.23f, metallic = 0.14f, roughness = 0.48f)
                if (isHdr) zTop + signZ * 3.9f else zTop
            }
        }
    }

    private fun addBoxSafe(
        mb: MeshBuilder,
        x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float,
        r: Float, g: Float, b: Float, metallic: Float, roughness: Float
    ) {
        mb.addBox(min(x0, x1), max(x0, x1), min(y0, y1), max(y0, y1), min(z0, z1), max(z0, z1), r, g, b, 1f, metallic, roughness)
    }

    private fun addExtrudedSegment3d(
        mb: MeshBuilder,
        x1: Float, y1: Float, x2: Float, y2: Float,
        width: Float, zMin: Float, zMax: Float,
        r: Float, g: Float, b: Float, metallic: Float, roughness: Float
    ) {
        val dx = x2 - x1; val dy = y2 - y1
        val len = hypot(dx, dy)
        if (len < 1e-4f) return
        val hw = width * 0.5f
        val ux = (dx / len) * hw * 0.4f
        val uy = (dy / len) * hw * 0.4f
        val nx = (-dy / len) * hw
        val ny = (dx / len) * hw

        val ax = x1 - ux; val ay = y1 - uy
        val bx = x2 + ux; val by = y2 + uy

        val p0x = ax + nx; val p0y = ay + ny
        val p1x = bx + nx; val p1y = by + ny
        val p2x = bx - nx; val p2y = by - ny
        val p3x = ax - nx; val p3y = ay - ny

        // Top & Bottom faces
        mb.addQuadAutoNormal(p0x, p0y, zMax, p3x, p3y, zMax, p2x, p2y, zMax, p1x, p1y, zMax, r, g, b, 1f, metallic, roughness)
        mb.addQuadAutoNormal(p0x, p0y, zMin, p1x, p1y, zMin, p2x, p2y, zMin, p3x, p3y, zMin, r, g, b, 1f, metallic, roughness)
        // Side walls
        mb.addQuadAutoNormal(p0x, p0y, zMin, p0x, p0y, zMax, p1x, p1y, zMax, p1x, p1y, zMin, r, g, b, 1f, metallic, roughness)
        mb.addQuadAutoNormal(p2x, p2y, zMin, p2x, p2y, zMax, p3x, p3y, zMax, p3x, p3y, zMin, r, g, b, 1f, metallic, roughness)
    }

    private fun addVerticalCylinder(
        mb: MeshBuilder,
        cx: Float, cy: Float, radius: Float,
        zMin: Float, zMax: Float,
        r: Float, g: Float, b: Float, metallic: Float, roughness: Float,
        segs: Int = 12
    ) {
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i) / segs
            val a1 = (2.0 * PI * (i + 1)) / segs
            val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
            val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()
            val x0 = cx + c0 * radius; val y0 = cy + s0 * radius
            val x1 = cx + c1 * radius; val y1 = cy + s1 * radius

            // Smooth cylinder wall with radial normals
            mb.addTriangleWithVertexNormals(
                x0, y0, zMin, c0, s0, 0f,
                x1, y1, zMin, c1, s1, 0f,
                x1, y1, zMax, c1, s1, 0f,
                r, g, b, 1f, metallic, roughness
            )
            mb.addTriangleWithVertexNormals(
                x0, y0, zMin, c0, s0, 0f,
                x1, y1, zMax, c1, s1, 0f,
                x0, y0, zMax, c0, s0, 0f,
                r, g, b, 1f, metallic, roughness
            )
            // Top & bottom caps
            mb.addTriangleWithVertexNormals(cx, cy, zMax, 0f, 0f, 1f, x0, y0, zMax, 0f, 0f, 1f, x1, y1, zMax, 0f, 0f, 1f, r, g, b, 1f, metallic, roughness)
            mb.addTriangleWithVertexNormals(cx, cy, zMin, 0f, 0f, -1f, x1, y1, zMin, 0f, 0f, -1f, x0, y0, zMin, 0f, 0f, -1f, r, g, b, 1f, metallic, roughness)
        }
    }

    private fun addVerticalCone(
        mb: MeshBuilder,
        cx: Float, cy: Float, rBot: Float, rTop: Float,
        zBot: Float, zTop: Float,
        r: Float, g: Float, b: Float, metallic: Float, roughness: Float,
        segs: Int = 10
    ) {
        val zMin = min(zBot, zTop)
        val zMax = max(zBot, zTop)
        val rb = if (zBot <= zTop) rBot else rTop
        val rt = if (zBot <= zTop) rTop else rBot
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i) / segs
            val a1 = (2.0 * PI * (i + 1)) / segs
            val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
            val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()
            mb.addQuadAutoNormal(
                cx + c0 * rb, cy + s0 * rb, zMin,
                cx + c1 * rb, cy + s1 * rb, zMin,
                cx + c1 * rt, cy + s1 * rt, zMax,
                cx + c0 * rt, cy + s0 * rt, zMax,
                r, g, b, 1f, metallic, roughness
            )
        }
    }

    private fun addHorizontalCylinder(
        mb: MeshBuilder,
        x0: Float, y0: Float, x1: Float, y1: Float, zCenter: Float,
        r0: Float, r1: Float,
        r: Float, g: Float, b: Float, metallic: Float, roughness: Float,
        segs: Int = 12
    ) {
        val dx = x1 - x0; val dy = y1 - y0
        val len = hypot(dx, dy)
        if (len < 1e-4f) return
        val nx = -dy / len
        val ny = dx / len
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i) / segs
            val a1 = (2.0 * PI * (i + 1)) / segs
            val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
            val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()

            val vx0 = x0 + nx * (c0 * r0); val vy0 = y0 + ny * (c0 * r0); val vz0 = zCenter + s0 * r0
            val vx1 = x1 + nx * (c0 * r1); val vy1 = y1 + ny * (c0 * r1); val vz1 = zCenter + s0 * r1
            val vx2 = x1 + nx * (c1 * r1); val vy2 = y1 + ny * (c1 * r1); val vz2 = zCenter + s1 * r1
            val vx3 = x0 + nx * (c1 * r0); val vy3 = y0 + ny * (c1 * r0); val vz3 = zCenter + s1 * r0

            val n0x = nx * c0; val n0y = ny * c0; val n0z = s0
            val n1x = nx * c1; val n1y = ny * c1; val n1z = s1

            mb.addTriangleWithVertexNormals(vx0, vy0, vz0, n0x, n0y, n0z, vx1, vy1, vz1, n0x, n0y, n0z, vx2, vy2, vz2, n1x, n1y, n1z, r, g, b, 1f, metallic, roughness)
            mb.addTriangleWithVertexNormals(vx0, vy0, vz0, n0x, n0y, n0z, vx2, vy2, vz2, n1x, n1y, n1z, vx3, vy3, vz3, n1x, n1y, n1z, r, g, b, 1f, metallic, roughness)
        }
    }
}
