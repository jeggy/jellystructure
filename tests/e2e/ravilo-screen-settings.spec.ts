import { test, expect, Page } from "@playwright/test";

// DEB-4663 (FR-11, FR-12) — the Tizen app's Settings, driven with keyboard events against the test
// stack's `ravilo-screen` image. Strings below are the shipped i18n/*.json copy.
const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";
const SERVER = "http://app:9505";
const PROFILES = "ravilo.screen.profiles";

const viewer = (userId: string, displayName: string) => ({ userId, displayName, token: `token-${userId}` });

async function boot(page: Page, profiles = [viewer("viewer", "Test Viewer")]) {
  await page.addInitScript(([server, key, list]) => {
    // Seeds once: a reload (Change server) must see what the app itself stored by then.
    if (sessionStorage.getItem("__seeded")) return;
    sessionStorage.setItem("__seeded", "1");
    localStorage.setItem("ravilo.screen.serverUrl", server as string);
    localStorage.setItem(key as string, JSON.stringify(list));
  }, [SERVER, PROFILES, profiles] as const);
  await page.goto(SCREEN_URL);
  if (profiles.length > 1) {
    await expect(page.locator("#profile-picker")).toHaveClass(/\bon\b/);
    await page.keyboard.press("Enter");
  }
  await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
}

// DEB-11604 — the app adopts the viewer's config a moment after boot, and Settings is drawn from whatever it holds when it opens: a runner busy
// enough to open Settings first drew the default (10) under a test that had mocked 7. `withConfig` records the page's config fetch; `openSettings` waits for it.
const configFetched = new WeakMap<Page, Promise<boolean>>();

async function openSettings(page: Page) {
  await configFetched.get(page);
  await page.keyboard.press("ArrowUp");
  for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowRight");
  await expect(page.locator("#nav-profile")).toHaveClass(/focused/);
  await page.keyboard.press("Enter");
  await expect(page.locator("#profile-menu")).toHaveClass(/\bon\b/);
  await page.keyboard.press("ArrowDown"); // Switch profile is focused first; Settings is the next row.
  await page.keyboard.press("Enter");
  await expect(page.locator("#profile-menu")).not.toHaveClass(/\bon\b/);
  await expect(page.locator("#set-title")).toBeVisible();
}

const bar = (page: Page) => page.locator(".shell-nav").evaluate(nav =>
  Array.from(nav.querySelectorAll(".shell-target")).map(e => e.textContent));

test("Settings opens from the profile menu and Back returns to Home (DEB-4663 FR-11)", async ({ page }) => {
  await boot(page);
  await openSettings(page);
  await expect(page.locator("#set-title")).toHaveText("Settings");
  await expect(page.locator("#shell .shell-target.focused")).toHaveAttribute("id", "set-lang-tv");
  await page.keyboard.press("Escape");
  await expect(page.locator("#shell-body > .skeleton-home, #shell-body > .load-failure")).toHaveCount(1);   // Home: its feed is not mocked (FR-20: a skeleton, then the failure)
});

test("a language switch changes the bar's labels and is remembered (DEB-4663 FR-11)", async ({ page }) => {
  await boot(page);
  expect(await bar(page)).toEqual(["Home", "Movies", "Series", "Search"]);
  await openSettings(page);
  const choices = await page.locator(".set-choice[data-row=lang]").allTextContents();
  expect(choices).toEqual(["Follow the TV", "English", "Dansk", "Føroyskt"]);
  await page.keyboard.press("ArrowRight"); // English
  await page.keyboard.press("ArrowRight"); // Dansk
  await expect(page.locator("#shell .shell-target.focused")).toHaveAttribute("id", "set-lang-da");
  await page.keyboard.press("Enter");
  expect(await bar(page)).toEqual(["Hjem", "Film", "Serier", "Søg"]);
  await expect(page.locator("#set-title")).toHaveText("Indstillinger");
  await expect(page.locator("#set-lang-da")).toHaveClass(/\bcur\b/);
  await expect(page.locator("#shell .shell-target.focused")).toHaveAttribute("id", "set-lang-da");
  await page.keyboard.press("ArrowRight"); // Føroyskt
  await page.keyboard.press("Enter");
  expect(await bar(page)).toEqual(["Heim", "Filmar", "Seriur", "Leita"]);
  await page.reload();
  await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
  expect(await bar(page)).toEqual(["Heim", "Filmar", "Seriur", "Leita"]);
});

