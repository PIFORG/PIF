"""
Calibration of the simulator's market parameters on the real BVMT daily data (schema `market`).

Read-only: the database is only queried (psql \\copy to a temporary file). Nothing is written to it.
Outputs: results/calibration.json (every number), results/calibration.md (tables, in French) and
backend/src/main/resources/market/bvmt-regimes.csv (the Hamilton regime of every session, read by the rooms).

Usage (from the repository root):  python market-data/calibration/calibrate.py
Requirements: Python 3.10+, numpy, scipy, pandas; psql (PostgreSQL client). DATABASE_URL is read from backend/.env.
Environment overrides: PSQL (path to psql), CALIB_SEED (bootstrap seed, default 20261222).

Each block below is one step of the calibration plan in
docs/recherche/Justification mathématique du simulateur.md (section "Plan de calibrage").
"""
from __future__ import annotations

import json
import math
import os
import shutil
import subprocess
import sys
import tempfile
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import unquote, urlparse

import numpy as np
import pandas as pd
from scipy import optimize, stats
from scipy.special import gammaln

ROOT = Path(__file__).resolve().parents[2]
OUT = Path(__file__).resolve().parent / "results"
BACKEND_MARKET = Path(__file__).resolve().parents[2] / "backend" / "src" / "main" / "resources" / "market"
SEED = int(os.environ.get("CALIB_SEED", "20261222"))

# Samples: one continuous calibration period, the COVID crash of 2020 included (the 2020-2021 equities were imported
# from the CMF files on 23/12/2026: market-data/cmf/ingest-cmf-2020-2021.mjs), validation on the later sessions.
CALIB = [("2018-01-01", "2023-12-31")]
VALID = [("2024-01-01", "2026-12-31")]
EQUITY_GROUPS = ("11", "12", "13", "99")  # 11 continuous, 12/13 fixing, 99 other listed shares
TICK_TND = 0.010                           # BVMT tick for shares quoted in dinars
LIMIT_OLD, LIMIT_NEW = 0.0609, 0.06        # max daily move: old regime (two 3 % steps) / 2023 regime
LIMIT_SWITCH = "2023-10-01"                # Règlement de parquet, October 2023
# COVID regime: static thresholds halved to 3 % from 18/03/2020 (BVMT notice of 18/03/2020), usual rules again on
# 08/06/2020 (notice of 04/06/2020); BvmtReplay.COVID_REGIME_FROM / UNTIL
COVID_FROM, COVID_UNTIL, LIMIT_COVID = "2020-03-18", "2020-06-08", 0.03
MAX_GAP = 10                               # sessions; a longer gap breaks a series (a share suspended for long)
Y_IMPACT = 1.0                             # square-root impact coefficient: design parameter (family C)


# --------------------------------------------------------------------------- data access
def database_url() -> str:
    env = ROOT / "backend" / ".env"
    for line in env.read_text(encoding="utf-8").splitlines():
        if line.startswith("DATABASE_URL="):
            return line.split("=", 1)[1].strip().strip('"')
    raise SystemExit("DATABASE_URL not found in backend/.env")


def psql_path() -> str:
    if os.environ.get("PSQL"):
        return os.environ["PSQL"]
    found = shutil.which("psql")
    if found:
        return found
    default = Path("C:/Program Files/PostgreSQL/17/bin/psql.exe")
    if default.exists():
        return str(default)
    raise SystemExit("psql not found: set PSQL")


def query_csv(sql: str, tmp: Path, name: str) -> pd.DataFrame:
    u = urlparse(database_url())
    env = dict(os.environ, PGPASSWORD=unquote(u.password or ""))
    target = (tmp / f"{name}.csv").as_posix()
    cmd = [psql_path(), "-h", u.hostname or "localhost", "-p", str(u.port or 5432), "-U", unquote(u.username or ""),
           "-d", u.path.lstrip("/"), "-w", "-v", "ON_ERROR_STOP=1",
           "-c", f"\\copy ({sql}) to '{target}' with csv header"]
    subprocess.run(cmd, env=env, check=True, stdin=subprocess.DEVNULL, capture_output=True)
    text_cols = {"sym", "isin", "name", "tsym", "grp", "q"}
    df = pd.read_csv(target, dtype={c: str for c in text_cols}, keep_default_na=False, na_values={"o": [""], "h": [""]})
    for col in text_cols & set(df.columns):
        df[col] = df[col].fillna("").astype(str)
    return df


def load(tmp: Path) -> tuple[pd.DataFrame, pd.DatetimeIndex]:
    groups = ",".join(f"'{g}'" for g in EQUITY_GROUPS)
    bars = query_csv(
        "select b.source_symbol sym, coalesce(e.isin,'') isin, e.name, e.trading_symbol tsym, "
        "e.metadata->>'group' grp, b.session_date d, b.open_millimes o, b.high_millimes h, b.low_millimes l, "
        "b.close_millimes c, coalesce(b.volume,0) v, coalesce(b.turnover_millimes,0) tov, "
        "coalesce(b.trade_count,0) n, b.quality_flag q "
        "from market.market_price_bars b join market.market_instruments_ext e using (source_symbol) "
        f"where e.metadata->>'group' in ({groups})", tmp, "bars")
    cal = query_csv("select distinct session_date d from market.market_price_bars order by 1", tmp, "calendar")
    return bars, pd.DatetimeIndex(pd.to_datetime(cal["d"]))


# --------------------------------------------------------------------------- step 1-2: calendar and clean returns
def canonical_ids(bars: pd.DataFrame) -> pd.DataFrame:
    """Old 6-digit BVMT codes (2018-2019) map to ISIN 'TN000' + code + check digit (2022+)."""
    isins = bars.loc[bars["isin"].str.startswith("TN000"), ["isin", "name", "tsym"]].drop_duplicates("isin")
    by_code = {i[5:11]: i for i in isins["isin"]}
    names = dict(zip(isins["isin"], isins["name"]))
    tsyms = dict(zip(isins["isin"], isins["tsym"]))

    def cid(row):
        if row["isin"]:
            return row["isin"]
        return by_code.get(str(row["sym"]).zfill(6), str(row["sym"]))

    bars = bars.copy()
    bars["id"] = bars.apply(cid, axis=1)
    bars["label"] = bars["id"].map(names).fillna(bars["name"])
    bars["ticker"] = bars["id"].map(tsyms).fillna(bars["tsym"].astype(str))
    return bars


