# PROJECT_ANALYSIS.md — Bangla Ludu Royal

> **Project Name:** লুডু রয়্যাল (`Bangla Ludu Royal`)  
> **Package / Application ID:** `com.ludu.game`  
> **Repository:** `https://github.com/rahatshari/Bangla-Ludu-Royal`  
> **Audit Scope:** Full static & architectural source-code inspection across all 16 Kotlin source files, XML resources, Android Manifest, Gradle build scripts, and unit tests. No existing source files were modified during this audit.

---

## 1. Existing Features

Based on direct inspection of the codebase (`app/src/main/java/com/ludu/game/**` and `app/src/main/res/**`), the project currently provides the following working features:

### 1.1 Core & Regional Gameplay Modes
- **Bangla Regional 2v2 Partnership Mode (`RuleSet.teamPlay = true`, ON by default):**
  - Opposite board corners form fixed partnerships: **Team 1 (`RED` + `YELLOW`, `teamId = 0`)** vs **Team 2 (`GREEN` + `BLUE`, `teamId = 1`)** (`Model.kt:14-30`).
  - **Unrestricted Partner Shared Control (`RuleSet.partnerSharedControl = true`, ON by default):** From the very first turn, on any dice value (`1..6`), the active player may freely release from the yard or advance **either their own token or their partner's token** (`GameEngine.kt:45-53`).
  - **Optional Classic Team Fallback (`partnerSharedControl = false`):** Players control only their own tokens until all 4 of their tokens reach `Board.FINISH (56)`, after which their rolls control their partner's tokens (`GameEngine.kt:50`).
  - **Friendly Non-Capture:** Teammates never cut each other when landing on the same square (`GameEngine.kt:197`).
  - **8-Token Team Victory:** A team wins only when all active tokens of **both teammates** reach `Board.FINISH` (`GameEngine.kt:237-246`, `267-271`).
  - **Lobby Partnership Swapping (`⇅`):** Any two seats in `LobbyScreen` can swap occupants while preserving clockwise board colour order (`RED → GREEN → YELLOW → BLUE`) (`GameViewModel.kt:342-356`).
- **Quick Ludo / Rush Mode (`RuleSet.quickMode`, `RuleSet.startWithOneOut`):**
  - `quickMode = true` initializes tokens `[YARD/0, YARD, FINISH, FINISH]` (2 active tokens per player instead of 4) (`GameEngine.kt:17-22`).
  - `startWithOneOut = true` places token `0` directly on relative start position `0` at match start (`GameEngine.kt:18`).
- **Classic Solo Mode (`teamPlay = false`):**
  - Supports 2 to 4 players in free-for-all mode (human Pass & Play, AI, or mixed) (`GameEngine.kt:16`).
- **Rule Presets (`RulePreset` in `RuleSet.kt:8-39`):**
  - 1-tap presets in Lobby & Rules screens: `BANGLA_TEAM`, `CLASSIC_SOLO`, `QUICK_RUSH`, and `HARDCORE_REGIONAL`.
- **Configurable Classic & Regional Switches (`RuleSet.kt:48-90` & `RegionalRules.kt:40-195`):**
  - Configurable release dice values (`1..6`, default `setOf(6)`), extra roll on `6`, consecutive-six forfeit limit (`0`, `2`, `3`, `4`), extra roll on capture, extra roll on reaching home, safe start squares, safe star squares, blockade (`blockadeEnabled`), safe pair (`doubleIsSafe`), mandatory capture before entering home column (`mustCaptureToEnterHome`), exact roll to finish (`exactRollToFinish`), and per-turn timer (`0`, `15s`, `30s`, `45s`).
  - Four pluggable `RuleHook` implementations in `RegionalRules.kt`:
    1. `MustReleaseWhenTrackEmpty` (`must_release_empty`)
    2. `PairCutsPair` (`pair_cuts_pair`)
    3. `BonusTurnOnOne` (`bonus_on_one`)
    4. `PartnerAfterFirstHome` (`partner_after_one_home`)

