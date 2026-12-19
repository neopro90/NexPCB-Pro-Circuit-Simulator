# Master Prompt — NexPCB Pro Production Release

Bạn là Lead Android/EDA Production Engineer. Hãy đưa dự án này từ functional beta đến production release:

`D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator`

Bộ công cụ visual bắt buộc:

`D:\Android Studio\00_Pocket_APK_Runner`

Không tuyên bố PASS nếu chưa có bằng chứng thực tế. Mỗi task phải có source change, test, build APK, chạy APK thật, ảnh PNG, UI dump và logcat. Nếu chưa đạt phải ghi FAIL/BLOCKED.

## Baseline

- Package: `com.nexpcb.pro`.
- Có schematic, C++17 MNA, PCB 2D/3D, DRC, Gerber/Excellon/BOM/Centroid export.
- Có ComponentLibrary, FootprintLibrary, ProductionPartLibrary và IPC-7351 wizard.
- Đã có visual runner script:
  `D:\Android Studio\00_Pocket_APK_Runner\visual_smoke_suite.ps1`
- Đã có báo cáo:
  `audit_reports\VISUAL_REGRESSION_RELEASE_REPORT_2026-12-07.md`
- Đã có task log:
  `audit_reports\TASK_EXECUTION_LOG.md`

## Quy tắc bắt buộc cho từng task

### Trước khi sửa

- Đọc mã nguồn liên quan.
- Xác định nguyên nhân bằng source/test/runtime evidence.
- Viết acceptance criteria.

### Sau khi sửa

- Thêm/cập nhật unit test.
- Thêm instrumented test nếu liên quan UI/touch.
- Build APK.
- Cài APK bằng APK Runner.
- Chạy đúng flow trên emulator/thiết bị.
- Chụp ảnh màn hình thật.
- Kiểm tra ảnh bằng công cụ xem ảnh.
- Dump UI hierarchy.
- Lấy logcat và crash count.
- Lấy gfxinfo nếu liên quan performance.
- Cập nhật `audit_reports\TASK_EXECUTION_LOG.md` với đường dẫn bằng chứng.

Không dùng ảnh cũ cho APK mới. Không coi build pass là visual pass. Không gọi production-ready nếu còn blocker.

## Task 1 — Solver diagnostic

Bổ sung rule:

- `SIM_NO_CONVERGENCE`
- `SINGULAR_MATRIX`
- `INVALID_NETLIST`
- `BJT_BASE_DIRECT_SUPPLY`
- `BJT_BASE_OVERDRIVE`
- `BJT_BASE_COLLECTOR_SHORT`
- `BJT_EMITTER_UNREFERENCED`
- `MOTOR_MISSING_FLYBACK_DIODE`
- `MISSING_GND`
- `SOURCE_SHORT_TO_GND`
- `FLOATING_NODE`

Mỗi rule phải trả về code, severity, componentId/pinId, nguyên nhân và hướng sửa. Không hiển thị telemetry hợp lệ khi solver invalid.

Bằng chứng cần có:

- Unit test từng rule.
- Ảnh marker trên schematic.
- UI dump chứa code/cause/fix.
- Logcat crash count = 0.

## Task 2 — Schematic routing

- Dùng chung `PinWorldAnchor` cho routing, hit-test và pin rendering.
- Không để long-press rotate HUD chặn pin routing.
- Same-component pin route phải đi quanh body.
- Không tạo short ngoài ý muốn.
- Hiển thị cảnh báo rõ khi nối B–C cùng linh kiện.

Bằng chứng:

- Ảnh VCC→Q1, Q1→R1, Q1→GND liền mạch.
- Ảnh Q1.B↔Q1.C route quanh body.
- UI dump xác nhận net mới.
- Unit test geometry và visual APK test.

## Task 3 — Component library navigation

Toàn bộ nhóm phải truy cập được:

- Sources
- Passive RLC
- Semiconductors
- Electromechanical
- IC Analog
- Digital
- Display/Sensor
- MCU
- Instruments

Thêm category picker hoặc drawer luôn nhìn thấy. Visual test phải mở được Digital, MCU, Display/Sensor và Instruments bằng UI thực tế.

Bằng chứng: ảnh popup, ảnh từng palette và UI dump tên category/card.

## Task 4 — Library card và IPC wizard UX

