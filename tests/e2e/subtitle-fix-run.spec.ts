import { test, expect, Page, Browser, WebSocketRoute } from "@playwright/test";

/**
 * DEB-6737 (DEB-6732, FR-1, FR-2, FR-3, FR-6) — a subtitle fix press is seen where it is made, and followed live.
 *
 * The admin renders only what the server sends, so the server's side is stubbed here (`page.route` for the fit groups, the press and the Activity seed;
 * `routeWebSocket` for the `subtitle_fix` push): what is proved is what the page draws from those answers. What the server answers is proved by
 * `BazarrSteeringTest` and `ProcessingActivityTest` (linuxX64Test). Serial, one shared login.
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

type Group = { id: string; label: string; sentence: string; action: string; count: number; severity: string; running?: { total: number; done: number; not_done: number }; last_run?: any };

const stub = {
  group: { id: "episode", label: "Another episode's subtitle", sentence: "These belong to a different episode.", action: "Move them in Bazarr", count: 9, severity: "warning" } as Group,
  fixes: [] as any[],
  press: { status: 202, json: { queued: 9 } } as { status: number; json: any },
  sockets: [] as WebSocketRoute[],
};

async function install(page: Page) {
  await page.routeWebSocket(/\/ws$/, (ws) => { stub.sockets.push(ws); ws.connectToServer(); });
  await page.route(/\/api\/subtitles\/fit(\?|$)/, (r) => {
    const g = new URL(r.request().url()).searchParams.get("group");
    return r.fulfill({ json: { groups: [stub.group], group: g, rows: [], total: g ? stub.group.count : 0 } });
  });
  // A press that is accepted starts the run: from then on the server's group carries `running`.
  await page.route(/\/api\/subtitles\/fit\/episode\/fix$/, (r) => {
    if (stub.press.status === 202) stub.group.running = { total: 9, done: 0, not_done: 0 };
    return r.fulfill(stub.press);
  });
  await page.route(/\/api\/processing\/activity$/, async (r) => {
    const res = await r.fetch();
    const view = await res.json();
    await r.fulfill({ json: { ...view, subtitle_fixes: stub.fixes } });
  });
  page.on("dialog", (d) => d.accept());
}

const push = (page: Page) => { for (const s of stub.sockets) s.send(JSON.stringify({ type: "subtitle_fix", group: "episode" })); };

test.describe.serial("A subtitle fix press (DEB-6732, FR-1, FR-2, FR-3, FR-6)", () => {
  let page: Page;
  let browserRef: Browser;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    browserRef = browser;
    page = await browser.newPage();
    await login(page);
    await install(page);
  });

  test.afterAll(async () => { await page.close(); });

  test("a refused press says the server's words in place of the button", async () => {
    stub.press = { status: 503, json: { error: "Bazarr is not connected" } };
    await page.goto("/#/subtitles?fit=episode");
    await page.reload();
    await page.click("#fit-fix");
    await expect(page.locator("#fit-fix-wrap")).toHaveText("Bazarr is not connected");
    await expect(page.locator("#fit-fix")).toHaveCount(0);
  });

  test("a press that went through says Fixing now and links to Activity, and the count moves on the push", async () => {
    stub.press = { status: 202, json: { queued: 9 } };
    stub.group.running = undefined;
    await page.goto("/#/subtitles?fit=episode");
    await page.reload();
    await page.click("#fit-fix");
    await expect(page.locator("#sub-fit")).toContainText("Fixing now: 0 of 9");
    await expect(page.locator("#sub-fit a", { hasText: "Follow it on Activity" })).toHaveAttribute("href", "#/activity");
    await expect(page.locator("#fit-fix")).toHaveCount(0);
    stub.group.running = { total: 9, done: 2, not_done: 1 };
    push(page);
    await expect(page.locator("#sub-fit")).toContainText("Fixing now: 3 of 9");
  });

  test("Activity ▸ Now draws the card while a group is fixed, moves with the push, and drops it at the end", async () => {
    stub.fixes = [{ group: "episode", label: "Another episode's subtitle", action: "Move them in Bazarr", total: 9, done: 2, not_done: 1 }];
    await page.goto("/#/activity");
    await page.reload();
    const card = page.locator("#act-subfix");
    await expect(card).toContainText("Fixing subtitles through Bazarr");
    await expect(card).toContainText("Another episode's subtitle · Move them in Bazarr");
    await expect(card).toContainText("3 of 9 · 2 done · 1 not done");
    await expect(card.locator("a")).toHaveAttribute("href", "#/subtitles?fit=episode");
    stub.fixes = [{ ...stub.fixes[0], done: 5, not_done: 2 }];
    push(page);
    await expect(card).toContainText("7 of 9 · 5 done · 2 not done");
    stub.fixes = [];
    push(page);
    await expect(card).toHaveText("");
  });

  test("the last press stays on the page: its counts and Open log, and Nothing was done with the commonest reason", async () => {
    stub.group.running = undefined;
    stub.group.last_run = { run_id: "r1", finished_at: Math.floor(Date.now() / 1000) - 720, total: 9, done: 6, not_done: 3 };
    await page.goto("/#/subtitles?fit=episode");
    await page.reload();
    await expect(page.locator("#sub-fit")).toContainText(/Last pressed 12m ago: 6 done, 3 not done · Open log/);
    await expect(page.locator("#sub-fit a", { hasText: "Open log" })).toHaveAttribute("href", "#/activity?view=history&run=r1");
    stub.group.last_run = { run_id: "r2", finished_at: Math.floor(Date.now() / 1000) - 60, total: 9, done: 0, not_done: 9, top_reason: "The episode it belongs to already has a good subtitle in this language", top_reason_count: 7 };
    await page.reload();
    await expect(page.locator("#sub-fit")).toContainText("Nothing was done: 7 of 9 — The episode it belongs to already has a good subtitle in this language");
  });
});
