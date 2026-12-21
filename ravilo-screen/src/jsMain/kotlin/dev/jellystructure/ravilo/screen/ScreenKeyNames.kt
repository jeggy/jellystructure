package dev.jellystructure.ravilo.screen

/**
 * DEB-9856 (restores DEB-4654 FR-4 at FR-13's floor) — `KeyboardEvent.key` arrived in Chromium 51 and Tizen 3.0's engine is 47: a
 * keydown there carries `keyCode` only, so every `event.key == "ArrowLeft"` in this app was false on a 2017 set and the arrows did
 * nothing outside the setup screen. This is the name each handler asks for, from the code the remote sends. The media codes are
 * Tizen's own (`tizen.tvinputdevice`); a code no handler names is `Unidentified`, the standard's word for it, never null.
 */
internal fun keyNameOf(keyCode: Int): String = when (keyCode) {
    8 -> "Backspace"
    13 -> "Enter"
    27 -> "Escape"
    37 -> "ArrowLeft"
    38 -> "ArrowUp"
    39 -> "ArrowRight"
    40 -> "ArrowDown"
    in 48..57 -> (keyCode - 48).toString()
    19 -> "MediaPause"
    412 -> "MediaRewind"
    413 -> "MediaStop"
    415 -> "MediaPlay"
    417 -> "MediaFastForward"
    10009 -> "XF86Back"
    10252 -> "MediaPlayPause"
    else -> "Unidentified"
}

/**
 * Only on an engine whose keydown has no `key`, gives `KeyboardEvent.prototype` one that answers [keyNameOf], so no handler reads the
 * code itself and a new handler cannot forget to. On Tizen 4.0 and later (Chromium 56 and up) it changes nothing. Called before any
 * listener is added.
 */
internal fun installKeyNames() {
    val install: dynamic = js(
        """(function (name) {
            if (typeof KeyboardEvent === 'undefined' || 'key' in KeyboardEvent.prototype) return;
            Object.defineProperty(KeyboardEvent.prototype, 'key', { configurable: true, get: function () { return name(this.keyCode); } });
        })""",
    )
    install(::keyNameOf)
}
