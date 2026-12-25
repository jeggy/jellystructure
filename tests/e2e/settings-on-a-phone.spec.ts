import { test, expect, Browser, BrowserContext, Page } from "@playwright/test";

/**
 * DEB-8267 (specs/requirements/settings-age-ratings-and-ai-fit-a-phone.md, DEB-8241, FR-1..FR-10) — Settings ▸ Metadata's
 * age-rating rows and Settings ▸ AI's job cards fit a phone, and a desktop window is the row it always was.
 *
 * The cascade is edited in the page only (nothing here presses Save), so the shared test stack's config is never touched. The stand-in
 * order is the round's `GB, US, SE, NL, DK`: the longest name, the longest board and the most codes. Real catalog values only.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const STAND_IN = ["GB", "US", "SE", "NL", "DK"];

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('[id="username"], input[name="username"], input[type="text"]', JF_USER);
  await page.fill('[id="password"], input[name="password"], input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

/** Opens a Settings tab on a fresh load, so the page holds what the server holds. */
async function openTab(page: Page, tab: "metadata" | "ai") {
  await page.goto(`/#/settings?tab=${tab}`);
  await page.reload();
  await expect(page.locator(tab === "metadata" ? "#rc-list" : ".aim-box").first()).toBeVisible({ timeout: 15_000 });
}

/** Puts the in-page cascade into the stand-in order by the page's own controls: remove every row, then add each region in turn. */
async function setStandInCascade(page: Page) {
  await page.evaluate(() => {
    let rm: HTMLElement | null;
    while ((rm = document.querySelector("#rc-list .rc-actions .rm"))) rm.click();
  });
  for (const code of STAND_IN) {
    await page.evaluate((c) => {
      (document.getElementById("rc-add") as HTMLElement).click();
      (document.querySelector(`#rc-menu [data-add="${c}"]`) as HTMLElement).click();
    }, code);
  }
  await expect(page.locator("#rc-list .rc-item")).toHaveCount(STAND_IN.length);
}

const codes = (page: Page) => page.locator("#rc-list .rc-item .rc-cc").allTextContents();

const PHONES = [
  { name: "phone 375px", viewport: { width: 375, height: 667 } },
  { name: "phone 412px", viewport: { width: 412, height: 915 } },
];

/** Every box in `root` that is drawn and reaches past the right edge of `root` (a closed popover is not drawn, and a box an ancestor
 *  clips — a shimmer bar inside a scroller — cannot be seen past the edge, so it is not an overflow). */
async function overflowing(page: Page, rootSelector: string) {
  return page.evaluate((sel) => {
    const out: string[] = [];
    for (const root of Array.from(document.querySelectorAll(sel))) {
      const edge = root.getBoundingClientRect().right + 0.5;
      for (const el of Array.from(root.querySelectorAll("*"))) {
        const r = el.getBoundingClientRect();
        if (r.width === 0 && r.height === 0) continue;
        // the per-viewer table's loading skeleton (AiViewersCard, its own surface: a 150 px column) is not the job card's control row
        if (el.closest(".vw-sk-row")) continue;
        let clipped = false;
        for (let a = el.parentElement; a && a !== root; a = a.parentElement) if (getComputedStyle(a).overflowX !== "visible") clipped = true;
        if (clipped) continue;
        if (r.right > edge) out.push(`${el.tagName.toLowerCase()}.${(el as HTMLElement).className} right=${r.right.toFixed(1)} > ${edge.toFixed(1)}`);
      }
    }
    return out;
  }, rootSelector);
}

