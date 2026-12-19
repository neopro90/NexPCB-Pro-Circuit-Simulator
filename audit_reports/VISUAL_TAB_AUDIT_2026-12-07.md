# Visual Tab Audit — APK thực tế

Ngày: 2026-12-07  
Thiết bị: Android 13 emulator, 2400×1080 landscape  
APK: `com.nexpcb.pro` debug build  
Runner: `D:/Android Studio/00_Pocket_APK_Runner`

## Phạm vi đã quan sát bằng ảnh

- Schematic canvas
- Component library: Sources, Passive RLC, Semiconductors, Electromechanical, IC Analog
- Simulation mode
- Instruments: Scope, DMM, Logic
- PCB 2D
- PCB 3D
- Export dialog/result
- IPC-7351 custom component wizard
- Routing schematic và PCB

Ảnh nằm trong `D:/Android Studio/00_Pocket_APK_Runner/screenshots/` với prefix `audit_`, `production_smoke_` và `visual_`.

## Đánh giá từng tab/mode

### 1. Schematic canvas — 7.0/10

Điểm tốt:

- Canvas rộng, nền tối và grid dễ nhận biết.
- Pin được đánh số rõ.
- Route 90° hiển thị sạch; visual test xác nhận nối `Q1.B → R1.1`.
- Có highlight component/net, HUD telemetry và cảnh báo trạng thái.

Lỗi thực tế:

- Ảnh schematic hiển thị `Newton-Raphson did not converge within max iterations` nhưng HUD vẫn hiển thị `NOMINAL`, `IR=0`, `VR=0`. Đây là trạng thái mâu thuẫn; khi solver không hội tụ phải chuyển telemetry sang `INVALID/NO_CONVERGENCE` và không dùng số đo như kết quả hợp lệ.
- Component labels/pin labels dễ chồng lấn khi mạch dày.
- Canvas hiện vẫn thuộc `WorkspaceScreen` rất lớn, gây jank khi chuyển tab.
- Một số thông báo có dấu hiệu encoding không ổn định ở các phiên bản/chuỗi cũ.

### 2. Sources library — 7.5/10

- Card có value, tên và mô tả phù hợp.
- VCC/GND/VDC/VAC/Battery/Pulse/Clock/Current source bao phủ tốt cho prototype.
- Tương tác “chạm để thả” dễ hiểu.

Hạn chế:

- Chưa có MPN/rating/datasheet trong card.
- Nguồn 220 V hiển thị như component mô phỏng nhưng thiếu cảnh báo an toàn điện áp cao.

### 3. Passive RLC library — 7.0/10

- Có resistor, jumper, potentiometer, capacitor, inductor, crystal.
- Giá trị preset nhìn được và phù hợp học tập.

Lỗi hình ảnh:

- Nhiều icon bị đen/chìm trên card tối, độ tương phản thấp.
- Modal chỉ hiển thị một phần card; hàng dưới bị cắt ở mép màn hình, không có scrollbar rõ ràng trong ảnh.
- Chưa hiển thị package/footprint/MPN ngay tại card.

### 4. Semiconductor library — 7.2/10

- Có BJT, MOSFET, IGBT, diode, Schottky, Zener, bridge, LED, SCR, TRIAC, optocoupler.
- Phạm vi tốt cho demo power/control.

Hạn chế production:

- Tên part như `2N3904`, `IRFZ44N`, `SS34`, `5.1V` đang là giá trị component, chưa phải catalog part đầy đủ theo manufacturer/package.
- Card không hiển thị pinout, voltage/current rating hoặc package.
- Chưa có cảnh báo khi symbol generic được dùng thay cho part MPN.

### 5. Electromechanical & load — 6.8/10

- Có switch, relay, transformer, buzzer, lamp, motor, stepper, servo, VFD.
- Hình minh họa dễ nhận biết.

Hạn chế:

