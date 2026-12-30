# Données personnelles — inventaire

Chaque donnée personnelle que la plateforme stocke, avec sa finalité, qui peut la lire, combien de temps elle est
gardée et comment elle est protégée. C'est l'équivalent du registre des traitements demandé par le RGPD
(art. 30). Dernière revue : 23/12/2026.

## Les règles appliquées

**Loi organique tunisienne n° 2004-63 du 27 juillet 2004** (texte relu sur la version publiée par l'INS) :

| Article | Ce qu'il impose | Traduction dans la plateforme |
|---|---|---|
| 7 | Déclaration préalable à l'INPDP avant tout traitement | À faire par l'exploitant si la plateforme est mise en service réel ; sans objet pour la démonstration |
| 10, 11 | Finalités licites, déterminées et explicites ; traitement « dans la limite nécessaire » | Chaque donnée ci-dessous a une finalité ; les autres joueurs ne voient que « Prénom N. » |
| 13, 14 | Données d'infractions, de santé, d'opinions… interdites (sauf exceptions) | Aucune n'est collectée |
| 18, 19 | Le responsable prend « toutes les précautions nécessaires » : personne d'autorisé ne lit, copie, modifie ou efface | Hachage, chiffrement, contrôle d'accès, journal en ajout seul |
| 23 | Confidentialité, même après la fin du traitement | Les sauvegardes restent hors du dépôt Git |
| 31 | La personne est informée, entre autres, de la durée de conservation et des mesures de sécurité | Les durées ci-dessous |
| 32, 40 | Droit d'accès, de copie, de rectification et d'effacement | Export complet, profil modifiable, suppression immédiate (voir « Droits de l'utilisateur ») |
| 42 | Droit d'opposition | Point suivant de la checklist |
| 51, 52 | Transfert à l'étranger : niveau de protection adéquat et autorisation de l'INPDP | Aucune donnée personnelle ne sort de la machine (voir plus bas) |

**RGPD** (pour les joueurs en France) : art. 5.1.c (minimisation), art. 5.1.e (limitation de la conservation),
art. 15 à 20 (droits), art. 30 (registre), art. 32 (sécurité, y compris pseudonymisation et chiffrement).

**CNIL, délibération n° 2021-122 du 14 octobre 2021** (recommandation sur la journalisation) : les traces de
connexion sont conservées de six mois à un an.

L'article de la loi 2004-63 qui fixe la destruction des données à la fin de leur durée de conservation n'a pas pu être
relu : la page correspondante du PDF est illisible. Les durées reposent donc sur les articles 11 et 31 et sur la
CNIL.

## Inventaire

| Donnée | Où | Finalité | Qui la lit | Durée | Protection |
|---|---|---|---|---|---|
| E-mail | `users.email` | Connexion, e-mails de sécurité | Le joueur ; l'administrateur | Durée du compte ; remplacé par une adresse invalide à la suppression | En clair : c'est l'identifiant de connexion (index unique). Jamais montré aux autres joueurs |
| Prénom, nom | `users.first_name`, `last_name` | S'adresser au joueur ; nom public | Le joueur ; l'administrateur. Les autres joueurs : « Prénom N. » seulement (salles, messages, classements des défis), le prénom tronqué sous un commentaire | Durée du compte ; effacés à la suppression | Règle unique `privacy/PublicName`, migration `V14__public_names.sql` |
| Mot de passe | `users.password_hash` | Connexion | Personne | Durée du compte | Argon2id : irréversible |
| Secret de double authentification | `users.mfa_secret_encrypted` | Second facteur | Personne | Jusqu'à désactivation ; effacé à la suppression | AES-256-GCM, clé hors de la base (`.env`), avec numéro de version de clé |
| Codes de secours | `mfa_recovery_codes` | Second facteur de secours | Personne | Utilisés : 6 mois puis effacés | Hachés |
| Sessions | `auth_sessions` (navigateur, empreinte de l'adresse IP, appareil) | Voir et fermer ses sessions, détecter un vol de compte | Le joueur (ses sessions) | 6 mois après la fin de la session, puis effacées | Adresse IP jamais stockée : seulement son HMAC-SHA-256 avec un poivre secret |
| Jetons (connexion, réinitialisation, vérification) | `auth_tokens` | Authentification | Personne | 6 mois après expiration ou usage | Hachés (HMAC-SHA-256) ; le jeton brut n'est jamais stocké |
| Journal de sécurité | `audit_events` | Tracer connexions, changements de rôle et de statut, et chaque opération d'argent (qui, session, adresse) | L'administrateur | 1 an, puis effacé | Aucun mot de passe ni jeton dedans ; l'adresse en empreinte seulement, l'administrateur n'en voit que 12 caractères |
| Préférences | `user_preferences`, `echo_preferences` | Réglages d'affichage, d'aide et de notifications | Le joueur | Durée du compte | — |
| Conversations avec Finboursa | `echo_conversations`, `echo_messages` | Garder le fil de l'assistant | Le joueur seul | 30 conversations au plus ; effaçables par le joueur ; mémoire désactivable | Le modèle tourne sur la machine (Ollama, `localhost`) : rien n'est envoyé à l'extérieur |
| Commentaires FinStories | `story_comments` | Échanges pédagogiques | Tous, avec le prénom tronqué | Durée du compte | Modération par l'administrateur |
| Messages de salle | `market_room_messages` | Discussion dans une salle | Les membres de la salle, avec le nom public | Conservés avec la salle | — |
| Progression d'apprentissage | `learning_*`, `competency_observations`, `mentor_interactions` | Suivre et adapter la formation | Le joueur ; l'administrateur (performances, cahier § 5) | Durée du compte | — |
| Évaluation de départ | `user_onboarding`, `onboarding_assessments`, `onboarding_answers` | Fixer le niveau et le premier parcours | Le joueur seul | Durée du compte | Réponses jamais réécrites ; exportées et effacées avec le compte |
| Parrainage | `referral_codes`, `referrals` | Relier un filleul à son parrain, compter les points | Le parrain : prénom du filleul, date, « en attente » ou « qualifié » ; rien d'autre | Durée du compte | Le filleul en est informé sous le champ ; effacé avec l'un ou l'autre compte |
| Comptes de jeu : portefeuilles, ordres, banque, change | `trading_*`, `portfolio_*`, `bank.*`, `fx_conversions` | Le jeu lui-même | Le joueur ; l'administrateur (rapprochement) | Conservés : journal en ajout seul, nécessaire au rapprochement | Argent fictif : aucune donnée financière réelle (ni IBAN, ni carte). La banque ne connaît que des identifiants internes |
| Sauvegardes | `backups/*.dump` | Restaurer la base | Le poste de développement | Jusqu'à suppression manuelle | Hors du dépôt Git (`.gitignore`) ; contiennent le schéma `platform` entier |

**Données sensibles** (cahier PIF § 4, « chiffrement des données sensibles ») : ce qui permettrait de prendre le
compte d'un joueur est haché (mot de passe, jetons, codes de secours) ou chiffré (secret de double authentification).
L'adresse IP n'est jamais stockée en clair. Aucune donnée des articles 13 et 14 de la loi 2004-63, aucune donnée
bancaire réelle. L'e-mail et le nom restent en clair parce que la plateforme s'en sert. Ils sont protégés par le
contrôle d'accès et ne sont pas montrés aux autres joueurs (Conception).

## Ce qui sort de la machine

| Service | Ce qui part | Donnée personnelle |
|---|---|---|
| Serveur d'e-mail (SMTP, si configuré) | L'adresse et le message de sécurité | Oui, l'e-mail : en local, le transport « aperçu » n'envoie rien |
| Alpaca (cours américains) | Les symboles demandés | Non |
| Banque Centrale de Tunisie (cours de change) | Rien en fonctionnement : la série est importée une fois par `market-data/fx/ingest-bct.mjs` | Non |
| Flux d'actualités | Requêtes de lecture | Non |
| Finboursa (Ollama) | Rien : modèle local | Non |
| Finboursa, voix et dictée (service vocal local) | Rien : voix neuronale et Whisper calculés sur la machine (127.0.0.1) ; sans le service, voix et dictée du navigateur (la dictée de Chrome passe par Google) | Non |

## Purge automatique

`privacy/RetentionService`, chaque nuit à 03 h 15 (`PRIVACY_RETENTION_CRON`) :
- sessions et jetons : 6 mois après la fin ;
- codes de secours utilisés : 6 mois ;
- journal de sécurité : 1 an.

Test : `RetentionDatabaseTest`, sur une base jetable.

## Droits de l'utilisateur

Page **Paramètres → Sécurité** ; code dans `privacy/PersonalDataService`.

| Droit | Ce que fait la plateforme | Règle |
|---|---|---|
| Consulter, obtenir copie | **Exporter mes données** : un fichier JSON avec toutes les tables qui concernent le joueur (39 rubriques : profil, sessions, journal de sécurité, comptes, ordres, relevé bancaire, salles, Finboursa, apprentissage…). Les secrets n'y sont pas (empreinte du mot de passe, secret de double authentification, empreintes des jetons, des codes et de l'IP) | Loi 2004-63 art. 32 ; RGPD art. 15 et 20 |
| Rectifier | Nom, prénom, courriel et préférences modifiables (Profil, Sécurité) | Loi 2004-63 art. 21 et 40 ; RGPD art. 16 |
| Effacer | **Supprimer le compte** : effacement immédiat, en une transaction. Ordres en attente annulés ; sessions, jetons, préférences, conversations Finboursa, commentaires, messages de salle, progression, liste de surveillance et travaux d'actuariat supprimés ; partout ailleurs, le nom devient « Joueur supprimé » ; plus d'e-mail, de mot de passe ni de secret | Loi 2004-63 art. 40 ; RGPD art. 17 |
| S'opposer | Mémoire de Finboursa désactivable ; notifications réglables | Loi 2004-63 art. 42 ; RGPD art. 21 |

Les deux actions redemandent le mot de passe, et le code de double authentification s'il est activé. Une session
volée ne suffit pas à emporter le fichier ni à effacer le compte (Conception). Chaque export et chaque suppression
sont inscrits au journal de sécurité.

**Ce que la suppression garde, et pourquoi.** L'historique des opérations de jeu (ordres, mouvements d'espèces,
relevé bancaire) est en ajout seul : une règle de la base interdit de l'effacer, et le rapprochement banque/courtier
en dépend. Il est aussi partagé : les échanges du carnet entre joueurs ont ce joueur pour contrepartie. Il reste donc,
rattaché à une ligne de compte vide (statut `DELETED`). Rien ne le relie plus à une personne, et une donnée anonyme
n'est plus une donnée personnelle (RGPD, considérant 26). L'argent est fictif. Le journal de sécurité suit sa propre
durée d'un an.

## Ce qui reste (points suivants de la checklist)

- **Traçabilité** : le journal de sécurité ne garde pas l'adresse d'origine des opérations d'argent. Ce sera traité
  avec le point « Traçabilité », sous forme d'empreinte comme pour les sessions.
