# Checklist 2 — ce qui reste à faire

Trois sources, relues le 23/12/2026 :
- le **petit cahier des charges** (« Simulateur de marché financier », A.-M. Hugues) ;
- le **cahier des charges PIF 2026-2027** (`docs/requirements/PIF_Cahier_des_Charges_2026-2027.pdf`) ;
- les **questions du jury** posées après lecture du cahier, et ce qui reste de la checklist 1 (`docs/CHECKLIST.md`).

Ordre = priorité. Même règle que la checklist 1 : chaque paramètre est Mesuré, Imposé ou de Conception, rien d'arbitraire.

## 1. Petit cahier des charges (le jury le vérifie ligne par ligne)
Déjà couverts : plusieurs joueurs avec login et mot de passe, portefeuille vide au départ, actions et options (options SPY, turbos CAC 40), achat et vente au marché ou à cours limité, pas de vente à découvert, carnet d'ordres visible et trié avec exécution partielle, graphiques d'analyse technique, aide en ligne, cours simulés, meneur de jeu et crashs, échelle de temps, joueurs fictifs qui passent des ordres massifs.
- [x] **Compte en banque séparé** : un compte espèces par compte-titres dans un schéma `bank` à part. Le courtier consulte la banque avant qu'un montant sorte (réponse oui ou non) et l'informe de chaque mouvement, dans la même transaction. Écran « Ma banque » (solde, rapprochement, relevé). Règles réelles relevées sur les trois marchés : `docs/recherche/Banque et courtier trois marchés.md`. Laissés de côté, assumés : délai de règlement-livraison et change.
- [x] **Accès concurrents à la base de données** : test de charge `ConcurrencyLoadTest` (9 scénarios sur la vraie application, base jetable) : achats et ventes simultanés sur un compte, ordre envoyé 20 fois, 40 joueurs sur le même titre, carnet entre joueurs, salle pleine, crédit, options et turbos. Ni double dépense, ni position négative, banque = courtier. Tableau des verrous dans `RAPPORT.md` (§ 10 quater). Cinq défauts trouvés et corrigés, dont la capacité des salles et le crédit en salle.

## 2. Sécurité : données des utilisateurs et flux de transactions (cahier PIF §4)
Le jury posera des questions dessus. Chaque nouvelle fonction, à commencer par la banque, est conçue avec sa sécurité, pas après.

