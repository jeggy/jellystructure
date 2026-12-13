import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-8271 (DEB-8440, FR-7..FR-10, FR-12, FR-13, FR-15) — the admin album page on a phone: the header is a thumbnail with a *Details*
 * fold, Tracks is a row per track, the Tracks header has nine cells and a disc header is not a gap.
 *
 * Real server and admin page; the albums are invented stand-ins served by `page.route` over `GET /api/music/album/{id}/page`.
 * Nothing is written. The episode half of the spec lives in its own `describe` below the album's.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";

// 11 of 13 tracks held (two gap rows), one that re-encodes on a phone, one disc
const GAPS = "8440f000-0000-0000-0000-000000000001";
// two discs, no match — a disc header row between the discs
const DISCS = "8440f000-0000-0000-0000-000000000002";
// the gapped album with the drift banner showing
const BANNER = "8440f000-0000-0000-0000-000000000003";

const PHONES = [{ width: 412, height: 915 }, { width: 375, height: 667 }];
const FOLDER = "/fixture/music/An Example Artist/An Example Album With A Rather Long Folder Name (2001) [FLAC]";

const ARTIST = { artistId: "8440a000000000000000000000000001", name: "An Example Artist" };

function track(id: string, n: number, disc: number | null, over: Record<string, unknown> = {}) {
  return {
    id, disc, position: n, title: `Example track number ${n}`, artists: [], length_ms: 180_000 + n * 1_000, format: "flac", sample_rate: 44100,
    reencodes: false, browser: true, recording: "agrees", lyrics: n % 2 ? "synced" : "none", gain_db: -6.5 - n / 10, versions: [], js_tags: [], ...over,
  };
}

function album(id: string, over: Record<string, unknown>, tracks: unknown[], page: Record<string, unknown> = {}) {
  return JSON.stringify({
    album: {
      id, title: "An Example Album", year: 2001, path: FOLDER, albumArtists: [ARTIST], trackCount: tracks.length, durationMs: 2_400_000,
      matchState: "matched", releaseGroupMbid: "8440f000-0000-0000-0000-00000000aaaa", release: { mbid: "8440f000-0000-0000-0000-00000000bbbb", country: "XE", date: "2001-05-01", label: "Example Records", format: "CD", trackCount: 13 },
      ...over,
    },
    tracks, library: "Music", type: "album", year: 2001, jellyfin_url: "https://example.invalid/jf", ...page,
  });
}

const HELD = [1, 2, 3, 5, 6, 7, 8, 10, 11, 12, 13].map((n) => track(`gap-${n}`, n, 1, n === 6 ? { format: "ape", reencodes: true, browser: false } : n === 7 ? { recording: "disagrees" } : {}));
const TWO_DISCS = [1, 2, 3].map((n) => track(`d1-${n}`, n, 1)).concat([1, 2, 3].map((n) => track(`d2-${n}`, n, 2)));
const BODIES: Record<string, string> = {
  [GAPS]: album(GAPS, {}, HELD, { version_summary: "Live · all 11 songs" }),
  [DISCS]: album(DISCS, { matchState: "unmatched" }, TWO_DISCS),
  [BANNER]: album(BANNER, { nfoDriftAt: 1700000000, nfoDriftFields: 3, jellyfinLocked: ["Name", "Genres"] }, HELD, { drift: 3, jellyfin_locked: ["Name", "Genres"] }),
};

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

async function stubAlbums(page: Page) {
  for (const [id, body] of Object.entries(BODIES)) {
    await page.route(`**/api/music/album/${id}/page`, (r) => r.fulfill({ contentType: "application/json", body }));
  }
  await page.route("**/image.tmdb.org/**", (r) => r.abort());
}

async function openAlbum(page: Page, id: string, vp: { width: number; height: number }) {
  await page.setViewportSize(vp);
  await page.goto(`/#/album/${id}`);
  await page.reload();
  await expect(page.locator("#al-tabs span.on")).toBeVisible({ timeout: 20_000 });
  await expect(page.locator(".al-trk tbody tr").first()).toBeVisible({ timeout: 15_000 });
}

