# PHASE 4.1 — Cryptographic Security Audit & PAKE PIN Handshake Hardening

**Project:** Bangla Ludu Royal (`com.ludu.game`)  
**Protocol Version:** `PROTOCOL_VERSION = 6` (Upgraded from `v5`)  
**PAKE Standard & Library:** **IETF RFC 8236 J-PAKE** via **Legion of the Bouncy Castle** (`org.bouncycastle:bcprov-jdk18on:1.80`, `JPAKEParticipant` over `NIST_3072` + `SHA-256` Schnorr ZKPs)  
**Build Status:** `./gradlew testDebugUnitTest assembleDebug` → **`BUILD SUCCESSFUL`** (`0` errors, `0` warnings)  
**Unit Tests:** **`40 / 40` Passed** (`GameEngineTest`: 21/21 · `NetworkHardeningTest`: 6/6 · `Phase4SecurityTest`: 13/13 — `0` Failures, `0` Skipped)  
**Debug APK:** `dist/ludu-royal-debug.apk` (`~21 MB`, unminified Debug build)

---

## ১. স্বাধীন Security Review — Phase 4 (`v5`) Handshake ও Offline PIN Dictionary Attack বিশ্লেষণ

### ১.১ নিরীক্ষিত ফাইলসমূহ
- `app/src/main/java/com/ludu/game/net/Crypto.kt`
- `app/src/main/java/com/ludu/game/net/Link.kt`
- `app/src/main/java/com/ludu/game/net/Lan.kt`
- `app/src/main/java/com/ludu/game/net/Protocol.kt`
- `app/src/main/java/com/ludu/game/data/SecureSessionStore.kt`

### ১.২ Phase 4 (`v5`) Handshake-এ শনাক্তকৃত Critical Vulnerability
Phase 4 (`PROTOCOL_VERSION = 5`)-এ ব্যবহৃত হ্যান্ডশেকটি ছিল:
1. Client → Host: `hs_init(clientPub = g^a, clientNonce = N_c)` *(unauthenticated ephemeral ECDH P-256 public key)*
2. Host → Client: `hs_resp(hostPub = g^b, hostNonce = N_h)` *(unauthenticated ephemeral ECDH P-256 public key)*
3. উভয় পক্ষ কম্পিউট করত:
   $$\text{IKM} = \text{ECDH}(g^{ab}) \parallel \text{PBKDF2-HMAC-SHA256}(\text{PIN}, N_c \parallel N_h, 12000)$$
   $$\text{authKey} = \text{HKDF-SHA256}(\text{IKM}, \text{transcriptHash}, \text{"ludu-v5-auth-mac"})$$
4. Client → Host: `hs_auth(clientTag = HMAC-SHA256(authKey, "LUDU-V5-CLIENT-AUTH" || transcriptHash))`