### 1.2 Offline Multiplayer & AI
- **Pass & Play + AI (`Mode.LOCAL`):** Up to 4 humans or AI bots on one device, with automatic local match save/resume (`Prefs.savedMatch`) and up to 5-step Undo (`GameViewModel.undoStack`).
- **Wi-Fi / Mobile Hotspot Multiplayer (`Lan.kt`):**
  - Authoritative TCP server on port `47474` (`Lan.Host`), automatic LAN service advertisement & discovery via Android `NsdManager` (`_ludu._tcp.`), 1-tap Hotspot Gateway connection (`WifiManager.dhcpInfo.gateway`), and manual IP fallback.
- **Bluetooth Classic Multiplayer (`Bt.kt`):**
  - Authoritative RFCOMM server/client (`listenUsingInsecureRfcommWithServiceRecord`, UUID `6c1d0f3e-5b8a-4f7e-9d2c-1a4b7e9f3c21`), paired-device listing, and `BluetoothDevice.ACTION_FOUND` discovery scanner.
- **Mid-Game Disconnect Takeover:** If a remote client disconnects during `Screen.GAME`, the host seamlessly converts their seat to `SeatType.AI` (`GameViewModel.kt:541-546`) so the match does not crash.
- **Live Quick Chat & Floating Emoji Reactions (`Msg.Chat` in `Protocol.kt:49-55`):**
  - Works in Local, Wi-Fi/Hotspot, and Bluetooth modes, rendering animated speech bubbles over corner pods (including partnership prompts like `"পার্টনার, আমার গুটি চালো! 🤝"`).
- **3-Tier Heuristic AI (`Ai.kt`):** `EASY`, `MEDIUM`, and `HARD` difficulty levels with team awareness, capture scoring, safe-pair awareness, and threat avoidance.

### 1.3 UI, Audio, Profile & Localization
- **4-Corner Arena Layout (`Screens.kt:514-686`):** `RED` (Top-Left), `GREEN` (Top-Right), `BLUE` (Bottom-Left), `YELLOW` (Bottom-Right) corner pods matching exact board yard geometry.
- **3 Board Themes (`Theme.kt:30-102`):** `ROYAL_CLASSIC`, `MIDNIGHT_ARENA` (dark), and `WOODEN_HERITAGE`.
- **Canvas Board & Animations (`BoardView.kt`):** 3D radial-gradient pawns, step-by-step path hopping (`BoardView.kt:133-171`), capture/home shockwave bursts, 3D beveled dice spin, and victory confetti (`ConfettiOverlay`).
- **Procedural Audio & Haptics (`SoundEffects.kt`):** Zero-asset synthesized PCM 16-bit `AudioTrack` sound effects and `Vibrator` / `VibrationEffect` haptics.
- **Player Profile & Lifetime Stats (`Prefs.kt:14-27`, `StatsScreen`):** Custom emoji avatar (`12` choices), player name, XP & Level (`150 XP` per level), matches played, wins, team wins, win rate, captures, sixes rolled, and win streaks.
- **Bilingual Localization (`values-bn/strings.xml`, `values/strings.xml`):** Full Bengali (`bn`) and English (`en`) support via `AppCompatDelegate.setApplicationLocales` (`MainActivity.kt:146-150`).

---

## 2. Project Architecture

### 2.1 Directory & Package Structure

