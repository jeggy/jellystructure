import { test, expect, Page } from "@playwright/test";

/**
 * DEB-8259 (a-focused-admin-field-shows-a-ring FR-1, FR-2, FR-3) — a focused .input / .select draws a 2 px --hi ring: the border in --hi
 * plus a `0 0 0 1px` --hi shadow, kept while hovered. A .bad schedule field keeps its red border and draws no shadow.
 * Real server and admin page; nothing is written.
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

const setTheme = (page: Page, t: "light" | "dark") => page.evaluate((v) => document.documentElement.setAttribute("data-theme", v), t);

for (const theme of ["light", "dark"] as const) {
  test(`a focused Settings field shows the --hi ring, hovered or not (${theme})`, async ({ page }: { page: Page }) => {
    await login(page);
    await page.goto("/#/settings?tab=connections");
    await page.reload();
    await setTheme(page, theme);
    const field = page.locator(".set-section.tab-show input.input:visible").first();
    await expect(field).toBeVisible({ timeout: 15_000 });
    const hi = await page.evaluate(() => {
      const p = document.createElement("i");
      p.style.color = "var(--hi)";
      document.body.appendChild(p);
      const c = getComputedStyle(p).color;
      p.remove();
      return c;
    });
    for (const how of ["click", "hover"] as const) {
      await field.click();
      if (how === "hover") await field.hover();
      const s = await field.evaluate((el) => {
        const c = getComputedStyle(el);
        return { border: c.borderTopColor, shadow: c.boxShadow };
      });
      expect(s.border).toBe(hi);
      expect(s.shadow).toBe(`${hi} 0px 0px 0px 1px`);
    }
  });
}

test("no div.input is focusable (FR-4)", async ({ page }: { page: Page }) => {
  await login(page);
  await page.goto("/#/settings?tab=connections");
  await page.reload();
  const bad = await page.evaluate(() => [...document.querySelectorAll("div.input")].filter((e) => (e as HTMLElement).tabIndex >= 0).length);
  expect(bad).toBe(0);
});
