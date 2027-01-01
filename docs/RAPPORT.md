# Rapport — Market Trading Room, le simulateur de salle des marchés

*État au 23/12/2026 (fiche France, données, rejeu du CAC 40, comptes en euros et fiscalité compris) — mis à jour à chaque point terminé de la checklist. Ce rapport résume le travail réalisé et renvoie, pour chaque chiffre, au document ou au script qui le
prouve : [CALIBRATION.md](CALIBRATION.md) (mesures et méthodes), [CHECKLIST.md](CHECKLIST.md) (avancement),
[ARCHITECTURE.md](ARCHITECTURE.md) et [DATABASE.md](DATABASE.md) (structure), et les scripts de
`market-data/calibration/`.*

---

## 1. Le principe : un simulateur, rien d'arbitraire

La plateforme simule une salle des marchés sur la **Bourse de Tunis (BVMT)**. Elle ne fabrique pas un faux marché : elle
**rejoue les vraies séances BVMT** et applique les **vraies règles de cotation**. Tout ce qu'elle ajoute (chocs, crash du
meneur de jeu, ordres massifs, impact des ordres) suit des **lois mesurées sur ces mêmes séances**.

Chaque paramètre du code porte l'un de ces trois statuts. Les documents les distinguent toujours :

| Statut | Sens | Exemple |
|---|---|---|
| **Mesuré** | Estimé sur les séances BVMT par un script qu'on peut relancer | demi-vie de l'après-krach : 2,3 séances (GJR-GARCH) |
| **Imposé** | Fixé par un texte officiel cité | seuils statiques ± 6 % (Règlement de parquet de la BVMT) |
| **Conception** | Choix pédagogique ou de présentation, assumé et nommé comme tel | une salle Forecast vise la compétence la plus faible 55 % du temps |

Quand une source manque, le rapport le dit au lieu de deviner. Le TUNINDEX officiel et les dividendes 2018-2021 en sont
deux exemples (section 9).

---

## 2. Une architecture propre

**Avant.** Le projet portait les traces d'une réécriture : ancien stack NestJS/Prisma/Next.js, dossiers `apps/` et
`tools/`, environ 180 commentaires « legacy », tests de parité avec l'ancien système, une base de test aux enums Prisma.

**Après** (détails dans [ARCHITECTURE.md](ARCHITECTURE.md)) :

```
navigateur ──JSON /api──▶ backend (Spring Boot 4 · Java 25) ──JDBC──▶ PostgreSQL 17 (base pif)
                                                                     ├── market    ◀── market-data/ (ingestion, calibrage)
                                                                     └── platform
```

- **Une base `pif`, deux schémas.**
  - `market` est le **terrain** : les données réelles BVMT, précieuses, qui se rechargent rarement.
  - `platform` est **ce que créent les utilisateurs** ; ce schéma peut être réinitialisé.

  Les clés étrangères `platform → market` sont gardées. Flyway gère le schéma (V1 `market`, V2 `platform`) ; les
  enums sont en `snake_case`.
- **Backend** : un package par domaine (`market`, `trading`, `orderbook`, `rooms`, `learning`…), le même découpage
  partout (contrôleur, DTO, service, repository, vue) et du SQL explicite, sans ORM.
- **Frontend** : Angular 22 (composants autonomes, signaux), interface en français, un seul front.
- **Nettoyage** : l'ancien stack, les tests de parité, Playwright et les documents de migration ont été retirés. Les
  vidéos et images FinStories sont conservées.
- **Tests** : 509 tests backend et 378 tests front, tous au vert, plus un test de charge de 9 scénarios lancé à part (`ConcurrencyLoadTest`). Le lint passe.

---

## 3. Les données

| Donnée | Contenu | Source / contrôle |
|---|---|---|
| Cotations journalières | Séances BVMT 2018-2026 ; 85 actions rejouées (groupes 11, 12, 13, 99) | Fichiers CMF/BVMT fournis, importés dans `market` |
| Cotations du CAC 40 | 40 valeurs + l'indice, 24/12/2024 → 22/12/2026 (509 séances), classe MiFID de chaque action | Exports « Historical data » d'Euronext, importés dans `market` (source `EURONEXT_EOD`) |
| **Actions 2020-2021** | 33 092 séances ajoutées le 23/12/2026 (72 actions en 2020, 84 en 2021) ; 386 lignes SPDIT mal lues corrigées | L'ancien import ne lisait pas le nouveau format de ces fichiers. Sauvegarde du schéma avant écriture ; une nouvelle comparaison ne trouve plus aucun écart avec les fichiers |
| Anciens codes | Jusqu'en 2021, une action est cotée sous un code à 6 chiffres ; rattachée à son ISIN au chargement (TN000 + code + chiffre de contrôle ISO 6166) | Testé sur BIAT, SFBT, MONOPRIX, SPDIT ; rien n'est réécrit en base |
| Dividendes | 238 détachements de 55 actions (2022-2026), contrôlés sur le cours de référence BVMT ; retenue à la source de 10 % | S&P Global (via stockanalysis.com), ilboursa ; loi de finances 2018 art. 46 |
| Fondamentaux | Comptes publiés de 83 sociétés, visibles seulement à partir du 1er juillet de l'année suivante (pas d'anticipation) | ilboursa, capitaux propres BVMT recoupés à 1 % |
| Secteurs | Classification officielle de la BVMT (ICB) pour les 85 actions : 75 depuis la liste officielle, 7 depuis ilboursa, 3 sans source vérifiable | `bvmt-sectors.csv`, sources citées dans le fichier |
| Tickers | Correspondance ISIN → mnémonique officiel pour 83 actions | `market-data/tickers/bvmt-tickers.csv` |

---

## 4. Le marché tunisien dans le moteur (`BvmtReplay`)

### 4.1 Le rejeu

- **Une séance BVMT par jour de jeu.** Le bureau, les salles Arena et Forecast rejouent en boucle les 1 216 séances de
  2022 à 2026. Les rendements sont enchaînés : la boucle suivante repart de la dernière clôture, sans saut.
- **L'histoire 2018-2021** (994 séances) est rejouée *avant* la boucle, une seule fois. Seuls les épisodes datés des
  salles Archive y accèdent. Ajouter l'histoire **ne change pas la boucle** : un test compare les cours à chaque période
  sur deux boucles, avec et sans histoire.
- **Dans la séance**, le cours suit un pont brownien sur 288 périodes de 5 minutes. Il part de la référence, finit à la
  vraie clôture, et sa volatilité est celle de Parkinson, tirée du plus haut et du plus bas réels. Une séance à prix
  unique fait un seul saut, comme un titre peu échangé.
- **Prix affiché = prix payé.** Les ordres, la valorisation et l'écran lisent le même cours.

### 4.2 Les règles de cotation (imposées)

Source : Règlement de parquet de la BVMT du 02/10/2023, avec son annexe, et les avis de la Bourse.

| Règle | Valeur | Où |
|---|---|---|
| Seuils statiques | ± 6 % (continu), ± 4,5 % (fixing), ± 3 % (hors cote) ; **± 3 % pour toutes les actions du 18/03 au 05/06/2020** (régime COVID, avis du 18/03/2020, retour aux règles le 08/06/2020) | `MarketProfile.TUNISIA`, `BvmtReplay.COVID_REGIME_*` |
| Seuils dynamiques, réservation | ± 2 % en continu (± 4 % aux fixings) ; titre réservé 10 minutes, puis fixing de reprise | moteur, art. 8.5 |
| Pas de cotation | 0,010 DT | mesuré sur toutes les clôtures depuis 2022 |
| Coupe-circuit | Indice à −3 % : suspension d'une heure ; −5 % : fin de séance (art. 3.7). **Seulement à partir du 25/03/2021**, date de la nouvelle plateforme | `CircuitBreaker` |
| Stop-loss | Déclenché sur le dernier cours (art. 5.5.4) | vérifié en direct |
| Priorité dans le carnet entre joueurs | **Prix, puis origine, puis temps** (art. 6.2.2) : un client passe avant le teneur de marché ou le compte propre (art. 5.3.1) | `MatchingEngine.priority`, testé |

### 4.3 Le coût d'un ordre (mesuré, plus une loi publiée)

- **Fourchette** de chaque titre : estimateur FHT (Fong, Holden et Trzcinka 2017), le meilleur pour les marchés émergents.
  Valeurs : 0,75 % pour les titres liquides, 1,54 % pour les moyens, 3,02 % pour les illiquides ; BIAT 0,41 %.
- **Profondeur : carnet latent en racine carrée** (Tóth et al. 2011). Acheter Q titres déplace le prix marginal de
  Y·σ·√(Q/V), avec Y = 1, σ et V mesurés sur les 21 séances précédentes. L'empreinte d'un ordre décroît comme l'a mesuré
  Bucci et al. (2019) : 2/3 restent à la clôture, 1/3 après 50 séances.
- **Vérification sur la BVMT** (`massive-orders.py`). Quand le volume d'une séance traverse le carnet, le mouvement suit
  √R avec une **pente de 0,495**, R étant le multiple du volume moyen. La racine carrée appliquée par le moteur est donc
  bien celle des données. Les blocs négociés, eux, ne bougent pas le prix.
- **Robots de liquidité : non.** Le carnet latent mesuré joue leur rôle. Des robots « zéro-intelligence » calés sur
  nos titres retrouvent le niveau de la fourchette, mais pas la racine carrée : leur impact est linéaire. La racine
  carrée du moteur repose donc sur la mesure BVMT ci-dessus et sur la liquidité lente (Donier et al. 2015), pas sur des
  robots (§10 quater vicies).

### 4.4 Les formules vérifiées

| Estimateur | Vérification |
|---|---|
| Abdi–Ranaldo (fourchette) | Même formule que le code du package R `bidask` |
| FHT (fourchette) | Démontrée à partir du modèle LOT, puis retrouvée exactement par simulation (2 millions de tirages) |
| Lee–Mykland (sauts) | Constantes publiées justes pour le maximum de \|L\| (Nunes et Ruas, *Finance Research Letters*, 2024) : la « coquille » signalée n'en est pas une |

---

## 5. Le calibrage (`market-data/calibration/`)

**Échantillon.** Le marché est calibré sur 2018-2023, krach COVID compris, et validé sur 2024-2026. Les lois propres aux
actions (sauts, bêtas, ordres massifs) sont mesurées sur 2022-2026, les séances rejouées en jeu, où les dividendes sont
connus.

| Grandeur | Valeur mesurée | Utilisée par |
|---|---|---|
| Séances par an | 250,6 (annualiser avec √250,6) | partout |
| Volatilité après un krach | GJR-GARCH(1,1)-t : α = 0,083, γ = 0,118, β = 0,598, ν = 7,1 ; demi-vie **2,3 séances** | après-choc du marché |
| Régimes | Hamilton : crise σ ×3,6, 4,2 séances, 3,8 % du temps | Forecast (marché calme) |
| Sauts d'une action | 0,014 par action et par séance ; taille médiane 3,7 % ; 30 % à la baisse ; après-choc : variance + 0,187·J², demi-vie 1,1 séance | chocs Arena |
| Bêtas (Scholes–Williams) | médiane 0,68 en continu ; β̄ de l'indice = 0,734 | crash de marché |
| Bêtas sectoriels | moyenne de 1 par construction dans chaque secteur | crash sectoriel |
| Baisses de l'indice | 11 baisses de 4 à 9 %, dont le COVID (−9,0 % puis −5,1 %) | Forecast |
| Pire baisse du marché | **−14,5 %**, krach COVID (20/02 → 23/03/2020) | borne du crash de marché |
| Ordres massifs | repères ×2,6 / ×4,5 / ×6,8 / ×12,9 le volume moyen, borne ×20 | meneur de jeu |

**Ce que la mesure a corrigé.** Plusieurs constantes de l'ancien code n'étaient pas confirmées par les données :
- **fourchette ×3 en crise :** le rapport mesuré est 1,16 ;
- **profondeur ×0,4 en crise :** aucune baisse mesurable ;
- **un choc toutes les 26 secondes :** le rythme réel est d'environ 4 par an et par titre.

Ces constantes ont été remplacées par les valeurs mesurées.

---

## 6. Les salles de marché (moteur commun)

Les trois salles rejouent les **vraies séances BVMT** avec le **même moteur** que le bureau. Chacune a sa graine, ce qui
rend une partie reproductible.

