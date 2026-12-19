# 🏛️ ĐẶC TẢ BỐ CỤC GIAO DIỆN & LUỒNG TRUY CẬP CHUẨN KỸ SƯ
**Dự án:** Pocket Electrical Drawing (PED)
*Đường dẫn:* `D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator\UI_UX_WORKFLOW_AND_LAYOUT_ARCHITECTURE.md`

---

## 1. MÀN HÌNH KHỞI ĐỘNG (APP LAUNCH & PROJECT DASHBOARD)

Khi vừa mở ứng dụng, màn hình xuất hiện ngay tại **Giao diện Quản lý Dự án (Dashboard)**:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│ [PED] POCKET ELECTRICAL DRAWING                        [🔍 Tìm kiếm]  [⚙️]   │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│   ┌──────────────┐   ┌──────────────┐   ┌──────────────┐   ┌──────────────┐ │
│   │      ➕      │   │  [Preview]   │   │  [Preview]   │   │  [Preview]   │ │
│   │              │   │              │   │              │   │              │ │
│   │  TẠO DỰ ÁN   │   │ Mạch Nguồn   │   │ Mạch 555     │   │ Mạch Cầu H   │ │
│   │     MỚI      │   │ 12V 2A       │   │ Tạo Xung 1k  │   │ Điều Tốc     │ │
│   └──────────────┘   └──────────────┘   └──────────────┘   └──────────────┘ │
│                                                                             │
│   ┌──────────────┐   ┌──────────────┐   ┌──────────────┐   ┌──────────────┐ │
│   │  [Preview]   │   │  [Preview]   │   │  [Preview]   │   │  [Preview]   │ │
│   │              │   │              │   │              │   │              │ │
│   │ Mạch Đếm Số  │   │ Mạch Lọc Âm  │   │ Mạch Cảm Biến│   │ Dự án mẫu:   │ │
│   │ 74HC595      │   │ Sallen-Key   │   │ MQ-2 Báo Gas │   │ Arduino Uno  │ │
│   └──────────────┘   └──────────────┘   └──────────────┘   └──────────────┘ │
│                                                                             │
│   [Hiển thị theo Grid 4x5, cuộn dọc mượt mà. Nếu là người dùng mới:         │
│    Chỉ có ô "+" và các thẻ Dự án Mẫu (Samples) chuẩn để mở vọc ngay]       │
└─────────────────────────────────────────────────────────────────────────────┘
```

* **Lưới dự án (Grid 4x5)**:
  - Ô đầu tiên luôn là thẻ **`[ ➕ TẠO DỰ ÁN MỚI ]`**.
  - Các ô tiếp theo hiển thị thumbnail hình vẽ mạch thực tế thu nhỏ, tên dự án, ngày sửa đổi cuối cùng.
  - Nếu chưa có dự án cá nhân: Hiển thị danh mục **Thư viện Dự án Mẫu** (Templates: Nguồn xung, Mạch dao động, Mạch logic 74xx, Dự án mẫu Arduino).

---

## 2. GIAO DIỆN WORKSPACE THIẾT KẾ (DRAWING MODE - 16:9 LANDSCAPE FULLSCREEN)

Khi bấm Tạo mới hoặc Mở một dự án, ứng dụng **tự động khóa và chuyển sang màn hình ngang 16:9 toàn màn hình**. 

Toàn bộ màn hình được giải phóng cho bản vẽ, **chỉ duy nhất có một Thanh Header tích hợp thu gọn ở trên cùng**:

```
┌──────────────────────────────────────────────────────────────────────────────────────────────────┐
│  1/4 BÊN TRÁI: ĐIỀU KHIỂN HỆ THỐNG      │       3/4 BÊN PHẢI: RIBBON THƯ VIỆN LINH KIỆN TRƯỢT     │
│  [ ✕ Đóng ] [ 💾 Lưu ] [ ▦ Lưới ] [ ▶ RUN ]│ [ ⚡Nguồn ] [ 🎛️R-L-C ] [ 💡BánDẫn ] [ 📟IC ] [ 💻MCU ] │
├─────────────────────────────────────────┴────────────────────────────────────────────────────────┤
│                                                                                                  │
│                                                                                                  │
│                              VÙNG KHÔNG GIAN BẢN VẼ CHÍNH (WORKSPACE)                            │
│                                      (Chiếm 95% diện tích màn hình)                              │
│                                                                                                  │
│                 Khi bấm vào một nhóm linh kiện ở 3/4 Header bên phải:                            │
│                 ┌────────────────────────────────────────────────────────┐                       │
│                 │ POP-UP CATALOG LINH KIỆN (Có Scroll cuộn):             │                       │
│                 │ ┌──────────────┐ ┌──────────────┐ ┌──────────────┐     │                       │
│                 │ │ [Ký hiệu 2D] │ │ [Ký hiệu 2D] │ │ [Ký hiệu 2D] │ ... │                       │
│                 │ │ 2N3904 (NPN) │ │ 2N3906 (PNP) │ │ IRFZ44N (MOS)│     │                       │
│                 │ └──────────────┘ └──────────────┘ └──────────────┘     │                       │
│                 └────────────────────────────────────────────────────────┘                       │
│                                                                                                  │
└──────────────────────────────────────────────────────────────────────────────────────────────────┘
```

### 2.1. Phân bổ tỉ lệ Thanh Header:
1. **1/4 Bên Trái (Thanh điều khiển hệ thống)**:
   * **Icon `✕` (Close)**: Lưu tự động và đóng dự án quay về Dashboard.
   * **Icon `💾` (Save)**: Lưu trạng thái và xuất bản sao lưu KiCad.
   * **Icon `▦` (Grid)**: Bấm để chuyển đổi mật độ lưới (Dày $\rightarrow$ Vừa $\rightarrow$ Mịn $\rightarrow$ Tắt lưới).
   * **Icon `▶` (RUN Simulator)**: Kích hoạt tiến trình biên dịch mô phỏng.
2. **3/4 Bên Phải (Ribbon Thư viện Trượt ngang)**:
   * Thanh danh mục cuộn ngang dạng vuốt mượt mà, phân loại nhóm chuẩn:
     - `⚡ Nguồn` (VCC, GND, AC, Pin, Xung)
     - `🎛️ Thụ động` (R, L, C, Biến trở, Cuộn cảm)
     - `💡 Bán dẫn` (Diode, Zener, BJT NPN/PNP, MOSFET, LED)
     - `🔌 Cơ điện` (Công tắc, Nút nhấn, Rơ-le, Biến áp, Motor)
     - `📟 IC Tuyến tính & Số` (Op-Amp LM358, 555, Cổng Logic, 74HC595, LCD)
     - `💻 Vi điều khiển` (Arduino Uno, 8051, STM32)
   * **Khi chạm vào một nhóm**: Thả xuống một cửa sổ nhỏ có thanh cuộn (*Scrollable Dropdown Tray*) hiển thị danh sách các linh kiện cụ thể, gồm: **ID/Mã linh kiện + Hình vẽ ký hiệu Schematic 2D thu nhỏ**. Người dùng chạm vào để thả ra giữa màn hình.

---

## 3. CƠ CHẾ CHẠY MÔ PHỎNG: "TỰ ĐỘNG EXPORT & MỞ TAB SIMULATOR MODE"

### 3.1. Tại sao KHÔNG NÊN chạy mô phỏng đè trực tiếp lên Drawing?
Bạn đã chọn một phương án **cực kỳ đúng đắn về mặt kiến trúc phần mềm kỹ thuật (như Altium/Proteus)**:
* Khi bấm **`▶ RUN`**, hệ thống sẽ:
  1. Tự động kiểm tra tính toàn vẹn bản vẽ (*Netlist Validation*: kiểm tra chân treo không nối, chập nguồn âm dương).
  2. **Biên dịch & Export ra một file kịch bản mô phỏng độc lập** (`.sim_package`).
  3. **Tự động mở Tab `SIMULATOR MODE`** và nạp dự án vào chạy.

### 3.2. Lợi ích vượt trội của cơ chế này:
* **Bảo vệ toàn vẹn bản vẽ gốc**: Không bao giờ sợ vô tình chạm tay làm đứt dây hay xóa nhầm linh kiện khi đang bấm nút test.
* **Tự do vọc vạch & Phá mạch ảo**: Trong tab *Simulator Mode*, người dùng có thể thoải mái xoay chiết áp, bấm công tắc, cấp quá áp cho LED nổ khói, đo đạc... mà bản vẽ thiết kế gốc trong tab *Drawing* vẫn nguyên vẹn 100%.
* Khi muốn thay đổi linh kiện hoặc đi lại dây: Chỉ cần bấm nút **`[ ✏️ Sửa Mạch ]`** $\rightarrow$ Hệ thống chuyển về tab *Drawing*, chỉnh sửa xong bấm `RUN` là tự nạp bản mới vào mô phỏng!

---

## 4. CẤU TRÚC PHÂN TÁCH TAB "AI & LAB" THÀNH 2 PHÂN HỆ ĐỘC LẬP

```
┌─────────────────────────────────────────────────────────────────────────────┐
│ TAB: AI & LAB                                                               │
├──────────────────────────────────────────┬──────────────────────────────────┤
│ PHÂN HỆ 1: PHÒNG LAB TÍNH TOÁN (LAB)     │ PHÂN HỆ 2: TRỢ LÝ KỸ SƯ AI (AI)  │
│                                          │                                  │
│ [+] TẠO MẠCH MẪU MỚI:                    │ [ CỬA SỔ HỘP THOẠI CHAT COPILOT ]│
│ Danh mục loại mạch gợi ý:                 │                                  │
│ - 🔌 Nguồn AC/DC (Linear / Buck / Boost) │ "Chào bạn! Tôi đã nạp toàn bộ    │
│ - 📊 Mạch ADC / Cảm biến đo lường        │  sơ đồ mạch từ tab Drawing.      │
│ - 🎛️ Bộ lọc Analog (Low/High/Band-pass)  │  Tôi có thể đo kiểm, chẩn đoán   │
│ - ⏰ Mạch xung số / Timer 555            │  hoặc thiết kế lại mạch giúp bạn"│
│                                          │                                  │
│ BẢNG NHẬP THÔNG SỐ:                      │ BỘ CÔNG CỤ THAO TÁC CỦA AI:      │
│ - Vin: [ 220 ] V AC                      │ 🛠️ inspect_circuit()             │
│ - Vout: [ 12 ] V DC PWM                  │ 🛠️ calculate_component_values() │
│ - Iout: [ 2.0 ] A                        │ 🛠️ diagnose_faults_and_burnout() │
│                                          │ 🛠️ auto_route_and_layout()       │
│ [ 🔨 BUILD SCHEMATIC ]                   │                                  │
│        ↓                                 │ Khung nhập Prompt / Voice:       │
│ [ 🚀 EXPORT QUA TAB DRAWING ]            │ [ Nhập lệnh cho AI...      ] [>] │
│ (Auto-Placement + Smart Net Routing)     │                                  │
└──────────────────────────────────────────┴──────────────────────────────────┘
```

### 4.1. Phân hệ 1: Phòng Lab Tính Toán Mạch (Lab)
1. **Nút `[+] Tạo Mạch Mẫu Mới`**:
   * Danh mục mạch gợi ý chuyên sâu: *AC/DC Converter, DC-DC Buck/Boost, Mạch khuếch đại vi sai Op-Amp, Mạch cầu H điều tốc motor, Mạch tạo sóng sin/tam giác/xung vuông*.
2. **Nhập thông số đầu vào**:
   * Người dùng chỉ cần gõ yêu cầu mong muốn (ví dụ: $V_{in} = 220\text{V AC}, V_{out} = 12\text{V DC}, I = 2\text{A}$).
3. **Nút `[ 🔨 BUILD SCHEMATIC ]` & `[ 🚀 EXPORT QUA TAB DRAWING ]`**:
   * Hệ thống tính toán chính xác giá trị linh kiện và tạo ra sơ đồ nguyên lý hoàn chỉnh.
   * **Thuật toán Định hướng Sắp xếp & Chống rối mạch (Smart Net Routing)**:
     - Tự động sắp xếp các khối linh kiện theo chiều luồng tín hiệu chuẩn công nghiệp: *Nguồn vào bên trái $\rightarrow$ Tầng biến đổi ở giữa $\rightarrow$ Tải tiêu thụ ở bên phải*.
     - Sử dụng cơ chế **Net Labels / Bus Labels** (gắn nhãn tên đường dây như `+12V`, `PWM_OUT`, `GND`) đối với các đường dây xa, thay vì kéo dây chằng chịt cắt ngang linh kiện, giúp bản vẽ sạch sẽ 100%, không bị rối mắt và không bị lỗi nhận dạng kết nối!

---

### 4.2. Phân hệ 2: Trợ lý Kỹ sư AI Toàn năng (AI Copilot)
AI không chỉ là một khung chat trò chuyện phiếm, mà được cấp một **BỘ CÔNG CỤ NGOẠI VI (AI TOOLKIT)** cho phép tác tử AI trực tiếp can thiệp và kiểm soát mạch:

1. **Công cụ Đọc & Thấu cảm Mạch (`inspect_circuit`)**:
   * AI có quyền đọc toàn bộ danh sách linh kiện, thông số và các điểm nối dây từ tab *Drawing* và kết quả đo từ tab *Simulator*.
2. **Công cụ Chẩn đoán Sự cố (`diagnose_faults`)**:
   * Khi mạch chạy không như ý muốn, người dùng bấm hỏi: *"Tại sao motor không quay?"*.
   * AI tự động đọc log mô phỏng và chẩn đoán chính xác:
     > *"Motor không quay vì Transistor Q1 chưa dẫn bão hòa (Vbe đo được chỉ có 0.25V < 0.7V). Nguyên nhân do điện trở định thiên R1 = 100kΩ quá lớn, khiến dòng Ib chỉ đạt 0.05mA. Bạn cần giảm R1 xuống 2.2kΩ."*
3. **Công cụ Tính toán Kỹ thuật điện (`calculate_parameters`)**:
   * Tự động giải các phương trình vi tích phân, tính hằng số thời gian $\tau = RC$, hệ số khuếch đại $A_v = -R_f / R_{in}$, tần số cộng hưởng $f_0 = \frac{1}{2\pi\sqrt{LC}}$.
4. **Công cụ Thao tác & Chỉnh sửa Mạch trực tiếp (`modify_circuit_and_route`)**:
   * Người dùng ra lệnh: *"Hãy thêm cho tôi một diode chống ngược cực tính 1N4007 ở ngõ vào và đổi tụ lọc thành 4700uF"*.
   * AI thực thi công cụ và **tự động chèn linh kiện, sửa giá trị và đi lại dây ngay trên bản vẽ** của người dùng mà người dùng không cần phải tự tay gắp từng con!
