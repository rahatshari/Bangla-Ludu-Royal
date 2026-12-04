# PHASE_1_REPORT.md — Core Bug Fixes & Stability

> **Project:** লুডু রয়্যাল (`Bangla Ludu Royal`)  
> **Phase:** Phase 1 — Core Bug Fixes, Choreographed Capture Animation & Sound Engine Optimization  
> **Build & Test Status:** `BUILD SUCCESSFUL` (`19/19` Unit Tests Passed, `0` Failures, `0` Errors)

---

## 1. Fixed Bugs & Implemented Stability Upgrades

All Phase 1 items from `PROJECT_ANALYSIS.md` have been implemented directly in the Android project source code while preserving 100% of existing features and the Bangla Regional 2v2 Partnership Rules:

| Bug / Item ID | Status | Summary of Real Code Fix |
| :--- | :--- | :--- |
| **BUG-01** (`RuleHook` Dice Parameter) | **Fixed** | Added `dice: Int` parameter to `RuleHook.allowMove()` in `RegionalRules.kt`. Updated `MustReleaseWhenTrackEmpty` and `PartnerAfterFirstHome` to evaluate the passed `dice` instead of stale `state.dice`, and updated `GameEngine.target()` call site. |
| **BUG-02** (Pass & Play Statistics Inflation) | **Fixed** | Added `isProfile: Boolean = false` to `Seat` (`Protocol.kt`) and implemented `MatchStatsCalculator` (`GameViewModel.kt`). In Pass & Play with 2–4 local human players, wins, win rate, streaks, captures, sixes, and XP are now computed **exclusively** for the single Primary Profile Seat (including across Lobby seat swaps), eliminating artificial `100%` win rates and multi-seat stat inflation. AI-only spectator games safely skip human stat recording. |
| **BUG-03** (Token Hop & Premature Capture Teleport) | **Fixed** | Re-engineered `LudoBoard` (`BoardView.kt`) into a 2-stage `Animatable` choreography (`settledVersion` + `hopAnim` + `captureAnim` + `burstProgress`) with zero 1-frame flash: (1) Attacker hops step-by-step from `fromPos` to `toPos` while all `capturedTokens` remain visibly standing on the target square; (2) Only upon impact (`hopAnim == 1f`) do the shockwave burst, capture sound/haptics, and staggered arc flight of 1 or more cut tokens back to their respective Yard pads trigger. |
| **BUG-04** (Multi-Turn Time-Machine Undo) | **Fixed** | Replaced the unbounded `undoStack` with a strict single-move `UndoController` (`GameViewModel.kt`) tied to `postMoveVersion`. Undo restores the exact pre-move `GameState`, `dice`, `Phase.MOVE`, `current` turn, and `movable` options for the latest human choice, and automatically invalidates the instant any subsequent dice roll, AI turn, opponent action, or `Phase.OVER` occurs. |
| **BUG-07** (`MIDNIGHT_ARENA` Status Bar Contrast) | **Fixed** | Added dynamic `SideEffect` in `MainActivity.kt` updating both `enableEdgeToEdge(SystemBarStyle.dark / light)` and `WindowInsetsControllerCompat.isAppearanceLightStatusBars` / `isAppearanceLightNavigationBars` whenever `palette.isDark` changes. |
| **BUG-08** (Multiplayer Lobby Back Confirmation) | **Fixed** | Updated `BackHandler` (`MainActivity.kt`), `LobbyScreen(onBackRequest)` (`Screens.kt`), and localized `LeaveDialog` strings (`strings.xml`, `values-bn/strings.xml`) so pressing system Back or top-bar `←` in a Wi-Fi/Bluetooth Host or Client Lobby shows a confirmation dialog before closing the server or disconnecting players. |
| **BUG-09** (`FLAG_KEEP_SCREEN_ON` Management) | **Fixed** | Added lifecycle-safe `DisposableEffect(vm.shouldKeepScreenOn)` in `MainActivity.kt` keeping `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON` active during `LOBBY` and `GAME` (including read-only `RULES` opened from them) and clearing it on `HOME`, `STATS`, `SETTINGS`, `JOIN`, or Activity disposal. |
| **BUG-10** (Safe Start-Square Blockade Deadlock) | **Fixed** | Added `GameEngine.canReleaseFromYard()` (`GameEngine.kt`). When both `safeSquares = true` and `blockadeEnabled = true`, opponent pairs resting on a player's safe colored start square (`rel = 0`) no longer deadlock that player's tokens inside `Board.YARD`. |
| **Sound Engine Optimization** (`SoundEffects.kt`) | **Fixed** | Removed per-play `AudioTrack` allocations and blocking `Thread.sleep()` on `Dispatchers.Default`. Added `WavSynth` to pre-generate 16-bit 22050Hz RIFF `.wav` files into `cacheDir/ludu_sfx_v2` once on `Dispatchers.IO` and play them non-blockingly via a single polyphonic `SoundPool` (`maxStreams = 6`), with ascending-pitch `playStepHop()`, instant mute via `autoPause()`, synchronized impact timing in `GameViewModel.playEventFeedback()`, and `sfx.release()` cleanup in `onCleared()`. |