test.describe.serial("The album page on a phone (DEB-8271)", () => {
  let page: Page;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage({ viewport: PHONES[0] });
    await login(page);
    await stubAlbums(page);
  });
  test.afterAll(async () => { await page.close(); });

  for (const vp of PHONES) {
    test(`album at ${vp.width}: the header is a 96 px thumbnail, closed it is short, and Details opens and closes the fold (FR-7)`, async () => {
      await openAlbum(page, GAPS, vp);
      const h = await page.evaluate(() => ({
        cover: document.querySelector(".mu-pb.al-pb .al-cover")!.getBoundingClientRect().width,
        pb: document.querySelector(".mu-pb.al-pb")!.getBoundingClientRect().height,
        fold: getComputedStyle(document.querySelector(".mu-pb.al-pb .mu-fold")!).display,
        foldb: (document.querySelector(".mu-foldb") as HTMLElement).getBoundingClientRect().height,
      }));
      expect(h.cover).toBe(96);
      expect(h.pb).toBeLessThanOrEqual(240);
      expect(h.fold).toBe("none");
      expect(h.foldb).toBeGreaterThanOrEqual(44);
      const details = page.locator(".mu-foldb");
      await expect(details).toBeVisible();
      await expect(details).toHaveAttribute("aria-expanded", "false");

      await details.click();
      await expect(details).toHaveAttribute("aria-expanded", "true");
      expect(await page.locator(".mu-pb.al-pb .mu-fold").evaluate((e) => getComputedStyle(e).display)).not.toBe("none");
      await expect(page.locator(".mu-pb.al-pb").first()).toHaveClass(/\bon\b/);
      await expect(page.locator(".mu-fold .mono", { hasText: "An Example Album With A Rather Long Folder Name" })).toBeVisible();
      await expect(page.locator(".mu-pbm .btn", { hasText: "Convert" })).toBeVisible();
      const [sw, w] = await page.evaluate(() => [document.documentElement.scrollWidth, window.innerWidth]);
      expect(sw, "the open header does not scroll the page sideways").toBe(w);

      await details.click();
      await expect(details).toHaveAttribute("aria-expanded", "false");
      expect(await page.locator(".mu-pb.al-pb .mu-fold").evaluate((e) => getComputedStyle(e).display)).toBe("none");

      // the open state is not remembered: the page painted again (another album and back) starts closed
      await details.click();
      await expect(details).toHaveAttribute("aria-expanded", "true");
      await page.evaluate((id) => { location.hash = `#/album/${id}`; }, DISCS);
      await expect(page.locator(".al-trk tr.disc").first()).toBeVisible();
      await page.evaluate((id) => { location.hash = `#/album/${id}`; }, GAPS);
      await expect(page.locator(".al-trk tr.gap").first()).toBeVisible();
      await expect(page.locator(".mu-foldb")).toHaveAttribute("aria-expanded", "false");
      expect(await page.locator(".mu-pb.al-pb").evaluate((e) => e.classList.contains("on"))).toBe(false);
    });

    test(`album at ${vp.width}: Tracks is a row per track — the box does not scroll, every cell lies inside it (FR-8)`, async () => {
      await openAlbum(page, GAPS, vp);
      const g = await page.evaluate(() => {
        const box = document.querySelector(".al-trkbox") as HTMLElement;
        const b = box.getBoundingClientRect();
        const outside: string[] = [];
        for (const tr of box.querySelectorAll(".al-trk tbody tr:not(.gap):not(.disc):not(.ed-div)")) {
          for (const td of tr.querySelectorAll("td")) {
            const r = td.getBoundingClientRect();
            if (r.width === 0 && r.height === 0) continue;
            if (r.left < b.left - 1 || r.right > b.right + 1) outside.push(`${(tr.querySelector(".vr-num") as HTMLElement)?.innerText}:${td.className}`);
          }
        }
        return { sw: box.scrollWidth, cw: box.clientWidth, outside, head: getComputedStyle(document.querySelector(".al-trk thead")!).display, rows: box.querySelectorAll(".al-trk tbody tr:not(.gap)").length };
      });
      expect(g.sw).toBe(g.cw);
      expect(g.outside).toEqual([]);
      expect(g.head).toBe("none");
      expect(g.rows).toBe(11);
      const [sw, w] = await page.evaluate(() => [document.documentElement.scrollWidth, window.innerWidth]);
      expect(sw).toBe(w);
    });

    test(`album at ${vp.width}: a gap row keeps its stripe on the row, a disc header has none (FR-8, FR-10)`, async () => {
      await openAlbum(page, GAPS, vp);
      const gap = await page.locator(".al-trk tr.gap").first().evaluate((e) => getComputedStyle(e).backgroundImage);
      expect(gap).toContain("gradient");
      expect(await page.locator(".al-trk tr.gap").count()).toBe(2);
      await openAlbum(page, DISCS, vp);
      const discs = page.locator(".al-trk tr.disc");
      await expect(discs).toHaveCount(2);
      for (let i = 0; i < 2; i++) {
        const d = await discs.nth(i).evaluate((e) => ({ row: getComputedStyle(e).backgroundImage, cell: getComputedStyle(e.querySelector("td")!).backgroundImage, style: e.querySelector("td")!.getAttribute("style") }));
        expect(d.row).not.toContain("gradient");
        expect(d.cell).not.toContain("gradient");
        expect(d.style).toBeNull();
      }
      await expect(page.locator(".al-trk tr.gap")).toHaveCount(0);
    });

    test(`album at ${vp.width}: a track's tag menu opens whole (FR-8)`, async () => {
      await openAlbum(page, GAPS, vp);
      const wrap = page.locator(".al-trk tbody tr .menu-wrap").nth(2);
      await wrap.scrollIntoViewIfNeeded();
      await wrap.locator(".menu-btn").click();
      const menu = wrap.locator(".menu");
      await expect(menu).toBeVisible();
      const box = (await menu.boundingBox())!;
      expect(box.x).toBeGreaterThanOrEqual(0);
      expect(box.x + box.width).toBeLessThanOrEqual(vp.width);
      expect(box.y).toBeGreaterThanOrEqual(0);
      expect(box.y + box.height).toBeLessThanOrEqual(vp.height);
      await page.keyboard.press("Escape");
      await expect(menu).toBeHidden();
    });
  }

  test("album at 412 × 915 with the drift banner showing: the tab strip ends on the first screen (FR-12)", async () => {
    await openAlbum(page, BANNER, PHONES[0]);
    await expect(page.locator("#al-banners .pnote, #al-banners > *").first()).toBeVisible();
    expect(await page.evaluate(() => window.scrollY)).toBe(0);
    expect(await page.locator("#al-tabs").evaluate((e) => e.getBoundingClientRect().bottom)).toBeLessThanOrEqual(915);
  });

  test("album at 375 × 667 with no banner showing: the tab strip ends on the first screen (FR-12)", async () => {
    await openAlbum(page, GAPS, PHONES[1]);
    expect(await page.locator("#al-banners > *").count()).toBe(0);
    expect(await page.evaluate(() => window.scrollY)).toBe(0);
    expect(await page.locator("#al-tabs").evaluate((e) => e.getBoundingClientRect().bottom)).toBeLessThanOrEqual(667);
  });

  test("at 1280 px the album is today's: a 160 px cover, no Details, the fold is display: contents, nine header cells (FR-9, FR-13)", async () => {
    for (const id of [GAPS, DISCS]) {
      await openAlbum(page, id, { width: 1280, height: 800 });
      const g = await page.evaluate(() => ({
        cover: document.querySelector(".mu-pb.al-pb .al-cover")!.getBoundingClientRect().width,
        foldb: getComputedStyle(document.querySelector(".mu-foldb")!).display,
        fold: getComputedStyle(document.querySelector(".mu-fold")!).display,
        head: getComputedStyle(document.querySelector(".al-trk thead tr")!).display,
        cells: document.querySelectorAll(".al-trk thead tr th").length,
        body: document.querySelectorAll(".al-trk tbody tr:not(.gap):not(.disc) > td").length / document.querySelectorAll(".al-trk tbody tr:not(.gap):not(.disc)").length,
        scrolls: getComputedStyle(document.querySelector(".al-trkbox")!).overflowX,
        sw: document.documentElement.scrollWidth, w: window.innerWidth,
      }));
      expect(g.cover).toBe(160);
      expect(g.foldb).toBe("none");
      expect(g.fold).toBe("contents");
      expect(g.head).not.toBe("none");
      expect(g.cells).toBe(9);
      expect(g.body).toBe(9);
      expect(g.scrolls).toBe("auto");
      expect(g.sw).toBe(g.w);
    }
    // a disc header at 1280 loses the stripe the gap gave it, and stays one full-width cell
    const d = await page.locator(".al-trk tr.disc td").first().evaluate((e) => ({ bg: getComputedStyle(e).backgroundImage, weight: getComputedStyle(e).fontWeight, style: getComputedStyle(e).fontStyle, span: e.getAttribute("colspan") }));
    expect(d.bg).not.toContain("gradient");
    expect(d.weight).toBe("600");
    expect(d.style).toBe("normal");
    expect(d.span).toBe("9");
  });
});

