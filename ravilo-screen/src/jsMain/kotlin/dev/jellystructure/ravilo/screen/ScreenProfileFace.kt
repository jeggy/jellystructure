package dev.jellystructure.ravilo.screen

import org.w3c.dom.HTMLElement

/**
 * DEB-6629 (DEB-2596 FR-1; DEB-5852) — the no-photo face of a viewer on Samsung: initials from the display name on a gradient picked
 * by a hash of the user id, so a viewer's colour is the same here as on Android TV. Port of `ProfileFace.kt`'s `ProfileRamp`,
 * `profileRampIndex` and `profileInitials`, which are the design's `AV_RAMP` / `gradientFor()`; the ramp is in the design's order.
 */
private val PROFILE_RAMP = listOf(
    "#7B6EF0" to "#3FB6F5",
    "#19D6C6" to "#2A8CF0",
    "#F5B542" to "#E0792F",
    "#E0567A" to "#7B6EF0",
    "#E0639A" to "#B15CD0",
    "#2DD49A" to "#12A3A0",
)

/** `h = h * 31 + code` over UTF-16 code units in 32-bit unsigned arithmetic, like JS `>>> 0`. */
internal fun profileRampIndex(userId: String): Int {
    var h = 0u
    for (c in userId) h = h * 31u + c.code.toUInt()
    return (h % PROFILE_RAMP.size.toUInt()).toInt()
}

/** A CSS `linear-gradient` on the 145° line, first colour top-left, as `ProfileFace` draws it. */
internal fun profileGradient(userId: String): String {
    val (from, to) = PROFILE_RAMP[profileRampIndex(userId)]
    return "linear-gradient(145deg, $from, $to)"
}

/** One letter for a single word, first-of-first plus first-of-last for two or more; a word with no letter or digit is dropped; nothing at all gives `?`. */
internal fun profileInitials(displayName: String): String {
    val words = displayName.split(' ', '\t', '\n', '\r', '\u000B', '\u000C', ' ')
        .map { word -> word.filter { it.isLetterOrDigit() } }
        .filter { it.isNotEmpty() }
    if (words.isEmpty()) return "?"
    val first = words.first()[0].uppercaseChar()
    return if (words.size == 1) first.toString() else "$first${words.last()[0].uppercaseChar()}"
}

/**
 * Draws [profile]'s face into [face]: the initials as `data-initial` (screen.css draws them with `::before`, so the face holds no
 * text and an element's `textContent` stays its name) and the viewer's gradient as its background.
 */
internal fun drawProfileFace(face: HTMLElement, profile: ScreenProfile) {
    face.textContent = ""
    face.setAttribute("data-initial", profileInitials(profile.displayName))
    face.style.backgroundImage = profileGradient(profile.userId)
}
