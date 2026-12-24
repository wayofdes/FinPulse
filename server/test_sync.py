import os
import secrets
import sqlite3
import unittest

os.environ.update(FIN_USER="test", FIN_PASSWORD=secrets.token_hex(16))
import server


class ApiTest(unittest.TestCase):
    def test_sync(self):
        db = sqlite3.connect(":memory:")
        server.init(db)
        def login():
            code, response = server.process(db, "/login", "", dict(user="test", password=server.PASSWORD))
            self.assertEqual(code, 200)
            return "Bearer "+response["token"]
        a, b = login(), login()
        def sync(token, rows):
            return server.process(db, "/sync", token, dict(accounts=[], operations=rows, budgets=[]))
        self.assertEqual(sync("", [])[0], 401)
        row = dict(id="1", version=1, amount=225)
        sync(a, [row])
        self.assertEqual(sync(b, [])[1]["operations"], [row])
        deleted = dict(row, version=2, deleted=True)
        sync(b, [deleted])
        self.assertEqual(sync(a, [row])[1]["operations"], [deleted])
        db.close()


if __name__ == "__main__":
    unittest.main()
