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

## IP, Copyright & Original Homage Policy (Strict)
VZone is a **public open-source original pachinko simulator**. Every machine, cabinet, audio track, artwork asset, and UI string MUST be 100% original VZone IP:
- **Homage mechanics & craft, NEVER copy third-party IP**: You may draw inspiration from Japanese pachinko parlor ergonomics, mechanical yakumono physics, probability/ST pacing, sound genres (trance, orchestral, metal, jazz, rock, shamisen, eurobeat), and cabinet lighting silhouettes.
- **Strictly forbidden in titles, copy, UI, README, comments, and assets**:
  - Third-party anime, manga, film, game, or pachinko franchise names, character names, iconic quotes, or logos (e.g., `Re:Zero / 鬼がかり / 白鯨`, `Evangelion / エヴァ / 初号機 / ATフィールド / 使徒`, `牙狼 / GARO / 魔戒`, `海物語 / 大海物語 / マリン / ワリン`, `北斗の拳 / 拳王 / 無想転生 / 一片の悔い`, `ルパン三世`, `戦国無双 / 戦国乙女`, `シンフォギア / 絶唱`).
  - Real pachinko manufacturer, cabinet frame, or parlor hardware trademarks (e.g., `BiGMO`, `デー太郎`, `GRAPHICA`, `Daito`, `Sanyo`, `Sammy`, `Sansei`, `Heiwa`, `Fields`, `Newgin`, `Kyoraku`, `Daikoku`).
  - Ripped/commercial audio samples, copyrighted artwork, or non-free fonts.
- **Required for every new machine**: original VZone machine title, original 3D crest/gimmick geometry, original procedurally synthesized Oboe DSP music/SFX, original generated/procedural board & LCD art, and open-licensed fonts (e.g., SIL OFL).

## Build & Verification
- Always verify with actual Gradle build (`./gradlew assembleDebug testDebugUnitTest`) and visual inspection on an Android emulator or device before claiming completion.
- Keep native C++ physics deterministic and covered by unit tests where feasible.
- Follow atomic commits and keep diffs tightly scoped.
