#!/usr/bin/env python3
"""
Seeds a demo user with sample personal-budgeting data on a LOCAL development API.

Dev only: refuses to run against anything but localhost. The demo password below is a throwaway
test value for local databases, never a real credential.

Usage:  python3 scripts/seed-dev-data.py [--api http://localhost:8088]
Then sign in (web or mobile) as demo@pocketwise.test / pocketwise-demo-pass.
Re-running is safe: if the demo user exists it signs in and skips seeding.
"""
import argparse, json, sys, urllib.error, urllib.request
from datetime import date, datetime, timedelta
from urllib.parse import urlparse
from zoneinfo import ZoneInfo

EMAIL = "demo@pocketwise.test"
PASSWORD = "pocketwise-demo-pass"
TZ = "America/Halifax"

ap = argparse.ArgumentParser()
ap.add_argument("--api", default="http://localhost:8088")
args = ap.parse_args()
if urlparse(args.api).hostname not in ("localhost", "127.0.0.1"):
    sys.exit("Refusing to seed a non-local API.")
BASE = args.api.rstrip("/") + "/api/v1"
token = None


def call(method, path, body=None, ok=(200, 201, 204)):
    req = urllib.request.Request(BASE + path, method=method, data=json.dumps(body).encode() if body is not None else None)
    req.add_header("Content-Type", "application/json")
    req.add_header("X-Client-Type", "mobile")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(req) as r:
            raw = r.read()
            return json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        if e.code in ok:
            return None
        raise SystemExit(f"{method} {path} -> {e.code}: {e.read().decode()[:300]}")


today = datetime.now(ZoneInfo(TZ)).date()
d = lambda n: (today + timedelta(days=n)).isoformat()

try:
    res = call("POST", "/auth/register", {"email": EMAIL, "password": PASSWORD, "displayName": "Demo",
                                          "acceptTerms": True, "timezone": TZ, "currency": "CAD"})
except SystemExit as e:
    if "409" not in str(e) and "ALREADY" not in str(e).upper():
        raise
    res = call("POST", "/auth/login", {"email": EMAIL, "password": PASSWORD})
    token = res["accessToken"]
    print(f"Demo user already exists; sign in as {EMAIL}. Nothing seeded.")
    sys.exit(0)

token = res["accessToken"]
call("POST", "/users/me/onboarding/complete")
acct = call("POST", "/accounts", {"name": "Everyday chequing", "type": "CHEQUING", "currency": "CAD",
                                  "currentBalance": "2450.18", "institutionName": "Demo Bank", "mask": "1234"})
call("POST", "/accounts", {"name": "Rainy day savings", "type": "SAVINGS", "currency": "CAD", "currentBalance": "5200.00"})
call("POST", "/accounts", {"name": "Visa", "type": "CREDIT_CARD", "currency": "CAD", "currentBalance": "-320.45"})
call("POST", "/income-sources", {"name": "Paycheque", "type": "EMPLOYMENT", "amount": "2100.00", "amountBasis": "NET",
                                 "accountId": acct["id"], "schedule": {"frequency": "BIWEEKLY", "startDate": d(5)}})
for name, amount, due in [("Rent", "1450.00", 2), ("Phone", "65.00", -1), ("Streaming", "18.99", 9), ("Car insurance", "142.30", 12)]:
    call("POST", "/bills", {"name": name, "amount": amount, "schedule": {"frequency": "MONTHLY", "startDate": d(due)}})
for desc, amount, days_ago, cat in [("Groceries", "84.20", 0, "102"), ("Lunch", "12.50", 0, None), ("Gas", "46.00", 1, None),
                                     ("Pharmacy", "23.75", 2, None), ("Coffee", "4.85", 3, None)]:
    body = {"amount": amount, "description": desc, "transactionDate": d(-days_ago), "accountId": acct["id"]}
    if cat:
        body["categoryId"] = f"00000000-0000-4000-8000-000000000{cat}"
    call("POST", "/transactions", body)
print(f"Seeded demo data. Sign in as {EMAIL} (password in scripts/seed-dev-data.py).")
