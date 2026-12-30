"""
Validation du simulateur : 100 parties Arena rejouées avec le code des salles, leurs cours comparés aux cours réels
des mêmes séances sur les faits stylisés des rendements (Cont 2001).

Étapes :
1. exporte les données que lit le moteur (BvmtReplay : séances des groupes 11, 12, 13, 99 depuis 2022, dividendes) ;
2. lance backend/src/test/.../rooms/GameValidationRun.java, qui joue 100 parties Arena de 63 séances (graines
   « validation-1 » à « validation-100 ») avec RoomClock, RoomShock et BvmtReplay, et écrit les cours de clôture
   réels et simulés, les cours de 5 minutes de 20 parties et les chocs tirés ;
3. calcule les faits stylisés sur les actions du marché continu (groupe 11), réel et simulé, sur les mêmes fenêtres.

Faits stylisés (Cont 2001, « Empirical properties of asset returns: stylized facts and statistical issues ») :
- queues épaisses : kurtosis en excès des rendements journaliers standardisés, indice de queue de Hill (5 % des
  |r| les plus grands) ;
- pas d'autocorrélation linéaire : ACF de r aux retards 1, 2 et 5 ;
- regroupement de la volatilité : ACF de |r| aux retards 1, 5 et 10 ;
- asymétrie gains / pertes : coefficient d'asymétrie ;
- normalité agrégée : la kurtosis baisse quand l'horizon passe de 1 à 5 puis 20 séances ;
- effet de levier : corrélation entre r_t et |r_{t+1}| (négative sur les actions).
Chaque statistique est calculée action par action (rendements standardisés par l'écart-type de l'action, retards
pris à l'intérieur de chaque partie), puis on donne la médiane sur les actions. L'écart simulé − réel est apparié
par action (mêmes séances) : médiane des écarts et intervalle de confiance à 95 % par bootstrap sur les actions
(2 000 tirages, graine fixe). Un fait est reproduit quand l'intervalle contient 0 ou que l'écart est petit devant la
valeur.

Intrajournalier : il n'existe pas de cours de 5 minutes de la BVMT dans nos données ; on décrit les cours simulés et
on sépare ce qui vient du moteur seul (parties sans choc sur l'action) de ce qu'ajoutent les chocs.

Lecture seule sur la base. Usage (racine du dépôt) : python market-data/calibration/validate-games.py [--reuse]
(--reuse : garde les parties déjà jouées dans results/validation/ et ne refait que les statistiques)
Sorties : results/validation/ (données, séries) et results/stylized_facts.json, plus un tableau à l'écran.
"""
from __future__ import annotations

import importlib.util
import json
import math
import os
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
import pandas as pd

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
spec = importlib.util.spec_from_file_location("calibrate", HERE / "calibrate.py")
calibrate = importlib.util.module_from_spec(spec)
sys.modules["calibrate"] = calibrate
spec.loader.exec_module(calibrate)

OUT = HERE / "results" / "validation"
FROM = "2022-01-01"
GROUPS = "'11','12','13','99'"


def export() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as t:
        bars = calibrate.query_csv(
            "select b.source_symbol sym, e.metadata->>'group' grp, b.session_date d, b.high_millimes h, "
            "b.low_millimes l, b.close_millimes c, coalesce(b.volume,0) v "
            "from market.market_price_bars b join market.market_instruments_ext e on e.source_symbol = b.source_symbol "
            f"where b.session_date >= '{FROM}' and e.metadata->>'group' in ({GROUPS}) "
            "order by b.source_symbol, b.session_date", Path(t), "bars")
        divs = calibrate.query_csv(
            f"select source_symbol sym, ex_date d, amount_millimes a from market.market_dividends "
            f"where ex_date >= '{FROM}' order by 1, 2", Path(t), "divs")
    # the engine reads null high/low as 0 (BvmtReplay treats them as a single-price session)
    for col in ("h", "l"):
        bars[col] = pd.to_numeric(bars[col], errors="coerce").fillna(0).astype("int64")
    bars.to_csv(OUT / "bars.csv", index=False)
    divs.to_csv(OUT / "dividends.csv", index=False)


