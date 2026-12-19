# Báo Cáo Kiểm Thử Logic, Native C++17, Instrumented UI & Đối Chiếu Thị Giác (TEST REPORT)

Dự án: **NexPCB Pro v1.0.0 — Schematic Simulator & 2-Layer / 3D PCB CAD**  
Thư mục gốc: `D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator`  
Môi trường kiểm thử thực tế: Android 13 (`Lite_Phone_Android_13`, API 33, `1080×2400`, `x86_64`) thông qua `D:\Android Studio\00_Pocket_APK_Runner`.  
Ngày kiểm định: `2026-12-16`

---

## 1. Tổng Hợp Kết Quả Kiểm Thử Tự Động (**112/112 PASS**)

| Lớp Kiểm Thử | Bộ Test | Số Bài Test | Kết Quả | Ghi Chú Xác Minh |
| :--- | :--- | :---: | :---: | :--- |
| **Native C++17 Host** | `test_spice_engine.cpp` (`g++ -std=c++17 -O2 -Wall -Wextra`) | **16** | **16/16 PASS** | 0 warning; phủ 15 bài test nền + bài test mở rộng linh kiện mới v1.1 (`LM7812`, `TP4056`, `IRLZ44N`, `1N5819`, `ZENER_3V3`, `MAX485`, `LM35`, `OLED_SSD1306`, `ATTINY85`, `USB_MICRO_B`). |
| **JVM Unit & Integration** | `NexPcbCoreTests` (11), `Phase1..10` (30), `ProductionReadinessRegressionTests` (38) | **79** | **79/79 PASS** | 0 failed, 0 errors, 0 skipped; phủ toàn bộ **223 linh kiện**, **64 MPN**, tiếp xúc 0.000px PNG & PDF, Phủ đồng EMI 2 mặt Solid/Hatched + Khâu Via GND (0 lỗi DRC + Gerber thermal relief), căn gọn `alignFootprintsNeatly`, 13 mạch mẫu, anti-overlap/anti-duplicate wire, atomic `.bak`, SPICE3 syntax. |
| **Android Instrumented (NDK + Storage + PNG/PDF Export)** | `SpiceEngineAndPersistenceInstrumentedTest` | **7** | **7/7 PASS** | Chạy trực tiếp trên `libnexpcb_spice_engine.so`: 13/13 mạch mẫu hội tụ, mở rộng 223 LK (`LM7812` ~12V + `IRLZ44N` đóng dẫn), xuất PNG `1600×1000` & **xuất PDF A4 thực rasterized qua Android `PdfRenderer`**. |
| **Android Instrumented (Compose PCB Touch — Portrait)** | `PcbTouchGestureInstrumentedTest` | **5** | **5/5 PASS** | 12.02s: `boxSelect`, `dragFootprint`, `oneFingerPan`, `pinchZoomOut`, `routeTrack` — 100% pass trên màn hình dọc. |
| **Android Instrumented (Compose PCB Touch — Landscape)** | `PcbTouchGestureInstrumentedTest` | **5** | **5/5 PASS** | 11.68s: 100% pass trên màn hình ngang. |
| **Android Lint** | `:app:lintDebug` + `:app:lintVitalRelease` | — | **0 Errors / 0 Fatal** | Build sạch 133/133 tác vụ Gradle. |
| **TỔNG CỘNG** | **Tất cả lớp kiểm thử** | **112** | **112/112 PASS** | **0 crash (`crash_count = 0` cả Debug & Signed Release APK)** |

---

## 2. Xác Minh Gói Phát Hành Production (Signed Release APK & AAB)

- **Signed Release APK:** `android_app/app/build/outputs/apk/release/app-release.apk` (**4.22 MB**, R8 minify bật, `arm64-v8a` + `x86_64`)
  - `apksigner verify`: **Verified (APK Signature Scheme v2 + v3)**
  - `zipalign -c -P 16 4`: **exit 0 (chuẩn căn lề trang 16KB cho Android 15+/Google Play)**
  - Đã cài đặt trực tiếp và chạy thực tế trên máy ảo Android 13 với `release_crashes = 0` (`audit_reports/evidence_v1_1_visual_fixes/10_release_apk_live_verified.png`).
