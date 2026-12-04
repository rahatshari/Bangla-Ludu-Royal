# PHASE_2_REPORT.md — Rendering Optimization & UI Polish

> **Project:** লুডু রয়্যাল (`Bangla Ludu Royal`, `com.ludu.game`)  
> **Phase:** Phase 2 — `drawWithCache` Board Rendering, Event-Driven Turn Timer, Adaptive `BoxWithConstraints` Layout & Micro-Interactions  
> **Build & Test Status:** `BUILD SUCCESSFUL` (`0` Errors, `0` Warnings, `21 / 21` Unit Tests Passed)

---

## 1. Modified & Created Files

All uncommitted changes from prior work (`PROJECT_ANALYSIS.md`, `PHASE_1_REPORT.md`, and all Phase 1 fixes `BUG-01`..`BUG-10`) were preserved intact, and zero external Gradle dependencies were added.

### Modified Files in Phase 2 (`5` source/manifest files + updated Debug APK):
1. `app/src/main/java/com/ludu/game/ui/BoardView.kt`
   - Replaced uncached `Canvas` static board drawing with `Modifier.drawWithCache` + `BoardCacheHolder` / `CachedBoardGeometry`.
   - Moved `hopAnim.value`, `captureAnim.value`, `burstProgress.value`, `pulseState.value`, and `selectionRipple.value` reads strictly into the **Draw Phase** (`onDrawBehind`), preserving 100% of Phase 1's two-stage hop-then-capture choreography (`BUG-03`).
   - Added subtle hopping pawn trail glow, 2v2 diagonal team-anchor link indicators & partner-movable ring highlights, tap selection ripple feedback, and `Dice` soft ground impact shadow + `drawWithCache` cube body.
2. `app/src/main/java/com/ludu/game/ui/GameViewModel.kt`
   - Replaced the `100ms` polling loop (`turnTimeLeftFrac` / `turnSecondsLeft`) with `TurnTimerState` and `TurnTimerController` supporting Start, Turn Change, Pause, Resume, Screen Navigation (`openRules` / `closeRules`), Activity Foreground/Background (`onAppForegroundChanged`), and Game Over without modifying `GameEngine` turn logic.
3. `app/src/main/java/com/ludu/game/ui/Screens.kt`
   - Rebuilt `GameScreen` around `BoxWithConstraints` supporting compact phones, tall phones, square unfolded foldables, tablets, and side-by-side Landscape Arena mode with guaranteed zero board overflow.
   - Added `TurnCountdownBar` (Draw-Phase `Animatable` progress bar + `1 Hz` `derivedStateOf` integer second countdown).
   - Added `TeamLinkBadge` (`🔴↔🟡` / `🟢↔🔵`) in `CornerPlayerPod` & `LobbyScreen`, max-width (`640dp`–`680dp`) centered tablet containers across screens, and `rememberPressScale` spring touch feedback via `graphicsLayer`.
4. `app/src/main/java/com/ludu/game/MainActivity.kt`
   - Added `LifecycleEventObserver` (`ON_START` / `ON_STOP`) wired to `vm.onAppForegroundChanged(...)` for accurate local Turn Timer pause/resume.
   - Wrapped root screen navigation in `AnimatedContent` (`fadeIn + scaleIn togetherWith fadeOut`) for smooth transitions.
5. `app/src/main/AndroidManifest.xml`
   - Updated `MainActivity` from locked `android:screenOrientation="portrait"` to `android:screenOrientation="fullUser"` and expanded `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden"` so Portrait, Landscape, Tablet, and Foldable layout transitions happen live without recreating the Activity or dropping Wi-Fi/Bluetooth sockets.
6. `app/src/test/java/com/ludu/game/engine/GameEngineTest.kt`
   - Preserved all `19` Phase 1 unit tests and added `2` new Phase 2 verification tests (`21` total).
7. `dist/ludu-royal-debug.apk`
   - Rebuilt verified `18 MB` Debug APK.

### Created File:
- `PHASE_2_REPORT.md` (this report)

---

## 2. Board Rendering & Turn Timer Architecture Changes

