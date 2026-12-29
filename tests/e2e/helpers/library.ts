import { expect, APIRequestContext } from "@playwright/test";

/** Waits until no scan is running, so the library a spec reads is the one the scan finished, not the one it is still filling.
 *  Best effort: a scan that outlasts `timeoutMs` (a busy shared stack) is not this spec's failure. */
export async function waitForScanIdle(request: APIRequestContext, timeoutMs = 150_000): Promise<void> {
  await expect
    .poll(async () => {
      const res = await request.get("/api/scan/status");
      return res.ok() ? ((await res.json()).running as boolean) : false;
    }, { timeout: timeoutMs, intervals: [1_000, 2_000] })
    .toBe(false)
    .catch(() => {});
}

/** DEB-11604 — a spec that reads a title must not depend on an earlier file having scanned the fixtures. Only scan-fixture.spec.ts does,
 *  and `ci / e2e` runs the files in shards, so a shard without it has an empty library. `request` is signed in as the admin.
 *  Starts a scan only when no film is listed (a 409 from a scan another spec started is as good as a start), waits for a film and for the
 *  scan to end, and fails the caller's beforeAll when there is still none: a missing library is a failure, never a skip. */
export async function ensureScannedLibrary(request: APIRequestContext, timeoutMs = 180_000): Promise<void> {
  const films = async () => ((await (await request.get("/api/media?kind=MOVIE&pageSize=1")).json()).items?.length ?? 0) as number;
  if ((await films()) > 0) return;
  await request.post("/api/processing/scan");
  await expect.poll(films, { timeout: timeoutMs, intervals: [2_000], message: "the fixture library has no film after a scan" }).toBeGreaterThan(0);
  await waitForScanIdle(request);
}