---

## 2. Modified & Created Files

No unnecessary dependencies were added (`build.gradle.kts` unchanged), and uncommitted `PROJECT_ANALYSIS.md` was preserved intact.

### Modified Files (`11` source/resource files + updated Debug APK):
1. `app/src/main/java/com/ludu/game/engine/RegionalRules.kt` — `RuleHook.allowMove(..., dice: Int)` signature & hook fixes (`BUG-01`).
2. `app/src/main/java/com/ludu/game/engine/GameEngine.kt` — `canReleaseFromYard()` (`BUG-10`) and `allowMove(..., dice)` call site (`BUG-01`).
3. `app/src/main/java/com/ludu/game/net/Protocol.kt` — Default `val isProfile: Boolean = false` on `Seat` (`BUG-02`).
4. `app/src/main/java/com/ludu/game/audio/SoundEffects.kt` — `WavSynth` RIFF WAV cache + non-blocking polyphonic `SoundPool` + `release()` cleanup.
5. `app/src/main/java/com/ludu/game/ui/BoardView.kt` — Choreographed 2-stage hop-then-capture animation, multi-victim yard return flight, and shared timing helpers (`BUG-03`).
6. `app/src/main/java/com/ludu/game/ui/GameViewModel.kt` — `MatchStatsCalculator` (`BUG-02`), `UndoController` (`BUG-04`), impact-synced audio playback, AI post-animation roll wait, `sfx.release()`, `shouldKeepScreenOn`, and `shouldConfirmLeave`.
7. `app/src/main/java/com/ludu/game/MainActivity.kt` — Dynamic status/navigation bar contrast (`BUG-07`), lobby leave confirmation (`BUG-08`), and `FLAG_KEEP_SCREEN_ON` (`BUG-09`).
8. `app/src/main/java/com/ludu/game/ui/Screens.kt` — `LobbyScreen(onBackRequest)` and parameterized `LeaveDialog` (`BUG-08`).
9. `app/src/main/res/values-bn/strings.xml` — Bengali strings for Host/Client lobby leave confirmation.
10. `app/src/main/res/values/strings.xml` — English strings for Host/Client lobby leave confirmation.
11. `app/src/test/java/com/ludu/game/engine/GameEngineTest.kt` — Preserved all 12 baseline tests + added 7 new Phase 1 unit tests (`19` total).
12. `dist/ludu-royal-debug.apk` — Updated verified Debug APK build.

### Created File:
- `PHASE_1_REPORT.md` (this report)

---

## 3. Unit Tests & Build Verification

Command executed:
```bash
./gradlew testDebugUnitTest assembleDebug --console=plain --no-daemon --max-workers=2
```

