import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-2197 (DEB-1664, FR-7, FR-8, FR-12) — Activity ▸ Now · Schedule · History, pushed and not polled.
 *
 * What is proved here, against the real server: the three tabs and the four-feature *Queued work* card with no "lane" on screen; that no periodic
 * `GET /api/jobs`, `/api/scan/status` or `/api/processing*` is made (acceptance 7); that a summary the server pushes reaches an open page with no reload;
 * that a control which cannot act is shown disabled with its reason; that dropping the socket shows the offline state and that a reconnect clears it; that
 * 412 px holds. What the server does with *Empty* (File health leaves Intro & credits' jobs) is proved by `ProcessingActivityRoutesTest` and `EmptyFeatureTest`
 * (linuxX64Test); what cannot be proved here is the likeness to the pictures, which is on the QA task.
 *
 * No *Run now* is pressed on a feature that is on: it would start a real run and the specs after this one need an idle server. Serial, one shared login.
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

async function openActivity(page: Page, view?: string) {
  await page.goto(view ? `/#/activity?view=${view}` : "/#/activity");
  await page.reload();
  await expect(page.locator("#act-pfx")).toBeVisible({ timeout: 15_000 });
}

const queued = (page: Page) => page.locator("#act-queued .lane");
const QUEUE_FEATURES = ["Intro & credits", "File health", "Subtitles", "Make files play directly"];

test.describe.serial("Activity (DEB-1664, FR-7, FR-8, FR-12)", () => {
  let page: Page;
  let browserRef: Browser;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    browserRef = browser;
    page = await browser.newPage();
    await login(page);
  });

  test.afterAll(async () => {
    await page.close();
  });

  test("the server answers the seed: nine features, four of them queue work, and an Empty for one that queues none is a 409 with a reason", async () => {
    const res = await page.request.get("/api/processing/activity");
    expect(res.status()).toBe(200);
    const view = await res.json();
    expect(view.features.map((f: any) => f.id)).toEqual(["find", "metadata", "segments", "health", "subtitles", "suggestions", "music", "audiobooks", "direct_play"]);
    expect(view.features.filter((f: any) => f.queuesWork).map((f: any) => f.name)).toEqual(QUEUE_FEATURES);
    const gone = await page.request.post("/api/processing/metadata/empty");
    expect(gone.status()).toBe(409);
    expect((await gone.json()).reason).toBe("That feature queues no work, so there is nothing to empty.");
    expect((await page.request.post("/api/processing/no-such-feature/run")).status()).toBe(404);
    expect((await page.request.post("/api/processing/no-such-feature/empty")).status()).toBe(404);
  });

  test("Now lists the four features that queue work, says nothing about a lane, and the old views are gone", async () => {
    await openActivity(page);
    await expect(page.locator("#viewseg [data-view]:visible")).toHaveText(["Now", "Schedule", "History"]);
    await expect(page.locator("#viewseg [data-view=now]")).toHaveClass(/\bon\b/);
    await expect(queued(page)).toHaveCount(4, { timeout: 15_000 });
    await expect(queued(page).locator(".t")).toHaveText(QUEUE_FEATURES);
    const text = (await page.locator("#act-pfx").innerText()).toLowerCase();
    expect(text).not.toContain("lane");
    expect(text).not.toContain("jobs & workers");
    await expect(page.locator("#act-run")).toContainText(/\b(scan|run)\b/i);
  });

  test("Activity makes no periodic GET of the jobs, the scan status or the features, and the seed is read once", async () => {
    const seen: string[] = [];
    page.on("request", (r) => { if (r.method() === "GET") seen.push(new URL(r.url()).pathname); });
    await openActivity(page);
    await expect(queued(page)).toHaveCount(4, { timeout: 15_000 });
    seen.length = 0;
    await page.waitForTimeout(7_000);   // longer than the 2 s and 5 s reads this page used to make
    page.removeAllListeners("request");
    expect(seen.filter((p) => p === "/api/jobs" || p.startsWith("/api/jobs/"))).toEqual([]);
    expect(seen.filter((p) => p === "/api/scan/status")).toEqual([]);
    expect(seen.filter((p) => p.startsWith("/api/processing"))).toEqual([]);
  });

  test("Schedule is one row per feature; a feature that is off has Run now disabled and its reason opens on press", async () => {
    await openActivity(page, "schedule");
    await expect(page.locator("#act-sched table.sched tbody tr")).toHaveCount(9, { timeout: 15_000 });
    const off = page.locator("#act-sched tr.off").first();
    test.skip((await off.count()) === 0, "every feature is on in this stack");
    const runNow = off.locator(".btn", { hasText: "Run now" });
    await expect(runNow).toHaveClass(/\bdis\b/);
    await expect(off.locator("a", { hasText: "Off in Settings" })).toHaveAttribute("href", "#/settings?tab=processing");
    await runNow.click({ force: true });   // aria-disabled: a person can still press it, and gets its reason
    await expect(page.locator(".pf-pop")).toContainText("Off in Settings — nothing would run");
  });

  test("Empty is shown for every feature that queues work and is disabled with its reason while nothing waits", async () => {
    await openActivity(page, "schedule");
    await expect(page.locator("#act-sched table.sched tbody tr")).toHaveCount(9, { timeout: 15_000 });
    const view = await (await page.request.get("/api/processing/activity")).json();
    const idle = view.features.find((f: any) => f.queuesWork && (f.waiting ?? 0) === 0);
    test.skip(!idle, "every queue has something waiting in this stack");
    const row = page.locator("#act-sched tbody tr", { hasText: idle.name }).first();
    const empty = row.locator(".btn", { hasText: "Empty" });
    await expect(empty).toHaveClass(/\bdis\b/);
    await empty.click({ force: true });
    await expect(page.locator(".pf-pop")).toContainText("Nothing is waiting for it.");
    // an inline feature has no Empty at all: it queues nothing to empty
    await expect(page.locator("#act-sched tbody tr", { hasText: "Metadata & artwork" }).locator(".btn", { hasText: "Empty" })).toHaveCount(0);
  });

  test("a summary the server pushes reaches the open page, with no reload and no GET", async () => {
    await openActivity(page, "schedule");
    await expect(page.locator("#act-sched table.sched tbody tr")).toHaveCount(9, { timeout: 15_000 });
    const intro = page.locator("#act-sched tbody tr", { hasText: "Intro & credits" }).first();
    const wasOff = await intro.evaluate((el) => el.classList.contains("off"));
    // Another tab flips Intro & credits' switch in Settings ▸ Processing and saves; this page must follow by itself.
    const otherContext = await browserRef.newContext();
    const other = await otherContext.newPage();
    await login(other);
    const gets: string[] = [];
    page.on("request", (r) => { if (r.method() === "GET") gets.push(new URL(r.url()).pathname); });
    try {
      await other.goto("/#/settings?tab=processing");
      await other.reload();
      await expect(other.locator("#sect-processing .pf-row")).toHaveCount(9, { timeout: 15_000 });
      const flip = async () => {
        await other.locator('#sect-processing .toggle[data-feat="segments"]').click();
        await other.click("#save-settings");
        await expect(other.locator("#settings-msg")).toContainText("Saved", { timeout: 15_000 });
      };
      await flip();
      await expect(intro).toHaveClass(wasOff ? /^(?!.*\boff\b)/ : /\boff\b/, { timeout: 8_000 });
      expect(gets.filter((p) => p.startsWith("/api/processing"))).toEqual([]);
      await flip();   // put it back
      await expect(intro).toHaveClass(wasOff ? /\boff\b/ : /^(?!.*\boff\b)/, { timeout: 8_000 });
    } finally {
      page.removeAllListeners("request");
      await otherContext.close();
    }
  });

  test("History lists past runs with an Open log, and a run's log is filed under feature names", async () => {
    await openActivity(page, "history");
    await expect(page.locator("#act-hist")).toBeVisible();
    const rows = page.locator("#act-hist .lane");
    await expect(rows.first().or(page.locator("#act-hist", { hasText: "Nothing has run yet" }))).toBeVisible({ timeout: 15_000 });
    test.skip((await rows.count()) === 0, "nothing has run in this stack");
    // `kind` is "run" by default, so the server leaves it out of a run's entry
    const history = await (await page.request.get("/api/processing/history")).json();
    const log = await page.request.get(`/api/processing/history/${encodeURIComponent(history.entries.find((e: any) => (e.kind ?? "run") === "run").runId)}`);
    expect(log.status()).toBe(200);
    const body = await log.json();
    for (const l of body.lines) if (l.who) expect(["Find new & changed", "Metadata & artwork", "Intro & credits", "File health", "Subtitles", "Recommendations & suggestions", "Music", "Audiobooks"]).toContain(l.who);
  });

  test("when the socket drops every value is marked old and every control is off; a reconnect clears it", async () => {
    // routeWebSocket routes cannot be removed, so the handler decides: closed while `blocked`, the real server once it is lifted
    let blocked = true;
    await page.routeWebSocket(/\/ws$/, (ws) => { if (blocked) ws.close(); else ws.connectToServer(); });
    await openActivity(page);
    await expect(page.locator("#act-offline .pf-offline")).toBeVisible({ timeout: 15_000 });
    await expect(page.locator("#act-offline")).toContainText("Reconnecting");
    const buttons = page.locator("#act-pfx .btn");
    const n = await buttons.count();
    for (let i = 0; i < n; i++) {
      const b = buttons.nth(i);
      if (await b.isVisible()) await expect(b).toHaveClass(/\bdis\b/);
    }
    blocked = false;
    await expect(page.locator("#act-offline .pf-offline")).toHaveCount(0, { timeout: 20_000 });
  });

  test("at 412 px Schedule is cards, not a table, and nothing scrolls sideways on any tab", async () => {
    await page.setViewportSize({ width: 412, height: 900 });
    try {
      for (const view of [undefined, "schedule", "history"]) {
        await openActivity(page, view);
        await page.waitForTimeout(1_000);
        if (view === "schedule") {
          await expect(page.locator("#act-sched .sched-card")).toHaveCount(9, { timeout: 15_000 });
          await expect(page.locator("#act-sched table.sched")).toHaveCount(0);
        }
        const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
        expect(overflow, `horizontal overflow on ${view ?? "now"}`).toBeLessThanOrEqual(0);
      }
    } finally {
      await page.setViewportSize({ width: 1280, height: 720 });
    }
  });
});
