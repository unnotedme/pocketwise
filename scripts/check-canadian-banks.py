#!/usr/bin/env python3
"""
Asks Plaid which major Canadian banks your Plaid keys can connect for transactions. Reads no bank data.

Keys come from the environment only (never pass them as arguments, never commit them):
    PLAID_CLIENT_ID, PLAID_SECRET, PLAID_ENV (sandbox | production)

Usage:  python3 scripts/check-canadian-banks.py
Use production keys for the real answer: Plaid doesn't document whether sandbox lists real banks.
Exit code: 0 all found, 1 some missing, 2 couldn't check.
"""
import json, os, re, sys, urllib.error, urllib.request

# (what we call it, what to search for, what a matching name contains)
BANKS = [
    ("RBC Royal Bank", "RBC", r"\brbc\b|royal bank of canada"),
    ("TD Canada Trust", "TD Canada Trust", r"\btd\b.*(canada|trust)"),
    ("Scotiabank", "Scotiabank", r"scotia ?bank|bank of nova scotia"),
    ("BMO Bank of Montreal", "BMO", r"\bbmo\b|bank of montreal"),
    ("CIBC", "CIBC", r"\bcibc\b"),
    ("National Bank of Canada", "National Bank of Canada", r"national bank of canada|banque nationale"),
    ("Desjardins", "Desjardins", r"desjardins"),
    ("Tangerine", "Tangerine", r"tangerine"),
    ("Simplii Financial", "Simplii", r"simplii"),
    ("EQ Bank", "EQ Bank", r"\beq bank\b|equitable bank"),
    ("Laurentian Bank", "Laurentian", r"laurentian|laurentienne"),
    ("ATB Financial", "ATB", r"\batb\b"),
]
HOSTS = {"sandbox": "https://sandbox.plaid.com", "production": "https://production.plaid.com"}


def matches(pattern, institutions):
    return [i["name"] for i in institutions if re.search(pattern, i["name"], re.I)]


def search(host, client_id, secret, query):
    body = {"client_id": client_id, "secret": secret, "query": query, "country_codes": ["CA"],
            "products": ["transactions"]}
    req = urllib.request.Request(host + "/institutions/search", json.dumps(body).encode(),
                                 {"Content-Type": "application/json", "Plaid-Version": "2020-09-14"})
    with urllib.request.urlopen(req, timeout=20) as res:
        return json.load(res)["institutions"]


def main():
    client_id, secret = os.environ.get("PLAID_CLIENT_ID"), os.environ.get("PLAID_SECRET")
    env = os.environ.get("PLAID_ENV", "sandbox").lower()
    if not client_id or not secret or env not in HOSTS:
        print("Set PLAID_CLIENT_ID, PLAID_SECRET and PLAID_ENV (sandbox or production) first.", file=sys.stderr)
        return 2
    missing = 0
    print(f"Plaid {env}: Canadian banks that support transactions\n")
    for label, query, pattern in BANKS:
        try:
            found = matches(pattern, search(HOSTS[env], client_id, secret, query))
        except urllib.error.HTTPError as e:
            try:
                code = json.load(e).get("error_code", e.code)
            except ValueError:
                code = e.code
            print(f"Plaid refused the request: {code}", file=sys.stderr)
            return 2
        except OSError as e:
            print(f"Couldn't reach Plaid: {type(e).__name__}", file=sys.stderr)
            return 2
        missing += not found
        print(f"  {'yes' if found else 'NO ':<4} {label:<26} {', '.join(found)}")
    print(f"\n{len(BANKS) - missing} of {len(BANKS)} found." + (" Sandbox may not list real banks; repeat with production keys." if env == "sandbox" else ""))
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main())
