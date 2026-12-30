# Fiche sécurité — Market Trading Room

Une ligne par risque : la **menace**, la **protection** en place, la **preuve** (le test qui la démontre). Le cadre
est le [Top 10 OWASP 2025](https://top10.owasp.org/2025/0x00_2025-Introduction), qui remplace l'édition 2021.

Sauf mention contraire, les preuves sont des tests automatiques lancés par `mvnw test` (serveur) ou `ng test` (front).
Les tests marqués **HTTP** démarrent toute l'application sur une base PostgreSQL jetable, créée puis détruite par le
test, et envoient de vraies requêtes : la base `pif` n'est jamais touchée.

---

## A01:2025 — Contrôle d'accès défaillant

| Menace | Protection | Preuve |
|---|---|---|
| Un joueur lit ou modifie le portefeuille, la banque, les ordres, les conversations d'un autre | Chaque requête SQL filtre sur le joueur connecté (`WHERE id = ? AND user_id = ?`) ; une ressource d'autrui répond 404, comme si elle n'existait pas (recommandation OWASP : ne pas révéler l'existence) | `AccessControlTest` (HTTP) : 101 tentatives, toutes refusées, sans aucun effet sur les données |
| Un joueur agit en meneur de jeu ou en administrateur | Rôles vérifiés deux fois : intercepteur (`@Roles`) puis service (`requireHostOrFacilitator`, `assertAdmin`) | `AccessControlTest` (22 actions de meneur, 11 d'administration), `RolesInterceptorTest` |
| Une décision de comité exécutée par quelqu'un sans le droit | Le droit est vérifié **avant** toute écriture (corrigé : il l'était après) | `AccessControlTest` |
| Le joueur saisit lui-même son résultat de défi | Le score est lu par le serveur sur un compte de défi dédié, une seule fois ; un chiffre envoyé est ignoré | `AccessControlTest`, `ChallengeServiceTest` |
| Requête intersite (CSRF) qui utilise le cookie de session | Cookie `HttpOnly`, `SameSite=Lax`, limité à `/api/auth` ; les routes à cookie exigent une origine autorisée | `SecurityControlsTest` (HTTP) : un `POST /auth/refresh` venu d'un autre site est refusé (403 `CSRF_REJECTED`), le même depuis le front passe |
| Appel sans être connecté | Toute route non marquée `@Public` exige un jeton | `AccessControlTest` : 8 appels anonymes, tous 401 |

## A02:2025 — Mauvaise configuration de sécurité

| Menace | Protection | Preuve |
|---|---|---|
| Clickjacking, détection de type MIME, fuite de l'adresse de la page | En-têtes sur chaque réponse : `Content-Security-Policy`, `X-Frame-Options`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`, `Strict-Transport-Security`, `Cross-Origin-Opener-Policy` | `SecurityControlsTest` (HTTP) |
| Un autre site appelle l'API avec les droits du joueur | CORS : seule l'origine du front est autorisée | `SecurityControlsTest` : une origine étrangère ne reçoit aucun `Access-Control-Allow-Origin` |
| Documentation de l'API ouverte en production | Swagger coupé en production, sauf réglage explicite | `ConfigTest` |
| Comptes de démonstration en production | Le compte démo n'est jamais créé en production | `DemoAccountInitializerTest` |
| Secret vide, court ou laissé par défaut | Le serveur refuse de démarrer si un secret fait moins de 32 caractères (RFC 7518 § 3.2), ou si la clé AES n'a pas 64 caractères hexadécimaux | `ConfigTest` |

## A03:2025 — Défaillances de la chaîne d'approvisionnement logicielle

| Menace | Protection | Preuve |
|---|---|---|
| Dépendance vulnérable livrée au navigateur | Versions figées par `package-lock.json` | `npm audit --omit=dev` le 24/12/2026 : **0 vulnérabilité** dans les 16 dépendances livrées |
| Dépendance vulnérable dans l'outillage (compilation, lint, serveur de développement) | Outillage tenu à jour dans sa version majeure | `npm audit` complet le 24/12/2026 : **0 vulnérabilité** (avant correction : 20 alertes, dont 3 critiques, par exemple l'exécution de code à distance par le serveur de développement Vite 8.3.5) |
| Secret publié avec le code | Les secrets restent dans `backend/.env`, ignoré par Git | `SecretsInRepositoryTest` : cherche les vraies valeurs de `.env` dans tout ce que Git prendrait, et vérifie que `.env` et `backups/` sont ignorés |

