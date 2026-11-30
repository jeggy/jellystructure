import { test, expect, Browser, BrowserContext, Page } from "@playwright/test";

/**
 * DEB-2830 (specs/requirements/ai-re-rank-is-switched-per-viewer-and-recommendations-run-on-a-schedule-you-pick.md, FR-1.1, FR-1.2, FR-2.1,
 * FR-4.1–4.4, FR-5.1, Acceptance 7) — the admin half of the per-viewer AI round: the viewer list under Settings ▸ AI, the quiet-viewer choice
 * under Settings ▸ Processing, the Scan dialog's lines, *and ask AI* ticks and summary, and Activity's *Remove all waiting* with the held chip.
 *
 * The e2e stack has no AI key, no Jellyfin users to list and no waiting requests, so the routes the pages read are answered by the test with the
 * shapes the server sends (`ai/AiViewers.kt`, `media/ScanDialog.kt`, `ai/AiJobs.kt` — each pinned by its own `linuxX64Test`), and what the page
 * sends back is recorded. The page renders server-pushed state only, so the stub is the whole server. Stand-in names only: no real viewer.
 * `PUT /api/config` is answered 204 after its body is kept, so a Save does not rewrite the stack's config.
 *
 * One login, then a context per viewport carrying its storage state (the login rate limiter is shared across the whole run). Every control is
 * pressed, and at 412 px the page never scrolls sideways.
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

const VIEWPORTS = [
  { name: "phone 412px", viewport: { width: 412, height: 900 }, mobile: true },
  { name: "desktop", viewport: { width: 1366, height: 900 }, mobile: false },
];

/** No horizontal overflow: the document is no wider than the window (Acceptance 7). */
async function noSideways(page: Page) {
  const [scroll, inner] = await page.evaluate(() => [document.documentElement.scrollWidth, window.innerWidth]);
  expect(scroll).toBeLessThanOrEqual(inner);
}

// ── the viewer list ─────────────────────────────────────────────────────────────────────────────────────────────

type Row = { userId: string; name: string; rerank: boolean; explicit: boolean; reason: string; lastSeen: string; aiOrder: string; test: boolean; folded: boolean; said?: string };

class Viewers {
  aiOff: string | null = null;
  rows: Row[] = [];
  puts: { id: string; body: any }[] = [];
  constructor() {
    const person = (name: string, seen: string, order: string): Row => ({ userId: name.toLowerCase(), name, rerank: true, explicit: false, reason: "on by default", lastSeen: seen, aiOrder: order, test: false, folded: false });
    this.rows = [
      person("Anna", "Seen today", "AI order · written 27 Oct"),
      person("Bjarni", "Seen today", "AI order · written 27 Oct"),
      person("Gestur", "Never seen", "No AI order yet"),
    ];
    for (let i = 1; i <= 12; i++) {
      this.rows.push({ userId: `qa${i}`, name: `qa-probe-${String(i).padStart(2, "0")}`, rerank: false, explicit: false, reason: "off — test account",
        lastSeen: "Seen 2 days ago", aiOrder: "Standard order", test: true, folded: i > 9 });
    }
  }
  summary() {
    const on = this.rows.filter((r) => r.rerank).length;
    const test = this.rows.filter((r) => r.test).length;
    const folded = this.rows.filter((r) => r.folded).length;
    return {
      line: `${this.rows.length} users · ${on} switched on · ${this.rows.length - on} off`,
      tabs: [`All ${this.rows.length}`, `People ${this.rows.length - test}`, `Test accounts ${test}`],
      people: this.rows.length - test, testAccounts: test,
      ...(folded ? { shownLine: `Showing ${this.rows.length - folded} of ${this.rows.length} — ${folded} test accounts are folded away`, foldedHead: `${folded} more test accounts`, foldedSub: "Every one of them off by the test-account rule. Open it to switch one on." } : {}),
      ...(this.aiOff ? { aiOff: this.aiOff } : {}),
    };
  }
}

