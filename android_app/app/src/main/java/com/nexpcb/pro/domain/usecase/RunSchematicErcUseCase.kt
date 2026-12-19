package com.nexpcb.pro.domain.usecase

import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.domain.model.*
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.Pin

/**
 * Electrical Rule Check (ERC) on SchematicDocument:
 * - Missing reference ground ("0")
 * - Output-to-output pin conflict on same net
 * - Shorted power rail to ground
 * - Unconnected required pins & floating components
 * - Missing PCB footprint assignment on PCB-capable symbols
 */
object RunSchematicErcUseCase {

    fun inferPinElectricalType(typeId: String, pin: Pin): PinElectricalType {
        if (typeId == "GND") return PinElectricalType.POWER_IN
        if (typeId in setOf("VCC", "VCLOCK")) return PinElectricalType.POWER_OUT
        if (typeId in setOf("VDC", "VAC", "BATTERY", "VPULSE")) {
            return if (pin.isOutput || pin.id == "2") PinElectricalType.POWER_OUT else PinElectricalType.POWER_IN
        }
        val pid = pin.id.uppercase()
        if (pid in setOf("VCC", "VDD", "VIN", "V+", "V-", "GND", "3V3", "VM")) {
            return PinElectricalType.POWER_IN
        }
        if (pin.isOutput || pid in setOf("OUT", "Y", "1Y", "2Y", "Q", "QN", "Q0", "Q1", "Q2", "Q3", "SW")) {
            return PinElectricalType.OUTPUT
        }
        if (typeId.startsWith("GATE_") || typeId.startsWith("IC_74HC") || typeId.startsWith("OPAMP") || typeId == "COMP_LM393") {
            return PinElectricalType.INPUT
        }
        return PinElectricalType.PASSIVE
    }

    fun execute(schematic: SchematicDocument): List<ErcMarker> {
        val markers = mutableListOf<ErcMarker>()
        if (schematic.symbols.isEmpty()) {
            markers.add(ErcMarker("ERC_EMPTY", ErcSeverity.ERROR, "EMPTY_SHEET", "Schematic sheet has no symbols."))
            return markers
        }

        val hasGlobalGnd = schematic.symbols.any {
            it.typeId == "GND" && it.properties["gndNet"]?.trim().isNullOrEmpty()
        }
        if (!hasGlobalGnd) {
            markers.add(
                ErcMarker(
                    id = "ERC_NO_GND",
                    severity = ErcSeverity.ERROR,
                    code = "MISSING_GROUND",
                    message = "Missing global Ground (0V) reference symbol."
                )
            )
        }

        val netlist = GenerateNetlistUseCase.execute(schematic)
        val symMap = schematic.symbols.associateBy { it.id }

        // Track connected pins
        val connectedPinKeys = mutableSetOf<String>()
        netlist.nets.forEach { net ->
            if (net.members.size >= 2) {
                net.members.forEach { m -> connectedPinKeys.add("${m.symbolId}.${m.pinId}") }
            }

            // Check multiple OUTPUT pins shorted on the same net
            val outputsOnNet = net.members.filter { m ->
                val sym = symMap[m.symbolId] ?: return@filter false
                val def = ComponentLibrary.findDefinition(sym.typeId)
                val pin = def.pins.find { it.id == m.pinId } ?: return@filter false
                inferPinElectricalType(sym.typeId, pin) == PinElectricalType.OUTPUT
            }
            if (outputsOnNet.size >= 2) {
                val names = outputsOnNet.joinToString(", ") { "${it.refDes}.${it.pinId}" }
                markers.add(
                    ErcMarker(
                        id = "ERC_OUT_${net.name}",
                        severity = ErcSeverity.ERROR,
                        code = "OUTPUT_CONFLICT",
                        message = "Multiple output pins shorted together on net '${net.name}': $names",
                        symbolId = outputsOnNet.first().symbolId,
                        pinId = outputsOnNet.first().pinId
                    )
                )
            }

            // Check POWER_OUT shorted directly to Ground "0"
            if (net.name == "0" || net.name == "GND") {
                val pwrOuts = net.members.filter { m ->
                    val sym = symMap[m.symbolId] ?: return@filter false
                    val def = ComponentLibrary.findDefinition(sym.typeId)
                    val pin = def.pins.find { it.id == m.pinId } ?: return@filter false
                    inferPinElectricalType(sym.typeId, pin) == PinElectricalType.POWER_OUT
                }
                if (pwrOuts.isNotEmpty()) {
                    val p0 = pwrOuts.first()
                    markers.add(
                        ErcMarker(
                            id = "ERC_PWR_SHORT_${p0.symbolId}",
                            severity = ErcSeverity.ERROR,
                            code = "POWER_SHORT_TO_GND",
                            message = "Power output ${p0.refDes}.${p0.pinId} is shorted directly to Ground!",
                            symbolId = p0.symbolId,
                            pinId = p0.pinId
                        )
                    )
                }
            }
        }

        // Check unconnected pins & missing footprints
        schematic.symbols.forEach { sym ->
            val def = ComponentLibrary.findDefinition(sym.typeId)
            if (def.isPcbCapable && (sym.footprintId.isNullOrBlank() || FootprintLibrary.findById(sym.footprintId) == null)) {
                markers.add(
                    ErcMarker(
                        id = "ERC_FP_${sym.id}",
                        severity = ErcSeverity.WARNING,
                        code = "UNASSIGNED_FOOTPRINT",
                        message = "Symbol ${sym.refDes} (${def.displayName}) has no valid PCB footprint assigned.",
                        symbolId = sym.id
                    )
                )
            }

            val connectedCount = def.pins.count { p -> connectedPinKeys.contains("${sym.id}.${p.id}") }
            if (connectedCount == 0) {
                markers.add(
                    ErcMarker(
                        id = "ERC_FLOAT_${sym.id}",
                        severity = ErcSeverity.WARNING,
                        code = "FLOATING_SYMBOL",
                        message = "Symbol ${sym.refDes} has no connected pins.",
                        symbolId = sym.id
                    )
                )
            } else if (def.pins.size == 2 && connectedCount == 1) {
                val openPin = def.pins.first { !connectedPinKeys.contains("${sym.id}.${it.id}") }
                markers.add(
                    ErcMarker(
                        id = "ERC_OPEN_${sym.id}_${openPin.id}",
                        severity = ErcSeverity.WARNING,
                        code = "UNCONNECTED_PIN",
                        message = "Pin ${sym.refDes}.${openPin.id} is unconnected.",
                        symbolId = sym.id,
                        pinId = openPin.id
                    )
                )
            }
        }

        return markers
    }
}
