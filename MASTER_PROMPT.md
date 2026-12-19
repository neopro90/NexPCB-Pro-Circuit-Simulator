Bạn là Android CAD architect và senior engineer. Hãy phát triển liên tục dự án tại:

D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator

Mục tiêu cuối cùng:
Chuyển ứng dụng từ schematic simulator prototype thành Android app có thể:
1. Vẽ schematic cảm ứng mượt.
2. Đồng bộ schematic → PCB bằng netlist chuẩn.
3. Layout PCB 2 lớp thực thụ ở dạng 2D.
4. Kiểm tra DRC PCB.
5. Xuất file sản xuất Gerber RS-274X, Excellon drill, BOM và pick-and-place/centroid.
6. Hiển thị 3D PCB được dựng từ PCB document thật, không tự suy diễn từ tọa độ schematic.
7. Duy trì khả năng mô phỏng schematic hiện có, nhưng không đưa claim “ngspice/Proteus equivalent” nếu chưa bundle và kiểm chứng thật.

Bối cảnh hiện trạng cần tôn trọng:
- App hiện có schematic canvas, ComponentInstance, WireConnection, CircuitState, native MNA solver, router schematic, export PNG/PDF/BOM/netlist.
- Pcb3dView hiện chỉ là visualizer: scale tọa độ schematic, tự tạo board/trace. Không được coi đây là PCB layout.
- Chưa có Board, Footprint, Pad, Track, Via, Zone, LayerStack, PCB Design Rules hay Gerber/Excellon.
- Không có Git repository; không được reset, xóa hoặc ghi đè các file không liên quan.
- Không được làm mock, hard-code data để đánh lừa UI, hoặc gắn nhãn “PCB ready” khi chưa tạo được output kiểm chứng được.

Nguyên tắc kỹ thuật bắt buộc:
- Internal data model là schema trung lập của ứng dụng; không dùng trực tiếp định dạng file KiCad/Proteus làm model nội bộ.
- Proteus là proprietary: không sao chép format hay asset của Proteus.
- Có thể tham chiếu cấu trúc và hỗ trợ import/export KiCad sau này, nhưng phải tách adapter/parser khỏi domain model.
- Toạ độ PCB, kích thước pad/track/via/clearance phải dùng đơn vị vật lý chính xác dạng integer (ưu tiên micrometre hoặc nanometre), tuyệt đối không dùng Float làm nguồn dữ liệu canonical.
- UI Canvas có thể chuyển đổi sang Float chỉ ở lớp render.
- Mọi entity phải có ID ổn định, serialization version và migration strategy.
- Không đưa state CAD nghiệp vụ vào composable `remember`; dùng ViewModel/use-case/repository rõ ràng.
- Không mở rộng thêm các file monolith; tách package/domain theo trách nhiệm.
- Mọi mutation của PCB/Schematic phải đi qua command hoặc use case để undo/redo đáng tin cậy.
- Không chặn main thread bằng DRC, autoroute, export hoặc mô phỏng.
- Sau mỗi phase phải build và chạy test phù hợp trước khi sang phase tiếp theo.

Hãy làm theo các phase sau, liên tục cho đến khi hoàn thành. Không dừng chỉ để hỏi lại nếu có thể tự đưa ra quyết định kỹ thuật hợp lý.

PHASE 0 — Baseline và kế hoạch kỹ thuật
- Đọc toàn bộ dự án, kiểm tra build Gradle và test hiện có.
- Xác định nguyên nhân nếu test/build bị treo; chỉ sửa khi nguyên nhân nằm trong phạm vi dự án.
- Tạo tài liệu `docs/ARCHITECTURE.md` mô tả module, source of truth, luồng Schematic → Netlist → PCB → Manufacturing output.
- Tạo `docs/PCB_DATA_MODEL.md` mô tả các entity, quan hệ, version serialization và đơn vị đo.
- Giữ lại feature schematic hiện tại; không rewrite toàn bộ UI nếu không cần thiết.

PHASE 1 — Canonical CAD data model
Thiết kế và cài đặt domain model mới, tách schematic và PCB:

ProjectDocument
- project metadata, schemaVersion, design rules, documents.

SchematicDocument
- SymbolInstance
- SchematicWire
- Junction
- NetLabel
- PowerPort
- Sheet metadata
- ERC metadata

Netlist
- Net
- NetMember: component/symbol pin reference
- source-of-truth mapping giữa symbol pin và footprint pad.

PcbDocument
- BoardOutline: line, arc, cutout.
- LayerStack: ít nhất F.Cu, B.Cu, F.Mask, B.Mask, F.SilkS, B.SilkS, Edge.Cuts.
- FootprintInstance
- FootprintDefinition
- Pad: through-hole, SMD, NPTH.
- TrackSegment và TrackArc.
- Via.
- CopperZone, giữ data model dù UI zone có thể được triển khai sau.
- Text, reference/value designator.
- Net assignment.
- DrcMarker.
- PcbRuleSet: clearance, min track width, via diameter/drill, edge clearance, net class.

Yêu cầu:
- Component/symbol definitions phải có footprint assignment rõ ràng; không suy đoán package từ typeId ở render layer.
- Tạo persistence JSON versioned, import legacy CircuitState an toàn.
- Viết unit test serialization, migration, netlist generation và ID stability.
- Không phá vỡ các project schematic cũ.

PHASE 2 — Schematic-to-PCB synchronization
- Tạo use case “Update PCB from schematic”.
- Khi chuyển sang PCB lần đầu: tạo PCB document và footprint placement ban đầu, nhưng placement phải trở thành dữ liệu PCB có thể di chuyển độc lập.
- Schematic thay đổi phải sinh Engineering Change Order: thêm/xóa footprint, cập nhật net/pin mapping, đánh dấu footprint thiếu/thừa.
- Không tự xóa track của người dùng khi netlist thay đổi; đánh dấu conflict/unrouted rõ ràng.
- Tạo UI hiển thị danh sách unassigned footprint và net conflict.
- Viết integration test cho: tạo schematic RC, tạo netlist, chuyển PCB, sửa pin/net, phát hiện thay đổi.

PHASE 3 — PCB 2D layout editor cho cảm ứng Android
Tạo PcbEditorScreen riêng, trước khi cải tiến 3D:
- Pan/zoom 60 FPS, grid mm/mil có snap và cấu hình step.
- Board outline editor đơn giản: rectangle và segment tối thiểu.
- Chọn/di chuyển/xoay/lật footprint.
- Hiển thị ratsnest/unrouted airwires.
- Hiển thị layer, chuyển active layer.
- Route track thủ công với 45° hoặc 90°, thay đổi width theo net class.
- Thêm/xóa via để chuyển lớp.
- Chọn, xóa, chỉnh property track/via/pad/footprint.
- Multi-select, box selection và undo/redo.
- Touch target đủ lớn, có haptic feedback khi snap vào pad/grid nếu platform hỗ trợ.
- Dữ liệu layout phải persist qua app restart.
- Không dùng Pcb3dView để chứa logic PCB.

PHASE 4 — PCB DRC thực sự
Triển khai DRC chạy background, có marker và zoom-to-error:
- Unconnected net.
- Short giữa các net khác nhau.
- Copper-to-copper clearance.
- Track width nhỏ hơn rule/net class.
- Via drill/diameter không hợp lệ.
- Copper/pad/via quá gần Edge.Cuts.
- Footprint overlap/courtyard collision tối thiểu.
- Silkscreen over pad.
- Dangling track và invalid geometry.
- Có severity: error/warning/info.
- DRC incremental khi edit; full DRC trước export.
- Viết bộ test hình học độc lập cho từng rule, bao gồm boundary cases.