## A04:2025 — Défaillances cryptographiques

| Menace | Protection | Preuve |
|---|---|---|
| Vol de la base, puis des mots de passe | Argon2id (m = 19 456 Kio, t = 2, p = 1 : paramètres OWASP), sel de 16 octets | `SecurityControlsTest` : l'empreinte stockée commence par `$argon2id$v=19$m=19456,t=2,p=1$` |
| Vol de la base, puis des secrets de double authentification | Chiffrés en AES-256-GCM, clé hors de la base (`MFA_ENCRYPTION_KEY`) | `PersonalDataDatabaseTest` : l'export n'en contient rien |
| Vol de la base, puis des jetons de session | Seule une empreinte HMAC des jetons est stockée (poivre hors base) | `PersonalDataDatabaseTest` |
| Jeton d'accès falsifié | HS256 seul accepté ; émetteur, audience, expiration, version de sécurité et session vérifiés | `SecurityControlsTest` : jeton modifié, `alg: none`, autre clé, expiré : tous 401 |
| Adresse IP lisible dans les journaux | Adresse stockée en empreinte HMAC seulement (pseudonymisation, RGPD art. 4 § 5) | `AccessControlTest` : la trace d'un mouvement contient l'empreinte, jamais l'adresse |

## A05:2025 — Injection

| Menace | Protection | Preuve |
|---|---|---|
| Injection SQL | Toutes les requêtes passent par des paramètres liés (`JdbcClient … ?`) ; aucune valeur reçue n'est collée dans le SQL | `SecurityControlsTest` : `' OR '1'='1' --` et `'; DROP TABLE users; --` à la connexion : refusés, base intacte |
| Champs inattendus dans une requête (« mass assignment ») | Chaque corps est validé par une liste fermée de champs ; un champ inconnu est refusé | `SecurityControlsTest` : une inscription avec `"role": "ADMIN"` en plus est refusée (400, le champ est nommé), aucun compte créé |
| XSS (script injecté dans une page) | Angular échappe tout affichage ; aucune insertion de HTML brut ; CSP | Revue : la seule exception (`bypassSecurityTrustResourceUrl`) construit l'adresse d'une vidéo YouTube à partir d'une liste fixe dans le code, jamais d'une saisie |

## A06:2025 — Conception non sécurisée

| Menace | Protection | Preuve |
|---|---|---|
| Dépenser deux fois le même argent (requêtes simultanées) | Le compte bancaire est verrouillé pendant chaque écriture | `BankDatabaseTest` : 50 retraits simultanés sur 100, exactement 10 passent, solde final 0 |
| Le courtier et la banque divergent | Mouvement et avis bancaire dans la même transaction ; rapprochement chaque soir, au millième | `BankDatabaseTest`, `ReconciliationTest` |
| Un avis reçu deux fois compte deux fois | Identifiant unique d'avis : un doublon compte une fois, un doublon modifié est refusé | `BankDatabaseTest` |
| Une valeur de marché inventée par le joueur | Toute valorisation est faite par le serveur ; le front n'envoie que des intentions | `AccessControlTest` (défis), `ChallengeServiceTest` |
| Charge simultanée de nombreux joueurs | Verrous et transactions courtes | `ConcurrencyLoadTest` (9 scénarios, lancé à part) |

## A07:2025 — Défaillances d'authentification

| Menace | Protection | Preuve |
|---|---|---|
| Deviner un mot de passe en ligne | Compte verrouillé 15 min après 8 échecs, même contre le bon mot de passe ; inscrit au journal | `SecurityControlsTest` (HTTP) |
| Attaque en masse depuis une adresse | 10 connexions par minute et par adresse, 20 par quart d'heure et par compte ; puis 429 avec `Retry-After` | `SecurityControlsTest` : la 11e tentative est refusée, une autre adresse passe |
| Savoir si un compte existe | Même réponse et même temps de calcul pour un compte inconnu et un mauvais mot de passe | `SecurityControlsTest` |
| Mot de passe faible | 8 à 128 caractères, avec lettre, chiffre et symbole | `SecurityControlsTest` |
| Jeton volé encore utilisable après déconnexion | Le jeton est lié à une session ; la déconnexion la révoque, le jeton cesse aussitôt de fonctionner | `SecurityControlsTest` |
| Cookie de rafraîchissement volé et rejoué | Rotation à chaque usage ; un ancien cookie rejoué ferme la session (`REFRESH_REUSE_DETECTED`) | Code `AuthService.refresh` (pas de test dédié) |
| Opération sensible faite depuis une session restée ouverte | Le mot de passe est redemandé : export, suppression du compte, changement de rôle | `security.page.spec.ts` |
| Compte administrateur sans second facteur | Double authentification (TOTP, RFC 6238) obligatoire pour un administrateur en production | Code : `AUTH_ADMIN_MFA_REQUIRED`, vrai par défaut en production (`PifProperties`) ; pas de test dédié |