Déjà en place :
- mots de passe en Argon2id ;
- secrets de double authentification chiffrés en AES-256-GCM ;
- jetons JWT signés et à durée limitée ;
- limitation du nombre de requêtes (`ThrottleInterceptor`) ;
- ordres idempotents (`client_order_id` : un même ordre n'est jamais exécuté deux fois) ;
- verrous sur les lignes et par titre ;
- journal d'audit.

**Données des utilisateurs**
- [x] **Inventaire des données personnelles** : `docs/DONNEES_PERSONNELLES.md` (finalité, lecteurs, durée, protection de chaque donnée), d'après la loi 2004-63, le RGPD et la CNIL. Corrigé : les autres joueurs ne voient plus que « Prénom N. » (avant : nom complet, voire e-mail) ; purge chaque nuit des sessions et jetons (6 mois) et du journal de sécurité (1 an).
- [x] **Droits de l'utilisateur** : consulter, exporter et supprimer ses données. Fait : « Exporter mes données » (fichier JSON complet, sans les secrets) et « Supprimer le compte », désormais un effacement immédiat (avant : simple marque « en attente » qui laissait conversations, commentaires et messages). Les deux redemandent le mot de passe ; l'historique de jeu reste, anonyme.
- [x] **Contrôle d'accès testé** : un joueur ne peut ni lire ni modifier le portefeuille, la banque ou les ordres d'un autre. Les droits du joueur, du meneur de jeu et de l'administrateur sont séparés. Un test pour chaque route sensible. Fait : `AccessControlTest`, 101 tentatives en vraies requêtes HTTP, toutes refusées, sans effet ; 7 contrôles positifs. Corrigé : l'exécution d'une proposition de comité vérifiait les droits après avoir écrit. Trouvé et corrigé : le score des défis était saisi par le joueur ; il est maintenant lu par le serveur sur un compte de défi dédié, une seule fois.
- [x] **Secrets** : aucun secret dans le code ni dans l'historique Git, à vérifier avant le nouveau dépôt. Les clés restent dans `.env`. Fait : fichiers actuels propres (3 968 lus) ; l'historique contenait 4 secrets encore en service (ancien `.env` commité), qui sont changés ; le serveur refuse désormais un secret de moins de 32 caractères (RFC 7518 § 3.2) ; `SecretsInRepositoryTest` refait le balayage à chaque lancement. Le nouveau dépôt doit partir d'un historique neuf.

**Flux de transactions** (à construire avec la banque)
- [x] **Atomicité** : le mouvement du courtier et l'avis à la banque sont écrits dans la même transaction ; si la banque refuse, rien n'est écrit (testé). La boîte d'envoi (*outbox*) ne serait utile qu'avec une banque distante.
- [x] **Avis signés et idempotents** : identifiant unique fait (un avis reçu deux fois compte une fois, un avis modifié est refusé, testé). Fait : sceau HMAC-SHA256 (RFC 2104) sur tous les champs de l'avis, clé partagée hors base ; la banque refuse un sceau faux, garde le sceau, et le rapprochement revérifie chaque ligne : une ligne écrite en base sans la clé est signalée, une ligne sans sceau est refusée par la base.
- [x] **Journal infalsifiable** : ajout seul fait. La base refuse `UPDATE`, `DELETE` et `TRUNCATE` sur `bank.*` et sur `platform.portfolio_cash_entries`, ainsi qu'une ligne dont le solde n'est pas « précédent + montant » (testé). Fait : chaîne HMAC-SHA256 par compte, avec une clé propre à la banque, hors base ; le rapprochement la parcourt et signale la première ligne cassée, et écrit chaque soir l'empreinte du relevé dans le journal du serveur. Testé en désactivant les garde-fous : ligne retirée, réécrite, ancienne modifiée, toutes repérées.
- [x] **Rapprochement** : chaque soir (23 h 30) et à la demande de l'administrateur (`GET /api/admin/bank/reconciliation`), compte par compte, au millième. Sur la base réelle : 22 comptes, 0 écart.
- [x] **Traçabilité (§4)** : chaque opération d'argent est tracée dans l'audit (qui, quand, depuis quelle adresse), et l'administrateur peut la consulter. Fait : une trace `CASH_MOVEMENT` par mouvement, écrite dans la même transaction (pas de mouvement sans trace) ; joueur, session, adresse en empreinte (jamais l'adresse), avis bancaire ; les refus (banque ou courtier) sont tracés aussi ; l'administrateur voit une empreinte courte, avec deux raccourcis « Mouvements » et « Refus ». Testé en HTTP.

**Pour le jury**
- [x] **Fiche sécurité** : un tableau menace → protection → preuve (le test qui la démontre), aligné sur le Top 10 de l'OWASP. Fait : `docs/FICHE_SECURITE.md`, Top 10 OWASP 2025, une preuve par ligne. Ajouté `SecurityControlsTest` (connexion, jetons, CSRF, en-têtes, injection, erreurs, en HTTP). Corrigé : 20 alertes npm de l'outillage (dont Vite, exécution de code à distance) ; Angular 22.3.4, ESLint 10.17 ; `npm audit` à 0. Reste : analyse des dépendances Java.

## 3. Cahier des charges PIF 2026-2027
- [x] **IA de prédiction (§3.4.1) sur les vraies données** : aujourd'hui, les modèles (`ai/AiDataset`) apprennent sur une série fictive générée. Les réentraîner sur les séances rejouées (BVMT, CAC 40, New York), avec un découpage chronologique et sans information du futur.
  Fait : un modèle par marché et par année (walk-forward purgé), appris sur les séances d'avant l'année de jeu ; l'écran prédit la séance en cours sans montrer son résultat et ne note que les années passées. Mesuré : rien à New York ni à Paris ; à Tunis, un signal faible mais stable (corrélation de rang 0,09 à 0,17, t ≥ 7,7 chaque année), dû à l'autocorrélation des rendements. 12 tests sans fuite du futur ; `docs/IA_WALK_FORWARD.md`.
