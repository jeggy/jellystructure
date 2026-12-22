#!/usr/bin/env python3
"""The team's reader for dr.dk (DRTV): FR-17.15's seed for this site. Python 3 standard library only.

    python3 drtv.py list <page url>              one JSON object per episode, on standard output
    python3 drtv.py media <item.json> <staging>  says whether DRTV plays it only to someone signed in (exit 3), or no longer does (exit 5)

The listing reads DRTV's catalogue with an anonymous catalogue token: it needs no session. The media step does not sign in: auto-fetch cannot take DR's sign-in
(it lives on login.dr.dk, in cookies only that host receives), so it reads DRTV's public config for whether DRTV still requires a sign-in for on-demand video.
It does: exit 3, and the engine reads the line `SESSION_REFUSED`. It does not: exit 5, and the model starts from this reader. Nothing it holds is ever
printed or written; what goes to standard error is a status, a host and a path. Exit codes: 2 the page is not one this reader knows, 3 DRTV plays it only
to someone signed in, 4 DRM, 5 the site answered something unexpected.
"""
import gzip
import json
import os
import re
import ssl
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid
from datetime import datetime, timezone

# The hosts, one table so that a test can point them at a stand-in (DRTV_HOSTS is a JSON object with any of these keys, as base URLs).
HOSTS = {
    "login": "https://login.dr.dk",
    "platform": "https://api.drtv-platform.dr.dk",
    "massive": "https://production.dr-massive.com",
    "sso": "https://isl.dr-massive.com",
    "site": "https://www.dr.dk",
}
HOSTS.update(json.loads(os.environ.get("DRTV_HOSTS", "{}")))

QUERY = {"device": "web_browser", "ff": "idp,ldp,rpt", "lang": "da", "segments": "drtv,optedin"}
UA = "Mozilla/5.0 (X11; Linux x86_64)"
MAX_EPISODES = 200
MAX_SEASONS = 8


def say(text):
    print(text, file=sys.stderr)


def fail(code, text):
    say(text)
    sys.exit(code)


def context():
    ctx = ssl.create_default_context()
    return ctx


def opener():
    return urllib.request.build_opener(urllib.request.HTTPSHandler(context=context()), urllib.request.HTTPHandler())


def where(url):
    p = urllib.parse.urlsplit(url)
    return p.netloc + p.path


def call(op, url, data=None, headers=None, method=None):
    """One request. Returns (status, headers, body bytes)."""
    h = {"User-Agent": UA}
    h.update(headers or {})
    req = urllib.request.Request(url, data=data, headers=h, method=method)
    try:
        with op.open(req, timeout=60) as f:
            return f.status, f.headers, unzipped(f.read())
    except urllib.error.HTTPError as e:
        return e.code, e.headers, unzipped(e.read())
    except urllib.error.URLError as e:
        fail(5, "request to %s failed: %s" % (where(url), type(e.reason).__name__))


def unzipped(body):
    return gzip.decompress(body) if body[:2] == b"\x1f\x8b" else body


def jget(op, url, headers=None):
    status, _, body = call(op, url, headers=headers)
    say("GET %s -> %s" % (where(url), status))
    if status != 200:
        return status, None
    try:
        return status, json.loads(body)
    except ValueError:
        fail(5, "%s did not answer JSON" % where(url))


def qs(extra=None):
    q = dict(QUERY)
    q.update(extra or {})
    return urllib.parse.urlencode(q, safe=",")


# ---- the catalogue token: anonymous, no session needed --------------------------------------------------------------------------------

def token_of(tokens):
    if isinstance(tokens, dict):
        tokens = tokens.get("tokens") or tokens.get("items") or []
    if not isinstance(tokens, list):
        return None
    for want in ("UserAccount", None):
        for t in tokens:
            if isinstance(t, dict) and t.get("value") and (want is None or t.get("type") == want):
                return t["value"]
    return None


def catalogue_token(op):
    body = json.dumps({"deviceId": str(uuid.uuid4()), "scopes": ["Catalog"], "optout": True}).encode()
    status, _, raw = call(op, HOSTS["sso"] + "/api/authorization/anonymous-sso?device=web_browser&lang=da&supportFallbackToken=true",
                          data=body, headers={"Content-Type": "application/json"}, method="POST")
    say("POST %s -> %s" % ("isl/anonymous-sso", status))
    if status != 200:
        fail(5, "the catalogue token was refused (%s)" % status)
    tok = token_of(json.loads(raw))
    if not tok:
        fail(5, "the catalogue token answer holds no token")
    return tok


# ---- the catalogue ---------------------------------------------------------------------------------------------------------------------

ID_RE = re.compile(r"_(\d+)/?$")


def page_id(url):
    path = urllib.parse.urlsplit(url).path.rstrip("/")
    m = ID_RE.search(path)
    if not m:
        fail(2, "the page %s does not end in DRTV's _<id>" % where(url))
    return m.group(1)


def item(op, token, item_id):
    status, body = jget(op, HOSTS["massive"] + "/api/items/%s?%s" % (item_id, qs()), {"Authorization": "Bearer " + token})
    if body is None:
        fail(2 if status == 404 else 5, "item %s: %s" % (item_id, status))
    return body


