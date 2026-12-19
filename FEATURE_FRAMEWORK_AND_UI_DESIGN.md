# 📐 POCKET ELECTRICAL DRAWING (PED)
## BỘ KHUNG TÍNH NĂNG (FEATURE FRAMEWORK) & THIẾT KẾ GIAO DIỆN (UI/UX)
*Thư mục dự án:* `D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator`

---

## 1. CHIẾN LƯỢC PHÁT TRIỂN: "UI/UX FIRST - ENGINE SECOND"

Chiến lược của bạn **hoàn toàn chính xác 100% về mặt phát triển sản phẩm**:
* Đối với phần mềm CAD/Mô phỏng trên thiết bị di động, **Giao diện & Cảm giác thao tác (UI/UX) quyết định 70% thành bại**. Nếu giao diện vụng về, khó nối dây, che khuất tầm nhìn thì dù thuật toán phía sau mạnh đến đâu người dùng cũng sẽ bỏ cuộc sau 5 phút.
* Việc xây dựng bộ khung tính năng và hoàn thiện giao diện trước giúp:
  1. Chúng ta có thể cầm điện thoại trên tay, thao tác kéo thả, nối dây, zoom/pan và xem các cửa sổ pop-up thông số để thẩm định độ sướng của trải nghiệm (tactile feel).
  2. Định hình chuẩn xác cấu trúc dữ liệu giao tiếp (Data Contracts: Linh kiện, Chân Pin, Đường dây Net, Trạng thái State).
  3. Khi giao diện đã mượt mà, việc đấu nối nhân tính toán C++ (`ngspice`, `simavr`) vào chỉ là thao tác cắm dây phía sau hậu trường (Backend Integration).

---

## 2. BỘ KHUNG TÍNH NĂNG TOÀN DIỆN (FEATURE FRAMEWORK)

Bộ tính năng được chia thành **7 Phân hệ chức năng (Modules)** độc lập nhưng liên kết chặt chẽ:

```
┌────────────────────────────────────────────────────────────────────────┐
│                   POCKET ELECTRICAL DRAWING (PED)                      │
├───────────────────┬───────────────────┬────────────────────────────────┤
│ 1. CANVAS & GESTURE│ 2. COMPONENT LIB  │ 3. WIRING & ROUTER             │
│ - Infinite Canvas │ - Ký hiệu chuẩn   │ - Magnetic Snap Pin            │
│ - Snap-to-Grid    │ - Xoay / Lật      │ - Orthogonal 90° Routing       │
│ - Offset Magnifier│ - Thuộc tính R,L,C│ - Junction Dot tự động         │
├───────────────────┼───────────────────┼────────────────────────────────┤
│ 4. TELEMETRY HUD  │ 5. VISUAL PHYSICS │ 6. MCU PROGRAMMABLE            │
│ - Live Popup Chip │ - LED phát sáng   │ - Khe cắm chip ảo (ATmega/8051)│
│ - Đo Vbe, Vce, Ic │ - Motor quay RPM  │ - Nạp file .hex / code C       │
│ - RPM, Hz, Torque │ - Biến áp từ trường│ - Chân ảo I/O, ADC, PWM, UART  │
├───────────────────┴───────────────────┴────────────────────────────────┤
│ 7. AI & FORMULA LAB (Không gian tính toán riêng)                       │
│ - Máy tính nguồn AC 220V -> DC PWM                                     │
│ - AI Auto-render mạch lên Canvas                                       │
└────────────────────────────────────────────────────────────────────────┘
```

---

### PHÂN HỆ 1: CANVAS & CƠ CHẾ CẢM ỨNG ĐIỀU HƯỚNG
1. **Không gian làm việc vô cực (Infinite Canvas)**:
   * Hỗ trợ cử chỉ 2 ngón tay: Pan (trượt) mượt mà 60 FPS, Pinch-to-zoom từ 10% (toàn cảnh) đến 500% (chi tiết từng chân linh kiện).
   * Lưới tọa độ thông minh (*Smart Grid*): Tự động đổi độ mịn của lưới (10px $\rightarrow$ 5px $\rightarrow$ 1px) tùy mức zoom.
2. **Kính lúp lệch góc 45 độ (Offset Magnifier)**:
   * Khắc phục triệt để lỗi "ngón tay che mất chân linh kiện". Khi chạm giữ để nối dây, một bong bóng kính lúp phóng to 3x xuất hiện chếch lên phía trên ngón tay 25dp.
3. **Cơ chế chọn & Thao tác khối**:
   * Quét chọn nhiều linh kiện cùng lúc để di chuyển cụm mạch, sao chép (Duplicate) hoặc xóa nhanh.

---

### PHÂN HỆ 2: THƯ VIỆN & THAO TÁC LINH KIỆN
1. **Thanh linh kiện Docking thông minh (Component Tray)**:
   * Thu gọn gọn gàng ở cạnh dưới màn hình theo từng tab: *Nguồn, Thụ động (R-L-C), Bán dẫn (Diode, BJT, FET), Tuyến tính (Op-Amp, 555), Logic số (74HC), Vi điều khiển (MCU), Thiết bị hiển thị (LED, Motor, Biến áp)*.
