import { test, expect, Page } from "@playwright/test";

/**
 * a-title-shows-its-extras FR-12 (DEB-11750) — the Arrange extras overview is one table (owner, decision 334abeb8).
 *
 * The e2e stack has no disc rips, so `/api/extras-arrange` is answered in the browser with `page.route`, and the Dashboard's own answer
 * gets the one row that opens the overview. The page under test is the real admin frontend: what it must do is draw what the server
 * pushed, send the operator's choices to /proposal when a field changes, and press Apply with every row's choice.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";

const ROOT = "/media/films";
const DISC = `${ROOT}/Example Disc Film (2001)`;
const FINDING = (state: string, folder = "Example Disc Film (2001)") => ({
  ran_at: 1_767_200_000,
  running: false,
  applying: false,
  findings: [
    {
      key: `${DISC}/title_t00.mkv`,
      library: "Films",
      kind: "movie",
      title: "Example Disc Film",
      year: 2001,
      media_id: "m-disc",
      main_path: `${DISC}/title_t00.mkv`,
      proposed: false,
      folder,
      candidates: [
        { path: `${DISC}/title_t01.mkv`, rel: "Example Disc Film (2001)/title_t01.mkv", size_bytes: 1_200_000_000, runtime_ms: 4_800_000, signals: ["disc_rip"], default_kind: "extra", default_name: "", name_required: true },
        { path: `${DISC}/Making of.mkv`, rel: "Example Disc Film (2001)/Making of.mkv", size_bytes: 300_000_000, runtime_ms: 1_500_000, signals: ["extras_word:making of"], default_kind: "behind_the_scenes", default_name: "Making of", name_required: false },
      ],
      choices: [],
      state,
      steps: state === "moved" ? [{ step: "rename", ok: true, detail: "2 files moved" }] : [],
      history_id: state === "moved" ? 7 : null,
    },
  ],
});

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

/** The server's side of the overview, as far as the page can tell: the finding, a proposal computed from the rows it is sent, and Apply. */
async function stubServer(page: Page, folder?: string) {
  const seen = { proposals: [] as any[], applied: [] as any[] };
  let state = "waiting";
  // The whole overview is answered here: the e2e stack's Jellyfin is a mock, and the page draws one line for an unreachable Jellyfin instead of its rows.
  await page.route(/\/api\/dashboard(\?.*)?$/, (route) => route.fulfill({
    json: {
      headline: {}, domains: [], jellyfin_reachable: true, built: true, first_run: false,
      rows: [{ id: "extras_arrange", domain: "films", severity: "warning", label: "2 videos look like extras that Jellyfin can't see · 1 title", sentence: "", count: 2, unit: "video", fix: "here", action: "Show the videos", opens: "arrange_extras" }],
    },
  }));
  await page.route(/\/api\/extras-arrange$/, (route) => route.fulfill({ json: FINDING(state, folder) }));
  await page.route(/\/api\/extras-arrange\/proposal$/, async (route) => {
    const req = route.request().postDataJSON();
    seen.proposals.push(req);
    const rows = req.rows.map((r: any) => {
      const bad = r.becomes === "extra" && /[\\/]/.test(r.name ?? "");
      const target = r.becomes === "extra" && r.name && !bad ? `Example Disc Film (2001)/${r.kind === "behind_the_scenes" ? "behind the scenes" : "extras"}/${r.name}.mkv` : null;
      return { path: r.path, becomes: r.becomes, kind: r.kind, name: r.name, target, name_error: bad ? "A name can't contain / or \\" : null };
    });
    const empty = rows.filter((r: any) => r.becomes === "extra" && !r.name).length;
    const reason = empty ? "Name the video to apply" : rows.some((r: any) => r.name_error) ? "Fix the names to apply" : null;
    await route.fulfill({ json: { key: req.key, rows, main_path: `${DISC}/title_t00.mkv`, can_apply: reason === null, reason } });
  });
  await page.route(/\/api\/extras-arrange\/apply$/, async (route) => {
    seen.applied.push(route.request().postDataJSON());
    state = "moved";
    await route.fulfill({ status: 202, json: { ok: true } });
  });
  return seen;
}

