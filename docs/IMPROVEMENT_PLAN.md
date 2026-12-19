# Kế hoạch cải thiện sau audit — NexPCB Pro (Đã hoàn tất nghiệm thu Production)

> **Trạng thái:** **HOÀN TẤT TOÀN BỘ NHÓM A, B, C, D (P0 / P1 / P2)** — cập nhật ngày `2026-12-16`.
>
> **Đối chiếu nguồn:** [AUDIT_2026-12-16.md](../audit_reports/AUDIT_2026-12-16.md) (5.1/10) → [AUDIT_PRODUCTION_RELEASE_2026-12-16.md](../audit_reports/AUDIT_PRODUCTION_RELEASE_2026-12-16.md) (**9.6/10 — Đạt chuẩn phát hành Production**).
>
> **Kho bằng chứng hình ảnh & log mới:** [audit_reports/evidence_production_2026-12-16/](../audit_reports/evidence_production_2026-12-16/).

---

## 1. Nhóm A — Các mục chặn phát hành (P0) — **100% HOÀN THÀNH**

- [x] **A-01. Sửa dự án mới và template mặc định (P0-1):** Dự án mới tạo bản vẽ trống sạch (`03_new_project_blank.png`); sửa hoàn chỉnh `bjt_driver` với `RB 2.2kΩ` + diode flyback `D1 1N4007` (`07_bjt_driver_sim_ok.png`); bổ sung test DRC + biên dịch + mô phỏng C++ cho toàn bộ 13/13 mạch mẫu.
- [x] **A-02. Sửa danh sách và lưu trữ dự án (P0-2):** Dashboard tải danh sách dự án cá nhân trực tiếp từ đĩa (`ProjectRepository.listProjects`) kèm metadata, Đổi tên, Xóa, sinh tên không trùng; ghi file nguyên tử `.tmp → fsync → .bak → ATOMIC_MOVE` có tự động khôi phục `.bak` (`06_dashboard_after_restart_persisted.png`).
- [x] **A-03. Sửa xuất SPICE3 chuẩn công nghiệp (P0-3):** Xuất đúng cú pháp ngspice/LTspice cho `VCC` (2-node), `VDC`/`VAC`/`VPULSE`, `Q nc nb ne Q_NPN/Q_PNP`, `M nd ng ns nb M_NMOS/M_PMOS`, `D`/`LED`/`ZENER` sạch ký tự Unicode, kèm trình kiểm định `validateSpice3Syntax()` (`14b_spice3_exported_banner.png`, `exported_ne555.cir`).
- [x] **A-04. Sửa toàn bộ 13 template demo (P1-3):** Sửa `stepper_a4988` (`VMOT`→`VCC_M` + đủ 10 chân `2B`), `vfd_inverter_3ph` (dùng `MOTOR_3PH`), `buck_12v`, `h_bridge`, `opamp_amp` (±12V), `stm32_qfp_555`, `astable_multi`, `ne555_pwm`, `rectifier_filter` (`10_stepper_drc_clean.png`, `09_opamp_sim_ok.png`). Toàn bộ **13/13** qua DRC 0 lỗi và hội tụ C++17 trên thiết bị thật.
- [x] **A-05. Sửa xuất PNG sơ đồ (P1-6):** `ExportManager.computeExportFitTransform()` tự động căn khung `1600×1000` không cắt linh kiện trên mạch rộng, kèm nhãn chân IC và hạt tiếp xúc (`15_exported_schematic_png.png`).

## 2. Nhóm B — Độ tin cậy mô phỏng & Thư viện linh kiện chuẩn (P1) — **100% HOÀN THÀNH**

- [x] **B-01. Không bỏ qua linh kiện âm thầm & mở rộng thư viện chuẩn:** Bổ sung **30 linh kiện chuẩn mới** (tổng **111 linh kiện / 10 danh mục**), triển khai model điện cho **100% (111/111)** loại linh kiện trong `SpiceEngine.cpp`, và chặn tường minh (`UNSUPPORTED_COMPONENT`) với mọi loại không xác định (`04_library_111_parts.png`).
- [x] **B-02. Giới hạn MCU trung thực:** Nạp firmware AVR `.HEX` chỉ mở cho `ATMEGA328P` / `ATMEGA2560`; chặn rõ ràng ở cả UI (`PropertyPanel`), Kotlin (`SpiceSimulator`) và C++ (`SpiceEngine.cpp`) cho `STM32F103` / `ESP32` / `AT89C51`.
- [x] **B-03. Bộ test đối chiếu solver C++17 native:** Xây dựng `test_spice_engine.cpp` (**15/15 PASS**, `-Wall -Wextra` 0 warning) và `SpiceEngineAndPersistenceInstrumentedTest` (**5/5 PASS** trên Android x86_64) đồng thời tích hợp vào GitHub Actions CI.
- [x] **B-04. Sửa thang thời gian mô phỏng & Oscilloscope:** Cài đặt sub-stepping thích nghi chống aliasing 1kHz, chu kỳ xung nhịp AVR theo `clockHz`, hiển thị rõ hệ số thời gian (`dt=0.25ms (1/80× RT)`), và Oscilloscope có `ms/div`, `TRIG↗`, đo tần số sóng thật (`08c_ne555_live_square_wave_scope.png`).
- [x] **B-05. Tăng độ phủ DRC & chống chồng chéo/trùng dây:** DRC dùng Union-Find bắt chập B–C và chập nguồn áp gián tiếp qua nhiều dây; `CircuitRouter` ngăn chồng chéo khi đặt/kéo/xoay (`05_custom_circuit_placed.png`), chặn dây trùng & dây vòng thừa cùng net, đi dây 90° tránh thân linh kiện, hiển thị hạt tiếp xúc chân pin & chấm nối T rõ nét.