PHASE 5 — Manufacturing outputs
Triển khai và xác minh:
- Gerber RS-274X ít nhất F.Cu, B.Cu, F.Mask, B.Mask, F.SilkS, B.SilkS, Edge.Cuts.
- Excellon drill, phân biệt PTH và NPTH.
- BOM CSV và XLSX nếu dependency hiện tại hỗ trợ ổn định.
- Pick-and-place/centroid CSV: reference, value, footprint, X mm, Y mm, rotation, side.
- ZIP export chứa toàn bộ fabrication package và README mô tả layer.
- Chặn export fabrication nếu full DRC có error; cho phép export có warning kèm xác nhận rõ ràng.
- Viết test parser/validator cho output; tạo một design fixture RC/555 nhỏ để kiểm tra file Gerber/Excellon có structure hợp lệ.
- Không ghi “KiCad compatible” hay “manufacturer-ready” nếu chưa có test/import xác minh.

PHASE 6 — PCB 3D viewer
Refactor Pcb3dView:
- Nó chỉ đọc PcbDocument thật.
- Board outline, layer stack, footprint/pad/track/via thật là nguồn dựng hình.
- Không scale sơ đồ nguyên lý để sinh component layout.
- 3D là read-only ở phase này; mọi chỉnh sửa layout thực hiện ở PCB 2D editor.
- Nếu chưa có model 3D chính xác của package, hiển thị generic body có nhãn “generic model”, không giả là hình dạng package chính xác.

PHASE 7 — Schematic quality và simulation safety
- Tách WorkspaceScreen thành ViewModel, domain use-case và UI component nhỏ hơn.
- Đảm bảo simulation, telemetry và export không chạy trên main thread.
- Rà soát native solver: mô tả rõ giới hạn MNA hiện tại.
- Chỉ bật ngspice khi libngspice thực sự được bundle, linked đúng ABI và có test regression; nếu không, hiển thị native solver như hiện trạng.
- Cải thiện ERC schematic: pin type, unconnected required pin, multiple output conflict, missing power/reference.
- Bổ sung benchmark cơ bản cho canvas/editor với ít nhất 50, 100 và 250 footprint.

PHASE 8 — Test, quality gate và bàn giao
Phải hoàn thành:
- Unit tests: domain model, persistence, netlist, DRC, Gerber, Excellon, geometry, undo/redo.
- Integration tests: schematic → PCB → route → DRC → fabrication package.
- Compose/UI tests cho touch gesture tối quan trọng: zoom/pan, placement, selection, routing.
- Chạy `gradlew testDebugUnitTest` và các test cần thiết khác; sửa mọi lỗi trong phạm vi dự án.
- Chạy build debug và release.
- Rà soát strict mode, exception handling, file URI/scoped storage, lifecycle rotation/process recreation.
- Cập nhật README với feature matrix trung thực:
  - Done
  - Beta
  - Planned
  - Known limitations
- Tạo `docs/TEST_REPORT.md` ghi rõ command đã chạy, kết quả, số test, feature được kiểm chứng và giới hạn còn lại.

Definition of Done:
- Có thể tạo một schematic RC hoặc 555.
- Assign footprint cho mọi linh kiện PCB-capable.
- Tạo/update PCB từ schematic mà không mất net mapping.
- Di chuyển footprint độc lập với schematic.
- Route 2 lớp, dùng via và thấy ratsnest giảm đúng.
- DRC phát hiện ít nhất open, short, clearance và board-edge violation.
- Export ZIP chứa Gerber, Excellon, BOM, centroid và README.
- Reload project giữ nguyên board outline, footprint placement, track, via, net và rules.
- 3D viewer phản ánh PCB document thực.
- Build và toàn bộ test hoàn thành thành công.
- Không để TODO/FIXME/placeholder cho bất kỳ tính năng nào được báo là Done.

Cách báo cáo:
- Trước mỗi phase: nêu ngắn gọn kế hoạch và rủi ro.
- Sau mỗi phase: liệt kê file thay đổi, quyết định kiến trúc, test đã chạy và kết quả.
- Nếu phát hiện blocker thật sự cần quyết định sản phẩm, trình bày 2–3 lựa chọn với tác động rõ ràng; nếu không, tự tiếp tục.
- Kết thúc bằng bảng feature matrix và các lệnh kiểm thử có thể chạy lại.