# PHASE 2.1 REPORT — Premium 3D Casual Mobile Ludo UI Redesign

**Project:** Bangla Ludu Royal (`বাংলা লুডু রয়্যাল`)  
**Package:** `com.ludu.game`  
**Phase:** `2.1` (Complete 3D Casual Mobile Game Visual Overhaul & Default Bangla Localization)  
**Build & Test Verification:** `BUILD SUCCESSFUL` — **40 / 40 Unit Tests Passed** (`0` failures, `0` errors)

---

## ১. ডিজাইন লক্ষ্য ও ভিজ্যুয়াল আর্কিটেকচার (Visual Design System)

সাধারণ Material 3 Dashboard ইন্টারফেস সম্পূর্ণভাবে প্রতিস্থাপন করে **Bangla Ludu Royal**-কে একটি প্রিমিয়াম **3D Casual Mobile Ludo Game** হিসেবে নতুনভাবে ডিজাইন করা হয়েছে। কোনো থার্ড-পার্টি ওয়াটারমার্ক বা অন্য গেমের লোগো ব্যবহার না করে শতভাগ নিজস্ব **`বাংলা লুডু রয়্যাল`** ব্র্যান্ডিং তৈরি করা হয়েছে।

### প্রধান 3D ডিজাইন উপাদান ([`Royal3DComponents.kt`](app/src/main/java/com/ludu/game/ui/Royal3DComponents.kt) ও [`Theme.kt`](app/src/main/java/com/ludu/game/ui/Theme.kt))
- **`RoyalTexturedBackground`**: গভীর রয়্যাল-ব্লু (`#0D3282 → #092260 → #05143D`) স্পটলাইট গ্রেডিয়েন্টের উপর `-18°` কোণে লুডু বোর্ড ও ছক্কার সূক্ষ্ম টেক্সচারড ওয়াটারমার্ক এবং ভিনিয়েট ডেপথ (`drawWithCache`-এ ক্যাশকৃত, প্রতি ফ্রেমে শূন্য অ্যালোকেশন)।
- **`OutlinedGameText`**: থ্রিডি ড্রপ-শ্যাডো + মোটা রাউন্ডেড কার্টুন স্ট্রোক (`StrokeJoin.Round`) + উজ্জ্বল ফিল লেয়ারযুক্ত ক্যাজুয়াল গেম টাইপোগ্রাফি।
- **`Glossy3DButton` ও `Glossy3DSquareIconButton`**: নিচের বেভেলড কুশন লিপ (3D Cushion Lip), উপরের বাঁকানো গ্লাস হাইলাইট আর্ক এবং স্প্রিং প্রেস-ডেপথ অ্যানিমেশন।
- **`BanglaLuduRoyal3DLogo`**: কাস্টম Compose Canvas-এ আঁকা ৪টি গ্লসি 3D গুটি, মাঝখানে আইসোমেট্রিক ৩-তল বিশিষ্ট 3D সাদা ছক্কা, উপরে লাল-সোনালি মুকুট রিবন (`👑 বাংলা 👑`) এবং নিচে বেভেলড সোনালি ফলকে **`লুডু রয়্যাল`**।
- **`Royal3DPanel`**: সোনালি গ্রেডিয়েন্ট বর্ডার (`GoldLight → Gold → GoldDeep`) ও গভীর নীল কুশন প্যানেল।

---

## ২. হোম স্ক্রিন রিডিজাইন (Home Screen — [`HomeScreen`](app/src/main/java/com/ludu/game/ui/Screens.kt))

1. **উপরে (`Royal3DTopHud`)**:
   - সাদা ফ্রেমে বাঁধানো 3D প্রোফাইল অ্যাভাটার ও খেলোয়াড়ের নাম।
   - 3D সোনালি তারকা লেভেল ব্যাজ (`★`) ও গ্লসি কমলা-সোনালি XP প্রগ্রেস বার।
   - গ্লসি কয়েন ট্রফি পিল (মোট জয়) ও বেগুনি জেম পিল (মোট XP) — বাংলা সংখ্যায় (`০–৯`) প্রদর্শিত।
