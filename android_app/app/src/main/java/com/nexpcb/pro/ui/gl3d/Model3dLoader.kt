package com.nexpcb.pro.ui.gl3d

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Interleaved triangle mesh for OpenGL ES 3.0 PBR rendering:
 * Each vertex has 12 floats: [px, py, pz, nx, ny, nz, r, g, b, a, metallic, roughness].
 */
class PbrMesh3d(
    val vertexData: FloatArray,
    val triangleCount: Int,
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
    val minZ: Float,
    val maxZ: Float,
    val formatName: String
) {
    val sizeX: Float get() = max(0.01f, maxX - minX)
    val sizeY: Float get() = max(0.01f, maxY - minY)
    val sizeZ: Float get() = max(0.01f, maxZ - minZ)

    companion object {
        const val FLOATS_PER_VERTEX = 12
    }
}

/**
 * Pure-Kotlin 3D Manufacturer Model Loader & glTF 2.0 (.glb) Generator:
 * Supports binary glTF 2.0 (.glb), JSON glTF 2.0 (.gltf), Wavefront (.obj), and Binary/ASCII (.stl).
 */
object Model3dLoader {

    private const val GLB_MAGIC = 0x46546C67       // "glTF" in little-endian
    private const val CHUNK_JSON = 0x4E4F534A      // "JSON"
    private const val CHUNK_BIN = 0x004E4942       // "BIN\0"

    const val MAX_FILE_BYTES = 16L * 1024L * 1024L // 16 MB hard cap to prevent OOM
    const val MAX_VERTICES = 250_000
    const val MAX_INDICES = 450_000
    const val MAX_TRIANGLES = 150_000
    private val WHITESPACE_REGEX = Regex("\\s+")