test.describe("a Danish TV", () => {
  test.use({ locale: "da-DK" });

  test("follows the TV until a language is picked (DEB-4663 FR-11)", async ({ page }) => {
    await boot(page);
    expect(await bar(page)).toEqual(["Hjem", "Film", "Serier", "Søg"]);
    await openSettings(page);
    await expect(page.locator("#set-lang-tv")).toHaveClass(/\bcur\b/);
    await expect(page.locator("#set-lang-tv")).toHaveText("Følg tv'et");
    await page.keyboard.press("ArrowRight"); // English
    await page.keyboard.press("Enter");
    expect(await bar(page)).toEqual(["Home", "Movies", "Series", "Search"]);
    await page.keyboard.press("ArrowLeft"); // back to Follow the TV
    await page.keyboard.press("Enter");
    expect(await bar(page)).toEqual(["Hjem", "Film", "Serier", "Søg"]);
  });
});

test("About names the app's version and the server's own (DEB-4663 FR-11)", async ({ page, request }) => {
  await boot(page);
  await openSettings(page);
  const health = await (await request.get("/api/health")).json();
  expect(health.version).toBeTruthy();
  await expect(page.locator("#set-server-version")).toHaveText(health.version);
  await expect(page.locator("#set-app-version")).toHaveText(/\S/);
  await expect(page.locator("#set-app-version")).not.toHaveText("…");
  await expect(page.locator("#set-server-address")).toHaveText("app:9505");
});

// DEB-9215 (a-samsung-tv-takes-its-app-from-the-server FR-11) — the Package line is the loader's: this stack opens index.html directly, with no
// window.raviloLoader, so About has no such line. The line under the loader is proved in ravilo-screen-loader.spec.ts.
test("About has no Package line without the loader (DEB-9215 FR-11)", async ({ page }) => {
  await boot(page);
  await openSettings(page);
  await expect(page.locator("#set-app-version")).not.toHaveText("…");
  expect(await page.evaluate(() => (window as any).raviloLoader)).toBeUndefined();
  await expect(page.locator("#set-package-version")).toHaveCount(0);
});

// DEB-5851 (FR-11) — the quiet "a newer Ravilo exists" line in About. The test stack's screen is a development build
// (`-N-g<sha>` or `dev`), which FR-1 never tells, so what is provable here is the silence: a server that reports a far
// newer release adds no line and writes no first-seen record. The line itself (a release app against a newer server,
// held 48 h) is FR-1/FR-3's table in `RaviloUpdateNoticeTest`, and the Samsung's own check goes to QA.
test("About says nothing about an update to a development build, whatever the server runs (DEB-5851 FR-1, FR-11)", async ({ page }) => {
  await page.route(`${SERVER}/api/health`, route => route.fulfill({
    status: 200, contentType: "application/json", headers: { "access-control-allow-origin": "*" }, body: '{"status":"ok","version":"v9.99-4-gabcdef12"}',
  }));
  await boot(page);
  await openSettings(page);
  await expect(page.locator("#set-server-version")).toHaveText("v9.99-4-gabcdef12");
  await expect(page.locator("#set-update-line")).toHaveCount(0);
  await expect(page.locator("#set-update-how")).toHaveCount(0);
  expect(await page.evaluate(() => localStorage.getItem("ravilo.screen.updateFirstSeen"))).toBeNull();
});

