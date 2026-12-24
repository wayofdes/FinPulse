import hashlib
import hmac
import json
import os
import secrets
import sqlite3
import time
from http.server import BaseHTTPRequestHandler, HTTPServer

USER = os.environ["FIN_USER"]
PASSWORD = os.environ["FIN_PASSWORD"]
DB = os.environ.get("FIN_DB", "ledger.sqlite")
GROUPS = ("accounts", "operations", "budgets")
if not USER or len(PASSWORD) < 12:
    raise ValueError("Use a login and a password of at least 12 characters")


def digest(token):
    return hashlib.sha256(token.encode()).hexdigest()


def process(db, path, auth, body):
    if path == "/login":
        if body.get("user") != USER or not hmac.compare_digest(
                body.get("password", "").encode(), PASSWORD.encode()):
            return 401, {}
        token = secrets.token_urlsafe(40)
        db.execute("DELETE FROM sessions WHERE expiry <= ?", (time.time(),))
        db.execute("INSERT INTO sessions VALUES (?,?)", (digest(token), time.time()+2592000))
        return 200, {"token": token}
    if path != "/sync":
        return 404, {}
    if not auth.startswith("Bearer ") or not db.execute(
            "SELECT 1 FROM sessions WHERE hash=? AND expiry>?",
            (digest(auth[7:]), time.time())).fetchone():
        return 401, {}
    for group in GROUPS:
        for item in body[group]:
            if not isinstance(item["id"], str) or not isinstance(item["version"], int):
                raise ValueError()
            db.execute("""INSERT INTO records VALUES (?,?,?,?)
                ON CONFLICT(kind,id) DO UPDATE SET version=excluded.version, data=excluded.data
                WHERE excluded.version>records.version""",
                (group, item["id"], item["version"], json.dumps(item)))
    result = {group: [] for group in GROUPS}
    for group, data in db.execute("SELECT kind,data FROM records"):
        result[group].append(json.loads(data))
    return 200, result


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= 16000000:
                raise ValueError()
            body = json.loads(self.rfile.read(length))
            with self.server.db as db:
                code, result = process(db, self.path, self.headers.get("Authorization", ""), body)
        except (ValueError, KeyError, TypeError, AttributeError, OverflowError):
            code, result = 400, {}
        payload = json.dumps(result).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


def init(db):
    db.executescript("""
        CREATE TABLE IF NOT EXISTS records(kind TEXT,id TEXT,version INTEGER,data TEXT,PRIMARY KEY(kind,id));
        CREATE TABLE IF NOT EXISTS sessions(hash TEXT PRIMARY KEY,expiry REAL);
    """)


if __name__ == "__main__":
    with HTTPServer(("127.0.0.1", 8787), Handler) as server:
        server.db = sqlite3.connect(DB)
        init(server.db)
        server.serve_forever()
