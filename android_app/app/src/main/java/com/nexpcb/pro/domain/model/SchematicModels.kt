package com.nexpcb.pro.domain.model

enum class PinElectricalType {
    PASSIVE,
    INPUT,
    OUTPUT,
    BIDIRECTIONAL,
    POWER_IN,
    POWER_OUT,
    OPEN_COLLECTOR,
    UNSPECIFIED
}

enum class ErcSeverity {
    ERROR,
    WARNING,
    INFO
}

data class SheetMetadata(
    val title: String = "Main Sheet",
    val revision: String = "1.0",
    val author: String = "NexPCB Pro User",
    val pageSize: String = "A4"
)

data class SymbolInstance(
    val id: String,
    val refDes: String,
    val typeId: String,
    val value: String,
    val footprintId: String?,
    val xUm: Long,
    val yUm: Long,
    val rotationDeciDeg: Int = 0,
    val mirrored: Boolean = false,
    val properties: Map<String, String> = emptyMap()
)

data class SchematicWire(
    val id: String,
    val fromSymbolId: String,
    val fromPinId: String,
    val toSymbolId: String,
    val toPinId: String,
    val netLabel: String? = null
)

data class Junction(
    val id: String,
    val xUm: Long,
    val yUm: Long,
    val netName: String
)

data class NetLabel(
    val id: String,
    val name: String,
    val xUm: Long,
    val yUm: Long,
    val attachedSymbolId: String? = null,
    val attachedPinId: String? = null
)

data class PowerPort(
    val id: String,
    val railName: String,
    val symbolId: String,
    val pinId: String
)

data class ErcMarker(
    val id: String,
    val severity: ErcSeverity,
    val code: String,
    val message: String,
    val symbolId: String? = null,
    val pinId: String? = null
)

data class SchematicDocument(
    val sheetMetadata: SheetMetadata = SheetMetadata(),
    val symbols: List<SymbolInstance> = emptyList(),
    val wires: List<SchematicWire> = emptyList(),
    val junctions: List<Junction> = emptyList(),
    val netLabels: List<NetLabel> = emptyList(),
    val powerPorts: List<PowerPort> = emptyList(),
    val ercMarkers: List<ErcMarker> = emptyList()
)

data class NetMember(
    val symbolId: String,
    val refDes: String,
    val pinId: String,
    val footprintId: String?,
    val padNumber: String,
    val isVirtualOnly: Boolean = false
)

data class Net(
    val name: String,
    val netClass: String = "DEFAULT",
    val members: List<NetMember> = emptyList()
)

data class Netlist(
    val nets: List<Net> = emptyList(),
    val unassignedPcbSymbols: List<String> = emptyList()
)