- **Signed Release AAB:** `android_app/app/build/outputs/bundle/release/app-release.aab` (**5.25 MB**, đã ký hợp lệ).

---

## 3. Hiệu Năng & Độ Ổn Định Runtime (`dumpsys gfxinfo` & `logcat`)

Đo trực tiếp trên **Signed Release APK** trong phiên chạy liên hoàn (Dashboard → NE555 PWM → Simulation + Oscilloscope → PCB 2D Auto-Route 2 lớp → PCB 3D OpenGL ES 3.0):

| Chỉ số | Trước Audit (`AUDIT_2026-12-16`) | Sau Tối Ưu (Signed Release APK) | Cải Thiện |
| :--- | :---: | :---: | :---: |
| **50th percentile frame time** | `109 ms` | **`53 ms`** *(trên GPU ảo `angle_indirect` nền ~45ms)* | **Nhanh hơn 2.1×** |
| **90th percentile frame time** | `235 ms` | **`73 ms`** | **Nhanh hơn 3.2×** |
| **95th percentile frame time** | `350 ms` | **`105 ms`** | **Nhanh hơn 3.3×** |
| **99th percentile frame time** | `1050 ms` | **`450 ms`** *(0 khung > 500ms)* | **Nhanh hơn 2.3×** |
| **Number Missed Vsync** | cao | **17 / 311 (5.4%)** | Ổn định |
| **Number Slow bitmap uploads** | — | **0** | Sạch |
| **Crash / ANR (`logcat`)** | — | **`crash_count = 0`** | **0 lỗi** |

---

## 4. Kho Bằng Chứng Hình Ảnh Thực Tế (Đã Kiểm Tra Trực Quan)

Toàn bộ ảnh chụp màn hình nguyên bản và file xuất thực tế từ thiết bị nằm tại `audit_reports/evidence_production_2026-12-16/`:

1. `01_dashboard_vi.png` — Dashboard tiếng Việt (status bar trắng rõ nét, 0 tiêu đề cắt `...`, nút `+ Tạo Dự Án Mới`, danh sách dự án cá nhân trên đĩa, 13 mạch mẫu kiểm định).
2. `02_dashboard_eng.png` — Chuyển ngôn ngữ thực sang tiếng Anh (`ENG`) hoạt động toàn diện.
3. `03_new_project_blank.png` — Tạo dự án mới mở bản vẽ trống sạch; cụm `▶ MÔ PHỎNG / 💾 / ✕` cố định bên phải không cắt mép.
4. `04_library_111_parts.png` — Ngăn kéo Thư Viện LK chuẩn gồm 111 linh kiện, 10 danh mục, thanh tìm kiếm và nút `+ IPC-7351`.
5. `05_custom_circuit_placed.png` — Thả 4 linh kiện từ thư viện với khoảng đệm tự động chống chồng lấn, hiển thị thanh thuộc tính `TO-92-3` và xác nhận `✓ Đã lưu nguyên tử vào đĩa!`.
6. `06_dashboard_after_restart_persisted.png` — Sau `BackHandler` + `am force-stop` và mở lại, dự án `Tạo Dự Án Mới #1 (4 LK · 0 Net)` vẫn tồn tại nguyên vẹn kèm nút Đổi tên `✎` và Xóa `✕`.
7. `07_bjt_driver_sim_ok.png` — Mạch `Điều Tốc BJT & Motor` sửa chuẩn (`RB 2.2kΩ`, `D1 1N4007` flyback): mô phỏng `LIVE`, LED xanh phát sáng chuẩn màu, dây vuông góc gọn, hạt tiếp xúc chân pin sắc nét.
8. `08b_ne555_clean_schematic.png` — Mạch `Dao Động 555 PWM`: nhãn chân `DIS/TRIG/THRS/GND` và `VCC/RST/OUT/CTRL` nằm gọn trong thân chip, số chân nằm ngoài, 0 thanh pin trôi lơ lửng.
9. `08c_ne555_live_square_wave_scope.png` — Chạy trực tiếp trên **Signed Release APK**: máy hiện sóng hiển thị sóng vuông sống động của `U1` (`f=888.9 Hz`, `5V/d`, `5ms/d`, `TRIG↗`) kèm HUD đo `THRES/TRIG/Vout`.
10. `09_opamp_sim_ok.png` — Mạch `Khuếch Đại LM358` nguồn đôi ±12V: biểu tượng tam giác Op-Amp sắc nét không đè chữ, cầu nhảy giao cắt sạch sẽ, hội tụ `LIVE`.
11. `10_stepper_drc_clean.png` — Mạch `Động Cơ Bước NEMA17`: `DRV1` (A4988 đủ 10 chân), 0 lỗi DRC, hội tụ `LIVE`.
12. `11_overload_fault_blown.png` — Mạch `Sự Cố Quá Tải Cháy Nổ`: `C1` ngược cực/quá áp (`-24V > 16V`) và `R1` quá công suất (`288W`) phát tia lửa cảnh báo trực quan + thông báo `CẢNH BÁO QUÁ TẢI / NGƯỢC CỰC: C1, R1`.
13. `12_pcb2d_autorouted.png` — PCB 2D Editor sau `⚡ Đi 2 Lớp`: `Bo 43×36mm | 16 Trk | 0 Via | Teardrop=18 | Ratsnest=0 | DRC=0 Err`.
14. `13_pcb3d_pbr.png` & `16_release_apk_live_3d_verified.png` — PCB 3D OpenGL ES 3.0 PBR (`3832 Tris`) chạy mượt trên cả Debug lẫn Signed Release APK.
15. `14_export_spice3_valid.png` & `14b_spice3_exported_banner.png` — Modal xuất bản vẽ hiển thị xác thực `✓ SPICE3 SYNTAX: PASS (6 elements)`.
16. `15_exported_schematic_png.png` & `exported_ne555.cir` — Ảnh PNG `1600×1000` thực kéo từ thiết bị (`fit-to-content` 0 cắt xén, đủ nhãn chân IC) và tệp SPICE3 `.cir` chuẩn ngspice/LTspice.