| Salle | Ce qu'elle fait | Ce qui est mesuré |
|---|---|---|
| **Archive** | Rejoue un épisode de crise daté, avec des textes datés qui disent ce que les prix ont fait | 6 épisodes choisis par une règle, pas à la main : Ukraine 2022, deux baisses BVMT (2022, 2023), SVB 2023, baisse 2026, et **le krach du COVID-19 (2020)**. Pour le COVID : −14,5 % en 21 séances, seuils de la BVMT à 3 %, faits datés et sourcés (premier cas, pandémie déclarée par l'OMS, confinement) |
| **Arena** | Séances réelles à partir d'une séance tirée avec la graine ; chocs d'information au hasard | Fréquence (Poisson), taille, sens et persistance des sauts BVMT ; une fausse nouvelle se résorbe en un an (Kogan et al. 2023) |
| **Forecast** | Un phénomène mesuré, visé sur la compétence la plus faible du joueur | Krach (baisse mesurée de l'indice), piège du rebond, rumeur puis démenti, mandat d'exécution (le volume d'une séance), marché calme (Hamilton) |

---

## 7. Le meneur de jeu

| Action | Loi | Bornes et repères |
|---|---|---|
| **Crash sur un titre** | Déplacement permanent ; au-delà du seuil statique, la baisse se poursuit un seuil par séance | Saut médian 3,7 % … pire baisse mesurée 87,4 % (SERVICOM) |
| **Crash sur un secteur** | L'indice du secteur baisse de M ; chaque action selon son bêta face à son secteur. La moyenne des bêtas vaut 1, donc l'indice baisse exactement de M | Pire séance et pire baisse de chaque secteur |
| **Crash du marché** | Chaque action baisse de β/β̄ × M ; coupe-circuit à −3 % et −5 % | Pire séance −3,5 %, seuils du coupe-circuit, pire baisse −14,5 % (COVID) |
| **Après-choc** | Marché : GJR-GARCH de l'indice. Titre ou secteur : loi des sauts. Le mouvement se répartit sur toute la séance (pont brownien) | Demi-vies de 2,3 et 1,1 séances |
| **Ordre massif d'un joueur fictif** | Passe dans le carnet comme l'ordre d'un joueur : σ·√R, réservation, décroissance de Bucci | ×2,6 … ×12,9, borne ×20. Ce que voit le joueur dépend de son niveau : volume seul (avancé), sens (intermédiaire), ordre et loi (débutant). Filtré côté serveur |
| **Ciblage** | Toute la salle, quelques joueurs ou un seul ; un joueur non visé ne voit rien, ni à l'écran ni dans les données reçues | — |
| **Bilan des joueurs** | Exposition, coup reçu, réaction (vendu dans la baisse, acheté la baisse…) et effet de cette réaction en fin de fenêtre | Fenêtre : un saut BVMT est acquis à 103 % une séance plus tard |

---

## 8. La validation du simulateur

**100 parties Arena** de 63 séances ont été jouées avec le code des salles (`validate-games.py`, `GameValidationRun`).
Leurs cours sont comparés aux cours réels des mêmes séances, sur les faits stylisés de Cont (2001), avec un écart apparié
par action et un intervalle de confiance par bootstrap.

| Fait stylisé | Réel | Simulé | Verdict |
|---|---|---|---|
| Queues épaisses (kurtosis en excès) | 4,27 | 4,18 | ✅ |
| Indice de queue de Hill | 3,41 | 3,56 | ✅ (2 à 5 attendu) |
| Pas d'autocorrélation des rendements | 0,026 | 0,038 | ✅ |
| Regroupement de la volatilité (\|r\|, retard 1) | 0,252 | 0,246 | ✅ |
| Asymétrie | +0,20 | +0,24 | ✅ positive, comme à la BVMT |
| Effet de levier | +0,026 | +0,024 | ✅ absent, comme à la BVMT |

- **Un défaut trouvé et corrigé.** Après un choc, l'agitation supplémentaire arrivait en 4 paliers par séance, visibles
  dans les cours de 5 minutes. Elle se répartit maintenant sur toute la séance. Les 100 parties ont été rejouées après la
  correction.
- **Même graine = même partie.** Une partie complète, jouée deux fois sur deux moteurs séparés, est identique au chiffre
  près ; une autre graine donne une autre partie ; les mêmes ordres d'un joueur donnent les mêmes prix
  (`SameSeedSameGameTest`).
- **Limite.** Nos données n'ont aucun cours de 5 minutes réel de la BVMT : l'intrajournalier simulé est décrit, pas
  comparé.

---

## 9. Décisions, limites et sources manquantes

**Décisions prises :**
- **Horloge :** une séance par jour de jeu, sans pause, sans changement de vitesse et sans retour arrière. Un vrai marché
  ne s'arrête pas ; seules les suspensions réglementaires existent.
- **Bureau :** marché réel seulement. Les instruments fictifs restent réservés aux missions et aux salles.
- **Tickers :** pas de renommage ; l'écran affiche le nom des sociétés.
- **Robots de liquidité :** pas de robots ; le carnet latent mesuré en tient lieu. Testé : des robots zéro-intelligence
  donnent un impact linéaire, contraire aux données BVMT (§10 quater vicies).
- **Déclenchement des ordres massifs :** par le meneur seulement. Des arrivées au hasard recompteraient les jours de
  nouvelles déjà simulés.
- **Fenêtre des parties :** Arena, Forecast et le bureau jouent 2022-2026. L'histoire 2018-2021 sert au calibrage et à
  l'épisode COVID.

**Limites, dites telles quelles :**
- **Dividendes 2018-2021 :** absents de la base. La source S&P n'est lisible qu'avec un compte, et ilboursa ne remonte que
  cinq exercices. Dans l'histoire, un détachement apparaît donc comme une baisse du cours, sans versement. C'est pour
  cela que les parties restent sur 2022-2026, et que les baisses de l'histoire sont mesurées hors de la saison des
  détachements.
- **TUNINDEX officiel :** introuvable en entier. On garde l'indice équipondéré du groupe 11, recoupé sur les variations
  publiées (mars 2020 : −10,9 % contre −9,6 %).
- **Seuil normal avant 2021 :** ± 6,09 % ou ± 6 %. Les données ne permettent pas de trancher, et l'écart est couvert par
  la tolérance du moteur (0,15 point).
- **Y = 1** dans la loi d'impact : c'est la valeur publiée. Nos données journalières vérifient la forme de la loi (pente
  0,495), pas son coefficient.

---

## 10. Le marché français (en cours)

**Fiche de place écrite** (`MarketProfile.FRANCE_CAC40` et `FRANCE`, `TickTable`). Toutes les règles viennent des
textes d'Euronext et de l'Union européenne :
- **Seuils :** pour les valeurs du CAC 40, ± 3 % en continu, ± 8 % statique et ± 6 % aux fixings ; ± 5 %, ± 10 % et
  ± 10 % pour les autres actions. Source : annexe 4-01 du Trading Manual d'Euronext, en vigueur au 14/12/2026.
- **Réservation :** 3 minutes.
- **Journée :** pré-ouverture à 07:30, fixings à 09:00 et 17:35, négociation au dernier cours jusqu'à 17:40.
- **Pas de cotation :** grille MiFID II du règlement délégué (UE) 2017/588 (19 tranches de prix × 6 classes de
  liquidité), relevée sur EUR-Lex.
- **Retenue sur dividendes :** 31,4 % depuis 2026 (12,8 % + 18,6 % de prélèvements sociaux).

**Données du CAC 40 importées.** Les exports d'Euronext donnent les 40 valeurs et l'indice : 20 870 séances, du
24/12/2024 au 22/12/2026. L'export gratuit ne couvre que deux ans. Les fichiers ont été contrôlés (aucune séance
manquante, aucune incohérence), puis importés après sauvegarde, en ajout seul.

Chaque action a sa classe de liquidité MiFID, calculée sur ses transactions de 2025 : 10 en classe 6, 29 en classe 5,
1 en classe 4. Ses opérations sur titres sont gardées (attribution gratuite d'Air Liquide, dividendes exceptionnels).

**Rejeu de Paris** (`EuronextReplay`). Les 509 séances sont rejouées en boucle sur l'horloge du jeu :
- **Fixings :** l'ouverture et la clôture se font par fixing, aux vrais cours.
- **Séance continue :** un pont brownien entre les deux.
- **Seuils :** quand le chemin réel franchit un seuil, comme Stellantis un jour de −29 %, la valeur est réservée puis
  reprend par un fixing, avec un nouveau seuil statique. Aucun vrai mouvement n'est plafonné.
- **Pas :** celui de la grille MiFID, au prix de l'ordre. Le moteur d'exécution, commun aux deux places, le lit
  désormais ainsi.

Contrôle sur les vraies données : les cours affichés restent dans la fourchette réelle de la séance, et les pas suivent
la grille.

**Comptes en euros et fiscalité** (`Accounts`). Un portefeuille en dinars négocie la BVMT, un portefeuille en euros
négocie Paris. Le droit tunisien des changes ne laisse pas un résident acheter librement des actions étrangères : le
joueur d'un compte en euros joue donc un investisseur résident en France, et il n'y a pas de change à inventer.
- **Compte-titres :** prélèvement forfaitaire de 31,4 % sur les plus-values réalisées (12,8 % + 18,6 %).
- **PEA :** en euros, actions de l'UE/EEE, versements plafonnés à 150 000 €. Un retrait avant 5 ans clôt le plan, le
  jeu le refuse. L'impôt en cas de clôture est affiché : 31,4 % avant 5 ans, 18,6 % après. Les 5 ans valent 1 275
  séances rejouées, soit 5 × les 255 séances de 2025 (conception, sur une mesure).
- **Taxe sur les transactions financières :** 0,4 % (0,3 % avant le 01/04/2025, à la date de la séance) sur l'achat
  des 34 valeurs du CAC 40 de la liste BOFiP. Les 6 sociétés au siège hors de France en sont exemptées.
- **Assiette :** comme la loi (BOI-TCA-FIN-10-30), la position nette acheteuse du jour, au prix moyen d'achat
  arrondi au centime supérieur. Un achat paie la hausse de la taxe du jour, une vente le même jour rend la baisse par
  une écriture « Remboursement de taxe ». Un aller-retour dans la séance ne paie que les commissions.

Les 40 actions ont été ajoutées au catalogue négociable, après sauvegarde, en ajout seul. Vérifié en direct : 20 LVMH
coûtent 23,96 € de commission et 38,33 € de taxe ; revendues dans la séance, la taxe est rendue. Stellantis ne paie que
la commission, et chaque place refuse les actions de l'autre.

**Les turbos sur le CAC 40.** Un compte-titres en euros ouvre, sur le bureau, l'émission du jour d'un émetteur
simulé : des turbos infinis BEST call et put, avec des prix d'exercice tous les 5 points, de 1 % à 50 % du CAC 40 à
l'ouverture. Tout a été relevé sur la vraie cote le 23/12/2026 (1 642 turbos de SG, BNP Paribas, Goldman Sachs et
Vontobel) ou lu dans les textes.
- *Le prix.* (S − K) / 100, plus une prime de gap mesurée par distance à la barrière : 0,18 % du CAC tout près de la
  barrière, 0,058 % au-delà de 12 %. Pour la mesurer sans connaître le cours de référence des émetteurs, on soustrait
  un put d'un call à même distance : le cours s'élimine. Fourchette 0,01 €, la médiane de 1 459 produits.
- *Le prix d'exercice bouge chaque nuit.* Il augmente du coût de financement, €STR de la BCE + 4,55 % pour un call
  (€STR − 4,55 % pour un put), sur les jours calendaires / 360. La marge a été mesurée sur les émissions de la semaine.
  Un jour de détachement, il baisse des dividendes de l'indice, lus dans le CAC 40 dividendes réinvestis : 62 jours de
  détachement en deux ans, 267 points en 2025.
- *La barrière se touche aussi entre deux cours.* Le chemin rejoué est un pont brownien : entre deux périodes de
  5 minutes, la probabilité exacte qu'il ait touché la barrière est connue. Un tirage commun à tous les produits la
  tranche, si bien qu'un turbo plus proche de l'indice est toujours désactivé le premier. Un test la compare à un
  Monte Carlo fin.
- *L'avis de baisse de 10 % est la règle européenne.* Le règlement délégué (UE) 2017/565, article 62 § 2, impose
  d'informer le client à chaque baisse de 10 % d'un produit à effet de levier : le jeu l'affiche, période par période.
- *Les règles fiscales sont les vraies.* Pas de PEA, pas de taxe sur les transactions financières (un turbo n'est pas
  une action), courtage du même courtier simulé que pour les actions.
- *Vérifié en direct.* Séance rejouée du 22/05/2026, CAC 40 à 8 121,52 : le call 8 000 cote 1,36 / 1,37 € (intrinsèque
  1,215 € + prime 0,146 €), levier 59. Achat, ventes, et refus en PEA, hors émission du jour et à découvert.

### Règles comparées des trois marchés

Une page met les trois marchés côte à côte : déroulé de la séance, pas, seuils statique et dynamique, franchissement,
coupe-circuit, règlement-livraison, taxe, courtage, dividendes, compte. Chaque case dit ce que prévoit le texte, sa
source, et ce qu'en fait le jeu : appliqué, dans les salles seulement, non simulé, ou prévu.

- Les chiffres de Tunis et de Paris sont lus dans le code qui les applique : le panneau ne peut pas contredire le
  simulateur.
- Les règles américaines viennent des textes en vigueur, lus sur les sites de la SEC et du plan LULD. Par exemple, le
  pas reste à 0,01 $, car le demi-centime voté en 2024 est reporté à novembre 2027.
- Le panneau montre aussi ce que le jeu ne fait pas : le règlement à J+2 (ou J+1) n'est pas simulé, les dividendes de
  Paris ne sont pas encore importés, et la taxe éventuelle sur les transactions à Tunis reste à rechercher.

## 10 bis. Le marché américain

**Données.** Les séances journalières des 30 valeurs du Dow Jones et de SPY (le fonds qui suit le S&P 500, indice des
coupe-circuits), du 02/01/2018 au 22/12/2026 : la période de la BVMT. Source : l'offre gratuite d'Alpaca, qui donne
les cours consolidés de toutes les bourses américaines. 69 936 séances, aucune incohérence, calendrier conforme aux
fermetures réelles (obsèques de George H. W. Bush en 2018, deuil pour Jimmy Carter en 2025).

**Un défaut de la source, repéré et écarté.** Alpaca ajuste les cours d'Honeywell d'un facteur 2 au 29/06/2026, alors
que le cours réellement traité n'a pas sauté. Rejoué, ce facteur aurait inventé un krach de 50 %. Une division n'est
donc retenue que si le cours traité la montre, à 3 écarts-types journaliers près : les 9 vraies passent (Apple, Nvidia,
Amazon, Alphabet…), la fausse est rejetée et notée.

**Un moteur pour deux places.** Le rejeu de Paris a été découpé en un moteur commun (`EodReplay`) et ses règles
propres. New York (`UsReplay`) reprend le même moteur : une vraie séance par jour de jeu, ouverture et clôture aux vrais
cours, impact des ordres mesuré. Seules les règles changent.

**Les règles américaines, appliquées.**
- Pas de 0,01 $ : aucune valeur rejouée n'a coté sous 3 $.
- Bandes LULD de ±5 % autour du cours des 5 dernières minutes (une période de jeu), doublées pendant les 25 dernières
  minutes. Une bande franchie déclenche une pause de 5 minutes puis un fixing de réouverture.
- Coupe-circuits de marché mesurés sur SPY : −7 % et −13 % arrêtent toutes les valeurs 15 minutes, −20 % jusqu'à la
  clôture.
- Frais de la SEC sur chaque vente, au taux en vigueur le jour de la séance rejouée (10 taux depuis 2017, dont 0 $
  pendant près d'un an en 2025-2026).
- Compte en dollars : le joueur est un non-résident, qui ne paie pas d'impôt américain sur ses plus-values.

**Ce que la mesure a corrigé.**
- *Un faux krach.* Le chemin entre l'ouverture et la clôture est tiré au hasard ; il peut descendre plus bas que la
  vraie séance. Un faux arrêt de marché apparaissait ainsi le 01/04/2020. Un niveau ne se déclenche donc que si la vraie
  séance l'a atteint. Le rejeu s'arrête alors exactement les 4 jours où le marché s'est arrêté : les 9, 12, 16 et 18 mars
  2020.
- *Des cours jamais traités.* Merck à 15 $ pour une clôture à 76 $ (11/06/2021), Nvidia le jour de sa division : ces
  séances auraient une volatilité 94 et 16 fois trop forte. Le seuil d'exclusion (10 fois) est placé dans l'écart mesuré
  entre ces erreurs et la plus forte séance réelle (9,5 fois, l'incident d'ouverture du NYSE du 24/01/2023, gardé).
- *Un graphique faux.* Le graphique historique montrait Apple à 170 $ quand le rejeu le cotait 44 $ : il oubliait la
  division par 4 de 2020. Les divisions confirmées s'appliquent maintenant au graphique, à Paris comme à New York.

**La salle « Direct » : New York en temps réel.** C'est la seule salle à cours réels. On y négocie les 31 titres en
dollars contre d'autres joueurs, pendant la vraie séance de New York.
- *Le prix vient de la mesure.* La source gratuite ne donne qu'une bourse, IEX. Son carnet est trop étroit pour servir
  de prix : 0,55 % d'écart médian entre achat et vente, jusqu'à 12 %. Sa dernière transaction, elle, est un vrai prix,
  vieux de 23 secondes en médiane. On l'entoure d'une fourchette d'un cent, comme dans le rejeu.
- *Les ordres du joueur ne déplacent pas le vrai marché.* C'est le contraste voulu avec les autres salles, où le joueur
  pèse sur le prix.
- *Hors séance, pas de mélange.* Rejouer 2019 sur des positions achetées aujourd'hui fausserait leur valeur. La salle
  garde donc le dernier cours réel, et c'est le bureau qui continue le rejeu américain.
- *Vérifié en direct.* Un aller-retour sur SPY a payé ses frais SEC du jour au millième près.

**Les options : un modèle tranché par la mesure.** Un council a choisi le modèle, et quatre mesures l'ont fixé.
- *Pas de prix d'options historiques avant 2024.* Le prix vient donc du modèle de Black-Scholes. Sa volatilité est lue
  sur l'indice VIX de la veille, ce qui empêche le joueur de voir le jour même à l'avance.
- *Le VIX n'est pas la volatilité d'une option à la monnaie.* Sur 137 dates de 2024 à 2026, celle-ci vaut 0,838 fois le
  VIX, d'une année à l'autre et à tous les niveaux de VIX mesurés (écart-type 0,04). Le modèle reprend ce rapport.
- *Pourquoi des options européennes.* Avec des taux à 5 %, un put américain vaut jusqu'à 9 % de plus que le prix de
  Black-Scholes. Le jeu propose donc des contrats européens réglés en espèces, comme les options sur indice de Cboe.
  Le modèle y est exact, et non approché.

**Les options dans le jeu.** Un compte en dollars ouvre, sur le bureau, la chaîne d'options de la séance américaine
rejouée : trois échéances mensuelles, des prix d'exercice de 5 en 5 $ autour du cours.
- *Chaque prix s'explique.* Le panneau « Pourquoi ce prix ? » montre le cours, le prix d'exercice, les jours restants,
  la volatilité (0,838 × VIX de la veille), le taux du bon du Trésor, le rendement du dividende, le prix de
  Black-Scholes et la demi-fourchette mesurée. Le 04/06/2019 rejoué, le call 280 du 21/06 cote 3,96 / 4,02 $ pour un
  prix de modèle de 3,99 $.
- *La fourchette suit l'échelle du cours.* Elle a été mesurée un seul jour, SPY à 732 $. Le prix d'une option double
  quand le cours et le prix d'exercice doublent : la table est donc lue à l'échelle du SPY rejoué (280 $ en 2019).
- *On ne peut pas perdre plus que ce que l'on a.* Un put vendu réserve son prix d'exercice × 100 en cash. Un call vendu
  bloque 100 actions SPY. Si le cash manque pour payer un call à l'échéance, les actions bloquées sont vendues au cours
  de clôture, comme le fait un courtier sur un compte au comptant.
- *Le joueur ne choisit pas son prix de règlement.* L'échéance se règle sur la clôture rejouée, sans l'effet de ses
  propres ordres sur SPY.
- *Vérifié en direct.* Achat, vente, refus faute de couverture, puis deux échéances réglées dans l'ordre (put reçu,
  vente de 2 actions, call payé) : le journal de cash concorde avec le solde au millième.

**Ce que le jeu ne fait pas, et le dit.** Le règlement à J+1 n'est pas simulé, comme J+2 à Tunis et à Paris. Les
dividendes américains ne sont pas encore importés. Les bandes LULD ne se déclenchent jamais sur l'histoire seule
(0 pause sur 31 titres et 2 256 séances) : elles protègent contre l'impact des joueurs et les chocs des salles.

## 10 ter. La banque du joueur

**Ce que demande le cahier des charges.** « Chaque joueur possède également un compte en banque géré par la banque où
sera pris le montant de ses achats et reversé le montant de ses ventes. […] Le système de la banque est simplement
consulté et informé des transactions sur le portefeuille. » La banque est donc un système extérieur au courtier : on ne
la gère pas, on la **consulte** et on l'**informe**.

**Ce qui se passe en vrai** (recherche : `docs/recherche/Banque et courtier trois marchés.md`). Sur les trois marchés, l'argent
du client est dans un compte espèces associé à son compte-titres, et le courtier vérifie la provision avant l'ordre :
- Tunis : un compte espèces et titres par client chez l'intermédiaire, adossé à un compte bancaire « réservé
  exclusivement » aux fonds des clients (décret 99-2478, art. 49 et 56). L'intermédiaire doit avoir les fonds avant
  d'exécuter un achat (règlement du CMF, art. 37).
- Paris : le compte espèces du CTO ou du PEA chez le teneur de compte. La doctrine de l'AMF demande au courtier de
  vérifier la provision « auprès du teneur de compte » avant de transmettre l'ordre.
- New York : un solde créditeur chez le courtier, protégé par la règle SEC 15c3-3.

**Ce que fait le simulateur.**

| Règle | Statut | Où |
|---|---|---|
| Un compte espèces par compte-titres, tenu dans un schéma `bank` à part, sans clé étrangère vers la plateforme | Conception (le PEA a un compte espèces distinct : art. L221-30 CMF) | `V13__bank.sql` |
| **Consulter** : avant qu'un montant sorte (achat, option, turbo, retrait), le courtier demande « les fonds suffisent-ils ? » ; la banque répond oui ou non, jamais le solde | Imposé (contrôle de la provision avant l'ordre) ; la réponse oui/non est un choix de minimisation des données | `Bank.fundsAvailable`, `PortfoliosService.consultBank` |
| **Informer** : chaque mouvement d'argent envoie un avis à la banque dans la même transaction de base de données ; si la banque refuse, rien n'est écrit, ni chez elle ni chez le courtier | Conception | `TradingRepository.insertCashEntry`, `Bank.inform` |
| Un avis porte un identifiant unique : reçu deux fois, il ne compte qu'une fois ; le même identifiant avec un autre montant est refusé | Conception (idempotence) | `Bank.inform` |
| La banque calcule le solde elle-même ; la base refuse une ligne dont le solde n'est pas « solde précédent + montant » ou qui saute un numéro | Conception | déclencheur `bank.check_entry` |
| Aucun mouvement n'est modifié ni supprimé, à la banque comme chez le courtier ; une erreur se corrige par un mouvement inverse | Imposé (registres non modifiables : décret 99-2478 art. 70, RD 2017/565 art. 72) | déclencheurs `append_only` |
| Chaque soir, la banque et le courtier sont comparés compte par compte ; un écart d'un millième est signalé | Imposé (rapprochements réguliers : directive 2017/593 art. 2) | `Reconciliation`, `GET /api/admin/bank/reconciliation` |
| Écran « Ma banque » : solde, cash du compte-titres, rapprochement, relevé des avis | Conception | `frontend/.../trading/bank.page.ts` |

**Reprise de l'existant.** La migration a ouvert 22 comptes et repris les 64 mouvements déjà passés. Le rapprochement
donne 0 écart. Elle a aussi révélé un défaut : deux lignes du journal du courtier, écrites à l'échéance d'options,
portaient un solde intermédiaire faux. Le total final était juste. Le solde après opération est désormais calculé par
la base, dans l'ordre du journal. Une sauvegarde a été faite avant :
`backups/pif-platform-avant-banque-2026-12-23.dump`.

**Preuves.** `BankDatabaseTest` (10 tests) tourne sur une base jetable `pif_bank_test`, créée puis supprimée :
- avis en double compté une fois ;
- avis modifié refusé ;
- débit non couvert refusé sans rien écrire ;
- consultation oui/non ;
- `UPDATE`, `DELETE` et `TRUNCATE` refusés ;
- solde falsifié par un `INSERT` direct refusé ;
- **50 retraits simultanés de 10 sur un compte de 100 : exactement 10 acceptés, solde final 0** ;
- refus de la banque qui annule aussi le mouvement du courtier ;
- rapprochement qui détecte un écart d'un millième.

`ReconciliationTest` (2 tests) et `bank.page.spec.ts` complètent.

**Laissé de côté, assumé.**
- Le délai de règlement-livraison (J+2 à Tunis, T+2 puis T+1 à Paris, T+1 à New York) : l'argent bouge à l'exécution.
- La boîte d'envoi (*outbox*) d'une banque distante : banque et courtier tournent dans la même application et la même
  base, la transaction commune la remplace.

Le change entre dinars, euros et dollars et la signature des avis, laissés de côté au départ, ont été faits ensuite.

## 10 quater. Les accès concurrents à la base

**Ce que demande le cahier des charges.** Plusieurs joueurs jouent en même temps sur la même base : deux requêtes
simultanées ne doivent jamais dépenser le même argent, vendre le même titre ni exécuter deux fois le même ordre.

**Le principe.** PostgreSQL reste au niveau d'isolation par défaut (*read committed*). Chaque ressource partagée est
protégée par un verrou explicite, pris au début de la transaction et rendu à la fin (Conception : un verrou ciblé ne
bloque que ceux qui touchent la même chose, là où le niveau *serializable* ferait échouer et rejouer des transactions
sans lien). Les contraintes de la base servent de dernier filet : trésorerie ≥ 0, quantité > 0, solde bancaire ≥ 0.

| Ressource partagée | Risque | Protection | Preuve |
|---|---|---|---|
| Portefeuille : trésorerie, positions, ordres | dépenser deux fois le même argent, vendre deux fois le même titre | verrou de ligne `trading_portfolios … FOR UPDATE` au début de chaque opération ; numéro de version : un ordre préparé sur un portefeuille qui a changé entre-temps est refusé et le client recharge | scénarios 1 et 2 |
| Ordre envoyé deux fois (double clic, réseau) | exécution en double | identifiant `client_order_id` unique par portefeuille : la deuxième demande reçoit la réponse de la première | scénario 3 |
| Carnet du rejeu (bureau) | aucun | chaque portefeuille a son propre carnet latent, rien n'est partagé entre joueurs : ils ne s'attendent pas | scénario 4 |
| Carnet entre joueurs, par titre | deux acheteurs prennent la même offre | verrou `pg_advisory_xact_lock('order-book:TITRE')`, ordres au repos lus `FOR UPDATE`, portefeuilles des contreparties verrouillés ; si deux titres se croisent, PostgreSQL détecte l'interblocage, annule une transaction, qui est rejouée (3 essais) | scénario 5 |
| Réservations du bureau et du carnet entre joueurs | le même argent réservé deux fois | une seule règle : chaque moteur retire ce que l'autre a déjà réservé | scénario 6 |
| Places d'une salle | dépasser la capacité | verrou de ligne sur la salle, capacité vérifiée à nouveau sous le verrou | scénario 7 |
| Points, crédit et dette d'un membre de salle | une mise à jour perdue | verrou de ligne sur le membre ; plafond de crédit vérifié à nouveau sous le verrou | scénario 7 |
| Compte en banque | débit non couvert | verrou `bank.accounts … FOR UPDATE`, avis unique, solde recalculé par la base | `BankDatabaseTest` |
| Création de comptes-titres | dépasser le nombre permis | verrou consultatif par utilisateur | — |
| Options et turbos | dépenser deux fois | même verrou du portefeuille et même numéro de version | scénario 8 |

**Le test de charge** (`ConcurrencyLoadTest`, environ 2 minutes, lancé exprès :
`./mvnw -o test -Dtest=ConcurrencyLoadTest -Dpif.loadtest=true`). Il démarre la vraie application, avec tous ses
services et ses verrous, sur une base jetable `pif_load_test`, supprimée à la fin. Le terrain y est copié depuis
`pif` par une connexion en lecture seule : `pif` n'est jamais écrit. L'horloge du jeu est fixée à des instants où les
marchés sont ouverts. Chaque rafale part au même instant (un seul signal de départ pour tous les fils). Résultats :

| Scénario | Résultat |
|---|---|
| 1. 30 achats simultanés d'environ 1 000 DT sur un compte de 10 000 DT | 10 acceptés, disponible restant 44,132 DT |
| 2. 30 ventes simultanées de 80 titres sur 800 détenus | 800 vendus, aucun de plus |
| 3. Le même ordre envoyé 20 fois en même temps | 1 ordre, 19 réponses rejouées |
| 4. 40 joueurs achètent SFBT au même instant | 40 exécutés, en moins de 250 ms |
| 5. Carnet entre joueurs : 20 vendeurs et 20 acheteurs de 30 titres en même temps | 600 titres échangés, vendus = achetés, aucun ordre dépassé |
| 6. Argent réservé au bureau, puis réutilisé dans le carnet entre joueurs | refusé |
| 7. 20 joueurs entrent en même temps dans une salle de 5 places ; 20 demandes de crédit simultanées, plafond de 4 tranches | 5 membres ; 4 crédits accordés, dette = argent versé |
| 8. 25 achats simultanés de turbos (5 000 €) et de calls SPY (5 000 $) | 12 et 16 acceptés, jamais au-delà du compte |
| 9. Bilan | aucune trésorerie ni position négative ; banque = courtier au millième sur tous les comptes |

**Ce que le test a trouvé, et qui est corrigé.**
- Une salle de 5 places acceptait 21 joueurs : le nombre de membres était compté, puis l'entrée écrite, sans
  verrou entre les deux. Correction : verrou sur la salle.
- Le bureau et le carnet entre joueurs ne voyaient pas les réservations l'un de l'autre. L'argent n'était jamais
  dépensé deux fois (chaque moteur annule un ordre qu'il ne peut plus payer), mais une réservation n'en était pas
  une. Correction : une seule règle de réservation.
- Les points, le crédit et la dette d'un membre étaient relus sans verrou, puis réécrits : deux demandes simultanées
  pouvaient en perdre une. Correction : verrou sur le membre.
- Défaut fonctionnel révélé au passage : dans une salle, le crédit, la conversion de points et le remboursement
  échouaient toujours (« Portefeuille introuvable »), car ils passaient par le portefeuille de la salle hors de
  l'horloge de la salle. Correction : ils passent par la salle, comme les ordres.
- Créer une salle sans type (salle classique, par l'API) plantait. Corrigé.

## 10 quinquies. Les données personnelles

**Ce que demande le cahier des charges.** « La sécurité des données des utilisateurs est une priorité » ; le cahier
demande le « chiffrement des données sensibles » et la « protection des données utilisateurs » (§ 4).

**L'inventaire** est dans `docs/DONNEES_PERSONNELLES.md`. Pour chaque donnée stockée, il indique la finalité, qui
peut la lire, la durée de conservation et la protection. Il s'appuie sur la loi organique tunisienne 2004-63
(art. 10, 11, 18, 19, 23, 31, 32, 40, 42, 51 et 52, relus dans le texte), sur le RGPD (art. 5, 30, 32) et sur la
recommandation de la CNIL sur la journalisation (délibération 2021-122 : traces de connexion gardées de six mois à
un an).

**Ce qui était déjà en place.**
- Mots de passe en Argon2id.
- Jetons et codes de secours hachés.
- Secret de double authentification chiffré en AES-256-GCM.
- Adresse IP jamais stockée en clair, seulement son empreinte HMAC.
- Modèle d'ÉCHO local : aucune donnée personnelle ne sort de la machine.
- Aucune donnée bancaire réelle : l'argent est fictif.

**Ce que l'inventaire a révélé, et qui est corrigé.**
- Les autres joueurs voyaient le nom complet d'un membre de salle, et même son e-mail s'il n'avait pas de nom. Les
  classements des défis montraient aussi le nom complet. Désormais, partout : « Prénom N. », jamais l'e-mail
  (`privacy/PublicName`). La migration `V14__public_names.sql` a réécrit les noms déjà enregistrés. Sauvegarde
  avant : `backups/pif-platform-avant-noms-publics-2026-12-23.dump`.
- Les sessions, jetons, codes de secours utilisés et le journal de sécurité étaient gardés sans limite. Une purge
  passe chaque nuit (`privacy/RetentionService`) : 6 mois après la fin pour les traces de connexion (bas de la
  fourchette de la CNIL), 1 an pour le journal de sécurité (haut de la fourchette).

**Les droits de l'utilisateur** (loi 2004-63 art. 32 et 40 ; RGPD art. 15 à 17 et 20), dans Paramètres → Sécurité :
- **Exporter mes données** : un fichier JSON avec toutes les tables qui concernent le joueur, sans les secrets.
  Essai réel sur le compte démo : 41 rubriques, 434 Ko, aucun secret, export inscrit au journal.
- **Supprimer le compte** : avant, le compte était seulement marqué « suppression en attente », et rien ne terminait
  la suppression ; les conversations, commentaires et messages restaient. Désormais, l'effacement est immédiat, en
  une transaction : ordres en attente annulés, données personnelles supprimées, nom remplacé par « Joueur supprimé »
  partout, statut `DELETED` (migration `V15__account_erasure.sql`).
- Les deux actions redemandent le mot de passe : une session volée ne suffit pas.

L'historique des opérations de jeu reste, rattaché à un compte vide. Une règle de la base interdit de l'effacer, et
le rapprochement banque/courtier en dépend. Il est aussi partagé avec les autres joueurs, qui ont eu ce joueur pour
contrepartie. Anonyme, ce n'est plus une donnée personnelle (RGPD, considérant 26).

**Reste, avec le point « Traçabilité ».** L'adresse d'origine dans le journal des opérations d'argent.

## 10 sexies. Le contrôle d'accès

**Ce que demande le cahier des charges.** « Une gestion des rôles et des autorisations » (§ 4). La checklist
précise : un joueur ne peut ni lire ni modifier le portefeuille, la banque ou les ordres d'un autre ; les droits du
joueur, du meneur de jeu et de l'administrateur sont séparés.

**Les règles.**

| Qui | Peut | Contrôle |
|---|---|---|
| Visiteur sans jeton | Rien, sauf s'inscrire et se connecter | Jeton JWT signé exigé (`JwtAuthInterceptor`) → 401 |
| Joueur | Ses comptes, ses ordres, sa banque, ses conversations ÉCHO, ses sessions d'apprentissage, ses travaux d'actuariat, ses sessions de connexion | Chaque requête SQL filtre sur le joueur (`WHERE id = ? AND user_id = ?`) → 404 |
| Membre d'une salle | Lire la salle, trader avec le compte de la salle, écrire dans la discussion, voter | `requireMember` → 403 |
| Meneur de jeu (hôte ou animateur) | Démarrer, mettre en pause, terminer, avancer l'horloge, provoquer un krach ou un ordre massif, nommer les rôles | `requireHostOrFacilitator` → 403 |
| Administrateur | Utilisateurs, journal de sécurité, rapprochement bancaire, supervision | `assertAdmin` → 403 |

Pour les ressources d'un autre joueur, la réponse est 404 et non 403 : l'intrus n'apprend même pas que la ressource
existe (Conception, recommandation OWASP).

**Le test** (`security/AccessControlTest`). La vraie application tourne sur un port libre, sur une base jetable,
et reçoit de vraies requêtes HTTP avec de vrais jetons. Quatre personnes :
- Amira possède un compte, un ordre au carnet, des conversations ÉCHO, une session d'apprentissage, des travaux
  d'actuariat et une salle privée ;
- Bilel est un autre joueur ;
- Chiraz est membre de la salle d'Amira, sans en être l'hôte ;
- un visiteur n'a pas de jeton.

Les corps de requête sont valides, pour que le refus vienne du contrôle d'accès et non de la validation.

| Tentative | Essais | Réponse |
|---|---|---|
| Bilel sur le compte d'Amira (13 lectures, 7 écritures : ordre, annulation, retrait, options, turbos…) | 20 | 404 `PORTFOLIO_NOT_FOUND` |
| Bilel dépose un ordre au carnet au nom du compte d'Amira, ou annule son ordre | 2 | 404 |
| Bilel sur ÉCHO, l'apprentissage, l'actuariat et les sessions de connexion d'Amira | 24 | 404 |
| Bilel dans la salle privée (lire, écrire, trader, emprunter, entrer sans invitation) | 14 | 403 `NOT_A_MEMBER`, `INVITE_REQUIRED` |
| Bilel et Chiraz sur les 11 actions du meneur de jeu | 22 | 403 `HOST_REQUIRED` |
| Bilel sur l'administration (lectures, changement de rôle et de statut) | 11 | 403 |
| Sans jeton, ou avec un jeton falsifié | 8 | 401 |

Au total, 101 tentatives sont toutes refusées. Le test vérifie aussi qu'aucune n'a rien changé : l'ordre est
toujours ouvert, la session toujours active, l'argent intact, la salle toujours au salon d'attente. Sept contrôles
positifs montrent que les mêmes routes répondent bien à leur propriétaire : un refus est donc la règle, pas une
route cassée.

**Ce que la relecture a corrigé.** Dans une salle, « exécuter une proposition de comité » passait la proposition
à « approuvée » avant de vérifier que l'appelant avait le droit de l'exécuter. Le contrôle passe maintenant en
premier : rien n'est écrit pour quelqu'un qui n'a pas le droit.

**Ce que la relecture a trouvé et corrigé : le score des défis.** Le joueur saisissait lui-même ses « fonds propres
finaux », et le serveur les acceptait jusqu'à 20 fois le capital : n'importe qui pouvait se mettre en tête du
classement. Désormais, le score ne vient jamais du joueur (Conception, même règle que le reste du jeu : ce qui compte
est ce que le serveur a valorisé).
- **Rejoindre** ouvre un compte-titres dédié, « Défi : *titre* », avec exactement le capital du défi.
- Le joueur **trade** avec ce compte, comme avec n'importe quel autre.
- **Soumettre** n'envoie aucun chiffre. Le serveur lit le compte et fige le score : gain ÷ capital versé, où
  gain = valeur de marché − apports nets. Un versement en cours de défi ne gonfle donc pas le score.
- **Une seule soumission** : on ne choisit pas après coup son meilleur moment.

Migration `V16__challenge_accounts.sql` (le compte de chaque participant). Le test HTTP le vérifie : Bilel envoie
`finalEquity = 2 000 000`, le serveur l'ignore et lit 0 % sur son compte intact ; une seconde soumission est
refusée.

**Choix assumé.** Une salle **publique** se lit sans en être membre (spectateurs). Seule la salle privée est
fermée.

## 10 septies. Les secrets

**Ce que demande la checklist.** Aucun secret dans le code ni dans l'historique Git avant de créer le nouveau
dépôt ; les clés restent dans `backend/.env`.

**Le balayage.** Le script a lu les vrais secrets de `backend/.env` : clé de signature des jetons, deux poivres,
clé AES de la double authentification, clés Alpaca et d'actualités, mot de passe SMTP, mot de passe de la base. Il
les a cherchés partout, sans jamais afficher une valeur.

| Où | Fichiers lus | Résultat |
|---|---|---|
| Fichiers actuels (suivis, ou nouveaux et non ignorés) | 3 968 | Aucun secret |
| Tout l'historique Git (toutes branches) | 3 154 | 4 secrets encore en service |

Les quatre secrets trouvés dans l'historique sont la clé des jetons, les deux poivres et la clé de double
authentification. Ils apparaissaient dans un ancien fichier `apps/api/.env.avant-modif` commité, et dans d'anciens
tests de l'ancien stack : la configuration utilisait encore des valeurs de test publiées. Les clés Alpaca n'ont
jamais été commitées. Le mot de passe de la base apparaît dans deux anciens scripts de l'historique.

**Ce qui est corrigé.**
- **Les quatre secrets exposés sont changés** : nouvelles valeurs aléatoires (`secrets.token_urlsafe(48)`, et
  `token_hex(32)` pour la clé AES). Aucun joueur n'avait activé la double authentification : changer sa clé ne
  bloque personne. Les sessions ouvertes sont fermées, ce qui est attendu. Une copie de l'ancien fichier est dans
  `backups/`, ignoré par Git.
- **Le serveur refuse de démarrer avec un secret faible.** Chaque secret doit faire au moins 32 caractères, soit
  les 256 bits que la RFC 7518 (§ 3.2) impose à une clé HS256 (Imposé). La clé AES doit faire exactement 64
  caractères hexadécimaux, soit 32 octets pour AES-256. Avant, une valeur vide était refusée, mais pas une valeur
  courte.
- **Trois réglages hérités de l'ancien stack sont retirés** de `.env` et de `.env.example`
  (`AUTH_TOKEN_RETENTION_DAYS`, `AUTH_AUDIT_RETENTION_DAYS`, `ACCOUNT_PENDING_DELETION_DAYS`). Le code ne les lisait
  pas, et ils annonçaient des durées différentes des vraies (§ 10 quinquies).

**Les tests.**
- `SecretsInRepositoryTest` refait le balayage à chaque lancement de la suite, sur tout ce que Git prendrait. Il
  vérifie aussi que `.env` et `backups/` sont ignorés. Essai : un fichier piège contenant le mot de passe de la base
  a bien fait échouer le test, avec le nom de la clé et du fichier, sans la valeur.
- `ConfigTest` vérifie qu'un secret de 31 caractères ou une clé AES mal formée arrêtent le serveur.

**Pour le nouveau dépôt.** L'historique actuel garde les anciens secrets (désormais inutiles) et toute la trace de
l'ancien stack. Le nouveau dépôt doit donc partir d'un historique neuf, à partir des fichiers actuels, que le test
garantit propres, plutôt que de pousser l'historique existant.

## 10 octies. Les avis signés

**Ce que demande la checklist.** Chaque avis du courtier à la banque est idempotent (fait, § banque) et signé.

**Le principe (Imposé).** Un sceau HMAC-SHA256 (RFC 2104, FIPS 198-1) est calculé sur tous les champs de l'avis :
identifiant, compte-titres, titulaire, devise, nature, montant, date de valeur, libellé. Le courtier et la banque
partagent une clé, `BANK_ADVICE_HMAC_KEY`, qui reste dans `.env` et n'entre jamais dans la base. C'est le procédé
de SWIFT entre un back-office et son interface SWIFT (« Local Authentication », HMAC-SHA256 à clé bilatérale). La
clé fait au moins 32 octets : la RFC 2104 (§ 3) déconseille fortement une clé plus courte que la sortie de SHA-256.

**Ce que fait la banque.**
- Elle **refuse un avis dont le sceau est faux** (`BANK_SIGNATURE_INVALID`), avant toute écriture, pas même
  l'ouverture du compte. Un avis modifié après coup, ou scellé avec une autre clé, est donc refusé.
- Elle **garde le sceau avec la ligne** du relevé. Un avis reçu deux fois avec le même sceau compte une fois ; le même
  identifiant avec un autre contenu est refusé.
- La comparaison se fait en temps constant (`MessageDigest.isEqual`).

**Ce que fait le rapprochement.** Chaque soir, il recalcule le sceau de chaque ligne de la banque. Il compte les
sceaux valides, les lignes antérieures aux sceaux, et liste les lignes dont le sceau est faux. Une seule ligne fausse
suffit à rendre le rapprochement non équilibré.

**Pourquoi c'est utile alors que la banque tourne dans la même application.** La base refusait déjà toute
modification et tout solde incohérent (§ banque). Il restait un cas : quelqu'un qui peut écrire dans la base ajoute
une ligne qui suit correctement le solde précédent. La base l'accepte, mais sans la clé il ne peut pas la sceller :
le rapprochement la signale. Une ligne sans sceau est refusée par la base elle-même (contrainte `entries_signed`).
Et l'interface est prête pour une banque distante : l'avis et son sceau suffisent.

**Les lignes d'avant (Conception).** Les 66 lignes écrites avant la migration V17 n'ont pas de sceau. Le relevé est
en ajout seul : on ne les réécrit pas. La contrainte est posée `NOT VALID` (PostgreSQL) : elle s'applique à toute
nouvelle ligne, sans toucher aux anciennes. Le rapprochement les compte à part (« avant les sceaux »).

**Les tests.**
- `AdviceSignatureTest` (5 tests) : un même avis donne toujours le même sceau ; changer n'importe lequel des 8 champs
  le casse ; une autre clé donne un autre sceau ; une clé de 31 octets est refusée.
- `BankDatabaseTest`, sur une base jetable : un avis au sceau absent, vide, faux, d'une autre clé, ou modifié après
  scellement est refusé sans rien écrire. Une ligne insérée directement en SQL avec un faux sceau est acceptée par la
  base mais signalée par le rapprochement, qui n'est plus équilibré. Une ligne sans sceau est refusée par la base.
  Les avis scellés par le courtier se revérifient au rapprochement.

## 10 nonies. Le journal infalsifiable

**Ce que demande la checklist.** Le relevé de la banque est déjà en ajout seul : la base refuse `UPDATE`, `DELETE`,
`TRUNCATE` et tout solde qui ne suit pas le précédent. Restait la chaîne de hachage.

**Ce que les garde-fous ne couvraient pas.** Ces protections sont des déclencheurs et des contraintes. Le
propriétaire de la base peut les désactiver (`ALTER TABLE … DISABLE TRIGGER`), retirer une ligne, renuméroter la
suivante et corriger son solde. Les sceaux des avis (§ 10 octies) ne le voient pas : un sceau couvre l'avis, pas sa
place dans le relevé.

**Le principe.** C'est la chaîne de hachage à clé des journaux infalsifiables (Schneier et Kelsey, *Secure audit
logs to support computer forensics*, ACM TISSEC 1999 ; Crosby et Wallach, USENIX Security 2009).
- Chaque ligne porte un **maillon** : le HMAC-SHA256 du maillon précédent et de toutes les colonnes de la ligne
  (numéro, avis, nature, montant, solde, date, sceau, libellé).
- Il y a **une chaîne par compte**. Le compte est déjà verrouillé pendant l'écriture, donc deux écritures sur des
  comptes différents ne s'attendent pas.
- La clé, `BANK_LEDGER_KEY`, **appartient à la banque seule** (Conception). Le courtier ne l'a pas, et elle n'entre
  jamais dans la base. Sans elle, on ne peut pas recalculer les maillons après une modification.

**Ce que fait le rapprochement du soir.**
- Il parcourt la chaîne de chaque compte depuis sa première ligne. Toute ligne retirée, déplacée ou réécrite casse
  les maillons qui suivent, et il signale le premier numéro cassé du compte.
- Il produit aussi une **empreinte du relevé** : le SHA-256 du dernier maillon de chaque compte. Elle est écrite
  chaque soir dans le journal du serveur, hors de la base. Si quelqu'un coupe la fin du relevé, l'empreinte revient
  à une valeur passée : on le voit en la comparant au journal.

**Les lignes d'avant (Conception).** Les 66 lignes écrites avant la migration V18 (22 comptes) n'ont pas de
maillon : le relevé est en ajout seul, on ne les réécrit pas. Le premier maillon d'un compte est calculé en
**rejouant ses lignes anciennes**, il les couvre donc aussi. La contrainte `entries_chained` est `NOT VALID` : toute
nouvelle ligne doit porter son maillon.

**Les tests, sur base jetable.** Chaque test joue un propriétaire malveillant qui désactive les déclencheurs :
- il retire la ligne 2 sur 3, renumérote la 3 et corrige son solde. Les sceaux sont tous bons et les soldes se
  suivent, mais la chaîne est signalée cassée à la ligne 2 ;
- il réécrit un montant et tous les soldes après lui : la chaîne casse à la ligne réécrite ;
- il modifie une ligne ancienne, sans maillon : la rupture se voit au premier maillon qui l'a rejouée ;
- l'empreinte change à chaque nouvelle ligne et reste stable sinon.

`LedgerChainTest` (4 tests) : chaque maillon dépend du précédent et de chaque colonne ; le rejeu redonne le dernier
maillon ; une autre clé donne d'autres maillons ; une clé de 31 octets est refusée.

**Limite honnête.** Celui qui détient à la fois la base et la clé de la banque peut tout réécrire. C'est pourquoi la
clé reste hors de la base, et l'empreinte est écrite dans un journal séparé. Le journal du courtier
(`portfolio_cash_entries`) n'est pas chaîné lui-même : chacune de ses lignes doit correspondre à une ligne de la
banque, qui l'est, et le rapprochement compare les deux.

## 10 decies. La traçabilité des opérations d'argent

**Ce que demande le cahier des charges (§ 4).** Chaque opération d'argent est tracée : qui, quand, depuis quelle
adresse. L'administrateur peut consulter cette trace.

**Ce qui existait.** Un journal d'audit (`audit_events`) et sa page d'administration, mais pour la sécurité
seulement : connexions, rôles, statuts. Aucun mouvement d'argent n'y était écrit, et aucune adresse.

**Un seul point de passage.** Tout mouvement d'argent passe par `TradingRepository.insertCashEntry` : capital initial,
versement, retrait, achat, vente, dividende, turbo, option, carnet entre joueurs, capital d'une salle. C'est là que la
trace est écrite (`audit/MoneyTrail`), une ligne `CASH_MOVEMENT` par mouvement :

| Question | Ce qui est écrit |
|---|---|
| Qui | Le joueur connecté dont la requête a causé le mouvement (`actor_user_id`). Le titulaire du compte-titres est le sujet. Sans requête (dividende versé par l'horloge du jeu, ordre exécuté plus tard par le moteur), l'origine est `SYSTEM`. |
| Quand | L'heure réelle de l'écriture, et la date de valeur sur l'horloge du jeu. |
| Depuis où | L'adresse en **empreinte** HMAC avec le poivre du serveur, la même que celle des sessions, et l'identifiant de session (qui mène à l'appareil). L'adresse elle-même n'est jamais écrite : c'est une pseudonymisation (RGPD art. 4 § 5). |
| Quoi | Compte-titres, nature, montant, devise, identifiant de l'avis bancaire, exécution, requête. |

**Choix de conception.**
- **La trace est écrite dans la même transaction que le mouvement.** Contrairement au reste de l'audit, un échec ici
  n'est pas ignoré : il annule le mouvement. Il n'y a donc pas de mouvement sans trace, ni de trace sans mouvement.
- **Les refus sont tracés aussi** (`CASH_MOVEMENT_REFUSED`, résultat « refusé »). Cela couvre les refus de la banque
  et ceux du courtier : provision ou titres insuffisants, retrait sur un PEA. Le mouvement est annulé, puis le refus
  est écrit à part. Des refus répétés sont ce qu'on regarde pour repérer un abus.
- **L'administrateur voit une empreinte courte** de l'adresse (12 caractères). C'est assez pour voir que deux
  opérations viennent de la même adresse, pas plus. L'empreinte complète reste en base. La page « Journal d'audit »
  a deux raccourcis : « Mouvements » et « Refus ».
- **Durée** : la trace suit la règle du journal, 1 an (CNIL, délibération 2021-122), puis elle est effacée. Le
  mouvement lui-même reste dans le relevé du courtier et dans celui de la banque, qui sont en ajout seul et chaînés.
- **Export du joueur** : la trace figure dans « Exporter mes données », sans l'empreinte d'adresse, comme partout.

**Le test, en vraies requêtes HTTP** (`AccessControlTest`, base jetable). Bilel ouvre un compte de 5 000 DT, verse
1 000 DT, puis tente de retirer 999 000 DT.
- Il y a 2 lignes au journal du courtier et exactement 2 traces. Chacune donne Bilel, sa session, une empreinte
  d'adresse de 64 caractères hexadécimaux, sans l'adresse elle-même, la requête, et un avis qui existe à la banque.
- Le retrait refusé n'a laissé aucun mouvement, mais une trace « refusé » avec le motif `INSUFFICIENT_CASH`.
- L'administrateur lit les traces et voit l'empreinte courte, mais pas l'empreinte complète. Bilel reçoit un 403.

`PersonalDataDatabaseTest` vérifie que l'export n'emporte pas l'empreinte de la trace.

**Limite.** L'origine `SYSTEM` (dividendes, exécutions différées) n'est pas couverte par un test HTTP : ces
mouvements ne viennent d'aucune requête.

## 10 undecies. La fiche sécurité

**Ce que demande la checklist.** Un tableau menace → protection → preuve, aligné sur le Top 10 de l'OWASP, pour le
jury. Il se trouve dans [`docs/FICHE_SECURITE.md`](FICHE_SECURITE.md).

**Le cadre.** Le Top 10 OWASP **2025**, qui remplace l'édition 2021 : A01 contrôle d'accès, A02 configuration,
A03 chaîne d'approvisionnement, A04 cryptographie, A05 injection, A06 conception, A07 authentification, A08
intégrité, A09 journalisation et alerte, A10 conditions exceptionnelles.

**Ce que la relecture a montré.** Les contrôles d'accès, la banque et les données personnelles avaient leurs
preuves (§ 10 quinquies à decies). La connexion n'en avait pas : verrouillage, limite de débit, jetons falsifiés,
CSRF, en-têtes, injection, messages d'erreur. Tout cela était codé, mais rien ne le démontrait.

**Les preuves ajoutées.**
- `SecurityControlsTest` (8 tests, HTTP, base jetable). Chaque test vient de sa propre adresse, pour que les
  limites de débit d'un test ne gênent pas les autres :
  - le mot de passe est stocké en Argon2id avec les paramètres OWASP ;
  - un compte inconnu et un mauvais mot de passe reçoivent la même réponse ;
  - 8 échecs verrouillent le compte, même contre le bon mot de passe ;
  - la 11e connexion en une minute depuis une adresse reçoit 429, alors qu'une autre adresse passe ;
  - un jeton modifié, sans signature (`alg: none`), signé d'une autre clé ou expiré est refusé, et un jeton
    cesse de marcher dès la déconnexion. Le contrôle positif, les mêmes données re-signées avec la bonne clé,
    passe ;
  - un rafraîchissement venu d'un autre site est refusé (CSRF) ;
  - les en-têtes de sécurité sont présents, et CORS n'autorise que le front ;
  - les injections SQL à la connexion sont sans effet, et un champ en trop (`role: ADMIN`) est refusé ;
  - aucune erreur ne laisse voir de pile d'appels, de SQL ou de nom de classe.
- `AuditServiceTest` : aucun secret n'atteint le journal, même imbriqué.
- `npm audit`, le 24/12/2026 : 0 vulnérabilité dans les 16 dépendances livrées au navigateur, mais 20 alertes dans
  l'outillage de développement, dont 3 critiques (par exemple, le serveur de développement Vite 8.3.5 permettait
  l'exécution de code à distance). **Corrigées** :
  - Angular passe de 22.2.6 à 22.3.4 (tous les paquets alignés), et la compilation et la CLI à 22.3.2 ;
  - ESLint passe à 10.17.0, angular-eslint à 22.9.0, typescript-eslint à 8.77.0 ;
  - les dépendances indirectes sont mises à jour dans leurs bornes.

  Aucun changement de version majeure. Résultat : `npm audit` **0 vulnérabilité**, 378 tests front, lint, types et
  compilation au vert. L'ancien `package-lock.json` est gardé dans `backups/`.

  La commande `npm audit fix` échouait sur un faux conflit de dépendances, et une première mise à jour partielle a
  séparé `@angular/core` de `@angular/compiler`, ce qui a fait tomber les tests. Aligner tous les paquets Angular a
  corrigé le problème.

**Ce qui reste, dit honnêtement dans la fiche.** Les dépendances Java, pas encore passées à un analyseur. L'empreinte de la distribution Maven. Trois protections codées mais sans test dédié : le
rejeu du cookie, le 503 quand la base tombe, la double authentification imposée à l'administrateur en production.
Le HTTPS, qui relève du déploiement.

## 10 duodecies. L'IA de prédiction sur les vraies séances (§3.4.1)

**Avant.** Les deux modèles (régression linéaire et gradient boosting) apprenaient sur une série de prix inventée.
**Maintenant**, ils apprennent sur les vraies séances des trois marchés rejoués et ne lisent jamais rien après la date
de jeu.

**Le protocole : un modèle par année (walk-forward).** Le modèle de l'année Y apprend sur les séances d'avant le
1er janvier de Y. La dernière séance de Y−1, dont la cible tombe en Y, est retirée (purge, López de Prado 2018,
ch. 7). Le dernier cinquième de ces séances, dans l'ordre du temps, sert à l'arrêt anticipé. Le modèle est jugé sur
l'année Y, qu'il n'a jamais vue.

**Dans le jeu.** Pendant une séance de jeu, la clôture du jour n'est pas encore connue. Le modèle de l'année de jeu
prédit donc la séance à partir des clôtures d'avant, et l'écran ne montre que les scores des années précédentes.
Le résultat réel de la séance n'est jamais affiché (avant, la route `predictions/latest` le donnait). Les modèles sont
entraînés en arrière-plan au démarrage du serveur, en un peu plus d'une minute.

| Paramètre | Valeur | Statut |
|---|---|---|
| Données | BVMT 2018-2026 (88 titres), CAC 40 depuis fin 2024 (40), Dow Jones 2018-2026 (30, SPY écarté) | Mesuré |
| Cible | Rendement de la séance suivante ; dividende rajouté à Tunis, seul marché où la base le connaît | Mesuré |
| Opération sur titres à Tunis | Variation impossible sous le seuil statique (6 % + deux pas de cotation) : pas de rendement de marché | Imposé (règles BVMT) |
| Variables | Rendements 1 et 5 jours, volatilité 10 jours, momentum 20 jours, écart à la moyenne 20 jours, volume relatif | Conception |
| Univers | Titre échangé sur au moins 90 % des 63 séances passées ; décidé avec le passé seul, donc sans biais du survivant | Conception (comptes mesurés : 29 à 45 titres tunisiens par an) |
| Échantillon | Ne dépend pas de ce que fait le titre le lendemain : une séance sans échange compte comme un rendement nul | Conception |
| Apprentissage minimal | 150 séances avant l'année ; sinon l'écran dit pourquoi au lieu de deviner | Conception |
| Scores | R² hors échantillon face à la moyenne d'entraînement (Campbell et Thompson 2008) ; bon sens comparé au sens majoritaire ; corrélation de rang quotidienne entre titres (Grinold et Kahn 2000) avec son t | Imposé (méthodes publiées) |
| Seuil d'un signal | t ≥ 3 (Harvey, Liu et Zhu 2016) et bon sens au-dessus du sens majoritaire : alors « modeste, indicatif » ; jamais plus pour un rendement d'une séance | Conception |

**Résultats mesurés** (`AiWalkForwardReport`, lecture seule de la base ; tableau complet dans
[IA_WALK_FORWARD.md](IA_WALK_FORWARD.md)) :

- **New York** : aucun signal. Le R² hors échantillon va de −1,5 % à +0,04 %, et le bon sens est égal à celui du
  sens majoritaire. C'est le résultat attendu sur un marché efficient.
- **Paris** : aucun signal non plus. Un seul modèle peut être jugé, celui de 2026, qui apprend sur 2025 seulement
  (R² hors échantillon 0,02 %).
- **Tunis** : un signal faible mais stable avec le gradient boosting. Chaque année de 2019 à 2026, le R² hors
  échantillon est positif (0,8 % à 5,6 %), le bon sens dépasse le sens majoritaire de 1,6 à 4,3 points, et la
  corrélation de rang vaut 0,09 à 0,17, avec un t de 7,7 à 15,8. La régression linéaire, elle, ne trouve rien.
  La variable qui porte le signal est le rendement de la veille. C'est l'autocorrélation connue des marchés peu
  liquides à limites de prix : la découverte du prix s'étale sur plusieurs séances (Kim et Rhee 1997 ; Lo et MacKinlay
  1990 pour les échanges non synchrones). Comme le rejeu de Tunis reproduit les vraies clôtures, ce trait existe aussi
  dans le jeu.

**Deux biais retirés pendant la mesure.**
- Une première version gardait un échantillon seulement si le titre s'échangeait le lendemain : c'était une
  information du futur. Une fois retirée, le résultat de Tunis tient.
- Le bon sens de 57 % de Tunis ne se compare pas à 50 %, mais à « toujours le sens majoritaire » (54 %), parce
  qu'à Tunis les baisses sont plus fréquentes que les hausses.

**Tests** (`AiServiceTest`, 12 tests sur trois années de séries de test) :
- chaque année n'apprend que sur les années d'avant, avec la purge ;
- les variables d'une séance ne changent pas quand on modifie les séances suivantes ;
- réécrire le futur ne change ni le modèle ni la prédiction ;
- la prédiction porte sur la séance de jeu, à partir des clôtures d'avant, sans résultat réel ;
- seuls les scores des années passées sont montrés ;
- sans assez d'historique, le service le dit au lieu de deviner ;
- un titre peu échangé est écarté, et un titre qui s'arrête plus tard est gardé jusque-là ;
- à Tunis, un saut au-delà du seuil statique est traité comme une opération sur titres, et le dividende est rajouté ;
- l'identité de Shapley est respectée.

**Reste, hors de ce point.** L'agent de trading (§3.4.2) est traité au §10 terdecies, l'analyse des sentiments
(§3.4.3) au §10 quattuordecies.

## 10 terdecies. L'agent de trading (§3.4.2)

**Avant.** Aucun agent ne jouait : l'« agent » se contentait de proposer un ordre au joueur. **Maintenant**, un agent
a son propre portefeuille de 100 000 (dans la monnaie du marché) et joue dans le rejeu des trois marchés, à côté du
joueur. Il ne touche jamais à l'argent du joueur : le joueur voit chaque décision, avec ses raisons, et choisit de la
suivre ou non (l'humain reste dans la boucle).

**Comment il joue.** Après chaque clôture, il classe les titres de l'univers selon le rendement que prévoit le modèle
walk-forward du §3.4.1, celui de l'année de la séance suivante. Ses ordres passent à l'enchère d'ouverture de la
séance suivante, avec le même `Engine.fillPrice` qu'un joueur : prix d'équilibre déplacé de κ√Q, arrêt au seuil en
vigueur, commission, taxes, retenue sur les dividendes. Son portefeuille ne dépend que des séances jusqu'à la date de
jeu. Il est recalculé depuis le 1er janvier de l'année de jeu, identique à chaque fois, et rien n'est stocké.

| Paramètre | Valeur | Statut |
|---|---|---|
| Prédiction | Gradient boosting walk-forward de l'année de la séance (§3.4.1) | Mesuré |
| Exécution | Enchère d'ouverture de la séance suivante, prix et seuils du rejeu, quantité limitée par la liquidité du carnet | Imposé (règles du moteur, les mêmes que pour un joueur) |
| Coûts | Commission 0,25 % (minimum 0,5) ; TTF à Paris (0,3 % puis 0,4 % au 1er avril 2025) ; frais SEC à New York ; retenue de 10 % sur les dividendes à Tunis | Imposé |
| Achat | Si le rendement attendu dépasse le coût aller-retour : deux commissions, taxes, et deux fois l'impact κ√Q d'une ligne | Conception |
| Vente | Dès que la séance suivante n'est plus attendue en hausse : le coût de la vente sera payé de toute façon, il ne justifie pas de garder un titre attendu en baisse | Conception |
| Taille | 5 lignes au plus, un cinquième du portefeuille chacune (sous l'alerte de concentration de 35 % de la plateforme) | Conception |
| Références | Acheter et conserver l'univers à parts égales ; moyenne mobile de 50 séances, investi quand le cours est au-dessus (Brock, Lakonishok et LeBaron 1992) ; mêmes prix et mêmes coûts | Imposé (cahier des charges) |
| Mesures | Rendement, volatilité et Sharpe annualisés sur 252 séances (taux sans risque 0, affiché), perte maximale, ordres, rotation, frais, impact, dividendes | Conception |

**Résultats mesurés** (`AgentReport`, lecture seule de la base ; tableau complet dans
[AGENT_TRADING.md](AGENT_TRADING.md)). Chaque année est jouée avec le modèle qui ne l'avait jamais vue.

- **Tunis** : l'agent bat « acheter et conserver » en 2019 seulement (+5,8 % contre −7,7 %). De 2020 à 2026, il fait
  moins bien (par exemple +12,3 % contre +38,7 % en 2025). Il n'est investi qu'une partie du temps, donc sa
  volatilité et sa perte maximale sont le plus souvent plus faibles (pas en 2025 ni en 2026 pour la volatilité), mais
  son Sharpe ne dépasse celui de la référence qu'en 2019.
  La moyenne mobile perd de l'argent six années sur huit : avec 640 à 820 ordres par an, les frais et l'impact
  emportent tout.
- **New York** : l'agent trade peu. En 2021, 2024 et 2026, aucune prédiction ne dépasse le coût aller-retour de 0,51 %
  et il reste en liquidités. Il fait moins bien qu'« acheter et conserver » chaque année.
- **Paris** : une seule année peut être jouée (2026) ; aucune prédiction ne paie le coût (0,55 % à 1 % avec la TTF),
  donc l'agent ne passe aucun ordre.

**Ce que ça montre.** Un signal statistiquement significatif n'est pas une stratégie rentable. À Tunis, le signal
de la veille est réel (t de 7 à 16), mais il vaut quelques dixièmes de pour cent par séance, et un aller-retour coûte
de 0,8 % à plus de 3 % une fois l'impact compté. C'est le résultat connu de la littérature : les profits apparents
des anomalies et des règles techniques disparaissent souvent une fois les coûts de transaction comptés (Bessembinder
et Chan 1998 pour les moyennes mobiles ; Lesmond, Schill et Zhou 2004 ; Novy-Marx et Velikov 2016). L'agent est
honnête : il ne trade que quand la prédiction paie le coût, et l'écran montre qu'il reste le plus souvent en
liquidités.

**À l'écran** (`/ai/agent`, lien depuis « Prévisions de marché ») :
- les trois portefeuilles depuis le 1er janvier de l'année de jeu, en courbes et en tableau ;
- les décisions pour la séance de jeu, avec leur raison et les trois contributions de Shapley qui pèsent le plus ;
- les titres écartés les mieux classés, avec leur coût aller-retour ;
- le journal des 20 derniers ordres, les positions et les années passées.

**Tests** (`AgentServiceTest`, 7 tests) :
- réécrire les séances à partir de la date de jeu ne change rien à ce que l'agent a fait ni à ce qu'il décide ;
- chaque ordre paie la commission d'un joueur, au prix d'enchère déplacé contre lui, et la trésorerie ne devient
  jamais négative ;
- l'agent n'achète que si le rendement attendu dépasse le coût aller-retour, vend dès qu'il n'attend plus de hausse,
  et ne tient jamais plus de 5 lignes ;
- quand les coûts dépassent tout gain attendu, il reste en liquidités, alors que les références paient les mêmes
  coûts et tradent ;
- « acheter et conserver » achète l'univers une fois, à parts égales, et le dividende est versé net de la retenue ;
- la moyenne mobile tient un titre seulement au-dessus de sa moyenne de 50 séances ;
- le rendement et la perte maximale sont lus sur les valeurs quotidiennes.

**Limite assumée.** À Paris et à New York, les dividendes ordinaires ne sont pas encore en base : la baisse du jour
de détachement est réelle, mais aucun dividende n'est versé, ni au joueur ni à l'agent. Les trois stratégies sont donc
comparées à égalité.

## 10 quattuordecies. Le ton des vraies nouvelles (§3.4.3)

**Avant.** L'« analyse des sentiments » notait huit titres inventés avec quinze mots français choisis à la main. Elle
ne lisait aucune vraie actualité et n'alimentait rien. **Maintenant**, elle lit de vraies nouvelles, avec un
dictionnaire publié. Elle est mesurée avant de servir, et elle ne lit jamais une nouvelle publiée après la dernière
clôture du jeu.

**Les données, mesurées le 24/12/2026.**
- Les nouvelles déjà collectées (472 titres, du 29/11 au 24/12/2026) ne citent aucune société et aucune n'est
  tunisienne.
- L'API gratuite de nouvelles d'Alpaca donne les nouvelles par société de New York, mais seulement depuis le
  29/04/2026.
- GDELT, la seule base gratuite avec un historique, a refusé nos requêtes.
- 10 842 nouvelles des 30 valeurs du Dow Jones (29/04 → 22/12/2026) ont donc été importées dans `market`, en ajout
  seul et après sauvegarde (`backups/pif-market-news-before-alpaca-news-2026-12-24.dump`). Seuls le titre, le lien,
  la date et les sociétés citées sont gardés (script `market-data/news/ingest-alpaca-news.mjs`). Alpaca range
  Alphabet sous GOOG (action C), alors que le Dow Jones tient GOOGL (action A) : c'est la même société.

| Paramètre | Valeur | Statut |
|---|---|---|
| Listes de mots | Loughran et McDonald (2011), dictionnaire 1993-2025 de l'université Notre-Dame : 354 mots positifs, 2 355 négatifs ; gratuit pour la recherche académique | Imposé (référence publiée) |
| Ton d'un titre | (positifs − négatifs) / (positifs + négatifs), 0 sans mot des listes (Henry 2008) | Imposé (formule publiée) |
| Négation | Un mot positif précédé de no, not, none, neither, never ou nobody à moins de trois mots ne compte pas (Loughran et McDonald 2011) | Imposé |
| Séance d'une nouvelle | La première dont la clôture (16 h à New York) vient après elle : publiée après la clôture ou un jour fermé, elle compte pour la séance suivante | Conception |
| Mesure | Corrélation de rang quotidienne entre titres ayant des nouvelles (au moins 5), moyenne testée par t = moyenne / (écart-type / √séances) (Fama et MacBeth 1973) | Imposé (méthode publiée) |
| Seuil pour peser sur un ordre | t ≥ 3 sur la séance suivante (Harvey, Liu et Zhu 2016), comme pour la prédiction | Conception |

**Résultat mesuré** (`SentimentReport`, lecture seule ; détail dans [SENTIMENT.md](SENTIMENT.md)). Sur 164
séances, 21 % des titres contiennent au moins un mot des listes.
- **Avec la même séance**, la corrélation de rang vaut 0,044 (t = 2,5). Le ton lit donc quelque chose de réel :
  les titres négatifs vont avec les baisses du jour (Tetlock 2007). Mais c'est faible.
- **Avec la séance suivante**, la corrélation vaut 0,009 (t = 0,6), et l'écart entre les rendements après une
  nouvelle positive et après une nouvelle négative n'est pas significatif (t = −0,4).

Le ton ne prédit donc pas la séance suivante, et par notre propre règle il ne commande aucun ordre de l'agent.
C'est le résultat attendu sur un marché liquide, où l'information d'un titre est intégrée au prix dans la journée.

**Ce qu'il alimente.**
- La page « Prévisions de marché » montre, pour la séance de jeu :
  - les vraies nouvelles connues à la dernière clôture, avec leur ton et les mots trouvés ;
  - la mesure ci-dessus, calculée seulement sur les séances déjà passées ;
  - une colonne « Ton des nouvelles » à côté de chaque prédiction.
- Les décisions de l'agent montrent les nouvelles du titre comme contexte pour le joueur. Elles ne sont pas une
  raison de l'agent.
- Ailleurs, l'écran dit pourquoi il n'y a rien :
  - à Tunis et à Paris, il n'existe pas de nouvelles par société en base ;
  - à New York, avant le 29/04/2026, aucune nouvelle n'est encore publiée à la date de jeu.

**Tests** (`NewsSentimentTest`, 6 tests) :
- le ton compte les mots des listes, avec la négation ;
- une nouvelle va à la première séance dont la clôture la suit (15 h 59, 16 h, samedi, après le calendrier) ;
- ajouter des nouvelles publiées après la dernière clôture ne change rien à ce qui est montré ni à la mesure ;
- avant la première nouvelle, et à Tunis, le service dit pourquoi il n'y a rien ;
- les nouvelles d'Alphabet rangées sous GOOG vont à GOOGL ;
- la mesure trouve un ton qui annonce la séance suivante (t > 10), et ne trouve rien dans le bruit (|t| < 3).

**Corrigé au passage.** L'assistant Écho disait encore que le modèle était « entraîné sur une série synthétique ».
Il lit maintenant le R² hors échantillon des années passées.

## 10 quindecies. Le stress test sur de vraies banques (§3.5.2)

**Avant.** Le stress test portait sur deux banques inventées, avec des seuils européens (coussin de conservation,
ratio de levier) que la Tunisie n'impose pas. **Maintenant**, il porte sur trois banques cotées à Tunis,
reconstituées à partir de leurs états financiers au 31/12/2025 publiés au CMF :
- BIAT, banque conventionnelle ;
- Attijari bank, banque conventionnelle, la seule des trois à publier son Tier 1 et son ratio de liquidité ;
- Wifak International Bank, la seule banque participative cotée.

La STB a été écartée : ses comptes ne donnent pas le montant des créances classées.

| Paramètre | Valeur | Statut |
|---|---|---|
| Bilan, résultat, créances classées | comptes au 31/12/2025 | Mesuré |
| LGD | couverture des créances classées : BIAT 82,2 %, Attijari 53,0 %, Wifak 45,9 % | Mesuré |
| PD | coût du risque 2025 / (LGD × crédits) : le scénario central redonne le coût du risque publié | Mesuré |
| Sensibilité des défauts | +0,0366 logit par point de PIB en moins, +0,267 par baisse logarithmique des actions ; taux : un an de retard (BCE, document de travail 1515, 75 pays dont la Tunisie) | Mesuré (panel externe) |
| Pondérations, risque opérationnel, Tier 1 ≥ 7 % | circulaire BCT 2018-06, art. 9, 10 et 17 | Imposé |
| Alpha des comptes d'investissement | 80 % (art. 49) | Imposé |
| Ratio de liquidité ≥ 100 %, taux de retrait | circulaire BCT 2014-14 ; dépôts à vue 12,16 %, pondérés par les déposants du secteur en 2025 | Imposé et Mesuré |
| Crédits / dépôts ≤ 120 % | circulaire BCT 2018-10 | Imposé |
| Titres d'investissement au coût | NCT 25 | Imposé |
| Épargne | suit le taux directeur, TRE à 1 point sous celui-ci | Mesuré |
| Crédits à taux variable, duration des bons du Trésor, part des pertes portée par les comptes Istithmar | 70 %, 4,5 ans, 1 − alpha | Conception |

**Pourquoi un panel externe.**
- La sensibilité a d'abord été mesurée sur la Tunisie : le logit du taux de créances classées du secteur, sur
  2010-2025, ne réagit ni au PIB ni au chômage (R² ≈ 0,003, tous les t < 1).
- Deux raisons :
  - en 2020, les reports d'échéances n'étaient pas comptés comme impayés ;
  - des radiations ont fait baisser le taux de créances classées (environ 1 milliard de DT en 2022).
- Une mesure nulle ne peut pas servir. On prend donc l'étude de la BCE, dont l'échantillon inclut la Tunisie.

**Le modèle face aux comptes publiés.**
- Sans choc, il redonne le résultat net de 2025 de chaque banque (385,3, 232,1 et 8,3 M DT) et son coût du risque.
- Pour Attijari, il recalcule un Tier 1 de 11,47 % contre 11,26 % publié, et un ratio de liquidité de 404 % contre
  469 %.
- L'écran montre ces écarts, et la provenance de chaque paramètre avec son statut.

**Ce que montrent les scénarios.**
- Wifak est la seule banque à franchir un seuil de la BCT :
  - Tier 1 à 6,22 % dans le scénario combiné sévère ;
  - ratio de liquidité à 97 % dans le choc de liquidité.
- Un choc de taux améliore la marge de BIAT et d'Attijari, grâce aux dépôts à vue non rémunérés. Il fait passer
  Wifak en perte : sa mourabaha est à marge fixe, mais elle doit rémunérer au taux du marché ses comptes
  d'investissement renouvelés.

**Changé à l'écran.**
- Trois banques au lieu de deux.
- Une comparaison par banque conventionnelle face à Wifak. Les notes sont ramenées à la taille de chaque banque :
  coût du risque en % des crédits, marge en % du scénario central.
- « CET1 » devient « Tier 1 », le terme de la circulaire.
- Le coussin et le ratio de levier sont retirés.
- Chaque profil montre :
  - le tableau des chiffres publiés et recalculés ;
  - la provenance de chaque paramètre.
- L'émulateur d'IA code la banque par deux indicateurs. Il atteint un R² de test de 0,995 sur la variation du
  Tier 1.

**Tests.**
- Côté serveur :
  - `StressEngineTest`, 18 tests : bilans équilibrés, résultat et coût du risque publiés redonnés, LGD et PD,
    pondérations, Tier 1 d'Attijari, mécanismes ;
  - `StressServiceTest`, 11 tests ;
  - l'émulateur.
- Écran : 14 tests.
- Suite serveur complète : 495 tests, 0 échec, 9 ignorés. Suite de l'écran : 381 tests au vert, lint propre.
- Détail dans [STRESS_TEST.md](STRESS_TEST.md).

## 10 sexdecies. Les devises et les matières premières (§2)

**Avant.** Le cahier des charges veut qu'on s'exerce sur « les actions, obligations, matières premières et devises ».
Seules les actions et les fonds étaient négociables. Le joueur avait des comptes en dinars, en euros et en dollars,
mais rien ne passait de l'un à l'autre. Le bureau proposait des filtres « Matières premières » et « Devises » qui
restaient vides.

**Les devises : un change entre les comptes, fait par la banque.** Un résident tunisien ne spécule pas sur le
dinar : il change de l'argent auprès de sa banque, « intermédiaire agréé ». La plateforme fait la même chose. Le
joueur choisit un compte d'arrivée dans une autre devise et un montant ; la banque cote, puis convertit.

| Paramètre | Valeur | Statut |
|---|---|---|
| Cours de référence | cours moyen du marché interbancaire publié par la BCT pour le jour rejoué (série PL203130, 2 266 jours, 2017-2026) ; euro contre dollar : le croisé des deux | Mesuré |
| Fourchette | 15 pips entre achat et vente, l'écart maximal qu'un teneur de marché peut afficher sur EUR/TND et USD/TND (circulaire BCT 2016-01, art. 17) | Imposé |
| Commission | 2 ‰ du montant converti (tarif général BTK au 16/06/2025, « achat et vente de devises ») | Mesuré |
| Calendrier | un cours par jour de jeu, rejoué en boucle sur les jours publiés, comme chaque marché sur son propre calendrier | Conception |
| Arrondi | le montant crédité est arrondi au millième inférieur | Conception |

La BCT publie ses cours « à titre indicatif » (même circulaire, art. 14) : ni acheteur ni vendeur. La fourchette et la
commission font le prix de la banque. Exemple, cours du 22/12/2026 (1 $ = 3,13363 DT) : 1 000 DT donnent 2 DT de
commission, puis 998 DT au cours vendeur de 3,13438, soit 318,404 $. La fourchette coûte 0,076 $, la commission environ
0,64 $. Un aller-retour perd environ 0,4 %, jamais moins.

**Sécurité du flux.** Une conversion, ce sont deux mouvements d'argent et un avis de change, dans une seule
transaction :
- les deux comptes sont verrouillés dans un ordre fixe, pour que deux conversions croisées s'attendent au lieu de se
  bloquer ;
- le courtier vérifie sa propre comptabilité : espèces libres, règles du PEA, plafond des apports ;
- la banque est consultée avant le débit, puis informée des deux mouvements par des avis scellés ;
- si la banque refuse, rien n'est écrit, ni le débit, ni le crédit ;
- le joueur confirme le cours qu'il a vu : si le cours du jour a changé entre le devis et la confirmation, la
  conversion est refusée ;
- l'avis de change est en ajout seul, comme le relevé ; la base refuse un cours appliqué meilleur que le cours moyen,
  une conversion d'une devise vers elle-même ou d'un compte vers lui-même.

**Les matières premières : des fonds cotés à New York.** Il n'y a pas de bourse de matières premières à Tunis. Un
particulier s'y expose sur un compte-titres en achetant un fonds coté. Six fonds de NYSE Arca, un par famille :
or (GLD), argent (SLV), pétrole WTI (USO), gaz naturel (UNG), cuivre (CPER), panier agricole (DBA). L'or et l'argent
sont détenus en métal ; les autres fonds roulent des contrats à terme. Ils sont rejoués comme SPY, sur les 2 256 vraies
séances 2018-2026 (Alpaca, importées après sauvegarde), avec les règles américaines. Les six sont en Tier 1 du plan
LULD (liste du 01/07/2026) : bande de ± 5 %, celle du rejeu. Les divisions sont confirmées par les cours : USO 1 pour 8
le 29/04/2020 (le mois du pétrole négatif), UNG 1 pour 4 en 2018 et en 2024.

Un fonds reste un fonds : sa classe est « Fonds », et l'écran le range aussi sous « Matières premières », ce à quoi
il expose. Limites assumées :
- on achète une part du fonds, pas la matière ;
- pas de contrats à terme : il faudrait un dépôt de garantie, des appels de marge et des échéances, et Alpaca ne
  fournit pas leur historique gratuitement ;
- pas de fonds de matières premières dans la salle Direct, qui garde ses 31 valeurs mesurées.

**Corrigé au passage.**
- Le filtre « Devises » est retiré : une devise se change à la banque, elle ne se négocie pas comme un titre.
- La recherche par classe « Matières premières », « Obligations » ou « Devises » faisait échouer la requête en base
  (classe absente du type énuméré) ; elle répond maintenant, éventuellement par une liste vide.
- Le message « provision insuffisante » écrivait « DT » sur un compte en euros ou en dollars, sans accents.

**Obligations.** Elles figurent aussi au §2 et restent non négociables : c'est le point suivant de la checklist.

**Tests.**
- Côté serveur :
  - `ForeignExchangeTest`, 12 tests : règles citées, exemples calculés à la main dans les deux sens, croisé
    euro-dollar, un aller-retour ne gagne jamais, cours appliqué jamais meilleur que le cours moyen, calendrier en
    boucle ;
  - `BankDatabaseTest`, 3 tests de plus sur une base jetable : les deux comptes débité et crédité concordent avec la
    banque, un débit refusé n'écrit aucun des deux côtés, un avis incohérent est refusé, l'avis est en ajout seul ;
  - scripts d'import : `ingest-bct.test.mjs`, 4 tests.
- Écran : 9 tests (cours du jour, comptes proposés, devis, conversion, refus).
- Suite serveur complète : 513 tests, 0 échec, 9 ignorés. Écran : 388 tests au vert, lint propre.
- Vérifié en vrai : 100 DT convertis en 33,497 $ au cours BCT du jour rejoué. Les deux comptes concordent avec la
  banque. Les prix des six fonds tombent dans la fourchette réelle de la séance rejouée.

## 10 septdecies. L'audit des modules plus anciens que les trois marchés

**La question.** Les premiers modules (tableau de bord, backtest, risque, IA, administration) ont été écrits quand la
plateforme tournait sur sept titres fictifs et sur la date réelle. Depuis, le jeu rejoue de vraies séances : un jour
de jeu égale un jour réel, mais le cours affiché est celui d'une séance passée (Tunis rejoue aujourd'hui le
25/05/2023). Chaque module doit donc lire les cours rejoués et ne jamais montrer une donnée que le jeu n'a pas encore
atteinte.

**Ce qui était faux, et ce qui est corrigé.**
- **Backtest.** La fin de la fenêtre était bornée par l'horloge réelle : un test lancé aujourd'hui lisait des
  clôtures de 2024 à 2026, que le joueur n'a pas encore vues dans le jeu. Il proposait aussi en premier les titres
  fictifs. Désormais :
  - la fenêtre s'arrête, pour chaque titre, à la veille de la séance que son marché rejoue (Conception : la clôture
    du jour n'est connue qu'à la fin de la séance) ;
  - un titre fictif est refusé avec un message clair ;
  - la date de début par défaut est le début de l'historique (2018) ;
  - les textes décrivent la vraie convention du moteur : signal à la clôture, exécution à la clôture suivante.
  Vérifié en vrai : achat-conservation sur BIAT du 04/01/2021 au 24/05/2023, 605 séances.
- **Tableau de bord.** Le serveur envoie la VaR et l'ES en dinars ; l'écran les affichait comme des fractions
  (« 21 725 % »). Ils s'affichent maintenant en montant, suivis de leur part des avoirs : « 217,25 DT (2,3 %) ».
- **Page Marchés.** Elle affichait la date de la dernière cotation en base (par exemple 29/10/2026), une date
  future pour le jeu. Elle est retirée.
- **Libellés.** « Prix simulés fictifs » (Risque), « cours fictifs » (Stratégies) et « clôtures fictives »
  (Backtest) décrivent désormais les séances réelles rejouées. Le contrôle pré-ordre de la page Risque propose BIAT
  au lieu d'un titre fictif.
- **Conventions des classes d'actifs.** Elles disaient « prévu » pour les matières premières et les devises, déjà
  faites. Elles décrivent maintenant l'état réel, obligations comprises (en attente des fiches de la BVMT).
- **Code mort.** Deux branches visaient des titres absents de la base (TNDB, une obligation notionnelle, et EURT, une
  paire synthétique), ainsi que `BondValuation`, remplacé par `BondPricer`. Elles sont retirées.
- **Administration.** Le catalogue retombait sur la liste fictive quand la base était vide ; il montre maintenant
  une table vide, jamais une liste inventée. Les titres réels passent avant les anciens titres fictifs.

**Ce qui était déjà cohérent.** L'IA, l'agent et l'explicabilité lisent la séance de jeu et s'entraînent avant elle
(§10 duodecies et terdecies). Le ton des nouvelles, le stress test et les défis sont cohérents eux aussi. Les
FinStories et l'actuariat annoncent leurs hypothèses fictives à l'écran.

**Les sept anciens titres fictifs suspendus.** CTB, MDX, OLV, SFX, TEK, ATL et GOV étaient encore actifs en base.
Aucune position, aucun ordre ni aucune liste de suivi ne pointait sur eux. Après sauvegarde du schéma `market`, ils
sont passés « suspendus » et marqués non négociables, avec la raison inscrite dans leur fiche. Le script est
idempotent : la seconde exécution ne modifie aucune ligne. Ils ne sont pas supprimés, pour garder la trace des
anciennes parties. Le « ATL » du bandeau est le vrai titre de la BVMT (Arab Tunisian Lease), sous son nom usuel.
Aucun code ne les réactive au démarrage ; seule une reprise manuelle par l'administrateur le pourrait.

**Ce qui reste à trancher.**
- Les missions d'apprentissage sont écrites sur ces titres, avec des chocs scénarisés.
- Le fil d'actualités montre des nouvelles réelles de 2026 à côté d'une séance de 2023.
- L'espace « exemple » du tableau de bord, signalé comme tel à l'écran, utilise encore des titres fictifs.

**Tests.**
- Côté serveur, un test vérifie la fin à la veille de la séance rejouée et le marché de
  chaque titre.
- Côté écran : le backtest ne propose aucun titre fictif et lance sur le premier titre réel ; le tableau de bord
  affiche la VaR et l'ES en montant avec leur part, ou rien quand le serveur n'a pas de valeur.
- Suite serveur complète : 524 tests, 0 échec, 9 ignorés. Écran : 389 tests au vert, lint propre.

## 10 octodecies. L'administration (§5)

**La question.** Le cahier des charges demande que l'administrateur gère les données de marché, les actualités, les
modules de formation, les modèles d'IA, les scénarios de stress test, les paramètres des simulations et les
performances des joueurs. Une recherche préalable (`docs/recherche/Administration simulateur de marché.md`) a montré que
« l'administrateur » recouvre quatre métiers réels : l'animateur d'un simulateur de classe (RIT, StockTrak),
l'opérateur de marché qui ouvre et ferme la séance, l'exploitant technique qui surveille les tâches et les imports, et
le contrôleur qui relit les journaux. Six chantiers sur dix ont été retenus.

**Ce qui existait.** Les écrans géraient déjà les actualités, les missions, les modèles d'IA, les scénarios de stress
et les défis. Il manquait trois choses : un premier administrateur (aucun compte n'avait ce rôle et rien ne permettait
d'en créer un), une vue des performances des joueurs, et une visibilité sur ce qui tourne en arrière-plan. Le réglage
« Profondeur » n'était lu par aucun moteur : il est retiré.

**Ce qui est fait.**
- *Premier administrateur.* `ADMIN_BOOTSTRAP_EMAIL` désigne au démarrage un compte vérifié, seulement s'il n'existe
  encore aucun administrateur. La promotion est inscrite au journal ; l'adresse n'est jamais écrite dans les logs.
  C'est un choix de conception : l'administrateur est un compte distinct du joueur de démonstration (moindre
  privilège).
- *Séance des marchés.* L'opérateur ferme ou rouvre Tunis, Paris ou New York, avec un motif d'au moins 5 caractères
  affiché aux joueurs, après avoir ressaisi son mot de passe. Pendant la fermeture, aucun nouvel ordre n'est accepté,
  les ordres en attente sont gelés, les annulations restent possibles, et l'avis s'affiche sur le bureau. La salle
  « Direct » n'est pas concernée : ses cours sont réels. Imposé : la séance est du ressort de l'entreprise de marché
  (BVMT, règlement général art. 87 ; Euronext, règle 4403 ; NYSE, règle 7.12). Les décisions sont conservées en ajout
  seul (`market_session_events`).
- *Performances des joueurs.* Le tableau est en lecture seule et sous pseudonyme (`J-` suivi de six caractères tirés
  de l'identifiant). Il donne, pour chaque portefeuille :
  - la valeur et le gain sur apports nets ;
  - le rendement pondéré dans le temps, où un apport ne compte pas comme performance ;
  - la perte maximale depuis un sommet ;
  - les ordres (dont refusés) et les exécutions ;
  - la dernière transaction et la dernière activité.

  Tout est calculé sur les valorisations déjà enregistrées : lire ce tableau ne rejoue ni ne modifie aucun
  portefeuille. Son export CSV est inscrit au journal d'audit et protégé contre l'injection de formules. Conception :
  la performance n'a pas besoin de l'identité (RGPD, art. 25).
- *Supervision en arrière-plan.* Chaque exécution d'une tâche automatique est inscrite dans `job_runs`, sans réécriture
  possible. Sont concernés :
  - le rapprochement bancaire, planifié ou manuel ;
  - l'import des nouvelles ;
  - la purge de conservation ;
  - l'entraînement des modèles au démarrage ;
  - la vérification de nuit du journal d'audit.

  Chaque ligne donne le déclencheur, la durée, le statut et les volumes traités. L'écran montre aussi la fraîcheur de
  chaque marché (séance rejouée, séances stockées, dernier import), du flux Direct (lu dans son cache, sans appel au
  fournisseur) et des nouvelles. Les alertes portent sur des symptômes et indiquent chacune leur seuil :

  | Alerte | Seuil (Conception) |
  |---|---|
  | Tâche en échec | deux échecs de suite ; un échec isolé peut être passager |
  | Écart au rapprochement | le moindre écart |
  | Rapprochement en retard | 26 h, soit une nuit plus deux heures |
  | Import non abouti | dernier lot d'une source en échec |
  | Cours Direct anciens | 15 min sans transaction pendant la séance de New York |
  | Actualités | 24 h sans collecte |
  | Journal d'audit | rupture de chaîne, ou tête qui recule |
- *Rôles séparés.* Les droits sont rangés dans une seule matrice (`StaffRole`), appliquée côté serveur sur chaque
  route ; l'écran ne fait que griser ce que le rôle ne peut pas faire.

  | Rôle | Ce qu'il fait |
  |---|---|
  | Administrateur | comptes et rôles, référentiel des instruments, modèles d'IA, plus tout ce que fait l'animateur |
  | Animateur | séances, actualités, missions, scénarios, défis, performances sous pseudonyme ; ne voit ni compte ni e-mail |
  | Auditeur | lit le journal d'audit, les tâches, les alertes et le rapprochement ; ne modifie rien |

  Imposé : qui contrôle n'est pas qui agit (NIST SP 800-53, AC-5). Les trois rôles exigent la double authentification
  (OWASP ASVS 5.0, 6.3.3).
- *E-mail masqué.* Les écrans d'administration montrent `n•••@domaine`. « Révéler » demande un motif, réservé à
  l'administrateur, et la consultation est inscrite au journal (`PII_VIEW`), motif compris, adresse exclue. Imposé :
  la lecture d'une donnée personnelle se trace comme sa modification (CNIL, recommandation 2021-122, § 6 ; loi
  2004-63, art. 19).
- *Journal d'audit en ajout seul et chaîné.* La base refuse `UPDATE` et `TRUNCATE` sur `audit_events`, ainsi que
  `DELETE` avant un an, la durée de conservation. Chaque ligne porte le maillon de la précédente et le sien,
  HMAC-SHA256 de toutes ses colonnes, selon la construction déjà utilisée pour le relevé bancaire. La clé reste hors de
  la base. La vérification, affichée dans la supervision, détecte une ligne réécrite, retirée ou déplacée. Elle accepte
  la purge des plus anciennes, puisqu'elle part de la plus ancienne ligne gardée. Une fin de journal retirée se voit
  aussi : la vérification de nuit note la tête de chaîne dans le journal des tâches. Les 415 lignes écrites avant le
  chaînage sont comptées à part. Imposé : CNIL 2021-122, § 7 (pas d'écrasement) et § 12 (journaux protégés).

**Vérifié en direct.**
- Les migrations V22 à V25 sont appliquées, après sauvegarde du schéma `platform`.
- La base refuse la modification d'une ligne d'audit, puis sa suppression.
- Une connexion échouée produit la ligne n° 416, chaînée depuis l'origine. Son maillon, recalculé hors du serveur à
  partir de la base et de la clé, est identique.
- Le journal des tâches s'est rempli dès le démarrage : entraînement des modèles, import des nouvelles. Ce dernier est
  « partiel », car une source sur trois répond 402.

**Limites.**
- L'écran d'administration n'a pas pu être parcouru, faute de compte administrateur : il faut d'abord désigner
  `ADMIN_BOOTSTRAP_EMAIL`.
- Sans `AUDIT_CHAIN_KEY`, la clé de la chaîne est dérivée du poivre des adresses, sous une étiquette propre (NIST
  SP 800-108).
- Chantiers non faits (7 à 10 de la recherche) :
  - l'inventaire des modèles avec leurs métriques et un motif d'activation ;
  - le cycle brouillon / publié / retiré des actualités et missions ;
  - deux règles de détection de collusion ;
  - le bulletin de clôture et l'annulation groupée des ordres.

**Tests.**

| Test | Nombre | Ce qu'il vérifie |
|---|---|---|
| `MarketSessionControlTest` | 3 | séance fermée, ordre gelé puis exécuté |
| `PlayerPerformanceTest` | 5 | apport non compté, perte maximale, pseudonyme, CSV |
| `OpsMonitorTest` | 7 | seuils et ordre des alertes, chaîne |
| `StaffRoleTest` | 3 | séparation des rôles |
| `AdminPlatformWriteTest` | 6 | refus par rôle |
| `AdminEmailRevealTest` | 2 | trace du motif, refus à l'animateur et à l'auditeur |
| `PiiMaskTest` | 2 | masque de l'e-mail |
| `AuditChainTest` | 6 | réécriture, retrait, déplacement, purge, autre clé |
| `AdminBootstrapTest` | 4 | règles du premier administrateur |

Suite serveur complète : 552 tests, 0 échec, 9 ignorés. Écran : 389 tests au vert, lint propre.

## 10 novodecies. L'évaluation de départ et le parrainage

**Ce qui est demandé.** Évaluer le niveau d'un nouvel utilisateur avant sa première utilisation, par la pratique ou
par un quiz, le classer en trois niveaux et lui proposer un parcours. Ajouter un parrainage à l'inscription.

**L'évaluation par la pratique.** Six décisions sur un capital fictif de 10 000 DT : choisir 3 à 5 valeurs parmi huit,
répartir, passer les ordres, vérifier la diversification, réagir au choc, ajuster et justifier.
- **Mesuré.** Les huit valeurs, leurs cours du 28/02/2020, leur volatilité et leurs échanges de 2019, puis les clôtures
  de mars 2020 sont lus dans `market.market_price_bars`. Le mois passe séance par séance : un stop se déclenche à la
  première vraie clôture qui le franchit. Les commissions sont celles du simulateur.
- **Conception.** Le rendement est affiché mais n'entre pas dans le score : sur un mois de krach, il dépend surtout
  de la chance (les huit valeurs ont fini mars entre −8 % et −32 %). On note les décisions prises avec l'information
  du moment. Exemples de règles : pas de ligne au-dessus de 35 % (poids égal de 3 lignes) ; réserve de 5 à 30 % ; stop
  à −10 ou −15 %, parce que la volatilité mesurée (16 à 31 % par an) donne 4,7 à 9 % de variation ordinaire sur un
  mois (σ/√12) et qu'un stop à −5 % se déclencherait dans le bruit.
- Le capital n'existe que dans ce calcul : aucun portefeuille, aucune salle, aucun PMF.

**L'évaluation par quiz.** Cinq micro-cours non notés (liens vers les FinStories et les missions), puis quinze
questions. La bonne réponse ne quitte le serveur qu'avec le résultat.

**La note (Imposé par la demande).** Les deux méthodes notent les mêmes quatre compétences : connaissances 25 %,
analyse des instruments 25 %, gestion des risques 30 %, décisions 20 %. Débutant de 0 à 39, intermédiaire de 40 à 74,
avancé de 75 à 100. Le niveau avancé exige aussi 60 en gestion des risques ; sinon, le niveau reste intermédiaire.
La grille se règle par `pif.onboarding.grid`. Aucun score n'est lu depuis l'écran : le client n'envoie que des choix.

**Le parcours.** Points forts à partir de 70, points à travailler sous 60, première mission choisie selon le niveau
et la compétence la plus faible, parmi les missions jouables. Le niveau attribué devient le niveau actuel ; le premier
diagnostic fixe le niveau initial, que la base empêche de réécrire.

**Les anciens comptes.** Ils sont marqués « historique » par la migration et ne sont jamais redirigés. Un nouveau compte
est conduit une fois vers l'évaluation ; « Plus tard » arrête la redirection. Le serveur ne bloque rien.

**Le parrainage.** Un code de 8 caractères par compte (32 caractères possibles, sans I, O, 0 ni 1), saisi à
l'inscription ou repris d'un lien `?ref=`. Un code inconnu est refusé avant toute recherche de l'adresse, ce qui ne
révèle rien sur les comptes existants. Le parrain reçoit 20 points quand son filleul a vérifié son adresse et terminé
une première mission, pour 10 filleuls au plus (Conception : la récompense suit un apprentissage réel ; le plafond
ôte l'intérêt des faux comptes). Ces points ne donnent ni capital, ni PMF, ni rang. Le parrain ne voit que le prénom,
la date et l'état du filleul.

**Vérifié en vrai (base `pif`, sauvegarde `backups/pif_platform_20261224_185142_avant_onboarding_V26_V27.dump`).**
- Méthode pratique jouée à l'écran : les quatre stops à −15 % se déclenchent les 16 et 17 mars 2020, portefeuille à
  −14,2 % ; résultat « Avancé, 100/100 ».
- Reprise : page rechargée à la décision 4, l'évaluation reprend à la décision 4.
- Quiz rejoué avec deux erreurs en risques : 85/100, niveau intermédiaire, message expliquant le plafond.
- En base : deux évaluations dans l'historique, niveau initial « avancé » conservé, niveau actuel « intermédiaire ».
- Parrainage : code inconnu refusé ; code saisi en minuscules avec un tiret accepté et relié ; le parrain voit
  « Filleul · en attente ».

**Limites.** Polices du projet gardées (Sora, Instrument Serif) au lieu de Poppins, pour rester cohérent. Une
qualification de filleul n'a pas été vue en vrai. Playwright a été retiré du projet ; les écrans sont testés par les
tests Angular.

**Tests.** `ScoreGridTest` (4), `QuizBankTest` (4), `PracticeScenarioTest` (9), `RecommendationTest` (4),
`ReferralCodesTest` (4) ; écran : `onboarding.page.spec.ts` (4), `onboarding.guard.spec.ts` (2), inscription (2 de plus).

## 10 vicies. Le risque de manipulation (Actuarial Lab)

**Ce qui est demandé.** Un onglet « Risque de manipulation » dans l'Actuarial Lab, tiré du projet « Pump-and-Dump » :
surveiller une anomalie par CUSUM, puis mesurer la perte d'une exposition fictive (fréquence, sévérité, Monte Carlo,
VaR, TVaR). Ce n'est ni un détecteur de fraude, ni une assurance, ni un conseil.

**Les données (Mesuré).** Le dépôt cité par le sujet donne le journal Telegram de Hu et al. (SIGMOD 2023) :
1 335 lignes. On garde Binance et la paire BTC ; les annonces d'une même monnaie à moins de 60 minutes forment un
événement, soit 433 pumps de 2019 à 2022, dont 400 avec des cours. Les chandeliers publics de Binance donnent, pour
chacun, les heures de τ − 30 j à τ + 48 h et les minutes de τ à τ + 60 min. Le dépôt n'a pas de licence : les
fichiers restent sur le poste (`market-data/crypto/data/`, ignoré par Git) et ne sont pas redistribués. Les canaux ne
sont pas conservés, seulement leur nombre. Rien n'est écrit en base.

**La surveillance.** Protocole du sujet : estimation sur [τ − 30 j, τ − 72 h], surveillance à partir de τ − 72 h.
- Deux CUSUM horaires : le rendement logarithmique (bilatéral, S⁺ et S⁻) et le volume (hausse seule).
- k = 0,5 (Conception : décaler la moyenne d'un écart-type). h tiré de l'ARL₀, comme le demande le sujet :
  approximation de Siegmund, ARL₀ de 720 h (Conception : une fausse alerte par mois et par signal, sur données
  gaussiennes calmes), soit h = 5,42 pour le rendement et 4,74 pour le volume. Le test retrouve 336 pour
  k = 0,5 et h = 4 et, par simulation, l'ARL visée à 8 % près.
- Chaque heure ne lit que le passé ; une heure manquante ne change pas la statistique ; avec moins de 75 % d'heures
  dans la fenêtre d'estimation, rien n'est évalué.

**Résultat mesuré sur les 400 pumps.**
- Signal dans les 72 h avant τ : 60 % (55 à 64 %), avance médiane 37 h.
- Fenêtre témoin, même règle de j − 14 à j − 11, loin du pré-pump : 48 % (43 à 53 %). Le repère gaussien annonçait
  18 % : les queues épaisses des cryptomonnaies multiplient les faux signaux.
- L'avance réelle n'est donc que l'écart, environ 12 points. Comme l'indique le sujet, une alerte anticipée n'est pas
  garantie ; l'écran le dit. Même à l'heure du pump, 26 % des événements ne sont pas signalés en données horaires.

**La perte (fréquence–sévérité).**
- Exposition : le montant d'un participant qui achète au prix moyen des 5 premières minutes du pump. Taux de perte :
  la part perdue s'il revend 24 h plus tard, mesurée sur chaque événement, borné à 0.
- Sévérité (Mesuré) : uniquement les événements antérieurs au scénario. Sur le scénario EZ (31/10/2021) :
  382 événements, 87 % perdants, perte moyenne 14,4 %, cv 0,85. Loi Gamma retenue, plus proche des données que la
  lognormale (distance de Kolmogorov–Smirnov 0,047 contre 0,086). Probabilité d'une perte au-delà de 100 % : 0,02 %.
- Fréquence : N ~ Poisson(λ·p·t), les événements sans perte retirés par amincissement (p = part perdante). λ est une
  hypothèse de l'utilisateur ; le repère proposé est le nombre de pumps du journal avant τ par an, divisé par les
  200 monnaies candidates de [A1] (0,74 par an pour EZ). Ce n'est pas une fréquence de manipulation universelle.
- Moteur réutilisé : tirages, VaR, TVaR et loi exacte de Panjer de l'Actuarial Lab ; capital indicatif
  max(0, VaR − E[S]), la convention de l'onglet « Capital économique ». Aucune conformité Solvabilité II n'est annoncée.
- Exemple, EZ, 10 000 DT, 12 mois, 20 000 trajectoires : E[S] 919 DT (formule 919), VaR 99 % 6 575 DT (Panjer
  6 621), TVaR 99 % 8 238 DT (Panjer 8 125), capital 5 657 DT.

**Scénarios.** Les 5 pumps de la période de test de [A1] (après le 10/05/2021) annoncés par le plus de canaux : OAX,
EVX, EZ, MTH, PHB. La règle est fixée d'avance, sans choix à la main.

**Limites.** Taux de perte en BTC (le change BTC/DT sur 24 h est ignoré). Les monnaies sans cours chez Binance
(33 sur 433) manquent. Pas d'ARMA–GARCH avant le CUSUM : les résidus sont les rendements standardisés. Le lien avec
un portefeuille du simulateur n'est pas fait : l'exposition est saisie. Police : Sora, celle de la plateforme.

**Tests.** `CusumTest` (9) et `MarketIntegrityTest` (11), plus les 17 tests actuariels existants : 37 au vert.
Écran : `market-integrity.page.spec.ts` (5), 29 tests actuariels au vert, lint propre.

## 10 unvicies. La réaction aux actualités (Actuarial Lab)

**L'idée.** Transposer le pump-and-dump aux actions : un canal annonce une monnaie (l'annonce), le prix monte (le
pump) puis retombe (le dump). Pour une action, l'annonce est une vraie nouvelle de la société. La question n'est pas
« prédire la hausse » mais : que fait le cours avant, pendant et après la nouvelle, et un joueur qui la lit peut-il en
tirer un avantage ?

**La méthode (étude d'événement, MacKinlay 1997 ; partie I.3 du projet pump-and-dump).**
- Données (Mesuré) : les 10 842 nouvelles Alpaca de New York reliées à une action (29/04 au 24/12/2026), les séances
  consolidées des mêmes actions. Une nouvelle appartient à la première séance dont la clôture (16 h à New York) la
  suit, la règle déjà utilisée par l'IA de sentiment.
- Événement : une action sur une séance avec nouvelle ; son ton est la moyenne Loughran-McDonald des titres (positif,
  négatif, ou neutre si aucun mot des listes).
- Rendement anormal : rendement logarithmique moins un modèle de marché contre SPY estimé sur les séances −130 à −11
  (au moins 100 séances sans opération sur titre). Fenêtres : avant [−5, −1], séance de la nouvelle, séance suivante,
  après [+1, +5].
- Tests : moyenne de chaque fenêtre testée sur les moyennes par séance (les actions d'une même séance ne sont pas
  indépendantes) ; écart positives − négatives testé par 5 000 permutations des tons (graine fixe) ; part des séances
  au-delà de 2 σ, avec et sans nouvelle (test de deux proportions).

**Résultats (3 745 couples action-séance, 160 séances, du 29/04 au 15/12/2026).**
- Avant la nouvelle : écart positives − négatives de +0,90 point (p < 0,001). Le jour même : +0,31 point (p = 0,003).
  Après : −0,13 point (p = 0,57), rien.
- Séances agitées : 6,6 % au-delà de 2 σ avec nouvelle, contre 4,4 % sans (p = 0,004).
- Pour un joueur : après une nouvelle positive, l'action bat le marché la séance suivante dans 50,5 % des cas
  (46,8 à 54,3 %), donc pas mieux qu'au hasard. La nouvelle est déjà dans le prix quand on la lit : c'est l'efficience
  du marché, mesurée sur nos données.
- Contrôle : sur les 1 179 séances dont toutes les nouvelles sont sorties marché fermé, l'écart d'avant disparaît
  (+0,26 point, p = 0,58) et celui du jour même devient fragile (p = 0,075). Le « pré-pump » vient surtout d'articles
  écrits pendant la séance sur un mouvement déjà commencé ; ce n'est pas la preuve d'une fuite d'information.
- Une première mesure en Python, avec des rendements simples et un filtre titre par titre, donne les mêmes effectifs
  (673 positives, 802 négatives) et les mêmes conclusions (écarts +0,90 et +0,30 point).

**Choix de conception.** C'est une étude de laboratoire sur l'histoire réelle, comme « Risque de manipulation » : elle
lit toutes les séances réelles en base, pas l'horloge du rejeu (à New York, le rejeu est en 2019 et les nouvelles ne
commencent qu'en 2026). Elle ne montre que des moyennes sur des milliers d'événements, jamais le cours d'une action, et
n'affiche aucune prédiction. L'IA de sentiment et l'agent, eux, restent liés à l'horloge du jeu.

**Limites.** Cours journaliers (une réaction de quelques minutes est invisible) ; 30 grandes valeurs sur huit mois ;
61 % des titres sans mot de sentiment ; Tunis et Paris sans nouvelles par société.

**Tests.** `NewsReactionTest` (10) : rendement anormal nul pour une action qui suit le marché, saut mesuré exactement,
aucune séance du futur, opération sur titre exclue, écart significatif sur un cas construit et non significatif sur
des tons au hasard, trajectoire cumulée, nouvelles en séance, séances agitées, valeurs numériques de référence.
Écran : `news-reaction.page.spec.ts` (4). Vérifié dans le navigateur en clair, en sombre et à 375 px.

## 10 duovicies. Audit de cohérence des modules anciens

**Question.** Les modules écrits avant les trois marchés rejoués lisent-ils les vrais cours et l'horloge du jeu, ou
encore les titres fictifs et la date réelle ?

**Méthode.** Recherche, dans le code serveur et écran, des appels à la date réelle, des sept titres d'exercice et du
simulateur fictif ; lecture des sources de données de chaque module ; comptage des salles en base (lecture seule).

**Résultat.**
- Conformes : backtest (s'arrête à la veille de la séance rejouée), IA de prédiction, XAI, agent, analyse de sentiment,
  actuariat (modèles sans cours, laboratoires sur l'histoire réelle déclarés comme tels), défis (valorisés au cours du
  rejeu), graphiques du bureau (séries rejouées jusqu'à la période en cours), ÉCHO (mêmes sources que le bureau).
- Salles : les 21 salles en base ont un type ; le repli sur le marché fictif n'existe que si l'entrepôt manque ou si
  une salle est créée par l'API sans type (une ancienne salle Arena est dans ce cas).
- Gardés tels quels, par décision : le bandeau « Actualités » montre les dernières dépêches réelles reçues (toutes de
  2026 : aucune dépêche en base ne date des séances 2018-2025), comme un bandeau d'information du jour, sans lien avec
  la séance rejouée ; les missions MarketQuest utilisent sept titres d'exercice aux trajectoires générées, pour que
  chaque mission soit la même pour tous et corrigée automatiquement (choix de conception, écran étiqueté).
- Le tableau de bord vide peut afficher un exemple, étiqueté « Données d'exemple uniquement ».

## 10 tervicies. Les ordres en attente d'un joueur absent

**Question du jury.** Un joueur pose un stop à 9,800 DT et ne revient pas. Le cours passe sous 9,800, puis tombe à
9,000. Le stop s'est-il déclenché, et à quel cours ?

**Le mécanisme.** Le serveur ne tourne pas en continu pour chaque joueur : à la visite suivante (ou à toute lecture du
portefeuille), il reprend la dernière période traitée et parcourt une à une toutes les périodes de 5 minutes écoulées,
de la plus ancienne à la plus récente. Dans chaque période :
- un stop se déclenche si le dernier cours traité est au plus égal au prix du stop (Règlement de parquet de la BVMT,
  art. 5.5.4), puis s'exécute comme un ordre au marché, au cours de cette période, dans le carnet latent ;
- un ordre à cours limité s'exécute si le cours l'atteint ; un dividende détaché est versé à la bonne séance ;
- l'exécution déplace les cours des périodes suivantes (empreinte de l'ordre), comme si le joueur avait été là.

Le résultat est donc le même que si le joueur était resté connecté. Le calcul est déterministe : refaire le
parcours ne change rien (pas de seconde vente).

**Preuves (`StopCatchUpTest`, 5 tests).**
- Le cours glisse 9,950 → 9,850 → 9,790 → 9,500 → 9,200 → 9,000 : le stop s'exécute dans la période à 9,790, vers
  9,780 DT, et non à 9,000 ; l'exécution est datée de cette période.
- Un stop jamais atteint reste dans le carnet, non déclenché.
- Ouverture en gap à 9,000 DT : le stop vend au cours d'ouverture, sous le prix du stop. Un stop garantit le
  déclenchement, pas le prix (règle réelle).
- Parcourir deux fois les mêmes périodes ne revend rien.
- Un ordre de prise de bénéfice s'exécute de même dans la période où il est atteint.

**Écart trouvé et corrigé.** Dans une salle à plusieurs joueurs, le classement valorisait chaque membre sur ses
positions enregistrées : un joueur absent était compté avec des titres que son stop aurait déjà vendus. Avant chaque
classement, les ordres en attente de chaque membre sont maintenant rattrapés à l'horloge de la salle (un portefeuille
d'équipe une seule fois), dans une transaction courte par portefeuille. Un échec laisse l'état enregistré et est
journalisé. Vérifié en direct sur les salles actives (aucune erreur) ; suite serveur 612 tests, 0 échec.

**Limite.** Hors salle, un défi est noté au moment où le joueur le soumet, après le même rattrapage : il n'y a pas de
classement d'un joueur absent à corriger.

## 10 quater vicies. Les robots zéro-intelligence contre le carnet latent

**Question du jury.** Le bureau exécute les ordres contre un carnet « latent » : la fourchette S mesurée de chaque titre,
puis un carnet en racine carrée (le q-ième titre acheté repose à ask·(1 + κ√q), κ = Y·σ/√V, Y = 1). De vrais robots
qui passent des ordres au hasard produiraient-ils le même carnet ?

**Les robots** (`market-data/calibration/zi-robots.py`). Le modèle zéro-intelligence de Smith, Farmer, Gillemot et
Krishnamurthy (2003), celui dont Farmer, Patelli et Zovko (PNAS, 2005) ont montré qu'il prédit la fourchette de la
Bourse de Londres. Sur la grille de 0,010 DT de chaque titre :
- ordres au marché : nombre par séance et taille mesurés (transactions par séance, volume moyen) — Mesuré ;
- ordres à cours limité : placés au hasard près du meilleur prix opposé, à un rythme α — **calé** pour que la
  volatilité journalière des robots égale le σ mesuré du titre (seul nombre ajusté) ;
- annulations : chaque ordre vit en moyenne 1/δ. Cette durée ne se mesure pas avec des données journalières : quatre
  valeurs sont essayées (5 min, 30 min, une séance, cinq séances) — Conception, avec sensibilité.

Ni la fourchette ni la profondeur ne sont calées : elles sont lues sur les robots et comparées au réel. L'impact d'un
gros ordre (R fois le volume moyen, exécuté sur une séance) est mesuré par séances jumelles : la même séance, avec les
mêmes tirages, jouée avec et sans l'ordre. 38 titres ayant au moins 10 transactions par séance (les autres cotent
surtout au fixing), 800 séances par titre et par durée.

**Résultats.**

| | Réel (mesuré) | Moteur | Robots, ordres de 30 min | Robots, ordres d'une séance |
|---|---|---|---|---|
| Fourchette, rapport robots / mesurée (médiane) | 1 | 1 (FHT) | 0,77 [0,55 ; 0,95] | 1,62 [1,31 ; 2,07] |
| Fourchette mesurée encadrée par les deux durées | | | 21 titres sur 25 | |
| Classement des titres par fourchette (Spearman) | | | 0,17 (non significatif) | 0,55 (p < 0,001) |
| Exposant de l'impact (0,5 = racine carrée) | 0,495 (BVMT, `massive-orders.py`) | 0,5 | 1,04 [0,93 ; 1,15] | 1,06 [0,96 ; 1,25] |
| Impact / (σ√R) pour R = 0,1 · 0,25 · 0,5 · 1 | constant (0,61 → 0,53) | 1 · 1 · 1 · 1 | 0,58 · 0,99 · 1,35 · 2,20 | 0,66 · 1,21 · 1,57 · 2,56 |

Exemples (fourchette mesurée → robots à 30 min) : SFBT 0,37 % → 0,45 % ; SAH 0,43 % → 0,43 % ; TELNET 0,46 % → 0,47 % ;
BNA 0,54 % → 0,43 % ; Carthage Cement 0,80 % → 0,74 % ; SOTETEL 0,84 % → 0,76 %.

Avec des ordres de cinq séances, l'impact devient un peu concave (exposant 0,90) mais la fourchette est 2,3 fois trop
large ; avec des ordres de 5 minutes, la fourchette est trois fois trop étroite et le calage échoue pour 17 titres.

**Lecture.**
- **La fourchette : retrouvée.** Avec des ordres qui vivent entre 30 minutes et une séance, des robots qui ne savent
  rien produisent la fourchette mesurée par FHT. Le classement des titres n'est retrouvé qu'en partie.
- **La profondeur : pas retrouvée.** L'impact des robots croît comme R, pas comme √R. Ils sont plus profonds que le
  moteur pour les petits ordres (0,6 σ√R à R = 0,1) et deux fois moins profonds pour un ordre d'un volume moyen. Les
  données de la BVMT, elles, suivent la racine carrée sur toute la plage : le rapport impact / σ√R reste entre 0,53 et
  0,61 de R = 0,13 à R = 2,4.
- **Conséquence.** La phrase « le carnet latent est la limite moyenne d'un flux zéro-intelligence » était fausse pour ce
  modèle : un flux zéro-intelligence dont les ordres sont annulés vite donne un carnet plat, donc un impact linéaire.
  La racine carrée vient de la liquidité lente, celle des ordres qui ne sont pas encore dans le carnet (Donier, Bonart,
  Mastromatteo et Bouchaud 2015 ; Benzaquen et Bouchaud 2018) ; elle est mesurée sur la BVMT (pente 0,495). Le moteur
  garde la racine carrée mesurée, et aucun robot n'est ajouté : il rendrait l'exécution moins fidèle aux données.

**Limites.** Robots à une seule population d'ordres ; un modèle à deux vitesses (ordres rapides pour la fourchette,
ordres lents pour la profondeur) retrouverait sans doute les deux, mais avec deux durées de vie non mesurables. Taille
d'ordre fixe ; 100 pas par séance. Les impacts des titres très liquides restent bruités (erreur type de l'ordre de 10 %
de σ par point).

## 10 quinquies vicies. Le classement ajusté du risque (salles et défis)

**Question du jury.** Un concours court récompense-t-il celui qui mise tout sur un seul titre ? Avec un classement au
rendement brut, oui : en fin de tournoi, les retardataires ont intérêt à prendre plus de risque (Brown, Harlow et
Starks 1996, *Journal of Finance* 51). Le cahier demande un classement qui ne récompense pas le risque.

**La mesure retenue : le ratio de Sharpe** (Sharpe 1966, 1994), sur les rendements par séance hors apports et retraits :
SR = moyenne(rₜ) ÷ écart-type(rₜ) × √252.
- rₜ = (Vₜ − Fₜ) / Vₜ₋₁ − 1 : Vₜ est la valeur du compte à la clôture de la séance de jeu t, Fₜ les apports nets du
  jour (dépôts, conversions de points, crédit). Un dépôt ne fait donc monter ni le rendement ni le score (Conception,
  même règle que le reste du jeu).
- Taux sans risque nul : l'argent liquide ne rapporte rien dans le jeu (Conception, cohérente avec le jeu).
- √252 séances par an (Imposé : convention de place).
- Doubler toutes les positions double le rendement et le risque : le ratio ne bouge pas. Tout miser sur un titre ne
  paie donc pas, sauf si le gain compense vraiment le risque pris.
- Classé après 5 séances terminées, le minimum que la plateforme exige déjà pour une volatilité. Avant, le joueur est
  listé « non classé » avec la raison (« Classé après 5 séances terminées (3 pour l'instant) »). Un compte resté en
  liquidités a un ratio de 0.

**Affiché à côté, sans servir au classement :** rendement composé, volatilité annualisée, perte maximale depuis le
plus haut, erreur type du ratio (Lo 2002, *Financial Analysts Journal* 58 : √((1 + SR²/2)/T) par séance, annualisée),
et le nombre effectif de positions 1/Σwᵢ² (1 pour un seul titre, n pour n positions égales). L'erreur type rappelle
qu'avec peu de séances, deux ratios proches ne se distinguent pas.

**Où.**
- **Défis :** à la soumission, le serveur lit le compte du défi, rattrape ses ordres en attente, calcule le ratio et
  le fige avec le détail. Migration V28 (additive, après sauvegarde) : colonne `metrics` (jsonb) sur
  `platform_challenge_entries` ; la colonne `score` garde le ratio. Une soumission avant 5 séances est refusée.
- **Salles :** classées au ratio de Sharpe, calculé pendant le rattrapage des ordres de chaque membre (§10 tervicies).
  L'IPG reste affiché comme bilan pédagogique, avec son propre rang, et sa composante « risque » utilise maintenant
  la vraie perte maximale mesurée au lieu de la perte latente du moment.
- Aucun badge n'existe dans la plateforme : aucun ne récompense le risque.

**Preuves.**
- `RiskAdjustedTest` (8 tests) : ratio recalculé à la main (9,90 sur cinq séances), levier sans effet sur le ratio,
  compte en liquidités à 0, refus avant 5 séances, perte maximale (20,8 %), nombre effectif de positions (1 ; 4 ;
  1,85), ordre du classement, aller-retour JSON.
- `ChallengeServiceTest` : un joueur régulier (+2 %) passe devant un joueur « tout sur un titre » (+6,9 %), dont la
  volatilité est bien plus forte ; soumission refusée avant 5 séances, puis figée une fois.
- `AccessControlTest` : le nombre saisi par le joueur est ignoré ; sans séance mesurée, rien n'entre au classement.
- Suite serveur : 620 tests, 0 échec. Écran des défis : test d'affichage (colonnes Sharpe, rendement, volatilité,
  perte maximale, positions effectives). Vérifié en direct : V28 appliquée sur `pif`, salles actives classées, membres
  récents « non classés » avec leur raison.

**Limite.** Le ratio de Sharpe suppose des rendements à peu près symétriques ; sur quelques séances, l'erreur type
reste large et l'écran l'affiche. Le défi en place n'a encore aucune soumission.

## 10 sexies vicies. Le passage final : tests, lint et build

**Résultat (24/12/2026).**
- Serveur : 620 tests, 0 échec, 9 ignorés (tests qui demandent une base de test absente). Compilation propre.
- Interface : types vérifiés (application et tests), lint sans remarque, 59 fichiers de tests et 409 tests au vert,
  build de production réussi sans avertissement.
- Archive du serveur : `pif-backend-0.1.0-SNAPSHOT.jar` (42 Mo), construite après téléchargement du greffon
  d'archivage de Maven depuis le dépôt officiel (Maven Central, seul dépôt déclaré). Lancée à part sur le port 3099 :
  schéma vérifié, démarrage en 7,5 s, `/api/health` à 200, puis arrêtée.

**Écart trouvé et corrigé : le poids du démarrage.** Le build dépassait son budget de 500 kB au démarrage (565 kB).
Le JavaScript initial est surtout le cadre Angular lui-même (environ 370 kB sur 397) ; l'excédent venait des
feuilles de style : 168 kB pour toutes les pages, chargés par chaque visiteur, même pour la seule page de connexion.
Les six feuilles propres à un espace (histoires, accueil, actuariat, stress test, apprentissage et défis, aperçu de
module) sont maintenant construites à part et chargées à l'ouverture de leur première page, par une garde de route
qui attend la feuille (pas de page sans style). Chaque feuille ne vise que les classes de son préfixe (st-, mk-, ac-,
bs-, lr-/ch-, mp-), vérifié par un script avant le changement : l'ordre de chargement ne change donc aucun rendu.
Démarrage : 490 kB (styles 92 kB au lieu de 168), sous le budget, sans le relever. Vérifié dans le navigateur sur
chaque espace ; test du chargeur (une seule feuille par espace, page jamais bloquée si la feuille échoue).

## 10 septies vicies. Les bons du Trésor négociables (§2)

**Avant.** La courbe zéro-coupon officielle, le catalogue reclassé et le pricer existaient, mais aucune obligation
n'était négociable : les 52 lignes de BTA restaient suspendues, faute de fiches.

**Les lignes activées (après sauvegarde de `market.instruments`).** 24 lignes sur 52 sont ouvertes
(`market-data/bonds/activate-bta.sql`, `market-data/bonds/bta-actives.csv`) :
- 17 lignes à fiche officielle (avis de la Bourse : taux, jouissance, échéance) ;
- 7 lignes à coupon mesuré : le mois du coupon lu sur les transactions concorde avec le nom de la ligne, sur au
  moins deux séances, sans écart. Les 28 autres restent suspendues.

Chaque ligne porte sa fiche dans `metadata.bond` (nominal, taux, échéance, début de jouissance, date d'ouverture,
origine OFFICIAL ou MEASURED, source).

**Mesures sur les vraies transactions.**
- Sur 102 transactions de ces lignes, le prix de la courbe officielle du jour s'écarte du prix traité de
  0,0475 point en médiane (0,0305 sur les 46 transactions des lignes à fiche, 0,075 sur les 56 autres).
- Le capital payé, divisé par la quantité et diminué du prix, redonne le coupon couru à J+2 séances (écart médian
  nul).
- Un premier coupon court, après une jouissance entre deux anniversaires, est confirmé par la transaction du
  03/06/2026 sur TNRZET64V1L9.
- Les BTA ne se traitent que sur 0,6 % des séances (191 sur 33 430) : le dernier cours BVMT est donc presque
  toujours ancien, et le prix vient de la courbe.

| Règle | Valeur | Statut |
|---|---|---|
| Prix | prix plein coupon actualisé sur la courbe zéro-coupon officielle de la séance rejouée (Tunisie Clearing) | Mesuré |
| Validation | écart médian de 0,0475 point au prix traité sur 102 transactions | Mesuré |
| Coupon couru | exact/365 depuis le dernier coupon (ou la jouissance) jusqu'au règlement à J+2 séances | Mesuré (transactions) |
| Fourchette | courbe ± 0,0475 % du capital restant dû, soit 0,475 DT par titre | Mesuré |
| Commission | 0,05 % par sens, minimum 0,5 DT : plafond de la Bourse pour les « autres titres » admis à la cote | Imposé |
| Retenue sur coupon | 20 % (Code de l'IRPP et de l'IS, art. 52-I-c ; retenue par le SVT au paiement, décret 2007-1870, art. 1 et 2) ; coupon crédité net | Imposé |
| Ordres | au marché seulement, contre le spécialiste en valeurs du Trésor, sans impact | Conception |
| Courbe ancienne | ligne non cotée si la dernière courbe a plus de 7 jours | Conception |
| Fin de boucle | une ligne n'est cotée que dans la première boucle ; à la fin, elle est rachetée à sa dernière valeur | Conception |

**Le moteur.**
- `BtaMarket` cote chaque ligne à chaque jour de jeu, sur la courbe de la séance rejouée, et donne ses événements :
  - le coupon, payé aux porteurs à l'ouverture de la séance dont le règlement atteint la date du coupon ;
  - le remboursement au pair à l'échéance, avec le dernier coupon ;
  - le rachat de fin de boucle.
- `PriceFeed` route les BTA vers lui.
- `PortfoliosService` crédite le coupon net de la retenue, avec une écriture explicite (« Coupon … brut, retenue à la
  source 20 % … »), et solde la ligne échue par une vente au pair sans frais.
- Il refuse un ordre à cours limité (`BOND_MARKET_ORDERS_ONLY`) et un BTA dans une salle de jeu.
- `BondPricer` gère le premier coupon court.
- Écart corrigé : le moteur lisait le calendrier de la seule boucle (2022 et après) au lieu de l'historique complet,
  et ne trouvait donc aucune courbe. Le rejeu du graphique montre désormais les prix de la courbe (prix plein
  coupon), et non les clôtures BVMT en pourcentage.

**L'écran.**
- La page « Bons du Trésor (BTA) » (`/bonds`) montre, pour chaque ligne :
  - le prix en % pied de coupon et le coupon couru ;
  - les prix d'achat et de vente par titre ;
  - le rendement, la duration et le prochain coupon ;
  - l'origine de la fiche ;
  - sinon, la raison de l'absence de cotation (pas encore ouverte, remboursée, pas de courbe).
- Elle affiche aussi le tableau des règles avec leur statut.
- Au bureau, le ticket ne propose que « Marché », et le graphique est étiqueté « courbe officielle des BTA ».

**Vérifié.**
- Dans la plateforme, à la séance du 29/05/2023, 14 lignes sont cotées, à des rendements de 8,25 % à 9,98 %.
- Achat réel au bureau de 10 BTA 7,2 % mai 2027 :
  - exécuté au cours vendeur, 922,348 DT ;
  - commission de 4,612 DT (0,05 %) ;
  - trésorerie passée de 75 155,636 à 65 927,544 DT ;
  - position valorisée au milieu de fourchette.
- Un ordre à cours limité est refusé.
- `BondLifecycleDatabaseTest` (base jetable, `-Dpif.dbtest=true`) fait vivre deux lignes de juin à juillet 2023 :
  - achat au cours vendeur ;
  - coupon de 60 DT par titre (120 DT retenus sur 10 titres), puis remboursement à 1 000 DT ;
  - coupon de 70 DT du 10/07/2023 sur l'autre ligne ;
  - aucun double paiement à la relecture.
- Résultats :
  - `BtaMarketTest` : 8 tests ;
  - `CouponWithholdingTest` : 2 tests ;
  - `BondPricerTest` : 9 tests ;
  - suite serveur : 631 tests, 0 échec, 10 ignorés ;
  - écran : 60 fichiers et 411 tests ;
  - build : 489,93 kB au démarrage, sous le budget.

**Limites.**
- 28 lignes restent suspendues (pas d'avis en ligne, coupon non mesurable).
- Pas d'emprunts obligataires de sociétés ni de l'emprunt national.
- Le dernier cours BVMT n'est affiché nulle part pour les BTA, car il est presque toujours ancien.

## 10 octies vicies. L'assistant Finboursa et sa voix

**Le nom.** L'assistant « ÉCHO » s'appelle désormais **Finboursa** : « boursa » est le mot arabe pour la Bourse,
employé en Tunisie, et « Fin » rappelle FinStories. Une plateforme d'investissement lancée à Dubaï en 2026 porte un
nom proche (FinBursa) : le choix est assumé, le projet est pédagogique et non commercial. Tout ce qui est visible est
renommé : bouton, panneau, réponses, aide, e-mails, documents. Le nom technique interne reste `echo` (code, routes
`/api/echo`, tables `echo_*`) pour éviter une migration de base sans effet pour le joueur.

**La voix : avant.** Seule la voix intégrée du navigateur lisait les réponses. Dans le navigateur de l'application, trois
voix Windows seulement (Hortense, Julie, Paul), assez robotiques. La dictée était celle du navigateur ; elle ne
pouvait d'ailleurs pas fonctionner, car le serveur de l'interface interdisait le micro (`Permissions-Policy:
microphone=()`).

**Premier choix écarté : Azure.** Les voix neuronales d'Azure AI Speech ont d'abord été codées (niveau gratuit F0). Mais
l'inscription exige une carte bancaire internationale, et l'offre d'essai a refusé le compte : une étudiante résidant en
Tunisie n'y a pas accès. Une plateforme pédagogique ne doit dépendre d'aucun paiement. Le code Azure a donc été
**remplacé**, pas gardé en option.

**La solution : un service vocal local.** Tout est calculé sur l'ordinateur de la plateforme, sans clé, sans compte et
sans tiers.
- Voix : **XTTS-v2** (Coqui), modèle neuronal multilingue.
- Dictée : **Whisper** (modèle « small », via faster-whisper), déjà présent sur la machine.
- Un petit service Python (`voice-service/`) les fait tourner sur 127.0.0.1:3010. Seul le serveur Spring l'appelle.
  C'est une exception assumée à la règle « pas de microservice Python » : aucun moteur de voix neuronale de qualité
  n'existe en Java.

**Essai d'écoute (26/12/2026).** La même phrase de Finboursa a été lue par chaque candidat, sur la carte graphique de
l'équipe (RTX 2050, 4 Go).

| Candidat | Calcul / durée de parole | Mémoire de carte | Verdict |
|---|---|---|---|
| XTTS-v2, voix intégrées (Ana, Claribel, Damien) | 23 s / 18 s | 1,9 Go | rapide |
| Chatterbox multilingue (Resemble AI, licence MIT) | 507 s / 12 s | 3,4 Go (déborde) | voix préférée, inutilisable |
| Chatterbox en demi-précision | 24 s / 12 s, phrase coupée | 2,25 Go | encore trop lent |
| **XTTS-v2 avec la voix de Chatterbox** | **17 s / 19 s** | **1,9 Go** | **retenu** |

La voix préférée à l'oreille est la voix de référence livrée avec Chatterbox. XTTS sait reprendre une voix à partir d'un
extrait de quelques secondes : un extrait de 12 s de cette voix (`voice-service/voices/finboursa.wav`) donne la même
voix, environ 30 fois plus vite que Chatterbox.

**La lecture en continu.** Dans la plateforme, le navigateur et les animations partagent la carte : le calcul y prend
1,2 à 1,7 fois la durée de la parole. Lue morceau par morceau, une vraie réponse laissait un silence de 13 s entre deux
phrases. La voix est donc **envoyée au fil du calcul** : le service vocal produit des morceaux de 40 jetons, le serveur
Spring les relaie aussitôt, et le navigateur les joue à la suite (Web Audio).

| Taille de morceau (375 caractères, 23 s de parole) | Premier son | Calcul / parole |
|---|---|---|
| 20 jetons | 1,1 à 1,9 s | 1,22 à 1,27 |
| **40 jetons (retenu)** | **2,1 s** | **1,19** |
| 80 jetons | 3,9 s | 1,17 |

Comme le calcul reste un peu plus lent que la parole, le lecteur garde de l'avance avant de commencer. Si la lecture
commence avec B secondes d'avance, l'échantillon placé à x secondes est joué à l'instant x et calculé à (x − B) × r,
où r est le temps de calcul par seconde de parole, mesuré pendant le flux. Le pire cas est le dernier échantillon :
(D − B) × r ≤ D, donc **B ≥ D × (1 − 1/r)**, plus 10 % de marge. D est estimé à partir du texte réellement lu
(15 caractères par seconde, borne basse des 15,8 à 17,6 mesurés).

| Règle | Valeur | Statut |
|---|---|---|
| Voix | « Finboursa » (voix de Chatterbox rendue par XTTS), par défaut ; « Ana » (voix intégrée d'XTTS) au choix | Conception (essai d'écoute) |
| Débit | ±20 % autour du débit naturel, par pas de 5 % | Conception |
| Lecture | en continu, morceaux de 40 jetons | Mesuré (meilleur compromis premier son / vitesse) |
| Avance avant de jouer | B ≥ D × (1 − 1/r) + 10 %, au moins 0,5 s ; r mesuré pendant le flux, D = caractères lus / 15 | Mesuré (r, 15 car/s), Conception (marge) |
| Texte lu | 1 000 caractères au plus par demande ; montants et sigles lus comme on les dit (« 70,000 DT » → « soixante-dix dinars », VaR → « valeur à risque ») | Conception |
| Dictée | WAV PCM 16 kHz mono (format de Whisper), 60 s au plus, arrêt après 1,2 s de silence | Imposé (16 kHz), Conception (reste) |
| Repli | service arrêté ou en panne : voix et dictée du navigateur, sans action du joueur | Conception |
| Licences | XTTS-v2 : Coqui Public Model License (usage non commercial, ici un projet d'étude) ; Chatterbox : MIT ; Whisper : MIT | Imposé |

**Sécurité.**
- Rien ne sort de la machine : ni le texte lu, ni l'audio de la question.
- Le service vocal n'écoute que 127.0.0.1. Il refuse toute requête venant d'un navigateur (en-têtes `Origin` ou
  `Sec-Fetch-Site`) : une page web ne peut pas s'en servir. Le serveur Spring ne l'appelle que sur 127.0.0.1, quelle
  que soit la configuration.
- Le navigateur ne parle qu'à `/api/echo/voice`, réservé aux joueurs connectés : 401 sans jeton.
- Seules les voix et les débits proposés sont acceptés ; le format audio est vérifié avant tout envoi.
- Si le joueur arrête Finboursa, la connexion est coupée de bout en bout et le service vocal arrête le calcul au
  morceau suivant.
- Débit limité : 40 lectures et 20 dictées par minute.
- Aucun texte n'est journalisé ; une panne ne renvoie que le code d'état.
- Le micro ne s'ouvre qu'après un clic, ou en « conversation à la voix » juste après une réponse, et se ferme au premier
  silence. Le serveur de l'interface autorise le micro pour la plateforme seule (`microphone=(self)`).

**Ce qui change pour le joueur.**
- Réglages : choix de la voix, du débit, « Écouter un exemple ».
- Nouveau mode « Conversation à la voix » : la question dictée part seule, puis le micro se rouvre après la réponse lue ;
  un silence termine la conversation. Sans ce mode, la transcription s'affiche pour vérification avant l'envoi, comme
  avant. Finboursa ne passe aucun ordre, donc l'envoi direct ne fait courir aucun risque.
- Un indicateur de niveau du micro et l'état « Transcription… » s'affichent pendant la dictée.

**Lancer la voix.** `voice-service/start.ps1` (le premier lancement installe l'environnement Python). Sans lui, la
plateforme fonctionne avec la voix du navigateur.

**Vérifié.**
- `EchoVoiceTest` : 8 tests (appels sur 127.0.0.1 seulement, voix et débits, repli sans service, santé relue au plus
  toutes les 30 s, flux sans fréquence refusé, nouvelle réponse qui coupe la précédente du même joueur seulement,
  panne sans fuite du texte, formats audio).
- Tests d'écran : lecture des montants, calcul de l'avance, décodage PCM, encodage WAV, voix locale d'abord, repli sur
  le navigateur.
- Suite serveur : 639 tests, 0 échec, 10 ignorés.
- En vrai dans la plateforme (27/12/2026) :
  - alerte lue : premier son 2,9 s après le clic, 14,3 s de parole **sans aucune coupure** ;
  - réponse arrêtée puis nouvelle réponse : la suivante démarre en 3,0 s (6,7 s avant la coupure par joueur) ;
  - dictée : « Quelle est la valeur à risque de mon portefeuille ? » transcrite mot pour mot en 3,8 s ;
  - service vocal appelé depuis un navigateur : refusé (403) ; demande mal formée : refusée (422).

## 10 novies vicies. FinStories : l'histoire de Milan, niveau avancé

**La demande.** Intégrer à FinStories les vidéos de niveau difficile déjà tournées, l'histoire « Piazza Affari »
(brief : `content/stories/histoire-03-piazza-affari.md`), avec un thème italien.

**Ce qui est publié.** Les quatre reels terminés forment la série « Inès et son voyage à Milan » :

| Épisode | Titre | Durée | Notion |
|---|---|---|---|
| 1 | Lo spread | 62,3 s | le spread, la relation taux / prix d'une obligation d'État |
| 2 | Le soulagement | 75,8 s | acheter la peur, pas le soulagement |
| 3 | Le budget | 82,5 s | le risque souverain ; un stop pendant la nuit |
| 4 | La nuit | 75,8 s | le stop part au premier prix ; chiffrer une nouvelle |

- Le Reel 4 était resté au dernier montage : l'image et le mixage étaient prêts, il ne manquait que l'assemblage. Il
  est assemblé, à −13,9 LUFS comme les trois autres, avec son affiche.
- Les reels 5 (« La note du soir ») et 6 (« Le trou ») du brief ne sont pas encore tournés : la série s'arrête pour
  l'instant sur le choix de la mission 4, comme un épisode qui appelle la suite.
- Vidéos encodées en 720 × 1280 comme les deux autres histoires (environ 5 Mo par épisode).

**Le niveau.** « Commandant risque » (le niveau le plus haut), compétence « Gestion du risque ». La mission liée est
« Survivre au krach », la seule mission de ce niveau centrée sur le risque ; elle renvoie à son tour vers l'histoire.

**Les montants, calculés et non recopiés.** Comme pour les deux autres histoires, chaque montant des scènes est
calculé dans `StoryCatalog` à partir des hypothèses du brief (Conception, déjà assumées dans les vidéos) et des cours
réels (Mesurés, sources dans le brief, section 9) :

| Mission | Calcul | Résultat | Tableau de la vidéo |
|---|---|---|---|
| 1 · 29 mai → 1er juin 2018 | prix −8,5 × (2,63 − 3,12) = +4,165 %, intérêts 3,12 % × 3/365, frais 0,1 % × 2 | +398,65 € | +399 |
| 2 · 1er juin → 23 oct. 2018 | prix −8,5 × (3,59 − 2,63) = −8,16 %, intérêts 2,63 % × 144/365, frais | −731,53 € | −732 |
| 3 · stop sur Intesa | 10 000 × (1 − 8,01 %) × (1 − 0,1 %) − 10 000 | −810,20 € | −810 |
| 4 · la taxe | 9 milliards perdus ÷ 4,9 estimés = 1,84 | « presque deux fois » | — |

Un test vérifie que le serveur retrouve exactement les tableaux des vidéos.

**Le thème italien.** La palette « Milano » des vidéos remplace l'accent de l'histoire, sur la page et dans le lecteur :

- rouge brique pour le bouton et les repères (contraste 6,1:1 avec le texte blanc), vert tram, ocre ;
- un liseré vert, blanc, rouge au-dessus de la série, et la pastille « Pour vous » aux trois couleurs tant que
  l'histoire n'est pas ouverte ;
- la mention « Bourse de Milan · Commandant risque » au-dessus du titre ;
- derrière les affiches, la nappe à carreaux rouges et blancs de l'écran du choix.

Les deux histoires tunisiennes gardent leur accent : le thème est porté par l'histoire (`STORY_THEME`), pas par le
personnage, puisque c'est la même Inès.

**Vérifié.**
- `StoryCaptionsFrTest` : 6 tests, dont celui des montants de Milan ; chaque scène a sa légende française et ses
  montants.
- Tests d'écran : la série a ses quatre épisodes et ses fichiers ; le thème et la mention de la place n'apparaissent
  que sur l'histoire de Milan.
- Suites complètes : 640 tests serveur (0 échec, 10 ignorés), 420 tests d'écran, lint et compilation au vert.
- En vrai dans la plateforme : la série s'affiche avec son thème ; les épisodes 1 et 4 se lisent (720 px, 62,3 s et
  75,8 s, sans erreur).

## 10 tricies. Le nouvel écran : sept sections et le globe des marchés (en cours)

Le visuel de la plateforme est refait dans une seconde application Angular (`frontend/projects/v2`, port 4201), à côté
de l'actuelle, qui reste intacte. Les deux partagent la même logique (session, API, ticket d'ordre, desk) : seul
l'affichage change. Le style part d'un kit Figma Community (« Stock Trading Software UI Kit », CC BY 4.0) aux couleurs
de PIF.

**Sept sections au lieu de 27 entrées.** Accueil, Marchés, Négocier, Mon argent, Apprendre, Jouer, Laboratoire ;
Paramètres et Administration en bas. Chaque section se lit de la même façon : menu, onglets, page. Les adresses ne
changent pas.

**Choisir son marché sur un globe.** Le joueur choisit la Tunisie, la France ou les États-Unis sur un globe en 3D ; le
globe se tourne vers le pays et le desk s'ouvre sur ce marché. Un compte ne négocie qu'un seul marché (dinars, euros ou
dollars) : choisir un pays, c'est donc ouvrir le compte qu'on y tient, ou être invité à en créer un.

| Élément | Statut | Justification |
|---|---|---|
| Contours des pays | Mesuré | Natural Earth au 1:110 000 000 (domaine public), fichier `world-atlas` 2.0.2, empreinte vérifiée |
| Couleurs de la Terre | Mesuré | Photo satellite « Blue Marble » de la NASA (capteur MODIS) |
| Position des trois places | Mesuré | Coordonnées de Tunis, Paris et New York |
| Un compte par marché | Imposé | Règle déjà en place pour les comptes (devise et marché) |
| Hauteur du relief (1,6 % du rayon) | Conception | Exagérée : à l'échelle, l'Everest ferait 0,14 % du rayon et serait invisible |
| Rotation, lumière, atmosphère | Conception | Mise en scène, sans valeur de mesure |

**La géométrie est vérifiée par les surfaces.** Chaque pays est un volume dont le dessus suit la sphère. En additionnant
ses triangles, on doit retrouver sa vraie surface :

| Territoire | Difficulté | Surface calculée (km²) | Surface publiée (km²) | Écart |
|---|---|---|---|---|
| Tunisie | petit pays, contour simplifié | 156 298 | 163 610 | −4,5 % |
| France (Guyane comprise) | plusieurs morceaux | 643 773 | 638 159 | +0,9 % |
| États-Unis | Alaska et îles | 9 496 185 | 9 525 067 | −0,3 % |
| Russie | coupée par le méridien 180° | 16 927 017 | 17 098 246 | −1,0 % |
| Afrique du Sud | un trou, le Lesotho | 1 218 603 | 1 221 037 | −0,2 % |
| Antarctique (glace posée) | fait le tour du pôle | 12 246 935 | 12 300 000 | −0,4 % |

Au total, les terres couvrent 28,9 % du globe, pour environ 29 % en réalité. L'écart de la Tunisie vient de l'échelle de
la carte, qui ne garde que quelques points par petit pays.

**Options sur SPY, dans le nouveau style.** La chaîne s'ouvre sur les prix d'exercice proches du cours, les options dans
la monnaie sont teintées, et le ticket garde à côté de lui « Pourquoi ce prix ? » (entrées du modèle, prix de
Black-Scholes, demi-fourchette, grecques). Les calculs et les règles n'ont pas bougé : les deux applications partagent la
même logique (`options.controller.ts`). Un défaut corrigé au passage : en changeant de compte pendant un chargement, la
réponse tardive de l'ancien compte pouvait remplacer celle du nouveau.

**Turbos sur le CAC 40, dans le nouveau style.** Le joueur choisit le sens (hausse ou baisse) et la distance à la
barrière ; le ticket annonce le total débité et rappelle le niveau de l'indice qui ferait perdre toute la mise. On ne peut
vendre que ce qu'on détient, et racheter un turbo d'une émission passée est impossible à l'écran comme au serveur. Les
avis de baisse de 10 % (article 62 § 2) ont leur onglet, et le dernier reste affiché en haut de la page. La réponse
tardive d'un autre compte ou de l'autre sens ne peut plus remplacer la bonne.

**Bons du Trésor, dans le nouveau style.** L'ordre se prépare désormais sur la page même, avec le ticket du desk (aperçu
calculé par le serveur, puis confirmation, au marché seulement), et depuis un compte en dinars. « Pourquoi ce prix ? »
additionne le prix pied de coupon et le coupon couru, donne le rendement, et montre l'effet d'un point de taux :
variation du prix ≈ −D·Δy + ½·C·Δy², avec D la duration modifiée et C la convexité de la ligne. Les lignes non cotées
et leur raison, puis les règles du modèle avec leur statut, ont chacune leur onglet.

**Portefeuilles, dans le nouveau style.** Les comptes sont côte à côte, chacun dans sa devise (cinq au plus). Le compte
choisi montre sa valeur dans le temps face à l'argent apporté, son contenu (positions, ordres, exécutions, mouvements),
son risque et la vérification de ses comptes. Une mesure qu'on ne peut pas encore calculer affiche sa raison, jamais un
zéro. Les pages de Négocier envoient directement vers l'ouverture du bon compte (dinars, euros, dollars).

**Une égalité comptable corrigée.** Le serveur vérifiait : valeur − apports = gain réalisé + gain latent. Un dividende
encaissé n'est ni l'un ni l'autre : le compte affichait donc un écart égal au dividende. L'égalité vérifiée est
maintenant : valeur − apports = réalisé + latent + dividendes et coupons nets reçus. Sur un compte réel de test :
9 957,208 − 9 900,000 = 57,208 DT = 0 + 17,208 + 40,000, écart 0,000 DT (avant : 40 DT).

**Un serveur arrêté n'est plus une session fermée.** Quand le serveur ne répondait pas, l'écran demandait de se
reconnecter. Il distingue maintenant la panne (« Le serveur ne répond pas », nouvel essai toutes les 5 secondes) du vrai
refus (« Session requise »). Vérifié en arrêtant puis relançant le serveur.

**Hors ligne et accessible.** La carte et la photo sont dans le projet : le globe fonctionne sans internet. Le choix se
fait aussi au clavier ou dans la liste à côté ; si le système demande moins d'animations, le globe reste immobile.

**Un défaut trouvé en chemin.** Le desk effaçait le portefeuille mémorisé avant de l'avoir relu, et rouvrait toujours le
premier de la liste. Corrigé pour les deux applications.

**Crédits à garder.** Image de la Terre : NASA Goddard Space Flight Center, Reto Stöckli et Robert Simmon, licence
CC BY-SA 3.0 selon sa page Wikimedia Commons (gardés dans `earth/CREDITS.txt`, publié à côté de l'image, et non plus affichés sous le globe). Kit Figma : auteur à compléter.

**Vu en vrai.** Le globe, le desk et la page Options ont été ouverts avec un vrai compte sur les séances rejouées. Sur la
séance du 10/06/2019 (SPY à 288,565 $), l'écart entre le call et le put 290 au 21/06/2019 est de −1,3963 $, égal à
S·e^(−qT) − K·e^(−rT) : la parité call-put est respectée jusque sur l'écran. Le port 4201 a été ajouté aux origines
autorisées (`CORS_ORIGINS`) ; une origine inconnue est toujours refusée (403).

Même contrôle pour les turbos, séance du 28/05/2026 : CAC 40 à 8 182,55, call de barrière 7 935 ; valeur intrinsèque
2,476 €, prime de gap 0,125 €, prix de l'émetteur 2,600 €, affiché 2,60 / 2,61 €, levier 31,4.

Pour les BTA, séance du 30/05/2023 : 14 lignes cotées, de 8,25 % à 9,98 %. BTA 6 % juin 2023 : 999,084 DT pied de coupon,
plus 57,699 DT de couru (351 jours / 365 × 60), soit 1 056,783 DT, affiché 1 056,308 / 1 057,258 DT (± 0,475 DT). Le
rendement se retrouve à la main : (1 060 / 1 056,783)^(365/14) − 1 = 8,25 %.

**Une incohérence d'affichage corrigée.** Le desk écrivait à côté du prix la date de la lecture animée du graphique, qui
défile depuis 2018. Le prix porte maintenant la date de sa propre séance rejouée, la même que celle de la chaîne
d'options, et la lecture du graphique est indiquée à part.

**Une limite dite à l'écran.** Les mesures de risque et les tests de choc portent sur les titres seulement ; si le compte
détient des options ou des turbos, la page l'écrit.

### La page Risque : des chocs mesurés à la place de chocs inventés

La page répond à quatre questions : combien ce compte peut-il perdre en une séance, d'où vient ce risque, que ferait un
krach déjà vécu, et que changerait un ordre avant de le passer. Captures : `design/captures-v2/15` et `16`.

**Le défaut.** Les anciens tests de choc étaient écrits à la main (−20 %, −25 %, −30 %), sans source, et reconnaissaient
les secteurs par leur nom anglais : la plupart des vrais titres n'étaient pas touchés. Le fonds SPY, rangé avec les fonds
obligataires, ne perdait que 3 % dans un « krach actions ».

| Choc | Valeur | Statut |
|---|---|---|
| Pire séance, pires 5 et pires 21 séances du marché du compte | Lues dans les séances rejouées ; chaque titre reprend sa propre variation de ces jours, dividendes rendus à Tunis | Mesuré |
| Actions | −39 % (cotées dans l'EEE ou l'OCDE), −49 % (autres, dont Tunis, et matières premières) : règlement délégué (UE) 2015/35, art. 168 et 169, sans l'ajustement symétrique | Imposé |
| Taux, pour les BTA | +1 point (art. 166 § 2), effet −D·Δy + ½·C·Δy² | Imposé |
| Horizons de 1, 5 et 21 séances ; confiance de 95 % ; 250 séances au plus | | Conception |

- **Le futur reste caché.** Seules les séances déjà terminées sur l'horloge du jeu sont lues. Un compte américain dont la
  partie en est à 2019 ne voit pas le krach de 2020.
- **Même indice que la calibration.** À Tunis, la pire séance est le 16/03/2020 : −3,4 % en rendement simple, soit les
  −3,5 % en logarithme de la salle Archive. À Paris : 07/04/2025, −4,8 % ; à New York, à ce stade du rejeu : 05/02/2018,
  −4,1 %.
- **Un titre pas encore coté** prend la baisse du marché si c'est une action ; un BTA pas encore coté est montré comme
  « non compté », jamais comme une perte nulle.

**Quatre calculs corrigés.** La volatilité annuelle utilisait √365 ; un jour de jeu rejoue une séance, donc √252, comme
le classement. Les dividendes et coupons détachés à Tunis comptaient comme des pertes dans la VaR. Les contributions
effaçaient les titres qui gagnent pendant les pires séances : elles sont maintenant signées et leur somme est l'ES. Le
poids des lignes oubliait les options et turbos dans la valeur du compte.

**Vérifié sur les vrais comptes, en lecture seule.** « Test dividendes TLS » : 250 séances, la 13ᵉ perte est
237,207 DT (VaR) ; la moyenne des 13 pires est 316,289 DT (ES), égale à la somme des trois lignes. La courbe de baisse a
pour sommet 3,06 %, la baisse maximale du serveur. Le prix change toutes les cinq minutes de jeu, ces montants aussi.

**Limites dites à l'écran.** La VaR n'est pas une perte maximale ; options et turbos ne sont pas comptés ; à Paris et à
New York, un dividende ordinaire compte encore comme une baisse. Le Backtest, qui annualisait encore avec 365 jours, a été
corrigé avec sa page (plus bas).

### La page Banque : d'où vient le solde, et ce que coûte un change

Captures : `design/captures-v2/17` et `18`.

- **Le solde s'explique.** Le relevé est regroupé par nature d'opération (dépôts, achats, ventes, dividendes, change),
  et la somme redonne le solde. Si le relevé dépasse 100 lignes, le solde d'avant est ajouté : le total reste exact.
- **La comparaison banque et courtier** est faite à l'instant, à l'ouverture de la page, au millième.
- **Le coût total d'un change est affiché** : ce que la somme vaudrait au cours moyen de la BCT, moins ce qui est reçu.
  Exemple recalculé à la main, cours du 15/05/2019 : 1 000,500 DT, commission 2,001 DT, 1 EUR = 3,34244 TND, donc
  298,733 € reçus ; au cours moyen de 3,34169 ils vaudraient 299,399 €. Coût : 0,666 €, soit 0,22 %.

**Corrigé en même temps.**
- **Un refus est dit avec le devis.** Avant, la banque cotait un change que le courtier refusait ensuite (PEA de moins de
  5 ans, plafond de versements, cash réservé). La même règle, `exchangeRefusal`, sert maintenant au devis et à l'ordre.
- **Un devis périmé se met à jour.** Si le cours du jour ou le compte a changé, la page recharge le devis et le solde, et
  le joueur confirme de nouveau. Avant, il fallait recharger la page.
- **Mêmes mots et mêmes heures que Portefeuilles.** Les deux pages montraient la même opération à une heure d'écart, et
  un coupon y était appelé « dividende ». Les premières lignes, écrites en anglais, sont affichées en français avec la
  bonne devise ; la ligne scellée, elle, n'est pas réécrite.
- Le cash réservé (ordres d'achat ouverts, puts vendus) est affiché à côté du cash disponible.

**Vérifié sur les cinq vrais comptes, en lecture seule** : solde de la banque égal au cash du courtier, sommes par nature
égales au solde. Aucun change n'a été validé depuis cette page ; les tests l'ont fait avec des données d'essai.

**Reste.** Passer un ordre, un dépôt, un change et une ouverture de compte depuis le nouvel écran, puis refaire les autres pages une par une.

### La page Accueil : que s'est-il passé, et que faire maintenant

Capture : `design/captures-v2/19` (fenêtre étroite).

- **Tous les comptes d'un coup d'œil**, chacun dans sa devise, avec son gain depuis l'ouverture. Les devises ne sont pas
  additionnées : un total mélangerait dinars, euros et dollars.
- **La journée du compte choisi.** Gain du jour = (valeur − apports) maintenant, moins (valeur − apports) à la dernière
  fin de journée. Un dépôt ne passe donc jamais pour un gain. La courbe suit ce gain jour après jour.
- **Les trois marchés.** Séance rejouée, nombre d'actions en hausse, stables et en baisse, plus forte hausse et plus forte
  baisse. « Négocier » ouvre le desk avec le compte de ce marché.
- **La suite.** Une seule mission, celle en cours d'abord, et les réglages qui restent à faire. Cette carte disparaît
  quand tout est fait.

**Retiré par rapport à l'ancien Accueil.**
- L'« espace d'exemple », qui montrait des positions et une courbe inventées : toute la page est lue sur le serveur.
- La « variation du jour », qui n'affichait aucun chiffre, et la valeur du compte répétée deux fois.
- La liste des appareils (elle reste dans Paramètres) et les raccourcis qui répétaient le menu.

**Un compte sans titre n'affiche plus « dépassée 1 séance sur 20 »** : il n'a que du cash, donc aucun risque de prix.

**Vérifié sur les cinq vrais comptes, en lecture seule** : gain du jour recalculé (102 330,929 − 102 260,929 = 70,000 DT),
nombre de hausses et de baisses identique à un comptage séparé des mêmes cours. L'Accueil est maintenant la première page du nouvel écran.

### La page Marchés : un marché à la fois, dans sa devise

Captures : `design/captures-v2/20` et `21` (écran large), `22` (fenêtre étroite).

- **Cotes.** Trois cartes : Tunis, Paris, New York, chacune avec la séance rejouée et le nombre de hausses et de baisses.
  On en ouvre une à la fois, donc tous les prix de la liste sont dans la même devise. La page s'ouvre sur le marché du
  compte utilisé.
- **Une ligne se lit sans jargon** : cours, variation sur la séance, « vendre à », « acheter à », écart. L'écart est ce que
  coûte un aller-retour immédiat, avant les frais. On trie par nom, par variation ou par écart.
- **Un clic ouvre le titre à droite** : courbe sur 24 h, 30, 90 ou 180 séances, limites de la séance, frais, et « Négocier »
  avec le compte de ce marché. Les comptes publiés ne s'affichent que pour les actions de Tunis qui en ont.
- **Règles.** Pour chaque règle et chaque marché : le texte, sa source, et ce qu'en fait le jeu (appliqué, dans les
  salles, non simulé).

**Erreur trouvée et corrigée : « BVMT » servait de secteur.** 79 des 85 actions de Tunis portaient le nom de la bourse à
la place de leur secteur. Le classement officiel (`bvmt-sectors.csv`) existait déjà, mais seules les salles le lisaient.
`BvmtSectors` le donne maintenant à toute l'application (cotes, desk, administration). Les 3 actions
sans source vérifiable sont « Non classé ». La base n'a pas été modifiée.

**Retiré ou changé par rapport à l'ancienne page.**
- La liste unique qui mêlait dinars, euros et dollars, et un « meilleur titre » choisi entre les trois.
- La mention d'indices consultables : il n'y en a aucun dans la liste.
- La vidéo YouTube qui se lançait seule : YouTube n'est contacté que si l'on clique sur « Regarder ».
- Les nouvelles sont annoncées comme celles du monde réel, sans effet sur les séances rejouées, qui sont plus anciennes.

### La page Backtest : le même marché et les mêmes coûts que le desk

Captures : `design/captures-v2/23` (écran large), `24` (fenêtre étroite).

**Ce qui était faux dans le calcul, et ce qui est corrigé.**

| Avant | Maintenant | Statut |
|---|---|---|
| Volatilité et Sharpe × √365 | × √252, comme la page Risque et le classement (`RiskAdjusted`) | Conception, une seule convention partout |
| Rendement toujours annualisé, même sur deux mois | À partir de 252 séances seulement | Imposé (normes GIPS) |
| Clôtures brutes : une division d'action passait pour un krach | Cours du desk, divisions et actions gratuites corrigées | Mesuré |
| Dividendes de Tunis ignorés | Versés en cash aux titres détenus, comme au desk | Mesuré (connus depuis 2022) |
| Frais et glissement saisis à la main | Frais du desk avec leur minimum, taxe française sur les achats, frais de la SEC sur les ventes | Imposé et Conception, ceux du desk |
| Glissement fixe de 5 points de base | Prix du fixing de clôture : clôture × (1 ± κ√Q), κ mesuré sur les 21 séances précédentes | Mesuré |
| Fractions d'actions, sans limite de taille | Lots entiers, au plus le volume moyen d'une séance ; rien un jour sans cotation | Conception |
| « Acheter et conserver » rééquilibrait chaque jour | Un seul achat | Correction |
| Référence sans frais, pour un seul titre | Mêmes titres, mêmes séances, mêmes coûts, et sa courbe à l'écran | Correction |
| Dinars, euros et dollars additionnés | Un seul marché par test, comme un compte | Correction |
| Moyennes 10 et 30 séances, arbitraires | Les cinq règles de Brock, Lakonishok et LeBaron (1992) : 1/50, 1/150, 5/150, 1/200, 2/200 | Imposé (publié) |

La décision se prend après une clôture et s'exécute à la clôture suivante : aucun cours futur n'est lu.

**La page.** À gauche le résultat, à droite les réglages, à la place du ticket du desk. Une phrase dit si la stratégie a
fait mieux que de ne rien faire. Le ratio de Sharpe est donné avec sa marge à 95 % (1,96 × l'erreur type de Lo 2002) : quand
la marge le dépasse, la page écrit que le hasard peut expliquer le résultat. Si l'on change un réglage, elle prévient que
le résultat affiché ne lui correspond plus.

**Vérifié avec les vraies séances.** SPY, cours au-dessus de sa moyenne de 50 séances, du 14/03/2018 au 10/06/2019 :
+2,39 % avec 19 ordres, contre +4,94 % en gardant le titre, et un Sharpe de 0,28 ± 1,76. Le même test, recalculé à part
depuis les clôtures en base sans l'effet des ordres sur le prix ni les frais de la SEC, donne 19 ordres, +2,43 % et
+4,95 %.

**Limites dites à l'écran.** Les dividendes ordinaires de Paris et de New York manquent, ceux de Tunis avant 2022 aussi. À
Paris et à New York, les titres sont ceux de l'indice d'aujourd'hui (biais du survivant). Les BTA ne sont pas proposés :
leur rendement vient surtout des coupons. Un test ne laisse aucune trace en base.

**Retiré.** Le choix d'un épisode de crise (la table est vide), les frais à saisir et les dates en UTC.

### Les pages Apprendre : les missions et FinStories

Captures : `design/captures-v2/25` (missions), `26` (présentation), `27` (mission en cours), `28` (bilan), `29` (FinStories),
`30` (lecteur). Les captures 27 et 28 montrent une partie d'essai calculée par le vrai moteur, sans écriture en base : aucun
compte n'avait encore joué de mission.

**Quatre écrans pour une mission.** La liste propose d'abord la mission à faire, puis toutes les autres par niveau. La
présentation donne l'argent de départ, les règles, les objectifs et le poids de chaque partie de la note. La mission se joue
comme au desk : le marché à gauche, le ticket à droite. Le bilan explique la note avec ses preuves, puis permet de rejouer
depuis une décision.

**Ce qui était faux ou trompeur, et ce qui est corrigé.**

| Avant | Maintenant |
|---|---|
| « Missions verrouillées », alors qu'elles se jouaient | Le niveau est présenté comme un conseil |
| Mission coupée par un administrateur : « pas encore jouable » | L'écran dit qu'un administrateur l'a désactivée |
| Confiance de 50 à 100 au ticket, alors que la règle annonce 0 à 100 | De 0 à 100, par pas de 10 |
| « Réagissez à l'événement », sans dire comment | « Passez un ordre dans les deux jours, même un stop » : c'est ce que le moteur vérifie |
| Nombres à l'anglaise, mots « drawdown », « spread », « stress test » | Textes et nombres français ; un prix se tape avec une virgule |
| Histoire d'Inès annoncée en dinars, vidéos en euros | Textes en euros, comme les vidéos |
| Durée d'une histoire : celle du script | Durée réelle des vidéos |

La note, ses poids et ses seuils n'ont pas changé.

**Ce qui est inventé est dit.** Les sociétés des missions sont fictives et leurs cours simulés : la présentation, la mission
et la liste l'écrivent. Le même scénario est rejoué pour tout le monde, donc deux notes se comparent. Sous chaque histoire,
une ligne sépare le vrai de l'inventé : tout est fictif dans les deux premières ; celle de Milan a des personnages fictifs
et de vraies séances.

**Paramètres (Conception).** Note pour réussir : 55 pour la première mission, 65 pour la dernière, 60 pour les autres. Perte
qui arrête la mission : 10 à 20 % de la valeur de départ. La confiance ne compte pas dans la note ; elle n'est interprétée
qu'à partir de 10 ordres comparés.

**Vérifié.** Un test joue les dix missions du début au bilan et relit chaque phrase : aucune en anglais, aucun nombre à
l'anglaise. Non vérifié : une mission jouée en vrai depuis le nouvel écran, car elle s'inscrirait dans le compte.

### Les pages Jouer : les salles et les défis

Captures : `design/captures-v2/31` (salles), `32` (salle Archive, COVID), `33` (salle Direct), `34` (défis).

**Trois écrans.** La page Salles sert à ouvrir une salle (Archive, Arena, Forecast ou Direct), à reprendre une des siennes ou
à entrer avec un code. La page d'une salle reprend la disposition du desk : la courbe à gauche, le ticket à droite, puis la vie
de la salle (récit, classement, bilan des chocs, discussion). La page Défis donne la règle, le classement et la progression.

**La suite de la crise n'est plus racontée d'avance.** Les textes d'une crise ont été écrits après coup : « Pic de l'indice »,
« Creux de l'épisode », « −3,1 % suivront le 17 mars ». Affichés à leur date, ils donnaient la réponse au joueur.

| Moment | Ce que voit le joueur |
|---|---|
| Pendant la partie | Les nouvelles connues ce jour-là, sans chiffre de clôture. Exemple : « Confinement général en Tunisie » le 23 mars 2020 |
| Dernière séance, ou salle terminée | Le résumé, le pic, le creux et tous les chiffres |

Trois épisodes tunisiens (fin 2022, 2023, 2026) n'ont pas de nouvelle datée : ce sont des baisses lentes, et la salle ne
raconte rien avant la fin. Le découpage en phases suit le pic et le creux, donc il attend aussi la fin. Une exception : dans
l'ancien écran, l'hôte peut demander « Voir le creux », ce qui y emmène toute la salle.

**Ce qui était faux ou incohérent, et ce qui est corrigé.**

| Avant | Maintenant |
|---|---|
| Une crise « surprise » donnait son nom | Le nom reste caché jusqu'à la fin |
| La date du prochain événement était visible | Le joueur sait seulement s'il en reste un |
| La salle Direct ne listait que 8 titres | Les 30 valeurs du Dow Jones et SPY |
| Une salle tunisienne proposait des titres américains et français | Seulement les actions de Tunis |
| Le portefeuille d'une salle se lisait aussi hors de la salle | Il ne s'ouvre que par la salle ; un comité partage le même |
| Un ordre en attente ne se voyait pas et ne s'annulait pas | Liste des ordres, avec annulation |

**Paramètres (Conception).** Les règles des salles n'ont pas changé : capital de 100 000, deux votes pour un ordre de comité,
classement au ratio de Sharpe après 5 séances terminées.

**Vérifié.** Un test compare ce que montre le 23 mars 2020 pendant la partie et après. Suites complètes : 670 tests serveur
(11 non lancés), 422 tests de l'écran actuel, 109 du nouvel écran, aucun échec. Vu à l’écran, en lecture seule : huit salles et
la page Défis à 1366 px, une salle et la liste des salles à 360 px. Non vérifié en vrai : ouvrir ou rejoindre une salle, y passer un ordre,
voter, participer à un défi. Les salles vues étaient à leur dernière séance ou sans récit : l'affichage pendant une crise en
cours est couvert par les tests, pas encore vu à l'écran.

### Les pages d'entrée : accueil public, connexion, inscription et évaluation

Captures : `design/captures-v2/35` (accueil public), `36` (connexion), `37` (inscription), `38` (évaluation de départ).

**Le nouvel écran se suffit pour entrer et sortir.** Il renvoyait à l'ancien pour se connecter et n'avait pas de bouton de
déconnexion. Un visiteur est maintenant conduit à la connexion, puis ramené à la page qu'il demandait. Si c'est le serveur qui
ne répond pas, la page le dit et ne demande pas de se reconnecter.

**L'accueil public montre le globe des marchés.** On y choisit un pays pour voir sa bourse, sa devise et ses produits. Aucun
cours n'y est affiché : les données de marché demandent une session.

| Protection | Comment | Statut |
|---|---|---|
| Ouvrir un lien reçu par e-mail ne change rien | Certaines messageries ouvrent les liens toutes seules : seul le bouton agit | Conception |
| L'adresse e-mail ne passe plus dans l'URL | De la connexion au renvoi du lien, elle reste en mémoire du navigateur, hors des journaux du serveur | Conception |
| Une réponse identique, que l'adresse ait un compte ou non | On ne peut pas tester qui est inscrit | Conception |
| Durée des liens | 60 min pour activer le compte, 30 min pour un nouveau mot de passe | Conception |
| Information sur les données à l'inscription | Usage de l'e-mail, ce que voient les autres joueurs, export et suppression | Imposé (loi 2004-63, art. 31) |

**Ce qui était faux ou incohérent, et ce qui est corrigé (dans les deux écrans).**

| Avant | Maintenant |
|---|---|
| L'accueil parlait de « marchés fictifs » et de « tables de mortalité » | Ce que la plateforme fait vraiment : cours réels, argent virtuel |
| Messages du serveur et e-mails sans accents | Accents rétablis dans la connexion, le compte et les e-mails |
| Le lien « Besoin d'aide ? » des e-mails n'était pas cliquable | Il l'est |
| Une étape « Confirmer le transfert » avant le nouveau mot de passe | Le formulaire s'affiche tout de suite |

**Vérifié.** 670 tests serveur (11 non lancés), 421 de l'écran actuel, 122 du nouveau, aucun échec. Toutes ces pages ont été
ouvertes à 360 px, sans débordement ; l'accueil, la connexion, l'inscription et l'évaluation ont aussi été vus à 1366 px. L'état
déconnecté et les étapes de l'évaluation ont été simulés dans la page, sans rien envoyer. Non vérifié en vrai : une
connexion, une inscription, un e-mail reçu, une déconnexion et une évaluation complète depuis le nouvel écran. Les e-mails
ne partent pas encore (mode aperçu) et leurs liens ouvrent l'ancien écran.

### Finboursa : une réponse que l'on peut manipuler

Captures : `design/captures-v2/39` (simuler une vente), `40` (ouverture depuis le ticket d'ordre, panneau agrandi), `41`
(alertes), `42` (téléphone).

Le robot est présent sur toutes les pages. Son panneau reprend le style du nouvel écran. Il voit la page ouverte, le titre et
l'ordre en cours de saisie, et il ne passe jamais d'ordre. Sous le ticket d'actions, un bouton lui fait examiner l'ordre saisi.

| Ce que l'on peut faire dans une réponse | D'où vient le résultat | Statut |
|---|---|---|
| Déplacer la taille d'un choc | Calcul exact dans la page : chaque ligne × le choc, comme sur le serveur (un test compare deux chocs) | Conception (choc uniforme) |
| Déplacer la quantité d'un ordre | Le moteur de contrôle avant ordre, interrogé quand le curseur s'arrête ; rien n'est enregistré | Règles du moteur d'ordres |
| Chercher une quantité acceptée après un refus | Le même moteur | Règles du moteur d'ordres |
| Choisir une ligne du graphique | Propose de l'analyser ou d'en simuler la vente | Conception |
| Trier les chiffres par nature et voir leur source | Observé, calculé, simulé ou hypothèse : étiquette posée par le serveur | Selon le chiffre |

Les conversations passées se rouvrent, se poursuivent et se suppriment une par une. Tout effacer demande une confirmation.

**Ce qui était faux ou incohérent, et ce qui est corrigé.**

| Avant | Maintenant |
|---|---|
| La comparaison avant/après affichait des dinars, même pour un compte en euros ou en dollars | La devise du compte |
| Un titre connu par son code ISIN n'était pas compris dans une question ; les réponses et alertes affichaient ce code | Il est compris, et le nom du titre s'affiche |
| « Qu'est-ce que la prime pure ? » ou « le CET1 ? » n'obtenaient pas de définition | Une définition |
| Un portefeuille cité plus tôt l'emportait sur celui de la page | Celui de la page |
| Des liens menaient à une page de stress test inexistante | La bonne page |

**Vérifié.** 679 tests serveur (11 non lancés), 421 de l'écran actuel, 135 du nouveau, aucun échec. À l'écran, à 1366 px et
360 px : discussion, alertes, réglages, journal, conversations passées, sans débordement à 360 px. Les examens d'ordre et les
curseurs de quantité ont interrogé le vrai moteur. Les questions n'ont pas été envoyées au vrai service de conversation, pour
ne rien écrire dans le compte : la réponse au choc et celle sur la diversification étaient simulées à partir des vraies positions.
Non vérifiés en vrai : une conversation enregistrée, le micro et la voix.

### Le Laboratoire : IA, stress test et actuariat, à manipuler

Captures : `design/captures-v2/43` (provisions, téléphone) et `44` (gestion actif-passif, téléphone).

Chaque page donne d'abord la réponse en clair, puis laisse bouger les réglages. Un curseur relance le vrai calcul du serveur
quand il s'arrête ; seule la page de stress test montre, pendant le mouvement, l'estimation de l'IA, annoncée comme telle.

| Page | Ce que l'on peut faire | D'où vient le résultat |
|---|---|---|
| IA de prédiction | Choisir le marché et le modèle, lire s'il y a un signal | Années jugées par un modèle qui n'a appris que sur les années d'avant ; un signal n'est annoncé qu'à partir de t = 3 |
| Agent | Suivre ses ordres et leur coût, face à « tout garder » et à la moyenne mobile | Séances rejouées, mêmes prix et mêmes frais pour les trois |
| Explicabilité | Changer une variable d'un titre et voir la prévision changer | Le modèle lui-même ; les valeurs restent dans l'intervalle qu'il a connu |
| Stress test bancaire | Régler les huit chocs et la force du scénario | Moteur exact ; l'estimation de l'IA est ensuite comparée au calcul exact |
| Calculer une prime | Contrats, fréquence, coût, chargements | Récurrence de Panjer, sans tirage au hasard |
| Simuler les pertes | Lancer un tirage, le revoir, le comparer au calcul exact | Monte Carlo du serveur, reproductible par sa graine |
| Estimer les provisions | Cliquer sur un montant du triangle et le changer | Cinq méthodes, facteurs et queue réglables |
| Capital économique | Portefeuille, durée, niveau de confiance | VaR moins perte attendue |
| Gestion actif-passif | Modifier chaque montant reçu ou versé, et le taux | Bilan revalorisé pour 25 mouvements de taux |
| Risque de manipulation | Revoir de vrais pumps heure par heure | À chaque heure, la surveillance ne connaît que le passé |
| Réaction aux actualités | Lire l'effet moyen d'une nouvelle, séance par séance | Étude d'événement (§10 unvicies) |

Les portefeuilles d'assurance restent fictifs et annoncés comme tels. Les banques, les pumps et les nouvelles sont réels.

**Ce qui était faux ou incohérent, et ce qui est corrigé.**

| Avant | Maintenant |
|---|---|
| Le capital économique sur plusieurs années multipliait le résultat d'un an par la durée | La durée entre dans la fréquence des sinistres et tout est recalculé : bonnes et mauvaises années se compensent. Exemple par défaut sur 4 ans : 12 474 DT, au lieu de 4 × 7 176 = 28 704 DT |
| Le texte d'un scénario de crise ne citait pas tous ses chocs | Il les cite tous (un test le vérifie) |
| Une recommandation de l'IA pouvait venir d'un autre marché que celui affiché | Seulement celles du marché affiché |
| Des titres s'affichaient par leur code ISIN, et des variables par leur nom informatique | Le nom du titre, et une phrase pour chaque variable |
| Un second fichier de messages, sans accents, masquait le bon dans toute la plateforme | Un seul fichier, accentué |
| Des messages et libellés d'actuariat étaient en anglais | En français |

**Limite à connaître.** Le capital économique se calcule exactement tant que la probabilité de n'avoir aucun sinistre reste
représentable par l'ordinateur. Au-delà (par exemple 20 000 contrats à un sinistre par an), la page l'explique et ne donne pas de chiffre.

**Vérifié.** 684 tests serveur (11 non lancés), 421 de l'écran actuel, 147 du nouveau, aucun échec ; lint et build des deux
écrans au vert. Les douze pages ont été ouvertes avec les vraies données, à 1366 px et 360 px ; l'IA, l'agent et
l'explicabilité sur les trois marchés. Le tirage Monte Carlo n'a pas été lancé pour de vrai depuis le nouvel écran, car le
serveur l'enregistre dans le compte : son résultat était simulé dans la page. De même, aucun scénario ni calcul n'a été
enregistré ou supprimé.

### Les Paramètres et l'Administration

**Paramètres : trois pages.** Profil (nom, niveau, affichage), Sécurité (mot de passe, connexion en deux étapes, export et
suppression du compte) et Appareils connectés.
- Contraste élevé et animations réduites s'enregistrent et s'appliquent au clic. Un nom en cours de saisie n'est pas perdu.
- Quatre réglages enregistrés n'avaient aucun effet dans la plateforme (thème des graphiques, difficulté, résumé de
  marché, e-mails de sécurité). Ils ne sont plus proposés ; les valeurs déjà enregistrées ne sont pas touchées.
- La devise et le fuseau préférés ne servaient qu'à l'ancien tableau de bord : même traitement.

**Administration : chacun ne voit que ce que son rôle permet.** L'écran suit les droits du serveur, qui reste le seul juge.

| Rôle | Pages | Dans « Supervision » |
|---|---|---|
| Administrateur | Comptes, Supervision, Utilisateurs, Journal d'audit | tout |
| Animateur | Supervision | marchés, joueurs, contenus, modèles et scénarios ; pas la santé technique |
| Auditeur | Supervision, Journal d'audit | santé, et le reste en lecture ; pas les joueurs |

- Fermer ou rouvrir un marché demande un motif, lu par les joueurs, et le mot de passe. Suspendre un titre demande une confirmation.
- Lire une adresse e-mail entière demande un motif, inscrit au journal.
- Une ligne du journal s'ouvre et se lit en français : montant dans sa devise, nature, origine, appareil.
- Si une partie du serveur ne répond pas, le reste s'affiche et la page dit ce qui manque.

**Ce qui était faux, et ce qui est corrigé.**

| Avant | Maintenant |
|---|---|
| Les mouvements d'argent étaient inscrits au journal d'audit sans maillon : le contrôle de nuit signalait des ruptures | Toute ligne passe par le même point d'écriture (`AuditService.append`) et reçoit son maillon |
| « Réactiver » pouvait remettre en jeu l'un des 973 titres suspendus faute de données ou parce qu'ils sont fictifs | Refusé par le serveur : seul un titre suspendu par l'administration peut être remis en jeu |
| La liste des titres montrait les premiers seulement | Recherche parmi tous les titres |
| L'alerte s'intitulait « Journal d'audit modifié », ce qui affirme une cause | « Chaîne du journal d'audit rompue » : le fait constaté |

**À savoir pour la soutenance.** Les lignes n° 423 et n° 430 ont été écrites avant la correction, sans maillon. Personne ne les a
modifiées. Le journal est en ajout seul : on ne les réécrit pas, donc le contrôle continuera de les signaler jusqu'à leur purge, au
bout d'un an. Toute autre rupture serait nouvelle.

**Vérifié.** 687 tests serveur (11 non lancés), 421 de l'écran actuel, 165 du nouveau, aucun échec ; lint et build des deux écrans
au vert. Les huit pages ont été ouvertes à 1366 px et 360 px, l'Administration avec les trois rôles.

**Limite.** La base n'a encore aucun administrateur : l'Administration a été vue avec des réponses simulées dans la page, jamais
avec le vrai serveur. Les Paramètres aussi, pour ne rien changer au compte. À refaire en vrai une fois le premier administrateur désigné.

### Rien de perdu entre l'ancien et le nouvel écran

Avant de poursuivre la revue, chaque page de l'ancien écran a été comparée à la nouvelle, texte par texte. Toutes les adresses existaient déjà. Il manquait des détails, remis en place :

| Page | Remis |
|---|---|
| FinStories | histoires à reprendre, couleurs de Milan, état Nouveau / En cours / Vu, compétence à travailler en premier |
| Salles | code de la salle, ratio de Sharpe et bilan pédagogique, dernière nouvelle, pire baisse déjà vue, dates des crises, étapes d'une partie, aller au creux de la crise |
| Défis, Missions | titres équivalents ; missions aussi conseillées |
| Marchés | d'où viennent les cours, fonds propres et marge nette |
| IA, Stress test, Risque | années d'apprentissage, mesure du ton des nouvelles, seuils de résistance, détail choc par choc, concentration (HHI), méthode |
| Actuariat | tableaux par année, facteurs cumulés, paiements contre survenus, effet de chaque facteur, ratio combiné, seuils de ruine, marges d'erreur à 95 % |
| Toutes | bandeaux des cours et des actualités, état du serveur, lien « Aller au contenu » |
| Accueil public | liste « Disponible maintenant » |

Trois choix de sécurité et de jeu : les bandeaux s'arrêtent à la demande, et ne défilent pas si l'appareil demande moins d'animations ; « Aller au creux » est réservé à l'hôte et demande une confirmation, car l'horloge ne revient pas en arrière ; aucune page n'annonce la date d'un événement à venir.

Laissés de côté volontairement : les analyses de la page IA qui répétaient les pages Agent et Explicabilité, sept réglages sans effet, l'aperçu de l'accueil public fait de données d'exemple, et les textes qui révélaient la suite d'une crise rejouée.

Vérifié par 174 tests du nouvel écran et 421 de l'ancien. À l'écran, avec des réponses simulées : Marchés, Provisions, FinStories, Salles, une salle Archive, Appareils et la page introuvable, à 1366 et 360 pixels de large ; l'accueil public à 1366 pixels. Les autres ajouts seront vus pendant la revue, avec un compte réel.

### Le thème clair, et la voix de Finboursa

**Thème clair.** Un bouton « Clair / Sombre » se trouve en bas du menu et en haut des pages d'entrée ; le même choix est dans Paramètres, Profil. Il est gardé sur l'appareil, pas dans le compte. Sans choix, l'écran reste sombre.

| Règle | Valeur | Statut |
|---|---|---|
| Contraste des textes, sur la page, les cartes, leur barre de titre et les champs | 4,5 au moins | Imposé (WCAG 2.1, critère 1.4.3) |
| Teintes claires (bleu, vert, rouge, ambre plus foncés que dans le thème sombre) | choisies pour passer ce seuil | Conception, vérifiée par un test |

Toutes les pages lisent les mêmes variables de couleur : un seul bloc définit le thème clair. Le graphique du desk, dessiné dans un canevas, reçoit sa propre palette. Le contrôle a aussi montré que le gris des petits textes du thème sombre était trop faible sur les barres de titre (3,76) ; il est éclairci. Le rouge des baisses, repris du kit, reste à 4,16 sur ces barres.

**Voix.** La voix injectée est bien celle retenue à l'essai d'écoute. Une phrase produite par le service a été comparée à l'extrait choisi, avec l'empreinte de locuteur d'XTTS (similarité cosinus) :

| Phrase lue par | Proche de l'extrait choisi | Proche de la voix Ana |
|---|---|---|
| « Finboursa » | 0,645 | 0,117 |
| « Ana » | 0,081 | 0,613 |

Mais si le service vocal est arrêté, une voix du navigateur prend le relais. Deux corrections : les réglages le disent maintenant clairement, et la voix choisie revient d'elle-même dès que le service tourne, sans recharger la page.

### Un marché, un pays

À l'écran, un marché est toujours nommé par son pays : Tunisie, France, États-Unis. Les noms de bourses (BVMT, Euronext,
Dow Jones) et de fournisseurs de données (Alpaca, IEX) n'apparaissent plus dans les écrans du nouveau front ni dans les
messages du serveur. Ils restent à deux endroits où ils sont la preuve : les textes cités (règlements, tarifs, avis), qui
justifient le statut « Imposé », et ce rapport. « CAC 40 » et « SPY » restent aussi : ce sont les sous-jacents des
turbos et des options.

### Le nom et le fond des pages

**Nom.** L'application s'appelle « Market Trading Room » partout où son nom s'affiche : en-tête des pages d'entrée, titres
des onglets, README. « PIF » reste le nom du projet académique, de la base et des paquets de code.

**Fond.** Dans le thème sombre, les pages montrent un marché en arrière-plan. Ce n'est pas une photo : le dessin est
calculé par `design/fond/fond_marches.py` à partir de 178 vraies séances de SPY (16/12/2019 au 28/08/2020), avec leurs
chandeliers, volumes et moyennes sur 20 et 60 séances. Il n'y a donc aucun droit d'image à payer. Un voile garde les
textes lisibles : 84 % dans l'application, 80 à 55 % sur l'accueil public, 40 % derrière les formulaires, dont le texte est
sur une carte pleine. Le fond disparaît en thème clair et en contraste renforcé.

### Les actualités en direct

**Page.** « Marchés › Actualités en direct » réunit une chaîne de télévision en direct et le fil des dépêches. Une seule
chaîne joue à la fois, parmi six vérifiées à l'écran le 30/12/2026, dont deux en français. Le fil montre six dépêches à la fois
(Conception : assez pour connaître la journée, assez peu pour être lues), chacune avec sa source, son titre, son âge et une image.
Il est relu chaque minute ; les nouvelles dépêches attendent derrière un bouton, pour que rien ne bouge pendant la lecture.

**Sources.** Aux deux agences américaines (Finnhub, Marketaux) s'ajoutent quatre flux publics de la presse française : Le Monde,
Le Figaro, BFM Business et France 24. Marketaux n'est lu qu'une fois par heure : l'offre gratuite s'arrête à 25 appels par jour (Imposé).

**Images.** La photo est celle que la source publie avec son titre. Elle lui appartient : seule son adresse est gardée, en mémoire,
jamais en base. Un logo répété sur plusieurs articles est écarté. Sans photo, la page montre une image du sujet (bourse, banque,
énergie, technologie, entreprise, monde), trouvée par les mots du titre et dessinée pour le projet
(`design/actualites/illustrations.py`). Les photos sont demandées en HTTPS sans dire de quelle page elles viennent ; le journal
voit toutefois l'adresse réseau du lecteur, comme pour toute image d'un autre site.

**Données personnelles.** YouTube n'est contacté que si le joueur lance une chaîne, sur le domaine sans cookies de suivi
(`youtube-nocookie.com`) et dans un cadre isolé. Aucune information du compte ne lui est transmise.

**Panne corrigée.** Du 04/12 au 30/12/2026, le fil affichait des dépêches anciennes alors que les nouvelles arrivaient en
base : leur traduction dépendait du modèle de Finboursa, désactivé, et échouait sans message. La traduction a maintenant son
propre client vers le modèle local (`llama3.1:8b`, environ 6 s par titre, mesuré), son propre fil d'exécution pour ne pas
retarder l'horloge du marché, et une panne est écrite au journal. Un titre déjà traduit n'est plus écrasé à la collecte.
Seul un titre public est envoyé au modèle, sur la même machine.

### Des pages sans descriptions

Les petites phrases d'explication sous les titres, les chiffres et les champs ont été retirées de toutes les pages du nouvel écran,
ainsi que les textes qui se répétaient. Restent les unités, les erreurs, les raisons d'un calcul impossible, et ce qu'entraîne une
action sensible (suppression du compte, changement d'adresse ou de mot de passe). Une mise en garde n'est donnée qu'une fois : les
options et turbos absents de la mesure du risque sont signalés sur la page Risque. Les justifications des paramètres sont dans ce rapport.

### La revue page par page (en cours)

**Pages d'entrée : revues** (accueil public, connexion, inscription, e-mails, accès refusé). Trois corrections :
- une adresse inconnue affichait « Page pas encore refaite » ; elle affiche « Page introuvable », sans recopier les paramètres du
  lien, qui peuvent contenir un code à usage unique ;
- l'onglet « Sessions » s'appelle « Appareils », comme sa page ;
- sur téléphone, la ligne du mot de passe ne se coupe plus au milieu des mots.

Les liens internes écrits dans les pages ont été comparés à la liste des adresses : tous mènent à une page. 166 tests du nouvel écran, aucun échec.

**Accueil et Marchés : revus** (30/12/2026), en grand et à 360 px. Corrections :
- « depuis l'ouverture », répété sur chaque compte, n'est plus écrit (il reste lu par les lecteurs d'écran) ;
- les boutons qui doublaient un onglet (« Règles des trois marchés », « Voir les cotes ») sont retirés ;
- sur téléphone, les comptes et les marchés tiennent sur une ligne à faire glisser : les chiffres du compte choisi restent en haut ;
- le contenu est déclaré comme zone principale, pour les lecteurs d'écran ;
- un titre de dépêche s'arrête à quatre lignes, et la page d'accueil d'une institution n'est plus prise pour une dépêche.

### Installer le projet sur un autre poste

Un script (`scripts/installer.ps1`) crée la base, la remplit et tire des secrets propres au poste ; le guide est dans
`docs/GUIDE_INSTALLATION.md`. La base partagée (`database/pif.dump`, 18 Mo) contient les données de marché et le compte de
démonstration. En sont retirés : les autres utilisateurs, les sessions, les jetons, le journal de sécurité et les conversations. Le
relevé bancaire y est rescellé avec des clés de démonstration, pour que les vraies clés ne quittent pas le poste d'origine.
Vérifié le 30/12/2026 depuis une copie neuve : démarrage, connexion, cinq comptes, et un rapprochement bancaire équilibré
(71 lignes, 71 sceaux valides).

## 11. Ce qui reste (CHECKLIST)

- **Marché tunisien :** terminé, robots « zéro-intelligence » compris (§10 quater vicies).
- **Marché français :** terminé pour le rejeu ; plus tard, dividendes ordinaires, salles et meneur de jeu sur Paris.
  À rechercher : une éventuelle taxe sur les transactions à Tunis.
- **Marché américain :** rejeu et salle « Direct » terminés ; restent les dividendes américains.
- **Options et turbos :** terminés : options européennes sur SPY (pricer, chaîne, ticket, échéance) et turbos sur le
  CAC 40 (émission du jour, barrière, financement, dividendes, avis de 10 %).
- **Banque du joueur :** terminée (consultée et informée, avis scellés, journal en ajout seul et chaîné, rapprochement,
  change entre les comptes au cours BCT) ; reste, si le temps le permet, le délai de règlement-livraison.
- **Classes d'actifs (§2) :** actions, fonds, matières premières (fonds cotés), devises (change à la banque) et
  obligations de l'État (24 lignes de BTA négociables, §10 septies vicies).
- **Anciens modules :** corrigés, et les sept titres fictifs suspendus (§10 septdecies) ; les missions gardent leurs sociétés
  fictives, annoncées comme telles à l'écran ; reste à trancher la date du fil d'actualités.
- **Administration (§5) :** faite (six chantiers, §10 octodecies) ; reste à désigner le premier administrateur pour la
  démonstration. Facultatif : inventaire des modèles, cycle de publication, détection de collusion.
- **Évaluation de départ et parrainage :** faits (§10 novodecies) ; reste à voir une qualification de filleul en vrai.
- **Classement ajusté du risque :** fait (§10 quinquies vicies).
- **Robots zéro-intelligence :** fait (§10 quater vicies).
- **Ordres en attente d'un joueur absent :** fait (§10 tervicies).
- **Audit de cohérence des modules anciens :** fait (§10 duovicies).
- **Réaction aux actualités :** fait (§10 unvicies).
- **Risque de manipulation :** fait (§10 vicies) ; restent, si utile, un ARMA–GARCH avant le CUSUM et le lien en
  lecture avec un portefeuille.
- **Notes de recherche :** rangées dans `docs/recherche/` (rapports) et `docs/recherche/notes/` (notes détaillées).
- **Obligations :** faites (§10 septies vicies) : 24 lignes de BTA négociables (17 à fiche officielle, 7 à coupon
  mesuré), cotées sur la courbe officielle, coupons nets de la retenue, remboursement au pair, écran `/bonds`. Les 28
  autres lignes restent suspendues.
- **Tests, lint et build :** au vert, archive du serveur comprise (§10 sexies vicies) ; repassés après les BTA
  (631 tests serveur, 411 tests d'écran, build sous le budget).
- **Assistant Finboursa :** renommé, voix neuronale et dictée locales (XTTS-v2, Whisper) (§10 octies vicies) ; voix en continu vérifiée en vrai
  dans la plateforme.
- **FinStories :** l'histoire de Milan, niveau avancé, publiée avec son thème italien (§10 novies vicies) ; restent à
  tourner les reels 5 et 6.
- **Nouvel écran :** menu en sept sections et globe des marchés faits (§10 tricies) ; section Négocier entièrement
  refaite (desk, Options SPY, Turbos, BTA), ainsi que Accueil, Marchés, Portefeuilles, Risque, Banque et Backtest, et vues avec les vraies données ; sections Apprendre (missions et
  FinStories) et Jouer (salles et défis) refaites ; pages d'entrée refaites (accueil public, connexion, inscription,
  e-mails, évaluation) ; Finboursa refait et présent sur toutes les pages ; Laboratoire entièrement refait (IA, agent, explicabilité, stress test,
  actuariat) ; Paramètres et Administration refaits. Toutes les pages existent dans le nouvel écran ; restent la revue page par
  page, l'essai de l'Administration avec un vrai administrateur, puis le remplacement de l'ancien écran.
- **Avant la soutenance :** visuel de la plateforme, revue page par page, puis nouveau dépôt Git.

---

## Annexe — où trouver les preuves

| Sujet | Script ou code | Résultat |
|---|---|---|
| Calibrage du marché | `market-data/calibration/calibrate.py` | `results/calibration.json`, `results/calibration.md`, `bvmt-regimes.csv` |
| Bêtas et repères du crash | `crash-betas.py`, `sector-betas.py` | `bvmt-betas.csv`, `bvmt-sector-betas.csv` |
| Sauts et après-choc | `jump-aftermath.py` | `results/jump_aftermath.json` |
| Ordres massifs | `massive-orders.py` | `results/massive_orders.json` |
| Validation | `validate-games.py` + `GameValidationRun` | `results/stylized_facts.json` |
| Épisodes de crise | `market-data/crises/measure-episodes.py` (`--history` pour 2020) | `CrisisTimelineCatalog` |
| Import 2020-2021 | `market-data/cmf/ingest-cmf-2020-2021.mjs` | sauvegarde `backups/pif_market_20261223_113420_avant_import_2020_2021.dump` |
| Moteur de rejeu | `backend/.../market/BvmtReplay.java` | `BvmtReplayTest` |
| Classement ajusté du risque | `backend/.../trading/RiskAdjusted.java`, migration `V28__challenge_risk_metrics.sql` | `RiskAdjustedTest`, `ChallengeServiceTest`, `challenges.page.spec.ts` |
| Recherches sourcées | `docs/recherche/*.md` | notes détaillées dans `docs/recherche/notes/` |
| Fiches de place | `backend/.../market/MarketProfile.java`, `TickTable.java` | `MarketProfileTest` |
| Rejeu de Paris | `backend/.../market/EuronextReplay.java`, route `GET /api/market/france` | `EuronextReplayTest` |
| Données américaines | `market-data/us/ingest-alpaca.mjs` | `ingest-alpaca.test.mjs` (4 tests) |
| Séance des marchés | `backend/.../market/MarketSessionControl.java`, migration V22 | `MarketSessionControlTest` |
| Performances des joueurs | `backend/.../admin/PlayerPerformance.java`, `GET /api/admin/platform/players` | `PlayerPerformanceTest` |
| Supervision et alertes | `backend/.../ops/JobJournal.java`, `OpsMonitor.java`, migration V23 | `OpsMonitorTest` |
| Rôles séparés | `backend/.../security/StaffRole.java`, migration V24 | `StaffRoleTest`, `AdminPlatformWriteTest` |
| E-mail masqué | `backend/.../privacy/PiiMask.java`, `POST /api/admin/users/{id}/email/reveal` | `PiiMaskTest`, `AdminEmailRevealTest` |
| Journal d'audit chaîné | `backend/.../audit/AuditChain.java`, migration V25 | `AuditChainTest` ; sauvegarde `backups/pif_platform_20261224_175230_avant_admin_V22_V25.dump` |
| Stress test sur vraies banques | `backend/.../stress/TunisianBanks.java` | `StressEngineTest`, `docs/STRESS_TEST.md` |
| Règles comparées | `backend/.../market/MarketRules.java`, `frontend/.../trading/market-rules.page.ts` | `MarketRulesTest` |
| Rejeu américain | `backend/.../market/EodReplay.java`, `UsReplay.java` | `UsReplayTest` (6 tests) |
| Entrées des options | `market-data/us/ingest-options-inputs.mjs`, `market-data/us/options/` (mesures) | `iv_vs_vix_2024_2026.csv` (137 dates), `spreads_by_price_20261223.txt` |
| Options sur SPY | `backend/.../options/` (`OptionPricer`, `OptionMarket`, `OptionBook`, `OptionsRepository`), migration `V11__options.sql`, `frontend/.../trading/options.page.ts` | `OptionPricerTest`, `OptionMarketTest`, `OptionBookTest` (16 tests) |
| Entrées des turbos | `market-data/euronext/ingest-turbo-inputs.mjs`, `market-data/euronext/turbos/measure_dividends.py`, `MESURES.md` | `cac40_dividend_points.csv` (62 jours de détachement) ; sauvegarde `backups/pif_market_20261223_210116_avant_estr_cac40gr.dump` |
| Turbos sur le CAC 40 | `backend/.../turbos/` (`TurboMarket`, `TurboBook`, `TurbosRepository`), migration `V12__turbos.sql`, `frontend/.../trading/turbos.page.ts` | `TurboMarketTest`, `TurboBookTest` (12 tests), `turbos.controller.spec.ts` (4 tests) |
| Contrôle d'accès | Règles dans chaque service (filtre sur le joueur, `requireMember`, `requireHostOrFacilitator`, `assertAdmin`) | `AccessControlTest` (6 tests, 101 tentatives en HTTP plus le score des défis, base jetable) |
| Secrets | `config/PifProperties` (`strongSecret`, `aesKey`), `backend/.env.example` | `SecretsInRepositoryTest` (2 tests), `ConfigTest` |
| Avis signés | `bank/AdviceSignature`, `Bank.inform`, `Reconciliation`, migration `V17__bank_advice_signatures.sql` | `AdviceSignatureTest` (5 tests), `BankDatabaseTest` |
| Journal infalsifiable | `bank/LedgerChain`, `Bank.inform`, `Reconciliation`, migration `V18__bank_ledger_chain.sql` | `LedgerChainTest` (4 tests), `BankDatabaseTest` (4 tests de falsification) |
| Change entre les comptes | `bank/ForeignExchange`, `PortfoliosService.exchange`, migrations `V19__currency_exchange.sql` et `V20__fx_conversions_append_only.sql`, `frontend/.../trading/bank.page.ts` | `ForeignExchangeTest` (12 tests), `BankDatabaseTest`, `bank.page.spec.ts` |
| Cours de change BCT | `market-data/fx/ingest-bct.mjs` | `ingest-bct.test.mjs` (4 tests) ; sauvegarde `backups/pif_market_20261224_150237_avant_change_bct_etf_matieres.dump` |
| Fonds de matières premières | `market-data/us/ingest-alpaca.mjs` (groupe `COMMODITY`), `market-data/us/catalogue-commodities.sql` | 6 × 2 256 séances ; liste Tier 1 LULD du 01/07/2026 |
| IA de prédiction | `backend/.../ai/` (`AiPanelLoader`, `AiDataset`, `AiModelRegistry`, `AiService`), `frontend/.../ai/ai-lab.page.ts` | `AiServiceTest` (12 tests) ; mesure `AiWalkForwardReport` → `docs/IA_WALK_FORWARD.md` |
| Ton des nouvelles | `backend/.../ai/` (`LoughranMcDonald`, `NewsSentiment`, `SentimentMeasure`), listes `backend/src/main/resources/sentiment/`, route `GET /ai/sentiment`, import `market-data/news/ingest-alpaca-news.mjs` | `NewsSentimentTest` (6 tests) ; mesure `SentimentReport` → `docs/SENTIMENT.md` |
| Titres fictifs suspendus | `market-data/retire-fictional.sql` | 7 lignes, puis 0 ; sauvegarde `backups/pif_market_20261224_165202_avant_suspension_titres_fictifs.dump` |
| Backtest sur les séances rejouées | `backend/.../backtest/BacktestService.java` | `BacktestServiceTest` (5 tests), `BacktestEngineTest` (8 tests) |
| Agent de trading | `backend/.../ai/` (`AgentSimulator`, `AgentService`), route `GET /ai/agent`, `frontend/.../ai/agent.page.ts` | `AgentServiceTest` (7 tests) ; mesure `AgentReport` → `docs/AGENT_TRADING.md` |
| Traçabilité de l'argent | `audit/MoneyTrail`, `TradingRepository.insertCashEntry`, `GlobalExceptionHandler`, `AdminService` (champs visibles), page Journal d'audit | `AccessControlTest` (parcours complet), `PersonalDataDatabaseTest` |
| Fiche sécurité | `docs/FICHE_SECURITE.md` (Top 10 OWASP 2025) | `SecurityControlsTest` (8 tests HTTP), `AuditServiceTest` |
| Score des défis | `challenges/ChallengeService`, `ChallengeAccounts`, migration `V16__challenge_accounts.sql`, page Défis | `ChallengeServiceTest` (4 tests), `AccessControlTest` |
| Données personnelles | `docs/DONNEES_PERSONNELLES.md`, `backend/.../privacy/` (`PublicName`, `RetentionService`, `PersonalDataService`), migrations `V14__public_names.sql` et `V15__account_erasure.sql`, page Sécurité | `PublicNameTest` (3 tests), `RetentionDatabaseTest` (2 tests), `PersonalDataDatabaseTest` (2 tests, base jetable), spec de la page Sécurité (export) |
| Accès concurrents | `trading/PortfoliosService` (`run`, `deskReservation`), `orderbook/OrderBookService`, `rooms/MarketRoomsRepository` (`lockRoom`, `activeMemberForUpdate`) | `ConcurrencyLoadTest` (9 scénarios, base jetable, `-Dpif.loadtest=true`) |
| Banque du joueur | `backend/.../bank/` (`Bank`, `BankRepository`, `Reconciliation`, `BankAdminController`), migration `V13__bank.sql`, `frontend/.../trading/bank.page.ts`, recherche `docs/recherche/Banque et courtier trois marchés.md` | `BankDatabaseTest` (10 tests, base jetable), `ReconciliationTest` (2 tests), `bank.page.spec.ts` (2 tests) ; sauvegarde `backups/pif-platform-avant-banque-2026-12-23.dump` |
| Salle Direct | `backend/.../market/LiveUsFeed.java`, `LiveUsController.java` (`GET /api/market/live`), `rooms/MarketRoomsService.java` | `LiveUsFeedTest` (6 tests) |
| Comptes en dollars, frais SEC | `backend/.../trading/Accounts.java`, migration `V10__dollar_accounts.sql`, `market-data/us/catalogue-djia.sql` | `AccountsTest` ; sauvegarde `backups/pif_market_20261223_163304_avant_catalogue_djia.dump` |
| Comptes en euros, PEA, taxe | `backend/.../trading/Accounts.java`, `TransactionTax.java`, migrations `V8__accounts.sql` et `V9__tax_refund.sql`, `market-data/euronext/catalogue-cac40.sql` | `AccountsTest`, `TransactionTaxTest` |
| Import du CAC 40 | `market-data/euronext/ingest-euronext.mjs` | sauvegarde `backups/pif_market_20261223_142125_avant_import_euronext.dump` |
| Salles et meneur | `backend/.../rooms/` | `GameMasterCrashTest`, `MassiveOrderTest`, `AfterShockTest`, `CircuitBreakerTest`, `SameSeedSameGameTest` |
| Évaluation de départ | `backend/.../onboarding/` (`PracticeScenario`, `QuizBank`, `ScoreGrid`, `OnboardingService`), migration `V26__onboarding_diagnostic.sql`, `frontend/.../onboarding/` | `PracticeScenarioTest`, `QuizBankTest`, `ScoreGridTest`, `RecommendationTest`, `onboarding.page.spec.ts` |
| Parrainage | `backend/.../referral/`, migration `V27__referrals.sql`, `auth/AccountService.register`, `settings/profile/profile-progress.components.ts` | `ReferralCodesTest`, `register.page.spec.ts` |
| Risque de manipulation | `market-data/crypto/fetch-pump-events.mjs`, `backend/.../actuarial/` (`Cusum`, `PumpEvents`, `MarketIntegrity`, `MarketIntegrityController`), `frontend/.../actuarial/market-integrity.*` | `CusumTest`, `MarketIntegrityTest`, `market-integrity.page.spec.ts` |
| Réaction aux actualités | `backend/.../ai/NewsReaction.java`, route `GET /api/ai/news-reaction`, `frontend/.../actuarial/news-reaction.*` | `NewsReactionTest`, `news-reaction.page.spec.ts` |
| Bons du Trésor | `market-data/bonds/activate-bta.sql`, `bta-actives.csv`, `backend/.../market/BtaMarket.java`, `bonds/BondPricer.java`, `trading/PortfoliosService` (`bondEvent`), route `GET /api/market/bonds`, `frontend/.../trading/bonds.page.ts` | `BtaMarketTest` (8 tests), `CouponWithholdingTest`, `BondPricerTest`, `BondLifecycleDatabaseTest` (base jetable), `bonds.controller.spec.ts` ; sauvegarde `backups/pif_market_instruments_20261226_avant_activation_bta.dump` |
| Voix de Finboursa | `voice-service/` (XTTS-v2, Whisper), `backend/.../echo/EchoVoice.java`, `EchoVoiceController.java` (`/api/echo/voice`), `frontend/.../core/echo/echo-voice.service.ts`, panneau `echo/echo-panel.component.*` | `EchoVoiceTest` (8 tests), `echo.spec.ts` |
| Histoire de Milan | `content/stories/piazza-reel1…4/`, `frontend/public/stories/ines-piazza-affari/`, `backend/.../learning/stories/StoryCatalog.java` (`ines-piazza-affari`), `frontend/.../stories/story-videos.ts` (`STORY_THEME`), `styles/stories.css` | `StoryCaptionsFrTest` (6 tests), `story-videos.spec.ts`, `story-feed.page.spec.ts` |
| Globe des marchés | `frontend/projects/v2/src/app/market-choice/` (`geography.ts`, `globe-math.ts`, `market-globe.component.ts`), `frontend/projects/v2/public/earth/CREDITS.txt` | `geography.spec.ts`, `globe-math.spec.ts` (16 tests) |
| Options, nouveau style | `frontend/projects/v2/src/app/options/`, logique commune `frontend/src/app/trading/options.controller.ts` | `options.page.spec.ts` (4 tests), `options.controller.spec.ts` |
| Turbos, nouveau style | `frontend/projects/v2/src/app/turbos/`, logique commune `frontend/src/app/trading/turbos.controller.ts` | `turbos.page.spec.ts` (5 tests), `turbos.controller.spec.ts` |
| BTA, nouveau style | `frontend/projects/v2/src/app/bonds/`, logique commune `frontend/src/app/trading/bonds.controller.ts` | `bonds.page.spec.ts` (5 tests), `bonds.controller.spec.ts` |
| Portefeuilles, nouveau style | `frontend/projects/v2/src/app/portfolios/`, logique commune `frontend/src/app/trading/portfolios.controller.ts` et `create-portfolio.controller.ts` | `portfolios.page.spec.ts` (7 tests) |
| Vérification des comptes, dividendes compris | `backend/.../trading/Analytics.java` | `ReconciliationTest` (3 tests) |
| Risque, nouveau style | `frontend/projects/v2/src/app/risk/`, logique commune `frontend/src/app/risk/risk.controller.ts` | `risk.page.spec.ts` (7 tests), `risk-analytics.page.spec.ts` |
| Marchés et Règles, nouveau style | `frontend/projects/v2/src/app/markets/` (liste dans `market-list.ts`) | `markets.page.spec.ts` (17 tests) |
| Backtest, nouveau style | `frontend/projects/v2/src/app/backtesting/`, logique commune `frontend/src/app/backtesting/backtest.controller.ts` | `backtesting.page.spec.ts` (8 tests côté v2, 2 côté front actuel) |
| Missions, nouveau style | `frontend/projects/v2/src/app/learn/`, logique commune `frontend/src/app/learning/*.controller.ts` | `learn.pages.spec.ts` (8 tests), `learning-pages.spec.ts`, `LearningTextsFrTest` (dix missions jouées en entier) |
| FinStories, nouveau style | `frontend/projects/v2/src/app/stories/`, logique commune `frontend/src/app/stories/story-feed.controller.ts` | `finstories.page.spec.ts` (3 tests), `story-feed.page.spec.ts` |
| Salles et défis, nouveau style | `frontend/projects/v2/src/app/play/`, logique commune `frontend/src/app/rooms/*.controller.ts` et `frontend/src/app/challenges/challenges.controller.ts` | `play.pages.spec.ts` (12 tests) |
| Pages d'entrée, nouveau style | `frontend/projects/v2/src/app/entry/`, logique commune `frontend/src/app/auth/**/*.controller.ts` et `frontend/src/app/onboarding/onboarding.controller.ts` | `entry.pages.spec.ts` (13 tests), `shell.component.spec.ts` |
| Finboursa, nouveau style | `frontend/projects/v2/src/app/finboursa/`, logique commune `frontend/src/app/echo/echo-panel.controller.ts` | `finboursa.spec.ts` (13 tests), `EchoScenarioServiceTest` (3 tests), `EchoIntentRouterTest` |
| IA, agent, explicabilité et stress test, nouveau style | `frontend/projects/v2/src/app/lab/`, logique commune `frontend/src/app/stress/stress-testing.controller.ts` | `lab.pages.spec.ts` (6 tests), `StressServiceTest`, `StressModelServiceTest` |
| Actuariat, nouveau style | `frontend/projects/v2/src/app/actuarial/`, logique commune `frontend/src/app/actuarial/*.controller.ts` | `actuarial.pages.spec.ts` (6 tests) |
| Paramètres, nouveau style | `frontend/projects/v2/src/app/settings/`, logique commune `frontend/src/app/settings/**/*.controller.ts` | `settings.pages.spec.ts` (5 tests), `security.page.spec.ts`, `sessions.page.spec.ts` |
| Administration, nouveau style | `frontend/projects/v2/src/app/admin/`, rôles dans `shell/sections.ts`, logique commune `frontend/src/app/admin/**/*.controller.ts` | `admin.pages.spec.ts` (13 tests côté v2, et ceux de l'écran actuel), `AdminPlatformWriteTest` |
| Mouvements d'argent chaînés au journal | `backend/.../audit/AuditService.java` (`append`), `MoneyTrail.java` | `MoneyTrailDatabaseTest` (base jetable) |
| Capital sur plusieurs années, courbe de taux | `EconomicCapital.java`, `Alm.java` | `EconomicCapitalAlmTest` |
| Récit d'une crise sans la suite | `backend/.../rooms/CrisisTimelineCatalog.java` (`briefsSeen`), `ArchiveReplay.java` | `ArchiveReplayTest`, `CrisisTimelineCatalogTest` |
| Secteurs officiels de Tunis | `backend/src/main/java/com/pif/api/market/BvmtSectors.java` | `BvmtSectorsTest` (3 tests) |
| Accueil, nouveau style | `frontend/projects/v2/src/app/home/` (calculs dans `home-figures.ts`) | `home.page.spec.ts` (14 tests) |
| Bandeaux des cours et des actualités, nouveau style | `frontend/projects/v2/src/app/shell/` (`quotes-tape`, `news-tape`), logique commune `frontend/src/app/shared/market-pulse/market-pulse.controller.ts` et `news-wire/news-wire.controller.ts` | `tapes.spec.ts` (3 tests) |
| Thème clair | `frontend/src/app/core/theme/theme.service.ts`, `frontend/projects/v2/src/styles.css`, `shared/theme-switch.component.ts` | `theme.service.spec.ts` (2 tests), `theme-contrast.spec.ts` (3 tests) |
| Banque, nouveau style | `frontend/projects/v2/src/app/bank/`, logique commune `frontend/src/app/trading/bank.controller.ts`, `PortfoliosService.exchangeRefusal` | `bank.page.spec.ts` (7 tests côté v2, 8 côté front actuel) ; refus dans le devis : vu en vrai (PEA, cash réservé), sans test serveur dédié |
| Chocs mesurés et réglementaires | `backend/.../trading/StressScenarios.java`, `backend/.../finance/BondMove.java`, `BvmtReplay.marketReturns`, `EodReplay.marketReturns` | `StressScenariosTest` (6 tests), `RiskStudioTest` |
| Panne distinguée d'une session fermée | `frontend/src/app/core/api/api-client.ts`, `frontend/projects/v2/src/app/shell/` | `api-client.spec.ts`, `shell.component.spec.ts` |