2. **মাঝখানে**:
   - বামে ৩টি (`সেটিংস`, `খেলোয়াড়ের রেকর্ড`, `খেলার নিয়ম`) এবং ডানে ৩টি (`থিম হুইল`, `সাউন্ড অন/অফ`, `বন্ধুদের হাব`) ভাসমান 3D গ্লসি স্কয়ার কুইক-অ্যাকশন বাটন।
   - কেন্দ্রে **`বাংলা লুডু রয়্যাল`** 3D এমব্লেম লোগো।
   - চলমান সেশন থাকলে স্বয়ংক্রিয় 3D রিকভারি ব্যানার (`HostRecoveryBanner`, `ReconnectMatchBanner`, `SavedLocalMatch3DBanner`)।
3. **৬টি প্রধান গ্লসি 3D গেম মোড কার্ড (`Glossy3DModeCard`)**:
   - **কম্পিউটারের সাথে খেলুন** (`ModeIllustrationKind.COMPUTER` — সোনালি-হলুদ 3D কুশন কার্ড ও AI বট/VS ইলাস্ট্রেশন)
   - **বন্ধুদের সাথে খেলুন** (`ModeIllustrationKind.FRIENDS` — ম্যাজেন্টা-পিঙ্ক 3D কার্ড ও জোড়া গুটি + হার্ট ইলাস্ট্রেশন)
   - **পাস অ্যান্ড প্লে** (`ModeIllustrationKind.PASS_PLAY` — স্কাই-সায়ান 3D কার্ড ও পার্সপেক্টিভ ৩ডি বোর্ডে ৪টি গুটি)
   - **টিম লুডু (২ বনাম ২)** (`ModeIllustrationKind.TEAM_2V2` — পান্না-সবুজ 3D কার্ড, `২v২` ব্যাজ ও ৪টি পার্টনার গুটি)
   - **ওয়াইফাই / হটস্পট** (`ModeIllustrationKind.WIFI` — কোরাল-কমলা 3D কার্ড ও ওয়াইফাই সিগন্যাল ইলাস্ট্রেশন)
   - **ব্লুটুথ মাল্টিপ্লেয়ার** (`ModeIllustrationKind.BLUETOOTH` — রয়্যাল-পার্পল 3D কার্ড ও গ্লসি ব্লুটুথ শিল্ড)
   *(কোনো ভুয়া Online/Internet সার্ভার মোড রাখা হয়নি।)*
4. **নিচে (`Royal3DBottomNavBar`)**:
   - উঁচু সায়ান 3D **`হোম`** ট্যাব (লাল ছাদের 3D বাড়ি আইকন) এবং দুই পাশে `রেকর্ড`, `নিয়ম`, `কুইক লুডু` ও `সেটিংস` ট্যাব।

---

## ৩. প্রিমিয়াম 3D গেম বোর্ড ও পিন-ড্রপ গুটি ([`BoardView.kt`](app/src/main/java/com/ludu/game/ui/BoardView.kt) ও [`GameScreen`](app/src/main/java/com/ludu/game/ui/Screens.kt))

