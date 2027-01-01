# Walk-forward des modèles de prédiction, données réelles

## Bourse de Tunis (BVMT)

Titres : 88 ; séances : 2212 (2018-01-02 → 2026-10-30) ; échantillons : 79950

| Année | Apprentissage | n test | Modèle | RMSE | R² hors éch. | Bon sens | Sens majoritaire | IC | t(IC) |
|---|---|---|---|---|---|---|---|---|---|
| 2019 | 2018-04-03 → 2018-12-31 | 9300 | Linéaire | 0.016042 | -0.002724 | 0.4969 | 0.5625 | -0.023 | -1.87 |
| 2019 | 2018-04-03 → 2018-12-31 | 9300 | GBM | 0.015778 | 0.029948 | 0.5697 | 0.5625 | 0.092 | 7.67 |
| 2020 | 2018-04-03 → 2019-12-31 | 9334 | Linéaire | 0.017404 | 0.015473 | 0.526 | 0.5411 | 0.0174 | 1.4 |
| 2020 | 2018-04-03 → 2019-12-31 | 9334 | GBM | 0.017365 | 0.01985 | 0.5622 | 0.5411 | 0.1443 | 12.77 |
| 2021 | 2018-04-03 → 2020-12-31 | 8632 | Linéaire | 0.014299 | -0.0046 | 0.5119 | 0.5451 | -0.0534 | -4.12 |
| 2021 | 2018-04-03 → 2020-12-31 | 8632 | GBM | 0.0141 | 0.023215 | 0.5885 | 0.5451 | 0.1514 | 14.18 |
| 2022 | 2018-04-03 → 2021-12-31 | 8664 | Linéaire | 0.013908 | -0.009581 | 0.5144 | 0.5413 | -0.0414 | -3.53 |
| 2022 | 2018-04-03 → 2021-12-31 | 8664 | GBM | 0.013783 | 0.008388 | 0.5696 | 0.5413 | 0.1301 | 11.65 |
| 2023 | 2018-04-03 → 2022-12-30 | 8492 | Linéaire | 0.014227 | -0.006 | 0.5119 | 0.5469 | -0.0273 | -2.37 |
| 2023 | 2018-04-03 → 2022-12-30 | 8492 | GBM | 0.014117 | 0.009535 | 0.5681 | 0.5469 | 0.1096 | 9.09 |
| 2024 | 2018-04-03 → 2023-12-29 | 8593 | Linéaire | 0.013057 | -0.001691 | 0.5175 | 0.5339 | -0.0078 | -0.65 |
| 2024 | 2018-04-03 → 2023-12-29 | 8593 | GBM | 0.012832 | 0.032521 | 0.5796 | 0.5339 | 0.1689 | 15.84 |
| 2025 | 2018-04-03 → 2024-12-31 | 9821 | Linéaire | 0.014774 | 0.004838 | 0.5272 | 0.5266 | 0.0298 | 2.85 |
| 2025 | 2018-04-03 → 2024-12-31 | 9821 | GBM | 0.014563 | 0.03302 | 0.5715 | 0.5266 | 0.1483 | 14.09 |
| 2026 | 2018-04-03 → 2025-12-31 | 9879 | Linéaire | 0.018495 | 0.015076 | 0.5197 | 0.5236 | 0.0444 | 3.71 |
| 2026 | 2018-04-03 → 2025-12-31 | 9879 | GBM | 0.018109 | 0.055777 | 0.5692 | 0.5236 | 0.1591 | 14.53 |

Importance par permutation (validation), modèle GBM 2026 : [{feature=rendement_1j, importanceMean=3.52E-4, importanceStd=1.6E-5}, {feature=rendement_5j, importanceMean=2.6E-5, importanceStd=5.0E-6}, {feature=volatilite_10j, importanceMean=2.2E-5, importanceStd=7.0E-6}, {feature=momentum_20j, importanceMean=1.3E-5, importanceStd=5.0E-6}, {feature=ecart_moyenne_20j, importanceMean=4.8E-5, importanceStd=6.0E-6}, {feature=volume_relatif, importanceMean=6.3E-5, importanceStd=7.0E-6}]

Durée : 26070 ms

## Euronext Paris (CAC 40)

Titres : 40 ; séances : 509 (2024-12-24 → 2026-12-22) ; échantillons : 17800

| Année | Apprentissage | n test | Modèle | RMSE | R² hors éch. | Bon sens | Sens majoritaire | IC | t(IC) |
|---|---|---|---|---|---|---|---|---|---|
| 2026 | 2025-03-27 → 2025-12-31 | 10000 | Linéaire | 0.020024 | -0.005157 | 0.4996 | 0.5068 | -0.0154 | -1.14 |
| 2026 | 2025-03-27 → 2025-12-31 | 10000 | GBM | 0.019971 | 2.23E-4 | 0.5027 | 0.5068 | -0.026 | -2.06 |

