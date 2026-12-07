# PHASE 4 REPORT — Security, Persistent Reconnection & Reliability

**Project:** Bangla Ludu Royal (`com.ludu.game`)  
**Protocol Version:** `PROTOCOL_VERSION = 5`  
**Build Status:** `./gradlew testDebugUnitTest assembleDebug` → **`BUILD SUCCESSFUL`** (`0` compile errors, `0` warnings)  
**Unit Tests:** **`36 / 36` Passed** (`GameEngineTest`: 21/21 · `NetworkHardeningTest`: 6/6 · `Phase4SecurityTest`: 9/9 — `0` Failures, `0` Errors, `0` Skipped)  
**Debug APK:** `dist/ludu-royal-debug.apk` (`~18 MB`)  
**External Dependencies Added:** `0` (`app/build.gradle.kts` unchanged; zero Firebase/Cloud/Login/Remote Server code)

---

## ১. Threat Model ও Wi-Fi Encryption Design

### ১.১ Threat Model (শেয়ার্ড Wi-Fi / Hotspot LAN)
পাবলিক ক্যাফে, ক্যাম্পাস, ডরমিটরি বা শেয়ার্ড রাউটার নেটওয়ার্কে স্থানীয় আক্রমণকারীর বিরুদ্ধে নিম্নলিখিত হুমকিগুলো বিবেচনা করা হয়েছে:
1. **Passive Packet Sniffing:** প্লেইনটেক্সট TCP ট্রাফিক স্নিফ করে ৪-ডিজিট Room PIN, `reconnectToken`, বা চ্যাট পেলোড সংগ্রহ করা।
2. **Low-Entropy PIN Key Cracking:** শুধুমাত্র ৪ সংখ্যার Room PIN (`10,000` সম্ভাব্য মান) দিয়ে সরাসরি এনক্রিপশন কী তৈরি করলে প্যাসিভ আক্রমণকারী অফলাইনে মিলিসেকেন্ডের মধ্যে কী ভেঙে পুরো সেশন ডিক্রিপ্ট করতে পারে।
3. **Offline PIN Brute-Force Oracle:** হোস্ট যদি ক্লায়েন্টের আগে নিজের PIN-প্রমাণ (MAC) পাঠিয়ে দেয়, তবে অননুমোদিত ক্লায়েন্ট সংযোগ কেটে অফলাইনে PIN অনুমান করতে পারে।
4. **Active Tampering & Forgery:** ট্রানজিটে `Msg.Roll`, `Msg.Move`, বা `Msg.State` ফ্রেম পরিবর্তন বা ভুয়া ফ্রেম ইনজেক্ট করা।
5. **Replay & Reflection Attack:** পুরোনো বৈধ এনক্রিপ্টেড ফ্রেম পুনরায় পাঠিয়ে ডাবল চাল দেওয়া, অথবা এক দিকের ফ্রেম উল্টো দিকে প্রতিফলিত (Reflect) করা।

### ১.২ নির্বাচিত Cryptographic Design ও ব্যবহৃত Standard Algorithm (`net/Crypto.kt`)
নিজেদের তৈরি কোনো কাস্টম অ্যালগরিদম ব্যবহার না করে সম্পূর্ণ Android/Java JCA (`java.security` ও `javax.crypto`) স্ট্যান্ডার্ড ব্যবহার করা হয়েছে:

| স্তর | ব্যবহৃত স্ট্যান্ডার্ড অ্যালগরিদম | উদ্দেশ্য ও প্যারামিটার |
|---|---|---|
| **Ephemeral Key Exchange** | **ECDH (`secp256r1` / NIST P-256)** | প্রতিটি সংযোগে নতুন এফিমেরাল কী-পেয়ার ও ২৫৬-বিট শেয়ার্ড সিক্রেট (Forward Secrecy) |
| **PIN Hardening** | **PBKDF2-HMAC-SHA256** (RFC 2898) | `12,000` iterations, `32-byte` salt (`clientNonce16 \|\| hostNonce16`), `256-bit` আউটপুট |
| **Session Key Derivation** | **HKDF-SHA256** (RFC 5869) | `IKM = ecdhSecret (32B) \|\| pbkdf2Pin (32B)`, `salt = SHA-256(handshakeTranscript)` |
| **Handshake Mutual Auth** | **HMAC-SHA256** + `MessageDigest.isEqual` | কন্সট্যান্ট-টাইম ক্লায়েন্ট ও হোস্ট প্রমাণীকরণ (`authKey`) |
| **Transport AEAD** | **AES-256-GCM** (`AES/GCM/NoPadding`) | `256-bit` দিক-ভিত্তিক কী, `96-bit` নন্স (`ivSalt4 \|\| seq8`), `128-bit` Auth Tag + AAD |

