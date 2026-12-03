# Carnet d'ordres multi-participants (CLOB prix-temps)

Mécanisme de trading **entre participants**, ajouté à côté du desk « quote-driven » (qui reste inchangé, voir
`docs/project/AUDIT_MOTEUR_CARNET_ORDRES.md`). Code : `apps/api/src/main/java/com/pif/api/orderbook/`.

## Règles

| Règle | Implémentation |
| --- | --- |
| Le carnet mémorise tous les ordres d'achat et de vente, par titre | `order_book_orders` (statuts `OPEN`, `PARTIAL`, `FILLED`, `CANCELLED`) |
| Transaction seulement si acheteur et vendeur se rencontrent sur un prix | `MatchingEngine.crosses` : BUY ≥ ask, SELL ≤ bid (MARKET : tout prix) |
| Priorité prix puis ancienneté | `MatchingEngine.priority` : meilleur prix, puis `created_at`, puis `id` |
| Prix d'exécution | prix de l'ordre déjà dans le carnet |
| Exécution partielle | on exécute ce qui est disponible ; reliquat LIMIT conservé dans le carnet, reliquat MARKET annulé (aucune liquidité inventée) |
| Pas de vente à découvert | `OrderBookRules.validate` (titres détenus − titres déjà offerts) puis `Ledger.bookExecution` (`INSUFFICIENT_POSITION`) |
| Pas de double emploi du cash | les achats LIMIT en attente réservent `reste × limite + frais` |
| Pas d'auto-exécution | un ordre qui croiserait un ordre du même utilisateur est refusé (`SELF_TRADE`) |
| Règlement | chaque exécution débite/crédite les deux portefeuilles via le `Ledger` existant (cash, positions, P&L réalisé, frais, écriture `portfolio_cash_entries`) |

Prix en **millimes** (entiers) en base ; l'API expose des DT à 3 décimales.

## Concurrence (accès BDD)

Chaque soumission / annulation s'exécute dans **une seule transaction PostgreSQL** :

1. `pg_advisory_xact_lock(hashtextextended('order-book:' || symbole))` — verrou **par symbole**, relâché au commit.
   Tout le matching d'un titre est sérialisé : deux joueurs ne peuvent jamais consommer la même quantité.
2. Les ordres en attente du côté opposé sont relus `FOR UPDATE`.
3. Chaque portefeuille réglé est verrouillé `SELECT … FROM trading_portfolios … FOR UPDATE` — le même verrou que
   le moteur du desk : cash et positions ne peuvent pas changer pendant un appariement.
4. Ordres, exécutions, positions, soldes et écritures de cash sont écrits dans la même transaction : tout ou rien.

Pourquoi un verrou consultatif par symbole plutôt que seulement `FOR UPDATE` sur les lignes ? Un ordre entrant doit
voir un carnet **complet et figé** (y compris l'absence d'ordres) ; un verrou de ligne ne protège pas contre un ordre
inséré en parallèle. Le verrou par symbole laisse les titres différents s'exécuter en parallèle.

Risque résiduel : deux symboles réglant les deux mêmes portefeuilles dans l'ordre inverse peuvent provoquer un
interblocage ; PostgreSQL annule une transaction, qui est rejouée (3 tentatives, puis `409 ORDER_BOOK_BUSY`).

Si un ordre en attente ne peut plus être réglé (cash dépensé ou titres vendus ailleurs entre-temps), il est annulé
avec un motif et l'appariement continue sur le niveau suivant.

## API (`@Roles("INVESTOR")`)

| Méthode | Route | Rôle |
| --- | --- | --- |
| `GET` | `/api/orderbook/{symbol}` | niveaux agrégés (bids / asks, quantité, nb d'ordres, profondeur cumulée), mes ordres, dernières exécutions |
| `POST` | `/api/orderbook/{symbol}/orders` | `{portfolioId, side, type, quantity, limitPrice?}` → exécutions + « X exécuté, Y en attente » |
| `DELETE` | `/api/orderbook/{symbol}/orders/{id}` | annule le reliquat d'un de **mes** ordres |
| `GET` | `/api/orderbook/{symbol}/trades` | dernières exécutions ; `mine` = mon côté, sans identité des autres |
| `GET` | `/api/orderbook/{symbol}/stream` | SSE `BOOK_UPDATE` (via `RoomEventHub`) à chaque ordre, exécution ou annulation |

Les lectures personnelles filtrent `user_id = ?` en SQL ; le carnet public n'expose aucune identité.

## Base de données

Migration additive `tools/db-harness/prisma/migrations/20261203120000_order_book` (aucune table existante modifiée),
appliquée uniquement sur `PIF_spring_test`. Ajout par rapport au cahier : `portfolio_id` (le règlement passe par un
portefeuille précis de l'utilisateur) et `status_reason`.

## Tests

- `MatchingEngineTest` (14 cas) : match complet, exécution partielle, pas de contrepartie, priorité prix-temps,
  refus de découvert, titres déjà offerts, vendeur devenu insolvable, cash réservé, MARKET (reliquat / carnet vide),
  auto-exécution, frais, ordres concurrents.
- `tools/e2e/order-book-clob.mjs` : scénario réel sur l'API + `PIF_spring_test` (deux comptes, 10 @ 10,000 DT,
  100 contre 60, découvert refusé, annulation, SSE, 20 achats concurrents sur un ask de 30).
