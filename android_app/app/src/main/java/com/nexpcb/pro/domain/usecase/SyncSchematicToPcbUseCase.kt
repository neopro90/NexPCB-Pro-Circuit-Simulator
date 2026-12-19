package com.nexpcb.pro.domain.usecase

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.model.ComponentLibrary
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

data class EngineeringChangeOrder(
    val addedFootprints: List<String> = emptyList(),
    val updatedFootprints: List<String> = emptyList(),
    val orphanedFootprints: List<String> = emptyList(),
    val unassignedSchematicSymbols: List<String> = emptyList(),
    val conflictedTrackIds: List<String> = emptyList(),
    val netCount: Int = 0
) {
    val hasIssues: Boolean
        get() = orphanedFootprints.isNotEmpty() ||
            unassignedSchematicSymbols.isNotEmpty() ||
            conflictedTrackIds.isNotEmpty()
}

data class SyncPcbResult(
    val updatedPcb: PcbDocument,
    val netlist: Netlist,
    val eco: EngineeringChangeOrder
)

/**
 * Synchronizes SchematicDocument -> PcbDocument via canonical Netlist ("Update PCB from Schematic").
 * - First sync creates a properly sized 2-layer BoardOutline and initial grid placement.
 * - Subsequent syncs preserve existing footprint positions/rotations/sides AND user tracks/vias,
 *   marking orphaned footprints and track net conflicts without silently deleting user copper.
 */
object SyncSchematicToPcbUseCase {

