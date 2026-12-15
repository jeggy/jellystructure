// DEB-8547 (DEB-4541, FR-7) — "which Shaka filter removes the lower rungs on a TS master?", measured in a desktop Chromium.
//
// QA on a real Chromecast (DEB-7942) saw Shaka hand the ABR manager 4 rungs and then keep only the start rung. This loads a TS
// master shaped like `encoderMaster` (the start rung first, video-only TS rungs, one audio group) into a real Shaka, with an
// `abrFactory` that records every `setVariants` list with the per-stream fields `AdaptationSet.canTransitionBetween_` compares
// (mimeType, codecs), so the cause is read, not guessed. Three runs are printed: Shaka's defaults (desktop Chromium has MSE
// `changeType`, so it picks the SMOOTH codec strategy and keeps the ladder), RELOAD (what a Chromecast uses: the ladder is cut
// to the start rung), and RELOAD with ReceiverAbr.kt's own CRITERIA wrapper installed (the fix: the ladder is kept), run against a `shaka` namespace without
// AdaptationSet/MimeUtils, as CAF's Shaka 4.15.56 has it (DEB-8768). Run it against the unpacked 4.15.56 package (`npm pack shaka-player@4.15.56`).
//
// The fixture is synthetic (H.264 video-only + AAC, `.ts` segments, the same segments behind every rung): the question is the
// master's shape and what Shaka does with it, not the codecs.
//
// Prerequisites: ffmpeg on PATH; a directory whose node_modules holds @playwright/test; and an unpacked shaka-player package.
//
//   node scripts/receiver/ts-ladder-measure.mjs <work-dir> <node_modules-owner-dir> <unpacked shaka-player dir>
//
// e.g. `node scripts/receiver/ts-ladder-measure.mjs /tmp/deb8547 tests /tmp/shaka/package`. Prints one line per setVariants call.
// Exits 1 when the fixed run does not keep every rung.

import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { createRequire } from 'node:module';

const WORK = path.resolve(process.argv[2] || 'build/deb8547');
const DEPS = path.resolve(process.argv[3] || 'tests');
const SHAKA_DIR = path.resolve(process.argv[4] || path.join(DEPS, 'node_modules/shaka-player'));
const require = createRequire(path.join(DEPS, 'package.json'));
const { chromium } = require('@playwright/test');
const SHAKA = path.join(SHAKA_DIR, 'dist/shaka-player.compiled.debug.js');

const ABR_KT = path.join(path.dirname(new URL(import.meta.url).pathname), '../../ravilo-cast/src/jsMain/kotlin/dev/jellystructure/ravilo/cast/ReceiverAbr.kt');
const CRITERIA = fs.readFileSync(ABR_KT, 'utf8').split('private const val CRITERIA = """')[1].split('"""')[0];
const HLS = path.join(WORK, 'hls');
const ff = (args) => execFileSync('ffmpeg', ['-nostdin', '-loglevel', 'error', '-y', ...args], { stdio: ['ignore', 'inherit', 'inherit'] });
if (!fs.existsSync(path.join(HLS, 'v/main.m3u8'))) {
  for (const d of ['v', 'a']) fs.mkdirSync(path.join(HLS, d), { recursive: true });
  const hls = (dir) => ['-f', 'hls', '-hls_time', '2', '-hls_playlist_type', 'vod', '-hls_segment_filename', path.join(HLS, dir, '%d.ts'), path.join(HLS, dir, 'main.m3u8')];
  ff(['-f', 'lavfi', '-i', 'testsrc2=size=320x240:rate=24', '-t', '12', '-c:v', 'libx264', '-profile:v', 'high', '-level', '4.0', '-pix_fmt', 'yuv420p', '-g', '48', '-an', ...hls('v')]);
  ff(['-f', 'lavfi', '-i', 'sine=frequency=440:sample_rate=48000', '-t', '12', '-c:a', 'aac', '-ac', '2', '-b:a', '128k', ...hls('a')]);
}

// The master as `encoderMaster` writes it for TS: audio rendition first, then the start rung, then the others, every rung
// naming only its video codec and the shared audio group. The codecs are the fixture's real ones so MSE will take them.
const RUNGS = [[2442000, '854x356'], [6192000, '1280x536'], [12192000, '1920x804'], [800000, '426x178']];
const START = 1;
const order = [START, ...RUNGS.keys()].filter((v, i, a) => a.indexOf(v) === i);
const master = ['#EXTM3U', '#EXT-X-VERSION:4', '#EXT-X-INDEPENDENT-SEGMENTS',
  '#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="a0 English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,CHANNELS="2",URI="a/main.m3u8"',
  ...order.flatMap((i) => [`#EXT-X-STREAM-INF:BANDWIDTH=${RUNGS[i][0]},RESOLUTION=${RUNGS[i][1]},CODECS="avc1.640028,mp4a.40.2",AUDIO="aud",CLOSED-CAPTIONS=NONE`, 'v/main.m3u8?r=' + i])];
