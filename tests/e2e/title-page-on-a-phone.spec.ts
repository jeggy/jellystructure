import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-8270 (DEB-8242, FR-1..FR-7) — the admin title page on a phone uses the whole width: a film, a series and an album at 412 × 915
 * and 375 × 667, and at 1280 px the same pages with the phone-only pieces absent.
 *
 * Real server and admin page; the three titles are stand-ins served by `page.route` over `GET /api/media/{id}`, `…/drift`, `…/refresh`
 * and `GET /api/music/album/{id}/page`, so every banner is on screen at once. Nothing is written.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const FILM = "8270f000000000000000000000000001";
const SERIES = "8270f000000000000000000000000002";
const ALBUM = "8270f000-0000-0000-0000-000000000003";

const PHONES = [{ width: 412, height: 915 }, { width: 375, height: 667 }];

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

// DEB-8568 (FR-7) — real titles carry unbroken tokens (a file name, a 32-hex Jellyfin id) that the stand-ins did not, and one such
// token in a box with `overflow-wrap: normal` widened the page on 19 of 20 titles in Chrome on a phone.
const LONG = "Example.Title.2001.1080p.BluRay.DDP5.1.x264-EXAMPLEGROUP-sample-name.mkv";
const HISTORY = JSON.stringify([
  { id: "h1", mediaId: FILM, timestamp: 1700000000, action: "metadata_edit", detail: `jellyfinId=${"8270f0000000000000000000000000ab".repeat(2)}`, revertable: false, beforeSnapshot: "" },
  { id: "h2", mediaId: FILM, timestamp: 1700000100, action: "set_default", detail: `file=/fixture/title/${LONG}`, revertable: true, beforeSnapshot: "" },
]);

function media(id: string, kind: "MOVIE" | "TV_SHOW") {
  const episodes = kind === "TV_SHOW"
    ? [1, 2].map((n) => ({ filename: `Example S01E0${n}.mkv`, path: `/fixture/series/Example S01E0${n}.mkv`, seasonNumber: 1, episodeNumber: n, tracks: [], issueCount: 0 }))
    : [];
  return JSON.stringify({
    id, title: "An Example Title With A Rather Long Name That Takes Two Lines", year: 2001, kind, path: kind === "MOVIE" ? `/fixture/title/${LONG}` : "/fixture/title", jellyfinId: id,
    tmdbId: 603, imdbId: "tt0000001", originalLanguage: "en", posterPath: null, backdropPath: null, overview: "An example overview.",
    tracks: [], episodes, issueCount: 0, scannedAt: 0,
    missingFromSource: true, missingSince: 1700000000, jellyfinLockData: true, jellyfinLockedFields: ["Name"],
  });
}

const REFRESH = JSON.stringify({
  items: [
    { feature: "find", name: "Find new & changed", hint: "Look for what changed", live: true },
    { feature: "metadata", name: "Metadata & artwork", hint: "Re-read TMDB", live: true, skips: 1 },
    { feature: "health", name: "Health", live: false, reason: "Switched off in Settings" },
  ],
  seasons: [], note: "Each one runs on the media lane.",
});

const DRIFT = JSON.stringify({ state: "external_drift", message: "Drift detected — this title changed outside Jellystructure.", fields: [{ field: "title", ours: "A", theirs: "B" }] });

const ALBUM_PAGE = JSON.stringify({
  album: {
    id: ALBUM, title: "An Example Album", year: 2001, matchState: "matched", releaseGroupMbid: "8270f000-0000-0000-0000-00000000aaaa",
    urls: { discogs: "https://example.invalid/discogs" }, jellyfinLocked: ["Name", "Genres"], nfoDriftAt: 1700000000, trackCount: 1,
  },
  tracks: [{ id: "t1", position: 1, number: "1", slot: 1, title: "Track one", format: "flac" }],
  drift: 3, jellyfinUrl: "https://example.invalid/jf", type: "album", year: 2001,
});

async function stub(page: Page) {
  for (const id of [FILM, SERIES]) {
    const kind = id === FILM ? "MOVIE" : "TV_SHOW";
    await page.route(`**/api/media/${id}`, (r) => r.fulfill({ contentType: "application/json", body: media(id, kind) }));
    await page.route(`**/api/media/${id}/history`, (r) => r.fulfill({ contentType: "application/json", body: HISTORY }));
    await page.route(`**/api/media/${id}/drift`, (r) => r.fulfill({ contentType: "application/json", body: DRIFT }));
    await page.route(`**/api/media/${id}/refresh`, (r) => r.fulfill({ contentType: "application/json", body: REFRESH }));
  }
  await page.route(`**/api/music/album/${ALBUM}/page`, (r) => r.fulfill({ contentType: "application/json", body: ALBUM_PAGE }));
  await page.route("**/image.tmdb.org/**", (r) => r.abort());
}

