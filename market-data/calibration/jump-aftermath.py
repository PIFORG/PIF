"""
Ce qui reste d'un saut de cours BVMT : étude d'événements sur les sauts des actions du marché continu (groupe 11).

Sert à la loi d'un choc de salle (rooms/RoomShock.java) : D(τ) = J·[p + (1 − p)·2^(−τ/h)], p la part permanente,
h la demi-vie de la part qui s'efface, en séances. Rien n'est choisi à la main : p et h sont estimés ici.

Méthode (MacKinlay 1997, « Event studies in economics and finance ») :
- rendement d'une action r_t = ln(C_t / (C_{t−1} − D_t)), D_t le dividende détaché ce jour-là : un détachement
  n'est pas un saut. |r| > ln(1,0615) (au-delà du seuil statique) est une opération sur titres, exclue ;
- rendement anormal a_t = r_t − m_t, m_t la moyenne équipondérée du groupe 11 (substitut du TUNINDEX, ≥ 20 titres) ;
- sauts : test de Lee et Mykland (2008), même fonction que la calibration, sur les rendements anormaux ;
- après un saut J = a_t : CAR_k = Σ_{s=t+1..t+k} a_s. Part restante R(k) = 1 + Σ CAR_k·signe(J) / Σ |J| ;
- ajustement R(k) = p + (1 − p)·2^(−k/h) par moindres carrés, k = 1..60 ;
- intervalles de confiance à 95 % : bootstrap par titre (on tire les actions avec remise), graine fixe ;
- volatilité après un saut : excès de variance anormale E[a²_{t+k}] − v (v : moyenne de a² du titre hors jours de
  saut), rapporté à J² ; ajustement excès_k = c·J²·φ^(k−1), k = 1..20, par moindres carrés pondérés par J².
  Sert à l'après-choc d'une salle : la variance propre du titre monte de c·J² la séance suivante puis décroît.

Échantillon : séances 2022-2026 (celles que les salles rejouent), actions du groupe 11 avec au moins 200 rendements
et moins de 30 % de séances sans variation (mêmes filtres que la calibration).

Lecture seule. Usage (racine du dépôt) : python -I market-data/calibration/jump-aftermath.py
Sorties : results/jump_aftermath.json et un résumé à l'écran.
"""
from __future__ import annotations

import importlib.util
import json
import math
import os
import sys
import tempfile
from pathlib import Path

import numpy as np
import pandas as pd
from scipy import optimize

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("calibrate", HERE / "calibrate.py")
calibrate = importlib.util.module_from_spec(spec)
sys.modules["calibrate"] = calibrate
spec.loader.exec_module(calibrate)

FROM = "2022-01-01"
LIMIT = math.log(1.0615)
HORIZON = 60
VOL_HORIZON = 20
SEED = int(os.environ.get("CALIB_SEED", "20261222"))
BOOT = 1000


def load(tmp: Path) -> pd.DataFrame:
    bars = calibrate.query_csv(
        "select b.source_symbol sym, b.session_date d, b.close_millimes c, coalesce(b.volume,0) v "
        "from market.market_price_bars b join market.market_instruments_ext e using (source_symbol) "
        f"where e.metadata->>'group' = '11' and b.session_date >= '{FROM}' and b.close_millimes > 0", tmp, "bars")
    divs = calibrate.query_csv(
        f"select source_symbol sym, ex_date d, amount_millimes a from market.market_dividends where ex_date >= '{FROM}'",
        tmp, "divs")
    bars["d"] = pd.to_datetime(bars["d"])
    divs["d"] = pd.to_datetime(divs["d"])
    bars = bars.sort_values(["sym", "d"]).drop_duplicates(["sym", "d"], keep="last")
    bars = bars.merge(divs, on=["sym", "d"], how="left").fillna({"a": 0})
    prev = bars.groupby("sym")["c"].shift(1)
    ref = prev - bars["a"]
    bars["r"] = np.log(bars["c"] / ref.where(ref > 0))
    bars.loc[bars["r"].abs() > LIMIT, "r"] = np.nan
    bars["div_day"] = bars["a"] > 0
    return bars