def run_games() -> None:
    backend = ROOT / "backend"
    mvnw = backend / ("mvnw.cmd" if os.name == "nt" else "mvnw")
    cmd = [str(mvnw), "-o", "-q", "test", "-Dtest=GameValidationRun", "-Dsurefire.failIfNoSpecifiedTests=false",
           f"-Dpif.validation.dir={OUT.as_posix()}"]
    subprocess.run(cmd, cwd=backend, check=True, stdin=subprocess.DEVNULL)


def group11() -> set[str]:
    bars = pd.read_csv(OUT / "bars.csv", usecols=["sym", "grp"], dtype=str).drop_duplicates()
    return set(bars.loc[bars["grp"] == "11", "sym"])


def facts(returns: pd.DataFrame, col: str) -> dict:
    table = per_share(returns, col)
    return summarize(table, returns, col)


def summarize(table: pd.DataFrame, returns: pd.DataFrame, col: str) -> dict:
    out = {c: float(table[c].median()) for c in table.columns if c != "share"}
    out["hill_tail_index_top5pct"] = hill(returns, col)
    out["shares"] = int(len(table))
    return out


def hill(returns: pd.DataFrame, col: str) -> float:
    """Hill tail index on the pooled standardized |r|, top 5 %."""
    pooled = []
    for _, s in returns.groupby("share"):
        r = s[col].to_numpy()
        r = r[np.isfinite(r)]
        if len(r) >= 200 and r.std() > 0:
            pooled.append(np.abs((r - r.mean()) / r.std()))
    a = np.sort(np.concatenate(pooled))[::-1]
    k = int(0.05 * len(a))
    return float(1 / np.mean(np.log(a[:k] / a[k]))) if k > 10 and a[k] > 0 else float("nan")


def paired(real: pd.DataFrame, sim: pd.DataFrame, draws: int = 2000) -> dict:
    """Median over shares of (simulated − real), with its 95 % bootstrap interval over shares."""
    m = real.merge(sim, on="share", suffixes=("_real", "_sim"))
    rng = np.random.default_rng(20261223)
    out = {}
    for c in real.columns:
        if c == "share":
            continue
        d = (m[f"{c}_sim"] - m[f"{c}_real"]).dropna().to_numpy()
        boot = np.median(d[rng.integers(0, len(d), size=(draws, len(d)))], axis=1)
        out[c] = {"median": float(np.median(d)), "ci95": [float(np.quantile(boot, 0.025)),
                                                          float(np.quantile(boot, 0.975))]}
    return out


def per_share(returns: pd.DataFrame, col: str) -> pd.DataFrame:
    """Stylized facts of the column {col} of (game, share, day, r) returns, median over shares."""
    rows = []
    for share, s in returns.groupby("share"):
        r = s[col].to_numpy()
        ok = np.isfinite(r)
        sd = r[ok].std()
        if ok.sum() < 200 or not sd > 0:
            continue
        s = s.assign(z=(s[col] - r[ok].mean()) / sd)
        z = s["z"].dropna().to_numpy()
        row = {"share": share, "kurtosis": float(pd.Series(z).kurt()), "skew": float(pd.Series(z).skew())}

        def acf(values: str, lag: int) -> float:
            num = den = 0.0
            for _, w in s.groupby("game"):
                x = w[values].to_numpy()
                x = x - 0 if values == "z" else x - s[values].mean()
                ok2 = np.isfinite(x[:-lag]) & np.isfinite(x[lag:])
                num += float(np.sum(x[:-lag][ok2] * x[lag:][ok2]))
                den += float(np.nansum(x * x))
            return num / den if den > 0 else float("nan")

        s = s.assign(a=s["z"].abs())
        for k in (1, 2, 5):
            row[f"acf_r_{k}"] = acf("z", k)
        for k in (1, 5, 10):
            row[f"acf_abs_{k}"] = acf("a", k)
        # leverage: corr(r_t, |r_{t+1}|) within each game
        pairs = []
        for _, w in s.groupby("game"):
            x = w["z"].to_numpy()
            pairs.append(np.column_stack([x[:-1], np.abs(x[1:])]))
        p = np.vstack(pairs)
        p = p[np.isfinite(p).all(axis=1)]
        row["leverage_1"] = float(np.corrcoef(p[:, 0], p[:, 1])[0, 1])
        # aggregational gaussianity: kurtosis of non-overlapping 5- and 20-session sums within each game
        for h in (5, 20):
            sums = []
            for _, w in s.groupby("game"):
                x = w[col].to_numpy()
                for i in range(0, len(x) - h + 1, h):
                    block = x[i:i + h]
                    if np.isfinite(block).all():
                        sums.append(block.sum())
            row[f"kurtosis_{h}"] = float(pd.Series(sums).kurt()) if len(sums) > 30 else float("nan")
        rows.append(row)
    return pd.DataFrame(rows)


