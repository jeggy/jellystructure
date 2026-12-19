import { test, expect, type Page, type Route } from "@playwright/test";
import { createHash } from "node:crypto";

// DEB-9215 (a-samsung-tv-takes-its-app-from-the-server FR-1, FR-4, FR-6..FR-8, FR-11) — the Samsung package's loader, run for real:
// loader.html in front of the REAL packed build (the ravilo-screen image's /srv), with a made-up server at https://tv.example whose
// /screen/** answers are fulfilled by the test. The decisions themselves are covered by ravilo-screen/test/loader.test.js; this proves the
// shell around them — the build is put into the packaged document, the cache survives a launch, a build that throws or stays silent is
// dropped for the packed one, and nothing is asked of a plain-HTTP server. What an emulator or a set does with IndexedDB and with the
// crypto it lacks is QA's, on the Tizen lab emulators.

const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";
const SERVER = "https://tv.example";

type Fake = { version: string; js: string; loaderMin?: number; corrupt?: boolean; wrongSize?: boolean; noHeader?: boolean };

const INDEX = `<!doctype html><html><head><link rel="stylesheet" href="screen.css"></head><body>
<div id="fake-build"></div><script>window.__fakeIndexInline = true;</script><script src="ravilo-screen.js"></script></body></html>`;
const CSS = "#fake-build { color: rgb(1, 2, 3); }";

function files(fake: Fake): Record<string, string> {
  return {
    "index.html": INDEX,
    "screen.css": CSS,
    "ravilo-screen.js": `window.__fakeBuild = ${JSON.stringify(fake.version)}; document.getElementById('fake-build').textContent = ${JSON.stringify(fake.version)}; ${fake.js}`,
  };
}

/** Serves `fake` as the server's screen build; counts the requests the loader makes. */
async function serve(page: Page, fake: () => Fake | null) {
  const hits = { manifest: 0, files: 0 };
  await page.route(`${SERVER}/screen/**`, async (route: Route) => {
    const url = new URL(route.request().url());
    const build = fake();
    const cors = { "access-control-allow-origin": "*", "access-control-expose-headers": "X-Ravilo-Screen" };
    if (!build) return route.fulfill({ status: 404, headers: cors, body: "" });
    const headers = build.noHeader ? cors : { ...cors, "x-ravilo-screen": "build" };
    const all = files(build);
    if (url.pathname === "/screen/manifest.json") {
      hits.manifest++;
      const entries = Object.entries(all).map(([path, text]) => ({
        path,
        size: Buffer.byteLength(text) + (build.wrongSize ? 1 : 0),
        sha256: build.corrupt ? "0".repeat(64) : createHash("sha256").update(text).digest("hex"),
      }));
      return route.fulfill({ status: 200, headers, contentType: "application/json", body: JSON.stringify({ version: build.version, loader_min: build.loaderMin ?? 1, files: entries }) });
    }
    hits.files++;
    const name = url.pathname.split("/").pop()!;
    if (!(name in all) || !url.pathname.startsWith(`/screen/${build.version}/`)) return route.fulfill({ status: 404, headers, body: "" });
    return route.fulfill({ status: 200, headers, contentType: "text/plain", body: all[name] });
  });
  // The packed build, signed in nowhere, only draws its sign-in screen; nothing of the made-up server's /api exists.
  await page.route(`${SERVER}/api/**`, (route) => route.abort());
  return hits;
}

async function open(page: Page, server: string | null = SERVER) {
  await page.addInitScript((s) => { if (s && !localStorage.getItem("ravilo.screen.serverUrl")) localStorage.setItem("ravilo.screen.serverUrl", s); }, server);
  await page.goto(`${SCREEN_URL}/loader.html`);
  await page.waitForFunction(() => !!(window as any).raviloLoader);
}

const loaderState = (page: Page) => page.evaluate(() => JSON.parse(localStorage.getItem("ravilo.loader") ?? "null"));
/** A poll across a restart: an evaluate that lands in the middle of a navigation reads as "not yet". */
const badList = (page: Page) => async () => { try { return (await loaderState(page))?.bad ?? []; } catch { return null; } };
const pending = (page: Page) => page.evaluate(() => (window as any).raviloLoader?.pending ?? null);
const check = (page: Page) => page.evaluate(() => (window as any).raviloLoader.check());
/** The packed build's first screen is up when the setup, sign-in or picker markup has been filled by the bundle. */
const packedUp = (page: Page) => page.waitForFunction(() => !!document.querySelector("#signin-title")?.textContent || !!document.querySelector("#setupTitle")?.textContent, null, { timeout: 15_000 });