### ১.৩ ৪-ধাপের মিউচুয়াল হ্যান্ডশেক ও ফ্রেম প্রটোকল
1. **`hs_init` (Client → Host):** ক্লায়েন্ট প্রটোকল সংস্করণ (`v = 5`), তার এফিমেরাল P-256 পাবলিক কী ও ১৬-বাইট র‍্যান্ডম `clientNonce` পাঠায়। (পুরোনো সংস্করণের অ্যাপ যুক্ত হলে হোস্ট `hs_fail(version)` পাঠিয়ে সংযোগ বন্ধ করে।)
2. **`hs_resp` (Host → Client):** হোস্ট নিজের এফিমেরাল P-256 পাবলিক কী ও ১৬-বাইট র‍্যান্ডম `hostNonce` পাঠায়। এই ধাপে হোস্ট কোনো PIN-ট্যাগ পাঠায় না, ফলে অননুমোদিত আক্রমণকারী কোনো অফলাইন PIN ওরাকেল পায় না।
3. **`hs_auth` (Client → Host):** ক্লায়েন্ট `HMAC-SHA256(authKey, "LUDU-V5-CLIENT-AUTH" || transcriptHash)` পাঠিয়ে আগে প্রমাণ করে যে সে সঠিক Room PIN জানে। ভুল PIN হলে হোস্ট কন্সট্যান্ট-টাইমে তা শনাক্ত করে `hs_fail(bad_pin)` পাঠিয়ে সকেট বন্ধ করে।
4. **`hs_ok` (Host → Client):** ক্লায়েন্ট যাচাই সফল হলেই কেবল হোস্ট `HMAC-SHA256(authKey, "LUDU-V5-HOST-AUTH" || transcriptHash)` পাঠায় এবং ক্লায়েন্ট সেটি যাচাই করে নিশ্চিত হয় যে হোস্টও আসল।
5. **Authenticated Frame Transport (`Link.kt`):** হ্যান্ডশেকের পর প্রতিটি ফ্রেম `{"e":1,"s":<seq>,"c":"<base64_ciphertext_and_tag>"}` আকারে যায়।
   - ক্লায়েন্ট→হোস্ট (`c2hKey`, AAD `"LUDU-V5:C2H:<seq>"`) এবং হোস্ট→ক্লায়েন্ট (`h2cKey`, AAD `"LUDU-V5:H2C:<seq>"`) সম্পূর্ণ আলাদা কী ও IV সল্ট ব্যবহার করে।
   - রিসিভার কঠোর ক্রমবর্ধমান সিকোয়েন্স (`frame.s == expectedRecvSeq`) যাচাই করে। ১ বিট পরিবর্তন, রিপ্লে, ক্রম ভঙ্গ বা প্লেইনটেক্সট ইনজেকশন হলে প্রথম ফ্রেমেই `Link.REASON_SECURITY` সেট করে সকেট বন্ধ হয়।
   - `Lan.Host` প্রতিটি আগত সকেটের হ্যান্ডশেক আলাদা চাইল্ড কোরুটিনে (`8s` টাইমআউটসহ) চালায়, যাতে কোনো ধীর বা ক্ষতিকর পিয়ার মূল `ServerSocket` ব্লক করতে না পারে।

---

## ২. Key Management পদ্ধতি

1. **Wi-Fi Session Keys (Ephemeral, In-Memory Only):**
   - এফিমেরাল ECDH প্রাইভেট কী ও ডিরাইভড সেশন কী কেবল সক্রিয় সংযোগ চলাকালীন RAM-এ থাকে; কখনোই ডিস্কে বা Logcat-এ লেখা হয় না।
   - কী ডেরাইভেশনের পর ইন্টারমিডিয়েট বাইট অ্যারে (`ecdhSecret`, `pinSecret`, `ikm`, `authKey`, `combinedSalt`) সাথে সাথে `.fill(0)` করে মেমোরি থেকে মুছে ফেলা হয়।
