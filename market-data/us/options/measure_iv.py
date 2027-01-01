"""Measurement 2: ATM implied volatility of SPY monthly options (about 30 days) against the Cboe indices, 2024-2026.

For each Wednesday session from 2024-02-14, the monthly expiry (3rd Friday; the day before when the market is
closed) nearest to 30 calendar days, the strike nearest the SPY close; implied volatility of the call and of the put
from their daily close (Alpaca historical option bars), averaged (the timing error of the two closes cancels to first
order). r = DTB3 of the day, q = trailing 12-month dividends. Output: one CSV row per date.
"""
import csv, datetime as dt, json, os, sys, time, urllib.request
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from optlib import HERE, load, rate_continuous, trailing_dividend_yield, implied_vol, vix_at, third_friday, last_on_or_before

env = {}
for line in open(sys.argv[1], encoding="utf-8"):
    if "=" in line and not line.lstrip().startswith("#"):
        k, v = line.split("=", 1)
        env[k.strip()] = v.strip().strip('"').strip("'")
HEADERS = {"APCA-API-KEY-ID": env["ALPACA_API_KEY_ID"], "APCA-API-SECRET-KEY": env["ALPACA_API_SECRET_KEY"]}

spy, macro, divs = load()
sessions = sorted(spy)
closed = {dt.date(2025, 4, 18)}  # Good Friday on a 3rd Friday


def expiry(year, month):
    f = third_friday(year, month)
    while f in closed or (f.weekday() >= 5):
        f -= dt.timedelta(days=1)
    return f


def occ(exp, cp, strike):
    return f"SPY{exp:%y%m%d}{cp}{int(round(strike * 1000)):08d}"


rows = []
for day in sessions:
    if day < dt.date(2024, 2, 14) or day.weekday() != 2:
        continue
    s = spy[day][3]
    cands = []
    for k in range(0, 3):
        m = day.month + k
        y = day.year + (m - 1) // 12
        m = (m - 1) % 12 + 1
        e = expiry(y, m)
        if e > day:
            cands.append(e)
    exp = min(cands, key=lambda e: abs((e - day).days - 30))
    days = (exp - day).days
    strike = round(s)
    syms = [occ(exp, "C", strike), occ(exp, "P", strike)]
    url = ("https://data.alpaca.markets/v1beta1/options/bars?timeframe=1Day&symbols=" + ",".join(syms)
           + f"&start={day}&end={day}")
    req = urllib.request.Request(url, headers=HEADERS)
    try:
        bars = json.load(urllib.request.urlopen(req, timeout=30)).get("bars", {})
    except Exception as e:  # keep going, the row is reported as missing
        bars, err = {}, str(e)
    time.sleep(0.35)
    r = rate_continuous(last_on_or_before(macro["DTB3"], day))
    q = trailing_dividend_yield(divs, day, s)
    t = days / 365
    ivs = {}
    for cp, sym in zip("CP", syms):
        b = bars.get(sym)
        if b:
            ivs[cp] = implied_vol(cp, b[0]["c"], s, strike, t, r, q)
            ivs[cp + "n"] = b[0]["n"]
    if ivs.get("C") and ivs.get("P"):
        atm = (ivs["C"] + ivs["P"]) / 2
        vix_t = vix_at(macro, day, days)
        prev = sessions[sessions.index(day) - 1]
        rows.append({
            "date": day, "expiry": exp, "days": days, "spot": s, "strike": strike, "r": round(r, 5), "q": round(q, 5),
            "iv_call": round(ivs["C"], 5), "iv_put": round(ivs["P"], 5), "iv_atm": round(atm, 5),
            "trades_call": ivs["Cn"], "trades_put": ivs["Pn"],
            "vix": macro["VIX"][day], "vix_eve": macro["VIX"][prev],
            "vix_term": round(vix_t * 100, 3), "vix_term_eve": round(vix_at(macro, prev, days + (day - prev).days) * 100, 3),
        })
    else:
        print("missing", day, syms, {k: v for k, v in ivs.items()}, file=sys.stderr)

with open(os.path.join(HERE, "iv_vs_vix.csv"), "w", newline="") as f:
    w = csv.DictWriter(f, fieldnames=list(rows[0]))
    w.writeheader()
    w.writerows(rows)
print("rows", len(rows))
