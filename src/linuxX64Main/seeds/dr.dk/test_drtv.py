"""drtv.py against a stand-in of DRTV's API (FR-17.15, DEB-9662): invented titles and values only. Run by scripts/check-site-seeds.sh."""
import base64
import hashlib
import json
import os
import subprocess
import sys
import tempfile
import threading
import unittest
import urllib.parse
from http.server import BaseHTTPRequestHandler, HTTPServer

HERE = os.path.dirname(os.path.abspath(__file__))
COOKIE = "SENTINEL-cookie-Zk3Pq9xW7mTv"
CODE = "SENTINEL-code-4471"
ACCESS = "SENTINEL-access-token-aa11"
IDENT = "SENTINEL-identity-token-bb22"
ACCOUNT = "SENTINEL-account-token-cc33"
CATALOGUE = "SENTINEL-catalogue-token-dd44"
SECRETS = [COOKIE, CODE, ACCESS, IDENT, ACCOUNT, CATALOGUE]


class Stand(BaseHTTPRequestHandler):
    log = []
    challenge = {}
    mode = {"login": "ok", "drm": False, "subs": "Subscriber"}

    def log_message(self, *a):
        pass

    def send(self, status, body=b"", headers=None):
        self.send_response(status)
        for k, v in (headers or {}).items():
            self.send_header(k, v)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def js(self, status, obj):
        self.send(status, json.dumps(obj).encode(), {"Content-Type": "application/json"})

    def bearer(self):
        return self.headers.get("Authorization", "")

    def do_GET(self):
        u = urllib.parse.urlsplit(self.path)
        q = urllib.parse.parse_qs(u.query)
        Stand.log.append(("GET", u.path, self.headers.get("Cookie") is not None))
        if u.path == "/oidc/authorize":
            Stand.challenge["c"] = q["code_challenge"][0]
            assert q["client_id"] == ["283ba39a2cf31d3b81e922b8"] and q["prompt"] == ["none"] and q["code_challenge_method"] == ["S256"]
            state = q["state"][0]
            if Stand.mode["login"] == "ok" and COOKIE in (self.headers.get("Cookie") or ""):
                loc = q["redirect_uri"][0] + "?" + urllib.parse.urlencode({"code": CODE, "state": state})
            else:
                loc = q["redirect_uri"][0] + "?" + urllib.parse.urlencode({"error": "login_required", "state": state})
            return self.send(303, b"", {"Location": loc})
        if u.path.startswith("/api/items/") and u.path.endswith("/children"):
            if not self.bearer().endswith(CATALOGUE):
                return self.js(401, {})
            return self.js(200, CHILDREN[u.path.split("/")[3]])
        if u.path.startswith("/api/items/"):
            if not self.bearer().endswith(CATALOGUE):
                return self.js(401, {})
            item = ITEMS.get(u.path.split("/")[3])
            return self.js(200, item) if item else self.js(404, {})
        if u.path.startswith("/api/account/items/") and u.path.endswith("/videos"):
            if not self.bearer().endswith(ACCOUNT):
                return self.js(401, {})
            if q.get("sub", [None])[0] not in (None, Stand.mode["subs"]):
                return self.js(400, {})
            return self.js(200, [{"url": "https://cdn.example.net/all/clear/token/x/master_manifest.m3u8", "format": "HLS", "drm": "Widevine" if Stand.mode["drm"] else "None"}])
        return self.js(404, {})

    def do_POST(self):
        u = urllib.parse.urlsplit(self.path)
        body = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        Stand.log.append(("POST", u.path, self.headers.get("Cookie") is not None))
        if u.path == "/api/authorization/anonymous-sso":
            return self.js(200, [{"type": "UserAccount", "value": CATALOGUE, "refreshable": False}, {"type": "UserProfile", "value": "p"}])
        if u.path == "/oidc/token":
            f = urllib.parse.parse_qs(body.decode())
            sha = base64.urlsafe_b64encode(hashlib.sha256(f["code_verifier"][0].encode()).digest()).rstrip(b"=").decode()
            if f["code"] != [CODE] or sha != Stand.challenge.get("c"):
                return self.js(400, {"error": "invalid_grant"})
            return self.js(200, {"access_token": ACCESS, "id_token": IDENT})
        if u.path == "/api/authorization/exchange":
            j = json.loads(body)
            if j["accessToken"] != ACCESS or j["identityToken"] != IDENT:
                return self.js(400, {})
            return self.js(200, [{"type": "UserAccount", "value": ACCOUNT}, {"type": "UserProfile", "value": "p"}])
        return self.js(404, {})


