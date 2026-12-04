# PHASE 3 REPORT — LAN, Wi-Fi Hotspot ও Bluetooth Multiplayer Hardening

**Project:** Bangla Ludu Royal (`com.ludu.game`)
**Build:** `./gradlew testDebugUnitTest assembleDebug` → **BUILD SUCCESSFUL** (Kotlin `e:`/`w:` কোনো লাইন নেই)
**Tests:** `GameEngineTest` 21/21 ✅ · `NetworkHardeningTest` 6/6 ✅ → **মোট 27, 0 failure, 0 skipped**
**APK:** `dist/ludu-royal-debug.apk` (≈18.5 MB, Debug)
**নতুন Gradle dependency:** নেই · Firebase/Cloud/Login: নেই

---

## ১. পরিবর্তিত / নতুন ফাইল

| ফাইল | অবস্থা | মূল পরিবর্তন |
|---|---|---|
| `net/Protocol.kt` | Modified | `PROTOCOL_VERSION = 4`, `RejectReason`, `Hello.pin` / `reconnectToken` (masked `toString`), `Welcome.reconnectToken` / `reconnected`, `Ping` / `Pong` / `Kicked`, `RoomSecurity`, `ProtocolValidator` |
| `net/Link.kt` | Modified | 16 KB bounded line reader, malformed-flood cap, read timeout, `lastSeenMs`, auto-Pong, `close(reason)` |
| `net/HostSessionRegistry.kt` | **New** | Host-side session/PIN/token/kick registry |
| `net/Lan.kt` | Modified | MulticastLock (BUG-05), sequential NSD resolve queue (BUG-06), `onLost`, socket `soTimeout` |
| `net/Bt.kt` | Modified | `ScanStatus`, Location/BT state checks, API-level aware permissions (BUG-11) |
| `ui/GameViewModel.kt` | Modified | PIN, Kick, keepalive, reconnection, BT environment state, validated message handling |
| `ui/Screens.kt` | Modified | PIN badge/field, connected player list + Kick, reconnect banner, BT Location-off card, host players dialog |
| `MainActivity.kt` | Modified | `Bt.requiredPermissions(forHosting)`, API-specific denial messages, BT-off hint |
| `res/values/strings.xml`, `res/values-bn/strings.xml` | Modified | নতুন বাংলা/ইংরেজি স্ট্রিং (PIN, Kick, reconnect, BT সতর্কবার্তা) |
| `test/.../net/NetworkHardeningTest.kt` | **New** | 6টি network test (fake socket + loopback TCP) |

---

## ২. BUG-05 — Wi-Fi Discovery MulticastLock

- `Lan.Discovery.start()` প্রথমে Wi-Fi চালু আছে কি না (`wifi.isWifiEnabled || localAddresses().isNotEmpty()` — hotspot host-এর ক্ষেত্রেও কাজ করে) পরীক্ষা করে, তারপর `acquireMulticastLockSafely()` (`setReferenceCounted(false)`)।
- `stop()` → `releaseMulticastLockSafely()`; `isHeld` চেক করা হয় এবং exception গিলে ফেলা হয়, তাই double-release crash হয় না।
- ViewModel discovery screen ছাড়লে, `leave()` ও `onCleared()`-এ `stop()` কল করে → lock leak হয় না।

## ৩. BUG-06 — Sequential NSD Resolution

- `onServiceFound` সরাসরি `resolveService` কল করে না; service একটি `Channel`-এ যায়, একটি মাত্র coroutine একটার পর একটা resolve করে (Android-এর "one resolve at a time" সীমাবদ্ধতা মেনে)।
- প্রতিটি resolve: `NSD_RESOLVE_TIMEOUT_MS = 4000`; `FAILURE_ALREADY_ACTIVE` হলে ছোট backoff দিয়ে retry; timeout/failure হলে পরের service-এ চলে যায়।
- `stop()` হলে channel ও coroutine cancel হয়; `onServiceLost` → UI list থেকে host সরানো হয় (`serviceName` দিয়ে de-dup)।

## ৪. BUG-11 — Bluetooth Discovery

- **Android 12+ (API 31+):** `BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT` (+ host হলে `BLUETOOTH_ADVERTISE`) — denial হলে `bt_perm_android12_needed` দেখায়।
- **Android 6–11:** `ACCESS_FINE_LOCATION`; denial হলে `bt_perm_location_needed`। Location Services বন্ধ থাকলে `Bt.requiresLocationToggleForScan()` + `isLocationServicesEnabled()` → **বাংলা সতর্ক কার্ড** ও "Location সেটিংস খুলুন" বোতাম (`Settings.ACTION_LOCATION_SOURCE_SETTINGS`)।
- Bluetooth বন্ধ থাকলে বা enable dialog বাতিল করলে → `bt_turned_off_hint`।
- `Scanner.start()` এখন `ScanStatus` রিটার্ন করে; ব্যর্থ হলে কারণসহ `bt_scan_failed`। Scan চলাকালে indicator দেখায়।
- BT pairing আগের মতোই **PIN-free** (insecure RFCOMM)। Room PIN শুধু Wi-Fi-তে।

