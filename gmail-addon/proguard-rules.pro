# ProGuard / R8 keep rules for the optional mizuq Gmail addon APK (`com.mizuq.addon.gmail`).

-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# kotlinx.serialization JSON parsing for Gmail REST responses.
-keepclassmembers class kotlinx.serialization.json.** { *; }

# Remove debug and verbose logging from release builds (privacy & AGENTS.md Section 13).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