#### নিরীক্ষার সিদ্ধান্ত (Passive vs Active Attacker):
- **Passive Eavesdropper (কেবল নেটওয়ার্ক স্নিফিং):** প্যাসিভ স্নিফার $g^a$ ও $g^b$ দেখলেও P-256 কার্ভে ২৫৬-বিট $\text{ECDH}(g^{ab})$ জানে না। তাই কেবল প্যাসিভলি প্যাকেট ক্যাপচার করে `clientTag` থেকে অফলাইনে পিন অনুমান করা সম্ভব ছিল **না**।
- **Active Rogue-Host / Man-in-the-Middle (MITM) Attacker — গুরুতর দুর্বলতা (`CONFIRMED VULNERABLE`):**
  1. একই শেয়ার্ড Wi-Fi নেটওয়ার্কে থাকা সক্রিয় আক্রমণকারী ভুয়া NSD সার্ভিস বিজ্ঞাপন দিয়ে বা MITM হয়ে বৈধ ক্লায়েন্টের `hs_init(g^a, N_c)` গ্রহণ করতে পারত।
  2. আক্রমণকারী আসল পিন না জেনেই নিজের তৈরি এফিমেরাল কী-পেয়ার $(m, g^m)$ এবং নন্স $N_m$ দিয়ে ক্লায়েন্টকে `hs_resp(g^m, N_m)` পাঠাত।
  3. যেহেতু `hs_resp`-এ হোস্টের পিন জানার কোনো ক্রিপ্টোগ্রাফিক প্রমাণ ছিল না, ক্লায়েন্ট $(g^m)^a = g^{am}$ হিসাব করে নিজের আসল ৪-ডিজিট PIN ব্যবহার করে `hs_auth(clientTag)` পাঠিয়ে দিত।
  4. আক্রমণকারী নিজেই $m$ তৈরি করায় সে ২৫৬-বিট `ecdhSecret` $= (g^a)^m = g^{am}$, উভয় নন্স $(N_c, N_m)$ এবং `transcriptHash` সম্পূর্ণ জানত!
  5. ফলে আক্রমণকারী সংযোগ বিচ্ছিন্ন করে অফলাইনে মাত্র `0000`–`9999` (`10,000`টি) পিনের ওপর `PBKDF2(12,000 iterations)` চালিয়ে (`1.2 × 10^8` HMAC-SHA256 অপারেশন — একটি সাধারণ ল্যাপটপ CPU/GPU-তে **< ১ সেকেন্ড**) `clientTag` মিলিয়ে আসল ৪-ডিজিট Room PIN বের করে ফেলতে পারত!

**মূল কারণ:** আন-অথেনটিকেটেড Diffie-Hellman এক্সচেঞ্জের পরে লো-এনট্রপি পিন দিয়ে MAC পাঠালে তা কখনোই Active Impersonator-এর বিরুদ্ধে অফলাইন ডিকশনারি সুরক্ষা দেয় না। এর একমাত্র পরীক্ষিত সমাধান হলো **PAKE (Password-Authenticated Key Exchange)**।

---

## ২. PAKE প্রটোকল ও লাইব্রেরি মূল্যায়ন (SPAKE2+ বনাম IETF RFC 8236 J-PAKE)

1. **SPAKE2+ মূল্যায়ন:**
   - **প্রটোকল মডেল:** SPAKE2+ (RFC 9383) একটি *Augmented (Asymmetric) PAKE*, যা মূলত ক্লায়েন্ট-সার্ভার ডেটাবেস মডেলের জন্য তৈরি যেখানে সার্ভারে পাসওয়ার্ডের বদলে আগে থেকে রেজিস্টার্ড ভেরিফায়ার $(w_0, L = w_1 \cdot P)$ সংরক্ষিত থাকে। আমাদের Ludo Wi-Fi রুমে Host ও Client উভয়ের কাছেই একই ৪-ডিজিট পিন সরাসরি উপস্থিত থাকে (*Balanced / Symmetric PAKE* মডেল)।
   - **লাইব্রেরি প্রাপ্যতা:** Android স্ট্যান্ডার্ড JCA বা Google Tink-এ SPAKE2+ নেই এবং Maven Central-এ কোনো সুপ্রতিষ্ঠিত, পিওর-JVM, বহুল-নিরীক্ষিত SPAKE2+ আর্টিফ্যাক্ট নেই। নির্দেশনা অনুযায়ী নিজস্ব বা অপরীক্ষিত হাতে লেখা SPAKE2+ ইমপ্লিমেন্টেশন তৈরি করা কঠোরভাবে বর্জন করা হয়েছে।
2. **নির্বাচিত পরীক্ষিত PAKE লাইব্রেরি — BouncyCastle RFC 8236 J-PAKE (`org.bouncycastle:bcprov-jdk18on:1.80`):**
   - **Legion of the Bouncy Castle** জাভা ও অ্যান্ড্রয়েড ইকোসিস্টেমের সবচেয়ে সুপরিচিত, দীর্ঘকাল নিরীক্ষিত ক্রিপ্টোগ্রাফি লাইব্রেরি।
   - এর অফিশিয়াল পাবলিক API `org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant` সরাসরি **IETF RFC 8236 (J-PAKE: Password-Authenticated Key Exchange by Juggling)** বাস্তবায়ন করে।
   - আমরা এটিকে **`JPAKEPrimeOrderGroups.NIST_3072`** (৩০৭২-বিট প্রাইম মডুলাস $p$, ২৫৬-বিট প্রাইম সাবগ্রুপ $q$ → পূর্ণ **১২৮-বিট ক্লাসিক্যাল সিকিউরিটি লেভেল**) এবং `SHA256Digest` ভিত্তিক নন-ইন্টারঅ্যাক্টিভ **Schnorr Zero-Knowledge Proofs (ZKP)** সহ যুক্ত করেছি। কোনো কাস্টম PAKE গণিত লেখা হয়নি।

