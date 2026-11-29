import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-6225 (phase 225 FR-225-9) — a stale hand-pick in the row editor's Order strip keeps its place, its poster and
 * its name: the tile draws the title's poster greyed, and one warning note says «Title» is hand-picked but no longer
 * matches this row in «Collection». A pin whose title is gone from the library altogether keeps the `?` tile and
 * its note says so, never an id.
 *
 * Real server and admin page; the collection is written through the admin config route. The stale ids are made up
 * (no row's matches can hold them, which is what makes a pin stale), and `GET /api/media/{id}` is stubbed for them:
 * one answers a fixture title, one a 404. The stubs count their calls, to pin that a re-render never asks again.
 * Serial + one shared login: the login rate limiter (5 attempts/60s) is shared across the whole Playwright run.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const CH = "ch-stale-pin-fixture";
const COLLECTION = "Stale Pin Fixture";
const PIN_KNOWN = "5a1e0000000000000000000000000001";
const PIN_GONE = "5a1e0000000000000000000000000002";
const TITLE = "Fixture Pinned Title";

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

async function putCollection(page: Page) {
  const cfg = await (await page.request.get("/api/tv/admin/config?scope=global")).json();
  const channels = [
    ...((cfg.config.channels ?? []) as any[]).filter((c) => c.id !== CH),
    {
      id: CH, name: COLLECTION, enabled: true,
      rows: {
        mode: "custom",
        items: [{ id: "row-stale", kind: "CUSTOM", title: "Stale row", order: 0, sort: { by: "title", descending: false }, pinned: [PIN_KNOWN, PIN_GONE] }],
        system: { continue: { show: true }, newly: { show: true, merge: false } },
      },
    },
  ];
  expect((await page.request.put("/api/tv/admin/config?scope=global", { data: { ...cfg.config, channels } })).ok()).toBeTruthy();
}

test.describe.serial("A stale hand-pick in the row editor (FR-225-9)", () => {
  let page: Page;
  const asked: Record<string, number> = {};

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage();
    await login(page);
    // The Ravilo editor refuses to open without a Jellyfin user list, and the Jellyfin mock has no /Users.
    await page.route("**/api/jellyfin/users", (route) =>
      route.fulfill({ contentType: "application/json", body: JSON.stringify([{ id: "u-fixture", display_name: "Fixture User" }]) }));
    await page.route(`**/api/media/${PIN_KNOWN}`, (route) => {
      asked[PIN_KNOWN] = (asked[PIN_KNOWN] ?? 0) + 1;
      return route.fulfill({
        contentType: "application/json",
        body: JSON.stringify({
          id: "fixture-known", title: TITLE, year: 2001, kind: "MOVIE", path: "/fixture/known", jellyfinId: PIN_KNOWN,
          tmdbId: null, originalLanguage: null, posterPath: "/fixture-poster.jpg", overview: null, tracks: [], issueCount: 0, scannedAt: 0,
        }),
      });
    });
    await page.route(`**/api/media/${PIN_GONE}`, (route) => {
      asked[PIN_GONE] = (asked[PIN_GONE] ?? 0) + 1;
      return route.fulfill({ status: 404, contentType: "application/json", body: "{}" });
    });
    await page.route("**/image.tmdb.org/**", (route) => route.abort());
    await putCollection(page);
  });

  test.afterAll(async () => {
    const cfg = await (await page.request.get("/api/tv/admin/config?scope=global")).json();
    await page.request.put("/api/tv/admin/config?scope=global", { data: { ...cfg.config, channels: ((cfg.config.channels ?? []) as any[]).filter((c) => c.id !== CH) } });
    await page.close();
  });

  test("a stale pin shows its poster greyed and the note names the title and the collection", async () => {
    await page.goto("/#/ravilo?tab=layout");
    await page.click("#rav-scope-global");
    await page.locator("[data-ch-edit]").last().click();
    await expect(page.locator("#ch-ed-save")).toBeVisible({ timeout: 15_000 });
    await page.locator("[data-row-ch-edit='0']").click();

    const tiles = page.locator("#wbo-strip .wbo-zone[data-zone='pins'] .wbo-tile.pin.stale");
    await expect(tiles).toHaveCount(2, { timeout: 15_000 });
    // Numbered places hold: pin 1 is the known title, pin 2 the one gone from the library.
    await expect(tiles.nth(0).locator(".wbo-n")).toHaveText("1");
    await expect(tiles.nth(0).locator("img")).toHaveAttribute("src", /fixture-poster/);
    await expect(tiles.nth(0)).toHaveAttribute("title", new RegExp(TITLE));
    await expect(tiles.nth(1).locator(".wbo-n")).toHaveText("2");
    await expect(tiles.nth(1).locator(".wb-noimg")).toHaveText("?");

    const notes = page.locator("#wb-order .note.warn");
    await expect(notes).toHaveCount(2);
    await expect(notes.nth(0)).toHaveText(
      `${TITLE} is hand-picked but no longer matches this row in ${COLLECTION}. It stays in your list and is skipped on the TV until it matches again, or you release it.`);
    await expect(notes.nth(1)).toContainText("A hand-picked title that is no longer in the library");
    await expect(notes.nth(1)).toContainText(COLLECTION);
    // An id is never printed.
    await expect(page.locator("#wb-order")).not.toContainText(PIN_KNOWN.slice(0, 8));
    await expect(page.locator("#wb-order")).not.toContainText(PIN_GONE.slice(0, 8));
  });

  test("a re-render asks the catalogue nothing more", async () => {
    expect(asked[PIN_KNOWN]).toBe(1);
    expect(asked[PIN_GONE]).toBe(1);
    // Stepping the count re-renders the strip.
    await page.locator("#wbo-inc").click();
    await page.locator("#wbo-dec").click();
    await expect(page.locator("#wb-order .note.warn")).toHaveCount(2);
    expect(asked[PIN_KNOWN]).toBe(1);
    expect(asked[PIN_GONE]).toBe(1);
  });
});