2. **Local Storage Master Key (`AndroidKeystoreVaultCipher` in `data/SecureSessionStore.kt`):**
   - লোকাল ডিভাইসে সংবেদনশীল সেশন ডেটা এনক্রিপ্ট করতে Android Hardware/System Keystore (`AndroidKeyStore`)-এর নন-এক্সপোর্টেবল ২৫৬-বিট AES-GCM কী (`alias = "ludu_royal_session_vault_v1"`, `PURPOSE_ENCRYPT | PURPOSE_DECRYPT`, `setRandomizedEncryptionRequired(true)`) ব্যবহৃত হয়।
   - Keystore কী কোনোভাবে ওএস লকস্ক্রিন পরিবর্তনের কারণে ইনভ্যালিডেট হলে অ্যাপ ক্র্যাশ না করে নিরাপদে পুরোনো সেশন বাতিল করে নতুন কী জেনারেট করে (Fail-Closed)।

---

## ৩. Persistent Reconnection-এর ফলাফল

- **পৃথক ও এনক্রিপ্টেড লোকাল স্টোরেজ:**
  - ক্লায়েন্ট রিকানেকশন ডেটা (`client_reconnect_v1.bin` · AAD `LUDU-ROYAL-VAULT-CLIENT-V1`) এবং হোস্ট রিকভারি ডেটা (`host_recovery_v1.bin` · AAD `LUDU-ROYAL-VAULT-HOST-V1`) আলাদা ফাইলে ও আলাদা AAD ডোমেইনে এনক্রিপ্টেড অবস্থায় থাকে, তাই এক ফাইলের সাইফারটেক্সট অন্য ফাইলে বসালেও ডিক্রিপশন ব্যর্থ হয়।
- **App Process Kill Survival:**
  - `GameViewModel.onCleared()`-এ রানটাইম সকেট ও কোরুটিন বন্ধ করা হলেও ডিস্কের এনক্রিপ্টেড সেশন মুছে ফেলা হয় না (`wipeDiskSession = false`)। অ্যাপ পুনরায় চালু হলে `init` ব্লক ব্যাকগ্রাউন্ড IO থ্রেডে টোকেন লোড করে ও মেয়াদ থাকলে হোম স্ক্রিনে রিকানেক্ট ব্যানার দেখায়।
- **Token Expiration (TTL) ও Single-Use Rotation (`HostSessionRegistry.kt`):**
  - প্রতিটি ২৫৬-বিট রিকানেকশন টোকেনের মেয়াদ **৩০ মিনিট (`DEFAULT_TOKEN_TTL_MS`)**। মেয়াদ শেষ হলে হোস্ট `RejectReason.TOKEN_EXPIRED` পাঠায় এবং ক্লায়েন্ট লোকাল টোকেন মুছে ফেলে।
  - ক্লায়েন্ট সফলভাবে রিকানেক্ট করার সাথে সাথে হোস্ট একটি **নতুন টোকেন জেনারেট করে রোটেট করে**, পুরোনো টোকেনটিকে `revokedTokens` তালিকায় পাঠায় এবং `Msg.Welcome`-এ নতুন টোকেন দেয়। ক্লায়েন্ট সাথে সাথে ডিস্কে নতুন রোটেটেড টোকেন সেভ করে। পুরোনো টোকেন পুনরায় পাঠালে হোস্ট `RejectReason.TOKEN_REVOKED` দিয়ে প্রত্যাখ্যান করে।
  - সেশন হাইজ্যাকিং বন্ধ করতে চলমান ম্যাচে বৈধ টোকেন ছাড়া শুধুমাত্র নাম মিলিয়ে আসন দখল করার পুরোনো ফলব্যাক বন্ধ করা হয়েছে।
- **স্বয়ংক্রিয় ক্লিনআপ:** ম্যাচ শেষ হলে (`Phase.OVER`), ইউজার স্বেচ্ছায় ম্যাচ ছাড়লে (`Leave`), ব্যানার ডিসমিস করলে, হোস্ট `Bye` পাঠালে বা `Kicked` হলে মেমোরি ও ডিস্ক উভয় স্থান থেকে রিকানেকশন ডেটা মুছে যায়।

---