const PAGES = [
  { name: "film", hash: `#/media/${FILM}`, ready: "#detail-tabs", tabs: "#detail-tabs > *" },
  { name: "series", hash: `#/media/${SERIES}`, ready: "#detail-tabs", tabs: "#detail-tabs > *" },
  { name: "album", hash: `#/album/${ALBUM}`, ready: "#al-tabs span.on", tabs: "#al-tabs > *" },
];

const noSideways = (page: Page) => page.evaluate(() => [document.documentElement.scrollWidth, window.innerWidth]);
const duplicateIds = (page: Page) => page.evaluate(() => {
  const seen = new Set<string>(); const dup: string[] = [];
  document.querySelectorAll("[id]").forEach((e) => { if (seen.has(e.id)) dup.push(e.id); seen.add(e.id); });
  return dup;
});

test.describe.serial("The admin title page on a phone (DEB-8242)", () => {
  let page: Page;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage({ viewport: PHONES[0] });
    await login(page);
    await stub(page);
  });
  test.afterAll(async () => { await page.close(); });

  for (const vp of PHONES) {
    for (const pg of PAGES) {
      test(`${pg.name} at ${vp.width}: the page never scrolls sideways on any tab, the strip is one line with the active tab in view (FR-4, FR-7)`, async () => {
        await page.setViewportSize(vp);
        await page.goto("/" + pg.hash);
        await page.reload();
        await expect(page.locator(pg.ready)).toBeVisible({ timeout: 20_000 });
        const tabs = page.locator(pg.tabs);
        const n = await tabs.count();
        expect(n).toBeGreaterThan(3);
        for (let i = 0; i < n; i++) {
          await tabs.nth(i).click();
          const [sw, w] = await noSideways(page);
          expect(sw, `${pg.name} tab ${i} at ${vp.width}`).toBe(w);
        }
        // one line: every tab shares a top; the strip scrolls, shows no scrollbar, and moved only itself
        const strip = page.locator(".tabs2").first();
        const tops = await tabs.evaluateAll((els) => els.map((e) => Math.round(e.getBoundingClientRect().top)));
        expect(new Set(tops).size).toBe(1);
        expect(await strip.evaluate((e) => getComputedStyle(e).overflowX)).toBe("auto");
        expect(await strip.evaluate((e) => e.offsetHeight - e.clientHeight)).toBeLessThanOrEqual(1);   // no scrollbar band
        await tabs.last().click();
        await page.reload();
        await expect(page.locator(pg.ready)).toBeVisible({ timeout: 20_000 });
        const inView = await strip.evaluate((s) => {
          const on = s.querySelector(".on") as HTMLElement; const a = s.getBoundingClientRect(); const b = on.getBoundingClientRect();
          return { left: b.left >= a.left - 1, right: b.right <= a.right + 1, scrolled: s.scrollLeft, pageY: window.scrollY };
        });
        expect(inView.left && inView.right).toBeTruthy();
        expect(inView.pageY).toBe(0);
        // the fade classes say there is more strip past an edge, and only then
        const fades = await strip.evaluate((s) => ({ l: s.classList.contains("more-l"), r: s.classList.contains("more-r"), max: s.scrollWidth - s.clientWidth, x: s.scrollLeft }));
        expect(fades.l).toBe(fades.x > 1);
        expect(fades.r).toBe(fades.x < fades.max - 1);
      });

      test(`${pg.name} at ${vp.width}: the banners stack — badge and ✕ on row 1, the sentence full width under them (FR-3)`, async () => {
        await page.setViewportSize(vp);
        await page.goto("/" + pg.hash);
        await page.reload();
        await expect(page.locator(pg.ready)).toBeVisible({ timeout: 20_000 });
        await expect(page.locator(".pnote").first()).toBeVisible({ timeout: 15_000 });
        const notes = page.locator(".pnote:visible");
        const count = await notes.count();
        expect(count).toBeGreaterThanOrEqual(2);
        for (let i = 0; i < count; i++) {
          const g = await notes.nth(i).evaluate((e) => {
            const box = e.getBoundingClientRect(), t = e.querySelector(":scope > .t")!.getBoundingClientRect();
            const badge = e.querySelector(":scope > .badge")!.getBoundingClientRect();
            const x = e.querySelector(":scope > .x")?.getBoundingClientRect();
            return { box: [box.left, box.right], t: [t.left, t.right, t.top], badge: [badge.left, badge.bottom], x: x ? [x.right, x.top] : null };
          });
          expect(g.t[2], "the sentence is under the badge").toBeGreaterThanOrEqual(g.badge[1] - 1);
          expect(g.t[1] - g.t[0], "the sentence spans the banner").toBeGreaterThan((g.box[1] - g.box[0]) - 40);
          if (g.x) { expect(g.x[0]).toBeGreaterThan(g.box[1] - 24); expect(g.x[1]).toBeLessThan(g.t[2]); }
        }
      });

      test(`${pg.name} at ${vp.width}: the ⋯ menu opens whole with External links, Refresh and Re-pull reachable and no id twice (FR-5)`, async () => {
        await page.setViewportSize(vp);
        await page.goto("/" + pg.hash);
        await page.reload();
        await expect(page.locator(pg.ready)).toBeVisible({ timeout: 20_000 });
        await page.locator(".pagebar").first().scrollIntoViewIfNeeded();
        expect(await duplicateIds(page)).toEqual([]);
        // phone: the album's single menus are replaced by one ⋯, which comes after the primary. A film's and a series' header has no such menus at
        // any width (DEB-8583, FR-1): its ⋯ is inside `.pb-acts`.
        if (pg.name === "album") for (const c of [".pb-links", ".pb-repull"]) await expect(page.locator(`.pagebar > ${c}`)).toBeHidden();
        else for (const c of [".pb-links", ".pb-refresh", ".pb-repull"]) await expect(page.locator(`.pagebar ${c}`)).toHaveCount(0);
        const moreSel = pg.name === "album" ? ".pagebar > .pb-more" : ".pb-acts > .pb-more";
        const more = page.locator(moreSel);
        await expect(more).toBeVisible();
        const order = await page.evaluate((sel) => {
          const s = document.querySelector(".pagebar .split, .pagebar > button.btn.primary")!.getBoundingClientRect();
          const m = document.querySelector(sel)!.getBoundingClientRect();
          return { primaryTop: s.top, moreTop: m.top, primaryLeft: s.left, moreLeft: m.left };
        }, moreSel);
        expect(order.moreLeft).toBeGreaterThan(order.primaryLeft);
        expect(Math.abs(order.moreTop - order.primaryTop)).toBeLessThan(30);
        await more.locator(".menu-btn").click();
        const menu = more.locator(".menu");
        await expect(menu).toBeVisible();
        const heads = pg.name === "album" ? ["External links", "Re-pull"] : ["External links", "Re-pull", "Refresh"];
        for (const h of heads) await expect(menu.locator(".pb-sect > .mh, .pb-sect .mh").filter({ hasText: new RegExp(`^${h}$`) }).first()).toBeVisible();
        if (pg.name !== "album") await expect(menu.locator(".refresh-body .menu-item[data-feature]")).toHaveCount(3, { timeout: 15_000 });
        const box = (await menu.boundingBox())!;
        expect(box.x).toBeGreaterThanOrEqual(0);
        expect(box.x + box.width).toBeLessThanOrEqual(vp.width);
        expect(box.y).toBeGreaterThanOrEqual(0);
        expect(box.y + box.height).toBeLessThanOrEqual(vp.height);
        // DEB-8568 (FR-5): the menu's top clears the sticky top bar. Chrome's URL bar makes `100vh` taller than the visible viewport, so
        // the menu's height has to be in `dvh`; the rule is checked as CSS because a headless run has no URL bar to show it.
        const bar = await page.locator(".app-topbar").first().boundingBox();
        if (bar) expect(box.y).toBeGreaterThanOrEqual(bar.y + bar.height);
        expect(await menu.evaluate((m) => [...document.styleSheets].flatMap((s) => { try { return [...s.cssRules]; } catch { return []; } })
          .flatMap((r) => r instanceof CSSMediaRule ? [...r.cssRules] : [r])
          .some((r) => r instanceof CSSStyleRule && r.selectorText?.includes(".pb-more .menu") && r.cssText.includes("100dvh")))).toBeTruthy();
        // no sub-line runs off the menu's edge
        const wide = await menu.evaluate((m) => [...m.querySelectorAll(".mi-sub")].filter((s) => s.getBoundingClientRect().right > m.getBoundingClientRect().right + 1).length);
        expect(wide).toBe(0);
        // the last section is reachable: scrolling the menu itself does not close it
        await menu.evaluate((m) => { m.scrollTop = m.scrollHeight; });
        await expect(menu).toBeVisible();
        await expect(menu.locator(".pb-sect").last().locator(".menu-item").last()).toBeInViewport();
        await page.keyboard.press("Escape");
        await expect(menu).toBeHidden();
      });

      test(`${pg.name} at ${vp.width}: the title and Save & sync are on the first screen (FR-5)`, async () => {
        if (vp.height < 800 && pg.name === "album") test.skip(true, "the album's header is ~700 px at 375 — the spec's non-goal");
        await page.setViewportSize(vp);
        await page.goto("/" + pg.hash);
        await page.reload();
        await expect(page.locator(pg.ready)).toBeVisible({ timeout: 20_000 });
        const y = await page.evaluate(() => ({
          title: document.querySelector(".pagebar h1, .pagebar h2")!.getBoundingClientRect().bottom,
          primary: (document.querySelector(".pagebar .split .btn.primary, .pagebar button.btn.primary") as HTMLElement).getBoundingClientRect().bottom,
        }));
        expect(y.title).toBeLessThan(vp.height);
        expect(y.primary).toBeLessThan(vp.height);
      });
    }

    for (const name of ["film", "series"]) {
      test(`${name} at ${vp.width}: every card of the side column spans the content width and the poster is a thumbnail (FR-1, FR-2)`, async () => {
        await page.setViewportSize(vp);
        await page.goto("/" + (name === "film" ? `#/media/${FILM}` : `#/media/${SERIES}`));
        await page.reload();
        await expect(page.locator("#detail-tabs")).toBeVisible({ timeout: 20_000 });
        const g = await page.evaluate(() => {
          const metaCard = [...document.querySelectorAll("#tab-overview .card")].find((c) => c.closest(".det-rail") == null)!.getBoundingClientRect();
          const cards = [...document.querySelectorAll("#tab-overview .det-rail > *")].map((c) => c.getBoundingClientRect().width);
          const img = document.querySelector(".det-poster .det-poster-img")?.getBoundingClientRect();
          return { metaWidth: metaCard.width, cards, img: img ? [img.width, img.left - document.querySelector(".det-poster")!.getBoundingClientRect().left] : null };
        });
        expect(g.cards.length).toBeGreaterThanOrEqual(2);
        for (const w of g.cards) expect(Math.abs(w - g.metaWidth)).toBeLessThanOrEqual(2);
        if (g.img) expect(g.img[0]).toBeLessThanOrEqual(150);
      });
    }

    test(`series at ${vp.width}: Seasons & episodes' two cards are full width (FR-1)`, async () => {
      await page.setViewportSize(vp);
      await page.goto("/" + `#/media/${SERIES}`);
      await page.reload();
      await expect(page.locator("#detail-tabs")).toBeVisible({ timeout: 20_000 });
      await page.locator("#detail-tabs > *", { hasText: "Seasons" }).click();
      const g = await page.evaluate(() => {
        const rail = document.querySelector("#tab-episodes .det-rail")!.getBoundingClientRect();
        const kids = [...document.querySelectorAll("#tab-episodes .det-rail > *")].map((c) => c.getBoundingClientRect().width);
        return { rail: rail.width, kids, vw: window.innerWidth };
      });
      expect(g.rail).toBeGreaterThan(g.vw - 60);
      for (const w of g.kids) expect(Math.abs(w - g.rail)).toBeLessThanOrEqual(2);
    });
  }

  test("at 1280 px nothing of the phone layout shows: the rail is 220 px, and the film's and series' header holds Pull from TMDB, Save & sync and one ⋯ (FR-6; DEB-8583 FR-1)", async () => {
    await page.setViewportSize({ width: 1280, height: 900 });
    for (const hash of [`#/media/${FILM}`, `#/media/${SERIES}`]) {
      await page.goto("/" + hash);
      await page.reload();
      await expect(page.locator("#detail-tabs")).toBeVisible({ timeout: 20_000 });
      await expect(page.locator(".pb-acts > .pb-more")).toBeVisible();
      for (const c of [".pb-links", ".pb-refresh", ".pb-repull"]) await expect(page.locator(`.pagebar ${c}`)).toHaveCount(0);
      expect(await page.locator("#tab-overview .det-rail").evaluate((e) => e.getBoundingClientRect().width)).toBe(220);
      const [sw, w] = await noSideways(page);
      expect(sw).toBe(w);
      expect(await duplicateIds(page)).toEqual([]);
    }
    await page.goto("/" + `#/album/${ALBUM}`);
    await page.reload();
    await expect(page.locator("#al-tabs span.on")).toBeVisible({ timeout: 20_000 });
    // the album's own ⋯ stays on desktop with its flat list, and has no section headings showing
    await page.locator(".pagebar > .pb-more .menu-btn").click();
    await expect(page.locator(".pagebar > .pb-more .menu-item[data-a='find']")).toBeVisible();
    await expect(page.locator(".pagebar > .pb-more .pb-sect").first()).toBeHidden();
  });
});