2. **Thao tác nhanh trên linh kiện (Radial Quick Menu)**:
   * Chạm vào linh kiện: Xuất hiện 4 nút vệ tinh bao quanh:
     - 🔄 Xoay góc 90°
     - ↔️ Lật gương (Mirror Horizontal/Vertical)
     - ⚙️ Chỉnh thông số (Nhập giá trị: ví dụ `10k`, `100uF`, `5V`)
     - 🗑️ Xóa linh kiện

---

### PHÂN HỆ 3: CÔNG CỤ ĐI DÂY & ĐỊNH TUYẾN TỰ ĐỘNG
1. **Từ tính bắt chân (Magnetic Pin Snapping)**:
   * Chạm từ chân linh kiện này kéo sang chân linh kiện khác: Khi dây tới gần chân đích trong bán kính 15dp, dây tự động "hút" dính vào chân, điện thoại rung nhẹ haptic xác nhận đã kết nối.
2. **Định tuyến góc vuông (Orthogonal 90° Auto-Router)**:
   * Dây luôn tự động bẻ góc 90 độ thẩm mỹ chuẩn bản vẽ kỹ thuật, tự động luồn lách tránh đè lên thân linh kiện khác.
3. **Mối nối ngã ba tự động (Auto Junction Dot)**:
   * Nối một dây chạm vào thân một dây khác: Tự động tạo chấm tròn đậm (*Junction Node*) biểu thị đã chập mạch. Nếu 2 dây bắt chéo không nối: Vẽ vòng cung nhảy dây (*Bridge arc*) hoặc vẽ cắt nhau không có chấm.

---

### PHÂN HỆ 4: CỬA SỔ LIVE THÔNG SỐ TRÊN LINH KIỆN (TELEMETRY HUD)
Khi nhấn nút **RUN SIMULATOR**:
* **Không gian vẽ giữ nguyên**: Không bị che bởi cửa sổ đồ thị toàn màn hình.
* **Chạm vào linh kiện $\rightarrow$ Mở Popup Live Stream số liệu**:
  - **BJT**: `Vbe`, `Vce`, `Ib`, `Ic`, chế độ *Active / Saturation / Cutoff*.
  - **MOSFET**: `Vgs`, `Vds`, `Id`, $R_{ds(on)}$, chế độ *Linear / Saturation*.
  - **LED**: Điện áp sụt `VF`, dòng điện `IF` (mA), công suất tiêu tán (mW).
  - **Motor**: Điện áp cấp `Vdc`, dòng tải `I` (A), tốc độ vòng tua **`RPM`**, chiều quay *Thuận/Nghịch*.
  - **Biến áp**: `Vin (RMS/Peak)`, `Vout (RMS/Peak)`, tần số `Hz`, góc lệch pha.
  - **Op-Amp**: `V+`, `V-`, `Vout`, độ chênh lệch vi sai $\Delta Vin$, trạng thái *Tuyến tính / Bão hòa nguồn*.
  - **Điện trở**: `VR`, `IR`, công suất nhiệt tỏa ra ($I^2R$), cảnh báo đỏ nếu quá công suất định mức.
* **Nút ghim (Pin-to-screen)**: Cho phép ghim mở đồng thời 2-3 cửa sổ nhỏ trên các linh kiện khác nhau để vừa chỉnh biến trở vừa xem số liệu nhảy song song.

---

### PHÂN HỆ 5: MÔ PHỎNG VẬT LÝ TRỰC QUAN (INTERACTIVE VISUALS)
1. **Đèn LED**: Phát sáng thực sự với vầng sáng (*Glow*) tăng giảm theo dòng điện; nổ ảo bốc khói đen nếu quên trở hạn dòng.
2. **Motor**: Cánh quạt quay tít mượt mà theo đúng số vòng quay RPM tính từ xung PWM; đổi chiều quay khi đảo cực.
3. **Công tắc & Rơ-le**: Bấm vào công tắc là gạt đóng/ngắt có âm thanh "cạch" cơ học; cuộn hút rơ-le hút tiếp điểm khi có dòng kích.
4. **Màn hình hiển thị**: Màn hình 7 thanh (7-segment) và màn hình ký tự LCD 1602 hiển thị đúng số/chữ theo tín hiệu số.

---

### PHÂN HỆ 6: ĐIỆN TỬ LẬP TRÌNH (MCU SUB-SYSTEM)
1. **Linh kiện Vi điều khiển ảo**:
   * Hỗ trợ các chip phổ biến nhất: **ATmega328P (Arduino Uno)**, **ATmega2560 (Arduino Mega)**, **8051 (AT89C51)**.
   * Hiển thị đầy đủ hàng chân I/O: D0 - D13, A0 - A5, VCC, GND, RESET.
