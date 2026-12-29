import { test, expect } from "@playwright/test";

// Phase 247 (FR-247-2) — the actual ravilo-screen.js bundle (R264/R269), loaded from its own real HTTP
// origin (never the backend's — that's the whole point: a sideloaded Tizen widget never runs on the
// backend's own origin either), driven through R269's setup screen exactly as a household would. This
// is the test that reproduces the phase's headline finding end to end in the product's own code, not
// just via curl/raw headers (see ravilo-screen-cors.spec.ts for the header-level regression coverage).
//
// `app`'s CORS_ALLOWED_ORIGINS in docker-compose.test.yml deliberately does NOT include ravilo-screen's
// origin — a real household never could add it either, since a sideloaded widget has no conventional
// https://<host> origin an admin would know to type in (see the spec's "What is wrong" section). So the
// setup screen's own health probe is expected to fail here today, and this test asserts on the exact,
// real, misleading symptom that produces: the setup screen never advances, and its hint text becomes
// indistinguishable from "you typed the wrong address" — even though the address is exactly right.

const SCREEN_URL = process.env.RAVILO_SCREEN_URL ?? "http://localhost:8083";
const APP_URL_FROM_SCREEN = process.env.APP_URL_FROM_SCREEN ?? "http://app:9505";

// ReceiverCore.kt's English "setup_not_found" string, verbatim (curly apostrophe included) — the
// headless browser's reported navigator.language is "en-US" in both this stack's Docker image and a
// local run, which Screen.kt's main() strips to "en" with no server yet to override it (R269 FR-R269-9).
const SETUP_NOT_FOUND_EN = "There’s no Ravilo server at that address";

test("the Tizen receiver starts without globalThis (FR-13)", async ({ page }) => {
  test.setTimeout(30_000);

  const pageErrors: string[] = [];
  page.on("pageerror", (err) => pageErrors.push(err.message));
  await page.addInitScript(() => {
    if (!Reflect.deleteProperty(window, "globalThis")) {
      throw new Error("Could not simulate Chromium 63 without globalThis");
    }
  });

  await page.goto(SCREEN_URL, { waitUntil: "domcontentloaded", timeout: 10_000 });
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);
  await expect(page.locator("#setupTitle")).toHaveText("Where is Ravilo?");
  expect(pageErrors).toEqual([]);
});

test("the setup screen draws the real Ravilo mark from the widget (DEB-4818, FR-18)", async ({ page }) => {
  test.setTimeout(30_000);

  const requests: string[] = [];
  page.on("request", (req) => requests.push(req.url()));

  await page.goto(SCREEN_URL, { waitUntil: "domcontentloaded", timeout: 10_000 });
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);

  // An <img> that decoded, not a CSS gradient box: naturalWidth stays 0 for a missing or broken file.
  const mark = page.locator("#setup img.mark");
  await expect(mark).toBeVisible();
  await expect.poll(() => mark.evaluate((el) => (el as HTMLImageElement).naturalWidth)).toBeGreaterThan(0);
  // Packed in the widget: served from the screen's own origin, never from a server the household typed.
  expect(new URL(await mark.evaluate((el) => (el as HTMLImageElement).src)).origin).toBe(new URL(SCREEN_URL).origin);
});

test("the shell bar and the auth screens carry the packed Ravilo mark, not plain text (DEB-4833, FR-18)", async ({ page }) => {
  test.setTimeout(30_000);

  await page.goto(SCREEN_URL, { waitUntil: "domcontentloaded", timeout: 10_000 });
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);

  // These screens are hidden until a session exists; an <img> loads regardless, so naturalWidth proves the file decoded.
  for (const selector of ["#shell .shell-brand img", "#signin .auth-brand img", "#profile-picker .auth-brand img"]) {
    const img = page.locator(selector);
    await expect(img).toHaveCount(1);
    await expect.poll(() => img.evaluate((el) => (el as HTMLImageElement).naturalWidth), { message: selector }).toBeGreaterThan(0);
  }
});

