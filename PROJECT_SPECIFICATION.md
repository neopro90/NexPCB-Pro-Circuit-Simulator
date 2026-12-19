# ⚡ NEXPCB PRO / POCKET PROTEUS — QUY CHUẨN KỸ THUẬT & ĐÁNH GIÁ KIẾN TRÚC NỀN TẢNG
**Tài liệu Quy chuẩn Kỹ thuật, Kiến trúc Đa Nền Tảng (Android + iOS 4.0–18.0+) & Báo Cáo Kiểm Định**
- **Đường dẫn dự án:** `D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator`
- **Kiến trúc chi tiết & dữ liệu `Int64 nm`:** [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · [docs/PCB_DATA_MODEL.md](docs/PCB_DATA_MODEL.md)
- **Kiến trúc & Hướng dẫn Build iOS (iOS 4.0 → 18.0+):** [ios/README_IOS.md](ios/README_IOS.md)
- **Báo cáo Audit Chuyên Sâu mới nhất (2026-12-19):** [audit_reports/AUDIT_DEEP_ARCHITECTURE_AND_IOS_2026-12-19.md](audit_reports/AUDIT_DEEP_ARCHITECTURE_AND_IOS_2026-12-19.md)

---

## 1. TỔNG QUAN SẢN PHẨM & HIỆN TRẠNG TRIỂN KHAI THỰC TẾ (CANONICAL v3)

> **Lưu ý đồng bộ kiến trúc (Audit 2026-12-19):** Phiên bản đặc tả sơ khởi trước đây mô tả C++20 / Eigen-KLU / SQLite / KiCad `.kicad_sch`. Trong quá trình phát triển thực tế lên **NexPCB Pro (`com.nexpcb.pro`, `ProjectDocument` schema v3)** và mở rộng sang **iOS 4.0 – 18.0+**, kiến trúc thực tế đã được chuẩn hóa trung thực, gọn nhẹ và không phụ thuộc thư viện ngoài như sau:

| Thành phần Kiến trúc | Đặc tả Sơ khởi (Cũ) | Kiến trúc Thực tế Đã Kiểm Chứng (Android & iOS Production) |
| :--- | :--- | :--- |
| **Mô hình dữ liệu CAD** | State tạm trong bộ nhớ | **`ProjectDocument` (`schemaVersion = 3`)**: tách biệt `SchematicDocument`, `Netlist`, `PcbDocument` (`Int64` nanometre: `1 mm = 1_000_000 nm`), lưu trữ nguyên tử `.tmp → fsync → .bak → ATOMIC_MOVE` (Android) và `localStorage` / Native Document Storage (iOS). |
| **Động cơ Mô phỏng MNA** | Đề xuất C++20 + Eigen/KLU | **Bộ giải MNA Newton-Raphson tự chủ đa chuẩn**: C++17 (`libnexpcb_spice_engine.so` trên Android & iOS Tier 3), C++11 (iOS Tier 2), ANSI C++98 (`NexSpiceLegacy98.cpp` cho iOS 4–8 Tier 1) và ES5 MNA độc lập (`03_mna_spice_and_avr_es5.js`). Tích hợp giới hạn bước nhảy `pnjlim`, nối trơn tiếp tuyến $C^1$ (`vKnee`), bão hòa BJT trơn $C^\infty$ $\tanh(V_{CE}/0.15)$ và **Máy ảo lệnh AVR 8-bit (`AvrVm`)** chạy trực tiếp firmware Intel `.HEX` trên `ATMEGA328P` / `ATMEGA2560`. |
| **Thư viện Linh kiện & Footprint** | Đề xuất SQLite | **Danh mục chuẩn bất biến biên dịch sẵn + Kho tùy chỉnh JSON**: **223 linh kiện chuẩn** (10 nhóm), **94 footprint chuẩn JEDEC/IPC-7351**, **64 mã linh kiện thương mại (MPN)** và **13 mạch mẫu chuẩn kỹ thuật** — đồng bộ đối xứng 1:1 giữa Android Kotlin và iOS ES5/Native (khóa kiểm định tự động bằng `IosCrossPlatformCatalogParityTests.kt`). |
| **Thiết kế PCB & Xuất Sản Xuất** | Đề xuất xuất `.kicad_sch` | **Trình thiết kế PCB 2 lớp hoàn chỉnh**: Đồng bộ ECO giữ nguyên đường đồng cũ, Auto-Router 2 lớp (`F.Cu`/`B.Cu`), phủ đồng chống nhiễu EMI 4 chế độ (có lưới chéo 45° & cầu nhiệt 4 chấu), khâu Via GND chu vi (Faraday cage), kiểm tra **9 nhóm luật DRC hình học**, dựng **3D PBR** và xuất gói ZIP sản xuất **12 tệp chuẩn nhà máy** (7 Gerber RS-274X gồm `%LPC*%` & pad Obround `O`, 2 tệp khoan Excellon PTH/NPTH, BOM CSV, Pick-and-Place Centroid CSV, README). |
| **Nền tảng Hỗ trợ** | Chỉ Android | **Android 8.0+ (API 26–36)** + **iOS / iPadOS 4.0 → 18.0+ Universal (iPhone & iPad)** chia làm 3 phân tầng Firmware chuyên biệt, hỗ trợ đầy đủ **bút cảm ứng điện dung thụ động** (iPad đời đầu iOS 4–8) và **Apple Pencil Gen 1 / Gen 2 / USB-C / Apple Pencil Pro** (240 Hz, lực nhấn, độ nghiêng, Hover, Double-Tap, Squeeze, Barrel Roll). |

---

## 2. KIẾN TRÚC KỸ THUẬT ĐA NỀN TẢNG (ANDROID & iOS 3-TIER)

```text
┌───────────────────────────────────────────────────────────────────────────────────┐
│                         GIAO DIỆN CẢM ỨNG & BÚT STYLUS / PENCIL                   │
│  • Android (API 26-36): Jetpack Compose 2D CAD + OpenGL ES 3.0 PBR 3D Viewer      │
│  • iOS Tier 1 (iOS 4.0-8.4): Obj-C MRR + UIWebView + Palm-Guard & Loupe 2.5x      │
│  • iOS Tier 2 (iOS 9.0-12.5): Obj-C++ ARC + WKWebView + Apple Pencil 1/2 (240Hz)  │
│  • iOS Tier 3 (iOS 13.0-18.0+): Swift 5.9 + WKWebView + Apple Pencil Pro          │
│    (iPad: 3-Column SplitView | iPhone: Full-Bleed Canvas + Thumb-Dock + Sheet)    │
└──────────────────────┬─────────────────────────────────────────┬──────────────────┘
                       │ JNI (Android)                           │ C89 ABI (nex_spice_c_api.h)
                       ▼                                         ▼ & ES5 Dual-Solver Bridge
┌──────────────────────────────────────────────┐  ┌─────────────────────────────────┐
│     CANONICAL C++11 / C++17 ENGINE           │  │   LEGACY ANSI C89 / C++98 CORE  │
│  SpiceEngine.cpp + AvrVm.cpp                 │  │  NexJsonLegacy.c (ANSI C89)     │
│  (Android NDK + iOS Tier 2 & Tier 3 arm64)   │  │  NexSpiceLegacy98.cpp (armv6/7) │
└──────────────────────┴───────────────────────┬──┴─────────────────────────────────┘
                                               ▼
┌───────────────────────────────────────────────────────────────────────────────────┐
│            CHUỖI CÔNG CỤ CAD & SẢN XUẤT MẠCH IN (223 PARTS / 94 FOOTPRINTS)       │
│  Schematic DRC ──► Netlist & SPICE3 (.cir) ──► ECO Sync ──► 2-Layer Auto-Router   │
│  ──► 45° EMI Copper Pour & Faraday Via Stitch ──► 9-Rule PCB DRC ──► Gerber ZIP   │
└───────────────────────────────────────────────────────────────────────────────────┘
```

---

## 3. PHÂN TẦNG FIRMWARE iOS (iOS 4.0 → iOS / iPadOS 18.0+)

Do Apple đã loại bỏ tập lệnh `armv6` sau Xcode 4.4 (iOS 4.2.1), khai tử hoàn toàn kiến trúc 32-bit (`armv7`/`armv7s`) từ iOS 11, cấm `UIWebView` trên App Store hiện đại (`ITMS-90809`) và chỉ mở các API Apple Pencil theo từng thế hệ iOS, bản build iOS được phân tách chính xác thành **3 Phân tầng Firmware**:

1. **Tier 1 — `NexPCBLegacy` (iOS 4.0 – iOS 8.4.1 | `armv6`, `armv7`, `arm64`)**:
   - Dành cho iPhone 3G/3GS/4/4S/5 và iPad 1/2/3/4/Mini 1.
   - Viết bằng **Objective-C Manual Retain-Release (`-fno-objc-arc`)**, bộ phân tích JSON **ANSI C89 (`NexJsonLegacy.c`)** thay cho `NSJSONSerialization` (vốn chỉ có từ iOS 5), nhân mô phỏng **ANSI C++98 (`NexSpiceLegacy98.cpp`)** tương thích `libstdc++`, giao diện dựng trên `UIWebView`.
   - Hỗ trợ bút cảm ứng điện dung trên iPad đời đầu bằng thuật toán **Vùng chặn tì cổ tay trái/phải (Wrist-Guard Exclusion Zone)**, lọc bán kính tiếp xúc lòng bàn tay và **Kính lúp lệch tâm 2.5× (Offset Precision Loupe)**.

2. **Tier 2 — `NexPCBClassic` (iOS 9.0 – iOS 12.5.7 | `armv7`, `arm64`)**:
   - Dành cho iPhone 5/5s/6/6s, iPad Air 1/2, iPad Mini 2/3/4 và **iPad Pro thế hệ đầu (9.7" / 10.5" / 12.9")**.
   - Viết bằng **Objective-C++ ARC**, `WKWebView`, nhân mô phỏng **C++11 Canonical `SpiceEngine.cpp` + `AvrVm.cpp`**.
   - Hỗ trợ phần cứng **Apple Pencil Gen 1 & Gen 2**: lấy mẫu **240 Hz (`coalescedTouchesForTouch:`)**, cảm biến lực nhấn (`force / maximumPossibleForce`), góc nghiêng & hướng bút (`altitudeAngle`, `azimuthAngleInView:`), tự động chuyển chế độ **Pencil-Only Draw / 1-Finger Pan**, và cử chỉ gõ đúp thân bút (`UIPencilInteraction` trên iOS 12.1+).

3. **Tier 3 — `NexPCBPro` (iOS / iPadOS 13.0 – 18.0+ | `arm64`)**:
   - Dành cho toàn bộ iPhone (iPhone 6s → iPhone 16 Pro Max) và iPad / iPad Air / iPad Mini / iPad Pro M1–M4 hiện đại.
   - Viết bằng **Swift 5.9 (`UISceneDelegate`)**, `WKWebView` + Offline Service Worker PWA, nhân mô phỏng **C++17 Canonical `SpiceEngine.cpp` + `AvrVm.cpp`**.
   - Tích hợp trọn bộ **Apple Pencil 1 / 2 / USB-C / Apple Pencil Pro**: khóa nhận dạng chữ viết tay `UIScribbleInteraction` trên mặt vẽ mạch (iPadOS 14+), tia ngắm lơ lửng không chạm **Hover (`UIHoverGestureRecognizer` + `zOffset` iPadOS 13.4+/16.1+)**, gõ đúp chuyển công cụ Dây/Chọn, **Bóp thân bút mở bảng tác vụ nhanh (Pencil Pro Squeeze — iPadOS 17.5+)** và **Xoay trục bút xoay góc linh kiện mượt thời gian thực (Barrel Roll `rollAngle` — iPadOS 17.5+)**.

> **Cài đặt linh hoạt trên mọi thiết bị:** Ngoài 3 dự án Xcode gốc (`.xcodeproj` + script `build_tier1/2/3.sh` xuất `.ipa`), hệ thống build tự động xuất sẵn 3 gói cấu hình **Apple WebClip (`.mobileconfig`)** nhúng toàn bộ 531 KB ứng dụng CAD/SPICE offline để cài biểu tượng toàn màn hình trực tiếp lên bất kỳ máy iPhone/iPad nào từ iOS 4.0 đến iOS 18+ ngay trên Windows mà không cần jailbreak.

---

## 4. KẾT QUẢ ĐÁNH GIÁ AUDIT CHUYÊN SÂU & NGHIỆM THU KỸ THUẬT (2026-12-19)

### 4.1. Tổng hợp Điểm Chất lượng Kiến trúc
- **Điểm thực tế trước khi khắc phục lỗi ẩn (Pre-Audit):** **8.4 / 10** (phát hiện 8 lỗi ẩn ở tầng CI JDK, đồng bộ luồng `SpiceEngine`, hội tụ Newton-Raphson BJT bão hòa & số mũ LED, thoát chuỗi JSON JNI, kiểm tra đường dẫn 3D glTF, đồng bộ `.cir`/Gerber Oval và `dlopen` trên Apple iOS).
- **Điểm sau khi khắc phục & mở rộng iOS 4–18+ (Post-Audit):** **9.8 / 10**.

### 4.2. Bằng chứng Kiểm thử Tự động 100% Xanh
1. **Android JVM Unit Tests:** **84 / 84 PASS** (`testDebugUnitTest`, gồm 79 test nền + 4 test khóa lỗi bảo mật/Gerber/SPICE3 + 1 test đối chiếu 1:1 danh mục 223 linh kiện Android ↔ iOS).
2. **Android & SharedCore Multi-Standard Native C/C++ Tests:**
   - **ANSI C89 (`-std=c89 -pedantic -Werror`):** `NexJsonLegacy.c` biên dịch 0 cảnh báo.
   - **ANSI C++98 (`-std=c++98 -pedantic -Werror`):** **4 / 4 PASS** (`test_ios_shared_core.cpp` cho iOS 4–8 Tier 1).
   - **ISO C++11 (`-std=c++11 -Werror`):** **4 / 4 PASS** (`test_ios_shared_core.cpp` cho iOS 9–12 Tier 2).
   - **ISO C++17 (`-std=c++17 -Werror`):** **4 / 4 PASS** (SharedCore Tier 3) + **18 / 18 PASS** (`test_spice_engine.cpp` kèm bài test đa luồng 4×250 vòng và JSON escaping).
3. **iOS Universal ES5 Engine E2E Tests (`node ios/tests/test_ios_es5_engine.js`):** **6 / 6 SUITES PASS** (223 linh kiện, 94 footprints, 64 MPNs, **13/13 mạch mẫu hội tụ DC + Transient**, phát hiện nổ tụ/cháy trở, chạy mã máy AVR `.HEX`, tự động đi dây PCB 2 lớp + phủ đồng EMI 45° + khâu Via GND + xuất ZIP 12 tệp Gerber RS-274X chuẩn PKZIP, và kiểm thử đầy đủ Palm-Guard + Apple Pencil Pro 240Hz/Hover/Double-Tap/Squeeze/Barrel-Roll).