def ep(i, season, number, available="2026-01-01T05:00:00.0000000Z"):
    return {"id": str(i), "type": "episode", "title": "Stand-in episode %d" % number, "episodeNumber": number, "seasonId": str(season), "showId": "100",
            "duration": 1800 + number, "path": "/episode/stand-in-episode-%d_%d" % (number, i), "shortDescription": "About %d" % number,
            "customFields": {"AvailableFrom": available}, "images": {"tile": "https://img.example.net/%d.png" % i}}


ITEMS = {
    "100": {"id": "100", "type": "show", "title": "Stand-in show"},
    "101": {"id": "101", "type": "season", "seasonNumber": 1, "showId": "100"},
    "102": {"id": "102", "type": "season", "seasonNumber": 2, "showId": "100"},
    "201": ep(201, 101, 1),
    "300": {"id": "300", "type": "movie", "title": "Stand-in film"},
}
CHILDREN = {
    "100": {"items": [ITEMS["101"], ITEMS["102"]], "paging": {"total": 2}},
    "101": {"items": [ep(201, 101, 1), ep(202, 101, 2), ep(203, 101, 3, available="2999-01-01T05:00:00.0000000Z")], "paging": {"total": 3}},
    "102": {"items": [ep(211, 102, 1)], "paging": {"total": 1}},
}


class DrtvTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = HTTPServer(("127.0.0.1", 0), Stand)
        cls.base = "http://127.0.0.1:%d" % cls.server.server_port
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()
        cls.dir = tempfile.mkdtemp()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()

    def setUp(self):
        Stand.log.clear()
        Stand.mode.update({"login": "ok", "drm": False, "subs": "Subscriber"})
        self.cookies = os.path.join(self.dir, "cookies.txt")
        with open(self.cookies, "w") as f:
            f.write("# Netscape HTTP Cookie File\n127.0.0.1\tFALSE\t/\tFALSE\t1893456000\tsid\t%s\n" % COOKIE)

    def item(self):
        path = os.path.join(self.dir, "item.json")
        with open(path, "w") as f:
            json.dump({"id": "201"}, f)
        return path

    def run_reader(self, *args, session=True):
        env = dict(os.environ)
        env["DRTV_HOSTS"] = json.dumps({k: self.base for k in ("login", "platform", "massive", "sso")} | {"site": "https://www.dr.dk"})
        env["DRTV_SESSION"] = self.cookies if session else os.path.join(self.dir, "none.txt")
        p = subprocess.run([sys.executable, os.path.join(HERE, "drtv.py"), *args], env=env, capture_output=True, text=True, timeout=60)
        for s in SECRETS:
            self.assertNotIn(s, p.stdout + p.stderr, "a secret reached the output")
        return p

    def test_a_show_lists_its_aired_episodes_with_season_and_episode_and_needs_no_session(self):
        p = self.run_reader("list", "https://www.dr.dk/drtv/serie/stand-in-show_100", session=False)
        self.assertEqual(p.returncode, 0, p.stderr)
        rows = [json.loads(line) for line in p.stdout.splitlines()]
        self.assertEqual([(r["season"], r["episode"], r["id"]) for r in rows], [(2, 1, "211"), (1, 1, "201"), (1, 2, "202")], "newest season first, the future episode left out")
        self.assertEqual(rows[1]["link"], "https://www.dr.dk/drtv/episode/stand-in-episode-1_201")
        self.assertEqual(rows[1]["published"], "2026-01-01T05:00:00.0000000Z")
        self.assertTrue(all(not path.startswith("/oidc") for _, path, _ in Stand.log), "the listing never signs in")

    def test_a_season_and_an_episode_page_list_the_season(self):
        for url in ("https://www.dr.dk/drtv/saeson/stand-in-show_101", "https://www.dr.dk/drtv/episode/stand-in-episode-1_201"):
            p = self.run_reader("list", url, session=False)
            self.assertEqual(p.returncode, 0, p.stderr)
            self.assertEqual([json.loads(l)["id"] for l in p.stdout.splitlines()], ["201", "202"])

    def test_a_page_that_is_not_a_show_is_refused_with_exit_2(self):
        self.assertEqual(self.run_reader("list", "https://www.dr.dk/drtv/film/stand-in-film_300", session=False).returncode, 2)
        self.assertEqual(self.run_reader("list", "https://www.dr.dk/drtv/serie/no-id-here", session=False).returncode, 2)

    def test_media_signs_in_with_the_session_and_prints_the_manifest_last(self):
        item = self.item()
        p = self.run_reader("media", item, "staging/media")
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertEqual(p.stdout.strip().splitlines()[-1], "MANIFEST https://cdn.example.net/all/clear/token/x/master_manifest.m3u8")
        self.assertIn(("GET", "/oidc/authorize", True), Stand.log, "the session's cookie was sent to the login host")
        self.assertIn("POST login.dr.dk/oidc/token -> 200", p.stderr)

    def test_a_free_account_with_no_sub_still_finds_the_stream(self):
        Stand.mode["subs"] = "Free"
        item = self.item()
        self.assertEqual(self.run_reader("media", item, "s").returncode, 0)

    def test_a_session_that_has_run_out_exits_3_and_says_so(self):
        Stand.mode["login"] = "expired"
        item = self.item()
        p = self.run_reader("media", item, "s")
        self.assertEqual(p.returncode, 3)
        self.assertIn("SESSION_REFUSED", p.stderr)

    def write_cookie(self, domain, expires):
        with open(self.cookies, "w") as f:
            f.write("# Netscape HTTP Cookie File\n%s\tTRUE\t/\tFALSE\t%s\tsid\t%s\n" % (domain, expires, COOKIE))

    def test_a_cookie_with_no_expiry_is_sent_to_the_login_host(self):
        self.write_cookie(".127.0.0.1", 0)  # Netscape's 0: no expiry; DEB-9713, http.cookiejar would call it run out
        p = self.run_reader("media", self.item(), "s")
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertIn(("GET", "/oidc/authorize", True), Stand.log)
        self.assertIn("session cookies covering login.dr.dk: 1 (0 run out)", p.stderr)

    def test_a_session_with_no_cookie_for_the_login_host_says_so(self):
        self.write_cookie(".www.example.net", 1893456000)
        p = self.run_reader("media", self.item(), "s")
        self.assertEqual(p.returncode, 3)
        self.assertIn("SESSION_REFUSED no cookie for login.dr.dk in the stored session", p.stderr)
        self.assertIn("covering login.dr.dk: 0", p.stderr)
        self.assertNotIn("/oidc/authorize", [path for _, path, _ in Stand.log], "nothing was asked of the login host")

    def test_a_session_whose_login_cookies_have_all_run_out_says_so(self):
        self.write_cookie(".127.0.0.1", 1000000000)
        p = self.run_reader("media", self.item(), "s")
        self.assertEqual(p.returncode, 3)
        self.assertIn("SESSION_REFUSED every cookie for login.dr.dk has run out (1)", p.stderr)
        self.assertIn("covering login.dr.dk: 1 (1 run out)", p.stderr)

    def test_no_session_placed_exits_3(self):
        item = self.item()
        p = self.run_reader("media", item, "s", session=False)
        self.assertEqual(p.returncode, 3)
        self.assertIn("SESSION_REFUSED", p.stderr)

    def test_drm_exits_4(self):
        Stand.mode["drm"] = True
        item = self.item()
        self.assertEqual(self.run_reader("media", item, "s").returncode, 4)


if __name__ == "__main__":
    unittest.main()