```text
Bangla-Ludu-Multiplayer/
├── .github/workflows/android.yml          # CI: JDK 17 + unit tests + Debug APK artifact
├── build.gradle.kts                       # Root Gradle: AGP 8.5.2, Kotlin 2.0.20, Compose, Serialization
├── settings.gradle.kts                    # Single-module (:app) + Google & GCS Maven Central mirror
├── gradle.properties                      # JVM heap (-Xmx1536m), AndroidX, suppressUnsupportedCompileSdk=35
├── dist/ludu-royal-debug.apk              # Prebuilt 18 MB Debug APK
└── app/
    ├── build.gradle.kts                   # compileSdk 35, minSdk 24, targetSdk 35, Compose BOM 2024.09.00
    ├── proguard-rules.pro                 # Empty placeholder
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml        # Permissions (LAN, NSD, Bluetooth API <=30 & 31+, Vibrate), Portrait MainActivity
        │   ├── java/com/ludu/game/
        │   │   ├── MainActivity.kt        # AppCompatActivity host, Bluetooth runtime permission flow, root screen switcher
        │   │   ├── audio/
        │   │   │   └── SoundEffects.kt    # Procedural PCM AudioTrack synthesizer + Vibrator wrapper
        │   │   ├── data/
        │   │   │   └── Prefs.kt           # SharedPreferences + kotlinx.serialization JSON persistence
        │   │   ├── engine/
        │   │   │   ├── Board.kt           # 15x15 grid coordinates, 52-cell track, home columns, safe/star indices
        │   │   │   ├── Model.kt           # Immutable @Serializable state models (GameState, PlayerState, GameEvent)
        │   │   │   ├── RuleSet.kt         # @Serializable rule configuration & RulePreset definitions
        │   │   │   ├── RegionalRules.kt   # RuleHook interface + 4 Bangladeshi regional rule hooks
        │   │   │   ├── GameEngine.kt      # Pure deterministic state machine (roll, move, legalMoves, target)
        │   │   │   └── Ai.kt              # Heuristic AI evaluator (EASY, MEDIUM, HARD)
        │   │   ├── net/
        │   │   │   ├── Protocol.kt        # Line-delimited JSON protocol v3 (@Serializable sealed interface Msg)
        │   │   │   ├── Link.kt            # Coroutine UTF-8 BufferedReader/Writer socket wrapper + HostTransport
        │   │   │   ├── Lan.kt             # TCP ServerSocket/Socket (port 47474) + Android NsdManager discovery
        │   │   │   └── Bt.kt              # Classic Bluetooth RFCOMM server/client + BroadcastReceiver scanner
        │   │   └── ui/
        │   │       ├── Theme.kt           # BoardSkin palettes + CompositionLocalProvider(LocalBoardPalette)
        │   │       ├── BoardView.kt       # Custom Compose Canvas board, 3D pawns, Dice, ConfettiOverlay
        │   │       ├── GameViewModel.kt   # Central AndroidViewModel managing UI state, engine, AI, timers, networking
        │   │       └── Screens.kt         # All 7 screens (Home, Lobby, Join, Game, Rules, Stats, Settings) + dialogs
        │   └── res/                       # Drawables, adaptive launcher icons, themes.xml, locales_config.xml, strings (en/bn)
        └── test/java/com/ludu/game/engine/
            └── GameEngineTest.kt          # 12 JUnit4 unit tests for Board, GameEngine, RegionalRules, Ai, and Protocol
```

### 2.2 Architectural Pattern & Data Flow

```mermaid
flowchart TD
    UI["Jetpack Compose UI (MainActivity, Screens.kt, BoardView.kt)"]
    VM["GameViewModel (AndroidViewModel — Single Source of UI State)"]
    ENG["GameEngine + RegionalRules + Ai (Pure Kotlin Domain Layer)"]
    NET["Network Layer (Link.kt, Lan.kt, Bt.kt, Protocol.kt)"]
    DATA["Prefs.kt (SharedPreferences + JSON) & SoundEffects.kt (AudioTrack)"]

    UI -->|"User Events (Roll, Tap Token, Chat, Seat Swap)"| VM
    VM -->|"Compose Snapshot State (mutableStateOf)"| UI
    VM -->|"Deterministic roll() / move()"| ENG
    ENG -->|"New Immutable GameState"| VM
    VM <-->|"Host Broadcast / Client Request (Msg JSON)"| NET
    VM -->|"Persist Stats / Rules / Match & Play SFX"| DATA
```

- **Strengths of Current Architecture:**
  - The **Domain Layer (`com.ludu.game.engine`)** has **zero Android framework dependencies** (`pure Kotlin + kotlinx.serialization`), making `GameEngine`, `Board`, `RuleSet`, `RegionalRules`, and `Ai` 100% deterministic, serializable over the wire, and unit-testable on the JVM.
  - **Authoritative Host Networking:** Clients never roll dice locally or mutate `GameState`; clients send `Msg.Roll` / `Msg.Move`, and only the host computes transitions and broadcasts `Msg.State` (`GameViewModel.kt:234-265`, `516-523`).
- **Architectural Weaknesses:**
  - **Monolithic `GameViewModel` (`659 lines`):** Violates Single Responsibility Principle by acting simultaneously as Navigation Controller, Lobby Manager, Socket Server/Client Manager, Turn Timer, AI Scheduler, Undo Stack, Stats Tracker, and Audio Trigger.
  - **Custom Enum Navigation (`Screen` enum):** Lacks `androidx.navigation:navigation-compose`, deep links, screen-scoped ViewModels, animated screen transitions, and `SavedStateHandle` process-death recovery.
  - **No Dependency Injection or Repository Layer:** Direct instantiation of `Prefs(app)`, `SoundEffects(app)`, `Lan.Host(...)`, and `Bt.Host(...)` inside `GameViewModel` prevents mocking in ViewModel unit tests.

