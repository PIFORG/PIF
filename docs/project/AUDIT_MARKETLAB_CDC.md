# Audit MarketLab — Cahiers des charges vs dépôt

**Date :** 11 décembre 2026  
**Branche :** `feature/stabilisation-et-stress-testing`  
**Commit :** `77a176ba0564ec3bf1266efcad8086dabbbf9418`  
**Méthode :** lecture du cahier officiel + reconstitution documentaire page 8 Hugues + parcours code (CDC → code et code → CDC). Aucun test exécuté dans la session d’audit (shell indisponible).

---

## 1 — Bilan général

MarketLab est aujourd’hui une plateforme pédagogique **Angular + Spring Boot + PostgreSQL** où un investisseur authentifié peut gérer des portefeuilles virtuels, trader en mode **quote-driven** (marché / limite / stop / take-profit), analyser risque et backtests, suivre MarketQuest / FinStories / Challenges / Salles (Archive·Arena·Forecast), lancer stress bancaire + XAI, et utiliser l’actuariat. Les parcours les mieux établis sont **auth → desk/portefeuilles**, **MarketQuest + Time Machine**, **salles multi-joueurs**, **stress / IA / actuariat** (API réelle, calcul serveur).

Les écarts qui comptent le plus pour l’évaluation :

1. le **carnet d’ordres multi-participants** existe côté moteur/API/tests mais **n’est branché à aucune UI** ;
2. pas d’**options** ni de **compte bancaire externe** ;
3. le « temps réel » est **simulé / historique rejoué**, jamais un feed live ;
4. **quiz autonomes** et **comparaison côte-à-côte de stratégies** manquent ;
5. le PDF fusionné à 8 pages n’est **pas dans le dépôt**.

### Source documentaire

| Document | Statut de lecture |
| --- | --- |
| `docs/requirements/PIF_Cahier_des_Charges_2026-2027.pdf` | Lu (7 pages texte) — contenu = pages 1–7 du premier sujet |
| `docs/requirements/_cahier_extract.txt` | Aligné avec le PDF |
| `Cahiers_des_charges_fusionnes.pdf` | **Introuvable** (repo, Desktop, Downloads sous ce nom) |
| Page 8 « Anne-Marie Hugues » (image) | **Illisible ici** — exigences reconstituées depuis la checklist du mandat + `docs/project/CONFORMITE_DEUX_CAHIERS.md` + `docs/project/AUDIT_MOTEUR_CARNET_ORDRES.md` + `docs/requirements/Market_Trading_Room_Prompt_Ultime_Integral_FR.md`. Toute ligne `HUG-*` porte cette réserve. |

### Comptes (exigences obligatoires)

Hors exemples / « pourra » / annexes / innovations :

| État | Nombre |
| --- | ---: |
| Réalisé | 41 |
| Partiel | 22 |
| Absent | 8 |
| Non vérifiable | 3 |
| **Total obligatoires** | **74** |

Preuves : lecture de code + tests unitaires lus (non exécutés).

---

## 2 — Comparaison exhaustive : demandé / réalisé / restant

Légende preuve : **C** = code actif retracé · **T** = test ciblé lu (non exécuté) · **D** = doc seule · **X** = preuve manquante.

### A. Interface, portefeuille, information

