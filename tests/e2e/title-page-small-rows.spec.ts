import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-8294 (DEB-8271, FR-1..FR-6) — small rows on an admin title page hold together: the season stepper never splits, `.ago` reads in the
 * light theme, the untagged badge keeps its `·`, and `‹ Library` sits on the crumb's first line.
 *
 * Real server and admin page; the series and album are stand-ins served by `page.route`. Nothing is written.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const SERIES = "8294f000000000000000000000000002";
const ALBUM = "8294f000-0000-0000-0000-000000000003";
const NOW = Math.floor(Date.now() / 1000);

const PHONES = [{ width: 375, height: 667 }, { width: 412, height: 915 }];

async function login(page: Page) {
  await page.goto("/");
  const pw = page.locator('input[type="password"]');
  if (await pw.waitFor({ state: "visible", timeout: 5_000 }).then(() => true).catch(() => false)) {
    await page.fill('input[type="text"]', JF_USER);
    await pw.fill(JF_PASS);
    await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  }
  await expect(page.locator("#page-content, .statgrid").first()).toBeVisible({ timeout: 15_000 });
}

const audio = (i: number, language: string | null) => ({ streamIndex: i, specifier: `a:${i}`, kind: "AUDIO", codec: "aac", language, title: null, default: i === 0, forced: false });

const SERIES_BODY = JSON.stringify({
  id: SERIES, title: "An Example Series", year: 2001, kind: "TV_SHOW", path: "/fixture/series", jellyfinId: SERIES,
  tmdbId: 603, imdbId: "tt0000001", originalLanguage: "en", posterPath: null, backdropPath: null, overview: "An example overview.",
  tracks: [],
  episodes: [[1, 1, "en"], [1, 2, null], [2, 1, "en"]].map(([s, e, l]) => ({
    filename: `Example S0${s}E0${e}.mkv`, path: `/fixture/series/Example S0${s}E0${e}.mkv`, seasonNumber: s, episodeNumber: e,
    tracks: [audio(0, l as string | null)], issueCount: l ? 0 : 1,
  })),
  issueCount: 1, scannedAt: NOW - 3 * 86400,
});

const ALBUM_PAGE = JSON.stringify({
  album: { id: ALBUM, title: "An Example Album With A Title Long Enough To Wrap The Breadcrumb Onto A Second Line At Phone Width", year: 2001, matchState: "matched", urls: {}, jellyfinLocked: [], trackCount: 1 },
  tracks: [{ id: "t1", position: 1, number: "1", slot: 1, title: "Track one", format: "flac" }],
  drift: 0, jellyfinUrl: "https://example.invalid/jf", type: "album", year: 2001,
});

async function stub(page: Page) {
  await page.route(`**/api/media/${SERIES}`, (r) => r.fulfill({ contentType: "application/json", body: SERIES_BODY }));
  await page.route(`**/api/media/${SERIES}/drift`, (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ state: "in_sync", fields: [] }) }));
  await page.route(`**/api/media/${SERIES}/refresh`, (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ items: [], seasons: [], note: "" }) }));
  await page.route(`**/api/music/album/${ALBUM}/page`, (r) => r.fulfill({ contentType: "application/json", body: ALBUM_PAGE }));
  await page.route("**/image.tmdb.org/**", (r) => r.abort());
}

const setTheme = (page: Page, t: "light" | "dark") => page.evaluate((v) => document.documentElement.setAttribute("data-theme", v), t);
const colour = (page: Page, sel: string) => page.locator(sel).first().evaluate((e) => getComputedStyle(e).color);

async function openSeries(page: Page, tab: string) {
  await page.goto("/#/media/" + SERIES);
  await page.reload();
  await expect(page.locator("#detail-tabs")).toBeVisible({ timeout: 20_000 });
  await page.locator(`#detail-tabs [data-tab="${tab}"]`).click();
}

const tops = (page: Page) => page.evaluate(() =>
  ["#sp-prev", "#sp-btn", "#sp-next"].map((s) => document.querySelector(s)!.getBoundingClientRect().top));

test.describe.serial("Small rows on an admin title page (DEB-8271)", () => {
  let page: Page;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage({ viewport: PHONES[0] });
    await login(page);
    await stub(page);
  });
  test.afterAll(async () => { await page.close(); });

  for (const vp of PHONES) {
    test(`series at ${vp.width}: stepper on one line, untagged badge keeps its ·, .ago reads in light (FR-1, FR-2, FR-3, FR-6)`, async () => {
      await page.setViewportSize(vp);
      await openSeries(page, "episodes");
      await expect(page.locator("#sp-btn")).toBeVisible({ timeout: 15_000 });
      const t = await tops(page);
      expect(Math.max(...t) - Math.min(...t)).toBeLessThanOrEqual(2);
      expect(await page.locator(".sp-group > #sp-prev, .sp-group > #sp-next").count()).toBe(2);

      await page.locator('#detail-tabs [data-tab="overview"]').click();
      const un = page.locator(".sl-untagged").first();
      await expect(un).toHaveCount(1);
      expect((await un.innerText()).trim().startsWith("·")).toBeTruthy();
      expect(await un.evaluate((e) => e.getClientRects().length)).toBe(1);

      await setTheme(page, "light");
      await expect(page.locator(".ts-v .ago").first()).toBeVisible();
      expect(await colour(page, ".ts-v .ago")).toBe(await colour(page, ".ts-k"));
      await setTheme(page, "dark");
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(vp.width);
    });

    test(`album at ${vp.width}: ‹ Library sits above the crumb's centre (FR-4, FR-6)`, async () => {
      await page.setViewportSize(vp);
      await page.goto("/#/album/" + ALBUM);
      await page.reload();
      await expect(page.locator("#al-tabs span.on")).toBeVisible({ timeout: 20_000 });
      const c = await page.evaluate(() => {
        const mid = (e: Element) => { const r = e.getBoundingClientRect(); return r.top + r.height / 2; };
        return { btn: mid(document.querySelector(".backrow > a")!), crumb: mid(document.querySelector(".backrow .crumb")!) };
      });
      expect(c.crumb - c.btn).toBeGreaterThanOrEqual(4);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(vp.width);
    });
  }

  test("at 1280 the stepper shares a top, .backrow stays centred and the dark .ago is --ink-dim (FR-1, FR-2, FR-4, FR-6)", async () => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await openSeries(page, "episodes");
    await expect(page.locator("#sp-btn")).toBeVisible({ timeout: 15_000 });
    const t = await tops(page);
    expect(Math.max(...t) - Math.min(...t)).toBeLessThanOrEqual(2);
    await page.locator('#detail-tabs [data-tab="overview"]').click();
    await setTheme(page, "dark");
    const dim = await page.evaluate(() => {
      const p = document.createElement("span"); p.style.color = "var(--ink-dim)"; document.body.appendChild(p);
      const c = getComputedStyle(p).color; p.remove(); return c;
    });
    expect(await colour(page, ".ts-v .ago")).toBe(dim);

    // `.backrow` is the album page's row; the series page carries its `‹ Library` in `.pagebar`.
    await page.goto("/#/album/" + ALBUM);
    await page.reload();
    await expect(page.locator("#al-tabs span.on")).toBeVisible({ timeout: 20_000 });
    expect(await page.locator(".backrow").first().evaluate((e) => getComputedStyle(e).alignItems)).toBe("center");
  });
});
