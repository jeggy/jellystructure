"""drtv.py against a stand-in of DRTV's API (FR-17.15, DEB-9662): invented titles and values only. Run by scripts/check-site-seeds.sh."""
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
CATALOGUE = "SENTINEL-catalogue-token-dd44"
SECRETS = [CATALOGUE]


class Stand(BaseHTTPRequestHandler):
    log = []
    mode = {"config": "required"}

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
        if u.path == "/api/config":
            if Stand.mode["config"] == "broken":
                return self.send(500)
            flags = {"required": {"mandatoryLoginEnabled": True}, "open": {"mandatoryLoginEnabled": False}, "silent": {"oidcFeEnabled": True}}[Stand.mode["config"]]
            return self.js(200, {"general": {"mandatorySignIn": False}, "featureFlags": flags})
        if u.path.startswith("/api/items/") and u.path.endswith("/children"):
            if not self.bearer().endswith(CATALOGUE):
                return self.js(401, {})
            return self.js(200, CHILDREN[u.path.split("/")[3]])
        if u.path.startswith("/api/items/"):
            if not self.bearer().endswith(CATALOGUE):
                return self.js(401, {})
            item = ITEMS.get(u.path.split("/")[3])
            return self.js(200, item) if item else self.js(404, {})
        return self.js(404, {})

    def do_POST(self):
        u = urllib.parse.urlsplit(self.path)
        body = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        Stand.log.append(("POST", u.path, self.headers.get("Cookie") is not None))
        if u.path == "/api/authorization/anonymous-sso":
            return self.js(200, [{"type": "UserAccount", "value": CATALOGUE, "refreshable": False}, {"type": "UserProfile", "value": "p"}])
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
        Stand.mode.update({"config": "required"})

    def item(self):
        path = os.path.join(self.dir, "item.json")
        with open(path, "w") as f:
            json.dump({"id": "201"}, f)
        return path

    def run_reader(self, *args):
        env = dict(os.environ)
        env["DRTV_HOSTS"] = json.dumps({k: self.base for k in ("platform", "massive", "sso")} | {"site": "https://www.dr.dk"})
        p = subprocess.run([sys.executable, os.path.join(HERE, "drtv.py"), *args], env=env, capture_output=True, text=True, timeout=60)
        for s in SECRETS:
            self.assertNotIn(s, p.stdout + p.stderr, "a secret reached the output")
        return p

    def test_a_show_lists_its_aired_episodes_with_season_and_episode_and_needs_no_session(self):
        p = self.run_reader("list", "https://www.dr.dk/drtv/serie/stand-in-show_100")
        self.assertEqual(p.returncode, 0, p.stderr)
        rows = [json.loads(line) for line in p.stdout.splitlines()]
        self.assertEqual([(r["season"], r["episode"], r["id"]) for r in rows], [(2, 1, "211"), (1, 1, "201"), (1, 2, "202")], "newest season first, the future episode left out")
        self.assertEqual(rows[1]["link"], "https://www.dr.dk/drtv/episode/stand-in-episode-1_201")
        self.assertEqual(rows[1]["published"], "2026-01-01T05:00:00.0000000Z")
        self.assertTrue(all(not path.startswith("/oidc") for _, path, _ in Stand.log), "the listing never signs in")

    def test_a_season_and_an_episode_page_list_the_season(self):
        for url in ("https://www.dr.dk/drtv/saeson/stand-in-show_101", "https://www.dr.dk/drtv/episode/stand-in-episode-1_201"):
            p = self.run_reader("list", url)
            self.assertEqual(p.returncode, 0, p.stderr)
            self.assertEqual([json.loads(l)["id"] for l in p.stdout.splitlines()], ["201", "202"])

    def test_a_page_that_is_not_a_show_is_refused_with_exit_2(self):
        self.assertEqual(self.run_reader("list", "https://www.dr.dk/drtv/film/stand-in-film_300").returncode, 2)
        self.assertEqual(self.run_reader("list", "https://www.dr.dk/drtv/serie/no-id-here").returncode, 2)

    def test_media_exits_3_with_session_refused_while_drtv_requires_a_sign_in(self):
        p = self.run_reader("media", self.item(), "staging/media")
        self.assertEqual(p.returncode, 3)
        self.assertIn("SESSION_REFUSED dr.dk plays this only to someone signed in", p.stderr)
        self.assertNotIn("MANIFEST", p.stdout)
        self.assertTrue(all(not path.startswith("/oidc") and "/account/" not in path for _, path, _ in Stand.log), "no sign-in step is taken")

    def test_media_exits_5_when_drtv_no_longer_requires_a_sign_in(self):
        Stand.mode["config"] = "open"
        p = self.run_reader("media", self.item(), "s")
        self.assertEqual(p.returncode, 5)
        self.assertIn("DRTV no longer requires a sign-in", p.stderr)

    def test_media_exits_5_when_the_config_says_nothing_or_fails(self):
        for mode in ("silent", "broken"):
            Stand.mode["config"] = mode
            self.assertEqual(self.run_reader("media", self.item(), "s").returncode, 5, mode)

    def test_media_for_an_item_with_no_id_exits_2(self):
        path = os.path.join(self.dir, "noid.json")
        with open(path, "w") as f:
            json.dump({}, f)
        self.assertEqual(self.run_reader("media", path, "s").returncode, 2)


if __name__ == "__main__":
    unittest.main()