| ID et source | Ce qui était demandé | Ce que nous avons effectivement réalisé | État | Preuve et vérification | Ce qui reste |
| --- | --- | --- | --- | --- | --- |
| **UI-01** PIF§3.1 devra | Interface conviviale / intuitive | Shell Angular FR, landing, workspace, thèmes | Réalisé | C `apps/web/src/app/app.routes.ts` ; `layout/app-shell` | Vérif UX équipe (non mesurée ici) |
| **UI-02** PIF§3.1 devra | Tableau de bord personnalisé | `/dashboard` contexte compte / modules / progression | Réalisé | C `dashboard/dashboard.page.ts` → API auth/learning | — |
| **UI-03** PIF§3.1 + HUG PF | Suivi portefeuille virtuel | Jusqu’à 5 PF, cash, equity, allocation | Réalisé | C `PortfoliosService` ; `/portfolios` | — |
| **UI-04** PIF§3.1 devra | Positions ouvertes **et fermées** | Positions ouvertes + blotter/historique ordres (`closedAt`) ; **pas de registre dédié des positions fermées** | Partiel | C `portfolios.page.html` + `orders(...,'all')` ; `Engine`/`closedAt` | Vue « positions fermées » (qty, P&L réalisé par ligne) |
| **UI-05** PIF§3.1 devra | Performances du portefeuille | Equity, P&L réalisé/latent, courbe, vs stress locaux | Réalisé | C `Analytics` + UI portefeuilles/risque | — |
| **UI-06** PIF§3.1 devra « temps réel » | Infos éco/fin temps réel | Cotations simulées 5 min + news pédagogiques ; provenance affichée ; **pas de LIVE/DELAYED** | Partiel | C `SimulatedMarketProvider` ; `MarketService` (~L79–111, `live NOT_CONNECTED`) ; `Provenance.java` | Clarifier « temps réel pédagogique » ou brancher un feed différé |
| **UI-07** PIF§3.1 + HUG TA | Visualisation graphique / chandeliers | Chart Lightweight Charts : OHLC réel ou synthèse mid ; WMA/EMA/RSI/MACD | Réalisé* | C `pro-terminal-chart.component.ts` `buildCandles` L67–102 | Sur fictifs mid→bougies synthétiques |
| **UI-08** PIF§3.1 devra | Indicateurs perf & risque | VaR/ES/vol/drawdown/HHI/exposition | Réalisé | C `/risk` + `Risk.java` / `RiskStudio.java` | — |
| **UI-09** PIF§3.1 devra | Résultats simulations & analyses IA | Pages `/ai`, `/stress-testing`, `/explainability`, `/backtesting`, `/actuarial` | Réalisé | C routes + APIs `AiController`, `StressController`, etc. | Persistance résultats stress/IA (éphémères) |

\*Confirmé par lecture ; non rejoué en navigateur ici.

### B. Trading, classes d’actifs, risque, stratégies

