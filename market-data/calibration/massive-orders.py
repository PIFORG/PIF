"""
Les ordres massifs : quelle taille a un « gros ordre » sur la BVMT, à quelle fréquence il arrive, et le prix
réagit-il comme le moteur le prévoit (loi en racine carrée) ?

Sert aux joueurs fictifs des salles (rooms/MassiveOrder.java). Le moteur fait déjà payer à tout ordre de Q titres la
loi en racine carrée : le prix marginal bouge de Y·σ·√(Q/V), Y = 1, σ l'écart-type des rendements et V le volume
moyen des 21 séances précédentes (BvmtReplay). Un ordre massif est donc décrit par son rapport R = Q / V.

Méthode (actions du marché continu, groupe 11, séances 2022-2026) :
- R_t = volume de la séance / volume moyen des 21 séances précédentes (fenêtre de BvmtReplay.IMPACT_WINDOW) ;
- σ_t = écart-type des log-rendements des 21 séances précédentes (rendements nets des dividendes, opérations sur
  titres exclues : mêmes règles que crash-betas.py) ;
- taille : quantiles de R sur toutes les séances cotées ; fréquence par action et par séance des séances à R ≥ k ;
- carnet ou bloc : N_t = nombre de transactions / moyenne des 21 séances précédentes. Une séance où les transactions
  montent au moins moitié moins que le volume (N ≥ R/2) a vu son volume traverser le carnet ; une séance où elles
  montent moins d'un quart (N < R/4) l'a reçu en quelques grosses transactions : des blocs négociés, au prix convenu ;
- réaction du prix : médiane de |r_t| / σ_t par tranche de R, pour chaque sorte de séance, puis la pente de
  log(médiane) sur log(R médian de la tranche), tranches d'au moins 100 séances. La loi en racine carrée prédit une
  pente de 1/2. C'est un recoupement de la forme, pas une mesure de Y : le volume d'une séance mêle achats et ventes
  (seul le déséquilibre déplace le prix), et les nouvelles font à la fois le volume et le prix.

Lecture seule. Usage (racine du dépôt) : python market-data/calibration/massive-orders.py
Sortie : results/massive_orders.json et un résumé à l'écran.
"""
from __future__ import annotations

import importlib.util
import json
import math
import sys
import tempfile
from pathlib import Path

import numpy as np
import pandas as pd

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("crash_betas", HERE / "crash-betas.py")
crash_betas = importlib.util.module_from_spec(spec)
sys.modules["crash_betas"] = crash_betas
spec.loader.exec_module(crash_betas)
calibrate = crash_betas.calibrate

WINDOW = 21
FROM = crash_betas.FROM
THRESHOLDS = [2, 3, 5, 10, 20]
MIN_BIN = 100  # sessions a tranche needs to enter the slope
BINS = [0, 0.5, 1, 1.5, 2, 3, 5, 10, 20, math.inf]