def prepare(bars: pd.DataFrame, cal: pd.DatetimeIndex) -> pd.DataFrame:
    b = canonical_ids(bars)
    b["d"] = pd.to_datetime(b["d"])
    for col in ("o", "h", "l", "c", "tov"):
        b[col] = b[col] / 1000.0  # millimes -> TND
    b = b[b["c"] > 0].sort_values(["id", "d"]).drop_duplicates(["id", "d"], keep="last")
    idx = pd.Series(np.arange(len(cal)), index=cal)
    b["idx"] = b["d"].map(idx)
    # group of the most recent segment (official classification today)
    b["grp_now"] = b.groupby("id")["grp"].transform("last").astype(str)
    g = b.groupby("id")
    b["c_prev"] = g["c"].shift(1)
    b["k"] = b["idx"] - g["idx"].shift(1)
    b["r"] = np.log(b["c"] / b["c_prev"])
    b.loc[(b["k"] > MAX_GAP) | b["k"].isna(), "r"] = np.nan          # no return across a long suspension
    b["traded"] = b["v"] > 0
    b["hl_ok"] = (b["h"] >= b["l"]) & (b["h"] > 0) & (b["l"] > 0) & (b["c"] <= b["h"] * 1.0000001) & (b["c"] >= b["l"] * 0.9999999)
    b["open_ok"] = b["hl_ok"] & (b["o"] > 0) & (b["o"] <= b["h"]) & (b["o"] >= b["l"])
    # step 3: moves beyond the regulatory daily limit -> corporate action or data error, excluded
    limit = np.where(b["d"] < pd.Timestamp(LIMIT_SWITCH), LIMIT_OLD, LIMIT_NEW)
    covid = (b["d"] >= pd.Timestamp(COVID_FROM)) & (b["d"] < pd.Timestamp(COVID_UNTIL))
    limit = np.where(covid, LIMIT_COVID, limit)
    # limits are on the price: ln(1 - limit) <= r <= ln(1 + limit)
    b["beyond_limit"] = (b["k"] == 1) & ((b["r"] > np.log1p(limit) + 0.0015) | (b["r"] < np.log1p(-limit) - 0.0015))
    b["r_clean"] = b["r"].where(~b["beyond_limit"])
    # trade-to-trade return normalised by the number of sessions elapsed (volatility of thin stocks)
    t = b[b["traded"]].copy()
    gt = t.groupby("id")
    t["k_tt"] = t["idx"] - gt["idx"].shift(1)
    t["r_tt"] = np.log(t["c"] / gt["c"].shift(1))
    t.loc[(t["k_tt"] > 3 * MAX_GAP) | t["k_tt"].isna(), "r_tt"] = np.nan
    t["r_tt_norm"] = t["r_tt"] / np.sqrt(t["k_tt"])
    b = b.merge(t[["id", "d", "r_tt", "r_tt_norm", "k_tt"]], on=["id", "d"], how="left")
    return b


def in_sample(d: pd.Series, windows) -> pd.Series:
    m = pd.Series(False, index=d.index)
    for a, z in windows:
        m |= (d >= pd.Timestamp(a)) & (d <= pd.Timestamp(z))
    return m


def segments(dates: pd.DatetimeIndex, cal: pd.DatetimeIndex) -> list[np.ndarray]:
    """Index positions split wherever consecutive dates are more than MAX_GAP sessions apart."""
    pos = pd.Series(np.arange(len(cal)), index=cal).reindex(dates).to_numpy()
    cuts = np.where(np.diff(pos) > MAX_GAP)[0] + 1
    return np.split(np.arange(len(dates)), cuts)


# --------------------------------------------------------------------------- statistics helpers
def ljung_box(x: np.ndarray, lags: int) -> tuple[float, float]:
    x = x[~np.isnan(x)] - np.nanmean(x)
    n = len(x)
    den = np.sum(x * x)
    q = sum((np.sum(x[k:] * x[:-k]) / den) ** 2 / (n - k) for k in range(1, lags + 1)) * n * (n + 2)
    return float(q), float(stats.chi2.sf(q, lags))


def arch_lm(x: np.ndarray, q: int) -> tuple[float, float]:
    e2 = (x[~np.isnan(x)] - np.nanmean(x)) ** 2
    y = e2[q:]
    X = np.column_stack([np.ones(len(y))] + [e2[q - j:-j] for j in range(1, q + 1)])
    beta, *_ = np.linalg.lstsq(X, y, rcond=None)
    resid = y - X @ beta
    r2 = 1 - resid.var() / y.var()
    stat = len(y) * r2
    return float(stat), float(stats.chi2.sf(stat, q))


def acf(x: np.ndarray, lag: int) -> float:
    x = x[~np.isnan(x)]
    x = x - x.mean()
    return float(np.sum(x[lag:] * x[:-lag]) / np.sum(x * x))


def variance_ratio(x: np.ndarray, q: int) -> dict:
    """Lo-MacKinlay (1988) with overlapping q-sums; z (homoskedastic) and z* (heteroskedasticity-robust)."""
    x = x[~np.isnan(x)]
    T = len(x)
    mu = x.mean()
    d = x - mu
    var1 = np.sum(d * d) / (T - 1)
    sums = np.convolve(x, np.ones(q), "valid")
    m = q * (T - q + 1) * (1 - q / T)
    varq = np.sum((sums - q * mu) ** 2) / m
    vr = varq / var1
    z = (vr - 1) / math.sqrt(2 * (2 * q - 1) * (q - 1) / (3 * q * T))
    den = np.sum(d * d) ** 2
    theta = sum((2 * (q - j) / q) ** 2 * (T * np.sum(d[j:] ** 2 * d[:-j] ** 2) / den) for j in range(1, q))
    zs = (vr - 1) * math.sqrt(T) / math.sqrt(theta)
    return {"q": q, "VR": vr, "z": z, "z_robust": zs, "p_robust": float(2 * stats.norm.sf(abs(zs)))}


def hill(x: np.ndarray, frac: float = 0.05) -> float:
    a = np.sort(np.abs(x[~np.isnan(x)]))[::-1]
    k = max(10, int(frac * len(a)))
    return float(1.0 / np.mean(np.log(a[:k] / a[k])))


def describe(x: np.ndarray, per_year: float) -> dict:
    x = x[~np.isnan(x)]
    lb_r, p_r = ljung_box(x, 10)
    lb_a, p_a = ljung_box(np.abs(x), 10)
    lm, p_lm = arch_lm(x, 5)
    jb = stats.jarque_bera(x)
    abs_acf = [acf(np.abs(x), k) for k in range(1, 51)]
    lags = np.arange(1, 51)
    pos = np.array(abs_acf) > 0
    slope = np.polyfit(np.log(lags[pos]), np.log(np.array(abs_acf)[pos]), 1)[0] if pos.sum() > 5 else float("nan")
    return {
        "n": int(len(x)), "mean": float(x.mean()), "sd": float(x.std(ddof=1)),
        "vol_annual": float(x.std(ddof=1) * math.sqrt(per_year)),
        "skew": float(stats.skew(x)), "kurtosis": float(stats.kurtosis(x, fisher=False)),
        "jarque_bera": float(jb.statistic), "jb_p": float(jb.pvalue),
        "rho1": acf(x, 1), "rho2": acf(x, 2), "rho5": acf(x, 5),
        "ljung_box_r_10": lb_r, "lb_r_p": p_r, "ljung_box_abs_10": lb_a, "lb_abs_p": p_a,
        "arch_lm_5": lm, "arch_lm_p": p_lm,
        "acf_abs_1": abs_acf[0], "acf_abs_10": abs_acf[9], "acf_abs_50": abs_acf[49],
        "acf_abs_decay_exponent": float(-slope),
        "hill_tail_index_5pct": hill(x),
        "vr": [variance_ratio(x, q) for q in (2, 5, 10)],
        "share_zero": float(np.mean(x == 0)),
    }


def spearman(a, b) -> float:
    s = pd.DataFrame({"a": a, "b": b}).dropna()
    return float(stats.spearmanr(s["a"], s["b"]).statistic) if len(s) > 5 else float("nan")


def numerical_hessian(f, x, eps=1e-4):
    n = len(x)
    h = np.zeros((n, n))
    for i in range(n):
        for j in range(i, n):
            xpp = x.copy(); xpp[i] += eps; xpp[j] += eps
            xpm = x.copy(); xpm[i] += eps; xpm[j] -= eps
            xmp = x.copy(); xmp[i] -= eps; xmp[j] += eps
            xmm = x.copy(); xmm[i] -= eps; xmm[j] -= eps
            h[i, j] = h[j, i] = (f(xpp) - f(xpm) - f(xmp) + f(xmm)) / (4 * eps * eps)
    return h