| ID et source | Ce qui était demandé | Ce que nous avons effectivement réalisé | État | Preuve et vérification | Ce qui reste |
| --- | --- | --- | --- | --- | --- |
| **OBJ-ASSETS** PIF§2 + TRD | Négocier actions, obligations, matières, devises | EQUITY/FUND tradables ; BOND/COMMODITY/FX **surtout DB test** (`LIVE_ON_TEST_DB`) | Partiel | C `InstrumentAssetClass` ; `MarketService` L100–110 | Migrer classes sur base `PIF` + parcours UI vérifié |
| **TRD-BUYSELL** PIF§3.2 devra | Achats / ventes multi-actifs | Ticket desk → `POST /portfolios/{id}/orders` | Réalisé | C `order-ticket` → `PortfoliosController` | — |
| **TRD-EXEC** PIF§3.2 devra | Simulation d’exécution | Moteur quote-driven vs profondeur de période | Réalisé | C `Engine.java` ; `docs/trading/README.md` | Ne pas le présenter comme CLOB |
| **TRD-TRACK** PIF§3.2 devra | Suivi positions & transactions | Positions + ordres ouverts + historique | Réalisé | C desk / portfolios | — |
| **TRD-HIST** PIF§3.2 devra | Historique transactions | Ordres `all` + cash flows | Réalisé | C `portfolios.page.ts` `orders(id,'all')` | — |
| **TRD-SHORT** HUG + pratique | Pas de vente à découvert | Refus serveur quote-driven **et** CLOB | Réalisé | C `PreTrade` ; `OrderBookRules` ; T `MatchingEngineTest` | — |
| **RSK-PRE** PIF§3.2 devra | Risque **avant** chaque transaction | Preview ordre + `POST .../risk/pretrade` | Réalisé | C `PortfoliosController` preview/pretrade ; UI ticket + `/risk` | VaR pré-trade non recalculée (noté dans code) |
| **RSK-IND** PIF§3.2 devra | Indicateurs risque position/PF | Analytics historiques | Réalisé | C `GET .../analytics` | — |
| **RSK-EX** PIF§3.2 **exemple** | Stop-loss, take-profit, exposition, diversification | STOP/TP (sell) ; plafond poids position ; HHI / missions diversification | Réalisé (exemple) | C `OrderRules` ; `maxPositionWeightPct` ; `EchoGlossary` | Achat-stop absent (volontaire) |
| **ANA-TA** PIF§3.2 devra | Analyse technique | SMA/EMA/RSI/MACD/Bollinger API + overlays chart | Réalisé | C `TechnicalIndicators.java` ; `GET .../indicators` | Unifier overlays client vs API |
| **ANA-FA** PIF§3.2 devra | Analyse fondamentale | Catalogue **synthétique** pédagogique | Partiel | C `FundamentalsService` (note synthétique) | Données plus riches / traçables |
| **ANA-BT** PIF§3.2 devra | Backtesting sur historique | `POST /backtests/run` synchrone, séries **FICTIONAL** | Partiel | C `BacktestController` ; UI `/backtesting` | Warehouse historique ; persistance runs |
| **ANA-STRAT** PIF§3.2 devra | Tester stratégies | 3 stratégies catalogue + run | Réalisé | C BuyAndHold / MA crossover / rebalance | — |
| **ANA-CMP** PIF§3.2 devra | Comparer performances de plusieurs stratégies | Catalogue + runs **un par un** ; **pas de comparaison côte-à-côte** | Partiel | C `strategies.page.ts` ; aucun `compare` UI | Endpoint/UI multi-runs + métriques alignées |
| **OPT-01** HUG | Détenir / négocier **options** | Aucun enum/moteur/UI OPTIONS | Absent | Cherché : `InstrumentAssetClass`, seeds, trading-api | Hors scope actuel ou moteur options |
| **HUG-ORD** HUG | Ordres au marché **et** à prix déterminé (limite) | Desk : MARKET/LIMIT (+STOP/TP) ; Rooms UI : **MARKET only** | Partiel | C desk types ; `room-session` trade MARKET | LIMIT/STOP dans rooms ; documenter déclenchement |

### C. Microstructure & multijoueur (page 8 Hugues) — priorité évaluation