    fun execute(
        schematic: SchematicDocument,
        currentPcb: PcbDocument,
        removeOrphanedFootprints: Boolean = false
    ): SyncPcbResult {
        val netlist = GenerateNetlistUseCase.execute(schematic)

        // Build map: symbolId -> (padNumber -> netName)
        val padNetsBySymbol = linkedMapOf<String, MutableMap<String, String>>()
        netlist.nets.forEach { net ->
            net.members.filter { !it.isVirtualOnly }.forEach { member ->
                padNetsBySymbol
                    .getOrPut(member.symbolId) { linkedMapOf() }[member.padNumber] = net.name
            }
        }

        val pcbCapableSymbols = schematic.symbols.filter { sym ->
            val def = ComponentLibrary.findDefinition(sym.typeId)
            def.isPcbCapable && !sym.footprintId.isNullOrBlank() && FootprintLibrary.findById(sym.footprintId) != null
        }

        val existingBySymbolId = currentPcb.footprints
            .filter { it.symbolId != null }
            .associateBy { it.symbolId!! }

        val addedRefs = mutableListOf<String>()
        val updatedRefs = mutableListOf<String>()
        val orphanedRefs = mutableListOf<String>()

        // Compute compact shelf placement based on actual footprint courtyards when initializing PCB
        val cols = max(2, ceil(sqrt(pcbCapableSymbols.size.toDouble())).toInt())
        val marginNm = UnitsNm.mm(6.0)
        val gapXNm = UnitsNm.mm(3.2)
        val gapYNm = UnitsNm.mm(3.2)

        // Pre-pack new symbols into compact rows using real courtyard widths/heights (preserving rotationDeciDeg = 0)
        val plannedPositions = linkedMapOf<String, PointNm>()
        var cursorX = marginNm
        var cursorY = marginNm
        var rowHeight = 0L
        var maxRowRight = UnitsNm.mm(30.0)
        var colInRow = 0
        pcbCapableSymbols.forEach { sym ->
            val fpDef = FootprintLibrary.findById(sym.footprintId) ?: return@forEach
            val cw = fpDef.courtyardWidthNm
            val ch = fpDef.courtyardHeightNm
            if (colInRow >= cols) {
                cursorX = marginNm
                cursorY += rowHeight + gapYNm
                rowHeight = 0L
                colInRow = 0
            }
            val cx = UnitsNm.snapToGrid(cursorX + cw / 2L, UnitsNm.mm(0.635))
            val cy = UnitsNm.snapToGrid(cursorY + max(ch, rowHeight) / 2L, UnitsNm.mm(0.635))
            plannedPositions[sym.id] = PointNm(cx, cy)
            cursorX = cx + cw / 2L + gapXNm
            if (cursorX > maxRowRight) maxRowRight = cursorX
            if (ch > rowHeight) rowHeight = ch
            colInRow++
        }
        val compactW = max(UnitsNm.mm(28.0), maxRowRight - gapXNm + marginNm)
        val compactH = max(UnitsNm.mm(22.0), cursorY + rowHeight + marginNm)

        val boardOutline = if (currentPcb.initialized && currentPcb.boardOutline.primitives.isNotEmpty()) {
            currentPcb.boardOutline
        } else {
            BoardOutline.rectangle(0L, 0L, compactW, compactH)
        }
        val boardBounds = boardOutline.boundsNm()

        val nextFootprints = mutableListOf<FootprintInstance>()
        val occupiedBoxes = mutableListOf<BoxNm>()

        // First preserve existing footprints that still match schematic symbols
        pcbCapableSymbols.forEach { sym ->
            val existing = existingBySymbolId[sym.id]
            val newPadNets = padNetsBySymbol[sym.id]?.toMap() ?: emptyMap()
            val fpId = sym.footprintId!!
            val fpDef = FootprintLibrary.findById(fpId)!!

            if (existing != null) {
                val changed = existing.footprintId != fpId ||
                    existing.value != sym.value ||
                    existing.refDes != sym.refDes ||
                    existing.padNets != newPadNets
                if (changed) updatedRefs.add(sym.refDes)
                val updatedFp = existing.copy(
                    refDes = sym.refDes,
                    value = sym.value,
                    footprintId = fpId,
                    padNets = newPadNets,
                    isOrphanedFromSchematic = false
                )
                nextFootprints.add(updatedFp)
                occupiedBoxes.add(updatedFp.courtyardBoxNm(fpDef))
            }
        }

        // Place newly added symbols into compact non-overlapping positions
        var fallbackStep = 0
        pcbCapableSymbols.forEach { sym ->
            if (existingBySymbolId.containsKey(sym.id)) return@forEach
            val fpId = sym.footprintId!!
            val fpDef = FootprintLibrary.findById(fpId)!!
            val newPadNets = padNetsBySymbol[sym.id]?.toMap() ?: emptyMap()
            val planned = plannedPositions[sym.id] ?: PointNm(marginNm + UnitsNm.mm(8.0), marginNm + UnitsNm.mm(8.0))

            var candidateFp = FootprintInstance(
                id = "FP_${sym.id}",
                symbolId = sym.id,
                refDes = sym.refDes,
                value = sym.value,
                footprintId = fpId,
                xNm = boardBounds.minXNm + planned.xNm,
                yNm = boardBounds.minYNm + planned.yNm,
                rotationDeciDeg = 0,
                side = BoardSide.TOP,
                padNets = newPadNets,
                isOrphanedFromSchematic = false
            )
            var attempts = 0
            while (attempts < 200 && occupiedBoxes.any { it.intersects(candidateFp.courtyardBoxNm(fpDef), UnitsNm.mm(0.8)) }) {
                fallbackStep++
                attempts++
                val c = fallbackStep % cols
                val r = fallbackStep / cols
                candidateFp = candidateFp.copy(
                    xNm = UnitsNm.snapToGrid(boardBounds.minXNm + marginNm + c * UnitsNm.mm(14.0), UnitsNm.mm(0.635)),
                    yNm = UnitsNm.snapToGrid(boardBounds.minYNm + marginNm + r * UnitsNm.mm(10.0), UnitsNm.mm(0.635))
                )
            }

            nextFootprints.add(candidateFp)
            occupiedBoxes.add(candidateFp.courtyardBoxNm(fpDef))
            addedRefs.add(sym.refDes)
        }

        // Handle footprints in PCB whose symbol was deleted in schematic
        val activeSymbolIds = pcbCapableSymbols.map { it.id }.toSet()
        currentPcb.footprints.forEach { oldFp ->
            if (oldFp.symbolId == null || oldFp.symbolId !in activeSymbolIds) {
                orphanedRefs.add(oldFp.refDes)
                if (!removeOrphanedFootprints) {
                    nextFootprints.add(oldFp.copy(isOrphanedFromSchematic = true))
                }
            }
        }

        // Validate existing tracks & vias against updated pad nets (do NOT delete user copper; flag conflict!)
        val validNetNames = netlist.nets.map { it.name }.toSet()
        val allResolvedPads = nextFootprints.flatMap { fp ->
            val def = FootprintLibrary.findById(fp.footprintId) ?: return@flatMap emptyList()
            fp.resolvePads(def)
        }

        val conflictedTrackIds = mutableListOf<String>()
        val updatedTracks = currentPcb.tracks.map { tr ->
            val netMissing = tr.netName.isNotBlank() && tr.netName !in validNetNames
            val touchesWrongPad = allResolvedPads.any { pad ->
                (tr.layer in pad.layers) &&
                    pad.netName.isNotBlank() &&
                    pad.netName != tr.netName &&
                    (pad.boundsNm().contains(PointNm(tr.startXNm, tr.startYNm)) ||
                        pad.boundsNm().contains(PointNm(tr.endXNm, tr.endYNm)))
            }
            val conflict = netMissing || touchesWrongPad
            if (conflict) conflictedTrackIds.add(tr.id)
            tr.copy(hasNetConflict = conflict)
        }

        val updatedVias = currentPcb.vias.map { v ->
            val conflict = v.netName.isNotBlank() && v.netName !in validNetNames
            v.copy(hasNetConflict = conflict)
        }

        val updatedPcb = currentPcb.copy(
            initialized = true,
            boardOutline = boardOutline,
            footprints = nextFootprints,
            tracks = updatedTracks,
            vias = updatedVias
        )

        val eco = EngineeringChangeOrder(
            addedFootprints = addedRefs,
            updatedFootprints = updatedRefs,
            orphanedFootprints = orphanedRefs,
            unassignedSchematicSymbols = netlist.unassignedPcbSymbols,
            conflictedTrackIds = conflictedTrackIds,
            netCount = netlist.nets.size
        )

        return SyncPcbResult(updatedPcb = updatedPcb, netlist = netlist, eco = eco)
    }
}
