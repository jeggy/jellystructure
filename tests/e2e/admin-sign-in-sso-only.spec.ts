import { test, expect, Page } from "@playwright/test";

/**
 * DEB-6523 (specs/ravilo/requirements/sign-in-can-be-single-sign-on-only.md, FR-8, FR-3) — the admin's sign-in page while the server signs in with
 * single sign-on only: no username field, no password field, no divider; with one provider it starts by itself on a fresh load and never after a
 * return without being signed in; with none it says how to get back in.
 *
 * The page renders server-pushed state only, so the stub is the whole server: `GET /api/auth/providers` answers what the real route answers
 * (`SingleSignOnTest` pins that body), and the identity provider is a URL the test answers itself. Stand-in provider names only.
 */
const IDP = "https://idp.test/authorize";

type Stub = { providers: string[]; passwordSignIn: boolean | undefined; starts: string[]; idp: number };

async function stubServer(page: Page, providers: string[], passwordSignIn: boolean | undefined): Promise<Stub> {
  const s: Stub = { providers, passwordSignIn, starts: [], idp: 0 };
  await page.route(/\/api\/setup$/, (r) => r.fulfill({ status: 404, json: { error: "set up" } }));
  await page.route(/\/api\/auth\/me$/, (r) => r.fulfill({ status: 401, json: { error: "no session" } }));
  await page.route(/\/api\/health$/, (r) => r.fulfill({ json: {}, headers: { "X-Jellyfin-Host": "stand-in" } }));
  await page.route(/\/api\/auth\/providers$/, (r) =>
    r.fulfill({ json: s.passwordSignIn === undefined ? { providers: s.providers } : { providers: s.providers, passwordSignIn: s.passwordSignIn } }));
  await page.route(/\/api\/auth\/sso\/start$/, (r) => {
    s.starts.push(r.request().postDataJSON().provider);
    return r.fulfill({ json: { authorizeUrl: `${IDP}?state=x`, attemptId: "a", secret: "s" } });
  });
  await page.route(`${IDP}**`, (r) => { s.idp++; return r.fulfill({ contentType: "text/html", body: "<title>idp</title>" }); });
  return s;
}

const noPasswordForm = async (page: Page) => {
  await expect(page.locator("#username")).toBeHidden();
  await expect(page.locator("#password")).toBeHidden();
  await expect(page.locator("#login-form")).toBeHidden();
  await expect(page.locator("#sso-buttons hr")).toHaveCount(0);   // no "or" divider
};

test.describe("Admin sign-in with single sign-on only (DEB-6523 FR-8)", () => {
  test("one provider: a fresh load starts it by itself in the same tab, and the page draws no form", async ({ page }) => {
    const s = await stubServer(page, ["Harbour ID"], false);
    await page.goto("/");
    await expect.poll(() => s.idp, { timeout: 10_000 }).toBe(1);
    await page.waitForURL(`${IDP}**`);   // the route answered, but the navigation may not have committed yet
    expect(s.starts).toEqual(["Harbour ID"]);
    expect(page.url()).toContain(IDP);
  });

  test("one provider: coming back without being signed in lands on the button and starts nothing", async ({ page }) => {
    const s = await stubServer(page, ["Harbour ID"], false);
    await page.goto("/");
    await expect.poll(() => s.idp, { timeout: 10_000 }).toBe(1);
    await page.waitForURL(`${IDP}**`);   // the route answered, but the navigation may not have committed yet: a goto now is interrupted by it
    await page.goto("/");   // a refusal, a failure or a cancel: the identity provider sent the browser back
    const button = page.getByRole("button", { name: "Sign in with Harbour ID" });
    await expect(button).toBeVisible();
    await noPasswordForm(page);
    await page.waitForTimeout(1_500);
    expect(s.starts).toEqual(["Harbour ID"]);   // still the one start
    await button.click();
    await expect.poll(() => s.starts.length).toBe(2);   // a tap starts it
  });

  test("a signed-out marker keeps it from starting by itself", async ({ page }) => {
    const s = await stubServer(page, ["Harbour ID"], false);
    await page.addInitScript(() => sessionStorage.setItem("jsg-sso-hold", "1"));   // what Sign out leaves behind
    await page.goto("/");
    await expect(page.getByRole("button", { name: "Sign in with Harbour ID" })).toBeVisible();
    await noPasswordForm(page);
    await page.waitForTimeout(1_500);
    expect(s.starts).toEqual([]);
  });

  test("several providers draw their buttons only and start nothing", async ({ page }) => {
    const s = await stubServer(page, ["Harbour ID", "Quay ID"], false);
    await page.goto("/");
    await expect(page.getByRole("button", { name: "Sign in with Harbour ID" })).toBeVisible();
    await expect(page.getByRole("button", { name: "Sign in with Quay ID" })).toBeVisible();
    await noPasswordForm(page);
    await page.waitForTimeout(1_500);
    expect(s.starts).toEqual([]);
  });

  test("no provider: the sentence names the config key, and no form is drawn", async ({ page }) => {
    const s = await stubServer(page, [], false);
    await page.goto("/");
    const line = page.locator("#sso-only-none");
    await expect(line).toBeVisible();
    await expect(line).toContainText("Single sign-on isn’t answering, and password sign-in is turned off.");
    await expect(line).toContainText("sign_in_sso_only = false");
    await expect(line).toContainText("restart jellystructure");
    await noPasswordForm(page);
    expect(s.starts).toEqual([]);
  });

  test("with a password allowed the page is as it was: the form, the button above it, and nothing starts by itself", async ({ page }) => {
    for (const passwordSignIn of [undefined, true]) {   // an older server sends no field
      const s = await stubServer(page, ["Harbour ID"], passwordSignIn);
      await page.goto("/");
      await expect(page.locator("#username")).toBeVisible();
      await expect(page.locator("#password")).toBeVisible();
      await expect(page.getByRole("button", { name: "Sign in with Harbour ID" })).toBeVisible();
      await expect(page.locator("#sso-buttons hr")).toHaveCount(2);
      await page.waitForTimeout(1_000);
      expect(s.starts).toEqual([]);
      await page.unroute(/.*/);
    }
  });

  test("a submit answered 403 sso_only redraws the page for single sign-on and never says Login failed", async ({ page }) => {
    const s = await stubServer(page, ["Harbour ID", "Quay ID"], true);   // the page was drawn before the switch went on
    await page.route(/\/api\/auth\/login$/, async (r) => {
      s.passwordSignIn = false;
      await r.fulfill({ status: 403, json: { reason: "sso_only" } });
    });
    await page.goto("/");
    await page.fill("#username", "admin");
    await page.fill("#password", "hunter2");
    await page.click('#login-form button[type="submit"]');
    await expect(page.locator("#login-form")).toBeHidden();
    await expect(page.getByRole("button", { name: "Sign in with Harbour ID" })).toBeVisible();
    await expect(page.locator("#login-error")).toBeHidden();
    await expect(page.locator("body")).not.toContainText("Login failed");
  });
});