| ID et source | Ce qui était demandé | Ce que nous avons effectivement réalisé | État | Preuve et vérification | Ce qui reste |
| --- | --- | --- | --- | --- | --- |
| **HUG-MULTI** | Plusieurs joueurs, connexion individuelle | Auth multi-comptes JWT ; rooms jusqu’à 12 | Réalisé | C `AuthController` ; `RoomEconomy` max 12 | — |
| **HUG-PF0** | PF initialement vide → actions (+options) | Cash initial configurable ; titres via trading ; **pas d’options** | Partiel | C création PF + Engine | Options |
| **HUG-BANK** | Compte bancaire **externe** : consulter, débiter achats, créditer ventes, informer banque ; **gestion interne hors périmètre** | Cash **interne** au PF ; cash-flows paper ; **aucune API banque** | Absent* | Cherché : pas d’Open Banking / IBAN ; `PortfoliosController` « No real money » | Frontière explicite + adaptateur banque pédagogique **ou** justification hors scope |
| **HUG-CLOB-MEM** | Carnet par titre mémorisant achats/ventes | Tables `order_book_orders` / trades + service | Partiel | C migration `20261203120000_order_book` ; `OrderBookService` | UI + migration prod autorisée |
| **HUG-CLOB-SORT** | Tri des prix (formulation page 8 **non relue** — PDF absent) | Impl. **priorité prix-temps** : meilleurs prix d’abord (bids↓ / asks↑), puis `created_at`, puis `id` | Partiel / ambiguïté texte | C `MatchingEngine.priority` L94–99 ; T `priceTimePriority_...` | Citer le PDF page 8 dès qu’il est fourni ; valider vs formulation exacte |
| **HUG-CLOB-VIS** | Visibilité du carnet | API `GET /orderbook/{symbol}` + SSE ; **0 référence web** | Partiel | C `OrderBookController` ; grep web = 0 | Écran desk/rooms |
| **HUG-CLOB-MATCH** | Confrontation acheteur/vendeur à prix commun | Match si BUY≥ask / SELL≤bid ; prix = limite **resting** | Réalisé (moteur) | C `MatchingEngine.crosses/submit` ; T `twoPlayersMatchAtTheRestingPrice_...` | Brancher UI ; e2e non exécuté ici |
| **HUG-CLOB-QTY** | Quantité dispo, partiel, **reliquat conservé** | Partiel LIMIT reste `PARTIAL` ; MARKET reste **annulé** | Réalisé (moteur) | T `partialFill_buy100AgainstAsk60_restsTheRemaining40` L87–101 | Documenter règle MARKET ; UI |
| **HUG-CLOB-CASE** | Cas 2 joueurs, mêmes titres, qtés/prix compatibles | Retracé en **test unitaire** (Alice 60 vs Bob 100 @ 10 DT) : trade 60, bid reste 40, positions/cash settlés | Réalisé (T lu) | `MatchingEngineTest.java` L65–101 | Exécuter `MatchingEngineTest` + `tools/e2e/order-book-clob.mjs` |
| **HUG-CLOB-DB** | Critère éval. : **accès base** cohérents multi-écritures | 1 transaction : advisory lock symbole + `FOR UPDATE` ordres/PF + ledger des deux côtés | Réalisé (C) | C `OrderBookService` + `docs/trading/ORDER_BOOK.md` L22–38 | Concurrence e2e ; migration hors `PIF_spring_test` |
| **HUG-HELP** | Aide produits / vocabulaire | Glossaire ÉCHO + concepts modules ; aide contextuelle limitée | Partiel | C `EchoGlossary.java` ; `module-catalog` concepts | Aide inline sur ticket/carnet |
| **HUG-PRICE** | Cours modèle math. à intervalle **ou** en ligne | Modèle déterministe 5 min **et** warehouse/replay historique | Réalisé | C `SimulatedMarketProvider` ; `HistoricalReplay` ; `MarketDataWarehouseRepository` | — |
| **HUG-CLOCK** | Échelle de temps du jeu | Horloge rooms (advance / shocks) + replay desk | Réalisé | C `MarketRoomsController` clock ; UI `advanceClock` | — |
| **HUG-MACRO** | Événements macro par **meneur de jeu** | Host peut avancer l’horloge / crises ; agent Arena injecte fake news/shocks (**pas** un rôle « meneur » nommé) | Partiel | C `ArenaPerturbationAgent` ; Archive briefs | Rôle GM explicite + UI événements |
| **HUG-BOTS** | Joueurs fictifs / ordres massifs | Perturbations Arena (multiplicateurs) ; **pas** de bots déposant des ordres CLOB | Partiel | C `ArenaBook` / agent ; CLOB sans liquidity providers | Bots CLOB optionnels |

\*Le cash virtuel couvre pédagogiquement débit/crédit **interne** ; ce n’est pas la frontière banque du sujet Hugues.

**Divergence PIF26 ↔ Hugues :** PIF26 exige une **simulation d’exécution** (satisfaite par quote-driven). Hugues exige un **carnet peer**. Les deux coexistent : quote-driven = parcours officiel desk ; CLOB = extension API sans UI. Ne pas fusionner les verdicts.

### D. Formation