2. **Nạp Code 1 chạm**:
   * Bấm vào chip $\rightarrow$ Chọn **"Nạp File HEX/BIN"** từ điện thoại.
   * Hoặc mở trình soạn thảo code tích hợp: Viết code C/Arduino ngay trên app, bấm **Biên dịch & Nạp** là chip chạy thực tế.
3. **Giao tiếp ngoại vi ảo**:
   * Cổng Serial Terminal ảo: Hiển thị dữ liệu `Serial.println()` từ virtual MCU truyền ra theo tốc độ Baud 9600 / 115200.

---

### PHÂN HỆ 7: PHÒNG LAB TÍNH TOÁN & AI COPILOT (FORMULA & AI LAB)
Một tab riêng biệt phục vụ thiết kế từ yêu cầu bài toán:
1. **Bộ tính toán nguồn & mạch kinh điển (Offline Formula Engine)**:
   * Ví dụ: Thiết kế nguồn xung **AC 220V $\rightarrow$ DC 5V – 12V PWM tải 2A**:
     - Người dùng chỉ cần nhập 3 con số: $V_{in}$, $V_{out}$, $I_{out}$.
     - App tự động tính ra toàn bộ bảng thông số linh kiện (Tỷ số biến áp, tụ lọc $\mu\text{F}$, cuộn cảm $\mu\text{H}$, mã Diode, mã IC nguồn).
2. **Nút bấm kỳ diệu "VẼ MẠCH NÀY RA MÀN HÌNH" (Auto-Render)**:
   * Sau khi tính toán xong, bấm 1 nút là toàn bộ sơ đồ nguyên lý đã nối dây hoàn chỉnh tự động xuất hiện trên Canvas chính!

---

## 3. THIẾT KẾ BỐ CỤC GIAO DIỆN (UI WIREFRAME & LAYOUT)

### 3.1. Giao diện chế độ Màn hình Ngang (Landscape - Chuyên nghiệp cho Tablet / Phone lớn)
```
┌─────────────────────────────────────────────────────────────────────────────┐
│ [PED] File | Edit | View | Calculate | AI Assistant           [RUN SIM] ▶   │
├────────┬───────────────────────────────────────────────────────────┬────────┤
│ LINH   │                                                           │ THÔNG  │
│ KIỆN   │                  INFINITE WORKSPACE CANVAS                │ SỐ /   │
│ QUICK  │                                                           │ TÀI    │
│ TRAY   │        [VCC]                                              │ NGUYÊN │
│        │          │                                                │        │
│ [ R ]  │         [R1] (10k)                                        │ Thuộc  │
│ [ C ]  │          │                                                │ tính:  │
│ [ L ]  │          ├──────────────┐                                 │        │
│ [Diode]│          │              │                                 │ R1:    │
│ [BJT]  │     ┌────┴────┐     ┌───┴───┐                             │ Value: │
│ [OpAmp]│     │   BJT   │     │ LED 1 │ <--- (Sáng rực rỡ)          │  10kΩ  │
│ [ 555 ]│     │ 2N3904  │     │ (Đỏ)  │                             │        │
│ [ MCU ]│     └────┬────┘     └───┬───┘                             │ Toler: │
│ [GND]  │          │              │                                 │  5%    │
│ [Osc]  │         [GND]          [GND]                              │        │
│        │                                                           │        │
│        │  ┌──────────────────────────────────────────────────┐     │        │
│        │  │ TELEMETRY POPUP TRÊN BJT:                        │     │        │
│        │  │ Vbe: 0.69V | Vce: 4.15V | Ib: 12uA | Ic: 1.8mA   │     │        │
│        │  │ Trạng thái: LINEAR ACTIVE (Khuếch đại tuyến tính)│     │        │
│        │  └──────────────────────────────────────────────────┘     │        │
├────────┴───────────────────────────────────────────────────────────┴────────┤
│ [HUD: Zoom 100%] [Snap: ON] [Auto-Route: ON]               [Layer: Schematic]│
└─────────────────────────────────────────────────────────────────────────────┘
```

### 3.2. Bảng màu sắc & Phong cách Thiết kế (Design Language)
* **Tone màu chủ đạo**: **Technical Dark Mode** (Nền đen than `#121212`, Lưới tọa độ xám mờ `#242424`).
* **Đường dây điện (Nets)**: Xanh lá cây điện tử rực rỡ (`#00E676`) khi có điện thế; Xám bạc (`#B0BEC5`) khi ở trạng thái ngắt.
* **Điểm nối (Junctions) & Chân (Pins)**: Đỏ san hô (`#FF5252`) khi chưa nối; Xanh ngọc (`#00E5FF`) khi đã gắn dính từ tính.
* **Cửa sổ Telemetry Pop-up**: Kính mờ Acrylic mờ 80% (*Frosted Glass Blur*) với viền neon mỏng, tạo cảm giác công nghệ cao như các thiết bị trong phim viễn tưởng.
