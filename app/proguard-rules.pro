# ActionType is persisted by name in SharedPreferences, and the JSON codec
# looks entries up with ActionType.entries. Keep the names and members.
-keep class dev.lobha.remapper.ActionType { *; }

# Trigger and RearTextStyle are likewise persisted by name (Config valueOf).
-keep class dev.lobha.remapper.Trigger { *; }
-keep class dev.lobha.remapper.RearTextStyle { *; }

# Strip debug logging (and its string building) from release builds.
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
    public static int i(...);
}

# The accessibility service, boot receiver, Quick Settings tile and resume
# receiver are instantiated by the system by name from the manifest.
-keep class dev.lobha.remapper.service.KeyAccessibilityService { *; }
-keep class dev.lobha.remapper.service.BootReceiver { *; }
-keep class dev.lobha.remapper.service.PaymentTileService { *; }
-keep class dev.lobha.remapper.service.PaymentResumeReceiver { *; }