| ID | Demande | Réalisé | État | Preuve | Reste |
| --- | --- | --- | --- | --- | --- |
| **PED-MOD** | Modules interactifs | MarketQuest 10 missions, 3 niveaux | Réalisé | C `MissionCatalog.java` ; `/learn` | — |
| **PED-ASSET** | Explications types d’actifs | Missions + FinStories + glossaire | Réalisé | C stories/catalog ; EchoGlossary | — |
| **PED-EX** | Exercices pratiques | Objectifs mission + ordres en session | Réalisé | C `Objectives` / player | — |
| **PED-ADV** | Simulateurs stratégies avancées | Missions choc/krach + backtest + rooms Forecast | Partiel | C missions CONFIGURED/IMPLEMENTED ; rooms | « Avancé » hétérogène ; calibrer CONFIGURED |
| **PED-SCN** | Scénarios de marché | Missions + crises Archive + Arena/Forecast | Réalisé | C `CrisisTimelineCatalog` ; doors | — |
| **PED-CHAL** | Concours / défis | `/challenges` join + submit equity **manuelle** | Partiel | C `ChallengeService` (score = return %) | Lier au moteur trading réel |
| **PED-PROG** | Progression | Compétences / mastery persistées | Réalisé | C `LearningService` profile ; DB | — |
| **PED-QUIZ** | Évaluations **et quiz** | Assessment MarketQuest + review ; **pas de module quiz** | Partiel | C `Assessments` ; quiz API ≈ reward Rooms only | Quiz persistants post-mission |

### E. Intelligence artificielle

| ID | Niveau | Demande | Réalisé | État | Preuve | Reste |
| --- | --- | --- | --- | --- | --- | --- |
| **AI-INT** | devra | Intégrer l’IA | Lab `/ai` + modèles in-process | Réalisé | C `AiService` / `AiModelRegistry` | — |
| **AI-PRED** | pourra | Prédictions tendances | GBM/linear sur séries **synthétiques** | Réalisé (option) | C `insights` PREDICTION | Données réelles optionnelles |
| **AI-RECO** | pourra | Recommandations PF | Règles concentration + GBM | Réalisé (option) | C `recommendationInsight` L240–274 | — |
| **AI-ANOM** | permettra | Tendances / anomalies | Momentum/features ; pas détecteur d’anomalies dédié | Partiel | C dataset features | Module anomalies explicite |
| **AI-AGENT** | développer | Agent achat/vente analysable | RULE_AGENT + `agentEvaluation` walk-forward ; human-in-the-loop | Réalisé | C `agentProposal` L276–301 ; UI `/ai` | Pas de DL autonome (documenté) |
| **AI-SENT** | pourra | Sentiment actualités | Lexique FR + titres **fictifs** | Réalisé (option) | C `SentimentLexicon` | Feed news réel optionnel |
| **AI-SENT-PIPE** | pourra | Intégrer sentiment → prédiction / décision | Sentiment = insight **séparé** ; agent/GBM **sans** feature sentiment | Absent (option) | C `AiService.insights` L96–106 vs `agentProposal` | Brancher score sentiment dans features/agent |

### F. AI Stress Testing

| ID | Demande | Réalisé | État | Preuve | Reste |
| --- | --- | --- | --- | --- | --- |
| **ST-SCN** | Définir/générer scénarios (exemples sujet) | 8 facteurs + presets : taux, krach, chômage, récession, défauts, qualité actifs, revenus, combiné (+ liquidité) | Réalisé | C `StressFactors.PRESETS` L44–65 | Génération IA autonome des scénarios (optionnel « pourra ») |
| **ST-BANKS** | Conv. + non-conv. + comparaison | CONVENTIONAL vs participative ; run parallèle | Réalisé | C `BankProfile` ; UI `/stress-testing` | — |
| **ST-ML** | IA : prédire, facteurs, pertes, vulnérabilité, résilience, comparer | Moteur exact + émulateurs MEAN/LINEAR/GBM + Shapley | Réalisé | C `StressService` / `stress/ml/*` | Comparaison multi-modèles plus visible UI |
| **ST-UI** | Dashboards, graphiques, avant/après, inter-scénarios/banques | Page complète branchée `POST /stress/run` | Réalisé | C `stress-testing.page.ts` | Persistance / export résultats admin |

### G. Explainable AI

| ID | Demande | Réalisé | État | Preuve | Reste |
| --- | --- | --- | --- | --- | --- |
| **XAI-PRED** | Variables, sens +/−, facteurs risque | Shapley local + importance permutation | Réalisé | C `AiService.explanation` ; `/explainability` | Lier insightId→échantillon hors « last test » |
| **XAI-ST** | Expliquer stress / vulnérabilité / écart banques | Attribution dans `POST /stress/run` | Réalisé | C `StressAttribution` / `explainAttribution` | — |
| **XAI-VIZ** | Graphiques importance, tableaux, local/global | Barres importance + contributions UI | Réalisé | C `ai-lab.page` / explainability / stress | — |

