"""Zero-intelligence robots against the latent order book of the engine.

Question (jury): the desk trades against a "latent" square-root book (Tóth et al. 2011): the q-th share bought sits at
ask·(1 + κ√q), κ = Y·σ/√V, Y = 1, behind the spread S measured per share (FHT). Is that what a market of real order
flows would give? Robots answer it: a zero-intelligence order flow (Smith, Farmer, Gillemot & Krishnamurthy 2003,
Quantitative Finance 3; Farmer, Patelli & Zovko 2005, PNAS 102) on each share's tick grid, with

  * market orders: rate μ = measured trades per session, size m = measured daily volume V / μ (Mesuré);
  * limit orders: rate α per tick and per side, placed uniformly within W ticks of the opposite best quote;
  * cancellations: each resting order at rate δ (lifetime 1/δ).

α is the only fitted number: it is set so the robots' daily volatility equals the share's measured σ. The order
lifetime 1/δ is not observable in daily data: four values are run (5 min, 30 min, one and five sessions); the result is
reported for each (Conception, with sensitivity). W = 4 daily σ (Conception: farther orders never trade).

Then, without any further fit, two things are read off the robots and compared with what the engine uses:
  1. the mean quoted spread, against the measured spread S of the share;
  2. the impact of a metaorder buying Q = R·V shares over one session, against the engine's Y·σ·√R with Y = 1:
     the exponent of I(R) (0.5 for a square root) and the prefactor Y.

Input: results/stocks_calibration.csv (calibrate.py). Output: results/zi_robots.json. Shares with at least
10 trades per session (38 of 88): below that, an order-by-order session has no meaning (they trade at fixings).
Deterministic: one seed per share and lifetime.
"""
from __future__ import annotations

import json
import math
import sys
import zlib
from multiprocessing import Pool
from pathlib import Path

import numpy as np
import pandas as pd

HERE = Path(__file__).resolve().parent
STEPS = 100                       # time steps per session
BURN = 30                         # sessions discarded before measuring
CAL_DAYS = 160                    # sessions per calibration run
MEASURE_DAYS = 800                # sessions for the final run, each with its metaorder twin
RATIOS = (0.1, 0.25, 0.5, 1.0)    # metaorder size R = Q / V
LIFETIMES = {"5 min": 5 / 300, "30 min": 30 / 300, "1 séance": 1.0, "5 séances": 5.0}  # in sessions (a session ≈ 300 min)
MIN_TRADES = 10.0
SEED = 20261224


def take(book: np.ndarray, start: int, n: int, step: int) -> None:
    """Removes n orders from the book walking from index start in direction step (+1 asks, −1 bids)."""
    i = start
    size = book.size
    while n > 0 and 0 <= i < size:
        k = min(n, int(book[i]))
        book[i] -= k
        n -= k
        i += step


def best(bids: np.ndarray, asks: np.ndarray) -> tuple[int, int]:
    nb = np.flatnonzero(bids)
    na = np.flatnonzero(asks)
    b = int(nb[-1]) if nb.size else -1
    a = int(na[0]) if na.size else bids.size
    return b, a


class Book:
    """The robots' order book on a tick grid recentred on the mid every session (counts of orders of size m)."""

    def __init__(self, alpha: float, delta: float, width: int, rng: np.random.Generator):
        self.width = width
        margin = 4 * width + 50
        self.size = 2 * margin
        self.centre = margin
        self.bids = np.zeros(self.size, dtype=np.int64)
        self.asks = np.zeros(self.size, dtype=np.int64)
        depth0 = alpha / delta
        self.bids[self.centre - width:self.centre] = rng.poisson(depth0, width)
        self.asks[self.centre + 1:self.centre + width + 1] = rng.poisson(depth0, width)
        self.b, self.a = best(self.bids, self.asks)
        self.offset = 0.0

    def copy(self) -> "Book":
        c = object.__new__(Book)
        c.__dict__.update(self.__dict__)
        c.bids = self.bids.copy()
        c.asks = self.asks.copy()
        return c

    def mid(self) -> float:
        return self.offset + (self.a + self.b) / 2

    def recentre(self) -> None:
        shift = int(round((self.a + self.b) / 2)) - self.centre
        if not shift:
            return
        self.bids = np.roll(self.bids, -shift)
        self.asks = np.roll(self.asks, -shift)
        if shift > 0:
            self.bids[-shift:] = 0
            self.asks[-shift:] = 0
        else:
            self.bids[:-shift] = 0
            self.asks[:-shift] = 0
        self.a -= shift
        self.b -= shift
        self.offset += shift


