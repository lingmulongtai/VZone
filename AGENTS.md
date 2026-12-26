# VZone — Agent & Development Guide

## Project Goal
Build **VZone**, a hyper-realistic native Android pachinko simulator focused on real-world millimeter-scale 3D ball physics, photoreal PBR rendering, mechanical yakumono / V-zone gameplay, collision-driven low-latency audio, and tactile haptics.

## Technical Direction
- **Platform**: Native Android (Kotlin + Jetpack Compose, `minSdk 29`, `targetSdk 35`).
- **3D Rendering**: Google Filament (`com.google.android.filament`) for PBR metallic/glass/clearcoat shading, HDR IBL, shadows, and bloom on Vulkan / OpenGL ES 3.
- **Physics Engine**: C++20 native engine via Android NDK (`CMake`) with fixed `480 Hz` substeps, continuous collision detection (CCD), 3D spin/restitution/friction, and exact collision telemetry (impact speed, normal, material pair).
- **Audio**: Low-latency C++ audio (Oboe) driven directly by physics collision events (steel-on-brass pin pings, steel-on-steel clacks, glass taps, chute rolls, V-zone / jackpot FX).
- **Haptics**: Android `VibrationEffect` / `VibrationEffect.Composition` for solenoid launch pulse, pocket entry, V-zone entry, and jackpot vibrations.

## Real-World Physical Constants (Reference)
- Steel ball diameter: `11.0 mm` (radius `5.5 mm`), mass `~5.5 g`
- Board inclination: `~4.5°` backward from vertical (`~85.5°` from horizontal)
- Front glass clearance: `~13.5–15.0 mm` from board face (ball can bounce slightly in Z)
- Pin gauge: brass pins (`~1.6–2.0 mm` shaft, `~3.0 mm` head), tunable at `0.1 mm` precision
- Launch cadence: `~100 balls/min` (`~0.6 s` interval) with slight solenoid variance

## Build & Verification
- Always verify with actual Gradle build (`./gradlew assembleDebug testDebugUnitTest`) and visual inspection on an Android emulator or device before claiming completion.
- Keep native C++ physics deterministic and covered by unit tests where feasible.
- Follow atomic commits and keep diffs tightly scoped.
