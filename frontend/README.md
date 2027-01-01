# Frontend PIF — Angular

**Angular 22.2** · interface en **français** · nom produit affiché : **Market Trading Room**.

Espace de travail : tableau de bord, marchés, salle des marchés, portefeuilles, MarketQuest, FinStories, salles multijoueurs, laboratoire actuariel, risque, backtesting, stress testing, IA, paramètres et administration. Il ne parle qu'au backend Spring Boot, via `/api`.

## Configuration

- Développement : `src/environments/environment.ts` → `http://localhost:3002/api` (le backend doit inclure `http://localhost:4200` dans `CORS_ORIGINS`).
- Production : `src/environments/environment.production.ts` → chemin relatif `/api`.

## Commandes

| Commande | Description |
| --- | --- |
| `npm start` | Serveur de développement (http://localhost:4200) |
| `npm test` | Tests unitaires (Vitest via `ng test`) |
| `npm run typecheck` | Vérification des types (application + specs) |
| `npm run lint` | ESLint |
| `npm run build` | Build de production (`dist/`) |

Depuis la racine du dépôt : `npm run dev:web`, `npm run test:web`, `npm run build:web`.

Organisation du code : voir [../docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md).