- Motor/servo/VFD chủ yếu là behavioral abstraction.
- Rating điện/cơ không hiển thị trên card.
- Một số footprint mặc định chỉ là header tổng quát, không đủ để coi là package production.

### 6. IC Analog & Power — 7.0/10

- Có NE555, LM358, TL072, LM741, NE5532, LM393, LM7805, LM317, buck/boost.
- Modal phân nhóm tốt và tên IC dễ nhận diện.

Hạn chế hình ảnh:

- Biểu tượng op-amp/IC có độ tương phản kém, một số icon gần như màu đen.
- Text package bị cắt hoặc xuống dòng không cân đối, ví dụ mô tả DIP/SOIC bị chạm mép card.
- Không có thông tin MPN cụ thể, package cụ thể hoặc datasheet link.

### 7. Digital / Display / Sensor / MCU — 4.5/10 về khả năng tiếp cận UI

Source catalog có các nhóm này, nhưng trong visual audit hàng tab đầu chỉ hiển thị đến `IC Analog & Nguồn`. Không thấy cách cuộn/chuyển đến Digital, Display/Sensor, MCU bằng thao tác UI thông thường trên màn hình 2400×1080.

Đây là lỗi discoverability/reachability nghiêm trọng: thư viện có trong mã nguồn nhưng không bảo đảm người dùng production truy cập được từ UI.

### 8. Simulation — 5.5/10

Điểm tốt:

- Có nút RUN/STOP rõ.
- Có trạng thái solver và telemetry HUD.
- Có khóa chỉnh sửa khi đang mô phỏng.

Lỗi production:

- Solver không hội tụ nhưng UI vẫn hiển thị telemetry như bình thường.
- Scope hiển thị đường phẳng trong ảnh, không chứng minh được waveform hữu ích.
- Simulation giữ lại warning ở status bar nhưng không có modal/marker gắn vào component gây lỗi.
- Logcat/runtime vẫn cho thấy jank lớn khi vào workspace.

### 9. Instruments — 5.8/10

- Scope/DMM/Logic có tab riêng và panel trực quan.
- Scope có grid, CH1, time label và scale.

Hạn chế:

- Waveform đang phẳng, dữ liệu đo chưa thuyết phục.
- DMM/Logic chưa được visual xác minh trong lượt này ngoài khả năng mở tab.
- Panel chiếm vùng lớn bên trái, che schematic; chưa có resize/dock.

### 10. PCB 2D — 7.5/10

Điểm tốt:

- Board outline, footprint, pad, ratsnest, layer, grid và tool routing hiển thị rõ.
- Có 1-layer/2-layer, via, teardrop, ground pour, box select.
- Auto-route visual tạo board có track và status thống kê.
- Guard mới chặn track/via không có net.

Hạn chế:

- Board ban đầu có thể trống trong lúc ECO chạy; cần progress overlay rõ hơn.
- Một số board nhỏ làm chữ/pad/net label rất dày.
- Chưa có visual indication đủ mạnh cho track bị conflict/clearance trước khi commit.
- Tool bar rất rộng; trên kích thước khác có nguy cơ overflow.

### 11. PCB 3D — 6.8/10

- OpenGL ES 3.0 hoạt động.
- Board, copper, pad và component placement phản ánh được PCB 2D.
- Có import `.glb/.stl` và PBR controls.

Hạn chế production:

- Tất cả component quan sát được đều mang nhãn `(generic model)`.
- Chưa dùng manufacturer STEP/GLB tự động theo MPN.
- Một số model procedural không đại diện chính xác chiều cao/biên dạng cơ khí của part thực.
- 3D viewer có nhiều nút nhưng chưa có trạng thái model source/accuracy rõ ràng.

### 12. Export — 7.8/10

- Dialog rõ, có PNG/PDF/netlist/BOM.
- Sau sửa, `.cir` hiển thị header Standard SPICE3, `.model` và filename ASCII có hash.
- File thực sự được ghi vào app-specific Download.

Hạn chế:

- Cần đổi nhãn “Netlist dạng SPICE” thành phân biệt rõ `SPICE3 export` và `Internal netlist`.
- Behavioral parts được ghi chú `UNSUPPORTED_BEHAVIORAL`; đây là đúng hướng nhưng cần cảnh báo trước khi người dùng dùng file cho tool ngoài.

### 13. IPC-7351 custom component wizard — 8.0/10

Điểm tốt:

- Wizard có preset QFN-32+EP, LQFP-48/64, TSSOP-20, 0402 và 2512.
- Preview trực quan hiển thị pad count, courtyard và exposed thermal pad.
- Có input type ID, reference prefix, value, pin count, pitch, span, body size và height.
- Có nút lưu JSON + đặt lên mạch.

Hạn chế:

- Preview đẹp nhưng chưa có bước kiểm tra pin mapping theo datasheet/MPN.
- Nút lưu có hành vi mạnh “Lưu vào thư viện JSON & Đặt lên mạch” nhưng chưa có xác nhận chi tiết về package/pin order.
- Form thấp hơn viewport bị cắt; cần scroll hoặc stepper rõ ràng cho thông số cơ khí còn lại.

### 14. Tab reachability / navigation — 5.0/10

- Toolbar thực tế chỉ hiện 5 nhóm library đầu: Sources, Passive, Semiconductors, Electromechanical, IC Analog.
- Digital, Display/Sensor, MCU và Instruments không có tab library rõ ràng trong hàng thao tác chính trên ảnh 2400×1080.
- Khi đang ở PCB/3D hoặc simulation, tap category bị từ chối nhưng phản hồi chủ yếu nằm ở status bar; người dùng dễ tưởng tap không hoạt động.
- Chuyển `PCB ↔ SCH` có trạng thái label đổi trước/khác thời điểm với vùng canvas trong một số ảnh, nên cần một mode indicator lớn và đồng bộ transition.

## Điểm tổng hợp theo môi trường

| Môi trường | Điểm | Trạng thái |
|---|---:|---|
| Schematic design | 7.0/10 | Dùng được prototype, chưa đạt solver/error UX production |
| Component library UI | 6.7/10 | Phạm vi tốt, discoverability và metadata yếu |
| Simulation/instruments | 5.6/10 | Có UI, nhưng hội tụ/waveform chưa đáng tin |
| PCB 2D layout | 7.5/10 | Mạnh nhất về workflow và DRC/routing |
| PCB 3D | 6.8/10 | Render tốt, model production còn thiếu |
| Export | 7.8/10 | Đã cải thiện, cần cảnh báo format rõ hơn |
| IPC-7351 wizard | 8.0/10 | Preview tốt, thiếu pinout/MPN validation |
| Navigation/reachability | 5.0/10 | Nhiều library tab chưa dễ truy cập |
| **Tổng visual production** | **6.8/10** | Chưa release production |

## Thành phần của “task lớn” cần triển khai tiếp

1. `WorkspaceScreen` split: `WorkspaceToolbar`, `SchematicCanvas`, `SimulationOverlay`, `LibraryPalette`, `WorkspaceModals`.
2. Chuyển schematic geometry/routing/selection thành state/cache độc lập; Canvas chỉ paint.
3. Chuyển PCB editor controls và canvas thành composable riêng, tránh invalidating toàn workspace.
4. Solver state machine: `RUNNING`, `CONVERGED`, `NO_CONVERGENCE`, `INVALID`; không hiển thị `NOMINAL` khi fail.
5. Thêm scroll/tab navigation cho toàn bộ component categories, bao gồm Digital, Display/Sensor, MCU, Instruments.
6. Component card production: MPN, package, pin count, ratings, datasheet, footprint status.
7. Schematic/PCB error overlay trực tiếp trên marker, không chỉ status bar.
8. Chạy visual regression sau mỗi bước và so sánh ảnh + `gfxinfo`; mục tiêu đầu tiên là loại bỏ method-limit warning và giảm janky frames xuống dưới 10% trong smoke flow.
