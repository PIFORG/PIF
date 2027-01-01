"""
Mesure des épisodes de crise rejoués par les salles Archive (rooms/CrisisTimelineCatalog.java).

Indice : moyenne équipondérée des log-rendements journaliers des actions du groupe 11 (marché continu),
le même substitut du TUNINDEX que la calibration (le TUNINDEX n'est pas en base). Rendement d'une action :
r = ln(C_t / (C_{t-1} - D_t)), D_t = dividende détaché ce jour-là (le détachement n'est pas une baisse de
marché). |r| > ln(1,0615) est une opération sur titres (au-delà du seuil statique de 6 % + arrondi), exclue.
Une séance compte si au moins 20 actions ont un rendement.

Histoire 2018-2021 (option --history) : le même indice sur les séances d'avant 2022, où la plus forte baisse est le
krach COVID de 2020. Les dividendes de ces années ne sont pas en base : l'indice y est un indice de prix (c'est aussi ce
que le rejeu montre). Du 18/03 au 05/06/2020, la BVMT avait ramené ses seuils statiques à 3 % (avis du 18/03/2020,
retour aux règles habituelles le 08/06/2020) : un mouvement au-delà y est un événement, exclu.

Règles des fenêtres (docs/CALIBRATION.md, « Épisodes de crise ») :
- épisode de baisse : 5 séances avant le pic, jusqu'au retour au pic, au plus 63 séances après le creux ;
- choc mondial daté (SVB) : 5 séances avant l'événement, 21 séances après.

Lecture seule : la base est seulement interrogée (psql \\copy vers un fichier temporaire).
Usage (racine du dépôt) : python -I market-data/crises/measure-episodes.py
Prérequis : Python 3.10+, psql. DATABASE_URL est lu dans backend/.env (variable PSQL pour le chemin de psql).
"""
from __future__ import annotations

import collections
import csv
import math
import os
import shutil
import subprocess
import tempfile
from pathlib import Path
from urllib.parse import unquote, urlparse

ROOT = Path(__file__).resolve().parents[2]
FROM = "2022-01-01"           # les épisodes rejoués par la boucle : séances 2022-2026, dividendes connus
HISTORY = ("2018-01-01", "2021-12-31")  # --history : l'histoire rejouée avant la boucle
COVID = ("2020-03-18", "2020-06-08", math.log(1.03))  # régime COVID de la BVMT : seuils statiques à 3 %
LIMIT = math.log(1.0615)      # opération sur titres au-delà de ce mouvement
MIN_SHARES = 20
PRE, MAX_AFTER_TROUGH, SHOCK_AFTER = 5, 63, 21


def database_url() -> str:
    for line in (ROOT / "backend" / ".env").read_text(encoding="utf-8").splitlines():
        if line.startswith("DATABASE_URL="):
            return line.split("=", 1)[1].strip().strip('"')
    raise SystemExit("DATABASE_URL absent de backend/.env")


def psql() -> str:
    found = os.environ.get("PSQL") or shutil.which("psql")
    default = Path("C:/Program Files/PostgreSQL/17/bin/psql.exe")
    if found:
        return found
    if default.exists():
        return str(default)
    raise SystemExit("psql introuvable : définir PSQL")


def query(sql: str, tmp: Path, name: str) -> list[list[str]]:
    u = urlparse(database_url())
    target = (tmp / f"{name}.csv").as_posix()
    cmd = [psql(), "-h", u.hostname or "localhost", "-p", str(u.port or 5432), "-U", unquote(u.username or ""),
           "-d", u.path.lstrip("/").split("?")[0], "-w", "-v", "ON_ERROR_STOP=1",
           "-c", f"\\copy ({sql}) to '{target}' with csv"]
    env = dict(os.environ, PGPASSWORD=unquote(u.password or ""))
    subprocess.run(cmd, env=env, check=True, stdin=subprocess.DEVNULL, capture_output=True)
    with open(target, encoding="utf-8") as f:
        return list(csv.reader(f))


def index(tmp: Path, start: str = FROM, end: str = "2100-01-01") -> list[tuple[str, float]]:
    bars = query("select b.source_symbol, b.session_date, b.close_millimes from market.market_price_bars b "
                 "join market.market_instruments_ext e using (source_symbol) "
                 f"where e.metadata->>'group' = '11' and b.session_date >= '{start}' "
                 f"and b.session_date <= '{end}' and b.close_millimes > 0 "
                 "order by 1, 2", tmp, "bars")
    divs = query(f"select source_symbol, ex_date, amount_millimes from market.market_dividends "
                 f"where ex_date >= '{FROM}'", tmp, "dividends")
    div = {(s, d): int(a) for s, d, a in divs}
    by = collections.defaultdict(list)
    for s, d, c in bars:
        by[s].append((d, int(c)))
    rets = collections.defaultdict(list)
    for s, rows in by.items():
        for (_, c0), (d1, c1) in zip(rows, rows[1:]):
            ref = c0 - div.get((s, d1), 0)
            if ref <= 0:
                continue
            r = math.log(c1 / ref)
            limit = COVID[2] + 0.0015 if COVID[0] <= d1 < COVID[1] else LIMIT
            if abs(r) <= limit:
                rets[d1].append(r)
    level, out = 0.0, []
    for d in sorted(d for d in rets if len(rets[d]) >= MIN_SHARES):
        level += sum(rets[d]) / len(rets[d])
        out.append((d, level))
    return out