## ৫. Link Protocol Security

- `readBoundedUtf8Line`: প্রতি লাইনে সর্বোচ্চ **16 384 byte** (`MAX_LINE_BYTES`)। সীমা ছাড়ালে `REASON_OVERSIZED` দিয়ে socket বন্ধ হয়, buffer আর বাড়ে না।
- Malformed JSON: একটানা `MAX_CONSECUTIVE_MALFORMED = 3`টি হলে `REASON_MALFORMED` দিয়ে বন্ধ; মাঝে একটি valid message এলে counter reset হয়।
- Socket read timeout `SOCKET_READ_TIMEOUT_MS = 28 000` → `REASON_TIMEOUT`।
- `ProtocolValidator`:
  - `isAllowedFromClient` / `isAllowedFromHost` — উল্টো দিক থেকে আসা message (যেমন client-এর পাঠানো `State`) বাদ দেয়।
  - `isValidMoveChoice` — seat/token index সীমার মধ্যে কি না দেখে।
  - `isValidLobbySeats` — seat সংখ্যা ও রঙ ডুপ্লিকেট কি না দেখে।
  - `sanitizeName` / `sanitizeChat` — নাম 24, chat 80 ও emoji 12 অক্ষরে সীমিত; chat-এর seat host নিজে বসায় (spoofing বন্ধ)।
- Host সবসময় নিজের registry থেকে client-এর seat নির্ধারণ করে; client-এর দাবি করা seat/player ID বিশ্বাস করে না।

## ৬. Room PIN (Wi-Fi)

- Host lobby খোলার সময় `RoomSecurity.generatePin()` (`SecureRandom`, 4 digit) তৈরি করে; Lobby-তে PIN badge দেখায়।
- Join screen-এ `NumberPassword` field আছে; ৪ digit না দিলে Join বোতাম disabled থাকে।
- `RoomSecurity.verifyPin` constant-time তুলনা করে। ভুল PIN দিলে `Reject(BAD_PIN)` যায়।
- `Hello.toString()` PIN ও token mask করে → log-এ কখনো PIN বা token যায় না।

## ৭. Host-only Kick

- Lobby ও in-game "Players" dialog-এ connected player list দেখায় (Online / সাময়িক Offline)। শুধু Host Kick বোতাম দেখে।
- `kickPlayer()` → `HostSessionRegistry.kickClient()`: token revoke করে, client-কে `Kicked(reason)` পাঠায় এবং link বন্ধ করে।
- **Lobby-তে** kick করলে seat খালি হয়।
- **Mid-game-এ** kick করলে seat ও team অক্ষত থাকে, সেই seat AI চালায়। ফলে 2v2 team কাঠামো ভাঙে না।
- Kicked client-এর পুরোনো token দিয়ে reconnect করতে গেলে `Reject(KICKED)` পায়।

## ৮. Ping / Pong Keepalive

| অবস্থা | Ping interval | Timeout |
|---|---|---|
| Foreground | 10 s | 28 s |
| Background | 20 s | 45 s |

- Link নিজে থেকেই `Pong` দেয়; যেকোনো incoming message `lastSeenMs` আপডেট করে।
- Timeout হলে link বন্ধ হয় এবং reconnection flow শুরু হয়।

## ৯. Mid-game Reconnection

- `Welcome`-এ host একটি `reconnectToken` (UUID) দেয়; client সেটি `ReconnectTarget` হিসেবে মনে রাখে।
- Connection ছিন্ন হলে Home এবং WifiJoin screen-এ **"খেলায় ফিরে যান"** banner দেখায় (`reconnectToMatch()`)।
- Host disconnected seat-কে `RECONNECT_AI_GRACE_MS = 3500` ms অপেক্ষা দেয়, তারপর AI চালায়। Reconnect হলে মানুষ আবার নিয়ন্ত্রণ নেয়।
- Token মিললে একই seat ফেরত পায়। Token হারিয়ে গেলে offline seat-এর নাম মিলিয়ে fallback করা হয়।
- একই client-এর পুরোনো stale link বন্ধ করা হয় (`closeStaleLinksForClient`) → duplicate player বা duplicate turn হয় না।
- পুনরায় যোগ দিলে পূর্ণ `State` পাঠানো হয় (dice, turn, token অবস্থান)।
- যেসব ক্ষেত্রে reconnect সম্ভব নয়, সেখানে পরিষ্কার বার্তা দেখায়:
  - খেলা শেষ হয়ে গেলে → `GAME_ENDED`
  - token অবৈধ হলে → `RECONNECT_FAILED`
  - kick করা হলে → `KICKED`
  - Host নিজে চলে গেলে (`Bye`) → reconnect banner দেখানো হয় না।

---

## ১০. Test ফলাফল

```
com.ludu.game.engine.GameEngineTest       tests=21 failures=0 errors=0
com.ludu.game.net.NetworkHardeningTest    tests=6  failures=0 errors=0
BUILD SUCCESSFUL
```

