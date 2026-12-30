"""
Le crash sectoriel du meneur de jeu : comment chaque action réagit à une baisse de son secteur, et jusqu'où un crash
sectoriel peut aller.

Sert à rooms/GameMasterCrash.java (portée SECTOR). Le meneur fixe la baisse −M de l'indice du secteur (moyenne
équipondérée des rendements de ses actions). Chaque action baisse de son espérance conditionnelle à cette baisse :
E[r_i | r_S = ln(1 − M)] = β_i × ln(1 − M), β_i la pente de la régression de r_i sur r_S (modèle de marché de Sharpe
1963, le secteur tenant lieu de marché).

L'indice contient l'action elle-même : c'est l'indice que fixe le meneur. Conséquence exacte : la moyenne des β_i d'un
secteur vaut 1 (Σ cov(r_i, r_S) / N = var(r_S)), donc l'indice du secteur baisse bien de M. Le crash de marché
(crash-betas.py) mesure au contraire ses β sans l'action, puis les divise par leur moyenne : même résultat, l'indice
baisse de M. Ici, sans l'action, les secteurs peu liquides donnent des β moyens proches de 0 (actions qui ne bougent
pas ensemble au jour le jour) et la division n'aurait plus de sens.

Méthode :
- secteurs : backend/src/main/resources/market/bvmt-sectors.csv (classification officielle de la BVMT, sources citées
  dans le fichier) ;
- rendements nets des dividendes, opérations sur titres exclues : mêmes règles que crash-betas.py (fonction load) ;
- indice du secteur = moyenne équipondérée des rendements du jour de ses actions cotées ce jour-là ;
- β de Scholes et Williams (1977), ρ = autocorrélation d'ordre 1 de l'indice du secteur : il corrige le décalage des
  titres peu échangés et garde la propriété « moyenne = 1 » (les termes β₋₁ et β₊₁ ont pour moyenne ρ) ;
- un β négatif compte pour 0, comme dans le crash de marché (pas de réaction mesurée), puis les β du secteur sont
  divisés par leur moyenne : l'indice baisse exactement de M même avec un panel incomplet ;
- au moins 120 rendements ; sinon β = médiane des β mesurés du secteur (conception) ; une action seule dans son
  secteur est l'indice du secteur : β = 1 ;
- repères d'ampleur : pire séance et pire baisse (sommet → creux) de l'indice de chaque secteur ; la pire baisse
  borne le crash sectoriel, comme la pire baisse du marché borne le crash de marché.

Échantillon : séances 2022-2026. Lecture seule.
Usage (racine du dépôt) : python market-data/calibration/sector-betas.py
Sorties : results/sector_betas.json, backend/src/main/resources/market/bvmt-sector-betas.csv.
"""
from __future__ import annotations

import importlib.util
import json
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

MARKET = HERE.parent.parent / "backend" / "src" / "main" / "resources" / "market"
SECTORS = MARKET / "bvmt-sectors.csv"
RESOURCE = MARKET / "bvmt-sector-betas.csv"
MIN_OBS = crash_betas.MIN_OBS


def scholes_williams(ri: pd.Series, rs: pd.Series, rho: float) -> tuple[float, int]:
    df = pd.DataFrame({"ri": ri, "rs": rs, "lag": rs.shift(1), "lead": rs.shift(-1)}).dropna()
    if len(df) < MIN_OBS:
        return float("nan"), int(len(df))
    y = df["ri"].to_numpy()
    b = [crash_betas.regress(y, df[c].to_numpy()) for c in ("lag", "rs", "lead")]
    return sum(b) / (1 + 2 * rho), int(len(df))


