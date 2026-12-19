package com.nexpcb.pro.domain.usecase

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class SingleLayerJumperRouteResult(
    val document: ProjectDocument,
    val insertedJumpers: List<String>,
    val drcReport: PcbDrcReport
)

/**
 * Resolves non-planar 1-Layer topological crossings (e.g. Kuratowski K_{3,3} / K_5) without Vias or a 2nd copper layer:
 * 1. Strips any stale auto-inserted `RJ*` 0Ω jumpers from Schematic (stitching split wires back cleanly).
 * 2. Runs 1-Layer compact placement & planar A* routing.
 * 3. For any remaining unrouted ratsnest airwire, locates a clean straddle point across a blocking F.Cu track,
 *    places a physical `0Ω` Jumper (`SMD_0805 "000"` or `JUMPER_THT_P7.62mm`), **back-annotates `RJ<k>` into Schematic**,
 *    re-syncs & finishes 1-Layer routing, and generates DRC-clean Pad Teardrops!
 */
object PcbSingleLayerJumperPlanner {

    private const val AUTO_JUMPER_PROP = "isAutoJumper0R"
    private const val ORIG_GND_PROP = "autoSplitOrigGnd"

    /**
     * Removes previously auto-inserted `RJ*` jumpers from [schematic] and restores original wires & PowerPorts.
     */
    fun stripAutoJumpersFromSchematic(schematic: SchematicDocument): SchematicDocument {
        val autoJumperIds = schematic.symbols
            .filter { it.properties[AUTO_JUMPER_PROP] == "true" }
            .map { it.id }
            .toSet()
        if (autoJumperIds.isEmpty()) return schematic

        fun cleanLabel(lbl: String?): String? = lbl?.replace(Regex("(_J\\d+)+$"), "")

        var workingWires = schematic.wires.map { w ->
            w.copy(netLabel = cleanLabel(w.netLabel))
        }.toMutableList()

        for (jId in autoJumperIds) {
            val touching = workingWires.filter { it.fromSymbolId == jId || it.toSymbolId == jId }
            workingWires.removeAll(touching.toSet())

            val pin1Other = touching.firstOrNull {
                (it.fromSymbolId == jId && it.fromPinId == "1") || (it.toSymbolId == jId && it.toPinId == "1")
            }
            val pin2Other = touching.firstOrNull {
                (it.fromSymbolId == jId && it.fromPinId == "2") || (it.toSymbolId == jId && it.toPinId == "2")
            }
            if (pin1Other != null && pin2Other != null) {
                val (symA, pinA) = if (pin1Other.fromSymbolId == jId) {
                    pin1Other.toSymbolId to pin1Other.toPinId
                } else {
                    pin1Other.fromSymbolId to pin1Other.fromPinId
                }
                val (symB, pinB) = if (pin2Other.fromSymbolId == jId) {
                    pin2Other.toSymbolId to pin2Other.toPinId
                } else {
                    pin2Other.fromSymbolId to pin2Other.fromPinId
                }
                if (symA != symB || pinA != pinB) {
                    workingWires.add(
                        SchematicWire(
                            id = "W_RESTORED_${jId}",
                            fromSymbolId = symA,
                            fromPinId = pinA,
                            toSymbolId = symB,
                            toPinId = pinB,
                            netLabel = cleanLabel(pin1Other.netLabel)
                        )
                    )
                }
            }
        }

        val restoredSymbols = schematic.symbols
            .filterNot { it.id in autoJumperIds }
            .map { sym ->
                if (sym.properties.containsKey(ORIG_GND_PROP)) {
                    val origGnd = sym.properties[ORIG_GND_PROP].orEmpty()
                    val nextProps = sym.properties.toMutableMap().apply {
                        remove(ORIG_GND_PROP)
                        if (origGnd.isBlank()) remove("gndNet") else put("gndNet", origGnd)
                    }
                    sym.copy(properties = nextProps)
                } else sym
            }

        val restoredPorts = schematic.powerPorts.map { pp ->
            val cleanedRail = pp.railName.replace(Regex("^GNDNET_"), "").let { r ->
                if (r.matches(Regex("0(_J\\d+)+"))) "0" else cleanLabel(r) ?: r
            }
            pp.copy(railName = cleanedRail)
        }

        return schematic.copy(
            symbols = restoredSymbols,
            wires = workingWires,
            powerPorts = restoredPorts
        )
    }

