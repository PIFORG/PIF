"""Measurement 3b: half-spread of SPY options by option price (mid), monthly-like expiries (14 to 100 calendar
days), strikes within ±10 % of spot, one snapshot of the free indicative feed. Used as the market maker's quote."""
import datetime as dt, json, statistics as st, sys, time, urllib.parse, urllib.request

env = {}
for line in open(sys.argv[1], encoding="utf-8"):
    if "=" in line and not line.lstrip().startswith("#"):
        k, v = line.split("=", 1)
        env[k.strip()] = v.strip().strip('"').strip("'")
H = {"APCA-API-KEY-ID": env["ALPACA_API_KEY_ID"], "APCA-API-SECRET-KEY": env["ALPACA_API_SECRET_KEY"]}
spot, today = float(sys.argv[2]), dt.date.fromisoformat(sys.argv[3])
base = ("https://data.alpaca.markets/v1beta1/options/snapshots/SPY?feed=indicative&limit=1000"
        f"&strike_price_gte={spot * 0.9:.0f}&strike_price_lte={spot * 1.1:.0f}"
        f"&expiration_date_gte={today + dt.timedelta(days=14)}&expiration_date_lte={today + dt.timedelta(days=100)}")
snaps, token = {}, None
while True:
    url = base + (f"&page_token={urllib.parse.quote(token)}" if token else "")
    body = json.load(urllib.request.urlopen(urllib.request.Request(url, headers=H), timeout=30))
    snaps.update(body.get("snapshots", {}))
    token = body.get("next_page_token")
    time.sleep(0.35)
    if not token:
        break
EDGES = [0, 0.5, 1, 2, 5, 10, 20, 50, 1e9]
cells = {}
for sym, v in snaps.items():
    q = v.get("latestQuote") or {}
    bid, ask = q.get("bp"), q.get("ap")
    if not bid or not ask or ask <= bid:
        continue
    mid = (bid + ask) / 2
    for lo, hi in zip(EDGES, EDGES[1:]):
        if lo <= mid < hi:
            cells.setdefault((lo, hi), []).append((ask - bid) / 2)
print("contracts", len(snaps), "spot", spot, "date", today)
print("mid from | mid to | n | median half-spread $ | p25 | p75")
for (lo, hi), xs in sorted(cells.items()):
    xs.sort()
    print(lo, hi if hi < 1e9 else "inf", len(xs), f"{st.median(xs):.3f}", f"{xs[len(xs) // 4]:.3f}", f"{xs[3 * len(xs) // 4]:.3f}")
