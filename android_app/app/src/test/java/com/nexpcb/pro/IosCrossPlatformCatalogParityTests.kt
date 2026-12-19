package com.nexpcb.pro

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.model.ComponentCategory
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.ProductionPartLibrary
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * Exports and verifies 1:1 canonical catalog parity between Android (Kotlin) and iOS (ES5/Tier 1-3):
 * - 223 standard components across 10 categories (exact pins, body geometry, presets, footprints, pin->pad map)
 * - 80+ JEDEC/IPC footprints in exact nanometres (nm)
 * - 64 commercial MPNs with manufacturer ratings & datasheet URLs
 * - All 13 verified template circuits
 */
class IosCrossPlatformCatalogParityTests {

    @Test
    fun exportAndVerifyCanonicalIosCatalogEs5() {
        val root = JSONObject()
        root.put("schemaVersion", 3)
        root.put("symbolScale", 1.9)

        // 1. Categories
        val catArr = JSONArray()
        ComponentCategory.entries.forEach { cat ->
            catArr.put(JSONObject().apply {
                put("id", cat.name)
                put("title", cat.title)
                put("icon", cat.icon)
            })
        }
        root.put("categories", catArr)

        // 2. All 223 standard components + deterministic pin->pad map
        val compArr = JSONArray()
        var totalComps = 0
        ComponentCategory.entries.forEach { cat ->
            val list = ComponentLibrary.catalog[cat].orEmpty()
            list.forEach { def ->
                totalComps++
                val fpId = def.defaultFootprintId
                val smdFpId = FootprintLibrary.preferredFootprintForMode(def.typeId, preferSmd = true)
                val pinsArr = JSONArray()
                def.pins.forEachIndexed { idx, p ->
                    val padTht = FootprintLibrary.mapPinToPadNumber(def.typeId, p.id, idx, fpId)
                    val padSmd = FootprintLibrary.mapPinToPadNumber(def.typeId, p.id, idx, smdFpId)
                    pinsArr.put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("ox", p.offsetX.toDouble())
                        put("oy", p.offsetY.toDouble())
                        put("out", p.isOutput)
                        put("pad", padTht)
                        put("padSmd", padSmd)
                    })
                }
                val presetsArr = JSONArray()
                def.presetValues.forEach { presetsArr.put(it) }

                compArr.put(JSONObject().apply {
                    put("typeId", def.typeId)
                    put("name", def.displayName)
                    put("category", cat.name)
                    put("icon", def.icon)
                    put("defaultValue", def.defaultValue)
                    put("prefix", def.idPrefix)
                    put("bw", def.bodyWidth.toDouble())
                    put("bh", def.bodyHeight.toDouble())
                    put("pcb", def.isPcbCapable)
                    if (fpId != null) put("fpId", fpId) else put("fpId", JSONObject.NULL)
                    if (smdFpId != null) put("smdFpId", smdFpId) else put("smdFpId", JSONObject.NULL)
                    put("presets", presetsArr)
                    put("pins", pinsArr)
                })
            }
        }
        assertEquals("Canonical library must contain 223 standard components", 223, totalComps)
        root.put("components", compArr)

        // 3. All 80+ Footprints in exact nanometres
        val fpDefs = FootprintLibrary.allDefinitions()
        assertTrue("Footprint library must contain >= 80 JEDEC/IPC definitions", fpDefs.size >= 80)
        val fpObj = JSONObject()
        fpDefs.forEach { (id, fp) ->
            val padsArr = JSONArray()
            fp.pads.forEach { pad ->
                padsArr.put(JSONObject().apply {
                    put("n", pad.number)
                    put("t", pad.type.name)
                    put("s", pad.shape.name)
                    put("x", pad.relXNm)
                    put("y", pad.relYNm)
                    put("sx", pad.sizeXNm)
                    put("sy", pad.sizeYNm)
                    put("d", pad.drillNm)
                })
            }
            val silkArr = JSONArray()
            fp.silkLines.forEach { sl ->
                silkArr.put(JSONArray().apply {
                    put(sl.x1Nm); put(sl.y1Nm); put(sl.x2Nm); put(sl.y2Nm); put(sl.widthNm)
                })
            }
            fpObj.put(id, JSONObject().apply {
                put("id", fp.footprintId)
                put("name", fp.displayName)
                put("smd", FootprintLibrary.isSmdFootprint(fp.footprintId))
                put("cw", fp.courtyardWidthNm)
                put("ch", fp.courtyardHeightNm)
                put("bh", fp.bodyHeightNm)
                put("pads", padsArr)
                put("silk", silkArr)
            })
        }
        root.put("footprints", fpObj)

        // 4. All 64 Production MPNs
        val mpns = ProductionPartLibrary.parts
        assertTrue("Production MPN catalog must contain >= 64 commercial MPNs", mpns.size >= 64)
        val mpnArr = JSONArray()
        mpns.forEach { pp ->
            val ratObj = JSONObject()
            pp.ratings.forEach { (k, v) -> ratObj.put(k, v) }
            mpnArr.put(JSONObject().apply {
                put("partId", pp.partId)
                put("mfr", pp.manufacturer)
                put("mpn", pp.mpn)
                put("name", pp.displayName)
                put("typeId", pp.genericTypeId)
                put("pkg", pp.packageName)
                put("fpId", pp.footprintId)
                put("pins", pp.pinCount)
                put("val", pp.value)
                put("ratings", ratObj)
                put("url", pp.datasheetUrl)
            })
        }
        root.put("productionParts", mpnArr)

        // 5. All 13 Verified Demo Circuits
        val tmplArr = JSONArray()
        ComponentLibrary.projectList.forEach { proj ->
            val state = ComponentLibrary.buildTemplateCircuit(proj.templateId, proj.name)
            val cArr = JSONArray()
            state.components.forEach { c ->
                cArr.put(JSONObject().apply {
                    put("id", c.id)
                    put("typeId", c.def.typeId)
                    put("x", c.x.toDouble())
                    put("y", c.y.toDouble())
                    put("rot", c.rotation)
                    put("flip", c.isFlipped)
                    put("val", c.value)
                    put("mode", c.supplyMode)
                    put("vStr", c.voltageStr)
                    put("iStr", c.currentLimitStr)
                    put("fStr", c.frequencyStr)
                    put("gnd", c.gndNet)
                    if (c.footprintId != null) put("fpId", c.footprintId)
                })
            }
            val wArr = JSONArray()
            state.wires.forEach { w ->
                wArr.put(JSONObject().apply {
                    put("id", w.id)
                    put("fc", w.fromCompId)
                    put("fp", w.fromPinId)
                    put("tc", w.toCompId)
                    put("tp", w.toPinId)
                    put("net", w.netName)
                })
            }
            val labMeta = ComponentLibrary.labTemplates.find { it.id == proj.templateId }
            tmplArr.put(JSONObject().apply {
                put("id", proj.templateId)
                put("name", proj.name)
                put("subtitle", proj.subtitle)
                put("badge", proj.lastModified)
                put("icon", proj.icon)
                put("group", proj.category)
                put("note", labMeta?.aiDiagnosis ?: "")
                put("components", cArr)
                put("wires", wArr)
            })
        }
        assertEquals("Must export all 13 verified template circuits", 13, tmplArr.length())
        root.put("templates", tmplArr)

        // Resolve repository root (working directory during Gradle test is android_app/app)
        val projectRoot = File(System.getProperty("user.dir") ?: ".").let { cwd ->
            when {
                File(cwd, "android_app").exists() -> cwd
                cwd.name == "app" && cwd.parentFile?.name == "android_app" -> cwd.parentFile?.parentFile ?: cwd
                cwd.name == "android_app" -> cwd.parentFile
                else -> cwd
            }
        }
        val outFile = File(projectRoot, "ios/WebCADCore/02_catalog_data_es5.js")
        outFile.parentFile?.mkdirs()
        val jsContent = "/* Auto-generated canonical NexPCB Pro catalog (223 parts, ${fpDefs.size} footprints, ${mpns.size} MPNs, 13 templates). Strict ES3/ES5 compatible. */\n" +
            "window.NEXPCB_CATALOG = " + root.toString() + ";\n"
        outFile.writeText(jsContent, Charsets.UTF_8)
        assertTrue("Generated ES5 catalog file must exist and exceed 100 KB", outFile.exists() && outFile.length() > 100_000L)
    }
}