def intraday_facts() -> dict:
    """Simulated 5-minute returns: all, then the engine alone (games without a shock on the share), with and without
    the first period (the whole move of a single-price session happens there)."""
    df = pd.read_csv(OUT / "intraday.csv", dtype={"share": str})
    shocks = pd.read_csv(OUT / "shocks.csv", dtype={"share": str})
    hit = set(zip(shocks["game"], shocks["share"]))
    df = df.sort_values(["game", "share", "day", "period"])
    df["r"] = np.log(df["sim"]).groupby([df["game"], df["share"], df["day"]]).diff()
    r = df.dropna(subset=["r"])
    clean = r[[(g, s) not in hit for g, s in zip(r["game"], r["share"])]]
    out = {"all": intraday_table(r), "engine_alone": intraday_table(clean),
           "engine_alone_without_first_period": intraday_table(clean[clean["period"] != 1])}
    tot = (r["r"] ** 2).groupby(r["period"]).sum()
    out["variance_share_by_period_top5"] = {int(k): float(v) for k, v in (tot / tot.sum()).nlargest(5).items()}
    return out


def intraday_table(r: pd.DataFrame) -> dict:
    rows = []
    for share, s in r.groupby("share"):
        x = s["r"].to_numpy()
        if x.std() == 0 or len(x) < 2000:
            continue
        z = (x - x.mean()) / x.std()
        s = s.assign(z=z)
        num1 = numa = den = dena = 0.0
        for _, w in s.groupby(["game", "day"]):
            v = w["z"].to_numpy()
            a = np.abs(v) - np.abs(z).mean()
            num1 += float(np.sum(v[:-1] * v[1:]))
            numa += float(np.sum(a[:-1] * a[1:]))
            den += float(np.sum(v * v))
            dena += float(np.sum(a * a))
        rows.append({"kurtosis": float(pd.Series(z).kurt()), "acf_r_1": num1 / den, "acf_abs_1": numa / dena,
                     "zero_share": float((x == 0).mean())})
    t = pd.DataFrame(rows)
    return {c: float(t[c].median()) for c in t.columns} | {"shares": int(len(t))}


def main() -> None:
    if "--reuse" not in sys.argv:
        export()
        run_games()
    shares = group11()
    daily = pd.read_csv(OUT / "daily.csv", dtype={"share": str})
    daily = daily[daily["share"].isin(shares)].sort_values(["game", "share", "day"])
    keys = [daily["game"], daily["share"]]
    daily["r_real"] = np.log(daily["real"]).groupby(keys).diff()
    daily["r_sim"] = np.log(daily["sim"]).groupby(keys).diff()
    ret = daily.dropna(subset=["r_real", "r_sim"])
    shocks = pd.read_csv(OUT / "shocks.csv", dtype={"share": str})
    games = int(daily["game"].nunique())
    share_sessions = int(len(daily[daily["share"].isin(shares)]))
    out = {
        "games": games,
        "sessions_per_game": int(daily["day"].max() + 1),
        "shocks": {"total": int(len(shocks)), "per_game": float(len(shocks) / games),
                   "on_group11": int(shocks["share"].isin(shares).sum()),
                   "per_group11_share_session": float(shocks["share"].isin(shares).sum() / share_sessions)},
        "real": facts(ret, "r_real"),
        "simulated": facts(ret, "r_sim"),
        "simulated_minus_real": paired(per_share(ret, "r_real"), per_share(ret, "r_sim")),
        "intraday_simulated": intraday_facts(),
    }
    (HERE / "results").mkdir(exist_ok=True)
    (HERE / "results" / "stylized_facts.json").write_text(json.dumps(out, indent=2, ensure_ascii=False),
                                                          encoding="utf-8")
    print(json.dumps(out, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
