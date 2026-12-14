import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-8274 (DEB-8243, FR-1..FR-6) — Ravilo → Layout's hero rows fit a phone: at ≤ 640 px the controls take a second
 * line, the title wraps and nothing reaches past its card; at 1280 px the row is still one line.
 *
 * Real server and admin page; four stand-in heroes are written through the admin config route and
 * `GET /api/media/{id}` is stubbed for them. The config is put back afterwards.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const LONG = "An Example Film With a Rather Long Title That Will Not Fit";
const CH = "ch-8283-long-rule";
// A collection whose rule summary is one long sentence: the Layout page's width is the page's, not just the hero list's.
const LONG_RULE = "christmas, holiday, winter, snow, family, festive, seasonal, reindeer, mistletoe, advent, nativity, tinsel, carol";
const HEROES = [
  { id: "8274a000000000000000000000000001", title: "Example Film A", enabled: true, badge: "New", tagline: "An example tagline" },
  { id: "8274a000000000000000000000000002", title: "Example Film B", enabled: false },
  { id: "8274a000000000000000000000000003", title: LONG, enabled: true, badge: "New" },
  { id: "8274a000000000000000000000000004", title: "Example C", enabled: true },
];

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

function media(id: string, title: string) {
  return JSON.stringify({
    id: `fixture-${id}`, title, year: 2001, kind: "MOVIE", path: "/fixture/hero", jellyfinId: id,
    tmdbId: null, originalLanguage: null, posterPath: null, backdropPath: null, overview: null, tracks: [], issueCount: 0, scannedAt: 0,
  });
}

test.describe.serial("Hero rows fit a phone (DEB-8243)", () => {
  let page: Page;
  let saved: any;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage();
    await login(page);
    saved = (await (await page.request.get("/api/tv/admin/config?scope=global")).json()).config;
    const heroes = HEROES.map((h, order) => ({
      item_id: h.id, enabled: h.enabled, order, override: false, badge: h.badge ?? null, tagline: h.tagline ?? null,
    }));
    const channels = [...((saved.channels ?? []) as any[]).filter((c) => c.id !== CH), { id: CH, name: "Long rule", enabled: true, filter_tag: LONG_RULE }];
    expect((await page.request.put("/api/tv/admin/config?scope=global", { data: { ...saved, heroes, channels } })).ok()).toBeTruthy();
    await page.route("**/api/jellyfin/users", (route) =>
      route.fulfill({ contentType: "application/json", body: JSON.stringify([{ id: "u-fixture", display_name: "Fixture User" }]) }));
    for (const h of HEROES) {
      await page.route(`**/api/media/${h.id}`, (route) =>
        route.fulfill({ contentType: "application/json", body: media(h.id, h.title) }));
    }
    await page.route("**/image.tmdb.org/**", (route) => route.abort());
  });

  test.afterAll(async () => {
    await page.request.put("/api/tv/admin/config?scope=global", { data: saved });
    await page.close();
  });

  async function open(width: number, height: number) {
    await page.setViewportSize({ width, height });
    await page.goto("/#/ravilo?tab=layout");
    await page.click("#rav-scope-global");
    await expect(page.locator("#herolist .hero-row")).toHaveCount(HEROES.length, { timeout: 15_000 });
    await expect(page.locator("#herolist .hero-nm").nth(2)).toContainText(LONG, { timeout: 15_000 });
    await expect(page.locator(`#ch-list .ch-sum`).filter({ hasText: "christmas" })).toBeVisible({ timeout: 15_000 });
  }

  for (const [w, h] of [[375, 667], [412, 915]]) {
    test(`at ${w} px: nothing overflows, controls on a second line, badge visible`, async () => {
      await open(w, h);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(w);
      const rows = page.locator("#herolist .hero-row");
      for (let i = 0; i < HEROES.length; i++) {
        const row = rows.nth(i);
        const rowBox = (await row.boundingBox())!;
        const del = (await row.locator("[data-hero-del]").boundingBox())!;
        expect(del.x + del.width).toBeLessThanOrEqual(rowBox.x + rowBox.width);
        const nm = (await row.locator(".hero-nm").boundingBox())!;
        const ctl = (await row.locator(".hero-ctl").boundingBox())!;
        expect(ctl.y).toBeGreaterThanOrEqual(nm.y + nm.height);
      }
      const titleCol = (await rows.nth(2).locator(".hero-nm").boundingBox())!;
      expect(titleCol.width).toBeGreaterThanOrEqual(140);
      await expect(rows.nth(2).locator(".badge")).toBeVisible();
    });
  }

  test("at 1280 px: one line, controls inside the title column's height, the page not wider than the window", async () => {
    await open(1280, 800);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(1280);
    const row = page.locator("#herolist .hero-row").nth(0);
    const col = (await row.locator(".hero-nm").locator("xpath=..").boundingBox())!;
    const ctl = (await row.locator(".hero-ctl").boundingBox())!;
    expect(ctl.y).toBeGreaterThanOrEqual(col.y);
    expect(ctl.y + ctl.height).toBeLessThanOrEqual(col.y + col.height);
  });
});