def session(book: Book, mu: float, alpha: float, delta: float, rng: np.random.Generator,
            child: np.ndarray | None = None, sign: int = 1) -> float:
    """Plays one session on book (in place); child: extra market orders of the metaorder per step. Returns the
    mean quoted spread of the session in ticks."""
    dt = 1.0 / STEPS
    p_cancel = 1.0 - math.exp(-delta * dt)
    lam = alpha * dt
    width, size = book.width, book.size
    bids, asks = book.bids, book.asks
    b, a = book.b, book.a
    spread = 0.0
    for k in range(STEPS):
        bids -= rng.binomial(bids, p_cancel)
        asks -= rng.binomial(asks, p_cancel)
        b, a = best(bids, asks)
        if a >= size:
            a = b + 1
        if b < 0:
            b = a - 1
        if rng.random() < 0.5:
            lo = max(a - width, 0)
            bids[lo:a] += rng.poisson(lam, a - lo)
            b, _ = best(bids, asks)
            hi = min(b + width + 1, size)
            asks[b + 1:hi] += rng.poisson(lam, hi - b - 1)
        else:
            hi = min(b + width + 1, size)
            asks[b + 1:hi] += rng.poisson(lam, hi - b - 1)
            _, a = best(bids, asks)
            lo = max(a - width, 0)
            bids[lo:a] += rng.poisson(lam, a - lo)
        b, a = best(bids, asks)
        n_buy = int(rng.poisson(mu / 2 * dt))
        n_sell = int(rng.poisson(mu / 2 * dt))
        if child is not None:
            if sign > 0:
                n_buy += int(child[k])
            else:
                n_sell += int(child[k])
        if n_buy:
            take(asks, a, n_buy, 1)
        if n_sell:
            take(bids, b, n_sell, -1)
        b, a = best(bids, asks)
        if b < 0:
            b = a - 1
        if a >= size:
            a = b + 1
        spread += a - b
    book.b, book.a = b, a
    return spread / STEPS