## A08:2025 — Défaillances d'intégrité des logiciels ou des données

| Menace | Protection | Preuve |
|---|---|---|
| Un avis bancaire modifié ou fabriqué | Sceau HMAC-SHA256 sur tous les champs, clé partagée courtier / banque hors base | `AdviceSignatureTest`, `BankDatabaseTest` : sceau faux ou modifié refusé ; ligne forgée en SQL signalée par le rapprochement |
| Le propriétaire de la base réécrit l'historique | Ajout seul (déclencheurs) + chaîne HMAC par compte, clé de la banque seule ; empreinte du relevé écrite chaque soir hors base | `LedgerChainTest`, `BankDatabaseTest` : ligne retirée, réécrite, ancienne modifiée, toutes repérées, même garde-fous désactivés |
| Paquet npm altéré au téléchargement | `package-lock.json` fixe l'empreinte SHA-512 de chaque paquet | Vérifié par npm à chaque installation |

## A09:2025 — Défaillances de journalisation et d'alerte

| Menace | Protection | Preuve |
|---|---|---|
| Une opération d'argent sans trace | Une trace par mouvement, dans la même transaction (pas de mouvement sans trace) : qui, quand, session, adresse en empreinte ; les refus aussi | `AccessControlTest` (HTTP) |
| Attaque non remarquée | Connexions échouées, verrouillages, rejeu de cookie, changements de rôle et de statut au journal ; page « Journal d'audit » de l'administrateur | `SecurityControlsTest` (verrouillage), `AccessControlTest` |
| Écart d'argent non remarqué | Rapprochement chaque soir (23 h 30) : écarts, sceaux, chaîne ; avertissement dans le journal du serveur | `BankDatabaseTest`, `ReconciliationTest` |
| Journal qui contient des secrets | Les clés sensibles (mot de passe, jeton, secret, code…) sont retirées du contexte avant écriture, même imbriquées | `AuditServiceTest` |
| Journal gardé sans limite | 1 an puis effacé (CNIL, délibération 2021-122) | `RetentionDatabaseTest` |

## A10:2025 — Mauvaise gestion des conditions exceptionnelles

| Menace | Protection | Preuve |
|---|---|---|
| Une erreur révèle l'intérieur (pile d'appels, SQL) | Un seul gestionnaire d'erreurs : message en français, code, identifiant de corrélation ; jamais de pile ni de SQL | `SecurityControlsTest` : JSON invalide, identifiant malformé, route inconnue → aucune trace de `Exception`, `SQL`, `org.postgresql`, `java.` |
| Une erreur laisse l'argent à moitié écrit | Transaction unique : si la banque refuse, rien n'est écrit (« échec fermé ») | `BankDatabaseTest` |
| La base tombe | Réponse 503 propre ; schéma en retard détecté au démarrage | Code : `GlobalExceptionHandler`, `DatabaseStartupChecks` (pas de test dédié) |
| Un échec du journal casse une requête ordinaire | Le journal de sécurité n'interrompt pas la requête ; **sauf** la trace d'argent, qui annule le mouvement (choix assumé) | Code : `AuditService.record`, `MoneyTrail.record` |

---

## Ce qui reste

- **Dépendances Java** : pas encore passées à un analyseur (OWASP Dependency-Check, ou `osv-scanner`).
- **Empreinte de Maven** : le wrapper ne fixe pas la somme SHA-256 de la distribution Maven
  (`distributionSha256Sum`).
- **Sans test dédié** : rejeu du cookie de rafraîchissement, base indisponible (503), double authentification
  imposée à l'administrateur en production. Protégés dans le code.
- **HTTPS** : l'en-tête HSTS est envoyé, mais l'application tourne en HTTP local. Un déploiement réel passerait
  derrière un proxy TLS (`TRUST_PROXY=true`, `AUTH_COOKIE_SECURE=true`).