---

## ৩. নতুন Phase 4.1 (`PROTOCOL_VERSION = 6`) ক্রিপ্টোগ্রাফিক আর্কিটেকচার

### ৩.১ ৪-ধাপের J-PAKE মিউচুয়াল হ্যান্ডশেক (`net/Crypto.kt` → `WifiHandshake`)
1. **`pake_c1` (Client → Host):** ক্লায়েন্ট `v = 6`, ১৬-বাইট র‍্যান্ডম `clientNonce` এবং BouncyCastle `Round1Payload` ($g^{x_1}, g^{x_2}$ ও $x_1, x_2$-এর Schnorr ZKP, `pid = "ludu_client_v6"`) পাঠায়।
2. **`pake_h12` (Host → Client):**
   - হোস্ট প্রথমে `PinAttemptRateLimiter` চেক করে এবং সংস্করণ যাচাই করে (`v != 6` বা পুরোনো `v4`/`v5` হলে `hs_fail("version")` পাঠায়)।
   - হোস্ট ক্লায়েন্টের Round 1 Schnorr ZKP যাচাই করে (`validateRound1PayloadReceived`) এবং নিজের ১৬-বাইট `hostNonce`, `Round1Payload` ($g^{x_3}, g^{x_4}$, ZKP) ও পিন-ব্লাইন্ডেড `Round2Payload` ($B = (g^{x_1 + x_2 + x_3})^{x_4 \cdot s}$, ZKP, `pid = "ludu_host_v6"`) পাঠায়।
3. **`pake_c23` (Client → Host):**
   - ক্লায়েন্ট হোস্টের Round 1 ও Round 2 Schnorr ZKP যাচাই করে, নিজের পিন-ব্লাইন্ডেড `Round2Payload` ($A = (g^{x_1 + x_3 + x_4})^{x_2 \cdot s}$, ZKP) তৈরি করে, ৩০৭২-বিট শেয়ার্ড সিক্রেট $K = (B / g^{x_2 \cdot x_4 \cdot s})^{x_2}$ কম্পিউট করে এবং RFC 8236 `Round3Payload` (HMAC কী কনফার্মেশন ট্যাগ) পাঠায়।
4. **`pake_h3` (Host → Client):**
   - হোস্ট ক্লায়েন্টের Round 2 ZKP ও Round 3 ট্যাগ যাচাই করে (`validateRound3PayloadReceived`)।
   - **ভুল PIN হলে:** `rateLimiter.recordFailure(peerIp)` রেকর্ড করে `hs_fail("bad_pin")` পাঠিয়ে সংযোগ বন্ধ করে।
   - **সঠিক PIN হলে:** হোস্ট নিজের `Round3Payload` পাঠায় এবং ক্লায়েন্ট সেটি যাচাই করে **দ্বিমুখী মিউচুয়াল অথেনটিকেশন** সম্পন্ন করে।