def children(op, token, item_id, newest=False):
    """The children of an item: all of them, or with [newest] the last page of a long list (the order is ascending)."""
    url = HOSTS["massive"] + "/api/items/%s/children?%s" % (item_id, qs())
    status, body = jget(op, url, {"Authorization": "Bearer " + token})
    if body is None:
        fail(5, "children of %s: %s" % (item_id, status))
    total = ((body.get("paging") or {}).get("total")) or len(body.get("items") or [])
    if newest and total > 200:
        status, body = jget(op, url + "&page=%d" % ((total + 199) // 200), {"Authorization": "Bearer " + token})
        if body is None:
            fail(5, "children of %s: %s" % (item_id, status))
    return body.get("items") or []


def aired(ep):
    """False for an episode whose availability starts in the future."""
    stamp = ((ep.get("customFields") or {}).get("AvailableFrom") or "")[:19]
    try:
        when = datetime.strptime(stamp, "%Y-%m-%dT%H:%M:%S").replace(tzinfo=timezone.utc)
    except ValueError:
        return True
    return when <= datetime.now(timezone.utc)


def picture(images):
    if not isinstance(images, dict):
        return None
    for key in ("tile", "poster", "wallpaper"):
        v = images.get(key)
        if isinstance(v, str) and v.startswith("http"):
            return v
        if isinstance(v, dict):
            for k in ("url", "src", "default"):
                if isinstance(v.get(k), str):
                    return v[k]
    return None


def line(ep, season):
    fields = ep.get("customFields") or {}
    path = ep.get("path") or ""
    out = {
        "id": str(ep["id"]), "title": ep.get("title") or ep.get("episodeName"),
        "link": HOSTS["site"] + "/drtv" + path if path else None,
        "published": fields.get("AvailableFrom") or None,
        "season": season, "episode": ep.get("episodeNumber"),
        "duration": ep.get("duration"), "description": ep.get("shortDescription") or ep.get("description"),
        "image": picture(ep.get("images")),
    }
    return json.dumps({k: v for k, v in out.items() if v not in (None, "")}, ensure_ascii=False)


def list_page(url):
    op = opener()
    token = catalogue_token(op)
    start = item(op, token, page_id(url))
    kind = start.get("type")
    seasons = []  # (season item, season number)
    if kind == "show":
        shown = [s for s in children(op, token, start["id"]) if s.get("type") == "season"]
        shown.sort(key=lambda s: s.get("seasonNumber") or 0, reverse=True)
        seasons = [(s["id"], s.get("seasonNumber")) for s in shown[:MAX_SEASONS]]
    elif kind == "season":
        seasons = [(start["id"], start.get("seasonNumber"))]
    elif kind == "episode" and start.get("seasonId"):
        season = item(op, token, start["seasonId"])
        seasons = [(season["id"], season.get("seasonNumber"))]
    elif kind == "episode":
        print(line(start, None))
        return
    else:
        fail(2, "the page is a %s, not a show, a season or an episode" % kind)
    count = 0
    for season_id, number in seasons:
        for ep in children(op, token, season_id, newest=True):
            if ep.get("type") != "episode" or not aired(ep):
                continue
            print(line(ep, number))
            count += 1
            if count >= MAX_EPISODES:
                return
    if count == 0:
        fail(5, "the listing holds no episode")


# ---- the stream ------------------------------------------------------------------------------------------------------------------------

def requires_sign_in(op):
    """Whether DRTV's public config says the web player requires a sign-in for on-demand video (`featureFlags.mandatoryLoginEnabled`). None when it says nothing."""
    status, body = jget(op, HOSTS["platform"] + "/api/config?" + urllib.parse.urlencode({"device": "web_browser", "lang": "da"}))
    if not isinstance(body, dict):
        fail(5, "DRTV's config answered %s" % status)
    flags = body.get("featureFlags")
    if isinstance(flags, dict) and isinstance(flags.get("web_browser"), dict):
        flags = flags["web_browser"]
    value = flags.get("mandatoryLoginEnabled") if isinstance(flags, dict) else None
    return value if isinstance(value, bool) else None


def media(item_file):
    with open(item_file, encoding="utf-8") as f:
        ep = json.load(f)
    item_id = str(ep.get("id") or "")
    if not item_id.isdigit():
        fail(2, "the item holds no DRTV id")
    required = requires_sign_in(opener())
    if required is None:
        fail(5, "DRTV's config does not say whether a sign-in is required")
    if required:
        fail(3, "SESSION_REFUSED dr.dk plays this only to someone signed in")
    fail(5, "DRTV no longer requires a sign-in: the stream for item %s has to be found without one" % item_id)


def main(argv):
    if len(argv) >= 3 and argv[1] == "list":
        list_page(argv[2])
    elif len(argv) >= 3 and argv[1] == "media":
        media(argv[2])
    else:
        fail(2, "usage: drtv.py list <page url> | drtv.py media <item.json> <staging>")


if __name__ == "__main__":
    main(sys.argv)