---

## 3. Game Logic Analysis

### 3.1 Board Geometry (`Board.kt`)
- Uses a `15 × 15` coordinate grid (`col in 0..14`, `row in 0..14`).
- `Board.track` defines all `52` clockwise main-track cells starting at `RED`'s start cell `(1, 6)` (`index 0`), `GREEN` at `(8, 1)` (`index 13`), `YELLOW` at `(13, 8)` (`index 26`), and `BLUE` at `(6, 13)` (`index 39`).
- Relative positions per player (`Model.kt:60-65`):
  - `-1` (`Board.YARD`): In the corner yard.
  - `0..50` (`0..Board.LAST_TRACK`): Shared outer track (`absolute = (color.startIndex + rel) % 52`).
  - `51..55` (`HOME_COLUMN_START..55`): Private colored home column (`5` squares).
  - `56` (`Board.FINISH`): Center home triangle (`57` steps total from start square `0` to `56`).
- Safe squares (`Board.kt:58-61`): Start squares `{0, 13, 26, 39}` and Star squares `{8, 21, 34, 47}` (`startIndex + 8`).

### 3.2 Classic Ludo Rules Verification (`GameEngine.kt`)
- **Yard Release:** Controlled by `rules.releaseValues` (default `setOf(6)`). Moves token from `-1` to relative `0`.
- **Consecutive Sixes:** Tracked in `state.consecutiveSixes`. When `dice == 6` and `sixes >= rules.maxConsecutiveSixes` (default `3`), `roll()` immediately calls `nextTurn(..., extraTurn = false, event = THREE_SIXES)` (`GameEngine.kt:163-165`).
  - *Note on Regional Nuance:* Currently, the 1st and 2nd sixes are moved immediately, and rolling a 3rd six only forfeits the 3rd roll while keeping the earlier two moves on the board (modern Ludo King style, rather than buffering 3 rolls before moving).
