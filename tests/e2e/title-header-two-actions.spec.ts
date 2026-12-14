import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-8606 (DEB-8583, FR-1–FR-7) — a title page's two main actions are always in reach: a film's and a series' header holds Pull from TMDB, Save & sync and one ⋯
 * at every width, the seven facts are one quiet line under the title, and a disabled action shows its reason.
 *
 * Real server and admin page; the titles are stand-ins served by `page.route` over `GET /api/media/{id}`, `…/drift`, `…/refresh` and `POST …/repull`. Nothing is written.
 * What a human has to look at — the likeness to the round's `opt1` pictures in both themes, and Pull from TMDB refreshing a real title — is on the QA task.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const FILM = "8606f000000000000000000000000001";
const SERIES = "8606f000000000000000000000000002";
const LOCKED = "8606f000000000000000000000000003";
const NOMATCH = "8606f000000000000000000000000004";
const NFOOFF = "8606f000000000000000000000000005";

const SIZES = [{ width: 1280, height: 800 }, { width: 412, height: 915 }, { width: 375, height: 667 }];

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

function media(id: string, o: Record<string, unknown> = {}) {
  const kind = o.kind ?? "MOVIE";
  return JSON.stringify({
    id, title: "An Example Title With A Rather Long Name That Takes Two Lines", year: 2001, kind, path: "/fixture/title", jellyfinId: id,
    tmdbId: 603, imdbId: "tt0000001", originalLanguage: "en", posterPath: null, backdropPath: null, overview: "An example overview.",
    tracks: [], episodes: [], issueCount: 0, scannedAt: 0, ...o,
  });
}

const TITLES: Record<string, string> = {
  [FILM]: media(FILM),
  [SERIES]: media(SERIES, { kind: "TV_SHOW" }),
  [LOCKED]: media(LOCKED, { tmdbMatchLocked: true }),
  [NOMATCH]: media(NOMATCH, { tmdbId: null }),
  [NFOOFF]: media(NFOOFF, { languageMix: true, resolvedLanguage: null }),
};

const REFRESH = JSON.stringify({
  items: [
    { feature: "find", name: "Find new & changed", hint: "Look for what changed", live: true },
    { feature: "metadata", name: "Metadata & artwork", hint: "Re-read TMDB", live: true },
    { feature: "health", name: "Health", live: false, reason: "Switched off in Settings" },
  ],
  seasons: [], note: "Each one runs on the media lane.",
});

const PULL = "There is no TMDB match to pull from yet — use Find / fix match… first.";
const LOCK = "The match is locked, so a pull would change nothing — use Find / fix match… to re-enable it.";

async function stub(page: Page, repull?: { seen: string[]; release: Promise<void> }) {
  for (const id of Object.keys(TITLES)) {
    await page.route(`**/api/media/${id}`, (r) => r.fulfill({ contentType: "application/json", body: TITLES[id] }));
    await page.route(`**/api/media/${id}/drift`, (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ state: "converged", fields: [] }) }));
    await page.route(`**/api/media/${id}/refresh`, (r) => r.fulfill({ contentType: "application/json", body: REFRESH }));
    await page.route(`**/api/media/${id}/repull`, async (r) => {
      repull?.seen.push(`${r.request().method()} ${new URL(r.request().url()).pathname}`);
      if (repull) await repull.release;
      await r.fulfill({ contentType: "application/json", body: TITLES[id] });
    });
  }
  await page.route("**/image.tmdb.org/**", (r) => r.abort());
}

const open = async (page: Page, id: string, size: { width: number; height: number }) => {
  await page.setViewportSize(size);
  await page.goto(`/#/media/${id}`);
  await page.reload();
  await expect(page.locator("#detail-tabs")).toBeVisible({ timeout: 20_000 });
  await expect(page.locator(".pb-acts")).toBeVisible();
};
const sideways = (page: Page) => page.evaluate(() => [document.documentElement.scrollWidth, window.innerWidth]);
const duplicateIds = (page: Page) => page.evaluate(() => {
  const seen = new Set<string>(); const dup: string[] = [];
  document.querySelectorAll("[id]").forEach((e) => { if (seen.has(e.id)) dup.push(e.id); seen.add(e.id); });
  return dup;
});
const noSideways = async (page: Page, what: string) => { const [sw, w] = await sideways(page); expect(sw, what).toBe(w); };

