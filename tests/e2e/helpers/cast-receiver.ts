import { expect, type Page } from "@playwright/test";

// R297 / R299 — a fake `cast.framework` (the Google Cast Application Framework, CAF) in front of the
// REAL ravilo-cast.js bundle, the way helpers/screen-cast.ts fakes Samsung's `webapis.avplay` for the
// Tizen receiver. Everything the receiver does with the SDK is recorded on window.__cast*; nothing is
// rendered or fetched. The one thing CI cannot have is a Chromecast: the SDK's own player. Everything
// else — enrolment, negotiation with the real backend, the capability probe, the message the phone
// gets — is the shipped receiver code.
//
// What the fake answers is what a Sony BRAVIA's built-in Chromecast answered on 2026-09-24 through
// its DevTools: `canDisplayType('audio/mp4','ac-3'|'ec-3')` false, everything else true. That answer
// is what R297 exists for.
export function fakeCafInitScript() {
  const w = window as any;
  w.__castSent = [];            // messages the receiver sent to the phone (sendCustomMessage)
  w.__castNotes = [];           // what it said on its log channel (289)
  w.__castCanDisplay = [];      // every canDisplayType(mime, codec) probe
  w.__castState = "IDLE";       // what getPlayerState() answers; a test flips it
  w.__castLoads = [];           // playerManager.load(request) calls
  w.__castTime = 0;             // what getCurrentTimeSec() answers (DEB-4994): the player's clock, in seconds
  w.__castActive = [];          // what the text-track manager's getActiveIds() answers: [] unless a test is the platform's caption control
  w.__castSetActive = [];       // every setActiveByIds(ids) the receiver asked CAF for
  w.__castDuration = 0;         // what getDurationSec() answers (DEB-5843): the item's length, in seconds
  w.__castPlayerCalls = [];     // DEB-5843 — every pause() / play() the receiver itself asked CAF for
  const interceptors: Record<string, (req: any) => any> = {};
  const listeners: Record<string, Array<(ev: any) => void>> = {};
  const noop = () => {};
  // DEB-8090 — an opt-in model of CAF's media session and queue, for the receiver's song changes. It models what the spec
  // (a-speakers-next-song-keeps-the-phones-card.md) asks CAF to do, NOT what a Chromecast has been seen to do: a LOAD opens a
  // new media session (new id, a queue of one item); the item that follows in the queue is entered by CAF itself at the item's
  // end or on a QUEUE_UPDATE jump, as the same media session, through the LOAD interceptor, with no IDLE in between; IDLE
  // (FINISHED) goes out only when the queue has no item left. `frames` is what every sender's MEDIA_STATUS would carry.
  // DEB-8090 (FR-9) — and the case that failed on the Gæsteværelse speaker: a SENDER's LOAD opens a queue only when the receiver's
  // interceptor hands CAF `queueData` (a local PlayerManager#load opens one of its own); with none, `insertItems` has nothing to
  // insert into and refuses, and the item ends IDLE with no next. `ignoreQueueData` models a CAF that does not take the receiver's
  // `queueData` either; `stall` one that holds the armed item and never moves to it.
  // DEB-9111 — and the case the second device leg showed: CAF assigns an item's id itself, so an item handed to `insertItems` or
  // in `queueData` must carry none; one that does is refused (INVALID_PARAMS), and the queue stays as it was. The ids the model
  // assigns start at 1, which is not a number the receiver can guess.
  // Whether a real CAF does exactly this is the on-device leg (spec acceptance 4).
  const sim: any = w.__castSim = { on: false, session: 0, nextItemId: 1, queue: [] as any[], hasQueue: false, ignoreQueueData: false, stall: false, cur: null as any, frames: [] as any[], order: "finish-first", local: [] as any[], title: "", contentId: "" };
  const fire = (type: string, ev: any = {}) => { for (const fn of listeners[type] ?? []) fn(ev); };
  const frame = (state: string, idleReason: string | null = null) => {
    sim.frames.push({ session: sim.session, state, idleReason, title: sim.title, contentId: sim.contentId });
    fire("MEDIA_STATUS", { mediaStatus: { mediaSessionId: sim.session, playerState: state, currentItemId: sim.cur } });
  };
  const settle = () => new Promise((r) => setTimeout(r, 30));
  async function enter(item: any, req: any, newSession: boolean, opened?: (r: any) => void) {
    const r = await Promise.resolve(interceptors.LOAD(req));
    if (!r) { w.__castState = "IDLE"; frame("IDLE", "ERROR"); return false; }
    opened?.(r);
    sim.cur = item.itemId;
    sim.title = r.media?.metadata?.title ?? "";
    sim.contentId = r.media?.contentId ?? "";
    w.__castState = "BUFFERING"; frame("BUFFERING"); fire("BUFFERING");
    await settle();
    w.__castState = "PLAYING"; frame("PLAYING"); fire("PLAYING"); fire("TIME_UPDATE", { currentMediaTime: 1 });
    return true;
  }
  async function advance(item: any, finish: any) {
    // A CAF that moves to the item without asking the LOAD interceptor (the placeholder is what it tries to play): it fails, as
    // an unplayable URL does — ERROR with the player idle, then MEDIA_FINISHED(ERROR).
    if (sim.broken) {
      if (sim.order === "finish-first" || sim.order === "cur-first") fire("MEDIA_FINISHED", finish);
      w.__castState = "IDLE";
      fire("ERROR", { detailedErrorCode: 301, reason: "LOAD_FAILED", error: null });
      fire("MEDIA_FINISHED", { endedReason: "ERROR" });
      return;
    }
    const req = { type: "LOAD", media: { ...item.media }, customData: item.media.customData };
    // DEB-9231 — "cur-first", the order the Gæsteværelse speaker showed: CAF's current item is the next one already when MEDIA_FINISHED
    // reaches the receiver, and the LOAD for it follows (the same tick, or just after).
    if (sim.order === "cur-first") sim.cur = item.itemId;
    if (sim.order === "finish-first" || sim.order === "cur-first") fire("MEDIA_FINISHED", finish);
    await enter(item, req, false);
    if (sim.order === "finish-last") fire("MEDIA_FINISHED", finish);
  }
  const pm = {
    setMessageInterceptor(type: string, fn: (req: any) => any) { interceptors[type] = fn; },
    addEventListener(type: string, fn: (ev: any) => void) { (listeners[type] ??= []).push(fn); },
    getPlayerState() { return w.__castState; },
    // DEB-9371 — with the model on, the media CAF holds for the playing item; `dropMetadata` models a CAF whose status carries none.
    getMediaInformation() {
      if (!sim.on) return null;
      const cur = sim.queue.find((i: any) => i.itemId === sim.cur);
      if (!cur) return null;
      return sim.dropMetadata ? (sim.held ??= { ...cur.media, metadata: undefined }) : cur.media;
    },
    setMediaInformation(info: any, broadcast?: boolean) { (sim.setInfo ??= []).push({ title: info?.metadata?.title ?? null, images: info?.metadata?.images?.length ?? 0, broadcast: !!broadcast }); sim.held = info; },
    getStats() { return {}; },
    getTextTracksManager() { return { getActiveIds: () => w.__castActive, setActiveByIds: (ids: number[]) => { w.__castSetActive.push(Array.from(ids)); }, getTracks: () => [] }; },
    getCurrentTimeSec() { return w.__castTime; },
    getDurationSec() { return w.__castDuration; },
    pause() { w.__castPlayerCalls.push("pause"); w.__castState = "PAUSED"; if (w.__castEchoPause) interceptors.PAUSE?.({ type: "PAUSE" }); },
    play() { w.__castPlayerCalls.push("play"); w.__castState = "PLAYING"; },
    // DEB-9449 — a seek to the item's end is a natural end: CAF finishes the item and enters the next itself (`dropSeekEnd` models a CAF that does not).
    seek(sec: number) {
      (w.__castSeeks ??= []).push(sec);
      if (!sim.on || sim.stall || sim.dropSeekEnd || !(w.__castDuration > 0) || sec < w.__castDuration) return;
      const at = sim.queue.findIndex((i: any) => i.itemId === sim.cur);
      const next = sim.hasQueue ? sim.queue[at + 1] : null;
      if (next) void advance(next, { endedReason: "END_OF_STREAM" });
    },
    setTextTrackStyle: noop,
    load(req: any) {
      w.__castLoads.push(req);
      if (!sim.on) return;
      sim.session++;
      const item = { itemId: sim.nextItemId++, media: req.media };
      sim.queue = [item];
      sim.hasQueue = true;   // a local load opens a default queue
      return enter(item, req, true);
    },
    getQueueManager() {
      return {
        // No queue (a sender's LOAD the receiver gave no queueData for): the framework has nothing to insert into.
        insertItems(items: any[]) {
          if (!sim.hasQueue) return false;
          if (items.some((it: any) => it.itemId != null)) { sim.refusedWithId = (sim.refusedWithId ?? 0) + 1; return false; }   // INVALID_PARAMS
          // DEB-9130 (FR-9) — CAF applies an insert on its own time: `getItems()` in the same tick does not show it, and a QUEUE_CHANGE
          // (INSERT, the new ids) follows a few tens of ms later (QA on DEB-9112 saw 20–40 ms on a Chromecast with Google TV).
          const added = items.map((it: any) => it.media);
          setTimeout(() => {
            const ids = added.map((media: any) => { const itemId = sim.nextItemId++; sim.queue.push({ itemId, media }); return itemId; });
            (w.__castQueueChanges ??= []).push({ changeType: "INSERT", itemIds: ids });
            fire("QUEUE_CHANGE", { changeType: "INSERT", itemIds: ids });
          }, sim.insertDelayMs ?? 20);
          return true;
        },
        getCurrentItem() { return sim.queue.find((i: any) => i.itemId === sim.cur) ?? null; },
        removeItems(ids: number[]) {
          sim.queue = sim.queue.filter((i: any) => !ids.includes(i.itemId));
          (w.__castQueueChanges ??= []).push({ changeType: "REMOVE", itemIds: ids });
          return true;
        },
        getItems() { return sim.queue; },
      };
    },
    sendLocalMediaRequest(req: any) {
      sim.local.push(req);
      if (!sim.on) return;
      // DEB-9422 — the Gæsteværelse speaker never delivered the receiver's own local QUEUE_UPDATE to its interceptor, and CAF did
      // not act on it: `dropLocal` names the request types such a model loses (`QUEUE_UPDATE`, or `QUEUE_NEXT` for the other way round).
      if (sim.dropLocal?.includes(req.type)) return;
      const r = interceptors[req.type]?.(req);
      if (r == null || sim.stall) return;
      const at = sim.queue.findIndex((i: any) => i.itemId === sim.cur);
      const target = req.type === "QUEUE_NEXT" ? sim.queue[at + 1] : sim.queue.find((i: any) => i.itemId === req.currentItemId);
      if (target) return advance(target, { endedReason: "SKIPPED" });
    },
    stop() { w.__castState = "IDLE"; },
    // DEB-9130 — CAF's reply to a sender's request: a media status carrying the request's id.
    sendStatus(senderId: string, requestId: number, includeMedia?: boolean) { (w.__castStatusReplies ??= []).push({ senderId, requestId, includeMedia }); },
  };
  const ctx = {
    getPlayerManager() { return pm; },
    canDisplayType(mime: string, codec: string) {
      w.__castCanDisplay.push([mime, codec]);
      return !(/ac-3|ec-3/.test(codec));
    },
    addEventListener: noop,
    // 289 — the receiver's log channel (…ravilo.log) is kept apart: notes are text, never what a phone's state is built from.
    // DEB-8497 — the sync namespace has a listener of its own (the sound-for-a-TV mode); it must not take the Ravilo channel's place.
    addCustomMessageListener(ns: string, cb: (ev: any) => void) {
      if (/\.sync$/.test(ns)) w.__castSyncCommand = (data: any) => cb({ data });
      else if (!/\.log$/.test(ns)) w.__castCommand = (data: any) => cb({ data });
    },
    sendCustomMessage(ns: string, _sender: unknown, msg: any) { (/\.log$/.test(ns) ? w.__castNotes : w.__castSent).push(msg); },
    getDeviceCapabilities() { return { display_supported: !w.__castHeadless }; },
    start(opts: any) { w.__castStarted = opts; },
  };
  function ctor(this: any) { return this; }
  w.cast = {
    framework: {
      CastReceiverContext: { getInstance: () => ctx },
      messages: {
        MessageType: { LOAD: "LOAD", EDIT_TRACKS_INFO: "EDIT_TRACKS_INFO", PLAY: "PLAY", PAUSE: "PAUSE", SEEK: "SEEK", QUEUE_UPDATE: "QUEUE_UPDATE", QUEUE_NEXT: "QUEUE_NEXT", QUEUE_PREV: "QUEUE_PREV", PRELOAD: "PRELOAD" },
        StreamType: { BUFFERED: "BUFFERED" },
        TrackType: { TEXT: "TEXT" },
        TextTrackType: { SUBTITLES: "SUBTITLES", FORCED: "FORCED" },
        HlsSegmentFormat: { FMP4: "FMP4" },
        HlsVideoSegmentFormat: { FMP4: "FMP4" },
        Track: ctor, TextTrackStyle: ctor, GenericMediaMetadata: ctor, MediaInformation: ctor, LoadRequestData: ctor,
        MusicTrackMediaMetadata: ctor, MovieMediaMetadata: ctor, TvShowMediaMetadata: ctor, QueueItem: ctor,
      },
      events: {
        EventType: { TIME_UPDATE: "TIME_UPDATE", PLAYING: "PLAYING", PAUSE: "PAUSE", BUFFERING: "BUFFERING", MEDIA_FINISHED: "MEDIA_FINISHED", MEDIA_STATUS: "MEDIA_STATUS", ERROR: "ERROR", SEEKED: "SEEKED" },
        EndedReason: { END_OF_STREAM: "END_OF_STREAM", ERROR: "ERROR", STOPPED: "STOPPED", INTERRUPTED: "INTERRUPTED" },
      },
      system: { EventType: { SHUTDOWN: "SHUTDOWN" } },
    },
  };
  // Test entry points. A LOAD goes through the receiver's own interceptor, exactly as CAF would route
  // a sender's load request; the interceptor answers a Promise (Receiver.kt's GlobalScope.promise).
  w.__castLoad = (customData: any) =>
    Promise.resolve(interceptors.LOAD({ media: { customData }, customData }))
      .then((r: any) => (r ? { contentId: r.media?.contentId ?? null, contentType: r.media?.contentType ?? null, autoplay: r.autoplay, metadata: r.media?.metadata ? JSON.parse(JSON.stringify(r.media.metadata)) : null } : null));
  // DEB-8090 — the model's entry points. A sender's LOAD; the playing item reaching its end (CAF enters the queue's next item
  // itself, or goes IDLE/FINISHED when there is none); the frames a sender would have read.
  w.__castSimOn = (order = "finish-first") => { sim.on = true; sim.order = order; };
  w.__castSimBroken = () => { sim.broken = true; };
  // A sender's LOAD (the Mac, the phone, Play on…): CAF opens a queue only from the `queueData` the interceptor hands back.
  w.__castSimLoad = (customData: any) => {
    const req = { type: "LOAD", media: { customData }, customData };
    w.__castLoads.push(req);
    sim.session++;
    const item: any = { itemId: sim.nextItemId++, media: req.media };
    return enter(item, req, true, (r: any) => {
      const qi = sim.ignoreQueueData ? null : r.queueData?.items;
      if (qi?.some((i: any) => i.itemId != null)) { sim.refusedWithId = (sim.refusedWithId ?? 0) + 1; sim.queue = []; sim.hasQueue = false; }   // INVALID_PARAMS: no queue opens
      else if (qi?.length) {
        sim.queue = qi.map((i: any) => ({ itemId: sim.nextItemId++, media: i.media }));
        item.itemId = sim.queue[0].itemId;
        sim.hasQueue = true;
      } else { sim.queue = []; sim.hasQueue = false; }
    });
  };
  w.__castSimIgnoreQueueData = () => { sim.ignoreQueueData = true; };
  w.__castSimStall = () => { sim.stall = true; };
  w.__castSimDropLocal = (...types: string[]) => { sim.dropLocal = types; };
  w.__castSimDropSeekEnd = () => { sim.dropSeekEnd = true; };
  w.__castSimDropMetadata = () => { sim.dropMetadata = true; };
  w.__castSimInsertDelay = (ms: number) => { sim.insertDelayMs = ms; };
  w.__castSimEnd = async () => {
    const at = sim.queue.findIndex((i: any) => i.itemId === sim.cur);
    const next = sim.hasQueue ? sim.queue[at + 1] : null;
    if (next && sim.stall) { w.__castState = "IDLE"; fire("MEDIA_FINISHED", { endedReason: "END_OF_STREAM" }); return; }   // holds the item, never moves to it
    if (next) { await advance(next, { endedReason: "END_OF_STREAM" }); return; }
    w.__castState = "IDLE"; frame("IDLE", "FINISHED"); fire("MEDIA_FINISHED", { endedReason: "END_OF_STREAM" });
  };
  w.__castSimState = () => ({ setInfo: sim.setInfo ?? [], refusedWithId: sim.refusedWithId ?? 0, frames: sim.frames, queue: sim.queue.map((i: any) => i.media?.contentId), local: sim.local, queueChanges: w.__castQueueChanges ?? [], statusReplies: w.__castStatusReplies ?? [], cafReplies: w.__castCafReplies ?? [] });
  w.__castFire = (type: string, ev: any) => { for (const fn of listeners[type] ?? []) fn(ev); return (listeners[type] ?? []).length; };
  // DEB-4994 — a phone's or a Mac's EDIT_TRACKS_INFO, through the receiver's interceptor as CAF routes it. Answers what
  // the interceptor hands back to CAF (the request itself, unchanged) or null.
  w.__castEdit = (req: any) => { const r = interceptors.EDIT_TRACKS_INFO(req); return r === req ? "same" : r ? "other" : null; };
  // DEB-5843 — a PLAY / PAUSE / SEEK a sender or the TV's remote hands the receiver; answers what the interceptor hands back
  // to CAF: the request itself (go on), or null (the receiver took it).
  w.__castIntercept = (type: string, req: any = {}) => {
    const r = interceptors[type]?.({ type, ...req });
    // DEB-9351 — a QUEUE_NEXT handed back to CAF is CAF's to carry out: it enters the item after the current one itself (a LOAD through the
    // interceptor, the same session) and answers the sender; a model that stalls holds the item and never moves.
    if (r != null && type === "QUEUE_NEXT" && sim.on && !sim.stall) {
      const at = sim.queue.findIndex((i: any) => i.itemId === sim.cur);
      const next = sim.queue[at + 1];
      if (next) { (w.__castCafReplies ??= []).push(req.requestId); void advance(next, { endedReason: "SKIPPED" }); }
    }
    return r == null ? null : "same";
  };
  w.__castInterceptors = () => Object.keys(interceptors);
  w.__castHasInterceptor = () => typeof interceptors.LOAD === "function" && typeof interceptors.EDIT_TRACKS_INFO === "function";
}