test.describe("DEB-9215 — the Samsung loader", () => {
  test("FR-1/FR-3 — no cache: the packed build runs inside loader.html and the loader's object is there", async ({ page }) => {
    const errors: string[] = [];
    page.on("pageerror", (e) => errors.push(e.message));
    await open(page, null);
    await packedUp(page);
    const loader = await page.evaluate(() => {
      const l = (window as any).raviloLoader;
      return { api: l.api, pending: l.pending, booted: typeof l.booted, check: typeof l.check, reload: typeof l.reload, title: document.title, path: location.pathname };
    });
    expect(loader).toMatchObject({ api: 1, pending: null, booted: "function", check: "function", reload: "function", path: "/loader.html" });
    await expect.poll(() => page.evaluate(() => (window as any).raviloLoader.packageVersion)).toMatch(/^\d+\.\d+\.\d+$/);
    expect(errors).toEqual([]);
    // The packed build's own stylesheet was put in as <style> text, so the fonts and flags still resolve against the package.
    expect(await page.locator("head style").count()).toBeGreaterThanOrEqual(1);
    expect(await page.locator("head style").first().textContent()).toContain("@font-face");
    expect(await page.locator('link[rel="stylesheet"]').count()).toBe(0);
  });

  test("FR-11 — Settings ▸ About shows Package as MAJOR.MINOR under the loader", async ({ page }) => {
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "token-viewer" }]));
    });
    await page.goto(`${SCREEN_URL}/loader.html`);
    await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
    await page.keyboard.press("ArrowUp");
    for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");
    await expect(page.locator("#profile-menu")).toHaveClass(/\bon\b/);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect(page.locator("#set-title")).toBeVisible();
    const packageVersion = await page.evaluate(() => (window as any).raviloLoader.packageVersion as string);
    await expect(page.locator("#set-package-version")).toHaveText(packageVersion.split(".").slice(0, 2).join("."));
    await expect(page.locator("#set-package-version")).toHaveText(/^\d+\.\d+$/);
    await expect(page.locator("#set-package-version").locator("xpath=preceding-sibling::span")).toHaveText("Package");
  });

  test("FR-6/FR-4/FR-7 — a check downloads a different build; it runs at the next launch and a 30-minute return, never before", async ({ page }) => {
    const server = { fake: { version: "9.9.1", js: "window.raviloLoader.booted();" } as Fake | null };
    const hits = await serve(page, () => server.fake);
    await open(page);
    await packedUp(page);
    await check(page);
    await expect.poll(() => pending(page)).toBe("9.9.1");
    expect((await loaderState(page)).pending).toMatchObject({ version: "9.9.1", min: 1 });
    // The running build is untouched by a download.
    expect(await page.evaluate(() => (window as any).__fakeBuild)).toBeUndefined();

    // FR-7 — 29 minutes hidden: nothing; the build stays where it is.
    const hide = async (hidden: boolean, shiftMin = 0) => page.evaluate(([h, shift]) => {
      if (shift) { const real = Date.now; (Date as any).now = () => real() + (shift as number) * 60_000; }
      Object.defineProperty(document, "hidden", { configurable: true, get: () => h });
      Object.defineProperty(document, "visibilityState", { configurable: true, get: () => (h ? "hidden" : "visible") });
      document.dispatchEvent(new Event("visibilitychange"));
    }, [hidden, shiftMin] as const);
    await hide(true);
    await hide(false, 29);
    await page.waitForTimeout(1500);
    expect(await page.evaluate(() => (window as any).__fakeBuild)).toBeUndefined();
    expect(await pending(page)).toBe("9.9.1");

    // 31 minutes hidden: the page restarts into the pending build.
    await hide(true);
    await Promise.all([page.waitForEvent("load"), hide(false, 31)]);
    await expect(page.locator("#fake-build")).toHaveText("9.9.1");
    expect(await page.evaluate(() => (window as any).__fakeIndexInline)).toBe(true);
    expect(await page.evaluate(() => getComputedStyle(document.getElementById("fake-build")!).color)).toBe("rgb(1, 2, 3)");
    expect(await pending(page)).toBeNull();
    expect((await loaderState(page)).active).toMatchObject({ version: "9.9.1" });
    expect(await page.locator("#setup").count()).toBe(0);   // the packed build's markup is not there beside it

    // FR-4 — the cached build runs on the next launch with no network at all.
    const requests = hits.manifest + hits.files;
    await page.unroute(`${SERVER}/screen/**`);
    await page.route(`${SERVER}/screen/**`, (route) => route.abort());
    await page.reload();
    await expect(page.locator("#fake-build")).toHaveText("9.9.1");
    expect(hits.manifest + hits.files).toBe(requests);
  });

  test("FR-6 — a check that is not for this loader leaves everything as it was", async ({ page }) => {
    const server = { fake: null as Fake | null };
    const hits = await serve(page, () => server.fake);
    await open(page);
    await packedUp(page);
    const subtle = await page.evaluate(() => !!(window.crypto && window.crypto.subtle));
    for (const [name, fake] of [
      ["an older server's 404", null],
      ["a portal's 200 with no X-Ravilo-Screen", { version: "9.9.3", js: "", noHeader: true }],
      ["a loader_min above api", { version: "9.9.3", js: "", loaderMin: 2 }],
      ["a file that does not match its size", { version: "9.9.3", js: "", wrongSize: true }],
      // crypto.subtle exists only in a secure context (localhost, https); the CI stack's http://screen origin has none, and the size then stands alone.
      ...(subtle ? [["a file that does not match its hash", { version: "9.9.3", js: "", corrupt: true }] as [string, Fake]] : []),
    ] as [string, Fake | null][]) {
      server.fake = fake;
      await check(page);
      await page.waitForTimeout(700);
      expect(await pending(page), name).toBeNull();
      expect((await loaderState(page))?.active ?? null, name).toBeNull();
    }
    expect(hits.manifest).toBeGreaterThan(0);
  });

  test("FR-6 — where the engine has no crypto.subtle the size stands alone", async ({ page }) => {
    await page.addInitScript(() => { try { Object.defineProperty(window.crypto, "subtle", { value: undefined, configurable: true }); } catch { /* already absent */ } });
    const server = { fake: { version: "9.9.8", js: "window.raviloLoader.booted();", corrupt: true } as Fake | null };
    await serve(page, () => server.fake);
    await open(page);
    await packedUp(page);
    expect(await page.evaluate(() => !!(window.crypto && window.crypto.subtle))).toBe(false);
    server.fake = { version: "9.9.8", js: "", wrongSize: true };
    await check(page);
    await page.waitForTimeout(700);
    expect(await pending(page)).toBeNull();   // a wrong size is still refused
    server.fake = { version: "9.9.8", js: "window.raviloLoader.booted();", corrupt: true };
    await check(page);
    await expect.poll(() => pending(page)).toBe("9.9.8");   // a wrong hash cannot be seen, so the build is taken, as FR-6 says
  });

  test("FR-6 — a plain-HTTP server is never asked for code", async ({ page }) => {
    let asked = 0;
    await page.route("http://tv.example/screen/**", (route) => { asked++; return route.abort(); });   // the packed build's own /api calls are not the loader's
    await page.route("http://tv.example/api/**", (route) => route.abort());
    await open(page, "http://tv.example");
    await packedUp(page);
    await check(page);
    await page.waitForTimeout(700);
    expect(asked).toBe(0);
    expect(await pending(page)).toBeNull();
  });

  test("FR-8 — a build that throws before booted() is dropped, the packed build runs, and the bad version never returns", async ({ page }) => {
    const server = { fake: { version: "9.9.4", js: "throw new Error('boom');" } as Fake | null };
    const hits = await serve(page, () => server.fake);
    await open(page);
    await packedUp(page);
    await check(page);
    await expect.poll(() => pending(page)).toBe("9.9.4");
    await page.reload();   // the pending build starts, throws, and the loader restarts into the packed build
    await expect.poll(badList(page), { timeout: 15_000 }).toEqual(["9.9.4"]);
    await packedUp(page);
    expect(await page.evaluate(() => (window as any).__fakeBuild)).toBeUndefined();
    expect((await loaderState(page)).active).toBeNull();
    await expect(page.locator("#fake-build")).toHaveCount(0);
    // It is marked, so a check that sees the same version stops without a download.
    const before = hits.files;
    await check(page);
    await page.waitForTimeout(700);
    expect(hits.files).toBe(before);
    expect(await pending(page)).toBeNull();
    // The next different version is taken.
    server.fake = { version: "9.9.5", js: "window.raviloLoader.booted();" };
    await check(page);
    await expect.poll(() => pending(page)).toBe("9.9.5");
  });

  test("FR-8 — a build that never calls booted() is dropped after 20 s", async ({ page }) => {
    test.setTimeout(90_000);
    const server = { fake: { version: "9.9.6", js: "/* never boots */" } as Fake | null };
    await serve(page, () => server.fake);
    await open(page);
    await packedUp(page);
    await check(page);
    await expect.poll(() => pending(page)).toBe("9.9.6");
    await page.reload();
    await expect(page.locator("#fake-build")).toHaveText("9.9.6");
    await page.waitForTimeout(15_000);
    expect((await loaderState(page)).bad).toEqual([]);   // not yet: the budget is 20 s
    await expect.poll(badList(page), { timeout: 15_000 }).toEqual(["9.9.6"]);
    await packedUp(page);
    await expect(page.locator("#fake-build")).toHaveCount(0);
  });

  test("FR-8 — a booted build is left alone and the packed build is never marked", async ({ page }) => {
    test.setTimeout(60_000);
    const server = { fake: { version: "9.9.7", js: "window.raviloLoader.booted();" } as Fake | null };
    await serve(page, () => server.fake);
    await open(page);
    await packedUp(page);
    await page.waitForTimeout(21_000);   // longer than the watchdog: the packed build booted, so it is never dropped
    expect((await loaderState(page))?.bad ?? []).toEqual([]);
    await check(page);
    await expect.poll(() => pending(page)).toBe("9.9.7");
    await page.reload();
    await expect(page.locator("#fake-build")).toHaveText("9.9.7");
    await page.waitForTimeout(21_000);
    expect((await loaderState(page)).bad).toEqual([]);
    await expect(page.locator("#fake-build")).toHaveText("9.9.7");
  });
});