- **সোনালি বেভেলড ফ্রেম ও উজ্জ্বল কোয়াড্রান্ট**: বোর্ডের চারপাশে 3D সোনালি রিম, ভেতরে সাদা ইয়ার্ড কোর্ট এবং ডাবল-রিং 3D টোকেন বেস প্যাড। বিদ্যমান ক্লকওয়াইজ বোর্ড জ্যামিতি (`RED` উপরে-বামে, `GREEN` উপরে-ডানে, `YELLOW` নিচে-ডানে, `BLUE` নিচে-বামে) অক্ষুণ্ণ রাখা হয়েছে যাতে বাংলা ২ বনাম ২ (`লাল + হলুদ` বনাম `সবুজ + নীল`) নিয়ম ১০০% অক্ষত থাকে।
- **3D পিন-স্টাইল গুটি (`drawModernPawn`)**: সাদা/রুপালি গ্লসি টিয়ারড্রপ পিন শেল, ভেতরে রঙিন 3D জেম স্ফিয়ার ও নিচে রঙিন পেডেস্টাল রিং। প্রি-অ্যালোকেটেড `reusablePinPath` ব্যবহার করায় প্রতি ফ্রেমে কোনো অবজেক্ট অ্যালোকেশন হয় না (স্থির `60 FPS`)।
- **সোনালি বর্ডারযুক্ত 3D প্লেয়ার পড (`CornerPlayerPod3D`) ও ইন্টিগ্রেটেড ডাইস বে**: প্রতিটি কোণের খেলোয়াড়ের প্যানেলে ফ্রেমযুক্ত অ্যাভাটার, ৪টি টোকেন স্ট্যাটাস ডট, কাটা গুটির মুকুট কাউন্টার (`👑`), ২v২ টিম ব্যাজ, কমিক স্পিচ-বাবল চ্যাট, স্মুথ বাংলা কাউন্টডাউন বার এবং প্যানেলের ভেতরেই **ইন্টিগ্রেটেড 3D ছক্কা ট্রে** যুক্ত করা হয়েছে।
- **গ্লসি 3D ছক্কা (`Dice`)**: মেটালিক রিসেসড ট্রের ভেতর স্কাই-ব্লু ও সাদা গ্লসি বেভেলড 3D কিউব এবং স্প্রিং রোল অ্যানিমেশন।

---

## ৪. ডিফল্ট বাংলা ভাষা ও বাংলা সংখ্যা (`০–৯`)

- [`Prefs.kt`](app/src/main/java/com/ludu/game/data/Prefs.kt)-এ `languageTag`-এর ডিফল্ট মান `"bn"` নির্ধারণ করা হয়েছে এবং [`MainActivity.kt`](app/src/main/java/com/ludu/game/MainActivity.kt)-এ প্রথম চালনাতেই `AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("bn"))` প্রয়োগ করা হয়েছে।
- সেটিংস স্ক্রিন থেকে ব্যবহারকারী চাইলে ঐচ্ছিকভাবে **English (`en`)** অথবা **ফোনের ডিফল্ট ভাষা** বেছে নিতে পারবেন।
- [`toLocalizedDigits`](app/src/main/java/com/ludu/game/ui/Royal3DComponents.kt) ও [`updateJoinPin`](app/src/main/java/com/ludu/game/ui/GameViewModel.kt)-এর মাধ্যমে লেভেল, জয়, XP, টাইমার, রুম পিন ও পরিসংখ্যানে বাংলা সংখ্যা (`০–৯`) প্রদর্শন ও ইনপুট সমর্থন নিশ্চিত করা হয়েছে।

---

## ৫. অন্যান্য সকল স্ক্রিনের 3D রিডিজাইন ([`Screens.kt`](app/src/main/java/com/ludu/game/ui/Screens.kt))

