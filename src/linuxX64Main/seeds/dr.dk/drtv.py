#!/usr/bin/env python3
"""The team's reader for dr.dk (DRTV): FR-17.15's seed for this site. Python 3 standard library only.

    python3 drtv.py list <page url>              one JSON object per episode, on standard output
    python3 drtv.py media <item.json> <staging>  the episode's clear HLS manifest, as a last line `MANIFEST <url>`

It does what DR's own web player does, with the viewer's login.dr.dk session cookies the engine places at /tmp/session/cookies.txt:
  1. login.dr.dk/oidc/authorize, response_type=code, PKCE, prompt=none: the session answers with a redirect that holds a code;
  2. login.dr.dk/oidc/token: the code for an access and an identity token;
  3. api.drtv-platform.dr.dk/api/authorization/exchange: those for DRTV's own account token;
  4. production.dr-massive.com/api/account/items/<id>/videos, with that token: the stream's address.
The listing reads DRTV's catalogue with an anonymous catalogue token: it needs no session. Nothing it holds (a cookie, a code, a token) is ever
printed or written; what goes to standard error is a status, a host and a path. Exit codes: 2 the page is not one this reader knows, 3 the
session was refused (it has run out: the engine reads the line `SESSION_REFUSED`), 4 DRM, 5 the site answered something unexpected.
"""
import base64
import gzip
import hashlib
import http.cookiejar
import json
import os
import re
import secrets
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

SESSION = os.environ.get("DRTV_SESSION", "/tmp/session/cookies.txt")
CLIENT_ID = "283ba39a2cf31d3b81e922b8"  # DRTV's web client, public: it is in the page's own script
REDIRECT = HOSTS["site"] + "/drtv/silentcallback"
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


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def opener(jar=None, follow=True):
    handlers = [urllib.request.HTTPSHandler(context=context()), urllib.request.HTTPHandler()]
    if jar is not None:
        handlers.append(urllib.request.HTTPCookieProcessor(jar))
    if not follow:
        handlers.append(NoRedirect())
    return urllib.request.build_opener(*handlers)


def where(url):
    p = urllib.parse.urlsplit(url)
    return p.netloc + p.path


def call(op, url, data=None, headers=None, method=None):
    """One request. Returns (status, headers, body bytes); a 3xx is returned, not followed, when the opener does not follow."""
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


# ---- the account token: DR's web sign-in, with the stored session ---------------------------------------------------------------------

def load_session():
    jar = http.cookiejar.MozillaCookieJar()
    if not os.path.exists(SESSION):
        fail(3, "SESSION_REFUSED no session is placed for this run")
    jar.load(SESSION, ignore_discard=True, ignore_expires=True)
    for c in jar:
        if c.expires == 0:  # Netscape's 0 is a cookie with no expiry; http.cookiejar would read it as run out and never send it
            c.expires = None
    return jar


def cookies_for_login(jar):
    """How many of the placed cookies cover login.dr.dk, and how many of those are past their expiry. Counts only: no name, no value."""
    host = urllib.parse.urlsplit(HOSTS["login"]).hostname
    covering = [c for c in jar if host == c.domain.lstrip(".") or host.endswith("." + c.domain.lstrip("."))]
    return len(covering), sum(1 for c in covering if c.is_expired())