test("Change server opens setup prefilled; the same address keeps every profile (DEB-4663 FR-11)", async ({ page }) => {
  await boot(page, [viewer("one", "One"), viewer("two", "Two")]);
  await openSettings(page);
  await expect(page.locator("#set-server-note")).toHaveText("A new address signs every profile out.");
  for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowDown");   // past Autoplay, the still-watching switch and its count (DEB-5621 FR-11, DEB-8928 FR-5a)
  await expect(page.locator("#shell .shell-target.focused")).toHaveAttribute("id", "set-change-server");
  await page.keyboard.press("Enter");
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);
  await expect(page.locator("#setupHost")).toHaveValue(SERVER);
  await page.keyboard.press("ArrowDown");                     // OK on the field is Tizen's (the IME); the button probes (DEB-4817)
  await page.keyboard.press("Enter");
  await expect(page.locator("#profile-picker")).toHaveClass(/\bon\b/);
  const kept = JSON.parse((await page.evaluate(key => localStorage.getItem(key), PROFILES))!) as unknown[];
  expect(kept).toHaveLength(2);
  expect(await page.evaluate(() => localStorage.getItem("ravilo.screen.serverUrl"))).toBe(SERVER);
});

test("a new address signs every profile out (DEB-4663 FR-11)", async ({ page }) => {
  const other = "http://other-server.invalid";
  await page.route(`${other}/**`, route => route.request().url() === `${other}/api/health`
    ? route.fulfill({ status: 200, contentType: "application/json", headers: { "access-control-allow-origin": "*" }, body: '{"status":"ok","version":"9.9"}' })
    : route.abort());
  await boot(page, [viewer("one", "One"), viewer("two", "Two")]);
  await openSettings(page);
  for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowDown");   // past Autoplay, the still-watching switch and its count (DEB-5621 FR-11, DEB-8928 FR-5a)
  await page.keyboard.press("Enter");
  await expect(page.locator("#setup")).toHaveClass(/\bon\b/);
  await page.locator("#setupHost").fill(other);
  await page.keyboard.press("ArrowDown");                     // OK on the field is Tizen's (the IME); the button probes (DEB-4817)
  await page.keyboard.press("Enter");
  await expect(page.locator("#signin")).toHaveClass(/\bon\b/);
  expect(await page.evaluate(() => localStorage.getItem("ravilo.screen.serverUrl"))).toBe(other);
  expect(await page.evaluate(key => localStorage.getItem(key), PROFILES)).toBeNull();
  expect(await page.evaluate(() => localStorage.getItem("ravilo.screen.activeProfile"))).toBeNull();
});

