import { test, expect, Page } from "@playwright/test";

/**
 * DEB-11727 (FR-5; phase 237 FR-237-1a, acceptance 2 as amended) — the Chromecast card's step 3 has three Copy rows, the third being the Cast
 * console's Intent to Join URI, with the note under the step. The toggle is only switched on the page: nothing is saved.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
// :shared's CAST_INTENT_TO_JOIN_URI — the phone's manifest filter is tested against the same constant.
const INTENT_TO_JOIN_URI = "dev.jellystructure.ravilo://cast/intent-to-join";

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

test("step 3 names the Intent to Join URI, and Copy copies it", async ({ page, context }: { page: Page; context: import("@playwright/test").BrowserContext }) => {
  // The test stack is served over plain http, where the browser has no navigator.clipboard at all: record what Copy hands to it.
  await context.addInitScript(() => {
    Object.defineProperty(navigator, "clipboard", { value: { writeText: (t: string) => { (window as any).__copied = t; return Promise.resolve(); } }, configurable: true });
  });
  await login(page);
  await page.goto("/#/settings?tab=connections");
  await page.reload();
  // The card reads the saved config after the page loads: wait for it, then turn the card on only if it is off, and open the steps if a
  // confirmed application ID has folded them away ("Show the registration steps again").
  await expect(page.locator("#cc-toggle")).toBeVisible({ timeout: 15_000 });
  await page.waitForLoadState("networkidle");
  if (!(await page.locator("#cc-toggle").evaluate((el) => el.classList.contains("on")))) await page.locator("#cc-toggle").click();
  await expect(page.locator("#cc-on")).toBeVisible();
  const again = page.locator("#cc-steps-again");
  if (await again.isVisible()) await again.click();
  const steps = page.locator("#cc-steps");
  await expect(steps).toBeVisible({ timeout: 15_000 });

  // Three rows: Receiver Application URL, Package Name, Intent to Join URI — each a code field with its own Copy.
  await expect(steps.locator('[id^="cc-field-"]')).toHaveCount(3);
  await expect(steps.locator('[id^="cc-copy-"]')).toHaveCount(3);
  await expect(steps).toContainText("Intent to Join URI");
  await expect(steps).toContainText("lets the Ravilo icon on Android's Cast controls open the app");
  await expect(page.locator("#cc-field-join")).toHaveText(INTENT_TO_JOIN_URI);
  // The row does not depend on the public address.
  await expect(page.locator("#cc-copy-join")).toBeVisible();

  // The note under the step, and no clause saying the field may stay empty.
  await expect(steps.locator(".cc-note")).toHaveText("Works once the receiver is published and listed (steps 7–8).");
  await expect(steps).not.toContainText(/may stay empty/i);

  await page.locator("#cc-copy-join").click();
  await expect.poll(() => page.evaluate(() => (window as any).__copied)).toBe(INTENT_TO_JOIN_URI);
});