async function viewerPage(ctx: BrowserContext, v: Viewers): Promise<Page> {
  const page = await ctx.newPage();
  await page.route(/\/api\/ai\/status$/, (r) => r.fulfill({ json: {
    keyHint: "…abcd", pricesAsOf: "2026-10-01",
    models: [{ id: "claude-haiku-5", label: "Claude Haiku 5", inputPerMTok: 1, outputPerMTok: 5, effort: false }],
    rerank: { spentThisMonthMicroUsd: 4_910_000, waiting: 0, estimateMicroUsd: { "claude-haiku-5": 260_000 }, estimateBasis: "3 viewers switched on × 4 runs a month" },
    themes: { spentThisMonthMicroUsd: 0 }, clusters: { spentThisMonthMicroUsd: 0 }, support: { spentThisMonthMicroUsd: 0 }, autofetch: { spentThisMonthMicroUsd: 0 },
  } }));
  await page.route(/\/api\/ai\/viewers(\/[^/]+)?$/, async (r) => {
    const req = r.request();
    if (req.method() === "GET") return r.fulfill({ json: v.rows });
    const id = decodeURIComponent(new URL(req.url()).pathname.split("/").pop()!);
    const body = req.postDataJSON();
    v.puts.push({ id, body });
    const row = v.rows.find((x) => x.userId === id)!;
    row.rerank = !!body.rerank; row.explicit = true;
    row.reason = body.rerank ? "switched on today" : "switched off today";
    row.aiOrder = body.rerank ? "No AI order yet" : "Standard order";
    return r.fulfill({ json: { ...row, ...(body.rerank ? {} : { said: "Switched off. Their waiting request was removed and their AI order deleted — their list has been rebuilt in the standard order." }) } });
  });
  // registered last, so it is asked first: Playwright runs the newest matching route, and this path also matches the one above
  await page.route(/\/api\/ai\/viewers\/summary$/, (r) => r.fulfill({ json: v.summary() }));
  return page;
}

async function openSettingsAi(p: Page) {
  await p.goto("/#/settings?tab=ai");
  await expect(p.locator("#ai-viewers-host, #ai-rerank-viewers .vw-row").first()).toBeVisible({ timeout: 15_000 });
}

const list = (p: Page) => p.locator("#ai-rerank-viewers");
const vrow = (p: Page, name: string) => list(p).locator(".vw-row", { hasText: name }).first();

// ── Activity ────────────────────────────────────────────────────────────────────────────────────────────────────

class Queue {
  waiting = [1, 2, 3, 4, 5].map((n) => ({ id: n, label: `Viewer ${n}`, reason: "weekly build", by: "jellystructure", queuedAt: Math.floor(Date.now() / 1000) - 600, held: n > 2 }));
  deletes: string[] = [];
  view() {
    return {
      enabled: true, history: [],
      jobs: [{
        job: "rerank", label: "Re-rank Recommended", on: true, model: "claude-haiku-5", modelLabel: "Claude Haiku 5", spentMicroUsd: 4_910_000, limitMicroUsd: 5_000_000,
        waiting: this.waiting, out: null,
        heldBack: this.waiting.length ? `${this.waiting.length} waiting — this month's limit: $0.09 left, the next request could cost up to $0.08` : null,
        heldChip: this.waiting.length ? "held by this month's limit" : null,
        removeAll: this.waiting.length ? `Remove all ${this.waiting.length} waiting` : null,
      }],
    };
  }
}

// ── the Scan dialog ─────────────────────────────────────────────────────────────────────────────────────────────

const aiTick = (over: any = {}) => ({ label: "and ask AI", line: "Re-ranks 4 viewers switched on · up to $0.26 · $4.00 of this month's $5.00 left", short: "re-rank 4 viewers", canAsk: true, notInScan: "Tick Recommendations first", ...over });