def retention(events: list[tuple[float, np.ndarray]]) -> np.ndarray:
    """R(k), k = 1..HORIZON, pooled over the events (ratio of sums: large jumps weigh more)."""
    j = np.array([e[0] for e in events])
    car = np.vstack([e[1] for e in events])
    return 1 + (car * np.sign(j)[:, None]).sum(axis=0) / np.abs(j).sum()


def fit(r: np.ndarray) -> tuple[float, float]:
    k = np.arange(1, HORIZON + 1, dtype=float)

    def loss(theta):
        p, log_h = theta
        return np.sum((r - (p + (1 - p) * 2 ** (-k / math.exp(log_h)))) ** 2)

    best = min((optimize.minimize(loss, [p0, math.log(h0)], method="Nelder-Mead") for p0 in (0.3, 0.6, 0.9)
                for h0 in (1.0, 5.0, 20.0)), key=lambda o: o.fun)
    return float(best.x[0]), float(math.exp(best.x[1]))


def main() -> None:
    with tempfile.TemporaryDirectory() as t:
        bars = load(Path(t))
    wide = bars.pivot_table(index="d", columns="sym", values="r")
    market = wide.mean(axis=1, skipna=True)[wide.notna().sum(axis=1) >= 20]
    wide = wide.loc[market.index]
    abnormal = wide.sub(market, axis=0)

    by_stock: dict[str, list[tuple[float, np.ndarray]]] = {}
    vol_by_stock: dict[str, list[tuple[float, np.ndarray]]] = {}
    old_rule_div = 0
    old_rule_total = 0
    for sym in abnormal.columns:
        a = abnormal[sym]
        raw = wide[sym]
        valid = a.dropna()
        if len(valid) < 200 or np.mean(raw.dropna() == 0) >= 0.3:
            continue
        x = valid.to_numpy()
        flags = calibrate.lee_mykland(x)
        pos = np.flatnonzero(flags)
        vol_events = []
        events = []
        series = a.to_numpy()
        jump_days = set(valid.index[pos])
        base = float(np.nanmean([v * v for d, v in a.items() if d not in jump_days and v == v]))
        index_of = {d: i for i, d in enumerate(a.index)}
        for p in pos:
            i = index_of[valid.index[p]]
            if i + HORIZON >= len(series):
                continue
            after = np.nan_to_num(series[i + 1:i + 1 + HORIZON], nan=0.0)
            events.append((float(x[p]), np.cumsum(after)))
            squares = series[i + 1:i + 1 + VOL_HORIZON] ** 2 - base
            vol_events.append((float(x[p]), squares))
        # how many jumps the raw close-to-close rule (no dividend adjustment) would have flagged on a detachment day
        rr = bars.loc[bars["sym"] == sym].set_index("d")
        unadj = np.log(rr["c"] / rr["c"].shift(1)).dropna()
        unadj = unadj[unadj.abs() <= LIMIT]
        f_old = calibrate.lee_mykland(unadj.to_numpy())
        old_rule_total += int(f_old.sum())
        old_rule_div += int(rr.loc[unadj.index[f_old], "div_day"].sum())
        if events:
            by_stock[sym] = events
        if vol_events:
            vol_by_stock[sym] = vol_events

    all_events = [e for ev in by_stock.values() for e in ev]
    years = len(market) / 250.6
    per_stock = [len(ev) / years for ev in by_stock.values()]
    r_all = retention(all_events)
    p, h = fit(r_all)
    up = [e for e in all_events if e[0] > 0]
    down = [e for e in all_events if e[0] < 0]
    p_up, h_up = fit(retention(up))
    p_down, h_down = fit(retention(down))

    rng = np.random.default_rng(SEED)
    keys = list(by_stock)
    boot = []
    for _ in range(BOOT):
        pick = rng.choice(len(keys), size=len(keys), replace=True)
        ev = [e for i in pick for e in by_stock[keys[i]]]
        boot.append(fit(retention(ev)) + (float(retention(ev)[19]),))
    boot = np.array(boot)

    def ci(col):
        lo, hi = np.percentile(boot[:, col], [2.5, 97.5])
        return [round(float(lo), 3), round(float(hi), 3)]

    def vol_fit(ev):
        j2 = np.array([e[0] ** 2 for e in ev])
        excess = np.nanmean(np.array([e[1] for e in ev]), axis=0) / j2.mean()
        k = np.arange(1, VOL_HORIZON + 1)

        def loss(theta):
            c, phi = theta
            return float(np.nansum((excess - c * phi ** (k - 1)) ** 2))

        res = optimize.minimize(loss, x0=[0.2, 0.5], bounds=[(0, 2), (0, 0.99)], method="L-BFGS-B")
        return float(res.x[0]), float(res.x[1]), excess

    all_vol = [e for ev in vol_by_stock.values() for e in ev]
    c_vol, phi_vol, excess_vol = vol_fit(all_vol)
    vkeys = list(vol_by_stock)
    vboot = []
    for _ in range(BOOT):
        pick = rng.choice(len(vkeys), size=len(vkeys), replace=True)
        c_b, phi_b, _ = vol_fit([e for i in pick for e in vol_by_stock[vkeys[i]]])
        vboot.append((c_b, phi_b))
    vboot = np.array(vboot)
    down_vol = vol_fit([e for e in all_vol if e[0] < 0])
    up_vol = vol_fit([e for e in all_vol if e[0] > 0])

    sizes = np.array([e[0] for e in all_events])
    res = {
        "sample": {"from": str(market.index[0].date()), "to": str(market.index[-1].date()), "sessions": int(len(market)),
                   "stocks": len(by_stock), "jumps": len(all_events), "seed": SEED, "bootstrap": BOOT},
        "frequency": {"per_stock_per_year_median": round(float(np.median(per_stock)), 2)},
        "size": {"abs_mean": round(float(np.abs(sizes).mean()), 4), "mean": round(float(sizes.mean()), 4),
                 "sd": round(float(sizes.std(ddof=1)), 4), "negative_share": round(float(np.mean(sizes < 0)), 3),
                 "quantiles_abs": {q: round(float(np.quantile(np.abs(sizes), q)), 4) for q in (0.25, 0.5, 0.75, 0.9)},
                 # inverse cumulative distribution of |J| at q = 0, 0.05, …, 1 (rooms draw shock sizes from it)
                 "abs_quantile_grid": [round(float(np.quantile(np.abs(sizes), q)), 4) for q in np.linspace(0, 1, 21)]},
        "frequency_per_session": {"jumps_per_session_all_stocks": round(len(all_events) / len(market), 4),
                                  "per_stock_per_session_median": round(float(np.median(per_stock)) / 250.6, 5)},
        "retention": {str(k): round(float(r_all[k - 1]), 3) for k in (1, 2, 5, 10, 20, 40, 60)},
        "fit": {"permanent_share": round(p, 3), "permanent_share_ci95": ci(0),
                "half_life_sessions": round(h, 2), "half_life_ci95": ci(1),
                "retention_20_ci95": ci(2)},
        "fit_up": {"permanent_share": round(p_up, 3), "half_life_sessions": round(h_up, 2), "jumps": len(up)},
        "fit_down": {"permanent_share": round(p_down, 3), "half_life_sessions": round(h_down, 2), "jumps": len(down)},
        "volatility_after": {
            "jumps": len(all_vol), "excess_over_j2": [round(float(v), 4) for v in excess_vol],
            "c": round(c_vol, 4), "c_ci95": [round(float(v), 4) for v in np.percentile(vboot[:, 0], [2.5, 97.5])],
            "phi": round(phi_vol, 4), "phi_ci95": [round(float(v), 4) for v in np.percentile(vboot[:, 1], [2.5, 97.5])],
            "half_life_sessions": round(math.log(0.5) / math.log(phi_vol), 2) if 0 < phi_vol < 1 else None,
            "down": {"c": round(down_vol[0], 4), "phi": round(down_vol[1], 4)},
            "up": {"c": round(up_vol[0], 4), "phi": round(up_vol[1], 4)},
        },
        "dividend_check": {"jumps_flagged_without_dividend_adjustment": old_rule_total,
                           "of_which_on_ex_dividend_days": old_rule_div},
    }
    out = HERE / "results" / "jump_aftermath.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(res, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(res, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