    fun executeSingleLayerWithJumpersAndTeardrops(
        doc: ProjectDocument,
        repackPlacement: Boolean = true,
        enableTeardrops: Boolean = true,
        maxJumpers: Int = 8
    ): SingleLayerJumperRouteResult {
        // 1. Clean slate without stale auto-jumpers
        var curSchematic = stripAutoJumpersFromSchematic(doc.schematic)
        val cleanBasePcb = if (doc.pcb.footprints.any { it.isAutoJumper0R }) {
            doc.pcb.copy(
                footprints = doc.pcb.footprints.filterNot { it.isAutoJumper0R },
                tracks = emptyList(),
                vias = emptyList(),
                zones = emptyList(),
                teardrops = emptyList()
            )
        } else {
            doc.pcb
        }

        val initialSync = SyncSchematicToPcbUseCase.execute(curSchematic, cleanBasePcb, removeOrphanedFootprints = true)
        var curPcb = PcbAutoRouterUseCase.executeCompactAutoRoute(
            pcb = initialSync.updatedPcb,
            includeGndPour = false,
            singleLayerOnly = true,
            repackPlacement = repackPlacement
        )
        var curDrc = PcbDrcEngine.analyze(curPcb)
        val insertedJumpers = mutableListOf<String>()

        val preferSmdJumper = curPcb.footprints.isNotEmpty() &&
            curPcb.footprints.count { FootprintLibrary.isSmdFootprint(it.footprintId) } * 2 >= curPcb.footprints.size
        val candidateJumperFpIds = if (preferSmdJumper) {
            listOf("SMD_0805", "SMD_1206", "JUMPER_THT_P7.62mm")
        } else {
            listOf("JUMPER_THT_P7.62mm", "RES_AXIAL_0400")
        }

        // Expand outer board channel slightly (+4.5mm) if ratsnest exists so 0805/THT 0Ω bridges have clean courtyard room over perimeter tracks
        if (curDrc.ratsnest.isNotEmpty()) {
            val b0 = curPcb.boardOutline.boundsNm()
            val padEx = UnitsNm.mm(4.5)
            curPcb = curPcb.copy(
                boardOutline = BoardOutline.rectangle(b0.minXNm - padEx, b0.minYNm - padEx, b0.widthNm + padEx * 2L, b0.heightNm + padEx * 2L)
            )
        }

        var jumperSeq = 1
        while (curDrc.ratsnest.isNotEmpty() && insertedJumpers.size < maxJumpers) {
            val prevRatsnestCount = curDrc.ratsnest.size
            val prevSchematic = curSchematic
            val prevPcb = curPcb
            var madeProgress = false

            fun isGlobalPowerOrGnd(net: String): Boolean =
                net == "0" || net.equals("GND", ignoreCase = true) || net.startsWith("VCC", ignoreCase = true) || net.startsWith("+")

            // Bridge point-to-point signal nets FIRST (keeps GND/VCC low-impedance return paths continuous!)
            val sortedAirwires = curDrc.ratsnest.sortedWith(
                compareBy<RatsnestAirwire> { isGlobalPowerOrGnd(it.netName) }
                    .thenBy { PcbGeometry.distancePointToPointNm(it.fromXNm, it.fromYNm, it.toXNm, it.toYNm) }
            )
            var steppingStoneCandidate: Triple<SchematicDocument, PcbDocument, PcbDrcReport>? = null

            val existingIds = curSchematic.symbols.map { it.id }.toSet()
            while ("RJ$jumperSeq" in existingIds) jumperSeq++
            val jRef = "RJ$jumperSeq"

            outerAir@ for (air in sortedAirwires) {
                val origAirDist = PcbGeometry.distancePointToPointNm(air.fromXNm, air.fromYNm, air.toXNm, air.toYNm)
                val wireToSplit = findWireBridgeForAirwire(curSchematic, air) ?: continue

                val symFrom = curSchematic.symbols.firstOrNull { it.id == wireToSplit.fromSymbolId }
                val symTo = curSchematic.symbols.firstOrNull { it.id == wireToSplit.toSymbolId }
                val baseXUm = ((symFrom?.xUm ?: 50_000L) + (symTo?.xUm ?: 90_000L)) / 2L
                val baseYUm = ((symFrom?.yUm ?: 30_000L) + (symTo?.yUm ?: 30_000L)) / 2L
                var schYUm = baseYUm
                while (curSchematic.symbols.any { abs(it.xUm - baseXUm) < 9_500L && abs(it.yUm - schYUm) < 6_500L }) {
                    schYUm += 7_500L
                }

                for (candFpId in candidateJumperFpIds) {
                    val candDef = FootprintLibrary.findById(candFpId) ?: continue
                    val placements = findCleanJumperBridgePlacements(prevPcb, air, candFpId, candDef, maxCandidates = 2)
                    if (placements.isEmpty()) continue

                    val jumperSymbol = SymbolInstance(
                        id = jRef,
                        refDes = jRef,
                        typeId = "JUMPER_0R",
                        value = "0Ω",
                        footprintId = candFpId,
                        xUm = baseXUm,
                        yUm = schYUm,
                        rotationDeciDeg = 0,
                        mirrored = false,
                        properties = mapOf(AUTO_JUMPER_PROP to "true")
                    )
                    val trialSchematic = partitionNetAcrossJumper(
                        schematic = prevSchematic,
                        pcb = prevPcb,
                        air = air,
                        wireToSplit = wireToSplit,
                        jumperSymbol = jumperSymbol,
                        splitSuffix = "J${insertedJumpers.size + 1}"
                    )

                    for ((pIdx, placement) in placements.withIndex()) {
                        val prePlacedJumperFp = FootprintInstance(
                            id = "FP_$jRef",
                            symbolId = jRef,
                            refDes = jRef,
                            value = "0Ω",
                            footprintId = candFpId,
                            xNm = placement.first.xNm,
                            yNm = placement.first.yNm,
                            rotationDeciDeg = placement.second,
                            side = BoardSide.TOP,
                            isAutoJumper0R = true
                        )
                        val keptTracks = prevPcb.tracks.filterNot { it.netName == air.netName }
                        val syncedWithJumper = SyncSchematicToPcbUseCase.execute(
                            trialSchematic,
                            prevPcb.copy(
                                footprints = prevPcb.footprints + prePlacedJumperFp,
                                tracks = keptTracks,
                                vias = emptyList(),
                                teardrops = emptyList()
                            ),
                            removeOrphanedFootprints = true
                        ).updatedPcb

                        val orientedPcb = orientJumperPadsTowardTargets(syncedWithJumper, "FP_$jRef", candDef)
                        var candidateRouted = PcbAutoRouterUseCase.executeCompactAutoRoute(
                            pcb = orientedPcb,
                            includeGndPour = false,
                            singleLayerOnly = true,
                            repackPlacement = false,
                            preserveExistingTracks = true
                        )
                        var incDrc = PcbDrcEngine.analyze(candidateRouted)
                        // If local pad escape was blocked by an earlier track hugging a pad, allow fast rip-up re-route on top placement!
                        if (pIdx == 0 && incDrc.ratsnest.size >= prevRatsnestCount) {
                            val ripupRouted = PcbAutoRouterUseCase.executeCompactAutoRoute(
                                pcb = orientedPcb.copy(tracks = emptyList()),
                                includeGndPour = false,
                                singleLayerOnly = true,
                                repackPlacement = false,
                                preserveExistingTracks = false
                            )
                            val ripDrc = PcbDrcEngine.analyze(ripupRouted)
                            if (ripDrc.ratsnest.size < incDrc.ratsnest.size) {
                                candidateRouted = ripupRouted
                                incDrc = ripDrc
                            }
                        }
                        val incRouted = candidateRouted
                        val geomErrors = incDrc.markers.count {
                            it.severity == DrcSeverity.ERROR && it.ruleCode != DrcRuleCode.UNCONNECTED_NET
                        }
                        if (geomErrors == 0) {
                            if (incDrc.ratsnest.size < prevRatsnestCount) {
                                curSchematic = trialSchematic
                                curPcb = incRouted
                                curDrc = incDrc
                                jumperSeq++
                                insertedJumpers.add(jRef)
                                madeProgress = true
                                break@outerAir
                            }
                            if (steppingStoneCandidate == null && incDrc.ratsnest.size == prevRatsnestCount) {
                                val splitNetB = "${air.netName}_J${insertedJumpers.size + 1}"
                                val remNets = incDrc.ratsnest.map { it.netName }.toSet()
                                val oneHalfConnected = (air.netName !in remNets) xor (splitNetB !in remNets)
                                val remAir = incDrc.ratsnest.firstOrNull { it.netName == air.netName || it.netName.endsWith("_J${insertedJumpers.size + 1}") }
                                val remDist = remAir?.let { PcbGeometry.distancePointToPointNm(it.fromXNm, it.fromYNm, it.toXNm, it.toYNm) } ?: Long.MAX_VALUE
                                if (oneHalfConnected && remDist < (origAirDist * 85L) / 100L) {
                                    steppingStoneCandidate = Triple(trialSchematic, incRouted, incDrc)
                                }
                            }
                        }
                    }
                }
            }

            if (!madeProgress && steppingStoneCandidate != null) {
                curSchematic = steppingStoneCandidate.first
                curPcb = steppingStoneCandidate.second
                curDrc = steppingStoneCandidate.third
                jumperSeq++
                insertedJumpers.add(jRef)
                madeProgress = true
            }

            if (!madeProgress) {
                curSchematic = prevSchematic
                curPcb = prevPcb
                break
            }
        }

        // Apply DRC-safe Pad Teardrops for mechanical pad-neck reinforcement on 1-Layer PCB!
        if (enableTeardrops) {
            val teardrops = PcbTeardropGenerator.generate(curPcb)
            curPcb = curPcb.copy(teardrops = teardrops)
            curDrc = PcbDrcEngine.analyze(curPcb)
        }

        val erc = RunSchematicErcUseCase.execute(curSchematic)
        val finalDoc = doc.copy(
            schematic = curSchematic.copy(ercMarkers = erc),
            pcb = curPcb.copy(drcMarkers = curDrc.markers),
            updatedAtEpochMs = System.currentTimeMillis()
        )
        return SingleLayerJumperRouteResult(
            document = finalDoc,
            insertedJumpers = insertedJumpers,
            drcReport = curDrc
        )
    }

