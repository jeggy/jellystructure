import { test, expect, Page, Browser } from "@playwright/test";
import { Sockets, activityView, detailEvent, feature, featureEvent, introDetail, json, login, musicDetail, runEvent, stepEvent } from "./helpers/feature-page";

/**
 * DEB-11747 (DEB-11476, specs/requirements/a-processing-feature-has-its-own-page.md, FR-1 to FR-11, FR-13) — a feature's own page, its doors and the dock.
 *
 * Two kinds of case. Those named *(server)* run against the real backend with nothing faked: the doors, the unknown id, a page seeded and followed by the real
 * `processing_feature_detail`, that a second tab on Now gets none of it, the offline state. Those named *(fixture)* need a feature that is running with seven parts, a failure and
 * a waiting group, which an idle mock stack cannot make, so the page's `GET` and its `/ws` are answered here with made-up data (helpers/feature-page.ts) and the test checks what
 * the page does with it: what it draws, in what order, and which request each press sends. What the server does with *Cancel* and *Retry* (only that group's jobs of that feature go,
 * File health's stay, one History entry) is proved by `ProcessingFeatureDetailRoutesTest` (linuxX64Test).
 *
 * Serial, one shared login.
 */

const NAMES = ["Find new & changed", "Metadata & artwork", "Intro & credits", "File health", "Subtitles", "Recommendations & suggestions", "Music", "Audiobooks", "Make files play directly"];