// DEB-5632 (DEB-5621 FR-11), amended by DEB-6479 (FR-1, FR-2, FR-3): Settings ▸ Playback — Android TV's one switch,
// Autoplay next episode, bound to the viewer's config. Show progress is gone: nothing here writes show_continue_progress.
test.describe("Playback switch (DEB-5621 FR-11, DEB-6479)", () => {
  type Put = Record<string, unknown>;

  /** The config as the server holds it; [puts] collects every `PUT /api/tv/settings`, [failWrites] makes them answer 500. */
  async function withConfig(page: Page, config: object, failWrites = false) {
    const puts: Put[] = [];
    configFetched.set(page, page.waitForResponse(r => r.url().endsWith("/api/tv/config")).then(() => true, () => false));
    await page.route("**/api/tv/config", route => route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(config) }));
    await page.route("**/api/tv/settings", route => {
      if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: { "access-control-allow-origin": "*", "access-control-allow-headers": "*", "access-control-allow-methods": "*" } });
      puts.push(JSON.parse(route.request().postData() ?? "{}"));
      return route.fulfill({ status: failWrites ? 500 : 204, headers: { "access-control-allow-origin": "*" } });
    });
    return puts;
  }

  const focusedId = (page: Page) => expect(page.locator("#shell .shell-target.focused"));

  test("sits between Language and Server, shows the config's value and has no Show progress switch", async ({ page }) => {
    await withConfig(page, { show_continue_progress: false, autoplay_next: true });
    await boot(page);
    await openSettings(page);
    await expect(page.locator("#shell-body h2")).toHaveText(["Language", "Playback", "Server", "About"]);
    await expect(page.locator("#set-show-progress")).toHaveCount(0);
    await expect(page.locator("#shell-body")).not.toContainText("Show progress");
    await expect(page.locator("#set-autoplay-next")).toContainText("Autoplay next episode");
    await expect(page.locator("#set-autoplay-next")).toHaveAttribute("aria-checked", "true");
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-autoplay-next");
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-still-watching");   // DEB-8928 (FR-5a) — the switch, then the count, then Server
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-still-watching-count");
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-change-server");
  });

  test("OK flips it at once and sends one PUT carrying only autoplay_next", async ({ page }) => {
    const puts = await withConfig(page, { show_continue_progress: true, autoplay_next: true });
    await boot(page);
    await openSettings(page);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect(page.locator("#set-autoplay-next")).toHaveAttribute("aria-checked", "false");
    await expect.poll(() => puts).toEqual([{ autoplay_next: false }]);
    await page.keyboard.press("Enter");
    await expect(page.locator("#set-autoplay-next")).toHaveAttribute("aria-checked", "true");
    await expect.poll(() => puts).toEqual([{ autoplay_next: false }, { autoplay_next: true }]);
    // A language switch draws Settings again: the switch keeps what it was set to.
    await page.keyboard.press("ArrowUp");
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");
    await expect(page.locator("#set-autoplay-next")).toHaveAttribute("aria-checked", "true");
  });

  test("a refused write puts the switch back and shows nothing else", async ({ page }) => {
    const puts = await withConfig(page, { show_continue_progress: true, autoplay_next: true }, true);
    await boot(page);
    await openSettings(page);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect.poll(() => puts).toEqual([{ autoplay_next: false }]);
    await expect(page.locator("#set-autoplay-next")).toHaveAttribute("aria-checked", "true");
    await expect(page.locator("#shell .load-failure, #shell .toast")).toHaveCount(0);
    await focusedId(page).toHaveAttribute("id", "set-autoplay-next");
  });
});