### 2.1 Board Rendering (`BoardView.kt`)
- **Static Geometry Caching (`CachedBoardGeometry` + `BoardCacheHolder`):**
  - Previously, every animation frame rebuilt `17` star/triangle/arrow `Path` objects, `8` yard/triangle `Brush.linearGradient` instances, and scanned `PlayerColor.entries` `208` times across the 52 track cells.
  - Now, `createCachedBoardGeometry()` pre-computes all yard gradients, rounded courts, pad centers, 52 track cell backgrounds, star `Path`s, directional arrow `Path`s, 20 home column cells, 4 center triangle `Path`s + `Brush`es, center medallion star `Path`, and `Stroke` styles once per `(boardWidthPx, activeColors, palette)` and reuses them in `O(1)` across all frames and turns via `BoardCacheHolder`.
- **Draw-Phase-Only Animation Reads:**
  - `MoveAnimSpec` (waypoints + capture square + victim return targets) is computed **once per `state.version`** in Composition.
  - Dynamic `Animatable` values (`hopAnim`, `captureAnim`, `burstProgress`, `selectionRipple`) and infinite `pulseState` are read **exclusively inside `onDrawBehind`** (`DrawScope`), avoiding Composition and Layout invalidations on intermediate animation frames.
  - `Dice` similarly uses `graphicsLayer` for scale/rotation/press transforms and `drawWithCache` for its beveled body gradient.

### 2.2 Turn Timer Optimization (`GameViewModel.kt` & `Screens.kt`)
- **Eliminated 100ms ViewModel Polling:**
  - Removed the `while (isActive) { delay(100L); turnTimeLeftFrac = ... }` loop that mutated ViewModel Snapshot state `10` times per second (`300` Main-Thread state updates per `30s` turn).
  - `TurnTimerController` emits a single immutable `TurnTimerState` when a turn starts, pauses, resumes, or stops.
  - `scheduleTimerCompletion()` sleeps directly until the final `4` seconds (`rem - 4000L`), wakes up at most `4` times strictly to trigger `sfx.playTimerTick()` without mutating UI state, and triggers timeout action once at `0ms`.
- **Smooth Compose Bar + 1-Hz Integer Countdown (`TurnCountdownBar`):**
  - `Animatable` animates smoothly from `initialFraction` to `0f` on Compose's frame clock, read inside `Canvas` (`DrawScope`) for smooth bar rendering, while `derivedStateOf { ceil(...) }` updates the integer `"Xs"` text label strictly **once per whole second**.
- **Lifecycle & Navigation Pause/Resume:**
  - In `Mode.LOCAL`, opening `Screen.RULES` or backgrounding the app (`Lifecycle.Event.ON_STOP`) pauses the timer at the exact remaining millisecond (`remainingAtStartMs`), and returning to `Screen.GAME` (`ON_START` / `closeRules`) resumes smoothly from that exact point.

---

## 3. Adaptive Responsive Layout & Micro-Interactions

### 3.1 Portrait, Landscape, Tablet & Foldable Responsiveness
- **Inspected Previous Behavior:** `MainActivity` was locked to `portrait`, and `LudoBoard` used `Modifier.fillMaxWidth().aspectRatio(1f)` which caused vertical overflow on short screens, split-screen windows, and near-square (`1:1`) unfolded foldable displays.
- **New `BoxWithConstraints` Layout (`GameScreen`):**
  - **Portrait / Square Foldable / Portrait Tablet (`maxWidth <= maxHeight * 1.12f`):** Calculates exact vertical space reserved for top bar, 2 corner-pod rows, and control dock (`222dp` compact / `258dp` standard), clamping `boardSide = minOf(maxWidth - 4.dp, maxHeight - reservedVertical, 600.dp)`. The board and controls can no longer overflow off-screen on compact phones (`320×568dp`), unfolded foldables (`700×720dp`), or tablets.
  - **Landscape / Wide Tablet & Foldable (`maxWidth > maxHeight * 1.12f`):** Automatically switches to a **2-Pane Side-by-Side Arena**, placing the square `LudoBoard` (`minOf(maxHeight - 8.dp, (maxWidth - 20.dp) * 0.54f, 640.dp)`) on the left and the Top Bar, 4 Corner Pods, and Dice Control Dock on the right.
  - **Non-Game Screens:** `ScreenScaffold` and `HomeScreen` constrain content to `widthIn(max = 640dp..680dp)` centered horizontally for clean tablet readability.

