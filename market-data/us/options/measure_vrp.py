"""Measurement 4: volatility of the model (0.838 x VIX of the eve) against the session's Parkinson volatility and the
close-to-close volatility of the 21 following replayed sessions, 2018-2026."""
import math, os, statistics as st, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from optlib import load

RATIO = 0.838  # measure_iv.py: median IV ATM / Cboe term structure, 2024-2026
spy, macro, divs = load()
days = sorted(spy)
rows = []
for i in range(1, len(days) - 21):
    d, prev = days[i], days[i - 1]
    o, h, l, c = spy[d]
    park = math.sqrt(math.log(h / l) ** 2 / (4 * math.log(2)) * 252)
    vix_eve = macro["VIX"][prev] / 100
    fwd = [math.log(spy[days[j]][3] / spy[days[j - 1]][3]) for j in range(i, i + 21)]
    rows.append((d, park, vix_eve, RATIO * vix_eve, math.sqrt(sum(x * x for x in fwd) / 21 * 252)))


def line(label, rs):
    print(label, *(f"{st.median(r[k] for r in rs) * 100:.1f}" for k in (1, 2, 3, 4)),
          f"{sum(1 for r in rs if r[3] > r[4]) / len(rs) * 100:.0f}%",
          f"{st.mean(r[3] ** 2 - r[4] ** 2 for r in rs) * 100:.2f}")


print("year | Parkinson | VIX eve | model sigma | realised 21 next | share model > realised | mean variance gap x100")
for y in range(2018, 2027):
    rs = [r for r in rows if r[0].year == y]
    if rs:
        line(y, rs)
line("all", rows)