def main() -> None:
    with tempfile.TemporaryDirectory() as t:
        tmp = Path(t)
        bars = crash_betas.load(tmp)
        vol = calibrate.query_csv(
            "select b.source_symbol sym, b.session_date d, coalesce(b.volume,0) v, coalesce(b.trade_count,0) n "
            "from market.market_price_bars b join market.market_instruments_ext e using (source_symbol) "
            f"where e.metadata->>'group' = '11' and b.session_date >= '{FROM}'", tmp, "vol")
    vol["d"] = pd.to_datetime(vol["d"])
    bars = bars[bars["grp"] == "11"].merge(vol, on=["sym", "d"], how="inner").sort_values(["sym", "d"])

    rows = []
    for sym, g in bars.groupby("sym"):
        g = g.reset_index(drop=True)
        v_mean = g["v"].shift(1).rolling(WINDOW, min_periods=WINDOW).mean()
        n_mean = g["n"].shift(1).rolling(WINDOW, min_periods=WINDOW).mean()
        sigma = g["r"].shift(1).rolling(WINDOW, min_periods=10).std()
        rows.append(pd.DataFrame({"sym": sym, "d": g["d"], "R": g["v"] / v_mean, "N": g["n"] / n_mean, "r": g["r"],
                                  "sigma": sigma}))
    df = pd.concat(rows)
    df = df[np.isfinite(df["R"]) & (df["R"] >= 0)]
    sessions = int(len(df))

    quantiles = {f"q{int(q * 1000) / 10:g}": float(df["R"].quantile(q)) for q in (0.5, 0.9, 0.95, 0.99, 0.999)}
    frequency = {f"R>={k}": {"sessions": int((df["R"] >= k).sum()),
                             "per_share_per_session": float((df["R"] >= k).mean()),
                             "per_share_per_year": float((df["R"] >= k).mean() * 250)} for k in THRESHOLDS}
    top = df.sort_values("R", ascending=False).head(5)

    react = df[np.isfinite(df["r"]) & (df["sigma"] > 0)].copy()
    react["z"] = react["r"].abs() / react["sigma"]
    react["bin"] = pd.cut(react["R"], BINS, right=False)

    def by_bin(part: pd.DataFrame) -> pd.DataFrame:
        t = part.groupby("bin", observed=True).agg(n=("z", "size"), R=("R", "median"), z=("z", "median"),
                                                  up=("r", lambda x: float((x > 0).mean())))
        return t[t["n"] >= 30]

    def slope(t: pd.DataFrame) -> float:
        # slope of log(median |r|/σ) on log(median R), above the normal volume (R ≥ 1)
        above = t[(t["R"] >= 1) & (t["n"] >= MIN_BIN)]
        return float(np.polyfit(np.log(above["R"]), np.log(above["z"]), 1)[0]) if len(above) >= 3 else float("nan")

    def rows_of(t: pd.DataFrame) -> list:
        return [{"R_from": float(b.left), "R_to": float(b.right), "n": int(x.n), "R_median": float(x.R),
                 "abs_r_over_sigma_median": float(x.z), "ratio_to_sqrt_R": float(x.z / math.sqrt(x.R)),
                 "share_up": float(x.up)} for b, x in t.iterrows()]

    table = by_bin(react)
    book = react[react["N"] >= react["R"] / 2]
    blocks = react[react["N"] < react["R"] / 4]
    book_table, block_table = by_bin(book), by_bin(blocks)
    big = react[react["R"] >= 5]
    book_big = book[book["R"] >= 5]
    book_quantiles = {f"q{int(q * 1000) / 10:g}": float(book_big["R"].quantile(q)) for q in (0.5, 0.9, 0.99)}

    out = {
        "sample": {"from": FROM, "shares": int(df["sym"].nunique()), "sessions": sessions, "window": WINDOW},
        "R_quantiles": quantiles,
        "frequency": frequency,
        "largest": [{"isin": r.sym, "date": str(r.d.date()), "R": float(r.R)} for r in top.itertuples()],
        "reaction_by_R": rows_of(table),
        "sqrt_law_slope_above_1": slope(table),
        "through_the_book": {"rule": "N >= R/2", "reaction_by_R": rows_of(book_table),
                             "sqrt_law_slope_above_1": slope(book_table),
                             "R_quantiles_of_sessions_R_ge_5": book_quantiles,
                             "R_max": float(book["R"].max()),
                             "sessions_R_ge_5_per_share_per_session": float(len(book_big) / sessions)},
        "blocks": {"rule": "N < R/4", "reaction_by_R": rows_of(block_table),
                   "share_of_sessions_R_ge_5": float((big["N"] < big["R"] / 4).mean())},
    }
    (HERE / "results").mkdir(exist_ok=True)
    (HERE / "results" / "massive_orders.json").write_text(json.dumps(out, indent=2, ensure_ascii=False),
                                                          encoding="utf-8")
    print(json.dumps(out, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