def main() -> None:
    sectors = pd.read_csv(SECTORS, comment="#", dtype=str).fillna("")
    sectors = sectors[sectors["sector"] != ""]
    with tempfile.TemporaryDirectory() as t:
        bars = crash_betas.load(Path(t))
    wide = bars.pivot_table(index="d", columns="isin", values="r")

    rows, by_sector = [], {}
    for sector, members in sectors.groupby("sector"):
        isins = [i for i in members["isin"] if i in wide.columns]
        block = wide[isins]
        cnt = block.notna().sum(axis=1)
        tot = block.sum(axis=1)
        index = (tot / cnt).where(cnt >= 1).dropna()
        rho = float(index.autocorr(1)) if len(index) > 2 else 0.0
        dd, top, trough = crash_betas.worst_drawdown(index) if len(index) else (float("nan"), "", "")
        measured = []
        for isin in members["isin"]:
            row = {"isin": isin, "sector": sector, "n": 0}
            if len(members) == 1:
                row |= {"beta": 1.0, "source": "seule action du secteur", "n": int(wide[isin].notna().sum()) if isin in wide else 0}
            elif isin in wide.columns:
                beta, n = scholes_williams(wide[isin], index, rho)
                row["n"] = n
                if np.isfinite(beta):
                    row |= {"beta": beta, "source": "mesuré"}
                    measured.append(beta)
            rows.append(row)
        worst_day = (float(np.expm1(index.min())), str(index.idxmin().date())) if len(index) else (float("nan"), "")
        by_sector[sector] = {"members": int(len(members)), "with_prices": len(isins), "rho": rho,
                             "worst_session": {"value": worst_day[0], "date": worst_day[1]},
                             "worst_drawdown": {"value": dd, "peak": top, "trough": trough},
                             "beta_median": float(np.median(measured)) if measured else None,
                             "beta_mean_raw": float(np.mean(measured)) if measured else None}

    betas = pd.DataFrame(rows)
    overall = float(betas.loc[betas["source"] == "mesuré", "beta"].median())
    for i, r in betas.iterrows():
        if pd.isna(r.get("beta")):
            med = by_sector[r["sector"]]["beta_median"]
            betas.at[i, "beta"] = med if med is not None else overall
            betas.at[i, "source"] = "médiane du secteur" if med is not None else "médiane de tous les secteurs"

    betas["response"] = betas["beta"].clip(lower=0)
    betas["response"] = betas["response"] / betas.groupby("sector")["response"].transform("mean")

    out = {"sample": {"from": crash_betas.FROM, "shares": int(len(betas)),
                      "measured": int((betas["source"] == "mesuré").sum()), "beta_median_all": overall},
           "sectors": by_sector}
    (HERE / "results").mkdir(exist_ok=True)
    (HERE / "results" / "sector_betas.json").write_text(json.dumps(out, indent=2, ensure_ascii=False), encoding="utf-8")

    lines = [
        "# Bêtas des actions BVMT face à leur secteur (indice équipondéré du secteur, sans l'action), séances 2022-2026.",
        "# Méthode : Scholes et Williams (1977) ; secteurs : bvmt-sectors.csv ; script market-data/calibration/sector-betas.py.",
        "# response = max(0, β) / moyenne du secteur : l'action baisse de response × ln(1 − M) quand le secteur baisse de M.",
        "# source = « mesuré » (au moins 120 rendements), « médiane du secteur » ou « seule action du secteur » (β = 1).",
        "# Pire séance et pire baisse (sommet → creux) de l'indice de chaque secteur : lignes « session » et « drawdown »",
        "# (valeur, date ou période, nombre d'actions avec des cours).",
        "isin,sector,beta,response,source,observations",
    ]
    for r in betas.sort_values(["sector", "isin"]).itertuples():
        lines.append(f"{r.isin},{r.sector},{r.beta:.4f},{r.response:.4f},{r.source},{r.n}")
    for sector, s in sorted(by_sector.items()):
        lines.append(f"drawdown,{sector},{s['worst_drawdown']['value']:.4f},,{s['worst_drawdown']['peak']} → "
                     f"{s['worst_drawdown']['trough']},{s['with_prices']}")
    for sector, s in sorted(by_sector.items()):
        lines.append(f"session,{sector},{s['worst_session']['value']:.4f},,{s['worst_session']['date']},{s['with_prices']}")
    RESOURCE.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(json.dumps(out, indent=2, ensure_ascii=False))
    print(f"{len(betas)} bêtas écrits dans {RESOURCE}")


if __name__ == "__main__":
    main()