- **Captures & Safe Pairs:** Landing on an unsafe main-track cell (`!isSafe(abs)`) sends opponent tokens at `abs` back to `Board.YARD`, unless `rules.doubleIsSafe` is enabled and the opponent side has `>= 2` tokens at `abs` (`GameEngine.kt:193-206`). Multiple opponent tokens on an unprotected square are all cut simultaneously (`captured += hitIndices.size`).
- **Extra Turns:** Awarded on `dice == 6` (even if `moves.isEmpty()`, provided `sixes < maxConsecutiveSixes` — `GameEngine.kt:170`), on capture (`captureGivesExtraTurn`), or on reaching `FINISH` (`homeGivesExtraTurn`).
- **Auto-Move Safety (`GameViewModel.kt:500-509`):** `autoMove` groups movable choices by `(choice.player, tokenPosition)`. If all legal choices belong to the same owner at the exact same position (e.g., 4 tokens in `RED`'s yard), it auto-moves after `820ms`; it **never** auto-chooses between a player's own token and their partner's token.

### 3.3 Bangla Regional 2v2 Partnership Rules Verification
- **Partnership Mapping:** `RED` (Top-Left) + `YELLOW` (Bottom-Right) vs `GREEN` (Top-Right) + `BLUE` (Bottom-Left) — authentic diagonal seating.
- **Shared Turn Control (`controllableOwners`):** Verified in `GameEngine.kt:45-53` and `GameEngineTest.kt:41-67`. On any roll, `legalMoves()` iterates over both `roller` and `partnerOf(state, roller)`, allowing immediate tactical cooperation from Turn 1.
- **Capture Attribution:** When `roller` moves `partner`'s token to cut an opponent, `players[roller].captures` increments (`GameEngine.kt:207`) and `sideCaptures()` sums across teammates (`GameEngine.kt:71-72`), so `mustCaptureToEnterHome` unlocks the home column for **both** partners once either partner makes a cut.
- **Continue Rolling After Own 4 Tokens Finish:** Because `ranking` in `teamPlay` is only populated when `teamMembers.all { players[it].finished }` (`GameEngine.kt:239`), a player who finishes all 4 of their own tokens remains in the turn rotation (`next !in state.ranking`) and uses all subsequent turns to drive their partner's remaining tokens home.

### 3.4 AI Opponent System Analysis (`Ai.kt`)
- Single-ply heuristic scorer (`Ai.score` in `Ai.kt:31-121`):
  - `+115` base (`+35` per extra token, `+maxVictimProgress / 2` in `HARD`, `+65` if `mustCaptureToEnterHome` unsatisfied) for captures.
  - `+90` (`+25` for last token in `HARD`) for reaching `FINISH`.
  - `+55` (`+18` if owner has 0 track tokens, `+10` for partner with 0 track tokens) for releasing from yard.
  - `+48` for entering safe home column; `+24` for safe square; `+28` for forming a safe pair/blockade.
  - `-36` penalty for landing within `1..6` squares ahead of an opponent; `+32` bonus for escaping a threatened square.
- **Limitation:** Does not perform 2-ply expectiminimax lookahead, does not evaluate opponent home-column proximity when deciding *which* partner token to push in 2v2 endgames, and does not check if an opponent behind is blocked by a blockade when computing `threatened()` (`Ai.kt:123-132`).

---

## 4. Current Limitations

1. **Offline-Only Multiplayer:** Supports Pass & Play, LAN/Wi-Fi Hotspot, and Bluetooth RFCOMM, but has **no Online Multiplayer** (no WebSockets / Firebase / matchmaking / room codes over the internet).
2. **Portrait-Only Fixed Layout:** `AndroidManifest.xml:34` locks `android:screenOrientation="portrait"`. Tablets, foldables, and landscape play are unsupported.
3. **Single Local Profile & No Match History Database:** Only one player profile exists in `SharedPreferences`; there is no `Room` database for match history logs, per-opponent records, achievements badges, or seasonal leaderboards.
4. **No Reconnection or Lobby Moderation:** Disconnected Wi-Fi/Bluetooth players cannot rejoin an active match, and the host cannot kick a connected player or lock seats in the lobby.
5. **No Custom Sound Assets / Background Music:** Uses procedural sine/triangle wave synthesis (`SoundEffects.kt`); lacks studio-recorded wooden dice/board Foley audio or toggleable ambient music.
6. **Limited Test Suite:** Only 1 unit test class (`GameEngineTest.kt`); zero ViewModel tests, UI Compose tests, or network transport tests.
7. **Unshrunk APK Size (`18 MB`):** `isMinifyEnabled = false` and full `androidx.compose.material:material-icons-extended` dependency inflate the binary by ~4×.

---

## 5. Identified Bugs (Verified from Source Code)

| ID | Severity | Location | Verified Bug Description |
| :--- | :--- | :--- | :--- |
| **BUG-01** | **High** | `RegionalRules.kt:59` & `185` | **Stale `state.dice` read inside `RuleHook.allowMove`:** `RuleHook.allowMove` does not accept `dice: Int` in its signature, so `MustReleaseWhenTrackEmpty` (`L59`) and `PartnerAfterFirstHome` (`L185`) read `state.dice` instead of the `dice` parameter passed to `GameEngine.target(state, owner, token, dice, roller)`. Calling `engine.legalMoves(state, roller, customDice)` when `state.dice != customDice` evaluates the wrong dice value! |
| **BUG-02** | **High** | `GameViewModel.kt:456-480` | **Pass & Play Stats / XP Inflation Bug:** In `recordMatchStats()`, `myIndices` filters `canControl(it)` which returns `true` for **every** `SeatType.LOCAL` seat (`L392`). In a 2–4 human Pass & Play game on one phone, `won` is **always `true` (100% win rate)** and all players' captures and sixes are summed into the single profile's stats and XP! |
| **BUG-03** | **High** | `BoardView.kt:133-171` vs `185` | **Premature Capture Teleport Visual Glitch:** Because `GameEngine.move()` immediately sets captured opponent tokens to `Board.YARD` in `GameState`, `layoutTokens()` renders the victim token back inside its yard at `t = 0ms` **while** the attacking token is still hopping step-by-step (`~450ms`) toward the capture square. |
| **BUG-04** | **Medium** | `GameViewModel.kt:375-384` & `421` | **Multi-Turn Time-Machine Undo Bug:** `undoStack` pushes human states when `g.movable.size > 1`, but is **never cleared** when subsequent AI or Pass & Play opponents take their turns! Pressing `Undo` (`↶`) after 3 AI turns have completed rewinds the entire game across all AI turns back to the human's earlier move. |
| **BUG-05** | **Medium** | `Lan.kt:105-143` & `AndroidManifest.xml:8` | **Missing `WifiManager.MulticastLock` in LAN Discovery:** `CHANGE_WIFI_MULTICAST_STATE` is declared in `AndroidManifest.xml`, but `Lan.Discovery` never acquires a `MulticastLock`. On many OEM Android devices (Xiaomi, Samsung, Vivo), mDNS/NSD packets are filtered out when multicast lock is not held, causing automatic Wi-Fi game discovery to fail. |
| **BUG-06** | **Medium** | `Lan.kt:120-128` | **`NsdManager.resolveService` Concurrent Call Failure:** Calling deprecated `nsd.resolveService()` directly inside `onServiceFound()` without a sequential queue causes Android `NsdManager` to fail with `FAILURE_ALREADY_ACTIVE (3)` whenever 2+ NSD services respond simultaneously on the network. |
| **BUG-07** | **Medium** | `MainActivity.kt:55` & `themes.xml:5-6` | **Unreadable Dark-on-Dark Status Bar Icons in Midnight Theme:** `themes.xml` forces `android:windowLightStatusBar = true` (dark icons), and `MainActivity` calls `enableEdgeToEdge()` without updating `SystemBarStyle` when `vm.boardSkin == BoardSkin.MIDNIGHT_ARENA` (`isDark = true`), leaving dark status bar icons on a `#0B132B` dark navy background. |
| **BUG-08** | **Medium** | `MainActivity.kt:123-129` | **Abrupt Host Server Termination on Back Press in Lobby:** `BackHandler` only shows `LeaveDialog` when `vm.screen == Screen.GAME`. Pressing Back in `Screen.LOBBY` while hosting connected Wi-Fi/Bluetooth players immediately calls `vm.goHome()` (`leave()`), dropping all connected clients without confirmation. |
| **BUG-09** | **Medium** | `MainActivity.kt` / `Screens.kt` | **Screen Timeout / Sleep During Multiplayer & AI Turns:** `FLAG_KEEP_SCREEN_ON` is never set during `Screen.LOBBY` or `Screen.GAME`. When waiting for remote Wi-Fi/Bluetooth players or AI turns, the device screen locks, throttling background sockets and interrupting gameplay. |
| **BUG-10** | **Low** | `GameEngine.kt:85` | **Start-Square Blockade Deadlock:** When both `safeSquares = true` and `blockadeEnabled = true`, two opponent tokens resting on a player's colored start square (`rel = 0`) block that player from releasing new tokens out of their own yard (`opponentBlockAt` check at `L85`). |
| **BUG-11** | **Low** | `Bt.kt:39-41` & `95-103` | **Silent Bluetooth Scan Failure on Android 6–11 When GPS Toggle Is Off:** On API 24–30, `BluetoothAdapter.startDiscovery()` requires system Location Services to be enabled in addition to `ACCESS_FINE_LOCATION` permission; if GPS is off, scanning silently returns zero unpaired devices without informing the user. |

---

## 6. Security Issues

1. **Unbounded Socket Line Read — Remote OOM Denial of Service (`Link.kt:40`):**
   - `reader.readLine()` reads arbitrarily long lines into heap memory until `\n`. Any peer on the same Wi-Fi network connecting to `0.0.0.0:47474` can stream megabytes of data without a newline and crash the host with `OutOfMemoryError`. A bounded line reader (e.g., max `16 KB` per message) is needed.
2. **Unauthenticated LAN Port & Lack of Room PIN / Host Approval (`Lan.kt:58-60`, `GameViewModel.kt:501-515`):**
   - `ServerSocket` binds to `0.0.0.0:47474` with no Room Code/PIN handshake and no Host "Approve / Kick" control. On shared Wi-Fi networks (cafés, dorms, campus), any device can connect and occupy lobby seats, and the host has no UI option to kick a `SeatType.REMOTE` seat (`cycleSeat` ignores `REMOTE`).
3. **Plaintext Unencrypted Transport (`Lan.kt`, `Bt.kt`):**
   - TCP sockets use unencrypted plaintext JSON (`Socket`), and Bluetooth uses `listenUsingInsecureRfcommWithServiceRecord` (`Bt.kt:55, 63`). While acceptable for casual offline LAN play, adding an optional 4-digit Room PIN HMAC/handshake prevents spoofing and unauthorized joins.
4. **Broad Backup Enabled (`AndroidManifest.xml:24`):**
   - `android:allowBackup="true"` without explicit `dataExtractionRules` backs up `SharedPreferences` (`ludu.xml`), allowing trivial local tampering of `PlayerStats` / XP if competitive features are added later.

---

## 7. Performance Issues

1. **`Thread.sleep()` Inside `Dispatchers.Default` & Native `AudioTrack` Churn (`SoundEffects.kt:117-169`):**
   - **Critical Bottleneck:** `playSequence()` launches a coroutine on `Dispatchers.Default`, allocates a fresh `ShortArray` and a fresh native `AudioTrack` on **every sound event**, and calls blocking **`Thread.sleep(durationMs)`** (`L162`) instead of non-blocking `delay(durationMs)`!
   - On 2–4 core budget Android phones, rapid sound events (dice rattle + hop + chat pop + timer tick) block `Dispatchers.Default` worker threads and risk hitting Android `AudioFlinger`'s per-process `AudioTrack` limit (`~32` tracks).
   - **Fix:** Pre-generate PCM buffers once at initialization and use `SoundPool` or non-blocking `delay()` with a bounded concurrency semaphore.
2. **High-Frequency Full Recomposition During Token Hopping (`BoardView.kt:155-197`):**
   - During every move, `LaunchedEffect(state.version)` mutates `hoppingOffset` and `hopScale` every `18ms` (~55 fps), triggering recomposition of the entire `LudoBoard` composable, recomputing `layoutTokens()` (`groupBy` map allocations), and running `animateOffsetAsState` inside a `.map {}` collection loop on every frame.
   - Driving hop progress via a single `Animatable` read **exclusively inside the `Canvas` DrawScope** avoids 100% of Compose recompositions during animations.
3. **Synchronous JSON Serialization on the Main Thread Every Move (`GameViewModel.kt:450-454`, `Prefs.kt:88-93`):**
   - `persistLocalMatchIfNeeded(s)` runs on `Dispatchers.Main` on **every single dice roll and token move**, encoding the full `SavedLocalMatch` (`seats` + `rules` + `GameState`) to a JSON string on the UI thread before `SharedPreferences.Editor.apply()` clones it in memory. Moving persistence to Jetpack `DataStore` (or debounced `Dispatchers.IO`) eliminates main-thread serialization jank.
4. **100ms Timer Polling Recomposition (`GameViewModel.kt:530-544`):**
   - `startTurnTimer()` updates `turnTimeLeftFrac` (`mutableFloatStateOf`) every `100ms` (10 times/sec) inside `GameViewModel`, invalidating any composable reading `vm.turnTimeLeftFrac`. Animating the progress bar locally in Compose with `Animatable.animateTo(0f, tween(limitMs, LinearEasing))` reduces state updates from 300 per 30s turn down to **1**.
5. **Unminified APK & Full Material Icons Extended (`app/build.gradle.kts:22, 47`):**
   - `androidx.compose.material:material-icons-extended` bundles thousands of vector icons, inflating APK size to `18 MB` because R8 (`isMinifyEnabled`) and resource shrinking (`isShrinkResources`) are disabled.

---

## 8. Recommended Improvements

### 8.1 Must-Fix Correctness & Stability (Preserving All Bangla 2v2 Rules)
1. **Pass `dice: Int` into `RuleHook.allowMove`** so `MustReleaseWhenTrackEmpty` and `PartnerAfterFirstHome` never read stale `state.dice` (`BUG-01`).
2. **Fix `recordMatchStats()` for Pass & Play** so stats/XP are only recorded when `Player 0` (the primary profile seat) participates, evaluating win/captures/sixes specifically for the profile seat (`BUG-02`).
3. **Sequence Move Hop → Capture Return → Burst Animation** in `BoardView.kt` so victim tokens remain drawn on the target square until the attacking pawn's hop lands on them (`BUG-03`), and restrict `undoStack` to only the immediate human action before the next player rolls (`BUG-04`).
4. **Fix Dynamic Edge-to-Edge Status Bar Styling** for `MIDNIGHT_ARENA` (`BUG-07`), add `FLAG_KEEP_SCREEN_ON` during active lobby/game screens (`BUG-09`), and show `LeaveDialog` before closing an active multiplayer lobby (`BUG-08`).

### 8.2 Audio, Rendering & Storage Modernization
5. **Refactor `SoundEffects.kt`:** Cache pre-computed PCM buffers at startup, replace `Thread.sleep` with `kotlinx.coroutines.delay`, and add tactile wooden Foley synthesis + optional low-volume ambient tabla/lounge loop.
6. **Optimize `BoardView.kt` Draw-Phase Animations:** Read `Animatable` progress directly inside `Canvas` `DrawScope` (zero recomposition per frame), cache static board `Path` objects (`rememberWithCache` / `drawWithCache`), and add responsive tablet/landscape layout support (`BoxWithConstraints`).
7. **Migrate Persistence:** Replace synchronous `SharedPreferences` JSON blobs with **Jetpack DataStore** (settings/saved match) + **Room Database** (match history, per-mode win rates, achievement badges).

### 8.3 Multiplayer & Architecture Upgrade
8. **Harden LAN & Bluetooth Networking:**
   - Acquire `WifiManager.MulticastLock` during NSD discovery (`BUG-05`) and serialize `resolveService` requests via a `Channel` queue (`BUG-06`).
   - Enforce a `16 KB` max line limit in `Link.kt`, add `Ping`/`Pong` keepalive heartbeats, add a **4-Digit Room PIN**, add **Host Kick Seat** controls, and add **Session Token Reconnection** so a player whose Wi-Fi drops can seamlessly reclaim their seat!
9. **Modularize Clean Architecture:**
   - Split `GameViewModel` into dedicated `HomeViewModel`, `LobbyViewModel`, and `GameSessionViewModel` backed by `GameRepository` and `NetworkSessionManager`, wired with **Navigation Compose** (`NavHost`) and **Hilt** (or lightweight manual DI container).
10. **Build & Release Optimization:**
    - Migrate to `gradle/libs.versions.toml` + AGP `8.7+`, enable R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) with proper `proguard-rules.pro` serialization rules (reducing APK size from `18 MB` to `~4 MB`), and expand unit + UI tests.

