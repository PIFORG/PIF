# Base de données

PostgreSQL 17 · une base **`pif`** · trois schémas (`market`, `platform`, `bank`) · schéma géré par **Flyway**.

## Pourquoi deux schémas

| | `market` — le terrain | `platform` — la plateforme |
| --- | --- | --- |
| Contenu | Données réelles qui génèrent les flux de marché (BVMT, archives, actualités) | Tout ce que les utilisateurs et la plateforme créent |
| Écrit par | `market-data/` (scripts d'ingestion) | le backend |
| Lu par | le backend | le backend |
| Cycle de vie | Précieux, se recharge rarement | Peut être réinitialisé |

Une seule base garde les clés étrangères `platform → market.instruments` et une seule connexion ; les schémas séparés donnent une frontière claire et des sauvegardes indépendantes.

La connexion règle le chemin de recherche `platform,market` (`DATABASE_URL=…/pif?schema=platform,market`), le SQL du backend utilise donc des noms de tables non qualifiés.

## Migrations

`backend/src/main/resources/db/migration/` — appliquées au démarrage du backend, historique dans `platform.flyway_schema_history`.

| Version | Fichier | Contenu |
| --- | --- | --- |
| V1 | `V1__market.sql` | schéma `market` : 8 tables, 2 types |
| V2 | `V2__platform.sql` | extension `citext`, schéma `platform` : 46 tables, 14 types |
| V3 | `V3__execution_impact.sql` | impact de prix de chaque exécution sur une action rejouée (empreinte du portefeuille) |
| V4 | `V4__dividends.sql` | dividendes des actions BVMT (`market.market_dividends`) et leur paiement aux portefeuilles |
| V5 | `V5__reservation.sql` | réservation BVMT : fin de réservation d'une exécution arrêtée par un seuil dynamique |
| V6 | `V6__room_clock.sql` | horloge des salles qui rejouent des séances BVMT |
| V7 | `V7__room_pace.sql` | rythme d'une salle : minutes réelles par séance rejouée |
| V8 | `V8__accounts.sql` | type de compte du portefeuille (`account_type` : CTO, PEA) ; PEA en euros seulement ; devises TND ou EUR |
| V9 | `V9__tax_refund.sql` | type d'écriture `TAX_REFUND` : taxe sur les transactions rendue par une vente le jour de l'achat |
| V10 | `V10__dollar_accounts.sql` | devise de portefeuille `USD` : un compte en dollars négocie les marchés américains |
| V11 | `V11__options.sql` | options européennes sur SPY : `option_positions` (quantité signée, prime des contrats ouverts) et `option_trades` (achats, ventes, règlements à l'échéance, avec les entrées du modèle) ; écritures de cash `OPTION_TRADE` et `OPTION_SETTLEMENT` |
| V12 | `V12__turbos.sql` | turbos sur le CAC 40 : `turbo_positions` (quantité, coût moyen, dernier seuil de 10 % notifié), `turbo_trades` (achats, ventes, désactivations `KNOCK_OUT`, avec le CAC et le prix d'exercice du moment), `turbo_alerts` (avis de l'article 62 § 2) ; écriture de cash `TURBO_TRADE` |
| V13 | `V13__bank.sql` | la banque du joueur : schéma `bank` (`accounts`, un compte espèces par compte-titres ; `entries`, le relevé, un avis par mouvement), reprise des mouvements existants, garde-fous (ligne qui suit la précédente, journal en ajout seul, y compris `platform.portfolio_cash_entries`) ; `ON DELETE RESTRICT` entre mouvements d'argent et exécutions |
| V14 | `V14__public_names.sql` | nom montré aux autres joueurs : fonction `platform.public_name` (« Prénom N. », jamais l'e-mail) ; réécrit les noms déjà enregistrés dans les salles, leurs événements et les classements des défis |
| V15 | `V15__account_erasure.sql` | statut `DELETED` : la suppression d'un compte efface tout de suite les données personnelles ; la ligne reste vide parce que le journal d'argent (ajout seul) la référence. `PENDING_DELETION` n'est plus utilisé |
| V16 | `V16__challenge_accounts.sql` | `platform_challenge_entries.account_id` : le compte ouvert par le serveur pour chaque participant d'un défi ; le score est lu sur ce compte, jamais saisi par le joueur |
| V17 | `V17__bank_advice_signatures.sql` | `bank.entries.signature` : sceau HMAC-SHA256 de chaque avis ; contrainte `entries_signed` (`NOT VALID` : toute nouvelle ligne doit être scellée, les 66 lignes antérieures restent telles quelles) |
| V18 | `V18__bank_ledger_chain.sql` | `bank.entries.chain` : maillon HMAC-SHA256 de chaque ligne (clé de la banque, hors base) ; contrainte `entries_chained` `NOT VALID` ; le premier maillon d'un compte rejoue ses lignes antérieures |
| V19 | `V19__currency_exchange.sql` | change entre les comptes du joueur : type de mouvement `FX_CONVERSION` ; table `fx_conversions`, l'avis d'opéré de change (montants débité, commission, crédité, cours moyen et appliqué, date du cours BCT) avec ses contraintes (devises TND / EUR / USD et différentes, deux comptes différents, cours appliqué ≤ cours moyen) |
| V20 | `V20__fx_conversions_append_only.sql` | `fx_conversions` en ajout seul, comme le relevé : `UPDATE`, `DELETE` et `TRUNCATE` refusés |
| V21 | `V21__bond_asset_class.sql` | classe d'actifs `BOND` dans `market.instrument_asset_class` (lignes obligataires reclassées par `market-data/bonds/catalogue-bonds.sql`) |
| V22 | `V22__market_session_events.sql` | `market_session_events` : fermetures et réouvertures de chaque marché rejoué (TN, FR, US) par l'opérateur, avec motif (5 à 500 caractères) et auteur ; en ajout seul |
| V23 | `V23__job_runs.sql` | `job_runs` : une ligne par exécution d'une tâche automatique (déclencheur, durée, statut, volumes, message, résultat structuré) ; `UPDATE` refusé, purge après un an |
| V24 | `V24__staff_roles.sql` | rôles `GAME_MASTER` (animateur) et `AUDITOR` (auditeur) dans `user_role` |
| V25 | `V25__audit_chain.sql` | `audit_events` : numéro d'écriture `seq`, maillons `prev_link` et `link` (HMAC-SHA256, clé hors base) ; `UPDATE` et `TRUNCATE` refusés, `DELETE` permis après un an seulement |
| V26 | `V26__onboarding_diagnostic.sql` | évaluation de départ : `user_onboarding` (état, niveau initial jamais réécrit), `onboarding_assessments` (une seule en cours par compte, close une fois terminée), `onboarding_answers` (ajout seul, une clé d'idempotence par réponse) ; comptes existants marqués `LEGACY` |
| V27 | `V27__referrals.sql` | parrainage : `referral_codes` (8 caractères, unique), `referrals` (un parrain par filleul, qualification définitive, points ≥ 0) |

Règle : une migration appliquée ne se modifie jamais ; toute évolution est une nouvelle version (`V3__…`).

Conventions : tables et colonnes en `snake_case`, clés primaires `id` (UUID généré par l'application, ou `bigint` pour les séries), horodatages `timestamp(3)` en UTC, montants en millièmes de la devise du portefeuille (`bigint` : millimes du dinar, millièmes d'euro), types énumérés en `snake_case` avec des valeurs en MAJUSCULES.

Exception : les séances Euronext (`source_id = 'EURONEXT_EOD'`) sont stockées en dix-millièmes d'euro, la précision d'Euronext. Le dépôt (`MarketDataWarehouseRepository`) et le rejeu les lisent en millièmes d'euro.

Séances américaines (`source_id = 'ALPACA_SIP_EOD'`) : les 30 valeurs du Dow Jones et SPY, 2018-2026, en millièmes de dollar comme le reste de la plateforme (`market-data/us/ingest-alpaca.mjs`). Au catalogue négociable depuis le rejeu américain (`market-data/us/catalogue-djia.sql`, `provider_id = 'ALPACA_SIP_EOD'`).

Fonds de matières premières (même source, même script, groupe `COMMODITY`, ajout seul après la sauvegarde `backups/pif_market_20261224_150237_avant_change_bct_etf_matieres.dump`) : GLD (or), SLV (argent), USO (pétrole WTI), UNG (gaz naturel), CPER (cuivre), DBA (panier agricole), 2 256 séances chacun. Au catalogue en classe `FUND` (`market-data/us/catalogue-commodities.sql`), avec dans les métadonnées la matière, le support (métal physique ou contrats à terme) et `luldTier: 1`. Divisions confirmées par les cours : USO 1 pour 8 le 29/04/2020, UNG 1 pour 4 le 05/01/2018 et le 24/01/2024.

Cours de change du dinar (`market-data/fx/ingest-bct.mjs`, même sauvegarde) : `market_macro_observations`, source `BCT`, séries `USD_TND` et `EUR_TND`, cours moyens du marché interbancaire publiés par la Banque Centrale de Tunisie (série PL203130), 2 266 jours du 04/12/2017 au 22/12/2026, en dinars pour une unité de devise ; les 20 jours sans cours publié sont absents.

Entrées des options sur SPY (`market-data/us/ingest-options-inputs.mjs`, ajout seul, depuis le 01/01/2017) :
- `market_macro_observations`, source `CBOE` : clôtures de VIX, VIX9D et VIX3M (2 541, 2 507 et 2 507 jours) ;
- `market_macro_observations`, source `FRED`, série `DTB3` : taux des bons du Trésor à 3 mois (2 492 jours ; pas de
  valeur les jours où le marché obligataire est fermé, comme Columbus Day : on lit la dernière valeur connue) ;
- `market_dividends`, `source_symbol = 'SPY'` : 40 dividendes en millièmes de dollar (Alpaca ; juin 2018 et
  décembre 2026, absents d'Alpaca, repris de tables publiques). Le rejeu tunisien lit la même table, mais par code
  BVMT : ces lignes ne le touchent pas.

Entrées des turbos sur le CAC 40 (`market-data/euronext/ingest-turbo-inputs.mjs`, ajout seul, après la sauvegarde
`backups/pif_market_20261223_210116_avant_estr_cac40gr.dump`) :
- `market_macro_observations`, source `ECB`, série `ESTR` : €STR de la BCE, 569 jours ouvrés du 01/10/2024 au
  22/12/2026, en pourcentage ;
- `market_macro_observations`, source `EURONEXT_EOD`, série `CAC40_GR` : CAC 40 dividendes bruts réinvestis
  (QS0011131834), 509 séances du 24/12/2024 au 22/12/2026, en points. Rapporté au CAC 40, il donne les dividendes de
  l'indice (`market-data/euronext/turbos/measure_dividends.py`).

Catalogue négociable de Paris : les 40 actions du CAC 40 (`market.instruments`, `provider_id = 'EURONEXT_EOD'`, symbole = mnémonique Euronext, `provider_symbol` = ISIN), insérées par `market-data/euronext/catalogue-cac40.sql` (ajout seul, idempotent). Leurs métadonnées portent `market: FR`, `ttf` (soumise à la taxe sur les transactions financières : 34 sur 40) et `pea` (éligible : les 40).

## Schéma `market`

| Table | Rôle |
| --- | --- |
| `market_data_sources` | Fournisseurs de données (BVMT/CMF, Euronext, Alpaca, archives…) |
| `market_import_batches` | Lots d'import (fichier, empreinte, période, statut) |
| `market_instruments_ext` | Référentiel des instruments importés |
| `market_price_bars` | Cotations journalières OHLCV |
| `market_macro_observations` | Séries macroéconomiques |
| `market_news_items_real` | Actualités de marché |
| `market_crisis_episodes` | Épisodes de crise datés |
| `instruments` | Catalogue des instruments négociables par la plateforme |

Types : `instrument_asset_class` (EQUITY, FUND), `instrument_status` (ACTIVE, HALTED).

## Schéma `platform`

| Domaine | Tables |
| --- | --- |
| Identité | `users`, `user_preferences`, `auth_sessions`, `auth_tokens`, `mfa_recovery_codes`, `audit_events` |
| Trading | `trading_portfolios`, `portfolio_positions`, `portfolio_cash_entries`, `portfolio_valuation_snapshots`, `trading_orders`, `trading_executions`, `watchlist_items`, `order_book_orders`, `order_book_trades`, `option_positions`, `option_trades`, `turbo_positions`, `turbo_trades`, `turbo_alerts` |
| Apprentissage | `learning_sessions`, `learning_commands`, `learning_events`, `learning_assessments`, `competency_observations`, `mentor_interactions` |
| FinStories | `story_progress`, `story_likes`, `story_comments` |
| Salles multijoueurs | `market_rooms`, `market_room_members`, `market_room_teams`, `market_room_events`, `market_room_messages`, `market_room_decisions`, `market_room_decision_votes`, `market_room_ledger`, `market_room_rewards`, `market_room_score_snapshots` |
| Actuariat | `actuarial_scenarios`, `actuarial_simulation_runs`, `actuarial_reserving_runs` |
| Finboursa | `echo_conversations`, `echo_messages`, `echo_decisions`, `echo_alerts`, `echo_preferences` |
| Administration | `platform_admin_flags`, `platform_challenges`, `platform_challenge_entries`, `platform_news_items` |

Types : `user_role`, `user_status`, `experience_level`, `auth_token_type`, `audit_outcome`, `trading_portfolio_status`, `trading_order_side`, `trading_order_type`, `trading_order_status`, `cash_entry_type`, `valuation_snapshot_kind`, `learning_session_kind`, `learning_session_status`, `actuarial_scenario_kind`.

## Schéma `bank`

La banque du joueur, un système externe pour le courtier : pas de clé étrangère vers `platform`, tables toujours
qualifiées `bank.` (le chemin de recherche du backend ne l'atteint pas). Le courtier n'écrit que par `Bank.inform`.

| Table | Contenu |
| --- | --- |
| `bank.accounts` | un compte espèces par compte-titres (`portfolio_id` unique), titulaire, devise |
| `bank.entries` | le relevé : numéro, identifiant d'avis unique, montant, solde après, libellé, date sur l'horloge du jeu |

Garde-fous : `bank.check_entry` refuse une ligne qui ne suit pas la précédente ; `bank.append_only` refuse `UPDATE`,
`DELETE` et `TRUNCATE` sur `bank.*` et sur `platform.portfolio_cash_entries`.

## Opérations courantes

```powershell
# Créer la base et écrire DATABASE_URL dans backend/.env
powershell -ExecutionPolicy Bypass -File .\scripts\setup-database.ps1

# Sauvegarder / restaurer le terrain seul
pg_dump -h localhost -p 5433 -U postgres -Fc -n market pif -f backups\market.dump
pg_restore -h localhost -p 5433 -U postgres -d pif --data-only -n market backups\market.dump

# Sauvegarde complète
pg_dump -h localhost -p 5433 -U postgres -Fc pif -f backups\pif.dump
```

Réinitialiser la plateforme sans toucher au terrain : `TRUNCATE` des tables de `platform` (sauf `flyway_schema_history`) ; le compte de démonstration est recréé au démarrage suivant du backend.
