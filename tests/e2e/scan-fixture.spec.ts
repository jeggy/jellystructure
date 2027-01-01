import { test, expect, Page, Browser } from "@playwright/test";
import { execSync } from "child_process";
import * as path from "path";

/**
 * End-to-end fixture repair suite — runs serially so each test can rely on
 * server-side state (media.json) written by previous tests.
 *
 * Pre-conditions (set up by CI before this suite runs):
 *  - APP_URL points to a running Jellystructure instance
 *  - FIXTURE_DIR contains the output of scripts/build-fixtures.sh
 *  - Sintel: fra is wrong default audio track (must be fixed to eng)
 *  - Big Buck Bunny: 2 untagged audio tracks (→ triage queue)
 *  - Jellystructure config maps the fixture movie dir as a library
 *
 * ⚠ THIS SUITE MUTATES ITS OWN FIXTURES, so it is **not** locally re-runnable without rebuilding
 * them. The "set default ★" step below really does apply the change, and TrackEditor's applyChanges()
 * really does run `mkvpropedit` against the file in /media (mounted `rw`). Once it has run, Sintel's
 * default audio IS eng, the "set default ★" control is a `★ default` BADGE instead of a button, and
 * every later run fails at a locator that can never match again — including Playwright's own retry
 * of a first attempt that got far enough to apply and then timed out for an unrelated reason, which
 * makes a slow machine look like a logic bug.
 *
 * CI never sees this because it builds fixtures fresh and runs once. Locally:
 *     rm -rf /tmp/jellystructure-fixtures && ./scripts/build-fixtures.sh
 * before every run, and reset config-test/ too (the app writes its scanned DB and config there as
 * root — see .gitignore).
 *
 * One shared login (beforeAll/afterAll), not one per test: the app's login-rate-limiter (a few
 * attempts/minute) is shared across the WHOLE Playwright run, not per file -- by the time this
 * suite's 3rd/4th test tried to log in on top of auth.spec.ts's + bazarr-dashboard.spec.ts's own
 * logins, the cumulative count tripped it, confirmed live 2026-08-08 the first time this suite
 * actually ran a full pass. Same fix as bazarr-dashboard.spec.ts.
 */

const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const FIXTURE_DIR = process.env.FIXTURE_DIR ?? "/tmp/jellystructure-fixtures";
const SINTEL_MKV = path.join(FIXTURE_DIR, "movies", "Sintel (2010)", "Sintel (2010).mkv");
const BBB_MKV = path.join(FIXTURE_DIR, "movies", "Big Buck Bunny (2008)", "Big Buck Bunny (2008).mkv");

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  // .first() -- .statgrid and the <h1> both render together once loaded, so the bare OR-selector
  // is a Playwright strict-mode violation (2 elements match). See auth.spec.ts's identical fix.
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

async function waitForScanComplete(page: Page) {
  await expect(page.locator('#dash-scan')).toBeDisabled({ timeout: 10_000 });
  // cast-receiver.spec.ts runs just before this file and leaves a Chromecast session inside the
  // playback tracker's 120 s grace window, and since phase 213 (FR-213-6) a manual run waits for a
  // playing TV too — so this scan could sit "Paused — TV is watching" for exactly as long as the wait
  // below allows, and fail on a slow runner (seen 2026-09-26). Press the product's own override, as an
  // operator would; a run that never defers never shows the button.
  const runAnyway = page.locator('#run-anyway-btn');
  await runAnyway.waitFor({ state: 'visible', timeout: 5_000 }).then(() => runAnyway.click(), () => {});
  await expect(page.locator('#dash-scan')).toBeEnabled({ timeout: 120_000 });
  await expect(page.locator('#dash-scan')).toHaveText('▶ Scan library');
}

function ffprobeDefaultAudio(mkv: string): string {
  const out = execSync(
    `ffprobe -v quiet -print_format json -show_streams "${mkv}"`,
  ).toString();
  const streams = JSON.parse(out).streams as Array<{
    codec_type: string;
    tags?: { language?: string };
    disposition?: { default?: number };
  }>;
  const audio = streams.filter((s) => s.codec_type === "audio");
  const def = audio.find((s) => s.disposition?.default === 1);
  return def?.tags?.language ?? "(none)";
}

function ffprobeAudioLangs(mkv: string): string[] {
  const out = execSync(
    `ffprobe -v quiet -print_format json -show_streams "${mkv}"`,
  ).toString();
  const streams = JSON.parse(out).streams as Array<{
    codec_type: string;
    tags?: { language?: string };
  }>;
  return streams
    .filter((s) => s.codec_type === "audio")
    .map((s) => s.tags?.language ?? "");
}

