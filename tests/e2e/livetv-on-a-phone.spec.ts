import { test, expect, Browser, BrowserContext, Page } from "@playwright/test";

/**
 * DEB-8273 (DEB-8239, A4, B4–B10, D3 of phase-147-livetv-admin-config.md, amendment 2026-12-12) — Live TV on a phone is a card
 * per channel and the page is no wider than the screen; on a desktop the lineup fits its card and the hint says *Reorder*.
 *
 * The e2e stack has no tuner, so `/api/tv/admin/livetv/{overview,channels,sync}` are stubbed with `page.route`, with the round's
 * nine stand-in channels (`design/incoming/2026-12-11-livetv-lineup-on-a-phone/lineup-data.js`): one hidden-and-new, one
 * unavailable. Invented names only; no library title.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";

const CH = (num: number, name: string, kind: string, category: string, hasGuide: boolean, state: "shown" | "hidden" | "new" | "gone") => ({
  channel_id: `ch-${num}`, name, number: num, order: num, shown: state === "shown", logo_url: null, category, has_guide: hasGuide,
  is_new: state === "new", unavailable: state === "gone", current_program: null, next_program: null, kind,
});
const CHANNELS = [
  CH(1, "Northwind One", "tv", "News", true, "shown"),
  CH(2, "Northwind Two", "tv", "Entertainment", true, "shown"),
  CH(3, "Harbour News 24", "tv", "News", true, "shown"),
  CH(4, "Fjordline Sport", "tv", "Sport", false, "shown"),
  CH(5, "Harbour Lights Documentary Channel HD", "tv", "Documentary", true, "hidden"),
  CH(6, "Cinema Nord", "tv", "", false, "new"),
  CH(7, "Radio Tidewater", "radio", "Music", true, "shown"),
  CH(8, "Lighthouse FM", "radio", "", true, "hidden"),
  CH(9, "Old Pier Classics", "tv", "Film", true, "gone"),
];
const OVERVIEW = {
  enabled: true, reachable: true, channels_discovered: 9, channels_shown: 5, new_count: 1, unavailable_count: 1,
  epg_cadence_minutes: 60, last_synced_at: Math.floor(Date.now() / 1000) - 720, epg_schedule: "0 * * * *",
};

const VIEWPORTS = [
  { name: "phone 375px", viewport: { width: 375, height: 667 }, mobile: true },
  { name: "phone 412px", viewport: { width: 412, height: 915 }, mobile: true },
  { name: "desktop 1024px", viewport: { width: 1024, height: 800 }, mobile: false },
  { name: "desktop 1280px", viewport: { width: 1280, height: 900 }, mobile: false },
];

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('[id="username"], input[name="username"], input[type="text"]', JF_USER);
  await page.fill('[id="password"], input[name="password"], input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

async function newPage(ctx: BrowserContext): Promise<Page> {
  const page = await ctx.newPage();
  await page.route(/\/api\/tv\/admin\/livetv\/overview$/, (r) => r.fulfill({ json: OVERVIEW }));
  await page.route(/\/api\/tv\/admin\/livetv\/sync$/, (r) => r.fulfill({ json: OVERVIEW }));
  await page.route(/\/api\/tv\/admin\/livetv\/channels$/, (r) => r.fulfill({ json: CHANNELS }));
  return page;
}

test.describe.serial("Live TV on a phone (DEB-8239)", () => {
  let storage: Awaited<ReturnType<BrowserContext["storageState"]>>;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    const ctx = await browser.newContext();
    await login(await ctx.newPage());
    storage = await ctx.storageState();
    await ctx.close();
  });

  for (const vp of VIEWPORTS) {
    test.describe(vp.name, () => {
      let ctx: BrowserContext;
      let page: Page;

      test.beforeAll(async ({ browser }: { browser: Browser }) => {
        ctx = await browser.newContext({ storageState: storage, viewport: vp.viewport, hasTouch: vp.mobile, isMobile: vp.mobile });
      });
      test.afterAll(async () => { await ctx.close(); });
      test.afterEach(async () => { await page.close(); });

      const open = async () => {
        page = await newPage(ctx);
        await page.goto("/#/livetv");
        await expect(page.locator("#ltv-body tr")).toHaveCount(CHANNELS.length, { timeout: 15_000 });
      };

      if (vp.mobile) {
        test("B4 — the page is no wider than the screen", async () => {
          await open();
          expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(vp.viewport.width);
        });

        test("B6 — ▲▼ are 44 × 44 and every field is 16 px", async () => {
          await open();
          const btns = page.locator(".lineup .ord button");
          expect(await btns.count()).toBe(CHANNELS.length * 2);
          for (const b of await btns.all()) {
            const box = (await b.boundingBox())!;
            expect(box.width).toBeGreaterThanOrEqual(44);
            expect(box.height).toBeGreaterThanOrEqual(44);
          }
          for (const sel of [".lineup .nameinput", ".lineup .catinput", "#ltv-search"]) {
            for (const f of await page.locator(sel).all()) {
              expect(await f.evaluate((el) => getComputedStyle(el).fontSize)).toBe("16px");
            }
          }
        });

        test("B5, B7, B8 — a card per channel; the unavailable one says so; a hidden one is not faded", async () => {
          await open();
          const rows = page.locator("#ltv-body tr");
          expect(await page.locator(".lineup tbody").evaluate((el) => getComputedStyle(el).display)).toBe("block");
          expect(await rows.first().evaluate((el) => getComputedStyle(el).display)).toBe("grid");
          const gone = page.locator("#ltv-body tr.removed");
          await expect(gone.locator(".ltv-gone-say")).toBeVisible();
          await expect(gone.locator(".ltv-gone-say")).toHaveText("No longer in Jellyfin");
          await expect(gone.locator("[data-rm]")).toBeVisible();
          const hidden = page.locator("#ltv-body tr.off").first();
          expect(await hidden.locator("td").first().evaluate((el) => getComputedStyle(el).opacity)).toBe("1");
          // Every card sits inside the page: no control reaches past the viewport's right edge.
          for (const r of await rows.all()) {
            const box = (await r.boundingBox())!;
            expect(box.x + box.width).toBeLessThanOrEqual(vp.viewport.width);
          }
        });
      } else {
        test(`B9 — every channel name field is at least 200 px at ${vp.viewport.width}`, async () => {
          await open();
          const fields = page.locator(".lineup .nameinput");
          expect(await fields.count()).toBe(CHANNELS.length);
          // The field's slot is the width the Channel column hands the name: the <input> itself on a TV row, and the
          // broadcast mark plus the <input> on a radio row (the mark's 22 px sits inside the slot, DEB-8285).
          for (const f of await fields.all()) {
            const slot = await f.evaluate((el) => {
              const wrap = el.parentElement!.tagName === "SPAN" ? el.parentElement! : el;
              return wrap.getBoundingClientRect().width;
            });
            expect(slot).toBeGreaterThanOrEqual(200);
          }
        });

        if (vp.viewport.width < 1280) {
          test("B9 — 641 to 1279 scrolls the table in its own box; the page does not widen", async () => {
            await open();
            expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(vp.viewport.width);
            const box = page.locator(".ltv-tablebox");
            expect(await box.evaluate((el) => el.scrollWidth > el.clientWidth)).toBe(true);
          });
        }
      }

      if (!vp.mobile && vp.viewport.width === 1280) {
        test("B9 — the table fits its card at 1280", async () => {
          await open();
          const card = page.locator(".card", { has: page.locator("#ltv-body") });
          const inner = await card.evaluate((el) => {
            const cs = getComputedStyle(el);
            return el.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
          });
          const table = (await page.locator("table.lineup").boundingBox())!;
          expect(table.width).toBeLessThanOrEqual(inner + 0.5);
          const box = page.locator(".ltv-tablebox");
          expect(await box.evaluate((el) => el.scrollWidth <= el.clientWidth)).toBe(true);
          expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(vp.viewport.width);
        });

        test("B8 (B11 amendment, DEB-8330), B10, D3 — the badge is drawn, the hint says Reorder, the Guide hint is a hint", async () => {
          await open();
          await expect(page.locator("#ltv-body tr.removed .ltv-gone-say").first()).toBeVisible();
          await expect(page.locator("#ltv-body tr.removed [data-rm]")).toBeVisible();
          await expect(page.locator(".card:has(#ltv-body) > .tiny.muted").first()).toHaveText(/^Reorder with ▲▼/);
          expect(await page.locator(".ltv-guidecard").evaluate((el) => getComputedStyle(el).width)).toBe("340px");
          expect(await page.locator(".ltv-guidecard > .hint").evaluate((el) => getComputedStyle(el).fontSize)).toBe(`${0.76 * 16}px`);
        });
      }

      test("the lineup's controls are still wired (▲▼, toggle, category)", async () => {
        await open();
        const row = page.locator("#ltv-body tr[data-id='ch-2']");
        await expect(row.locator("[data-up]")).toBeVisible();
        await expect(row.locator("[data-dn]")).toBeVisible();
        await expect(row.locator("[data-tg]")).toBeVisible();
        await expect(row.locator("[data-cat]")).toHaveValue("Entertainment");
        await expect(row.locator("[data-name]")).toHaveValue("Northwind Two");
      });
    });
  }
});
