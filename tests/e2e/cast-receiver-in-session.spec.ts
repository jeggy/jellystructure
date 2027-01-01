import { test, expect, type Page } from "@playwright/test";
import { openReceiver } from "./helpers/cast-receiver";

// DEB-8090 (specs/ravilo/requirements/a-speakers-next-song-keeps-the-phones-card.md, FR-1..FR-9) — a speaker's song change
// stays inside one CAF media session. The REAL ravilo-cast.js bundle runs against helpers/cast-receiver.ts's model of CAF's media
// session and queue (`__castSim*`), and a stub of the server the receiver talks to (nothing of the library is read).
//
// What the model does is what the spec asks CAF to do; it is not a recording of a Chromecast. These tests prove the receiver's
// half — it arms the right next song, takes the change through the LOAD interceptor, keeps the server to one song at a time,
// falls back to a new load, and logs the road. Whether a real CAF keeps its session as modelled is the on-device leg (acceptance 4).
const APP_URL = process.env.APP_URL ?? "http://localhost:9505";
// https: the receiver page's CSP (connect-src) refuses a plain-http origin other than its own.
const STUB = "https://cast-stub.test";

const SONGS = ["A", "B", "C"].map((n) => ({ id: `song-${n}`, title: `Song ${n}`, artist: "Band", album: "Album", duration_ms: 180_000 }));

type Call = { op: "start" | "stop"; id: string };