## ৪. Host Process Recovery-এর ফলাফল ও স্থাপত্যগত সীমাবদ্ধতা

### ৪.১ যা বাস্তবায়িত ও পরীক্ষিত হয়েছে
- সক্রিয় Wi-Fi ম্যাচে হোস্ট প্রতিটি বৈধ স্টেট পরিবর্তনে (`startGame`, `setState`, ক্লায়েন্ট রিকানেক্ট টোকেন রোটেশন, ডিসকানেক্ট, কিক) ব্যাকগ্রাউন্ড `Dispatchers.IO`-তে অ্যাটমিক রাইট (`tmp` → `fsync` → `rename`) পদ্ধতিতে এনক্রিপ্টেড `PersistedHostSession` সংরক্ষণ করে।
- স্টার্টআপে স্ন্যাপশট লোড করার সময় `SecureSessionStore.isValidHostSnapshot()` কঠোরভাবে পরীক্ষা করে:
  - AES-GCM ১২৮-বিট অথেনটিকেশন ট্যাগ ও ৩০ মিনিটের মেয়াদ
  - ৪-ডিজিট `roomPin` ও `roomId`
  - `RuleSet`, `lobbySeats`, `gameSeats` এবং `GameState`-এর সম্পূর্ণ বৈধতা ও রঙের ক্রম (বাংলা ২বনাম২ মোডে ৪টি আসন বাধ্যতামূলক)
  - প্রতিটি রিমোট সিটের `owner` রেজিস্ট্রিতে বৈধ নন-কিকড সেশন কি না
  - সামান্যতম অসামঞ্জস্য বা করাপশন থাকলে স্ন্যাপশটটি নিরাপদে প্রত্যাখ্যান ও ডিস্ক থেকে মুছে ফেলা হয়।
- হোম স্ক্রিনে **"বিচ্ছিন্ন হোস্ট ম্যাচ পুনরুদ্ধার করুন"** (`HostRecoveryBanner`) কার্ড দেখায়। হোস্ট পুনরুদ্ধার চাপলে:
  - `activeHostRoomId` চেক করে একই গেমের **Duplicate Session** তৈরি হওয়া প্রতিরোধ করে।
  - আগের একই `roomPin`, সব ক্লায়েন্টের বৈধ টোকেন ও রিভোকড টোকেন ইতিহাসসহ `HostSessionRegistry` এবং সর্বশেষ `GameState` লোড হয়।
  - রিমোট সিটগুলোকে সাময়িক ৮ সেকেন্ড গ্রেস পিরিয়ডে AI স্ট্যান্ড-ইনে রাখা হয়; ক্লায়েন্টরা রিকানেক্ট করামাত্রই নিজেদের আসল আসন ও ২বনাম২ জুটিতে ফিরে আসে।

### ৪.২ সৎ স্থাপত্যগত সীমাবদ্ধতা (Known Limitations)
1. **Wi-Fi IP পরিবর্তন:** হোস্ট প্রসেস বন্ধ থাকার সময় রাউটার/হটস্পট যদি হোস্ট ফোনকে নতুন IP দেয়, তবে ক্লায়েন্টের পুরোনো IP-তে সরাসরি ওয়ান-ট্যাপ রিকানেক্ট ব্যর্থ হতে পারে। সেক্ষেত্রে ক্লায়েন্ট `Join Wi-Fi` স্ক্রিনে NSD তালিকায় পুনরায় আবিষ্কৃত হোস্টে ট্যাপ করলে সংরক্ষিত একই PIN ও টোকেন স্বয়ংক্রিয়ভাবে ব্যবহৃত হয়ে রিকানেক্ট সম্পন্ন হয়।
2. **Bluetooth Host Process Recovery:** Bluetooth Classic RFCOMM সকেট পেয়ার-ভিত্তিক এবং পিন/টোকেনবিহীন হওয়ায় প্রসেস কিলের পর স্বয়ংক্রিয় হোস্ট রিকভারি কেবল Wi-Fi/Hotspot মোডের জন্য সীমাবদ্ধ রাখা হয়েছে; Bluetooth মোডে জোর করে অসম্পূর্ণ সমাধান যুক্ত করা হয়নি।
3. **Host Migration (Deferred by Design):** হোস্ট ফোন স্থায়ীভাবে নেটওয়ার্ক ছেড়ে চলে গেলে অন্য ক্লায়েন্টের ফোনে সার্ভার স্থানান্তর (Host Migration) এই ফেজে বাস্তবায়ন করা হয়নি। বর্তমান Authoritative-Host আর্কিটেকচারে ভবিষ্যতে এটি করতে হলে প্রতিটি ক্লায়েন্টে সর্বশেষ স্বাক্ষরিত `StateCheckpoint` এবং পূর্বনির্ধারিত উত্তরসূরি ক্রম (`seatIndex` অর্ডার) যোগ করে নতুন হোস্ট নির্বাচন করা যাবে।

