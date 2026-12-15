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

async function openSettings(page: Page) {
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
  for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowDown");   // past Autoplay and the still-watching choice (DEB-5621 FR-11, DEB-8666 FR-5)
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
  for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowDown");   // past Autoplay and the still-watching choice (DEB-5621 FR-11, DEB-8666 FR-5)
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
    await focusedId(page).toHaveAttribute("id", "set-still-watching-10");   // DEB-8666 (FR-5) — the selected choice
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

// DEB-8666 (FR-5, acceptance 2, 7): Settings ▸ Playback — Ask if I'm still watching: Off · 3 · 5 · 10 under Autoplay.
test.describe("Still-watching choice (DEB-8666 FR-5)", () => {
  type Put = Record<string, unknown>;

  async function withConfig(page: Page, config: object, failWrites = false) {
    const puts: Put[] = [];
    await page.route("**/api/tv/config", route => route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(config) }));
    await page.route("**/api/tv/settings", route => {
      if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: { "access-control-allow-origin": "*", "access-control-allow-headers": "*", "access-control-allow-methods": "*" } });
      puts.push(JSON.parse(route.request().postData() ?? "{}"));
      return route.fulfill({ status: failWrites ? 500 : 204, headers: { "access-control-allow-origin": "*" } });
    });
    return puts;
  }

  const focusedId = (page: Page) => expect(page.locator("#shell .shell-target.focused"));

  test("four choices under Autoplay, the config's value selected, shown with Autoplay off too", async ({ page }) => {
    await withConfig(page, { autoplay_next: false, still_watching_episodes: 3 });
    await boot(page);
    await openSettings(page);
    await expect(page.locator("#set-still-watching-title")).toHaveText("Ask if I'm still watching");
    await expect(page.locator("#set-still-watching-sub")).toHaveText("After this many episodes in a row, if nobody touches anything.");
    await expect(page.locator(".set-choice[data-row=still]")).toHaveText(["Off", "3", "5", "10"]);
    await expect(page.locator("#set-still-watching-3")).toHaveClass(/\bcur\b/);
    await expect(page.locator("#set-still-watching-10")).not.toHaveClass(/\bcur\b/);
  });

  test("Down from Autoplay lands on the selected choice, Left and Right move along, Down leaves for Change server", async ({ page }) => {
    await withConfig(page, { autoplay_next: true, still_watching_episodes: 5 });
    await boot(page);
    await openSettings(page);
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-autoplay-next");
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-still-watching-5");
    await page.keyboard.press("ArrowLeft");
    await focusedId(page).toHaveAttribute("id", "set-still-watching-3");
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await focusedId(page).toHaveAttribute("id", "set-still-watching-10");
    await page.keyboard.press("ArrowUp");
    await focusedId(page).toHaveAttribute("id", "set-autoplay-next");
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-still-watching-5");
    await page.keyboard.press("ArrowDown");
    await focusedId(page).toHaveAttribute("id", "set-change-server");
  });

  test("OK on a choice selects it at once and sends one PUT carrying only still_watching_episodes", async ({ page }) => {
    const puts = await withConfig(page, { autoplay_next: true, still_watching_episodes: 10 });
    await boot(page);
    await openSettings(page);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("ArrowLeft");
    await focusedId(page).toHaveAttribute("id", "set-still-watching-3");
    await page.keyboard.press("Enter");
    await expect(page.locator("#set-still-watching-3")).toHaveClass(/\bcur\b/);
    await expect(page.locator("#set-still-watching-10")).not.toHaveClass(/\bcur\b/);
    await expect.poll(() => puts).toEqual([{ still_watching_episodes: 3 }]);
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("Enter");
    await expect.poll(() => puts).toEqual([{ still_watching_episodes: 3 }, { still_watching_episodes: 0 }]);
  });

  test("a refused write puts the old choice back", async ({ page }) => {
    const puts = await withConfig(page, { autoplay_next: true, still_watching_episodes: 10 }, true);
    await boot(page);
    await openSettings(page);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("Enter");
    await expect.poll(() => puts).toEqual([{ still_watching_episodes: 5 }]);
    await expect(page.locator("#set-still-watching-10")).toHaveClass(/\bcur\b/);
    await expect(page.locator("#set-still-watching-5")).not.toHaveClass(/\bcur\b/);
  });
});