def account_token():
    jar = load_session()
    covering, expired = cookies_for_login(jar)
    say("session cookies covering login.dr.dk: %d (%d run out)" % (covering, expired))
    if covering == 0:
        fail(3, "SESSION_REFUSED no cookie for login.dr.dk in the stored session (%d placed, none covers it)" % len(list(jar)))
    if expired == covering:
        fail(3, "SESSION_REFUSED every cookie for login.dr.dk has run out (%d)" % covering)
    verifier = base64.urlsafe_b64encode(secrets.token_bytes(48)).rstrip(b"=").decode()
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    state = json.dumps({"logonRedirectPath": "/", "optout": False, "stateString": secrets.token_hex(8)}, separators=(",", ":"))
    authorize = HOSTS["login"] + "/oidc/authorize?" + urllib.parse.urlencode({
        "client_id": CLIENT_ID, "code_challenge": challenge, "code_challenge_method": "S256", "redirect_uri": REDIRECT,
        "state": state, "response_type": "code", "scope": "openid profile tracking roles", "nonce": secrets.token_hex(8), "prompt": "none",
    })
    status, headers, _ = call(opener(jar, follow=False), authorize)
    say("GET %s -> %s" % ("login.dr.dk/oidc/authorize", status))
    location = headers.get("Location") or ""
    if status not in (301, 302, 303, 307) or not location:
        fail(5, "login.dr.dk did not redirect (%s)" % status)
    answer = urllib.parse.parse_qs(urllib.parse.urlsplit(location).query)
    if "error" in answer:
        err = answer["error"][0]
        if err in ("login_required", "consent_required", "interaction_required", "account_selection_required"):
            fail(3, "SESSION_REFUSED login.dr.dk answered %s: the stored session has run out" % err)
        fail(5, "login.dr.dk answered the error %s" % err)
    code = (answer.get("code") or [""])[0]
    if not code:
        fail(5, "login.dr.dk's redirect holds no code")

    form = urllib.parse.urlencode({"grant_type": "authorization_code", "code": code, "redirect_uri": REDIRECT, "code_verifier": verifier, "client_id": CLIENT_ID}).encode()
    status, _, raw = call(opener(), HOSTS["login"] + "/oidc/token", data=form, headers={"Content-Type": "application/x-www-form-urlencoded"}, method="POST")
    say("POST %s -> %s" % ("login.dr.dk/oidc/token", status))
    if status != 200:
        fail(5, "login.dr.dk's token endpoint answered %s" % status)
    tokens = json.loads(raw)
    if not tokens.get("access_token") or not tokens.get("id_token"):
        fail(5, "login.dr.dk's token answer holds no access or identity token")

    body = json.dumps({"accessToken": tokens["access_token"], "identityToken": tokens["id_token"], "scopes": ["Catalog", "SettingsWrite"],
                       "device": "web_browser", "optout": False}).encode()
    status, _, raw = call(opener(), HOSTS["platform"] + "/api/authorization/exchange", data=body, headers={"Content-Type": "application/json"}, method="POST")
    say("POST %s -> %s" % ("api.drtv-platform.dr.dk/api/authorization/exchange", status))
    if status in (401, 403):
        fail(3, "SESSION_REFUSED DRTV refused the tokens login.dr.dk gave (%s)" % status)
    if status != 200:
        fail(5, "DRTV's token exchange answered %s" % status)
    tok = token_of(json.loads(raw))
    if not tok:
        fail(5, "DRTV's token exchange holds no account token")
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

def media(item_file):
    with open(item_file, encoding="utf-8") as f:
        ep = json.load(f)
    item_id = str(ep.get("id") or "")
    if not item_id.isdigit():
        fail(2, "the item holds no DRTV id")
    token = account_token()
    op = opener()
    headers = {"Authorization": "Bearer " + token}
    base = {"delivery": "stream", "resolution": "HD-1080", "device": "web_browser", "ff": "idp,ldp,rpt", "lang": "da"}
    last = None
    # DRTV's own player names the viewer's subscription in `sub`; a free account may have none, so the plain request goes first.
    for sub in (None, "Subscriber", "Free", "Anonymous"):
        q = dict(base)
        if sub:
            q["sub"] = sub
        status, body = jget(op, HOSTS["massive"] + "/api/account/items/%s/videos?%s" % (item_id, urllib.parse.urlencode(q, safe=",")), headers)
        last = status
        if status in (401, 403):
            fail(3, "SESSION_REFUSED DRTV refused the account token (%s)" % status)
        if not isinstance(body, list):
            continue
        streams = [v for v in body if isinstance(v, dict) and v.get("url")]
        clear = [v for v in streams if str(v.get("drm", "None")).lower() in ("none", "")]
        hls = [v for v in clear if "m3u8" in v["url"] or str(v.get("format", "")).lower() == "hls"]
        if hls:
            print("MANIFEST " + hls[0]["url"])
            return
        if streams and not clear:
            fail(4, "the stream is protected (DRM)")
    fail(5, "no clear HLS stream for item %s (last status %s)" % (item_id, last))


def main(argv):
    if len(argv) >= 3 and argv[1] == "list":
        list_page(argv[2])
    elif len(argv) >= 3 and argv[1] == "media":
        media(argv[2])
    else:
        fail(2, "usage: drtv.py list <page url> | drtv.py media <item.json> <staging>")


if __name__ == "__main__":
    main(sys.argv)