test.describe.serial("a processing feature's own page (DEB-11747)", () => {
  let page: Page;
  let browserRef: Browser;
  const socks = new Sockets();

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    browserRef = browser;
    page = await browser.newPage();
    await login(page);
    await socks.install(page);
  });

  test.afterAll(async () => { await page.close(); });

  test.beforeEach(async () => {
    socks.reset();
    await page.unrouteAll({ behavior: "ignoreErrors" });
    await page.setViewportSize({ width: 1440, height: 900 });
  });

  async function open(url: string, ready = "#act-pfx") {
    await page.goto(url);
    await page.reload();
    await expect(page.locator(ready)).toBeVisible({ timeout: 15_000 });
  }

  /** The page and its socket answered from here. The socket's frames are the test's to push. */
  async function fixture(detail: object, id: string) {
    socks.mock = true;
    await json(page, "**/api/processing/activity", activityView());
    await json(page, `**/api/processing/${id}/detail`, detail);
  }

  async function reopenFixture(detail: object, id: string) {
    await fixture(detail, id);
    await open(`/#/activity?feature=${id}`);
    await expect.poll(() => socks.sockets.length, { timeout: 10_000 }).toBeGreaterThan(0);
  }

  // ── the doors (FR-1) ────────────────────────────────────────────────────────────────────────────────────────────

  test("(server) every line of Queued work and every row of Schedule has Open ›, each to #/activity?feature={id}", async () => {
    await open("/#/activity");
    await expect(page.locator("#act-queued .lane")).toHaveCount(4, { timeout: 15_000 });
    await expect(page.locator("#act-queued .lane .fpg-open")).toHaveCount(4);
    const queued = await page.locator("#act-queued .lane .fpg-open").evaluateAll((a) => a.map((x) => x.getAttribute("href")));
    expect(queued).toEqual(["#/activity?feature=segments", "#/activity?feature=health", "#/activity?feature=subtitles", "#/activity?feature=direct_play"]);
    await expect(page.locator("#act-queued .fpg-open").first()).toHaveText(/Open\s›/);
    await open("/#/activity?view=schedule", "#act-sched table.sched");
    await expect(page.locator("#act-sched tbody tr .fpg-open")).toHaveCount(9);
    const sched = await page.locator("#act-sched tbody tr .fpg-open").evaluateAll((a) => a.map((x) => x.getAttribute("href")));
    expect(sched).toHaveLength(9);
    for (const href of sched) expect(href).toMatch(/^#\/activity\?feature=[a-z_]+$/);
  });

  test("(server) a door opens the feature's page with its name, its one state chip and its sentence, and ← Activity returns to the tab it came from", async () => {
    await open("/#/activity?view=schedule", "#act-sched table.sched");
    await page.locator("#act-sched tbody tr", { hasText: "Music" }).locator(".fpg-open").click();
    await expect(page.locator(".fpg-bar h1")).toHaveText("Music", { timeout: 15_000 });
    await expect(page.locator(".fpg-bar .badge")).toHaveCount(1);
    await expect(page.locator("#act-pfx .page-sub")).not.toBeEmpty();
    expect(page.url()).toContain("#/activity?feature=music");
    await page.locator(".fpg-back").click();
    await expect(page.locator("#view-schedule")).toBeVisible({ timeout: 15_000 });
    await expect(page.locator("#viewseg [data-view=schedule]")).toHaveClass(/\bon\b/);
    await expect(page.locator(".fpg-bar")).toHaveCount(0);
  });

  test("(server) every feature has a page, drawn from the one template, and the sidebar keeps Activity lit", async () => {
    for (const [i, name] of NAMES.entries()) {
      const id = ["find", "metadata", "segments", "health", "subtitles", "suggestions", "music", "audiobooks", "direct_play"][i];
      await open(`/#/activity?feature=${id}`, ".fpg-bar");
      await expect(page.locator(".fpg-bar h1")).toHaveText(name);
      await expect(page.locator(".fpg-back")).toHaveText("← Activity");
      await expect(page.locator(".app-side a.nav.active")).toContainText("Activity");
      // a block with nothing to say is not drawn: a page never shows an empty card
      await expect(page.locator("#act-pfx .card:empty")).toHaveCount(0);
    }
  });

  test("(server) an unknown feature id shows Now with one line saying so, never an empty page", async () => {
    // no reload here: the 404 rewrites the URL to /#/activity, so a reload could load plain Now without the note
    await open("/#/activity");
    await page.goto("/#/activity?feature=no-such-feature");
    await expect(page.locator("#act-unknown-feature")).toBeVisible({ timeout: 15_000 });
    await expect(page.locator("#act-unknown-feature")).toContainText("does not exist");
    await expect(page.locator("#view-now")).toBeVisible();
    await expect(page.locator(".fpg-bar")).toHaveCount(0);
    await expect(page.locator("#act-queued .lane")).toHaveCount(4, { timeout: 15_000 });
  });

  // ── Acceptance 1: Music in panes ────────────────────────────────────────────────────────────────────────────────

  test("(fixture) Music at 1440 px is two panes: Now with its bar and all seven parts on the left, Failed and the log on the right, Music's lines only", async () => {
    await reopenFixture(musicDetail(), "music");
    await expect(page.locator(".fpg-panes")).toBeVisible();
    await expect(page.locator(".fpg-col")).toHaveCount(0);
    await expect(page.locator(".fpg-bar h1")).toHaveText("Music");
    await expect(page.locator(".fpg-bar .badge")).toHaveText("Running");
    const left = page.locator(".fpg-pl");
    await expect(left.locator(".fpg-now")).toContainText("album 212 of 640");
    await expect(left.locator(".fpg-now .prog i")).toHaveAttribute("style", /width:\s*33%/);
    await expect(left.locator(".fpg-part")).toHaveCount(7);
    await expect(left.locator(".fpg-part.st-running")).toContainText("212 of 640");
    await expect(left.locator(".fpg-part.st-blocked")).toContainText("No folder is set to write tags into.");
    await expect(left.locator(".fpg-mk")).toHaveCount(7);
    for (const m of await left.locator(".fpg-mk").all()) await expect(m).toHaveAttribute("aria-hidden", "true");
    const right = page.locator(".fpg-pr");
    await expect(right.locator(".fpg-fail")).toHaveCount(2);
    await expect(right.locator(".fpg-err").first()).toHaveText("The music database didn't answer.");
    await expect(right.locator(".logbox > div")).toHaveCount(2);
    // Cancel run only on a feature that runs in the scan, with its hint: it stops the whole scan
    await expect(page.locator(".fpg-acts .btn", { hasText: "Cancel run" })).toBeVisible();
    await expect(page.locator(".fpg-why")).toContainText("stops the whole scan");
    // the page composes no sentence: a part with no count draws none
    await expect(page.locator(".fpg-part.st-waiting").first()).toContainText("Waiting");
  });

  test("(fixture) a failure the server cannot retry shows Retry disabled with its reason, as a line under its row; Errors only keeps the warnings", async () => {
    await reopenFixture(musicDetail(), "music");
    const stuck = page.locator(".fpg-fail").nth(1).locator(".btn");
    await expect(stuck).toHaveClass(/\bdis\b/);
    await stuck.click({ force: true });
    await expect(page.locator(".fpg-fail").nth(1).locator(".pf-why-line")).toContainText("does not say which title");
    await expect(page.locator(".pf-pop")).toHaveCount(0);
    await page.locator(".fpg-eo").click();
    await expect(page.locator(".logbox > div")).toHaveCount(1);
    await expect(page.locator(".logbox .fpg-lw")).toHaveCount(1);
  });

  // ── Acceptance 2, 3, 4: Intro & credits in one column; Cancel; Retry ────────────────────────────────────────────

  test("(fixture) Intro & credits is one column in the order Now → Failed → Waiting → Log, with time left, and no Parts block", async () => {
    await reopenFixture(introDetail(), "segments");
    await expect(page.locator(".fpg-col")).toBeVisible();
    await expect(page.locator(".fpg-panes")).toHaveCount(0);
    await expect(page.locator("[data-block=parts]")).toHaveCount(0);
    await expect(page.locator(".fpg-now")).toContainText("episode 4 of 10");
    await expect(page.locator(".fpg-now")).toContainText("about 14 min left");
    await expect(page.locator(".fpg-now")).toContainText("about 2 min an episode");
    const order = await page.locator(".fpg-col > section").evaluateAll((s) => s.map((x) => x.getAttribute("data-block")));
    expect(order).toEqual(["now", "failed", "waiting", "log"]);
    await expect(page.locator("[data-block=waiting] .fpg-row")).toHaveCount(3);
    await expect(page.locator("[data-block=waiting] .fpg-row .btn", { hasText: "Cancel" })).toHaveCount(3);
    // Run now, Empty (it queues work), and no Cancel run: it would not stop the item being read
    await expect(page.locator(".fpg-acts .btn")).toHaveText(["Run now", "Empty"]);
  });

  test("(fixture) Cancel on a waiting group is one click with no confirmation: it sends that group's key to the feature's route and the group leaves with the answer", async () => {
    await reopenFixture(introDetail(), "segments");
    const sent: any[] = [];
    const after = introDetail({ waiting: { groups: [
      { key: "show-2:s1", label: "Other Show · Season 1", count: 8, countText: "8 episodes" },
      { key: "films", label: "Films", count: 17, countText: "17 films" },
    ], total: 25, totalText: "25 waiting", canCancel: true } });
    await page.route("**/api/processing/segments/waiting/cancel", async (r) => {
      sent.push(r.request().postDataJSON());
      await r.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ removed: 12, text: "12 waiting episodes cancelled for Test Show · Season 3. What was being read keeps going.", detail: after }) });
    });
    await page.locator("[data-block=waiting] .fpg-row", { hasText: "Test Show · Season 3" }).locator(".btn", { hasText: "Cancel" }).click();
    await expect(page.locator("[data-block=waiting] .fpg-row")).toHaveCount(2);
    await expect(page.locator("#act-empty-scrim")).toHaveCount(0);
    expect(sent).toEqual([{ group: "show-1:s3" }]);
    await expect(page.locator("[data-block=waiting] .fpg-hn")).toHaveText("25 waiting");
  });

  test("(fixture) Retry on a job goes to the job's route and on any other failure to the feature's, and the row moves only when the server pushes it", async () => {
    await reopenFixture(introDetail(), "segments");
    const hit: string[] = [];
    await page.route("**/api/jobs/job-77/retry", (r) => { hit.push(r.request().url()); return r.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ jobId: "job-78" }) }); });
    await page.locator(".fpg-fail .btn", { hasText: "Retry" }).click();
    await expect.poll(() => hit.length).toBe(1);
    // nothing moved by itself …
    await expect(page.locator(".fpg-fail")).toHaveCount(1);
    // … it moves on the push
    socks.push(detailEvent(introDetail({ failed: { items: [], total: 0 } })));
    await expect(page.locator(".fpg-fail")).toHaveCount(0);
    await expect(page.locator("[data-block=failed]")).toHaveCount(0);

    await reopenFixture(musicDetail(), "music");
    const body: any[] = [];
    await page.route("**/api/processing/music/retry", (r) => { body.push(r.request().postDataJSON()); return r.fulfill({ status: 202, contentType: "application/json", body: "{}" }); });
    await page.locator(".fpg-fail").first().locator(".btn", { hasText: "Retry" }).click();
    await expect.poll(() => body.length).toBe(1);
    expect(body[0]).toEqual({ item: "title-9" });
  });

  test("(fixture) Run anyway takes Run now's place while the feature is holding for a TV, and a feature that is off says so and links Settings", async () => {
    await reopenFixture(introDetail({
      state: "holding", now: null, holdingText: "Living-room TV is playing",
      controls: { canRun: false, runReason: "x", runAnyway: true, runAnywayJobId: "run-1", canEmpty: true, emptyTitle: "Empty?", emptyBody: "b", emptyKeep: "k" },
    }), "segments");
    await expect(page.locator(".fpg-bar .badge")).toHaveText("Holding for a TV");
    await expect(page.locator(".fpg-acts .btn")).toHaveText(["Run anyway", "Empty"]);
    await expect(page.locator(".fpg-hold")).toContainText("Living-room TV is playing");
    const off = introDetail({ state: "off", now: null, controls: { canRun: false, runReason: "Off in Settings — nothing would run.", settingsLink: true }, failed: { items: [], total: 0 }, waiting: { groups: [], total: 0, canCancel: true }, log: { title: "", lines: [] } });
    await json(page, "**/api/processing/segments/detail", off);
    socks.push(detailEvent(off));
    await expect(page.locator(".fpg-bar .badge")).toHaveText("Off");
    await expect(page.locator(".fpg-set")).toHaveAttribute("href", "#/settings?tab=processing");
    await expect(page.locator(".fpg-acts .btn", { hasText: "Run now" })).toHaveClass(/\bdis\b/);
    await expect(page.locator(".fpg-col")).toBeVisible();
  });

  test("(fixture) the page subscribes to its feature when it opens, and a reconnect subscribes and reads the detail again", async () => {
    await reopenFixture(musicDetail(), "music");
    const subscribed = () => socks.sent.filter((m) => m.includes("subscribe_feature_detail") && !m.includes("unsubscribe") && m.includes('"music"')).length;
    await expect.poll(subscribed).toBe(1);
    const reads: string[] = [];
    page.on("request", (r) => { if (r.url().includes("/api/processing/music/detail")) reads.push(r.url()); });
    // the socket drops: the page says so, then opens another, subscribes again and seeds again
    for (const s of socks.sockets) s.close();
    await expect(page.locator(".pf-offline")).toBeVisible({ timeout: 5_000 });
    await expect.poll(subscribed, { timeout: 15_000 }).toBe(2);
    await expect.poll(() => reads.length, { timeout: 15_000 }).toBeGreaterThan(0);
    await expect(page.locator(".pf-offline")).toHaveCount(0);
    page.removeAllListeners("request");
  });

  // ── Acceptance 5: the dock ──────────────────────────────────────────────────────────────────────────────────────

  test("(fixture) the dock names the feature that runs in the scan with its count and item, shows the other as a chip, and each opens its own page", async () => {
    socks.mock = true;
    await json(page, "**/api/processing/activity", activityView());
    await json(page, "**/api/processing/music/detail", musicDetail());
    await json(page, "**/api/processing/segments/detail", introDetail());
    await open("/#/library", ".app-side");
    await expect.poll(() => socks.sockets.length, { timeout: 10_000 }).toBeGreaterThan(0);
    await expect(page.locator("#dock-title")).toHaveText("Music", { timeout: 10_000 });
    socks.push(stepEvent("match_music", 212, 640, "Test Album 212 · Test Artist"));
    await expect(page.locator("#dock-count")).toHaveText("212/640");
    await expect(page.locator("#dock-file")).toHaveText("Test Album 212 · Test Artist");
    await expect(page.locator("#ambient-dock")).toBeVisible();
    const chip = page.locator("#dock-feature-chips [data-feature]");
    await expect(chip).toHaveCount(1);
    await expect(chip).toContainText("Intro & credits");
    await expect(chip).toHaveAttribute("href", "#/activity?feature=segments");
    await expect(page.locator("#dock-activity-link")).toHaveText("open ↗");
    await page.locator("#dock-activity-link").click();
    await expect(page.locator(".fpg-bar h1")).toHaveText("Music", { timeout: 15_000 });
    await page.goBack();
    await expect(page.locator("#ambient-dock")).toBeVisible();
    await page.locator("#dock-feature-chips [data-feature]").click();
    await expect(page.locator(".fpg-bar h1")).toHaveText("Intro & credits", { timeout: 15_000 });
  });

  test("(fixture) before the running part has reported a count, the dock shows the run card's line for it, not a bare bar (DEB-11916, FR-10.4)", async () => {
    socks.mock = true;
    await json(page, "**/api/processing/activity", activityView());
    await open("/#/library", ".app-side");
    await expect.poll(() => socks.sockets.length, { timeout: 10_000 }).toBeGreaterThan(0);
    await expect(page.locator("#dock-title")).toHaveText("Music", { timeout: 10_000 });
    await expect(page.locator("#dock-file")).toHaveText("Running · Match on the music database");
    socks.push(stepEvent("match_music", 1196, 2289, "Test Album 1196 · Test Artist"));
    await expect(page.locator("#dock-count")).toHaveText("1196/2289");
    await expect(page.locator("#dock-file")).toHaveText("Test Album 1196 · Test Artist");
  });

  test("(fixture) with the scan over, the dock follows the feature reading queued work; with nothing running it hides", async () => {
    socks.mock = true;
    const view = activityView({ run: { state: "finished", jobId: "run-1", title: "Scan finished", badge: "Finished", lines: [] } });
    await json(page, "**/api/processing/activity", view);
    await open("/#/library", ".app-side");
    await expect.poll(() => socks.sockets.length, { timeout: 10_000 }).toBeGreaterThan(0);
    await expect(page.locator("#dock-title")).toHaveText("Intro & credits", { timeout: 10_000 });
    await expect(page.locator("#dock-count")).toHaveText("37 waiting");
    await expect(page.locator("#dock-file")).toHaveText("Test Show · Season 2");
    await expect(page.locator("#dock-feature-chips [data-feature]")).toHaveCount(0);
    socks.push(featureEvent(feature("segments", { state: "idle" })));
    await expect(page.locator("#ambient-dock")).toBeHidden();
  });

  test("(fixture) a log line that is one unbroken URL wraps at 1440 px and the log never widens its pane (DEB-11916, FR-9.5)", async () => {
    const url = "https://example.test/" + "a".repeat(300) + " Failed to open config/music-artwork/x.jpg: No such file or directory";
    await reopenFixture(musicDetail({ log: { title: "Log · this run", lines: [{ ts: 1_760_000_000, level: "warn", who: "Covers & pictures", text: url }] } }), "music");
    await expect(page.locator("[data-block=log] .logbox")).toContainText("No such file or directory");
    const w = await page.evaluate(() => ({ s: document.documentElement.scrollWidth, c: document.documentElement.clientWidth,
      box: (document.querySelector("[data-block=log]") as HTMLElement).scrollWidth, boxC: (document.querySelector("[data-block=log]") as HTMLElement).clientWidth }));
    expect(w.s).toBeLessThanOrEqual(w.c);
    expect(w.box).toBeLessThanOrEqual(w.boxC);
  });

  test("(fixture) a failed job whose title has left the library shows Retry disabled with its reason (DEB-11916, FR-6.3)", async () => {
    await reopenFixture(introDetail({ failed: { items: [{ item: "Test Show · S01E03", error: "Media item no longer exists.", canRetry: false, retryReason: "This title is no longer in the library.", jobId: "job-78" }], total: 1 } }), "segments");
    const row = page.locator("[data-block=failed] .fpg-row").first();
    await expect(row.locator(".btn.dis")).toHaveText("Retry");
    await expect(row.locator("[data-fp=retry]")).toHaveCount(0);
  });

  // ── Acceptance 6: 412 px ────────────────────────────────────────────────────────────────────────────────────────

  test("(fixture) at 412 px every page is one stack in the order Now → Parts → Failed → Waiting → Log, every control is at least 44 px tall and nothing scrolls sideways", async ({ browser }) => {
    const ctx = await browser.newContext({ viewport: { width: 412, height: 915 }, hasTouch: true, isMobile: true });
    const phone = await ctx.newPage();
    try {
      await login(phone);
      const mock = new Sockets();
      mock.mock = true;
      await mock.install(phone);
      await json(phone, "**/api/processing/activity", activityView());
      for (const [id, detail] of [["music", musicDetail({ waiting: { groups: [{ key: "g", label: "Next to match", count: 3, countText: "3 albums" }], total: 3, totalText: "3 waiting", canCancel: false } })], ["segments", introDetail()]] as const) {
        await json(phone, `**/api/processing/${id}/detail`, detail);
        await phone.goto(`/#/activity?feature=${id}`);
        await phone.reload();
        await expect(phone.locator(".fpg-bar")).toBeVisible({ timeout: 15_000 });
        const tops = await phone.evaluate(() => ["now", "parts", "failed", "waiting", "log"].map((b) => {
          const el = document.querySelector(`[data-block=${b}]`);
          return el ? [b, Math.round(el.getBoundingClientRect().top + window.scrollY), Math.round(el.getBoundingClientRect().left)] : null;
        }).filter(Boolean));
        const asc = (tops as [string, number, number][]);
        for (let i = 1; i < asc.length; i++) expect(asc[i][1], `${id}: ${asc[i][0]} under ${asc[i - 1][0]}`).toBeGreaterThan(asc[i - 1][1]);
        for (const [, , left] of asc) expect(left, `${id}: one column`).toBe(asc[0][2]);
        const small = await phone.evaluate(() => Array.from(document.querySelectorAll<HTMLElement>(".fpg a, .fpg .btn, .fpg .fpg-eo"))
          .filter((e) => e.getBoundingClientRect().width > 0).map((e) => ({ t: (e.textContent ?? "").trim(), h: e.getBoundingClientRect().height })).filter((x) => x.h < 43.5));
        expect(small, `${id}: controls under 44 px`).toEqual([]);
        const overflow = await phone.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
        expect(overflow, `${id}: sideways scroll`).toBeLessThanOrEqual(0);
      }
    } finally {
      await ctx.close();
    }
  });

  test("(fixture) a 412 px window with a mouse still has 44 px controls on Intro & credits' page (DEB-11916, Acceptance 6)", async ({ browser }) => {
    const ctx = await browser.newContext({ viewport: { width: 412, height: 915 } });
    const narrow = await ctx.newPage();
    try {
      await login(narrow);
      const mock = new Sockets();
      mock.mock = true;
      await mock.install(narrow);
      await json(narrow, "**/api/processing/activity", activityView());
      await json(narrow, "**/api/processing/segments/detail", introDetail());
      await narrow.goto("/#/activity?feature=segments");
      await narrow.reload();
      await expect(narrow.locator(".fpg-bar")).toBeVisible({ timeout: 15_000 });
      const small = await narrow.evaluate(() => Array.from(document.querySelectorAll<HTMLElement>(".fpg a, .fpg .btn, .fpg .fpg-eo"))
        .filter((e) => e.getBoundingClientRect().width > 0).map((e) => ({ t: (e.textContent ?? "").trim(), h: e.getBoundingClientRect().height })).filter((x) => x.h < 43.5));
      expect(small).toEqual([]);
    } finally {
      await ctx.close();
    }
  });

  test("(fixture) at 412 px the doors on Now and on Schedule fit: each at least 44 px tall, nothing scrolls sideways", async ({ browser }) => {
    const ctx = await browser.newContext({ viewport: { width: 412, height: 915 }, hasTouch: true, isMobile: true });
    const phone = await ctx.newPage();
    try {
      await login(phone);
      const mock = new Sockets();
      mock.mock = true;
      await mock.install(phone);
      await json(phone, "**/api/processing/activity", activityView());
      for (const [url, doors] of [["/#/activity", "#act-run .fpg-open, #act-queued .fpg-open"], ["/#/activity?view=schedule", "#act-sched .fpg-open"]] as const) {
        await phone.goto(url);
        await phone.reload();
        await expect(phone.locator(doors).first()).toBeVisible({ timeout: 15_000 });
        const doorBoxes = await phone.locator(doors).evaluateAll((a) => a.map((e) => ({ h: e.getBoundingClientRect().height, right: e.getBoundingClientRect().right })));
        expect(doorBoxes.length).toBeGreaterThan(0);
        for (const d of doorBoxes) { expect(d.h).toBeGreaterThanOrEqual(43.5); expect(d.right).toBeLessThanOrEqual(412); }
        const overflow = await phone.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
        expect(overflow, `${url}: sideways scroll`).toBeLessThanOrEqual(0);
      }
    } finally {
      await ctx.close();
    }
  });

  // ── Acceptance 7: only a page that has a feature open gets its detail ───────────────────────────────────────────

  test("(server) a second admin tab on Now receives no processing_feature_detail, while the page that opened the feature does", async () => {
    const other = await browserRef.newContext();
    const tab = await other.newPage();
    const seen: string[] = [];
    const opened: string[] = [];
    try {
      await login(tab);
      tab.on("websocket", (ws) => ws.on("framereceived", (f) => seen.push(String(f.payload))));
      await tab.goto("/#/activity");
      await tab.reload();
      await expect(tab.locator("#act-queued .lane")).toHaveCount(4, { timeout: 15_000 });
      page.on("websocket", (ws) => ws.on("framereceived", (f) => opened.push(String(f.payload))));
      await open("/#/activity?feature=music", ".fpg-bar");
      await expect.poll(() => opened.some((p) => p.includes("processing_feature_detail")), { timeout: 15_000 }).toBe(true);
      await page.waitForTimeout(3_000);
      expect(seen.filter((p) => p.includes("processing_feature_detail"))).toEqual([]);
    } finally {
      page.removeAllListeners("websocket");
      await other.close();
    }
  });

  // ── Acceptance 8: offline ───────────────────────────────────────────────────────────────────────────────────────

  test("(server) with the socket down every value says how old it is and every control is disabled with Reconnecting…; a reconnect clears it", async () => {
    socks.blocked = true;
    await open("/#/activity?feature=segments", ".fpg-bar");
    await expect(page.locator(".pf-offline")).toBeVisible({ timeout: 15_000 });
    await expect(page.locator(".pf-offline")).toContainText("Reconnecting");
    await expect(page.locator(".fpg-bar .badge")).toContainText("last seen");
    const buttons = page.locator("#act-pfx .btn");
    expect(await buttons.count()).toBeGreaterThan(0);
    for (const b of await buttons.all()) await expect(b).toHaveClass(/\bdis\b/);
    await buttons.first().click({ force: true });
    await expect(page.locator(".pf-why-line").first()).toContainText("Reconnecting…");
    socks.blocked = false;
    await expect(page.locator(".pf-offline")).toHaveCount(0, { timeout: 20_000 });
  });
});
