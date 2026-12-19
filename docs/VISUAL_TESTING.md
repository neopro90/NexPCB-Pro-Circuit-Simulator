# Visual APK Testing

Visual testing is a release gate in addition to JVM and instrumented tests.

Run:

```powershell
& "D:\Android Studio\00_Pocket_APK_Runner\visual_smoke_suite.ps1" `
  -ApkPath "D:\Android Studio\01_Pocket_Proteus_Circuit_Simulator\android_app\app\build\outputs\apk\debug\app-debug.apk" `
  -ResetAppData
```

The suite must capture and inspect:

1. Dashboard layout.
2. Schematic canvas and component/pin visibility.
3. Live simulation telemetry.
4. PCB 2D after ECO synchronization.
5. PCB routing state, ratsnest and DRC indicators.
6. PCB 3D model placement and generic-model labels.
7. Export dialog and generated-file result.

Each run also stores UI hierarchy dumps, filtered logcat and `dumpsys gfxinfo`. A task is not considered visually complete if screenshots look incorrect, the UI hierarchy is missing expected controls, crash count is non-zero, or frame metrics regress materially.