# --------------------------------------------------------------------------- step 8: AR(1)-GARCH(1,1)
@dataclass
class GarchFit:
    name: str
    params: dict
    se: dict
    loglik: float
    aic: float
    bic: float
    persistence: float
    half_life: float
    sigma_long_daily: float
    lb_z2_p: float


def garch_fit(segs: list[np.ndarray], dist: str, gjr: bool) -> GarchFit:
    """r_t = c + phi r_{t-1} + e_t ; s2_t = w + a e2_{t-1} + g e2_{t-1} 1[e<0] + b s2_{t-1}. Returns in %."""
    segs = [s * 100.0 for s in segs if len(s) > 30]
    allr = np.concatenate(segs)
    v0 = allr.var()

    def unpack(p):
        c, phi, w, a, b = p[:5]
        g = p[5] if gjr else 0.0
        nu = p[-1] if dist == "t" else None
        return c, phi, w, a, b, g, nu

    def filt(p):
        c, phi, w, a, b, g, nu = unpack(p)
        out_e, out_s2 = [], []
        for r in segs:
            e = r[1:] - c - phi * r[:-1]
            s2 = np.empty_like(e)
            s2[0] = v0
            for t in range(1, len(e)):
                s2[t] = w + (a + (g if e[t - 1] < 0 else 0.0)) * e[t - 1] ** 2 + b * s2[t - 1]
            out_e.append(e); out_s2.append(s2)
        return np.concatenate(out_e), np.concatenate(out_s2)

    def nll(p):
        c, phi, w, a, b, g, nu = unpack(p)
        if w <= 0 or a < 0 or b < 0 or (gjr and a + g < 0) or a + g / 2 + b >= 0.9999 or abs(phi) >= 1:
            return 1e10
        if dist == "t" and nu <= 2.05:
            return 1e10
        e, s2 = filt(p)
        if np.any(s2 <= 0):
            return 1e10
        if dist == "t":
            ll = (gammaln((nu + 1) / 2) - gammaln(nu / 2) - 0.5 * np.log(np.pi * (nu - 2))
                  - 0.5 * np.log(s2) - (nu + 1) / 2 * np.log1p(e * e / (s2 * (nu - 2))))
        else:
            ll = -0.5 * (np.log(2 * np.pi) + np.log(s2) + e * e / s2)
        return -float(np.sum(ll))

    x0 = [allr.mean(), 0.1, v0 * 0.1, 0.15, 0.75] + ([0.05] if gjr else []) + ([6.0] if dist == "t" else [])
    best = None
    for start in (x0, [x0[0], 0.2, v0 * 0.2, 0.25, 0.6] + x0[5:]):
        res = optimize.minimize(nll, np.array(start, float), method="Nelder-Mead",
                                options={"maxiter": 20000, "maxfev": 20000, "xatol": 1e-7, "fatol": 1e-7})
        if best is None or res.fun < best.fun:
            best = res
    p = best.x
    names = ["c", "phi", "omega", "alpha", "beta"] + (["gamma"] if gjr else []) + (["nu"] if dist == "t" else [])
    try:
        cov = np.linalg.inv(numerical_hessian(nll, p.copy()))
        se = np.sqrt(np.clip(np.diag(cov), 0, None))
    except np.linalg.LinAlgError:
        se = np.full(len(p), np.nan)
    c, phi, w, a, b, g, nu = unpack(p)
    pers = a + g / 2 + b
    e, s2 = filt(p)
    z2 = e * e / s2
    _, lbp = ljung_box(z2, 10)
    return GarchFit(
        name=f"AR(1)-{'GJR' if gjr else 'GARCH'}(1,1)-{'t' if dist == 't' else 'normale'}",
        params={k: float(v) for k, v in zip(names, p)}, se={k: float(v) for k, v in zip(names, se)},
        loglik=-float(best.fun), aic=2 * len(p) + 2 * float(best.fun),
        bic=len(p) * math.log(sum(len(r) - 1 for r in segs)) + 2 * float(best.fun), persistence=float(pers),
        half_life=float(math.log(0.5) / math.log(pers)) if 0 < pers < 1 else float("inf"),
        sigma_long_daily=float(math.sqrt(w / (1 - pers)) / 100) if pers < 1 else float("nan"),
        lb_z2_p=lbp)


def garch_shock_path(fit: GarchFit, shock: float, horizon: int) -> list[float]:
    """Daily volatility (decimal) after a return shock `shock` (decimal), starting from the long-run level."""
    w, a, b = fit.params["omega"], fit.params["alpha"], fit.params["beta"]
    g = fit.params.get("gamma", 0.0)
    pers = fit.persistence
    s2_long = w / (1 - pers)
    e = shock * 100
    s2 = w + (a + (g if e < 0 else 0.0)) * e * e + b * s2_long
    path = []
    for h in range(horizon):
        path.append(math.sqrt(s2) / 100)
        s2 = s2_long + pers * (s2 - s2_long)
    return path


# --------------------------------------------------------------------------- step 9: Hamilton regimes, jumps, events
def hamilton(segs: list[np.ndarray], apply_to: list[np.ndarray] | None = None) -> dict:
    """Two-state Markov switching mean/variance (Hamilton 1989). Filter + Kim smoother, MLE.

    With apply_to, the fitted model also gives the smoothed probability of the turbulent state on those segments
    ("prob_turb_applied"): the rooms read it for every replayed session, 2024-2026 included."""
    def unpack(p):
        mu1, mu2 = p[0], p[1]
        s1, s2 = math.exp(p[2]), math.exp(p[3])
        p11, p22 = 1 / (1 + math.exp(-p[4])), 1 / (1 + math.exp(-p[5]))
        return mu1, mu2, s1, s2, p11, p22

    def run(p, smooth=False, on=None):
        mu1, mu2, s1, s2, p11, p22 = unpack(p)
        P = np.array([[p11, 1 - p11], [1 - p22, p22]])
        pi1 = (1 - p22) / (2 - p11 - p22)
        ll, smoothed = 0.0, []
        for r in (segs if on is None else on):
            dens = np.column_stack([stats.norm.pdf(r, mu1, s1), stats.norm.pdf(r, mu2, s2)]) + 1e-300
            n = len(r)
            filt = np.empty((n, 2)); pred = np.empty((n, 2))
            prev = np.array([pi1, 1 - pi1])
            for t in range(n):
                pred[t] = prev if t == 0 else filt[t - 1] @ P
                joint = pred[t] * dens[t]
                lik = joint.sum()
                ll += math.log(lik)
                filt[t] = joint / lik
                prev = filt[t]
            if smooth:
                sm = np.empty((n, 2)); sm[-1] = filt[-1]
                for t in range(n - 2, -1, -1):
                    sm[t] = filt[t] * (P @ (sm[t + 1] / pred[t + 1]))
                smoothed.append(sm)
        return ll, smoothed

    allr = np.concatenate(segs)
    sd = allr.std()
    x0 = np.array([allr.mean(), allr.mean(), math.log(sd * 0.7), math.log(sd * 2.0), 3.0, 2.0])
    res = optimize.minimize(lambda p: -run(p)[0], x0, method="Nelder-Mead",
                            options={"maxiter": 20000, "maxfev": 20000, "xatol": 1e-9, "fatol": 1e-9})
    ll, sm = run(res.x, smooth=True)
    mu1, mu2, s1, s2, p11, p22 = unpack(res.x)
    turb_col = 1
    if s1 > s2:  # state 1 = calm
        mu1, mu2, s1, s2, p11, p22 = mu2, mu1, s2, s1, p22, p11
        sm = [s[:, ::-1] for s in sm]
        turb_col = 0
    turb = np.concatenate([s[:, 1] for s in sm])
    extra = {}
    if apply_to is not None:
        _, sm_all = run(res.x, smooth=True, on=apply_to)
        extra["prob_turb_applied"] = np.concatenate([s[:, turb_col] for s in sm_all])
    return {**extra, "mu_calm": mu1, "mu_turb": mu2, "sigma_calm": s1, "sigma_turb": s2, "p11": p11, "p22": p22,
            "duration_calm": 1 / (1 - p11), "duration_turb": 1 / (1 - p22),
            "share_turb": float(np.mean(turb > 0.5)), "loglik": ll, "prob_turb": turb}


