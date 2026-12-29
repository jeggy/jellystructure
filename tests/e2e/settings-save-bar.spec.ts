import { test, expect, Page, Browser, BrowserContext } from "@playwright/test";

/**
 * DEB-8240 (FR-1 … FR-9), DEB-8268 — Settings on a phone: the tabs in one scrolling row, a save bar whenever anything is unsaved, a leave guard at
 * every width, and the edited mark at every width. Spec: specs/requirements/settings-saves-from-anywhere-and-never-loses-an-edit.md.
 *
 * Serial + one shared login per width (the login rate limiter), like settings-processing.spec.ts. The one real save (Bazarr, then put back)
 * is restored in the last test of each width; every other change is left unsaved and thrown away with the page.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

/** A fresh load of one tab, so every run starts from what the server holds. */
async function openSettings(page: Page, tab: string) {
  await page.goto(`/#/settings?tab=${tab}`);
  await page.reload();
  await expect(page.locator(`.set-section[data-tab="${tab}"].tab-show`).first()).toBeVisible({ timeout: 15_000 });
  await expect(page.locator("#toml-preview")).not.toHaveText("", { timeout: 15_000 });
}

/**
 * One edit on Download tools that Save sends: Bazarr on, at an address the server does not hold.
 * Other specs leave Bazarr enabled at the mock's address, and a fresh server can hold it disabled with
 * a URL (the hidden input is still filled), so the baseline is read, not assumed, hidden or not;
 * the returned function types it back, which is what makes the tab clean again.
 */
async function editBazarr(page: Page) {
  const wasOn = await page.locator("#bazarr-url").isVisible();
  const was = await page.locator("#bazarr-url").inputValue();
  if (!wasOn) await page.locator("#bazarr-enabled-toggle").click();
  await page.locator("#bazarr-url").fill("http://bazarr-edited:6767");
  return async () => {
    await page.locator("#bazarr-url").fill(was);
    if (!wasOn) await page.locator("#bazarr-enabled-toggle").click();
  };
}

/** One edit on Processing: opens the Metadata row and flips a part (never saved here). */
async function toggleImdb(page: Page) {
  await expect(page.locator("#sect-processing .pf-row")).toHaveCount(9, { timeout: 15_000 });
  const row = page.locator("#sect-processing .pf-row", { hasText: "Metadata & artwork" }).first();
  if (!(await row.evaluate((el) => el.classList.contains("open")))) await row.locator(".pf-head").click();
  await page.locator('#sect-processing .toggle[data-part="sync_imdb_ratings"]').click();
}

const bar = (page: Page) => page.locator("#set-bar");
const putConfigs = (page: Page) => {
  const seen: string[] = [];
  page.on("request", (r) => { if (r.method() === "PUT" && r.url().endsWith("/api/config")) seen.push(r.url()); });
  return seen;
};

