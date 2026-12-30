"""Measurement 3: relative half-spread of SPY options by moneyness and maturity, from one snapshot of the free
indicative feed (all contracts with strikes within ±10 % of spot and expiries up to 100 calendar days)."""
import datetime as dt, json, os, statistics as st, sys, time, urllib.parse, urllib.request

env = {}
for line in open(sys.argv[1], encoding="utf-8"):
    if "=" in line and not line.lstrip().startswith("#"):
        k, v = line.split("=", 1)
        env[k.strip()] = v.strip().strip('"').strip("'")
H = {"APCA-API-KEY-ID": env["ALPACA_API_KEY_ID"], "APCA-API-SECRET-KEY": env["ALPACA_API_SECRET_KEY"]}
spot = float(sys.argv[2])
today = dt.date.fromisoformat(sys.argv[3])

def get(url):
    return json.load(urllib.request.urlopen(urllib.request.Request(url, headers=H), timeout=30))

snaps, token = {}, None
base = ("https://data.alpaca.markets/v1beta1/options/snapshots/SPY?feed=indicative&limit=1000"
        f"&strike_price_gte={spot*0.9:.0f}&strike_price_lte={spot*1.1:.0f}"
        f"&expiration_date_lte={today + dt.timedelta(days=100)}")
while True:
    body = get(base + (f"&page_token={urllib.parse.quote(token)}" if token else ""))
    snaps.update(body.get("snapshots", {}))
    token = body.get("next_page_token")
    time.sleep(0.35)
    if not token:
        break

M_BUCKETS = [(0.90, 0.95), (0.95, 0.99), (0.99, 1.01), (1.01, 1.05), (1.05, 1.101)]
T_BUCKETS = [(0, 7), (8, 21), (22, 45), (46, 100)]
cells = {}
for sym, v in snaps.items():
    q = v.get("latestQuote") or {}
    bid, ask = q.get("bp"), q.get("ap")
    if not bid or not ask or ask <= bid:
        continue
    exp = dt.datetime.strptime(sym[3:9], "%y%m%d").date()
    cp, strike = sym[9], int(sym[10:]) / 1000
    days = (exp - today).days
    m = strike / spot
    mid = (bid + ask) / 2
    for mb in M_BUCKETS:
        for tb in T_BUCKETS:
            if mb[0] <= m < mb[1] and tb[0] <= days <= tb[1]:
                cells.setdefault((mb, tb), []).append(((ask - bid) / 2 / mid, (ask - bid) / 2))
print("contracts", len(snaps), "spot", spot)
print("moneyness K/S | days | n | median half-spread % of mid | median half-spread $")
for mb in M_BUCKETS:
    for tb in T_BUCKETS:
        xs = cells.get((mb, tb))
        if xs:
            print(f"{mb[0]:.2f}-{min(mb[1],1.10):.2f} | {tb[0]}-{tb[1]} | {len(xs)} | "
                  f"{st.median(x[0] for x in xs)*100:.2f} | {st.median(x[1] for x in xs):.3f}")
