package com.nexpcb.pro.data

import android.content.Context
import android.os.Environment
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.footprint.Ipc7351FootprintGenerator
import com.nexpcb.pro.domain.footprint.Ipc7351Recipe
import com.nexpcb.pro.domain.footprint.IpcPackageFamily
import com.nexpcb.pro.model.ComponentCategory
import com.nexpcb.pro.model.ComponentDefinition
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.Pin
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max

data class CustomPinSpec(
    val padNumber: String,
    val id: String,
    val name: String,
    val isOutput: Boolean = false
)

data class CustomComponentEntry(
    val typeId: String,
    val displayName: String,
    val category: ComponentCategory,
    val idPrefix: String,
    val defaultValue: String,
    val isQuad4RowSymbol: Boolean,
    val pins: List<CustomPinSpec>,
    val ipcRecipe: Ipc7351Recipe
) {
    fun buildComponentDefinition(): ComponentDefinition {
        val n = pins.size.coerceAtLeast(2)
        val builtPins: List<Pin>
        val bw: Float
        val bh: Float

        if (isQuad4RowSymbol && n >= 8) {
            val perSide = max(2, (n + 3) / 4)
            val pitch = 12f
            val span = (perSide - 1) * pitch
            val sideLen = max(56f, span + 26f)
            bw = sideLen
            bh = sideLen
            val pinExt = sideLen / 2f + 13f
            val off = (perSide - 1) * pitch / 2f
            builtPins = pins.mapIndexed { idx, p ->
                val side = (idx / perSide) % 4
                val k = idx % perSide
                when (side) {
                    0 -> Pin(p.id, p.name, -pinExt, -off + k * pitch, p.isOutput)            // Left top->bottom
                    1 -> Pin(p.id, p.name, -off + k * pitch, pinExt, p.isOutput)             // Bottom left->right
                    2 -> Pin(p.id, p.name, pinExt, off - k * pitch, p.isOutput)              // Right bottom->top
                    else -> Pin(p.id, p.name, off - k * pitch, -pinExt, p.isOutput)          // Top right->left
                }
            }
        } else {
            val leftCount = (n + 1) / 2
            val rightCount = n - leftCount
            val pitch = 12f
            bw = if (n <= 2) 28f else 44f
            bh = if (n <= 2) 18f else max(34f, (max(leftCount, rightCount) - 1) * pitch + 24f)
            val pinExt = bw / 2f + 12f
            val yOffL = (leftCount - 1) * pitch / 2f
            val yOffR = (rightCount - 1) * pitch / 2f
            builtPins = pins.mapIndexed { idx, p ->
                if (idx < leftCount) {
                    Pin(p.id, p.name, -pinExt, -yOffL + idx * pitch, p.isOutput)
                } else {
                    val rIdx = idx - leftCount
                    // Counter-clockwise JEDEC right row (bottom->top) when >= 4 pins
                    val ry = if (n >= 4) (yOffR - rIdx * pitch) else (-yOffR + rIdx * pitch)
                    Pin(p.id, p.name, pinExt, ry, p.isOutput)
                }
            }
        }

        return ComponentDefinition(
            typeId = typeId,
            displayName = displayName,
            category = category,
            icon = if (isQuad4RowSymbol) "🟦" else "🧩",
            defaultValue = defaultValue,
            idPrefix = idPrefix,
            presetValues = listOf(defaultValue),
            bodyWidth = bw,
            bodyHeight = bh,
            pins = builtPins,
            defaultFootprintId = ipcRecipe.footprintId
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("typeId", typeId)
        put("displayName", displayName)
        put("category", category.name)
        put("idPrefix", idPrefix)
        put("defaultValue", defaultValue)
        put("isQuad4RowSymbol", isQuad4RowSymbol)
        val pArr = JSONArray()
        pins.forEach { p ->
            pArr.put(JSONObject().apply {
                put("padNumber", p.padNumber)
                put("id", p.id)
                put("name", p.name)
                put("isOutput", p.isOutput)
            })
        }
        put("pins", pArr)
        put("ipcRecipe", ipcRecipe.toJson())
    }

    companion object {
        fun fromJson(o: JSONObject): CustomComponentEntry {
            val pArr = o.optJSONArray("pins") ?: JSONArray()
            val pins = ArrayList<CustomPinSpec>(pArr.length())
            for (i in 0 until pArr.length()) {
                val po = pArr.getJSONObject(i)
                val id = po.optString("id", "${i + 1}")
                pins.add(
                    CustomPinSpec(
                        padNumber = po.optString("padNumber", "${i + 1}"),
                        id = id,
                        name = po.optString("name", id),
                        isOutput = po.optBoolean("isOutput", false)
                    )
                )
            }
            val recipe = Ipc7351Recipe.fromJson(o.getJSONObject("ipcRecipe"))
            val defaultQuad = recipe.family in setOf(IpcPackageFamily.LQFP_TQFP_4ROW, IpcPackageFamily.QFN_DFN_THERMAL)
            return CustomComponentEntry(
                typeId = o.getString("typeId"),
                displayName = o.optString("displayName", o.getString("typeId")),
                category = runCatching { ComponentCategory.valueOf(o.optString("category", "ICS")) }.getOrDefault(ComponentCategory.ICS),
                idPrefix = o.optString("idPrefix", "U"),
                defaultValue = o.optString("defaultValue", o.getString("typeId")),
                isQuad4RowSymbol = o.optBoolean("isQuad4RowSymbol", defaultQuad),
                pins = pins,
                ipcRecipe = recipe
            )
        }
    }
}

/**
 * Persistent JSON repository for user-authored IPC-7351 Custom Components (Symbol + Footprint + 3D Path).
 */
object CustomLibraryRepository {

    private const val FILE_NAME = "ped_custom_library_v1.json"
    private val loadedEntries = LinkedHashMap<String, CustomComponentEntry>()

    fun serializeEntries(entries: Collection<CustomComponentEntry>): String {
        val root = JSONObject()
        root.put("schema", "ped_custom_library_v1")
        val arr = JSONArray()
        entries.forEach { arr.put(it.toJson()) }
        root.put("components", arr)
        return root.toString(2)
    }

    fun deserializeEntries(jsonText: String): List<CustomComponentEntry> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return emptyList()
        val arr = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            JSONObject(trimmed).optJSONArray("components") ?: JSONArray()
        }
        val out = ArrayList<CustomComponentEntry>(arr.length())
        for (i in 0 until arr.length()) {
            out.add(CustomComponentEntry.fromJson(arr.getJSONObject(i)))
        }
        return out
    }

    fun registerEntryInMemory(entry: CustomComponentEntry) {
        val fpDef = Ipc7351FootprintGenerator.generate(entry.ipcRecipe)
        FootprintLibrary.registerCustomFootprint(fpDef, forSymbolTypeId = entry.typeId)
        val compDef = entry.buildComponentDefinition()
        ComponentLibrary.registerCustomComponent(compDef)
        loadedEntries[entry.typeId] = entry
    }

    fun loadAndRegisterAll(context: Context): List<CustomComponentEntry> {
        val f = File(context.filesDir, FILE_NAME)
        if (!f.exists()) return loadedEntries.values.toList()
        return runCatching {
            val list = deserializeEntries(f.readText(Charsets.UTF_8))
            list.forEach { registerEntryInMemory(it) }
            loadedEntries.values.toList()
        }.getOrDefault(loadedEntries.values.toList())
    }

    fun saveEntry(context: Context, entry: CustomComponentEntry): File {
        registerEntryInMemory(entry)
        val f = File(context.filesDir, FILE_NAME)
        ProjectRepository.atomicWriteUtf8(f, serializeEntries(loadedEntries.values))
        return f
    }

    fun importFromJsonString(context: Context, jsonText: String): Int {
        val entries = deserializeEntries(jsonText)
        entries.forEach { registerEntryInMemory(it) }
        ProjectRepository.atomicWriteUtf8(File(context.filesDir, FILE_NAME), serializeEntries(loadedEntries.values))
        return entries.size
    }

    fun exportToDownloads(context: Context): File {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        dir.mkdirs()
        val out = File(dir, "NexPCB_IPC7351_Library.json")
        out.writeText(serializeEntries(loadedEntries.values), Charsets.UTF_8)
        return out
    }

    fun currentEntries(): List<CustomComponentEntry> = loadedEntries.values.toList()
}