test.describe.serial("Settings on a phone — age ratings and the AI cards (DEB-8267)", () => {
  let storage: Awaited<ReturnType<BrowserContext["storageState"]>>;
  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    const ctx = await browser.newContext();
    await login(await ctx.newPage());
    storage = await ctx.storageState();
    await ctx.close();
  });

  for (const vp of PHONES) {
    test(`${vp.name} — both tabs fit, nothing past a card's right edge (FR-1)`, async ({ browser }) => {
      const ctx = await browser.newContext({ storageState: storage, viewport: vp.viewport, hasTouch: true, isMobile: true });
      const page = await ctx.newPage();

      await openTab(page, "metadata");
      await setStandInCascade(page);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(vp.viewport.width);
      expect(await overflowing(page, "#sect-ageratings")).toEqual([]);
      // the codes are a wrapping line, never a column: every code chip of a row sits within one chip's height of the first
      const spread = await page.evaluate(() =>
        Array.from(document.querySelectorAll("#rc-list .rc-scale")).map((s) => {
          const tops = Array.from(s.children).map((c) => c.getBoundingClientRect().top);
          return Math.max(...tops) - Math.min(...tops);
        }),
      );
      for (const s of spread) expect(s).toBeLessThan(60);

      await openTab(page, "ai");
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(vp.viewport.width);
      expect(await overflowing(page, ".aim-box")).toEqual([]);
      await ctx.close();
    });

    test(`${vp.name} — the ⋯ menu: 44 px, Move to top, disabled on row 1, Remove (FR-3, FR-4)`, async ({ browser }) => {
      const ctx = await browser.newContext({ storageState: storage, viewport: vp.viewport, hasTouch: true, isMobile: true });
      const page = await ctx.newPage();
      await openTab(page, "metadata");
      await setStandInCascade(page);

      // line 1 is the ordinal, the code, the name and the ⋯; ▲ ▼ ✕ and the grip are gone from the narrow row
      const row3 = page.locator("#rc-list .rc-item").nth(2);
      await expect(row3.locator(".rc-actions")).toBeHidden();
      await expect(row3.locator(".rc-grip")).toBeHidden();
      await expect(row3.locator(".rc-name")).toBeVisible();
      const more = row3.locator(".rcp-more-btn");
      await expect(more).toHaveAttribute("title", "More actions");
      const box = (await more.boundingBox())!;
      expect(box.width).toBeGreaterThanOrEqual(44);
      expect(box.height).toBeGreaterThanOrEqual(44);

      await more.tap();
      const menu = row3.locator(".rcp-menu");
      await expect(menu).toBeVisible();
      const items = menu.locator(".rcp-mi");
      await expect(items).toHaveText(["⤒Move to top", "▲Move up", "▼Move down", "✕Remove"]);
      for (let i = 0; i < 4; i++) expect((await items.nth(i).boundingBox())!.height).toBeGreaterThanOrEqual(44);
      // the open popover paints over the rows below it, so the tap on its last item lands on it and not on row 5
      const last = (await items.nth(3).boundingBox())!;
      const hit = await page.evaluate(([x, y]) => (document.elementFromPoint(x, y) as HTMLElement).closest(".rcp-mi")?.textContent, [last.x + last.width / 2, last.y + last.height / 2]);
      expect(hit).toContain("Remove");

      // Move to top: row 3 (SE) becomes row 1 — ordinal 1, shown by default — and the rest keep their order
      await items.nth(0).tap();
      expect(await codes(page)).toEqual(["SE", "GB", "US", "NL", "DK"]);
      const first = page.locator("#rc-list .rc-item").first();
      await expect(first.locator(".rc-ord")).toHaveText("1");
      await expect(first.locator(".rc-top-tag")).toHaveText("shown by default");
      await expect(page.locator("#rc-list .rc-top-tag")).toHaveCount(1);

      // on row 1, Move to top and Move up are disabled and do nothing; Move down and Remove are live
      await first.locator(".rcp-more-btn").tap();
      const m1 = first.locator(".rcp-menu .rcp-mi");
      await expect(m1.nth(0)).toHaveClass(/\bdis\b/);
      await expect(m1.nth(1)).toHaveClass(/\bdis\b/);
      await expect(m1.nth(2)).not.toHaveClass(/\bdis\b/);
      await expect(m1.nth(3)).not.toHaveClass(/\bdis\b/);
      // a real tap on a disabled item does nothing: it is inert (pointer-events: none), so it lands on the popover and the menu stays open
      const dis = (await m1.nth(0).boundingBox())!;
      await page.touchscreen.tap(dis.x + dis.width / 2, dis.y + dis.height / 2);
      expect(await codes(page)).toEqual(["SE", "GB", "US", "NL", "DK"]);
      await expect(m1.nth(2)).toBeVisible();

      // Move down swaps with the one below; the last row's Move down is disabled
      await m1.nth(2).tap();
      expect(await codes(page)).toEqual(["GB", "SE", "US", "NL", "DK"]);
      // a page scroll closes an open admin menu (muWireMenus), so the row is scrolled to the middle of the screen before its ⋯ opens
      await page.locator("#rc-list .rc-item").last().evaluate((el) => el.scrollIntoView({ block: "center" }));
      await page.locator("#rc-list .rc-item").last().locator(".rcp-more-btn").tap();
      await expect(page.locator("#rc-list .rc-item").last().locator(".rcp-mi").nth(2)).toHaveClass(/\bdis\b/);

      // Remove, in --bad, takes the region out of the in-page cascade
      await page.locator("#rc-list .rc-item").last().locator(".rcp-mi").nth(3).tap();
      expect(await codes(page)).toEqual(["GB", "SE", "US", "NL"]);
      await ctx.close();
    });
  }

  // WIDE_DESKTOP, not 1280: Settings is a three-column page (nav · content · config.toml preview), so the content column is 452 px at a
  // 1280 window — a 418 px list and a 418 px AI card, both already narrower than the switch (680 px / 598 px). The container queries
  // answer to that width by design (FR-2), so the shipped desktop row is what a window of about 1580 px and up draws, and 1920 is the one
  // used here (866 px list and card). The spec's "at 1280" premise is wrong; see the DEB-8267 closing comment.
  const WIDE_DESKTOP = { width: 1920, height: 1080 };

  test("wide desktop 1920px — the row is the shipped row: same boxes, no ⋯, ▲ ▼ ✕ shown (FR-5)", async ({ browser }) => {
    const ctx = await browser.newContext({ storageState: storage, viewport: WIDE_DESKTOP });
    const page = await ctx.newPage();
    await openTab(page, "metadata");
    await setStandInCascade(page);

    await expect(page.locator("#rc-list .rcp-more").first()).toBeHidden();
    await expect(page.locator("#rc-list .rc-actions .rc-btn")).toHaveCount(STAND_IN.length * 3);
    await expect(page.locator("#rc-list .rc-actions").first()).toBeVisible();
    await expect(page.locator("#rc-list .rc-item").first()).toHaveAttribute("draggable", "true");

    // The boxes the shipped row drew. The parent commit's row was flat — grip · ordinal · code · name · board · codes · tag · ▲▼✕, all
    // children of the li — so the same DOM is rebuilt flat here (wrappers unwrapped in that order) and measured again: the numbers are the
    // parent's by construction, taken in the same browser, font and window, and so cannot drift with a renderer the way a recorded figure would.
    const measure = (flat: boolean) =>
      page.evaluate((flatten) => {
        const li = document.querySelector("#rc-list .rc-item") as HTMLElement;
        if (flatten) {
          const order = [".rc-grip", ".rc-ord", ".rc-cc", ".rc-name", ".rc-sys", ".rc-scale", ".rc-top-tag", ".rc-actions"];
          const kids = order.map((s) => li.querySelector(s) as HTMLElement).filter(Boolean);
          li.querySelectorAll(".rcp-head, .rcp-meta").forEach((w) => w.remove());
          kids.forEach((k) => li.appendChild(k));
        }
        const base = li.getBoundingClientRect();
        return Array.from(li.querySelectorAll(".rc-grip, .rc-ord, .rc-cc, .rc-name, .rc-sys, .rc-scale, .rc-top-tag, .rc-actions")).map((el) => {
          const r = el.getBoundingClientRect();
          return { cls: (el as HTMLElement).className.split(" ")[0], x: +(r.left - base.left).toFixed(2), y: +(r.top - base.top).toFixed(2), w: +r.width.toFixed(2), h: +r.height.toFixed(2) };
        }).sort((a, b) => a.x - b.x || a.cls.localeCompare(b.cls));
      }, flat);
    const wrapped = await measure(false);
    expect(wrapped.map((b) => b.cls)).toEqual(["rc-grip", "rc-ord", "rc-cc", "rc-name", "rc-sys", "rc-scale", "rc-top-tag", "rc-actions"]);
    const flat = await measure(true);
    expect(wrapped).toEqual(flat);
    await ctx.close();
  });

  test("wide desktop 1920px — the Model select is 340 px and the controls are the shipped widths (FR-7)", async ({ browser }) => {
    const ctx = await browser.newContext({ storageState: storage, viewport: WIDE_DESKTOP });
    const page = await ctx.newPage();
    await openTab(page, "ai");
    const w = (id: string) => page.locator(id).evaluate((el) => el.getBoundingClientRect().width);
    expect(await w("#ai-rerank-model")).toBe(340);
    expect(await w("#ai-rerank-effort")).toBe(120);
    expect(await w("#ai-rerank-limit")).toBe(110);
    expect(await w("#ai-autofetch-turns")).toBe(110);
    // no inline width is left to beat (FR-7)
    expect(await page.locator(".aim-row [style*='width']").count()).toBe(0);
    // one line of controls on a desktop card: the three share a row (the row is `align-items: flex-end`, so their bottoms line up)
    const bottoms = await page.locator("#ai-rerank-model, #ai-rerank-effort, #ai-rerank-limit").evaluateAll((els) => els.map((e) => Math.round(e.getBoundingClientRect().bottom)));
    expect(new Set(bottoms).size).toBe(1);
    await ctx.close();
  });

  // FR-3a: a 1280 window is a three-column page, so the list is 418 px and the narrow row applies — and a mouse (desktop Chromium's
  // default is a fine pointer) keeps ▲ ▼ ✕ and the drag handle on it. The ⋯ is the coarse pointer's, which the phone tests above run.
  test("desktop 1280px, fine pointer — the narrow row is two lines, ▲ ▼ ✕ and the grip are shown, the ⋯ is not, ▲ moves a row (FR-3a, FR-5)", async ({ browser }) => {
    const ctx = await browser.newContext({ storageState: storage, viewport: { width: 1280, height: 800 } });
    const page = await ctx.newPage();
    expect(await page.evaluate(() => matchMedia("(pointer: fine)").matches && !matchMedia("(pointer: coarse)").matches)).toBe(true);
    await openTab(page, "metadata");
    await setStandInCascade(page);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(1280);
    expect(await overflowing(page, "#sect-ageratings")).toEqual([]);
    const listWidth = await page.locator("#rc-list").evaluate((el) => el.getBoundingClientRect().width);
    expect(listWidth).toBeLessThan(680); // the narrow row applies: this is the premise of the test

    const row3 = page.locator("#rc-list .rc-item").nth(2);
    await expect(row3.locator(".rcp-more")).toBeHidden();
    await expect(row3.locator(".rc-actions")).toBeVisible();
    await expect(row3.locator(".rc-actions .rc-btn")).toHaveCount(3);
    await expect(row3.locator(".rc-grip")).toBeVisible();
    await expect(row3).toHaveAttribute("draggable", "true");
    expect(await row3.evaluate((el) => getComputedStyle(el).cursor)).toBe("grab");
    // ▲ ▼ ✕ are the shipped 24 px squares, on line 1 with the name; the chips are line 2 — two lines, not three
    const btn = (await row3.locator(".rc-actions .rc-btn").first().boundingBox())!;
    expect(btn.width).toBe(24);
    expect(btn.height).toBe(24);
    const name = (await row3.locator(".rc-name").boundingBox())!;
    expect(Math.abs(btn.y + btn.height / 2 - (name.y + name.height / 2))).toBeLessThan(12);
    const lines = await row3.evaluate((li) => {
      const tops = Array.from(li.querySelectorAll(".rc-grip, .rc-ord, .rc-cc, .rc-name, .rc-actions, .rc-sys, .rc-scale")).map((e) => Math.round(e.getBoundingClientRect().top));
      return new Set(tops.map((t) => Math.round(t / 20))).size;
    });
    expect(lines).toBeLessThanOrEqual(2);
    const chips = (await row3.locator(".rc-scale").boundingBox())!;
    expect(chips.y).toBeGreaterThanOrEqual(name.y + name.height); // the codes sit below line 1
    expect((await row3.boundingBox())!.height).toBeLessThan(100);

    // ▲ on row 3 makes it row 2
    await row3.locator(".rc-actions .rc-btn").first().click();
    expect(await codes(page)).toEqual(["GB", "SE", "US", "NL", "DK"]);

    await openTab(page, "ai");
    expect(await overflowing(page, ".aim-box")).toEqual([]);
    await ctx.close();
  });

  test("phone 375px — Model takes the card's width, Effort and Limit sit two to a line (FR-6)", async ({ browser }) => {
    const ctx = await browser.newContext({ storageState: storage, viewport: { width: 375, height: 667 }, hasTouch: true, isMobile: true });
    const page = await ctx.newPage();
    await openTab(page, "ai");
    const card = page.locator(".aim-box").first();
    const cw = (await card.boundingBox())!.width;
    const content = cw - 2 - 32; // the card's border and its 16 px side padding
    const model = (await page.locator("#ai-rerank-model").boundingBox())!;
    expect(Math.abs(model.width - content)).toBeLessThan(1.5);
    const eff = (await page.locator("#ai-rerank-effort").boundingBox())!;
    const lim = (await page.locator("#ai-rerank-limit").boundingBox())!;
    expect(Math.abs(eff.y - lim.y)).toBeLessThan(2); // two to a line
    expect(eff.width).toBeLessThan(content / 2 + 1);
    // Auto-fetch's Steps is alone on its line at half width, not stretched
    const steps = (await page.locator("#ai-autofetch-turns").boundingBox())!;
    const autoLimit = (await page.locator("#ai-autofetch-limit").boundingBox())!;
    expect(steps.y).toBeGreaterThan(autoLimit.y + 20);
    expect(steps.width).toBeLessThan(content / 2 + 1);
    await ctx.close();
  });

  // DEB-10627 (DEB-8785 FR-12..FR-16) — Settings ▸ Downloads: a 119-character ingest address and two path mappings. Nothing is saved.
  const URL119 = ("https://jellystructure.example/api/ingest/jellyfin?token=").padEnd(119, "x");
  async function openDownloads(page: Page) {
    await page.route("**/api/settings/ingest-status", (r) =>
      r.fulfill({
        json: {
          webhook_secret: "x", realtime: true, jellyfin_reach_url: "",
          jellyfin: { reachable: true, plugin_installed: true, plugin_version: "1.0", destination_configured: true, destination_url: URL119, restart_pending: false },
        },
      }));
    await page.goto("/#/settings?tab=downloads");
    await page.reload();
    await expect(page.locator("#qb-add-mapping")).toBeVisible({ timeout: 15_000 });
    await expect(page.locator(".ing-url")).toBeVisible({ timeout: 15_000 });
    for (const [l, r] of [["/srv/downloads/complete", "/downloads/complete"], ["/srv/downloads/incomplete", "/downloads/incomplete"]]) {
      await page.locator("#qb-add-mapping").click();
      const row = page.locator(".qbm-row").last();
      await row.locator(".qb-local").fill(l);
      await row.locator(".qb-remote").fill(r);
    }
    await expect(page.locator(".qbm-row")).toHaveCount(2);
  }
  for (const vp of PHONES) {
    test(`${vp.name} — Downloads fits: scrollWidth is the viewport, address and mapping rows end inside their card (FR-12..FR-14)`, async ({ browser }) => {
      const ctx = await browser.newContext({ storageState: storage, viewport: vp.viewport, hasTouch: true, isMobile: true });
      const page = await ctx.newPage();
      await openDownloads(page);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(vp.viewport.width);
      expect(await overflowing(page, "#sect-crossseed")).toEqual([]);
      expect(await overflowing(page, "#sect-ingest")).toEqual([]);
      const inside = await page.evaluate(() => {
        const bad: string[] = [];
        for (const el of Array.from(document.querySelectorAll(".ing-url, .qbm-row"))) {
          const card = el.closest(".card")!.getBoundingClientRect().right + 0.5;
          if (el.getBoundingClientRect().right > card) bad.push(el.className);
        }
        return bad;
      });
      expect(inside).toEqual([]);
      await ctx.close();
    });
  }

  test("wide desktop 1920px — the mapping row is one line and the two inputs are equal (FR-14)", async ({ browser }) => {
    const ctx = await browser.newContext({ storageState: storage, viewport: { width: 1920, height: 1080 } });
    const page = await ctx.newPage();
    await openDownloads(page);
    const row = page.locator(".qbm-row").first();
    const a = (await row.locator(".qb-local").boundingBox())!;
    const b = (await row.locator(".qb-remote").boundingBox())!;
    expect(Math.abs(a.width - b.width)).toBeLessThan(1);
    expect(Math.abs(a.y - b.y)).toBeLessThan(2);
    expect((await row.boundingBox())!.height).toBeLessThan(50);
    await ctx.close();
  });
});
