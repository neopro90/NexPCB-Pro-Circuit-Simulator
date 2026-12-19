# Pocket Proteus — Canonical PCB & Schematic Data Model (`docs/PCB_DATA_MODEL.md`)

## 1. Units & Coordinate System

- **Canonical Physical Unit**: **Nanometres (`Long`, suffix `Nm`)**.
  - `1 mm = 1_000_000L nm`
  - `1 µm = 1_000L nm`
  - `1 mil (0.001 inch) = 25_400L nm`
  - `1 inch = 25_400_000L nm`
- **Coordinate Frame**:
  - Origin `(0, 0)` is top-left of workspace in internal coordinates; `GerberExporter` and `CentroidExporter` emit standard right-handed Cartesian millimetres (`+X` right, `+Y` up, negated Y relative to top-left origin so physical geometry is never mirrored).
  - Angles are stored in **decidegrees (`Int`, `0..3599`, where `900 = 90.0°`, `450 = 45.0°`)** to avoid `Float` drift.

---

## 2. Entity Hierarchy & Relationships

### 2.1. `ProjectDocument` (Root Container)
| Field | Type | Description |
| :--- | :--- | :--- |
| `projectId` | `String` | Stable UUID / slug identifier |
| `projectName` | `String` | Human-readable title |
| `schemaVersion` | `Int` | Current version = `3` |
| `createdAtEpochMs` | `Long` | Creation timestamp |
| `updatedAtEpochMs` | `Long` | Last save timestamp |
| `schematic` | `SchematicDocument` | Logical schematic sheet(s) |
| `pcb` | `PcbDocument` | Physical 2-layer PCB layout |

### 2.2. `SchematicDocument`
- **`SymbolInstance`**: `id`, `refDes` (e.g. `R1`, `U1`), `typeId`, `value`, `footprintId: String?`, `xUm: Long`, `yUm: Long`, `rotationDeciDeg: Int`, `mirrored: Boolean`, `properties: Map<String, String>`.
- **`SchematicWire`**: `id`, `fromSymbolId`, `fromPinId`, `toSymbolId`, `toPinId`, `netLabel: String?`.
- **`Junction`**: `id`, `xUm: Long`, `yUm: Long`, `netName: String`.
- **`NetLabel`**: `id`, `name`, `xUm: Long`, `yUm: Long`.
- **`PowerPort`**: `id`, `railName` (`GND`, `+5V`, `+12V`, `VCC`), `symbolId`, `pinId`.
- **`SheetMetadata`**: `title`, `revision`, `author`, `pageSize` (`A4`).
- **`ErcMarker`**: `id`, `severity` (`ERROR`, `WARNING`, `INFO`), `code`, `message`, `symbolId`, `pinId`.

### 2.3. `Netlist` (Canonical Connectivity)
- **`Net`**: `name: String`, `netClass: String` (`DEFAULT`, `POWER`, `SIGNAL`), `members: List<NetMember>`.
- **`NetMember`**: `symbolId: String`, `refDes: String`, `pinId: String`, `footprintId: String?`, `padNumber: String`.

### 2.4. `PcbDocument`
- **`LayerId` (Enum)**:
  - `F_CU` (`F.Cu` — Top Copper)
  - `B_CU` (`B.Cu` — Bottom Copper)
  - `F_MASK` (`F.Mask` — Top Solder Mask)
  - `B_MASK` (`B.Mask` — Bottom Solder Mask)
  - `F_SILKS` (`F.SilkS` — Top Silkscreen)
  - `B_SILKS` (`B.SilkS` — Bottom Silkscreen)
  - `EDGE_CUTS` (`Edge.Cuts` — Board Outline / Cutouts)
- **`LayerStack`**: Ordered list of `LayerDefinition(id, name, copperOrder, thicknessNm)`. Default 2-layer 1.6 mm (`1_600_000_000L nm`) FR-4 stackup with 35 µm (`35_000L nm`) outer copper.
- **`BoardOutline`**:
  - `primitives: List<OutlinePrimitive>` supporting:
    - `OutlineLine(id, startXNm, startYNm, endXNm, endYNm, isCutout: Boolean)`
    - `OutlineArc(id, centerXNm, centerYNm, radiusNm, startAngleDeciDeg, sweepAngleDeciDeg, isCutout: Boolean)`