---

## ৫. Local Storage, Data Privacy ও Android Security ব্যবস্থা

1. **Android Backup সুরক্ষা (`noBackupFilesDir` + XML Rules):**
   - সব এনক্রিপ্টেড সেশন ও রিকভারি ফাইল `context.noBackupFilesDir/ludu_secure_vault`-এ রাখা হয়েছে।
   - অতিরিক্ত সুরক্ষার জন্য `AndroidManifest.xml`-এ `android:fullBackupContent="@xml/backup_rules"` এবং `android:dataExtractionRules="@xml/data_extraction_rules"` যুক্ত করে `no_backup` ও `ludu_secure_vault` ক্লাউড ব্যাকআপ এবং ডিভাইস ট্রান্সফার থেকে সম্পূর্ণ বাদ দেওয়া হয়েছে।
2. **Logcat গোপনীয়তা:**
   - পুরো কোডবেস অডিট করে নিশ্চিত করা হয়েছে যে কোনো PIN, `reconnectToken`, প্রাইভেট কী, সেশন কী বা কাঁচা পেলোড Logcat-এ লেখা হয় না। সব সংবেদনশীল ডেটা ক্লাসে (`Hello`, `Welcome`, `EncryptedFrame`, `ReconnectTarget`, `ClientSession`, `PersistedClientReconnect`, `RegistrySnapshot`) `toString()` ওভাররাইড করে সংবেদনশীল মান `"****"` দিয়ে মাস্ক করা হয়েছে।