export async function castSent(page: Page): Promise<any[]> {
  return page.evaluate(() => (window as any).__castSent ?? []);
}

/** Loads the receiver page with the fake in place of Google's SDK script, and waits for the real
 *  bundle to register its LOAD interceptor (Receiver.start() runs on window load). */
export async function openReceiver(page: Page, appUrl: string, opts: { headless?: boolean } = {}) {
  await page.addInitScript(fakeCafInitScript);
  // One receiver for every spec of the suite (the backend takes any `cast-…` id of 10 to 64 characters on enrolment and
  // reuses that device). A receiver that has just ended a play still counts against `max_sessions` for 120 s
  // (PLAYBACK_DEFER_GRACE_MS), so a fresh receiver per spec made the third one wait out the first two's grace.
  await page.addInitScript(() => { localStorage.setItem("ravilo.cast.receiverId", "cast-e2e-receiver"); });
  if (opts.headless) await page.addInitScript(() => { (window as any).__castHeadless = true; });   // a speaker: no display
  await page.route("https://www.gstatic.com/**", (route) => route.fulfill({ status: 200, contentType: "application/javascript", body: "/* CAF stubbed by the e2e suite */" }));
  await page.goto(`${appUrl}/cast/`, { waitUntil: "load", timeout: 15_000 });
  await expect.poll(() => page.evaluate(() => (window as any).__castHasInterceptor?.() === true), { timeout: 10_000 }).toBe(true);
}