    private val meshCache = object : LinkedHashMap<String, PbrMesh3d>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PbrMesh3d>?): Boolean = size > 12
    }

    fun clearCache() {
        synchronized(meshCache) { meshCache.clear() }
    }

    fun loadFromFile(file: File): PbrMesh3d? {
        if (!file.exists() || !file.isFile) return null
        val fileLen = file.length()
        if (fileLen <= 0L || fileLen > MAX_FILE_BYTES) return null
        val cacheKey = "${file.absolutePath}|${file.lastModified()}|$fileLen"
        synchronized(meshCache) {
            meshCache[cacheKey]?.let { return it }
        }
        val ext = file.extension.lowercase()
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val parsed = loadFromBytes(bytes, ext, file.parentFile) ?: return null
        synchronized(meshCache) {
            meshCache[cacheKey] = parsed
        }
        return parsed
    }

    fun loadFromBytes(bytes: ByteArray, extensionHint: String = "glb", baseDir: File? = null): PbrMesh3d? {
        if (bytes.size < 12 || bytes.size.toLong() > MAX_FILE_BYTES) return null
        val magic = ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (magic == GLB_MAGIC || extensionHint == "glb") {
            return parseGlb(bytes)
        }
        return when (extensionHint.lowercase()) {
            "gltf" -> parseGltfJson(bytes.toString(Charsets.UTF_8), null, baseDir)
            "obj" -> parseObj(bytes.toString(Charsets.UTF_8))
            "stl" -> parseStl(bytes)
            else -> parseGlb(bytes) ?: parseObj(bytes.toString(Charsets.UTF_8))
        }
    }

    private fun parseGlb(bytes: ByteArray): PbrMesh3d? = runCatching {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        if (magic != GLB_MAGIC) return null
        val version = buf.int
        if (version != 2) return null
        val totalLen = buf.int

        var jsonText: String? = null
        var binChunk: ByteArray? = null

        while (buf.remaining() >= 8 && buf.position() < totalLen) {
            val chunkLen = buf.int
            val chunkType = buf.int
            if (chunkLen < 0 || chunkLen > buf.remaining()) break
            val chunkBytes = ByteArray(chunkLen)
            buf.get(chunkBytes)
            when (chunkType) {
                CHUNK_JSON -> jsonText = chunkBytes.toString(Charsets.UTF_8).trimEnd('\u0000', ' ', '\n', '\r')
                CHUNK_BIN -> if (binChunk == null) binChunk = chunkBytes
            }
        }
        val jt = jsonText ?: return null
        parseGltfJson(jt, binChunk, null)
    }.getOrNull()

    private fun parseGltfJson(jsonText: String, glbBin: ByteArray?, baseDir: File?): PbrMesh3d? = runCatching {
        val root = JSONObject(jsonText)
        val buffersArr = root.optJSONArray("buffers") ?: JSONArray()
        val resolvedBuffers = ArrayList<ByteArray>(buffersArr.length())
        for (i in 0 until buffersArr.length()) {
            val bo = buffersArr.getJSONObject(i)
            val uri = bo.optString("uri", "")
            val data: ByteArray = when {
                uri.isBlank() && glbBin != null -> glbBin
                uri.startsWith("data:") -> {
                    val b64 = uri.substringAfter("base64,", "")
                    if (b64.length.toLong() > MAX_FILE_BYTES * 2L) return null
                    Base64.getDecoder().decode(b64)
                }
                baseDir != null && uri.isNotBlank() -> {
                    val basePath = baseDir.canonicalFile.toPath().normalize()
                    val resolvedFile = File(baseDir, uri).canonicalFile
                    val resolvedPath = resolvedFile.toPath().normalize()
                    if (!resolvedPath.startsWith(basePath) || !resolvedFile.isFile || resolvedFile.length() > MAX_FILE_BYTES) {
                        return null
                    }
                    resolvedFile.readBytes()
                }
                else -> glbBin ?: return null
            }
            resolvedBuffers.add(data)
        }
        if (resolvedBuffers.isEmpty() && glbBin != null) {
            resolvedBuffers.add(glbBin)
        }

        val bufferViews = root.optJSONArray("bufferViews") ?: return null
        val accessors = root.optJSONArray("accessors") ?: return null
        val materials = root.optJSONArray("materials")
        val meshes = root.optJSONArray("meshes") ?: return null

        fun readFloatVecAccessor(accIdx: Int, comps: Int): FloatArray {
            val acc = accessors.getJSONObject(accIdx)
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val bin = resolvedBuffers[bv.optInt("buffer", 0)]
            val count = acc.getInt("count")
            require(count in 0..MAX_VERTICES) { "Accessor vertex count out of bounds: $count" }
            val byteOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val stride = bv.optInt("byteStride", comps * 4)
            require(byteOffset >= 0 && stride >= comps * 4) { "Invalid accessor byteOffset/stride" }
            if (count > 0) {
                val endByte = byteOffset.toLong() + (count - 1).toLong() * stride.toLong() + comps * 4L
                require(endByte <= bin.size.toLong()) { "Accessor exceeds buffer bounds" }
            }
            val out = FloatArray(count * comps)
            val bb = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) {
                val base = byteOffset + i * stride
                for (c in 0 until comps) {
                    out[i * comps + c] = bb.getFloat(base + c * 4)
                }
            }
            return out
        }

        fun readIndicesAccessor(accIdx: Int): IntArray {
            val acc = accessors.getJSONObject(accIdx)
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val bin = resolvedBuffers[bv.optInt("buffer", 0)]
            val count = acc.getInt("count")
            require(count in 0..MAX_INDICES) { "Indices count out of bounds: $count" }
            val compType = acc.getInt("componentType")
            val elemSize = when (compType) {
                5121 -> 1
                5123 -> 2
                5125 -> 4
                else -> 4
            }
            val byteOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            require(byteOffset >= 0) { "Invalid index byteOffset" }
            val endByte = byteOffset.toLong() + count.toLong() * elemSize.toLong()
            require(endByte <= bin.size.toLong()) { "Indices exceed buffer bounds" }
            val bb = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
            val out = IntArray(count)
            for (i in 0 until count) {
                out[i] = when (compType) {
                    5121 -> bb.get(byteOffset + i).toInt() and 0xFF           // UNSIGNED_BYTE
                    5123 -> bb.getShort(byteOffset + i * 2).toInt() and 0xFFFF // UNSIGNED_SHORT
                    5125 -> bb.getInt(byteOffset + i * 4)                      // UNSIGNED_INT
                    else -> i
                }
            }
            return out
        }

        val builder = MeshBuilder()

        for (mIdx in 0 until meshes.length()) {
            val prims = meshes.getJSONObject(mIdx).optJSONArray("primitives") ?: continue
            for (pIdx in 0 until prims.length()) {
                val prim = prims.getJSONObject(pIdx)
                val attrs = prim.getJSONObject("attributes")
                if (!attrs.has("POSITION")) continue
                val pos = readFloatVecAccessor(attrs.getInt("POSITION"), 3)
                val norm = if (attrs.has("NORMAL")) readFloatVecAccessor(attrs.getInt("NORMAL"), 3) else null
                val indices = if (prim.has("indices")) {
                    readIndicesAccessor(prim.getInt("indices"))
                } else {
                    IntArray(pos.size / 3) { it }
                }

                // Material PBR metallic-roughness
                var r = 0.22f; var g = 0.25f; var b = 0.30f; var a = 1.0f
                var metallic = 0.35f; var roughness = 0.45f
                val matIdx = prim.optInt("material", -1)
                if (materials != null && matIdx in 0 until materials.length()) {
                    val pbr = materials.getJSONObject(matIdx).optJSONObject("pbrMetallicRoughness")
                    if (pbr != null) {
                        pbr.optJSONArray("baseColorFactor")?.let { bcf ->
                            if (bcf.length() >= 3) {
                                r = bcf.optDouble(0, 0.22).toFloat()
                                g = bcf.optDouble(1, 0.25).toFloat()
                                b = bcf.optDouble(2, 0.30).toFloat()
                                a = bcf.optDouble(3, 1.0).toFloat()
                            }
                        }
                        metallic = pbr.optDouble("metallicFactor", 0.35).toFloat()
                        roughness = pbr.optDouble("roughnessFactor", 0.45).toFloat()
                    }
                }

                val vertCount = pos.size / 3
                var k = 0
                while (k + 2 < indices.size) {
                    val idx0 = indices[k]
                    val idx1 = indices[k + 1]
                    val idx2 = indices[k + 2]
                    if (idx0 in 0 until vertCount && idx1 in 0 until vertCount && idx2 in 0 until vertCount) {
                        val i0 = idx0 * 3
                        val i1 = idx1 * 3
                        val i2 = idx2 * 3
                        // glTF uses Y-up; map cleanly to PCB Z-up: (x, -z, y) or keep if already Z-up
                        val x0 = pos[i0]; val y0 = -pos[i0 + 2]; val z0 = pos[i0 + 1]
                        val x1 = pos[i1]; val y1 = -pos[i1 + 2]; val z1 = pos[i1 + 1]
                        val x2 = pos[i2]; val y2 = -pos[i2 + 2]; val z2 = pos[i2 + 1]
                        if (norm != null && i0 + 2 < norm.size && i1 + 2 < norm.size && i2 + 2 < norm.size) {
                            builder.addTriangleWithVertexNormals(
                                x0, y0, z0, norm[i0], -norm[i0 + 2], norm[i0 + 1],
                                x1, y1, z1, norm[i1], -norm[i1 + 2], norm[i1 + 1],
                                x2, y2, z2, norm[i2], -norm[i2 + 2], norm[i2 + 1],
                                r, g, b, a, metallic, roughness
                            )
                        } else {
                            builder.addTriangleAutoNormal(x0, y0, z0, x1, y1, z1, x2, y2, z2, r, g, b, a, metallic, roughness)
                        }
                    }
                    k += 3
                }
            }
        }
        builder.build("glTF 2.0")
    }.getOrNull()

    private fun parseObj(text: String): PbrMesh3d? = runCatching {
        val verts = ArrayList<FloatArray>()
        val builder = MeshBuilder()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("v ")) {
                require(verts.size < MAX_VERTICES) { "OBJ vertex limit exceeded" }
                val p = line.split(WHITESPACE_REGEX)
                if (p.size >= 4) {
                    verts.add(floatArrayOf(p[1].toFloat(), p[2].toFloat(), p[3].toFloat()))
                }
            } else if (line.startsWith("f ")) {
                val tokens = line.split(WHITESPACE_REGEX).drop(1)
                val idx = tokens.mapNotNull { tok ->
                    val vi = tok.substringBefore('/').toIntOrNull() ?: return@mapNotNull null
                    if (vi > 0) vi - 1 else verts.size + vi
                }
                for (t in 1 until idx.size - 1) {
                    val v0 = verts.getOrNull(idx[0]) ?: continue
                    val v1 = verts.getOrNull(idx[t]) ?: continue
                    val v2 = verts.getOrNull(idx[t + 1]) ?: continue
                    builder.addTriangleAutoNormal(
                        v0[0], v0[1], v0[2],
                        v1[0], v1[1], v1[2],
                        v2[0], v2[1], v2[2],
                        0.78f, 0.82f, 0.88f, 1.0f, 0.75f, 0.28f
                    )
                }
            }
        }
        builder.build("OBJ")
    }.getOrNull()

    private fun parseStl(bytes: ByteArray): PbrMesh3d? = runCatching {
        val headStr = bytes.take(min(bytes.size, 120)).toByteArray().toString(Charsets.US_ASCII)
        val builder = MeshBuilder()
        if (bytes.size >= 84 && !headStr.trimStart().startsWith("solid", ignoreCase = true)) {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            bb.position(80)
            val triCount = bb.int
            require(triCount in 1..MAX_TRIANGLES) { "Binary STL triangle count out of bounds: $triCount" }
            for (i in 0 until triCount) {
                if (bb.remaining() < 50) break
                bb.float; bb.float; bb.float
                val x0 = bb.float; val y0 = bb.float; val z0 = bb.float
                val x1 = bb.float; val y1 = bb.float; val z1 = bb.float
                val x2 = bb.float; val y2 = bb.float; val z2 = bb.float
                bb.short
                builder.addTriangleAutoNormal(x0, y0, z0, x1, y1, z1, x2, y2, z2, 0.72f, 0.78f, 0.85f, 1f, 0.70f, 0.30f)
            }
        } else {
            val vList = ArrayList<FloatArray>(3)
            for (raw in bytes.toString(Charsets.UTF_8).lineSequence()) {
                val ln = raw.trim()
                if (ln.startsWith("vertex", ignoreCase = true)) {
                    val p = ln.split(WHITESPACE_REGEX)
                    if (p.size >= 4) vList.add(floatArrayOf(p[1].toFloat(), p[2].toFloat(), p[3].toFloat()))
                    if (vList.size == 3) {
                        builder.addTriangleAutoNormal(
                            vList[0][0], vList[0][1], vList[0][2],
                            vList[1][0], vList[1][1], vList[1][2],
                            vList[2][0], vList[2][1], vList[2][2],
                            0.72f, 0.78f, 0.85f, 1f, 0.70f, 0.30f
                        )
                        vList.clear()
                    }
                }
            }
        }
        builder.build("STL")
    }.getOrNull()

    /**
     * Writes a spec-compliant binary glTF 2.0 (.glb) multi-material PBR package model
     * (matte epoxy IC body + gleaming metallic gold shield cap & pins) for direct import & verification!
     */
    fun writeSampleManufacturerGlb(targetFile: File, bodyWMm: Float = 6.4f, bodyLMm: Float = 6.4f, bodyHMm: Float = 1.6f): File {
        data class RawBox(
            val minX: Float, val maxX: Float,
            val minY: Float, val maxY: Float, // glTF Y-up (= height)
            val minZ: Float, val maxZ: Float,
            val matIdx: Int
        )

        val hw = bodyWMm / 2f
        val hl = bodyLMm / 2f
        val boxes = mutableListOf(
            // 0: Molded dark IC body (material 0: low-metallic satin)
            RawBox(-hw, hw, 0.15f, bodyHMm, -hl, hl, 0),
            // 1: Brushed nickel-gold EMI shield cap on top (material 1: high-metallic PBR!)
            RawBox(-hw * 0.72f, hw * 0.72f, bodyHMm, bodyHMm + 0.32f, -hl * 0.72f, hl * 0.72f, 1)
        )
        // Add 4 metallic corner mounting/lead lugs (material 1)
        for (sx in listOf(-1f, 1f)) {
            for (sz in listOf(-1f, 1f)) {
                boxes.add(RawBox(sx * hw * 0.75f - 0.45f, sx * hw * 0.75f + 0.45f, 0.0f, 0.45f, sz * hl * 0.75f - 0.45f, sz * hl * 0.75f + 0.45f, 1))
            }
        }

        val binStream = ByteArrayOutputStream()
        val bufferViews = JSONArray()
        val accessors = JSONArray()
        val primitives = JSONArray()

        for (matGroup in listOf(0, 1)) {
            val groupBoxes = boxes.filter { it.matIdx == matGroup }
            if (groupBoxes.isEmpty()) continue
            val posList = ArrayList<Float>()
            val idxList = ArrayList<Short>()
            var vBase = 0
            var minPx = Float.MAX_VALUE; var minPy = Float.MAX_VALUE; var minPz = Float.MAX_VALUE
            var maxPx = -Float.MAX_VALUE; var maxPy = -Float.MAX_VALUE; var maxPz = -Float.MAX_VALUE

            fun pushQuad(v0: FloatArray, v1: FloatArray, v2: FloatArray, v3: FloatArray) {
                for (v in listOf(v0, v1, v2, v3)) {
                    posList.add(v[0]); posList.add(v[1]); posList.add(v[2])
                    minPx = min(minPx, v[0]); maxPx = max(maxPx, v[0])
                    minPy = min(minPy, v[1]); maxPy = max(maxPy, v[1])
                    minPz = min(minPz, v[2]); maxPz = max(maxPz, v[2])
                }
                idxList.add(vBase.toShort()); idxList.add((vBase + 1).toShort()); idxList.add((vBase + 2).toShort())
                idxList.add(vBase.toShort()); idxList.add((vBase + 2).toShort()); idxList.add((vBase + 3).toShort())
                vBase += 4
            }

            for (bx in groupBoxes) {
                // 6 faces of box
                pushQuad(floatArrayOf(bx.minX, bx.maxY, bx.maxZ), floatArrayOf(bx.maxX, bx.maxY, bx.maxZ), floatArrayOf(bx.maxX, bx.maxY, bx.minZ), floatArrayOf(bx.minX, bx.maxY, bx.minZ)) // Top
                pushQuad(floatArrayOf(bx.minX, bx.minY, bx.minZ), floatArrayOf(bx.maxX, bx.minY, bx.minZ), floatArrayOf(bx.maxX, bx.minY, bx.maxZ), floatArrayOf(bx.minX, bx.minY, bx.maxZ)) // Bottom
                pushQuad(floatArrayOf(bx.minX, bx.minY, bx.maxZ), floatArrayOf(bx.maxX, bx.minY, bx.maxZ), floatArrayOf(bx.maxX, bx.maxY, bx.maxZ), floatArrayOf(bx.minX, bx.maxY, bx.maxZ)) // Front
                pushQuad(floatArrayOf(bx.maxX, bx.minY, bx.minZ), floatArrayOf(bx.minX, bx.minY, bx.minZ), floatArrayOf(bx.minX, bx.maxY, bx.minZ), floatArrayOf(bx.maxX, bx.maxY, bx.minZ)) // Back
                pushQuad(floatArrayOf(bx.maxX, bx.minY, bx.maxZ), floatArrayOf(bx.maxX, bx.minY, bx.minZ), floatArrayOf(bx.maxX, bx.maxY, bx.minZ), floatArrayOf(bx.maxX, bx.maxY, bx.maxZ)) // Right
                pushQuad(floatArrayOf(bx.minX, bx.minY, bx.minZ), floatArrayOf(bx.minX, bx.minY, bx.maxZ), floatArrayOf(bx.minX, bx.maxY, bx.maxZ), floatArrayOf(bx.minX, bx.maxY, bx.minZ)) // Left
            }

            while (binStream.size() % 4 != 0) binStream.write(0)
            val posOffset = binStream.size()
            val posBb = ByteBuffer.allocate(posList.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            posList.forEach { posBb.putFloat(it) }
            binStream.write(posBb.array())

            while (binStream.size() % 4 != 0) binStream.write(0)
            val idxOffset = binStream.size()
            val idxBb = ByteBuffer.allocate(idxList.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            idxList.forEach { idxBb.putShort(it) }
            binStream.write(idxBb.array())

            val posBvIdx = bufferViews.length()
            bufferViews.put(JSONObject().apply {
                put("buffer", 0); put("byteOffset", posOffset); put("byteLength", posList.size * 4); put("target", 34962)
            })
            val idxBvIdx = bufferViews.length()
            bufferViews.put(JSONObject().apply {
                put("buffer", 0); put("byteOffset", idxOffset); put("byteLength", idxList.size * 2); put("target", 34963)
            })

            val posAccIdx = accessors.length()
            accessors.put(JSONObject().apply {
                put("bufferView", posBvIdx); put("componentType", 5126); put("count", posList.size / 3); put("type", "VEC3")
                put("min", JSONArray(listOf(minPx, minPy, minPz)))
                put("max", JSONArray(listOf(maxPx, maxPy, maxPz)))
            })
            val idxAccIdx = accessors.length()
            accessors.put(JSONObject().apply {
                put("bufferView", idxBvIdx); put("componentType", 5123); put("count", idxList.size); put("type", "SCALAR")
            })

            primitives.put(JSONObject().apply {
                put("attributes", JSONObject().apply { put("POSITION", posAccIdx) })
                put("indices", idxAccIdx)
                put("material", matGroup)
            })
        }

        while (binStream.size() % 4 != 0) binStream.write(0)
        val binBytes = binStream.toByteArray()

        val gltfJson = JSONObject().apply {
            put("asset", JSONObject().apply { put("version", "2.0"); put("generator", "NexPCB IPC-3D") })
            put("buffers", JSONArray().put(JSONObject().apply { put("byteLength", binBytes.size) }))
            put("bufferViews", bufferViews)
            put("accessors", accessors)
            put("materials", JSONArray().apply {
                // Mat 0: Matte IC Epoxy
                put(JSONObject().apply {
                    put("name", "MoldedEpoxy")
                    put("pbrMetallicRoughness", JSONObject().apply {
                        put("baseColorFactor", JSONArray(listOf(0.14, 0.16, 0.20, 1.0)))
                        put("metallicFactor", 0.10)
                        put("roughnessFactor", 0.55)
                    })
                })
                // Mat 1: Brushed Gold-Nickel Metal Cap
                put(JSONObject().apply {
                    put("name", "GoldNickelShield")
                    put("pbrMetallicRoughness", JSONObject().apply {
                        put("baseColorFactor", JSONArray(listOf(0.95, 0.82, 0.42, 1.0)))
                        put("metallicFactor", 0.92)
                        put("roughnessFactor", 0.22)
                    })
                })
            })
            put("meshes", JSONArray().put(JSONObject().apply {
                put("name", "ManufacturerPackage")
                put("primitives", primitives)
            }))
            put("nodes", JSONArray().put(JSONObject().apply { put("mesh", 0) }))
            put("scenes", JSONArray().put(JSONObject().apply { put("nodes", JSONArray().put(0)) }))
            put("scene", 0)
        }

        var jsonBytes = gltfJson.toString().toByteArray(Charsets.UTF_8)
        val padJson = (4 - (jsonBytes.size % 4)) % 4
        if (padJson > 0) {
            jsonBytes += ByteArray(padJson) { 0x20.toByte() } // Space padding per glTF 2.0 spec
        }

        val totalSize = 12 + 8 + jsonBytes.size + 8 + binBytes.size
        val outBb = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        outBb.putInt(GLB_MAGIC)
        outBb.putInt(2)
        outBb.putInt(totalSize)
        outBb.putInt(jsonBytes.size)
        outBb.putInt(CHUNK_JSON)
        outBb.put(jsonBytes)
        outBb.putInt(binBytes.size)
        outBb.putInt(CHUNK_BIN)
        outBb.put(binBytes)

        targetFile.parentFile?.mkdirs()
        targetFile.writeBytes(outBb.array())
        return targetFile
    }
}

class MeshBuilder(initialCapacityFloats: Int = 8192) {
    private var data = FloatArray(initialCapacityFloats)
    private var size = 0
    private var minX = Float.MAX_VALUE
    private var maxX = -Float.MAX_VALUE
    private var minY = Float.MAX_VALUE
    private var maxY = -Float.MAX_VALUE
    private var minZ = Float.MAX_VALUE
    private var maxZ = -Float.MAX_VALUE

    private fun ensure(extraFloats: Int) {
        val needed = size.toLong() + extraFloats.toLong()
        val maxFloats = Model3dLoader.MAX_TRIANGLES.toLong() * 36L
        require(needed <= maxFloats) { "3D mesh exceeds max triangle limit (${Model3dLoader.MAX_TRIANGLES})" }
        if (needed > data.size.toLong()) {
            var next = data.size.toLong() * 2L
            while (next < needed) next *= 2L
            data = data.copyOf(minOf(next, maxFloats).toInt())
        }
    }

    fun pushVertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float, a: Float,
        metallic: Float, roughness: Float
    ) {
        ensure(12)
        data[size++] = x; data[size++] = y; data[size++] = z
        data[size++] = nx; data[size++] = ny; data[size++] = nz
        data[size++] = r; data[size++] = g; data[size++] = b; data[size++] = a
        data[size++] = metallic; data[size++] = roughness
        if (x < minX) minX = x; if (x > maxX) maxX = x
        if (y < minY) minY = y; if (y > maxY) maxY = y
        if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
    }

    fun addTriangleWithVertexNormals(
        x0: Float, y0: Float, z0: Float, nx0: Float, ny0: Float, nz0: Float,
        x1: Float, y1: Float, z1: Float, nx1: Float, ny1: Float, nz1: Float,
        x2: Float, y2: Float, z2: Float, nx2: Float, ny2: Float, nz2: Float,
        r: Float, g: Float, b: Float, a: Float, metallic: Float, roughness: Float
    ) {
        pushVertex(x0, y0, z0, nx0, ny0, nz0, r, g, b, a, metallic, roughness)
        pushVertex(x1, y1, z1, nx1, ny1, nz1, r, g, b, a, metallic, roughness)
        pushVertex(x2, y2, z2, nx2, ny2, nz2, r, g, b, a, metallic, roughness)
    }

    fun addTriangleAutoNormal(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float, a: Float, metallic: Float, roughness: Float
    ) {
        val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
        val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-6f) {
            nx /= len; ny /= len; nz /= len
        } else {
            nx = 0f; ny = 0f; nz = 1f
        }
        pushVertex(x0, y0, z0, nx, ny, nz, r, g, b, a, metallic, roughness)
        pushVertex(x1, y1, z1, nx, ny, nz, r, g, b, a, metallic, roughness)
        pushVertex(x2, y2, z2, nx, ny, nz, r, g, b, a, metallic, roughness)
    }

    fun addQuadAutoNormal(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float, a: Float, metallic: Float, roughness: Float
    ) {
        addTriangleAutoNormal(x0, y0, z0, x1, y1, z1, x2, y2, z2, r, g, b, a, metallic, roughness)
        addTriangleAutoNormal(x0, y0, z0, x2, y2, z2, x3, y3, z3, r, g, b, a, metallic, roughness)
    }

    fun addBox(
        minX: Float, maxX: Float,
        minY: Float, maxY: Float,
        minZ: Float, maxZ: Float,
        r: Float, g: Float, b: Float, a: Float = 1f,
        metallic: Float = 0.15f, roughness: Float = 0.50f
    ) {
        // Top (+Z)
        addQuadAutoNormal(minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ, r, g, b, a, metallic, roughness)
        // Bottom (-Z)
        addQuadAutoNormal(minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ, minX, minY, minZ, r, g, b, a, metallic, roughness)
        // Front (+Y)
        addQuadAutoNormal(minX, maxY, minZ, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ, r, g, b, a, metallic, roughness)
        // Back (-Y)
        addQuadAutoNormal(maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ, minX, minY, minZ, r, g, b, a, metallic, roughness)
        // Right (+X)
        addQuadAutoNormal(maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ, maxX, minY, minZ, r, g, b, a, metallic, roughness)
        // Left (-X)
        addQuadAutoNormal(minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ, r, g, b, a, metallic, roughness)
    }

    fun build(formatName: String): PbrMesh3d? {
        if (size < 36) return null
        return PbrMesh3d(
            vertexData = data.copyOf(size),
            triangleCount = size / 36,
            minX = minX, maxX = maxX,
            minY = minY, maxY = maxY,
            minZ = minZ, maxZ = maxZ,
            formatName = formatName
        )
    }
}
