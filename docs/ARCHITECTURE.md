# Architecture

PostgreSQL → Spring Boot → Angular. Chaque couche ne connaît que la suivante.

```
navigateur ──JSON /api──▶ backend (Spring Boot) ──JDBC──▶ PostgreSQL (base pif)
                                                          ├── market    ◀── market-data/ (ingestion)
                                                          └── platform
```

## Backend — `backend/`

Spring Boot 4.1 · Java 25 · Spring Web MVC · `JdbcClient` (SQL explicite, pas d'ORM) · Flyway.

Point d'entrée : `com.pif.api.PifApiApplication`. Un package par domaine ; chaque domaine suit le même découpage :

| Rôle | Suffixe | Exemple |
| --- | --- | --- |
| Routes HTTP | `*Controller` | `trading/PortfoliosController` |
| Validation des requêtes | `*Dtos` | `trading/TradingDtos` |
| Cas d'usage, transactions | `*Service` | `trading/PortfoliosService` |
| SQL | `*Repository` | `trading/TradingRepository` |
| Réponses JSON | `*Views` | `trading/TradingViews` |
| Calcul pur (sans Spring) | moteur / modèle | `finance/Ledger`, `orderbook/MatchingEngine` |

| Package | Domaine |
| --- | --- |
| `auth`, `users`, `security`, `crypto`, `mail`, `audit` | Identité : inscription, connexion, MFA, sessions, e-mails, journal d'audit |
| `market`, `trading`, `orderbook`, `finance` | Marchés, portefeuilles, ordres, carnet d'ordres, cœur financier (millimes) |
| `bank` | La banque du joueur : consultée et informée par le courtier, relevé, rapprochement |
| `privacy` | Données personnelles : nom public des joueurs, durées de conservation (purge chaque nuit), export et effacement du compte |
| `learning` | MarketQuest, Financial Time Machine, FinStories |
| `rooms` | Salles de marché multijoueurs (Archive, Arena, Forecast) |
| `backtest`, `stress`, `ai`, `echo` | Backtesting, stress testing bancaire, modèles IA, assistant Finboursa |
| `actuarial` | Laboratoire actuariel (tarification, Monte Carlo, provisionnement, capital, ALM) |
| `challenges`, `admin` | Défis, administration de la plateforme |
| `config`, `web`, `data`, `health` | Configuration, filtres et intercepteurs HTTP, accès base commun, santé |

Chaîne d'une requête : filtres (en-têtes de sécurité → CORS → identifiant de corrélation) → intercepteurs (JWT → limitation de débit → rôles / CSRF) → contrôleur → service → repository. Les erreurs sortent toutes au même format JSON (`GlobalExceptionHandler`).

Configuration : `backend/.env` (modèle : `backend/.env.example`), lu par `DotEnvEnvironmentPostProcessor` ; les variables d'environnement réelles sont prioritaires.

## Frontend — `frontend/`

Angular 22 (composants autonomes, signaux, `OnPush`) · interface en français.

| Dossier `src/app/` | Contenu |
| --- | --- |
| `core/` | Clients API (`core/api`), session et gardes (`core/auth`), navigation, formatage, validation, page 404 |
| `shared/`, `layout/` | Composants réutilisables et coque de l'espace de travail |
| un dossier par domaine | `trading/`, `learning/`, `stories/`, `rooms/`, `actuarial/`, `risk/`, `backtesting/`, `stress/`, `ai/`, `echo/`, `challenges/`, `dashboard/`, `settings/`, `admin/`, `auth/`, `marketing/`, `modules/` |

- Routes : `app.routes.ts` (chargement paresseux par page).
- Styles : `src/styles/` (un fichier par domaine, préfixe de classes propre à chaque domaine).
- Médias publiés (vidéos FinStories, images) : `public/`.
- URL du backend : `src/environments/environment.ts` (dev : `http://localhost:3002/api`) et `environment.production.ts` (`/api`).

## Données de marché — `market-data/`

Scripts Node qui alimentent le schéma `market` : import des cotations BVMT/CMF (`cmf/`), archives US (`us/`), actualités (`news/`), épisodes de crise (`crises/`), puis promotion des instruments importés vers le catalogue négociable (`promote-all-warehouse.mjs`, `sync-trading-instruments.mjs`). Ils lisent `DATABASE_URL` dans `backend/.env` et refusent d'écrire ailleurs que dans la base `pif`.

`market-data/calibration/calibrate.py` (Python : numpy, scipy, pandas) mesure les paramètres du simulateur sur les cotations BVMT, en lecture seule. Résultats dans `market-data/calibration/results/`, interprétation dans [CALIBRATION.md](CALIBRATION.md).

## Voix de Finboursa — `voice-service/`

Service Python local et optionnel : la voix neuronale XTTS-v2 (`engine.py`) et la dictée Whisper (`server.py`). Il écoute 127.0.0.1:3010 seulement et refuse toute requête venant d'un navigateur ; seul le backend l'appelle (`echo/EchoVoice.java`), qui relaie la voix en continu vers le navigateur. Lancement : `start.ps1`. Arrêté, Finboursa utilise la voix du navigateur. Détails et mesures : RAPPORT, §10 octies vicies.

## Contenus — `content/stories/`

Projets de production des vidéos FinStories (scripts, plans, rendus). Les vidéos publiées dans l'application sont copiées dans `frontend/public/stories/`.

## Faire évoluer une fonctionnalité

1. **Structure de données** : nouvelle migration `backend/src/main/resources/db/migration/V3__<sujet>.sql` (tables qualifiées `platform.` ou `market.`).
2. **Backend** : dans le package du domaine, DTO → service → repository → vue, puis la route dans le contrôleur ; test unitaire à côté (`backend/src/test/java/...`).
3. **Frontend** : type et appel dans `core/api/<domaine>-api.ts`, page ou composant dans `src/app/<domaine>/`, route dans `app.routes.ts`.