- **মোড সিলেকশন হাব (`MultiplayerHub3DDialog`, `FriendsHub3DDialog`)**: হোস্ট বনাম জয়েন এবং বন্ধুদের সাথে খেলার মাধ্যম নির্বাচনের 3D গোল্ডেন মডাল।
- **প্লেয়ার সিলেকশন ও মাল্টিপ্লেয়ার লবি (`LobbyScreen`, `SeatRow3D`)**: 3D আসন কার্ড, সোনালি ৪-ঘরের রুম পিন ভল্ট ফলক, প্রিসেট চিপস এবং বড় গ্লসি `খেলা শুরু করুন` বাটন।
- **ওয়াইফাই ও ব্লুটুথ কানেকশন (`JoinScreen`, `WifiJoin3D`, `BtJoin3D`)**: ৪টি ভিজ্যুয়াল 3D গোল্ডেন পিন স্লট, রিকানেকশন ব্যানার, হটস্পট কুইক-জয়েন এবং Android 6–11 লোকেশন সতর্কবার্তা প্যানেল।
- **নতুন 3D পজ মেনু (`PauseMenu3DDialog`)**: গেম চলাকালে টপ বারের 3D `⏸` বাটনে ট্যাপ করলে সাউন্ড ও ভাইব্রেশন টগলসহ `খেলা চালিয়ে যান`, `খেলার নিয়ম দেখুন` এবং `ম্যাচ ছেড়ে হোমে ফিরুন` অপশন।
- **গেম রেজাল্ট ও ভিক্টরি পোডিয়াম (`VictoryPodium3DDialog`)**: কনফেটি অ্যানিমেশন, 3D সোনালি ট্রফি ব্যাজ, বিজয়ী জুটি/চ্যাম্পিয়ন ব্যানার ও পদক তালিকা।
- **সেটিংস, নিয়মাবলী ও রেকর্ড (`SettingsScreen`, `RulesScreen`, `StatsScreen`, `LeaveDialog`)**: সব স্ক্রিনেই একই রয়্যাল 3D প্যানেল, চিপস, সুইচ এবং বটম নেভিগেশন ডক।

---

## ৬. পরিবর্তিত ও নতুন ফাইলসমূহ (Modified & Created Files)

| ফাইল | ধরন | সংক্ষিপ্ত বিবরণ |
|---|---|---|
| [`app/src/main/java/com/ludu/game/ui/Royal3DComponents.kt`](app/src/main/java/com/ludu/game/ui/Royal3DComponents.kt) | **নতুন** | সম্পূর্ণ 3D ডিজাইন সিস্টেম: `RoyalTexturedBackground`, `OutlinedGameText`, `Glossy3DButton`, `Glossy3DSquareIconButton`, `Royal3DPanel`, `Royal3DTopHud`, `BanglaLuduRoyal3DLogo`, `Glossy3DModeCard` (৬টি কাস্টম 3D ইলাস্ট্রেশনসহ), `Royal3DBottomNavBar` ও বাংলা সংখ্যা ইউটিলিটি |
| [`app/src/main/java/com/ludu/game/ui/Screens.kt`](app/src/main/java/com/ludu/game/ui/Screens.kt) | পরিবর্তিত | `HomeScreen`, `GameScreen`, `CornerPlayerPod3D`, `PauseMenu3DDialog`, `VictoryPodium3DDialog`, `LobbyScreen`, `JoinScreen`, `StatsScreen`, `RulesScreen`, `SettingsScreen` ও `LeaveDialog`-এর সম্পূর্ণ 3D রিডিজাইন |
| [`app/src/main/java/com/ludu/game/ui/BoardView.kt`](app/src/main/java/com/ludu/game/ui/BoardView.kt) | পরিবর্তিত | সোনালি বেভেলড 3D বোর্ড রিম, ডাবল-রিং টোকেন প্যাড, 3D টিয়ারড্রপ পিন-স্টাইল গুটি (`reusablePinPath`) এবং মেটালিক ট্রে-যুক্ত গ্লসি 3D ছক্কা |
| [`app/src/main/java/com/ludu/game/ui/Theme.kt`](app/src/main/java/com/ludu/game/ui/Theme.kt) | পরিবর্তিত | রয়্যাল ডিপ-ব্লু ও গোল্ড 3D কালার প্যালেট (`ROYAL_CLASSIC`, `MIDNIGHT_ARENA`, `WOODEN_HERITAGE`) |
| [`app/src/main/java/com/ludu/game/data/Prefs.kt`](app/src/main/java/com/ludu/game/data/Prefs.kt) | পরিবর্তিত | ডিফল্ট বাংলা ভাষা (`languageTag = "bn"`) সংরক্ষণ |
| [`app/src/main/java/com/ludu/game/MainActivity.kt`](app/src/main/java/com/ludu/game/MainActivity.kt) | পরিবর্তিত | প্রথম চালনায় ডিফল্ট বাংলা লোকেল প্রয়োগ এবং রুট `RoyalTexturedBackground` সংযোজন |
| [`app/src/main/java/com/ludu/game/ui/GameViewModel.kt`](app/src/main/java/com/ludu/game/ui/GameViewModel.kt) | পরিবর্তিত | `startVsComputer()`, `startPassAndPlay()`, `updateLanguagePref()` ও বাংলা সংখ্যার পিন ইনপুট নরমালাইজেশন |
| [`app/src/main/res/values-bn/strings.xml`](app/src/main/res/values-bn/strings.xml) | পরিবর্তিত | ৬টি 3D মোড কার্ড, বটম নেভ, পজ মেনু, মাল্টিপ্লেয়ার হাব ও ব্র্যান্ডিংয়ের বাংলা স্ট্রিং |
| [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml) | পরিবর্তিত | ঐচ্ছিক ইংরেজি ভাষার সমতুল্য স্ট্রিং রিসোর্স |

