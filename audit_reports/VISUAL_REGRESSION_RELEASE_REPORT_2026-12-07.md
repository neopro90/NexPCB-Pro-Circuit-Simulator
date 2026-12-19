# Visual Regression & Release Report — 2026-12-07

## Test artifact

- APK: `android_app/app/build/outputs/apk/debug/app-debug.apk`
- Package: `com.nexpcb.pro`
- Version: `1.0.0`
- Device: `emulator-5554`, Android 13, 2400×1080 landscape / 1080×2400 portrait
- Runner: `D:/Android Studio/00_Pocket_APK_Runner`
- Fresh install: yes, app data reset before run

## Automated gate

- `testDebugUnitTest`: **PASS**
- `assembleDebug`: **PASS**
- APK install/launch: **PASS**
- Crash count: **0**

## Visual regression matrix

| Area | Evidence | Result | Notes |
|---|---|---|---|
| Dashboard | [visual_01_dashboard.png](../../00_Pocket_APK_Runner/screenshots/visual_01_dashboard.png) | PASS | Dashboard rendered and project creation reachable |
| Schematic canvas | [visual_02_schematic.png](../../00_Pocket_APK_Runner/screenshots/visual_02_schematic.png) | PASS | Components/pins visible |
| Schematic routing | [visual_02b_schematic_wire_route.png](../../00_Pocket_APK_Runner/screenshots/visual_02b_schematic_wire_route.png) | PASS | UI dump reports `Q1.B → R1.1`, pin-net count 7 |
| Simulation | [visual_03_simulation.png](../../00_Pocket_APK_Runner/screenshots/visual_03_simulation.png) | PASS with diagnostic | Invalid solver branch is visibly marked; telemetry is disabled in that branch |
| PCB 2D initial | [visual_04_pcb2d.png](../../00_Pocket_APK_Runner/screenshots/visual_04_pcb2d.png) | PASS | ECO, footprints and ratsnest visible |
| PCB auto-route | [visual_04b_pcb2d_autorouted.png](../../00_Pocket_APK_Runner/screenshots/visual_04b_pcb2d_autorouted.png) | PASS | UI dump: `Track: 12`, `Ratsnest: 0`, `DRC=0 Err` |
| PCB 3D | [visual_05_pcb3d.png](../../00_Pocket_APK_Runner/screenshots/visual_05_pcb3d.png) | PASS with limitation | OpenGL/PBR renders; parts remain generic models |
| Export dialog/result | [visual_07_export_result.png](../../00_Pocket_APK_Runner/screenshots/visual_07_export_result.png) | PASS | SPICE3 header, model definitions and readable hashed filename visible |
| Component categories | [task03_all_library_categories.png](../../00_Pocket_APK_Runner/screenshots/task03_all_library_categories.png) | PASS | All nine categories visible in picker |
| MCU library | [task03_mcu_library_open.png](../../00_Pocket_APK_Runner/screenshots/task03_mcu_library_open.png) | PASS | ATmega/8051/ESP32 cards visible |
| IPC wizard | [audit_21_ipc_wizard.png](../../00_Pocket_APK_Runner/screenshots/audit_21_ipc_wizard.png) | PASS with limitation | Preview and save controls visible; form needs scroll/validation improvements |

## Runtime performance gate

Evidence files:

- `D:/Android Studio/00_Pocket_APK_Runner/visual_reports/gfxinfo.txt`
- `D:/Android Studio/00_Pocket_APK_Runner/visual_reports/logcat.json`

Observed metrics from the latest full visual run after the canvas-host boundary:

- Janky frames: `107 (98.17%)`.
- Legacy janky frames: `108 (99.08%)`.
- 50th percentile: `150ms`.
- 95th percentile: `600ms`.
- 99th percentile: `1650ms`.
- Missed vsync: `20`.
- Root `WorkspaceScreen` method-limit warning is no longer present; the remaining expensive path is the extracted `workspaceCanvas` compiler/render path.
- Logcat: `Skipped 77 frames` and multiple `Davey!` frames.

## Release decision

**FUNCTIONAL VISUAL REGRESSION: PASS**  
**PRODUCTION RELEASE: FAIL / BLOCKED**

The application did not crash and all tested modes produced real screenshots and expected UI hierarchy. It is not release-ready because the measured frame performance is still far outside a production target.

## Required before release

1. Split `WorkspaceScreen` into independent toolbar, schematic canvas, simulation overlay, library palette and modal composables.
2. Split PCB 2D/3D content from schematic composition.
3. Repeat this exact visual suite and require janky frames below the agreed production threshold.
4. Add a real-device visual run in addition to emulator evidence.
5. Replace generic 3D models with MPN-linked manufacturer models for production parts.