- **`FootprintDefinition`** (Immutable catalog template in `FootprintLibrary`):
  - `footprintId` (e.g. `RES_AXIAL_0400`, `TO-220-3`, `DIP-8_W7.62mm`, `SMD_0805`, `CAP_RAD_D10mm_P5mm`, `HDR_1x02_P2.54mm`)
  - `pads: List<PadDefinition>` (`number`, `type: PadType` = `THT` / `SMD` / `NPTH`, `shape: PadShape` = `CIRCLE` / `RECT` / `ROUNDRECT` / `OVAL`, `relXNm`, `relYNm`, `sizeXNm`, `sizeYNm`, `drillNm`, `layers: Set<LayerId>`)
  - `courtyardWidthNm: Long`, `courtyardHeightNm: Long`
  - `silkLines: List<SilkLineNm>`
  - `hasExact3dModel: Boolean` (if `false`, 3D viewer renders generic bounding prism labeled `"generic model"`).
- **`FootprintInstance`** (Placed on PCB):
  - `id: String` (stable UUID/link to `SymbolInstance.id`)
  - `symbolId: String?`
  - `refDes: String`
  - `value: String`
  - `footprintId: String`
  - `xNm: Long`, `yNm: Long`
  - `rotationDeciDeg: Int`
  - `side: BoardSide` (`TOP` / `BOTTOM` — flipping mirrors pad X & swaps `F.*` ↔ `B.*` layers)
  - `padNets: Map<String, String>` (`padNumber -> netName`)
- **`TrackSegment`**:
  - `id: String`, `netName: String`, `layer: LayerId` (`F_CU` or `B_CU`), `startXNm: Long`, `startYNm: Long`, `endXNm: Long`, `endYNm: Long`, `widthNm: Long`
- **`TrackArc`**:
  - `id: String`, `netName: String`, `layer: LayerId`, `centerXNm: Long`, `centerYNm: Long`, `radiusNm: Long`, `startAngleDeciDeg: Int`, `sweepAngleDeciDeg: Int`, `widthNm: Long`
- **`Via`**:
  - `id: String`, `netName: String`, `xNm: Long`, `yNm: Long`, `diameterNm: Long`, `drillNm: Long`, `startLayer: LayerId = F_CU`, `endLayer: LayerId = B_CU`
- **`CopperZone`**:
  - `id: String`, `netName: String`, `layer: LayerId`, `outlineVerticesNm: List<PointNm>`, `clearanceNm: Long`, `minThicknessNm: Long`
- **`PcbText`**:
  - `id: String`, `text: String`, `layer: LayerId`, `xNm: Long`, `yNm: Long`, `heightNm: Long`, `strokeWidthNm: Long`, `rotationDeciDeg: Int`
- **`PcbRuleSet` & `NetClass`**:
  - `minClearanceNm` (default `200_000L` = 0.20 mm)
  - `minTrackWidthNm` (default `200_000L` = 0.20 mm)
  - `minViaDiameterNm` (default `600_000L` = 0.60 mm)
  - `minViaDrillNm` (default `300_000L` = 0.30 mm)
  - `minAnnularRingNm` (default `125_000L` = 0.125 mm)
  - `minEdgeClearanceNm` (default `300_000L` = 0.30 mm)
  - `netClasses: Map<String, NetClass>` (`DEFAULT`: width `250_000L` nm / clearance `200_000L` nm; `POWER`: width `800_000L` nm / clearance `250_000L` nm)
- **`DrcMarker`**:
  - `id: String`, `ruleCode: DrcRuleCode`, `severity: DrcSeverity` (`ERROR`, `WARNING`, `INFO`), `message: String`, `xNm: Long`, `yNm: Long`, `layer: LayerId?`, `entityIds: List<String>`

---

## 3. Serialization Versioning & Migration Strategy

| Schema Version | Format | Migration Path |
| :---: | :--- | :--- |
| `v1` / `v2` (Legacy) | `{ "version": 2, "projectName": "...", "components": [...], "wires": [...] }` | Detected when `"schemaVersion"` is absent or `< 3`. Automatically migrated into `SchematicDocument` (converting `Float` canvas px to integer `xUm`/`yUm` and resolving explicit `footprintId` from `ComponentLibrary`), with an empty uninitialized `PcbDocument` ready for initial `"Update PCB from Schematic"` sync. |
| `v3` (Canonical) | `{ "schemaVersion": 3, "projectId": "...", "schematic": {...}, "pcb": {...} }` | Direct lossless read/write of all `Long` nanometre PCB entities, rules, zones, tracks, vias, and schematic symbols. |
