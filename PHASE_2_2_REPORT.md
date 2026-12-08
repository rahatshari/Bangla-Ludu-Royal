# PHASE 2.2 REPORT — Game Mode Simplification, Duplicate Removal & Per-Court Dice Controls

**Project:** Bangla Ludu Royal (`বাংলা লুডু রয়্যাল`)  
**Package:** `com.ludu.game`  
**Phase:** `2.2` (One-Option-One-Job UX Cleanup & Per-Court 3D Dice Roll Controls)  
**Build & Test Verification:** `BUILD SUCCESSFUL` — **40 / 40 Unit Tests Passed** (`0` failures, `0` errors)

---

## ১. এক অপশনের এক কাজ — সকল ডুপ্লিকেট বা রিপিটেড অপশন দূরীকরণ

- **হোম স্ক্রিন থেকে রিপিটেড বাটন অপসারণ ([`HomeScreen`](app/src/main/java/com/ludu/game/ui/Screens.kt)):**
  - লোগোর দুই পাশের ভাসমান ৬টি রিপিটেড কুইক বাটন (`সেটিংস`, `রেকর্ড`, `নিয়ম`, `বন্ধুদের পপআপ` ইত্যাদি) সম্পূর্ণ সরিয়ে ফেলা হয়েছে।
  - উপরের প্লেয়ার HUD ([`Royal3DTopHud`](app/src/main/java/com/ludu/game/ui/Royal3DComponents.kt))-কে বিশুদ্ধ তথ্য প্রদর্শক রাখা হয়েছে যাতে এটি নিচের `রেকর্ড` ট্যাবের কাজ ডুপ্লিকেট না করে।
  - নিচের নেভিগেশন বারে ([`Royal3DBottomNavBar`](app/src/main/java/com/ludu/game/ui/Royal3DComponents.kt)) থাকা রিপিটেড `কুইক লুডু` ট্যাব সরিয়ে শুধুমাত্র **৪টি স্বতন্ত্র নেভিগেশন ট্যাব** (`হোম`, `রেকর্ড`, `নিয়ম`, `সেটিংস`) রাখা হয়েছে।
  - `"বন্ধুদের সাথে খেলুন"` নামের রিপিটেড পপআপ কার্ডটি বাদ দেওয়া হয়েছে, কারণ সেটির ভেতরে থাকা পাস অ্যান্ড প্লে, টিম লুডু, ওয়াইফাই ও ব্লুটুথের জন্য আলাদা কার্ড হোম স্ক্রিনেই রয়েছে।
  - লবি স্ক্রিন ও গেম টপ বার থেকেও রিপিটেড `নিয়ম`, `সাউন্ড` ও `থিম` বাটন সরিয়ে প্রতিটি অপশনকে একটিমাত্র নির্দিষ্ট স্থানে রাখা হয়েছে।

---

## ২. ৫টি স্বতন্ত্র ও পরিষ্কার গেম মোড ([`LobbyFlavor`](app/src/main/java/com/ludu/game/ui/GameViewModel.kt))

[`GameViewModel.kt`](app/src/main/java/com/ludu/game/ui/GameViewModel.kt)-এ `LobbyFlavor` যুক্ত করে প্রতিটি মোডের আচরণ সম্পূর্ণ আলাদা করা হয়েছে:

1. **কম্পিউটারের সাথে খেলুন (`LobbyFlavor.VS_COMPUTER`):**
   - **শুধুমাত্র এই মোডেই** প্রতিপক্ষ হিসেবে কম্পিউটার (`SeatType.AI`) থাকবে।
   - লবিতে ১-ট্যাপে `২ জন`, `৩ জন`, `৪ জন` অথবা `২ বনাম ২ (AI জুটি)` বেছে সরাসরি খেলা শুরু করা যায়।
2. **পাস অ্যান্ড প্লে (`LobbyFlavor.PASS_AND_PLAY`):**
   - শুধুমাত্র মানুষ খেলোয়াড়রা (`২ জন`, `৩ জন` বা `৪ জন` — `SeatType.LOCAL`) একই ফোনে পালাক্রমে খেলবে।
   - এখানে কোনো কম্পিউটার (`AI`), ওয়াইফাই বা ব্লুটুথ অপশন নেই।
3. **টিম লুডু — ২ বনাম ২ (`LobbyFlavor.TEAM_2V2`):**
   - হোম স্ক্রিনে বড় ফিচার্ড 3D কার্ড হিসেবে প্রদর্শিত।
   - সরাসরি ৪ জন মানুষ খেলোয়াড়ের দলগত জুটি মোড (`লাল + হলুদ` বনাম `সবুজ + নীল`) — এখানে কোনো কম্পিউটার বা ওয়াইফাই/ব্লুটুথ অপশন নেই।
