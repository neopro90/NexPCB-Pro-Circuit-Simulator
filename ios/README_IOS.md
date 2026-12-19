# NexPCB Pro for iOS & iPadOS — Kiến Trúc Đa Phân Tầng Firmware (iOS 4.0 → iOS 18.0+)

Thư mục `ios/` chứa toàn bộ mã nguồn Native C/C++/Objective-C/Objective-C++/Swift, dự án Xcode (`.xcodeproj`), trình điều khiển **Bút cảm ứng iPad / Apple Pencil** và các gói cài đặt độc lập (`.mobileconfig` WebClip + Offline Bundle) được phân chia chuẩn xác theo **3 phân tầng hệ điều hành iOS** để vượt qua các rào cản cứng về ABI (`armv6`/`armv7` 32-bit bị Apple loại bỏ từ iOS 11, Swift yêu cầu iOS 7+, `WKWebView` yêu cầu iOS 8+, `NSJSONSerialization` yêu cầu iOS 5+).

---

## 1. Bảng Phân Tầng Firmware & Thiết Bị Hỗ Trợ (Universal iPhone + iPad)

| Phân tầng | Dải Firmware | Thiết bị iPhone & iPad tương thích | Kiến trúc Native & C++ | Hỗ trợ Bút cảm ứng trên iPad |
| :--- | :---: | :--- | :--- | :--- |
| **Tier 1 (`NexPCBLegacy`)** | **iOS 4.0 – 8.4.1** | iPhone 3G/3GS/4/4S/5/5s/6 · **iPad 1 (iOS 4.2–5.1.1)**, iPad 2/3/4, iPad mini 1, iPad Air 1 | `armv6` / `armv7` / `arm64` · Objective-C **MRR** (`-fno-objc-arc`, không dùng `NSJSONSerialization`/Storyboard/AutoLayout) + **ANSI C89 JSON** + **ANSI C++98** `NexSpiceLegacy98` (`pthread_mutex_t`) + `UIWebView` | **Bút cảm ứng điện dung (Capacitive Stylus)**: Vùng khóa chống tỳ cổ tay trái/phải (*Wrist-Guard*), khóa nét đơn chống chạm lòng bàn tay (*Palm-Radius Filter*), lực nhấn nội suy theo vận tốc và **Kính lúp tâm ngắm 2.5× (Precision Loupe)** |
| **Tier 2 (`NexPCBClassic`)** | **iOS 9.0 – 12.5.7** | iPhone 4S/5/5c/5s/6/6s/7/8/X · iPad 2/3/4, iPad Air 1/2, iPad mini 2/3/4, **iPad Pro 9.7"/10.5"/12.9" (Gen 1/2)**, iPad Gen 6 | `armv7` + `arm64` · Objective-C++ (`ARC`) + **C++11** `SpiceEngine` (223 linh kiện) + `WKWebView` + `UITraitCollection` Split View | **Apple Pencil Gen 1 & Gen 2**: Nhận diện phần cứng `UITouchTypeStylus` (iOS 9.1+), lấy mẫu **240 Hz `coalescedTouches`**, lực nhấn `force`, góc nghiêng `altitudeAngle`/`azimuth`, chế độ **Pencil Vẽ / 1 Ngón Tay Kéo Canvas**, và **Gõ đúp thân bút (`UIPencilInteraction`, iOS 12.1+)** |
| **Tier 3 (`NexPCBPro`)** | **iOS / iPadOS 13.0 – 18.0+** | iPhone 6s/SE → **iPhone 16 Pro Max** (Dynamic Island) · iPad Gen 5–10, iPad mini 5–7, iPad Air 3–M2, **iPad Pro M1/M2/M4** | `arm64` · **Swift 5.9** + `UISceneDelegate` (đa cửa sổ Stage Manager) + **C++17** `SpiceEngine` + `WKWebView` | **Apple Pencil 1 / 2 / USB-C / Apple Pencil Pro**: Đầy đủ 240 Hz + Chặn `UIScribbleInteraction` không cướp nét vẽ mạch + **Hover không chạm (`UIHoverGestureRecognizer` + `zOffset` M2/M4)** + **Bóp thân bút (`Squeeze` iOS 17.5+)** mở vòng công cụ nhanh + **Xoay thân bút (`Barrel Roll` `rollAngle`)** xoay linh kiện |

---

## 2. Cấu Trúc Thư Mục `ios/`

