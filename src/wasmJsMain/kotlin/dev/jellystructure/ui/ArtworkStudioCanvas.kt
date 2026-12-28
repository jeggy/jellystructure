@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import kotlin.js.JsAny

/**
 * DEB-10847 — the studio's `<canvas>` and pointer bridges. Small `js()` helpers, because Kotlin/Wasm's DOM types do not carry the 2D context.
 * The crop, Fit and Erase maths are in commonMain (`ArtworkCrop`, `ArtworkErase`) and tested there; these only move pixels.
 */

internal fun asLoadImg(url: String, done: (JsAny?) -> Unit): Unit =
    js("{ const i = new Image(); i.onload = () => done(i); i.onerror = () => done(null); i.src = url; }")

internal fun asCanvas(w: Int, h: Int): JsAny = js("{ const c = document.createElement('canvas'); c.width = w; c.height = h; return c; }")
internal fun asDimW(o: JsAny): Int = js("(o.naturalWidth || o.width)")
internal fun asDimH(o: JsAny): Int = js("(o.naturalHeight || o.height)")

internal fun asDraw(dst: JsAny, src: JsAny, sx: Double, sy: Double, sw: Double, sh: Double, dx: Double, dy: Double, dw: Double, dh: Double): Unit =
    js("{ const g = dst.getContext('2d'); g.imageSmoothingEnabled = true; g.imageSmoothingQuality = 'high'; g.drawImage(src, sx, sy, sw, sh, dx, dy, dw, dh); }")

internal fun asFill(dst: JsAny, color: String, x: Double, y: Double, w: Double, h: Double): Unit =
    js("{ const g = dst.getContext('2d'); g.fillStyle = color; g.fillRect(x, y, w, h); }")

/** A band that takes [edge] where it meets the picture and fades toward the outside (FR-13.1, *Edge colours*). */
internal fun asFadeBand(dst: JsAny, edge: String, x: Double, y: Double, w: Double, h: Double, vertical: Boolean, edgeAtEnd: Boolean): Unit =
    js("""{ const g = dst.getContext('2d');
        const gr = vertical ? g.createLinearGradient(0, edgeAtEnd ? y + h : y, 0, edgeAtEnd ? y : y + h)
                            : g.createLinearGradient(edgeAtEnd ? x + w : x, 0, edgeAtEnd ? x : x + w, 0);
        gr.addColorStop(0, edge); gr.addColorStop(1, 'rgba(0,0,0,0.55)');
        g.fillStyle = edge; g.fillRect(x, y, w, h); g.fillStyle = gr; g.fillRect(x, y, w, h); }""")

/** The average colour of one strip of [src], as a CSS colour. */
internal fun asAvg(src: JsAny, sx: Double, sy: Double, sw: Double, sh: Double): String =
    js("""{ const c = document.createElement('canvas'); c.width = 1; c.height = 1; const g = c.getContext('2d');
        g.imageSmoothingEnabled = true; g.drawImage(src, sx, sy, Math.max(1, sw), Math.max(1, sh), 0, 0, 1, 1);
        const d = g.getImageData(0, 0, 1, 1).data; return 'rgb(' + d[0] + ',' + d[1] + ',' + d[2] + ')'; }""")

/** The Fit blur: the picture scaled to cover, shrunk to a tiny copy and drawn back up. No `ctx.filter`, which Safari lacks. */
internal fun asBlurCover(dst: JsAny, src: JsAny): Unit =
    js("""{ const W = dst.width, H = dst.height, sw = src.naturalWidth || src.width, sh = src.naturalHeight || src.height;
        const k = Math.max(W / sw, H / sh), cw = sw * k, ch = sh * k;
        const t = document.createElement('canvas'); t.width = Math.max(8, Math.round(W / 40)); t.height = Math.max(8, Math.round(H / 40));
        const tg = t.getContext('2d'); tg.imageSmoothingEnabled = true;
        tg.drawImage(src, 0, 0, sw, sh, (t.width - cw * t.width / W) / 2, (t.height - ch * t.height / H) / 2, cw * t.width / W, ch * t.height / H);
        const g = dst.getContext('2d'); g.imageSmoothingEnabled = true; g.imageSmoothingQuality = 'high'; g.drawImage(t, 0, 0, W, H);
        g.fillStyle = 'rgba(0,0,0,0.25)'; g.fillRect(0, 0, W, H); }""")

/** A 64 x 64 copy of the picture under the crop, for the swatches (FR-10.1). */
internal fun asSwatchPixels(src: JsAny, sx: Double, sy: Double, sw: Double, sh: Double): JsAny =
    js("{ const c = document.createElement('canvas'); c.width = 64; c.height = 64; const g = c.getContext('2d'); g.drawImage(src, sx, sy, sw, sh, 0, 0, 64, 64); return g.getImageData(0, 0, 64, 64).data; }")

internal fun asByte(data: JsAny, i: Int): Int = js("data[i]")
internal fun asSetByte(bytes: JsAny, i: Int, v: Int): Unit = js("{ bytes[i] = v; }")
internal fun asToBlob(cv: JsAny, type: String, quality: Double, done: (JsAny?) -> Unit): Unit = js("cv.toBlob(b => done(b), type, quality)")

