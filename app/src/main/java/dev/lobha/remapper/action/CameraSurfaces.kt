package dev.lobha.remapper.action

/**
 * One OEM camera surface: the camera package plus any concrete
 * shutter view ids that package is known to use. Adding a brand's
 * camera now means adding one row here — both halves of the feature
 * (the is-a-camera verdict in [CameraKey] and shutter-node matching
 * in [ShutterMatcher]) read this table instead of restating brand
 * lists. Packages without known ids still match through the generic
 * id-substring/label policy in [ShutterMatcher].
 */
internal data class CameraSurface(
    val packageName: String,
    val knownShutterIds: List<String> = emptyList(),
)

internal object CameraSurfaces {

    val surfaces: List<CameraSurface> = listOf(
        CameraSurface(
            "com.nothing.camera",
            listOf(
                "com.nothing.camera:id/photo_shutter_button_photo",
                "com.nothing.camera:id/shutter_button_video_start",
                "com.nothing.camera:id/shutter_button_video_stop",
            ),
        ),
        CameraSurface(
            "com.android.camera2",
            listOf("com.android.camera2:id/shutter_button"),
        ),
        CameraSurface(
            "com.google.android.GoogleCamera",
            listOf("com.google.android.GoogleCamera:id/shutter_button"),
        ),
        CameraSurface(
            "com.sec.android.app.camera",
            listOf("com.sec.android.app.camera:id/shutter_button"),
        ),
        // No concrete ids published for these; generic matching +
        // intent discovery carry them. Best-effort seeds only.
        CameraSurface("com.android.camera"),
        CameraSurface("com.oneplus.camera"),
        CameraSurface("com.miui.camera"),
    )

    /** Seed camera packages for discovery (intent handlers are added on top). */
    val knownPackages: Set<String> = surfaces.map { it.packageName }.toSet()

    /** Concrete shutter ids in table order: earlier surfaces win ties. */
    val knownShutterIds: List<String> = surfaces.flatMap { it.knownShutterIds }

    fun surfaceForPackage(packageName: String?): CameraSurface? =
        surfaces.firstOrNull { it.packageName == packageName }

    fun isKnownCameraPackage(packageName: String?): Boolean =
        packageName != null && packageName in knownPackages

    /**
     * Exact shutter descriptions (already lowercased). English first;
     * the localized entries are the common camera-app wordings for
     * "take photo"/"shutter" in languages whose camera apps are
     * otherwise invisible to the matcher.
     */
    val exactDescriptions: Set<String> = setOf(
        "take photo", "take picture", "take selfie", "shutter", "capture",
        "start video", "stop video", "stop recording", "record video", "take video",
        "tomar foto", "tomar una foto", "sacar foto", "obturador",
        "prendre une photo", "déclencheur",
        "foto aufnehmen", "auslösen", "auslöser",
        "scatta foto", "scattare foto", "otturatore",
        "tirar foto", "tirar uma foto", "obturador",
        "फोटो लें", "तस्वीर लें", "कैप्चर करें",
        "التقاط صورة", "تصوير",
    )

    /** Description prefixes that count as loose shutter matches. */
    val looseDescriptionPrefixes: List<String> = listOf(
        "take photo", "take picture", "start video", "stop video", "stop recording",
        "tomar foto", "prendre une photo", "foto aufnehmen", "scatta", "tirar foto",
        "التقاط",
    )

    /** Substrings that count as loose shutter matches. */
    val looseDescriptionContains: List<String> = listOf("shutter", "obturador", "déclencheur", "otturatore")

    /** View-id substrings that count as immediate shutter matches. */
    val shutterIdSubstrings: List<String> = listOf("shutter", "capture_button")
}
