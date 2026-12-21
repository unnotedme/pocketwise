#!/usr/bin/env python3
"""
Seeds demo users with sample data on a LOCAL development API.

- demo@pocketwise.test: accounts, income, bills, transactions, budgets and savings goals.
- partner@pocketwise.test: joins the demo user's household "Maple Street"; both share some
  bills, spending and income so the household page and calculator have something to show.

Dev only: refuses to run against anything but localhost. Emails are confirmed through the local
Mailpit API (docker compose). The demo password below is a throwaway test value for local databases,
never a real credential.

Usage:  python3 scripts/seed-dev-data.py [--api http://localhost:8088] [--mailpit http://localhost:8025]
Then sign in (web or mobile) as demo@pocketwise.test or partner@pocketwise.test / pocketwise-demo-pass.
Re-running is safe: existing users are signed in; personal data is seeded only for new users, and the
household only if the demo user isn't in one yet.
"""
import argparse, json, re, sys, time, urllib.error, urllib.request
from datetime import datetime, timedelta
from urllib.parse import quote, urlparse
from zoneinfo import ZoneInfo

DEMO = "demo@pocketwise.test"
PARTNER = "partner@pocketwise.test"
PASSWORD = "pocketwise-demo-pass"
TZ = "America/Halifax"
CAT = lambda n: f"00000000-0000-4000-8000-000000000{n}"
UTILITIES, GROCERIES, DINING, PHONE_INTERNET = CAT(102), CAT(103), CAT(104), CAT(106)

ap = argparse.ArgumentParser()
ap.add_argument("--api", default="http://localhost:8088")
ap.add_argument("--mailpit", default="http://localhost:8025")
args = ap.parse_args()
for url in (args.api, args.mailpit):
    if urlparse(url).hostname not in ("localhost", "127.0.0.1"):
        sys.exit("Refusing to use a non-local server.")
BASE = args.api.rstrip("/") + "/api/v1"
MAILPIT = args.mailpit.rstrip("/")


def http(method, url, body=None, token=None):
    req = urllib.request.Request(url, method=method, data=json.dumps(body).encode() if body is not None else None)
    req.add_header("Content-Type", "application/json")
    req.add_header("X-Client-Type", "mobile")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(req) as r:
        raw = r.read()
        return json.loads(raw) if raw else None


def call(token, method, path, body=None):
    try:
        return http(method, BASE + path, body, token)
    except urllib.error.HTTPError as e:
        raise SystemExit(f"{method} {path} -> {e.code}: {e.read().decode()[:300]}")


def session(email, name):
    """Returns (token, created)."""
    try:
        res = http("POST", BASE + "/auth/register", {"email": email, "password": PASSWORD, "displayName": name,
                                                     "acceptTerms": True, "timezone": TZ, "currency": "CAD"})
        call(res["accessToken"], "POST", "/users/me/onboarding/complete")
        return res["accessToken"], True
    except urllib.error.HTTPError as e:
        if e.code != 409:
            raise SystemExit(f"register {email} -> {e.code}: {e.read().decode()[:300]}")
    return http("POST", BASE + "/auth/login", {"email": email, "password": PASSWORD})["accessToken"], False


def confirm_email(token, email):
    if call(token, "GET", "/users/me")["emailVerified"]:
        return
    call(token, "POST", "/auth/resend-verification")
    for _ in range(40):
        try:
            found = http("GET", f"{MAILPIT}/api/v1/search?query={quote(f'to:{email} subject:Confirm')}")
        except urllib.error.URLError:
            raise SystemExit("Mailpit isn't reachable. Start it with: docker compose up -d mailpit")
        for m in found.get("messages", []):
            text = http("GET", f"{MAILPIT}/api/v1/message/{m['ID']}").get("Text", "")
            match = re.search(r"verify-email\?token=([\w-]+)", text)
            if match:
                try:
                    http("POST", BASE + "/auth/verify-email", {"token": match.group(1)})
                except urllib.error.HTTPError:
                    continue  # an older, already-used link
                if call(token, "GET", "/users/me")["emailVerified"]:
                    return
        time.sleep(0.25)
    raise SystemExit(f"Couldn't confirm {email} through Mailpit.")


today = datetime.now(ZoneInfo(TZ)).date()
d = lambda n: (today + timedelta(days=n)).isoformat()
monthly = lambda n: {"frequency": "MONTHLY", "startDate": d(n)}

