# ProGuard / R8 keep rules for mizuq (`com.mizuq.app` standard release).
# Verified against R8 full mode withRoom + SQLCipher + Lazysodium/JNA + kotlinx.serialization + TOML.

# Generic reflection/annotation metadata required by Room, Hilt, and kotlinx.serialization.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Room database & generated DAO implementations.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class **_Impl { *; }

# SQLCipher native bindings & SupportOpenHelperFactory callbacks.
-keep class net.zetetic.database.** { *; }

# JNA & Lazysodium native dispatch (Argon2id + XChaCha20-Poly1305 encrypted backups).
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { *; }
-keep class com.goterl.lazysodium.** { *; }
-keepclassmembers class com.goterl.lazysodium.** { *; }
# JNA desktop AWT bridge is never invoked on Android.
-dontwarn java.awt.Component
-dontwarn java.awt.GraphicsEnvironment
-dontwarn java.awt.HeadlessException
-dontwarn java.awt.Window

# kotlinx.serialization generated serializers for logical backup snapshots.
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.mizuq.domain.backup.**$$serializer { *; }
-keepclassmembers class com.mizuq.domain.backup.** {
    *** Companion;
}
-keepclasseswithmembers class com.mizuq.domain.backup.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Remove debug and verbose logging from release builds (privacy & AGENTS.md Section 13).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