4. **ওয়াইফাই / হটস্পট (`LobbyFlavor.MULTIPLAYER` — `WIFI`):**
   - শুধুমাত্র ওয়াইফাই বা মোবাইল হটস্পটে রুম হোস্ট ও জয়েন করার জন্য নির্ধারিত (কোনো কম্পিউটার বট নেই)।
5. **ব্লুটুথ মাল্টিপ্লেয়ার (`LobbyFlavor.MULTIPLAYER` — `BLUETOOTH`):**
   - শুধুমাত্র ব্লুটুথে রুম হোস্ট ও জয়েন করার জন্য নির্ধারিত।

---

## ৩. নিচের কমন ছক্কা বার বাদ দিয়ে প্রতিটি কোটের সামনে নিজস্ব 3D ছক্কা চালার ব্যবস্থা ([`CourtDicePod3D`](app/src/main/java/com/ludu/game/ui/Screens.kt))

- গেম স্ক্রিনের নিচে থাকা একক কমন ডাইস কন্ট্রোল ডক (`GameControlDock3D`) **সম্পূর্ণভাবে বাদ দেওয়া হয়েছে**।
- লুডু বোর্ডের ৪টি কোটের ঠিক সামনে/পাশে সেই কোটের নিজস্ব 3D ছক্কা চালার বক্স (`CourtDicePod3D`) বসানো হয়েছে:
  - **লাল কোট (উপরে-বামে):** বাম প্রোফাইল ও ডানে লাল কোটের নিজস্ব 3D ছক্কা।
  - **সবুজ কোট (উপরে-ডানে):** বামে সবুজ কোটের নিজস্ব 3D ছক্কা ও ডানে প্রোফাইল।
  - **নীল কোট (নিচে-বামে):** বাম প্রোফাইল ও ডানে নীল কোটের নিজস্ব 3D ছক্কা।
  - **হলুদ কোট (নিচে-ডানে):** বামে হলুদ কোটের নিজস্ব 3D ছক্কা ও ডানে প্রোফাইল।
- যে কোটের খেলোয়াড়ের পালা (`isCurrent == true`), **শুধুমাত্র সেই কোটের সামনের ছক্কাটি** উজ্জ্বলভাবে সক্রিয় ও গ্লোয়িং হয় (`"ছক্কা চালুন! 🎲"`) এবং সেখানে ট্যাপ করেই ছক্কা চালতে হয়। অন্য ৩টি কোটের ছক্কা তখন অপেক্ষমাণ (`অপেক্ষায়`, `alpha = 0.42f`) অবস্থায় নিজ নিজ কোটের সর্বশেষ দান দেখায়।
- নিচের বড় বার সরে যাওয়ায় মাঝখানের 3D লুডু বোর্ডটি স্ক্রিনে আরও বড় ও স্পষ্টভাবে প্রদর্শিত হচ্ছে।

---

## ৪. পরিবর্তিত ফাইল ও যাচাইকরণ

- **পরিবর্তিত ফাইলসমূহ:**
  - [`app/src/main/java/com/ludu/game/ui/GameViewModel.kt`](app/src/main/java/com/ludu/game/ui/GameViewModel.kt)
  - [`app/src/main/java/com/ludu/game/ui/Royal3DComponents.kt`](app/src/main/java/com/ludu/game/ui/Royal3DComponents.kt)
  - [`app/src/main/java/com/ludu/game/ui/Screens.kt`](app/src/main/java/com/ludu/game/ui/Screens.kt)
  - [`app/src/main/res/values-bn/strings.xml`](app/src/main/res/values-bn/strings.xml)
  - [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml)
- **ইউনিট টেস্ট ফলাফল:** **`40 / 40` Passed** (`GameEngineTest`: 21, `NetworkHardeningTest`: 6, `Phase4SecurityTest`: 13)
- **নতুন স্ক্রিনশট:** [`screenshots/home_screen_3d.png`](screenshots/home_screen_3d.png), [`screenshots/game_board_3d.png`](screenshots/game_board_3d.png), [`screenshots/lobby_pass_play_3d.png`](screenshots/lobby_pass_play_3d.png), [`screenshots/lobby_vs_computer_3d.png`](screenshots/lobby_vs_computer_3d.png)
- **রিবিল্ট Debug APK:** [`dist/ludu-royal-debug.apk`](dist/ludu-royal-debug.apk) (`22 MB`)
