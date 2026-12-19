package com.nexpcb.pro.data

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.model.CircuitState
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.WireConnection
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.math.roundToLong

/**
 * Versioned JSON repository (schemaVersion = 3) with lossless Long-nm PCB storage
 * and safe migration from legacy v1/v2 CircuitState projects.
 */
object ProjectRepository {

    // Conversion scale between legacy schematic canvas units and integer micrometres (1 px = 100 um = 0.1 mm)
    const val UM_PER_SCHEMATIC_UNIT = 100L

    fun stableIdFromName(projectName: String): String {
        val md = MessageDigest.getInstance("SHA-256")
            .digest(projectName.toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it) }
        val ascii = projectName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24)
        return "${ascii}_$md"
    }

    fun fromLegacyCircuitState(
        state: CircuitState,
        existingPcb: PcbDocument = PcbDocument()
    ): ProjectDocument {
        val symbols = state.components.map { comp ->
            val props = buildMap {
                put("supplyMode", comp.supplyMode)
                put("voltageStr", comp.voltageStr)
                put("currentLimitStr", comp.currentLimitStr)
                put("frequencyStr", comp.frequencyStr)
                if (comp.gndNet.isNotBlank()) put("gndNet", comp.gndNet)
                if (!comp.productionPartId.isNullOrBlank()) put("productionPartId", comp.productionPartId)
            }
            SymbolInstance(
                id = comp.id,
                refDes = comp.id,
                typeId = comp.def.typeId,
                value = comp.value,
                footprintId = comp.footprintId,
                xUm = (comp.x.toDouble() * UM_PER_SCHEMATIC_UNIT).roundToLong(),
                yUm = (comp.y.toDouble() * UM_PER_SCHEMATIC_UNIT).roundToLong(),
                rotationDeciDeg = ((comp.rotation % 360) + 360) % 360 * 10,
                mirrored = comp.isFlipped,
                properties = props
            )
        }

        val wires = state.wires.map { w ->
            SchematicWire(
                id = w.id,
                fromSymbolId = w.fromCompId,
                fromPinId = w.fromPinId,
                toSymbolId = w.toCompId,
                toPinId = w.toPinId,
                netLabel = w.netName.takeIf { it.isNotBlank() && it != "NET" && !it.startsWith("NET_") }
            )
        }

        val powerPorts = state.components.mapNotNull { comp ->
            when (comp.def.typeId) {
                "GND" -> PowerPort("PP_${comp.id}", comp.groundNodeName, comp.id, "1")
                "VCC" -> PowerPort("PP_${comp.id}", "VCC_${comp.voltageStr.trim()}", comp.id, "1")
                else -> null
            }
        }

        val schematic = SchematicDocument(
            sheetMetadata = SheetMetadata(title = state.projectName),
            symbols = symbols,
            wires = wires,
            powerPorts = powerPorts
        )

        return ProjectDocument(
            projectId = stableIdFromName(state.projectName),
            projectName = state.projectName,
            schemaVersion = ProjectDocument.CURRENT_SCHEMA_VERSION,
            schematic = schematic,
            pcb = existingPcb
        )
    }

    fun toLegacyCircuitState(doc: ProjectDocument): CircuitState {
        val comps = doc.schematic.symbols.map { sym ->
            val def = ComponentLibrary.findDefinition(sym.typeId)
            ComponentInstance(
                id = sym.id,
                def = def,
                x = (sym.xUm.toDouble() / UM_PER_SCHEMATIC_UNIT).toFloat(),
                y = (sym.yUm.toDouble() / UM_PER_SCHEMATIC_UNIT).toFloat(),
                rotation = ((sym.rotationDeciDeg / 10) % 360 + 360) % 360,
                isFlipped = sym.mirrored,
                value = sym.value,
                supplyMode = sym.properties["supplyMode"] ?: if (def.typeId == "VAC") "AC" else "DC",
                voltageStr = sym.properties["voltageStr"] ?: "12V",
                currentLimitStr = sym.properties["currentLimitStr"] ?: "2A",
                frequencyStr = sym.properties["frequencyStr"] ?: "50Hz",
                gndNet = sym.properties["gndNet"] ?: "",
                footprintId = sym.footprintId,
                productionPartId = sym.properties["productionPartId"]
            )
        }
        val wires = doc.schematic.wires.map { w ->
            WireConnection(
                id = w.id,
                fromCompId = w.fromSymbolId,
                toCompId = w.toSymbolId,
                netName = w.netLabel ?: "NET",
                fromPinId = w.fromPinId,
                toPinId = w.toPinId
            )
        }
        return CircuitState(
            projectName = doc.projectName,
            components = comps,
            wires = wires
        )
    }

    fun serializeToJson(doc: ProjectDocument): String {
        val root = JSONObject()
        root.put("schemaVersion", doc.schemaVersion)
        root.put("projectId", doc.projectId)
        root.put("projectName", doc.projectName)
        root.put("createdAtEpochMs", doc.createdAtEpochMs)
        root.put("updatedAtEpochMs", doc.updatedAtEpochMs)

        // Schematic
        val schObj = JSONObject()
        val metaObj = JSONObject().apply {
            put("title", doc.schematic.sheetMetadata.title)
            put("revision", doc.schematic.sheetMetadata.revision)
            put("author", doc.schematic.sheetMetadata.author)
            put("pageSize", doc.schematic.sheetMetadata.pageSize)
        }
        schObj.put("sheetMetadata", metaObj)

        val symArr = JSONArray()
        doc.schematic.symbols.forEach { s ->
            val o = JSONObject()
            o.put("id", s.id)
            o.put("refDes", s.refDes)
            o.put("typeId", s.typeId)
            o.put("value", s.value)
            if (s.footprintId != null) o.put("footprintId", s.footprintId) else o.put("footprintId", JSONObject.NULL)
            o.put("xUm", s.xUm)
            o.put("yUm", s.yUm)
            o.put("rotationDeciDeg", s.rotationDeciDeg)
            o.put("mirrored", s.mirrored)
            val propsObj = JSONObject()
            s.properties.forEach { (k, v) -> propsObj.put(k, v) }
            o.put("properties", propsObj)
            symArr.put(o)
        }
        schObj.put("symbols", symArr)

        val wireArr = JSONArray()
        doc.schematic.wires.forEach { w ->
            val o = JSONObject()
            o.put("id", w.id)
            o.put("fromSymbolId", w.fromSymbolId)
            o.put("fromPinId", w.fromPinId)
            o.put("toSymbolId", w.toSymbolId)
            o.put("toPinId", w.toPinId)
            if (w.netLabel != null) o.put("netLabel", w.netLabel)
            wireArr.put(o)
        }
        schObj.put("wires", wireArr)

        val juncArr = JSONArray()
        doc.schematic.junctions.forEach { j ->
            juncArr.put(JSONObject().apply {
                put("id", j.id); put("xUm", j.xUm); put("yUm", j.yUm); put("netName", j.netName)
            })
        }
        schObj.put("junctions", juncArr)

        val nlArr = JSONArray()
        doc.schematic.netLabels.forEach { nl ->
            nlArr.put(JSONObject().apply {
                put("id", nl.id); put("name", nl.name); put("xUm", nl.xUm); put("yUm", nl.yUm)
                if (nl.attachedSymbolId != null) put("attachedSymbolId", nl.attachedSymbolId)
                if (nl.attachedPinId != null) put("attachedPinId", nl.attachedPinId)
            })
        }
        schObj.put("netLabels", nlArr)

        val ppArr = JSONArray()
        doc.schematic.powerPorts.forEach { pp ->
            ppArr.put(JSONObject().apply {
                put("id", pp.id); put("railName", pp.railName); put("symbolId", pp.symbolId); put("pinId", pp.pinId)
            })
        }
        schObj.put("powerPorts", ppArr)
        root.put("schematic", schObj)

        // PCB
        val pcbObj = JSONObject()
        pcbObj.put("initialized", doc.pcb.initialized)
        pcbObj.put("boardThicknessNm", doc.pcb.layerStack.boardThicknessNm)

        // Board Outline
        val outArr = JSONArray()
        doc.pcb.boardOutline.primitives.forEach { prim ->
            when (prim) {
                is OutlinePrimitive.Line -> outArr.put(JSONObject().apply {
                    put("kind", "LINE")
                    put("id", prim.id)
                    put("startXNm", prim.startXNm)
                    put("startYNm", prim.startYNm)
                    put("endXNm", prim.endXNm)
                    put("endYNm", prim.endYNm)
                    put("isCutout", prim.isCutout)
                })
                is OutlinePrimitive.Arc -> outArr.put(JSONObject().apply {
                    put("kind", "ARC")
                    put("id", prim.id)
                    put("centerXNm", prim.centerXNm)
                    put("centerYNm", prim.centerYNm)
                    put("radiusNm", prim.radiusNm)
                    put("startAngleDeciDeg", prim.startAngleDeciDeg)
                    put("sweepAngleDeciDeg", prim.sweepAngleDeciDeg)
                    put("isCutout", prim.isCutout)
                })
            }
        }
        pcbObj.put("boardOutline", outArr)

        // Footprints
        val fpArr = JSONArray()
        doc.pcb.footprints.forEach { fp ->
            val padNetsObj = JSONObject()
            fp.padNets.forEach { (pad, net) -> padNetsObj.put(pad, net) }
            fpArr.put(JSONObject().apply {
                put("id", fp.id)
                if (fp.symbolId != null) put("symbolId", fp.symbolId)
                put("refDes", fp.refDes)
                put("value", fp.value)
                put("footprintId", fp.footprintId)
                put("xNm", fp.xNm)
                put("yNm", fp.yNm)
                put("rotationDeciDeg", fp.rotationDeciDeg)
                put("side", fp.side.name)
                put("padNets", padNetsObj)
                put("isOrphanedFromSchematic", fp.isOrphanedFromSchematic)
                put("isAutoJumper0R", fp.isAutoJumper0R)
                if (fp.custom3dModelPath != null) put("custom3dModelPath", fp.custom3dModelPath)
            })
        }
        pcbObj.put("footprints", fpArr)

        // Tracks
        val trArr = JSONArray()
        doc.pcb.tracks.forEach { tr ->
            trArr.put(JSONObject().apply {
                put("id", tr.id)
                put("netName", tr.netName)
                put("layer", tr.layer.name)
                put("startXNm", tr.startXNm)
                put("startYNm", tr.startYNm)
                put("endXNm", tr.endXNm)
                put("endYNm", tr.endYNm)
                put("widthNm", tr.widthNm)
                put("hasNetConflict", tr.hasNetConflict)
            })
        }
        pcbObj.put("tracks", trArr)

        // Arcs
        val arcArr = JSONArray()
        doc.pcb.arcs.forEach { a ->
            arcArr.put(JSONObject().apply {
                put("id", a.id)
                put("netName", a.netName)
                put("layer", a.layer.name)
                put("centerXNm", a.centerXNm)
                put("centerYNm", a.centerYNm)
                put("radiusNm", a.radiusNm)
                put("startAngleDeciDeg", a.startAngleDeciDeg)
                put("sweepAngleDeciDeg", a.sweepAngleDeciDeg)
                put("widthNm", a.widthNm)
            })
        }
        pcbObj.put("arcs", arcArr)

        // Vias
        val viaArr = JSONArray()
        doc.pcb.vias.forEach { v ->
            viaArr.put(JSONObject().apply {
                put("id", v.id)
                put("netName", v.netName)
                put("xNm", v.xNm)
                put("yNm", v.yNm)
                put("diameterNm", v.diameterNm)
                put("drillNm", v.drillNm)
                put("startLayer", v.startLayer.name)
                put("endLayer", v.endLayer.name)
                put("hasNetConflict", v.hasNetConflict)
            })
        }
        pcbObj.put("vias", viaArr)

        // Zones
        val zoneArr = JSONArray()
        doc.pcb.zones.forEach { z ->
            val verts = JSONArray()
            z.outlineVerticesNm.forEach { pt ->
                verts.put(JSONObject().apply { put("xNm", pt.xNm); put("yNm", pt.yNm) })
            }
            zoneArr.put(JSONObject().apply {
                put("id", z.id)
                put("netName", z.netName)
                put("layer", z.layer.name)
                put("vertices", verts)
                put("clearanceNm", z.clearanceNm)
                put("minThicknessNm", z.minThicknessNm)
                put("fillStyle", z.fillStyle.name)
                put("hatchPitchNm", z.hatchPitchNm)
                put("thermalSpokeWidthNm", z.thermalSpokeWidthNm)
                put("thermalGapNm", z.thermalGapNm)
            })
        }
        pcbObj.put("zones", zoneArr)

        // Teardrops
        val tdArr = JSONArray()
        doc.pcb.teardrops.forEach { td ->
            val verts = JSONArray()
            td.verticesNm.forEach { pt ->
                verts.put(JSONObject().apply { put("xNm", pt.xNm); put("yNm", pt.yNm) })
            }
            tdArr.put(JSONObject().apply {
                put("id", td.id)
                put("netName", td.netName)
                put("layer", td.layer.name)
                put("padXNm", td.padXNm)
                put("padYNm", td.padYNm)
                put("vertices", verts)
            })
        }
        pcbObj.put("teardrops", tdArr)

        // Texts
        val txtArr = JSONArray()
        doc.pcb.texts.forEach { t ->
            txtArr.put(JSONObject().apply {
                put("id", t.id)
                put("text", t.text)
                put("layer", t.layer.name)
                put("xNm", t.xNm)
                put("yNm", t.yNm)
                put("heightNm", t.heightNm)
                put("strokeWidthNm", t.strokeWidthNm)
                put("rotationDeciDeg", t.rotationDeciDeg)
            })
        }
        pcbObj.put("texts", txtArr)

        // Rules
        val rulesObj = JSONObject().apply {
            put("minClearanceNm", doc.pcb.rules.minClearanceNm)
            put("minTrackWidthNm", doc.pcb.rules.minTrackWidthNm)
            put("minViaDiameterNm", doc.pcb.rules.minViaDiameterNm)
            put("minViaDrillNm", doc.pcb.rules.minViaDrillNm)
            put("minAnnularRingNm", doc.pcb.rules.minAnnularRingNm)
            put("minEdgeClearanceNm", doc.pcb.rules.minEdgeClearanceNm)
            put("silkToPadClearanceNm", doc.pcb.rules.silkToPadClearanceNm)
        }
        pcbObj.put("rules", rulesObj)

        root.put("pcb", pcbObj)
        return root.toString(2)
    }

    fun deserializeFromJson(jsonText: String): ProjectDocument {
        val root = JSONObject(jsonText)
        val schemaVersion = root.optInt("schemaVersion", root.optInt("version", 1))
        if (schemaVersion < 3 || !root.has("schematic")) {
            return migrateLegacyJson(root)
        }

        val projectId = root.optString("projectId", stableIdFromName(root.optString("projectName", "Untitled")))
        val projectName = root.optString("projectName", "Untitled")
        val createdAt = root.optLong("createdAtEpochMs", 0L)
        val updatedAt = root.optLong("updatedAtEpochMs", 0L)

        // Schematic
        val schObj = root.getJSONObject("schematic")
        val metaJson = schObj.optJSONObject("sheetMetadata")
        val sheetMeta = SheetMetadata(
            title = metaJson?.optString("title", projectName) ?: projectName,
            revision = metaJson?.optString("revision", "1.0") ?: "1.0",
            author = metaJson?.optString("author", "NexPCB Pro User") ?: "NexPCB Pro User",
            pageSize = metaJson?.optString("pageSize", "A4") ?: "A4"
        )

        val symbols = mutableListOf<SymbolInstance>()
        val symArr = schObj.optJSONArray("symbols") ?: JSONArray()
        for (i in 0 until symArr.length()) {
            val o = symArr.getJSONObject(i)
            val typeId = o.getString("typeId")
            val fpId = if (o.isNull("footprintId") || !o.has("footprintId")) {
                if (o.has("footprintId")) null else FootprintLibrary.defaultFootprintForType(typeId)
            } else {
                o.getString("footprintId").takeIf { it.isNotBlank() }
            }
            val propsMap = linkedMapOf<String, String>()
            o.optJSONObject("properties")?.let { po ->
                val keys = po.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    propsMap[k] = po.optString(k, "")
                }
            }
            symbols.add(
                SymbolInstance(
                    id = o.getString("id"),
                    refDes = o.optString("refDes", o.getString("id")),
                    typeId = typeId,
                    value = o.optString("value", ""),
                    footprintId = fpId,
                    xUm = o.getLong("xUm"),
                    yUm = o.getLong("yUm"),
                    rotationDeciDeg = o.optInt("rotationDeciDeg", 0),
                    mirrored = o.optBoolean("mirrored", false),
                    properties = propsMap
                )
            )
        }

        val wires = mutableListOf<SchematicWire>()
        val wireArr = schObj.optJSONArray("wires") ?: JSONArray()
        for (i in 0 until wireArr.length()) {
            val o = wireArr.getJSONObject(i)
            wires.add(
                SchematicWire(
                    id = o.getString("id"),
                    fromSymbolId = o.getString("fromSymbolId"),
                    fromPinId = o.getString("fromPinId"),
                    toSymbolId = o.getString("toSymbolId"),
                    toPinId = o.getString("toPinId"),
                    netLabel = o.optString("netLabel", "").takeIf { it.isNotBlank() }
                )
            )
        }

        val junctions = mutableListOf<Junction>()
        val juncArr = schObj.optJSONArray("junctions") ?: JSONArray()
        for (i in 0 until juncArr.length()) {
            val o = juncArr.getJSONObject(i)
            junctions.add(Junction(o.getString("id"), o.getLong("xUm"), o.getLong("yUm"), o.optString("netName", "")))
        }

        val netLabels = mutableListOf<NetLabel>()
        val nlArr = schObj.optJSONArray("netLabels") ?: JSONArray()
        for (i in 0 until nlArr.length()) {
            val o = nlArr.getJSONObject(i)
            netLabels.add(
                NetLabel(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    xUm = o.getLong("xUm"),
                    yUm = o.getLong("yUm"),
                    attachedSymbolId = o.optString("attachedSymbolId", "").takeIf { it.isNotBlank() },
                    attachedPinId = o.optString("attachedPinId", "").takeIf { it.isNotBlank() }
                )
            )
        }

        val powerPorts = mutableListOf<PowerPort>()
        val ppArr = schObj.optJSONArray("powerPorts") ?: JSONArray()
        for (i in 0 until ppArr.length()) {
            val o = ppArr.getJSONObject(i)
            powerPorts.add(PowerPort(o.getString("id"), o.getString("railName"), o.getString("symbolId"), o.getString("pinId")))
        }

        val schematic = SchematicDocument(
            sheetMetadata = sheetMeta,
            symbols = symbols,
            wires = wires,
            junctions = junctions,
            netLabels = netLabels,
            powerPorts = powerPorts
        )

        // PCB
        val pcbObj = root.optJSONObject("pcb")
        val pcb = if (pcbObj == null) {
            PcbDocument()
        } else {
            val prims = mutableListOf<OutlinePrimitive>()
            val outArr = pcbObj.optJSONArray("boardOutline") ?: JSONArray()
            for (i in 0 until outArr.length()) {
                val o = outArr.getJSONObject(i)
                when (o.optString("kind", "LINE")) {
                    "ARC" -> prims.add(
                        OutlinePrimitive.Arc(
                            id = o.getString("id"),
                            centerXNm = o.getLong("centerXNm"),
                            centerYNm = o.getLong("centerYNm"),
                            radiusNm = o.getLong("radiusNm"),
                            startAngleDeciDeg = o.getInt("startAngleDeciDeg"),
                            sweepAngleDeciDeg = o.getInt("sweepAngleDeciDeg"),
                            isCutout = o.optBoolean("isCutout", false)
                        )
                    )
                    else -> prims.add(
                        OutlinePrimitive.Line(
                            id = o.getString("id"),
                            startXNm = o.getLong("startXNm"),
                            startYNm = o.getLong("startYNm"),
                            endXNm = o.getLong("endXNm"),
                            endYNm = o.getLong("endYNm"),
                            isCutout = o.optBoolean("isCutout", false)
                        )
                    )
                }
            }

            val fps = mutableListOf<FootprintInstance>()
            val fpArr = pcbObj.optJSONArray("footprints") ?: JSONArray()
            for (i in 0 until fpArr.length()) {
                val o = fpArr.getJSONObject(i)
                val padNets = linkedMapOf<String, String>()
                o.optJSONObject("padNets")?.let { pno ->
                    val keys = pno.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        padNets[k] = pno.optString(k, "")
                    }
                }
                fps.add(
                    FootprintInstance(
                        id = o.getString("id"),
                        symbolId = o.optString("symbolId", "").takeIf { it.isNotBlank() },
                        refDes = o.getString("refDes"),
                        value = o.optString("value", ""),
                        footprintId = o.getString("footprintId"),
                        xNm = o.getLong("xNm"),
                        yNm = o.getLong("yNm"),
                        rotationDeciDeg = o.optInt("rotationDeciDeg", 0),
                        side = if (o.optString("side", "TOP") == "BOTTOM") BoardSide.BOTTOM else BoardSide.TOP,
                        padNets = padNets,
                        isOrphanedFromSchematic = o.optBoolean("isOrphanedFromSchematic", false),
                        isAutoJumper0R = o.optBoolean("isAutoJumper0R", false),
                        custom3dModelPath = o.optString("custom3dModelPath", "").takeIf { it.isNotBlank() }
                    )
                )
            }

            val tracks = mutableListOf<TrackSegment>()
            val trArr = pcbObj.optJSONArray("tracks") ?: JSONArray()
            for (i in 0 until trArr.length()) {
                val o = trArr.getJSONObject(i)
                tracks.add(
                    TrackSegment(
                        id = o.getString("id"),
                        netName = o.optString("netName", ""),
                        layer = LayerId.fromName(o.optString("layer", "F_CU")),
                        startXNm = o.getLong("startXNm"),
                        startYNm = o.getLong("startYNm"),
                        endXNm = o.getLong("endXNm"),
                        endYNm = o.getLong("endYNm"),
                        widthNm = o.getLong("widthNm"),
                        hasNetConflict = o.optBoolean("hasNetConflict", false)
                    )
                )
            }

            val arcs = mutableListOf<TrackArc>()
            val arcArr = pcbObj.optJSONArray("arcs") ?: JSONArray()
            for (i in 0 until arcArr.length()) {
                val o = arcArr.getJSONObject(i)
                arcs.add(
                    TrackArc(
                        id = o.getString("id"),
                        netName = o.optString("netName", ""),
                        layer = LayerId.fromName(o.optString("layer", "F_CU")),
                        centerXNm = o.getLong("centerXNm"),
                        centerYNm = o.getLong("centerYNm"),
                        radiusNm = o.getLong("radiusNm"),
                        startAngleDeciDeg = o.getInt("startAngleDeciDeg"),
                        sweepAngleDeciDeg = o.getInt("sweepAngleDeciDeg"),
                        widthNm = o.getLong("widthNm")
                    )
                )
            }

            val vias = mutableListOf<Via>()
            val viaArr = pcbObj.optJSONArray("vias") ?: JSONArray()
            for (i in 0 until viaArr.length()) {
                val o = viaArr.getJSONObject(i)
                vias.add(
                    Via(
                        id = o.getString("id"),
                        netName = o.optString("netName", ""),
                        xNm = o.getLong("xNm"),
                        yNm = o.getLong("yNm"),
                        diameterNm = o.getLong("diameterNm"),
                        drillNm = o.getLong("drillNm"),
                        startLayer = LayerId.fromName(o.optString("startLayer", "F_CU")),
                        endLayer = LayerId.fromName(o.optString("endLayer", "B_CU")),
                        hasNetConflict = o.optBoolean("hasNetConflict", false)
                    )
                )
            }

            val zones = mutableListOf<CopperZone>()
            val zoneArr = pcbObj.optJSONArray("zones") ?: JSONArray()
            for (i in 0 until zoneArr.length()) {
                val o = zoneArr.getJSONObject(i)
                val verts = mutableListOf<PointNm>()
                val vArr = o.optJSONArray("vertices") ?: JSONArray()
                for (j in 0 until vArr.length()) {
                    val vo = vArr.getJSONObject(j)
                    verts.add(PointNm(vo.getLong("xNm"), vo.getLong("yNm")))
                }
                val fillStyle = runCatching {
                    ZoneFillStyle.valueOf(o.optString("fillStyle", ZoneFillStyle.SOLID.name))
                }.getOrDefault(ZoneFillStyle.SOLID)
                zones.add(
                    CopperZone(
                        id = o.getString("id"),
                        netName = o.optString("netName", ""),
                        layer = LayerId.fromName(o.optString("layer", "F_CU")),
                        outlineVerticesNm = verts,
                        clearanceNm = o.optLong("clearanceNm", UnitsNm.mm(0.32)),
                        minThicknessNm = o.optLong("minThicknessNm", UnitsNm.mm(0.25)),
                        fillStyle = fillStyle,
                        hatchPitchNm = o.optLong("hatchPitchNm", UnitsNm.mm(1.35)),
                        thermalSpokeWidthNm = o.optLong("thermalSpokeWidthNm", UnitsNm.mm(0.45)),
                        thermalGapNm = o.optLong("thermalGapNm", UnitsNm.mm(0.32))
                    )
                )
            }

            val texts = mutableListOf<PcbText>()
            val txtArr = pcbObj.optJSONArray("texts") ?: JSONArray()
            for (i in 0 until txtArr.length()) {
                val o = txtArr.getJSONObject(i)
                texts.add(
                    PcbText(
                        id = o.getString("id"),
                        text = o.getString("text"),
                        layer = LayerId.fromName(o.optString("layer", "F_SILKS")),
                        xNm = o.getLong("xNm"),
                        yNm = o.getLong("yNm"),
                        heightNm = o.optLong("heightNm", UnitsNm.mm(1.2)),
                        strokeWidthNm = o.optLong("strokeWidthNm", UnitsNm.mm(0.15)),
                        rotationDeciDeg = o.optInt("rotationDeciDeg", 0)
                    )
                )
            }

            val ro = pcbObj.optJSONObject("rules")
            val rules = if (ro == null) PcbRuleSet() else PcbRuleSet(
                minClearanceNm = ro.optLong("minClearanceNm", UnitsNm.mm(0.20)),
                minTrackWidthNm = ro.optLong("minTrackWidthNm", UnitsNm.mm(0.20)),
                minViaDiameterNm = ro.optLong("minViaDiameterNm", UnitsNm.mm(0.60)),
                minViaDrillNm = ro.optLong("minViaDrillNm", UnitsNm.mm(0.30)),
                minAnnularRingNm = ro.optLong("minAnnularRingNm", UnitsNm.mm(0.125)),
                minEdgeClearanceNm = ro.optLong("minEdgeClearanceNm", UnitsNm.mm(0.30)),
                silkToPadClearanceNm = ro.optLong("silkToPadClearanceNm", UnitsNm.mm(0.10))
            )

            val teardrops = mutableListOf<TeardropFillet>()
            val tdArr = pcbObj.optJSONArray("teardrops") ?: JSONArray()
            for (i in 0 until tdArr.length()) {
                val o = tdArr.getJSONObject(i)
                val verts = mutableListOf<PointNm>()
                val vArr = o.optJSONArray("vertices") ?: JSONArray()
                for (j in 0 until vArr.length()) {
                    val vo = vArr.getJSONObject(j)
                    verts.add(PointNm(vo.getLong("xNm"), vo.getLong("yNm")))
                }
                teardrops.add(
                    TeardropFillet(
                        id = o.getString("id"),
                        netName = o.optString("netName", ""),
                        layer = LayerId.fromName(o.optString("layer", "F_CU")),
                        padXNm = o.optLong("padXNm", 0L),
                        padYNm = o.optLong("padYNm", 0L),
                        verticesNm = verts
                    )
                )
            }

            PcbDocument(
                initialized = pcbObj.optBoolean("initialized", fps.isNotEmpty()),
                boardOutline = if (prims.isEmpty()) BoardOutline.rectangle() else BoardOutline(prims),
                layerStack = LayerStack(boardThicknessNm = pcbObj.optLong("boardThicknessNm", UnitsNm.mm(1.6))),
                footprints = fps,
                tracks = tracks,
                arcs = arcs,
                vias = vias,
                zones = zones,
                teardrops = teardrops,
                texts = texts,
                rules = rules
            )
        }

        return ProjectDocument(
            projectId = projectId,
            projectName = projectName,
            schemaVersion = ProjectDocument.CURRENT_SCHEMA_VERSION,
            createdAtEpochMs = createdAt,
            updatedAtEpochMs = updatedAt,
            schematic = schematic,
            pcb = pcb
        )
    }

    private fun migrateLegacyJson(root: JSONObject): ProjectDocument {
        val projectName = root.optString("projectName", "Migrated Project")
        val comps = mutableListOf<ComponentInstance>()
        val compsArr = root.optJSONArray("components") ?: JSONArray()
        for (i in 0 until compsArr.length()) {
            val o = compsArr.getJSONObject(i)
            val def = ComponentLibrary.findDefinition(o.getString("typeId"))
            comps.add(
                ComponentInstance(
                    id = o.getString("id"),
                    def = def,
                    x = o.optDouble("x", 200.0).toFloat(),
                    y = o.optDouble("y", 200.0).toFloat(),
                    rotation = o.optInt("rotation", 0),
                    isFlipped = o.optBoolean("isFlipped", false),
                    value = o.optString("value", def.defaultValue),
                    supplyMode = o.optString("supplyMode", "DC"),
                    voltageStr = o.optString("voltageStr", "12V"),
                    currentLimitStr = o.optString("currentLimitStr", "2A"),
                    frequencyStr = o.optString("frequencyStr", "50Hz"),
                    gndNet = o.optString("gndNet", ""),
                    footprintId = o.optString("footprintId", "").takeIf { it.isNotBlank() } ?: def.defaultFootprintId,
                    productionPartId = o.optString("productionPartId", "").takeIf { it.isNotBlank() }
                )
            )
        }
        val wires = mutableListOf<WireConnection>()
        val wiresArr = root.optJSONArray("wires") ?: JSONArray()
        for (i in 0 until wiresArr.length()) {
            val o = wiresArr.getJSONObject(i)
            wires.add(
                WireConnection(
                    id = o.getString("id"),
                    fromCompId = o.getString("fromCompId"),
                    toCompId = o.getString("toCompId"),
                    netName = o.optString("netName", "NET"),
                    fromPinId = o.optString("fromPinId", ""),
                    toPinId = o.optString("toPinId", "")
                )
            )
        }
        return fromLegacyCircuitState(CircuitState(projectName, comps, wires))
    }

    data class SavedProjectMeta(
        val projectId: String,
        val projectName: String,
        val componentCount: Int,
        val wireCount: Int,
        val updatedAtEpochMs: Long,
        val summary: String,
        val file: File
    )

    private val fileLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    private fun lockFor(file: File): Any =
        fileLocks.computeIfAbsent(file.absolutePath) { Any() }

    /**
     * Ghi file nguyên tử (write .tmp -> fsync -> backup .bak -> atomic rename) để không bao giờ hỏng file khi mất điện/force-stop.
     */
    fun atomicWriteUtf8(target: File, content: String): Boolean {
        synchronized(lockFor(target)) {
            return try {
                val parent = target.parentFile
                if (parent != null && !parent.exists()) parent.mkdirs()
                val tmp = File(parent, "${target.name}.tmp")
                val bak = File(parent, "${target.name}.bak")
                java.io.FileOutputStream(tmp).use { fos ->
                    fos.write(content.toByteArray(Charsets.UTF_8))
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }
                if (target.exists() && target.length() > 0L) {
                    runCatching { target.copyTo(bak, overwrite = true) }
                }
                val moved = runCatching {
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE
                    )
                    true
                }.getOrElse {
                    runCatching {
                        java.nio.file.Files.move(
                            tmp.toPath(),
                            target.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING
                        )
                        true
                    }.getOrElse {
                        if (target.exists()) target.delete()
                        tmp.renameTo(target)
                    }
                }
                moved
            } catch (_: Exception) {
                false
            }
        }
    }

    fun saveToFile(dir: File, doc: ProjectDocument): Boolean {
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "${stableIdFromName(doc.projectName)}.json")
        val json = runCatching {
            serializeToJson(doc.copy(updatedAtEpochMs = System.currentTimeMillis()))
        }.getOrNull() ?: return false
        return atomicWriteUtf8(file, json)
    }

    fun loadFromFile(dir: File, projectName: String): ProjectDocument? {
        val file = File(dir, "${stableIdFromName(projectName)}.json")
        val bak = File(dir, "${stableIdFromName(projectName)}.json.bak")
        synchronized(lockFor(file)) {
            if (file.exists()) {
                runCatching { deserializeFromJson(file.readText(Charsets.UTF_8)) }
                    .getOrNull()?.let { return it }
            }
            if (bak.exists()) {
                runCatching { deserializeFromJson(bak.readText(Charsets.UTF_8)) }
                    .getOrNull()?.let { return it }
            }
            return null
        }
    }

    /**
     * Liệt kê toàn bộ dự án đã lưu trên đĩa (ưu tiên thư mục v3, hỗ trợ đọc ngược thư mục v2 cũ).
     */
    fun listProjects(v3Dir: File, legacyDir: File? = null): List<SavedProjectMeta> {
        val byName = LinkedHashMap<String, SavedProjectMeta>()
        fun scanDir(dir: File?) {
            if (dir == null || !dir.exists() || !dir.isDirectory) return
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
            for (f in files) {
                val parsed = runCatching {
                    val root = JSONObject(f.readText(Charsets.UTF_8))
                    val name = root.optString("projectName", "").trim()
                    if (name.isBlank()) return@runCatching null
                    val schema = root.optInt("schemaVersion", root.optInt("version", 2))
                    val updated = root.optLong("updatedAtEpochMs", f.lastModified())
                    val (compCount, wireCount, summary) = if (schema >= 3) {
                        val sch = root.optJSONObject("schematic")
                        val syms = sch?.optJSONArray("symbols")
                        val ws = sch?.optJSONArray("wires")
                        val count = syms?.length() ?: 0
                        val parts = buildList {
                            if (syms != null) {
                                for (i in 0 until minOf(3, syms.length())) {
                                    val s = syms.getJSONObject(i)
                                    add("${s.optString("refDes", s.optString("id"))} (${s.optString("value")})")
                                }
                            }
                        }.joinToString(" · ")
                        Triple(count, ws?.length() ?: 0, parts.ifBlank { "Mạch trống" })
                    } else {
                        val comps = root.optJSONArray("components")
                        val ws = root.optJSONArray("wires")
                        val count = comps?.length() ?: 0
                        val parts = buildList {
                            if (comps != null) {
                                for (i in 0 until minOf(3, comps.length())) {
                                    val c = comps.getJSONObject(i)
                                    add("${c.optString("id")} (${c.optString("value")})")
                                }
                            }
                        }.joinToString(" · ")
                        Triple(count, ws?.length() ?: 0, parts.ifBlank { "Mạch trống" })
                    }
                    SavedProjectMeta(
                        projectId = root.optString("projectId", stableIdFromName(name)),
                        projectName = name,
                        componentCount = compCount,
                        wireCount = wireCount,
                        updatedAtEpochMs = updated,
                        summary = summary,
                        file = f
                    )
                }.getOrNull() ?: continue
                val existing = byName[parsed.projectName]
                if (existing == null || parsed.updatedAtEpochMs > existing.updatedAtEpochMs) {
                    byName[parsed.projectName] = parsed
                }
            }
        }
        scanDir(v3Dir)
        scanDir(legacyDir)
        return byName.values.sortedByDescending { it.updatedAtEpochMs }
    }

    fun deleteProject(v3Dir: File, projectName: String, legacyDir: File? = null): Boolean {
        var deleted = false
        val id = stableIdFromName(projectName)
        listOf(
            File(v3Dir, "$id.json"),
            File(v3Dir, "$id.json.bak"),
            File(v3Dir, "$id.json.tmp")
        ).forEach { f ->
            if (f.exists() && f.delete()) deleted = true
        }
        if (legacyDir != null && legacyDir.exists()) {
            legacyDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.forEach { f ->
                val matches = runCatching {
                    JSONObject(f.readText(Charsets.UTF_8)).optString("projectName") == projectName
                }.getOrDefault(false)
                if (matches && f.delete()) deleted = true
            }
        }
        return deleted
    }

    fun renameProject(v3Dir: File, oldName: String, newName: String, legacyDir: File? = null): Boolean {
        val cleanNew = newName.trim()
        if (cleanNew.isBlank() || cleanNew == oldName) return false
        if (loadFromFile(v3Dir, cleanNew) != null) return false
        val doc = loadFromFile(v3Dir, oldName) ?: return false
        val renamed = doc.copy(
            projectId = stableIdFromName(cleanNew),
            projectName = cleanNew,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        if (!saveToFile(v3Dir, renamed)) return false
        deleteProject(v3Dir, oldName, legacyDir)
        return true
    }

    fun generateUniqueProjectName(v3Dir: File, baseName: String = "Dự Án Mới", legacyDir: File? = null): String {
        val existingNames = listProjects(v3Dir, legacyDir).map { it.projectName }.toSet()
        var idx = 1
        while (true) {
            val candidate = "$baseName #$idx"
            if (candidate !in existingNames) return candidate
            idx++
        }
    }
}
