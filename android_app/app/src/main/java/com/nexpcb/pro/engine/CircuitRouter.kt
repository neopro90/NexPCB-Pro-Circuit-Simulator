package com.nexpcb.pro.engine

import androidx.compose.ui.geometry.Offset
import com.nexpcb.pro.model.ComponentBoundingBox
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.PinWorldAnchor
import com.nexpcb.pro.model.SYMBOL_SCALE
import com.nexpcb.pro.model.WireConnection
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class EndpointValidationResult(
    val isValid: Boolean,
    val reason: String = ""
)

data class RoutedWireSegment(
    val wireId: String,
    val netKey: String,
    val netName: String,
    val start: Offset,
    val end: Offset
)

data class RoutedWirePath(
    val wire: WireConnection,
    val netKey: String,
    val points: List<Offset>
)

data class JunctionDot(
    val point: Offset,
    val netKey: String,
    val netName: String
)

data class RoutedCircuitGeometry(
    val paths: List<RoutedWirePath>,
    val segments: List<RoutedWireSegment>,
    val junctions: List<JunctionDot>,
    val horizontalCrossings: Map<Int, List<Float>> // segment index -> sorted deduplicated crossing X coords
)

object CircuitRouter {

    private const val GRID_STEP = 20f
    private const val BODY_CLEARANCE = 14f
    private const val PIN_KEEPOUT_PAD = 11f
    private const val WIRE_PARALLEL_CLEARANCE = 16f
    private const val MIN_PIN_STUB = 24f
    private const val MAX_ASTAR_EXPANSIONS = 2600

