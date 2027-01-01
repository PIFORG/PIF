# Le ton des nouvelles et les rendements, New York

Mesure en lecture seule (`SentimentReport`), dictionnaire Loughran-McDonald 1993-2025. Corrélation de rang quotidienne entre titres ayant des nouvelles (au moins 5), t de Fama-MacBeth ; rendements de la séance suivante en log (1,4E-5 = 0,0014 %).

Nouvelles par société (Alpaca), séances 2026-04-29 → 2026-12-22.

- titres rattachés à une valeur du Dow Jones (un titre citant deux sociétés compte deux fois) : 10833
- titres contenant au moins un mot des listes : 2325 (1029 positifs, 1254 négatifs)
- couples (titre, séance) avec les deux rendements connus : 3837

| Question | Séances | Corrélation de rang moyenne | t |
|---|---|---|---|
| Même séance (le ton lit-il quelque chose ?) | 164 | 0.0435 | 2.49 |
| Séance suivante (le ton prédit-il ?) | 164 | 0.009 | 0.57 |

Rendement moyen de la séance suivante : {positiveNews=687, negativeNews=826, meanAfterPositive=1.4E-5, meanAfterNegative=4.68E-4, differenceT=-0.42}
