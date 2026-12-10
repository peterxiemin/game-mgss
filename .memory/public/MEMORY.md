# Project Public Memory: game-mgss

## Architecture & Strategy Customizability
- Core engine (`GameEngine`, `GridPathfinder`), balance/map tables (`GameBalanceConfig`, `DormMapTemplates`), and pluggable rules/AI (`SurvivorStrategy`, `GhostStrategy`, `GameRulesPolicy`, `StrategyRegistry`) are decoupled so strategy variants require no engine edits.
- Classic 16-room irregular polyomino map uses a 36x44 grid (`7` `RoomShapeType` families) with single-finger pan, pinch-zoom (`CameraController`), and interactive MiniMap viewport synchronization.
- `MatchConfig.playerRole` supports `SURVIVOR` / `GHOST` / `SPECTATOR` (`MetaProgressStore` key `"selected_player_role"`). In `GHOST` mode, all 6 AI survivors run without player `MetaBonuses`.

## Build, Worktree & Test Conventions
- Android project targets AGP 9.0.1, Kotlin 2.3.20, Compose BOM 2026.03.01, `minSdk = 26`, `compileSdk = 37`, `targetSdk = 37`.
- Standard verification command: `./gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon` (plus `python3 -m unittest discover -s scripts -p 'test_*.py' -v` when touching scripts/audio).
- `local.properties` is `.gitignore`d; any fresh `git worktree` needs `local.properties` (with `sdk.dir`) or `ANDROID_HOME` configured before running Gradle builds or Compose Preview rendering.
- Headless simulation tests isolate deterministic room/ghost mechanics by clearing room tech/energy/coins when asserting broken doors against AI auto-build strategies.

## Audio Pipeline & Test Coupling
- `app/src/main/res/raw/*.ogg` (44.1kHz Vorbis) are deterministically synthesized by `scripts/generate-horror-sfx.py` + `ffmpeg`.
- Adding or removing any `SoundEffect` or clip variant requires 4-way synchronization across `scripts/generate-horror-sfx.py`, `scripts/test_generate_horror_sfx.py`, `SoundManager.kt` (`SoundCatalog`), and `HorrorAudioAndUpgradeTest.kt` (currently `33` events / `63` SFX variants / `3` BGM tracks); avoid overwriting untouched `.ogg` assets when adding new sounds.

## Rendering & Compose UI Gotchas
- `GameState` overrides reference equality (`this === other`); under Compose Strong Skipping Mode, any child `@Composable` displaying live fields from `GameState` (e.g., `GhostHudBar`, `GhostActionDock`) must accept and read an explicit `tick: Int` parameter, otherwise recomposition is skipped and HUD stays frozen on frame 0.
- `DormRenderer.drawSpriteAt` invokes `scale(effScaleX, scaleY, pivot)` before `rotate(angleDeg, pivot)` inside `withTransform`; because Compose post-multiplies matrix transforms, `rotate` executes first in the unflipped right-facing sprite space and horizontal mirror runs second, so positive `angleDeg` tilts forward toward the facing direction for both `flipX = false` and `flipX = true`.
- Ghost attack motion (`GhostAttackAnimator.computePose`) is purely visual and bounded (`MAX_LUNGE_TILES = 0.36f`) without mutating pathfinding coordinates; `attackAnimTimer` must be cleared immediately on `STUNNED`, `RETREATING`, `HEALING`, and `DEAD`.
