package dev.jellystructure.shared

// DEB-10369 — the Samsung screen build is served by the backend, which writes its own version into the bundle as `window.__RAVILO_VERSION__`
// (ScreenBuildRoutes.kt) because the image is built without it. `undefined` where nothing does (the packed build, the cast receiver), which
// reads as null here and falls through to the compiled BuildInfo, as before.
private fun jsRaviloVersion(): String? = js("window.__RAVILO_VERSION__")

internal actual fun runtimeVersionOverride(): String? = jsRaviloVersion()