// DEB-8928 (FR-5a, acceptance 7, 9): Settings ▸ Playback — Ask if I'm still watching: a switch, and under it a − n + count.
test.describe("Still-watching switch and count (DEB-8928 FR-5a)", () => {
  type Put = Record<string, unknown>;

  async function withConfig(page: Page, config: object, failWrites = false) {
    const puts: Put[] = [];
    configFetched.set(page, page.waitForResponse(r => r.url().endsWith("/api/tv/config")).then(() => true, () => false));
    await page.route("**/api/tv/config", route => route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(config) }));
    await page.route("**/api/tv/settings", route => {
      if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: { "access-control-allow-origin": "*", "access-control-allow-headers": "*", "access-control-allow-methods": "*" } });
      puts.push(JSON.parse(route.request().postData() ?? "{}"));
      return route.fulfill({ status: failWrites ? 500 : 204, headers: { "access-control-allow-origin": "*" } });
    });
    return puts;
  }

  const focusedId = (page: Page) => expect(page.locator("#shell .shell-target.focused"));
  const num = (page: Page) => page.locator("#set-still-watching-count .set-count-num");

  /** Settings open, focus on the count (Down ×3 from the language row: Autoplay, the switch, the count). */
  async function onCount(page: Page, config: object, failWrites = false) {
    const puts = await withConfig(page, config, failWrites);
    await boot(page);
    await openSettings(page);
    for (let i = 0; i < 3; i++) await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-still-watching-count");
    return puts;
  }

  test("a switch and the count under it; the old four choices are gone; the line sits under the row", async ({ page }) => {
    await withConfig(page, { autoplay_next: false, still_watching_episodes: 7 });
    await boot(page);
    await openSettings(page);
    await expect(page.locator("#set-still-watching")).toContainText("Ask if I'm still watching");
    await expect(page.locator("#set-still-watching")).toHaveAttribute("aria-checked", "true");
    await expect(page.locator("#set-still-watching-count")).toContainText("Episodes before asking");
    await expect(num(page)).toHaveText("7");
    await expect(page.locator("#set-still-watching-count")).toHaveAttribute("aria-valuenow", "7");
    await expect(page.locator("#set-still-watching-sub")).toHaveText("After this many episodes in a row, if nobody touches anything.");
    await expect(page.locator(".set-choice[data-row=still]")).toHaveCount(0);
    await expect(page.locator("#set-still-watching-title")).toHaveCount(0);
  });

  test("the chain: Autoplay, the switch, the count, Server; Up walks back and Up from Server lands on the count", async ({ page }) => {
    await withConfig(page, { autoplay_next: true, still_watching_episodes: 5 });
    await boot(page);
    await openSettings(page);
    for (const id of ["set-autoplay-next", "set-still-watching", "set-still-watching-count", "set-change-server"]) {
      await page.keyboard.press("ArrowDown");
      await focusedId(page).toHaveAttribute("id", id);
    }
    for (const id of ["set-still-watching-count", "set-still-watching", "set-autoplay-next"]) {
      await page.keyboard.press("ArrowUp");
      await focusedId(page).toHaveAttribute("id", id);
    }
  });

  test("Right ×7 from 10 sends one PUT of 17, one second after the last step", async ({ page }) => {
    const puts = await onCount(page, { autoplay_next: true, still_watching_episodes: 10 });
    for (let i = 0; i < 7; i++) await page.keyboard.press("ArrowRight");
    await expect(num(page)).toHaveText("17");
    await focusedId(page).toHaveAttribute("id", "set-still-watching-count");   // Left and Right step; they never move focus
    expect(puts).toEqual([]);                                                 // nothing yet: the write waits for the run to end
    await expect.poll(() => puts, { timeout: 5000 }).toEqual([{ still_watching_episodes: 17 }]);
    await page.waitForTimeout(1500);
    expect(puts).toHaveLength(1);
  });

  test("leaving the count writes the run at once", async ({ page }) => {
    const puts = await onCount(page, { autoplay_next: true, still_watching_episodes: 10 });
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-change-server");
    await expect.poll(() => puts, { timeout: 500 }).toEqual([{ still_watching_episodes: 8 }]);
  });

  test("the ends hold: 1 never wraps and its key is drawn disabled", async ({ page }) => {
    const puts = await onCount(page, { autoplay_next: true, still_watching_episodes: 1 });
    await expect(page.locator("#set-still-watching-count .set-count-key[data-step='-1']")).toHaveClass(/\bdisabled\b/);
    await page.keyboard.press("ArrowLeft");
    await expect(num(page)).toHaveText("1");
    await page.waitForTimeout(1500);
    expect(puts).toEqual([]);   // a step that did not move writes nothing
    await page.keyboard.press("ArrowRight");
    await expect(num(page)).toHaveText("2");
    await expect(page.locator("#set-still-watching-count .set-count-key[data-step='-1']")).not.toHaveClass(/\bdisabled\b/);
  });

  test("99 stops at 99", async ({ page }) => {
    await onCount(page, { autoplay_next: true, still_watching_episodes: 98 });
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await expect(num(page)).toHaveText("99");
    await expect(page.locator("#set-still-watching-count .set-count-key[data-step='1']")).toHaveClass(/\bdisabled\b/);
  });

  test("the digit keys type: 1 then 5 within 1.5 s is 15, a third digit starts again, 0 alone is ignored (acceptance 9)", async ({ page }) => {
    const puts = await onCount(page, { autoplay_next: true, still_watching_episodes: 10 });
    await page.keyboard.press("1");
    await expect(num(page)).toHaveText("1");
    await page.keyboard.press("5");
    await expect(num(page)).toHaveText("15");
    await page.keyboard.press("7");   // a third digit starts again
    await expect(num(page)).toHaveText("7");
    await page.keyboard.press("0");   // 7 then 0 inside the window is 70
    await expect(num(page)).toHaveText("70");
    await expect.poll(() => puts, { timeout: 5000 }).toEqual([{ still_watching_episodes: 70 }]);   // one run, one write
    await page.waitForTimeout(1700);  // past the window
    await page.keyboard.press("0");   // a lone 0 is not a count: Off is the switch
    await expect(num(page)).toHaveText("70");
    await page.waitForTimeout(1300);
    expect(puts).toHaveLength(1);
    await page.keyboard.press("4");
    await page.keyboard.press("2");
    await expect(num(page)).toHaveText("42");
    await expect.poll(() => puts, { timeout: 5000 }).toEqual([{ still_watching_episodes: 70 }, { still_watching_episodes: 42 }]);
  });

  test("OK on the count does nothing more", async ({ page }) => {
    const puts = await onCount(page, { autoplay_next: true, still_watching_episodes: 10 });
    await page.keyboard.press("Enter");
    await page.waitForTimeout(1300);
    expect(puts).toEqual([]);
    await focusedId(page).toHaveAttribute("id", "set-still-watching-count");
    await expect(num(page)).toHaveText("10");
  });

  test("a refused write puts back the number from before the run", async ({ page }) => {
    const puts = await onCount(page, { autoplay_next: true, still_watching_episodes: 10 }, true);
    for (let i = 0; i < 3; i++) await page.keyboard.press("ArrowRight");
    await expect(num(page)).toHaveText("13");
    await expect.poll(() => puts, { timeout: 5000 }).toEqual([{ still_watching_episodes: 13 }]);
    await expect(num(page)).toHaveText("10");
  });

  test("the switch off is one gesture and one PUT of 0, and the count is gone; Down from the switch reaches Server", async ({ page }) => {
    const puts = await withConfig(page, { autoplay_next: true, still_watching_episodes: 10, still_watching_default: 10 });
    await boot(page);
    await openSettings(page);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-still-watching");
    await page.keyboard.press("Enter");
    await expect(page.locator("#set-still-watching")).toHaveAttribute("aria-checked", "false");
    await expect(page.locator("#set-still-watching-count")).toHaveCount(0);
    await expect(page.locator("#set-still-watching-sub")).toHaveCount(0);
    await expect.poll(() => puts).toEqual([{ still_watching_episodes: 0 }]);
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-change-server");
    await page.keyboard.press("ArrowUp");
    await focusedId(page).toHaveAttribute("id", "set-still-watching");
  });

  test("a stored 0 draws the switch off and no count; turning it on writes the household default and shows it", async ({ page }) => {
    const puts = await withConfig(page, { autoplay_next: true, still_watching_episodes: 0, still_watching_default: 12 });
    await boot(page);
    await openSettings(page);
    await expect(page.locator("#set-still-watching")).toHaveAttribute("aria-checked", "false");
    await expect(page.locator("#set-still-watching-count")).toHaveCount(0);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect(page.locator("#set-still-watching")).toHaveAttribute("aria-checked", "true");
    await expect(num(page)).toHaveText("12");
    await expect.poll(() => puts).toEqual([{ still_watching_episodes: 12 }]);
  });

  test("a switch write that is refused puts the switch back", async ({ page }) => {
    const puts = await withConfig(page, { autoplay_next: true, still_watching_episodes: 10 }, true);
    await boot(page);
    await openSettings(page);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect.poll(() => puts).toEqual([{ still_watching_episodes: 0 }]);
    await expect(page.locator("#set-still-watching")).toHaveAttribute("aria-checked", "true");
    await expect(num(page)).toHaveText("10");
  });
});