test.describe.serial("A title page's two main actions are always in reach (DEB-8583)", () => {
  let page: Page;
  const repull = { seen: [] as string[], release: Promise.resolve() };
  let releaseRepull: () => void = () => {};

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage({ viewport: SIZES[0] });
    await login(page);
    await stub(page, repull);
  });
  test.afterAll(async () => { await page.close(); });

  for (const size of SIZES) {
    for (const [name, id] of [["film", FILM], ["series", SERIES]] as const) {
      test(`${name} at ${size.width}: Pull from TMDB and Save & sync are on the first screen, one primary, one ⋯, one line (FR-1, FR-6, FR-7)`, async () => {
        await open(page, id, size);
        const pull = page.locator("#repull-btn");
        const save = page.locator("#write-nfo-refresh-btn");
        await expect(pull).toBeVisible();
        await expect(save).toBeVisible();
        await expect(pull).toBeEnabled();
        await expect(pull).toContainText("Pull from TMDB");
        await expect(pull).not.toHaveClass(/\bprimary\b/);
        // three controls, one primary
        expect(await page.locator(".pb-acts > .pb-tmdb, .pb-acts > .split, .pb-acts > .pb-more").count()).toBe(3);
        expect(await page.locator(".pb-acts button.btn.primary").count()).toBe(1);
        // none of the three old menus is in the header at any width
        for (const c of [".pb-links", ".pb-refresh", ".pb-repull"]) await expect(page.locator(`.pagebar ${c}`)).toHaveCount(0);
        // without opening anything, and above the fold
        for (const b of [pull, save]) {
          const box = (await b.boundingBox())!;
          expect(box.y + box.height, "above the fold").toBeLessThan(size.height);
        }
        // the labels: Save & sync shortens on a phone, Pull from TMDB never does
        expect((await save.innerText()).replace(/\s+/g, " ").trim()).toBe(size.width <= 640 ? "Save & sync ↻" : "Save & sync to Jellyfin ↻");
        // the ⟲ goes at ≤ 400 px so the row fits on one line at 375
        expect(await pull.locator(".mi-ic").isVisible()).toBe(size.width > 400);
        if (size.width <= 640) {
          const tops = await page.locator(".pb-acts > *").evaluateAll((els) => els.map((e) => Math.round(e.getBoundingClientRect().top)));
          expect(Math.max(...tops) - Math.min(...tops), `the three controls share one line: ${tops}`).toBeLessThanOrEqual(6);
          const g = await page.evaluate(() => ({
            title: document.querySelector(".pagebar h2")!.getBoundingClientRect().bottom,
            facts: document.querySelector(".pb-facts")!.getBoundingClientRect(),
            acts: document.querySelector(".pb-acts")!.getBoundingClientRect(),
          }));
          expect(g.facts.top, "the facts sit under the title").toBeGreaterThanOrEqual(g.title - 1);
          expect(g.acts.top, "the actions sit under the facts").toBeGreaterThanOrEqual(g.facts.bottom - 1);
        } else {
          const g = await page.evaluate(() => ({
            pb: document.querySelector(".pagebar")!.getBoundingClientRect(),
            acts: document.querySelector(".pb-acts")!.getBoundingClientRect(),
            facts: document.querySelector(".pb-facts")!.getBoundingClientRect(),
          }));
          expect(g.pb.right - g.acts.right, "the actions are right-aligned").toBeLessThan(32);
          expect(g.facts.top, "the facts are row 2, under the actions").toBeGreaterThanOrEqual(g.acts.bottom - 1);
        }
        expect(await duplicateIds(page)).toEqual([]);
        await noSideways(page, `${name} at ${size.width}`);
      });
    }
  }

  test("a click on Pull from TMDB posts /repull and the button reads Pulling… while it runs (FR-2)", async () => {
    await open(page, FILM, SIZES[1]);
    repull.seen.length = 0;
    repull.release = new Promise<void>((res) => { releaseRepull = res; });
    await page.locator("#repull-btn").click();
    await expect(page.locator("#repull-btn")).toContainText("Pulling…");
    await expect(page.locator("#repull-btn")).toBeDisabled();
    await expect.poll(() => repull.seen).toEqual(["POST /api/media/" + FILM + "/repull"]);
    releaseRepull();
    await expect(page.locator("#detail-msg")).toContainText("TMDB data refreshed", { timeout: 10_000 });
    await expect(page.locator("#repull-btn")).toContainText("Pull from TMDB", { timeout: 10_000 });
    expect(await duplicateIds(page)).toEqual([]);
  });

  for (const size of SIZES) {
    for (const [name, id] of [["film", FILM], ["series", SERIES]] as const) {
      test(`${name} at ${size.width}: the ⋯ lists External links, Re-pull, Refresh in that order, with no From TMDB, and the page does not scroll sideways (FR-4, FR-7)`, async () => {
        await open(page, id, size);
        const more = page.locator(".pb-acts > .pb-more");
        await more.locator(".menu-btn").click();
        const menu = more.locator(".menu");
        await expect(menu).toBeVisible();
        const heads = await menu.locator(".pb-sect").evaluateAll((els) => els.map((e) => e.querySelector(".mh")!.textContent!.trim()));
        expect(heads).toEqual(["External links", "Re-pull", "Refresh"]);
        await expect(menu.locator(".refresh-body .menu-item[data-feature]")).toHaveCount(3, { timeout: 15_000 });
        await expect(menu.locator(".repull-jellyfin")).toContainText("From Jellyfin…");
        await expect(menu).not.toContainText("From TMDB");
        expect(await page.locator(".repull-tmdb").count(), "Pull from TMDB is the one door").toBe(1);
        // the refresh list lives in the Refresh section, once
        expect(await menu.locator(".pb-sect.pfx #refresh-menu-body").count()).toBe(1);
        // `pfx` / `pf-menu` belong on the Refresh section, never on the ⋯ menu itself
        expect(await menu.evaluate((m) => m.classList.contains("pfx") || m.classList.contains("pf-menu"))).toBe(false);
        // inside the screen, and From Jellyfin… needs no scroll (at 1280 × 800 it used to)
        const box = (await menu.boundingBox())!;
        expect(box.x).toBeGreaterThanOrEqual(0);
        expect(box.x + box.width).toBeLessThanOrEqual(size.width);
        expect(box.y + box.height).toBeLessThanOrEqual(size.height);
        await expect(menu.locator(".repull-jellyfin")).toBeInViewport();
        if (size.width > 640) {
          expect(box.width).toBeGreaterThanOrEqual(319);
          expect(box.width).toBeLessThanOrEqual(361);
        }
        await noSideways(page, `${name} at ${size.width} with ⋯ open`);
        expect(await duplicateIds(page)).toEqual([]);
        await page.keyboard.press("Escape");
        await expect(menu).toBeHidden();
      });
    }
  }

  for (const size of SIZES) {
    test(`a locked match at ${size.width}: Pull from TMDB is disabled with its reason on screen, a 🔒 fact joins the line (FR-3, FR-5)`, async () => {
      await open(page, LOCKED, size);
      const pull = page.locator("#repull-btn");
      await expect(pull).toBeDisabled();
      await expect(pull).toHaveAttribute("title", LOCK);
      await expect(page.locator("#write-nfo-refresh-btn")).toBeEnabled();
      // a tap on the disabled button changes nothing and the reason stays in view
      await pull.click({ force: true });
      const why = page.locator("#pb-why");
      await expect(why).toBeVisible();
      expect((await why.innerText()).replace(/\s+/g, " ").trim()).toContain(LOCK);
      await expect(page.locator(".pb-facts #lock-chip")).toContainText("Match locked");
      // a block paragraph, not a row of flex items
      expect(await why.evaluate((e) => getComputedStyle(e).display)).toBe("block");
      // a disabled button looks disabled
      expect(await pull.evaluate((e) => parseFloat(getComputedStyle(e).opacity))).toBeLessThan(1);
      expect(await pull.evaluate((e) => getComputedStyle(e).cursor)).toBe("not-allowed");
      // the link in the sentence opens Find / fix match…
      await why.locator("a.pb-find-match").click();
      await expect(page.locator("#tmdb-match-modal-overlay")).toBeVisible();
      await page.keyboard.press("Escape");
      await page.evaluate(() => document.getElementById("tmdb-match-modal-overlay")?.remove());
      await page.locator(".pb-acts > .pb-more .menu-btn").click();
      await noSideways(page, `locked at ${size.width} with ⋯ open`);
      await page.keyboard.press("Escape");
      expect(await duplicateIds(page)).toEqual([]);
    });

    test(`no TMDB match at ${size.width}: Pull from TMDB and Save & sync are both disabled, one reason line says why (FR-3)`, async () => {
      await open(page, NOMATCH, size);
      await expect(page.locator("#repull-btn")).toBeDisabled();
      await expect(page.locator("#repull-btn")).toContainText("Pull from TMDB");
      await expect(page.locator("#repull-btn")).toHaveAttribute("title", PULL);
      await expect(page.locator("#write-nfo-refresh-btn")).toBeDisabled();
      await expect(page.locator("#write-nfo-refresh-btn")).toHaveClass(/\bprimary\b/);
      await page.locator("#repull-btn").click({ force: true });
      await expect(page.locator("#pb-why")).toHaveCount(1);
      await expect(page.locator("#pb-why")).toBeVisible();
      expect((await page.locator("#pb-why").innerText()).replace(/\s+/g, " ").trim()).toBe(PULL);
      await expect(page.locator("#match-badge")).toHaveText("No TMDB match");
      await expect(page.locator("#lock-chip")).toHaveCount(0);
      await page.locator(".pb-acts > .pb-more .menu-btn").click();
      await noSideways(page, `no match at ${size.width} with ⋯ open`);
      await page.keyboard.press("Escape");
      expect(await duplicateIds(page)).toEqual([]);
    });

    test(`NFO writing unavailable at ${size.width}: Save & sync is disabled in its place as the primary, with its reason; Pull from TMDB stays live (FR-3)`, async () => {
      await open(page, NFOOFF, size);
      await expect(page.locator("#repull-btn")).toBeEnabled();
      const save = page.locator("#write-nfo-refresh-btn");
      await expect(save).toBeDisabled();
      await expect(save).toHaveClass(/\bprimary\b/);
      await expect(save).toHaveAttribute("title", /No primary language set/);
      await expect(page.locator("#pb-why")).toContainText("No primary language set");
      expect(await save.evaluate((e) => parseFloat(getComputedStyle(e).opacity))).toBeLessThan(1);
      expect(await save.evaluate((e) => getComputedStyle(e).boxShadow)).toBe("none");
      await noSideways(page, `nfo off at ${size.width}`);
    });
  }

  test("the facts are one container under the title row, quiet, with the warnings and the age rating's colour left on (FR-5)", async () => {
    await open(page, FILM, SIZES[0]);
    const order = await page.locator(".pb-facts > *").evaluateAll((els) => els.map((e) => e.id || e.className));
    expect(order.slice(0, 3)).toEqual(["match-badge", "audio-flags", "subtitle-flags"]);
    const matched = page.locator("#match-badge");
    await expect(matched).toHaveText("TMDB matched");
    const look = await matched.evaluate((e) => { const s = getComputedStyle(e); return { bg: s.backgroundColor, border: s.borderTopColor, pl: s.paddingLeft, before: getComputedStyle(e, "::before").content }; });
    expect(look.bg).toBe("rgba(0, 0, 0, 0)");
    expect(look.border).toBe("rgba(0, 0, 0, 0)");
    expect(look.pl).toBe("0px");
    expect(look.before).toContain("✓");
    // the AUDIO / SUBTITLES words stay
    await expect(page.locator("#audio-flags .af-label")).toBeVisible();
    // one row at 1280
    const mids = await page.locator(".pb-facts > :visible").evaluateAll((els) => els.map((e) => { const r = e.getBoundingClientRect(); return Math.round(r.top + r.height / 2); }));
    expect(Math.max(...mids) - Math.min(...mids), `the facts share one row: ${mids}`).toBeLessThanOrEqual(4);
    // No TMDB match keeps its colour
    await open(page, NOMATCH, SIZES[0]);
    const warn = await page.locator("#match-badge").evaluate((e) => getComputedStyle(e).backgroundColor);
    expect(warn).not.toBe("rgba(0, 0, 0, 0)");
  });

  test("the Dashboard's header is unchanged at 412 (FR-7)", async () => {
    await page.setViewportSize(SIZES[1]);
    await page.goto("/#/dashboard");
    await page.reload();
    const bar = page.locator(".pagebar").first();
    await expect(bar).toBeVisible({ timeout: 20_000 });
    expect(await page.locator(".pagebar:has(.pb-acts), .pagebar:has(.pb-more)").count()).toBe(0);
    const look = await bar.evaluate((e) => {
      const h = e.querySelector("h1, h2") as HTMLElement | null;
      const sp = e.querySelector(".spacer") as HTMLElement | null;
      return { rowGap: getComputedStyle(e).rowGap, h: h ? getComputedStyle(h).flexBasis : null, spacer: sp ? getComputedStyle(sp).flexBasis : null };
    });
    expect(look.rowGap).toBe("13px");
    expect(look.h).not.toBe("100%");
    expect(look.spacer).not.toBe("100%");
    await noSideways(page, "dashboard at 412");
  });
});