### 3.2 Visual Micro-Interactions
- **Pawn Trail Glow:** Three soft radial-gradient trail crumbs follow behind a moving pawn during hop frames (`effHop in 0.02f..1f`).
- **2v2 Team Partnership Link Indicator:** Dashed diagonal link line across the center medallion connecting active partner yards (`RED ↔ YELLOW` or `GREEN ↔ BLUE`), partner-colored outer ring accent on movable partner tokens, illuminated border on the partner's `CornerPlayerPod`, and dual-dot `TeamLinkBadge` pills.
- **Dice Landing Impact Shadow:** Dynamic radial ground shadow beneath `Dice` that softens when lifted, squashes/rebounds with spring physics on landing, and emits a soft expanding tint ring.
- **Token Selection & Button/Screen Feedback:** Expanding white-gold ripple ring upon tapping a movable token, subtle hover lift on selectable pawns, `graphicsLayer` spring press-scale on cards/buttons, and `AnimatedContent` screen transitions.

---

## 4. Measurable Performance Improvements & Honest Hardware Note

> **Important Note on FPS Claims:** Because this build & verification ran inside a headless Linux cloud VM without a physical Android display/GPU attached, **we do not claim hardware-verified 60 FPS frame-times on a physical device**. Real-device GPU frame pacing should be inspected via Android Studio Layout Inspector / System Trace (`Profileable` build on physical hardware).

### Verified Measurable Code & Runtime Improvements:

| Metric | Phase 1 (Before) | Phase 2 (After) | Measured Improvement |
| :--- | :--- | :--- | :--- |
| **Static Board `Path` + `Brush` Allocations per Draw Frame** | `17` `Path`s + `8` `Brush`es allocated every frame | **`0`** per frame (cached in `BoardCacheHolder`) | **100% per-frame static path/brush allocation elimination** |
| **`LudoBoard` Compose Recomposition per Animation Frame** | Every frame (`hopAnim` & `pulse` read in Composition) | **`0`** per intermediate frame (read inside `onDrawBehind`) | **Composition/Layout skipped during hop, pulse & burst frames** |
| **ViewModel Main-Thread Timer State Mutations (`30s` turn)** | `300` state updates (`10 Hz` polling every `100ms`) | **`1`** state emission at turn start (`0` during countdown) | **99.7% reduction in ViewModel timer state updates** |
| **ViewModel Timer Coroutine Wakeups (`30s` turn)** | `300` wakeups | **`5`** wakeups (`26s..30s` audio ticks + timeout) | **98.3% reduction in timer coroutine wakeups** |
| **Unit Test Suite Execution (`GameEngineTest`)** | `19` tests passed | **`21 / 21` tests passed** in `0.558s` | **Zero regressions + TurnTimer & grid-bounds coverage** |

---

## 5. Unit Test & Build Summary

- **Command Executed:** `./gradlew testDebugUnitTest assembleDebug --console=plain --no-daemon --max-workers=2`
- **Build Status:** `BUILD SUCCESSFUL` (`0` errors, `0` compiler warnings)
- **APK Output:** `app/build/outputs/apk/debug/app-debug.apk` & `dist/ludu-royal-debug.apk` (`18 MB`)
- **Unit Tests Passed:** **`21 / 21`** (`19` preserved Phase 1 tests + `2` new Phase 2 tests: `phase2_turnTimerControllerSupportsPauseResumeTurnChangeAndStop` and `phase2_allBoardBasePositionsRemainStrictlyInside15x15Grid`).

---

## 6. Remaining Items for Subsequent Phases

1. **Physical Device Frame-Time Profiling:** Run Android Studio System Trace / Macrobenchmark on a physical low-end & 60/120Hz Android phone to validate real hardware frame-times.
2. **Phase 3 (Multiplayer Hardening — `Lan.kt`, `Bt.kt`, `Link.kt`):** Acquire `WifiManager.MulticastLock` (`BUG-05`), queue `NsdManager.resolveService` (`BUG-06`), warn when GPS toggle is off for Bluetooth scan on Android 6–11 (`BUG-11`), enforce `16 KB` max line length in `Link.kt`, and add 4-digit Room PIN, Host Kick, `Ping`/`Pong` keepalive, and mid-game reconnection.
3. **Phase 4 & 5 (Clean Architecture, Storage & Release R8):** Migrate synchronous `SharedPreferences` JSON writes (`persistLocalMatchIfNeeded`) to asynchronous Jetpack `DataStore` + `Room` Match History, split `GameViewModel` with `Navigation Compose`, and enable R8 minification (`~4 MB` release APK).