- [x] **Agent intelligent de trading (§3.4.2)** : aucun agent ne décide seul d'acheter ou de vendre. Il faut un agent qui joue dans le rejeu, dont chaque décision est expliquée et comparée à des stratégies de référence (acheter et conserver, moyennes mobiles).
  - Fait : un agent avec son propre portefeuille (100 000 dans la monnaie du marché) joue le rejeu des trois marchés, aux prix et coûts d'un joueur, à l'enchère d'ouverture. Il n'achète que si la prédiction walk-forward paie le coût aller-retour et explique chaque décision (raison et contributions de Shapley). Il est comparé à « acheter et conserver » et à la moyenne mobile de 50 séances, sur l'année de jeu et sur chaque année passée. Résultat honnête : le signal de Tunis ne paie pas les coûts, sauf en 2019. Écran `/ai/agent`, 7 tests, mesure dans `docs/AGENT_TRADING.md`, rapport §10 terdecies.
- [x] **Analyse des sentiments (§3.4.3)** : vérifier qu'elle lit les vraies actualités (`market_news_items_real`) et qu'elle alimente bien la prédiction et l'aide à la décision.
  - Fait : les titres inventés sont remplacés par 10 842 vraies nouvelles par société du Dow Jones (Alpaca, 29/04 → 22/12/2026, importées après sauvegarde), notées avec le dictionnaire de Loughran et McDonald (2011). Mesuré : le ton suit la même séance (t = 2,5) mais ne prédit pas la suivante (t = 0,6). Il est donc montré à côté des prédictions et des décisions de l'agent, comme contexte, sans commander d'ordre. Tunis et Paris n'ont pas de nouvelles par société : l'écran le dit. 6 tests, mesure dans `docs/SENTIMENT.md`, rapport §10 quattuordecies.
- [x] **Stress test sur de vraies banques (§3.5.2)** : les deux profils actuels sont fictifs (« Banque conventionnelle fictive » et une banque participative). Il faut les remplacer par des banques tunisiennes cotées, avec leurs comptes publiés : banques conventionnelles (BIAT, Attijari, STB…) et banque participative (Wifak, cotée à la BVMT), plus d'autres si des comptes sont disponibles.
  - Fait : BIAT, Attijari bank et Wifak (participative), reconstituées à partir de leurs états financiers au 31/12/2025 (CMF). Le scénario central redonne le résultat net et le coût du risque publiés. Le Tier 1 recalculé d'Attijari est de 11,47 % contre 11,26 % publié. Seuils et règles de la BCT : circulaires 2018-06, 2014-14 et 2018-10 ; ni coussin ni levier. La sensibilité des défauts vient de la BCE (WP 1515, 75 pays dont la Tunisie), car la mesure tunisienne est nulle (reports de 2020, radiations). Chaque paramètre est étiqueté Mesuré, Imposé, panel externe ou Conception, à l'écran. STB écartée : créances classées non publiées. Seule Wifak franchit un seuil (scénario combiné sévère, choc de liquidité). 18 + 11 tests serveur, 14 tests d'écran ; `docs/STRESS_TEST.md`, rapport §10 quindecies.
