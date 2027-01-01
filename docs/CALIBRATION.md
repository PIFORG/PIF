# Calibrage du simulateur sur les données BVMT

Ce document dit, pour chaque paramètre du simulateur, d'où vient sa valeur. Les nombres sont produits par
`market-data/calibration/calibrate.py` (lecture seule de la base `pif`). Les tableaux complets sont dans
`market-data/calibration/results/calibration.md`, le détail par titre dans `stocks_calibration.csv`, et chaque
nombre dans `calibration.json`. Les modèles et références sont dans
`docs/recherche/Justification mathématique du simulateur.md`.

```powershell
python market-data/calibration/calibrate.py
```

Chaque paramètre a un statut :

- **Mesuré** : estimé sur nos données, avec un contrôle.
- **Imposé** : fixé par un règlement (BVMT, Euronext).
- **Conception** : impossible à mesurer avec des données journalières. On le déclare comme un choix, avec une plage publiée.

## 1. Ce que contiennent vraiment les données

| Constat | Conséquence |
|---|---|
| Sur les 1 165 « instruments », seuls 88 sont des actions : 50 au marché principal en continu (groupe 11), 33 au fixing, le reste hors cote. Les autres séries sont des obligations (groupe 21) et des droits d'attribution (groupe 32) | Le calibrage ne porte que sur les actions |
| **Actions 2020-2021 : importées le 23/12/2026.** L'ancien import n'avait lu que les obligations de ces deux années (en-tête et colonnes différents) ; les actions sont maintenant en base (72 en 2020, 84 en 2021), krach COVID compris (section « Recalibrage 2018-2026 ») | Calibrage du marché sur 2018-2023 (COVID compris), validation sur 2024-2026. Les crashs mesurés sont ceux de 2018-2019, 2020 (COVID), 2023 et 2026 |
| Les titres changent d'identifiant entre 2019 (code BVMT à 6 chiffres) et 2022 (ISIN) | Relié automatiquement : ISIN = `TN000` + code + clé |
| Sur les séances avec échanges, 29 676 ont un cours d'ouverture hors de [plus bas ; plus haut] | L'ouverture n'est pas fiable. Les estimateurs n'utilisent l'ouverture que si elle est cohérente |
| Le nombre de transactions contient des valeurs aberrantes (jusqu'à 122 millions en une séance) | Médiane des séances plausibles seulement |
| 236 variations dépassent le seuil réglementaire (±6,09 % puis ±6 %, ±3 % pendant le régime COVID du 18/03 au 05/06/2020, appliqué au prix : ln(1 − s) ≤ r ≤ ln(1 + s)) | Traitées comme opérations sur titres ou erreurs, exclues. Une baisse de −6 % vaut −6,19 % en log et reste légale (détachements de dividende) |
| La série TUNINDEX n'est pas dans la base, ni dans les fichiers CMF ; le site de la BVMT ne la donne que pour 2025-2026 | Indice de substitution : moyenne équipondérée des actions du groupe 11. Recoupé sur les variations publiées du TUNINDEX : mars 2020, −10,9 % contre −9,6 % ; février 2020, +1,7 % contre +1,3 % |

## 2. Paramètres mesurés : remplacement des constantes du code

| Paramètre (code actuel) | Valeur mesurée | Statut | Preuve |
|---|---|---|---|
| Séances par an (annualisation) | **250,6** (moyenne 2018-2025) ; annualiser avec √250,6, pas √252 | Mesuré | Calendrier de la base |
| Volatilité journalière par titre (codée à la main) | Médianes trade-to-trade (2018-2023) : **1,56 %** (liquides), **1,76 %** (moyens), **1,95 %** (illiquides) | Mesuré | Rendements entre deux séances échangées, divisés par √(séances écoulées). Parkinson / trade-to-trade = 0,80 à 0,92 (seuil 0,8 respecté) |
| β (codé à la main) | Dimson (2018-2023) : **0,93** (liquides), **0,53** (moyens), **0,22** (illiquides). L'OLS sous-estime de 22 % les liquides (0,73). Le crash du meneur utilise les bêtas de Scholes-Williams des actions rejouées, mesurés sur 2022-2026 (`crash-betas.py`) | Mesuré | Correction pour faible liquidité de Dimson (1979), proche de Scholes–Williams |
| Rendements autocorrélés (absents du générateur) | ρ₁ = **0,32** (calibration 2018-2023, COVID compris), 0,35 (validation). VR(10) = 2,11, z robuste = 4,5 | Mesuré | Variance ratio de Lo–MacKinlay. La règle σ·√Δt **sous-estime** la variance sur plusieurs séances ; le générateur doit inclure un AR(1) |
| Queues épaisses | Kurtosis 20,7 pour l'indice (5,8 sans le COVID), 44,2 par titre. Indice de queue de Hill **2,7** pour l'indice, 3,7 par titre | Mesuré | Dans la plage 2–5 de Cont (2001). Une loi normale n'est pas acceptable ; on utilise une Student avec ν ≈ 7,1 |
| Volatilité après un crash : ×2,2 pendant 5 pas | Modèle retenu **GJR-GARCH(1,1)-t** (2018-2023, COVID compris) : ω = 0,029, α = 0,083, γ = 0,118, β = 0,598, ν = 7,1 ; persistance 0,739, **demi-vie 2,3 séances**. Variante GARCH-t : persistance 0,784, demi-vie 2,9 séances | Mesuré | Le GJR a le plus petit AIC (884,6 contre 887,2) ; avec le COVID, les deux passent le test Ljung–Box sur z² (p = 0,36 et 0,37). Avant le recalibrage (sans 2020-2021) : persistance 0,722, demi-vie 2,1. La littérature encadre ces valeurs : Neifar 3,4 séances, V-Lab 9 |
| Amplitude du pic de volatilité | Dépend de la taille du choc. Choc de −5 % : volatilité journalière 2,26 % à J+0, 1,10 % à J+5, 0,60 % à J+10, normale vers J+20 | Mesuré | Récurrence GJR, au lieu d'un palier suivi d'un retour brutal |
| Régime de crise : durée de 5 pas | Hamilton à 2 états (2018-2023) : σ turbulent / σ calme = **3,6** ; durée moyenne d'une crise **4,2 séances**, d'une période calme 78 ; 3,8 % du temps en crise | Mesuré | Avec le COVID, l'état turbulent devient surtout le krach de 2020 (avant : ×2,0, 5,5 séances, 13 % du temps). Les valeurs du code (×2,2 ; 5 pas) restent de cet ordre pour la durée |
| Fréquence des chocs : un toutes les 12 à 40 s | Sauts (Lee–Mykland, 2018-2023) : **4,1 par an et par titre**, taille moyenne absolue 3,3 % (44 % à la baisse) ; **0,8 par an** pour l'indice. Les chocs Arena utilisent la loi mesurée sur les séances rejouées (`jump-aftermath.py`, 2022-2026) | Mesuré | Avec 1 séance = 20 s, cela fait environ un choc par titre toutes les 20 min réelles, et non toutes les 26 s |
| Rebond après un crash : +0,2 %/pas pendant 6 pas | Sur 11 épisodes de baisse de plus de 4 % (2018-2026), le retour est significatif (p < 0,05) dans 5 cas, avec une **demi-vie de 5,0 à 14,5 séances** (les deux bornes viennent du COVID). Il ne ramène pas au sommet précédent : une partie de la baisse est permanente | Mesuré (demi-vie) + Conception (part permanente) | AR(1) sur l'écart au pic. Justifie D = D_temp + D_perm |
| Spread ±0,1 % | Proxy FHT (2018-2023) : **0,75 %** (liquides), **1,54 %** (moyens), **3,02 %** (illiquides) ; le rejeu mesure la fourchette de chaque titre sur la boucle 2022-2026 ; BIAT 0,41 %, SFBT 0,37 %, STB 0,75 % (2018-2023) | Mesuré | Meilleur proxy pour les marchés émergents (Ahn et al. 2018). Contrôle : Abdi–Ranaldo / FHT, Spearman 0,57 sur les liquides. Corwin–Schultz s'effondre sur les titres sans écart intrajournalier (Spearman 0,07), conformément à la littérature |
| Spread ×3 en crise | Rapport crise / calme mesuré **1,16** [1,00 ; 1,31] (1,06 sans le COVID) | Mesuré | Bootstrap par blocs. Le ×3 du code **n'est pas confirmé** sur la BVMT |
| Profondeur ×0,4 en crise | Illiquidité ×1,01 [0,32 ; 1,69], volume ×0,81 [0,44 ; 1,36] | Mesuré | Aucune baisse de profondeur mesurable (avec le COVID, le volume ne monte plus en crise). Le ×0,4 **n'est pas confirmé** |
| Profondeur fixe de 10 000 titres | Non identifiable avec des données journalières : la loi racine carrée (Q*) et Amihud diffèrent d'un facteur 25 | Conception | On supprime la profondeur fixe. L'impact d'un ordre suit I = Y·σ·√(Q/V), avec σ et V mesurés par titre |
| Coefficient d'impact Y | 1, plage publiée [0,5 ; 1,5] | Conception | Tóth et al. (2011) ; à accompagner d'une courbe de sensibilité |
| Vitesse de l'horloge (1 séance = 20 s) | Choix pédagogique | Conception | Accélérer ne change que l'horloge, jamais la loi des rendements par séance (test à écrire) |
| Seuils de prix, pas de cotation, coupe-circuit | Seuils statiques 6 % (continu) / 4,5 % (fixing) / 3 % (hors cote), dynamiques 2 % (continu) / 4 % (fixings), 10 min de réservation, pas de 0,010 TND, coupe-circuit TUNINDEX à −3 % / −5 % | Imposé + mesuré | Règlement de parquet BVMT (octobre 2023) et mesure sur nos séances : voir « Règles de cotation BVMT » en section 3 |
| Carnet d'ordres entre joueurs : priorité | **Prix, puis origine, puis temps** (`MatchingEngine.priority`) : à prix égal, un ordre client (client tunisien ou étranger, libre ou géré, OPCVM) passe avant un ordre du teneur de marché, d'un contrat de liquidité ou de rachat, ou pour compte propre | Imposé (règle BVMT) | Règlement de parquet de la BVMT, art. 6.2.2 (priorité de prix, puis d'origine, puis de temps) et art. 5.3.1 (origines et leur priorité). Tous les joueurs sont des clients ; l'origine « maison » est codée pour que la règle soit complète, et testée (`MatchingEngineTest.bvmtPriority_priceThenOriginThenTime_clientsBeforeHouseAtTheSamePrice`) |

### Vérification des formules des estimateurs (`market-data/calibration/calibrate.py`)

Les trois estimateurs dont nos notes demandaient de vérifier la forme exacte :

| Estimateur | Formule du code | Vérification | Verdict |
|---|---|---|---|
| Abdi–Ranaldo (2017), fourchette | η_t = (ln H_t + ln L_t)/2 ; S = √max(4·E[(c_t − η_t)(c_t − η_{t+1})], 0), moyenne mensuelle | Même produit que le package R `bidask` (Ardia, Guidotti et Kroencke), fichier `R/ar.R` : `s2 <- 4 * (c1 - m1) * (c1 - m2)`, puis moyenne et racine | ✅ Conforme. Seule différence : une moyenne négative donne 0 chez nous (convention de Roll et de Corwin–Schultz), sa valeur absolue par défaut dans `bidask`. Sans effet : Abdi–Ranaldo n'est qu'un recoupement ; la fourchette retenue est FHT |
| FHT (Fong, Holden et Trzcinka 2017), fourchette | S = 2σ·Φ⁻¹((1 + z)/2), σ l'écart-type des rendements du mois, z la part des séances à rendement nul | Démonstration à partir du modèle LOT, dont FHT est la version simplifiée : si le vrai rendement r* suit une loi N(0, σ²) et que le cours ne bouge pas quand \|r*\| < S/2, alors z = P(\|r*\| < S/2) = 2Φ(S/2σ) − 1, d'où S = 2σ·Φ⁻¹((1 + z)/2). Simulation (2 millions de tirages) : S = 1,00 % / 3,00 % / 0,40 % retrouvés exactement | ✅ Conforme. Limite : σ est mesuré sur les rendements observés, zéros compris, un peu plus petits que les vrais, ce qui sous-estime légèrement S. Le texte de l'article n'a pas pu être lu (accès refusé) : la formule est vérifiée par la démonstration, pas par citation |
| Lee–Mykland (2008), sauts | L_t = r_t / σ̂_t, σ̂²_t = moyenne bipower des K − 1 rendements précédents (K = 16) ; C_n = √(2 ln n)/c − (ln π + ln ln n)/(2c√(2 ln n)), S_n = 1/(c√(2 ln n)), c = √(2/π) ; saut si (\|L\| − C_n)/S_n > −ln(−ln(1 − α)) | Nos notes signalaient une « coquille » dans les constantes publiées. Nunes et Ruas (*Finance Research Letters* 59, 2024) montrent qu'il n'y en a pas : les constantes sont celles du maximum de \|L\|, une loi normale repliée, et non d'une loi normale | ✅ Conforme : le code teste bien le maximum de \|L\| |

## 3. Le marché tunisien dans le simulateur (`backend/.../market/BvmtReplay.java`)

| Élément | Règle | Statut | Justification |
|---|---|---|---|
| Ce qui est rejoué | En boucle (bureau, Arena, Forecast) : les 1 216 séances BVMT du 3 janvier 2022 au dernier jour stocké, pour les 85 actions qui ont coté (groupes 11, 12, 13, 99 ; 91 lignes du catalogue). Avant la boucle, l'histoire 2018-2021 (994 séances), atteinte seulement par les épisodes datés des salles Archive (COVID 2020) | Mesuré | La boucle garde des dividendes connus ; l'histoire n'en a pas en base (section « Recalibrage 2018-2026 ») |
| Horloge | Une séance réelle par jour de jeu, sur les mêmes périodes de cotation de 5 minutes que le marché fictif. Tous les titres rejouent la même date | Conception | Un ordre, un stop, un graphique et une valorisation lisent le même prix au même instant |
| Niveau des cours | Cours ajustés des opérations sur titres, comme le « cours ajusté » des fournisseurs de données : la dernière séance stockée montre le vrai prix | Imposé (convention) | Les mouvements au-delà du seuil réglementaire (170) ne sont pas des mouvements de marché |
| Boucle | Boucle L = séances réelles décalées de L·D, avec D = rendement de la période. La boucle suivante repart du dernier cours, sans saut, et chaque rendement rejoué est un vrai rendement | Mesuré | Pas de prix inventé. Une boucle dure 1 216 jours de jeu |
| Mouvement dans la séance | Titres en continu : pont brownien de la clôture précédente à la clôture du jour, σ = ln(H/L) / (2√ln 2) (Parkinson), sur les 287 périodes entre le fixing d'ouverture et le fixing de clôture. Titres au fixing : un ou deux cours par séance, sans chemin entre eux | Mesuré | Voir « Règles de cotation BVMT » ci-dessous |
| Séance sans échange | Le cours ne bouge pas | Mesuré | Prix de référence BVMT |
| Bid / ask | FHT du titre (médiane mensuelle de 2σ·Φ⁻¹((1+z)/2)), au moins un pas. Bid et ask arrondis au pas de 0,010 TND | Mesuré | 100 % des clôtures depuis 2022 sont sur ce pas |
| Liquidité derrière le meilleur prix | Carnet latent en racine carrée, sur la grille du pas de cotation : le q-ième titre acheté repose au niveau ask + k·0,010 avec k = ⌊κ√q·ask/0,010⌋ (vente : bid − k·0,010), avec κ = Y·σ/√V. σ = écart-type des rendements journaliers et V = volume moyen journalier (titres ajustés) sur les 21 séances avant la séance rejouée. Y = 1 | Mesuré (σ, V) + publié (Y) | Tóth et al. (2011) : ΔP/P = Y·σ·√(Q/V), Y « de l'ordre de l'unité ». Un ordre de Q titres déplace le cours marginal de Y·σ·√(Q/V) et paie en moyenne 2/3 de ce déplacement |
| Seuils de la séance | Seuil dynamique (2 % autour du dernier cours) puis réservation 10 minutes et fixing de reprise ; seuil statique (6 % / 4,5 % / 3 % autour du cours de référence). Le reste d'un ordre au marché attend dans le carnet | Imposé + mesuré | Règlement de parquet, art. 8.5 ; voir « Règles de cotation BVMT » ci-dessous |
| Empreinte du joueur | Les cours vus par un portefeuille sont décalés de D = Σ G(τᵢ)·Iᵢ, Iᵢ = déplacement causé par son exécution i. G = 1 juste après, 2/3 à la clôture de la séance, 1/3 cinquante séances plus tard et ensuite ; linéaire entre ces points | Publié | Bucci, Benzaquen, Lillo & Bouchaud (2019, 8 millions de méta-ordres ANcerno) : ≈ 2/3 du pic à la fin du jour, puis ≈ 1/2 de cette valeur vers 50 jours. La forme entre ces points (loi de puissance, exposant non publié dans le résumé) est remplacée par une interpolation linéaire |
| Dividendes | Le jour de détachement, la séance s'ouvre au cours de référence = clôture précédente − D ; les seuils s'appliquent autour de ce cours et le mouvement de marché est mesuré à partir de lui. Le porteur à l'ouverture reçoit y·P par action (y = D / référence, P = clôture rejouée de la veille), en trésorerie, compté comme rendement et non comme apport | Mesuré + publié | 238 détachements de 55 actions (voir ci-dessous) |

**Exemples mesurés (séance rejouée du 23/05/2023, volumes des 21 séances précédentes)** :

| Titre | V (titres/jour) | 10 titres déplacent le cours de | Exemple d'ordre |
|---|---|---|---|
| SFBT | 188 422 | 1,0 pb | 2 000 titres : prix moyen 12,382 au lieu de 12,370 (9,7 pb), cours +14,5 pb |
| BIAT | 6 717 | 5,7 pb | 10 titres : prix moyen 82,582 au lieu de 82,550 |
| MONOPRIX | 1 814 | 16,6 pb | 1 000 titres : 350 passent avant le seuil dynamique (6,180 = 6,06 × 1,02), prix moyen 6,165 au lieu de 6,130 ; la valeur est réservée 10 minutes (vérifié dans la plateforme, voir ci-dessous) |
| CELLCOM | 139 | 79 pb | Cotée au fixing en 2023 : l'ordre attend le prochain fixing |

Limite à annoncer au jury : la loi en racine carrée est vérifiée pour Q/V entre 10⁻⁴ et quelques % ; au-delà
(fréquent à la BVMT, où V est faible), c'est une extrapolation, bornée par les seuils dynamique et statique.

**Carnet d'ordres visible.** Le bureau affiche, de chaque côté, les 10 premiers niveaux du carnet latent sur la
grille de 0,010 DT, jusqu'au seuil en vigueur : le niveau k contient les titres q tels que ⌊κ√q·touch/0,010⌋ = k.
Ce sont exactement les titres que le moteur traverse (même fonction), après ceux que le portefeuille a déjà pris
dans la période ; la profondeur affichée est le cumul jusqu'au seuil. Contrôle (test) : κ·touch = un pas → niveaux
de 1, 3, 5… titres ; les 10 premiers en contiennent 100, au prix moyen de 10 071,5, celui que le moteur facture.
Vérifié dans la plateforme (MONOPRIX, dernier cours 6,200) : offres 10 à 6,280, 28 à 6,290, 46 à 6,300, 65 à 6,310,
83 à 6,320 (seuil) = 232 titres ; achat de 30 → prix moyen 6,287 = (10 × 6,280 + 20 × 6,290) / 30, puis premier
niveau 8 à 6,290 et profondeur 202. Pendant un fixing ou une réservation, le carnet est indicatif : tout s'échange
au prix du dernier niveau servi.

**Même impact partout.**
- *Salles qui rejouent une date* : un titre rejoué y prend le carnet de la séance rejouée (κ des 21 séances
  précédentes, seuils statiques autour de son cours de référence, mode continu ou fixing). Un titre en continu se
  négocie autour de la clôture (seuil dynamique ± 2 %), un titre au fixing au prix du fixing. Les séances hors du
  calendrier rejoué (avant 2022) gardent le carnet plat.
- *Instruments fictifs* : même loi κ = Y·σ/√V. σ est la volatilité qui génère déjà leurs cours (les prix ne changent
  pas) ; V = 108 415,5 TND / prix, la médiane mesurée de la valeur échangée par jour des 30 actions BVMT liquides
  (`market-data/calibration/results/stocks_calibration.csv`), groupe dont leurs σ (0,8 à 2,4 %) et β (0,35 à 0,8) sont
  proches. Seuil dynamique ± 2 %, réservation 10 minutes puis fixing de reprise ± 4 %, empreinte du portefeuille avec
  la même décroissance. Le marché fictif cote 24 h sur 24 : pas de séance, donc ni seuil statique ni fixing
  d'ouverture ou de clôture. Exemples (prix du 22/12/2026) : CTB à 39,35 DT → 4 961 titres avant le seuil ; SFX à
  72,46 DT (σ = 2 %) → 1 238 ; GOV à 99,52 DT (σ = 0,2 %) → 103 394.
- Vérifié dans la plateforme : achat au marché de 2 000 SFX → 1 238 titres à 73,457 en moyenne (seuil 73,900), SFX
  « Réservée » pour ce portefeuille, reprise à 15:15, pendant que la cotation commune reste « Continu ». Au fixing de
  reprise de 15:15, les 762 titres restants s'échangent tous à 74,717 ; le cours vu par ce portefeuille est 73,667
  contre 72,361 pour le marché (empreinte de +1,8 %).

### Fiche de marché (`market/MarketProfile.java`)

Le moteur (rejeu, carnet latent, exécution) ne contient plus de chiffre propre à la BVMT : il lit la fiche
`MarketProfile.TUNISIA` (pas 0,010 DT ; seuils statiques 6 / 4,5 / 3 % ; dynamiques 2 / 4 % ; réservation 10 min ;
retenue sur dividendes 10 %). Chaque cotation porte la fiche de son marché (`LatentBook.market`), et l'exécution prend
le pas et la durée de réservation de cette fiche. Ajouter la France ou les États-Unis revient à écrire leur fiche et à
importer leurs données. Les paramètres de la loi d'impact (Y, décroissance) ne sont pas dans la fiche : ce sont des
régularités mesurées sur tous les marchés (Tóth et al. 2011, Bucci et al. 2019).

### Fiche de marché France (`MarketProfile.FRANCE_CAC40`, `MarketProfile.FRANCE`, `TickTable`)

Euronext Paris est décrit dans le même format que la BVMT. Chaque valeur vient d'un document d'Euronext ou d'un texte européen ; aucune n'est estimée.

| Règle | Valeurs du CAC 40 (groupes F1, F2) | Autres actions en continu (groupes 11, 16, 17) | Source |
|---|---|---|---|
| Seuil dynamique en continu (autour du dernier cours) | ± 3 % | ± 5 % | Annexe 4-01 du Trading Manual d'Euronext, « Cash Trading hours », en vigueur au 14/12/2026 (colonne Col C) ; euronext.com, « Trading safeguards on our markets » |
| Seuil statique (autour du cours d'ouverture du jour, sinon du cours de référence de la veille) | ± 8 % | ± 10 % | Annexe 4-01 (Static Col) ; Trading safeguards |
| Seuil aux fixings | ± 6 % | ± 10 % | Annexe 4-01 (Col U) |
| Réservation après franchissement | 3 minutes au moins (180 s) ; 10 minutes si un seuil statique est franchi de nouveau dans le même sens (valeurs des indices phares) | 3 minutes | Trading safeguards ; annexe 4-01 |
| Journée de cotation (heure de Paris) | pré-ouverture 07:30 ; fixing d'ouverture 09:00 (au hasard dans les 30 s) ; continu jusqu'à 17:30 ; fixing de clôture 17:35 (au hasard dans les 30 s) ; dernier cours jusqu'à 17:40 | idem | Annexe 4-01 |
| Pas de cotation | Grille MiFID II : le pas dépend du prix de l'ordre et de la classe de liquidité de l'action | idem | Règlement délégué (UE) 2017/588 (RTS 11), annexe et art. 2-3, lus sur EUR-Lex |
| Retenue sur dividendes (personne physique résidente) | 31,4 % = 12,8 % (CGI, art. 117 quater) + 18,6 % de prélèvements sociaux depuis le 01/01/2026 (CSG de 9,2 % à 10,6 %, LFSS 2026, art. 12) ; 30 % avant | idem | impots.gouv.fr, « Nouveautés IR 2026 » ; service-public.fr |

- **Grille de pas (RTS 11).** 19 tranches de prix (de 0 à 50 000 € et plus) et 6 classes de liquidité, selon le nombre moyen de transactions par jour (NMT) : 0, 10, 80, 600, 2 000, 9 000. Exemples :
  - une action à 152,34 € de la classe 6 (les plus échangées du CAC 40) se cote au pas de 0,02 € ;
  - à 52,34 €, au pas de 0,01 € ;
  - un titre à 0,05 € de la classe 1, au pas de 0,0005 €.

  L'art. 2 impose un pas *au moins égal* à celui de la grille. L'autorité compétente publie le NMT de chaque action chaque année, avant le 1er mars, sur l'année précédente (art. 3) : il sera relevé avec les données du CAC 40.
- **Unité de prix.** Les cours français sont tenus en dix-millièmes d'euro (`priceScale` = 10 000), le plus petit pas de la grille ; les cours tunisiens restent en millimes. `MarketProfile.tickAt(prix, classe)` donne le pas ; la Tunisie garde son pas unique de 0,010 DT à tout prix.
- **Pas encore branché.** La fiche est écrite et testée, mais aucun rejeu français ne la lit encore. Il faut d'abord les données du CAC 40 (point suivant de la checklist). Les fixings, les réservations et la grille seront appliqués par le moteur au troisième point.
- **Règle d'aujourd'hui appliquée à tout le rejeu.** Comme pour la BVMT (Règlement de parquet de 2023), les règles en vigueur s'appliquent à toutes les années rejouées, la retenue de 31,4 % comprise.
- **Contrôles.** `MarketProfileTest` :
  - limites exactes des classes de liquidité ;
  - lignes de la grille relevées sur EUR-Lex ;
  - le pas ne croît jamais avec la liquidité et ne décroît jamais avec le prix ;
  - seuils, réservation et horaires des deux fiches françaises ;
  - Tunisie inchangée.

### Données Euronext Paris : le CAC 40 (`market-data/euronext/ingest-euronext.mjs`)

- **Source.** Téléchargements « Historical data » de live.euronext.com, un fichier CSV par instrument, en cours non ajustés et en cours ajustés. Ce sont des données différées d'Euronext : usage interne et pédagogique, source affichée ; une redistribution relèverait d'une licence. Les fichiers bruts sont gardés dans `data/raw/euronext/`, exclu de git.
- **Composition.** Les 40 valeurs du CAC 40 au 23/12/2026, d'après la page « Index composition » d'Euronext : 39 cotées à Paris, ArcelorMittal rattachée à Euronext Amsterdam. S'y ajoute l'indice lui-même (FR0003500008).
- **Profondeur : deux ans seulement.** L'export gratuit d'Euronext commence au 24/12/2024, quelle que soit la date de début demandée : 509 séances jusqu'au 22/12/2026. Un historique plus long demanderait une autre source (EODHD, payante).
- **Contrôles avant import.** 509 séances par valeur, aucune séance manquante par rapport à l'indice, aucune incohérence entre ouverture, plus haut, plus bas et clôture. Une seule anomalie : Bouygues a aussi une ligne du 23/12/2026, la séance en cours au moment du téléchargement, donc incomplète. Le calendrier français est celui de l'indice (jusqu'au 22/12/2026), et cette ligne n'est pas lue.
- **Import.** Sauvegarde préalable du schéma `market` (`backups/pif_market_20261223_142125_avant_import_euronext.dump`), puis ajout seul, avec accord explicite : la source `EURONEXT_EOD`, 41 instruments et 20 870 séances. Une seconde exécution n'ajoute rien.
  - Cours non ajustés, en dix-millièmes d'euro (`priceScale` 10 000 de la fiche France).
  - Groupe `CAC40` : les scripts et le rejeu tunisiens, qui filtrent les groupes BVMT 11, 12, 13 et 99, ne les lisent pas. Vérifié : le bureau garde ses 85 actions et ses 1 216 séances.
- **Classe de liquidité MiFID II de chaque action.** Elle est calculée sur le nombre moyen de transactions par séance en 2025, qui figure dans les fichiers d'Euronext : 10 valeurs en classe 6 (LVMH, BNP Paribas, Sanofi, TotalEnergies…), 29 en classe 5, 1 en classe 4 (Euronext, la société). Le texte (art. 3) prévoit le nombre publié par l'autorité compétente sur le marché le plus pertinent. Pour ces valeurs, ce marché est Euronext, dont les fichiers donnent les transactions.
- **Opérations sur titres.** Les cours « ajustés » d'Euronext ne corrigent que les opérations sur titres et les dividendes exceptionnels, pas les dividendes ordinaires. Les ajustements repérés, avec leur facteur, sont gardés dans les métadonnées de l'instrument :
  - Air Liquide, attribution d'une action gratuite pour 10 (08/06/2026, × 0,909) ;
  - Hermès, Carrefour (deux), Airbus et Kering : dividendes exceptionnels (× 0,983 à 0,996).

  Les dividendes ordinaires restent à relever, avec la fiscalité (PEA / compte-titres).
- **Écarts au-delà des seuils.** Certaines séances dépassent largement le seuil statique de ± 8 % : Stellantis −29 %, Dassault Systèmes −23 %, Renault −20 %. À Paris, une réservation est suivie d'une reprise avec un nouveau seuil ; ces écarts sont donc de vrais mouvements de marché. Le rejeu français ne pourra pas reprendre la règle tunisienne qui lit un écart au-delà du seuil comme une opération sur titres. Ce sera le point « fixings et réservations ».

### Données américaines : le Dow Jones et SPY (`market-data/us/ingest-alpaca.mjs`)

- **Source.** API de données d'Alpaca, offre gratuite (compte paper, ouvert avec un courriel) : barres journalières consolidées de toutes les bourses américaines (flux SIP des plans CTA et UTP), disponibles depuis 2016. L'offre gratuite ne refuse que les 15 dernières minutes. Clés dans `backend/.env` (`ALPACA_API_KEY_ID`, `ALPACA_API_SECRET_KEY`), jamais affichées. Fichiers bruts dans `data/raw/alpaca/`, exclu de git.
- **Univers.** Les 30 valeurs du Dow Jones au 23/12/2026 : Alphabet y a remplacé Verizon le 29/06/2026 (communiqué de S&P Dow Jones Indices du 23/06/2026). La composition d'aujourd'hui vaut pour toute la période, comme pour le CAC 40. S'y ajoute SPY, le fonds qui suit le S&P 500 : il tient lieu d'indice pour les coupe-circuits de marché (−7 / −13 / −20 % du S&P 500), que l'API ne donne pas.
- **Période.** Du 02/01/2018 au 22/12/2026, la période de la BVMT : 2 256 séances par titre. Le nombre de séances par année suit le vrai calendrier de New York : 251 en 2018 (fermeture du 05/12/2018, obsèques de George H. W. Bush), 250 en 2025 (deuil national du 09/01/2025 pour Jimmy Carter).
- **Contrôles avant import.** Chaque séance présente pour les 31 titres ; aucune incohérence entre ouverture, plus haut, plus bas et clôture.
- **Cours et unité.** Cours non ajustés (les prix réellement traités), en millièmes de dollar : l'unité de la plateforme, sans exception de conversion. Volume, nombre de transactions et montant échangé (prix moyen pondéré × volume) sont gardés.
- **Divisions d'actions : lues puis confirmées.**
  - Les facteurs viennent du rapport cours ajusté des divisions / cours non ajusté. L'ajustement « complet » d'Alpaca inclut aussi chaque dividende ; il est téléchargé et gardé pour les dividendes, pas utilisé ici.
  - Alpaca arrondit les cours ajustés au cent, ce qui fait bouger le rapport de 0,01 % au plus ; une division le fait bouger d'un tiers au moins (3 pour 2). Un saut de moins de 0,5 % est donc un arrondi.
  - **Confirmation par les cours traités.** Une opération n'est retenue que si le saut d'ouverture du cours non ajusté, ln(ouverture / clôture de la veille), correspond au facteur à 3 écarts-types journaliers du titre près. Retenues : Apple 4 pour 1 (31/08/2020), Nvidia 4 pour 1 (20/07/2021) et 10 pour 1 (10/06/2024), Amazon 20 pour 1 (06/06/2022), Alphabet 20 pour 1 (18/07/2022), Sherwin-Williams 3 pour 1 (01/04/2021), Walmart 3 pour 1 (26/02/2024), et les deux scissions d'Honeywell de 2018 (× 0,989 et × 0,969).
  - **Rejetée :** Honeywell × 2 le 29/06/2026. Le cours traité passe de 232,21 $ à une ouverture de 240,65 $ (saut × 1,036, σ journalier 1,6 %). Appliqué, ce facteur aurait doublé tous les cours antérieurs et inventé un krach de 50 % ce jour-là. Le rejet est gardé dans les métadonnées (`rejectedCorporateActions`).
- **Import.** Sauvegarde préalable du schéma `market` (`backups/pif_market_20261223_161645_avant_import_alpaca.dump`), puis ajout seul, avec accord explicite : la source `ALPACA_SIP_EOD`, 31 instruments et 69 936 séances.
- **Catalogue négociable.** Une fois le rejeu américain écrit, sauvegarde (`backups/pif_market_20261223_163304_avant_catalogue_djia.dump`) puis ajout seul, avec accord explicite, des 31 titres à `market.instruments` (`market-data/us/catalogue-djia.sql`) : cotés en USD, secteur GICS, SPY en fonds.

### Rejeu Euronext Paris (`market/EuronextReplay.java`)

Le CAC 40 et ses 40 valeurs sont rejoués sur l'horloge du jeu, une séance par jour de jeu, avec les règles de la fiche `FRANCE_CAC40`. Les principes sont ceux du rejeu BVMT ; seules les règles de la place changent.

- **Calendrier et boucle.** Le calendrier est celui de l'indice : 509 séances, du 24/12/2024 au 22/12/2026. Le jour de jeu n rejoue la séance n mod 509, et chaque boucle repart de la dernière clôture de la précédente.
- **Prix.** Ils sont tenus en dix-millièmes d'euro. Les opérations sur titres enregistrées ajustent les séances qui les précèdent, comme pour les « cours ajustés » BVMT. Exemple : avant l'attribution gratuite d'Air Liquide du 08/06/2026, le cours de 180 € de mai apparaît à 165 € (× 0,909).
- **Dans la séance** (annexe 4-01 du Trading Manual) :
  - période 0 : fixing d'ouverture au **vrai cours d'ouverture** ;
  - séance continue : pont brownien jusqu'à la vraie clôture, de volatilité celle de Parkinson, tirée du plus haut et du plus bas réels ;
  - dernière période : fixing de clôture à la **vraie clôture**.
- **Seuils et réservations.**
  - Seuil statique de ± 8 % autour du cours de référence statique (le cours d'ouverture) ; seuil dynamique de ± 3 % autour du dernier cours.
  - Quand le chemin rejoué franchit un seuil, comme le cours réel l'a fait un jour de −29 % (Stellantis), la valeur est réservée, puis reprend par un fixing ; le nouveau seuil statique part du cours de reprise. Le rejeu ne plafonne donc jamais un vrai mouvement.
  - Euronext réserve 3 minutes, moins qu'une période de 5 minutes : la période du franchissement est le fixing de reprise (conception).
  - Un ordre de joueur qui franchit un seuil réserve la valeur 3 minutes (la durée de la fiche).
- **Pas de cotation.** Grille MiFID II à la classe de liquidité de chaque action, au prix courant. Le moteur d'exécution, commun aux deux places, lit maintenant le pas au prix de l'ordre : `LatentBook.tickAt(prix)`, qui vaut toujours 0,010 DT pour la BVMT. Le pas est pris au prix touché : dans le seuil dynamique, la marche reste dans la tranche de prix de la grille.
- **Fourchette : un pas (conception).** C'est la plus petite fourchette possible, celle où les valeurs du CAC 40 cotent la plupart du temps. Les estimateurs journaliers sont biaisés vers le haut sur des titres aussi liquides (Jahan-Parvar et Zikes, FEDS 2017-045 : 12 pb réels contre 26 à 168 pb estimés sur le S&P 1500). Quant à FHT, il n'est pas défini sans séances à rendement nul.
- **Profondeur.** Le carnet latent de la loi en racine carrée, κ = Y·σ/√V sur les 21 séances précédentes, comme pour la BVMT. Y = 1 est la valeur publiée, commune aux marchés (Tóth et al. 2011).
- **Vérifié sur les vraies données** (`GET /api/market/france`, séance rejouée du 22/05/2026).
  - Les cours affichés sont dans la fourchette réelle de la séance : LVMH 479,25 dans [469,8 ; 484,5], Hermès 1 608,5 dans [1 600 ; 1 656], Stellantis 6,45 dans [6,393 ; 6,655].
  - Les pas suivent la grille : Hermès (classe 5) 0,5 € ; LVMH (6) 0,05 € ; Air Liquide (6) 0,02 € ; Crédit Agricole (5) 0,005 € ; Stellantis (5) 0,002 € ; Euronext (4) 0,1 €.
- **Unité.** Les prix sont rejoués en millièmes d'euro, l'unité monétaire de la plateforme : la trésorerie d'un compte en euros et une cotation se lisent de la même façon. Aucun pas du CAC 40 n'est plus fin que 0,001 €.
- **Négociation.** Depuis un compte en euros, PEA ou compte-titres : voir « Comptes en euros et fiscalité française » ci-dessous.
- **Pas encore fait.** Les dividendes ordinaires, les salles et le meneur de jeu sur Paris.
- **Contrôles.** `EuronextReplayTest` :
  - fixings d'ouverture et de clôture aux vrais cours ;
  - seuils de la fiche ;
  - pas MiFID et fourchette d'un pas ;
  - une chute de 20 % franchit les seuils, déclenche au moins deux reprises par fixing, déplace le seuil statique et atteint la vraie clôture, alors qu'une séance calme n'a aucune reprise ;
  - attribution gratuite ajustée ;
  - enchaînement des boucles ;
  - calendrier pris sur l'indice, la séance en cours ignorée.

### Rejeu américain (`market/UsReplay.java`, moteur commun `market/EodReplay.java`)

Paris et New York partagent un moteur, `EodReplay` : une séance réelle par jour de jeu, 288 périodes de 5 minutes,
fixing d'ouverture au vrai cours d'ouverture, pont brownien de σ Parkinson, fixing de clôture au vrai cours de
clôture, κ = Y·σ/√V sur 21 séances, empreintes des joueurs. Chaque place ne fixe que ses règles : `EuronextReplay`
(réservations ±8 % / ±3 %, grille MiFID II) et `UsReplay` (ci-dessous). `EuronextReplayTest` passe à l'identique après
l'extraction.

- **Calendrier et indice.** Les 2 256 séances de SPY, le calendrier de New York. SPY suit le S&P 500, l'indice des
  coupe-circuits : son chemin rejoué tient lieu d'indice.
- **Pas (imposé).** 0,01 $ (Rule 612). Aucune valeur rejouée n'a coté sous 3 $ (plus basse clôture : Nike, 31,75 $),
  donc ni le pas de 0,0001 $ ni la bande de 10 % des titres sous 3 $ ne servent.
- **Bandes LULD (imposé, avec deux choix de conception).**
  - Le texte : ±5 % autour du prix moyen des 5 dernières minutes, doublé pendant les 25 dernières minutes.
  - *Conception* : 5 minutes = une période de jeu, donc la référence est le cours de la période précédente ; les 25
    dernières minutes = les 5 périodes avant le fixing de clôture (bande de 10 %).
  - *Conception* : l'état limite de 15 secondes est plus court qu'une période. La période qui franchit la bande devient
    la pause de 5 minutes (une période), close par un fixing de réouverture dont le prix devient la référence.
  - **Mesuré** : sur les 31 titres et les 2 256 séances, les chemins rejoués ne franchissent jamais la bande (0 pause).
    Un pas de 5 minutes du pont vaut σ_jour/√78 : il ne bouge pas de 5 %. Les bandes agissent donc sur l'impact des
    ordres des joueurs et sur les chocs des salles, pas sur l'histoire.
- **Coupe-circuits de marché (imposé).** SPY −7 % ou −13 % sous la clôture de la veille : toutes les valeurs, SPY
  compris, s'arrêtent 15 minutes (3 périodes) puis reprennent par un fixing, une fois par niveau et par séance, et
  seulement avant 15 h 25 (plus de 7 périodes avant la clôture) ; −20 % : arrêt jusqu'à la clôture.
  - **Vérifié sur les vraies séances.** Le pont brownien ne connaît que l'ouverture et la clôture : il peut descendre
    sous le vrai plus bas. Sans garde-fou, un faux arrêt apparaissait le 01/04/2020 (chemin à −7,7 %, vrai plus bas à
    −4,8 %). Un niveau ne se déclenche donc que si la vraie séance l'a atteint (vrai plus bas de SPY sous la vraie
    clôture de la veille). Résultat : exactement les 4 jours d'arrêt réels, 9, 12, 16 et 18 mars 2020, et aucun autre.
  - **Limite connue** : l'heure de l'arrêt dans la séance vient du pont, pas de l'histoire (le 12/03/2020, l'arrêt
    réel a eu lieu à 9 h 35 ; le rejeu l'atteint plus tard, SPY ayant ouvert à −6,65 %).
- **Cours erronés (mesuré).** Le plus haut ou le plus bas consolidé de quelques séances est un cours que le marché n'a
  jamais traité (Merck à 15,32 $ le 11/06/2021 pour une clôture à 76,27 $). Le σ d'une séance est rapporté au plus
  grand de deux repères : le σ du marché ce jour-là (SPY) et le σ médian du titre. Merck (94 fois) et Nvidia le
  10/06/2024 (16 fois) se détachent ; viennent ensuite 9,5 fois le 24/01/2023, le vrai incident d'ouverture du NYSE,
  gardé. Le seuil est placé dans cet écart, à 10 fois ; le σ des deux séances écartées devient le σ médian du titre.
- **Divisions d'actions.** Les opérations confirmées (section précédente) mettent les séances antérieures aux prix
  d'aujourd'hui, dans le rejeu comme dans le graphique historique (`EodReplay.adjustment`). Exemple : Apple clôture à
  499,23 $ le 28/08/2020, soit 124,81 $ après la division par 4 du 31/08 ; la courbe est continue (124,81 $ puis
  129,04 $).
- **Tests (`UsReplayTest`, 6 tests)** : bande de 5 % puis 10 % autour du cours précédent ; pas de 0,01 $ ; arrêt de
  3 périodes à −8 % puis fixing ; fin de séance à −21 % ; cours erroné écarté ; division appliquée.

### Salle « Direct » : New York en temps réel (`market/LiveUsFeed.java`, `rooms/MarketRoomsService`)

Une quatrième porte de salle, la seule à cours réels. Les trois autres et le bureau restent sur l'horloge du jeu.

- **Source (mesurée le 23/12/2026).** L'offre gratuite d'Alpaca donne en temps réel une seule bourse, IEX (le
  consolidé de toutes les bourses n'est disponible qu'avec 15 minutes de retard). Une requête rend les 31 titres
  (`/v2/stocks/snapshots?feed=iex`). L'horloge officielle de la Bourse de New York (`/v3/clock`) dit si la séance est
  ouverte, et quand elle ouvre et ferme, jours fériés compris.
- **Le prix : la dernière transaction IEX (choix de l'utilisatrice, sur mesure).**
  - Le carnet d'IEX n'est pas le prix du marché : écart achat/vente médian de 0,55 % sur les 31 titres, jusqu'à 12 %
    sur Travelers et Sherwin-Williams, où IEX a peu d'ordres.
  - Sa dernière transaction est un prix réellement traité : 23 s d'âge en médiane, 5,5 min au pire.
  - La cotation applique la règle du rejeu : un pas (0,01 $) de fourchette contenant ce cours.
  - **Conception : aucun impact.** Le vrai marché ne voit pas le joueur : pas de carnet latent (κ = 0).
- **Requêtes.** Une requête pour les 31 titres au plus toutes les 5 s, seulement quand quelqu'un regarde : au plus 12
  par minute, contre 200 permises. Une requête échouée garde les derniers cours (leur âge s'affiche).
- **Ordres (Conception).** Ordres au marché seulement, pendant la séance de New York : un ordre à cours limite devrait
  être surveillé sur le flux direct, ce que la salle ne fait pas. Hors séance, l'ordre est refusé avec l'heure de
  réouverture (heure de Tunis). Ni meneur de jeu ni choc : le prix réel ne se perturbe pas.
- **Bascule hors séance.** Le portefeuille de la salle n'est jamais valorisé par le rejeu : un SPY acheté 730 $ ne
  vaudrait plus que 280 $ dans la séance de 2019 rejouée. La salle garde donc les positions au dernier cours réel et
  renvoie au rejeu américain du bureau (compte en dollars), qui continue sur l'horloge du jeu.
- **Comptes.** Chaque joueur reçoit un portefeuille en dollars. Frais de la SEC au taux du jour (20,60 $ par
  million). Pas de conversion de points ni de crédit : ils sont comptés en dinars, et la plateforme ne modélise pas de
  taux de change.
- **Graphique.** Les 3 derniers mois de vraies séances (données consolidées), puis le cours du moment.
- **Pas enregistré (choix de l'utilisatrice).** IEX ne voit que 2 à 3 % des échanges : ses cours ne se mélangent pas
  aux séances consolidées.
- **Vérifié en direct le 23/12/2026.**
  - 10 SPY achetés à 730,60 $ et revendus à 730,59 $.
  - 0,151 $ de frais SEC (7 305,90 × 20,60 / 1 000 000).
  - Trésorerie juste au millième.
  - 20 Apple valorisées au cours réel (341,725 $).
  - Ordre à cours limite et titre de Tunis refusés.
- **Tests (`LiveUsFeedTest`, 6 tests)** :
  - fourchette d'un pas autour de la dernière transaction, pas le carnet IEX ;
  - une requête au plus toutes les 5 s ;
  - bourse fermée : pas d'exécution, heure de réouverture ;
  - une panne garde les derniers cours ;
  - sans clés, aucune requête.

### Comptes en dollars (`trading/Accounts.java`, migration `V10__dollar_accounts.sql`)

- **Un compte = une place.** Un compte-titres en dollars négocie les 31 titres américains et eux seuls. Le joueur joue
  un non-résident des États-Unis chez un courtier américain (*Conception*, comme le compte en euros joue un résident
  français).
- **Frais de la SEC sur les ventes (imposé, à la date de la séance).** Section 31 : un taux par million de dollars
  vendus, publié chaque année par la SEC. Les 10 taux depuis 2017 sont dans le code et celui de la séance rejouée
  s'applique, comme la taxe française.

| Depuis le | $ par million |
|---|---|
| 01/10/2017 | 23,10 |
| 22/05/2018 | 13,00 |
| 16/04/2019 | 20,70 |
| 18/02/2020 | 22,10 |
| 25/02/2021 | 5,10 |
| 14/05/2022 | 22,90 |
| 27/02/2023 | 8,00 |
| 22/05/2024 | 27,80 |
| 14/05/2025 | 0,00 |
| 04/04/2026 | 20,60 |

  Vérifié en direct sur la séance du 04/06/2019 : une vente de 4 416 $ paie 11,04 $ de courtage et 0,091 $ de frais
  SEC (4 416 × 20,70 / 1 000 000), affichés à part sur le ticket.
- **Impôt.** Un non-résident ne paie pas d'impôt américain sur ses plus-values (Internal Revenue Code § 871(a)(2)).
  L'impôt de son pays n'est pas simulé : le compte n'affiche aucun impôt.
- **Règlement J+1** : non simulé, comme J+2 à Tunis et à Paris (le jeu règle chaque exécution aussitôt).
- **Dividendes** : retenue de 30 % prévue dans la fiche de place, mais les dividendes américains ne sont pas encore
  importés.

### Comptes en euros et fiscalité française (`trading/Accounts.java`)

Tout est imposé par les textes ; seul le compte des 5 ans en séances est un choix de conception.

- **Un compte, une place.** Un portefeuille en dinars négocie la BVMT, un portefeuille en euros Euronext Paris. La réglementation tunisienne des changes ne laisse pas un résident acheter librement des actions étrangères : le joueur d'un compte en euros joue un investisseur résident en France. Il n'y a donc pas de change à inventer.
- **Compte-titres (CTO).** Toutes les actions de la place. Les plus-values réalisées supportent le prélèvement forfaitaire unique : 12,8 % d'impôt sur le revenu (CGI art. 200 A) + 18,6 % de prélèvements sociaux (LFSS 2026 art. 12, CSG à 10,6 %) = 31,4 %. Le portefeuille affiche l'impôt sur ses plus-values réalisées.
- **PEA** (CMF art. L221-30 s.).
  - En euros seulement ; actions de sociétés dont le siège est dans l'UE ou l'EEE (les 40 du CAC 40, y compris Airbus, Stellantis, STMicro et Euronext aux Pays-Bas et ArcelorMittal au Luxembourg).
  - Versements plafonnés à 150 000 € : à l'ouverture comme aux dépôts suivants.
  - Un retrait avant 5 ans clôt le plan (art. L221-32) : le jeu le refuse plutôt que de clore le portefeuille, et le dit.
  - Le portefeuille affiche l'impôt si le plan était clos aujourd'hui : 31,4 % du gain avant 5 ans, 18,6 % après.
  - **5 ans = 1 275 séances rejouées (conception).** Une séance par jour de jeu, comme tout le reste ; 255 = le nombre de séances de l'année 2025, la seule année complète des données (mesuré).
- **Taxe sur les transactions financières** (CGI art. 235 ter ZD).
  - Sur l'achat d'une action d'une société dont le siège est en France et la capitalisation dépasse 1 Md€ au 1er décembre précédent : liste BOFiP BOI-ANNX-000467, relevée sur bofip.impots.gouv.fr. Dans le CAC 40, 34 valeurs sur 40 ; les 6 sociétés au siège hors de France n'y sont pas.
  - Taux : 0,3 % jusqu'au 31/03/2025, 0,4 % depuis le 01/04/2025 (LF 2025 art. 98), à la date de la séance rejouée, comme le régime COVID de la BVMT.
  - **Assiette : la position nette acheteuse du jour** (BOI-TCA-FIN-10-30 § 137, relu sur bofip.impots.gouv.fr). Pour un titre et une séance : max(0, titres achetés − titres vendus) × prix moyen d'achat du jour arrondi au centime supérieur × taux (`TransactionTax`).
  - Chaque exécution paie la variation de la taxe du jour qu'elle provoque. Un achat l'augmente : la hausse s'ajoute à ses frais. Une vente le même jour la diminue : la baisse est rendue par une écriture de trésorerie à part, « Remboursement de taxe » (type `TAX_REFUND`, migration V9), et revient en résultat réalisé, la taxe ayant fait partie du coût de l'achat.
  - Ce qu'une séance a payé au total est donc, à tout moment, la taxe que la loi demande sur ses opérations, et en fin de séance la taxe due. Un aller-retour dans la séance ne paie que les commissions.
  - La position du jour se reconstruit à partir du journal des exécutions, depuis le début de la séance du dernier appariement. Une vente d'actions achetées un autre jour ne rend rien.
  - L'aperçu de l'ordre montre la taxe ajoutée (achat) ou rendue (vente).
- **Commission.** Celle du courtier simulé de la plateforme, 0,25 % (minimum 0,5), la même que pour la BVMT. Elle reste sous le plafond légal des frais d'un ordre passé en ligne sur un PEA, 0,5 % (CMF art. D221-111-1, décret 2020-95).
- **Contrôles.**
  - `TransactionTaxTest` : position nette au prix moyen arrondi au centime supérieur (1 000 à 50 € et 500 à 49 €, 600 vendus : 900 × 49,67 € × 0,4 % = 178,812 €) ; aller-retour sans taxe ; la somme des variations égale la taxe du jour ; rien de rendu sur des actions d'un autre jour ; grand livre équilibré après remboursement.
  - `AccountsTest` : la devise fixe la place ; PEA réservé à l'UE/EEE ; taux de la taxe selon la date et la liste ; taxe à l'achat seulement ; impôt du PEA avant et après 1 275 séances ; retrait refusé avant ; prélèvement forfaitaire du CTO ; rien pour un compte en dinars.
  - En direct :
    - achat de 20 LVMH : 23,96 € de commission et 38,33 € de taxe (0,4 %) ; revente dans la séance : 23,95 € de commission et 38,33 € rendus (écriture « Remboursement de taxe ») ;
    - Stellantis : commission seule ;
    - BIAT refusée depuis un compte en euros, LVMH depuis un compte en dinars ;
    - PEA de 200 000 € refusé ;
    - retrait du PEA refusé (0 séance sur 1 275).

### Règles comparées des trois marchés (`market/MarketRules.java`, page `/markets/rules`)

Un tableau, une ligne par règle, une colonne par marché. Chaque case donne ce que dit le texte, sa source, et ce qu'en
fait le jeu : **appliqué**, **dans les salles** seulement, **non simulé**, ou **prévu**. Depuis le rejeu américain,
les cases des États-Unis sont lues dans le code elles aussi (`UsReplay`, `Accounts`).

- **Tunis et Paris : lus dans le code.** Les chiffres viennent des objets qui les appliquent : fiches de marché
  (seuils, pas, réservation, horaires, retenue sur dividendes), coupe-circuit, comptes et taxe, courtier simulé. Le
  panneau ne peut donc pas contredire le simulateur. `MarketRulesTest` le vérifie (±6 % / ±4,5 % / ±3 %, ±8 % / ±10 %,
  10 min et 3 min, 0,010 DT, 0,4 % et 0,3 % avant le 01/04/2025, 0,25 %).
- **États-Unis : les textes, lus le 23/12/2026 sur les sites des régulateurs.**

| Règle | Valeur | Source |
|---|---|---|
| Pas de cotation | 0,01 $ à partir de 1 $, 0,0001 $ en dessous ; le demi-centime de 2024 est reporté au premier jour ouvré de novembre 2027 | SEC, Rule 612 ; ordonnance du 11/06/2026 (Federal Register 2026-11997) |
| Bandes LULD | ±5 % (S&P 500, Russell 1000, au-dessus de 3 $), ±10 % (autres) autour du prix moyen des 5 dernières minutes ; doublées les 25 dernières minutes pour les premières ; état limite de 15 s puis pause de 5 min | luldplan.com |
| Coupe-circuit | S&P 500 −7 % et −13 % : 15 minutes (avant 15 h 25) ; −20 % : fin de séance | investor.gov ; NYSE, MWCB FAQ |
| Règlement | J+1 depuis le 28/05/2024 | SEC, Rule 15c6-1 |
| Frais sur les ventes | 20,60 $ par million depuis le 04/04/2026 (0 $ avant, sur l'exercice 2026) | SEC, avis du 27/02/2026 (Section 31) |

- **Règlement-livraison** : J+2 à Tunis depuis le 02/10/2023 (J+3 avant ; communiqué BVMT et Tunisie Clearing du
  27/06/2023), J+2 à Paris (CSDR art. 5). Non simulé : le jeu règle chaque exécution aussitôt.
- **Ce que le panneau montre comme absent du jeu** : le règlement différé ; les dividendes de Paris (pas encore
  importés) ; une éventuelle taxe sur les transactions à Tunis, pas encore recherchée.

### Règles de cotation BVMT

Source : Règlement de parquet de la BVMT, applicable depuis le 02/10/2023, et son annexe des groupes de cotation ;
communiqué du CMF du 25/03/2021 (nouvelle plateforme, coupe-circuits, révision des seuils). Chaque règle a été
contrôlée sur nos 1 216 séances (2022-2026, 85 actions).

**Mode de cotation : mesuré dans les cours, par titre et par année.** L'annexe fixe le mode par groupe (11 : continu ;
12 : deux fixings ; 99 : un fixing ; 13 : hors cote) et le groupe est révisé chaque année selon le nombre de
transactions (art. 8.2). La signature se lit dans les données :

| Signature dans la séance | Groupe 11 | Groupes 12, 13, 99 |
|---|---|---|
| Plus bas < clôture < plus haut (un échange au milieu de la séance) | 34 à 55 % des séances | ≈ 0 % |

Règle codée : une année est en **continu** si une séance au moins a L < C < H ; sinon en **deux fixings** si une séance a
H > L (ou si le groupe n'est ni 99 ni 13) ; sinon en **un fixing**. Exemples : MONOPRIX, SOMOCER, ASSAD en continu en
2022-2023 malgré leur groupe actuel ; CELLCOM, STAR, CIL, TUNISIE LEASING au fixing certaines années malgré le groupe 11.

**Seuils statiques : mesurés au millime.** Écart maximal entre la clôture et le cours de référence (99,9 % des séances) :

| Mode | Seuil mesuré | Annexe |
|---|---|---|
| Continu | 6,00 % | 6 % |
| Fixing (groupes 12, 99) | 4,50 % | 4,5 % |
| Hors cote (groupe 13) | 3,00 % | 3 % |

Les seuls dépassements valent un pas sur les titres à moins de 1 TND (exemple : 0,09 → 0,10 = +11 %), ce que l'annexe
prévoit : si un seuil arrondi au pas égale le cours de référence, il s'écarte d'un pas. Avant le 02/10/2023, 301 séances
touchent exactement +6 % et aucune ne le dépasse : l'ancien 6,09 % n'apparaît pas dans nos données, d'où 6 % pour toute
la période. Seuil = arrondi vers l'intérieur au pas de 0,010 TND, au moins un pas. Correction faite au passage : la
détection des opérations sur titres effaçait ces mouvements d'un pas des petits titres ; elle utilise maintenant le seuil
statique du titre et ce pas.

**Journée de jeu (288 périodes de 5 minutes).**

| Période | Titres en continu | Titres à deux fixings | Titres à un fixing |
|---|---|---|---|
| 0 | Fixing d'ouverture au cours de référence | Premier fixing p₁ | Fixing unique (clôture) |
| 1 à 286 | Continu (pont brownien) | Fermé : les ordres attendent | Fermé |
| 287 | Fixing de clôture (clôture du jour) | Second fixing (clôture) | Fermé |

p₁ est le prix de l'autre échange de la séance : le plus haut si la clôture est le plus bas, le plus bas sinon (une
séance à deux fixings n'a que deux prix).

**Prix d'un fixing.** Un prix unique pour tous, sans fourchette : le niveau de grille du dernier titre servi,
dernier cours ± k·0,010 (k = ⌊κ√Q·cours/0,010⌋), dans les seuils (± 4 % autour du dernier cours pour un titre en
continu, seuils statiques sinon). Exemple (test) : κ = 0,1 %, cours 10,000 : 100 titres s'échangent tous à 10,090.

**Seuil dynamique et réservation (art. 8.5.1.1).** En continu, un ordre s'exécute jusqu'au seuil dynamique, 2 % autour
du dernier cours, dans le seuil statique ; le solde reste dans le carnet et la valeur est **réservée 10 minutes**, puis
rouvre par un fixing dans ± 4 % (le seuil dynamique est élargi en phase d'accumulation). Une réservation ne passe pas
d'une séance à l'autre. Si c'est le seuil statique qui arrête l'ordre, la valeur ne cote plus au-delà pour la séance.

Vérifié dans la plateforme (portefeuille de test, séance rejouée du 23/05/2023) : achat au marché de 1 000 MONOPRIX
(dernier cours 6,060, ask 6,130) → 350 titres à 6,165 en moyenne, seuil 6,180 = 6,060 × 1,02, statut partiellement
exécuté, réservation jusqu'à 14:34:11 ; la cotation suivante affiche « Réservée », reprise à 14:35. Au fixing
de reprise de 14:35, les 650 titres restants s'échangent tous au même prix, 6,190 (dernier cours 6,110 après
l'empreinte de l'achat, seuils du fixing 5,870 – 6,350) : ordre exécuté en totalité.
Le bureau affiche la cotation propre au portefeuille (`GET /portfolios/{id}/quotes/{symbol}`, la même que l'aperçu
d'ordre) : la valeur y apparaît « Réservée — reprise à … » pour le joueur qui a franchi le seuil.

**Ordres stop : déclenchés sur le dernier cours (art. 5.5.4).** Un stop de vente se déclenche quand le dernier cours
traité (ou le cours du fixing) est au niveau du stop ou en dessous ; il devient un ordre au marché. À la saisie, un
stop doit être sous le dernier cours et un take-profit au-dessus. Exemple vérifié : Tunis Re, dernier cours 6,060 →
stop à 6,070 refusé (STOP_NOT_BELOW_LAST). Pour un titre au fixing, le stop déclenché attend le fixing suivant.

**Trésorerie réservée.** Un achat au marché qui attend (fixing, réservation) bloque la trésorerie au seuil statique
haut de la séance : il ne peut pas coûter plus.

**Ce qui n'est pas modélisé, à dire au jury.**
- Coupe-circuit (art. 3.7) hors des salles : au bureau, un joueur ne peut pas faire bouger l'indice. Dans les salles
  Archive et Arena, il est appliqué : voir « Coupe-circuit » en section 3.
- Négociation au dernier cours (14h05-14h15) et fixing aléatoire de ± 30 s (art. 3.5).
- Le mode est mesuré par année civile : un titre qui change de groupe en cours d'année (TUNIS RE 2025) est approché.
- Le fixing unique est placé à l'ouverture (annexe : 12h00 l'hiver, 10h00 l'été) : seul l'horaire diffère.
- Le simulateur d'apprentissage déclenche encore ses stops sur le bid ; les instruments fictifs prennent le milieu
  de fourchette comme dernier cours.

**Dividendes : d'où viennent les montants** (`market-data/dividends/bvmt-dividends.csv`, table `market.market_dividends`)

- Dates et montants par action : S&P Global Market Intelligence, publiés sur stockanalysis.com, pour les 85 actions rejouées.
  Les montants y sont ajustés des attributions gratuites ultérieures (BIAT : 5,075 publié pour 5,800 versé en 2023).
- Découverte faite en contrôlant : dans les fichiers BVMT 2022-2025, la colonne « OUVERTURE » est le **cours de
  référence** (égal à la clôture de la veille dans 96,6 % des séances ; 33 % seulement en 2026, où c'est la vraie
  ouverture). Le jour de détachement, clôture de la veille − cours de référence = dividende brut officiel.
- Règle : 2022-2025, montant = cet écart officiel, accepté s'il vaut le montant S&P ou ce montant × (n+1)/n (attribution
  gratuite ultérieure) ; 2026, montant S&P × l'attribution postérieure que S&P publie.

| Résultat | Détachements |
|---|---|
| Confirmés par le cours de référence BVMT à la date S&P | 176 |
| Confirmés par le cours de référence 2 à 4 jours après la date S&P (date BVMT retenue) | 5 |
| Montant S&P non confirmé (attribution gratuite le même jour : BT 2022, SMART 2022-2023, AST 2025, BHASS 2025) | 5 |
| 2026 (pas de cours de référence dans le fichier) : montant S&P ajusté | 52 |

Exemple vérifié dans la plateforme : Tunis Re, détachement du 19/05/2023 (0,400 TND), rejoué le 20/12/2026 à 00:00 ;
un portefeuille de 100 titres reçoit 40,000 TND à cet instant, une seule fois. TLS (0,850 TND le 22/05/2023) ouvre à
10,02 après 10,87.

**Les 30 actions que S&P ne couvre pas.** Deuxième source : le dividende par action publié par ilboursa pour
chaque exercice (`/marches/societe/<ticker>`, relevé avec les fondamentaux). Un dividende de l'exercice N est retenu
s'il existe, dans l'année N+1, une séance où l'écart officiel clôture de la veille − cours de référence BVMT vaut ce
montant à un pas de cotation près (10 millimes). La date et le montant retenus sont ceux de la BVMT.

| Action | Détachement | Dividende ilboursa | Écart BVMT retenu |
|---|---|---|---|
| BNA | 23/05/2022 | 0,800 | 0,800 (9,170 → 8,370) |
| BNA | 12/07/2023 | 0,800 | 0,800 |
| BNA | 02/07/2024 | 0,900 | 0,900 |
| BNA | 17/06/2025 | 1,000 | 1,000 |
| ADWYA | 07/07/2022 | 0,080 | 0,080 |
| CEREALIS | 27/07/2022 | 0,220 | 0,210 (montant BVMT retenu, à un pas) |

Les 27 autres n'ont aucun dividende chez ilboursa sur la période rejouée : ils ne versent rien. C'est désormais
une absence attestée par deux sources, et non plus un manque de données. Le dividende 2026 de la BNA (1,100 au titre de 2025) n'est pas daté,
car le fichier 2026 ne contient pas de cours de référence. WIFACK, signalée plus haut comme candidate, n'a pas de
dividende chez ilboursa : rien n'est ajouté. Vérifié dans la plateforme : la séance rejouée du 23/05/2022 fait passer
la BNA de 9,17 à 8,40, une baisse de dividende et non plus une opération sur titres neutralisée.
**Retenue à la source.** Le portefeuille reçoit le dividende net d'une retenue de 10 % (`TradingRules.DIVIDEND_WITHHOLDING_RATE`).
- **Règle.** Pour une personne physique résidente, la retenue est faite au paiement et elle est libératoire de l'impôt sur le revenu. Elle s'applique aux distributions depuis le 1er janvier 2018 : loi de finances 2018, art. 46 (taux porté de 5 % à 10 %), et code de l'IRPP et de l'IS, art. 52.
- **Sources concordantes :** [Deloitte, LF 2018](https://blog.avocats.deloitte.fr/tunisie-loi-de-finances-2018/), [Repère PME, textes vérifiés le 24/10/2026](https://repere.tn/retenue-dividendes.html), [ESTV (Suisse), fiche Tunisie](https://www.estv.admin.ch/dam/estv/fr/dokumente/international/laender/int-laender-tunesien-fr.pdf.download.pdf/int-laender-tunesien-fr.pdf).
- **Exemple (BNA, détachement du 23/05/2022, 100 titres).** 100 × 0,800 = 80,000 DT brut, 8,000 DT retenus, 72,000 DT crédités. La ligne de trésorerie affiche le brut et la retenue. Arrondi au millime le plus proche.
- **Hors simulateur.** Quand les dividendes de l'année ne dépassent pas 10 000 DT, la personne peut déduire la retenue de son impôt annuel ou en demander la restitution. Cela relève de la déclaration annuelle, que le simulateur ne tient pas : il applique toujours la retenue.

### Fondamentaux réels (`market/BvmtFundamentals.java`, `market/FundamentalsService.java`)

Le panneau « Fondamentaux » de la page Marchés montre les comptes publiés des sociétés cotées, plus de données fictives.

- **Données** (`backend/src/main/resources/market/bvmt-fundamentals.csv`, 415 exercices, 83 sociétés) :
  - **Série principale :** chiffre d'affaires, résultat net, BNPA, dividende par action et nombre de titres actuel, relevés sur ilboursa (`/marches/societe/<ticker>`, en milliers de dinars). C'est une seule série par société, avec une même définition d'un exercice à l'autre.
  - **Capitaux propres et résultat d'exploitation :** repris des fiches officielles BVMT (« Indicateurs & ratios clés », exercices 2023-2025), mais **seulement si le résultat net officiel du même exercice concorde à 1 %** avec la série. Cela garantit le même périmètre (consolidé ou individuel) et les mêmes unités.
    - 159 exercices recoupés ont été repris, 28 ont été écartés.
    - Exemples d'écarts : MONOPRIX 2023, avec 2,04 M DT sur la fiche et 1,01 M DT dans la série ; Tunisair 2024, saisi en milliers sur la fiche.
    - 4 fiches ont des années d'en-tête incohérentes (2026, ou 2025 en double) et ne sont pas utilisées.
  - SITEX et la Sté Tunisienne du Sucre n'ont pas de comptes dans ces sources. Le panneau l'indique.
- **Pas d'anticipation.** L'exercice N n'est montré qu'à partir du 1er juillet N+1 : l'assemblée générale ordinaire se tient dans les six mois de la clôture (Code des sociétés commerciales, art. 275) et les états financiers sont publiés avant elle. Par exemple, la séance rejouée du 23/05/2023 affiche l'exercice 2021 et non 2022.
- **Ratios au cours de la séance rejouée.** Le prix utilisé est P = cours affiché / e^{L·D}, soit le prix réel de la séance hors décalage de la boucle L. La capitalisation est C = P × N, avec N le nombre de titres actuel. Les cours rejoués sont ramenés à la base de titres d'aujourd'hui (opérations sur titres qui ont suivi), donc P × N est bien la capitalisation de ce jour-là.
  - PER = C / résultat net (non affiché si le résultat ≤ 0).
  - P/B = C / capitaux propres.
  - ROE = résultat net / capitaux propres.
  - Marge nette = résultat net / chiffre d'affaires.
  - Rendement = dividende par action × (titres de l'exercice / titres actuels) / P, où titres de l'exercice = résultat net / BNPA publié.
- **Exemple (séance du 23/05/2023, exercice 2021) :**

  | Société | Cours | Capitalisation | PER | Rendement |
  |---|---|---|---|---|
  | SFBT | 13,160 DT | 3 528,5 M DT | 14,1 | 5,1 % |
  | BIAT | 82,495 DT | 3 365,8 M DT | 11,9 | 2,8 % |

  Pour la BIAT, ilboursa publie un PER de 11,15 au 31/12/2021 : la valeur calculée est du même ordre.
- **Limites :**
  - Les capitaux propres ne sont connus que pour 2023-2025. Pour les séances antérieures à juillet 2024, P/B et ROE restent « — ».
  - L'endettement n'est pas publié dans ces sources, donc le D/E n'est pas affiché.
  - Une augmentation de capital en numéraire entre la séance et aujourd'hui fausse légèrement P × N.
  - Les instruments fictifs gardent leurs états synthétiques pour les missions.

### Salles Archive : épisodes de crise rejoués (`rooms/CrisisTimelineCatalog.java`, `rooms/RoomClock.java`)

Une salle Archive rejoue un épisode réel de la Bourse de Tunis avec le moteur du bureau : mêmes séances BVMT, mêmes règles (seuils, réservation, fixing), même carnet latent. Seule l'horloge change.

- **Horloge de la salle.** Temps de la salle = ancre + k × (maintenant − instant d'ancrage), en boucle 0 (les vrais cours de l'épisode), avec k = 1 440 / (minutes réelles par séance).
  - **Rythme choisi à la création, fixe pendant la partie :** une séance dure 10 min (k = 144), 20 min (k = 72, par défaut), 1 h (k = 24) ou 24 h (k = 1, le rythme du bureau). Chaque valeur divise 1 440, donc k est entier.
  - **Pourquoi 20 min par défaut.** L'écran de la salle se rafraîchit toutes les 4 s. Pour voir chacune des 288 périodes de 5 min, il faut 288 × 4 s = 19,2 min par séance : 20 min est le rythme rond le plus court qui les montre toutes. À 10 min, le joueur voit une période sur deux.
  - **Pourquoi accélérer ne fausse rien.** Les cours ne sont pas retirés au hasard : la salle rejoue le chemin réel de la séance, plus vite. Aucune remise à l'échelle σ√Δt n'intervient, les rendements par période sont ceux du rejeu. Tout ce qui lit l'horloge suit le même k : la réservation de 10 min dure 600 s / 72 ≈ 8,3 s réelles à 20 min par séance, la décroissance de l'empreinte et les briefs datés aussi. Seul change le temps de réaction laissé au joueur.
  - Exemple : l'épisode Ukraine compte 71 séances, soit environ 24 h de jeu à 20 min par séance ; le meneur saute le reste avec « Séance suivante », « Prochain choc » ou « Creux ».
  - Les salles créées avant le rythme gardent celui du bureau (k = 1).
  - L'ancre est l'ouverture de la première séance de l'épisode (`BvmtReplay.sessionStart`).
  - L'horloge tourne dès le démarrage, y compris en pause (un marché ne s'arrête pas) ; elle est figée à la fin de la salle.
  - Elle ne dépasse jamais la dernière période de la dernière séance de l'épisode.
  - **Récit.** Pendant la partie, seules les nouvelles connues le jour même paraissent. Le pic, le creux, les phases et le résumé, écrits après coup, paraissent à la dernière séance ou quand la salle est terminée.
  - Le meneur ne peut qu'avancer : séance suivante, prochaine nouvelle datée, creux. Jamais de retour en arrière : un ordre déjà exécuté ne peut pas être « dé-vu ».
- **Titres négociables.** Seules les actions BVMT déjà cotées à la séance de la salle : un titre fictif n'a pas de cours en 2022, et avant sa première séance une action n'a pas de prix réel (le rejeu prolongerait sa première clôture vers le passé). Un ordre sur un autre titre est refusé (`NOT_IN_EPISODE`).
- **Indice de mesure.** Le TUNINDEX n'est pas en base. On utilise, comme pour la calibration, la moyenne équipondérée des log-rendements des actions du groupe 11 : r = ln(C_t / (C_{t−1} − D_t)), D_t le dividende détaché. |r| > ln(1,0615) est une opération sur titres, exclue. Une séance compte si au moins 20 actions ont un rendement. Script : `market-data/crises/measure-episodes.py` (lecture seule).
- **Choix des fenêtres** (règles fixées avant de regarder les résultats) :
  - épisode de baisse : de 5 séances avant le pic jusqu'au retour au pic, au plus 63 séances (≈ 3 mois) après le creux ;
  - choc mondial daté : de 5 séances avant l'événement à 21 séances (≈ 1 mois) après.
- **Épisodes mesurés** (séances 2022-01-04 → 2026-10-30, 1 214 séances d'indice) :

  | Épisode | Fenêtre | Pic → creux | Baisse | Séances | Retour au pic | Pire séance |
  |---|---|---|---|---|---|---|
  | Guerre en Ukraine | 14/02/2022 → 25/05/2022 | 21/02 → 09/03/2022 | −2,4 % | 12 | 25/05/2022 | 24/02/2022, −0,7 % |
  | Baisse BVMT fin 2022 | 20/09/2022 → 18/04/2023 | 27/09/2022 → 18/01/2023 | −4,6 % | 81 | 28/04/2023 | 03/01/2023, −0,6 % |
  | Faillite de SVB | 03/03/2023 → 11/04/2023 | événement 10/03/2023 | +2,9 % sur la fenêtre | 26 | — | 10/04/2023, −0,3 % |
  | Baisse BVMT 2023 | 20/07/2023 → 31/01/2024 | 28/07/2023 → 02/11/2023 | −5,7 % | 68 | 12/04/2024 | 10/01/2024, −1,0 % |
  | Baisse BVMT 2026 | 10/07/2026 → 30/10/2026 | 17/07/2026 → 27/10/2026 | −11,8 % | 69 | non revenu | 28/07/2026, −1,9 % |

- **Ce que montrent ces mesures.** Les chocs mondiaux ont peu touché la BVMT : l'invasion de l'Ukraine fait −0,7 % le jour même et −2,4 % au creux, SVB ne fait pas baisser l'indice. Les plus fortes baisses sont tunisiennes, lentes (60 à 80 séances) et sans séance de panique : la pire séance de toute la période est −1,9 %. Le coupe-circuit TUNINDEX (−3 %) ne se déclenche jamais dans les données. Les textes des salles disent seulement ce que les prix ont fait, sans cause inventée.
- **Cours affichés.** Ce sont les cours ajustés du rejeu : la dernière séance en base garde son prix réel, les séances antérieures sont ramenées par les opérations sur titres qui ont suivi. Exemple : BIAT clôture à 62,500 DT le 14/02/2022 ; le 29/11/2024 le cours passe de 105,000 à 94,120 DT (−10,9 %, au-delà du seuil de 6 % : opération sur titres), d'où 62,500 × 94,120 / 105,000 = 56,024 DT dans la salle. Les rendements, eux, sont exactement ceux de la séance réelle.
- **Limites.**
  - Les cinq épisodes ci-dessus sont dans la boucle 2022-2026. Depuis le 23/12/2026, l'histoire 2018-2021 est rejouée avant la boucle, les anciens codes BVMT reliés à leur ISIN : le krach COVID 2020 est le sixième épisode (section « Recalibrage 2018-2026 »).
  - Les crises de 2008 et 2011 ne seront proposées qu'avec un historique BVMT de ces années : on ne plaque pas un indice étranger sur des actions tunisiennes.
  - L'indice équipondéré n'est pas le TUNINDEX (pondéré par la capitalisation flottante) : il donne plus de poids aux petites valeurs.

### Salles Arena : chocs mesurés (`rooms/RoomShock.java`)

Une salle Arena rejoue les vraies séances BVMT, comme Archive. Différences : la séance de départ est tirée avec la graine de la salle, et des chocs frappent des actions. Un choc est un déplacement D du cours d'une action, dans cette salle seulement. Il passe par le moteur du bureau : seuils statiques autour de la référence déplacée, réservation de 10 min si |D| dépasse le seuil dynamique de 2 %, fixing de reprise. Chaque choc arrive avec une information à vérifier, toujours labellisée « fiction pédagogique ».

- **Mesure.** Script `market-data/calibration/jump-aftermath.py`, résultats dans `results/jump_aftermath.json`. Échantillon : séances 2022-2026 des 32 actions du groupe 11 (continu). Rendements nets du marché et des dividendes. Sauts détectés par le test de Lee et Mykland (2008) : 552 sauts.

  | Grandeur | Valeur mesurée | Utilisation dans la salle |
  |---|---|---|
  | Fréquence | 3,51 sauts par action et par an, soit 0,014 par séance | Processus de Poisson de taux λ = 0,014 × n par séance (n = actions en continu cotées à la séance) ; attente tirée par inversion, −ln(1 − u) / λ |
  | Taille | \|J\| médian 3,68 %, moyen 3,74 % ; 21 quantiles de 0,96 % à 6,58 % | \|J\| tiré par la fonction de répartition inverse, linéaire entre les quantiles mesurés ; D = e^{±\|J\|} − 1 |
  | Sens | 30,3 % des sauts sont des baisses | Baisse avec probabilité 0,303 |
  | Persistance | Part du saut restante : 103 % après 5 séances, 115 % après 20 (IC 95 % [99 % ; 133 %]), 130 % après 60 | Le déplacement est permanent : un saut BVMT ne se résorbe pas |

- **Pourquoi pas de retour.** À la BVMT, un saut ne se corrige pas : il se prolonge un peu. C'est cohérent avec des seuils de variation qui étalent la découverte du prix sur plusieurs séances. Sans l'ajustement des dividendes, on compterait 997 sauts. Sur ces 997, seuls 25 tombent un jour de détachement : la différence vient surtout du filtrage par le marché.
- **Fausses nouvelles.** Une information fausse déplace le cours comme un vrai saut. Son effet se résorbe ensuite linéairement sur un an, soit 250,6 séances (Kogan, Moskowitz et Niessner, « Social Media and Financial News Manipulation », Review of Finance, 2023). Sur une partie de quelques semaines, presque rien ne revient : le joueur qui a acheté sur la rumeur reste à un prix que les faits ne justifient pas.
- **Rythme.** Les chocs automatiques suivent ce processus, en temps de salle. Le meneur de jeu peut aussi déclencher un choc tout de suite ; même loi, à l'instant de la salle. Exemple : avec 41 actions en continu, λ = 0,57 par séance, donc un choc toutes les 1,7 séance en moyenne. À 20 min par séance, cela fait environ 35 min réelles.
- **Choix de conception (non mesurés).** Le texte des informations : 10 modèles, 5 haussiers et 5 baissiers, répartis en fausse nouvelle, rumeur non vérifiée et communiqué. Le modèle est tiré à chances égales dans le sens du choc. Le départ est tiré parmi les séances suivies d'au moins 63 autres, l'horizon des épisodes Archive. Un choc ne vise que les actions en continu, car la mesure ne porte que sur elles.
- **Reproductibilité.** Le choc n° k d'une salle est tiré avec la graine (sel de la salle, k), via `SplittableRandom` : la même salle rejoue les mêmes chocs. Une action listée deux fois au catalogue, par ticker et par ISIN, compte une seule fois, et ses deux lignes voient le même choc.
- **Contrôles.** `RoomShockTest` vérifie sur 20 000 tirages la part de baisses (0,303 ± 0,01), la médiane de \|J\| (3,68 % ± 0,1) et l'attente moyenne 1/(0,014 n). `BvmtReplayTest` vérifie que le choc est permanent, que la fausse nouvelle a perdu la moitié de son effet en six mois, et qu'un choc d'une séance antérieure déplace la référence et ses seuils.

### Meneur de jeu : crash et bilan des joueurs (`rooms/GameMasterCrash.java`)

Dans une salle qui rejoue des séances BVMT (Archive ou Arena), le meneur lance un crash, sur un titre, sur un secteur ou sur tout le marché. Il le vise sur toute la salle, sur quelques joueurs ou sur un seul. Le crash est un déplacement permanent dans le moteur, comme un choc de salle. Un crash visé n'existe que dans le marché des joueurs visés : les autres ne le voient ni dans leurs cours, ni dans le fil.

- **Mesure.** Script `market-data/calibration/crash-betas.py`, résultats dans `results/crash_betas.json`. Les bêtas sont dans `backend/.../resources/market/bvmt-betas.csv`. Échantillon : 85 actions rejouées, 1 214 séances de marché, 2022-2026, rendements nets des dividendes.
- **Crash de marché.** Modèle de marché à un facteur (Sharpe 1963) : une baisse de M du marché fait baisser l'action i de β_i·ln(1 − M) en log. β_i est le bêta de Scholes et Williams (1977) face à l'indice équipondéré du groupe 11. Ce bêta corrige le biais des titres peu échangés ; l'autocorrélation du marché vaut ρ = 0,31. Valeurs mesurées :
  - β médian : 0,68 sur le marché continu, 0,22 au fixing (groupe 12), environ 0 hors cote (groupe 13) ; les titres peu échangés réagissent peu ;
  - en comparaison, β médian OLS 0,41 et β de Dimson 0,52 ;
  - un β négatif, estimé sur un titre presque jamais échangé, compte comme 0 : aucune réaction mesurée.

  Les bêtas sont ensuite divisés par leur moyenne sur les 49 actions de l'indice, qui vaut β̄ = 0,734 (bêta négatif compté 0). Raison : le bêta du marché sur lui-même vaut 1 par définition. Sans cette division, un krach de marché de −5 % ne ferait baisser que de 3,7 % l'indice que lit le coupe-circuit. L'écart à 1 vient de l'estimation : indice sans l'action elle-même, titres peu échangés, séances manquantes. Exemple, marché −5 % : BIAT (β 0,99, soit 1,34 après division) −6,7 %, SFBT (β 0,53, soit 0,72) −3,6 %.
- **Ampleur.** Le meneur choisit un repère mesuré ou tape une valeur libre, bornée par la pire baisse mesurée :

  | Portée | Repères | Borne |
  |---|---|---|
  | Titre | saut médian 3,7 % ; plus grand saut 6,6 % ; baisse médiane d'une action 30,4 % (médiane des pires baisses des 85 actions) | 87,4 % (SERVICOM, 08/02/2022 → 19/12/2022) |
  | Secteur | pire séance de l'indice du secteur (ex. Banques 1,7 %, 21/05/2026) | pire baisse de l'indice du secteur (ex. Banques 13,4 %) ; voir plus bas |
  | Marché | pire séance 3,5 % (16/03/2020, COVID) ; seuils du coupe-circuit 3 % et 5 % (art. 3.7) ; pire baisse 2022-2026, 11,8 % (17/07 → 27/10/2026) | 14,5 % : krach COVID (20/02 → 23/03/2020) ; voir « Recalibrage 2018-2026 » |

  Des crashs plus forts demanderaient des données que le rejeu n'a pas (2008, 2011). Le coupe-circuit s'applique : voir la section suivante.
- **Baisse au-delà du seuil.** La référence d'une séance est la clôture de la veille, et une clôture ne sort pas de ses seuils statiques. Une baisse plus forte que le seuil est donc atteinte un seuil par séance, comme un titre bloqué à la baisse plusieurs jours de suite. Exemple vérifié en direct, BT −15 % : 5,20 → 4,91 → 4,62 → 4,475 DT, en 3 séances, puis le cours reste stable. Avant cette correction, la séance suivante prenait d'un coup tout le déplacement.
- **Bilan des joueurs.** Il couvre chaque crash et chaque choc d'information de la salle. Le meneur voit tous les joueurs ; un joueur ne voit que lui. Pour chacun :
  - l'exposition : positions juste avant, au cours d'avant ;
  - le coup du choc : exposition × déplacement ;
  - la réaction : vendu dans la baisse, acheté la baisse, acheté sur une fausse nouvelle, pas réagi…
  - l'effet de la réaction : ordres passés pendant la fenêtre, comparés au cours de fin de fenêtre.

  Fenêtre : la séance du choc, les séances que prend la baisse au-delà du seuil, puis une séance. Raison : un saut BVMT est acquis à 103 % une séance plus tard. Exemple en direct : 100 BT détenus au crash de −15 %, coup −78 DT.
- **Choix de conception.** Une valeur libre en dessous des bornes est un paramètre de scénario du meneur : le cahier des charges, §5, demande que l'administrateur gère les scénarios et les paramètres de simulation. Les étiquettes des réactions sont aussi des choix de présentation.
- **Contrôles.**
  - `GameMasterCrashTest` : β et déplacement, nombre de séances pour atteindre la baisse, bornes, bilan (exposition, coup, effet), fausse nouvelle, crash visé invisible des autres ; crash sectoriel (section suivante).
  - `BvmtReplayTest` : un crash de −30 % est atteint 6 % par séance.

### Crash sur un secteur (`rooms/GameMasterCrash.java`, `resources/market/bvmt-sectors.csv`)

Le meneur choisit un secteur et une baisse M de l'indice de ce secteur. Chaque action du secteur baisse selon sa sensibilité mesurée au secteur. Le reste du marché ne bouge pas.

- **Classification : source officielle.** Fichier `backend/.../resources/market/bvmt-sectors.csv`, sources citées en tête du fichier.
  - 75 actions : la liste officielle de la BVMT, « Liste & informations des sociétés cotées » (tunis-stockexchange.com/emetteurs), relevée le 22/12/2026. Le secteur vient de la liste, l'ISIN de l'action vient de la fiche de chaque émetteur, et le rapprochement avec nos actions se fait par ISIN. Les 75 sociétés cotées aujourd'hui y sont toutes. Les secteurs de la BVMT suivent la nomenclature ICB : c'est celle de ses indices sectoriels.
  - 7 actions qui ne sont plus cotées (AMS, ELECTROSTAR, GIF-FILTER, ADWYA, SOPAT, SERVICOM, CEREALIS) : ilboursa.com/marches/secteur/<valeur>, même nomenclature. L'étiquette n'est reprise que si elle désigne un secteur de la BVMT sans ambiguïté.
  - 3 actions sans secteur vérifiable : MIP (ilboursa lui donne l'étiquette d'une autre bourse) ; SITEX et la Société tunisienne du sucre, absentes des deux sources. Aucun crash sectoriel ne les touche.
  - Accord entre les deux sources : les 75 sociétés de la liste officielle sont aussi chez ilboursa. 65 y ont le même secteur, au libellé près (« Industries pharmaceutiques » est le sous-secteur ICB de « Santé »). 4 y portent l'étiquette d'une autre bourse (MPBS, NEW BODY LINE, OFFICE PLAST, SOTIPAPIER). 6 diffèrent vraiment. En cas de désaccord, la liste officielle l'emporte. Exemples : les cimenteries sont en « Bâtiment et matériaux » à la BVMT, en « Matières premières » chez ilboursa ; One Tech est en « Biens et services industriels » à la BVMT, en « Technologie » chez ilboursa.

  Résultat : 16 secteurs, 82 actions classées. Les plus grands sont les Banques (12), la Distribution (10), les Services financiers (10) et le Bâtiment et matériaux (9). Deux secteurs n'ont qu'une action : Pétrole et gaz (SOTRAPIL), Voyage et loisirs (Tunisair).
- **Mesure.** Script `market-data/calibration/sector-betas.py`, résultats dans `results/sector_betas.json` et `backend/.../resources/market/bvmt-sector-betas.csv`. Mêmes rendements que le crash de marché : 2022-2026, nets des dividendes, opérations sur titres exclues.
- **Propagation.** L'indice du secteur est la moyenne équipondérée des rendements de ses actions. Une baisse de M de cet indice fait baisser l'action i de son espérance conditionnelle, β_i^S·ln(1 − M) en log. β_i^S est la pente de ses rendements sur l'indice du secteur : c'est le modèle de marché de Sharpe (1963), avec le secteur à la place du marché. Le bêta est celui de Scholes et Williams (1977), pour la même raison que pour le marché.
  - L'indice du secteur **contient** l'action. C'est cet indice que fixe le meneur. Conséquence exacte : la moyenne des β d'un secteur vaut 1 (Σ cov(r_i, r_S) / N = var(r_S)), et l'indice baisse bien de M. Les termes décalés de Scholes et Williams ont pour moyenne ρ, donc la propriété tient aussi. Mesuré : Banques 0,9998, Bâtiment 1,0002, Chimie 1,0005, Distribution 0,9989. Les écarts plus grands (Santé 0,87, Biens et services industriels 1,32) viennent d'actions cotées sur une partie de la période seulement (ADWYA, AMS).
  - Mesuré sans l'action, comme pour le marché, le bêta moyen serait proche de 0 dans les secteurs peu liquides : leurs actions ne bougent presque pas ensemble au jour le jour. Le diviser par sa moyenne n'aurait plus de sens. C'est pourquoi le crash sectoriel garde l'action dans l'indice.
  - Comme pour le marché, un β négatif compte 0. Les β sont ensuite divisés par leur moyenne sur les actions du secteur cotées à la séance de la salle : l'indice du secteur baisse exactement de M, même si une action manque.
  - Une action seule dans son secteur est l'indice de ce secteur : β = 1.
- **Exemple vérifié en direct.** Banques −10 % : l'indice des 12 banques baisse de −10,00 %. Pertes par action : BTE (β 1,76) −17,0 %, STB −14,6 %, BNA −13,8 %, BH −12,1 %, ATB −11,0 %, Attijari −9,9 %, Amen −8,9 %, BIAT −8,8 %, UIB −8,0 %, BT −6,9 %, UBCI −6,9 %, Wifak (β 0,13) −1,3 %. La baisse est atteinte en 5 séances, un seuil statique par séance. L'indice de la salle a baissé de 0,83 % sur la séance, sans déclencher le coupe-circuit.
- **Ampleur.** Le meneur choisit un repère mesuré ou une valeur libre, bornée par la pire baisse mesurée de l'indice du secteur (sommet → creux, 2022-2026) :

  | Secteur | Actions | Pire séance | Pire baisse (borne) |
  |---|---|---|---|
  | Agroalimentaire et boissons | 6 | 2,6 % | 17,5 % |
  | Assurance | 7 | 2,2 % | 13,3 % |
  | Automobiles et équipementiers | 3 | 4,4 % | 42,8 % |
  | Banques | 12 | 1,7 % | 13,4 % |
  | Bâtiment et matériaux de construction | 9 | 2,1 % | 32,9 % |
  | Biens et services industriels | 4 | 3,0 % | 18,9 % |
  | Chimie | 3 | 3,3 % | 27,9 % |
  | Distribution | 10 | 2,1 % | 12,7 % |
  | Matières premières | 2 | 3,7 % | 20,5 % |
  | Pétrole et gaz | 1 | 5,8 % | 33,9 % |
  | Produits ménagers et de soin personnel | 6 | 2,7 % | 24,0 % |
  | Santé | 3 | 3,3 % | 31,9 % |
  | Services financiers | 10 | 1,7 % | 10,1 % |
  | Technologie | 2 | 4,3 % | 60,5 % |
  | Télécommunications | 3 | 4,4 % | 51,7 % |
  | Voyage et loisirs | 1 | 4,4 % | 53,3 % |

- **Hors du secteur.** Rien n'est déplacé. L'indice de la salle baisse mécaniquement du poids du secteur, et le coupe-circuit lit cet indice. Une contagion aux autres secteurs serait un second choc, que le meneur peut lancer lui-même (crash de marché).
- **Après-choc.** Chaque action du secteur suit la loi mesurée des sauts d'une action : variance propre + 0,187·J², demi-vie 1,1 séance. Les tirages sont communs au secteur (clé du crash) : le secteur reste agité ensemble, chaque action en proportion de son déplacement. On n'estime pas de GARCH par secteur : la plupart ont 2 à 10 actions peu échangées.
- **Choix de conception.** Le secteur vide de MIP, SITEX et STS (pas de source vérifiable). Le β = 1 d'une action seule dans son secteur, qui découle de la définition. Le choix du secteur et de la valeur sous la borne relève du meneur, comme pour les autres crashs.
- **Limites.** Les secteurs de 1 à 3 actions ont des bornes larges (Technologie 60,5 %), car leur indice est celui de quelques titres. La liste officielle est celle d'aujourd'hui : un changement de secteur antérieur à 2026 n'est pas suivi.
- **Contrôles.** `GameMasterCrashTest` :
  - secteur officiel de BIAT, SFBT et Tunisair ; 16 secteurs, 82 actions classées ;
  - l'indice du secteur baisse exactement de M, aussi avec une partie des actions seulement ; BTE baisse plus que Wifak ; une action seule baisse de M ;
  - bornes par secteur ; secteur inconnu refusé ;
  - après-choc commun aux actions du secteur.

### Ordres massifs de joueurs fictifs (`rooms/MassiveOrder.java`)

Le meneur fait entrer un joueur fictif qui achète ou vend en masse un titre du marché continu. Il choisit le sens et la taille R, en multiples du volume moyen V des 21 séances précédentes : c'est le V qu'utilise déjà l'impact du moteur.

- **Mécanisme : celui des ordres des joueurs.** L'ordre passe dans le même carnet latent. Acheter Q = R·V titres déplace le prix marginal de κ√Q = Y·σ·√R, avec Y = 1 (loi en racine carrée, Tóth et al. 2011). Les seuils s'appliquent : réservation de 10 min au-delà de ± 2 %, arrêt au seuil statique. L'empreinte décroît comme celle d'une transaction (Bucci et al. 2019) : 2/3 à la clôture, 1/3 après 50 séances. Aucun nouveau paramètre.
- **Mesure.** Script `market-data/calibration/massive-orders.py`, résultats dans `results/massive_orders.json`. Échantillon : 49 actions du marché continu, 56 478 séances, 2022-2026. On note R = volume / volume moyen des 21 séances précédentes, et N la même mesure pour le nombre de transactions.
  - **Le volume qui traverse le carnet suit la racine carrée.** Ce sont les séances où les transactions montent au moins moitié moins que le volume (N ≥ R/2). La médiane de |r|/σ vaut 0,51 à 0,56 × √R, de R = 1,2 à R = 12,6, et la pente en log est de 0,495 sur les tranches d'au moins 100 séances. C'est l'exposant de la loi qu'applique le moteur. C'est un recoupement de la forme, pas une mesure de Y : le volume d'une séance mêle achats et ventes, et les nouvelles font à la fois le volume et le prix.

    | R (tranche) | Séances | Médiane de \|r\|/σ | ÷ √R |
    |---|---|---|---|
    | 1 à 1,5 | 5 071 | 0,57 | 0,52 |
    | 2 à 3 | 2 594 | 0,82 | 0,53 |
    | 3 à 5 | 1 653 | 1,07 | 0,56 |
    | 5 à 10 | 756 | 1,39 | 0,55 |
    | 10 à 20 | 128 | 1,81 | 0,51 |

  - **Les blocs ne déplacent pas le prix.** Ce sont les séances où le volume arrive en quelques grosses transactions (N < R/4) : 35 % des séances à R ≥ 5. Leur |r|/σ reste entre 0,25 et 0,55, quelle que soit la taille : ce sont des blocs négociés au prix convenu. L'ordre massif du meneur est donc un ordre qui traverse le carnet.
  - **Tailles.** R atteint 2,6 une séance sur 10 et 4,5 une séance sur 20. Parmi les séances à R ≥ 5 passées par le carnet, la médiane vaut 6,8 et le 90e centile 12,9. Ce sont les quatre repères proposés au meneur. **Borne : R = 20**, le haut de la dernière tranche qui compte au moins 100 séances passées par le carnet : au-delà, la loi n'est pas vérifiée sur nos données.
- **Exemple vérifié en direct.** Achat de BIAT ×6,8 : V = 4 892 titres, donc 33 265 titres. σ = 1,25 % donne un impact de σ√R = 3,26 %, et 3,25 % sont appliqués. Le titre est réservé (au-delà de ± 2 %). Deux achats successifs portent BIAT à +5,92 %, sous le seuil statique de 6 %. Le bilan des joueurs compte l'ordre comme un mouvement « ORDER », avec la même fenêtre qu'un choc d'information.
- **Déclenchement : le meneur seulement.** Les séances à fort volume tombent souvent les jours de nouvelles, que les salles tirent déjà (`RoomShock`, 0,014 par action et par séance). Tirer en plus des ordres massifs au hasard (0,016 par action et par séance à R ≥ 5) compterait deux fois les mêmes séances.
- **Ce que voit chaque joueur.** Cela dépend de son niveau déclaré (`users.experience_level`, réglage pédagogique du profil) :

  | Niveau | Message | Sens | Taille et loi |
  |---|---|---|---|
  | Avancé | « Volume inhabituel sur BIAT » : R fois le volume moyen, comme sur un écran de la BVMT | non : le prix le montre | non |
  | Intermédiaire | « Gros ordre à l'achat sur BIAT » | oui | R et le mouvement du cours, sans le nombre de titres |
  | Débutant | « Un gros acheteur fictif entre sur BIAT » : nombre de titres et σ × √R | oui | oui |

  Le meneur et le bilan voient tout. Le filtrage se fait côté serveur, sur les trois canaux : la lecture périodique, le flux en direct et l'état de la salle. Un joueur avancé ne peut donc pas lire le sens dans les données reçues. Au passage, le flux en direct n'envoie plus à tous les joueurs un crash visé sur quelques-uns. Avant, c'était l'écran qui le masquait.
- **Choix de conception.**
  - L'ordre est exécuté d'un bloc à l'instant de la salle. Selon la loi en racine carrée, le pic d'impact ne dépend presque pas de la durée d'exécution (Tóth et al. 2011) ; un ordre étalé ne changerait que le chemin.
  - Pas d'après-choc : c'est une transaction, pas une nouvelle, et sa relaxation mesurée est la décroissance de Bucci.
  - Le seuil « carnet » N ≥ R/2 et le seuil « bloc » N < R/4 sont des séparations de lecture. Les résultats sont nets des deux côtés.
  - Les textes par niveau sont des choix pédagogiques.
- **Contrôles.** `MassiveOrderTest` :
  - un ordre de R × V déplace de σ√R, en hausse pour un achat, en baisse pour une vente ; quatre fois la taille donne deux fois le mouvement ;
  - repères et borne ;
  - ce que voit chaque niveau (avancé : ni sens, ni taille, ni mouvement chiffré ; intermédiaire : le sens ; débutant : tout) ; un ordre visé n'est pas vu des autres joueurs ;
  - empreinte d'une transaction sans après-choc, 2/3 à la clôture ;
  - niveau inconnu lu comme débutant.

### Coupe-circuit dans les salles (`rooms/CircuitBreaker.java`)

- **Règle.** Règlement de parquet de la BVMT, art. 3.7 :
  - quand l'indice phare franchit −3 %, la cotation est suspendue une heure ; seules les annulations d'ordres sont acceptées, et les valeurs réservées au moment de la suspension rouvrent 5 minutes après la reprise ;
  - quand l'indice franchit −5 %, la séance est suspendue jusqu'à sa fin, et la clôture est le dernier cours coté.
- **Indice.** Le TUNINDEX n'est pas en base. On prend l'indice de toute la calibration : la moyenne équipondérée des log-rendements des actions cotées en continu (groupe 11) depuis leur cours de référence, c'est-à-dire la clôture de la veille telle que la salle l'a laissée. Une séance compte à partir de 20 actions cotées, comme dans la mesure. C'est aussi l'indice sur lequel les bêtas du crash sont mesurés : un krach de marché de −M le fait baisser de M.
- **Déclenchement.** L'indice est lu à chaque période de 5 minutes. La suspension commence à la période où il franchit un palier : niveau 1 une fois par séance, niveau 2 jusqu'à la fin de la séance. L'heure de suspension suit la même convention que la réservation de 10 minutes : des minutes de la séance de jeu.
- **Moteur** (`BvmtReplay`).
  - Pendant une suspension, le cours reste celui de la période où elle a commencé. La phase est `SUSPENDED` : tout ordre est refusé (`MARKET_SUSPENDED`) et aucun ordre du carnet ne s'exécute.
  - La reprise se fait par un fixing.
  - Après un niveau 2, la clôture de la séance est ce dernier cours. Il devient le cours de référence de la séance suivante.
- **Quand il est calculé.** Les suspensions sont calculées à chaque crash du meneur, sur toutes les séances que prend la baisse. Les suspensions déjà commencées sont gardées ; celles qui n'ont pas encore commencé sont recalculées avec le nouveau crash.
  - Un joueur visé par un crash a son propre marché, donc ses propres suspensions.
  - Un choc d'information Arena ne déplace qu'une action, au plus de 6,6 %, soit 0,13 % de l'indice : il ne peut pas déclencher le coupe-circuit, et il n'est pas relu.
  - Le rejeu seul non plus : la pire séance de l'indice dans la boucle 2022-2026 est −1,9 %.
  - **Pas avant 2021.** Le coupe-circuit est arrivé avec la nouvelle plateforme de la BVMT (communiqué du CMF du 25/03/2021). Une séance rejouée d'avant cette date n'en a pas (`CircuitBreaker.IN_FORCE_FROM`) : dans la salle COVID 2020, la séance du 16/03/2020 (−3,5 %) ne suspend pas la cotation, comme en réalité. Test `CircuitBreakerTest.noCircuitBreakerBeforeTheTwentyTwentyOnePlatform`.
- **Vérifié en direct** (salle Arena, séance du 30/03/2023).
  - Krach de marché de −5 % : l'indice fait −4,36 %, niveau 1, une heure.
    - Visé sur l'indice, le krach fait bien −5,0 %. Mais 15 actions à fort bêta s'arrêtent à leur seuil statique de −6 % et finissent leur baisse à la séance suivante, ce qui ramène l'indice à −4,5 %. S'y ajoutent le mouvement réel de la séance et le pas de cotation.
  - Second krach de −5 % : −5,42 %, niveau 2.
    - Un ordre est alors refusé avec le motif du règlement. BIAT reste à 74,35 DT jusqu'à la clôture.
    - La séance suivante a 74,35 DT pour référence, au lieu de la clôture rejouée.
    - La suite de la baisse redéclenche le niveau 1 dès l'ouverture (−3,22 %).
- **Écran.** Au-dessus du fil d'info :
  - l'indice de la salle depuis la clôture de la veille ;
  - un bandeau pendant une suspension, avec le niveau, l'heure, la reprise et la règle.

  La variation de chaque action est celle du marché de la salle, depuis sa référence.
- **Limites, à dire au jury.**
  - L'indice équipondéré n'est pas le TUNINDEX, qui est pondéré par la capitalisation flottante.
  - La suspension s'applique à tout le marché de la salle, y compris aux valeurs cotées au fixing.
- **Contrôles.**
  - `CircuitBreakerTest` : rien sans choc ; −4 % donne le niveau 1 (une heure, cours figé, reprise par fixing, valeur réservée 5 minutes plus tard) ; −6 % donne le niveau 2 (clôture et référence suivante au dernier cours).
  - `EngineBvmtRulesTest` : aucun ordre pendant une suspension.

### Après-choc : la volatilité qui monte puis décroît (`rooms/AfterShock.java`)

- **Phénomène.** Après un choc, le cours bouge plus que d'habitude pendant quelques séances, de moins en moins : c'est le regroupement de la volatilité (Mandelbrot 1963, Engle 1982). Il est mesuré sur nos données, avec une loi pour chaque sorte de choc.
- **Choc propre à une action** (nouvelle Arena, crash du meneur sur un titre). Script `market-data/calibration/jump-aftermath.py`, clé `volatility_after`. Mesure sur les 552 sauts des actions du groupe 11 en 2022-2026, rendements anormaux (rendement moins celui du marché) :

  | Séance après le saut | 1 | 2 | 3 | 4 | 5 |
  |---|---|---|---|---|---|
  | Variance propre / variance habituelle | 3,0 | 2,2 | 1,6 | 1,3 | 1,3 |

  - Ajustement : excès de variance = c·J²·φ^(k−1), avec c = 0,187 (IC 95 % : 0,152 à 0,226) et φ = 0,526 (IC 95 % : 0,371 à 0,629), soit une demi-vie de 1,1 séance. Les intervalles viennent d'un bootstrap par titre.
  - Pas de différence mesurée entre baisses et hausses : c = 0,23 et 0,17, φ = 0,47 et 0,55.
- **Krach de marché.** On reprend le GJR-GARCH(1,1)-t déjà mesuré sur l'indice (étape 8 de `calibrate.py`, 2018-2023, COVID compris) : α = 0,083, γ = 0,118, β = 0,598, ν = 7,1.
  - Après une baisse ε, la variance de l'indice monte de (α + γ)·ε², puis est multipliée à chaque séance par α + γ/2 + β = 0,739, soit une demi-vie de 2,3 séances.
  - Exemple, krach de −5 % : 2,1 % d'écart-type en plus le lendemain, contre 2,06 % sur la trajectoire de la calibration.
  - Chaque action suit le marché selon son β/β̄, comme dans le crash.
  - Les deux lois concordent : c = 0,187 pour une action, α + γ = 0,166 pour l'indice.
- **Mise en œuvre.**
  - Une baisse plus grande que le seuil statique se fait un seuil par séance ; chaque pas compte comme un saut.
  - Les mouvements en plus sont permanents, comme tout changement de prix.
  - Ils sont tirés avec la graine du choc (Student-t de ν = 7,1, la seule queue mesurée), un par séance, qui se construit le long d'un pont brownien sur les 288 périodes de la séance et est acquis à la clôture. (Une première version posait quatre sauts par séance, toutes les 6 heures ; la validation sur 100 parties les a fait voir dans les cours de 5 minutes : section 5.)
  - Ils durent jusqu'à ce que l'excès tombe sous 1 % de sa première valeur : 8 séances pour une action, 15 à 17 pour le marché.
  - Ils ne sont pas stockés : ils se recalculent de façon identique depuis le choc, pour chaque joueur (un crash visé n'agite que le marché des joueurs visés).
  - Le coupe-circuit lit aussi ces séances : une réplique peut arrêter le marché de nouveau.
- **Hamilton.** Le modèle à deux régimes de l'indice (σ de crise = 3,6 × σ calme, crise de 4,2 séances en moyenne) décrit la même volatilité d'après-krach. Il ne dépend pas de la taille de la baisse, et l'ajouter au GJR compterait deux fois le même phénomène. Il sert de recoupement : quelques séances dans les deux cas. Le GJR est retenu parce qu'il a le plus petit AIC des modèles de variance de l'étape 8 (884,6), et qu'il passe le test de Ljung-Box sur z² (p = 0,36).
- **Vérifié en direct** (salle Arena, après les deux krachs du 30/03/2023). Avant le krach, TJARI faisait entre −0,5 % et +1,5 % par séance. Après, une fois la baisse terminée : +1,7 %, −5,0 %, +5,8 %, +3,1 %, +2,3 %, puis le calme revient.
- **Limites.**
  - Les mouvements en plus ne réservent pas le titre au-delà de ± 2 % : le chemin intrajournalier du rejeu ne le fait pas non plus.
  - Un choc Arena ancien, enregistré avant ce changement, prend le seuil de 6 % par défaut.
- **Contrôles.** `AfterShockTest` :
  - pas d'un seuil par séance ;
  - loi de l'action (0,187·J², puis × 0,526) ;
  - GJR de l'indice (2,1 % le lendemain d'un krach de −5 %, demi-vie 2,1) ;
  - tirages de variance 1 et reproductibles ;
  - tirage commun du marché à l'échelle du β ;
  - choc enregistré suivi de son après-choc.

### Salles Forecast : un phénomène mesuré visé sur le point faible (`rooms/ForecastScenarioBuilder.java`)

- **Avant.** Le scénario (« jour 3 : −2 % ») ne servait qu'à une courbe dessinée dans le navigateur, partant de 100. Les ordres passaient sur les titres fictifs : ce que le joueur voyait n'était pas ce qu'il traitait.
- **Maintenant.** Forecast tourne sur le même moteur qu'Arena et le bureau :
  - les vraies séances BVMT sont rejouées (seuils, réservation, fixing, carnet latent) ;
  - le flux de nouvelles est celui d'Arena, mesuré (fausses nouvelles comprises) : c'est le bruit à ne pas sur-trader ;
  - le phénomène du scénario est appliqué aux cours par le moteur ;
  - le graphique et les ordres lisent le même prix.
- **Le phénomène, selon la compétence la plus faible du joueur.**

  | Scénario | Compétence visée | Phénomène | D'où vient sa taille |
  |---|---|---|---|
  | Chute corrélée du marché | Gestion du risque, diversification | Krach de marché : chaque action baisse de β/β̄ × M ; coupe-circuit et après-choc GJR | M tiré parmi les 11 baisses mesurées de l'indice (au moins 4 % en 40 séances, 2018-2026, les deux du COVID comprises) : 4,0 à 9,0 % |
  | Piège du rebond | Raisonnement stratégique | Un titre décroche sur un avertissement confirmé, puis l'après-choc le fait rebondir | Loi mesurée des 552 sauts BVMT, à la baisse. Un saut ne se résorbe pas : 103 % encore là après 5 séances |
  | Rumeur puis démenti | Compréhension du marché | Fausse nouvelle sur un titre, démentie une séance plus tard | Loi mesurée des sauts (taille, sens). L'effet d'une fausse nouvelle s'efface en un an environ (Kogan, Moskowitz et Niessner 2023) |
  | Exécution sur un titre peu liquide | Exécution | Mandat client : acheter V actions d'un titre coté au fixing | V = volume moyen d'une séance (21 séances). L'acheter d'un coup déplace le prix marginal de κ√V = Y·σ, un écart-type quotidien |
  | Marché calme | Les autres | Aucun : le risque est de sur-trader par ennui | Séances que le modèle de Hamilton place toutes en régime calme |

- **Le régime de Hamilton, séance par séance.** Le modèle à deux régimes est estimé sur l'échantillon de calibration. Il est ensuite filtré et lissé sur toutes les séances de l'indice (`calibrate.py`, étape 9, `backend/.../market/bvmt-regimes.csv`).
  - Turbulent : 0 % des séances en 2022, 2 à 6 % en 2023-2025, 67 % en 2026 (la baisse de juillet).
- **Durée.** La partie dure jusqu'à la fin du phénomène, avec le même seuil que l'après-choc (excès de variance sous 1 %).
  - Krach : 18 à 22 séances. Saut sur un titre : 11 à 15.
  - La salle choisit sa cadence (10, 20 ou 60 min par séance) et l'hôte peut passer à la séance suivante.
- **Conception (choix pédagogiques, pas des mesures).**
  - Le scénario vise la compétence la plus faible 55 % du temps, une autre sinon. C'est l'anti-adaptation : on ne peut pas prévoir le scénario.
  - Le phénomène arrive entre la 2e et la 5e séance (la première semaine BVMT), à un instant tiré dans la séance.
  - Le démenti arrive une séance après la rumeur. Le mandat est à exécuter en 5 séances. Le marché calme dure 10 séances.
  - Le type de scénario est retiré : « Stress de taux » tant que les obligations ne sont pas négociables dans les salles.
  - Il est aussi remplacé : « Fausse rupture de tendance », un motif technique sans mesure possible, devient le mandat d'exécution.
- **Pas de triche sur l'avenir.** Les événements du scénario apparaissent à leur instant sur l'horloge de la salle. Le phénomène, son type et sa taille restent sur le serveur jusqu'à la fin de la partie.
- **Reproductibilité.** Le sel de la partie fixe tout : la date rejouée, le phénomène, sa séance, sa taille et le titre visé.
- **Vérifié en direct.**
  - Chute corrélée de −4,8 % à partir du 31/08/2023 : le krach arrive en fin de 4e séance.
    - Le coupe-circuit suspend la cotation une heure, à −4,22 % pour l'indice.
    - BIAT, au β élevé, perd 6,6 %, et un ordre d'achat est évalué à 79,124 DT, le prix de la salle.
    - Le panneau montre « Séance 5 / 20 » et l'événement de la séance 4.
  - Rumeur puis démenti : ATB fait +5,58 % sur une fausse nouvelle (effacement sur un an) ; le démenti apparaît à la séance suivante.
  - Mandat : 1 061 actions TUNIS RE, coté au fixing sur la séance du 25/10/2024.
- **Limites.**
  - Le krach concentre en une séance une baisse que l'indice a faite en 28 à 39 séances. C'est un exercice de résistance, comme le crash du meneur. La taille est mesurée, la vitesse est celle des seuils BVMT.
  - Le bilan reste une auto-évaluation du joueur. Le bilan calculé sur ses ordres (onglet « Bilan ») couvre le krach, pas encore les autres phénomènes.
- **Contrôles.** `ForecastScenarioBuilderTest` :
  - reproductibilité ;
  - taux de 55 % ;
  - chaque phénomène tiré dans sa loi mesurée, avec sa durée ;
  - datation sur l'horloge, y compris après un saut de séance ;
  - rien de visible avant son instant ;
  - régime de Hamilton lu pour une séance calme (2022) et une séance turbulente (2026).

### Recalibrage 2018-2026 et histoire rejouée (23/12/2026)

**Ce qui manquait.** Les actions de 2020 et 2021 n'étaient pas en base, et les séances 2018-2019 n'étaient pas reliées aux actions d'aujourd'hui. Le krach COVID n'était donc ni mesuré ni rejouable.

- **Import des actions 2020-2021** (`market-data/cmf/ingest-cmf-2020-2021.mjs`).
  - Les fichiers CMF fournis contenaient bien ces actions. L'ancien import, écrit pour la mise en page de 2018-2019, ne les lisait pas : nouvel en-tête (`SEANCE GROUPE CODE VALEUR …`), point décimal, année sur 4 chiffres, ISIN dès 2021, lignes en double. Il n'en avait retenu que des obligations.
  - Sauvegarde préalable du schéma `market` (`backups/pif_market_20261223_113420_avant_import_2020_2021.dump`).
  - Ajout seul : 12 997 séances en 2020 (72 actions) et 20 095 en 2021 (84 actions), 2 instruments. Correction, avec accord explicite, de 386 lignes SPDIT déjà en base et mal lues par l'ancien import (plus haut, volume et nombre de transactions décalés). Une simulation relancée ensuite ne trouve plus aucune différence entre la base et les fichiers.
- **Anciens codes reliés aux ISIN, sans écrire en base.** Jusqu'en 2021, une action est cotée sous son code BVMT à 6 chiffres. Son ISIN se calcule : TN000 + code + chiffre de contrôle ISO 6166 (BIAT 180045 → TN0001800457). Le rejeu fait ce rapprochement au chargement (`BvmtReplay.isinOf`, testé sur BIAT, SFBT, MONOPRIX, SPDIT).
- **Histoire rejouée avant la boucle** (`BvmtReplay`).
  - La boucle 2022-2026 du bureau, d'Arena et de Forecast est inchangée : un jour de jeu ≥ 0 rejoue la même séance qu'avant. Test : mêmes cours à chaque période sur deux boucles, avec ou sans histoire. Seul le jour 0 (01/01/2026, passé) diffère, car sa référence est maintenant la vraie clôture de la veille.
  - Les 994 séances de 2018-2021 sont des jours de jeu négatifs, rejoués une fois, sans boucle. Seule une salle Archive y accède, par la date de son épisode.
  - La fourchette de chaque titre reste mesurée sur la boucle. Seule la profondeur des 21 premières séances de 2022 change : sa fenêtre lit fin 2021 au lieu de fin 2026.
- **Pourquoi les salles restent sur 2022-2026.** Les dividendes 2018-2021 ne sont pas en base : la source S&P n'est lisible qu'avec un compte, et ilboursa ne donne que les cinq derniers exercices. Dans l'histoire, un détachement apparaît donc comme une baisse du cours, sans versement au porteur. Décision : Arena, Forecast et le bureau jouent 2022-2026, où les dividendes sont complets. L'histoire sert au calibrage du marché et à l'épisode Archive COVID 2020. Ses dates (février-avril 2020) précèdent la saison des détachements, et en 2020 la note de la BCT 2020-17 du 01/04/2020 a demandé aux banques de ne pas distribuer de dividendes au titre de 2019.
- **Régime COVID de la BVMT** (`BvmtReplay.COVID_REGIME_FROM / UNTIL`).
  - L'avis de la BVMT du 18/03/2020 ramène les seuils statiques à 3 % pour toutes les actions (tableau « Seuils statiques (maximum de la séance) ») et raccourcit la séance (clôture à 12 h 10).
  - Les règles habituelles reviennent le lundi 08/06/2020 (avis du 04/06/2020).
  - Contrôle dans les cours : à partir du 18/03, 9 à 15 actions par séance s'arrêtent pile à ± 3 %, et 1 ou 2 au plus vont au-delà (détachements ou opérations sur titres). À partir du 08/06, des mouvements au-delà de 3 % reviennent à chaque séance.
  - Le rejeu applique ces seuils de 3 %, et le calibrage traite un mouvement au-delà comme un événement. Vérifié en direct : le 23/03/2020, seuils de BIAT 47,04 / 49,94 pour une référence de 48,5 ; un krach de marché de −10 % du meneur s'étale sur 9 séances pour les titres les plus sensibles.
  - Le coupe-circuit n'existait pas encore (communiqué du CMF du 25/03/2021) : il n'est pas appliqué avant cette date.
- **Recalibrage du marché sur 2018-2023 (COVID compris), validation 2024-2026** (`calibrate.py`).

  | Grandeur | Avant (2018-2019 + 2022-2023) | Après (2018-2023) |
  |---|---|---|
  | GJR-GARCH(1,1)-t : α, γ, β, ν | 0,031 ; 0,135 ; 0,624 ; 7,7 | 0,083 ; 0,118 ; 0,598 ; 7,1 |
  | Persistance, demi-vie | 0,722 ; 2,1 séances | 0,739 ; 2,3 séances |
  | Hamilton : σ crise / σ calme, durée d'une crise, part du temps | 2,0 ; 5,5 séances ; 13 % | 3,6 ; 4,2 séances ; 3,8 % |
  | Kurtosis de l'indice | 5,8 | 20,7 |
  | Baisses de l'indice (≥ 4 % en 40 séances) | 9, de 4,0 à 8,6 % | 11, dont COVID −9,0 % (18/02 → 13/03/2020) et −5,1 % (16/03 → 30/04/2020) |

  Constantes reportées dans le code : `AfterShock` (α, γ, β, ν), `ForecastScenarioBuilder.MARKET_FALLS` (11 baisses), `bvmt-regimes.csv` (Hamilton par séance, écrit par le script). Le test Forecast (calme le 01/06/2022, turbulent le 28/07/2026) reste vrai.
- **Mesures par action : sur 2022-2026, par choix.** La loi des sauts (`jump-aftermath.py`), les bêtas (`crash-betas.py`, `sector-betas.py`) et les ordres massifs restent mesurés sur les séances rejouées en jeu. Sans les dividendes 2018-2021, chaque détachement (3 à 7 % en une séance) passerait pour un saut à la baisse.
- **Repères du crash de marché sur l'indice 2018-2026** (`crash-betas.py`).
  - Pire séance : −3,5 % le 16/03/2020.
  - Pire baisse, et donc borne du krach de marché : **−14,5 % du 20/02 au 23/03/2020**. Sur 2018-2021, les baisses sont mesurées d'octobre à avril, hors de la saison de détachement (mai à septembre, 91 % des détachements mesurés en 2022-2026). Sinon, une baisse longue additionne des détachements absents de la base : la règle « tout l'échantillon » donnait −24,0 % sur 20 mois (08/2018 → 04/2020). Pendant le régime COVID, un mouvement au-delà de 3 % est un événement, exclu.
  - La pire baisse de 2022-2026 (−11,8 %) reste un repère. Les bêtas sont inchangés au chiffre près (β̄ = 0,734).
- **Épisode Archive COVID 2020** (`CrisisTimelineCatalog`, `measure-episodes.py --history`). La règle est celle des autres épisodes : cinq séances avant le pic, jusqu'au retour au pic, au plus 63 séances après le creux. La baisse est mesurée d'octobre à avril.
  - Fenêtre du 13/02 au 24/06/2020 ; pic le 20/02, creux le 23/03 (−14,5 % en 21 séances) ; pire séance le 16/03 (−3,5 %) ; −9 % du 13 au 17 mars.
  - Fin de fenêtre : +8,9 % depuis le creux, −7,0 % sous le pic ; retour au pic le 21/05/2021.
  - Faits datés, avec leurs sources : premier cas en Tunisie (02/03), pandémie déclarée par l'OMS (11/03), seuils de la BVMT à 3 % (18/03), confinement général (22/03), retour aux règles habituelles (08/06).
  - Vérifié en direct : la salle s'ouvre le 13/02/2020 sur un jour de jeu négatif, 75 actions cotées, libellé « séance rejouée (épisode historique) ».
- **TUNINDEX officiel : non importé, par décision.** Il n'est pas dans les fichiers CMF, le site de la BVMT ne donne que 2025-2026, et la seule source complète (Sikafinance) est non officielle et en fichiers mensuels. On garde l'indice équipondéré du groupe 11, celui de toute la calibration et du coupe-circuit. Recoupement avec les variations publiées du TUNINDEX : mars 2020, −10,9 % contre −9,6 % ; février 2020, +1,7 % contre +1,3 %.
- **Contrôles.**
  - `BvmtReplayTest` : `anOldBvmtCodeIsJoinedToItsIsin`, `theHistoryIsReplayedBeforeTheLoopWithoutChangingIt`.
  - `CrisisTimelineCatalogTest.theCovidCrashIsReplayedFromTheHistory`.
  - `CircuitBreakerTest.noCircuitBreakerBeforeTheTwentyTwentyOnePlatform`.
  - Valeurs de `AfterShockTest` et de `GameMasterCrashTest` mises à jour.
  - Suite complète au vert.

### Options sur SPY : modèle décidé en council, mesuré, codé

Décision du 23/12/2026 (council de cinq avis, relecture croisée, synthèse), mesures faites le même jour, puis code
(migration V11, paquet `com.pif.api.options`, écran `/options`).

- **Modèle.** Options européennes sur SPY, réglées en espèces, pricées par Black-Scholes avec dividende q
  (Conception : c'est le contrat des options SPX). BS-q est alors exact, pas une approximation. Le binomial CRR sert
  seulement à chiffrer ce que coûte l'hypothèse européenne.
- **Périmètre.** SPY seul, dans le rejeu seulement. Pas d'actions du Dow : il n'existe aucune volatilité implicite
  historique pour elles, et « bêta × VIX » serait inventé. Pas de 0DTE : son prix dépendrait du chemin intrajournalier
  synthétique, et SPY n'avait pas d'échéance quotidienne en 2018. La salle Direct n'exécute jamais d'options : le flux
  Alpaca est « indicatif », pas exécutable.
- **Fait du code qui compte.** Les barres sont non ajustées et SPY n'a pas eu de division : les strikes réels collent au
  prix rejoué, et la baisse au détachement du dividende est réelle, d'où q. Le gap de nuit rejoué est le vrai.

| Paramètre | Choix | Statut | Source |
|---|---|---|---|
| Sous-jacent | SPY seul | Conception | Pas de volatilité implicite historique pour les actions |
| Style, règlement | Européen, en espèces | Conception | Contrat des options SPX |
| Prix de règlement | Clôture historique, sans l'impact du joueur | Conception | Empêche de pousser la clôture par κ |
| Multiplicateur | 100 | Imposé | Contrat standard OCC |
| Échéances | 3e vendredi ; jour ouvré précédent si férié (19/04/2019, 15/04/2022, Vendredi saint) | Imposé | Calendrier réel |
| Strikes | Grille réelle de 1 $, montrée de 5 en 5, ±10 % autour du cours | Conception | Sous-ensemble de la grille réelle |
| σ | 0,838 × VIX de la veille, interpolé en variance entre VIX9D (9 j), VIX (30 j) et VIX3M (93 j) | Mesuré | Cboe ; ratio mesuré ci-dessous |
| Smile | Plat | Conception | Le skew de 2024 ne se transpose pas à 2020 |
| r | T-bill 3 mois (DTB3) de la veille : taux d'escompte → rendement équivalent → taux continu | Mesuré | FRED |
| q | −ln(1 − dividendes des 12 mois / cours), à la veille | Mesuré | 40 dividendes de SPY en base |
| T | Jours calendaires / 365, fraction intrajournalière en périodes | Conception | Même base que le VIX |
| Demi-fourchette | Par prix de l'option (table ci-dessous), ramenée à l'échelle du cours rejoué ; jamais moins d'un demi-cent | Mesuré (table) ; Conception (mise à l'échelle) | Flux Alpaca, 1 672 contrats le 23/12/2026 |
| Grille de cotation | 0,01 $ | Imposé | SPY est au programme des cotations au cent |
| Commission | 0,65 $ par contrat | Imposé | Barème public de Charles Schwab, Fidelity et Interactive Brokers |
| Taxe SEC | Sur la prime d'une vente, au taux de la séance rejouée | Imposé | Section 31, comme pour les actions |
| Impact sur le sous-jacent | Nul | Conception | Le joueur est négligeable face au marché des options SPY |
| Vente | Call couvert (100 actions SPY bloquées par contrat), put garanti en cash (K × 100 réservés) | Conception | Niveaux d'autorisation des courtiers ; définition Cboe du put garanti |
| Règlement d'un call couvert sans cash | Les actions bloquées nécessaires sont vendues au cours de clôture | Imposé | Compte au comptant : le courtier vend pour couvrir le débit (Regulation T, 12 CFR 220.8) |
| Ouverture | Trois prochaines échéances mensuelles, strikes ±10 % ; la fermeture d'une position reste toujours possible | Conception | Sous-ensemble de la cote réelle |
| Lieu | Bureau, compte en dollars ; ni salles ni salle Direct | Conception | Le rejeu américain n'existe que sur l'horloge du bureau |
| Pauses | Pas de cotation pendant les pauses LULD et les coupe-circuits | Imposé | Règles NYSE / SEC |

- **Règles anti-exploit.**
  - σ, r et q sont lus à la veille : le VIX de clôture n'est connu qu'à 16 h 15.
  - Le règlement et la valorisation ignorent l'impact du joueur.
  - L'écart entre le VIX et la volatilité rejouée est la vraie prime de variance : il est mesuré et affiché, et aucun
    classement ne récompense spécialement la vente de volatilité.
  - Les options restent sur le bureau, hors des salles et donc hors de tout classement : le joueur qui connaît
    l'histoire ne prend l'avantage sur personne. Le plafond de prime prévu par le council devient sans objet ; il
    reviendra si les options entrent un jour dans une salle classée.
- **Mesures faites le 23/12/2026** (scripts dans `market-data/us/options/`, entrées chargées dans `pif.market`).
  1. **Volatilité implicite contre VIX** (`measure_iv.py`, 137 mercredis de février 2024 à décembre 2026). Chaque
     mercredi, on prend l'échéance mensuelle la plus proche de 30 jours et le strike le plus proche du cours. On tire
     la volatilité implicite des clôtures du call et du put (barres historiques Alpaca), puis on fait la moyenne. Le
     rapport à la courbe Cboe interpolée à la même échéance vaut **0,838** en médiane (p10 0,791, p90 0,884,
     écart-type 0,040). Il est stable dans le temps (2024 : 0,839, 2025 : 0,837, 2026 : 0,834) et selon le niveau du
     VIX (moins de 15 : 0,839, 15 à 20 : 0,834, 20 à 30 : 0,841). Ce rapport inférieur à 1 est attendu : le VIX est
     une variance qui intègre les ailes du smile. Résultat : avec 0,838 × VIX de la veille, l'erreur sur la
     volatilité du jour vaut 0,65 point en médiane, contre 3,0 points avec le VIX brut. **Limite :** 2 points
     seulement avec un VIX au-dessus de 30. Le rapport est appliqué à 2020 sans y avoir été vérifié.
  2. **Fourchettes** (`measure_spread.py`). Photo du 23/12/2026 : 3 672 contrats, strikes à ±10 %, échéances jusqu'à
     100 jours. Demi-fourchette médiane à la monnaie : 0,50 % du prix entre 22 et 45 jours (0,05 $), 0,47 % entre 46
     et 100 jours (0,10 $). Hors de la monnaie, sur les options bon marché : de 1 à 5 % (`spreads_20261223.txt`).
     **Limite :** une seule journée, l'historique d'Alpaca n'ayant pas les cotations.
     **2 b. Par prix de l'option** (`measure_spread_by_price.py`, même jour, 1 672 contrats de 14 à 100 jours, SPY à
     732,08 $, `spreads_by_price_20261223.txt`). C'est la table que le teneur de marché applique :

     | Prix de l'option | moins de 0,50 $ | 0,50 à 2 $ | 2 à 10 $ | 10 à 20 $ | 20 à 50 $ | plus de 50 $ |
     |---|---|---|---|---|---|---|
     | Demi-fourchette médiane | 0,005 $ | 0,010 $ | 0,025 $ | 0,075 $ | 0,775 $ | 1,275 $ |

     Le saut au-dessus de 20 $ est celui des options très dans la monnaie, peu traitées. Le SPY rejoué valait de 220 à
     730 $ : la table mesurée à 732 $ est donc lue à l'échelle. Le prix d'une option est homogène de degré 1 en (S, K)
     (C(λS, λK) = λ·C(S, K)) : une option de prix m quand SPY vaut S se lit dans la table à m × 732,08 / S, et sa
     demi-fourchette est multipliée par S / 732,08. Le plancher d'un demi-cent vient de la grille de cotation.
  3. **Prime de variance** (`measure_vrp.py`, 2018-2026). On compare la σ du modèle (0,838 × VIX de la veille,
     médiane 14,9 %) à la volatilité clôture à clôture des 21 séances rejouées suivantes (médiane 13,4 %). Le modèle
     est plus cher 67 % du temps, mais l'écart moyen de variance est négatif (−0,53) : les krachs l'emportent. C'est la
     vraie prime de variance, pas un artefact : vendre de la volatilité gagne souvent et perd gros. Exemple : le
     19/02/2020, σ du modèle 12,4 %, volatilité réalisée des 21 séances suivantes 77,3 %. Le vrai marché ce jour-là
     était au même niveau (VIX 14,8 la veille). Le joueur qui connaît la suite gagnerait comme l'aurait fait un
     acheteur réel de puts : c'est une affaire de règles de jeu, d'où le plafond de prime. Autre mesure : la σ de
     Parkinson intrajournalière (médiane 9,2 %) est bien plus basse que le VIX, parce qu'elle ignore le gap de nuit.
     L'écart entre options et sous-jacent se juge donc d'une clôture à l'autre, et non sur le chemin intrajournalier.
  4. **Européenne contre américaine** (`measure_crr.py`, arbre CRR de 800 pas, SPY à 730 $, q = 1,25 %).
     - Avec r = 5 % (2023-2026), la prime d'exercice anticipé d'un put américain vaut 0,34 $ en médiane, 0,17 $ à la
       monnaie sur 30 jours (trois fois la demi-fourchette mesurée), et jusqu'à 7,87 $ (9 %) pour un put dans la
       monnaie sur 91 jours. Avec r = 2 % : 0,06 $ en médiane.
     - Black-Scholes n'est donc **pas** une approximation défendable des options SPY américaines entre 2023 et 2026.
     - D'où le choix confirmé de contrats européens réglés en espèces, comme les options SPX et Mini-SPX (XSP) de
       Cboe. Black-Scholes y est exact.
     - Pour les calls, l'écart reste sous 0,002 $.
- **Repli.** Les mesures ont tenu, les options sont codées. Sans les entrées en base (VIX, DTB3, cours de SPY), l'écran
  répond « données des options non chargées » au lieu d'inventer une volatilité.
- **Mise en œuvre.**
  - `OptionPricer` : prix et grecques de Black-Scholes-Merton avec q ; Φ par la fonction erfc de Cody (erreur
    relative < 10⁻¹⁵). Testé sur l'exemple 15.6 de Hull (call 4,76 $, put 0,81 $), la parité call-put (10⁻⁹) et les
    cinq grecques contre des différences finies.
  - `OptionMarket` : entrées lues à la veille, courbe Cboe interpolée en variance totale, échéances du calendrier
    rejoué (Vendredi saint 19/04/2019 → jeudi 18/04), T = jours calendaires + reste de la séance (6 h 30 × périodes
    restantes / 287) sur 365, cotation fermée pendant une pause ou un fixing de SPY.
  - `OptionBook` : coût moyen, P&L réalisé à la fermeture, cash réservé par les puts vendus, actions bloquées par les
    calls vendus.
  - Échéance : réglée paresseusement à la lecture du portefeuille, comme les dividendes, au cours de clôture de
    référence de la séance d'échéance (sans l'impact du joueur) ; positions longues d'abord, puis puts vendus, puis
    calls vendus. Chaque règlement est une écriture de cash `OPTION_SETTLEMENT` ; le journal concorde avec le cash au
    millième.
  - Valorisation : les options entrent dans les fonds propres au prix du modèle (position vendue = dette), dans
    l'historique quotidien et dans l'analyse (P&L latent) ; elles restent hors des mesures de risque des actions.
  - Contrôle en direct le 23/12/2026, séance rejouée du 04/06/2019 : SPY 280,39 $, VIX de la veille 18,86, σ à
    17 jours 15,9 %, r 2,34 %, q 1,93 % ; call 280 du 21/06/2019 à 3,96 / 4,02 $, delta 0,52.
- **Le flux Alpaca.** Le flux gratuit donne bid/ask, volatilité implicite et delta par contrat (SPY 730,6 $, échéance
  15/01/2027 : call 730 à 11,60 / 11,70 $, IV 13,2 %). Les cotations indicatives sont dérivées de l'OPRA : s'y
  comparer prouve une cohérence, pas une vérité. Les barres historiques utilisées au point 1 sont, elles, des
  transactions.

### Turbos sur le CAC 40 : mesurés, codés (`com.pif.api.turbos`, migration V12, écran `/turbos`)

Produit : le turbo infini BEST, call ou put, sur l'indice CAC 40. Chaque séance parisienne rejouée, un émetteur simulé
ouvre une émission ; le joueur achète l'émission du jour et garde ses turbos jusqu'à leur revente ou leur
désactivation. Mesures du 23/12/2026 dans `market-data/euronext/turbos/MESURES.md`.

- **Prix.** Call : (S − K) / 100 + prime de gap ; put : (K − S) / 100 + prime de gap. Barrière = prix d'exercice :
  touchée, le turbo est désactivé et vaut 0 (brochure BNP Paribas, janvier 2026).
- **Prix d'exercice.** Il bouge chaque séance : K × (1 + taux × jours / 360), taux = €STR de la veille + marge pour un
  call, − marge pour un put ; jours calendaires depuis la séance rejouée précédente (1 au bouclage du rejeu). Un jour
  de détachement, K baisse des dividendes bruts de l'indice : le détachement ne change pas le prix du turbo, comme
  l'écrivent les émetteurs (« dividendes anticipés intégrés »).
- **Barrière.** Surveillée sur le chemin rejoué du CAC 40 à chaque période de 5 minutes. Entre deux périodes, le chemin
  est un pont brownien : la probabilité exacte qu'il touche la barrière vaut exp(−2 (x₀ − b)(x₁ − b) / v), avec x en
  log, b = ln K et v = σ² / 287 la variance d'un pas (Karatzas et Shreve, 1991). Elle est comparée à un tirage
  uniforme par période, le même pour tous les produits : une barrière plus proche est touchée la première, jamais
  après une plus lointaine. La nuit, l'indice n'est pas calculé : seul compte le fixing d'ouverture.

| Paramètre | Choix | Statut | Source |
|---|---|---|---|
| Produit | Turbo infini BEST, barrière = prix d'exercice, valeur 0 si touchée | Imposé | Brochure BNP Paribas |
| Parité | 100 turbos par point | Mesuré | 262 fiches produit, toutes à 100 |
| Fourchette | 0,01 € fixe | Mesuré | Médiane de 1 459 produits (GS et Vontobel 0,01 €, SG et BNP 0,02 €) |
| Pas de cotation | 0,01 € ; bid = cent le plus proche de (prix − 0,005), ask = bid + 0,01 | Imposé | Cotes des émetteurs |
| Prime de gap | % du CAC par distance à la barrière : 0,18 % (< 2 %), 0,17 % (2-3 %), 0,12 % (3-5 %), 0,084 % (5-8 %), 0,069 % (8-12 %), 0,058 % (≥ 12 %) | Mesuré | Médiane de SG, BNP, GS et Vontobel ; S éliminé par call − put à même distance |
| Lissage de la prime | Valeurs placées au milieu de leur tranche (1,5 %, 2,5 %, 4 %, 6,5 %, 10 %, 12 %), reliées linéairement | Conception | Évite un saut de prix au passage d'une tranche |
| Mise à l'échelle | Prime × S rejoué | Conception | Homogénéité : le CAC rejoué valait 6 800 à 8 400 points |
| Taux sans risque | €STR de la veille (BCE, 569 jours) | Imposé | Brochure : « taux sans risque » ; €STR = taux au jour le jour de la zone euro |
| Marge de financement | 4,55 % | Mesuré | Médiane de 4,78 %, 4,43 %, 4,66 % (calls SG, Vontobel) et 4,25 % (put SG) |
| Base | Jours calendaires / 360 | Imposé | Brochure (convention monétaire euro) |
| Dividendes | δ × clôture rejouée de la veille, δ = GR(t)/GR(t−1) − P(t)/P(t−1), jours de plus de 0,5 point | Mesuré | CAC 40 dividendes réinvestis (Euronext) ; 62 jours de détachement, bruit 0,004 point |
| Dividendes bruts | Le prix d'exercice baisse du dividende brut, pour un call comme pour un put | Conception | Les émetteurs neutralisent le détachement ; le net dépend du pays de chaque société |
| Émission | Prix d'exercice tous les 5 points, de 1 % à 50 % du CAC à l'ouverture | Mesuré (grille, SG) ; Conception (bornes) | Émissions récentes à 1,4-1,7 % ; produits réels jusqu'à ~65 % |
| Achat | Émission du jour seulement ; vente de tout turbo détenu non désactivé ; pas de vente à découvert | Conception | Un turbo est un titre émis par une banque |
| Heures | Séance continue du CAC rejoué (pas aux fixings) | Conception | Les vrais turbos cotent 8 h - 22 h sur le contrat à terme ; seul l'indice est rejoué |
| Impact | Nul sur l'indice | Conception | L'indice n'est pas négocié ; l'émetteur se couvre ailleurs |
| Courtage | 0,25 %, au moins 0,50 €, comme une action | Conception | Même courtier simulé |
| Taxe sur les transactions | Aucune | Imposé | CGI art. 235 ter ZD : seules les actions y sont soumises |
| Compte | Compte-titres en euros sur le bureau ; refus en PEA et dans les salles | Imposé (PEA) ; Conception (bureau) | Brochure BNP : non éligible au PEA |
| Avis de baisse | À chaque multiple de 10 % de perte par rapport au prix moyen d'achat, au prix acheteur, période par période | Imposé | Règlement délégué (UE) 2017/565, art. 62 § 2 |
| Valorisation | Au prix acheteur (bid) ; 0 après désactivation | Conception | Ce que rapporterait la vente |

- **Avis de l'article 62 § 2.** Le texte, lu sur EUR-Lex : le prestataire informe le client de détail quand la valeur
  d'un instrument à effet de levier a baissé de 10 % par rapport à sa valeur initiale, puis à chaque multiple de 10 %,
  au plus tard à la fin du jour ouvrable du franchissement. Le jeu prend pour valeur initiale le prix moyen d'achat ;
  un nouvel achat recalcule ce prix et compte comme déjà notifiés les seuils qu'il atteint déjà. Un saut de plusieurs
  seuils d'un coup (un gap d'ouverture) donne un seul avis, au plus grand multiple franchi (par exemple −30 %).
- **Désactivation.** Détectée à la lecture du portefeuille, comme les échéances d'options : la position est fermée à 0
  à la période où la barrière est touchée (écriture `KNOCK_OUT`, sans mouvement de cash), et la perte est réalisée.
- **Tests** (`TurboMarketTest`, `TurboBookTest`, 12 tests). La probabilité de franchissement du pont contre un Monte
  Carlo de 20 000 chemins à 400 pas (écart attendu : la surveillance discrète manque quelques contacts) ; le
  financement sur 1 et 3 jours, call et put, et le bouclage ; la baisse au dividende et le seuil de bruit ; la cote
  (intrinsèque + prime, fourchette d'un cent autour du prix) ; la grille d'émission ; la désactivation à l'ouverture et
  en séance ; une barrière plus proche jamais touchée après une plus lointaine (71 barrières, 15 séances) ; coût moyen,
  P&L réalisé et seuils de 10 %.
- **Contrôle en direct le 23/12/2026.** Séance rejouée du 22/05/2026, CAC 40 à 8 121,52 (ouverture 8 138,97), €STR
  1,929 % : 798 calls émis. Call 8 000 : intrinsèque 1,215 €, prime 0,146 € (0,18 % à 1,50 % de la barrière), cote
  1,36 / 1,37 €, levier 59 ; financement 6,48 % par an. Achat de 500 (courtage 1,71 €), vente de 200 puis 300 ;
  refus en PEA, refus d'un turbo d'une émission passée, refus d'une vente à découvert.
- **Limites.** La marge vient de quatre émissions d'une seule semaine. La prime de gap a été mesurée un seul soir
  (après 17 h 30, sur le cours indicatif des émetteurs). Le turbo ne cote pas entre 17 h 30 et 22 h, ni avant
  l'ouverture : seul l'indice est rejoué.

## 4. Contrôles d'acceptation

| Contrôle | Résultat | Verdict |
|---|---|---|
| Séances par an expliquées | 249 à 257 par an, aucune le week-end | ✅ |
| Variations hors seuil identifiées | 236, exclues (2018-2026, régime COVID compris) | ✅ |
| Classes de liquidité cohérentes avec le nombre de transactions | Spearman 0,92 | ✅ |
| Estimateurs OHLC exploitables (ratio ≥ 0,8) | 0,80 à 0,92 | ✅ |
| GARCH sans effet ARCH résiduel | GJR : p = 0,36 (2018-2023) | ✅ |
| Spreads : deux estimateurs concordants | AR / FHT : 0,57 ✅ ; CS / FHT : 0,17 ❌ (CS écarté, défaut connu sur les marchés peu liquides) | 🟡 |
| Profondeur cohérente avec Amihud | Spearman 0,12 | ❌ → remplacée par la loi d'impact |
| β corrigé > β OLS pour les illiquides | Médianes 0,19 contre 0,10 ; écart médian par titre +0,01 | ✅ |
| Validation du simulateur sur 100 parties (faits stylisés réel / simulé) | Faits journaliers reproduits ; intrajournalier décrit ; défaut relevé (après-choc en 4 paliers) puis corrigé | ✅ (section 5) |
| Robots de liquidité | Décision : pas de robots, le carnet latent mesuré joue leur rôle | — |

## 5. Validation du simulateur : 100 parties

**Question du jury :** les cours que voient les joueurs ont-ils les propriétés statistiques d'un vrai marché ?

**Méthode.** Script `market-data/calibration/validate-games.py`, qui lance `GameValidationRun` (test du backend activé à la demande). Résultats dans `results/stylized_facts.json`. Une commande refait tout ; avec `--reuse`, elle ne refait que les statistiques.
- **100 parties Arena sans joueur**, graines « validation-1 » à « validation-100 », chacune de 63 séances (l'horizon garanti d'une salle Arena), à partir de la séance tirée avec sa graine. Les parties sont jouées **avec le code des salles** : `RoomClock.arenaStart`, `RoomShock.nextArrival` (Poisson), `RoomShock.draw`, `RoomShock.byShare` (déplacement, réservation, après-choc), puis `BvmtReplay.quote`, que lisent aussi l'écran et les ordres. Les données sont exportées avec la requête même du moteur.
- **Bilan des chocs :** 3 879 chocs, soit 38,8 par partie. Sur les 49 actions du marché continu, cela fait 0,012 choc par action et par séance (0,014 mesuré). L'écart vient de ce que les tirages se partagent aussi entre les actions continues hors groupe 11.
- **Réel contre simulé sur les mêmes séances.** Le cours « réel » est le rejeu sans choc : ce sont les clôtures BVMT. Le « simulé » est le cours de la salle. Les statistiques portent sur les rendements journaliers des 49 actions du groupe 11. Elles sont calculées action par action (rendements standardisés, retards pris à l'intérieur de chaque partie), puis résumées par la médiane sur les actions. L'écart est apparié par action, avec un intervalle à 95 % par bootstrap sur les actions (2 000 tirages, graine fixe).

**Faits stylisés journaliers (Cont 2001).**

| Fait stylisé | Statistique | Réel | Simulé | Écart apparié [IC 95 %] | Verdict |
|---|---|---|---|---|---|
| Queues épaisses | kurtosis en excès | 4,27 | 4,18 | −0,51 [−0,69 ; −0,36] | ✅ reproduit (loin de 0, valeur d'une loi normale) |
| Queues épaisses | indice de Hill (5 % extrêmes) | 3,41 | 3,56 | — | ✅ (2 à 5 attendu, Cont 2001) |
| Pas d'autocorrélation | ACF de r, retard 1 / 2 / 5 | 0,026 / 0,016 / 0,010 | 0,038 / 0,015 / 0,008 | +0,003 [0,001 ; 0,007] au retard 1 | ✅ |
| Regroupement de la volatilité | ACF de \|r\|, retard 1 / 5 / 10 | 0,252 / 0,087 / 0,051 | 0,246 / 0,084 / 0,044 | −0,004 [−0,007 ; 0,001] au retard 1 | ✅ |
| Asymétrie gains / pertes | coefficient d'asymétrie | +0,20 | +0,24 | +0,002 [−0,011 ; 0,027] | ✅ (positive à la BVMT, reproduite) |
| Effet de levier | corr(r_t, \|r_t+1\|) | +0,026 | +0,024 | +0,004 [0,000 ; 0,007] | ✅ (absent à la BVMT, absent du simulé) |
| Normalité agrégée | kurtosis à 1 / 5 / 20 séances | 4,27 / 5,36 / 2,26 | 4,18 / 4,49 / 1,80 | −0,74 à 5 séances | ✅ (baisse à 20 séances) |

Lecture :
- Tous les faits sont reproduits en signe et en ordre de grandeur. Les écarts sont petits devant les valeurs ; certains sont statistiquement détectables, car l'échantillon est grand (49 actions, environ 6 000 rendements chacune).
- Kurtosis un peu plus faible côté simulé. Les chocs suivent la loi mesurée des sauts (médiane 3,7 %), ce qui ajoute surtout de la variance « moyenne ». Ils ne doublent donc pas les queues des sauts déjà présents dans les vraies séances. C'était le risque d'ajouter des chocs à des séances réelles, et il est écarté.
- Particularités de la BVMT, gardées par le simulé :
  - l'asymétrie est positive, et non négative comme sur les marchés développés ;
  - il n'y a pas d'effet de levier ;
  - la kurtosis à 5 séances dépasse celle à 1 séance : un grand mouvement s'étale sur plusieurs séances au seuil de ± 6 %, et la somme sur 5 séances le regroupe.

**Intrajournalier (cours de 5 minutes, 20 parties).** Nos données n'ont aucun cours intrajournalier de la BVMT : on décrit donc le simulé et on sépare ses sources.

| Cours de 5 minutes simulés | Kurtosis | ACF de r, retard 1 | ACF de \|r\|, retard 1 | Rendements nuls |
|---|---|---|---|---|
| Toutes les parties | 302 (313 avant la correction de l'après-choc) | −0,050 | 0,27 | 52 % |
| Moteur seul (aucun choc sur l'action dans la partie) | 57 | −0,061 | 0,31 | 57 % |
| Moteur seul, sans la première période | 6,5 | −0,068 | 0,35 | 57 % |

- **Moteur seul : 6,5.** C'est le pont brownien de σ Parkinson sur la grille de 0,010 DT. L'autocorrélation négative au retard 1 est l'effet de rebond entre l'achat et la vente sur un pas de cotation (Roll 1984), connu en haute fréquence. Les rendements nuls viennent du pas de cotation et des titres peu échangés.
- **Première période : 7 % de la variance journalière.** Une séance à prix unique (H = L) prend tout son mouvement à l'ouverture : c'est le choix documenté « un seul saut », celui du premier échange.
- **Chocs : de 57 à 302.** Un choc est un saut à un instant, comme une nouvelle réelle : c'est voulu.
- **Défaut relevé par la validation, corrigé.** Dans la première version, l'après-choc ajoutait sa variance en quatre paliers par séance, toutes les 6 heures de jeu. Les périodes 73, 145 et 217 portaient chacune environ 1 % de la variance, contre 0,35 % en moyenne, et un joueur voyait quatre petits sauts réguliers après un choc.
  - Désormais, chaque séance de l'après-choc tire un seul mouvement : un Student-t (ν = 7,1) multiplié par l'écart-type en excès de la séance. Ce mouvement se construit période après période le long d'un pont brownien sur les 288 périodes, comme le chemin propre de la séance (`BvmtReplay.Decay.DIFFUSION`), puis il est acquis à la clôture.
  - Après la correction, les quatre plus fortes périodes après l'ouverture portent environ 0,38 % de la variance chacune : plus aucun palier.
  - Les faits journaliers sont inchangés (tableau ci-dessus, recalculé après la correction).
  - Test `AfterShockTest.anAfterShockSpreadsOverItsSessionInsteadOfJumping` :
    - aucun pas de 5 minutes ne dépasse 0,6 % pour un écart-type de séance de 2 % ;
    - la variation quadratique est celle d'un mouvement brownien de 2 % sur la séance ;
    - le mouvement entier est acquis à la clôture ;
    - le chemin est reproductible.

**Contrôles.** `GameValidationRun` rejoue les parties avec les fonctions des salles. Le script redonne les mêmes chiffres à chaque exécution : graines fixes, bootstrap à graine fixe.

**Même graine = même partie.** Une partie est une fonction pure de sa graine et des ordres des joueurs : aucun tirage ne dépend de l'heure ni d'un générateur global (`ThreadLocalRandom` a été retiré). Le test `SameSeedSameGameTest` joue une partie Arena complète de 63 séances comme le pouls des salles, sur un marché synthétique de 30 actions et 400 séances, sans base de données. Il vérifie trois choses :
- **Même graine :** deux parties jouées sur deux moteurs construits séparément, donc sans cache partagé, donnent les mêmes chocs, le même après-choc et les mêmes cours (milieu, achat, vente) à chaque heure de chaque séance, pour chaque action.
- **Autre graine :** une graine différente donne une autre partie, avec d'autres chocs et d'autres cours.
- **Mêmes ordres :** la même graine avec les mêmes ordres d'un joueur (empreintes, réservation) redonne les mêmes cours ; sans ces ordres, les cours diffèrent.

Sur les vraies données, le recoupement va dans le même sens : en rejouant les 100 parties après la correction de l'après-choc, tout ce que cette correction ne touche pas est revenu identique au chiffre près. C'est le cas des cours réels et des statistiques du « moteur seul », ce qui montre que la validation elle-même est reproductible.