    /**
     * Cleanly splits [air]'s electrical net across [jumperSymbol] (`RJk`), including relabeling any
     * multi-drop branch wires and virtual GND/VCC PowerPorts on Side 2 so global rails never short around `RJk`!
     */
    private fun partitionNetAcrossJumper(
        schematic: SchematicDocument,
        pcb: PcbDocument,
        air: RatsnestAirwire,
        wireToSplit: SchematicWire,
        jumperSymbol: SymbolInstance,
        splitSuffix: String
    ): SchematicDocument {
        val jRef = jumperSymbol.id
        val netlist = GenerateNetlistUseCase.execute(schematic)
        val targetNet = netlist.nets.firstOrNull { it.name == air.netName }
        val splitNetB = "${air.netName}_$splitSuffix"
        val origNetLabel = wireToSplit.netLabel ?: air.netName

        val padMap = pcb.footprints.flatMap { fp ->
            FootprintLibrary.findById(fp.footprintId)?.let { fp.resolvePads(it) } ?: emptyList()
        }.associateBy { it.address }

        // Determine which symbol pins belong to Side 2 (closer/connected to air.to than air.from)
        val side2PinKeys = HashSet<String>()
        side2PinKeys.add("${wireToSplit.toSymbolId}.${wireToSplit.toPinId}")

        targetNet?.members?.forEach { m ->
            val key = "${m.symbolId}.${m.pinId}"
            if (key == "${wireToSplit.fromSymbolId}.${wireToSplit.fromPinId}") return@forEach
            if (key == "${wireToSplit.toSymbolId}.${wireToSplit.toPinId}") {
                side2PinKeys.add(key)
                return@forEach
            }
            val addr = "${m.refDes}.${m.padNumber}"
            val resolved = padMap[addr]
            if (resolved != null) {
                val dFrom = PcbGeometry.distancePointToPointNm(resolved.worldXNm, resolved.worldYNm, air.fromXNm, air.fromYNm)
                val dTo = PcbGeometry.distancePointToPointNm(resolved.worldXNm, resolved.worldYNm, air.toXNm, air.toYNm)
                if (dTo < dFrom) side2PinKeys.add(key)
            }
        }

        // Propagate Side 2 membership across remaining schematic wires (excluding wireToSplit) so virtual GND/VCC symbols follow their attached pin!
        val remWires = schematic.wires.filterNot { it.id == wireToSplit.id }
        var changed = true
        while (changed) {
            changed = false
            for (w in remWires) {
                val ka = "${w.fromSymbolId}.${w.fromPinId}"
                val kb = "${w.toSymbolId}.${w.toPinId}"
                if (ka == "${wireToSplit.fromSymbolId}.${wireToSplit.fromPinId}" || kb == "${wireToSplit.fromSymbolId}.${wireToSplit.fromPinId}") continue
                if (ka in side2PinKeys && kb !in side2PinKeys) {
                    side2PinKeys.add(kb); changed = true
                } else if (kb in side2PinKeys && ka !in side2PinKeys) {
                    side2PinKeys.add(ka); changed = true
                }
            }
        }

        val side2SymbolIds = side2PinKeys.map { it.substringBefore('.') }.toSet()
        val netPinSet = targetNet?.members?.map { "${it.symbolId}.${it.pinId}" }?.toSet() ?: emptySet()

        val updatedWires = remWires.map { w ->
            val ka = "${w.fromSymbolId}.${w.fromPinId}"
            val kb = "${w.toSymbolId}.${w.toPinId}"
            if (ka in side2PinKeys || kb in side2PinKeys) {
                w.copy(netLabel = splitNetB)
            } else if (ka in netPinSet || kb in netPinSet) {
                w.copy(netLabel = w.netLabel ?: origNetLabel)
            } else {
                w
            }
        } + listOf(
            SchematicWire(
                id = "${wireToSplit.id}_JA",
                fromSymbolId = wireToSplit.fromSymbolId,
                fromPinId = wireToSplit.fromPinId,
                toSymbolId = jRef,
                toPinId = "1",
                netLabel = origNetLabel
            ),
            SchematicWire(
                id = "${wireToSplit.id}_JB",
                fromSymbolId = jRef,
                fromPinId = "2",
                toSymbolId = wireToSplit.toSymbolId,
                toPinId = wireToSplit.toPinId,
                netLabel = splitNetB
            )
        )

        val updatedSymbols = schematic.symbols.map { sym ->
            if (sym.typeId == "GND" && sym.id in side2SymbolIds) {
                val prevOrig = sym.properties[ORIG_GND_PROP] ?: sym.properties["gndNet"].orEmpty()
                val nextProps = sym.properties.toMutableMap().apply {
                    put(ORIG_GND_PROP, prevOrig)
                    put("gndNet", splitNetB)
                }
                sym.copy(properties = nextProps)
            } else sym
        } + jumperSymbol

        val updatedPorts = schematic.powerPorts.map { pp ->
            val pKey = "${pp.symbolId}.${pp.pinId}"
            if (pKey in side2PinKeys || pp.symbolId in side2SymbolIds) {
                pp.copy(railName = if (pp.railName == "0" || pp.railName.startsWith("GNDNET_")) "GNDNET_$splitNetB" else splitNetB)
            } else pp
        }

        return schematic.copy(
            symbols = updatedSymbols,
            wires = updatedWires,
            powerPorts = updatedPorts
        )
    }