### ৩.২ কেন এখন Offline PIN Dictionary Attack গাণিতিকভাবে অসম্ভব
- Round 1 ও Round 2-এ ক্লায়েন্টের ৪-ডিজিট PIN স্কেলার $s$ ক্লায়েন্টের গোপন ২৫৬-বিট এফিমেরাল র‍্যান্ডম $x_2$-এর সাথে গুণ হয়ে ($x_2 \cdot s \bmod q$) এক্সপোনেন্টে লুকানো থাকে।
- যদি একজন Active Rogue Host লাইভ হ্যান্ডশেকে ভুল পিন $s_{\text{guess}} \neq s_{\text{true}}$ ব্যবহার করে `rogueR2` পাঠায়, তবে ক্লায়েন্টের হিসাবকৃত সিক্রেট হয়:
  $$K_{\text{victim}} = \left(\frac{g^{(x_1 + x_2 + x_3) x_4 s_{\text{guess}}}}{g^{x_2 x_4 s_{\text{true}}}}\right)^{x_2} = g^{(x_1 + x_3) x_2 x_4 s_{\text{guess}} + x_2^2 x_4 (s_{\text{guess}} - s_{\text{true}})}$$
- এখানে $x_2^2$ টার্মটি ক্লায়েন্টের গোপন র‍্যান্ডম $x_2$-এর ওপর নির্ভরশীল। আক্রমণকারী যদি নিজের প্রাইভেট এক্সপোনেন্ট $(x_3, x_4)$ সংরক্ষণ করে রেখে পরে অফলাইনে আসল পিন $s_{\text{true}}$ বসিয়েও পরীক্ষা করে (`Phase4SecurityTest.phase41_activeRogueHostMitmCannotPerformOfflinePinDictionaryAttackOnJpake`-এ পরীক্ষিত), তবুও সে $K_{\text{victim}}$ বা ক্যাপচার করা `Round3` ট্যাগ মেলাতে পারে না। অর্থাৎ **প্রতি লাইভ TCP সংযোগে আক্রমণকারী সর্বোচ্চ ১টি পিন অনুমান পরীক্ষা করতে পারে; অফলাইন অনুমান = ০**।

### ৩.৩ Online PIN Brute-Force Throttling (`PinAttemptRateLimiter`)
- অফলাইন অ্যাটাক বন্ধ হওয়ার পর অনলাইন ব্রুটফোর্সও প্রতিহত করতে `Lan.Host`-এ প্রতি রিমোট IP অনুযায়ী `PinAttemptRateLimiter` (`maxFailuresBeforeLockout = 5`, `lockoutDurationMs = 15_000L`) যুক্ত করা হয়েছে।
- পরপর ৫ বার ভুল PIN দিলে ওই IP ১৫ সেকেন্ডের জন্য `RejectReason.RATE_LIMITED` পায় (J-PAKE গণনা চালানোর আগেই প্রত্যাখ্যাত হয়), ফলে ১০,০০০ পিন অনলাইনে অনুমান করাও বাস্তবে অসম্ভব হয়ে পড়ে।

### ৩.৪ Session Key Derivation, AES-GCM, Replay Protection ও অন্যান্য ফাইলের অডিট ফলাফল
- **Directional Key Derivation:** ৩০৭২-বিট J-PAKE `keyingMaterial` এবং পূর্ণ হ্যান্ডশেক ট্রান্সক্রিপ্ট হ্যাশ (`SHA-256(c1 || h12 || c23)`) + উভয় ১৬-বাইট নন্স থেকে **HKDF-SHA256** দ্বারা আলাদা `c2hKey` (256-bit), `h2cKey` (256-bit), `c2hIvSalt` (4B) ও `h2cIvSalt` (4B) ডিরাইভ করে ইন্টারমিডিয়েট কী বাইট `.fill(0)` করা হয়।
- **Transport AEAD (`Link.kt` & `AesGcmSessionCipher`):** প্রতিটি ফ্রেম `AES/GCM/NoPadding` (`128-bit` tag), ইউনিক নন্স `ivSalt4 || seq8`, ডিরেকশনাল AAD `"LUDU-V6:<C2H|H2C>:<seq>"`, কঠোর ক্রমবর্ধমান `expectedRecvSeq` রিপ্লে চেক এবং `16 KB` লাইন সীমা মেনে চলে। `writeLock`-এর ভেতরেই এনক্রিপশন হওয়ায় কনকারেন্ট কোরুটিন সেন্ডেও সিকোয়েন্স অর্ডার কখনো ভাঙে না।
- **Local Vault (`SecureSessionStore.kt`):** `AndroidKeyStore` ২৫৬-বিট AES-GCM র‍্যান্ডমাইজড IV, `noBackupFilesDir`, পৃথক ক্লায়েন্ট/হোস্ট ফাইল ও আলাদা AAD (`CLIENT-V1` বনাম `HOST-V1`), অ্যাটমিক রাইট এবং টোকেন রোটেশন ও TTL অডিটে সম্পূর্ণ নিরাপদ পাওয়া গেছে।