Importance par permutation (validation), modèle GBM 2026 : [{feature=rendement_1j, importanceMean=0.0, importanceStd=0.0}, {feature=rendement_5j, importanceMean=0.0, importanceStd=0.0}, {feature=volatilite_10j, importanceMean=1.0E-6, importanceStd=2.0E-6}, {feature=momentum_20j, importanceMean=2.0E-6, importanceStd=1.0E-6}, {feature=ecart_moyenne_20j, importanceMean=0.0, importanceStd=1.0E-6}, {feature=volume_relatif, importanceMean=-5.0E-6, importanceStd=3.0E-6}]

Durée : 1120 ms

## New York (Dow Jones)

Titres : 31 ; séances : 2256 (2018-01-02 → 2026-12-22) ; échantillons : 67952

| Année | Apprentissage | n test | Modèle | RMSE | R² hors éch. | Bon sens | Sens majoritaire | IC | t(IC) |
|---|---|---|---|---|---|---|---|---|---|
| 2019 | 2018-04-05 → 2018-12-31 | 7812 | Linéaire | 0.013754 | -0.003725 | 0.5293 | 0.5536 | 0.0228 | 1.54 |
| 2019 | 2018-04-05 → 2018-12-31 | 7812 | GBM | 0.013831 | -0.015016 | 0.5433 | 0.5536 | 0.0255 | 1.93 |
| 2020 | 2018-04-05 → 2019-12-31 | 7843 | Linéaire | 0.028942 | 0.005488 | 0.5338 | 0.5201 | 0.0285 | 1.52 |
| 2020 | 2018-04-05 → 2019-12-31 | 7843 | GBM | 0.029024 | -1.74E-4 | 0.5157 | 0.5201 | 0.0408 | 2.46 |
| 2021 | 2018-04-05 → 2020-12-31 | 7812 | Linéaire | 0.014859 | -0.013881 | 0.5209 | 0.5291 | 0.0062 | 0.33 |
| 2021 | 2018-04-05 → 2020-12-31 | 7812 | GBM | 0.014756 | 4.6E-5 | 0.5295 | 0.5291 | 0.0206 | 0.87 |
| 2022 | 2018-04-05 → 2021-12-31 | 7781 | Linéaire | 0.021189 | -0.022603 | 0.4915 | 0.5088 | -0.0148 | -0.73 |
| 2022 | 2018-04-05 → 2021-12-31 | 7781 | GBM | 0.020951 | 3.31E-4 | 0.4911 | 0.5088 | 0.0019 | 0.1 |
| 2023 | 2018-04-05 → 2022-12-30 | 7750 | Linéaire | 0.015126 | -0.015227 | 0.4975 | 0.5279 | -0.0013 | -0.09 |
| 2023 | 2018-04-05 → 2022-12-30 | 7750 | GBM | 0.015013 | -1.78E-4 | 0.5282 | 0.5279 | -0.0053 | -0.23 |
| 2024 | 2018-04-05 → 2023-12-29 | 7812 | Linéaire | 0.015909 | -0.004644 | 0.5051 | 0.5385 | 0.0032 | 0.22 |
| 2024 | 2018-04-05 → 2023-12-29 | 7812 | GBM | 0.015873 | -7.4E-5 | 0.5383 | 0.5385 | 0.0122 | 0.59 |
| 2025 | 2018-04-05 → 2024-12-31 | 7750 | Linéaire | 0.018633 | -9.36E-4 | 0.5137 | 0.5224 | -0.0091 | -0.56 |
| 2025 | 2018-04-05 → 2024-12-31 | 7750 | GBM | 0.01862 | 4.3E-4 | 0.524 | 0.5224 | -0.0068 | -0.39 |
| 2026 | 2018-04-05 → 2025-12-31 | 7595 | Linéaire | 0.020422 | -0.004171 | 0.4914 | 0.5014 | 0.004 | 0.24 |
| 2026 | 2018-04-05 → 2025-12-31 | 7595 | GBM | 0.02038 | -4.9E-5 | 0.5013 | 0.5014 | -0.02 | -1.16 |

Importance par permutation (validation), modèle GBM 2026 : [{feature=rendement_1j, importanceMean=4.0E-6, importanceStd=2.0E-6}, {feature=rendement_5j, importanceMean=8.0E-6, importanceStd=1.0E-6}, {feature=volatilite_10j, importanceMean=0.0, importanceStd=0.0}, {feature=momentum_20j, importanceMean=0.0, importanceStd=0.0}, {feature=ecart_moyenne_20j, importanceMean=0.0, importanceStd=0.0}, {feature=volume_relatif, importanceMean=2.0E-6, importanceStd=1.0E-6}]

Durée : 5155 ms

