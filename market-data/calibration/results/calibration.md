# Calibrage sur les données BVMT — résultats

Généré par `market-data/calibration/calibrate.py` (lecture seule de la base `pif`, graine 20261222). Calibration : 2018-2023 (krach COVID de 2020 compris) ; validation : 2024-2026.

## 1. Calendrier et couverture

- Séances par an (moyenne 2018-2025) : **250.6** ; séances le week-end : 0.
- Titres actions cotés par an et par groupe : 2018 : g11=42, g12=18, g13=2, g99=10; 2019 : g11=42, g12=18, g13=2, g99=10; 2020 : g11=43, g12=17, g13=2, g99=10; 2021 : g11=47, g12=18, g13=2, g99=17; 2022 : g11=49, g12=17, g13=2, g99=17; 2023 : g11=49, g12=17, g13=2, g99=17; 2024 : g11=47, g12=16, g13=2, g99=16; 2025 : g11=47, g12=16, g13=2, g99=12; 2026 : g11=47, g12=16, g13=2, g99=12.
- 88 actions, 166549 lignes, dont 125022 séances avec échanges. Ouverture incohérente (hors [plus bas ; plus haut]) : 29676 séances échangées ; plus haut/plus bas/clôture incohérents : 749.
- Variations au-delà du seuil réglementaire (opérations sur titres ou erreurs, exclues) : 236.

## 2. Faits stylisés de l'indice reconstitué (groupe 11, équipondéré)

| Statistique | Calibration | Validation |
|---|---|---|
| Séances | 1504 | 706 |
| Écart-type journalier | 0.39 % | 0.41 % |
| Volatilité annualisée | 6.25 % | 6.51 % |
| Asymétrie | -2.024 | -0.447 |
| Kurtosis | 20.681 | 7.007 |
| Jarque–Bera | 20617 | 496 |
| Autocorrélation ρ₁ | 0.324 | 0.346 |
| Autocorrélation ρ₅ | 0.070 | 0.065 |
| Ljung–Box(10) rendements, p | 0.000 | 0.000 |
| ARCH-LM(5) | 701.5 | 113.5 |
| ACF |r| lag 1 | 0.413 | 0.444 |
| ACF |r| lag 10 | 0.072 | 0.074 |
| Exposant de décroissance ACF |r| | 0.595 | 0.120 |
| Indice de queue (Hill, 5 %) | 2.743 | 3.711 |
| Part de rendements nuls | 0.00 % | 0.00 % |
| VR(2) (z robuste) | 1.325 (3.38) | 1.345 (5.05) |
| VR(5) (z robuste) | 1.746 (4.04) | 1.812 (6.09) |
| VR(10) (z robuste) | 2.106 (4.54) | 1.986 (5.19) |

Actions individuelles (rendements standardisés, calibration) : kurtosis 44.2, indice de queue 3.66 sur 59732 observations.

## 3. Volatilité après un choc : GARCH

| Modèle | ω | α | β | γ | ν | φ (AR) | Persistance | Demi-vie (séances) | σ long terme / jour | Ljung–Box z², p | AIC |
|---|---|---|---|---|---|---|---|---|---|---|---|
| AR(1)-GARCH(1,1)-normale | 0.0177 (0.0051) | 0.1477 (0.0248) | 0.7016 (0.0598) | — | — | 0.2162 (0.0281) | 0.849 | 4.2 | 0.34 % | 0.321 | 943.0 |
| AR(1)-GARCH(1,1)-t | 0.0250 (0.0095) | 0.1535 (0.0355) | 0.6308 (0.1042) | — | 6.8754 (1.1718) | 0.2015 (0.0274) | 0.784 | 2.9 | 0.34 % | 0.369 | 887.2 |
| AR(1)-GJR(1,1)-t | 0.0293 (0.0119) | 0.0825 (0.0411) | 0.5977 (0.1260) | 0.1178 (0.0613) | 7.0766 (1.2312) | 0.2071 (0.0274) | 0.739 | 2.3 | 0.34 % | 0.361 | 884.6 |
| AR(1)-GARCH(1,1)-t (2018-2026) | 0.0152 (0.0049) | 0.1583 (0.0304) | 0.7221 (0.0621) | — | 7.5567 (1.1312) | 0.2194 (0.0227) | 0.880 | 5.4 | 0.36 % | 0.332 | 1397.3 |

Modèle retenu (AIC minimal parmi ceux sans effet ARCH résiduel) : **AR(1)-GJR(1,1)-t**.

Choc de −5 % (AR(1)-GJR(1,1)-t) : volatilité journalière J+0 2.26 %, J+1 1.95 %, J+5 1.10 %, J+10 0.60 %, J+20 0.35 %, J+40 0.34 %, J+60 0.34 %.

## 4. Crashs : régimes, sauts, épisodes