/**
 * DEB-8441 (DEB-8271, FR-11, FR-13, FR-15) — an episode row takes two lines on a phone and is untouched on a desktop.
 *
 * The series is an invented stand-in served by `page.route` over `GET /api/media/{id}`. Nothing is written.
 */
const EP_SERIES = "8441f000000000000000000000000001";
const EP_FILE = "Example Show S01E04 With A Rather Long Stand-in Filename For The Test.mkv";

const audio = (specifier: string, kind: string, language: string | null, def = false) =>
  ({ streamIndex: Number(specifier.split(":")[1]), specifier, kind, language, codec: "aac", default: def, forced: false, title: null });

const EP_EPISODES = [
  { n: 1, title: "An Example Episode Title That Is Forty-Eight Chars", still: "/still1.jpg", tracks: [audio("0:1", "AUDIO", "eng", true)], issueCount: 0 },
  { n: 2, title: "No Still Here", still: null, tracks: [audio("0:1", "AUDIO", "eng", true)], issueCount: 0 },
  { n: 3, title: "Two Badges", still: "/still3.jpg", tracks: [audio("0:1", "AUDIO", null, true)], issueCount: 2 },
  { n: 4, title: "Ordinary", still: "/still4.jpg", tracks: [audio("0:1", "AUDIO", "eng", true), audio("0:2", "AUDIO", "dan")], issueCount: 0 },
];