async function openOverview(page: Page) {
  await page.goto("/#/dashboard");
  await page.reload();
  await page.locator('[data-opens="arrange_extras"]').click();
  await expect(page.locator("#xa-modal .xa-tbl")).toBeVisible();
}

test.describe.serial("Arrange extras is one table", () => {
  let page: Page;
  let seen: { proposals: any[]; applied: any[] };

  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage({ viewport: { width: 1440, height: 1000 } });
    await login(page);
    seen = await stubServer(page);
  });
  test.afterAll(async () => { await page.close(); });

  test("one table, no tick, Becomes a select, and Apply is a disabled button that says why in full ink", async () => {
    await openOverview(page);
    const modal = page.locator("#xa-modal");
    await expect(modal.locator("tbody.xa-grp")).toHaveCount(1);
    await expect(modal.locator('input[type="checkbox"]')).toHaveCount(0);
    await expect(modal.locator(".pill")).toHaveCount(0);
    await expect(modal.locator("tr.xa-tg")).toContainText("Example Disc Film");
    const becomes = modal.locator("tr.xa-fr select[data-xa$='becomes']");
    await expect(becomes).toHaveCount(2);
    await expect(becomes.first()).toHaveValue("extra");
    // the rip name leaves nothing: the name is empty and required, with its hint, so Apply is a real disabled button with the reason beside it
    const name = modal.locator("input[data-xa='0|0|name']");
    await expect(name).toHaveValue("");
    await expect(name).toHaveAttribute("placeholder", "Name it as viewers should see it");
    const apply = modal.locator("[data-xa-apply]");
    await expect(apply).toBeDisabled();
    const why = await apply.getAttribute("aria-describedby");
    await expect(modal.locator(`#${why}`)).toHaveText("Name the video to apply");
    expect(await modal.locator(`#${why}`).evaluate((e) => getComputedStyle(e).opacity)).toBe("1");
    // the live path for the row that has a name comes from the server's proposal
    await expect(modal.locator("tr.xa-fr").nth(1)).toContainText("Example Disc Film (2001)/behind the scenes/Making of.mkv");
  });

  test("naming the video sends the choice to /proposal and the answer enables Apply; Apply carries every row's choice", async () => {
    const modal = page.locator("#xa-modal");
    const before = seen.proposals.length;
    await modal.locator("input[data-xa='0|0|name']").fill("Rehearsal");
    await modal.locator("input[data-xa='0|0|name']").blur();
    await expect(modal.locator("[data-xa-apply]")).toBeEnabled();
    expect(seen.proposals.length).toBeGreaterThan(before);
    expect(seen.proposals.at(-1).rows.map((r: any) => [r.becomes, r.kind, r.name])).toEqual([
      ["extra", "extra", "Rehearsal"],
      ["extra", "behind_the_scenes", "Making of"],
    ]);
    await expect(modal.locator("tr.xa-fr").first()).toContainText("Example Disc Film (2001)/extras/Rehearsal.mkv");
    await modal.locator("[data-xa-apply]").click();
    await expect(modal.locator("tr.xa-res")).toContainText("Moved");
    expect(seen.applied).toHaveLength(1);
    expect(seen.applied[0].key).toContain("title_t00.mkv");
  });

  test("at 412 px each file row is a block of labelled lines and nothing scrolls sideways", async ({ browser }) => {
    // A second context at phone width, signed in with the first one's session (the app's login is rate limited, see the header).
    const ctx = await browser.newContext({ viewport: { width: 412, height: 900 }, storageState: await page.context().storageState() });
    const phone = await ctx.newPage();
    await stubServer(phone);
    await phone.goto("/#/dashboard");
    await phone.reload();
    await phone.locator('[data-opens="arrange_extras"]').click();
    const modal = phone.locator("#xa-modal");
    await expect(modal.locator(".xa-tbl")).toBeVisible();
    // The page redraws a title's rows when its proposal lands (innerHTML), so a row resolved before that is detached and its computed style is "": every read retries.
    const row = modal.locator("tr.xa-fr").first();
    await expect(row).toHaveCSS("display", "flex");
    const before = (cell: string) => modal.locator("tr.xa-fr").first().locator(`td[data-label='${cell}']`).evaluate((e) => getComputedStyle(e, "::before").content);
    await expect.poll(() => before("Becomes")).toContain("Becomes");
    await expect.poll(() => before("File")).toMatch(/none|normal/);
    await expect.poll(() => modal.locator(".card").evaluate((e) => e.scrollWidth <= e.clientWidth)).toBe(true);
    await ctx.close();
  });

  // DEB-12015: a folder name with no space in it is one unbreakable string; the header's folder line wraps inside the card instead of poking past it.
  test("at 412 px a long folder name with no break in it wraps inside the card and nothing scrolls sideways", async ({ browser }) => {
    const ctx = await browser.newContext({ viewport: { width: 412, height: 900 }, storageState: await page.context().storageState() });
    const phone = await ctx.newPage();
    await stubServer(phone, "Example.Disc.Film.2001.1080p.BluRay.REMUX.AVC.DTS-HD.MA.5.1-EXAMPLEGROUP.Extended.Cut.Edition.Example.Disc.Film.2001.1080p.BluRay.REMUX.AVC.DTS-HD.MA.5.1-EXAMPLEGROUP");
    await phone.goto("/#/dashboard");
    await phone.reload();
    await phone.locator('[data-opens="arrange_extras"]').click();
    const modal = phone.locator("#xa-modal");
    await expect(modal.locator(".xa-tbl")).toBeVisible();
    const folder = modal.locator("code.xa-folder").first();
    await expect(folder).toContainText("EXAMPLEGROUP");
    await expect.poll(() => folder.evaluate((e) => e.getBoundingClientRect().right <= (e.closest(".xa-tgt") as HTMLElement).getBoundingClientRect().right + 0.5)).toBe(true);
    await expect.poll(() => modal.locator(".card").evaluate((e) => e.scrollWidth <= e.clientWidth)).toBe(true);
    await ctx.close();
  });

  // DEB-11925: the fixed columns left File 0 px wide from 641 px up. DEB-12014: the rows are blocks to 1049 px; from 1050 px File reads a path in at most three lines.
  for (const width of [641, 700, 800, 1024, 1049, 1050, 1280, 1440]) {
    test(`at ${width} px the File column is readable and nothing draws over another`, async ({ browser }) => {
      const ctx = await browser.newContext({ viewport: { width, height: 900 }, storageState: await page.context().storageState() });
      const wide = await ctx.newPage();
      await stubServer(wide);
      await wide.goto("/#/dashboard");
      await wide.reload();
      await wide.locator('[data-opens="arrange_extras"]').click();
      const modal = wide.locator("#xa-modal");
      await expect(modal.locator(".xa-tbl")).toBeVisible();
      if (width <= 1049) {
        await expect(modal.locator("tr.xa-fr").first()).toHaveCSS("display", "flex");
      } else {
        await expect(modal.locator("thead th").first()).toHaveText("File");
        await expect.poll(() => modal.locator("thead th").first().evaluate((e) => e.getBoundingClientRect().width)).toBeGreaterThanOrEqual(150);
        // A path reads in at most three lines: count the distinct line tops of each path's boxes.
        await expect.poll(() => modal.locator("tr.xa-fr td.xa-fc code.xa-path").evaluateAll((cs) => Math.max(0, ...cs.map((c) => new Set(Array.from(c.getClientRects()).map((r) => Math.round(r.top))).size)))).toBeLessThanOrEqual(3);
        await expect.poll(() => modal.locator("thead th").evaluateAll((hs) => hs.every((h, i) => i === 0 || h.getBoundingClientRect().left >= hs[i - 1].getBoundingClientRect().right - 0.5))).toBe(true);
      }
      await expect.poll(() => modal.locator(".card").evaluate((e) => e.scrollWidth <= e.clientWidth)).toBe(true);
      await ctx.close();
    });
  }
});