internal fun asUpload(url: String, target: String, blob: JsAny, filename: String, recipe: String, done: (Int, String) -> Unit): Unit =
    js("""{ const fd = new FormData(); fd.append('target', target); fd.append('recipe', recipe); fd.append('file', blob, filename);
        fetch(url, { method: 'POST', body: fd, credentials: 'same-origin' })
          .then(r => r.text().then(t => done(r.status, t))).catch(() => done(0, '')); }""")

internal fun asUploadFile(url: String, input: JsAny, done: (Int, String) -> Unit): Unit =
    js("""{ const f = input.files && input.files[0]; if (!f) { done(0, ''); return; }
        const fd = new FormData(); fd.append('file', f, f.name);
        fetch(url, { method: 'POST', body: fd, credentials: 'same-origin' })
          .then(r => r.text().then(t => done(r.status, t))).catch(() => done(0, '')); }""")

// Erase: one region at a quarter of the size, read and written a byte at a time (a few thousand calls, never the whole picture).
internal fun asRegion(src: JsAny, rx: Int, ry: Int, rw: Int, rh: Int, cw: Int, ch: Int): JsAny =
    js("{ const c = document.createElement('canvas'); c.width = cw; c.height = ch; const g = c.getContext('2d'); g.imageSmoothingEnabled = true; g.drawImage(src, rx, ry, rw, rh, 0, 0, cw, ch); return c; }")
internal fun asData(c: JsAny): JsAny = js("c.getContext('2d').getImageData(0, 0, c.width, c.height)")
internal fun asBytes(d: JsAny): JsAny = js("d.data")
internal fun asPut(c: JsAny, d: JsAny): Unit = js("c.getContext('2d').putImageData(d, 0, 0)")

/** Scales the solved coarse copy back over its region and copies it into [dst] inside the erase rectangle only, with the light grain `ArtworkErase.grain` describes. */
internal fun asComposite(dst: JsAny, coarse: JsAny, rx: Int, ry: Int, rw: Int, rh: Int, x0: Int, y0: Int, x1: Int, y1: Int, grain: Double): Unit =
    js("""{ const t = document.createElement('canvas'); t.width = rw; t.height = rh; const tg = t.getContext('2d');
        tg.imageSmoothingEnabled = true; tg.imageSmoothingQuality = 'high'; tg.drawImage(coarse, 0, 0, rw, rh);
        const w = x1 - x0, h = y1 - y0; const d = tg.getImageData(x0 - rx, y0 - ry, w, h);
        for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
          let n = ((x0 + x) * 374761393 + (y0 + y) * 668265263) | 0; n = Math.imul(n ^ (n >>> 13), 1274126177); n = n ^ (n >>> 16);
          const gr = (((n & 0xffff) / 65535) * 2 - 1) * grain, i = (y * w + x) * 4;
          d.data[i] += gr; d.data[i + 1] += gr; d.data[i + 2] += gr; d.data[i + 3] = 255;
        }
        dst.getContext('2d').putImageData(d, x0, y0); }""")

/** One pointer helper for the crop box, its handles and the erase rectangle: a mouse, one finger, and a two-finger pinch (FR-3.2). */
internal fun asPointer(el: JsAny, cb: (String, Double, Double, Double) -> Unit): Unit =
    js("""{ el.style.touchAction = 'none'; const pts = new Map(); let d0 = 0;
        el.addEventListener('pointerdown', e => { el.setPointerCapture(e.pointerId); pts.set(e.pointerId, [e.clientX, e.clientY]);
          if (pts.size === 2) { const a = [...pts.values()]; d0 = Math.hypot(a[0][0] - a[1][0], a[0][1] - a[1][1]); cb('pinchstart', 0, 0, 1); }
          else if (pts.size === 1) cb('down', e.clientX, e.clientY, 1); e.preventDefault(); e.stopPropagation(); });
        el.addEventListener('pointermove', e => { if (!pts.has(e.pointerId)) return; pts.set(e.pointerId, [e.clientX, e.clientY]);
          if (pts.size === 2) { const a = [...pts.values()]; cb('pinch', 0, 0, Math.hypot(a[0][0] - a[1][0], a[0][1] - a[1][1]) / (d0 || 1)); }
          else if (pts.size === 1) cb('move', e.clientX, e.clientY, 1); });
        const up = e => { if (!pts.has(e.pointerId)) return; pts.delete(e.pointerId); if (pts.size === 0) cb('up', e.clientX, e.clientY, 1); };
        el.addEventListener('pointerup', up); el.addEventListener('pointercancel', up); }""")

internal fun asRect(el: JsAny): String = js("{ const r = el.getBoundingClientRect(); return r.left + ',' + r.top + ',' + r.width + ',' + r.height; }")
internal fun asLockScroll(on: Boolean): Unit = js("{ document.body.style.overflow = on ? 'hidden' : ''; }")
internal fun asOnResize(cb: () -> Unit): Unit = js("window.addEventListener('resize', cb)")
internal fun asFieldFocused(rootId: String): Boolean = js("{ const a = document.activeElement, r = document.getElementById(rootId); return !!(a && r && r.contains(a) && /^(INPUT|TEXTAREA|SELECT)\$/.test(a.tagName)); }")
