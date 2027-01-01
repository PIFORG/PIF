# Backtest

Rejoue une stratégie sur les vraies séances que le jeu a déjà montrées, avec les prix et les coûts du desk. Rien n'est
écrit en base.

## Routes (compte connecté)

| Méthode | Chemin | Rôle |
| --- | --- | --- |
| `GET` | `/api/backtests/strategies` | Les stratégies, et pour chaque marché les séances utilisables |
| `POST` | `/api/backtests/run` | `strategy`, `symbols` (1 à 7, un seul marché), `start`, `end`, `params`, `initialCash` (1 000 à 1 000 000) |

La réponse donne la courbe, celle d'« acheter et conserver », les mesures des deux, les ordres, les frais et les hypothèses.

## Stratégies

- `BUY_AND_HOLD` : parts égales, un seul achat.
- `MA_CROSSOVER` : un seul titre, détenu tant que la moyenne courte dépasse la longue (`shortPeriod`, `longPeriod` ; 1 et 50
  par défaut, première règle de Brock, Lakonishok et LeBaron 1992).
- `PERIODIC_REBALANCE` : au moins deux titres, remis à parts égales toutes les `rebalanceEvery` séances (21 par défaut).

## Exécution

- Décision après la clôture de la séance t, ordre à la clôture de t+1. La période s'arrête à la veille de la séance rejouée.
- Prix : clôture × (1 ± κ√Q), le fixing de clôture du desk, avec κ = σ/√V sur les 21 séances précédentes.
- Lots entiers, au plus le volume moyen V d'une séance ; le reste attend. Rien un jour où le titre n'a pas coté.
- Frais de `TradingRules.FEE_SCHEDULES`, taxe française sur les achats, frais de la SEC sur les ventes.
- Cours corrigés des divisions et actions gratuites ; dividendes versés à Tunis seulement, comme au desk.

## Mesures

- Par séance, puis × √252 ; taux sans risque nul, car le cash ne rapporte rien dans le jeu (`RiskAdjusted`).
- Rendement annualisé, (1 + R)^(252/n) − 1, seulement à partir de 252 séances (normes GIPS).
- Erreur type du Sharpe : Lo (2002).

## Tests

`BacktestEngineTest`, `BacktestServiceTest`, et `backtesting.page.spec.ts` dans les deux fronts.