# --- Demo user: personal data -------------------------------------------------------------------
demo, demo_new = session(DEMO, "Demo")
if demo_new:
    acct = call(demo, "POST", "/accounts", {"name": "Everyday chequing", "type": "CHEQUING", "currency": "CAD",
                                            "currentBalance": "2450.18", "institutionName": "Demo Bank", "mask": "1234"})
    call(demo, "POST", "/accounts", {"name": "Rainy day savings", "type": "SAVINGS", "currency": "CAD", "currentBalance": "5200.00"})
    call(demo, "POST", "/accounts", {"name": "Visa", "type": "CREDIT_CARD", "currency": "CAD", "currentBalance": "-320.45"})
    call(demo, "POST", "/income-sources", {"name": "Paycheque", "type": "EMPLOYMENT", "amount": "2100.00", "amountBasis": "NET",
                                           "accountId": acct["id"], "schedule": {"frequency": "BIWEEKLY", "startDate": d(5)}})
    for name, amount, due in [("Phone", "65.00", -1), ("Streaming", "18.99", 9), ("Car insurance", "142.30", 12)]:
        call(demo, "POST", "/bills", {"name": name, "amount": amount, "schedule": monthly(due)})
    for desc, amount, days_ago, cat in [("Groceries", "84.20", 0, GROCERIES), ("Lunch", "12.50", 0, DINING), ("Gas", "46.00", 1, None),
                                         ("Pharmacy", "23.75", 2, None), ("Coffee", "4.85", 3, DINING)]:
        body = {"amount": amount, "description": desc, "transactionDate": d(-days_ago), "accountId": acct["id"]}
        if cat:
            body["categoryId"] = cat
        call(demo, "POST", "/transactions", body)
    call(demo, "POST", "/budgets", {"categoryId": DINING, "amount": "150.00"})
    call(demo, "POST", "/budgets", {"amount": "1800.00", "warnAtPercent": 85})
    goal = call(demo, "POST", "/savings-goals", {"name": "Emergency fund", "targetAmount": "6000.00",
                                                 "plannedMonthlyContribution": "200.00"})
    call(demo, "POST", f"/savings-goals/{goal['id']}/contributions", {"amount": "1500.00", "contributedOn": d(-40), "note": "Starting balance"})
    call(demo, "POST", f"/savings-goals/{goal['id']}/contributions", {"amount": "50.00", "contributedOn": d(0)})
    print("Seeded demo user's personal data.")
else:
    print("Demo user already exists; personal data left as is.")

# --- Household with a partner ---------------------------------------------------------------------
if call(demo, "GET", "/household")["household"] is not None:
    print("Demo user is already in a household; nothing more to seed.")
else:
    partner, partner_new = session(PARTNER, "Sam")
    confirm_email(demo, DEMO)
    confirm_email(partner, PARTNER)
    if call(partner, "GET", "/household")["household"] is not None:
        call(partner, "POST", "/household/leave")
    call(demo, "POST", "/household", {"name": "Maple Street"})
    call(demo, "POST", "/household/invitations", {"email": PARTNER})
    invite = next(i for i in call(partner, "GET", "/household")["invitations"] if i["householdName"] == "Maple Street")
    call(partner, "POST", f"/household-invitations/{invite['id']}/accept")
    partner_id = call(partner, "GET", "/users/me")["id"]

    call(demo, "POST", "/bills", {"name": "Rent", "amount": "1450.00", "categoryId": CAT(101), "schedule": monthly(2), "ownership": "SHARED"})
    call(demo, "POST", "/bills", {"name": "Internet", "amount": "90.00", "categoryId": PHONE_INTERNET, "schedule": monthly(6),
                                  "ownership": "SHARED", "responsibleUserId": partner_id})
    call(partner, "POST", "/bills", {"name": "Hydro", "amount": "110.00", "categoryId": UTILITIES, "schedule": monthly(15), "ownership": "SHARED"})
    if partner_new:
        p_acct = call(partner, "POST", "/accounts", {"name": "Chequing", "type": "CHEQUING", "currency": "CAD", "currentBalance": "1800.00"})
        call(partner, "POST", "/income-sources", {"name": "Salary", "type": "EMPLOYMENT", "amount": "1400.00", "amountBasis": "NET",
                                                  "accountId": p_acct["id"], "ownership": "SHARED",
                                                  "schedule": {"frequency": "BIWEEKLY", "startDate": d(3)}})
        call(partner, "POST", "/transactions", {"amount": "96.40", "description": "Weekly groceries", "transactionDate": d(-1),
                                                "accountId": p_acct["id"], "categoryId": GROCERIES, "ownership": "SHARED"})
        call(partner, "POST", "/transactions", {"amount": "32.00", "description": "Haircut", "transactionDate": d(-2),
                                                "accountId": p_acct["id"]})  # private: the demo user never sees this
    demo_income = [s for s in call(demo, "GET", "/income-sources") if s["name"] == "Paycheque"]
    for s in demo_income:
        body = {k: s[k] for k in ("name", "type", "amount", "amountBasis", "accountId", "categoryId", "schedule", "active", "notes")}
        call(demo, "PUT", f"/income-sources/{s['id']}", {**body, "ownership": "SHARED"})
    call(demo, "POST", "/transactions", {"amount": "58.75", "description": "Groceries for the week", "transactionDate": d(0),
                                         "categoryId": GROCERIES, "ownership": "SHARED"})
    call(demo, "POST", "/budgets", {"scope": "HOUSEHOLD", "categoryId": GROCERIES, "amount": "600.00"})
    trip = call(demo, "POST", "/savings-goals", {"scope": "HOUSEHOLD", "name": "Summer trip", "targetAmount": "3000.00",
                                                 "targetDate": d(180), "plannedMonthlyContribution": "300.00"})
    call(demo, "POST", f"/savings-goals/{trip['id']}/contributions", {"amount": "400.00", "contributedOn": d(-10)})
    call(partner, "POST", f"/savings-goals/{trip['id']}/contributions", {"amount": "250.00", "contributedOn": d(-3)})
    print("Seeded household \"Maple Street\" with the partner user.")

print(f"Sign in as {DEMO} or {PARTNER} (password in scripts/seed-dev-data.py).")
