import { test, expect, Page } from "@playwright/test";

/**
 * DEB-8533 (FR-1, FR-2, FR-3, FR-6) — the Monitor tokens card under the API keys card on Settings ▸ Connections: create a token, its
 * plaintext shows once, and Revoke stops it on its next request. Spec: specs/requirements/home-assistant-watches-the-server-through-a-monitor-token.md.
 *
 * Against the real backend, no stubs. One login (the login rate limiter is shared across the whole run). The token it makes is revoked
 * before the test ends, so a re-run leaves nothing live.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const NAME = `e2e monitor ${Date.now()}`;

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

async function openConnections(page: Page) {
  await page.goto("/#/settings?tab=connections");
  await page.reload();
  await expect(page.locator("#sect-monitor-tokens")).toBeVisible({ timeout: 15_000 });
}

test("a monitor token is created, its plaintext shows once, and Revoke stops it", async ({ page, request, baseURL }) => {
  await login(page);
  await openConnections(page);

  // The card sits under the API keys card.
  const order = await page.evaluate(() => {
    const a = document.getElementById("sect-apikeys"), m = document.getElementById("sect-monitor-tokens");
    return !!a && !!m && !!(a.compareDocumentPosition(m) & Node.DOCUMENT_POSITION_FOLLOWING);
  });
  expect(order).toBe(true);
  await expect(page.locator("#sect-monitor-tokens h3")).toHaveText("Monitor tokens");

  await page.locator("#montok-name").fill(NAME);
  await page.locator("#montok-create-btn").click();

  // The plaintext is shown, once, in a copy-it-now field.
  const plaintext = page.locator("#montok-plaintext");
  await expect(plaintext).toBeVisible({ timeout: 10_000 });
  const token = (await plaintext.innerText()).trim();
  expect(token).toMatch(/^jsm_[A-Z2-7]{52}$/);

  // The list shows name, created, last used and Revoke — and not the token.
  const row = page.locator("#montok-list .montok-row", { hasText: NAME });
  await expect(row).toHaveCount(1);
  await expect(row).toContainText("last used never");
  await expect(row.locator(".montok-revoke-btn")).toHaveText("Revoke");
  await expect(page.locator("#montok-list")).not.toContainText(token);

  // After a reload the plaintext is gone for good, the row stays.
  await openConnections(page);
  await expect(page.locator("#montok-plaintext")).toHaveCount(0);
  await expect(page.locator("#montok-created")).toBeHidden();
  await expect(page.locator("#montok-list .montok-row", { hasText: NAME })).toHaveCount(1);

  // The token works as a bearer on the fence (a plain request context carries no admin cookie)…
  const bad = await request.get(`${baseURL}/api/config`, { headers: { Authorization: `Bearer ${token}` } });
  expect(bad.status()).toBe(403);
  expect(await bad.text()).toContain("not_for_monitor");
  // …and a query-string token is no credential at all.
  expect((await request.get(`${baseURL}/api/monitor/summary?token=${token}`)).status()).toBe(401);

  // Revoke: the row goes, and the very next request with the token is a 401.
  await page.locator("#montok-list .montok-row", { hasText: NAME }).locator(".montok-revoke-btn").click();
  await expect(page.locator("#montok-list .montok-row", { hasText: NAME })).toHaveCount(0, { timeout: 10_000 });
  const gone = await request.get(`${baseURL}/api/config`, { headers: { Authorization: `Bearer ${token}` } });
  expect(gone.status()).toBe(401);
  expect(await gone.text()).toContain("monitor_token_invalid");
});