- [x] **Matières premières et devises (§2)** : rien n'est négociable aujourd'hui. Il faut trancher entre :
  - les ajouter (par exemple le change TND / EUR / USD entre les comptes, au cours réel) ;
  - justifier par écrit qu'elles sortent du périmètre.
  - Fait, devises : la banque change l'argent entre les comptes du joueur en dinars, euros et dollars, au cours moyen BCT du jour rejoué (2 266 cours, 2017-2026, importés après sauvegarde). Fourchette de 15 pips (circulaire BCT 2016-01, art. 17), commission de 2 ‰ (tarif BTK 2025). Euro contre dollar : le croisé des deux cours. La banque est consultée avant le débit, puis informée des deux mouvements, dans une seule transaction ; avis de change en ajout seul. Écran « Ma banque ».
  - Fait, matières premières : six fonds cotés à New York, un par famille (or GLD, argent SLV, pétrole USO, gaz UNG, cuivre CPER, agriculture DBA), rejoués comme SPY sur 2 256 séances réelles (Alpaca), tous en Tier 1 LULD. Le joueur achète une part du fonds, pas la matière. Ils apparaissent sous « Fonds » et sous « Matières premières ». Ni la salle Direct, ni les contrats à terme.
  - Retiré : le filtre « Devises » du bureau, toujours vide (le change se fait à la banque). Corrigé au passage : la recherche par classe `COMMODITY`, `BOND` ou `FX` faisait échouer la requête ; le message de provision insuffisante disait « DT » sur un compte en euros ou en dollars.
  - Tests : 12 tests du bureau de change, 3 tests en base (deux mouvements ou aucun, avis incohérent refusé, ajout seul), 9 tests d'écran ; suite serveur 513 tests, 0 échec ; écran 388 tests. Rapport §10 sexdecies.
- [x] **Obligations (§2)** : elles figurent aussi dans les objectifs du cahier des charges et ne sont pas négociables (le filtre « Obligations » reste vide). Vérifier les données disponibles (emprunts obligataires cotés à la BVMT, bons du Trésor), puis les ajouter ou justifier leur absence.
  - Fait : courbe zéro-coupon officielle de Tunisie Clearing importée (1 773 jours, 2019-2026, 21 maturités) ; catalogue BVMT reclassé (471 lignes obligataires et 519 droits suspendus, migration V21) ; pricer `BondPricer` (échéancier, coupon couru exact/365, prix, taux, duration, convexité, emprunt amortissable ; 9 tests) ; règlement mesuré à J+2 séances.
  - Fiches trouvées (26/12/2026) : le site de la Bourse répond sous `tunis-stockexchange.com`. 20 avis téléchargés (`data/raw/bvmt-avis-obligations/`) : 27 lignes de BTA avec ISIN, taux, jouissance et échéance, dont 17 de nos 52 lignes (`market-data/bonds/bta-fiches-officielles.csv`), et deux tranches de l'emprunt national (2022 T3, 2023 T1 : amortissement constant après franchise). Les avis confirment le coupon annuel à la date anniversaire de l'échéance, et la mesure du jour de coupon sur les transactions retrouve les dates officielles.
  - Fait (26/12/2026, après sauvegarde) : 24 lignes de BTA négociables, 17 à fiche officielle et 7 à coupon mesuré (mois concordant sur au moins deux séances) ; les 28 autres restent suspendues. Prix plein coupon sur la courbe officielle de la séance rejouée (écart médian de 0,0475 point au prix traité sur 102 transactions), coupon couru à J+2, fourchette mesurée de 0,475 DT par titre, commission de 0,05 % (plafond de la Bourse), retenue de 20 % sur les coupons (art. 52-I-c), remboursement au pair à l'échéance. Ordres au marché seulement, pas dans les salles de jeu. Écran « Bons du Trésor (BTA) » avec les règles et leur statut. Achat vérifié au bureau ; cycle achat, coupon et remboursement testé sur base jetable. Rapport §10 septies vicies.