    private fun orientJumperPadsTowardTargets(pcb: PcbDocument, jumperFpInstanceId: String, def: FootprintDefinition): PcbDocument {
        val jFp = pcb.footprints.firstOrNull { it.id == jumperFpInstanceId } ?: return pcb
        val allOtherPads = pcb.footprints.filter { it.id != jumperFpInstanceId }.flatMap { fp ->
            FootprintLibrary.findById(fp.footprintId)?.let { fp.resolvePads(it) } ?: emptyList()
        }
        fun costForRot(rot: Int): Long {
            val cand = jFp.copy(rotationDeciDeg = rot)
            val jPads = cand.resolvePads(def)
            var sum = 0L
            for (jp in jPads) {
                val nearest = allOtherPads.filter { it.netName == jp.netName }
                    .minOfOrNull { PcbGeometry.distancePointToPointNm(jp.worldXNm, jp.worldYNm, it.worldXNm, it.worldYNm) } ?: 0L
                sum += nearest
            }
            return sum
        }
        val flippedRot = (jFp.rotationDeciDeg + 1800) % 3600
        val bestRot = if (costForRot(flippedRot) < costForRot(jFp.rotationDeciDeg)) flippedRot else jFp.rotationDeciDeg
        return pcb.copy(
            footprints = pcb.footprints.map { if (it.id == jumperFpInstanceId) it.copy(rotationDeciDeg = bestRot, isAutoJumper0R = true) else it }
        )
    }