---

## ৪. Bluetooth Classic-এর বর্তমান Security Limitation (স্পষ্ট নথিবদ্ধকরণ)

নির্দেশনা অনুযায়ী `Bt.kt`-এর Bluetooth প্রটোকলে কোনো পরিবর্তন করা হয়নি। বর্তমান সীমাবদ্ধতাগুলো নিচে স্পষ্টভাবে উল্লেখ করা হলো:
1. **Insecure RFCOMM Socket:** `Bt.kt` বর্তমানে `listenUsingInsecureRfcommWithServiceRecord` এবং `createInsecureRfcommSocketToServiceRecord` ব্যবহার করে, যাতে ইউজাররা ওএস সেটিংসে গিয়ে ম্যানুয়াল Bluetooth PIN পেয়ারিং ছাড়াই দ্রুত স্থানীয়ভাবে যুক্ত হতে পারে।
2. **পেলোড এনক্রিপশন ও রুম পিন অনুপস্থিতি:** Bluetooth RFCOMM লিংকে কোনো ৪-ডিজিট Room PIN বা অ্যাপ্লিকেশন-লেয়ার J-PAKE / AES-GCM এনক্রিপশন চালু নেই; ফলে Bluetooth রেঞ্জের (~১০ মিটার) মধ্যে থাকা কোনো সক্রিয় ব্লুটুথ আক্রমণকারী যদি ডিসকাভারেবল হোস্টে আগেভাগে যুক্ত হয় বা আন-অথেনটিকেটেড RFCOMM স্নিফ/MITM করে, তবে প্লেইনটেক্সট JSON ফ্রেম দেখতে বা পাঠাতে পারে (যদিও `Link.kt`-এর `16 KB` সীমা ও `ProtocolValidator`-এর ইনপুট ভ্যালিডেশন সেখানেও সক্রিয় আছে)।
3. **ভবিষ্যৎ হার্ডেনিং পথ (অনুমতি সাপেক্ষে):** যেহেতু `Link` সম্পূর্ণ স্ট্রিম-অ্যাগনস্টিক, ভবিষ্যতে ব্যবহারকারীর অনুমতি থাকলে Bluetooth লবিতেও ৪-ডিজিট Room PIN চালু করে হুবহু একই `WifiHandshake` (RFC 8236 J-PAKE + `AesGcmSessionCipher`) কোনো নতুন ডিপেন্ডেন্সি ছাড়াই `Bt.connect` ও `Bt.Host.accept`-এর ওপরে বসিয়ে দেওয়া সম্ভব।

---

## ৫. স্বয়ংক্রিয় Security Test ফলাফল (`40 / 40` Passed)

```text
com.ludu.game.engine.GameEngineTest       : 21 tests, 0 failures, 0 errors, 0 skipped
com.ludu.game.net.NetworkHardeningTest    :  6 tests, 0 failures, 0 errors, 0 skipped
com.ludu.game.net.Phase4SecurityTest      : 13 tests, 0 failures, 0 errors, 0 skipped
-------------------------------------------------------------------------------------
TOTAL                                     : 40 tests, 40 passed, 0 failed
```

