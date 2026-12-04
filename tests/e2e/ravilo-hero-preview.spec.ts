import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-7519 (DEB-7451, FR-173-A3-4) — the Ravilo layout's live preview draws the first enabled hero in the list beside
 * it: its title once that has loaded ("Hero" until then, never the item id), and it follows an unsaved toggle.
 *
 * Real server and admin page; two heroes are written through the admin config route with no display hints, so the
 * page resolves their titles itself, and `GET /api/media/{id}` is stubbed for them (one answer held back until the
 * first assertion has read the placeholder). Nothing is saved after the config is put back.
 * Serial + one shared login: the login rate limiter (5 attempts/60s) is shared across the whole Playwright run.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const HERO_A = "7519a000000000000000000000000001";
const HERO_B = "7519a000000000000000000000000002";
const TITLE_A = "Fixture Hero Alpha";
const TITLE_B = "Fixture Hero Beta";

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

function media(id: string, title: string) {
  return JSON.stringify({
    id: `fixture-${title}`, title, year: 2001, kind: "MOVIE", path: "/fixture/hero", jellyfinId: id,
    tmdbId: null, originalLanguage: null, posterPath: null, backdropPath: null, overview: null, tracks: [], issueCount: 0, scannedAt: 0,
  });
}

test.describe.serial("The live preview's hero follows the hero list (FR-173-A3-4)", () => {
  let page: Page;
  let saved: any;
  let releaseA: () => void;
  const heldA = new Promise<void>((r) => { releaseA = r; });

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage();
    await login(page);
    saved = (await (await page.request.get("/api/tv/admin/config?scope=global")).json()).config;
    const heroes = [HERO_A, HERO_B].map((item_id, order) => ({ item_id, enabled: true, order, override: false }));
    expect((await page.request.put("/api/tv/admin/config?scope=global", { data: { ...saved, heroes } })).ok()).toBeTruthy();
    // The Ravilo editor refuses to open without a Jellyfin user list, and the Jellyfin mock has no /Users.
    await page.route("**/api/jellyfin/users", (route) =>
      route.fulfill({ contentType: "application/json", body: JSON.stringify([{ id: "u-fixture", display_name: "Fixture User" }]) }));
    await page.route(`**/api/media/${HERO_A}`, async (route) => {
      await heldA;
      await route.fulfill({ contentType: "application/json", body: media(HERO_A, TITLE_A) });
    });
    await page.route(`**/api/media/${HERO_B}`, (route) =>
      route.fulfill({ contentType: "application/json", body: media(HERO_B, TITLE_B) }));
    await page.route("**/image.tmdb.org/**", (route) => route.abort());
  });

  test.afterAll(async () => {
    await page.request.put("/api/tv/admin/config?scope=global", { data: saved });
    await page.close();
  });

  test("'Hero' until the title loads, then the title — never the id", async () => {
    await page.goto("/#/ravilo?tab=layout");
    await page.click("#rav-scope-global");
    const label = page.locator("#rav-prev-hero span");
    await expect(page.locator("#herolist [data-hero-i]")).toHaveCount(2, { timeout: 15_000 });
    await expect(label).toHaveText("Hero");
    releaseA();
    await expect(label).toHaveText(TITLE_A, { timeout: 15_000 });
    await expect(page.locator("#rav-preview")).not.toContainText(HERO_A.slice(0, 8));
  });

  test("an unsaved toggle of the first hero shows the next enabled hero", async () => {
    await page.locator("[data-hero-tog='0']").click();
    await expect(page.locator("#rav-prev-hero span")).toHaveText(TITLE_B);
    await page.locator("[data-hero-tog='0']").click();
    await expect(page.locator("#rav-prev-hero span")).toHaveText(TITLE_A);
  });
});