def lee_mykland(r: np.ndarray, K: int = 16, alpha: float = 0.01) -> np.ndarray:
    """Jump flags (Lee & Mykland 2008) with bipower local volatility on the K-1 previous returns."""
    n = len(r)
    flags = np.zeros(n, bool)
    if n <= K + 5:
        return flags
    a = np.abs(r)
    stat = np.full(n, np.nan)
    for t in range(K, n):
        w = a[t - K + 1:t]
        bv = np.sum(w[1:] * w[:-1]) / (K - 2)
        if bv > 0:
            stat[t] = r[t] / math.sqrt(bv)
    tested = np.sum(~np.isnan(stat))
    if tested < 30:
        return flags
    c = math.sqrt(2 / math.pi)
    L = math.log(tested)
    cn = math.sqrt(2 * L) / c - (math.log(math.pi) + math.log(L)) / (2 * c * math.sqrt(2 * L))
    sn = 1 / (c * math.sqrt(2 * L))
    crit = -math.log(-math.log(1 - alpha))
    with np.errstate(invalid="ignore"):
        flags = ((np.abs(stat) - cn) / sn) > crit
    return np.nan_to_num(flags, nan=False).astype(bool)


def drawdown_events(level: pd.Series, depth: float, window: int) -> list[dict]:
    """Peak-to-trough falls deeper than `depth` within `window` sessions (non-overlapping)."""
    lv = np.log(level.to_numpy())
    dates = level.index
    events, t = [], 0
    while t < len(lv) - 1:
        end = min(len(lv), t + window)
        trough = t + int(np.argmin(lv[t:end]))
        fall = lv[trough] - lv[t]
        if fall <= math.log(1 - depth) and trough > t:
            peak = t + int(np.argmax(lv[t:trough + 1]))
            events.append({"peak": dates[peak], "trough": dates[trough], "fall": float(math.exp(lv[trough] - lv[peak]) - 1),
                           "i_peak": peak, "i_trough": trough})
            t = trough + 1
        else:
            t += 1
    return events


def recovery(level: pd.Series, ev: dict, horizon: int = 60) -> dict:
    """AR(1) on the log gap to the pre-crash peak after the trough: X_{t+1} = a + b X_t -> theta, half-life."""
    lv = np.log(level.to_numpy())
    i0, i1 = ev["i_trough"], min(len(lv), ev["i_trough"] + horizon + 1)
    x = lv[i0:i1] - lv[ev["i_peak"]]
    if len(x) < 15:
        return {"n": int(len(x))}
    slope, intercept, r, p, se = stats.linregress(x[:-1], x[1:])
    theta = -math.log(slope) if 0 < slope < 1 else float("nan")
    return {"n": int(len(x)), "b": float(slope), "b_se": float(se), "p_b_lt_1": float(stats.t.cdf((slope - 1) / se, len(x) - 3)),
            "theta": theta, "half_life": float(math.log(2) / theta) if theta == theta and theta > 0 else float("nan"),
            "recovered_share": float(1 - x[-1] / x[0]) if x[0] != 0 else float("nan")}


# --------------------------------------------------------------------------- step 10-11: spreads, Amihud, depth
def corwin_schultz(h: np.ndarray, l: np.ndarray) -> np.ndarray:
    k = 3 - 2 * math.sqrt(2)
    hl = np.log(h / l) ** 2
    beta = hl[:-1] + hl[1:]
    gamma = np.log(np.maximum(h[:-1], h[1:]) / np.minimum(l[:-1], l[1:])) ** 2
    with np.errstate(invalid="ignore"):
        a = (np.sqrt(2 * beta) - np.sqrt(beta)) / k - np.sqrt(gamma / k)
    s = 2 * (np.exp(a) - 1) / (1 + np.exp(a))
    return np.maximum(s, 0.0)


