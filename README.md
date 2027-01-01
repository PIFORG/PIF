# Market Trading Room — Simulateur intelligent de salle de marché

**Nom produit (anglais) :** Market Trading Room  
**Interface utilisateur :** français  
**Stack active :** Angular · Spring Boot · PostgreSQL

Market Trading Room est une plateforme pédagogique de simulation financière. Elle permet de s’entraîner au trading virtuel, de gérer des portefeuilles fictifs, de suivre des missions MarketQuest, de revisiter des décisions avec la Financial Time Machine, de parcourir des FinStories et d’expérimenter des modèles actuariels non-vie — **sans argent réel ni données de marché live**.

**Installer le projet sur un nouveau poste, avec la base : [docs/GUIDE_INSTALLATION.md](docs/GUIDE_INSTALLATION.md).**

---

## Table des matières

1. [Présentation](#1-présentation)
2. [Contexte et problématique](#2-contexte-et-problématique)
3. [Objectifs du projet](#3-objectifs-du-projet)
4. [Fonctionnalités principales](#4-fonctionnalités-principales)
5. [Trading et portefeuilles](#5-trading-et-gestion-des-portefeuilles)
6. [MarketQuest](#6-marketquest)
7. [Financial Time Machine](#7-financial-time-machine)
8. [FinStories](#8-finstories)
9. [Laboratoire actuariel](#9-laboratoire-actuariel)
10. [Architecture technique](#10-architecture-technique)
11. [Organisation du dépôt](#11-organisation-du-dépôt)
12. [Base de données](#12-base-de-données)
13. [Prérequis](#13-prérequis)
14. [Installation](#14-installation)
15. [Démarrage](#15-démarrage)
16. [Tests](#16-tests)
17. [Sécurité](#17-sécurité)
18. [Modèles financiers et actuariels](#18-modèles-financiers-et-actuariels)

---

## 1. Présentation

Market Trading Room est le **simulateur de salle de marché** du projet académique PIF (année universitaire 2026–2027). L’application offre un espace de travail unique où un compte authentifié accède à :

- des **marchés simulés** (univers d’instruments fictifs en dinars tunisiens) ;
- une **salle des marchés** pour passer des ordres virtuels ;
- des **portefeuilles** multi-positions avec valorisation et risque ;
- un parcours d’apprentissage **MarketQuest** (dix missions jouables) ;
- la **Financial Time Machine** (rejeu contrôlé des décisions) ;
- des **FinStories** (récits courts de décision financière) ;
- un **laboratoire actuariel** (tarification, Monte Carlo, provisionnement).

L’application repose sur trois couches : une base **PostgreSQL**, un backend **Spring Boot** et un frontend **Angular**.

---

## 2. Contexte et problématique

L’apprentissage de la finance de marché et de la gestion des risques est difficile sans environnement d’entraînement sûr. Les plateformes de courtage réel exposent à des pertes ; les supports purement théoriques ne permettent pas de vivre la séquence décision → exécution → conséquence.

Market Trading Room répond à ce besoin en proposant :

- une **simulation déterministe** (même entrée → même sortie) pour la pédagogie et les tests ;
- un **étiquetage explicite** des prix fictifs et des hypothèses de modèle ;
- une évaluation fondée sur le **risque, les décisions, le raisonnement et l’exécution**, pas sur le seul profit ;
- une séparation claire entre **modules opérationnels** et **aperçus** (écrans conçus, moteur non connecté).

---

## 3. Objectifs du projet

| Type | Objectifs |
| --- | --- |
| **Métier / produit** | Offrir une salle de marché virtuelle crédible pour s’entraîner au trading, à la construction de portefeuille et à l’analyse des risques. |
| **Pédagogique** | Structurer la progression (niveaux, missions, compétences), proposer des rejeux (Time Machine) et des récits (FinStories). |
| **Technologique** | Livrer une architecture Angular + Spring Boot + PostgreSQL, sécurisée (JWT, MFA, audit), avec calculs financiers et actuariels côté serveur. |
| **Scientifique** | Rendre les modèles traçables (millimes, provenance marché, version de modèle actuariel) et testables. |

---

## 4. Fonctionnalités principales

| Domaine | Contenu (implémenté) | Routes Angular typiques |
| --- | --- | --- |
| Identité | Inscription, connexion, vérification d’e-mail, MFA TOTP, sessions, profil | `/login`, `/register`, `/settings/*` |
| Tableau de bord | Contexte compte, sessions, progression d’apprentissage, modules | `/dashboard` |
| Marchés | Instruments, cotations, historique, liste de suivi | `/markets` |
| Trading | Ticket d’ordre, exécution, positions, ordres ouverts | `/trading` |
| Portefeuilles | Jusqu’à 5 portefeuilles, cash, allocation, risque, historique | `/portfolios` |
| Apprentissage | Hub MarketQuest, briefing, joueur, revue | `/learn`, `/learn/missions/:slug`, `/learn/sessions/:id` |
| FinStories | Fil et lecteur vertical | `/stories` |
| Actuariat | Vue d’ensemble, tarification, Monte Carlo, provisionnement | `/actuarial`, `/actuarial/pricing`, `/actuarial/monte-carlo`, `/actuarial/reserving` |
| Administration | Vue d’ensemble, utilisateurs, audit (rôle `ADMIN`) | `/admin`, `/admin/users`, `/admin/audit` |
| Aperçus | Écrans conçus sans moteur connecté | `/ai`, `/strategies`, `/stress-testing`, `/explainability`, `/challenges`, `/risk`, `/backtesting` |

Les pages marquées **Aperçu** dans la navigation ne doivent pas être présentées comme des moteurs complets.

---

## 5. Trading et gestion des portefeuilles

### Marché simulé

- Fournisseur : `pif-simulated-v1` (prix **fictifs**, devise **TND**).
- Univers : actions fictives (ex. CTB, TEK, MDX, ATL, SFX, OLV) et un fonds obligataire (`GOV`).
- Cotation par périodes de **5 minutes**, 24 h / 24 ; historique régénérable de façon déterministe.
- Chaque réponse porte une **provenance** ; l’interface affiche clairement « prix simulés / fictifs ».

### Règles de trading (serveur)

| Règle | Valeur |
| --- | --- |
| Portefeuilles par utilisateur | 5 maximum |
| Trésorerie initiale | 1 000 – 1 000 000 DT |
| Types d’ordres | Marché, limite, stop-loss (vente) |
| Commission | Actions 0,25 % ; fonds 0,10 % ; minimum 0,500 DT |
| Argent | Millimes entiers (0,001 DT) bout en bout |
| Limite de position | Par défaut 50 % de l’equity par instrument (à l’achat) |
| Idempotence | `clientOrderId` unique par portefeuille |
| Concurrence | Verrouillage de ligne portefeuille (`SELECT … FOR UPDATE`) |

L’appariement des ordres au repos est **paresseux** : chaque lecture/écriture de portefeuille rattrape les périodes de cotation depuis la dernière synchronisation. Le navigateur ne calcule pas les exécutions ni le P&L ; il affiche les résultats serveur.

API : `GET /api/market/*`, `GET|POST /api/portfolios/*` (authentification Bearer requise).

---

## 6. MarketQuest

Parcours d’apprentissage en **trois niveaux** (Trader débutant, Stratège marché, Commandant risque) et **dix missions jouables** (aucune mission `PLANNED` dans le catalogue actuel).

| # | Identifiant | Titre (FR) | Disponibilité catalogue |
| ---: | --- | --- | --- |
| 1 | `my-first-trade` | Mon premier ordre | `IMPLEMENTED` |
| 2 | `protect-your-capital` | Protégez votre capital | `IMPLEMENTED` |
| 3 | `diversification-challenge` | Le défi de la diversification | `IMPLEMENTED` |
| 4 | `breaking-news` | Breaking news | `CONFIGURED` |
| 5 | `market-shock` | Le choc de marché | `IMPLEMENTED` |
| 6 | `sector-collapse` | L’effondrement sectoriel | `CONFIGURED` |
| 7 | `interest-rate-shock` | Le choc de taux | `CONFIGURED` |
| 8 | `liquidity-crisis` | La crise de liquidité | `CONFIGURED` |
| 9 | `overconfident-trader` | Le trader trop confiant | `IMPLEMENTED` |
| 10 | `survive-the-market-crash` | Survivre au krach | `IMPLEMENTED` |

- **`IMPLEMENTED`** : compte pour le déblocage de maîtrise de niveau.
- **`CONFIGURED`** : même moteur (ordres, fin, évaluation, Time Machine) ; le hub peut indiquer une calibration « en revue ».

Chaque session stocke un **journal de commandes** rejoué de façon déterministe. L’évaluation porte sur le risque, les décisions, le raisonnement et l’exécution. Un mentor **à règles** (non LLM) peut assister ; l’assistance est signalée.

Source catalogue : `backend/src/main/java/com/pif/api/learning/engine/MissionCatalog.java`  
Textes FR : `backend/src/main/resources/learning_fr.properties`

---

## 7. Financial Time Machine

Accessible depuis la revue d’une session (`/learn/sessions/:id/review`) :

1. choisir un point de divergence dans la chronologie des décisions ;
2. créer une branche de rejeu (`HOLD` ou `MANUAL`) sur le **même chemin de marché** (même graine) ;
3. comparer courbes d’equity, métriques et évaluations.

Les rejeux sont de la **pratique avec recul** : ils sont évalués pour comparaison mais **ne créent pas** d’observations de compétence (le profil n’est pas modifié).

---

## 8. FinStories

Histoires courtes (format vertical type « reel ») : un dilemme, deux trajectoires mentales, une leçon. Pas de bouton de choix obligatoire — l’utilisateur observe les deux futurs.

- Fil : `/stories`
- Progression liée au compte
- Contenu localisé côté serveur lorsque les clés FR existent

---

## 9. Laboratoire actuariel

Espace **assureur non-vie fictif** (aucune donnée d’assuré réelle, aucun reporting réglementaire).

| Espace | Statut | Contenu |
| --- | --- | --- |
| Studio sinistres et tarification | **Opérationnel** | Fréquence, sévérité, perte agrégée, primes, sensibilités, scénarios sauvegardés |
| Laboratoire Monte Carlo | **Opérationnel** | Simulation seedée, VaR, TVaR, IC, comparaison aux résultats exacts |
| Studio de provisionnement | **Opérationnel** | Chain-ladder, ELR, Bornhuetter–Ferguson, IBNR, unpaid, sensibilités |
| Capital économique | **Prévu** | Affiché comme planifié |
| Laboratoire ALM | **Prévu** | Affiché comme planifié |

Modèles : binomiale / Poisson, coûts déterministes / gamma / lognormale, distribution agrégée (treillis / Panjer), Monte Carlo seedé. Version de modèle exposée (ex. `pif-actuarial-1.0.0`).

---

## 10. Architecture technique

```mermaid
flowchart LR
  subgraph frontend [frontend/ — Angular 22]
    NG[Pages, composants,<br/>clients API]
  end
  subgraph backend [backend/ — Spring Boot 4 · Java 25]
    API[Contrôleurs REST /api]
    SVC[Services métier]
    REPO[Repositories JDBC]
  end
  subgraph db [PostgreSQL · base pif]
    MKT[(schéma market<br/>le terrain)]
    PLT[(schéma platform<br/>la plateforme)]
  end
  MD[market-data/<br/>ingestion BVMT] --> MKT
  NG -->|JSON /api<br/>JWT + cookie refresh| API --> SVC --> REPO
  REPO --> PLT
  REPO --> MKT
```

| Couche | Technologie | Dossier |
| --- | --- | --- |
| Frontend | Angular **22.2**, RxJS 7.8, Vitest | `frontend/` |
| Backend | Spring Boot **4.1.2**, Java **25**, Spring Web MVC, JdbcClient, Flyway | `backend/` |
| Base de données | PostgreSQL **17**, une base `pif`, schémas `market` et `platform` | `backend/src/main/resources/db/migration` |
| Données de marché | Scripts Node d’ingestion (BVMT / CMF, archives US, actualités) | `market-data/` |
| Voix de Finboursa (optionnelle) | Service Python local : voix XTTS-v2 et dictée Whisper, sur 127.0.0.1:3010, appelé par le backend seulement | `voice-service/` |

Règles d’architecture :

- **Le frontend ne parle qu’au backend**, uniquement via `/api` (JSON). Aucun calcul financier côté navigateur : prix, ordres, valorisations et scores viennent du serveur.
- **Le backend est le seul à écrire dans `platform`** ; il lit le terrain (`market`).
- **Le terrain est alimenté par `market-data/`**, jamais par l’application.
- **Le schéma appartient à Flyway** : toute évolution de structure passe par une nouvelle migration `V3__…sql`, jamais par une modification manuelle.

Détails : [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · [docs/DATABASE.md](docs/DATABASE.md).

---

## 11. Organisation du dépôt

```
PIF/
├── backend/            API Spring Boot (Maven Wrapper inclus)
│   ├── src/main/java/com/pif/api/<domaine>/   un package par domaine métier
│   ├── src/main/resources/db/migration/        migrations Flyway V1 à V28
│   └── .env.example                            modèle de configuration
├── frontend/           Application Angular (src/app/<domaine>/, public/ = médias publiés)
├── market-data/        Ingestion des données de marché vers le schéma market
├── voice-service/      Voix et dictée locales de Finboursa (XTTS-v2, Whisper ; optionnel)
├── content/stories/    Projets de production des vidéos FinStories
├── docs/               Rapport, checklist, architecture, base de données, cahier des charges
│   └── recherche/      Rapports de recherche sourcés (notes détaillées dans recherche/notes/)
├── database/           Base partagée (pif.dump) et clés de démonstration de la banque
├── scripts/            installer.ps1 (installation complète), setup-database.ps1 (base vide)
├── docker-compose.yml  PostgreSQL + Mailpit (optionnel)
└── package.json        Scripts racine (dev, build, tests)
```

---

## 12. Base de données

Une seule base **`pif`**, deux schémas :

| Schéma | Rôle | Contenu |
| --- | --- | --- |
| `market` | **Le terrain** : les données réelles qui génèrent les flux de marché | sources, lots d’import, 1 165 instruments BVMT, 874 198 cotations, actualités, épisodes de crise, catalogue des instruments négociables |
| `platform` | **La plateforme** : tout ce que les utilisateurs créent | utilisateurs, sessions, portefeuilles, ordres, apprentissage, FinStories, salles multijoueurs, actuariat, ÉCHO, administration |

Le terrain se sauvegarde et se recharge seul (`pg_dump -n market`) ; la plateforme peut être réinitialisée sans toucher au terrain. Voir [docs/DATABASE.md](docs/DATABASE.md).

---

## 13. Prérequis

| Outil | Version |
| --- | --- |
| JDK | **25** |
| Node.js | ≥ 24.15 |
| PostgreSQL | **17** |
| Maven | non requis : wrapper `backend/mvnw` |

---

## 14. Installation

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\installer.ps1    # base, configuration et paquets
```

Le script crée la base `pif`, y charge `database/pif.dump` et écrit `backend/.env`. Détails et dépannage : [docs/GUIDE_INSTALLATION.md](docs/GUIDE_INSTALLATION.md).

Pour une base vide, sans les données : `scripts/setup-database.ps1`, puis `npm install` ; Flyway crée les schémas au premier démarrage.

Ne publiez jamais `backend/.env` : il contient les secrets (JWT, poivres, clé MFA, clés des avis et du relevé bancaires, SMTP). Chaque secret doit faire au moins 32 caractères aléatoires, et la clé MFA 64 caractères hexadécimaux ; sinon le serveur refuse de démarrer. Pour les générer : `python -c "import secrets; print(secrets.token_urlsafe(48))"` (clé MFA : `secrets.token_hex(32)`).

---

## 15. Démarrage

```powershell
npm run dev:api     # backend  → http://localhost:3002 (santé : /api/health, OpenAPI : /api/docs)
npm run dev:web     # frontend → http://localhost:4201
```

Voix neuronale de Finboursa (optionnelle, carte NVIDIA conseillée) : `voice-service/start.ps1`. Le premier lancement installe l’environnement Python (plusieurs Go). Sans ce service, Finboursa utilise la voix du navigateur.

Hors production, un compte de démonstration est créé au démarrage (`test@gmail.com`, voir `DemoAccountInitializer`).

Build : `npm run build` (backend puis frontend).

---

## 16. Tests

| Commande | Périmètre |
| --- | --- |
| `npm run test:api` | Tests unitaires du backend (JUnit, sans base de données) |
| `npm run test:web` | Tests unitaires Angular (Vitest) |
| `npm run typecheck` | Vérification des types (application + specs) |
| `npm run lint` | ESLint |
| `npm run verify` | typecheck + lint + tous les tests |

---

## 17. Sécurité

- **Authentification :** inscription avec vérification d’e-mail ; mot de passe Argon2id ; jeton d’accès JWT court ; refresh opaque en cookie HttpOnly.
- **MFA :** TOTP + codes de récupération ; secret chiffré (AES-256-GCM).
- **Sessions :** plafond configurable ; révocation depuis les paramètres.
- **Rôles :** `INVESTOR`, `ADMIN` ; contrôle côté serveur sur chaque route d’administration.
- **Protection :** limitation de débit, verrouillage après échecs, CSRF sur les routes à cookie, CORS strict, journal d’audit (`audit_events`).
- **Données :** aucun ordre réel ; montants en millimes.

---

## 18. Modèles financiers et actuariels

### Finance de marché (trading & MarketQuest)

- Prix simulés à facteur unique + bruit idiosyncratique, régimes et sauts scriptés ; rejeu des cotations historiques du terrain.
- Exécution : bid/ask, profondeur, commissions, réservation de cash pour les achats au repos.
- Valorisation : equity, poids, P&L latent/réalisé, concentration (HHI), VaR/ES historiques, scénarios de stress côté serveur.
- **Limitations :** pas de flux live ; pas de conseil en investissement.

### Actuariat non-vie

- Fréquence / sévérité → perte agrégée → primes (pures, techniques, brutes) et ratios.
- Monte Carlo seedé pour VaR / TVaR et validation des résultats analytiques.
- Provisionnement déterministe (triangles).
- **Limitations :** hypothèses fictives ; usage pédagogique uniquement.

Cahier des charges : [docs/requirements/PIF_Cahier_des_Charges_2026-2027.pdf](docs/requirements/PIF_Cahier_des_Charges_2026-2027.pdf).

---

## Licence et usage

Projet académique PIF — simulation éducative. **Aucun conseil en investissement.** Aucune transaction réelle.