for (const [w, h] of [[412, 915], [375, 667]] as const) {
  test.describe.serial(`Settings on a phone, ${w}×${h} (DEB-8240)`, () => {
    let ctx: BrowserContext;
    let page: Page;

    test.beforeAll(async ({ browser }: { browser: Browser }) => {
      ctx = await browser.newContext({ viewport: { width: w, height: h } });
      page = await ctx.newPage();
      await login(page);
    });
    test.afterAll(async () => { await ctx.close(); });

    test("FR-1 — the eight tabs are one row, the current chip is in view, nothing snaps", async () => {
      await openSettings(page, "notifications");
      const chips = page.locator(".set-tab");
      await expect(chips).toHaveCount(8);
      await expect(page.locator(".set-rail")).toBeHidden();
      const boxes = await chips.evaluateAll((els) => els.map((e) => { const r = e.getBoundingClientRect(); return { top: r.top, h: r.height }; }));
      expect(new Set(boxes.map((b) => Math.round(b.top))).size).toBe(1);   // one row
      for (const b of boxes) expect(b.h).toBeGreaterThanOrEqual(44);
      const on = page.locator(".set-tab.on");
      await expect(on).toHaveText(/Notifications/);
      await expect.poll(async () => on.evaluate((el) => {
        const strip = el.parentElement!.getBoundingClientRect(); const r = el.getBoundingClientRect();
        return r.left >= strip.left && r.right <= strip.right;
      })).toBe(true);
      // the strip sits below the .page-sub line, and it does not stick
      const geo = await page.evaluate(() => ({
        sub: document.querySelector(".page-sub")!.getBoundingClientRect().bottom,
        strip: document.querySelector(".set-tabwrap")!.getBoundingClientRect().top,
        snap: getComputedStyle(document.querySelector(".set-tabs")!).scrollSnapType,
        scrollbar: getComputedStyle(document.querySelector(".set-tabs")!).overflowX,
      }));
      expect(geo.strip).toBeGreaterThan(geo.sub);
      expect(geo.snap).toBe("none");
      expect(geo.scrollbar).toBe("auto");
      // each edge fades only while there is more strip past it: Metadata is mid-strip, so both are on; Connections has nothing to its left
      await page.locator(".set-tab", { hasText: "Metadata" }).click();
      await expect(page.locator(".set-tabwrap")).toHaveClass(/set-tabwrap-l/);
      await expect(page.locator(".set-tabwrap")).toHaveClass(/set-tabwrap-r/);
      await page.locator(".set-tab", { hasText: "Connections" }).click();
      await expect(page.locator(".set-tabwrap")).not.toHaveClass(/set-tabwrap-l/);
      await expect(page.locator(".set-tab.on")).toHaveText(/Connections/);
    });

    test("FR-3 — a clean page has no bar", async () => {
      await openSettings(page, "downloads");
      await expect(bar(page)).toBeHidden();
      await expect(page.locator("#set-bar.on")).toHaveCount(0);
    });

    test("FR-2, FR-3 — an edit on Download tools is named on Notifications, and the name goes back", async () => {
      await openSettings(page, "downloads");
      const revertBazarr = await editBazarr(page);
      await expect(page.locator("#bazarr-url")).toHaveClass(/set-edited/);
      await expect(bar(page)).toBeVisible();
      await expect(bar(page).locator(".set-bartext")).toHaveText("Unsaved changes");   // the current tab is never named
      await page.locator(".set-tab", { hasText: "Notifications" }).click();
      await expect(bar(page).locator(".set-bartext")).toHaveText("Unsaved changes on Download tools");
      // the bar is sticky at the end of the content, not fixed, and rides above the dock (85 > 80) and below the drawer (95)
      const css = await bar(page).evaluate((el) => { const s = getComputedStyle(el); return { pos: s.position, z: s.zIndex, bottom: s.bottom }; });
      expect(css).toEqual({ pos: "sticky", z: "85", bottom: "0px" });
      const px = await page.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue("--set-bar-h"));
      expect(parseInt(px)).toBeGreaterThanOrEqual(44);   // FR-7 — published from the bar's own height
      await bar(page).locator("a.set-barlink", { hasText: "Download tools" }).click();
      await expect(page.locator(".set-tab.on")).toHaveText(/Download tools/);
      await expect(bar(page).locator(".set-bartext")).toHaveText("Unsaved changes");
      // typing the saved value back makes the tab clean again
      await revertBazarr();
      await expect(bar(page)).toBeHidden();
      await expect(page.locator("#bazarr-url")).not.toHaveClass(/set-edited/);
    });

    test("FR-3 — Discard puts every tab back and the bar goes", async () => {
      await openSettings(page, "connections");
      const before = await page.locator("#jellyfin-url").inputValue();
      await page.locator("#jellyfin-url").fill(before + "x");
      await page.locator(".set-tab", { hasText: "Notifications" }).click();
      await page.locator("#notif-webhook").fill("http://hooks.example.net/a");
      await expect(bar(page).locator(".set-bartext")).toHaveText("Unsaved changes on Connections");
      await bar(page).getByRole("button", { name: "Discard" }).click();
      await expect(bar(page)).toBeHidden();
      await expect(page.locator("#notif-webhook")).toHaveValue("");
      await page.locator(".set-tab", { hasText: "Connections" }).click();
      await expect(page.locator("#jellyfin-url")).toHaveValue(before);
    });

    test("FR-4 — a refusal stays in the bar, in the server's words, with the field's hint readable", async () => {
      await openSettings(page, "connections");
      await page.route("**/api/config", (route) => route.request().method() === "PUT"
        ? route.fulfill({ status: 400, contentType: "application/json", body: JSON.stringify({ field: "ravilo_web_url", error: "That does not look like a web address" }) })
        : route.fallback());
      const puts = putConfigs(page);
      await page.locator("#ravilo-web-url").fill("not a url");
      await bar(page).getByRole("button", { name: "Save" }).click();
      await expect(bar(page).locator(".badge.bad")).toHaveText("That does not look like a web address");
      await expect(bar(page).getByRole("button", { name: "Discard" })).toBeVisible();
      await expect(bar(page).getByRole("button", { name: "Save" })).toBeVisible();
      await expect(page.locator("#settings-msg")).toContainText("That does not look like a web address");   // unchanged by this spec
      // the refused field keeps the red hint AND the amber mark: two different facts
      await expect(page.locator("#ravilo-web-hint .set-hint-bad")).toBeVisible();
      await expect(page.locator("#ravilo-web-url")).toHaveClass(/set-edited/);
      expect(puts.length).toBe(1);
      await page.unroute("**/api/config");
      await bar(page).getByRole("button", { name: "Discard" }).click();
      await expect(bar(page)).toBeHidden();
    });

    test("FR-4 — Save from the bar says Saved. for three seconds and sends exactly one PUT", async () => {
      await openSettings(page, "downloads");
      const puts = putConfigs(page);
      const revertBazarr = await editBazarr(page);
      await bar(page).getByRole("button", { name: "Save" }).click();
      await expect(bar(page).locator(".badge.ok")).toHaveText("Saved.");
      await expect(bar(page).getByRole("button")).toHaveCount(0);   // no buttons: nothing left to discard or send
      await expect(page.locator("#settings-msg")).toContainText("Saved");
      expect(puts.length).toBe(1);
      await expect(bar(page)).toBeHidden({ timeout: 6_000 });
      // the edited mark is gone with the save
      await expect(page.locator("#bazarr-url")).not.toHaveClass(/set-edited/);
      // put it back
      await revertBazarr();
      await page.locator("#save-settings").click();
      await expect(page.locator("#settings-msg")).toContainText("Saved");
    });

    test("FR-4 — a partial save (the providers could not be saved) reads like a refusal and the card stays unsaved", async () => {
      await openSettings(page, "connections");
      await expect(page.locator("#jmp-mb-contact")).toBeVisible({ timeout: 15_000 });
      await page.route("**/api/music/providers", (route) => route.request().method() === "PUT" ? route.fulfill({ status: 500, body: "{}" }) : route.fallback());
      const before = await page.locator("#jmp-mb-contact").inputValue();
      await page.locator("#jmp-mb-contact").fill(before + "x");
      await expect(bar(page).locator(".set-bartext")).toHaveText("Unsaved changes");
      await bar(page).getByRole("button", { name: "Save" }).click();
      await expect(bar(page).locator(".badge.bad")).toHaveText("Saved, except the Metadata providers — couldn't save those.");
      await expect(bar(page).getByRole("button", { name: "Discard" })).toBeVisible();
      await expect(bar(page).getByRole("button", { name: "Save" })).toBeVisible();
      await page.unroute("**/api/music/providers");
      await bar(page).getByRole("button", { name: "Discard" }).click();
      await expect(bar(page)).toBeHidden();
      await expect(page.locator("#jmp-mb-contact")).toHaveValue(before);
    });

    test("FR-7 — the scan dock rises by the bar's measured height", async () => {
      await openSettings(page, "connections");
      const dockBottom = () => page.evaluate(() => getComputedStyle(document.getElementById("ambient-dock")!).bottom);
      await page.evaluate(() => { document.getElementById("ambient-dock")!.style.display = ""; });
      expect(await dockBottom()).toBe("12px"); // DEB-8256 FR-2: the phone dock's own 12 px edge
      await page.locator("#jellyfin-url").fill("http://changed.example.net:8096");
      await expect(bar(page)).toBeVisible();
      const h = await bar(page).evaluate((el) => Math.round(el.getBoundingClientRect().height));
      await expect.poll(dockBottom).toBe(`${12 + h + 12}px`);
      // the bar is above the dock (85 > 80) and under the drawer's backdrop (90) and drawer (95)
      expect(await page.evaluate(() => getComputedStyle(document.getElementById("ambient-dock")!).zIndex)).toBe("80");
    });

    test("DEB-8256 FR-2/FR-3 — the scan dock is a 12 px-edged strip that starts collapsed, and the toggle opens it", async ({ browser }) => {
      // a touch context: the head row grows to hold the 44 px toggle (FR-4 of DEB-11445), which only a coarse pointer gets: 72 px collapsed; open it grows with the file line
      const touch = await browser.newContext({ viewport: { width: w, height: h }, hasTouch: true });
      const tp = await touch.newPage();
      try {
        await login(tp);
        await tp.evaluate(() => { document.getElementById("ambient-dock")!.style.display = ""; });
        const dock = tp.locator("#ambient-dock");
        const box = () => dock.evaluate((el) => { const r = el.getBoundingClientRect(); return { l: r.left, r: window.innerWidth - r.right, b: window.innerHeight - r.bottom, h: Math.round(r.height) }; });
        await expect(dock).toHaveClass(/collapsed/);
        await expect(tp.locator("#dock-toggle")).toHaveText("⌃");
        expect(await box()).toEqual({ l: 12, r: 12, b: 12, h: 72 });
        expect(await tp.locator("#dock-toggle").evaluate((el) => { const r = el.getBoundingClientRect(); return Math.min(r.width, r.height) >= 44; })).toBe(true);
        await tp.locator("#dock-toggle").click();
        await expect(dock).not.toHaveClass(/collapsed/);
        await expect(tp.locator("#dock-toggle")).toHaveText("⌄");
        // open height depends on the current-file line (152 px with it empty, about 171 with a name), so it is bounded, not pinned
        const open = await box();
        expect(open.h).toBeGreaterThan(72);
        expect(open.h).toBeLessThanOrEqual(200);
        expect(open).toMatchObject({ l: 12, r: 12 });
        await expect(tp.locator("#dock-activity-link")).toBeVisible();
        await tp.locator("#dock-toggle").click();
        await expect(dock).toHaveClass(/collapsed/);
        expect(await tp.evaluate(() => document.documentElement.scrollWidth === window.innerWidth)).toBe(true);
      } finally { await touch.close(); }
    });

    test("FR-5 — a drawer link with an unsaved edit asks first; Keep editing keeps the page, Leave goes", async () => {
      await openSettings(page, "connections");
      const url = page.url();
      await page.locator("#jellyfin-url").fill("http://changed.example.net:8096");
      await page.locator("#nav-burger").click();
      await page.locator('.app-side a[href="#/dashboard"]').click();
      const dialog = page.locator("#set-leave");
      await expect(dialog).toBeVisible();
      await expect(dialog.getByRole("heading")).toHaveText("Leave Settings without saving?");
      await expect(dialog).toContainText("Connections has changes that have not been sent to the server. Leaving loses them.");
      for (const b of await dialog.getByRole("button").all()) expect((await b.boundingBox())!.height).toBeGreaterThanOrEqual(44);
      await expect(page.locator(".nav-backdrop")).toHaveCSS("opacity", "0");   // one scrim, not two
      await dialog.getByRole("button", { name: "Keep editing" }).click();
      await expect(dialog).toBeHidden();
      expect(page.url()).toBe(url);
      await expect(page.locator("#jellyfin-url")).toHaveValue("http://changed.example.net:8096");
      await page.locator("#nav-burger").click();
      await page.locator('.app-side a[href="#/dashboard"]').click();
      await dialog.getByRole("button", { name: "Leave without saving" }).click();
      await expect(page).toHaveURL(/#\/dashboard/);
      await expect(dialog).toBeHidden();
      await expect(bar(page)).toHaveCount(0);
    });

    test("FR-5 — switching tabs never asks, and a clean page never asks", async () => {
      await openSettings(page, "connections");
      await page.locator("#jellyfin-url").fill("http://changed.example.net:8096");
      await page.locator(".set-tab", { hasText: "Libraries" }).click();
      await page.locator(".set-tab", { hasText: "AI" }).click();
      await expect(page.locator("#set-leave")).toHaveCount(0);
      await openSettings(page, "connections");
      await page.evaluate(() => { location.hash = "#/dashboard"; });
      await expect(page).toHaveURL(/#\/dashboard/);
      await expect(page.locator("#set-leave")).toHaveCount(0);
    });

    test("FR-6, FR-9 — Processing's own note is hidden under the bar, the hint is a class, the issues words are dropped", async () => {
      await openSettings(page, "processing");
      await toggleImdb(page);
      await expect(bar(page)).toBeVisible();
      await expect(page.locator("#pf-dirty")).toBeHidden();
      await openSettings(page, "notifications");
      const hint = await page.locator("#sect-notifications div.hint").first().evaluate((el) => ({ size: getComputedStyle(el).fontSize, color: getComputedStyle(el).color }));
      const ref = await page.locator("#sect-connections .field .hint").first().evaluate((el) => ({ size: getComputedStyle(el).fontSize, color: getComputedStyle(el).color }));
      expect(hint).toEqual(ref);
      await expect(page.locator("#test-conn-issues")).toBeHidden();
    });

    test("FR-9.4 — the bar's room does not stack with the page's bottom padding", async () => {
      await openSettings(page, "connections");   // the tall tab: the page runs on past the screen
      await page.locator("#jellyfin-url").fill("http://changed.example.net:8096");
      await expect(bar(page)).toBeVisible();
      await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
      const pad = await page.evaluate(() => getComputedStyle(document.querySelector(".app-main2")!).paddingBottom);
      expect(pad).toBe("0px");
      await expect.poll(async () => page.evaluate(() => {
        const cards = [...document.querySelectorAll<HTMLElement>("#page-content .card")].filter((c) => c.offsetParent !== null);
        const lowest = Math.max(...cards.map((c) => c.getBoundingClientRect().bottom));
        return Math.round(document.getElementById("set-bar")!.getBoundingClientRect().top - lowest);
      })).toBeLessThanOrEqual(24);
      // and the bar rests on the bottom edge of the screen
      const bottom = await page.evaluate(() => Math.round(window.innerHeight - document.getElementById("set-bar")!.getBoundingClientRect().bottom));
      expect(bottom).toBe(0);
    });
  });
}

test.describe.serial("Settings at 1280×900 (DEB-8240, FR-2, FR-5, FR-8)", () => {
  let ctx: BrowserContext;
  let page: Page;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    ctx = await browser.newContext({ viewport: { width: 1280, height: 900 } });
    page = await ctx.newPage();
    await login(page);
  });
  test.afterAll(async () => { await ctx.close(); });

  test("DEB-8256 acceptance 3 — the dock is 340 px wide, 24 px from the corner, and starts expanded", async () => {
    await page.evaluate(() => { document.getElementById("ambient-dock")!.style.display = ""; });
    const g = await page.locator("#ambient-dock").evaluate((el) => { const r = el.getBoundingClientRect(); return { w: r.width, r: window.innerWidth - r.right, b: window.innerHeight - r.bottom, collapsed: el.classList.contains("collapsed") }; });
    expect(g).toEqual({ w: 340, r: 24, b: 24, collapsed: false });
    await expect(page.locator("#dock-toggle")).toHaveText("⌄");
  });

  test("FR-8 — the page bar, the rail and the first card are where they were; the phone's pieces have no box", async () => {
    await openSettings(page, "connections");
    const g = await page.evaluate(() => {
      const r = (s: string) => { const b = document.querySelector(s)!.getBoundingClientRect(); return { x: b.x, y: b.y, w: b.width, h: b.height }; };
      return { bar: r("#set-pagebar"), sub: r(".page-sub"), rail: r(".set-rail"), card: r("#sect-connections") };
    });
    expect(g.rail.w).toBe(160);
    expect(g.sub.x).toBe(g.bar.x);
    expect(g.sub.y).toBeCloseTo(g.bar.y + g.bar.h + 8, 0);   // .pagebar's 8 px margin, collapsed with .page-sub's 2 px
    expect(g.card.x).toBeCloseTo(g.rail.x + g.rail.w + 22, 0);   // the rail, a 22 px gap, the first card
    expect(g.card.y).toBeGreaterThan(g.sub.y);
    for (const s of [".set-tabwrap", "#set-bar"]) expect(await page.locator(s).evaluate((el) => getComputedStyle(el).display)).toBe("none");
    const head = await page.locator(".set-head").evaluate((el) => { const s = getComputedStyle(el); return [s.position, s.margin, s.padding, s.backgroundColor]; });
    expect(head).toEqual(["static", "0px", "0px", "rgba(0, 0, 0, 0)"]);
  });

  test("FR-2 — an edited field carries the mark, and no bar is drawn", async () => {
    await openSettings(page, "connections");
    const el = page.locator("#jellyfin-url");
    const before = await el.inputValue();
    await el.fill(before + "x");
    await expect(el).toHaveClass(/set-edited/);
    expect(await el.evaluate((e) => getComputedStyle(e).boxShadow)).not.toBe("none");
    await expect(bar(page)).toBeHidden();
    await el.fill(before);
    await expect(el).not.toHaveClass(/set-edited/);
  });

  test("FR-6 — above 640 px Processing's own note is unchanged and no bar is drawn", async () => {
    await openSettings(page, "processing");
    await toggleImdb(page);
    await expect(page.locator("#pf-dirty")).toBeVisible();
    await expect(bar(page)).toBeHidden();
    // give the edit up, so the next test starts on a page that has nothing to ask about
    await page.evaluate(() => { location.hash = "#/dashboard"; });
    await page.locator("#set-leave").getByRole("button", { name: "Leave without saving" }).click();
    await expect(page).toHaveURL(/#\/dashboard/);
  });

  test("FR-5 — the sidebar, the browser's Back and a reload all stop at the guard", async () => {
    await page.goto("/#/dashboard");
    await page.locator('.app-side a[href="#/settings"]').click();
    await expect(page.locator("#set-pagebar")).toBeVisible();
    await expect(page.locator("#toml-preview")).not.toHaveText("");
    await page.locator("#jellyfin-url").fill("http://changed.example.net:8096");
    // Back
    await page.goBack();
    await expect(page.locator("#set-leave")).toBeVisible();
    await expect(page).toHaveURL(/#\/settings/);
    await page.locator("#set-leave").getByRole("button", { name: "Keep editing" }).click();
    await expect(page.locator("#jellyfin-url")).toHaveValue("http://changed.example.net:8096");
    // the sidebar
    await page.locator('.app-side a[href="#/library"]').first().click();
    await expect(page.locator("#set-leave")).toBeVisible();
    await expect(page).toHaveURL(/#\/settings/);   // the URL went back before the question
    await page.locator("#set-leave").getByRole("button", { name: "Keep editing" }).click();
    await expect(page.locator("#jellyfin-url")).toHaveValue("http://changed.example.net:8096");
    // a reload or a closed tab gets the browser's own prompt
    const prompt = new Promise<string>((res) => page.once("dialog", async (d) => { const t = d.type(); await d.dismiss(); res(t); }));
    await page.close({ runBeforeUnload: true });
    expect(await prompt).toBe("beforeunload");
  });
});