- **Build Result:** `BUILD SUCCESSFUL` (`0` compile errors, `0` warnings)
- **Total Unit Tests Passed:** **`19 / 19`** (`0` skipped, `0` failures, `0` errors, execution time `0.441s`)
  - **Preserved Baseline Tests (`12/12` passed):**
    1. `boardGeometryIsConsistent`
    2. `releaseAndExtraTurnOnSixIndividual`
    3. `regionalTeamRuleReleaseAndMovePartnerFreely` *(Bangla 2v2 unrestricted Turn-1 partner control)*
    4. `teammatesDoNotCutEachOtherAndWinOnlyWhenAllEightTokensHome` *(Bangla 2v2 non-capture & 8-token victory)*
    5. `threeSixesForfeitsTurn`
    6. `captureAndSafeSquares`
    7. `regionalSwitchesWork`
    8. `modernQuickModeAndStartWithOneOutWork`
    9. `pairCutsPairAndBonusOnOneRegionalHooksWork`
    10. `customRuleHookCanForbidMove`
    11. `fullTeamAiGameCompletes`
    12. `protocolRoundTrip`
  - **New Phase 1 Verification Tests (`7/7` passed):**
    13. `bug01_mustReleaseAndPartnerHooksUsePassedDiceParameterInsteadOfStaleStateDice`
    14. `bug10_safeStartSquareDoesNotBlockYardReleaseWhenBlockadeEnabled`
    15. `bug02_passAndPlaySoloStatsOnlyCountPrimaryProfileSeatEliminating100PercentWinBug`
    16. `bug02_passAndPlayTeamStatsRespectSwappedProfileSeatAndAiSpectatorReturnsNull`
    17. `bug04_undoRestoresExactMoveStateAndBlocksCrossTurnOrPostRollUndo`
    18. `multiTokenCapturePopulatesCapturedTokensAndValidAnimationTimings`
    19. `soundWavSynthesizerGeneratesValidRiffWavePcmForAllEffects`

---

## 4. Remaining Deferred Issues (Scoped for Phase 3 & Phase 4)

Per Phase 1 networking scope constraints, no changes were made to `Lan.kt`, `Bt.kt`, or `Link.kt`. Consequently, the following items identified in `PROJECT_ANALYSIS.md` remain intentionally scheduled for **Phase 3 (Multiplayer Hardening)** and **Phase 4 (Architecture & Storage)**:
- **Deferred to Phase 3 (Networking):**
  - `BUG-05`: `WifiManager.MulticastLock` acquisition in `Lan.Discovery`.
  - `BUG-06`: Sequential queue / modern callback for `NsdManager.resolveService`.
  - `BUG-11`: GPS Location Services toggle check warning before Bluetooth Classic discovery on Android 6–11.
  - Bounded `16 KB` line length limit in `Link.kt`, 4-digit Room PIN, Host seat kick/lock, `Ping`/`Pong` keepalive, and mid-game client reconnection.
- **Deferred to Phase 4 (Architecture & Storage):**
  - Asynchronous `DataStore` + `Room` Match History migration (replacing synchronous `SharedPreferences` JSON writes on the main thread) and splitting `GameViewModel` with `Navigation Compose`.

---

## 5. Next Steps Ready for Phase 2 (Rendering & 60fps UI Polish)

1. **Draw-Phase-Only Board Rendering (`drawWithCache`):** Cache static board `Path`s (triangles, stars, directional arrows, yard courts) and read `Animatable` values strictly inside `Canvas` `DrawScope` to eliminate composition-phase allocations during animations.
2. **Zero-Polling Compose Turn Timer:** Replace the `100ms` `GameViewModel` timer state loop with a smooth Compose-driven `Animatable` progress indicator + integer second countdown.
3. **Adaptive Layout Support:** Responsive `BoxWithConstraints` board + corner-pod layout for tablets, foldables, and small-screen phones, plus polished visual micro-interactions (token trail glow, team link indicator, and dice impact shadow).