    /**
     * Build a pin-level electrical connectivity map (Union-Find) across all existing wires and common GND symbols.
     */
    fun buildNetKeyMap(
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): Map<String, String> {
        val parent = HashMap<String, String>()
        fun find(x: String): String {
            val p = parent.getOrPut(x) { x }
            if (p == x) return x
            val root = find(p)
            parent[x] = root
            return root
        }
        fun union(a: String, b: String) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) {
                if (ra == "0" || rb == "0") {
                    parent[ra] = "0"
                    parent[rb] = "0"
                } else {
                    parent[rb] = ra
                }
            }
        }
        components.forEach { comp ->
            comp.def.pins.forEach { pin ->
                val addr = "${comp.id}.${pin.id}"
                parent[addr] = addr
            }
            if (comp.def.typeId == "GND") {
                comp.def.pins.forEach { pin ->
                    union("${comp.id}.${pin.id}", comp.groundNodeName)
                }
            }
        }
        wires.forEach { w ->
            if (w.fromPinId.isNotBlank() && w.toPinId.isNotBlank()) {
                union("${w.fromCompId}.${w.fromPinId}", "${w.toCompId}.${w.toPinId}")
            }
        }
        return parent.keys.associateWith { find(it) }
    }

    /**
     * Kiểm tra nghiêm ngặt 2 đầu nối (endpoints) trước khi tạo dây:
     * - Chặn thiếu chân, chân không tồn tại, tự nối chính mình
     * - Chặn nối tắt 2 cực của linh kiện 2 chân (R/C/L/LED/Nguồn)
     * - Chặn dây trùng lặp trực tiếp (A<->B hoặc B<->A)
     * - Chặn dây thừa nối vòng trong cùng một Net điện đã thông mạch sẵn (tránh trùng lặp / rối dây)
     */
    fun validateWireEndpoints(
        fromCompId: String,
        fromPinId: String,
        toCompId: String,
        toPinId: String,
        components: List<ComponentInstance>,
        existingWires: List<WireConnection>,
        allowSameNetLoop: Boolean = false
    ): EndpointValidationResult {
        if (fromCompId.isBlank() || fromPinId.isBlank() || toCompId.isBlank() || toPinId.isBlank()) {
            return EndpointValidationResult(false, "Chưa xác định đủ 2 đầu chân kết nối (endpoint).")
        }
        if (fromCompId == toCompId && fromPinId == toPinId) {
            return EndpointValidationResult(false, "Không thể tự nối một chân vào chính nó.")
        }

        val compMap = components.associateBy { it.id }
        val fromComp = compMap[fromCompId]
            ?: return EndpointValidationResult(false, "Linh kiện nguồn $fromCompId không tồn tại.")
        val toComp = compMap[toCompId]
            ?: return EndpointValidationResult(false, "Linh kiện đích $toCompId không tồn tại.")

        if (fromComp.def.pins.none { it.id == fromPinId }) {
            return EndpointValidationResult(false, "Chân $fromCompId.$fromPinId không hợp lệ.")
        }
        if (toComp.def.pins.none { it.id == toPinId }) {
            return EndpointValidationResult(false, "Chân $toCompId.$toPinId không hợp lệ.")
        }

        if (fromCompId == toCompId && fromComp.def.pins.size <= 2) {
            return EndpointValidationResult(false, "Không thể nối tắt hai đầu của cùng linh kiện 2 chân ($fromCompId).")
        }

        val duplicate = existingWires.any { w ->
            (w.fromCompId == fromCompId && w.fromPinId == fromPinId &&
                w.toCompId == toCompId && w.toPinId == toPinId) ||
                (w.fromCompId == toCompId && w.fromPinId == toPinId &&
                    w.toCompId == fromCompId && w.toPinId == fromPinId)
        }
        if (duplicate) {
            return EndpointValidationResult(false, "Hai chân này đã được nối trực tiếp với nhau (chặn trùng lặp).")
        }

        if (!allowSameNetLoop && existingWires.isNotEmpty()) {
            val netMap = buildNetKeyMap(components, existingWires)
            val fromNet = netMap["$fromCompId.$fromPinId"]
            val toNet = netMap["$toCompId.$toPinId"]
            if (fromNet != null && fromNet == toNet) {
                return EndpointValidationResult(false, "Hai chân này đã thông mạch cùng một Net — tránh nối dây thừa trùng lặp.")
            }
        }

        return EndpointValidationResult(true)
    }

    /**
     * Tính vùng bao tổng thể (thân + biên chân pin) để tránh đặt/xoay linh kiện chồng chéo lên nhau.
     */
    fun getExpandedPlacementBox(comp: ComponentInstance, scale: Float = SYMBOL_SCALE, pad: Float = 12f): ComponentBoundingBox {
        val body = comp.getBoundingBox(scale)
        val pins = comp.getWorldPins(scale)
        var left = body.left
        var top = body.top
        var right = body.right
        var bottom = body.bottom
        for (p in pins) {
            if (p.worldX < left) left = p.worldX
            if (p.worldX > right) right = p.worldX
            if (p.worldY < top) top = p.worldY
            if (p.worldY > bottom) bottom = p.worldY
        }
        return ComponentBoundingBox(left - pad, top - pad, right + pad, bottom + pad)
    }

    /**
     * Kiểm tra linh kiện có chồng chéo lên các linh kiện khác hay không.
     */
    fun findOverlappingComponentIds(
        candidate: ComponentInstance,
        existing: List<ComponentInstance>,
        padding: Float = 8f
    ): Set<String> {
        val candBox = candidate.getBoundingBox(SYMBOL_SCALE)
        val hits = mutableSetOf<String>()
        for (other in existing) {
            if (other.id == candidate.id) continue
            if (candBox.intersects(other.getBoundingBox(SYMBOL_SCALE), padding = padding)) {
                hits.add(other.id)
            }
        }
        return hits
    }

    /**
     * Tìm tọa độ lưới trống gần nhất không chồng chéo với bất kỳ linh kiện nào (xoắn ốc lưới).
     */
    fun findNonOverlappingPosition(
        candidate: ComponentInstance,
        existing: List<ComponentInstance>,
        gridStep: Float = GRID_STEP,
        padding: Float = 24f
    ): Offset {
        val baseX = (candidate.x / gridStep).roundToInt() * gridStep
        val baseY = (candidate.y / gridStep).roundToInt() * gridStep
        val others = existing.filter { it.id != candidate.id }
        val otherBoxes = others.map { getExpandedPlacementBox(it, SYMBOL_SCALE, pad = 26f) }

        fun isClear(cx: Float, cy: Float): Boolean {
            val testBox = getExpandedPlacementBox(candidate.copy(x = cx, y = cy), SYMBOL_SCALE, pad = 26f)
            return otherBoxes.none { testBox.intersects(it, padding = padding * 0.35f) }
        }

        if (isClear(baseX, baseY)) return Offset(baseX, baseY)

        for (ring in 1..25) {
            val step = ring * gridStep * 3f
            for (dx in -ring..ring) {
                val tx = baseX + dx * gridStep * 3f
                val tyTop = baseY - step
                if (tx >= 80f && tyTop >= 80f && isClear(tx, tyTop)) return Offset(tx, tyTop)
                val tyBot = baseY + step
                if (tx >= 80f && tyBot >= 80f && isClear(tx, tyBot)) return Offset(tx, tyBot)
            }
            for (dy in (-ring + 1) until ring) {
                val ty = baseY + dy * gridStep * 3f
                val txLeft = baseX - step
                if (txLeft >= 80f && ty >= 80f && isClear(txLeft, ty)) return Offset(txLeft, ty)
                val txRight = baseX + step
                if (txRight >= 80f && ty >= 80f && isClear(txRight, ty)) return Offset(txRight, ty)
            }
        }
        return Offset(baseX + 260f, baseY)
    }

    /**
     * Xoay linh kiện 90° an toàn: nếu sau khi xoay bị chồng lấn với linh kiện kế bên thì tự dịch nhẹ sang vị trí lưới sạch gần nhất.
     */
    fun rotateSafely90(
        comp: ComponentInstance,
        allComponents: List<ComponentInstance>
    ): ComponentInstance {
        val rotated = comp.copy(rotation = (comp.rotation + 90) % 360)
        val collisions = findOverlappingComponentIds(rotated, allComponents, padding = 6f)
        if (collisions.isEmpty()) return rotated
        val safePos = findNonOverlappingPosition(rotated, allComponents, gridStep = GRID_STEP, padding = 10f)
        return rotated.copy(x = safePos.x, y = safePos.y)
    }

    /**
     * Tính điểm thoát chân (exit stub) đi thẳng ra ngoài vùng bao thân linh kiện theo đúng chiều vector chân pin.
     */
    private fun computeOutwardStub(pin: PinWorldAnchor, ownerBox: ComponentBoundingBox?): Offset {
        val sx = pin.worldX
        val sy = pin.worldY
        return if (abs(pin.dirX) >= abs(pin.dirY)) {
            if (pin.dirX >= 0f) {
                val minTargetX = max(sx + MIN_PIN_STUB, (ownerBox?.right ?: sx) + BODY_CLEARANCE + 10f)
                Offset(ceil(minTargetX / GRID_STEP) * GRID_STEP, sy)
            } else {
                val maxTargetX = min(sx - MIN_PIN_STUB, (ownerBox?.left ?: sx) - BODY_CLEARANCE - 10f)
                Offset(floor(maxTargetX / GRID_STEP) * GRID_STEP, sy)
            }
        } else {
            if (pin.dirY >= 0f) {
                val minTargetY = max(sy + MIN_PIN_STUB, (ownerBox?.bottom ?: sy) + BODY_CLEARANCE + 10f)
                Offset(sx, ceil(minTargetY / GRID_STEP) * GRID_STEP)
            } else {
                val maxTargetY = min(sy - MIN_PIN_STUB, (ownerBox?.top ?: sy) - BODY_CLEARANCE - 10f)
                Offset(sx, floor(maxTargetY / GRID_STEP) * GRID_STEP)
            }
        }
    }

    /**
     * Xây dựng vùng cấm cho tất cả thân linh kiện và các chân pin KHÔNG phải điểm đầu/cuối của dây đang định tuyến,
     * giúp dây không bao giờ cắt ngang qua thân hay chân của linh kiện khác.
     */
    private fun buildObstacleBoxes(
        components: List<ComponentInstance>,
        fromPin: PinWorldAnchor,
        toPin: PinWorldAnchor
    ): Pair<List<ComponentBoundingBox>, List<ComponentBoundingBox>> {
        val bodyBoxes = components.map { it.getBoundingBox(SYMBOL_SCALE) }
        val pinBoxes = mutableListOf<ComponentBoundingBox>()
        for (comp in components) {
            val box = comp.getBoundingBox(SYMBOL_SCALE)
            for (pin in comp.getWorldPins(SYMBOL_SCALE)) {
                if ((pin.compId == fromPin.compId && pin.pinId == fromPin.pinId) ||
                    (pin.compId == toPin.compId && pin.pinId == toPin.pinId)
                ) {
                    continue
                }
                // Protect the metallic lead segment from body border to pin tip
                val stemStartX = if (abs(pin.dirX) >= abs(pin.dirY)) {
                    if (pin.dirX > 0f) box.right else box.left
                } else pin.worldX
                val stemStartY = if (abs(pin.dirX) >= abs(pin.dirY)) {
                    pin.worldY
                } else if (pin.dirY > 0f) box.bottom else box.top
                pinBoxes.add(
                    ComponentBoundingBox(
                        left = min(stemStartX, pin.worldX) - 4f,
                        top = min(stemStartY, pin.worldY) - 4f,
                        right = max(stemStartX, pin.worldX) + 4f,
                        bottom = max(stemStartY, pin.worldY) + 4f
                    )
                )
            }
        }
        return bodyBoxes to pinBoxes
    }

    /**
     * Định tuyến toàn bộ các dây trong mạch làm Single Source of Truth cho Canvas, Hit-Test và Xuất File:
     * - Định tuyến dây ngắn trước để các mạch cục bộ gọn tối đa
     * - Tách kênh tối thiểu 16px giữa các dây khác Net (chống chồng chéo song song)
     * - Tính sẵn danh sách T-Junction cùng Net (tuyệt đối không nối nhầm khác Net)
     * - Tính sẵn các giao cắt cầu nhảy (Jump Arc) khác Net đã khử trùng lặp
     */
    fun routeAllWires(
        components: List<ComponentInstance>,
        wires: List<WireConnection>
    ): RoutedCircuitGeometry {
        if (components.isEmpty() || wires.isEmpty()) {
            return RoutedCircuitGeometry(emptyList(), emptyList(), emptyList(), emptyMap())
        }
        val compMap = components.associateBy { it.id }
        val netKeyMap = buildNetKeyMap(components, wires)

        // Sort shorter pin-to-pin wires first for cleaner bus/trunk formation while preserving determinism
        val indexedWires = wires.mapNotNull { w ->
            val c1 = compMap[w.fromCompId] ?: return@mapNotNull null
            val c2 = compMap[w.toCompId] ?: return@mapNotNull null
            val p1 = c1.getPinAnchor(w.fromPinId.ifEmpty { null }, SYMBOL_SCALE)
            val p2 = c2.getPinAnchor(w.toPinId.ifEmpty { null }, SYMBOL_SCALE)
            val dist = hypot(p2.worldX - p1.worldX, p2.worldY - p1.worldY)
            Triple(w, p1 to p2, dist)
        }.sortedBy { it.third }

        val pathsByWireId = LinkedHashMap<String, RoutedWirePath>()
        val routedSegmentsByNet = mutableListOf<Pair<String, Pair<Offset, Offset>>>()

        for ((wire, pins, _) in indexedWires) {
            val (p1, p2) = pins
            val netKey = netKeyMap["${wire.fromCompId}.${wire.fromPinId}"]
                ?: netKeyMap["${wire.toCompId}.${wire.toPinId}"]
                ?: wire.netName
            val otherNetSegs = routedSegmentsByNet
                .filter { it.first != netKey }
                .map { it.second }
            val sameNetSegs = routedSegmentsByNet
                .filter { it.first == netKey }
                .map { it.second }

            val pts = routeOrthogonal(
                fromPin = p1,
                toPin = p2,
                components = components,
                otherNetSegments = otherNetSegs,
                sameNetSegments = sameNetSegs
            )
            pathsByWireId[wire.id] = RoutedWirePath(wire = wire, netKey = netKey, points = pts)
            for (i in 0 until pts.size - 1) {
                routedSegmentsByNet.add(netKey to (pts[i] to pts[i + 1]))
            }
        }

        // Preserve original wire ordering for rendering
        val orderedPaths = wires.mapNotNull { pathsByWireId[it.id] }
        val allSegments = mutableListOf<RoutedWireSegment>()
        orderedPaths.forEach { rp ->
            for (i in 0 until rp.points.size - 1) {
                val a = rp.points[i]
                val b = rp.points[i + 1]
                if (hypot(b.x - a.x, b.y - a.y) > 0.5f) {
                    allSegments.add(
                        RoutedWireSegment(
                            wireId = rp.wire.id,
                            netKey = rp.netKey,
                            netName = rp.wire.netName,
                            start = a,
                            end = b
                        )
                    )
                }
            }
        }

        // Precompute strict SAME-NET T-Junctions (never draw false junctions between different nets!)
        val junctions = computeNetAwareJunctions(allSegments)

        // Precompute deduplicated, gap-safe DIFFERENT-NET crossing jump X coordinates for horizontal segments
        val crossings = computeSafeHorizontalCrossings(allSegments)

        return RoutedCircuitGeometry(
            paths = orderedPaths,
            segments = allSegments,
            junctions = junctions,
            horizontalCrossings = crossings
        )
    }

    private fun computeNetAwareJunctions(segments: List<RoutedWireSegment>): List<JunctionDot> {
        val byNet = segments.groupBy { it.netKey }
        val out = mutableListOf<JunctionDot>()
        for ((netKey, netSegs) in byNet) {
            if (netSegs.size < 2) continue
            val candidates = LinkedHashMap<Pair<Int, Int>, Offset>()
            for (seg in netSegs) {
                val k1 = (seg.start.x / 4f).roundToInt() * 4 to (seg.start.y / 4f).roundToInt() * 4
                val k2 = (seg.end.x / 4f).roundToInt() * 4 to (seg.end.y / 4f).roundToInt() * 4
                candidates.putIfAbsent(k1, seg.start)
                candidates.putIfAbsent(k2, seg.end)
            }
            val netName = netSegs.first().netName
            for ((_, pt) in candidates) {
                var branches = 0
                for (seg in netSegs) {
                    val nearStart = hypot(pt.x - seg.start.x, pt.y - seg.start.y) < 5f
                    val nearEnd = hypot(pt.x - seg.end.x, pt.y - seg.end.y) < 5f
                    if (nearStart || nearEnd) {
                        branches += 1
                    } else {
                        val isH = abs(seg.start.y - seg.end.y) < 1.5f
                        val isV = abs(seg.start.x - seg.end.x) < 1.5f
                        if (isH && abs(pt.y - seg.start.y) < 4.0f &&
                            pt.x > min(seg.start.x, seg.end.x) + 4f &&
                            pt.x < max(seg.start.x, seg.end.x) - 4f
                        ) {
                            branches += 2
                        } else if (isV && abs(pt.x - seg.start.x) < 4.0f &&
                            pt.y > min(seg.start.y, seg.end.y) + 4f &&
                            pt.y < max(seg.start.y, seg.end.y) - 4f
                        ) {
                            branches += 2
                        }
                    }
                }
                if (branches >= 3) {
                    out.add(JunctionDot(pt, netKey, netName))
                }
            }
        }
        return out
    }

    private fun computeSafeHorizontalCrossings(segments: List<RoutedWireSegment>): Map<Int, List<Float>> {
        val verticals = segments.filter { abs(it.start.x - it.end.x) < 1.5f }
        if (verticals.isEmpty()) return emptyMap()
        val map = HashMap<Int, List<Float>>()
        val minArcSpacing = 17f // >= 2 * bridgeRadius (7.5f) + 2f so Path never backtracks!

        for ((idx, seg) in segments.withIndex()) {
            if (abs(seg.start.y - seg.end.y) >= 1.5f) continue
            val y0 = seg.start.y
            val xMin = min(seg.start.x, seg.end.x)
            val xMax = max(seg.start.x, seg.end.x)
            if (xMax - xMin < 20f) continue

            val rawXs = verticals
                .filter { v ->
                    v.wireId != seg.wireId &&
                        v.netKey != seg.netKey &&
                        v.start.x > xMin + 9f && v.start.x < xMax - 9f &&
                        y0 > min(v.start.y, v.end.y) + 5f && y0 < max(v.start.y, v.end.y) - 5f
                }
                .map { it.start.x }
                .sorted()

            if (rawXs.isNotEmpty()) {
                // Deduplicate and enforce minimum spacing so adjacent jump arcs never overlap/zig-zag
                val safeXs = mutableListOf<Float>()
                for (cx in rawXs) {
                    if (safeXs.isEmpty() || cx - safeXs.last() >= minArcSpacing) {
                        safeXs.add(cx)
                    }
                }
                if (safeXs.isNotEmpty()) {
                    map[idx] = safeXs
                }
            }
        }
        return map
    }

    /**
     * Định tuyến dây vuông góc 90° chuẩn EDA:
     * - KHÔNG BAO GIỜ đi xuyên hay chui dưới thân hoặc cắt ngang chân pin của bất kỳ linh kiện nào
     * - KHÔNG BAO GIỜ gập ngược 180° đè lên chân linh kiện
     * - Tách kênh sạch (>= 16px) giữa các dây khác Net để tránh chồng chéo dây song song
     */
    fun routeOrthogonal(
        fromPin: PinWorldAnchor,
        toPin: PinWorldAnchor,
        components: List<ComponentInstance>,
        otherNetSegments: List<Pair<Offset, Offset>> = emptyList(),
        sameNetSegments: List<Pair<Offset, Offset>> = emptyList()
    ): List<Offset> {
        val start = Offset(fromPin.worldX, fromPin.worldY)
        val end = Offset(toPin.worldX, toPin.worldY)
        if (hypot(end.x - start.x, end.y - start.y) <= 6f) {
            return listOf(start, end)
        }

        val (bodyObstacles, pinObstacles) = buildObstacleBoxes(components, fromPin, toPin)
        val compBoxMap = components.associate { it.id to it.getBoundingBox(SYMBOL_SCALE) }

        // 1. Direct straight line ONLY when pins directly face each other, clear of ALL bodies, pins, AND other-net collinear overlap
        if (abs(start.y - end.y) < 2f) {
            val dx = end.x - start.x
            val facingEachOther = (dx * fromPin.dirX > 0f) && (-dx * toPin.dirX > 0f)
            val innerA = Offset(start.x + fromPin.dirX * 4f, start.y)
            val innerB = Offset(end.x + toPin.dirX * 4f, end.y)
            if (facingEachOther &&
                !segmentHitsAnyBox(innerA, innerB, bodyObstacles, pad = 6f) &&
                !segmentHitsAnyBox(innerA, innerB, pinObstacles, pad = 4f) &&
                !segmentOverlapsAny(innerA, innerB, otherNetSegments, tol = WIRE_PARALLEL_CLEARANCE)
            ) {
                return listOf(start, end)
            }
        }
        if (abs(start.x - end.x) < 2f) {
            val dy = end.y - start.y
            val facingEachOther = (dy * fromPin.dirY > 0f) && (-dy * toPin.dirY > 0f)
            val innerA = Offset(start.x, start.y + fromPin.dirY * 4f)
            val innerB = Offset(end.x, end.y + toPin.dirY * 4f)
            if (facingEachOther &&
                !segmentHitsAnyBox(innerA, innerB, bodyObstacles, pad = 6f) &&
                !segmentHitsAnyBox(innerA, innerB, pinObstacles, pad = 4f) &&
                !segmentOverlapsAny(innerA, innerB, otherNetSegments, tol = WIRE_PARALLEL_CLEARANCE)
            ) {
                return listOf(start, end)
            }
        }

        val p1 = computeOutwardStub(fromPin, compBoxMap[fromPin.compId])
        val p2 = computeOutwardStub(toPin, compBoxMap[toPin.compId])

        // Same-component perimeter connection (e.g., NE555 VCC<->RST, TRIG<->THRES)
        if (fromPin.compId == toPin.compId) {
            val owner = compBoxMap[fromPin.compId]
            if (owner != null) {
                val sameSideHoriz = abs(fromPin.dirX) > 0.5f && fromPin.dirX == toPin.dirX
                val sameSideVert = abs(fromPin.dirY) > 0.5f && fromPin.dirY == toPin.dirY
                val margin = BODY_CLEARANCE + GRID_STEP + 10f
                val top = snapToGrid(owner.top - margin)
                val bottom = snapToGrid(owner.bottom + margin)
                val left = snapToGrid(owner.left - margin)
                val right = snapToGrid(owner.right + margin)
                val rawCandidates = mutableListOf<List<Offset>>()
                if (sameSideHoriz) {
                    val chX = if (fromPin.dirX > 0f) max(p1.x, p2.x) else min(p1.x, p2.x)
                    rawCandidates.add(listOf(start, Offset(chX, start.y), Offset(chX, end.y), end))
                }
                if (sameSideVert) {
                    val chY = if (fromPin.dirY > 0f) max(p1.y, p2.y) else min(p1.y, p2.y)
                    rawCandidates.add(listOf(start, Offset(start.x, chY), Offset(end.x, chY), end))
                }
                rawCandidates.add(listOf(start, p1, Offset(p1.x, top), Offset(p2.x, top), p2, end))
                rawCandidates.add(listOf(start, p1, Offset(p1.x, bottom), Offset(p2.x, bottom), p2, end))
                rawCandidates.add(listOf(start, p1, Offset(left, p1.y), Offset(left, p2.y), p2, end))
                rawCandidates.add(listOf(start, p1, Offset(right, p1.y), Offset(right, p2.y), p2, end))

                val valid = rawCandidates.map(::simplifyOrthogonalPath).filter { path ->
                    isValidCleanPath(
                        path, start, p1, p2, end, fromPin, toPin,
                        bodyObstacles.filter { it != owner },
                        emptyList()
                    )
                }
                valid.minByOrNull { path -> scorePath(path, otherNetSegments, sameNetSegments) }?.let { return it }
            }
        }

        // 2. Generate rich orthogonal candidates (L-shape, U/Z across expanded Y & X channels + obstacle bypass rails)
        val candidateInners = mutableListOf<List<Offset>>()
        candidateInners.add(listOf(p1, Offset(p2.x, p1.y), p2))
        candidateInners.add(listOf(p1, Offset(p1.x, p2.y), p2))

        val topClearY = min(p1.y, p2.y)
        val botClearY = max(p1.y, p2.y)
        val midY = snapToGrid((p1.y + p2.y) / 2f)
        val candidateYs = linkedSetOf(
            topClearY, botClearY, midY,
            topClearY - GRID_STEP, botClearY + GRID_STEP,
            topClearY - 2f * GRID_STEP, botClearY + 2f * GRID_STEP,
            topClearY - 3f * GRID_STEP, botClearY + 3f * GRID_STEP,
            topClearY - 4f * GRID_STEP, botClearY + 4f * GRID_STEP,
            midY - GRID_STEP, midY + GRID_STEP
        )
        // Add clear horizontal channels just outside nearby component bounding boxes
        val minSpanX = min(p1.x, p2.x) - 60f
        val maxSpanX = max(p1.x, p2.x) + 60f
        for (box in bodyObstacles) {
            if (box.right >= minSpanX && box.left <= maxSpanX) {
                candidateYs.add(snapToGrid(box.top - BODY_CLEARANCE - GRID_STEP))
                candidateYs.add(snapToGrid(box.bottom + BODY_CLEARANCE + GRID_STEP))
            }
        }
        for (cy in candidateYs) {
            candidateInners.add(listOf(p1, Offset(p1.x, cy), Offset(p2.x, cy), p2))
        }

        val leftClearX = min(p1.x, p2.x)
        val rightClearX = max(p1.x, p2.x)
        val midX = snapToGrid((p1.x + p2.x) / 2f)
        val candidateXs = linkedSetOf(
            leftClearX, rightClearX, midX,
            leftClearX - GRID_STEP, rightClearX + GRID_STEP,
            leftClearX - 2f * GRID_STEP, rightClearX + 2f * GRID_STEP,
            leftClearX - 3f * GRID_STEP, rightClearX + 3f * GRID_STEP,
            midX - GRID_STEP, midX + GRID_STEP
        )
        val minSpanY = min(p1.y, p2.y) - 60f
        val maxSpanY = max(p1.y, p2.y) + 60f
        for (box in bodyObstacles) {
            if (box.bottom >= minSpanY && box.top <= maxSpanY) {
                candidateXs.add(snapToGrid(box.left - BODY_CLEARANCE - GRID_STEP))
                candidateXs.add(snapToGrid(box.right + BODY_CLEARANCE + GRID_STEP))
            }
        }
        for (cx in candidateXs) {
            candidateInners.add(listOf(p1, Offset(cx, p1.y), Offset(cx, p2.y), p2))
        }

        var bestStrictPath: List<Offset>? = null
        var bestStrictScore = Float.MAX_VALUE
        var bestRelaxedPath: List<Offset>? = null
        var bestRelaxedScore = Float.MAX_VALUE

        for (inner in candidateInners) {
            val full = simplifyOrthogonalPath(listOf(start) + inner + listOf(end))
            val bodyClear = isValidCleanPath(full, start, p1, p2, end, fromPin, toPin, bodyObstacles, emptyList())
            if (!bodyClear) continue

            val score = scorePath(full, otherNetSegments, sameNetSegments)
            val pinClear = isValidCleanPath(full, start, p1, p2, end, fromPin, toPin, bodyObstacles, pinObstacles)
            if (pinClear) {
                if (score < bestStrictScore) {
                    bestStrictScore = score
                    bestStrictPath = full
                }
            } else if (score + 400f < bestRelaxedScore) {
                bestRelaxedScore = score + 400f
                bestRelaxedPath = full
            }
        }

        if (bestStrictPath != null && bestStrictScore < 9000f) {
            return bestStrictPath
        }

        // 3. Fall back to A* with hard body walls + pin keepout penalties + foreign-net spacing
        val routedInner = runAStar(
            start = p1,
            goal = p2,
            obstacles = bodyObstacles,
            pinObstacles = pinObstacles,
            occupiedSegments = otherNetSegments
        )
        val astarFull = simplifyOrthogonalPath(listOf(start) + routedInner + listOf(end))
        val astarScore = scorePath(astarFull, otherNetSegments, sameNetSegments)

        return listOfNotNull(
            bestStrictPath?.let { it to bestStrictScore },
            bestRelaxedPath?.let { it to bestRelaxedScore },
            astarFull to astarScore
        ).minByOrNull { it.second }?.first ?: astarFull
    }

    private fun scorePath(
        full: List<Offset>,
        otherNetSegments: List<Pair<Offset, Offset>>,
        sameNetSegments: List<Pair<Offset, Offset>>
    ): Float {
        var length = 0f
        var overlapPenalty = 0f
        var crossingPenalty = 0f
        var sameNetBonus = 0f
        for (i in 0 until full.size - 1) {
            val a = full[i]
            val b = full[i + 1]
            length += abs(b.x - a.x) + abs(b.y - a.y)
            if (segmentOverlapsAny(a, b, otherNetSegments, tol = WIRE_PARALLEL_CLEARANCE)) {
                overlapPenalty += 10_000f
            }
            crossingPenalty += countForeignCrossings(a, b, otherNetSegments) * 65f
            if (sameNetSegments.isNotEmpty() && segmentOverlapsAny(a, b, sameNetSegments, tol = 2.5f)) {
                // Sharing exact trunk with same-net bus produces tidy T-junctions
                sameNetBonus += 25f
            }
        }
        val bendsPenalty = (full.size - 2) * 22f
        return max(0f, length + bendsPenalty + overlapPenalty + crossingPenalty - sameNetBonus)
    }

    private fun countForeignCrossings(
        a: Offset,
        b: Offset,
        foreign: List<Pair<Offset, Offset>>
    ): Int {
        var count = 0
        val isH = abs(a.y - b.y) < 1.5f
        val isV = abs(a.x - b.x) < 1.5f
        for ((s1, s2) in foreign) {
            val sH = abs(s1.y - s2.y) < 1.5f
            val sV = abs(s1.x - s2.x) < 1.5f
            if (isH && sV) {
                val xMin = min(a.x, b.x); val xMax = max(a.x, b.x)
                val yMin = min(s1.y, s2.y); val yMax = max(s1.y, s2.y)
                if (s1.x > xMin + 2f && s1.x < xMax - 2f && a.y > yMin + 2f && a.y < yMax - 2f) {
                    count++
                }
            } else if (isV && sH) {
                val yMin = min(a.y, b.y); val yMax = max(a.y, b.y)
                val xMin = min(s1.x, s2.x); val xMax = max(s1.x, s2.x)
                if (a.x > xMin + 2f && a.x < xMax - 2f && s1.y > yMin + 2f && s1.y < yMax - 2f) {
                    count++
                }
            }
        }
        return count
    }

    private fun isValidCleanPath(
        full: List<Offset>,
        start: Offset,
        p1: Offset,
        p2: Offset,
        end: Offset,
        fromPin: PinWorldAnchor,
        toPin: PinWorldAnchor,
        bodyObstacles: List<ComponentBoundingBox>,
        pinObstacles: List<ComponentBoundingBox>
    ): Boolean {
        if (full.size < 2) return false

        val firstSeg = Offset(full[1].x - start.x, full[1].y - start.y)
        if (firstSeg.x * fromPin.dirX + firstSeg.y * fromPin.dirY <= 1f) return false

        val lastSeg = Offset(end.x - full[full.size - 2].x, end.y - full[full.size - 2].y)
        if (lastSeg.x * (-toPin.dirX) + lastSeg.y * (-toPin.dirY) <= 1f) return false

        for (i in 0 until full.size - 1) {
            var a = full[i]
            var b = full[i + 1]
            if (i == 0) {
                if (hypot(b.x - start.x, b.y - start.y) <= hypot(p1.x - start.x, p1.y - start.y) + 1f) {
                    continue
                }
                a = p1
            }
            if (i == full.size - 2) {
                if (hypot(end.x - a.x, end.y - a.y) <= hypot(end.x - p2.x, end.y - p2.y) + 1f) {
                    continue
                }
                b = p2
            }
            if (segmentHitsAnyBox(a, b, bodyObstacles, pad = BODY_CLEARANCE)) {
                return false
            }
            if (pinObstacles.isNotEmpty() && segmentHitsAnyBox(a, b, pinObstacles, pad = PIN_KEEPOUT_PAD * 0.5f)) {
                return false
            }
        }
        return true
    }

    fun segmentHitsAnyBox(
        a: Offset,
        b: Offset,
        obstacles: List<ComponentBoundingBox>,
        pad: Float = BODY_CLEARANCE
    ): Boolean {
        val minX = min(a.x, b.x)
        val maxX = max(a.x, b.x)
        val minY = min(a.y, b.y)
        val maxY = max(a.y, b.y)
        for (box in obstacles) {
            if (maxX >= box.left - pad && minX <= box.right + pad &&
                maxY >= box.top - pad && minY <= box.bottom + pad
            ) {
                return true
            }
        }
        return false
    }

    private fun snapToGrid(v: Float): Float = (v / GRID_STEP).roundToInt() * GRID_STEP

    private data class GridKey(val gx: Int, val gy: Int)

    private data class AStarNode(
        val gx: Int,
        val gy: Int,
        val gCost: Float,
        val fCost: Float,
        val dirX: Int,
        val dirY: Int
    ) : Comparable<AStarNode> {
        override fun compareTo(other: AStarNode): Int = fCost.compareTo(other.fCost)
    }

    private fun runAStar(
        start: Offset,
        goal: Offset,
        obstacles: List<ComponentBoundingBox>,
        pinObstacles: List<ComponentBoundingBox>,
        occupiedSegments: List<Pair<Offset, Offset>>
    ): List<Offset> {
        val sx = (start.x / GRID_STEP).roundToInt()
        val sy = (start.y / GRID_STEP).roundToInt()
        val gx = (goal.x / GRID_STEP).roundToInt()
        val gy = (goal.y / GRID_STEP).roundToInt()

        val startGrid = Offset(sx * GRID_STEP, sy * GRID_STEP)
        val goalGrid = Offset(gx * GRID_STEP, gy * GRID_STEP)
        if (sx == gx && sy == gy) {
            return listOf(start, Offset(goal.x, start.y), goal)
        }

        val startKey = GridKey(sx, sy)
        val goalKey = GridKey(gx, gy)

        val open = PriorityQueue<AStarNode>()
        val gScore = HashMap<GridKey, Float>()
        val cameFrom = HashMap<GridKey, GridKey>()
        val closed = HashSet<GridKey>()

        gScore[startKey] = 0f
        open.add(AStarNode(sx, sy, 0f, heuristic(sx, sy, gx, gy), 0, 0))

        val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        var expansions = 0

        while (open.isNotEmpty() && expansions < MAX_ASTAR_EXPANSIONS) {
            val cur = open.poll() ?: break
            val curKey = GridKey(cur.gx, cur.gy)
            if (curKey == goalKey) {
                return reconstructOrthogonalGridPath(cameFrom, curKey, start, startGrid, goalGrid, goal)
            }
            if (!closed.add(curKey)) continue
            expansions++

            val curWorld = Offset(cur.gx * GRID_STEP, cur.gy * GRID_STEP)

            for ((dx, dy) in dirs) {
                val nx = cur.gx + dx
                val ny = cur.gy + dy
                val nextKey = GridKey(nx, ny)
                if (closed.contains(nextKey)) continue

                val nextWorld = Offset(nx * GRID_STEP, ny * GRID_STEP)

                if (nextKey != goalKey && curKey != startKey &&
                    segmentHitsAnyBox(curWorld, nextWorld, obstacles, pad = BODY_CLEARANCE)
                ) {
                    continue
                }

                var stepCost = 1.0f
                if (cur.dirX != 0 || cur.dirY != 0) {
                    if (cur.dirX != dx || cur.dirY != dy) stepCost += 0.75f
                }
                if (pinObstacles.isNotEmpty() &&
                    segmentHitsAnyBox(curWorld, nextWorld, pinObstacles, pad = PIN_KEEPOUT_PAD * 0.5f)
                ) {
                    stepCost += 12.0f
                }
                if (segmentOverlapsAny(curWorld, nextWorld, occupiedSegments, tol = WIRE_PARALLEL_CLEARANCE)) {
                    stepCost += 25.0f
                }

                val tentativeG = cur.gCost + stepCost
                if (tentativeG < (gScore[nextKey] ?: Float.MAX_VALUE)) {
                    cameFrom[nextKey] = curKey
                    gScore[nextKey] = tentativeG
                    val f = tentativeG + heuristic(nx, ny, gx, gy)
                    open.add(AStarNode(nx, ny, tentativeG, f, dx, dy))
                }
            }
        }

        val safeTopY = (obstacles.minOfOrNull { it.top } ?: min(start.y, goal.y)) - 44f
        return listOf(start, Offset(start.x, safeTopY), Offset(goal.x, safeTopY), goal)
    }

    private fun heuristic(x1: Int, y1: Int, x2: Int, y2: Int): Float =
        (abs(x1 - x2) + abs(y1 - y2)).toFloat()

    private fun segmentOverlapsAny(
        a: Offset,
        b: Offset,
        occupied: List<Pair<Offset, Offset>>,
        tol: Float = WIRE_PARALLEL_CLEARANCE
    ): Boolean {
        val isHoriz = abs(a.y - b.y) < 1.5f
        for ((s1, s2) in occupied) {
            val sHoriz = abs(s1.y - s2.y) < 1.5f
            if (isHoriz && sHoriz && abs(a.y - s1.y) < tol) {
                val minA = min(a.x, b.x)
                val maxA = max(a.x, b.x)
                val minS = min(s1.x, s2.x)
                val maxS = max(s1.x, s2.x)
                if (minA < maxS - 1f && maxA > minS + 1f) return true
            } else if (!isHoriz && !sHoriz && abs(a.x - s1.x) < tol) {
                val minA = min(a.y, b.y)
                val maxA = max(a.y, b.y)
                val minS = min(s1.y, s2.y)
                val maxS = max(s1.y, s2.y)
                if (minA < maxS - 1f && maxA > minS + 1f) return true
            }
        }
        return false
    }

    private fun reconstructOrthogonalGridPath(
        cameFrom: Map<GridKey, GridKey>,
        goalKey: GridKey,
        exactStart: Offset,
        startGrid: Offset,
        goalGrid: Offset,
        exactGoal: Offset
    ): List<Offset> {
        val rev = mutableListOf<Offset>()
        var cur: GridKey? = goalKey
        while (cur != null) {
            rev.add(Offset(cur.gx * GRID_STEP, cur.gy * GRID_STEP))
            cur = cameFrom[cur]
        }
        val gridPts = rev.reversed()
        val out = mutableListOf<Offset>()
        out.add(exactStart)
        if (abs(exactStart.x - startGrid.x) > 0.5f && abs(exactStart.y - startGrid.y) > 0.5f) {
            out.add(Offset(startGrid.x, exactStart.y))
        }
        out.addAll(gridPts)
        if (abs(goalGrid.x - exactGoal.x) > 0.5f && abs(goalGrid.y - exactGoal.y) > 0.5f) {
            out.add(Offset(exactGoal.x, goalGrid.y))
        }
        out.add(exactGoal)
        return out
    }

    fun simplifyOrthogonalPath(points: List<Offset>): List<Offset> {
        if (points.size <= 2) return points
        val dedup = mutableListOf(points.first())
        for (i in 1 until points.size) {
            if (hypot(points[i].x - dedup.last().x, points[i].y - dedup.last().y) > 0.5f) {
                dedup.add(points[i])
            }
        }
        if (dedup.size <= 2) return dedup

        val out = mutableListOf(dedup.first())
        for (i in 1 until dedup.size - 1) {
            val prev = out.last()
            val cur = dedup[i]
            val next = dedup[i + 1]
            val sameX = abs(prev.x - cur.x) < 0.5f && abs(cur.x - next.x) < 0.5f
            val sameY = abs(prev.y - cur.y) < 0.5f && abs(cur.y - next.y) < 0.5f
            if (!sameX && !sameY) {
                out.add(cur)
            }
        }
        if (hypot(out.last().x - dedup.last().x, out.last().y - dedup.last().y) > 0.5f) {
            out.add(dedup.last())
        }
        return out
    }
}
