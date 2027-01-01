# Espace administrateur d'un simulateur de salle des marchés : sécurité, données personnelles et supervision technique

Périmètre : exigences et bonnes pratiques sourcées pour la partie admin (Spring Boot / PostgreSQL / Angular), jury en France, utilisateurs en Tunisie et en France. Existant à prendre en compte : MFA admin configurable, journal d'audit des actions admin, banque externe (avis signés HMAC, grand livre append-only chaîné par hash, rapprochement), feature flags par module.

Note de numérotation ASVS (important pour le rapport) : ASVS 5.0 a entièrement renuméroté les chapitres par rapport à 4.0.3. Correspondances vérifiées sur les dépôts officiels :
- Authentification : 4.0.3 **V2** → 5.0 **V6 Authentication** ([5.0 V6](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x15-V6-Authentication.md))
- Sessions : 4.0.3 **V3** → 5.0 **V7 Session Management** ([5.0 V7](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x16-V7-Session-Management.md))
- Contrôle d'accès : 4.0.3 **V4 Access Control** → 5.0 **V8 Authorization** ([5.0 V8](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x17-V8-Authorization.md) ; [4.0.3 V4](https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x12-V4-Access-Control.md))
- Journalisation : 4.0.3 **V7 Error Handling and Logging** → 5.0 **V16 Security Logging and Error Handling** ([5.0 V16](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x25-V16-Security-Logging-and-Error-Handling.md))
- Autres : 5.0 a aussi V13 Configuration, V14 Data Protection (liste des chapitres : [ASVS 5.0/en](https://github.com/OWASP/ASVS/tree/master/5.0/en)). Le dépôt contient un chapitre « For Users of 4.0 » (0x05-For-Users-Of-4.0.md) pour les correspondances fines (non lu en détail).
- Attention : un identifiant « 4.3.1 » (MFA des interfaces admin) n'a plus le même sens en 5.0, où « 4.x » désigne le chapitre API. Toujours préfixer « ASVS 5.0 » ou « ASVS 4.0.3 » dans le rapport.

OWASP Top 10 : une édition **2025** existe. A01:2025 reste *Broken Access Control* (absorbe SSRF), A09:2025 devient *Security Logging & **Alerting** Failures* (au lieu de *Logging and Monitoring Failures* en 2021) — [OWASP Top 10:2025 A09](https://owasp.org/Top10/2025/A09_2025-Security_Logging_and_Alerting_Failures/) ; [Introduction 2025](https://owasp.org/Top10/2025/0x00_2025-Introduction/). Citer l'édition 2025 devant un jury fin 2026, en mentionnant l'équivalence 2021.

---

## 1. Contrôle d'accès et séparation des privilèges (rôles, moindre privilège, ré-authentification, double contrôle, bris de glace, premier admin)

### Takeaway
Les référentiels convergent : autorisation vérifiée côté serveur fonction par fonction, donnée par donnée et champ par champ (ASVS 5.0 V8), rôles distincts pour éviter qu'une même personne administre et audite (NIST AC-5), moindre privilège avec journalisation de chaque usage d'une fonction privilégiée (AC-6(9)), ré-authentification avant les actions sensibles (ASVS 5.0 7.5.1 / 7.5.3), double autorisation pour supprimer ou déplacer des traces d'audit (AU-9(5)), aucun compte admin par défaut (ASVS 5.0 6.3.2). Le premier administrateur doit donc être désigné par configuration, avec un secret initial aléatoire à usage unique, jamais par un mot de passe codé en dur.

### Cited Findings
**Autorisation (ASVS 5.0 V8)** — [source](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x17-V8-Authorization.md)
- 8.1.1 (L1) : documenter les règles d'accès au niveau fonction et au niveau donnée selon les permissions du consommateur et les attributs des ressources ; 8.1.2 (L2) : documenter aussi les restrictions lecture/écriture **au niveau champ**.
- 8.2.1 (L1) accès aux fonctions limité aux détenteurs d'une permission explicite ; 8.2.2 (L1) accès aux données limité par élément (anti-IDOR/BOLA) ; 8.2.3 (L2) accès par champ (anti-BOPLA).
- 8.3.1 (L1) règles appliquées dans une couche de service de confiance, jamais côté client (JavaScript/Angular).
- 8.3.2 (L3) un changement de droits doit prendre effet immédiatement, sinon alerter et annuler les actions faites par un utilisateur qui n'est plus autorisé.
- 8.4.2 (L3) les **interfaces d'administration** doivent combiner plusieurs couches de sécurité (vérification d'identité continue, posture de l'appareil, analyse de risque contextuelle) ; l'emplacement réseau ne doit pas être le seul facteur.

**Ancienne numérotation (ASVS 4.0.3 V4)** — [source](https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x12-V4-Access-Control.md)
- 4.1.3 moindre privilège ; 4.1.5 échec sécurisé ; 4.3.1 « administrative interfaces use appropriate multi-factor authentication » (L1-L3) ; 4.3.3 (L2/L3) authentification renforcée ou adaptative pour les systèmes de faible valeur et **séparation des tâches** pour les applications de forte valeur.

**Authentification (ASVS 5.0 V6)** — [source](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x15-V6-Authentication.md)
- 6.3.2 (L1) supprimer ou désactiver les comptes par défaut (root, admin, sa).
- 6.4.1 (L1) mots de passe initiaux ou codes d'activation générés par le système : aléatoires, conformes à la politique, de courte durée, et ne doivent pas devenir permanents.
- 6.3.3 (L2) MFA obligatoire pour accéder à l'application ; en L3 un facteur doit être matériel et résistant au phishing.
- 6.4.6 (L3) un admin peut lancer la réinitialisation du mot de passe d'un utilisateur **sans pouvoir choisir ni connaître** le mot de passe.
- 6.3.7 (L3) notifier l'utilisateur après modification de ses identifiants, de son nom d'utilisateur ou de son e-mail.

**Ré-authentification (ASVS 5.0 V7)** — [source](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x16-V7-Session-Management.md)
- 7.5.1 (L2) ré-authentification complète avant modification d'attributs sensibles (e-mail, téléphone, MFA, récupération).
- 7.5.3 (L3) authentification supplémentaire (au moins un facteur) avant les transactions très sensibles.
- 7.2.4 (L1) émettre un nouveau jeton de session à chaque (ré)authentification et terminer le précédent.

**NIST SP 800-53 Rev.5**
- AC-5 *Separation of Duties* : identifier et documenter les tâches à séparer ; la discussion cite le fait que le personnel qui administre le contrôle d'accès ne doit pas aussi administrer les fonctions d'audit — [csf.tools AC-5](https://csf.tools/reference/nist-sp-800-53/r5/ac/ac-5/).
- AC-6 *Least Privilege* ; AC-6(1) accès aux fonctions de sécurité réservé à des rôles définis ; AC-6(2) comptes non privilégiés pour les tâches non liées à la sécurité ; AC-6(5) comptes privilégiés restreints à du personnel défini ; AC-6(7) **revue périodique** des privilèges ; AC-6(9) « Log the execution of privileged functions » ; AC-6(10) empêcher les non-privilégiés d'exécuter des fonctions privilégiées — [csf.tools AC-6](https://csf.tools/reference/nist-sp-800-53/r5/ac/ac-6/).
- AU-9(5) *Dual Authorization* : double autorisation pour déplacer ou supprimer des informations d'audit — [csf.tools AU-9](https://csf.tools/reference/nist-sp-800-53/r5/au/au-9/).

**NIST SP 800-63B (rév. 4)** — [source](https://pages.nist.gov/800-63-4/sp800-63b.html)
- AAL2 (§2.2.3) : délai global de ré-authentification « SHOULD be no more than 24 hours », inactivité « SHOULD be no more than 1 hour ».
- AAL3 (§2.3.3) : global « SHALL be no more than 12 hours », inactivité « SHOULD be no more than 15 minutes ».
- AAL2 (§2.2.2) : le vérificateur doit offrir au moins une option résistante au phishing ; AAL3 (§2.3.2) : résistance au phishing obligatoire (§3.2.5).
- Je n'ai pas trouvé dans le texte lu de règle propre aux administrateurs ; l'exigence la plus proche vise le personnel des agences fédérales (§2.2.2).

**Bris de glace (break-glass)** : l'OWASP Logging Cheat Sheet range dans les événements à journaliser « Use of default or shared accounts or a "break-glass" account » — [OWASP Logging Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html).

**OWASP Top 10** : A01:2025 Broken Access Control reste n°1 — [Introduction 2025](https://owasp.org/Top10/2025/0x00_2025-Introduction/).

### Inferences
- Rôles proposés, cohérents avec AC-5/AC-6 et ASVS 8.1.1/8.2.x :
  - `PLATFORM_ADMIN` : comptes, rôles, feature flags, paramètres ; ne peut pas effacer ni modifier le journal d'audit.
  - `GAME_MASTER` (animateur) : sessions de jeu, ouverture/fermeture des marchés, classement ; aucune donnée d'identité au-delà du pseudo.
  - `SUPPORT` : lecture masquée et réinitialisations déclenchées (6.4.6).
  - `AUDITOR` : lecture seule du journal d'audit et de la supervision (AU-9(6), voir section 2) ; aucun droit d'écriture, ce qui matérialise la séparation « administrer / auditer » d'AC-5.
- Ré-authentification ciblée (step-up, 7.5.1/7.5.3) pour : changement de rôle, ajustement manuel d'un solde virtuel, rejeu de rapprochement ou correction côté banque, désactivation d'un module (feature flag), export de données personnelles, suppression de compte. Le jeton step-up doit être court (quelques minutes) et lié à l'action.
- Double contrôle (« quatre yeux ») : AU-9(5) l'impose seulement pour l'audit ; l'étendre aux écritures monétaires correctives et aux suppressions est une extrapolation raisonnable d'AC-5 et d'ASVS 4.0.3 4.3.3. Modèle : un admin A crée une *demande* (motif obligatoire), un admin B ≠ A l'approuve, expiration au bout de N heures, et les deux identités sont journalisées.
- Premier administrateur (bootstrap) : ne rien coder en dur (6.3.2). Désigner l'e-mail du premier admin dans la configuration (variable d'environnement, par exemple `PIF_BOOTSTRAP_ADMIN_EMAIL`). Au démarrage, *si aucun admin n'existe*, créer le compte sans mot de passe et émettre un jeton d'activation aléatoire, à usage unique et à courte durée (6.4.1), remis hors bande (console du serveur ou fichier lisible du seul opérateur). L'enrôlement MFA est obligatoire à la première connexion, et la création est journalisée. Le mécanisme se désactive dès qu'un admin existe, pour que relancer l'application n'ouvre pas une porte dérobée.
- Bris de glace : un compte d'urgence désactivé par défaut. Son activation est journalisée et alerte tous les admins ; sa durée de validité est limitée et son mot de passe doit être changé après usage. Ces modalités relèvent de la bonne pratique et ne sont pas tirées d'un texte lu (voir Gaps).
- La MFA admin « configurable » est un point faible à expliquer au jury : ASVS 5.0 6.3.3 (L2) l'exige pour tous, et ASVS 4.0.3 4.3.1 l'exigeait dès L1 pour les admins. Recommandation : MFA admin non désactivable en production (seulement en profil dev/test).

### Gaps
- Aucune source primaire lue ne détaille une procédure de compte « bris de glace » (durée, rotation). NIST 800-53 AC-2 ou AC-14 n'ont pas été consultés.
- Le chapitre ASVS « For Users of 4.0 » (table de correspondance exacte) n'a pas été lu. Les correspondances ci-dessus sont établies d'après les titres des chapitres.
- NIST 800-63B n'a été lu que sur ses 100 000 premiers caractères.

---

## 2. Audit et journalisation des actions admin

### Takeaway
Chaque action admin, consultations de données personnelles comprises, doit produire un enregistrement contenant l'auteur identifié individuellement, l'horodatage (UTC), la nature de l'opération et la référence des données concernées, sans recopier les données elles-mêmes (CNIL 2021-122 §6 ; ASVS 5.0 16.2.1). L'enregistrement doit être protégé en intégrité (horodaté et signé dès sa création, selon la CNIL §12), séparé du système principal, analysé activement avec alertes, et conservé 6 mois à 1 an par défaut (CNIL §8). La loi tunisienne 2004-63 (art. 19) impose elle aussi de pouvoir vérifier a posteriori qui a eu accès au système et qui y a introduit quoi, et quand.

### Cited Findings
**CNIL, délibération n° 2021-122 du 14 octobre 2021 (recommandation journalisation)** — [PDF CNIL](https://www.cnil.fr/sites/cnil/files/atoms/files/recommandation_-_journalisation.pdf) ; [Légifrance JORFTEXT000044272396](https://www.legifrance.gouv.fr/jorf/id/JORFTEXT000044272396)
- §2 : vise la journalisation **applicative** (et non périmétrique) ; elle assure la « traçabilité des accès et des actions des différents utilisateurs habilités ».
- §4 : la journalisation participe à l'obligation de sécurité des art. 5 et 32 RGPD.
- §5 : les journaux contiennent aussi des données sur les utilisateurs habilités (les admins), d'où un risque de surveillance de ces derniers ; la collecte doit être proportionnée.
- §6 : journaliser « création, consultation, modification et suppression », avec « l'auteur individuellement identifié, l'horodatage, la nature de l'opération réalisée ainsi que la référence des données concernées » ; éviter de dupliquer dans les journaux les données traitées.
- §7 : stockage **ségrégé** du système principal, par exemple accessible uniquement en écriture par l'application, « sans possibilité d'écrasement » ; accès aux journaux sur autorisations spécifiques de stricte nécessité.
- §8 : conservation « entre six mois et un an ».
- §9 : sécurisation « active », c'est-à-dire analyse en temps réel ou à court terme, avec un processus formalisé de génération et de traitement d'alertes.
- §11 : toute réutilisation à d'autres fins est un détournement de finalité ; mesures possibles : charte d'usage, alerte spécifique en cas d'accès **en modification** aux journaux par un compte habilité.
- §12 : minimiser les données personnelles dans les journaux ; garantir confidentialité, disponibilité et intégrité ; « horodater et signer les journaux dès leur création ».
- §13 : informer les utilisateurs habilités du dispositif, des données collectées et de la durée, par exemple par une mention à l'authentification.
- §16-19 : plus d'un an possible pour le contrôle interne si le risque est démontré ; au plus trois ans « dans les cas les plus courants ».
- §22 : si les données principales ont une durée de conservation inférieure à six mois, ne mettre dans les journaux que des identifiants pseudonymes, ou purger.

**CNIL, Guide de la sécurité des données personnelles, édition 2024, fiche « Tracer les opérations »** — [cnil.fr](https://www.cnil.fr/fr/securite-tracer-les-acces-et-gerer-les-incidents)
- Journaliser aussi les « interventions techniques (y compris par les administrateurs) ». Conserver sur une « période glissante comprise entre six mois et un an ». Tracer « la création, consultation, partage, modification et suppression ». Informer les utilisateurs, protéger les équipements de journalisation, s'assurer du bon fonctionnement de la journalisation, analyser activement les traces.
- À ne pas faire : dupliquer de manière excessive des données personnelles dans les journaux (par exemple mots de passe ou leur empreinte), utiliser les journaux à d'autres fins, conserver sans limite de durée.
- Dans l'édition 2024, l'ancienne fiche 4 a été scindée en fiche n°16 (Tracer les opérations) et fiche n°19 (Gérer les incidents et les violations). L'édition ajoute une « charte pour les administrateurs » — [suivi des modifications CNIL](https://cnil.fr/fr/modifications-guide-de-la-securite-des-donnees-personnelles) ; [page du guide](https://www.cnil.fr/fr/principes-cles/guide-de-la-securite-des-donnees-personnelles).

**ASVS 5.0 V16** — [source](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x25-V16-Security-Logging-and-Error-Handling.md)
- 16.1.1 (L2) inventaire de la journalisation par couche : événements, formats, stockage, usage, contrôle d'accès, rétention.
- 16.2.1 (L2) métadonnées par entrée : quand, d'où, qui, quoi ; 16.2.2 horloges synchronisées, UTC ou décalage explicite ; 16.2.4 format commun exploitable ; 16.2.5 règles selon le niveau de protection : certaines données jamais journalisées, d'autres masquées ou hachées.
- 16.3.1 toutes les tentatives d'authentification (succès et échecs, avec le type de facteur) ; 16.3.2 échecs d'autorisation ; en L3, **toutes** les décisions d'autorisation et les accès aux données sensibles, sans journaliser la donnée elle-même ; 16.3.3 tentatives de contournement (logique métier, anti-automatisation) ; 16.3.4 erreurs inattendues et défaillances des contrôles de sécurité.
- 16.4.1 encodage contre l'injection dans les journaux ; 16.4.2 protection contre l'accès non autorisé et **contre la modification** ; 16.4.3 transmission sécurisée vers un système logiquement séparé pour analyse et alerte.
- 16.5.2/16.5.3 dégradation maîtrisée si une ressource externe tombe (disjoncteur), sans jamais « fail open » (par exemple traiter une transaction malgré une erreur de validation).

**OWASP Logging Cheat Sheet** — [source](https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html)
- Journaliser l'administration des utilisateurs (ajouts, suppressions, changements de privilèges), l'usage des privilèges d'administration, l'usage des comptes partagés ou « break-glass », l'accès aux données sensibles, les échecs d'autorisation et les authentifications (succès et échecs).
- Chaque événement doit enregistrer « when, where, who and what » ; distinguer l'heure de l'événement de l'heure de journalisation.
- Exclure les mots de passe, jetons d'accès, clés et chaînes de connexion ; masquer ou hacher les identifiants de session ; masquer les données personnelles sensibles.
- Mécanismes de détection d'altération, passage en lecture seule dès que possible, journalisation et surveillance des **accès aux journaux eux-mêmes**, revue périodique des droits de lecture.
- Attaques à prévoir : injection, saturation du disque, usurpation d'identité dans les journaux.

**NIST SP 800-53 Rev.5, famille AU** — [csf.tools AU-9](https://csf.tools/reference/nist-sp-800-53/r5/au/au-9/)
- AU-9 : protéger l'information et les outils d'audit contre l'accès, la modification et la suppression non autorisés, et alerter en cas de détection.
- AU-9(2) stockage sur un système séparé ; AU-9(3) protection cryptographique de l'intégrité ; AU-9(4) gestion de la journalisation réservée à un sous-ensemble d'utilisateurs privilégiés ; AU-9(5) double autorisation pour déplacer ou supprimer ; AU-9(6) accès en lecture seule pour un sous-ensemble défini.
- AC-6(9) journaliser l'exécution des fonctions privilégiées — [csf.tools AC-6](https://csf.tools/reference/nist-sp-800-53/r5/ac/ac-6/).

**OWASP Top 10:2025 A09 Security Logging & Alerting Failures** : le renommage met l'accent sur l'alerte qui déclenche une action. La page note aussi que journaux et alertes peuvent faire fuiter des données (lien avec A01) ou contenir des données qui ne devraient pas y être (PII) — [OWASP](https://owasp.org/Top10/2025/A09_2025-Security_Logging_and_Alerting_Failures/).

**Loi organique tunisienne n° 2004-63, art. 19** : les précautions doivent « garantir que puissent être vérifiés à posteriori l'identité des personnes ayant eu accès au système d'information, les données qui ont été introduites dans le système, le moment de cette introduction ainsi que la personne qui l'a effectuée » — [texte, INS](https://www.ins.tn/sites/default/files/2020-04/Loi%2063-2004%20Fr.pdf). La violation des art. 18 et 19 est punie de trois mois d'emprisonnement et de 1 000 dinars d'amende (art. 94).

**RGPD** — [EUR-Lex, règlement (UE) 2016/679](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32016R0679)
- Art. 5(1)(f) intégrité et confidentialité ; art. 5(2) responsabilité (« accountability »), c'est-à-dire être en mesure de démontrer la conformité ; art. 25 protection des données dès la conception et par défaut ; art. 32 sécurité adaptée au risque (confidentialité, intégrité, disponibilité, résilience, procédure de tests réguliers) ; art. 32(4) les personnes agissant sous l'autorité du responsable ne traitent les données que sur instruction. Le lien entre journalisation et art. 5/32 est posé par la CNIL elle-même (délibération 2021-122 §4).

### Inferences
- Schéma minimal d'une entrée `admin_audit_event`, synthèse de CNIL §6, ASVS 16.2.1 et OWASP when/where/who/what : `id`, `occurred_at` (UTC), `recorded_at`, `actor_id` (jamais un compte partagé), `actor_role`, `auth_context` (MFA, step-up oui/non), `source_ip` et `user_agent`, `request_id` (corrélation), `action` (verbe normalisé, par exemple `USER_ROLE_CHANGE`, `PII_VIEW`, `FLAG_TOGGLE`, `BALANCE_ADJUST`), `target_type` et `target_id` (référence, pas la donnée), `before` / `after` (champs modifiés seulement, valeurs personnelles masquées), `reason` (texte obligatoire pour les actions sensibles), `approver_id` (quatre yeux), `outcome` (succès, refus, erreur), `prev_hash` et `hash`.
- Preuve d'intégrité : réutiliser le chaînage par hash déjà en place pour le grand livre bancaire, en y ajoutant une signature HMAC ou Ed25519 par entrée (CNIL §12 : « signer dès la création » ; AU-9(3)). Côté PostgreSQL : rôle applicatif limité à `INSERT` sur la table d'audit, `REVOKE UPDATE, DELETE`, et un trigger qui rejette toute modification (CNIL §7 « sans possibilité d'écrasement » ; ASVS 16.4.2). Une vérification périodique de la chaîne, affichée dans le tableau de bord, devient une démonstration forte devant le jury.
- Journaliser les **lectures** de données personnelles par les admins (CNIL §6 « consultation » ; ASVS 16.3.2 L3) : une entrée `PII_VIEW` à chaque démasquage d'un e-mail, ouverture de fiche utilisateur ou export.
- Rétention : 12 mois glissants pour le journal d'audit (borne haute CNIL §8) avec purge automatique planifiée, elle-même journalisée. Comme les données de jeu sont éphémères, préférer des identifiants pseudonymes (CNIL §22).
- Rôle `AUDITOR` en lecture seule du journal (AU-9(6)), aucun rôle ne pouvant le modifier (AU-9(4)) ; toute consultation du journal est elle-même journalisée (OWASP Cheat Sheet).
- Bannière à la connexion admin : « Vos actions sont journalisées, conservées 12 mois, à des fins de sécurité » (CNIL §13).

### Gaps
- La CNIL ne fixe pas de liste de champs « avant/après » ni de « motif » : ces deux champs sont des bonnes pratiques et non une exigence textuelle (la CNIL demande l'auteur, l'horodatage, la nature de l'opération et la référence des données).
- Les AU-2, AU-3, AU-6, AU-10 et AU-11 de NIST 800-53 n'ont pas été lus directement ; seuls AU-9, AC-5 et AC-6 ont été vérifiés.
- Le texte de la fiche CNIL « Gérer les habilitations » (2024) et la « charte administrateurs » n'ont pas été ouverts.

---

## 3. Accès des administrateurs aux données personnelles (minimisation, finalité, traçabilité, droits) : RGPD et loi tunisienne

### Takeaway
L'écran admin doit, par défaut, n'afficher que le strict nécessaire (pseudonyme, e-mail masqué, jamais d'empreinte de mot de passe ni de secret MFA). Tout démasquage ou export doit être justifié, limité au rôle et journalisé. Les droits des personnes (accès, rectification, effacement, opposition) doivent être outillés. Pour un jury français, le trio attendu est : minimisation et protection par défaut (art. 5(1)(c) et 25 RGPD), sécurité et traçabilité (art. 32 RGPD et CNIL 2021-122), démontrabilité (art. 5(2)). Côté tunisien, la loi 2004-63 impose en plus une déclaration préalable à l'INPDP (art. 7), un consentement exprès et écrit (art. 27), un délai d'un mois pour délivrer une copie (art. 38/40) et une demande de rectification possible par voie électronique (art. 37).

### Cited Findings
**RGPD** — [EUR-Lex](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32016R0679)
- Art. 5(1)(b) limitation des finalités, 5(1)(c) minimisation, 5(1)(e) limitation de la conservation, 5(1)(f) intégrité et confidentialité ; art. 25(2) par défaut, seules les données nécessaires à chaque finalité sont traitées, y compris l'« accessibilité » : les données ne doivent pas être rendues accessibles à un nombre indéterminé de personnes sans intervention humaine.
- Art. 15 (accès), 16 (rectification), 17 (effacement), 21 (opposition), 33 (notification de violation à l'autorité sous 72 h).
- La CNIL relie la journalisation à l'art. 15 : les journaux permettent de documenter les « destinataires » des données (délibération 2021-122 §4).

**Loi organique tunisienne n° 2004-63 du 27 juillet 2004** — [texte français, INS](https://www.ins.tn/sites/default/files/2020-04/Loi%2063-2004%20Fr.pdf) ; copie alternative : [legislation-securite.tn](https://legislation-securite.tn/wp-content/uploads/sites/5/2023/11/Loi-n°-2004-63-du-27-Juillet-2004-Fr.pdf)
- Art. 7 : tout traitement est soumis à une **déclaration préalable** à l'INPDP ; la non-opposition sous un mois vaut acceptation.
- Art. 10-11 : finalités licites, déterminées et explicites ; traitement « dans la limite nécessaire » aux finalités ; art. 12 : pas de réutilisation pour d'autres finalités, sauf exceptions.
- Art. 18 : prendre « toutes les précautions nécessaires pour assurer la sécurité » et empêcher modification, altération ou consultation non autorisées.
- Art. 19 : contrôle d'accès physique et logique, empêcher l'usage du système par des personnes non autorisées, **traçabilité a posteriori** (qui a accédé, qui a introduit quoi, quand), protection en transit, sauvegardes sécurisées.
- Art. 22 : le responsable du traitement **et ses agents** doivent être de nationalité tunisienne, résider en Tunisie et ne pas avoir d'antécédents judiciaires.
- Art. 23 : obligation de confidentialité des agents, y compris après la fin de leurs fonctions.
- Art. 27 : consentement « exprès et écrit », rétractable à tout moment ; art. 28 : pour un enfant, consentement du tuteur et autorisation du juge de la famille.
- Art. 31 : information préalable des personnes (nature des données, finalités, droits d'accès et d'opposition, durée de conservation, description sommaire des mesures de sécurité, pays de transfert).
- Art. 32 : droit d'accès, avec corriger, compléter, effacer et obtenir une copie ; art. 33 : on ne peut y renoncer à l'avance ; art. 37 : permettre l'envoi **électronique** des demandes de rectification et d'effacement ; art. 38 et 40 : copie délivrée sous un mois, recours à l'INPDP en cas de refus.
- Art. 42 : droit d'opposition, qui « suspend immédiatement le traitement ».
- Art. 45 : destruction des données à l'expiration de la durée de conservation, la loi prévoyant un procès-verbal d'huissier en présence d'un expert de l'Instance.
- Art. 47 : communication à des tiers interdite sans consentement exprès ; art. 51-52 : transfert à l'étranger soumis à un niveau de protection adéquat et **à l'autorisation de l'INPDP dans tous les cas** ; art. 86 : violer l'art. 50 (transfert portant atteinte à la sécurité publique ou aux intérêts vitaux) est puni de deux à cinq ans d'emprisonnement.
- Art. 76 : missions de l'INPDP (autorisations, déclarations, contrôle, règles de conduite).

**ASVS 5.0** : 8.2.3 (L2) autorisation au niveau champ ; 16.2.5 données jamais journalisées ou masquées ; 16.3.2 (L3) journaliser l'accès aux données sensibles sans la donnée — [V8](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x17-V8-Authorization.md), [V16](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x25-V16-Security-Logging-and-Error-Handling.md).

**CNIL fiche « Tracer les opérations »** : ne pas conserver dans les journaux des mots de passe ni leurs empreintes — [cnil.fr](https://www.cnil.fr/fr/securite-tracer-les-acces-et-gerer-les-incidents).

### Inferences
- Écran utilisateurs admin : afficher le pseudonyme, l'e-mail masqué (`a***@d***.tn`), le pays, le statut, la date de création, la dernière connexion et l'état MFA (oui/non). Ne jamais renvoyer `password_hash`, secret TOTP, codes de récupération ou jetons, ni dans l'interface ni dans le JSON de l'API : projection DTO dédiée côté Spring, et non masquage côté Angular (ASVS 8.2.3 et 8.3.1).
- Bouton « Révéler » réservé à `SUPPORT` et `PLATFORM_ADMIN`, avec motif obligatoire et entrée `PII_VIEW` dans le journal. `GAME_MASTER` et `AUDITOR` ne voient jamais l'e-mail en clair.
- Performances des joueurs (tableau en lecture choisi par l'utilisateur) : afficher par pseudonyme et non par nom réel, ce qui répond à la minimisation (art. 5(1)(c)) ; les exports agrégés passent par le même journal.
- Droits des personnes : un écran admin « demandes RGPD / loi 2004-63 » avec file d'attente, échéance d'un mois (art. 12(3) RGPD, art. 38/40 loi tunisienne), export JSON des données d'un joueur, anonymisation plutôt que suppression lorsque le grand livre append-only doit rester cohérent (pseudonymiser l'identité, conserver les écritures).
- Point probable de questionnement du jury : la conciliation entre un grand livre immuable et le droit à l'effacement. Réponse : le grand livre ne contient qu'un identifiant pseudonyme ; l'effacement porte sur la table d'identité (lien rompu), ce qui suit la logique de pseudonymisation de la CNIL §22.
- Côté tunisien, pour un projet étudiant hébergé en France avec des utilisateurs en Tunisie, mentionner dans le rapport la déclaration préalable à l'INPDP (art. 7) et la question du transfert hors de Tunisie (art. 51-52) comme points de conformité à traiter en cas de mise en production réelle. L'art. 22 (agents de nationalité tunisienne) mérite au minimum d'être signalé.

### Gaps
- La loi 2004-63 n'a peut-être pas été lue dans sa version la plus récente. Aucune réforme en vigueur n'a été vérifiée (un projet de nouvelle loi a été évoqué publiquement ces dernières années, sans confirmation ici). Le site inpdp.nat.tn n'a pas été consulté directement.
- Le décret d'application tunisien (procédure de déclaration, n° 2007-3004 selon mes connaissances, non vérifié) n'a pas été lu.
- Le texte exact de l'art. 25(2) RGPD est résumé ici, pas cité verbatim depuis EUR-Lex.

---

## 4. Supervision technique et tableau de bord de santé (golden signals, alertes, journal des tâches de fond)

### Takeaway
La référence est le livre SRE de Google : surveiller les **quatre signaux d'or** (latence, trafic, erreurs, saturation), alerter sur les **symptômes** plutôt que sur les causes, et ne déclencher que des alertes actionnables. Pour un simulateur dont l'essentiel tourne en arrière-plan (imports de cotations, horloge de jeu, rapprochement bancaire), il faut y ajouter un **journal des exécutions de tâches** (début, fin, statut, durée, lignes traitées, erreur) et des indicateurs de fraîcheur des données. La CNIL demande aussi de « s'assurer du bon fonctionnement du système de journalisation ».

### Cited Findings
- Signaux d'or — [Google SRE Book, « Monitoring Distributed Systems »](https://sre.google/sre-book/monitoring-distributed-systems/) :
  - Latency : « The time it takes to service a request ».
  - Traffic : « A measure of how much demand is being placed on your system ».
  - Errors : « The rate of requests that fail ».
  - Saturation : « How "full" your service is ».
- Même source : la supervision répond à deux questions, « what's broken, and why? » ; mettre davantage d'effort sur les symptômes que sur les causes ; « Every page should be actionable » ; distinction *black-box* (comportement visible par l'utilisateur) et *white-box* (métriques internes).
- ASVS 5.0 16.3.4 : journaliser les erreurs inattendues et les défaillances des contrôles de sécurité ; 16.4.3 : envoyer les journaux vers un système séparé pour analyse, alerte et escalade ; 16.5.2 : rester sûr quand une ressource externe tombe (disjoncteur, dégradation maîtrisée) — [V16](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x25-V16-Security-Logging-and-Error-Handling.md).
- CNIL : « S'assurer du bon fonctionnement du système de journalisation » et « Analyser de manière active, en temps réel ou à court terme, les traces collectées » — [fiche Tracer les opérations](https://www.cnil.fr/fr/securite-tracer-les-acces-et-gerer-les-incidents) ; délibération 2021-122 §9 : processus formalisé d'alertes — [PDF](https://www.cnil.fr/sites/cnil/files/atoms/files/recommandation_-_journalisation.pdf).
- OWASP Top 10:2025 A09 met l'accent sur l'**alerte** qui déclenche une action — [OWASP](https://owasp.org/Top10/2025/A09_2025-Security_Logging_and_Alerting_Failures/).
- NIST AU-9 : alerter le personnel désigné en cas d'accès, de modification ou de suppression non autorisés des informations d'audit — [csf.tools AU-9](https://csf.tools/reference/nist-sp-800-53/r5/au/au-9/).

### Inferences
- Tableau de bord « Santé » en quatre tuiles (signaux d'or, par API) :
  - latence p50/p95 des endpoints d'ordres ;
  - requêtes par minute ;
  - taux de 5xx et de 4xx d'autorisation (ces derniers sont aussi un signal de sécurité, ASVS 16.3.2) ;
  - saturation : pool de connexions PostgreSQL (HikariCP), threads, file d'ordres en attente.
- Spring Boot Actuator (`/actuator/health`, `/actuator/metrics`, Micrometer) fournit ces métriques nativement. Cela relève de ma connaissance du framework : non vérifié dans cette recherche.
- Statut des dépendances : base de données, banque externe (dernier avis HMAC reçu et validé, latence), source de cotations. Feux vert, orange ou rouge, avec la raison affichée.
- Journal des tâches de fond (`job_run`) : `job_name`, `trigger` (planifié, manuel avec admin_id, rejeu), `started_at`, `finished_at`, `duration_ms`, `status` (RUNNING, SUCCESS, PARTIAL, FAILED, SKIPPED), `rows_read`, `rows_written`, `rows_rejected`, `error_class` et `error_message` (sans données personnelles), `correlation_id`. Une tâche lancée manuellement par un admin écrit aussi une entrée dans le journal d'audit, liée par `correlation_id`.
- Fraîcheur : pour chaque marché (TN, FR, US), « dernière cotation importée il y a X min » avec un seuil d'alerte, et « dernier rapprochement bancaire : OK / N écarts ». Un écart de rapprochement ou une rupture de la chaîne de hash est un symptôme critique qui justifie une alerte (bannière rouge et notification), conformément au principe SRE « actionnable ».
- Visibilité des actions de fond : progression (n/N) pour les tâches longues, historique filtrable, bouton « relancer » (step-up et journalisation), et notifications dans l'interface pour les échecs. Les feux d'état des feature flags (module ouvert ou fermé, par qui, quand, pourquoi) relèvent aussi de cet écran.
- Avec des alertes uniquement sur symptômes (le joueur ne peut pas passer d'ordre, les cotations ont plus de 15 min de retard, le rapprochement est en écart, l'audit est cassé), le tableau reste lisible pour un jury.

### Gaps
- Aucune source primaire lue ne décrit spécifiquement un « journal des tâches de fond » ; la structure proposée est une synthèse d'ingénierie (Spring Batch fournit un modèle comparable, `BATCH_JOB_EXECUTION`, non vérifié ici).
- Les seuils (15 min de fraîcheur, p95) sont indicatifs et ne viennent d'aucune source.
- Le chapitre SRE « Practical Alerting » et la partie SLO n'ont pas été consultés.

---

## 5. Limitation de débit et contrôles anti-abus à la main de l'admin (verrouillages, suspension, révocation de session)

### Takeaway
L'admin doit pouvoir voir et lever les verrouillages, suspendre un compte (ce qui **termine toutes ses sessions**, ASVS 5.0 7.4.2), révoquer les sessions d'un utilisateur ou de tous (7.4.5) et lancer une réinitialisation sans choisir le mot de passe (6.4.6). Les seuils anti-force brute doivent être documentés (6.1.1) sans permettre de verrouillages malveillants. NIST 800-63B plafonne à 100 échecs consécutifs par authentificateur.

### Cited Findings
- ASVS 5.0 6.1.1 (L1) : documenter la limitation de débit, l'anti-automatisation et les réponses adaptatives contre le credential stuffing et la force brute, **sans permettre de verrouillage malveillant** ; 6.3.1 (L1) : les appliquer — [V6](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x15-V6-Authentication.md).
- ASVS 5.0 6.6.3 : rate limiting des codes hors bande ; 6.6.4 (L3) : limiter les notifications push (« push bombing ») — [V6](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x15-V6-Authentication.md).
- NIST SP 800-63B rév. 4 §3.2.2 : limiter les échecs consécutifs sur un authentificateur « to no more than 100 », les agences pouvant fixer plus bas — [NIST](https://pages.nist.gov/800-63-4/sp800-63b.html).
- ASVS 5.0 V7 — [source](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x16-V7-Session-Management.md) :
  - 7.1.1 (L2) documenter le délai d'inactivité et la durée absolue (et tout écart avec NIST 800-63B) ; 7.1.2 nombre de sessions concurrentes autorisées ;
  - 7.3.1 et 7.3.2 (L2) appliquer ces délais ;
  - 7.4.1 (L1) les jetons autoportants (JWT) exigent un mécanisme de révocation : liste de refus, date de coupure par utilisateur ou rotation de clé ;
  - **7.4.2 (L1) terminer toutes les sessions actives quand un compte est désactivé ou supprimé** ;
  - 7.4.3 (L2) proposer de terminer les autres sessions après changement de facteur ;
  - **7.4.5 (L2) les administrateurs peuvent terminer les sessions d'un utilisateur ou de tous les utilisateurs** ;
  - 7.5.2 l'utilisateur voit et termine ses sessions.
- ASVS 5.0 8.3.2 (L3) : un changement de droits prend effet immédiatement — [V8](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x17-V8-Authorization.md).
- ASVS 5.0 16.3.1 et 16.3.3 : journaliser les tentatives d'authentification et les tentatives de contournement de l'anti-automatisation — [V16](https://github.com/OWASP/ASVS/blob/master/5.0/en/0x25-V16-Security-Logging-and-Error-Handling.md).
- Durées de session de référence : AAL2 au plus 24 h au total et 1 h d'inactivité ; AAL3 au plus 12 h et 15 min — [NIST 800-63B §2.2.3 / §2.3.3](https://pages.nist.gov/800-63-4/sp800-63b.html).

### Inferences
- Écran « Comptes et sessions » :
  - statut (actif, verrouillé temporairement jusqu'à telle heure, suspendu, supprimé ou anonymisé) ;
  - compteur d'échecs ;
  - sessions actives (appareil, IP tronquée, dernière activité) ;
  - actions : déverrouiller, suspendre (motif obligatoire, révocation immédiate), révoquer les sessions, forcer le ré-enrôlement MFA, lancer une réinitialisation (lien envoyé à l'utilisateur, l'admin ne voit jamais le mot de passe).
  
  Chaque action passe par une ré-authentification de l'admin et produit une entrée d'audit.
- Avec des JWT : maintenir `tokens_valid_after` par utilisateur (date de coupure) ou une liste de refus pour rendre effectifs 7.4.1, 7.4.2 et 7.4.5. La suspension met à jour cette date, ce qui invalide immédiatement tous les jetons.
- Verrouillage progressif (backoff) plutôt que blocage définitif, pour éviter qu'un attaquant verrouille la victime (6.1.1). Limitation par IP et par compte sur `/login`, `/mfa`, `/reset`, avec un seuil admin plus strict.
- Sessions admin : inactivité de 15 min et durée absolue de 8 à 12 h (alignement AAL3), contre 1 h et 24 h pour les joueurs (alignement AAL2), choix documenté (7.1.1).
- Anti-abus propre au jeu (au-delà des référentiels) : plafonds d'ordres par minute, détection de multi-comptes, gel d'un portefeuille virtuel par le `GAME_MASTER` avec motif. Ces points sont des inférences, pas des exigences sourcées.

### Gaps
- NIST 800-53 AC-7 (*Unsuccessful Logon Attempts*), AC-2(3) (désactivation des comptes) et AC-12 (terminaison de session) n'ont pas été lus directement.
- L'OWASP Session Management Cheat Sheet et l'Authorization Cheat Sheet n'ont pas été consultés faute de budget. La MFA Cheat Sheet non plus.