def simulate(mu: float, alpha: float, delta: float, width: int, days: int, seed: int,
             meta: tuple[float, ...] = ()) -> dict:
    """Runs the robots for BURN + days sessions. Returns the daily mid changes (ticks) and the mean spread (ticks).
    With meta (ratios R), every measured session is also played a second time from the same book with the same random
    numbers plus a metaorder of R·V shares (side alternating): the impact is the difference of the two closes, and the
    game goes on from the session without the metaorder, so no metaorder ever affects another one."""
    rng = np.random.default_rng(seed)
    book = Book(alpha, delta, width, rng)
    daily, spreads = [], []
    impacts: dict[float, list[float]] = {r: [] for r in meta}
    n_meta = 0
    for day in range(BURN + days):
        measuring = day >= BURN
        open_mid = book.mid()
        if meta and measuring:
            r = meta[n_meta % len(meta)]
            sign = 1 if (n_meta // len(meta)) % 2 == 0 else -1
            n_meta += 1
            q = r * mu
            cum = np.floor(np.arange(1, STEPS + 1) * q / STEPS + rng.random())
            child = np.maximum(np.diff(np.concatenate(([0.0], cum))), 0).astype(np.int64)
            state = rng.bit_generator.state
            twin = book.copy()
            session(twin, mu, alpha, delta, rng, child, sign)
            rng.bit_generator.state = state
            s = session(book, mu, alpha, delta, rng)
            impacts[r].append(sign * (twin.mid() - book.mid()))
        else:
            s = session(book, mu, alpha, delta, rng)
        if measuring:
            daily.append(book.mid() - open_mid)
            spreads.append(s)
        book.recentre()
    out = {"daily": np.array(daily), "spread": float(np.mean(spreads)) if spreads else float("nan")}
    if meta:
        out["impacts"] = {r: np.array(v) for r, v in impacts.items()}
    return out


def calibrate_alpha(mu: float, delta: float, width: int, sigma_ticks: float, seed: int) -> tuple[float, float]:
    """α such that the robots' daily σ (ticks) equals the measured one: secant on log σ against log α."""
    def sig(alpha: float) -> float:
        d = simulate(mu, alpha, delta, width, CAL_DAYS, seed)["daily"]
        return float(np.std(d)) if d.size > 1 else float("nan")

    a0 = max(mu / max(sigma_ticks, 0.5), 1e-3)
    s0 = sig(a0)
    a1 = a0 * (s0 / sigma_ticks) ** 2 if s0 > 0 else a0 * 2
    s1 = sig(a1)
    for _ in range(6):
        if not (s0 > 0 and s1 > 0) or abs(math.log(s1 / sigma_ticks)) < 0.03:
            break
        slope = (math.log(s1) - math.log(s0)) / (math.log(a1) - math.log(a0)) if a1 != a0 else -0.5
        if not slope < -0.05:
            slope = -0.5
        a2 = math.exp(math.log(a1) + (math.log(sigma_ticks) - math.log(s1)) / slope)
        a2 = min(max(a2, a1 / 20), a1 * 20)
        a0, s0, a1, s1 = a1, s1, a2, sig(a2)
    return a1, s1


def run_share(row: dict) -> dict:
    tick_rel = row["tick_rel"]
    mu = row["trades_per_year"] / 252.0
    sigma = row["sigma_used"]
    sigma_ticks = sigma / tick_rel
    width = int(max(10, math.ceil(4 * sigma_ticks)))
    result = {"label": row["label"], "ticker": str(row["ticker"]), "liquidity": row["liq_class"],
              "trades_per_session": round(mu, 1), "sigma": round(sigma, 5), "spread_measured": round(row["spread"], 5),
              "tick_rel": round(tick_rel, 6), "by_lifetime": {}}
    for j, (name, life) in enumerate(LIFETIMES.items()):
        seed = SEED + (zlib.crc32(str(row["id"]).encode()) % 100_000) * 10 + j
        delta = 1.0 / life
        alpha, s_cal = calibrate_alpha(mu, delta, width, sigma_ticks, seed)
        m = simulate(mu, alpha, delta, width, MEASURE_DAYS, seed + 1, meta=RATIOS)
        s_sim = float(np.std(m["daily"]))
        imp = {r: float(np.mean(v)) for r, v in m["impacts"].items()}
        se = {r: float(np.std(v) / math.sqrt(max(len(v), 1))) for r, v in m["impacts"].items()}
        rs = np.array(RATIOS)
        iv = np.array([imp[r] for r in RATIOS])
        ok = iv > 0
        exponent = float(np.polyfit(np.log(rs[ok]), np.log(iv[ok]), 1)[0]) if ok.sum() >= 2 else float("nan")
        # prefactor at R = 1 and averaged over R: I / (σ√R), σ in ticks from the same robots
        ys = [imp[r] / (s_sim * math.sqrt(r)) for r in RATIOS] if s_sim > 0 else [float("nan")]
        result["by_lifetime"][name] = {
            "alpha": round(alpha, 4), "sigma_robots": round(s_sim * tick_rel, 5),
            "spread_robots": round(m["spread"] * tick_rel, 5),
            "spread_ticks_robots": round(m["spread"], 3),
            "impact_exponent": round(exponent, 3),
            "Y_by_R": {str(r): round(y, 3) for r, y in zip(RATIOS, ys)},
            "Y_mean": round(float(np.mean(ys)), 3),
            "impact_se_ticks": {str(r): round(se[r], 3) for r in RATIOS},
        }
    print(f"{row['label']}: done", file=sys.stderr, flush=True)
    return result


def main() -> None:
    d = pd.read_csv(HERE / "results" / "stocks_calibration.csv")
    d = d[(d.trades_per_year / 252 >= MIN_TRADES) & d.sigma_used.notna() & d.spread.notna()]
    only = sys.argv[1:]
    if only:
        d = d[d.label.isin(only)]
    rows = d.to_dict("records")
    with Pool(min(14, len(rows))) as pool:
        shares = pool.map(run_share, rows)
    out = {"method": __doc__.strip().split("\n\n")[0], "steps_per_session": STEPS, "measure_days": MEASURE_DAYS,
           "ratios": RATIOS, "lifetimes_sessions": LIFETIMES, "shares": shares}
    name = "zi_robots.json" if not only else "zi_robots_sample.json"
    (HERE / "results" / name).write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"{len(shares)} shares -> results/{name}")


if __name__ == "__main__":
    main()
