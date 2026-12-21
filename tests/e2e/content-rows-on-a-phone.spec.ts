import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-9726 (DEB-9724, FR-1..FR-6) — Ravilo → Layout's content rows fit a phone: at ≤ 640 px each row's controls take a
 * second line and the title column keeps its width; at 1280 px every row is still one line.
 *
 * Real server and admin page; six stand-in rows are written through the admin config route and the saved config is
 * put back afterwards. No library titles.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const LONG_RULE = ["christmas", "holiday", "winter", "snow", "family", "festive", "seasonal", "reindeer", "mistletoe", "advent", "nativity", "tinsel", "carol"];
const ROWS = [
  { id: "9726-continue", kind: "CONTINUE", enabled: true, order: 0, hide_tags: ["example-tag"] },
  { id: "9726-newly", kind: "NEWLY_ADDED", enabled: true, order: 1 },
  { id: "9726-foryou", kind: "RECOMMENDED", title: "For You", enabled: true, order: 2 },
  { id: "9726-filter", kind: "CUSTOM", title: "Example Filter Row", enabled: true, order: 3, match: "ALL",
    conditions: [{ facet: "tag", op: "is_any_of", values: LONG_RULE }, { facet: "genre", op: "is_none_of", values: ["Horror"] }],
    sort: { by: "release", descending: true } },
  { id: "9726-genre", kind: "GENRE", title: "Example Genre Row", enabled: true, order: 4, conditions: [{ facet: "genre", op: "is_any_of", values: ["Comedy"] }] },
  { id: "9726-hidden", kind: "CUSTOM", title: "Example Hidden Row", enabled: false, order: 5, conditions: [{ facet: "tag", op: "is_any_of", values: ["example-tag"] }] },
];

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

test.describe.serial("Content rows fit a phone (DEB-9724)", () => {
  let page: Page;
  let saved: any;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage();
    await login(page);
    saved = (await (await page.request.get("/api/tv/admin/config?scope=global")).json()).config;
    expect((await page.request.put("/api/tv/admin/config?scope=global", {
      data: { ...saved, rows: ROWS, merge_newly_added: true, live_tv_home: null },
    })).ok()).toBeTruthy();
    await page.route("**/api/jellyfin/users", (route) =>
      route.fulfill({ contentType: "application/json", body: JSON.stringify([{ id: "u-fixture", display_name: "Fixture User" }]) }));
  });

  test.afterAll(async () => {
    await page.request.put("/api/tv/admin/config?scope=global", { data: saved });
    await page.close();
  });

  const rows = () => page.locator("#sect-rows .cfg-row.cr-row");

  async function open(width: number, height: number) {
    await page.setViewportSize({ width, height });
    await page.goto("/#/ravilo?tab=layout");
    await page.click("#rav-scope-global");
    await expect(rows().filter({ has: page.locator("[data-row-title]") }).filter({ hasText: "christmas" })).toBeVisible({ timeout: 15_000 });
  }

  for (const [w, h, minCol] of [[375, 667, 170], [412, 915, 200]]) {
    test(`at ${w} px: nothing overflows, controls under the title column`, async () => {
      await open(w, h);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(w);
      const n = await rows().count();
      expect(n).toBeGreaterThanOrEqual(ROWS.length);
      for (let i = 0; i < n; i++) {
        const row = rows().nth(i);
        const rowBox = (await row.boundingBox())!;
        const main = (await row.locator(".cr-main").boundingBox())!;
        const ctl = (await row.locator(".cr-ctl").boundingBox())!;
        expect(ctl.y).toBeGreaterThanOrEqual(main.y + main.height);
        expect(ctl.x + ctl.width).toBeLessThanOrEqual(rowBox.x + rowBox.width);
        for (const sel of ["[data-row-del]", ".toggle"]) {
          const el = row.locator(`.cr-ctl ${sel}`);
          if (await el.count()) {
            const b = (await el.first().boundingBox())!;
            expect(b.x + b.width).toBeLessThanOrEqual(rowBox.x + rowBox.width);
          }
        }
        expect(main.width).toBeGreaterThanOrEqual(minCol);
      }
    });
  }

  test("at 1280 px: every row is one line, controls inside the title column's height", async () => {
    await open(1280, 800);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(1280);
    const n = await rows().count();
    for (let i = 0; i < n; i++) {
      const row = rows().nth(i);
      const main = (await row.locator(".cr-main").boundingBox())!;
      const ctl = (await row.locator(".cr-ctl").boundingBox())!;
      expect(ctl.y).toBeGreaterThanOrEqual(main.y);
      expect(ctl.y + ctl.height).toBeLessThanOrEqual(main.y + main.height);
    }
  });
});
