# NexPCB Pro — Circuit Simulator & 2-Layer / 3D PCB CAD (Android & iOS 4.0–18.0+ Universal)

Ứng dụng CAD điện tử & mô phỏng mạch đa nền tảng cho **Android (API 26–36)** và **iOS / iPadOS (iOS 4.0 → iOS 18.0+, hỗ trợ Universal cả iPad & iPhone kèm Bút cảm ứng / Apple Pencil)**. Hệ thống kết hợp **vẽ sơ đồ nguyên lý (Schematic)**, **mô phỏng mạch thời gian thực bằng bộ giải MNA Newton-Raphson nhúng + máy ảo AVR 8-bit `.HEX`**, **đồng bộ Schematic → Netlist → PCB 2 lớp (ECO)**, **thiết kế mạch in 2D chính xác tới nanometre (`Int64 nm`)**, **phủ đồng chống nhiễu EMI 45° & khâu Via GND chu vi**, **xuất gói sản xuất 12 tệp Gerber RS-274X / Excellon / BOM / Centroid ZIP** và **xem mô hình mạch in 3D PBR**.

---

## Tài liệu Kiến trúc Nền & Báo cáo Kiểm định

- **Báo cáo Audit Chuyên Sâu & Kiến trúc iOS 4.0–18.0+ (9.8/10 — Mới nhất):** [audit_reports/AUDIT_DEEP_ARCHITECTURE_AND_IOS_2026-12-19.md](audit_reports/AUDIT_DEEP_ARCHITECTURE_AND_IOS_2026-12-19.md)
- **Kiến trúc Hệ thống & Đánh giá Nền tảng:** [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · [PROJECT_SPECIFICATION.md](PROJECT_SPECIFICATION.md) · [AUDIT_00_REPOSITORY_MAP.md](AUDIT_00_REPOSITORY_MAP.md)
- **Hướng dẫn Kiến trúc, Phân tầng Firmware & Build iOS (iOS 4 → iOS 18+):** [ios/README_IOS.md](ios/README_IOS.md)
- **Mô hình Dữ liệu PCB `Int64 nm` & Thư viện 223 Linh kiện:** [docs/PCB_DATA_MODEL.md](docs/PCB_DATA_MODEL.md) · [docs/COMPONENT_LIBRARY_AUDIT.md](docs/COMPONENT_LIBRARY_AUDIT.md)
- **Lịch sử các đợt Kiểm định trước:** [audit_reports/AUDIT_PRODUCTION_RELEASE_2026-12-16.md](audit_reports/AUDIT_PRODUCTION_RELEASE_2026-12-16.md) · [audit_reports/AUDIT_2026-12-16.md](audit_reports/AUDIT_2026-12-16.md)

---

## Ma Trận Tính Năng Đa Nền Tảng Đã Kiểm Chứng (Android & iOS Universal)

| Phân hệ | Tính năng | Chi tiết Kỹ thuật Đã Xác minh Tự động |
| :--- | :--- | :--- |
| **Canonical CAD Model** | `ProjectDocument` (`schemaVersion = 3`) | Tách bạch `SchematicDocument`, `Netlist` và `PcbDocument`. Tọa độ PCB chuẩn nguyên 64-bit nanometre (`1 mm = 1_000_000 nm`); lưu trữ nguyên tử `.tmp → fsync → .bak → ATOMIC_MOVE` trên Android & Offline Storage trên iOS. |
| **Standard Component Library** | **223 linh kiện chuẩn** (10 nhóm), **94 footprint JEDEC/IPC**, **64 MPN**, **13 mạch mẫu** | Đồng bộ đối xứng 1:1 giữa Android Kotlin và iOS (`IosCrossPlatformCatalogParityTests.kt`), 100% linh kiện có mô hình giải tích MNA hợp lệ và ánh xạ chân `SymbolPin → PadNumber`. |
| **Thread-Safe MNA Solver** | C++17 (`libnexpcb_spice_engine.so` & iOS Tier 3), C++11 (iOS Tier 2), C++98 (iOS Tier 1) & ES5 MNA | Bộ giải MNA Newton-Raphson an toàn đa luồng (`m_mutex` + `resetUnlocked()`), giới hạn bước nhảy `pnjlim`, tiếp tuyến trơn $C^1$ `vKnee` (`exp <= 80.0`) và bão hòa BJT trơn $C^\infty$ $\tanh(V_{CE}/0.15)$. Toàn bộ **13/13 mạch mẫu** vượt qua DRC 0 lỗi và hội tụ DC + Transient trên mọi nền tảng. |
| **AVR Firmware VM** | Máy ảo lệnh AVR 8-bit (`AvrVm`) | Nạp tệp Intel `.HEX` (kiểm tra checksum) chạy trực tiếp mã máy cho `ATMEGA328P` / `ATMEGA2560`; chặn trung thực với `ESP32` / `STM32F103` / `AT89C51`. |
| **PCB 2D, EMI Pour & Gerber ZIP** | Auto-Router 2 lớp + Phủ đồng EMI 4 chế độ + Khâu Via GND + 12-file Gerber ZIP | Đồng bộ ECO bảo toàn đường đồng, phủ đồng chống nhiễu 45° với cầu nhiệt 4 chấu, khâu Via GND chu vi, kiểm tra 9 nhóm luật DRC hình học, xuất 7 Gerber RS-274X (gồm `%LPC*%` và pad Obround `%ADD..O*%`), 2 tệp khoan Excellon, BOM & Centroid CSV. |
| **3D PBR PCB Viewer** | OpenGL ES 3.0 (Android) & Isometric/3D PBR Canvas (iOS) | Dựng bo mạch 3D trực tiếp từ `PcbDocument`; nạp `.glb`/`.gltf`/`.obj`/`.stl` an toàn bộ nhớ (16 MB / 150k tam giác) với kiểm tra `Path.normalize().startsWith(basePath)` chống path-traversal. |
| **iOS 4.0 → 18.0+ Universal & iPad Stylus / Apple Pencil** | 3 Phân tầng Firmware cho **iPad & iPhone** + Bút cảm ứng | **Tier 1 (iOS 4.0–8.4.1):** `armv6`/`armv7`/`arm64`, Obj-C MRR, C89/C++98, `UIWebView`, chống tì tay bút điện dung + kính lúp 2.5×.<br>**Tier 2 (iOS 9.0–12.5.7):** `armv7`/`arm64`, Obj-C++ ARC, C++11, `WKWebView`, Apple Pencil Gen 1/2 240 Hz + lực nhấn + nghiêng + gõ đúp.<br>**Tier 3 (iOS/iPadOS 13.0–18.0+):** `arm64`, Swift 5.9, C++17, `WKWebView` + PWA, Apple Pencil 1/2/USB-C/Pro (khóa `UIScribble`, Hover `zOffset`, Double-Tap, Squeeze, Barrel Roll).<br>Tự động xuất kèm 3 gói cấu hình **`.mobileconfig` WebClip** cài trực tiếp offline lên mọi máy iPhone/iPad từ iOS 4 đến iOS 18+. |

---

## Lệnh Build & Kiểm Thử Tự Động (Windows / macOS / Linux)

```powershell
# 1. Kiểm thử Đa Chuẩn C89 / C++98 / C++11 / C++17 cho Android & iOS SharedCore (18 + 12 tests PASS, 0 warnings)
cd "D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator"
clang -std=c89 -pedantic -Wall -Wextra -Werror -c ios/SharedCore/src/NexJsonLegacy.c -I ios/SharedCore/include -o "$env:TEMP\NexJsonLegacy.o"
clang++ -std=c++98 -pedantic -Wall -Wextra -Werror -DNEX_FORCE_LEGACY_CPP98=1 ios/SharedCore/tests/test_ios_shared_core.cpp ios/SharedCore/src/nex_spice_c_api.cpp ios/SharedCore/src/NexSpiceLegacy98.cpp "$env:TEMP\NexJsonLegacy.o" -I ios/SharedCore/include -I ios/SharedCore/src -o "$env:TEMP\test_tier1.exe"; & "$env:TEMP\test_tier1.exe"
clang++ -std=c++17 -Wall -Wextra -Werror android_app/app/src/main/cpp/tests/test_spice_engine.cpp android_app/app/src/main/cpp/SpiceEngine.cpp android_app/app/src/main/cpp/AvrVm.cpp android_app/app/src/main/cpp/NgSpiceBridge.cpp -I android_app/app/src/main/cpp -o "$env:TEMP\test_spice.exe"; & "$env:TEMP\test_spice.exe"

# 2. Build Toàn Bộ 3 Phân Tầng iOS (iOS 4-8, iOS 9-12, iOS 13-18+: .xcodeproj + HTML5 Offline + .mobileconfig) & Chạy 6/6 Suite E2E
python ios/tools/build_ios_all_tiers.py
node ios/tests/test_ios_es5_engine.js

# 3. Bộ Kiểm Thử Android JVM (84/84 PASS) & Android Lint (0 Errors)
cd "D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator\android_app"
.\gradlew.bat testDebugUnitTest lintDebug --console=plain
```

Trên macOS có cài Xcode để đóng gói `.app` / `.ipa` cho từng phân tầng iOS:
```bash
bash ios/Tier1_Legacy_iOS4_to_iOS8/build_tier1.sh     # iOS 4.0 - 8.4.1
bash ios/Tier2_Classic_iOS9_to_iOS12/build_tier2.sh   # iOS 9.0 - 12.5.7
bash ios/Tier3_Modern_iOS13_to_iOS18/build_tier3.sh   # iOS / iPadOS 13.0 - 18.0+
```