function epSeries() {
  const episodes = EP_EPISODES.map((e) => ({
    filename: e.n === 4 ? EP_FILE : `Example Show S01E0${e.n}.mkv`, path: `/fixture/series/Example S01E0${e.n}.mkv`,
    seasonNumber: 1, episodeNumber: e.n, title: e.title, stillPath: e.still, tracks: e.tracks, issueCount: e.issueCount,
    resolvedLanguage: "eng", createdAt: 1700000000, partCount: 1,
  }));
  return JSON.stringify({
    id: EP_SERIES, title: "An Example Series", year: 2001, kind: "TV_SHOW", path: "/fixture/series", jellyfinId: EP_SERIES,
    tmdbId: 603, imdbId: "tt0000001", originalLanguage: "en", posterPath: null, backdropPath: null, overview: "An example overview.",
    tracks: [], episodes, issueCount: 2, scannedAt: 0,
  });
}

async function epOpen(page: Page, vp: { width: number; height: number }) {
  await page.setViewportSize(vp);
  await page.route(`**/api/media/${EP_SERIES}`, (r) => r.fulfill({ contentType: "application/json", body: epSeries() }));
  await page.route(`**/api/media/${EP_SERIES}/drift`, (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ state: "in_sync", fields: [] }) }));
  await page.route(`**/api/media/${EP_SERIES}/refresh`, (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ items: [], seasons: [], note: "" }) }));
  await page.route("**/image.tmdb.org/**", (r) => r.abort());
  await page.goto(`/#/media/${EP_SERIES}`);
  await page.reload();
  await expect(page.locator("#detail-tabs")).toBeVisible({ timeout: 20_000 });
  await page.locator('#detail-tabs [data-tab="episodes"]').click();
  await expect(page.locator(".ep-toggle-row.ep-one").first()).toBeVisible({ timeout: 20_000 });
}

test.describe.serial("episode rows", () => {
  let page: Page;
  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage({ viewport: PHONES[0] });
    await login(page);
  });
  test.afterAll(async () => { await page.close(); });

  for (const vp of PHONES) {
    test(`at ${vp.width}: every part of a row lies inside its card, › is visible, the filename is whole, no sideways scroll (FR-11)`, async () => {
      await epOpen(page, vp);
      const rows = page.locator(".ep-toggle-row.ep-one");
      expect(await rows.count()).toBe(EP_EPISODES.length);
      const bad = await rows.evaluateAll((els) => {
        const out: string[] = [];
        for (const row of els) {
          const card = row.parentElement!.getBoundingClientRect();
          const kids = [...Array.from(row.children), ...Array.from(row.querySelectorAll(".ep-line2 > *"))];
          for (const k of kids) {
            const b = k.getBoundingClientRect();
            if (b.width > 0 && (b.left < card.left - 1 || b.right > card.right + 1)) out.push(`${row.id}:${(k as HTMLElement).className}`);
          }
        }
        return out;
      });
      expect(bad).toEqual([]);
      for (const c of await page.locator(".ep-chev").all()) await expect(c).toBeVisible();

      await rows.nth(3).click();
      const fn = page.locator(".ep-fn:visible").first();
      await expect(fn).toBeVisible();
      expect(await fn.evaluate((e) => e.scrollWidth === e.clientWidth)).toBe(true);
      await expect(fn).toHaveText(EP_FILE);

      const [sw, w] = await page.evaluate(() => [document.documentElement.scrollWidth, window.innerWidth]);
      expect(sw).toBe(w);
    });
  }

  test("at 1280: .ep-line2 is display: contents and each row is one line (FR-13)", async () => {
    await epOpen(page, { width: 1280, height: 800 });
    const rows = page.locator(".ep-toggle-row.ep-one");
    expect(await rows.count()).toBe(EP_EPISODES.length);
    expect(await page.locator(".ep-line2").first().evaluate((e) => getComputedStyle(e).display)).toBe("contents");
    const spread = await rows.evaluateAll((els) => els.map((row) => {
      const kids = [...Array.from(row.children), ...Array.from(row.querySelectorAll(".ep-line2 > *"))]
        .filter((k) => !k.classList.contains("ep-line2"))
        .map((k) => { const b = k.getBoundingClientRect(); return b.top + b.height / 2; });
      return Math.max(...kids) - Math.min(...kids);
    }));
    for (const s of spread) expect(s).toBeLessThanOrEqual(2);
  });
});