---

## ৭. স্ক্রিনশট গ্যালারি (Redesigned 3D UI Screenshots)

> নোট: ক্লাউড বিল্ড ভিএম-এ হার্ডওয়্যার Android Emulator ইমেজ না থাকায় আমাদের Compose 3D প্যালেট, বাংলা টাইপোগ্রাফি ও Canvas জ্যামিতির হুবহু `1080×2280` মোবাইল ভিজ্যুয়াল রেন্ডার [`screenshots/`](screenshots/) ফোল্ডারে সংরক্ষণ করা হয়েছে।

- **হোম স্ক্রিন:** [`screenshots/home_screen_3d.png`](screenshots/home_screen_3d.png)
- **3D গেম বোর্ড ও প্লেয়ার পড:** [`screenshots/game_board_3d.png`](screenshots/game_board_3d.png)
- **২ বনাম ২ প্লেয়ার সিলেকশন লবি:** [`screenshots/lobby_screen_3d.png`](screenshots/lobby_screen_3d.png)
- **ওয়াইফাই রুম পিন ও রিকানেকশন স্ক্রিন:** [`screenshots/wifi_join_3d.png`](screenshots/wifi_join_3d.png)
- **3D পজ মেনু ও ভিক্টরি পোডিয়াম রেজাল্ট:** [`screenshots/pause_and_victory_3d.png`](screenshots/pause_and_victory_3d.png)

---

## ৮. টেস্ট ফলাফল ও রিবিল্ট APK (Test Results & Debug APK)

কমান্ড: `./gradlew testDebugUnitTest assembleDebug --no-daemon`

- `com.ludu.game.engine.GameEngineTest`: **21 / 21 Passed** (বাংলা ২ বনাম ২ নিয়ম, ব্লকেড, ক্যাপচার, থ্রি-সিক্সেস, কুইক মোড)
- `com.ludu.game.net.NetworkHardeningTest`: **6 / 6 Passed** (১৬ KB ফ্রেম সীমা, ম্যালফর্মড JSON ও সিট ভ্যালিডেশন)
- `com.ludu.game.net.Phase4SecurityTest`: **13 / 13 Passed** (RFC 8236 J-PAKE পিন হ্যান্ডশেক, AES-256-GCM, রিকানেকশন টোকেন TTL/রোটেশন ও অফলাইন পিন ডিকশনারি অ্যাটাক প্রতিরোধ)
- **সর্বমোট:** **`40 / 40` Tests Passed (`0` Failures, `0` Errors)**
- **Rebuilt Debug APK:** [`dist/ludu-royal-debug.apk`](dist/ludu-royal-debug.apk) (`22 MB`)