def main() -> None:
    import sys
    with tempfile.TemporaryDirectory() as t:
        idx = index(Path(t), *HISTORY) if "--history" in sys.argv else index(Path(t))
    dates = [d for d, _ in idx]
    lev = [x for _, x in idx]

    def pct(a: int, b: int) -> float:
        return round(100 * (math.exp(lev[b] - lev[a]) - 1), 1)

    print(f"Séances : {len(idx)} ({dates[0]} -> {dates[-1]}), total {pct(0, len(idx) - 1)} %")
    worst = sorted(range(1, len(idx)), key=lambda k: lev[k] - lev[k - 1])[:8]
    print("Pires séances :", [(dates[k], pct(k - 1, k)) for k in worst])

    # baisses pic -> creux, sans chevauchement, par ampleur
    peak, dds = 0, []
    for j in range(1, len(idx)):
        if lev[j] > lev[peak]:
            peak = j
        dds.append((lev[j] - lev[peak], peak, j))
    chosen: list[tuple[float, int, int]] = []
    for dd, p, t in sorted(dds):
        if all(t < cp or p > ct for _, cp, ct in chosen):
            chosen.append((dd, p, t))
        if len(chosen) == (1 if "--history" in sys.argv else 4):
            break

    print("--- épisodes de baisse")
    for _, p, t in chosen:
        rec = next((k for k in range(t, len(idx)) if lev[k] >= lev[p]), None)
        end = min(rec if rec is not None else len(idx) - 1, t + MAX_AFTER_TROUGH, len(idx) - 1)
        s = max(0, p - PRE)
        w = min(range(s + 1, end + 1), key=lambda k: lev[k] - lev[k - 1])
        print(dict(debut=dates[s], pic=dates[p], creux=dates[t], fin=dates[end], baisse=pct(p, t), seances=t - p,
                   retour=dates[rec] if rec is not None else None, pire=dates[w], pirePct=pct(w - 1, w)))

    if "--history" in sys.argv:
        # without the dividends of those years, a long fall accumulates their detachments: the fall is measured from
        # October to April, outside the season of the detachments (as crash-betas.py measures the market's bound)
        best = None
        for j in range(1, len(idx)):
            if int(dates[j][5:7]) in (5, 6, 7, 8, 9):
                continue
            k = j
            while k > 0 and int(dates[k - 1][5:7]) not in (5, 6, 7, 8, 9):
                k -= 1
            p = max(range(k, j + 1), key=lambda i: lev[i])
            if best is None or lev[j] - lev[p] < best[0]:
                best = (lev[j] - lev[p], p, j)
        _, p, t = best
        rec = next((k for k in range(t, len(idx)) if lev[k] >= lev[p]), None)
        end = min(rec if rec is not None else len(idx) - 1, t + MAX_AFTER_TROUGH, len(idx) - 1)
        s0 = max(0, p - PRE)
        w = min(range(s0 + 1, end + 1), key=lambda k: lev[k] - lev[k - 1])
        print("--- baisse de l'histoire hors saison des détachements")
        print(dict(debut=dates[s0], pic=dates[p], creux=dates[t], fin=dates[end], baisse=pct(p, t), seances=t - p,
                   retour=dates[rec] if rec is not None else None, pire=dates[w], pirePct=pct(w - 1, w),
                   fin_vs_creux=pct(t, end), fin_vs_pic=pct(p, end)))
        for d in ("2020-03-02", "2020-03-11", "2020-03-18", "2020-03-20", "2020-03-23", "2020-06-08"):
            i = next(i for i, x in enumerate(dates) if x >= d)
            print(d, "->", dates[i], "vs pic", pct(p, i), "séance", pct(i - 1, i))
        return
    print("--- choc mondial daté")
    for name, event in (("SVB", "2023-03-10"),):
        e = next(i for i, d in enumerate(dates) if d >= event)
        s, end = e - PRE, min(e + SHOCK_AFTER, len(idx) - 1)
        w = min(range(s + 1, end + 1), key=lambda k: lev[k] - lev[k - 1])
        print(dict(nom=name, debut=dates[s], evenement=dates[e], fin=dates[end], variation=pct(s, end),
                   pire=dates[w], pirePct=pct(w - 1, w)))


if __name__ == "__main__":
    main()