- [x] **Audit de cohérence des modules plus anciens que les trois marchés** : tableau de bord, backtest, IA, XAI, ÉCHO, défis, actuariat, administration. Vérifier que chacun lit les vrais cours rejoués et l'horloge de jeu, et non plus les anciens titres fictifs ou une date réelle.
  - Fait (24/12, lecture du code et de la base, sans modification) : backtest, IA, XAI, agent, actuariat, défis et graphiques du bureau lisent les séances rejouées et s'arrêtent à la dernière clôture vue par le joueur ; ÉCHO lit les mêmes sources. Les 21 salles en base ont un type (Archive, Arena, Forecast, Direct).
  - Gardé tel quel, par décision : le bandeau « Actualités » affiche les dernières dépêches réelles (2026), sans lien avec la séance rejouée (aucune dépêche en base ne date des séances 2018-2025) ; les missions MarketQuest restent sur les sept titres d'exercice, dans un bac à sable étiqueté.
  - Restes sans effet visible : repli « fictif » d'une salle créée par l'API sans type ou sans entrepôt (une salle Arena ancienne marquée ainsi) ; exemple étiqueté « données d'exemple » sur le tableau de bord vide. Rapport §10 duovicies.
  - Fait : le backtest ne lit plus que les séances déjà rejouées (fin à la veille de la séance de chaque marché) et refuse les titres fictifs. Le tableau de bord affiche la VaR et l'ES en montant (217,25 DT, soit 2,3 %), au lieu de « 21 725 % ». Les pages Marchés, Risque, Stratégies et Administration n'affichent plus de date future ni de libellé « fictif ». Du code mort sur titres absents de la base est retiré (TNDB, EURT, `BondValuation`). Sont déjà cohérents : IA, agent, XAI, ton des nouvelles, stress test, défis, actuariat (hypothèses affichées). Rapport §10 septdecies.
  - Fait, après sauvegarde : les 7 anciens titres fictifs (CTB, MDX, OLV, SFX, TEK, ATL, GOV) sont suspendus en base et marqués non négociables (`market-data/retire-fictional.sql`, idempotent ; aucune position, aucun ordre, aucune liste de suivi dessus).
  - Proposé : les missions gardent ces sociétés fictives comme exercice, avec la mention à l'écran (nouvel écran, RAPPORT §10 tricies).
  - À trancher : le fil d'actualités, qui montre des nouvelles de 2026 à côté d'une séance de 2023 ; l'espace « exemple » du tableau de bord.
- [x] **Administration (§5)** : vérifier dans l'écran que l'administrateur gère bien les données de marché, les actualités, les modules de formation, les modèles d'IA, les scénarios de stress test, les paramètres des simulations et les performances des joueurs. Les routes existent côté serveur.
  - Fait :
    - premier administrateur désigné au démarrage (`ADMIN_BOOTSTRAP_EMAIL`) ;
    - ouverture et fermeture de chaque marché avec motif affiché aux joueurs ; « Profondeur », lu par aucun moteur, est retiré ;
    - tableau des performances sous pseudonyme, avec export CSV tracé ;
    - journal des tâches, fraîcheur des données et alertes ;
    - rôles animateur et auditeur appliqués côté serveur ;
    - e-mail masqué, et « Révéler » tracé avec son motif ;
    - journal d'audit en ajout seul et chaîné, vérification affichée.

    Rapport §10 octodecies.
  - Reste : désigner le compte administrateur de la démonstration ; puis, en option, les chantiers 7 à 10 de la recherche (inventaire des modèles, cycle de publication, collusion, bulletin de clôture).

- [x] **Évaluation de départ et parrainage** (demande du 24/12) : diagnostic avant la première utilisation, deux méthodes, trois niveaux, parcours proposé ; code de parrainage à l'inscription.
  - Fait :
    - méthode pratique : 6 décisions sur 10 000 DT fictifs, vraies séances BVMT du 28/02 au 31/03/2020 ;
    - méthode quiz : 5 micro-cours, 15 questions ;
    - score et niveau calculés par le serveur (25/25/30/20 ; avancé seulement avec 60 en risques) ;
    - niveau initial gardé à part, historique, reprise, double envoi sans effet, « Plus tard » ;
    - parrainage : 20 points honorifiques par filleul vérifié ayant fini une mission, 10 filleuls au plus.

    Rapport §10 novodecies.
  - Reste : voir une qualification de filleul en vrai (il faut un filleul vérifié qui finit une mission).

