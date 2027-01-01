import type { APIRequestContext, APIResponse } from "@playwright/test";

// DEB-11741 — Playwright's APIRequestContext pools keep-alive sockets with no idle timeout, and the
// backend's CIO engine closes an idle connection after 10 s (Server.kt, connectionIdleTimeoutSeconds).
// A request-only spec that runs right after a browser-only test can reuse the pooled socket at the very
// moment the server closes it, and fails with "socket hang up" before the server has seen the request.
// HTTP allows that (RFC 9112 §9.3) and a client retries an idempotent request on a reused connection,
// as browsers do. So a GET/HEAD is retried once on exactly that error; anything else, and a second
// failure, is thrown as it is.
type Options = NonNullable<Parameters<APIRequestContext["get"]>[1]>;

const RESET = /socket hang up|ECONNRESET/;

async function once(call: () => Promise<APIResponse>): Promise<APIResponse> {
  try {
    return await call();
  } catch (e) {
    if (!RESET.test(e instanceof Error ? e.message : String(e))) throw e;
    return call();
  }
}

export const getIdempotent = (request: APIRequestContext, url: string, opts?: Options) =>
  once(() => request.get(url, opts));

export const headIdempotent = (request: APIRequestContext, url: string, opts?: Options) =>
  once(() => request.head(url, opts));
