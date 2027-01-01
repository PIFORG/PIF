"""Shared inputs and Black-Scholes helpers for the option measurements (read from the exports of pif.market)."""
#
# Inputs: three exports of pif.market written next to this file (psql -At -F,):
#   spy_ohlc.csv  session_date, open, high, low, close (thousandths) of ALPACA_SIP_EOD / SPY
#   macro.csv     series_id, obs_date, value_numeric for VIX, VIX9D, VIX3M, DTB3
#   spy_divs.csv  ex_date, amount_millimes of market_dividends / SPY
import bisect, csv, datetime as dt, math, os

HERE = os.path.dirname(os.path.abspath(__file__))
D = dt.date.fromisoformat


def load():
    spy = {}
    for r in csv.reader(open(os.path.join(HERE, "spy_ohlc.csv"))):
        spy[D(r[0])] = tuple(int(x) / 1000 for x in r[1:5])  # open, high, low, close
    macro = {}
    for s, d, v in csv.reader(open(os.path.join(HERE, "macro.csv"))):
        macro.setdefault(s, {})[D(d)] = float(v)
    divs = [(D(d), int(a) / 1000) for d, a in csv.reader(open(os.path.join(HERE, "spy_divs.csv")))]
    return spy, macro, divs


def last_on_or_before(series, day):
    keys = sorted(series)
    i = bisect.bisect_right(keys, day) - 1
    return series[keys[i]] if i >= 0 else None


def rate_continuous(dtb3_pct):
    """DTB3 is a discount rate on a 91-day bill (actual/360). Bond-equivalent yield, then continuous rate."""
    d = dtb3_pct / 100
    price = 1 - d * 91 / 360
    return math.log(1 / price) / (91 / 365)


def trailing_dividend_yield(divs, day, spot):
    """Dividends with ex-date in the 12 months up to the day, over the spot: continuous q = -ln(1 - D/S)."""
    start = day - dt.timedelta(days=365)
    total = sum(a for d, a in divs if start < d <= day)
    return -math.log(1 - total / spot)


def ncdf(x):
    return 0.5 * math.erfc(-x / math.sqrt(2))


def bs(cp, s, k, t, r, q, sigma):
    if t <= 0 or sigma <= 0:
        return max(0.0, (s - k) if cp == "C" else (k - s))
    v = sigma * math.sqrt(t)
    d1 = (math.log(s / k) + (r - q + sigma * sigma / 2) * t) / v
    d2 = d1 - v
    if cp == "C":
        return s * math.exp(-q * t) * ncdf(d1) - k * math.exp(-r * t) * ncdf(d2)
    return k * math.exp(-r * t) * ncdf(-d2) - s * math.exp(-q * t) * ncdf(-d1)


def implied_vol(cp, price, s, k, t, r, q):
    lo, hi = 1e-4, 5.0
    if price <= bs(cp, s, k, t, r, q, lo) or price >= bs(cp, s, k, t, r, q, hi):
        return None
    for _ in range(100):
        mid = (lo + hi) / 2
        if bs(cp, s, k, t, r, q, mid) > price:
            hi = mid
        else:
            lo = mid
    return (lo + hi) / 2


def crr(cp, s, k, t, r, q, sigma, n=1000, american=True):
    dt_ = t / n
    u = math.exp(sigma * math.sqrt(dt_))
    d = 1 / u
    p = (math.exp((r - q) * dt_) - d) / (u - d)
    disc = math.exp(-r * dt_)
    payoff = (lambda x: max(0.0, x - k)) if cp == "C" else (lambda x: max(0.0, k - x))
    values = [payoff(s * u ** j * d ** (n - j)) for j in range(n + 1)]
    for i in range(n - 1, -1, -1):
        for j in range(i + 1):
            cont = disc * (p * values[j + 1] + (1 - p) * values[j])
            values[j] = max(cont, payoff(s * u ** j * d ** (i - j))) if american else cont
    return values[0]


def vix_at(macro, day, days):
    """Cboe term structure at a horizon in calendar days: linear in total variance between VIX9D (9), VIX (30)
    and VIX3M (93 calendar days); flat outside."""
    pts = [(9, macro["VIX9D"].get(day)), (30, macro["VIX"].get(day)), (93, macro["VIX3M"].get(day))]
    if any(v is None for _, v in pts):
        return None
    pts = [(t, (v / 100) ** 2 * t) for t, v in pts]
    if days <= pts[0][0]:
        return math.sqrt(pts[0][1] / pts[0][0])
    if days >= pts[-1][0]:
        return math.sqrt(pts[-1][1] / pts[-1][0])
    for (t0, w0), (t1, w1) in zip(pts, pts[1:]):
        if t0 <= days <= t1:
            w = w0 + (w1 - w0) * (days - t0) / (t1 - t0)
            return math.sqrt(w / days)


def third_friday(year, month):
    d = dt.date(year, month, 1)
    d += dt.timedelta(days=(4 - d.weekday()) % 7)
    return d + dt.timedelta(days=14)