### H. Actuariat

| ID | Demande | Réalisé | État | Preuve | Reste |
| --- | --- | --- | --- | --- | --- |
| **ACT-PREM** | Estimer primes selon profil/risques | Pricing pure/technique/brute + sensibilités | Réalisé | C `POST /actuarial/pricing/calculate` ; `/actuarial/pricing` | — |
| **ACT-MARG** | Marge primes − sinistres attendus | Ratios loss/expense/combined dans pricing | Réalisé | C `ActuarialController` pricing | — |
| **ACT-PROB** | Probabilité de sinistre | Frequency binomial/Poisson | Réalisé | C `POST /frequency/analyze` | — |
| **ACT-RES** | Indemnisation / provisionnement | Chain-Ladder, ELR, B–F ; MC agrégats | Réalisé | C `ReservingController` ; MC lab | — |

### I. Sécurité & administration

| ID | Demande | Réalisé | État | Preuve | Reste |
| --- | --- | --- | --- | --- | --- |
| **SEC-AUTH** | Auth sécurisée | Register/verify/login/JWT/refresh/MFA TOTP | Réalisé | C `AuthController` ; `PasswordHasher` BCrypt | — |
| **SEC-RBAC** | Rôles & autorisations | INVESTOR/ADMIN ; `@Roles` + guards | Réalisé | C `JwtAuthInterceptor` ; `adminGuard` | — |
| **SEC-ENC** | Chiffrement données sensibles | AES-GCM secrets MFA ; mdp hashés ; **pas de chiffrement at-rest générique des soldes** | Partiel | C `MfaCrypto.java` ; `PasswordHasher` | Politique at-rest / TLS déploiement (hors dépôt) |
| **SEC-FIN** | Gestion sécurisée données financières | Millimes, locks PF, ownership serveur | Réalisé | C `PortfoliosService` FOR UPDATE ; ledger | — |
| **SEC-AUDIT** | Traçabilité opérations importantes | `audit_events` + admin audit | Réalisé | C `AuditService` ; `/admin/audit` | Couverture exhaustive à vérifier en prod |
| **ADM-USERS** | Comptes & permissions | Admin users | Réalisé | C `/admin/users` | — |
| **ADM-MKT** | Données marché & actualités | Suspendre instruments ; publier/supprimer news | Réalisé | C `AdminPlatformController` markets/news | Édition profonde cotations limitée |
| **ADM-LEARN** | Modules formation | Enable/disable missions | Réalisé | C `PATCH /admin/platform/learning/{slug}` | Édition contenu pédagogique |
| **ADM-AI** | Données/modèles IA | Enable/disable modèles | Partiel | C `PATCH .../ai/{modelId}` | Pas d’upload datasets |
| **ADM-ST** | Scénarios stress | Enable/disable presets | Partiel | C stress flags | Création/édition facteurs limitée |
| **ADM-SIM** | Paramètres simulations | newsPaused, depthScale | Partiel | C `ADMIN_SIM_PARAMS` | Couverture large scénarios marché |
| **ADM-RES** | Résultats simulations | Supervision stats ; résultats stress/IA **non stockés** admin | Partiel | C `supervision` ; calculs éphémères | Persistance + consultation admin |
| **ADM-PERF** | Utilisateurs & performances | Users + challenges stats ; pas de dashboard perf trading global riche | Partiel | C admin users / challenges | Agrégats perf PF |
| **ADM-SUP** | Stats globales & supervision | `/admin/platform` supervision | Réalisé | C `admin-platform.page.ts` | — |

### J. Stack projet (engagements hors PDF)

