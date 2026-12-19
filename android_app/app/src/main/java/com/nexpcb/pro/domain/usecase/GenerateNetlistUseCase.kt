package com.nexpcb.pro.domain.usecase

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.model.ComponentLibrary

object GenerateNetlistUseCase {

    fun execute(schematic: SchematicDocument): Netlist {
        if (schematic.symbols.isEmpty()) return Netlist()

        val parent = linkedMapOf<String, String>()
        val explicitNames = linkedMapOf<String, String>()

        fun find(x: String): String {
            val p = parent.getOrPut(x) { x }
            if (p == x) return x
            val r = find(p)
            parent[x] = r
            return r
        }

        fun union(a: String, b: String) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) {
                // Keep explicit rail "0" as canonical root when present
                when {
                    explicitNames[ra] == "0" -> parent[rb] = ra
                    explicitNames[rb] == "0" -> parent[ra] = rb
                    explicitNames.containsKey(ra) && !explicitNames.containsKey(rb) -> parent[rb] = ra
                    explicitNames.containsKey(rb) && !explicitNames.containsKey(ra) -> parent[ra] = rb
                    else -> parent[rb] = ra
                }
            }
        }

        val symbolMap = schematic.symbols.associateBy { it.id }

        // 1. Register all symbol pins
        schematic.symbols.forEach { sym ->
            val def = ComponentLibrary.findDefinition(sym.typeId)
            def.pins.forEach { pin ->
                val key = "${sym.id}.${pin.id}"
                parent[key] = key
            }
            if (sym.typeId == "GND") {
                val gndNet = sym.properties["gndNet"]?.trim().orEmpty()
                val rail = if (gndNet.isEmpty()) "0" else "GNDNET_$gndNet"
                def.pins.forEach { pin ->
                    val key = "${sym.id}.${pin.id}"
                    explicitNames[key] = rail
                    parent["RAIL:$rail"] = "RAIL:$rail"
                    explicitNames["RAIL:$rail"] = rail
                    union("RAIL:$rail", key)
                }
            } else if (sym.typeId == "VCC") {
                val vStr = sym.properties["voltageStr"]?.trim().ifNullOrBlank { "12V" }
                val rail = "VCC_$vStr"
                def.pins.forEach { pin ->
                    val key = "${sym.id}.${pin.id}"
                    parent["RAIL:$rail"] = "RAIL:$rail"
                    explicitNames["RAIL:$rail"] = rail
                    union("RAIL:$rail", key)
                }
            }
        }

        // 2. PowerPorts
        schematic.powerPorts.forEach { pp ->
            val sym = symbolMap[pp.symbolId] ?: return@forEach
            val pinKey = "${sym.id}.${pp.pinId}"
            if (parent.containsKey(pinKey)) {
                val railKey = "RAIL:${pp.railName}"
                parent.putIfAbsent(railKey, railKey)
                explicitNames[railKey] = pp.railName
                union(railKey, pinKey)
            }
        }

        // 3. Explicit NetLabels attached to pins
        schematic.netLabels.forEach { nl ->
            if (nl.attachedSymbolId != null && nl.attachedPinId != null) {
                val pinKey = "${nl.attachedSymbolId}.${nl.attachedPinId}"
                if (parent.containsKey(pinKey)) {
                    val labelKey = "LABEL:${nl.name}"
                    parent.putIfAbsent(labelKey, labelKey)
                    explicitNames[labelKey] = nl.name
                    union(labelKey, pinKey)
                }
            }
        }

        // 4. Wires
        schematic.wires.forEach { w ->
            if (w.fromPinId.isBlank() || w.toPinId.isBlank()) return@forEach
            val a = "${w.fromSymbolId}.${w.fromPinId}"
            val b = "${w.toSymbolId}.${w.toPinId}"
            if (!parent.containsKey(a) || !parent.containsKey(b)) return@forEach
            if (!w.netLabel.isNullOrBlank()) {
                val labelKey = "LABEL:${w.netLabel}"
                parent.putIfAbsent(labelKey, labelKey)
                explicitNames.putIfAbsent(labelKey, w.netLabel)
                union(labelKey, a)
                union(labelKey, b)
            } else {
                union(a, b)
            }
        }

        // 5. Group pins by connected root & check unassigned footprints
        val unassigned = mutableListOf<String>()
        val groups = linkedMapOf<String, MutableList<NetMember>>()

        schematic.symbols.forEach { sym ->
            val def = ComponentLibrary.findDefinition(sym.typeId)
            val isVirtual = !def.isPcbCapable
            if (!isVirtual) {
                if (sym.footprintId.isNullOrBlank() || FootprintLibrary.findById(sym.footprintId) == null) {
                    unassigned.add(sym.refDes)
                }
            }
            def.pins.forEachIndexed { idx, pin ->
                val pinKey = "${sym.id}.${pin.id}"
                val root = find(pinKey)
                val padNum = FootprintLibrary.mapPinToPadNumber(sym.typeId, pin.id, idx, sym.footprintId)
                groups.getOrPut(root) { mutableListOf() }.add(
                    NetMember(
                        symbolId = sym.id,
                        refDes = sym.refDes,
                        pinId = pin.id,
                        footprintId = sym.footprintId,
                        padNumber = padNum,
                        isVirtualOnly = isVirtual
                    )
                )
            }
        }

        // 6. Emit only nets with >=2 total members (or explicit named rails with >=1 physical pad)
        val nets = mutableListOf<Net>()
        val usedNames = mutableSetOf<String>()

        for ((root, members) in groups) {
            val hasExplicit = explicitNames.containsKey(root)
            if (members.size < 2 && !hasExplicit) continue

            val firstPhysical = members.firstOrNull { !it.isVirtualOnly } ?: members.first()
            var baseName = explicitNames[root]
                ?: "Net-(${firstPhysical.refDes}-Pad${firstPhysical.padNumber})"
            if (!usedNames.add(baseName)) {
                var suffix = 2
                while (!usedNames.add("${baseName}_$suffix")) suffix++
                baseName = "${baseName}_$suffix"
            }

            val isPower = baseName == "0" || baseName == "GND" ||
                baseName.startsWith("VCC", ignoreCase = true) ||
                baseName.startsWith("+")
            nets.add(
                Net(
                    name = baseName,
                    netClass = if (isPower) "POWER" else "DEFAULT",
                    members = members
                )
            )
        }

        return Netlist(
            nets = nets.sortedBy { it.name },
            unassignedPcbSymbols = unassigned
        )
    }

    private inline fun String?.ifNullOrBlank(defaultValue: () -> String): String =
        if (this.isNullOrBlank()) defaultValue() else this
}