/** The server the receiver is pointed at: it answers the few calls a song makes and records which songs it was told started and stopped. */
async function stubServer(page: Page): Promise<Call[]> {
  const calls: Call[] = [];
  await page.route(`${STUB}/**`, async (route) => {
    const req = route.request();
    const cors = { "access-control-allow-origin": "*", "access-control-allow-headers": "*", "access-control-allow-methods": "*" };
    if (req.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(req.url()).pathname;
    const body = req.postData() ? JSON.parse(req.postData()!) : {};
    if (path === "/api/tv/music/play") {
      const id = body.item_id ?? body.track_id ?? body.id;
      calls.push({ op: "start", id });
      return route.fulfill({
        status: 200, headers: cors, contentType: "application/json",
        body: JSON.stringify({ jellyfin_base_url: "", access_token: "", item_id: id, container: "mp3", direct_play: true, hls_url: `/stream/${id}.mp3`, expires_at: 9_999_999_999 }),
      });
    }
    if (path === "/api/tv/playback/stop") { calls.push({ op: "stop", id: body.item_id }); return route.fulfill({ status: 200, headers: cors, contentType: "application/json", body: "{}" }); }
    if (path === "/api/tv/cast/redeem" || path === "/api/tv/config") return route.fulfill({ status: 404, headers: cors, body: "" });
    return route.fulfill({ status: 200, headers: cors, contentType: "application/json", body: "{}" });
  });
  return calls;
}

async function openSpeaker(page: Page) {
  await page.addInitScript(() => { localStorage.setItem("ravilo.cast.token", "stub-device-token"); });
  const calls = await stubServer(page);
  await openReceiver(page, APP_URL, { headless: true });
  await page.evaluate(() => (window as any).__castSimOn());
  return calls;
}

const load = (page: Page, extra: Record<string, unknown> = {}, tracks = SONGS) =>
  page.evaluate((d) => (window as any).__castSimLoad(d), {
    server_url: STUB, code: "code-1", item_id: tracks[0].id, title: tracks[0].title, device_name: "E2E Speaker", lang: "en",
    tracks, current_index: 0, queue_id: "q1", ...extra,
  });
const settle = (page: Page) => page.waitForTimeout(150);
const frames = (page: Page) => page.evaluate(() => (window as any).__castSimState().frames as Array<{ session: number; state: string; idleReason: string | null; title: string }>);
const notes = (page: Page) => page.evaluate(() => ((window as any).__castNotes as any[]).map((n) => String(n.text ?? n.note ?? JSON.stringify(n))));
const end = async (page: Page) => { await page.evaluate(() => (window as any).__castSimEnd()); await settle(page); };
const command = (page: Page, cmd: Record<string, unknown>) => page.evaluate((c) => (window as any).__castCommand(c), cmd);

/** The server is never told of two songs at once: every start finds the song before it already stopped. */
function onlyOneAtATime(calls: Call[]) {
  const open = new Set<string>();
  for (const c of calls) {
    if (c.op === "start") { expect([...open], `start ${c.id} while ${[...open]} is open`).toEqual([]); open.add(c.id); } else open.delete(c.id);
  }
}

test.describe("a speaker's song change stays inside one media session (DEB-8090)", () => {
  for (const order of ["finish-first", "finish-last"]) {
    test(`a three-song queue played to its end: one session, no IDLE before the last song, one IDLE/FINISHED after it (${order})`, async ({ page }) => {
      test.setTimeout(60_000);
      const calls = await openSpeaker(page);
      await page.evaluate((o) => (window as any).__castSimOn(o), order);
      await load(page);
      await settle(page);
      await end(page);   // A → B
      await end(page);   // B → C
      const beforeLast = await frames(page);
      expect(new Set(beforeLast.map((f) => f.session)).size, "one mediaSessionId throughout").toBe(1);
      expect(beforeLast.filter((f) => f.state === "IDLE"), "no IDLE between songs").toEqual([]);
      expect(beforeLast.filter((f) => f.state === "PLAYING").map((f) => f.title)).toEqual(["Song A", "Song B", "Song C"]);
      await end(page);   // the queue's end
      const all = await frames(page);
      expect(all.filter((f) => f.state === "IDLE").map((f) => f.idleReason)).toEqual(["FINISHED"]);
      // FR-5 — each change says which road it took; none of these was a new load.
      const said = await notes(page);
      expect(said.filter((n) => n.includes("next: in session")).map((n) => n.replace(/.*next: in session/, "next: in session"))).toEqual([
        "next: in session song-A → song-B", "next: in session song-B → song-C",
      ]);
      expect(said.filter((n) => n.includes("next: new load"))).toEqual([]);
      // FR-3 — the server saw one song at a time: A started, stopped, B started, stopped, C started, stopped.
      onlyOneAtATime(calls);
      // (The queue's end stops its last song twice, as it did before this change: onFinished and musicEnded each stop; the server
      // takes the repeat as it always has, so a run of equal calls is read as one.)
      const said1 = calls.map((c) => `${c.op} ${c.id}`).filter((c, i, a) => c !== a[i - 1]);
      expect(said1).toEqual(["start song-A", "stop song-A", "start song-B", "stop song-B", "start song-C", "stop song-C"]);
    });
  }

  test("a next pressed mid-song, and a previous and a pick, stay in the session too", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await load(page);
    await settle(page);
    // Each step waits for its song to play (FR-7, FR-12 allow the receiver a second or more) instead of a fixed settle.
    await command(page, { type: "next" });   // A → B
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_500 }).toEqual(["Song A", "Song B"]);
    await page.evaluate(() => { (window as any).__castTime = 1; });
    await command(page, { type: "play_at", index: 2 });   // B → C (a pick)
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_500 }).toEqual(["Song A", "Song B", "Song C"]);
    await command(page, { type: "play_at", index: 0 });   // C → A (a pick)
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_500 }).toEqual(["Song A", "Song B", "Song C", "Song A"]);
    const f = await frames(page);
    expect(new Set(f.map((x) => x.session)).size, "one mediaSessionId throughout").toBe(1);
    expect(f.filter((x) => x.state === "IDLE")).toEqual([]);
    expect(f.filter((x) => x.state === "PLAYING").map((x) => x.title)).toEqual(["Song A", "Song B", "Song C", "Song A"]);
    expect((await notes(page)).filter((n) => n.includes("next: new load"))).toEqual([]);
    onlyOneAtATime(calls);
  });

  test("repeat one: the same song again inside the session; changing repeat changes what CAF holds next", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await load(page);
    await settle(page);
    expect((await page.evaluate(() => (window as any).__castSimState().queue as string[])).at(-1), "the next song is armed once the first plays").toBe("ravilo-next:1:song-B");
    await command(page, { type: "repeat", mode: "one" }); await settle(page);
    const queue = await page.evaluate(() => (window as any).__castSimState().queue as string[]);
    expect(queue.at(-1), "repeat one arms the same song").toBe("ravilo-next:0:song-A");
    await end(page); await end(page);
    const f = await frames(page);
    expect(new Set(f.map((x) => x.session)).size).toBe(1);
    expect(f.filter((x) => x.state === "IDLE")).toEqual([]);
    expect(f.filter((x) => x.state === "PLAYING").map((x) => x.title)).toEqual(["Song A", "Song A", "Song A"]);
    onlyOneAtATime(calls);
    await command(page, { type: "repeat", mode: "off" }); await settle(page);
    expect((await page.evaluate(() => (window as any).__castSimState().queue as string[])).at(-1), "off arms the next song").toBe("ravilo-next:1:song-B");
  });

  test("a queue whose next song has not arrived keeps today's road: the song ends, the queue waits, the next loads when it comes", async ({ page }) => {
    test.setTimeout(60_000);
    await openSpeaker(page);
    // Two of three songs are here (queue_total says 3): after the second there is nothing to hand CAF.
    await load(page, { queue_total: 3, queue_start: 0 }, SONGS.slice(0, 2));
    await settle(page);
    await end(page);   // A → B inside the session
    await end(page);   // B ends: the next is not here yet; CAF ends the session
    expect((await frames(page)).filter((f) => f.state === "IDLE" && f.idleReason === "FINISHED")).toHaveLength(1);
    await command(page, { type: "queue_part", queue_id: "q1", offset: 2, tracks: SONGS.slice(2) });
    await settle(page);
    expect((await notes(page)).some((n) => n.includes("next: new load (wait)")), (await notes(page)).join("\n")).toBe(true);
  });

  test("a CAF that does not take the armed item: the song loads as before, once, and every change after it is a new load", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimBroken());
    await load(page);
    await settle(page);
    await end(page);   // A ends; CAF fails on the armed item; the receiver loads B itself
    await page.waitForTimeout(300);
    let f = await frames(page);
    expect(f.filter((x) => x.state === "PLAYING").map((x) => x.title), "B plays after the fallback").toEqual(["Song A", "Song B"]);
    expect(new Set(f.map((x) => x.session)), "the fallback is a new session, as today").toEqual(new Set([1, 2]));
    const said = await notes(page);
    expect(said.some((n) => n.includes("next: new load (error)")), said.join("\n")).toBe(true);
    // From here every change is a new load: nothing is armed, the next end loads C the old way.
    expect(await page.evaluate(() => (window as any).__castSimState().queue)).toHaveLength(1);
    await end(page);
    f = await frames(page);
    await page.waitForTimeout(300);
    f = await frames(page);
    expect(f.filter((x) => x.state === "PLAYING").map((x) => x.title)).toEqual(["Song A", "Song B", "Song C"]);
    expect(new Set(f.map((x) => x.session)), "B → C is a new load too: a session per song").toEqual(new Set([1, 2, 3]));
    expect((await notes(page)).filter((n) => /next: in session \S+ →/.test(n)), "nothing in session after the CAF refused one").toEqual([]);
    onlyOneAtATime(calls);
  });

  test("FR-6, FR-8 — a sender's LOAD leaves CAF a queue, and the log says what the queue holds at the arm and at the end", async ({ page }) => {
    test.setTimeout(60_000);
    await openSpeaker(page);
    await load(page);
    await settle(page);
    const state = await page.evaluate(() => { const q = (window as any).__castSim; return { hasQueue: q.hasQueue, items: q.queue.length }; });
    expect(state, "the sender's LOAD opened a queue of one song, and the arm added the next").toEqual({ hasQueue: true, items: 2 });
    // DEB-9111 (FR-6) — an item handed to CAF carries no itemId (CAF assigns it): the model refuses one that does.
    expect((await page.evaluate(() => (window as any).__castSimState().refusedWithId)), "no item handed to CAF carried an itemId").toBe(0);
    await end(page);
    const said = await notes(page);
    const queueLines = said.filter((n) => n.includes("next: queue items="));
    // DEB-9130 — the arm is not judged in the insert's own tick (CAF applies it later): the arm line says `pending`, and the natural end decides.
    expect(queueLines[0], said.join("\n")).toMatch(/^next: queue items=1 current=\d+ armed=pending held=pending$/);
    expect(queueLines.some((n) => /^next: queue items=2 current=\d+ armed=\d{1,3} held=true \(natural end\)$/.test(n)), queueLines.join("\n")).toBe(true);   // CAF's own small id for the armed song, read back (never a number the receiver made up)
    expect((await page.evaluate(() => (window as any).__castSimState().queueChanges)).length, "CAF sent a QUEUE_CHANGE for the insert").toBeGreaterThan(0);
    // FR-8 — the media session before and after the change, once the new song plays.
    expect(said.filter((n) => n.startsWith("next: mediaSessionId")), said.join("\n")).toContain("next: mediaSessionId before=1 after=1");
  });

  test("FR-9 — a CAF that opens no queue for a sender's LOAD refuses the arm: no 4 s wait, the next song loads at the end, the one after it is back in session", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimIgnoreQueueData());
    await load(page);
    await settle(page);
    const state = await page.evaluate(() => { const q = (window as any).__castSim; return { hasQueue: q.hasQueue, items: q.queue.length }; });
    expect(state, "the model refused insertItems: there was no queue to insert into").toEqual({ hasQueue: false, items: 0 });
    let said = await notes(page);
    expect(said.some((n) => /next: queue items=0 .* held=false/.test(n)), said.join("\n")).toBe(true);
    const t0 = Date.now();
    await end(page);   // A ends IDLE, nothing armed: B loads at once
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 900 }).toEqual(["Song A", "Song B"]);
    expect(Date.now() - t0, "no wait for CAF").toBeLessThan(900);
    said = await notes(page);
    expect(said.some((n) => n.includes("next: new load (error)")), said.join("\n")).toBe(true);
    expect(said.some((n) => n.includes("gave up")), "the road is not switched off by an arm that never reached the queue").toBe(false);
    // B came from the receiver's own local load, which opens a queue: its arm of C took, and C is entered in session.
    await settle(page);
    await end(page);
    const f = await frames(page);
    expect(f.filter((x) => x.state === "PLAYING").map((x) => x.title)).toEqual(["Song A", "Song B", "Song C"]);
    expect(new Set(f.map((x) => x.session)), "B → C is inside B's session").toEqual(new Set([1, 2]));
    expect((await notes(page)).some((n) => n.includes("next: in session song-B → song-C"))).toBe(true);
    onlyOneAtATime(calls);
  });

  test("FR-7 — CAF holds the armed item and never moves to it: the receiver waits 1 s, not 4, then loads the song and stops trying", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimStall());
    await load(page);
    await settle(page);
    const t0 = Date.now();
    await end(page);
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_500 }).toEqual(["Song A", "Song B"]);
    const waited = Date.now() - t0;
    expect(waited, "waited about 1 s").toBeGreaterThan(800);
    expect(waited, "and not 4 s").toBeLessThan(2_500);
    const said = await notes(page);
    expect(said.some((n) => n.includes("next: in session gave up: no LOAD came for the armed song")), said.join("\n")).toBe(true);
    expect(said.some((n) => n.includes("next: new load (error)"))).toBe(true);
    onlyOneAtATime(calls);
  });

  test("DEB-9130 — an insert that lands late is still found: at a natural end and at a jump, one line per change, one session", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimInsertDelay(60));
    await load(page);
    await page.waitForTimeout(20);   // the song is playing and armed, the insert has not landed
    expect(await page.evaluate(() => (window as any).__castSimState().queue as string[]), "the insert is not visible yet").toHaveLength(1);
    await settle(page);
    await end(page);   // A → B at a natural end
    await command(page, { type: "next" });   // B → C at once: its arm's insert lands 60 ms later, the jump waits for it
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_000 }).toEqual(["Song A", "Song B", "Song C"]);
    const f = await frames(page);
    expect(new Set(f.map((x) => x.session)), "one mediaSessionId").toEqual(new Set([1]));
    expect(f.filter((x) => x.state === "IDLE")).toEqual([]);
    const said = await notes(page);
    // FR-5 — exactly one of the two lines per change.
    expect(said.filter((n) => /next: (in session|new load)/.test(n)).map((n) => n.replace(/.*next: /, "next: ")), said.join("\n")).toEqual(["next: in session song-A → song-B", "next: in session song-B → song-C"]);
    expect(said.some((n) => /held=true \(natural end\)/.test(n)), said.join("\n")).toBe(true);
    expect(said.some((n) => /held=true \(jump\)/.test(n)), said.join("\n")).toBe(true);
    onlyOneAtATime(calls);
  });

  test("DEB-9231 — CAF's current item is the armed one already at the natural end: the receiver waits for its LOAD, one session, no new load", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimOn("cur-first"));
    await load(page);
    await settle(page);
    await end(page);   // A → B
    await end(page);   // B → C
    const f = await frames(page);
    expect(new Set(f.map((x) => x.session)), "one mediaSessionId").toEqual(new Set([1]));
    expect(f.filter((x) => x.state === "IDLE")).toEqual([]);
    expect(f.filter((x) => x.state === "PLAYING").map((x) => x.title)).toEqual(["Song A", "Song B", "Song C"]);
    const said = await notes(page);
    expect(said.filter((n) => /next: (in session|new load)/.test(n)).map((n) => n.replace(/.*next: /, "next: ")), said.join("\n")).toEqual(["next: in session song-A → song-B", "next: in session song-B → song-C"]);
    expect(said.some((n) => /is the armed song \(natural end\)/.test(n)), said.join("\n")).toBe(true);
    onlyOneAtATime(calls);
  });

  test("DEB-9231 — a next pressed for the song already armed uses that item: no remove, no second insert, in session", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await load(page);
    await settle(page);
    await page.evaluate(() => { (window as any).__castQueueChanges = []; });
    await command(page, { type: "next" });   // A → B: B is the armed song
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_500 }).toEqual(["Song A", "Song B"]);
    const changes = await page.evaluate(() => (window as any).__castSimState().queueChanges as Array<{ changeType: string; itemIds: number[] }>);
    // The press itself removes nothing and inserts nothing for the song that was armed (the change then arms C).
    expect(changes.filter((c) => c.changeType === "REMOVE"), JSON.stringify(changes)).toEqual([]);
    const f = await frames(page);
    expect(new Set(f.map((x) => x.session)), "one mediaSessionId").toEqual(new Set([1]));
    expect(f.filter((x) => x.state === "PLAYING").map((x) => x.title)).toEqual(["Song A", "Song B"]);
    expect((await notes(page)).filter((n) => n.includes("next: new load") || n.includes("gave up"))).toEqual([]);
    onlyOneAtATime(calls);
  });

  test("DEB-9422 (FR-12) — the receiver's own Next goes out as a local QUEUE_NEXT; a speaker that loses a local QUEUE_UPDATE still stays in session", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimDropLocal("QUEUE_UPDATE"));
    await load(page);
    await settle(page);
    await command(page, { type: "next" });   // A → B, the remote's Next
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_500 }).toEqual(["Song A", "Song B"]);
    const st = await page.evaluate(() => (window as any).__castSimState());
    expect(st.local.map((r: any) => r.type), "one local request, a QUEUE_NEXT").toEqual(["QUEUE_NEXT"]);
    const f = await frames(page);
    expect(new Set(f.map((x) => x.session)), "one mediaSessionId").toEqual(new Set([1]));
    expect(f.filter((x) => x.state === "PLAYING").map((x) => x.title)).toEqual(["Song A", "Song B"]);
    const said = await notes(page);
    expect(said.some((n) => /^next: the jump to item \d+ reached the interceptor \(QUEUE_NEXT\)$/.test(n)), said.join("\n")).toBe(true);
    expect(said.some((n) => /^next: in session song-A → song-B$/.test(n)), said.join("\n")).toBe(true);
    expect(said.filter((n) => n.includes("next: new load") || n.includes("gave up")), said.join("\n")).toEqual([]);
    onlyOneAtATime(calls);
  });

  test("DEB-9422 (FR-12) — a CAF that loses the local QUEUE_NEXT is sent the QUEUE_UPDATE after 350 ms: still one session", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimDropLocal("QUEUE_NEXT"));
    await load(page);
    await settle(page);
    await command(page, { type: "next" });
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_500 }).toEqual(["Song A", "Song B"]);
    const st = await page.evaluate(() => (window as any).__castSimState());
    expect(st.local.map((r: any) => r.type), "QUEUE_NEXT first, then QUEUE_UPDATE").toEqual(["QUEUE_NEXT", "QUEUE_UPDATE"]);
    expect(new Set((await frames(page)).map((x) => x.session)), "one mediaSessionId").toEqual(new Set([1]));
    const said = await notes(page);
    expect(said.some((n) => /did not reach the interceptor in 350 ms; sent as QUEUE_UPDATE$/.test(n)), said.join("\n")).toBe(true);
    expect(said.some((n) => /^next: the jump to item \d+ reached the interceptor$/.test(n)), said.join("\n")).toBe(true);
    expect(said.filter((n) => n.includes("next: new load") || n.includes("gave up")), said.join("\n")).toEqual([]);
    onlyOneAtATime(calls);
  });

  test("DEB-9449 (FR-13) — a CAF that loses both local requests is moved on by ending the song: still one session, no new load", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => { (window as any).__castSimDropLocal("QUEUE_NEXT", "QUEUE_UPDATE"); (window as any).__castDuration = 200; });
    await load(page);
    await settle(page);
    await command(page, { type: "next" });
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 3_500 }).toEqual(["Song A", "Song B"]);
    const st = await page.evaluate(() => (window as any).__castSimState());
    expect(st.local.map((r: any) => r.type), "QUEUE_NEXT first, then QUEUE_UPDATE").toEqual(["QUEUE_NEXT", "QUEUE_UPDATE"]);
    expect(await page.evaluate(() => (window as any).__castSeeks), "one seek, to the song's duration").toEqual([200]);
    expect(new Set((await frames(page)).map((x) => x.session)), "one mediaSessionId").toEqual(new Set([1]));
    const said = await notes(page);
    expect(said.some((n) => /^next: the jump to item \d+ did not reach the interceptor; the song is ended to move CAF on$/.test(n)), said.join("\n")).toBe(true);
    expect(said.some((n) => /^next: in session song-A → song-B$/.test(n)), said.join("\n")).toBe(true);
    expect(said.filter((n) => n.includes("next: new load") || n.includes("gave up")), said.join("\n")).toEqual([]);
    expect(said.filter((n) => n.startsWith("input: SEEK counted")), "the receiver's own seek is not input").toEqual([]);
    onlyOneAtATime(calls);
  });

  test("DEB-9449 (FR-13, FR-11) — a CAF that carries out nothing: gave up about 1 s after the song's end, saying the interceptor did not see the jump, one new load", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => { (window as any).__castSimDropLocal("QUEUE_NEXT", "QUEUE_UPDATE"); (window as any).__castSimDropSeekEnd(); (window as any).__castDuration = 200; });
    await load(page);
    await settle(page);
    await command(page, { type: "next" });
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 4_500 }).toEqual(["Song A", "Song B"]);
    const said = await notes(page);
    expect(said.some((n) => /^next: in session gave up: CAF did not move to the song asked for \(current=\d+ state=\w+, interceptor did not see the jump\)$/.test(n)), said.join("\n")).toBe(true);
    expect(said.filter((n) => n.includes("next: new load"))).toHaveLength(1);
    onlyOneAtATime(calls);
  });

  test("DEB-9449 (FR-13) — a song with no known duration is not seeked: the receiver gives up after 1 s as before", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimDropLocal("QUEUE_NEXT", "QUEUE_UPDATE"));
    await load(page);
    await settle(page);
    await command(page, { type: "next" });
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_500 }).toEqual(["Song A", "Song B"]);
    expect(await page.evaluate(() => (window as any).__castSeeks ?? [])).toEqual([]);
    const said = await notes(page);
    expect(said.some((n) => /gave up: CAF did not move to the song asked for \(current=\d+ state=\w+, interceptor did not see the jump\)$/.test(n)), said.join("\n")).toBe(true);
    onlyOneAtATime(calls);
  });

  test("DEB-9130 — an arm taken back before its insert landed leaves one armed item, not two", async ({ page }) => {
    test.setTimeout(60_000);
    await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimInsertDelay(60));
    await load(page);
    await page.waitForTimeout(20);
    await command(page, { type: "repeat", mode: "one" });   // re-arms (song A again) while B's insert is still in flight
    await page.waitForTimeout(400);
    const queue = await page.evaluate(() => (window as any).__castSimState().queue as string[]);
    expect(queue.filter((c) => c.startsWith("ravilo-next:")), queue.join(", ")).toEqual(["ravilo-next:0:song-A"]);
  });

  test("DEB-9351 (FR-10) — a sender's QUEUE_NEXT for the armed song is handed back to CAF: one session, no new load, CAF's own reply", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await load(page);
    await settle(page);
    expect(await page.evaluate(() => (window as any).__castIntercept("QUEUE_NEXT", { requestId: 41, senderId: "sender-1" }))).toBe("same");
    await settle(page);
    const st = await page.evaluate(() => (window as any).__castSimState());
    expect(st.cafReplies, "CAF answered the sender").toEqual([41]);
    expect(st.statusReplies, "the receiver answered nobody").toEqual([]);
    expect(st.local, "no local QUEUE_UPDATE of its own").toEqual([]);
    const f = await frames(page);
    expect(new Set(f.map((x) => x.session)), "one mediaSessionId").toEqual(new Set([1]));
    expect(f.filter((x) => x.state === "PLAYING").map((x) => x.title)).toEqual(["Song A", "Song B"]);
    const said = await notes(page);
    expect(said.some((n) => /^next: sender next to \d+ handed to CAF$/.test(n)), said.join("\n")).toBe(true);
    expect(said.filter((n) => n.includes("next: new load") || n.includes("gave up")), said.join("\n")).toEqual([]);
    onlyOneAtATime(calls);
  });

  test("DEB-9351 (FR-10, FR-11) — a QUEUE_NEXT CAF does not carry out: gave up after 1 s naming CAF's state, one new load, the sender answered", async ({ page }) => {
    test.setTimeout(60_000);
    const calls = await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimStall());
    await load(page);
    await settle(page);
    const t0 = Date.now();
    expect(await page.evaluate(() => (window as any).__castIntercept("QUEUE_NEXT", { requestId: 42, senderId: "sender-1" }))).toBe("same");
    await expect.poll(async () => (await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title), { timeout: 2_500 }).toEqual(["Song A", "Song B"]);
    expect(Date.now() - t0, "about 1 s").toBeGreaterThan(800);
    const said = await notes(page);
    expect(said.some((n) => /^next: in session gave up: CAF did not move to the song asked for \(current=\d+ state=\w+\)$/.test(n)), said.join("\n")).toBe(true);
    expect(said.filter((n) => n.includes("next: new load"))).toHaveLength(1);
    expect((await page.evaluate(() => (window as any).__castSimState().statusReplies)).map((r: any) => r.requestId), "the sender got a reply").toEqual([42]);
    onlyOneAtATime(calls);
  });

  test("DEB-9130 — a sender's QUEUE_NEXT with nothing armed the receiver can hand to CAF is the receiver's own jump, and gets its reply", async ({ page }) => {
    test.setTimeout(60_000);
    await openSpeaker(page);
    await load(page, { repeat: "one" });   // repeat one: Next from a viewer goes to the next song, the armed item is the song again
    await settle(page);
    expect(await page.evaluate(() => (window as any).__castIntercept("QUEUE_NEXT", { requestId: 43, senderId: "sender-1" }))).toBeNull();
    await settle(page);
    expect((await page.evaluate(() => (window as any).__castSimState().statusReplies)).map((r: any) => r.requestId)).toEqual([43]);
    expect((await frames(page)).filter((x) => x.state === "PLAYING").map((x) => x.title)).toEqual(["Song A", "Song B"]);
  });

  test("a sender's LOAD still replaces the session, and says so", async ({ page }) => {
    test.setTimeout(60_000);
    await openSpeaker(page);
    await load(page);
    await settle(page);
    await load(page, { code: "code-2", queue_id: "q2" });
    await settle(page);
    expect(new Set((await frames(page)).map((f) => f.session))).toEqual(new Set([1, 2]));
    expect((await notes(page)).some((n) => n.includes("next: new load (sender load)"))).toBe(true);
  });
  // DEB-9371 (FR-286-3) — a phone's card read "Ravilo / <speaker>" with no song, artist or cover; the receiver reads what CAF holds.
  test("DEB-9371 — CAF's media information carries the song's title, artist and cover: the receiver says so and sets nothing again", async ({ page }) => {
    test.setTimeout(60_000);
    await openSpeaker(page);
    await load(page, { tracks: SONGS.map((t) => ({ ...t, cover_url: `/api/tv/image/${t.id}` })) });
    await settle(page);
    const said = await notes(page);
    expect(said.filter((n) => n.startsWith("card: CAF holds the song's title and 1 cover(s)")), said.join("\n")).toHaveLength(1);
    expect((await page.evaluate(() => (window as any).__castSimState().setInfo))).toEqual([]);
  });

  test("DEB-9371 — CAF's media information carries no metadata: the receiver sets the song's again, broadcast, once per song", async ({ page }) => {
    test.setTimeout(60_000);
    await openSpeaker(page);
    await page.evaluate(() => (window as any).__castSimDropMetadata());
    await load(page, { tracks: SONGS.map((t) => ({ ...t, cover_url: `/api/tv/image/${t.id}` })) });
    await settle(page);
    const state = await page.evaluate(() => (window as any).__castSimState());
    expect(state.setInfo).toEqual([{ title: "Song A", images: 1, broadcast: true }]);
    expect((await notes(page)).some((n) => n.startsWith("card: CAF holds title=none images=0 for song-A"))).toBe(true);
  });
});