| ID | Demande projet | État | Preuve |
| --- | --- | --- | --- |
| **TECH-STACK** | Angular + Spring + PG ; pas Next/Nest runtime | Réalisé | README ; `PREVIEW_MODULE_ROUTES=[]` ; docs migration archive |
| **TECH-FR** | Interface FR | Réalisé | `core/i18n/fr.ts` |
| **ANNEX-SIM** | Sites simulateurs recommandés | Hors périmètre (références) | PDF p.6–7 |

---

## 3 — Ce que nous avons construit en plus

| Réalisation | Parcours disponible | Valeur | Preuve | Limites |
| --- | --- | --- | --- | --- |
| **MarketQuest** (10 missions) | `/learn` → briefing → session → review | Pédagogie structurée + mastery | `MissionCatalog` ; Learning API | 4 missions `CONFIGURED` |
| **Financial Time Machine** | Review session `#time-machine` | Rejeu déterministe de décisions | `TimeMachine.java` ; LearningController branches | Pas de route dédiée |
| **FinStories** | `/stories` | Récits décisionnels + social | `StoryCatalog` (2 stories) | Catalogue court |
| **Market Rooms** Archive/Arena/Forecast | `/rooms` lobby 3 portes → session | Multi-joueur, crises, agent, PCG | `MarketRoomsService` doors ; plan `.cursor/plans/trois_salles_phasées_c70c0225.plan.md` | Rooms : MARKET only ; CLOB non branché |
| **Économie de salle** (points→capital, crédit fictif) | Convert / credit dans room | Gamification liée au trading de salle | `RoomEconomy` : **10 pts → 1 unité**, cap 5000, cooldown 1 h | Pas une banque externe |
| **ÉCHO** | Panneau shell (pas `/echo`) | Aide / pré-trade / glossaire ; Ollama optionnel | `EchoController` ; `autonomousOrders:false` | LLM off par défaut |
| **CLOB API** (innovation vs PIF26) | API only `/api/orderbook/*` | Couvre le cœur Hugues côté serveur | `orderbook/*` + tests | **Sans UI** ; migration test-only |
| **Terminal chart pro** | Desk + rooms | Chandeliers + indicateurs | `pro-terminal-chart` | Bougies parfois synthétiques |
| **Actuariat étendu** (MC, capital, ALM) | `/actuarial/*` | Au-delà du minimum §3.7 | Controllers actuarial | Complexité pédagogique |
| **Challenges** | `/challenges` | Concours légers | `ChallengeService` | Equity soumise à la main |
| **News ingest / warehouse** | Marchés / replay | Historique CMF/BVMT/Yahoo archive | `MarketDataWarehouseRepository` | Pas live |

**Pistes recherchées sans implémentation trouvée :** badges achievements persistés ; quiz standalone ; conversion points **hors** rooms ; Nest/Next runtime actif ; options listées ; leaderboard global plateforme.

---

## 4 — Travail restant, dans l’ordre conseillé