    private fun findWireBridgeForAirwire(schematic: SchematicDocument, air: RatsnestAirwire): SchematicWire? {
        val refA = air.fromAddress.substringBefore('.')
        val padA = air.fromAddress.substringAfter('.', "")
        val refB = air.toAddress.substringBefore('.')
        val padB = air.toAddress.substringAfter('.', "")

        val netlist = GenerateNetlistUseCase.execute(schematic)
        val targetNet = netlist.nets.firstOrNull { it.name == air.netName }
        val allowedPinKeys: Set<String>? = targetNet?.members?.map { "${it.symbolId}.${it.pinId}" }?.toSet()

        val startPinKey = targetNet?.members?.firstOrNull {
            (it.refDes == refA || it.symbolId == refA) && (padA.isBlank() || it.padNumber == padA)
        }?.let { "${it.symbolId}.${it.pinId}" }
        val goalPinKey = targetNet?.members?.firstOrNull {
            (it.refDes == refB || it.symbolId == refB) && (padB.isBlank() || it.padNumber == padB)
        }?.let { "${it.symbolId}.${it.pinId}" }

        val candidateWires = schematic.wires.filter { w ->
            val ka = "${w.fromSymbolId}.${w.fromPinId}"
            val kb = "${w.toSymbolId}.${w.toPinId}"
            if (allowedPinKeys != null) {
                ka in allowedPinKeys && kb in allowedPinKeys
            } else {
                w.netLabel == air.netName
            }
        }

        if (startPinKey != null && goalPinKey != null && candidateWires.isNotEmpty()) {
            // Pin-accurate BFS along wires of THIS exact net from startPinKey to goalPinKey!
            val queue = ArrayDeque<String>()
            val parentWire = HashMap<String, SchematicWire>()
            val visited = HashSet<String>()
            queue.add(startPinKey)
            visited.add(startPinKey)

            while (queue.isNotEmpty()) {
                val cur = queue.removeFirst()
                if (cur == goalPinKey) break
                for (w in candidateWires) {
                    val ka = "${w.fromSymbolId}.${w.fromPinId}"
                    val kb = "${w.toSymbolId}.${w.toPinId}"
                    val next = when (cur) {
                        ka -> kb
                        kb -> ka
                        else -> null
                    } ?: continue
                    if (visited.add(next)) {
                        parentWire[next] = w
                        queue.add(next)
                    }
                }
            }
            parentWire[goalPinKey]?.let { return it }
        }

        return candidateWires.firstOrNull()
            ?: schematic.wires.firstOrNull { it.netLabel == air.netName }
    }

