"""Measurement 5: early-exercise premium of an American SPY put (CRR tree, 800 steps) over the European
Black-Scholes price with continuous dividend yield q = 1.25 %, spot 730 $."""
import os, statistics as st, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from optlib import bs, crr

S0, q = 730.0, 0.0125
res = []
for r in (0.02, 0.05):
    for sigma in (0.12, 0.30):
        for days in (30, 91):
            for m in (0.85, 0.90, 0.95, 0.98, 1.00, 1.02, 1.05, 1.10, 1.15):
                k, t = round(S0 * m), days / 365
                eu = bs("P", S0, k, t, r, q, sigma)
                am = crr("P", S0, k, t, r, q, sigma, n=800)
                res.append((r, am - eu, (am - eu) / eu if eu > 0.01 else None))
for r in (0.02, 0.05):
    sub = [x for x in res if x[0] == r]
    print(f"r={r}: premium median {st.median(x[1] for x in sub):.3f} $, max {max(x[1] for x in sub):.3f} $; "
          f"in % median {st.median(x[2] for x in sub if x[2] is not None) * 100:.2f} %, "
          f"max {max(x[2] for x in sub if x[2] is not None) * 100:.2f} %")
