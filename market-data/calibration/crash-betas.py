"""
Le crash du meneur de jeu : comment chaque action BVMT réagit à une baisse du marché, et jusqu'où un crash peut aller.

Sert à rooms/GameMasterCrash.java. Un crash de marché de −M fait baisser l'action i de β_i·M (modèle de marché à un
facteur, Sharpe 1963) ; rien n'est choisi à la main : β_i et les repères d'ampleur sont mesurés ici.

Méthode :
- rendement r_t = ln(C_t / (C_{t−1} − D_t)), D_t le dividende détaché ce jour-là ; |r| > ln(1,0615) (au-delà du seuil
  statique) est une opération sur titres, exclue (mêmes règles que jump-aftermath.py) ;
- marché m_t = moyenne équipondérée des rendements du groupe 11 (substitut du TUNINDEX, ≥ 20 titres), sans l'action
  elle-même quand elle en fait partie ;
- β de Scholes et Williams (1977) : (β₋₁ + β₀ + β₊₁) / (1 + 2ρ_m), ρ_m l'autocorrélation d'ordre 1 du marché. Il
  corrige le biais des titres peu échangés (le cours d'hier reflète le marché d'avant-hier). β OLS et β de Dimson
  (1979) sont donnés pour comparaison ;
- au moins 120 rendements par action ; sinon, β = médiane des β mesurés de son groupe de cotation (conception) ;
- repères d'ampleur du marché, sur l'indice 2018-2026 (krach COVID de 2020 compris) : pire séance ; pire baisse d'un
  sommet à un creux. Les dividendes 2018-2021 ne sont pas en base : un détachement y fait baisser l'indice à tort, et
  une baisse longue en accumule plusieurs. Sur ces années, les baisses sont donc mesurées hors de la saison des
  détachements (mai à septembre, 91 % des détachements mesurés en 2022-2026), sur chaque segment d'octobre à avril ;
  sur 2022-2026, où les dividendes sont connus, sur toute la période. La borne du crash de marché est la plus grande ;
- pire baisse d'une action d'un sommet à un creux, sur 2022-2026 (cours ajustés des dividendes et des opérations sur
  titres).

Échantillon : séances 2022-2026 (celles que les salles rejouent), actions des groupes 11, 12, 13 et 99 (celles que le
rejeu cote, BvmtReplay.EQUITY_GROUPS), identifiées par le code que le rejeu utilise.

Lecture seule. Usage (racine du dépôt) : python market-data/calibration/crash-betas.py
Sorties : results/crash_betas.json, backend/src/main/resources/market/bvmt-betas.csv et un résumé à l'écran.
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
spec = importlib.util.spec_from_file_location("calibrate", HERE / "calibrate.py")
calibrate = importlib.util.module_from_spec(spec)
sys.modules["calibrate"] = calibrate
spec.loader.exec_module(calibrate)

FROM = "2022-01-01"
HISTORY_FROM = "2018-01-01"  # the market's markers: the index over every stored session
LIMIT = math.log(1.0615)
MIN_OBS = 120
# the listing groups the replay plays (BvmtReplay.EQUITY_GROUPS): the shares a room can trade
GROUPS = "'11','12','13','99'"
RESOURCE = HERE.parent.parent / "backend" / "src" / "main" / "resources" / "market" / "bvmt-betas.csv"


def load(tmp: Path, start: str = FROM) -> pd.DataFrame:
    bars = calibrate.query_csv(
        "select b.source_symbol sym, b.source_symbol isin, e.metadata->>'group' grp, b.session_date d, b.close_millimes c "
        "from market.market_price_bars b join market.market_instruments_ext e using (source_symbol) "
        f"where e.metadata->>'group' in ({GROUPS}) and b.session_date >= '{start}' and b.close_millimes > 0", tmp, "bars")
    divs = calibrate.query_csv(
        f"select source_symbol sym, ex_date d, amount_millimes a from market.market_dividends where ex_date >= '{start}'",
        tmp, "divs")
    bars["d"] = pd.to_datetime(bars["d"])
    divs["d"] = pd.to_datetime(divs["d"])
    bars = bars.sort_values(["sym", "d"]).drop_duplicates(["sym", "d"], keep="last")
    bars = bars.merge(divs, on=["sym", "d"], how="left").fillna({"a": 0})
    prev = bars.groupby("sym")["c"].shift(1)
    ref = prev - bars["a"]
    bars["r"] = np.log(bars["c"] / ref.where(ref > 0))
    bars.loc[bars["r"].abs() > LIMIT, "r"] = np.nan
    # COVID regime (BVMT notices of 18/03 and 04/06/2020): 3 % thresholds, a larger move is an event, not the market
    covid = (bars["d"] >= pd.Timestamp(calibrate.COVID_FROM)) & (bars["d"] < pd.Timestamp(calibrate.COVID_UNTIL))
    bars.loc[covid & (bars["r"].abs() > np.log1p(calibrate.LIMIT_COVID) + 0.0015), "r"] = np.nan
    return bars


def regress(y: np.ndarray, x: np.ndarray) -> float:
    return float(np.polyfit(x, y, 1)[0])


def worst_drawdown(log_returns: pd.Series) -> tuple[float, str, str]:
    level = log_returns.fillna(0).cumsum()
    peak = level.cummax()
    dd = np.expm1(level - peak)
    trough = dd.idxmin()
    top = level.loc[:trough].idxmax()
    return float(dd.min()), str(top.date()), str(trough.date())


def main() -> None:
    with tempfile.TemporaryDirectory() as t:
        bars = load(Path(t))
    wide = bars.pivot_table(index="d", columns="isin", values="r")
    groups = bars.drop_duplicates("isin").set_index("isin")["grp"]
    names = bars.drop_duplicates("isin").set_index("isin")["sym"]
    continuous = [s for s in wide.columns if groups.get(s) == "11"]
    cnt = wide[continuous].notna().sum(axis=1)
    tot = wide[continuous].sum(axis=1)
    market = (tot / cnt).where(cnt >= 20).dropna()
    rho = float(market.autocorr(1))

    rows = []
    for isin in wide.columns:
        ri = wide[isin]
        if isin in continuous:
            # leave-one-out market: this share's own return is not on both sides
            n_out = cnt - ri.notna().astype(int)
            rm = ((tot - ri.fillna(0)) / n_out).where(n_out >= 19)
        else:
            rm = market
        df = pd.DataFrame({"ri": ri, "rm": rm, "lag": rm.shift(1), "lead": rm.shift(-1)}).dropna()
        row = {"isin": isin, "group": groups.get(isin), "n": int(len(df))}
        if len(df) >= MIN_OBS:
            b0 = regress(df["ri"].to_numpy(), df["rm"].to_numpy())
            bl = regress(df["ri"].to_numpy(), df["lag"].to_numpy())
            bf = regress(df["ri"].to_numpy(), df["lead"].to_numpy())
            x = np.column_stack([np.ones(len(df)), df["lag"], df["rm"], df["lead"]])
            coef, *_ = np.linalg.lstsq(x, df["ri"].to_numpy(), rcond=None)
            row |= {"beta_ols": b0, "beta_dimson": float(coef[1:].sum()), "beta_sw": (bl + b0 + bf) / (1 + 2 * rho),
                    "source": "mesuré"}
        rows.append(row)
    betas = pd.DataFrame(rows)
    measured = betas[betas["source"] == "mesuré"]
    medians = measured.groupby("group")["beta_sw"].median()
    overall = float(measured["beta_sw"].median())
    missing = betas["source"] != "mesuré"
    betas.loc[missing, "beta_sw"] = betas.loc[missing, "group"].map(medians).fillna(overall)
    betas.loc[missing, "source"] = "médiane du groupe " + betas.loc[missing, "group"].fillna("?")

    # the market's markers on the index over every stored session (2018-2026)
    with tempfile.TemporaryDirectory() as t:
        hist = load(Path(t), HISTORY_FROM)
    hw = hist[hist["grp"] == "11"].pivot_table(index="d", columns="isin", values="r")
    hcnt = hw.notna().sum(axis=1)
    history_index = (hw.sum(axis=1) / hcnt).where(hcnt >= 20).dropna()
    worst_session = float(np.expm1(history_index.min()))
    worst_session_date = str(history_index.idxmin().date())
    falls = [(*worst_drawdown(market), "2022-2026")]
    early = history_index[history_index.index < pd.Timestamp(FROM)]
    # history segments outside the dividend season: October to April
    season = early.index.month.isin([5, 6, 7, 8, 9])
    segment = (season != np.roll(season, 1)).cumsum()
    for _, part in early[~season].groupby(segment[~season]):
        if len(part) >= 20:
            falls.append((*worst_drawdown(part), "octobre-avril"))
    m_dd, m_top, m_trough, m_window = min(falls)
    share_dd = []
    for isin in wide.columns:
        r = wide[isin].dropna()
        if len(r) >= MIN_OBS:
            dd, top, trough = worst_drawdown(r)
            share_dd.append((dd, isin, top, trough))
    share_dd.sort()
    s_dd, s_isin, s_top, s_trough = share_dd[0]

    out = {
        "sample": {"from": FROM, "sessions_market": int(len(market)), "shares": int(len(betas)),
                   "measured": int(len(measured)), "rho_market_lag1": rho},
        "beta_sw": {"median": float(measured["beta_sw"].median()),
                    "q10": float(measured["beta_sw"].quantile(0.1)), "q90": float(measured["beta_sw"].quantile(0.9)),
                    "median_by_group": {k: float(v) for k, v in medians.items()},
                    "median_continuous": float(measured.loc[measured["group"] == "11", "beta_sw"].median())},
        # A market crash of M moves each share by beta·ln(1 - M): the room's index (equal-weighted mean of the
        # group 11 log-returns, the circuit breaker's index) then moves by mean(beta of group 11)·ln(1 - M).
        # (a negative beta counts as 0, as in the room: no measured reaction)
        "index_response": {"mean_beta_group11": float(betas.loc[betas["group"] == "11", "beta_sw"].clip(lower=0).mean()),
                           "members": int((betas["group"] == "11").sum())},
        "beta_ols_median": float(measured["beta_ols"].median()),
        "beta_dimson_median": float(measured["beta_dimson"].median()),
        "markers": {
            "market_sample": {"from": HISTORY_FROM, "sessions": int(len(history_index))},
            "market_worst_session": {"value": worst_session, "date": worst_session_date},
            "market_worst_drawdown": {"value": m_dd, "peak": m_top, "trough": m_trough, "window": m_window},
            "market_drawdown_2022_2026": {"value": falls[0][0], "peak": falls[0][1], "trough": falls[0][2]},
            "share_worst_drawdown": {"value": s_dd, "isin": s_isin, "name": str(names.get(s_isin)), "peak": s_top,
                                     "trough": s_trough},
            "share_drawdown_median": float(np.median([d[0] for d in share_dd])),
        },
    }
    (HERE / "results").mkdir(exist_ok=True)
    (HERE / "results" / "crash_betas.json").write_text(json.dumps(out, indent=2, ensure_ascii=False), encoding="utf-8")

    lines = [
        "# Bêtas des actions BVMT face au marché (moyenne équipondérée du groupe 11), séances 2022-2026.",
        "# Méthode : Scholes et Williams (1977), rendements nets des dividendes ; script "
        "market-data/calibration/crash-betas.py.",
        "# source = « mesuré » (au moins 120 rendements) ou la médiane des bêtas mesurés du groupe de cotation ;",
        "# group = groupe de cotation (11 : continu, les actions de l'indice).",
        "isin,beta,source,observations,group",
    ]
    for r in betas.sort_values("isin").itertuples():
        lines.append(f"{r.isin},{r.beta_sw:.4f},{r.source},{r.n},{r.group}")
    RESOURCE.write_text("\n".join(lines) + "\n", encoding="utf-8")

    print(json.dumps(out, indent=2, ensure_ascii=False))
    print(f"{len(betas)} bêtas écrits dans {RESOURCE}")


if __name__ == "__main__":
    main()