```text
ios/
├── SharedCore/                       # Nhân C89 / C++98 / C++11 / C++17 dùng chung cho cả 3 Tier
│   ├── include/
│   │   ├── nex_spice_c_api.h         # Giao diện C ABI đồng nhất (Objective-C, Obj-C++, Swift)
│   │   └── NexJsonLegacy.h           # Trình phân tích & escape JSON ANSI C89 cho iOS 4.0
│   ├── src/
│   │   ├── NexJsonLegacy.c
│   │   ├── NexSpiceLegacy98.h/.cpp   # Bộ giải MNA + AVR .HEX VM chuẩn ANSI C++98 cho iOS 4-8
│   │   └── nex_spice_c_api.cpp       # Cầu nối C ABI tự động chọn C++98 hoặc C++11/17
│   └── tests/
│       └── test_ios_shared_core.cpp  # Kiểm thử biên dịch nghiêm ngặt trên cả C++98, C++11, C++17
├── WebCADCore/                       # Giao diện & Động cơ CAD ES5 tương thích iOS 4.0 -> iOS 18+
│   ├── 01_polyfills_and_bridge_es5.js
│   ├── 02_catalog_data_es5.js        # 223 linh kiện, 80+ footprint nm, 64 MPN, 13 mạch mẫu chuẩn
│   ├── 03_mna_spice_and_avr_es5.js   # MNA Newton-Raphson C1 + AVR VM + DRC + SPICE3 .cir
│   ├── 04_pcb_cad_drc_and_fab_es5.js # Router 90°, ECO, PCB 2 lớp, Phủ đồng EMI, DRC 9 luật, Gerber ZIP
│   ├── 05_universal_ui_and_renderers_es5.js
│   └── styles_universal_ios4_18.css  # Adaptive Universal UI: iPad Split Workstation vs iPhone Bottom-Sheet
├── Tier1_Legacy_iOS4_to_iOS8/        # Xcode Project + Objective-C MRR + Capacitive Stylus Driver
├── Tier2_Classic_iOS9_to_iOS12/      # Xcode Project + Objective-C++ + WKWebView + Apple Pencil 1/2
├── Tier3_Modern_iOS13_to_iOS18/      # Xcode Project + Swift 5.9 + SceneDelegate + Apple Pencil Pro
├── tools/
│   └── build_ios_all_tiers.py        # Trình đóng gói icon, .xcodeproj, HTML5 ES5 và .mobileconfig
├── tests/
│   └── test_ios_es5_engine.js        # Bộ test E2E tự động kiểm chứng 223 LK, 13 mạch, PCB DRC, Gerber ZIP, Pencil
└── build/                            # Sản phẩm đóng gói sẵn sàng cài đặt cho từng Tier
    ├── Tier1_iOS4_to_iOS8/           # nexpcb_tier1_ios4.html + NexPCB_Pro_Tier1_iOS4_to_iOS8.mobileconfig
    ├── Tier2_iOS9_to_iOS12/          # nexpcb_tier2_ios9.html + NexPCB_Pro_Tier2_iOS9_to_iOS12.mobileconfig
    └── Tier3_iOS13_to_iOS18/         # nexpcb_tier3_ios13.html + PWA + NexPCB_Pro_Tier3_iOS13_to_iOS18.mobileconfig
```

---

## 3. Hướng Dẫn Build & Cài Đặt Thực Tế

### Cách A: Cài đặt trực tiếp ngay từ Windows (Không cần máy Mac — Hỗ trợ iOS 4.0 → iOS 18.0+)
1. Chạy lệnh đóng gói đa tầng:
   ```powershell
   python ios/tools/build_ios_all_tiers.py
   ```
2. Gửi hoặc mở tệp cấu hình tương ứng với firmware máy qua Safari / AirDrop / HTTP nội bộ / Apple Configurator:
   - **iOS 4.0 – 8.4.1**: `ios/build/Tier1_iOS4_to_iOS8/NexPCB_Pro_Tier1_iOS4_to_iOS8.mobileconfig`
   - **iOS 9.0 – 12.5.7**: `ios/build/Tier2_iOS9_to_iOS12/NexPCB_Pro_Tier2_iOS9_to_iOS12.mobileconfig`
   - **iOS 13.0 – 18.0+**: `ios/build/Tier3_iOS13_to_iOS18/NexPCB_Pro_Tier3_iOS13_to_iOS18.mobileconfig` (hoặc mở `index.html` → *Thêm vào MH chính* dưới dạng Offline PWA).
   iOS sẽ cài biểu tượng ứng dụng **NexPCB Pro** chạy độc lập toàn màn hình (100% Offline, nhúng trọn bộ 223 linh kiện, MNA SPICE và xuất Gerber/SPICE3).

### Cách B: Biên dịch Native Mach-O `.ipa` trên macOS / Xcode
- **Tier 3 (iOS 13.0 – 18.0+, Xcode 15/16)**: mở `ios/Tier3_Modern_iOS13_to_iOS18/NexPCBPro.xcodeproj` hoặc chạy `bash ios/Tier3_Modern_iOS13_to_iOS18/build_tier3_modern.sh`.
- **Tier 2 (iOS 9.0 – 12.5.7, Xcode 9.4–13)**: mở `ios/Tier2_Classic_iOS9_to_iOS12/NexPCBClassic.xcodeproj` hoặc chạy `bash ios/Tier2_Classic_iOS9_to_iOS12/build_tier2_classic.sh`.
- **Tier 1 (iOS 4.0 – 8.4.1, Xcode 4.4–9.4 / Theos `ldid`)**: mở `ios/Tier1_Legacy_iOS4_to_iOS8/NexPCBLegacy.xcodeproj` hoặc chạy `bash ios/Tier1_Legacy_iOS4_to_iOS8/build_tier1_legacy.sh`.
