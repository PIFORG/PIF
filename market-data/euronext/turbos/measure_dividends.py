"""Points de dividende du CAC 40 implicites dans l'indice dividendes bruts reinvestis (CAC 40 GR, QS0011131834).

GR(t)/GR(t-1) = (P(t) + D(t)) / P(t-1)  =>  D(t) = P(t-1) * GR(t)/GR(t-1) - P(t),  delta(t) = D(t) / P(t-1).
Usage : python -I measure_dividends.py data/raw/euronext/PX1.csv data/raw/turbos/PX1GR.csv
"""
import sys, csv, datetime as dt
from collections import defaultdict

def load(path):
    out = {}
    with open(path, encoding='utf-8-sig') as f:
        for row in csv.reader(f, delimiter=';'):
            if len(row) > 5 and row[0][:2].isdigit():
                d = dt.datetime.strptime(row[0], '%d/%m/%Y').date()
                out[d] = float(row[5])
    return out

p, gr = load(sys.argv[1]), load(sys.argv[2])
days = sorted(set(p) & set(gr))
print(f'séances communes {len(days)} : {days[0]} -> {days[-1]} (prix {len(p)}, GR {len(gr)})')
rows, by_year = [], defaultdict(float)
for a, b in zip(days, days[1:]):
    d = p[a] * gr[b] / gr[a] - p[b]
    rows.append((b, d, d / p[a]))
    by_year[b.year] += d
noise = sorted(abs(r[1]) for r in rows if abs(r[1]) < 0.5)
print('bruit (|D| < 0,5 pt) : médiane %.4f pt' % noise[len(noise) // 2])
big = [r for r in rows if r[1] > 0.5]
print(f'jours de détachement (D > 0,5 pt) : {len(big)}')
for y, s in sorted(by_year.items()):
    print(f'  {y} : {s:8.1f} points')
yearly = [s for y, s in by_year.items() if y == 2025]
print('rendement 2025 : %.2f %% du CAC moyen' % (100 * by_year[2025] / (sum(p[d] for d in days if d.year == 2025) / sum(1 for d in days if d.year == 2025))))
neg = [r for r in rows if r[1] < -0.5]
print(f'jours D < -0,5 pt : {len(neg)}', [(str(r[0]), round(r[1], 2)) for r in neg[:5]])
print('plus gros jours :', [(str(r[0]), round(r[1], 1), '%.3f%%' % (100 * r[2])) for r in sorted(rows, key=lambda r: -r[1])[:8]])
with open(sys.argv[3] if len(sys.argv) > 3 else 'cac40_dividend_points.csv', 'w', newline='') as f:
    w = csv.writer(f, delimiter=';'); w.writerow(['date', 'points', 'fraction'])
    for b, d, frac in rows: w.writerow([b.isoformat(), f'{d:.4f}', f'{frac:.8f}'])