test("the Tizen receiver starts on an engine whose RegExp rejects the u flag (DEB-6206, DEB-4654 FR-13)", async ({ page }) => {
  test.setTimeout(30_000);

  const pageErrors: string[] = [];
  page.on("pageerror", (err) => pageErrors.push(err.message));
  // Chromium 47 (Tizen 3.0) has no `u` (50): `new RegExp(x, "gu")` throws. Installed before any page script runs, so
  // regexp-u-shim.js is what has to make the bundle's first line survive; without it the screen stays black.
  await page.addInitScript(() => {
    const Real = window.RegExp;
    const Old = function (pattern: unknown, flags?: string) {
      if (flags !== undefined && String(flags).includes("u")) {
        throw new SyntaxError(`Invalid flags supplied to RegExp constructor '${flags}'`);
      }
      return new Real(pattern as string, flags);
    } as unknown as RegExpConstructor;
    Old.prototype = Real.prototype;
    window.RegExp = Old;
  });

  await page.goto(SCREEN_URL, { waitUntil: "domcontentloaded", timeout: 10_000 });
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);
  await expect(page.locator("#setupTitle")).toHaveText("Where is Ravilo?");
  expect(await page.evaluate(() => new RegExp("a", "gu").flags)).toBe("g");
  expect(pageErrors).toEqual([]);
});

test("the Tizen widget sends its setup probe without AbortController (DEB-4727, FR-13)", async ({ page }) => {
  test.setTimeout(30_000);

  const pageErrors: string[] = [];
  page.on("pageerror", (err) => pageErrors.push(err.message));
  // Chromium 63 has no AbortController (66). Removed before any page script runs, so abort-polyfill.js is
  // what has to supply it; without it the Ktor fetch engine throws and no request ever leaves the page.
  await page.addInitScript(() => {
    if (!Reflect.deleteProperty(window, "AbortController") || !Reflect.deleteProperty(window, "AbortSignal")) {
      throw new Error("Could not simulate Chromium 63 without AbortController");
    }
  });
  const probes: string[] = [];
  page.on("request", (req) => {
    if (req.url().endsWith("/api/health")) probes.push(req.method());
  });

  await page.goto(SCREEN_URL, { waitUntil: "domcontentloaded", timeout: 10_000 });
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);
  await page.locator("#setupHost").fill(APP_URL_FROM_SCREEN);
  await page.locator("#setupConnect").click();

  await expect.poll(() => probes.length, { timeout: 15_000 }).toBeGreaterThan(0);
  expect(await page.evaluate(() => typeof window.AbortController)).toBe("function");
  expect(pageErrors).toEqual([]);
});

test("a sideloaded screen pointed at the real backend gets stuck on setup (phase 247)", async ({ page }) => {
  test.setTimeout(30_000); // hard backstop — this must never hang the job (see ravilo-web.spec.ts)

  const pageErrors: string[] = [];
  page.on("pageerror", (err) => pageErrors.push(err.message));

  await page.goto(SCREEN_URL, { waitUntil: "domcontentloaded", timeout: 10_000 });

  // No server address is stored yet ⇒ Screen.kt's main() shows #setup (R269's one exception to the
  // no-navigation rule). Note #idle's "on" class is baked into index.html's static markup (a JS-off
  // fallback) and stays present the whole time regardless of app state — show() never touches #setup or
  // clears #idle's default, so #setup's own "on" class (added only by runServerSetup(), never present
  // in the raw HTML) is the one reliable signal of "still on the setup screen" here.
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);

  const hint = page.locator("#setupHint");

  await page.locator("#setupHost").fill(APP_URL_FROM_SCREEN);
  await page.locator("#setupConnect").click();

  // tryConnect() sets the hint to "setup_trying" immediately, then awaits the /api/health probe.
  // Auto-retrying expect (not a fixed sleep) — resolves as soon as the real network round trip
  // actually finishes, whatever its outcome.
  //
  // The finding: setup never advances (CORS refused the probe before it could ever return true), the
  // hint text is word-for-word indistinguishable from "you typed the wrong address" even though the
  // address is exactly right (runServerSetup()'s catch-all in Screen.kt treats a CORS failure and a
  // genuinely wrong address identically — see the phase's spec), and the address the household typed
  // is kept on screen, not cleared.
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);
  await expect(hint).toHaveText(SETUP_NOT_FOUND_EN, { timeout: 15_000 });
  await expect(page.locator("#setupHost")).toHaveValue(APP_URL_FROM_SCREEN);

  expect(pageErrors).toEqual([]);
});