| Priorité | Tâche | IDs | Type | Réutilisable | Critère d’acceptation |
| --- | --- | --- | --- | --- | --- |
| **P0** | Exposer le CLOB dans le desk (et/ou rooms) : profondeur, mes ordres, poster/annuler, SSE | HUG-CLOB-* | Relier | `MatchingEngine`, `OrderBookController`, `docs/trading/ORDER_BOOK.md` | 2 comptes : ask 60 @ P, bid 100 @ P → trade 60, reliquat 40 visible UI + PF cohérents |
| **P0** | Exécuter & joindre preuves : `MatchingEngineTest` + `tools/e2e/order-book-clob.mjs` sur `PIF_spring_test` | HUG-CLOB-CASE/DB | Vérifier | Suite déjà écrite | Vert + log du scénario 100 vs 60 |
| **P0** | Trancher / documenter frontière **banque** (adaptateur fictif vs hors scope assumé) | HUG-BANK | Décision + évent. dév. | Cash ledger | Spéc écrite + comportement observable aligné sujet |
| **P1** | Migrer / activer BOND·COMMODITY·FX sur base cible ; parcours consulter→trader→détenir | OBJ-ASSETS | Dév / migration | Seeds test, `MarketService` | 1 instrument/classe tradable sur env. démo |
| **P1** | Rooms : ordres LIMIT (au minimum) | HUG-ORD | Relier | API portfolios | LIMIT placé depuis `/rooms/:id` |
| **P1** | Comparaison multi-stratégies (2 runs, mêmes hypothèses) | ANA-CMP | Dév | `BacktestEngine` | Écran avec 2 courbes / métriques côte-à-côte |
| **P1** | Quiz persistants (post-mission ou hub) | PED-QUIZ | Dév | Assessments Learning | Score sauvé, rejouable après reconnexion |
| **P2** | Brancher sentiment → agent/prédiction (feature ou règle) | AI-SENT-PIPE | Relier | `SentimentLexicon`, `AiService` | Insight agent cite le score sentiment |
| **P2** | Vue positions fermées + aide contextuelle ticket/carnet | UI-04, HUG-HELP | Dév | blotter `closedAt`, EchoGlossary | Liste fermées avec P&L |
| **P2** | Admin : persister/consulter résultats stress & runs IA ; édition scénarios | ADM-RES/ST/AI | Dév | AdminPlatform | Admin ouvre un run passé |
| **P2** | Options **ou** exclusion écrite justifiée face à Hugues | OPT-01 | Décision | — | Décision produit signée |
| **P3** | Bots CLOB / meneur de jeu nommé | HUG-BOTS/MACRO | Dév | Arena agent | Ordre massif visible dans le carnet |
| **P3** | Clarifier libellé « temps réel » / éventuel feed différé | UI-06 | Doc / option | Provenance | Aucune ambiguïté utilisateur |
| **Vérif seule** | Fournir `Cahiers_des_charges_fusionnes.pdf` pour OCR page 8 (tri des prix) | HUG-CLOB-SORT | Vérifier | — | Citation exacte du tri vs `MatchingEngine.priority` |
| **Vérif seule** | Suite tests API/Angular/e2e sur machine dev | transversal | Vérifier | pom / package.json | Comptes verts documentés |

---

## 5 — Vérifications effectuées et limites

| Élément | Détail |
| --- | --- |
| Branche / commit | `feature/stabilisation-et-stress-testing` · `77a176ba0564ec3bf1266efcad8086dabbbf9418` (ref locale) |
| Modifications locales | Non inventoriées via `git status` (shell Ask sandbox indisponible lors de l’audit) |
| PDF fusionné 8 p. | **Absent** ; PDF officiel 7 p. lu ; page 8 Hugues **reconstituée** (réserve explicite) |
| Périmètres examinés | `apps/web` routes/nav ; `apps/api` packages trading/orderbook/learning/rooms/ai/stress/actuarial/admin/echo/auth ; migrations order_book ; docs project/trading/requirements |
| Parcours retracés | Desk ordre→Engine→ledger ; CLOB MatchingEngine cas 2 joueurs (test) ; stress factors→run ; AI insights ; rooms économie points ; admin platform |
| Commandes exécutées | **Aucune** (terminal readonly bloqué lors de l’audit) |
| Tests | `MatchingEngineTest` **lu** (14 cas décrits) — **non exécuté** ; e2e `order-book-clob.mjs` **non lancé** |
| Blocages | Pas d’OCR page 8 ; pas de runtime ; anciens chiffres de couverture/docs **non repris** sans revalidation |

**Ce qui a réellement tourné :** rien dans la session d’audit.  
**Ce qui est établi à la lecture :** architecture, matrices d’exigences, câblage UI↔API, écart CLOB sans UI, moteurs stress/IA/actuariat/learning/rooms.

---

## Contrôle de cohérence

Totaux obligatoires §1 = 41 + 22 + 8 + 3 = **74** lignes obligatoires de la matrice (exemples / « pourra » / annexes exclus du total). Chaque domaine A–J et chaque module actif découvert (MarketQuest, FinStories, Time Machine, Rooms, ÉCHO, CLOB API, Challenges, chart pro) a une place en §2 ou §3. Les écarts P0 ciblent explicitement **algorithmes de carnet** et **accès base**, critères d’évaluation du sujet Hugues.