- [x] **Réaction aux actualités (Actuarial Lab)** (demande du 24/12) : le pump-and-dump transposé aux actions, par une étude d'événement sur les vraies nouvelles de New York.
  - Mesuré : écart positives − négatives de +0,90 point avant la nouvelle et +0,31 point le jour même, rien après ; aucun avantage pour un joueur qui lit la nouvelle (50,5 % le lendemain). Rapport §10 unvicies.
- [x] **Risque de manipulation (Actuarial Lab)** (demande du 24/12) : CUSUM sur de vrais pump-and-dump, puis perte d'une exposition fictive.
  - Fait :
    - 433 pumps réels (journal de Hu et al., cours publics Binance), données locales non redistribuées ;
    - CUSUM horaire, h tiré de l'ARL₀ ; taux de signal mesuré, comparé à une fenêtre témoin (60 % contre 48 %) ;
    - sévérité mesurée sur les seuls événements antérieurs, Poisson amincie, moteur Monte Carlo et Panjer réutilisés ;
    - onglet à trois zones (paramètres, surveillance, distribution des pertes), aucune écriture en base.

    Rapport §10 vicies.
  - Reste, facultatif : ARMA–GARCH avant le CUSUM ; exposition lue d'un portefeuille.

## 4. Questions du jury
Déjà couverts : algorithme du carnet (prix, puis origine, puis temps), stop-loss et take-profit sur le dernier cours, génération des cours (pont brownien, σ de Parkinson), crash choisi par le meneur, courbe d'après-crash (GJR-GARCH mesuré), retour en arrière refusé et justifié (un vrai marché ne recule pas, une partie se rejoue à l'identique avec sa graine).
- [x] **Preuve des robots zéro-intelligence** (reprise de la checklist 1) : des robots calibrés sur nos titres doivent retrouver la fourchette et la profondeur du carnet latent. Résultat présenté en tableau, réel contre robots.
  - Fait : robots de Smith, Farmer et al. (2003) sur 38 titres, calés sur le σ seulement. Fourchette retrouvée (mesurée encadrée par les robots à 30 min et à une séance pour 21 titres sur 25). Profondeur non retrouvée : impact linéaire (exposant 1,04) contre √R mesuré sur la BVMT (0,495). Le moteur garde la racine carrée mesurée ; phrase du rapport corrigée. Rapport §10 quater vicies.
- [x] **Déclenchement des ordres en attente** : vérifier qu'un stop se déclenche au bon cours même si le joueur ne revient pas (les cotations écoulées sont parcourues à la visite suivante), et l'écrire dans le rapport.
  - Vérifié : à la visite suivante, le serveur parcourt une à une les périodes de 5 minutes écoulées ; le stop s'exécute dans la période où le dernier cours l'a atteint (BVMT art. 5.5.4), au cours de cette période, jamais au cours de la visite ni deux fois. `StopCatchUpTest` (5 tests).
  - Corrigé : le classement d'une salle valorisait un joueur absent sur des titres que son stop aurait déjà vendus. Les ordres en attente de chaque membre sont désormais rattrapés à l'horloge de la salle avant le classement. Suite serveur : 612 tests, 0 échec. Rapport §10 tervicies.
- [ ] Facultatif, non demandé : stop suiveur et ordres liés (OCO).

## 5. Reste de la checklist 1 (section 7, « Avant la soutenance »)
- [x] Classement ajusté du risque dans les salles et les défis (Sharpe, diversification), aucun badge qui récompense le risque. Fait : ratio de Sharpe hors apports, classé après 5 séances, IPG gardé comme bilan, migration V28 (RAPPORT §10 quinquies vicies).
- [x] Ranger `reports/` et `research_notes/` dans `docs/`. Fait : `docs/recherche/` (4 rapports) et `docs/recherche/notes/` (18 notes) ; liens corrigés dans le rapport, la calibration et `calibrate.py`.
- [x] Tests, lint et build au vert. Fait le 24/12/2026 : serveur 620 tests, interface 409 tests, lint, build sans avertissement, archive .jar construite et démarrée (RAPPORT §10 sexies vicies).
- [ ] Nouveau dépôt Git et premier commit.