test.describe.serial("Fixture suite", () => {
  let page: Page;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage();
    await login(page);
  });

  test.afterAll(async () => {
    await page.close();
  });

  test("scan detects Sintel and track order fixes default from fra to eng", async () => {
    // Trigger scan
    await page.click('button:has-text("▶ Scan library"), button:has-text("Scan library")');
    // DEB-1664 (FR-5) — the button opens the Scan dialog; the run starts on *Start scan*.
    await page.click('#scan-dialog-scrim [data-act="start"]');
    await waitForScanComplete(page);

    // Navigate to Library
    await page.goto("/#/library");
    await page.waitForSelector('.poster', { timeout: 30_000 });
    await page.click('text=Sintel');

    await expect(page.locator('h2, .pagebar h2')).toBeVisible({ timeout: 10_000 });

    // Open the Tracks & subtitles tab -- it's a <span data-tab="tracks"> in #detail-tabs, not a
    // <button>, and "Track order" never matched either the old "Tracks & order" or current
    // "Tracks & subtitles" label; this locator was always broken, just never exercised until CI
    // actually started running tests (2026-08-08).
    await page.locator('#detail-tabs span[data-tab="tracks"]').click();
    // Real row attribute is data-trk-i (TrackEditor.kt's per-row wrapper), not data-specifier --
    // another locator that never matched anything until this suite actually started running.
    await expect(page.locator('[data-trk-i]').first()).toBeVisible({ timeout: 10_000 });

    // DEB-11851 (DEB-11736 FR-1) -- the fixture has no subtitles: the Subtitles tab is the one muted line, and
    // neither the explanation's blue strip nor the reorder sentence is drawn; the Audio tab has both back.
    await page.locator('#trk-seg span[data-tk="subs"]').click();
    await expect(page.getByText('No subtitles in this file.')).toBeVisible({ timeout: 5_000 });
    await expect(page.locator('#trk-explain')).toBeHidden();
    await expect(page.locator('#trk-reorder-hint')).toBeHidden();
    await page.locator('#trk-seg span[data-tk="audio"]').click();
    await expect(page.locator('#trk-explain')).toBeVisible();
    await expect(page.locator('#trk-reorder-hint')).toBeVisible();

    // Set eng as default -- the "set default ★" control is a <span data-act="default">, not a
    // <button>, so a `button:has-text(...)` locator could never match it either.
    const engRow = page.locator('[data-trk-i]').filter({ hasText: "eng" }).first();
    await expect(engRow).toBeVisible({ timeout: 5_000 });
    await engRow.locator('[data-act="default"]').click();

    // The unified track editor's shell prefixes every id with "trk" on the movie page
    // (buildUnifiedTrackEditorShell("trk", ...) in MediaDetail.kt) -- #plan-card/#apply-btn never
    // existed under any prefix.
    await expect(page.locator('#trk-pending')).toBeVisible({ timeout: 8_000 });
    await page.click('#trk-apply');
    // applyChanges() (TrackEditor.kt) sets #trk-apply-msg's TEXT to "Changes applied" -- there's no
    // success badge anywhere near the track editor to assert on (.badge.ok already matches the
    // pre-existing "TMDB matched" pagebar badge and the "en" language badge, a strict-mode
    // violation neither of which has anything to do with whether Apply succeeded).
    await expect(page.locator('#trk-apply-msg')).toHaveText('Changes applied', { timeout: 15_000 });

    // ffprobe confirms the write
    expect(ffprobeDefaultAudio(SINTEL_MKV)).toBe("eng");
  });

  // Written against a standalone /#/triage page (.triage-item/.triage-lang-input/.triage-assign-btn)
  // that no longer exists in the app -- Triage was architecturally changed to a floating "Needs
  // attention" dock (see Shell.kt: "there is no Triage page or nav badge any more -- the dock is
  // the surface"), confirmed live 2026-08-08 the first time this suite actually ran (there is no
  // /triage route in Main.kt at all). This needs a real rewrite against the dock's DOM, not a
  // locator swap -- skipping rather than leaving CI red on a premise that's no longer true.
  test.fixme("triage shows BBB untagged tracks and language assignment writes to file", async () => {
    await page.goto("/#/triage");

    // BBB should appear with 2 untagged audio tracks (scan state from test 1)
    const bbbItem = page.locator('.triage-item').filter({ hasText: 'Big Buck Bunny' }).first();
    await expect(bbbItem).toBeVisible({ timeout: 15_000 });
    await expect(bbbItem.locator('.triage-lang-input')).toHaveCount(2, { timeout: 5_000 });

    // Fill language for the first untagged track and assign
    const firstInput = bbbItem.locator('.triage-lang-input').first();
    const firstAssignBtn = bbbItem.locator('.triage-assign-btn').first();
    await firstInput.fill('eng');
    await firstAssignBtn.click();

    // After assignment, the first track is removed from the untagged list — BBB shows 1 remaining
    await expect(bbbItem.locator('.triage-lang-input')).toHaveCount(1, { timeout: 10_000 });

    // ffprobe confirms the language tag was written to the MKV
    const langs = ffprobeAudioLangs(BBB_MKV);
    expect(langs[0]).toBe("eng");
  });

  test("Tears of Steel detail shows Seasons & episodes tab with 3 episode rows", async () => {
    await page.goto("/#/library");
    await page.waitForSelector('.poster', { timeout: 30_000 });

    await page.locator('.ttl', { hasText: 'Tears of Steel' }).first().click();
    await expect(page.locator('h2')).toContainText('Tears of Steel', { timeout: 10_000 });

    // TV shows must have "Seasons & episodes" tab, not the movie "Tracks & order" tab
    const episodesTab = page.locator('[data-tab="episodes"]');
    await expect(episodesTab).toBeVisible({ timeout: 5_000 });
    await expect(page.locator('[data-tab="tracks"]')).toHaveCount(0);

    // Click the episodes tab and verify 3 episode rows appear
    await episodesTab.click();
    await expect(page.locator('.ep-toggle-row')).toHaveCount(3, { timeout: 10_000 });
    await expect(page.locator('.ep-toggle-row').first()).toContainText('S01E01');
    await expect(page.locator('.ep-toggle-row').nth(2)).toContainText('S01E03');
  });

  // Phase 266 (FR-266-5) — the zoom button opens the preview on a logo (a 4:1 card, where the info pills
  // used to cover it and the click saved the logo instead) and on a poster, and saves nothing. Candidates
  // are served in the browser: the TMDB mock has no images route, and adding one would make the scan's
  // artwork step try to download them. Clicking the button's centre by coordinates is the bug's own
  // reproduction — whatever is painted there receives the click.
  test("the artwork zoom button opens the preview on a logo and a poster — and saves nothing", async () => {
    const saves: string[] = [];
    const onRequest = (r: { url(): string }) => { if (r.url().includes('/artwork/candidates/save')) saves.push(r.url()); };
    page.on('request', onRequest);
    const candidates = '**/api/media/*/artwork/candidates?**';
    await page.route(candidates, async (route) => {
      const asset = new URL(route.request().url()).searchParams.get('asset') ?? 'poster';
      const logo = asset === 'clearlogo';
      await route.fulfill({ json: { asset, onDiskExists: false, resolvedLanguage: 'en', candidates: [
        { filePath: `/e2e-${asset}-1.png`, lang: 'en', voteAverage: 5.3, width: logo ? 800 : 1000, height: logo ? 200 : 1500 },
        { filePath: `/e2e-${asset}-2.png`, lang: null, voteAverage: 4.1, width: logo ? 1200 : 2000, height: logo ? 300 : 3000 },
      ] } });
    });
    try {
      await page.goto("/#/library");
      await page.waitForSelector('.poster', { timeout: 30_000 });
      await page.locator('.ttl', { hasText: 'Big Buck Bunny' }).first().click();
      await page.locator('#detail-tabs span[data-tab="artwork"]').click();
      for (const label of ['Clearlogo', 'Poster']) {
        await page.locator('#art-rail .art-rail-row')
          .filter({ has: page.locator('.art-rail-label', { hasText: new RegExp(`^${label}$`) }) }).click();
        const card = page.locator('#art-gallery .art-card[data-lbidx]').first();
        await expect(card).toBeVisible({ timeout: 10_000 });
        await card.hover();
        const box = await card.locator('.art-zoom').boundingBox();
        expect(box, `${label}: the zoom button is laid out`).not.toBeNull();
        await page.mouse.click(box!.x + box!.width / 2, box!.y + box!.height / 2);
        await expect(page.locator('#art-lightbox'), `${label}: the preview opens`).toBeVisible();
        await page.keyboard.press('Escape');
        await expect(page.locator('#art-lightbox')).toHaveCount(0);
      }
      expect(saves, 'a click on the zoom button never saves').toEqual([]);
    } finally {
      page.off('request', onRequest);
      await page.unroute(candidates);
    }
  });

  // DEB-1664 (FR-5, FR-6; was Phase 265 FR-265-2/4/5/8) — Library's *Scan library* opens the Scan dialog drawn from the server's
  // model; an unticked feature is skipped for this run and the run says so by its product name. scan-dialog.spec.ts covers the
  // dialog against a faked start; this one lets the real server run it. File health stands in for the unticked feature.
  test("Library's Scan library opens the Scan dialog, and an unticked feature is skipped", async () => {
    await page.goto("/#/library");
    await expect(page.locator('#scan-btn')).toBeEnabled({ timeout: 30_000 });
    await page.click('#scan-btn');
    const dialog = page.locator('#scan-dialog-scrim');
    await expect(dialog.locator('h2')).toHaveText('Scan library');
    const find = dialog.locator('.sd-two .pick', { hasText: 'Find new & changed' }).first();
    await expect(find.locator('.tick')).toHaveClass(/\block\b/);
    const health = dialog.locator('.sd-two .pick', { hasText: 'File health' }).first();
    await health.locator('.tick').click();
    await expect(health.locator('.tick')).not.toHaveClass(/\bon\b/);
    await dialog.locator('[data-act="start"]').click();
    await expect(dialog).toHaveCount(0);
    // the untick is remembered per part in the browser; leave nothing behind for the next test
    await page.evaluate(() => localStorage.removeItem('js-processing-skip'));

    // The run's descriptor names the skip, and its plan (the "Pipeline starting:" line, which Activity's chips are drawn from)
    // leaves the step out. Both are read from the run's own log lines: on a fixture library every item is inside the
    // freshness window, so the run is over in a few milliseconds and /api/scan/status is idle before a poll can catch it.
    let runId = '';
    await expect.poll(async () => {
      const log = await (await page.request.get('/api/activity/log?category=scan&pageSize=500')).json();
      const start = (log.entries as Array<{ message: string; runId?: string }>)
        .filter(e => e.message.includes('skipped: File health')).pop();
      runId = start?.runId ?? '';
      return runId;
    }, { timeout: 30_000 }).not.toBe('');
    let plan = '';
    await expect.poll(async () => {
      const log = await (await page.request.get(`/api/activity/log?run=${encodeURIComponent(runId)}&pageSize=500`)).json();
      plan = (log.entries as Array<{ message: string }>).find(e => e.message.startsWith('Pipeline starting:'))?.message ?? '';
      return plan;
    }, { timeout: 30_000 }).not.toBe('');
    expect(plan).toContain('scan_files');
    expect(plan).not.toContain('verify_files');

    // Let it finish before the next test; a cast session left by an earlier spec may defer it (see
    // waitForScanComplete), so press the product's own override the way an operator would.
    await expect.poll(async () => {
      const st = await (await page.request.get('/api/scan/status')).json();
      if (st.running && st.deferred && st.jobId) await page.request.post(`/api/pipeline/${st.jobId}/run-anyway`);
      return st.running;
    }, { timeout: 180_000, intervals: [2_000] }).toBe(false);
  });

  // Written assuming any language mix disables NFO writes and shows specific badge text
  // ("language mix — writes blocked", "Language Mix Detected") that doesn't exist in the current
  // app: MediaDetail.kt only disables NFO writes when languageMix AND there's no resolved majority
  // language (nfoDisabled = languageMix && resolvedLanguage.isNullOrBlank()); the real overview
  // badge just reads "Mixed"/"Uniform". Babel Fish's own fixture has a clear majority (2 of 3
  // episodes eng), so the scanner resolves a majority language and NFO writes stay enabled --
  // confirmed live 2026-08-08 via the scan log ("using majority language for NFO"), the first time
  // this suite actually ran this test. Needs either different fixture data (a genuine no-majority
  // 3-way split) or a rewrite matching current text/logic, not a locator swap.
  test.fixme("Babel Fish mixed-language series shows language mix badge and no NFO button", async () => {
    await page.goto("/#/library");
    await page.waitForSelector('.poster', { timeout: 30_000 });

    await page.locator('.ttl', { hasText: 'Babel Fish' }).first().click();
    await expect(page.locator('h2')).toContainText('Babel Fish', { timeout: 10_000 });

    // Language mix badge visible in the page header (issueBadge area)
    await expect(page.locator('.badge.warn', { hasText: 'language mix — writes blocked' })).toBeVisible({ timeout: 5_000 });

    // "Language Mix Detected" card visible in the overview tab
    await expect(page.locator('.badge.warn', { hasText: 'Language Mix Detected' })).toBeVisible();

    // Save → NFO button must be disabled because languageMix blocks writes
    await expect(page.locator('#write-nfo-btn')).toBeDisabled();
  });
});
