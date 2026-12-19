# APK Visual Runtime Audit — 2026-12-07

APK tested:

- `android_app/app/build/outputs/apk/debug/app-debug.apk`
- Package: `com.nexpcb.pro`
- Version: `1.0.0`
- Device: `emulator-5554`, Android 13, 1080x2400, x86_64
- Runner: `D:/Android Studio/00_Pocket_APK_Runner`

The APK was rebuilt after the latest source changes at `2026-12-07 06:17:53`, reinstalled, launched successfully, and rechecked with runner logcat. The fresh launch still reported `crash_count: 0`, but also reported `Skipped 104 frames` and an OpenGL `Davey! duration=2101ms`; therefore the performance blocker is confirmed on the current APK, not only on a stale build.

## Follow-up verification after routing/export/library changes

The visual suite was rerun on the rebuilt APK at `2026-12-07 09:23`.

- Schematic visual route: PASS — UI dump reports `✓ Đã nối Net vuông góc 90° từ [Q1.B] tới [R1.1]` and pin-net count increased from 6 to 7.
- PCB visual route guard: PASS — no empty-net track was created; the previous `Route Track ()` defect is blocked in code.
- Export: PASS — output is now named `PED_Du_An_Moi_14_debe29b5.cir` and contains a Standard SPICE3 header plus `.model` definitions.
- APK crash count: 0.
- Performance: STILL FAIL — `105/106` janky frames (`99.06%`), median `150ms`, p95 `650ms`, p99 `1550ms`; `WorkspaceScreen` still reports an approximately `33894` instruction method.

The performance task therefore remains open and requires a structural split of `WorkspaceScreen`, not further micro-optimizations.

## Executed flow

1. Installed APK after removing an older build with a different signing certificate.
2. Opened the dashboard and created a new project.
3. Entered the schematic workspace in landscape.
4. Started simulation and verified live telemetry.
5. Attempted to open PCB while simulation was running; the app correctly blocked the action and required STOP.
6. Stopped simulation and opened PCB 2D.
7. Waited for ECO synchronization and verified four footprints and four ratsnest connections.
8. Opened PCB 3D and verified OpenGL ES 3.0 rendering.
9. Opened schematic export and exported a `.cir` and `.json` netlist.
10. Checked logcat, crash count and `dumpsys gfxinfo`.

## Evidence screenshots

- Dashboard: `D:/Android Studio/00_Pocket_APK_Runner/screenshots/production_smoke_dashboard.png`
- Workspace: `D:/Android Studio/00_Pocket_APK_Runner/screenshots/production_smoke_landscape.png`
- Live simulation: `D:/Android Studio/00_Pocket_APK_Runner/screenshots/production_smoke_sim.png`
- PCB 2D settled: `D:/Android Studio/00_Pocket_APK_Runner/screenshots/production_smoke_pcb2d_settled.png`
- PCB 3D: `D:/Android Studio/00_Pocket_APK_Runner/screenshots/production_smoke_pcb3d.png`
- Export result: `D:/Android Studio/00_Pocket_APK_Runner/screenshots/production_smoke_export_result.png`

## Findings

### P0 — Severe runtime performance degradation

Observed on the actual emulator:

- Logcat: `Skipped 68 frames!`
- Logcat: `OpenGLRenderer: Davey! duration=1712ms`
- Logcat: `OpenGLRenderer: Davey! duration=1513ms`
- Logcat: `WorkspaceScreen` generated method exceeds compiler instruction limit: `33762`
- `dumpsys gfxinfo`: `344` janky frames, `99.14%`; 50th percentile `150ms`, 95th `400ms`, 99th `800ms`.

Likely causes are the very large `WorkspaceScreen` composable, broad recomposition, and expensive schematic/PCB work coupled to UI state. This is a production blocker for smooth touch interaction.

### P1 — Disk read on the main thread during startup

Logcat reports a `StrictMode DiskReadViolation` of approximately `285 ms` during `SpiceSimulator` native library initialization from the Compose startup path.

The app did not crash, but startup and first workspace render are visibly expensive.

### P1 — Export label and actual format diverge

The export dialog calls the output “Netlist dạng SPICE”, but the visible output is pipe-delimited:

`Q1|BJT_NPN|2N3904|VCC1_1,Q1_C,0`

This is an internal format, not a standard SPICE element netlist. The UI does contain a caveat, but the action label remains misleading for production users.

### P1 — Vietnamese filename sanitization loses identity

The exported file was named:

`PED_D___n_M_i__14.cir`

The same basename was used for JSON. Vietnamese characters were collapsed to underscores, producing a poor filename and possible collisions.

### P2 — 3D viewer works but uses generic models

The 3D scene rendered successfully with `1868 Tris`, and all four components were visible. Every component was labeled `(generic model)`, confirming that built-in manufacturer meshes are not present.

### P2 — PCB synchronization is asynchronous and initially blank

The first screenshot immediately after entering PCB 2D showed an empty board while the status said `Đang đồng bộ Schematic → PCB (ECO)...`. After waiting, the UI reported `FP: 4`, `Ratsnest: 4`. The behavior is functional but needs a progress/disabled-state treatment to avoid users interpreting the blank board as a failure.

## Pass/fail summary

| Area | Result |
|---|---|
| APK installation | PASS after removing conflicting old signature |
| Dashboard render | PASS, but initial heavy rendering |
| Schematic workspace | PASS visually |
| Simulation start/telemetry | PASS, no crash |
| Stop-before-PCB guard | PASS |
| PCB 2D ECO | PASS after async wait |
| PCB 3D | PASS, generic models only |
| Export `.cir`/`.json` | PASS technically, format naming/filename quality FAIL |
| Crash count | 0 |
| Touch/UI performance | FAIL for production target |

## Required next fixes

1. Split `WorkspaceScreen` into smaller stable composables and reduce recomposition scope.
2. Move startup disk/native initialization off the main thread.
3. Add a real export mode distinction: internal netlist vs standards-compliant SPICE3.
4. Generate Unicode-safe filenames with ASCII fallback plus a readable project slug.
5. Show an explicit ECO progress state before rendering the PCB canvas.
6. Repeat the same flow after each fix and compare `gfxinfo`, screenshots and logcat.