---

## 9. Modernization Roadmap

All phases strictly **preserve 100% of current functionality and the signature Bangla Regional 2v2 Partnership Rules** (`RED + YELLOW` vs `GREEN + BLUE`, unrestricted Turn-1 partner token release & movement, non-cutting teammates, 8-token team victory, and seat swapping).

| Phase | Focus Area | Concrete Deliverables |
| :--- | :--- | :--- |
| **Phase 1: Core Bug Fixes & Stability** | Engine, Stats, Audio & System Polish | Fix `BUG-01`..`BUG-11`: `RuleHook` dice parameter, accurate primary-seat stats, `SoundEffects` non-blocking cached PCM engine, status bar contrast in dark skin, `FLAG_KEEP_SCREEN_ON`, and lobby back-press confirmation. |
| **Phase 2: Rendering & Animation Polish** | 60fps Game Feel | Draw-phase-only `BoardView` animations (`drawWithCache`), synchronized hop-then-cut victim animation, smooth Compose `Animatable` turn timer ring, adaptive tablet/landscape UI. |
| **Phase 3: Multiplayer Hardening** | LAN / Hotspot & Bluetooth Reliability | `MulticastLock` + queued NSD resolver, bounded `16 KB` `Link` reader, 4-digit Room Code, Host seat kick/lock, `Ping`/`Pong` heartbeat, and mid-game client reconnection. |
| **Phase 4: Clean Architecture & Data Layer** | Scalability & History | Navigation Compose (`NavHost`), split ViewModels + Repository layer, Jetpack DataStore + Room Database for Match History, Achievements, and Daily Challenges. |
| **Phase 5: Smarter AI & Release Engineering** | Pro Gameplay & Production APK | 2-ply Expectiminimax Pro AI (endgame 2v2 partner coordination + blockade awareness), Gradle Version Catalog (`libs.versions.toml`), R8 minification (`~4 MB` APK), and comprehensive Unit/Compose test suite. |