// DEB-9859 (DEB-4654 FR-11) — About holds no focus target, so on a 1080p set the page went no further than *Change server* resting on the
// screen's bottom edge: the line under it and the versions could never be read. Settings now rests by its own rule (ScreenSettings.rest).
test.describe("Settings on a 1080p TV rests so all of it can be read (DEB-9859, FR-11)", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });

  const EDGE = 70;   // REST_MARGIN_PX: the page's own bottom padding
  const ROWS = ["set-autoplay-next", "set-still-watching", "set-still-watching-count", "set-change-server"];

  async function open(page: Page) {
    await page.route("**/api/tv/config", route => route.fulfill({ status: 200, contentType: "application/json",
      body: JSON.stringify({ autoplay_next: true, still_watching_episodes: 10 }) }));
    await boot(page);
    await openSettings(page);
    await expect(page.locator("#shell .shell-target.focused")).toHaveAttribute("id", "set-lang-tv");
  }

  /** The page's window, how far it is scrolled and can be, and the focused row's box, all in screen px. */
  const rest = (page: Page) => page.evaluate(() => {
    const body = document.getElementById("shell-body") as HTMLElement;
    const view = body.getBoundingClientRect();
    const row = (document.querySelector("#shell .shell-target.focused") as HTMLElement).getBoundingClientRect();
    return { top: view.top, bottom: view.bottom, scrollTop: body.scrollTop, end: body.scrollHeight - body.clientHeight, rowTop: row.top, rowBottom: row.bottom };
  });

  test("Down to Change server shows the page's end: the button clear of the bottom edge, its line and About on screen", async ({ page }) => {
    await open(page);
    expect((await rest(page)).end).toBeGreaterThan(100);   // the page is taller than its window, or this proves nothing
    for (const id of ROWS) {
      await page.keyboard.press("ArrowDown");
      await expect(page.locator("#shell .shell-target.focused")).toHaveAttribute("id", id);
    }
    const at = await rest(page);
    expect(Math.abs(at.scrollTop - at.end)).toBeLessThan(1);
    expect(at.rowBottom).toBeLessThanOrEqual(1080 - EDGE);
    expect(at.rowTop).toBeGreaterThanOrEqual(at.top);
    for (const id of ["set-server-note", "set-app-version", "set-server-version"]) {
      await expect(page.locator(`#${id}`)).toBeInViewport({ ratio: 1 });
    }
    await expect(page.locator("#shell-body h2").last()).toHaveText("About");
    await expect(page.locator("#shell-body h2").last()).toBeInViewport({ ratio: 1 });
  });

  test("every row rests clear of the top and bottom edges on the way down and back, and the first row shows the page's top", async ({ page }) => {
    await open(page);
    expect((await rest(page)).scrollTop).toBe(0);
    const clear = async (id: string) => {
      await expect(page.locator("#shell .shell-target.focused")).toHaveAttribute("id", id);
      const at = await rest(page);
      expect(at.rowTop, `${id} top`).toBeGreaterThanOrEqual(at.top + EDGE - 0.5);
      expect(at.rowBottom, `${id} bottom`).toBeLessThanOrEqual(at.bottom - EDGE + 0.5);
    };
    for (const id of ROWS) {
      await page.keyboard.press("ArrowDown");
      await clear(id);
    }
    for (const id of [...ROWS].reverse().slice(1)) {
      await page.keyboard.press("ArrowUp");
      await clear(id);
    }
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#shell .shell-target.focused")).toHaveAttribute("id", "set-lang-tv");
    expect((await rest(page)).scrollTop).toBe(0);
    await expect(page.locator("#set-title")).toBeInViewport({ ratio: 1 });
  });
});