def per_stock_microstructure(b: pd.DataFrame, per_year: float) -> pd.DataFrame:
    rows = []
    for sid, s in b.groupby("id"):
        s = s.sort_values("d")
        traded = s[s["traded"] & s["hl_ok"]]
        if len(s) < 120:
            continue
        r_all = s["r_clean"].to_numpy()
        # LOT / FHT inputs by month on the session calendar
        s_m = s.assign(m=s["d"].dt.to_period("M"))
        fht, zs = [], []
        for _, mth in s_m.groupby("m"):
            rr = mth["r_clean"].dropna()
            if len(rr) < 10:
                continue
            z = float(np.mean((~mth["traded"]) | (mth["r_clean"] == 0)))
            sig = rr.std(ddof=1)
            zs.append(z)
            if 0 < z < 1 and sig > 0:
                fht.append(2 * sig * stats.norm.ppf((1 + z) / 2))
        # Corwin-Schultz and Abdi-Ranaldo on consecutive traded sessions with a real range
        cs, ar = [], []
        t = traded.reset_index(drop=True)
        consec = (t["idx"].diff() == 1).to_numpy()
        if len(t) > 30:
            h, l, c = t["h"].to_numpy(), t["l"].to_numpy(), t["c"].to_numpy()
            csv = corwin_schultz(h, l)
            cs = csv[consec[1:]]
            eta = (np.log(h) + np.log(l)) / 2
            lc = np.log(c)
            prod = (lc[:-1] - eta[:-1]) * (lc[:-1] - eta[1:])
            ar_m = pd.Series(prod[consec[1:]], index=t["d"].iloc[1:][consec[1:]].dt.to_period("M")).groupby(level=0).mean()
            ar = np.sqrt(np.maximum(4 * ar_m.to_numpy(), 0))
        # Amihud with the real traded capital (turnover, TND)
        tv = s[(s["traded"]) & (s["tov"] > 0) & s["r_clean"].notna()]
        illiq = float(np.mean(np.abs(tv["r_clean"]) / tv["tov"]) * 1e6) if len(tv) > 20 else float("nan")
        # volatility: close-to-close (all sessions), trade-to-trade normalised, Parkinson / GK / RS / YZ
        sd_cc = float(np.nanstd(r_all, ddof=1))
        sd_tt = float(np.nanstd(s["r_tt_norm"].to_numpy(), ddof=1))
        hl = traded[traded["h"] > traded["l"]]
        park = math.sqrt(np.mean(np.log(hl["h"] / hl["l"]) ** 2) / (4 * math.log(2))) if len(hl) > 20 else float("nan")
        ok = s[s["open_ok"] & s["traded"]]
        if len(ok) > 30:
            lho, llo, lco = np.log(ok["h"] / ok["o"]), np.log(ok["l"] / ok["o"]), np.log(ok["c"] / ok["o"])
            gk = math.sqrt(np.mean(0.5 * (lho - llo) ** 2 - (2 * math.log(2) - 1) * lco ** 2))
            rs = math.sqrt(max(np.mean(lho * (lho - lco) + llo * (llo - lco)), 0))
            on = np.log(ok["o"] / ok["c_prev"]).replace([np.inf, -np.inf], np.nan).dropna()
            N = len(ok)
            kyz = 0.34 / (1.34 + (N + 1) / (N - 1))
            yz = math.sqrt(on.var(ddof=1) + kyz * lco.var(ddof=1) + (1 - kyz) * rs ** 2)
        else:
            gk = rs = yz = float("nan")
        sessions = len(s)
        # trade_count has corrupt rows (more trades than shares): median of plausible traded sessions
        ntr = s.loc[s["traded"] & (s["n"] > 0) & (s["n"] <= s["v"]), "n"]
        n_trades_year = float(ntr.median() * s["traded"].mean() * per_year) if len(ntr) else 0.0
        rows.append({
            "id": sid, "ticker": s["ticker"].iloc[-1], "label": s["label"].iloc[-1], "group": s["grp_now"].iloc[-1],
            "sessions": sessions, "traded_share": float(s["traded"].mean()), "trades_per_year": n_trades_year,
            "z_lot": float(np.mean(zs)) if zs else float("nan"),
            "price_median": float(s["c"].median()),
            "spread_cs": float(np.mean(cs)) if len(cs) > 20 else float("nan"),
            "spread_ar": float(np.mean(ar)) if len(ar) > 3 else float("nan"),
            "spread_fht": float(np.mean(fht)) if fht else float("nan"),
            "illiq": illiq, "adv_shares": float(s["v"].sum() / sessions),
            "adv_tnd": float(s["tov"].sum() / sessions),
            "sd_cc": sd_cc, "sd_tt": sd_tt, "sd_parkinson": park, "sd_gk": gk, "sd_rs": rs, "sd_yz": yz,
            "beyond_limit": int(s["beyond_limit"].sum()),
        })
    m = pd.DataFrame(rows)
    m["tick_rel"] = TICK_TND / m["price_median"]
    # FHT (LOT family) is the best daily spread proxy in emerging markets (Ahn, Cai & Yang 2018: 14 of 21 markets);
    # Corwin-Schultz and Abdi-Ranaldo need a real intraday range and collapse on thin stocks: cross-checks only.
    m["spread"] = np.maximum(m["tick_rel"], m["spread_fht"].fillna(m["spread_ar"]))
    sig = m["sd_tt"].where(m["sd_tt"] > 0, m["sd_cc"])
    m["sigma_used"] = sig
    m["depth_q_star"] = m["adv_shares"] * (m["spread"] / (2 * Y_IMPACT * sig)) ** 2
    m["depth_profile_L"] = 2 * m["adv_shares"] / (Y_IMPACT ** 2 * sig ** 2)
    # Amihud (2002) read as a price-impact coefficient: |r| per TND traded. Capital that moves the price by
    # half a spread = (S/2) / ILLIQ; in shares at the median price.
    m["depth_amihud"] = (m["spread"] / 2) / (m["illiq"] * 1e-6) / m["price_median"]
    return m


# --------------------------------------------------------------------------- step 7: betas
def betas(b: pd.DataFrame, index_r: pd.Series) -> pd.DataFrame:
    rows = []
    wide = b.pivot_table(index="d", columns="id", values="r_clean")
    rm_all = index_r
    rho_m = acf(rm_all.to_numpy(), 1)
    for sid in wide.columns:
        ri = wide[sid]
        # leave-one-out market: remove this stock's contribution from the equal-weighted mean
        cnt = wide.notna().sum(axis=1)
        tot = wide.sum(axis=1)
        rm = ((tot - ri.fillna(0)) / (cnt - ri.notna().astype(int))).where(cnt > 1)
        df = pd.DataFrame({"ri": ri, "rm": rm, "rm_lag": rm.shift(1), "rm_lead": rm.shift(-1)}).dropna()
        if len(df) < 120:
            continue
        b0 = np.polyfit(df["rm"], df["ri"], 1)[0]
        bl = np.polyfit(df["rm_lag"], df["ri"], 1)[0]
        bf = np.polyfit(df["rm_lead"], df["ri"], 1)[0]
        X = np.column_stack([np.ones(len(df)), df["rm_lag"], df["rm"], df["rm_lead"]])
        coef, *_ = np.linalg.lstsq(X, df["ri"].to_numpy(), rcond=None)
        rows.append({"id": sid, "beta_ols": float(b0), "beta_dimson": float(coef[1:].sum()),
                     "beta_sw": float((bl + b0 + bf) / (1 + 2 * rho_m)), "n": int(len(df))})
    return pd.DataFrame(rows)