### Đợt Kiểm Chứng Thị Giác Nâng Cấp v1.1 (`audit_reports/evidence_v1_1_visual_fixes/`)

17. `01_exported_png_ne555_zero_gap.png` — PNG thực NE555 sau sửa: chân dẫn chạm tuyệt đối **0.0px** vào đầu dây Net trên toàn bộ `VCC1`, `R1/R2/R3`, `C1`, `U1` (8 chân), `LED1`, `GND`.
18. `02_exported_png_bjt_zero_gap.png` — PNG thực BJT Driver: **0.0px** hở chân trên `Q1 (2N3904)`, `M1`, `D1`, `RB`, `R1`, `LED1`, `J1`, `GND` và nhãn `Q1` gọn sang phải không chạm dây Collector.
19. `03_exported_pdf_ne555_rendered.png` & `03_exported_ne555_raw.pdf` — PDF A4 khổ ngang thực kéo từ app và rasterized qua `PdfRenderer`: **0.0px** hở chân, tên chân trong thân IC `U1` tách rõ ràng, đủ bảng BOM & khung tên kỹ thuật.
20. `04_dashboard_223_parts.png`, `05_library_drawer_223_parts.png`, `06_library_search_new_parts.png` — Thư viện **223 LK chuẩn** hiển thị trực tiếp và tìm tức thì linh kiện mới (`MOSFET_IRLZ44N`).
21. `07_pcb2d_dual_solid_pour_via_stitch.png` — PCB 2D sau `⚡ Đi 2 Lớp`: Phủ đồng chống nhiễu 2 mặt Solid + **33 Via khâu GND chu vi (Faraday Cage)** + cầu nối nhiệt 4 chấu + rãnh cách ly sắc nét + đường nguồn `VCC` đi gọn vòng ngoài thân IC `U1` (`DRC=0 Err`, `Ratsnest=0`).
22. `08_pcb2d_hatched_emi_pour.png` & `09_pcb3d_hatched_emi_pour.png` — PCB 2D & 3D OpenGL ES 3.0 PBR chế độ **Lưới Đồng Chống Nhiễu EMI 45° 2 Mặt (`7982 Tris`)** kèm vòng Via GND chu vi.
23. `10_release_apk_live_verified.png` — Signed Release APK (`4.22 MB`, 16KB aligned) chạy trực tiếp trên Android 13 với `release_crashes = 0`.