    private fun findCleanJumperBridgePlacements(
        pcb: PcbDocument,
        air: RatsnestAirwire,
        jumperFpId: String,
        jumperDef: FootprintDefinition,
        maxCandidates: Int = 5
    ): List<Pair<PointNm, Int>> {
        val bounds = pcb.boardOutline.boundsNm()
        val existingBoxes = pcb.footprints.mapNotNull { fp ->
            FootprintLibrary.findById(fp.footprintId)?.let { fp.courtyardBoxNm(it) }
        }
        val existingPads = pcb.footprints.flatMap { fp ->
            FootprintLibrary.findById(fp.footprintId)?.let { fp.resolvePads(it) } ?: emptyList()
        }
        val rules = pcb.rules

        fun isCandidateValid(cx: Long, cy: Long, rot: Int): Boolean {
            val candFp = FootprintInstance("TMP_J", null, "RJ", "0Ω", jumperFpId, cx, cy, rot, BoardSide.TOP)
            val cBox = candFp.courtyardBoxNm(jumperDef)
            val edgeMargin = UnitsNm.mm(0.5)
            if (cBox.minXNm < bounds.minXNm + edgeMargin || cBox.maxXNm > bounds.maxXNm - edgeMargin ||
                cBox.minYNm < bounds.minYNm + edgeMargin || cBox.maxYNm > bounds.maxYNm - edgeMargin
            ) {
                return false
            }
            if (existingBoxes.any { it.intersects(cBox, UnitsNm.mm(0.02)) }) return false

            val jPads = candFp.resolvePads(jumperDef)
            if (jPads.size < 2) return false
            // Must physically bridge over at least 1 foreign F.Cu track!
            val bridgesForeign = pcb.tracks.any { tr ->
                tr.netName != air.netName &&
                    PcbGeometry.distanceSegmentToSegmentNm(
                        jPads[0].worldXNm, jPads[0].worldYNm,
                        jPads[1].worldXNm, jPads[1].worldYNm,
                        tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm
                    ) == 0L
            }
            if (!bridgesForeign) return false

            for (jp in jPads) {
                val jpBox = jp.boundsNm()
                for (ep in existingPads) {
                    if (PcbGeometry.distanceSegmentToBoxNm(jpBox.minXNm, jpBox.minYNm, jpBox.maxXNm, jpBox.maxYNm, ep.boundsNm()) < rules.minClearanceNm + UnitsNm.mm(0.20)) {
                        return false
                    }
                }
                for (tr in pcb.tracks) {
                    if (tr.netName == air.netName) continue
                    val req = max(rules.minClearanceNm, rules.classForNet(tr.netName).clearanceNm) + tr.widthNm / 2L + UnitsNm.mm(0.05)
                    if (PcbGeometry.distanceSegmentToBoxNm(tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm, jpBox) < req) {
                        return false
                    }
                }
            }
            return true
        }

        // Sort foreign F.Cu tracks by proximity to the unrouted airwire chord (from -> to)
        val midAirX = (air.fromXNm + air.toXNm) / 2L
        val midAirY = (air.fromYNm + air.toYNm) / 2L
        val crossedTracks = pcb.tracks
            .filter { it.netName != air.netName }
            .sortedWith(
                compareBy<TrackSegment> { tr ->
                    PcbGeometry.distanceSegmentToSegmentNm(
                        air.fromXNm, air.fromYNm, air.toXNm, air.toYNm,
                        tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm
                    )
                }.thenBy { tr ->
                    PcbGeometry.distancePointToSegmentNm(midAirX, midAirY, tr.startXNm, tr.startYNm, tr.endXNm, tr.endYNm)
                }
            )
            .take(24)

        val results = ArrayList<Pair<PointNm, Int>>(maxCandidates)
        val slideOffsetsNm = listOf(0L, UnitsNm.mm(0.635), -UnitsNm.mm(0.635), UnitsNm.mm(1.27), -UnitsNm.mm(1.27), UnitsNm.mm(1.905), -UnitsNm.mm(1.905))
        for (tr in crossedTracks) {
            val tdx = abs(tr.endXNm - tr.startXNm)
            val tdy = abs(tr.endYNm - tr.startYNm)
            val primaryRot = if (tdx >= tdy) 900 else 0
            for (frac in listOf(0.50, 0.30, 0.70, 0.15, 0.85)) {
                val baseX = (tr.startXNm + (tr.endXNm - tr.startXNm) * frac).roundToLong()
                val baseY = (tr.startYNm + (tr.endYNm - tr.startYNm) * frac).roundToLong()
                for (perpShift in slideOffsetsNm) {
                    val mx = UnitsNm.snapToGrid(if (tdx >= tdy) baseX else baseX + perpShift, 317_500L)
                    val my = UnitsNm.snapToGrid(if (tdx >= tdy) baseY + perpShift else baseY, 317_500L)
                    for (rot in listOf(primaryRot, (primaryRot + 900) % 1800)) {
                        if (results.any { PcbGeometry.distancePointToPointNm(it.first.xNm, it.first.yNm, mx, my) < UnitsNm.mm(2.2) }) continue
                        if (isCandidateValid(mx, my, rot)) {
                            results.add(PointNm(mx, my) to rot)
                            if (results.size >= maxCandidates) return results
                        }
                    }
                }
            }
        }
        return results
    }
}