fs.writeFileSync(path.join(HLS, 'master.m3u8'), master.join('\n') + '\n');

const MIME = { '.m3u8': 'application/vnd.apple.mpegurl', '.ts': 'video/mp2t' };
const server = http.createServer((req, res) => {
  const url = req.url.split('?')[0];
  if (url === '/shaka.js') { res.writeHead(200, { 'content-type': 'application/javascript' }); return fs.createReadStream(SHAKA).pipe(res); }
  if (url === '/') { res.writeHead(200, { 'content-type': 'text/html' }); return res.end('<!doctype html><video id=v autoplay muted></video><script src="/shaka.js"></script>'); }
  const f = path.join(HLS, url);
  if (!f.startsWith(HLS) || !fs.existsSync(f)) { res.writeHead(404); return res.end(); }
  res.writeHead(200, { 'content-type': MIME[path.extname(f)] || 'application/octet-stream' });
  fs.createReadStream(f).pipe(res);
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}`;

const browser = await chromium.launch();
const page = await browser.newPage();
const results = [];
const RELOAD = { mediaSource: { codecSwitchingStrategy: 'reload' } };
for (const [label, config, fixed] of [['default', {}, false], ['reload', RELOAD, false], ['reload + CRITERIA', RELOAD, true], ['reload + CRITERIA, no Player to read the stock from', RELOAD, 'own']]) {
  await page.goto(base + '/');
  results.push({ label, ...(await page.evaluate(async ([url, cfg, criteria]) => {
    const out = { shaka: shaka.Player.version, lists: [], errors: [], notes: [] };
    const streamOf = (s) => (s ? s.mimeType + ' ' + s.codecs : '-');
    class Probe extends shaka.abr.SimpleAbrManager {
      setVariants(vs) {
        out.lists.push(vs.map((v) => `${v.bandwidth}[v:${streamOf(v.video)} a:${streamOf(v.audio)}]`));
        return super.setVariants(vs);
      }
    }
    const video = document.getElementById('v');
    const player = new shaka.Player();
    await player.attach(video);
    player.configure(cfg);
    player.configure('abrFactory', () => new Probe());
    if (criteria) {
      // DEB-8768: CAF's Shaka (4.15.56) exports no AdaptationSet and no MimeUtils, so the wrapper runs against a namespace that has
      // neither: only what the receiver's ABR wrapper already relies on (Player, abr).
      const caf = criteria.own ? { abr: shaka.abr } : { Player: shaka.Player, abr: shaka.abr };
      const made = new Function('shaka', 'return ' + criteria.src)(caf)((n) => out.notes.push(n), {});
      if (made) player.configure('adaptationSetCriteriaFactory', made);
      else out.notes.push('NOT INSTALLED');
    }
    player.addEventListener('error', (e) => out.errors.push(`${e.detail.code}`));
    try { await player.load(url); await new Promise((r) => setTimeout(r, 4000)); } catch (e) { out.loadError = `${e.code}`; }
    out.tracks = player.getVariantTracks().map((t) => t.bandwidth);
    // The step down the receiver makes: to a rung whose playlist was never loaded, which must play on.
    const down = player.getVariantTracks().filter((t) => !t.active).sort((a, b) => a.bandwidth - b.bandwidth)[0];
    out.playedAt = video.currentTime;
    if (down) {
      out.switchedTo = down.bandwidth;
      player.selectVariantTrack(down, true);
      await new Promise((r) => setTimeout(r, 3000));
      out.playedAfterSwitch = video.currentTime;
    }
    try { await player.destroy(); } catch (e) { /* teardown is not the measurement */ }
    return out;
  }, [base + '/master.m3u8', config, fixed ? { src: CRITERIA, own: fixed === 'own' } : null]))});
}
await browser.close();
server.close();
for (const r of results) {
  console.log(`== ${r.label}  shaka ${r.shaka}  tracks offered to the app: [${r.tracks}]  ${r.loadError ? 'load error ' + r.loadError : ''}${r.errors.length ? ' errors ' + r.errors : ''}`);
  console.log(`  played to ${r.playedAt?.toFixed(1)} s, picked ${r.switchedTo ?? '-'} b/s, played to ${r.playedAfterSwitch?.toFixed(1) ?? '-'} s after`);
  r.lists.forEach((l, i) => console.log(`  setVariants #${i + 1} (${l.length}): ${l.join('  ')}`));
  r.notes.forEach((n) => console.log('  note: ' + n));
}
const kept = results.slice(2).every((fixedRun) => fixedRun.lists.length && !fixedRun.notes.includes('NOT INSTALLED') && fixedRun.lists.every((l) => l.length === RUNGS.length) && fixedRun.playedAfterSwitch > fixedRun.playedAt + 1 && !fixedRun.errors.length);
console.log(kept ? 'OK: with CRITERIA every setVariants list keeps all ' + RUNGS.length + ' rungs' : 'FAIL: with CRITERIA a setVariants list lost a rung, or the step down did not play');
process.exit(kept ? 0 : 1);