### নতুন ও হালনাগাদকৃত Phase 4.1 Security Tests (`Phase4SecurityTest.kt`):
1. `phase41_activeRogueHostMitmCannotPerformOfflinePinDictionaryAttackOnJpake` — প্রমাণ করে যে ভুল পিন নিয়ে সক্রিয় MITM হ্যান্ডশেকে ঢুকলে লাইভ ভেরিফিকেশন, ফ্রেশ রিপ্লে (Schnorr ZKP ব্যর্থতা), এবং এমনকি আক্রমণকারীর নিজস্ব সেভ করা প্রাইভেট এক্সপোনেন্ট $(x_3, x_4)$ সহ অফলাইন আসল-পিন ডিকশনারি প্রোব — সবই ব্যর্থ হয়।
2. `phase41_tamperedJpakeSchnorrZeroKnowledgeProofsAndParticipantIdReflectionAreRejected` — Schnorr ZKP-তে ১-বিট পরিবর্তন এবং ক্লায়েন্ট পেলোড রিফ্লেকশন (`pid` যাচাই) প্রত্যাখ্যান নিশ্চিত করে।
3. `phase41_legacyV4AndV5ClientsReceiveExplicitVersionMismatchRejection` — পুরোনো Phase 3 (`v4`) এবং Phase 4 (`v5` ECDH) কিংবা অজানা সংস্করণের ক্লায়েন্ট যুক্ত হলে স্পষ্ট `RejectReason.VERSION` ফ্রেম ও সংযোগ বিচ্ছিন্নকরণ নিশ্চিত করে।
4. `phase41_onlinePinBruteForceRateLimiterEnforcesCooldownAndRecoversAfterExpiry` — পরপর ভুল পিন অনুমানে `RejectReason.RATE_LIMITED` লকআউট এবং কুলডাউন শেষে বৈধ পিনে সফল J-PAKE + AES-256-GCM মেসেজ আদান-প্রদান নিশ্চিত করে।
5. পাশাপাশি আগের সব ৩৬টি টেস্ট (Wrong PIN `BAD_PIN`, Rogue Host `AUTH_FAILED`, Replay/Out-of-Order/Reflection, Modified AES-GCM Frame, Invalid/Expired/Revoked Reconnect Token, Host Process Recovery এবং সকল বাংলা ২ বনাম ২ গেম ইঞ্জিন টেস্ট) ১০০% পাস করেছে।

---

## ৬. Phase 4.1-এ পরিবর্তিত ও নতুন ফাইল

1. `app/build.gradle.kts` — সুপরিচিত পিয়ার-রিভিউড `org.bouncycastle:bcprov-jdk18on:1.80` সংযোজন ও JAR সিগনেচার মেটাডেটা এক্সক্লুশন।
2. `app/src/main/java/com/ludu/game/net/Protocol.kt` — `PROTOCOL_VERSION = 6` ও `RejectReason.RATE_LIMITED`।
3. `app/src/main/java/com/ludu/game/net/Crypto.kt` — দুর্বল `ECDH + PBKDF2` হ্যান্ডশেক প্রতিস্থাপন করে BouncyCastle `JPAKEParticipant` (`NIST_3072` + `SHA-256` Schnorr ZKP), সিমেট্রিক ট্রান্সক্রিপ্ট HKDF কী ডেরাইভেশন ও `PinAttemptRateLimiter` সংযোজন।
4. `app/src/main/java/com/ludu/game/net/Lan.kt` — `Lan.Host`-এ প্রতি-পিয়ার `PinAttemptRateLimiter` সংযোজন।
5. `app/src/main/java/com/ludu/game/ui/GameViewModel.kt` — `RejectReason.RATE_LIMITED`-এর জন্য বাংলা/ইংরেজি স্ট্যাটাস বার্তা ম্যাপিং।
6. `app/src/main/res/values/strings.xml` ও `app/src/main/res/values-bn/strings.xml` — `reject_rate_limited` লোক্যালাইজড বার্তা।
7. `app/src/test/java/com/ludu/game/net/Phase4SecurityTest.kt` — J-PAKE আপডেট ও ৪টি নতুন Phase 4.1 সিকিউরিটি অডিট টেস্ট সংযোজন (মোট ১৩টি টেস্ট)।
8. `dist/ludu-royal-debug.apk` — নতুন ভেরিফায়েড Debug APK।
9. `PHASE_4_1_SECURITY_AUDIT.md` — এই পূর্ণাঙ্গ ক্রিপ্টোগ্রাফিক অডিট রিপোর্ট।