3. **Permission যাচাই (`AndroidManifest.xml`):**
   - বিদ্যমান পারমিশনগুলো পরীক্ষা করে দেখা গেছে প্রতিটিই লোকাল Wi-Fi/NSD (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`), হ্যাপটিক্স (`VIBRATE`), এবং Android 6–11 (`maxSdkVersion="30"`) ও Android 12+ (`neverForLocation`) Bluetooth মাল্টিপ্লেয়ারের জন্য অপরিহার্য। কোনো অতিরিক্ত বা অপ্রয়োজনীয় পারমিশন নেই।
4. **ব্যবহারকারীর ডেটা মুছে ফেলার নিয়ন্ত্রণ:**
   - `SettingsScreen`-এ **"ডেটা ও গোপনীয়তা → সংরক্ষিত সেশন ও লোকাল ম্যাচ ডেটা মুছুন"** বাটন ও নিশ্চিতকরণ ডায়ালগ যুক্ত করা হয়েছে, যা এক ট্যাপে সংরক্ষিত লোকাল ম্যাচ, এনক্রিপ্টেড রিকানেকশন টোকেন ও হোস্ট রিকভারি ফাইল স্থায়ীভাবে মুছে দেয়।

---

## ৬. Network ও Storage Security Test-এর ফলাফল (`Phase4SecurityTest.kt`)

Fake Socket (`PipedInputStream`/`PipedOutputStream`), বাস্তব Loopback TCP (`127.0.0.1`) এবং ফাইলসিস্টেম ভল্ট ব্যবহার করে সব ১২টি আবশ্যিক নিরাপত্তা দৃশ্যপট স্বয়ংক্রিয়ভাবে পরীক্ষা করা হয়েছে:

| পরীক্ষিত বিষয় | টেস্ট মেথড | ফলাফল |
|---|---|---|
| **Invalid Encryption Message** (প্লেইনটেক্সট/ভাঙা ফ্রেম) | `invalidPlaintextAndMalformedEncryptedMessagesAreRejectedImmediately` | ✅ পাস (`REASON_SECURITY` সহ সংযোগ বিচ্ছিন্ন) |
| **Modified Message** (১-বিট সাইফারটেক্সট ও সিকোয়েন্স পরিবর্তন) | `modifiedCiphertextAndTamperedSequenceNumberFailGcmAuthentication` | ✅ পাস (AES-GCM ট্যাগ যাচাইয়ে প্রত্যাখ্যাত) |
| **Replay & Reflection Message** | `replayOutOfOrderAndReflectionAttacksAreRejected` | ✅ পাস (ডুপ্লিকেট/আউট-অফ-অর্ডার/রিফ্লেক্টেড ফ্রেম প্রত্যাখ্যাত) |
| **Wrong PIN** | `loopbackHandshakeRejectsWrongPinVersionMismatchAndFakeHostAuthFailure` | ✅ পাস (`HandshakeFailureException(BAD_PIN)`) |
| **Authentication Failure & Version Mismatch** | `loopbackHandshakeRejectsWrongPinVersionMismatchAndFakeHostAuthFailure` | ✅ পাস (ভুয়া হোস্ট `AUTH_FAILED`, পুরোনো ক্লায়েন্ট `VERSION`) |
| **Invalid Session Token & Name-Hijack** | `tokenRotationExpirationInvalidAndRevokedTokensAreStrictlyEnforced` | ✅ পাস (`RECONNECT_FAILED`) |
| **Expired Token** | `tokenRotationExpirationInvalidAndRevokedTokensAreStrictlyEnforced` | ✅ পাস (`TOKEN_EXPIRED` + স্টোর ক্লিনআপ) |
| **Revoked / Rotated Token** | `tokenRotationExpirationInvalidAndRevokedTokensAreStrictlyEnforced` | ✅ পাস (`TOKEN_REVOKED`) |
| **Corrupted Game Snapshot & Disk Tampering** | `secureSessionStoreEncryptsOnDiskDetectsTamperingCrossFileSwapAndCorruptedSnapshots` | ✅ পাস (কাঁচা ফাইলে প্লেইনটেক্সট নেই, করাপশন ও ফাইল সোয়াপ প্রত্যাখ্যাত) |
| **Duplicate Reconnection & Host Process Recovery** | `fullEncryptedLoopbackHostProcessRecoveryAndPersistentClientReconnectPreservesBangla2v2` | ✅ পাস (বাংলা ২বনাম২ পার্টনার চাল ও একক আসন অক্ষত) |
| **Oversized Encrypted Message (>16 KB)** | `oversizedEncryptedFrameAndUnexpectedProtocolMessageAreBlocked` | ✅ পাস (`REASON_OVERSIZED`) |
| **Unexpected Protocol Message** | `oversizedEncryptedFrameAndUnexpectedProtocolMessageAreBlocked` | ✅ পাস (স্পুফড দিক প্রত্যাখ্যাত) |

---

## ৭. মোট Unit Test সংখ্যা ও Build Status

```text
com.ludu.game.engine.GameEngineTest       : 21 tests, 0 failures, 0 errors, 0 skipped
com.ludu.game.net.NetworkHardeningTest    :  6 tests, 0 failures, 0 errors, 0 skipped
com.ludu.game.net.Phase4SecurityTest      :  9 tests, 0 failures, 0 errors, 0 skipped
-------------------------------------------------------------------------------------
TOTAL                                     : 36 tests, 36 passed, 0 failed
BUILD                                     : BUILD SUCCESSFUL (Debug APK generated)
```

---

## ৮. পরিবর্তিত ও নতুন ফাইলের তালিকা

### নতুন ফাইল (`6`টি):
1. `app/src/main/java/com/ludu/game/net/Crypto.kt` — Ephemeral ECDH P-256, PBKDF2-HMAC-SHA256, HKDF-SHA256, 4-step mutual handshake ও directional AES-256-GCM session cipher।
2. `app/src/main/java/com/ludu/game/data/SecureSessionStore.kt` — Android Keystore AES-256-GCM ভল্ট, অ্যাটমিক `noBackupFilesDir` স্টোরেজ ও হোস্ট/ক্লায়েন্ট স্ন্যাপশট ভ্যালিডেটর।
3. `app/src/main/res/xml/backup_rules.xml` — Android Auto Backup এক্সক্লুশন রুলস (API ≤ 30)।
4. `app/src/main/res/xml/data_extraction_rules.xml` — Cloud Backup ও Device Transfer এক্সক্লুশন রুলস (API 31+)।
5. `app/src/test/java/com/ludu/game/net/Phase4SecurityTest.kt` — Phase 4-এর ৯টি সমন্বিত সিকিউরিটি, এনক্রিপশন ও রিকভারি ইউনিট টেস্ট।
6. `PHASE_4_REPORT.md` — এই রিপোর্ট।

### পরিবর্তিত ফাইল (`11`টি):
1. `app/src/main/java/com/ludu/game/net/Protocol.kt` — `PROTOCOL_VERSION = 5`, `TOKEN_EXPIRED`/`TOKEN_REVOKED`/`AUTH_FAILED`, ২৫৬-বিট টোকেন জেনারেটর ও `Welcome` মেটাডেটা।
2. `app/src/main/java/com/ludu/game/net/Link.kt` — অপশনাল `AesGcmSessionCipher` এনভেলপ এনক্রিপশন/ডিক্রিপশন ও তাৎক্ষণিক `REASON_SECURITY` টিয়ারডাউন।
3. `app/src/main/java/com/ludu/game/net/Lan.kt` — `Lan.connect` ও নন-ব্লকিং প্যারালাল `Lan.Host`-এ `WifiHandshake` সংযোজন।
4. `app/src/main/java/com/ludu/game/net/HostSessionRegistry.kt` — কন্সট্যান্ট-টাইম টোকেন যাচাই, ৩০ মিনিট TTL, একবার ব্যবহারযোগ্য টোকেন রোটেশন, রিভোকেশন ইতিহাস ও স্ন্যাপশট এক্সপোর্ট/রিস্টোর।
5. `app/src/main/java/com/ludu/game/data/Prefs.kt` — লোকাল ম্যাচ ও ডেটা ক্লিয়ারিং হেল্পার।
6. `app/src/main/java/com/ludu/game/ui/GameViewModel.kt` — পারসিস্টেন্ট ক্লায়েন্ট রিকানেক্ট, হোস্ট প্রসেস রিকভারি, ডুপ্লিকেট সেশন গার্ড, প্রসেস-কিল-সেফ `onCleared()` ও লোকাল ডেটা ক্লিয়ারিং।
7. `app/src/main/java/com/ludu/game/ui/Screens.kt` — হোম স্ক্রিনে `HostRecoveryBanner` এবং সেটিংসে লোকাল সেশন ডেটা মুছে ফেলার ডায়ালগ।
8. `app/src/main/AndroidManifest.xml` — `fullBackupContent` ও `dataExtractionRules` সংযোজন।
9. `app/src/main/res/values/strings.xml` — ইংরেজি Phase 4 স্ট্রিংসমূহ।
10. `app/src/main/res/values-bn/strings.xml` — বাংলা Phase 4 স্ট্রিংসমূহ।
11. `dist/ludu-royal-debug.apk` — নতুন ভেরিফায়েড Debug APK।

---

## ৯. সংরক্ষিত গেমপ্লে ও পরবর্তী সম্ভাব্য কাজ

- **১০০% অক্ষত ফিচার:** বাংলা আঞ্চলিক ২ বনাম ২ নিয়ম (`RED + YELLOW` বনাম `GREEN + BLUE`, যেকোনো দানে পার্টনারের গুটি চালানো, টিমমেট না কাটা, ৮ গুটিতে দলগত জয়, লবি সিট সোয়াপ), Pass & Play, AI, Undo (`BUG-04`), গুটি কাটার ২-ধাপের অ্যানিমেশন (`BUG-03`), `SoundPool`, Phase 2-এর `drawWithCache` ও `BoxWithConstraints` এবং Bluetooth মাল্টিপ্লেয়ার সম্পূর্ণ অক্ষত রয়েছে।
- **ভবিষ্যৎ Phase 5+ বিবেচনা:** R8 minification ও resource shrinking চালু করে APK সাইজ `~18 MB` থেকে `~4 MB`-এ নামিয়ে আনা, অফলাইন ম্যাচ হিস্ট্রি ডাটাবেস (`Room`) যুক্ত করা এবং দুটি ফিজিক্যাল ফোনে এনক্রিপ্টেড হটস্পট ও প্রসেস-কিল রিকভারির মাঠপর্যায়ের পরীক্ষা সম্পন্ন করা।