# --------------------------------------------------------------------------- step 12: regime multipliers
def block_bootstrap_ratio(x: np.ndarray, turb: np.ndarray, reps: int = 1000, block: int = 20) -> tuple[float, float, float]:
    rng = np.random.default_rng(SEED)
    ok = ~np.isnan(x)
    x, turb = x[ok], turb[ok]
    point = x[turb].mean() / x[~turb].mean()
    n = len(x)
    out = []
    for _ in range(reps):
        starts = rng.integers(0, n - block, size=n // block + 1)
        idx = np.concatenate([np.arange(s, s + block) for s in starts])[:n]
        xs, ts = x[idx], turb[idx]
        if ts.sum() > 5 and (~ts).sum() > 5:
            out.append(xs[ts].mean() / xs[~ts].mean())
    lo, hi = np.percentile(out, [2.5, 97.5])
    return float(point), float(lo), float(hi)


# --------------------------------------------------------------------------- main
def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        raw, cal = load(Path(tmp))
    b = prepare(raw, cal)
    res: dict = {"seed": SEED, "samples": {"calibration": CALIB, "validation": VALID}}

    # step 1: calendar
    years = pd.Series(cal.year).value_counts().sort_index()
    full = years[(years.index >= 2018) & (years.index <= 2025)]
    per_year = float(full.mean())
    res["calendar"] = {"sessions_by_year": {int(k): int(v) for k, v in years.items()},
                       "sessions_per_year": per_year, "weekend_sessions": int(np.sum(cal.dayofweek >= 5))}
    cover = b.groupby([b["d"].dt.year, "grp_now"])["id"].nunique().unstack(fill_value=0)
    res["coverage_by_year_group"] = {int(y): {str(g): int(n) for g, n in row.items()} for y, row in cover.iterrows()}

    # step 2-3: data quality
    tr = b[b["traded"]]
    res["quality"] = {
        "rows": int(len(b)), "stocks": int(b["id"].nunique()),
        "traded_rows": int(len(tr)), "traded_open_inconsistent": int((~tr["open_ok"] & tr["hl_ok"]).sum()),
        "traded_hl_inconsistent": int((~tr["hl_ok"]).sum()),
        "returns_beyond_limit": int(b["beyond_limit"].sum()),
        "beyond_limit_examples": b.loc[b["beyond_limit"], ["ticker", "d", "r"]].assign(d=lambda x: x["d"].dt.strftime("%Y-%m-%d"))
                                  .sort_values("r").head(12).to_dict("records"),
    }

    # equal-weighted index of the continuous main market (group 11): TUNINDEX is not in the database
    g11 = b[b["grp_now"] == "11"]
    wide11 = g11.pivot_table(index="d", columns="id", values="r_clean")
    idx_r = wide11.mean(axis=1, skipna=True)[wide11.notna().sum(axis=1) >= 20]
    calib_mask = in_sample(pd.Series(idx_r.index, index=idx_r.index), CALIB)
    valid_mask = in_sample(pd.Series(idx_r.index, index=idx_r.index), VALID)
    r_cal, r_val = idx_r[calib_mask], idx_r[valid_mask]
    res["index_proxy"] = {"definition": "moyenne équipondérée des log-rendements des actions du groupe 11 (≥ 20 titres cotés)",
                          "stocks": int(wide11.shape[1])}

    # step 5: stylized facts, real index, calibration vs validation
    res["stylized_calibration"] = describe(r_cal.to_numpy(), per_year)
    res["stylized_validation"] = describe(r_val.to_numpy(), per_year)
    pooled = []
    for sid, s in g11[g11["traded"]].groupby("id"):
        x = s.loc[in_sample(s["d"], CALIB), "r_tt_norm"].dropna().to_numpy()
        if len(x) > 200 and x.std() > 0:
            pooled.append((x - x.mean()) / x.std())
    pooled = np.concatenate(pooled)
    res["stylized_stocks_pooled"] = {"n": int(len(pooled)), "kurtosis": float(stats.kurtosis(pooled, fisher=False)),
                                    "hill_tail_index_5pct": hill(pooled)}

    # step 4, 6, 10, 11: per-stock microstructure on the calibration sample
    bc = b[in_sample(b["d"], CALIB)]
    micro = per_stock_microstructure(bc, per_year)
    micro["liq_class"] = pd.qcut(micro["z_lot"].rank(method="first"), 3, labels=["liquide", "moyen", "illiquide"])
    bt = betas(bc[bc["grp_now"] == "11"], r_cal)
    micro = micro.merge(bt, on="id", how="left")
    micro.to_csv(OUT / "stocks_calibration.csv", index=False, float_format="%.6g")
    by_class = micro.groupby("liq_class", observed=True).agg(
        n=("id", "count"), z=("z_lot", "median"), trades_year=("trades_per_year", "median"),
        spread_cs=("spread_cs", "median"), spread_ar=("spread_ar", "median"), spread_fht=("spread_fht", "median"),
        spread=("spread", "median"), illiq=("illiq", "median"), adv_tnd=("adv_tnd", "median"),
        sd_cc=("sd_cc", "median"), sd_tt=("sd_tt", "median"), sd_parkinson=("sd_parkinson", "median"),
        sd_yz=("sd_yz", "median"), beta_ols=("beta_ols", "median"), beta_dimson=("beta_dimson", "median"),
        beta_sw=("beta_sw", "median"), depth_q_star=("depth_q_star", "median"), depth_amihud=("depth_amihud", "median"))
    res["by_liquidity_class"] = json.loads(by_class.to_json(orient="index"))
    res["acceptance"] = {
        "spearman_cs_fht": spearman(micro["spread_cs"], micro["spread_fht"]),
        "spearman_cs_fht_liquid": spearman(micro.loc[micro["liq_class"] == "liquide", "spread_cs"],
                                           micro.loc[micro["liq_class"] == "liquide", "spread_fht"]),
        "spearman_ar_fht_liquid": spearman(micro.loc[micro["liq_class"] == "liquide", "spread_ar"],
                                           micro.loc[micro["liq_class"] == "liquide", "spread_fht"]),
        "spearman_qstar_inv_illiq": spearman(micro["depth_q_star"], 1 / micro["illiq"]),
        "spearman_z_trades": spearman(micro["z_lot"], -micro["trades_per_year"]),
        "beta_sw_minus_ols_illiquid": float((micro.loc[micro["liq_class"] == "illiquide", "beta_sw"]
                                             - micro.loc[micro["liq_class"] == "illiquide", "beta_ols"]).median()),
        "parkinson_over_tt_by_class": {str(k): float(v) for k, v in
                                       (micro["sd_parkinson"] / micro["sd_tt"]).groupby(micro["liq_class"], observed=True).median().items()},
    }
    ref2006 = {"STPIL": 0.0053, "SFBT": 0.0077, "STB": 0.0289, "BIAT": 0.0426, "UIB": 0.0860}
    res["spread_vs_2006"] = [
        {"ticker": t, "spread_2006": v, **({k: float(micro.loc[micro["ticker"] == t, k].iloc[0])
                                           for k in ("spread_cs", "spread_ar", "spread_fht", "spread")}
                                          if (micro["ticker"] == t).any() else {})}
        for t, v in ref2006.items()]

    # step 8: GARCH on the index proxy
    cal_dates = pd.DatetimeIndex(r_cal.index)
    segs_cal = [r_cal.to_numpy()[ix] for ix in segments(cal_dates, cal)]
    all_dates = pd.DatetimeIndex(idx_r.index)
    segs_all = [idx_r.to_numpy()[ix] for ix in segments(all_dates, cal)]
    fits = [garch_fit(segs_cal, "normal", False), garch_fit(segs_cal, "t", False), garch_fit(segs_cal, "t", True),
            garch_fit(segs_all, "t", False)]
    fits[-1].name += " (2018-2026)"
    res["garch"] = [f.__dict__ for f in fits]
    # model choice on the calibration sample: lowest AIC among models whose standardised squares show no
    # remaining ARCH effect (Ljung-Box p > 0.05); otherwise lowest AIC
    cands = [f for f in fits[:3] if f.lb_z2_p > 0.05] or fits[:3]
    main_fit = min(cands, key=lambda f: f.aic)
    res["garch_selected"] = main_fit.name
    res["garch_shock_minus5pct"] = {"model": main_fit.name,
                                   "sigma_path_daily": garch_shock_path(main_fit, -0.05, 61)}

    # step 9: regimes, jumps, crash events
    ham = hamilton(segs_cal, apply_to=segs_all)
    turb_cal = pd.Series(ham.pop("prob_turb") > 0.5, index=cal_dates)
    # every session's regime, for the rooms (a Forecast room's calm stretch): the model fitted on the calibration
    # sample, filtered and smoothed on all the sessions of the index
    regimes = pd.DataFrame({"session": all_dates.strftime("%Y-%m-%d"), "p_turbulent": ham.pop("prob_turb_applied")})
    regimes.to_csv(BACKEND_MARKET / "bvmt-regimes.csv", index=False, float_format="%.4f")
    res["hamilton"] = ham
    res["hamilton"]["share_turb_all_sessions"] = float(np.mean(regimes["p_turbulent"] > 0.5))
    jumps_idx = lee_mykland(r_cal.to_numpy())
    jr = r_cal.to_numpy()[jumps_idx]
    years_cal = len(r_cal) / per_year
    jump_stock = []
    for sid, s in bc[(bc["grp_now"] == "11")].groupby("id"):
        x = s["r_clean"].dropna().to_numpy()
        if len(x) > 200 and np.mean(x == 0) < 0.3:
            f = lee_mykland(x)
            jump_stock.append({"id": sid, "jumps": int(f.sum()), "years": len(x) / per_year,
                               "mean": float(x[f].mean()) if f.any() else float("nan")})
    js = pd.DataFrame(jump_stock)
    all_j = np.concatenate([bc[(bc["id"] == r["id"])]["r_clean"].dropna().to_numpy()[lee_mykland(bc[(bc["id"] == r["id"])]["r_clean"].dropna().to_numpy())]
                            for _, r in js.iterrows()]) if len(js) else np.array([])
    res["jumps"] = {
        "index": {"count": int(jumps_idx.sum()), "lambda_per_year": float(jumps_idx.sum() / years_cal),
                  "mean": float(jr.mean()) if len(jr) else float("nan"), "sd": float(jr.std(ddof=1)) if len(jr) > 1 else float("nan"),
                  "negative_share": float(np.mean(jr < 0)) if len(jr) else float("nan")},
        "stocks": {"n_stocks": int(len(js)), "lambda_per_year_median": float((js["jumps"] / js["years"]).median()) if len(js) else float("nan"),
                   "jump_mean": float(all_j.mean()) if len(all_j) else float("nan"),
                   "jump_sd": float(all_j.std(ddof=1)) if len(all_j) > 1 else float("nan"),
                   "abs_mean": float(np.abs(all_j).mean()) if len(all_j) else float("nan"),
                   "negative_share": float(np.mean(all_j < 0)) if len(all_j) else float("nan")},
        "constants_note": "constantes de Lee-Mykland (2008) telles que publiées : justes pour le maximum de |L| (loi normale repliée), que teste ce code (Nunes et Ruas, Finance Research Letters 59, 2024 : pas de coquille)",
    }
    level = np.exp(idx_r.cumsum())
    events = drawdown_events(level, 0.04, 40)
    res["crash_events"] = [{"peak": e["peak"].strftime("%Y-%m-%d"), "trough": e["trough"].strftime("%Y-%m-%d"),
                            "fall": e["fall"], "sessions": int(e["i_trough"] - e["i_peak"]), **recovery(level, e)}
                           for e in events]

    # step 12: liquidity in turbulent vs calm regime (calibration sample)
    days = bc.assign(regime=bc["d"].map(turb_cal))
    days = days[days["regime"].notna() & (days["grp_now"] == "11")]
    days = days.assign(vol_rel=days["v"] / days.groupby("id")["v"].transform("mean"))
    daily = days.groupby("d").agg(volume=("vol_rel", "mean"), regime=("regime", "first"))
    liquid_ids = set(micro.loc[micro["liq_class"] == "liquide", "id"])
    spreads_daily = []
    for sid, s in days[days["traded"] & days["hl_ok"] & days["id"].isin(liquid_ids)].groupby("id"):
        s = s.sort_values("d")
        consec = (s["idx"].diff() == 1).to_numpy()[1:]
        if len(s) > 30:
            v = corwin_schultz(s["h"].to_numpy(), s["l"].to_numpy())
            spreads_daily.append(pd.Series(v[consec], index=s["d"].iloc[1:][consec].to_numpy()))
    sp = pd.concat(spreads_daily).groupby(level=0).mean()
    il = days[days["traded"] & (days["tov"] > 0)].assign(x=lambda x: np.abs(x["r_clean"]) / x["tov"] * 1e6)
    il = il.assign(x=il["x"] / il.groupby("id")["x"].transform("mean")).groupby("d")["x"].mean()
    daily = daily.join(sp.rename("spread")).join(il.rename("illiq"))
    reg = daily["regime"].astype(bool).to_numpy()
    res["regime_multipliers"] = {k: dict(zip(("ratio", "ci_low", "ci_high"), block_bootstrap_ratio(daily[k].to_numpy(float), reg)))
                                 for k in ("spread", "illiq", "volume")}

    # summary for the simulator constants
    res["proposed_constants"] = {
        "sessions_per_year": per_year,
        "spread_by_class": {k: v["spread"] for k, v in res["by_liquidity_class"].items()},
        "garch_main": {k: main_fit.params[k] for k in ("omega", "alpha", "beta")} | {"half_life": main_fit.half_life},
        "crisis_vol_multiplier_peak_after_5pct_shock": res["garch_shock_minus5pct"]["sigma_path_daily"][0] / main_fit.sigma_long_daily,
        "regime_spread_multiplier": res["regime_multipliers"]["spread"]["ratio"],
        "regime_depth_multiplier": 1 / res["regime_multipliers"]["illiq"]["ratio"],
        "jump_lambda_per_year_index": res["jumps"]["index"]["lambda_per_year"],
        "impact_Y": Y_IMPACT,
    }

    (OUT / "calibration.json").write_text(json.dumps(res, indent=2, ensure_ascii=False, default=str), encoding="utf-8")
    write_markdown(res, micro)
    print(f"OK - {OUT / 'calibration.md'}")


# --------------------------------------------------------------------------- report
def pct(x, d=2):
    return "—" if x is None or (isinstance(x, float) and math.isnan(x)) else f"{x * 100:.{d}f} %"


def num(x, d=3):
    return "—" if x is None or (isinstance(x, float) and (math.isnan(x) or math.isinf(x))) else f"{x:.{d}f}"


def write_markdown(res: dict, micro: pd.DataFrame) -> None:
    L = []
    a = L.append
    a("# Calibrage sur les données BVMT — résultats\n")
    a("Généré par `market-data/calibration/calibrate.py` (lecture seule de la base `pif`, graine "
      f"{res['seed']}). Calibration : 2018-2023 (krach COVID de 2020 compris) ; validation : 2024-2026.\n")
    c = res["calendar"]
    a("## 1. Calendrier et couverture\n")
    a(f"- Séances par an (moyenne 2018-2025) : **{c['sessions_per_year']:.1f}** ; séances le week-end : {c['weekend_sessions']}.")
    a("- Titres actions cotés par an et par groupe : " + "; ".join(
        f"{y} : " + ", ".join(f"g{g}={n}" for g, n in v.items() if n) for y, v in res["coverage_by_year_group"].items()) + ".")
    q = res["quality"]
    a(f"- {q['stocks']} actions, {q['rows']} lignes, dont {q['traded_rows']} séances avec échanges. "
      f"Ouverture incohérente (hors [plus bas ; plus haut]) : {q['traded_open_inconsistent']} séances échangées ; "
      f"plus haut/plus bas/clôture incohérents : {q['traded_hl_inconsistent']}.")
    a(f"- Variations au-delà du seuil réglementaire (opérations sur titres ou erreurs, exclues) : {q['returns_beyond_limit']}.\n")

    a("## 2. Faits stylisés de l'indice reconstitué (groupe 11, équipondéré)\n")
    a("| Statistique | Calibration | Validation |")
    a("|---|---|---|")
    sc, sv = res["stylized_calibration"], res["stylized_validation"]
    for key, label, f in [("n", "Séances", lambda x: f"{x}"), ("sd", "Écart-type journalier", pct),
                          ("vol_annual", "Volatilité annualisée", pct), ("skew", "Asymétrie", num),
                          ("kurtosis", "Kurtosis", num), ("jarque_bera", "Jarque–Bera", lambda x: f"{x:.0f}"),
                          ("rho1", "Autocorrélation ρ₁", num), ("rho5", "Autocorrélation ρ₅", num),
                          ("lb_r_p", "Ljung–Box(10) rendements, p", num), ("arch_lm", "ARCH-LM(5)", lambda x: f"{x:.1f}"),
                          ("acf_abs_1", "ACF |r| lag 1", num), ("acf_abs_10", "ACF |r| lag 10", num),
                          ("acf_abs_decay_exponent", "Exposant de décroissance ACF |r|", num),
                          ("hill_tail_index_5pct", "Indice de queue (Hill, 5 %)", num), ("share_zero", "Part de rendements nuls", pct)]:
        key2 = "arch_lm_5" if key == "arch_lm" else key
        a(f"| {label} | {f(sc[key2])} | {f(sv[key2])} |")
    for i, q_ in enumerate((2, 5, 10)):
        a(f"| VR({q_}) (z robuste) | {num(sc['vr'][i]['VR'])} ({num(sc['vr'][i]['z_robust'], 2)}) | "
          f"{num(sv['vr'][i]['VR'])} ({num(sv['vr'][i]['z_robust'], 2)}) |")
    p = res["stylized_stocks_pooled"]
    a(f"\nActions individuelles (rendements standardisés, calibration) : kurtosis {num(p['kurtosis'], 1)}, "
      f"indice de queue {num(p['hill_tail_index_5pct'], 2)} sur {p['n']} observations.\n")

    a("## 3. Volatilité après un choc : GARCH\n")
    a("| Modèle | ω | α | β | γ | ν | φ (AR) | Persistance | Demi-vie (séances) | σ long terme / jour | Ljung–Box z², p | AIC |")
    a("|---|---|---|---|---|---|---|---|---|---|---|---|")
    for g in res["garch"]:
        pr, se = g["params"], g["se"]
        f = lambda k: f"{pr[k]:.4f} ({se[k]:.4f})" if k in pr else "—"
        a(f"| {g['name']} | {f('omega')} | {f('alpha')} | {f('beta')} | {f('gamma')} | {f('nu')} | {f('phi')} | "
          f"{num(g['persistence'])} | {num(g['half_life'], 1)} | {pct(g['sigma_long_daily'])} | {num(g['lb_z2_p'])} | {g['aic']:.1f} |")
    a(f"\nModèle retenu (AIC minimal parmi ceux sans effet ARCH résiduel) : **{res['garch_selected']}**.")
    path = res["garch_shock_minus5pct"]["sigma_path_daily"]
    a(f"\nChoc de −5 % ({res['garch_shock_minus5pct']['model']}) : volatilité journalière "
      + ", ".join(f"J+{h} {pct(path[h])}" for h in (0, 1, 5, 10, 20, 40, 60)) + ".\n")

    a("## 4. Crashs : régimes, sauts, épisodes\n")
    h = res["hamilton"]
    a(f"- Hamilton à 2 états : σ calme {pct(h['sigma_calm'])}, σ turbulent {pct(h['sigma_turb'])} par séance ; "
      f"p₁₁ = {num(h['p11'])}, p₂₂ = {num(h['p22'])} ; durées moyennes {num(h['duration_calm'], 1)} et "
      f"{num(h['duration_turb'], 1)} séances ; {pct(h['share_turb'], 1)} des séances en régime turbulent.")
    j = res["jumps"]
    a(f"- Sauts (Lee–Mykland, K = 16, α = 1 %) sur l'indice : {j['index']['count']} sauts, λ = "
      f"{num(j['index']['lambda_per_year'], 2)} par an, taille moyenne {pct(j['index']['mean'])} (écart-type {pct(j['index']['sd'])}).")
    a(f"- Sauts par action ({j['stocks']['n_stocks']} titres liquides) : λ médian {num(j['stocks']['lambda_per_year_median'], 2)} "
      f"par an, taille absolue moyenne {pct(j['stocks']['abs_mean'])}, {pct(j['stocks']['negative_share'], 0)} de sauts baissiers.")
    a("\n| Pic | Creux | Baisse | Séances | b (AR(1)) | Demi-vie du rebond | Part récupérée à 60 séances |")
    a("|---|---|---|---|---|---|---|")
    for e in res["crash_events"]:
        a(f"| {e['peak']} | {e['trough']} | {pct(e['fall'])} | {e['sessions']} | {num(e.get('b'))} | "
          f"{num(e.get('half_life'), 1)} | {pct(e.get('recovered_share'), 0)} |")
    a("")

    a("## 5. Microstructure par classe de liquidité (calibration)\n")
    a("| Classe | Titres | z (jours sans variation) | Transactions/an | Spread CS | Spread AR | Spread FHT | **Spread retenu** | "
      "Amihud | Capitaux/séance (TND) | σ close-to-close | σ trade-to-trade | σ Parkinson | β OLS | β Dimson | β Scholes–Williams | Profondeur Q* | Profondeur Amihud |")
    a("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|")
    for k, v in res["by_liquidity_class"].items():
        a(f"| {k} | {v['n']} | {pct(v['z'], 0)} | {v['trades_year']:.0f} | {pct(v['spread_cs'])} | {pct(v['spread_ar'])} | "
          f"{pct(v['spread_fht'])} | **{pct(v['spread'])}** | {num(v['illiq'], 3)} | {v['adv_tnd']:.0f} | {pct(v['sd_cc'])} | "
          f"{pct(v['sd_tt'])} | {pct(v['sd_parkinson'])} | {num(v['beta_ols'], 2)} | {num(v['beta_dimson'], 2)} | "
          f"{num(v['beta_sw'], 2)} | {v['depth_q_star']:.0f} | {v['depth_amihud']:.0f} |")
    a("\nComparaison avec les spreads mesurés en 2006 (Rouetbi & Mamoghli 2014) :\n")
    a("| Titre | 2006 | CS | AR | FHT | Retenu |")
    a("|---|---|---|---|---|---|")
    for r in res["spread_vs_2006"]:
        a(f"| {r['ticker']} | {pct(r['spread_2006'])} | {pct(r.get('spread_cs'))} | {pct(r.get('spread_ar'))} | "
          f"{pct(r.get('spread_fht'))} | {pct(r.get('spread'))} |")
    acc = res["acceptance"]
    a(f"\nContrôles : Spearman(CS, FHT) tous titres = {num(acc['spearman_cs_fht'], 2)}, titres liquides = "
      f"{num(acc['spearman_cs_fht_liquid'], 2)} ; Spearman(AR, FHT) liquides = {num(acc['spearman_ar_fht_liquid'], 2)} ; Spearman(Q*, 1/Amihud) = "
      f"{num(acc['spearman_qstar_inv_illiq'], 2)} ; Spearman(z, −transactions) = {num(acc['spearman_z_trades'], 2)} ; "
      f"β SW − β OLS (illiquides, médiane) = {num(acc['beta_sw_minus_ols_illiquid'], 3)} ; σ Parkinson / σ trade-to-trade : "
      + ", ".join(f"{k} {num(v, 2)}" for k, v in acc["parkinson_over_tt_by_class"].items()) + ".\n")

    a("## 6. Liquidité en régime turbulent (rapport turbulent / calme, IC 95 % bootstrap par blocs)\n")
    a("| Mesure | Rapport | IC 95 % |")
    a("|---|---|---|")
    for k, v in res["regime_multipliers"].items():
        a(f"| {k} | {num(v['ratio'], 2)} | [{num(v['ci_low'], 2)} ; {num(v['ci_high'], 2)}] |")
    a("\nLe détail par titre est dans `results/stocks_calibration.csv` et tous les nombres dans `results/calibration.json`.")
    (OUT / "calibration.md").write_text("\n".join(L) + "\n", encoding="utf-8")


if __name__ == "__main__":
    sys.exit(main())