নতুন test (`NetworkHardeningTest`):
1. `roomPinGenerationConstantTimeVerifyAndLogMasking`
2. `boundedLineReaderRejectsFramesOver16KBAndClosesFakeSocketSafely` (piped fake socket)
3. `malformedJsonFramesTolerateTransientGlitchThenCloseOnFlood`
4. `protocolValidatorRejectsSpoofedDirectionsAndCorruptedStates`
5. `hostSessionRegistryEnforcesPinLobbySwapAndKickRevocation`
6. `loopbackTcpPingPongAndMidGameReconnectionSynchronizesExactSeatAndState` (real loopback TCP)

---

## ১১. দুই ডিভাইসে Physical Test Checklist

> A = Host, B = Client। প্রতিটি ধাপে নিশ্চিত করুন যে কোনো crash বা ANR নেই।

1. **একই Router-এ Wi-Fi:** A-তে Wi-Fi Host খুলুন → PIN দেখুন। B-তে Wi-Fi Join করুন → host কয়েক সেকেন্ডে তালিকায় আসবে → সঠিক PIN দিয়ে join করুন। Lobby-তে B দেখাবে কি না দেখুন।
2. **Phone Hotspot:** A-তে hotspot চালু করে host হোন, B সেই hotspot-এ যুক্ত হোক। Discovery না এলে gateway/manual IP দিয়ে join করুন।
3. **ভুল PIN:** B ভুল PIN দিলে "ভুল PIN" বার্তা দেখাবে এবং lobby-তে ঢুকবে না।
4. **একাধিক Host:** দুটি host একসাথে চালালে দুটোই তালিকায় আসবে (BUG-06)।
5. **Lobby Seat Swap (2v2):** Host seat swap করলে B-এর রঙ ও team সঠিকভাবে আপডেট হবে।
6. **Lobby-তে Kick:** A → B-কে Kick করুন। B "Host আপনাকে বের করে দিয়েছে" দেখবে, seat খালি হবে।
7. **Mid-game Kick:** খেলার মধ্যে Kick করুন। B-এর seat AI নেবে, team অপরিবর্তিত থাকবে, B reconnect করতে পারবে না।
8. **Wi-Fi Toggle Reconnect:** খেলার মধ্যে B-এর Wi-Fi ১০ সেকেন্ড বন্ধ করে আবার চালু করুন। Home/Join-এ banner দেখাবে → "ফিরে যান" চাপুন। একই seat, dice ও turn ফিরবে; duplicate player হবে না।
9. **Background/Foreground:** B-কে home button দিয়ে ~30 s background-এ রাখুন, তারপর ফিরে আসুন। Connection টিকে থাকবে (20 s/45 s cadence)।
10. **Bluetooth, Android 12+:** Nearby devices permission চাইবে। Deny করলে বাংলা বার্তা দেখাবে। Allow করলে PIN ছাড়াই pair ও connect হবে।
11. **Bluetooth, Android 6–11 এবং Location বন্ধ:** Location সতর্ক কার্ড ও "সেটিংস খুলুন" বোতাম দেখাবে। Location চালু করে scan করলে device পাওয়া যাবে।
12. **Bluetooth বন্ধ:** Enable dialog বাতিল করলে "Bluetooth চালু করুন" নির্দেশনা দেখাবে।
13. **Host Leave:** A খেলা ছেড়ে দিলে B-তে "Host চলে গেছে" বার্তা দেখাবে, reconnect banner দেখাবে না।
14. **Game Over-এর পরে reconnect:** খেলা শেষ হলে reconnect চেষ্টা করলে `GAME_ENDED` বার্তা দেখাবে।

---

## ১২. সংরক্ষিত নিয়ম ও ফিচার

- Bangla 2v2 নিয়ম অপরিবর্তিত:
  - Team: RED + YELLOW বনাম GREEN + BLUE।
  - Partner-এর গুটি চালানো যায়।
  - Teammate একে অপরকে কাটে না।
  - Team-এর ৮টি গুটি ঘরে উঠলে জয়।
  - Lobby seat swap।
- Pass & Play, AI, Undo (BUG-04), capture animation (BUG-03), SoundPool, Phase 2-এর `drawWithCache` / `BoxWithConstraints` / timer — কোনোটিতে হাত দেওয়া হয়নি। পুরোনো ২১টি engine test সবই পাস করেছে।

## ১৩. Phase 4+-এর জন্য রেখে দেওয়া

- Wi-Fi traffic-এ TLS বা encryption (বর্তমানে PIN দিয়ে access control আছে, কিন্তু plaintext JSON)।
- Process kill হলে reconnect token টেকে না (এখন শুধু memory-তে থাকে)। DataStore-এ রাখা যেতে পারে।
- Host migration (host চলে গেলে অন্য কাউকে host বানানো)।
- Wi-Fi Direct / BLE-ভিত্তিক discovery।
- Instrumented (on-device) network test।
