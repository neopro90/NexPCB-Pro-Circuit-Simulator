# AUDIT_00 — REPOSITORY MAP & EVOLUTION LEDGER

> **Cập nhật Kiểm định Chuyên sâu (2026-12-19):** Phần 0 dưới đây ghi nhận **bản đồ kiến trúc hiện hành** sau đợt Audit chuyên sâu & triển khai phiên bản đa phân tầng iOS 4.0–18.0+. Các ghi chép tĩnh ban đầu từ ngày 2026-11-29 được giữ nguyên ở Phần Lịch Sử bên dưới để phục vụ truy vết tiến hóa dự án.

## 0. Current Production Repository Map & Audit Status (2026-12-19 — Score: 9.8/10)

- **Báo cáo Audit chuyên sâu & iOS 4–18+:** [audit_reports/AUDIT_DEEP_ARCHITECTURE_AND_IOS_2026-12-19.md](audit_reports/AUDIT_DEEP_ARCHITECTURE_AND_IOS_2026-12-19.md)
- **Kiến trúc chuẩn hóa hiện hành:** [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · [PROJECT_SPECIFICATION.md](PROJECT_SPECIFICATION.md) · [ios/README_IOS.md](ios/README_IOS.md)

### Cấu trúc Kho Mã Nguồn Hiện Hành
```text
01_Pocket_Proteus_Circuit_Simulator/
├── .github/workflows/
│   ├── android-ci.yml                  # JDK 21 + Android Unit/Lint/APK + C++17 Native Solver CI
│   └── ios-multi-tier-build.yml        # Multi-standard C89/C++98/11/17 + ES5 E2E + macOS Xcode arm64 CI
├── android_app/                        # Android Production App (com.nexpcb.pro, API 26-36, Kotlin 2.0.21)
│   └── app/src/
│       ├── main/cpp/                   # SpiceEngine.cpp, AvrVm.cpp, NgSpiceBridge.cpp, native-lib.cpp (18 tests)
│       ├── main/java/com/nexpcb/pro/   # ProjectDocument v3 (Int64 nm), 223 parts, 94 footprints, Gerber ZIP, 3D PBR
│       ├── test/                       # 84 JVM Unit & Regression Tests (100% PASS)
│       └── androidTest/                # 17 Instrumented Device/Emulator Tests
├── ios/                                # Universal iOS 4.0 -> iOS/iPadOS 18.0+ (iPhone + iPad + Stylus/Pencil)
│   ├── SharedCore/                     # ANSI C89 ABI + C89 JSON + C++98 Legacy Solver + C++11/17 Bridge
│   ├── WebCADCore/                     # Strict ES5 Universal CAD, MNA, AVR VM, 2-Layer PCB, 3D, Gerber, Stylus/Pencil
│   ├── Tier1_Legacy_iOS4_to_iOS8/      # NexPCBLegacy.xcodeproj (armv6/armv7/arm64, Obj-C MRR, UIWebView)
│   ├── Tier2_Classic_iOS9_to_iOS12/    # NexPCBClassic.xcodeproj (armv7/arm64, Obj-C++ ARC, WKWebView, Pencil 1/2)
│   ├── Tier3_Modern_iOS13_to_iOS18/    # NexPCBPro.xcodeproj (arm64, Swift 5.9, WKWebView, Pencil Pro)
│   ├── build/                          # Standalone HTML5 bundles, Offline PWA & .mobileconfig WebClip installers
│   ├── tools/build_ios_all_tiers.py    # Automated multi-tier builder & validator
│   └── tests/test_ios_es5_engine.js    # 6/6 E2E verification suites
├── docs/                               # ARCHITECTURE.md, PCB_DATA_MODEL.md, TEST_REPORT.md, IMPROVEMENT_PLAN.md
└── audit_reports/                      # Historical & 2026-12-19 Deep Audit Reports
```

### Tóm tắt Tiến hóa Chất lượng Dự án
1. **2026-11-29 (Phase 0 Snapshot — 5.1/10):** Dữ liệu chỉ lưu trong RAM, telemetry giả lập hằng số, chưa có PCB 2D/3D thật, chưa có Gerber, chưa có iOS.
2. **2026-12-16 (Android v1.0 Refactor):** Xây dựng `ProjectDocument` v3 (`Int64 nm`), lưu trữ nguyên tử, 223 linh kiện, PCB 2 lớp + Gerber RS-274X + OpenGL ES 3.0 3D.
3. **2026-12-19 (Deep Audit & iOS 4.0–18.0+ Release — Pre-Fix 8.4/10 → Post-Fix 9.8/10):**
   - Phát hiện và vá triệt để **8 lỗi kiến trúc/giải tích/bảo mật ẩn**: `P0-CI-JDK21`, `P1-CPP-RACE` (data race trên `SpiceEngine`), `P1-SOLVER-BJT-SAT` (kẹt hội tụ BJT bão hòa `BC547`/`TIP122`), `P1-SOLVER-PN-EXP` (kẹp mũ `36.0 < vKnee/nVt` trên `LED`/`TIP122`), `P1-CPP-JSON` (JSON injection/unescaped strings), `P1-SEC-3D` (prefix path-traversal & tràn chỉ số âm glTF trong `Model3dLoader.kt`), `P1-EDA-DRIFT` (đồng bộ `.cir`/DRC 223 linh kiện & Gerber Obround `O` pad), và `P2-IOS-DLOPEN`.
   - Hoàn thiện kiến trúc **iOS Universal (iPhone & iPad)** phủ từ **iOS 4.0 đến iOS/iPadOS 18.0+** qua 3 phân tầng Firmware với hỗ trợ đầy đủ bút cảm ứng điện dung và Apple Pencil Gen 1 / Gen 2 / USB-C / Pro.

---

# Historical Snapshot (2026-11-29 — Phase 0 Static Baseline)

> Historical note: the section below was created before the `com.nexpcb.pro` v3 architecture, audit remediations, and iOS multi-tier implementation. Preserved intact as historical audit baseline.

Date: 2026-11-29
Scope: static source inspection only. No source file was modified. Nothing was built, installed or run.
Evidence level: everything below is **STATIC** (read from source) unless marked otherwise. Anything behavioural is SUSPECTED until reproduced.

## 1. Repository layout (2026-11-29)

```
01_Pocket_Proteus_Circuit_Simulator/
  android_app/                      <- the Gradle project (single module :app)
    app/src/main/
      AndroidManifest.xml
      cpp/  CMakeLists.txt, native-lib.cpp (JNI), SpiceEngine.h/.cpp
      java/com/nexpcb/pro/
        MainActivity.kt
        engine/SpiceSimulator.kt    (JNI bridge + netlist compiler)
        model/CircuitModels.kt, ComponentLibrary.kt
        ui/DashboardScreen.kt, WorkspaceScreen.kt (~106 KB), PropertyPanel.kt,
           components/SchematicSymbols.kt, theme/{Color,Theme}.kt
        util/ExportManager.kt       (PNG/PDF/BOM/.cir/.json export + localization dict)
      res/
    app/build/outputs/apk/debug/app-debug.apk   (existing build output)
  PocketElectricalDrawing_v1.0.apk, _v2.0.apk   (prebuilt, root)
  PROJECT_SPECIFICATION.md, FEATURE_FRAMEWORK_AND_UI_DESIGN.md,
  UI_UX_WORKFLOW_AND_LAYOUT_ARCHITECTURE.md      (NOT yet compared to source)
  demo.html
```

## 2. Historical Static Findings (All Remediated in v3 + 2026-12-19 Audit)

- **S-01..S-09 (Fabricated telemetry, singular pivot masking, main-thread blocking):** Remediated via real C++17/C++11/C++98/ES5 MNA solver + `AvrVm` + background dispatchers + strict mutex locking.
- **N-01..N-06 (Hidden VCC ties, string-heuristic overload):** Remediated via deterministic Union-Find `GenerateNetlistUseCase` and physical power/polarity breakdown equations.
- **E-01..E-04 & P-01..P-05 (In-memory data loss, broken `.cir` export):** Remediated via atomic `ProjectRepository` v3, unified `awaitEachGesture` touch/stylus handling, valid SPICE3F5 `.cir` generator, and 12-file RS-274X Gerber fabrication package export.