function dialogModel(limitLeft = true) {
  return {
    title: "Scan library", lede: "Everything ticked runs now.", ledePhone: "Everything ticked runs now. Tap a feature to open its parts.",
    recheckOff: "Off · only titles that are due.", recheckOn: "On · every title is read again.", recheckNote: "Every title is read again.",
    legendHead: "A part that queues work is not finished when the scan ends.", legend: "The reading happens afterwards, in the background, and what it found shows on",
    features: [
      { id: "find", name: "Find new & changed", locked: true, short: "always", lede: "It is what everything else works on." },
      { id: "suggestions", name: "Recommendations & suggestions", lede: "Two parts, built for the whole library.", parts: [
        { id: "build_recommendations", name: "Recommendations", does: "Rebuilds 4 viewers' lists now — the schedule would next run Tue 20:00", notIn: "Not in this scan — next by schedule Tue 20:00",
          ai: aiTick(limitLeft ? {} : { canAsk: false, reason: "This month's AI limit leaves too little." }) },
        { id: "build_suggestions", name: "Suggestions", does: "Rebuilds the household list now — the schedule would next run 1 Dec 12:00", notIn: "Not in this scan — next by schedule 1 Dec 12:00",
          ai: aiTick({ line: "Asks AI to group the list · up to $0.07", short: "group the suggestions", notInScan: "Tick Suggestions first" }) },
      ] },
      { id: "music", name: "Music", lede: "One part.", does: "Reads music now — its schedule would next run Wed 04:00", notIn: "Not in this scan — next by schedule Wed 04:00",
        parts: [{ id: "match_musicbrainz", name: "Match to the music database" }] },
      { id: "audiobooks", name: "Audiobooks", tickId: "scan_audiobooks", lede: "It reads the audiobook library and stops.", does: "Reads audiobooks now — it has no schedule, so only a scan runs it", notIn: "Not in this scan — it has no schedule, so only a scan runs it" },
    ],
  };
}