- Hamilton à 2 états : σ calme 0.30 %, σ turbulent 1.08 % par séance ; p₁₁ = 0.987, p₂₂ = 0.760 ; durées moyennes 77.9 et 4.2 séances ; 3.8 % des séances en régime turbulent.
- Sauts (Lee–Mykland, K = 16, α = 1 %) sur l'indice : 5 sauts, λ = 0.83 par an, taille moyenne -0.97 % (écart-type 0.87 %).
- Sauts par action (28 titres liquides) : λ médian 4.13 par an, taille absolue moyenne 3.25 %, 44 % de sauts baissiers.

| Pic | Creux | Baisse | Séances | b (AR(1)) | Demi-vie du rebond | Part récupérée à 60 séances |
|---|---|---|---|---|---|---|
| 2018-07-31 | 2018-09-17 | -5.70 % | 30 | 0.939 | 11.1 | -95 % |
| 2018-09-19 | 2018-11-13 | -5.85 % | 38 | 0.944 | 12.1 | 37 % |
| 2019-01-21 | 2019-03-15 | -4.04 % | 39 | 0.969 | 22.0 | 30 % |
| 2019-04-12 | 2019-05-23 | -4.79 % | 28 | 0.900 | 6.6 | 48 % |
| 2019-07-08 | 2019-09-04 | -4.56 % | 39 | 0.950 | 13.5 | -65 % |
| 2020-02-18 | 2020-03-13 | -9.02 % | 18 | 0.870 | 5.0 | -22 % |
| 2020-03-16 | 2020-04-30 | -5.10 % | 30 | 0.953 | 14.5 | 145 % |
| 2023-08-02 | 2023-09-25 | -4.52 % | 38 | 0.987 | 54.0 | 35 % |
| 2023-12-29 | 2024-02-12 | -5.27 % | 30 | 0.979 | 33.4 | 128 % |
| 2026-07-17 | 2026-09-10 | -8.63 % | 37 | 0.907 | 7.1 | -63 % |
| 2026-09-14 | 2026-10-27 | -6.25 % | 30 | — | — | — |

## 5. Microstructure par classe de liquidité (calibration)

| Classe | Titres | z (jours sans variation) | Transactions/an | Spread CS | Spread AR | Spread FHT | **Spread retenu** | Amihud | Capitaux/séance (TND) | σ close-to-close | σ trade-to-trade | σ Parkinson | β OLS | β Dimson | β Scholes–Williams | Profondeur Q* | Profondeur Amihud |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| liquide | 30 | 23 % | 4950 | 0.50 % | 0.74 % | 0.75 % | **0.75 %** | 7.475 | 141317 | 1.42 % | 1.56 % | 1.40 % | 0.73 | 0.93 | 0.90 | 1452 | 56 |
| moyen | 29 | 41 % | 1999 | 0.39 % | 0.75 % | 1.54 % | **1.54 %** | 121.177 | 26537 | 1.62 % | 1.76 % | 1.62 % | 0.43 | 0.53 | 0.51 | 1216 | 21 |
| illiquide | 29 | 73 % | 212 | 0.02 % | 0.16 % | 3.02 % | **3.02 %** | 252.639 | 3261 | 1.55 % | 1.95 % | 1.54 % | 0.10 | 0.22 | 0.19 | 838 | 9 |

Comparaison avec les spreads mesurés en 2006 (Rouetbi & Mamoghli 2014) :

| Titre | 2006 | CS | AR | FHT | Retenu |
|---|---|---|---|---|---|
| STPIL | 0.53 % | — | — | — | — |
| SFBT | 0.77 % | 0.38 % | 0.49 % | 0.37 % | 0.37 % |
| STB | 2.89 % | 0.69 % | 0.94 % | 0.75 % | 0.75 % |
| BIAT | 4.26 % | 0.32 % | 0.47 % | 0.41 % | 0.41 % |
| UIB | 8.60 % | 0.41 % | 0.73 % | 0.68 % | 0.68 % |

Contrôles : Spearman(CS, FHT) tous titres = -0.65, titres liquides = 0.17 ; Spearman(AR, FHT) liquides = 0.57 ; Spearman(Q*, 1/Amihud) = 0.12 ; Spearman(z, −transactions) = 0.92 ; β SW − β OLS (illiquides, médiane) = 0.012 ; σ Parkinson / σ trade-to-trade : liquide 0.92, moyen 0.90, illiquide 0.80.

## 6. Liquidité en régime turbulent (rapport turbulent / calme, IC 95 % bootstrap par blocs)

| Mesure | Rapport | IC 95 % |
|---|---|---|
| spread | 1.16 | [1.00 ; 1.31] |
| illiq | 1.01 | [0.32 ; 1.69] |
| volume | 0.81 | [0.44 ; 1.36] |

Le détail par titre est dans `results/stocks_calibration.csv` et tous les nombres dans `results/calibration.json`.
