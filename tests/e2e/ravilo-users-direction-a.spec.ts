import { test, expect, Page, Browser } from "@playwright/test";
import { stubUsersPage } from "./helpers/users-overview-fixture";

/**
 * DEB-7938 (DEB-7902, FR-9..FR-16) — Users & devices, direction A, drawn over an invented overview.
 * The overview is stubbed (helpers/users-overview-fixture.ts): a real one needs real Ravilo devices, and
 * every requirement here is about what the admin page DRAWS over the list it is handed.
 *
 * Serial + one shared login: the login rate limiter is shared across the whole run (same convention as
 * ravilo-users-sessions.spec.ts).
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

async function openUsersPage(page: Page) {
  await page.goto("/#/ravilo-users");
  await expect(page.locator(".usr-p").first()).toBeVisible({ timeout: 15_000 });
}

const person = (page: Page, name: string) => page.locator(".usr-p", { has: page.locator(".usr-nm", { hasText: name }) });
const device = (page: Page, name: string) => page.locator(".usr-d", { has: page.locator(".usr-dn", { hasText: name }) });

test.describe.serial("Users & devices — direction A", () => {
  let page: Page;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage();
    await stubUsersPage(page);
    await login(page);
    await openUsersPage(page);
  });
  test.afterAll(async () => { await page.close(); });

  // FR-9 — one sentence; the rest, word for word, behind a fold that is closed on every load.
  test("the intro is one sentence and the rest is behind How this page works", async () => {
    await expect(page.locator(".usr-intro p")).toContainText("created, last used, and whether it's connected now.");
    await expect(page.locator("#users-how")).not.toHaveClass(/open/);
    await expect(page.locator("#users-how")).toBeHidden();
    await page.locator("#users-how-btn").click();
    await expect(page.locator("#users-how")).toContainText("Revoke signs one device/browser out");
    await expect(page.locator("#users-how")).toContainText("edit accounts & policies there");
    await page.locator("#users-how-btn").click();
    await expect(page.locator("#users-how")).toBeHidden();
  });

  // FR-10 — one header for the three sections; the removed one only because the stub sent a user.
  test("Playing now, People and Removed share one section header", async () => {
    await expect(page.locator(".usr-sec h2")).toHaveText(["Playing now", "People", "Removed in the last seven days"]);
    await expect(page.locator(".usr-sec .usr-sec-n").nth(1)).toHaveText("4 users");
  });

  // FR-11 / FR-3 — who, how many devices, how many connected, what is on, and the access line.
  test("a person's card says who, how many, what is playing and the access", async () => {
    const anna = person(page, "Fixture Anna");
    await expect(anna.locator(".badge", { hasText: "admin" })).toBeVisible();
    await expect(anna.locator(".usr-p-sum")).toHaveText("6 devices·2 connected·▶ Fixture Film One")   // the "·" padding is CSS;
    await expect(anna.locator(".usr-p-acc")).toContainText("All libraries");
    await expect(anna).toHaveClass(/has-play/);
    await expect(person(page, "Fixture Jonas")).toHaveClass(/has-warn/);
    await expect(person(page, "Fixture Jonas").locator(".badge", { hasText: "restricted" })).toBeVisible();
  });

  // FR-2 / FR-11 — an access warning is a pill, readable with nothing open.
  test("an access line's warning clause is a pill", async () => {
    await expect(person(page, "Fixture Jonas").locator(".usr-acc-w")).toHaveText("a device is still on an older policy");
    await expect(person(page, "Fixture Olav").locator(".usr-acc-w")).toContainText("not in Jellyfin");
    await expect(person(page, "Fixture Olav")).toHaveClass(/has-warn/);
  });

  // FR-15 — no kids badge, ever; Marit and Jonas both carry a maximum rating.
  test("no person carries a kids badge, and the access line keeps max rating", async () => {
    await expect(page.locator(".badge", { hasText: /^kids$/ })).toHaveCount(0);
    await expect(person(page, "Fixture Jonas").locator(".usr-p-acc")).toContainText("max rating 12");
    await expect(person(page, "Fixture Marit").locator(".usr-p-acc")).toContainText("max rating 10");
  });

  // FR-16 — the empty person says so, and has no second Invite button.
  test("a person with no devices reads No Ravilo devices. with no Invite button", async () => {
    const marit = person(page, "Fixture Marit");
    await expect(marit.locator(".usr-none")).toHaveText("No Ravilo devices.");
    await expect(marit.getByRole("button", { name: /Invite/ })).toHaveCount(0);
    await expect(marit.locator(".usr-p-sum")).toHaveText("0 devices");
  });

  // FR-12 / FR-4 — two lines: name + connected, platform word + last seen + Details; the title only on the strip.
  test("a device row carries its glyph, platform word, connected pill and the playing title only", async () => {
    const tv = device(page, "Fixture Living Room TV");
    await expect(tv.locator(".usr-ic svg")).toBeVisible();
    await expect(tv.locator(".badge.ok", { hasText: "connected" })).toBeVisible();
    await expect(tv.locator(".usr-pf")).toHaveText("TV");
    await expect(tv.locator(".usr-play")).toHaveText("▶ Fixture Film One");
    await expect(tv.locator(".usr-play [style], .usr-play-b, .usr-play-c")).toHaveCount(0);   // no progress bar, no clock
    await expect(device(page, "Fixture Kitchen Speaker").locator(".usr-pf")).toContainText("Chromecast");
    await expect(device(page, "Fixture Kitchen Speaker").locator(".usr-pf .badge")).toHaveText("audio only");
    await expect(device(page, "Fixture Browser").locator(".usr-pf")).toHaveText("Web");
  });

  // FR-2 / FR-12 — every warning reads with Details closed.
  test("unstable, behind and quality strips show with Details closed", async () => {
    const den = device(page, "Fixture Den TV");
    await expect(den.locator(".usr-det")).toBeHidden();
    await expect(den.locator(".usr-flag", { hasText: "Unstable connection: 38 reconnects in the last hour" })).toBeVisible();
    await expect(den.locator(".usr-flag", { hasText: "Ravilo 1.70 — 7 releases behind" })).toBeVisible();
    await expect(den.locator(".usr-flag", { hasText: "check that its account is a tester on the track" })).toBeVisible();
    const quality = den.locator(".usr-flag", { has: page.locator(".badge", { hasText: "quality" }) });
    await expect(quality).toContainText("3 rebuffers (9s), 1 frozen picture (2s), 40 dropped frames · wifi 24 Mbps · transcoding");
  });

  // FR-13 — Details is closed on load, holds the technical lines, and survives Refresh.
  test("Details opens, holds the key/value list, and survives Refresh", async () => {
    const tv = device(page, "Fixture Living Room TV");
    await expect(tv.locator(".usr-det")).toBeHidden();
    await tv.locator(".usr-det-btn").click();
    await expect(tv.locator(".usr-det")).toBeVisible();
    await expect(tv.locator(".usr-kvs dt")).toHaveText(["Picture it can take", "Version", "Created", "Last seen"]);
    await expect(tv.locator(".usr-kvs dd").first()).toContainText("advertised up to 80 Mbps HEVC");
    await expect(tv.locator(".usr-kvs dd").first()).not.toContainText("picture it can take");
    await expect(tv.locator(".usr-kvs dd").nth(1)).toContainText("Ravilo 1.77");
    await expect(tv.locator(".usr-det-btn")).toHaveText("Details ▴");
    // the other devices' Details stay closed
    await expect(device(page, "Fixture Laptop").locator(".usr-det")).toBeHidden();
    await page.locator("#users-refresh-btn").click();
    await expect(tv.locator(".usr-det")).toBeVisible();
    await expect(tv.locator(".usr-det-btn")).toHaveText("Details ▴");
    await expect(device(page, "Fixture Laptop").locator(".usr-det")).toBeHidden();
    // version history is still behind its own toggle, inside Details
    await expect(tv.locator(".usr-vh-wrap")).toBeHidden();
    await tv.locator("[data-vh]").click();
    await expect(tv.locator(".usr-vh-wrap")).toBeVisible();
    await expect(tv.locator(".vh-r")).toHaveCount(3);
  });

  // FR-5 / phase 267 — three devices shown, the rest one click away, the open choice surviving Refresh.
  test("three devices are shown, + N devices opens the rest and survives Refresh", async () => {
    const anna = person(page, "Fixture Anna");
    await expect(anna.locator(".usr-plusn")).toHaveText("+ 3 devices · 1 connected");
    await expect(anna.locator(".usr-rest").first()).toBeHidden();
    await anna.locator(".usr-plusn").click();
    await expect(anna.locator(".usr-rest").first()).toBeVisible();
    await expect(anna.locator(".usr-plusn")).toHaveText("Show less");
    await page.locator("#users-refresh-btn").click();
    await expect(anna.locator(".usr-rest").first()).toBeVisible();
    await anna.locator(".usr-plusn").click();
    await expect(anna.locator(".usr-rest").first()).toBeHidden();
  });

  // FR-14 — the web sessions are inside a closed fold, three then more inside it, and it survives Refresh.
  test("Admin web sessions is closed at rest and shows three then + N", async () => {
    const anna = person(page, "Fixture Anna");
    const fold = anna.locator(".users-fold-toggle");
    await expect(fold).toHaveText("Admin web sessions · 4 ▾");
    await expect(anna.locator(".usr-ses").first()).toBeHidden();
    await expect(anna.locator(".users-revoke-session").first()).toBeHidden();
    await fold.click();
    await expect(fold).toHaveText("Admin web sessions · 4 ▴");
    await expect(anna.locator(".usr-ses:visible")).toHaveCount(3);
    await expect(anna.locator(".usr-fold-btn.users-more-toggle")).toHaveText("+ 1 session");
    await anna.locator(".usr-fold-btn.users-more-toggle").click();
    await expect(anna.locator(".usr-ses:visible")).toHaveCount(4);
    await page.locator("#users-refresh-btn").click();
    await expect(anna.locator(".usr-ses:visible")).toHaveCount(4);
    await expect(anna.locator(".badge", { hasText: "this session" })).toBeVisible();
    // a person with no sessions has no such fold
    await expect(person(page, "Fixture Jonas").locator(".users-fold-toggle")).toHaveCount(0);
  });

  // FR-14 — Recently watched and Recommended stay lazy: nothing is fetched until the fold is opened.
  test("Recently watched and Recommended are fetched only when opened", async () => {
    let history = 0, recs = 0;
    await page.route(/\/api\/tv\/admin\/users\/[^/]+\/history/, (r) => { history++; r.fulfill({ json: { entries: [], has_more: false } }); });
    await page.route(/\/api\/tv\/admin\/users\/[^/]+\/recommendations/, (r) => { recs++; r.fulfill({ json: { builtAt: null, items: [] } }); });
    await page.reload();
    await expect(page.locator(".usr-p").first()).toBeVisible({ timeout: 15_000 });
    expect(history + recs).toBe(0);
    const anna = person(page, "Fixture Anna");
    await anna.locator(".users-history-toggle").click();
    await expect(anna.locator("#f-hist-u-anna")).toBeVisible();
    await expect(anna.locator("#history-footer-u-anna")).toHaveText("Full history lives in Jellyfin.");
    await expect.poll(() => history).toBeGreaterThan(0);
    expect(recs).toBe(0);
    await anna.locator(".users-recs-toggle").click();
    await expect(anna.locator("#f-recs-u-anna")).toBeVisible();
    await expect.poll(() => recs).toBeGreaterThan(0);
  });

  // FR-6 — the page's markup carries classes, not inline styles for its look.
  test("the people list draws no inline style except a display a script flips", async () => {
    const styled = await page.locator("#users-list [style]").evaluateAll((els) => els.map((e) => e.getAttribute("style")));
    for (const s of styled) expect(s).toMatch(/^display:\s*(none|block|inline-block);?$/);
  });
});
