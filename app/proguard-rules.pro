# Preserve source file & line numbers for readable stack traces
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

# ---------------------------------------------------------------------------
# Agora Voice RTC SDK (JNI bindings & event callbacks)
# ---------------------------------------------------------------------------
-keep class io.agora.** { *; }
-dontwarn io.agora.**

# ---------------------------------------------------------------------------
# Kotlinx Serialization (Online, Wi-Fi, Bluetooth, Prefs & Session Vault JSON)
# ---------------------------------------------------------------------------
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.ludu.game.**$$serializer { *; }
-keepclassmembers class com.ludu.game.** {
    *** Companion;
}
-keepclasseswithmembers class com.ludu.game.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.ludu.game.** { *; }
-keepclassmembers enum com.ludu.game.** { *; }

# ---------------------------------------------------------------------------
# BouncyCastle RFC 8236 J-PAKE & SHA-256 (strip unused ciphers safely)
# ---------------------------------------------------------------------------
-keep class org.bouncycastle.crypto.agreement.jpake.** { *; }
-keep class org.bouncycastle.crypto.digests.SHA256Digest { *; }
-dontwarn org.bouncycastle.**