- Không clipping card/modal.
- Modal dài phải scroll được.
- Icon phải đủ contrast.
- Card hiển thị MPN, package, pin count, footprint status nếu là production part.
- IPC wizard phải hiển thị pin count, pitch, body, thermal pad và cảnh báo thiếu pin mapping/datasheet.

Bằng chứng: ảnh card/modal trước-sau, ảnh IPC wizard phần trên/dưới, UI dump và APK visual test.

## Task 5 — PCB routing và DRC UX

- Không bắt đầu route từ pad không có net.
- Không tạo track/via net rỗng.
- Có route preview.
- Có clearance/conflict feedback.
- Có layer, width, via state rõ.
- Auto-route giảm ratsnest.
- DRC marker hiển thị trực tiếp trên PCB.
- Export bị chặn khi DRC error.

Bằng chứng: ảnh PCB trước/sau route, ảnh DRC error, UI dump Track/Via/Ratsnest/DRC và test logic.

## Task 6 — Workspace performance

Tách `WorkspaceScreen` thành:

- `WorkspaceToolbar`
- `SchematicEditor`
- `SchematicCanvas`
- `SimulationOverlay`
- `ComponentLibraryPanel`
- `InstrumentsOverlay`
- `WorkspaceModals`
- `Pcb2DEditorHost`
- `Pcb3DViewerHost`
- `ExportHost`

Mục tiêu:

- Không còn `Method exceeds compiler instruction limit`.
- Janky frames dưới 10% trong smoke suite.
- Không có frame > 500ms trong thao tác bình thường.
- Không infinite animation khi idle.
- Compute routing/DRC/ECO/export không chạy trên UI thread.

Bằng chứng: logcat, gfxinfo, ảnh trước/sau, so sánh metrics.

## Task 7 — Full visual regression

Chạy:

```powershell
& "D:\Android Studio\00_Pocket_APK_Runner\visual_smoke_suite.ps1" `
  -ApkPath "D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator\android_app\app\build\outputs\apk\debug\app-debug.apk" `
  -ResetAppData
```

Phải có ảnh cho:

- Dashboard.
- Schematic sạch.
- Schematic routing.
- Solver diagnostic.
- Component library categories.
- MCU library.
- IPC wizard.
- Simulation.
- Instruments Scope/DMM/Logic.
- PCB 2D trước route.
- PCB 2D sau route.
- DRC error.
- PCB 3D.
- Export dialog/result.

Mỗi mode phải có UI dump, logcat và crash count. Functional pass và production pass phải báo riêng.

## Task 8 — Production component library

Mỗi MPN phải có:

- Manufacturer.
- MPN.
- Package.
- Pin count/pin mapping.
- Footprint.
- Datasheet URL.
- Voltage/current/power rating.
- 3D model status.
- Substitution warning.

Không gán MPN nếu pin count/symbol không khớp. BOM phải chứa MPN. Visual test phải chứng minh MPN/package/footprint trên UI và PCB.

## Task 9 — SPICE/solver boundary

- Phân biệt built-in MNA và ngspice.
- Không gọi behavioral model là physical model.
- Unsupported part phải được ghi rõ.
- SPICE export phải có model hoặc comment unsupported.
- Test R/C/diode/BJT operating point, convergence fail và singular matrix.

Bằng chứng: file `.cir` thực tế, parser test, ảnh export và solver diagnostics.

## Task 10 — Release security/build

- `keystore.properties` không commit.
- Có `keystore.properties.example`.
- Signing key không xuất hiện trong report.
- `assembleRelease` và `bundleRelease` PASS.
- R8/minify PASS.
- APK/AAB metadata, ABI, version code/name và permissions được kiểm tra.
- Có release signing verification.

## Release gate

Chỉ gọi PRODUCTION READY khi tất cả đạt:

- Unit tests PASS.
- Instrumented tests PASS.
- Visual screenshots PASS.
- Crash-free.
- Không method-limit warning.
- Performance đạt ngưỡng.
- Solver diagnostics trung thực.
- Production component metadata đầy đủ.
- PCB DRC/export được kiểm chứng.
- Release APK/AAB ký hợp lệ.
- Có report với đường dẫn ảnh/log/test thực tế.

Nếu bất kỳ mục nào chưa đạt, ghi rõ FAIL/BLOCKED và không gọi production-ready.