test("the remote drives the setup screen: focus on open, Up/Down, OK (DEB-4817, DEB-4654 FR-4)", async ({ page }) => {
  test.setTimeout(30_000);

  const pageErrors: string[] = [];
  page.on("pageerror", (err) => pageErrors.push(err.message));
  const probes: string[] = [];
  page.on("request", (req) => {
    if (req.url().endsWith("/api/health")) probes.push(req.url());
  });
  const focusedId = () => page.evaluate(() => document.activeElement?.id ?? "");
  // Tizen 5's Chromium 56 may leave `key` empty for the remote, so the keys are also sent by key code only.
  const remoteKey = (keyCode: number) =>
    page.evaluate((code) => {
      window.dispatchEvent(new KeyboardEvent("keydown", { keyCode: code, bubbles: true } as KeyboardEventInit));
    }, keyCode);

  await page.goto(SCREEN_URL, { waitUntil: "domcontentloaded", timeout: 10_000 });
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);

  // The field is focused on open as the TV's face a viewer can see across the room, with nothing drawn outside it
  // (DEB-11324 FR-4, FR-11). The fill's colour is the theme's call (DEB-11467 FR-13), so only "moved off the resting
  // fill, ink dark, no shadow" is pinned.
  const face = (id: string) =>
    page.locator(`#${id}`).evaluate((el) => {
      const s = getComputedStyle(el);
      return { bg: s.backgroundColor, ink: s.color, shadow: s.boxShadow };
    });
  await expect.poll(focusedId).toBe("setupHost");
  const connectAtRest = await face("setupConnect");
  const hostFocused = await face("setupHost");
  expect(hostFocused.shadow).toBe("none");
  expect(hostFocused.ink).toBe("rgb(10, 12, 19)");
  expect(hostFocused.bg).not.toBe("rgba(255, 255, 255, 0.06)");

  // OK on the field is Tizen's (it raises the IME): it never probes.
  await page.keyboard.press("Enter");
  await remoteKey(13);
  expect(probes).toEqual([]);

  await page.keyboard.press("ArrowDown");
  expect(await focusedId()).toBe("setupConnect");
  const connectFocused = await face("setupConnect");
  expect(connectFocused.shadow).toBe("none");
  expect(connectFocused.ink).toBe("rgb(10, 12, 19)");
  expect(connectFocused.bg).not.toBe(connectAtRest.bg);
  await page.keyboard.press("ArrowUp");
  expect(await focusedId()).toBe("setupHost");
  await remoteKey(40);
  expect(await focusedId()).toBe("setupConnect");
  await remoteKey(38);
  expect(await focusedId()).toBe("setupHost");

  // OK on Forbind probes once, by key and by key code; a refusal keeps the text and returns to the field.
  await page.locator("#setupHost").fill("http://127.0.0.1:9");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await expect.poll(() => probes.length, { timeout: 15_000 }).toBe(1);
  await expect(page.locator("#setupHint")).toHaveText(SETUP_NOT_FOUND_EN, { timeout: 15_000 });
  await expect(page.locator("#setupHost")).toHaveValue("http://127.0.0.1:9");
  expect(await focusedId()).toBe("setupHost");

  await remoteKey(40);
  await remoteKey(13);
  await expect.poll(() => probes.length, { timeout: 15_000 }).toBe(2);
  await expect(page.locator("#setupHint")).toHaveText(SETUP_NOT_FOUND_EN, { timeout: 15_000 });
  expect(await focusedId()).toBe("setupHost");

  expect(pageErrors).toEqual([]);
});