## 3. Nhóm C — Hiệu năng & Giao diện (P1/P2) — **100% HOÀN THÀNH**

- [x] **C-01. Tách mô-đun `WorkspaceScreen` & tối ưu khung hình:** Tách `SchematicCanvasLayer.kt`, vẽ lưới `drawPoints` theo lô (1 lời gọi GPU), vẽ nhãn trực tiếp bằng `TextMeasurer` có cache (0 composable `Text` mỗi chân pin), đẩy định tuyến/mô phỏng/dựng 3D ra khỏi luồng chính, chuyển 3D sang `RENDERMODE_WHEN_DIRTY`, khử StrictMode `DiskReadViolation` trên Dashboard. Giảm p90 frame time **3.2×** (`235ms → 73ms`), p95 **3.3×** (`350ms → 105ms`), p99 **2.3×** (`1050ms → 450ms`, 0 khung > 500ms).
- [x] **C-02. Trải nghiệm cảm ứng & công thái học:** Cố định cụm `▶ MÔ PHỎNG / 💾 / ✕` bên phải không cắt mép (`03_new_project_blank.png`), thêm `BackHandler`, nâng kích thước vùng bấm và chữ tối thiểu dễ đọc, banner chẩn đoán gắn gọn trên đỉnh không che HUD telemetry, bổ sung `contentDescription`.
- [x] **C-03. Đa ngôn ngữ thực VI / ENG / CN:** Dịch đồng bộ toàn bộ Dashboard, Workspace, 10 danh mục linh kiện và lưu lựa chọn vào `SharedPreferences` (`01_dashboard_vi.png`, `02_dashboard_eng.png`).
- [x] **C-04. Trung thực tên tính năng:** Gỡ toàn bộ nhãn `"AI Copilot"` / `"AI Chẩn Đoán"` giả, đổi sang `"Thư Viện Mạch Mẫu Đã Kiểm Định"` và `"Ghi chú kỹ thuật"`.

## 4. Nhóm D — Chất lượng kỹ thuật & Cổng phát hành (P1/P2) — **100% HOÀN THÀNH**

- [x] **D-01. Ổn định bộ test cảm ứng PCB trên thiết bị:** Viết lại bộ nhận dạng cử chỉ hợp nhất trong `PcbEditorScreen.kt` (hết xung đột pinch-vs-drag), sắp xếp thanh công cụ hợp lý → **5/5 PASS Portrait + 5/5 PASS Landscape**.
- [x] **D-02. Cấu hình `.gitignore` & CI tự động:** Bổ sung `.gitignore` bảo vệ khóa ký/`local.properties`/`keystore.properties` và `.github/workflows/android-ci.yml` chạy tự động 15 C++ tests + 75 JVM tests + Lint + APK build.
- [x] **D-03. Mở rộng test hồi quy:** Tổng **105/105 test PASS** (75 JVM + 15 C++17 + 15 Android instrumented).
- [x] **D-04. Đồng bộ tài liệu & thương hiệu:** Đồng bộ toàn bộ `README.md`, `docs/TEST_REPORT.md`, `docs/COMPONENT_LIBRARY_AUDIT.md` theo thương hiệu **NexPCB Pro v1.0.0** và số liệu thực.
- [x] **D-05. An toàn lưu trữ & nạp 3D:** Giới hạn trần 16 MB / 250k vertex / 150k tam giác + chống path-traversal trong `Model3dLoader.kt`; lưu nguyên tử có `.bak` trong `ProjectRepository.kt` & `CustomLibraryRepository.kt`.

## 5. Nhóm E — Định hướng v1.1+ (Mở rộng sau phát hành v1.0.0)

- [ ] Tích hợp nhị phân `libngspice.so` đầy đủ đa kiến trúc (tùy chọn song song solver C++17 MNA nhúng).
- [ ] Nhập/xuất chuẩn mở KiCad (`.kicad_sch` / `.kicad_pcb`) và kho STEP/GLB theo từng MPN.
- [ ] Mô phỏng ngoại vi nâng cao (ADC/SPI/I2C/UART) và nhân ARM Cortex-M / Xtensa cho STM32/ESP32.