test.describe.serial("Per-viewer AI, the quiet choice, the Scan dialog's lines and Activity's Remove all waiting (DEB-2830)", () => {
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

      test("1 — the viewer list names each default, folds the extra test accounts and every control acts (FR-1.1, FR-1.2)", async () => {
        const v = new Viewers();
        page = await viewerPage(ctx, v);
        await openSettingsAi(page);
        // every row says which default it is on, in the server's words
        await expect(vrow(page, "Anna").locator(".vw-why")).toHaveText("on by default");
        await expect(vrow(page, "qa-probe-01").locator(".vw-why")).toHaveText("off — test account");
        await expect(vrow(page, "Gestur")).toContainText("Never seen");
        await expect(vrow(page, "Gestur")).toContainText("No AI order yet");
        await expect(list(page).locator(".vw-count")).toHaveText("15 users · 3 switched on · 12 off");
        // the fold says what is inside it, and opens in place
        await expect(list(page).locator(".vw-row")).toHaveCount(12);
        await expect(list(page).locator(".vw-fold .t")).toHaveText("3 more test accounts");
        await expect(list(page).locator(".vw-shown")).toHaveText("Showing 12 of 15 — 3 test accounts are folded away");
        await list(page).locator(".vw-fold button").click();
        await expect(list(page).locator(".vw-row")).toHaveCount(15);
        await expect(list(page).locator(".vw-fold")).toHaveCount(0);
        // the tabs and the filter are views over the server's list
        await list(page).locator(".vw-bar .seg span", { hasText: "People" }).click();
        await expect(list(page).locator(".vw-row")).toHaveCount(3);
        await list(page).locator(".vw-bar .seg span", { hasText: "Test accounts" }).click();
        await expect(list(page).locator(".vw-row")).toHaveCount(12);
        await list(page).locator(".vw-bar .seg span", { hasText: "All" }).click();
        await list(page).locator('[data-vw-filter]').fill("gest");
        await expect(list(page).locator(".vw-row")).toHaveCount(1);
        await list(page).locator('[data-vw-filter]').fill("nobody-has-this-name");
        await expect(list(page).locator(".vw-shown")).toHaveText("No user matches.");
        await list(page).locator('[data-vw-filter]').fill("");
        await expect(list(page).locator(".vw-row")).toHaveCount(15);
        if (vp.mobile) await noSideways(page);
      });

      test("2 — pressing a switch calls the route, and the row becomes the server's answer, with what the switch-off did (FR-1.3)", async () => {
        const v = new Viewers();
        page = await viewerPage(ctx, v);
        await openSettingsAi(page);
        const sw = vrow(page, "Anna").locator(".toggle");
        await expect(sw).toHaveClass(/\bon\b/);
        await sw.click();
        await expect(vrow(page, "Anna").locator(".vw-why")).toHaveText("switched off today");
        await expect(vrow(page, "Anna").locator(".toggle")).not.toHaveClass(/\bon\b/);
        await expect(vrow(page, "Anna").locator(".vw-said")).toContainText("Their waiting request was removed and their AI order deleted");
        expect(v.puts).toEqual([{ id: "anna", body: { rerank: false } }]);
        // the count line is the server's, asked again after the press
        await expect(list(page).locator(".vw-count")).toHaveText("15 users · 2 switched on · 13 off");
        await vrow(page, "Anna").locator(".toggle").click();
        await expect(vrow(page, "Anna").locator(".toggle")).toHaveClass(/\bon\b/);
        expect(v.puts.map((p) => p.body.rerank)).toEqual([false, true]);
        if (vp.mobile) await noSideways(page);
      });

      test("3 — with the AI off every switch is shown disabled with the server's reason, and a press sends nothing (FR-1.2)", async () => {
        const v = new Viewers();
        v.aiOff = "AI is off for this installation, so nothing is re-ranked. The switches are kept as they are.";
        page = await viewerPage(ctx, v);
        await openSettingsAi(page);
        await expect(list(page).locator(".pf-note.warn")).toContainText("Use AI is off");
        await expect(list(page).locator(".pf-note.warn")).toContainText("The switches are kept as they are.");
        await expect(vrow(page, "Anna").locator(".toggle")).toHaveClass(/\bdis\b/);
        await vrow(page, "Anna").locator(".toggle").click({ force: true });
        expect(v.puts).toEqual([]);
        if (vp.mobile) await noSideways(page);
      });

      test("4 — Processing: the quiet choice is a select with the chosen option's own sentence, and it is saved with the rest (FR-2.1)", async () => {
        const saves: string[] = [];
        page = await ctx.newPage();
        await page.route(/\/api\/config$/, (r) => {
          if (r.request().method() !== "PUT") return r.fallback();
          saves.push(r.request().postData() ?? "");
          return r.fulfill({ status: 204 });
        });
        await page.goto("/#/settings?tab=processing");
        await page.reload();
        await expect(page.locator("#sect-processing .pf-row")).toHaveCount(9, { timeout: 15_000 });
        const row = page.locator("#sect-processing .pf-row", { hasText: "Recommendations & suggestions" }).first();
        if (!(await row.evaluate((el) => el.classList.contains("open")))) await row.locator(".pf-head").click();
        const quiet = row.locator(".qv");
        await expect(quiet).toHaveCount(2);
        const recs = quiet.nth(0).locator("select");
        await expect(quiet.nth(0).locator(".pn")).toHaveText("When nobody has watched anything new");
        await expect(recs.locator("option")).toHaveText(["Rebuild, skip the AI", "Skip both", "Rebuild and re-rank"]);
        await expect(recs).toHaveValue("skip_ai");
        await expect(quiet.nth(0).locator(".qv-said")).toContainText("No re-rank for that viewer");
        await recs.selectOption("skip_both");
        await expect(row.locator(".qv").nth(0).locator(".qv-said")).toHaveText("Nothing is rebuilt for that viewer. Their list stays exactly as it is.");
        await row.locator(".qv").nth(1).locator("select").selectOption("rebuild");
        await expect(row.locator(".qv").nth(1).locator(".qv-said")).toContainText("grouped by AI every run");
        await expect(row.locator(".pf-note", { hasText: "Starter lists are always rebuilt" })).toBeVisible();
        if (vp.mobile) await noSideways(page);
        await page.click("#save-settings");
        await expect.poll(() => saves.length).toBeGreaterThan(0);
        const sent = JSON.parse(saves[saves.length - 1]);
        expect(sent.processing.suggestions.recommendations_quiet).toBe("skip_both");
        expect(sent.processing.suggestions.suggestions_quiet).toBe("rebuild");
      });

      test("5 — the Scan dialog says what each part does, the AI tick is never remembered, and the summary and the start follow the ticks (FR-4.1–4.4)", async () => {
        const bodies: any[] = [];
        page = await ctx.newPage();
        await page.route("**/api/processing/scan", async (r) => {
          if (r.request().method() === "GET") return r.fulfill({ json: dialogModel() });
          const body = r.request().postDataJSON();
          bodies.push(body);
          const ai = (body.ai ?? []).includes("build_recommendations");
          return r.fulfill({ status: 202, json: { status: "started", jobId: "scan-test", library: "all", skipped: [], skippedText: "", skippedNote: "", ...(ai ? { aiText: "AI: re-rank 4 viewers" } : {}) } });
        });
        await page.goto("/");
        await page.evaluate(() => { localStorage.removeItem("js-processing-skip"); localStorage.removeItem("js-pipeline-skip"); });
        await page.reload();
        await page.click("#dash-scan");
        const dlg = page.locator("#scan-dialog-scrim");
        await expect(dlg).toBeVisible();
        const open = async () => {
          if (vp.mobile) {
            await dlg.locator(".pick", { hasText: "Recommendations & suggestions" }).click();
            await expect(dlg.locator(".sd-one-pane")).toBeVisible();
          } else {
            await dlg.locator(".sd-two .pick", { hasText: "Recommendations & suggestions" }).click();
          }
        };
        await open();
        const recs = dlg.locator(".sd-one", { hasText: "Recommendations" }).first();
        const sugs = dlg.locator(".sd-one", { hasText: "Suggestions" }).last();
        await expect(recs.locator(".sd-does")).toHaveText("Rebuilds 4 viewers' lists now — the schedule would next run Tue 20:00");
        await expect(sugs.locator(".sd-does")).toHaveText("Rebuilds the household list now — the schedule would next run 1 Dec 12:00");
        // the AI tick is shown on every part, unticked whenever the dialog opens, with the server's line
        await expect(recs.locator(".sd-ai")).not.toHaveClass(/\bon\b/);
        await expect(recs.locator(".sd-ai .s")).toHaveText("Re-ranks 4 viewers switched on · up to $0.26 · $4.00 of this month's $5.00 left");
        await expect(sugs.locator(".sd-ai .s")).toHaveText("Asks AI to group the list · up to $0.07");
        await expect(dlg.locator(".sd-sum")).toContainText("Runs:");
        await expect(dlg.locator(".sd-sum .ai-none")).toHaveText("none");
        // ticking it changes the summary's AI clause and nothing else
        await recs.locator(".sd-ai").click();
        await expect(recs.locator(".sd-ai")).toHaveClass(/\bon\b/);
        await expect(dlg.locator(".sd-sum .ai-on")).toHaveText("re-rank 4 viewers");
        await sugs.locator(".sd-ai").click();
        await expect(dlg.locator(".sd-sum .ai-on")).toHaveText("re-rank 4 viewers, group the suggestions");
        // unticking a part takes its tick with it: its slot says why, and the part's own line becomes the not-in-scan one
        await sugs.locator(".tick").first().click({ force: true });
        await expect(sugs.locator(".sd-does")).toHaveText("Not in this scan — next by schedule 1 Dec 12:00");
        await expect(sugs.locator(".sd-ai")).toHaveClass(/\bdis\b/);
        await expect(sugs.locator(".sd-ai .why")).toHaveText("Tick Suggestions first");
        await expect(dlg.locator(".sd-sum .skips")).toContainText("Suggestions");
        await expect(dlg.locator(".sd-sum .ai-on")).toHaveText("re-rank 4 viewers");
        if (vp.mobile) await noSideways(page);
        await dlg.locator('[data-act="start"]').click();
        await expect(dlg).toHaveCount(0);
        expect(bodies).toHaveLength(1);
        expect(bodies[0].ai).toEqual(["build_recommendations"]);
        expect(bodies[0].skip).toContain("build_suggestions");
        await expect(page.locator("#pf-toasts")).toContainText("AI: re-rank 4 viewers");
        // never remembered: the next dialog opens with the tick off
        await page.evaluate(() => document.getElementById("pf-toasts")?.remove());
        await page.click("#dash-scan");
        await expect(dlg).toBeVisible();
        await open();
        await expect(dlg.locator(".sd-one", { hasText: "Recommendations" }).first().locator(".sd-ai")).not.toHaveClass(/\bon\b/);
        await expect(dlg.locator(".sd-sum .ai-none")).toHaveText("none");
        await dlg.locator('[data-act="cancel"]').click();
      });

      test("6 — a tick the limit refuses is shown disabled with its reason, and asks for nothing (FR-4.2)", async () => {
        const bodies: any[] = [];
        page = await ctx.newPage();
        await page.route("**/api/processing/scan", async (r) => {
          if (r.request().method() === "GET") return r.fulfill({ json: dialogModel(false) });
          bodies.push(r.request().postDataJSON());
          return r.fulfill({ status: 202, json: { status: "started", jobId: "scan-test2", library: "all", skipped: [], skippedText: "", skippedNote: "" } });
        });
        await page.goto("/");
        await page.reload();
        await page.click("#dash-scan");
        const dlg = page.locator("#scan-dialog-scrim");
        await expect(dlg).toBeVisible();
        const pick = dlg.locator(vp.mobile ? ".pick" : ".sd-two .pick", { hasText: "Recommendations & suggestions" });
        await pick.click();
        const tick = dlg.locator(".sd-one", { hasText: "Recommendations" }).first().locator(".sd-ai");
        await expect(tick).toHaveClass(/\bdis\b/);
        await expect(tick.locator(".why")).toHaveText("This month's AI limit leaves too little.");
        await tick.click({ force: true });
        await expect(tick).not.toHaveClass(/\bon\b/);
        await expect(dlg.locator(".sd-sum .ai-none")).toHaveText("none");
        await dlg.locator('[data-act="start"]').click();
        await expect(dlg).toHaveCount(0);
        expect(bodies[0].ai ?? []).toEqual([]);
        await expect(page.locator("#pf-toasts")).toContainText("AI: none");
      });

      test("7 — Music and Audiobooks carry the same two lines (FR-4.1)", async () => {
        page = await ctx.newPage();
        await page.route("**/api/processing/scan", (r) => r.request().method() === "GET" ? r.fulfill({ json: dialogModel() }) : r.fallback());
        await page.goto("/");
        await page.reload();
        await page.click("#dash-scan");
        const dlg = page.locator("#scan-dialog-scrim");
        await expect(dlg).toBeVisible();
        const pick = (name: string) => dlg.locator(vp.mobile ? ".pick" : ".sd-two .pick", { hasText: name });
        await pick("Music").click();
        await expect(dlg.locator(".sd-does")).toHaveText("Reads music now — its schedule would next run Wed 04:00");
        if (vp.mobile) await dlg.locator('[data-act="back"]').click();
        await pick("Audiobooks").click();
        if (!vp.mobile) await expect(dlg.locator(".sd-does")).toHaveText("Reads audiobooks now — it has no schedule, so only a scan runs it");
        if (vp.mobile) await noSideways(page);
      });

      test("8 — Activity: the held rows carry the chip, and Remove all waiting removes the job's queue and says nothing else (FR-5.1)", async () => {
        const q = new Queue();
        page = await ctx.newPage();
        await page.route(/\/api\/ai\/jobs$/, (r) => r.fulfill({ json: q.view() }));
        await page.route(/\/api\/ai\/queue\?job=/, (r) => {
          if (r.request().method() !== "DELETE") return r.fallback();
          q.deletes.push(new URL(r.request().url()).searchParams.get("job")!);
          const removed = q.waiting.length; q.waiting = [];
          return r.fulfill({ json: { job: "rerank", removed } });
        });
        await page.goto("/#/activity");
        const card = page.locator("#ai-card");
        await expect(card.locator(".jobrow")).toHaveCount(5, { timeout: 15_000 });
        await expect(card.locator(".aiq-held")).toContainText("this month's limit: $0.09 left");
        // the chip is the state on a held row; a row the limit does not hold keeps the waiting badge
        await expect(card.locator(".jobrow .chip", { hasText: "held by this month's limit" })).toHaveCount(3);
        await expect(card.locator(".jobrow .badge", { hasText: "waiting" })).toHaveCount(2);
        const all = card.locator(".ai-remove-all");
        await expect(all).toHaveText("Remove all 5 waiting");
        if (vp.mobile) await noSideways(page);
        await all.click();
        await expect.poll(() => q.deletes).toEqual(["rerank"]);
        await expect(card.locator(".jobrow")).toHaveCount(0);
        await expect(card.locator(".ai-remove-all")).toHaveCount(0);
      });
    });
  }
});
