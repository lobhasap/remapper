# ActionType is persisted by name in SharedPreferences, and the JSON codec
# looks entries up with ActionType.entries. Keep the names and members.
-keep class dev.lobha.remapper.ActionType { *; }

# The accessibility service and boot receiver are referenced from the manifest,
# but keeping the rule here makes it explicit if the manifest ever changes.
-keep class dev.lobha.remapper.service.KeyAccessibilityService { *; }
-keep class dev.lobha.remapper.service.BootReceiver { *; }
