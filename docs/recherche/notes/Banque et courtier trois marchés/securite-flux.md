# Sécurité et intégrité des flux d'argent courtier ↔ banque (composant « banque externe consultée et informée »)

Contexte : simulateur pédagogique de trading (Spring Boot 4 / Java 25 + PostgreSQL 17). Aujourd'hui le cash est un journal `cash_entries` tenu par la plateforme elle-même. Objectif : une « banque » distincte, que le courtier **consulte** (solde, relevé) et **informe** (instructions, notifications). Le jury de PFE posera des questions sur la sécurité des données utilisateurs et des flux de transactions.

Remarque de méthode : les citations entre guillemets sont des extraits exacts de moins de 15 mots, tirés des pages consultées. Les points marqués « (connaissance, non revérifié) » viennent de ma connaissance générale. Je n'ai pas pu les revérifier en ligne pendant cette recherche. Ils sont repris dans les Gaps.

---

## 1. Messagerie interbancaire et courtier-banque réelle : SWIFT CSP, ISO 20022, DSP2 (STET / Berlin Group), vérification des fonds

### Takeaway
En pratique, un courtier ne « demande » pas à la banque à chaque ordre si le client a de l'argent. Il tient son propre sous-registre (ledger) des avoirs clients, contrôle les ordres sur ce registre, puis le **rapproche** des relevés bancaires (camt.053 en fin de journée, camt.054 pour les notifications de débit et crédit). Les canaux sont authentifiés et signés : SWIFT CSP, et en DSP2 des signatures HTTP avec un certificat QSealC. Pour le simulateur, on reproduit cette séparation. La banque est un module avec sa propre base ou son propre schéma et sa propre API signée. Le courtier la consulte (solde, relevé) et l'informe (instruction de virement, avis d'exécution).

### Cited Findings
**SWIFT Customer Security Programme (CSP / CSCF)**
- La CSCF v2026 compte 26 contrôles obligatoires et 6 contrôles consultatifs, soit 32 au total. Deloitte et Elevate Consult donnent ce chiffre. La page swift.com récupérée ne donne pas le décompte. — [Deloitte](https://www.deloitte.com/ca/en/Industries/consumer/perspectives/swift-csp-compliance.html) ; [Elevate Consult](https://elevateconsult.com/insights/swift-csp-2026/) ; [usd.de, changements v2026](https://www.usd.de/en/swift-cscfv2026-assessment-changes/)
- Les contrôles qui s'appliquent dépendent du type d'architecture. Les 26 sont le total du cadre, pas ce que chaque institution doit attester. — [Ampcus FAQ](https://www.ampcuscyber.com/faq/swift-cscf/) ; [BDO v2026](https://www.bdo.be/en-gb/insights/articles/2026/swift-customer-security-programme-v2026)

**ISO 20022 (messages)**
- camt.054 est la « Bank to Customer Debit/Credit Notification ». Le teneur de compte l'envoie au titulaire du compte. Son usage est optionnel et convenu de façon bilatérale. La version citée est camt.054.001.08. — [SIX, IG Cash Management v2.0.2](https://www.six-group.com/dam/download/banking-services/standardization/sps/ig-cash-management-v2.0.2-en.pdf) ; [Standard Chartered camt.054](https://www.sc.com/en/uploads/sites/66/content/docs/Standard-Chartered-ISO-20022-message-formatting-guideline-for-camt.054.pdf) ; [J.P. Morgan camt.054](https://www.jpmorgan.com/content/dam/jpmorgan/documents/payments/iso-camt-054-client-formatting-guide.pdf)
- camt.053 est le relevé de fin de journée, équivalent ISO 20022 des MT940 et MT950. — [SIX IG Cash Management](https://www.six-group.com/dam/download/banking-services/standardization/sps/ig-cash-management-v2.0.2-en.pdf)
- sese.023 (instruction de règlement-livraison de titres) migre de 001.11 vers 001.12 dans T2S pour rester compatible avec ISO 20022 MR 2025. — [BCE, T2S CR-0841](https://www.ecb.europa.eu/paym/target/t2s/governance/pdf/crg/ecb.targetseccrg241128_T2S-0841-SYS.en.pdf)
- Le catalogue officiel des définitions de messages est publié sur iso20022.org. — [ISO 20022 Message Definitions](https://www.iso20022.org/iso-20022-message-definitions)

**DSP2 / open banking : consultation de compte (AIS)**
- L'API DSP2 STET (standard français) en est à la version 1.6.3, publiée en octobre 2022. Le modèle fonctionnel v1.6.3.2 date du 2023-10-10. La partie « framework » contient une section « Http-Signature Mechanism ». — [STET PSD2](https://stet.eu/en/psd2) ; [STET v1.6.3.1 Part 1 Framework](https://www.stet.eu/assets/files/PSD2/1-6-3/api-dsp2-stet-v1.6.3.1-part-1-framework.pdf) ; [STET v1.6.3.2 Part 2](https://www.stet.eu/assets/files/api-dsp2-stet-v1.6.3.2-part-2-functional-model.pdf)
- Endpoints AISP typiques dans une banque française : `GET /accounts/balances` et `GET /accounts/transactions`. Le consentement est donné par IBAN. — [Groupe BPCE API store, AIS](https://apistore.groupebpce.com/api/account-information-services)
- Chaque requête d'un TPP doit être signée « using http-signature mechanism ». La clé utilisée est un certificat eIDAS QSealC (RSA-SHA256), avec un digest du corps (et un digest de la chaîne vide si le corps est vide). — [Qonto, QSealC](https://docs.qonto.com/get-started/business-api/authentication/qsealc) ; exemple de `Signature: keyId=... algorithm="rsa-sha256"` dans [STET v1.6.3.1 Part 3](https://www.stet.eu/assets/files/PSD2/1-6-3/api-dsp2-stet-v1.6.3.1-part-3-interaction-examples.pdf)
- Authentification forte (SCA) : le Règlement délégué (UE) 2022/2360 du 3 août 2022 modifie les RTS 2018/389. Le renouvellement de la SCA passe de 90 à 180 jours, que l'accès se fasse via un AISP ou directement par le client. Un nouvel article 10a interdit à la banque d'imposer la SCA lors d'un accès via AISP, sous conditions. L'exemption se limite au solde et aux opérations récentes. Ces règles s'appliquent depuis le 25 juillet 2023. — [EUR-Lex 2022/2360](https://eur-lex.europa.eu/eli/reg/2022/2360) ; [EBA Q&A 2023_6820](https://www.eba.europa.eu/single-rule-book-qa/qna/view/publicId/2023_6820) ; [HNB](https://hnb.hr/en/-/commission-delegated-regulation-eu-2022/2360-of-3-august-2022-amending-the-regulatory-technical-standards-laid-down-in-delegated-regulation-eu-2018/389-as-regards-the-90-day-exemption-for-account-access) ; [UniCredit dev notice](https://developer.unicredit.eu/newsroom/291-implementation-according-to-eu-reg-2022-2360-go-live-on-25-07-2023)

### Inferences
- **Comment un courtier vérifie les fonds dans la réalité** (inférence à partir de CASS, section 5, et du rôle des camt) : le contrôle pré-trade se fait sur le **registre interne** du courtier, pas par un appel synchrone à la banque à chaque ordre. La banque sert de « vérité externe ». Elle fournit le relevé (camt.053) et les avis en cours de journée (camt.054), que le courtier rapproche chaque jour. Le jury peut retenir la phrase : *on contrôle en interne, on prouve en externe*.
- **DSP2 donne un analogue direct** pour un contrôle synchrone : la confirmation de disponibilité des fonds (article 65 DSP2, rôle de « CBPII »). La réponse est seulement oui ou non, et ne révèle pas le solde. C'est un bon principe de minimisation des données (connaissance, non revérifié : article 65 et endpoint STET `/funds-confirmations`).
- **Conception proposée pour le simulateur** :
  - Créer un module `bank` séparé du module `broker`, idéalement avec son propre schéma PostgreSQL (`bank.*`) et un rôle de base distinct, pour que le courtier ne puisse pas écrire directement dans les comptes bancaires.
  - API « consulter » : `GET /bank/accounts/{iban}/balances` et `GET /bank/accounts/{iban}/transactions?from=&to=`. Les réponses imitent la structure camt.053 et camt.054 : solde d'ouverture et de clôture, écritures avec `entryReference`, `bookingDate`, `valueDate`, sens crédit ou débit.
  - API « informer » : `POST /bank/payment-instructions` (dépôt, retrait, règlement d'achat ou de vente). Chaque requête porte un `Idempotency-Key` et une signature HMAC ou RFC 9421 (voir section 3). La banque renvoie un avis de type camt.054 par webhook signé ou par une file outbox.
  - Contrôle de fonds : `POST /bank/funds-confirmations` qui répond `{"fundsAvailable": true|false}`, comme la DSP2.
  - SCA simulée : un consentement AIS avec une durée de vie de 180 jours, stocké dans une table `bank.consent(consent_id, user_id, scope, expires_at)`. Le jury verra que la règle 2022/2360 est reproduite.
- **Test démonstratif** : un test d'intégration où un appel `GET balances` sans consentement valide, ou avec un consentement expiré (plus de 180 jours), renvoie 401 ou 403. Un appel avec un consentement valide renvoie le solde. Un second test vérifie que `funds-confirmations` ne divulgue jamais le montant du solde.

### Gaps
- Je n'ai pas pu télécharger le document CSCF v2026 de swift.com (accès réservé aux membres). Les noms précis des contrôles ne sont pas revérifiés : par exemple « 2.4A Back Office Data Flow Security », « 2.9 Transaction Business Controls », « 6.4 Logging and Monitoring ». Je les connais, mais il faut les confirmer dans le document officiel avant de les citer au jury.
- Je n'ai pas trouvé de version STET 1.7. La plus récente trouvée est 1.6.3.x.
- Je n'ai pas récupéré la définition officielle de sese.023 ni de pacs.008 depuis iso20022.org. pacs.008 est le virement client interbancaire (FI to FI Customer Credit Transfer) : connaissance, non revérifié.
- Article 36(5) des RTS (au plus 4 accès AISP par 24 h sans action du client) : connaissance, non revérifié.
- Je n'ai pas consulté le Berlin Group NextGenPSD2 en détail. Pour mémoire, il utilise aussi des signatures HTTP avec QSealC et un en-tête `Digest` (connaissance, non revérifié).

---

## 2. Outbox transactionnelle, idempotence (Idempotency-Key, Stripe) et mise en œuvre PostgreSQL

### Takeaway
On ne peut pas avoir un « exactly-once » réseau. On obtient un **effet exactly-once** en combinant trois éléments : (1) une outbox écrite dans la même transaction que l'écriture métier, (2) une livraison at-least-once par un relais, (3) un consommateur idempotent. Celui-ci repose sur une contrainte UNIQUE sur l'identifiant du message ou sur l'Idempotency-Key. PostgreSQL fournit tout ce qu'il faut : `UNIQUE`, `INSERT ... ON CONFLICT`, `SELECT ... FOR UPDATE SKIP LOCKED`.

### Cited Findings
- **Outbox** : le service enregistre le message dans une table outbox de la même base et dans la même transaction que les données métier. Un relais publie ensuite les messages. « Messages are guaranteed to be sent if and only if the database transaction commits. » — [microservices.io, Transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html)
- Le relais peut publier un message plus d'une fois, par exemple s'il plante après la publication mais avant d'avoir noté qu'elle a eu lieu. Les consommateurs doivent donc être idempotents, par exemple en gardant les identifiants des messages déjà traités. Le relais se réalise par « Polling Publisher » ou « Transaction Log Tailing ». — [microservices.io](https://microservices.io/patterns/data/transactional-outbox.html)
- **Brouillon IETF Idempotency-Key** : la dernière version est draft-ietf-httpapi-idempotency-key-header-09 du 21 novembre 2026, qui expire le 25 mai 2027. C'est un Internet-Draft du groupe HTTPAPI, visé « Standards Track », et **pas encore une RFC**. — [IETF Datatracker](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/)
  - La valeur est un Structured Header de type Item : « Its value MUST be a String. »
  - La clé « MUST NOT be reused with another request with a different request payload. »
  - Même clé avec un corps différent : réponse **422**. Clé encore en cours de traitement : **409 Conflict**.
  - L'empreinte (fingerprint) du corps est optionnelle : « A resource MAY compute a fingerprint of the request payload ».
  - Expiration : « The resource SHOULD define such expiration policy and publish it ».
- **Pratique Stripe** : la clé fait au plus 255 caractères. Stripe recommande des UUID v4. Il enregistre le code HTTP et le corps de la première réponse, y compris les erreurs `500`. Les clés sont supprimées après au moins 24 h. Si les paramètres diffèrent de la requête d'origine, il renvoie une erreur. Il ne sauvegarde rien si la validation échoue ou en cas de conflit avec une requête concurrente. Il ne faut pas mettre de donnée sensible (e-mail, etc.) dans la clé. — [Stripe, Idempotent requests](https://docs.stripe.com/api/idempotent_requests)
- **PostgreSQL SKIP LOCKED** : « can be used to avoid lock contention with multiple consumers accessing a queue-like table ». Mise en garde : « Skipping locked rows provides an inconsistent view of the data » (donc à éviter pour un usage général). — [PostgreSQL 17, SELECT](https://www.postgresql.org/docs/17/sql-select.html)

### Inferences
- **Schéma PostgreSQL proposé** :
  ```sql
  CREATE TABLE bank.idempotency_key (
    key            text PRIMARY KEY,          -- UUID v4 fourni par le client
    request_hash   bytea NOT NULL,            -- SHA-256 du corps canonique
    status         text NOT NULL CHECK (status IN ('IN_PROGRESS','DONE')),
    response_code  int,
    response_body  jsonb,
    created_at     timestamptz NOT NULL DEFAULT now()
  );
  CREATE TABLE broker.outbox (
    id           uuid PRIMARY KEY,
    aggregate_id uuid NOT NULL,
    type         text NOT NULL,              -- ex. PAYMENT_INSTRUCTION
    payload      jsonb NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    published_at timestamptz
  );
  CREATE TABLE bank.inbox_processed (message_id uuid PRIMARY KEY, processed_at timestamptz DEFAULT now());
  ```
- **Flux côté courtier**, dans une seule `@Transactional` : écriture dans `cash_entries` + `INSERT INTO outbox`. Un `@Scheduled` relais lit les messages avec `SELECT ... WHERE published_at IS NULL ORDER BY created_at LIMIT 50 FOR UPDATE SKIP LOCKED`, les envoie à la banque avec `Idempotency-Key = outbox.id`, puis met à jour `published_at`.
- **Flux côté banque** : `INSERT INTO idempotency_key (...) VALUES (..., 'IN_PROGRESS') ON CONFLICT (key) DO NOTHING RETURNING key`.
  - Aucune ligne retournée et hash différent : 422.
  - Aucune ligne retournée et `IN_PROGRESS` : 409.
  - Aucune ligne retournée et `DONE` : on rejoue la réponse stockée.
  - Une ligne retournée : on traite, puis on passe à `DONE` dans la même transaction que l'écriture du mouvement.
- **Tests démonstratifs** :
  1. Envoyer deux fois le même `POST /payment-instructions` avec la même clé. On attend un seul mouvement en base et deux réponses identiques.
  2. Même clé avec un montant différent : 422.
  3. Simulation de « crash du relais » : publier sans mettre à jour `published_at`, relancer, et vérifier que la banque n'a toujours qu'un seul mouvement (consommateur idempotent).
  4. Lancer 2 relais en parallèle (2 threads) : aucun message n'est publié deux fois, grâce à `SKIP LOCKED`.

### Gaps
- Le brouillon IETF n'est pas une RFC. Il faut le présenter au jury comme un « brouillon standard » et non comme une norme définitive.
- Je n'ai pas vérifié en détail la page Stripe sur l'API v2 (reprise des opérations partiellement échouées).

---

## 3. Signature des messages : HMAC-SHA256 (RFC 2104), horodatage + nonce anti-rejeu, gestion et rotation des clés, comparaison avec RFC 9421

### Takeaway
HMAC-SHA256 avec un secret partagé courtier ↔ banque suffit pour un simulateur. La signature couvre la méthode, le chemin, l'horodatage, le nonce et le digest du corps. La banque rejette les messages hors d'une fenêtre de temps et refuse un nonce déjà vu. RFC 9421 est la norme IETF qui formalise exactement ce mécanisme, avec `hmac-sha256` comme algorithme possible. La DSP2 (STET) utilise la même idée, mais avec une signature asymétrique RSA et un certificat QSealC.

### Cited Findings
- RFC 9421 « HTTP Message Signatures » date de février 2024 (Standards Track IETF). Elle définit comment signer ou appliquer un MAC à des composants choisis d'un message HTTP : des champs, et des composants dérivés comme `@method`, `@target-uri`, `@authority`, `@path`, `@query`, `@status`. Elle utilise les en-têtes `Signature-Input` et `Signature`. — [RFC 9421](https://www.rfc-editor.org/rfc/rfc9421.html)
- Algorithmes enregistrés par RFC 9421 : `rsa-pss-sha512`, `rsa-v1_5-sha256`, `hmac-sha256`, `ecdsa-p256-sha256`, `ecdsa-p384-sha384`, `ed25519`, plus des algorithmes JWS. — [RFC 9421](https://www.rfc-editor.org/rfc/rfc9421.html)
- Paramètres de RFC 9421 :
  - `created` : horodatage UNIX, dont l'inclusion est « RECOMMENDED ».
  - `expires` : instant après lequel le vérificateur ne doit plus accepter la signature.
  - `nonce` : « A random unique value generated for this signature ».
  - Une sous-section 7.2.2 « Signature Replay » existe ; je n'en ai pas lu le texte, qui était tronqué.
  — [RFC 9421](https://www.rfc-editor.org/rfc/rfc9421.html)
- STET / DSP2 : signature HTTP RSA-SHA256 avec certificat QSealC et digest du corps. — [Qonto QSealC](https://docs.qonto.com/get-started/business-api/authentication/qsealc) ; [STET Part 1](https://www.stet.eu/assets/files/PSD2/1-6-3/api-dsp2-stet-v1.6.3.1-part-1-framework.pdf)
- RFC 2104 définit HMAC (Krawczyk, Bellare, Canetti, février 1997). — [RFC 2104](https://www.rfc-editor.org/rfc/rfc2104) (connaissance, non revérifié textuellement)

### Inferences
- **Implémentation Spring proposée** :
  - Chaîne signée : `"{method}\n{path}\n{created}\n{nonce}\n{base64(sha256(body))}"`.
  - Calcul : `javax.crypto.Mac.getInstance("HmacSHA256")`.
  - En-têtes envoyés, au format RFC 9421 simplifié : `Signature-Input: sig1=("@method" "@path" "content-digest");created=...;nonce="...";keyid="bank-k2026-1";alg="hmac-sha256"` et `Signature: sig1=:base64:`.
  - Vérification dans un `OncePerRequestFilter` côté banque :
    1. Comparer en temps constant avec `MessageDigest.isEqual`, pour éviter une attaque temporelle.
    2. Rejeter si `|now - created| > 300 s`.
    3. Faire `INSERT INTO bank.used_nonce(nonce, keyid, created) ...`. Une violation UNIQUE signifie un rejeu, qu'on rejette en 401.
    4. Purger les nonces plus vieux que la fenêtre de temps.
- **Gestion et rotation des clés** :
  - Table `bank.hmac_key(keyid, secret_enc, status ACTIVE|VERIFY_ONLY|REVOKED, not_before, not_after)`. Le `keyid` envoyé dans l'en-tête permet une rotation sans coupure : on émet une nouvelle clé, on accepte l'ancienne et la nouvelle pendant N jours, puis on révoque l'ancienne.
  - Le secret est chiffré au repos (voir section 7) ou injecté par variable d'environnement ou coffre (Vault). Il ne va jamais dans Git.
- **HMAC ou signature asymétrique ?** Avec HMAC, la banque peut aussi signer : on obtient l'intégrité et l'authenticité, mais **pas la non-répudiation**. Avec Ed25519 ou RSA, comme en DSP2, seul l'émetteur détient la clé privée. C'est un bon point de discussion avec le jury : « en production on passerait à `ed25519` ou à un QSealC ».
- **Tests démonstratifs** :
  1. Requête signée valide : 200.
  2. Un octet du corps modifié : 401.
  3. Même requête rejouée (même nonce) : 401.
  4. `created` vieux de 10 minutes : 401.
  5. Requête signée avec une clé `REVOKED` : 401. Avec une clé `VERIFY_ONLY`, pendant la rotation : 200.

### Gaps
- Je n'ai pas lu le texte complet de la section 7.2.2 de RFC 9421 (Signature Replay). Les recommandations exactes anti-rejeu ne sont donc pas citées.
- Je n'ai pas récupéré le texte de RFC 2104 pendant cette recherche.

---

## 4. Registres append-only : partie double, immutabilité dans PostgreSQL, chaînage de hachés, SEC 17a-4 comme inspiration

### Takeaway
Un registre financier ne se modifie pas, il se **corrige par contre-passation**. On l'impose à trois niveaux :
1. par les droits, avec `REVOKE UPDATE, DELETE` au rôle applicatif ;
2. par un trigger qui lève une exception sur UPDATE ou DELETE ;
3. par un chaînage de hachés (chaque écriture contient le SHA-256 de la précédente), qui rend toute altération détectable.

L'invariant de partie double (somme des débits = somme des crédits par transaction) se vérifie par une contrainte ou un trigger différé. La règle SEC 17a-4, amendée en 2022, admet justement une alternative « audit-trail » au stockage WORM. C'est une inspiration réglementaire crédible.

### Cited Findings
- Crosby et Wallach, « Efficient Data Structures for Tamper-Evident Logging », 18th USENIX Security Symposium, Montréal, 2009. Ils proposent un « history tree » (fondé sur un arbre de Merkle) dont les opérations d'audit et de recherche sont logarithmiques. Leurs diapositives notent que l'audit des conceptions en chaîne de hachés est en temps linéaire. — [USENIX](https://www.usenix.org/conference/usenixsecurity09/technical-sessions/presentation/efficient-data-structures-tamper-evident) ; [Slides Crosby](https://static.usenix.org/events/sec09/tech/slides/crosby.pdf)
- SEC 17a-4 : les amendements ont été adoptés le 12 octobre 2022 (Release 34-96034), avec un effet au 3 janvier 2023 et une mise en conformité au 3 mai 2023. Ils ajoutent une alternative « audit-trail » au WORM. Le système doit permettre « the recreation of an original record if it is modified or deleted ». — [SEC, final rule 34-96034](https://www.sec.gov/rules/final/2022/34-96034.pdf) ; [Federal Register 2022-22670](https://www.govinfo.gov/content/pkg/FR-2022-11-03/html/2022-22670.htm) ; [SEC FAQ](https://www.sec.gov/tm/faq-rule-amendments-broker-dealer-security-based-swap) ; [Mayer Brown](https://www.mayerbrown.com/en/perspectives-events/publications/2022/10/sec-adopts-amendments-to-electronic-recordkeeping-requirements-for-broker-dealers-and-security-based-swap-entities)
- Amazon QLDB, la base « ledger » vérifiable d'AWS, n'est plus supportée depuis le **31 juillet 2025**. AWS recommande de migrer vers Aurora PostgreSQL. — [AWS Database Blog](https://aws.amazon.com/blogs/database/migrate-an-amazon-qldb-ledger-to-amazon-aurora-postgresql/) ; [InfoQ](https://www.infoq.com/news/2024/07/aws-kill-qldb)

### Inferences
- **Argument pour le jury** : même AWS a abandonné une base « ledger » dédiée au profit de PostgreSQL. Un registre append-only bien conçu dans PostgreSQL est donc un choix défendable.
- **DDL proposé** :
  ```sql
  CREATE TABLE bank.ledger_entry (
    seq          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    txn_id       uuid NOT NULL,
    account_id   uuid NOT NULL,
    direction    char(1) NOT NULL CHECK (direction IN ('D','C')),
    amount_minor bigint NOT NULL CHECK (amount_minor > 0),  -- centimes, jamais de float
    currency     char(3) NOT NULL,
    booked_at    timestamptz NOT NULL DEFAULT now(),
    reverses_seq bigint REFERENCES bank.ledger_entry(seq),    -- contre-passation
    prev_hash    bytea NOT NULL,
    row_hash     bytea NOT NULL UNIQUE
  );
  REVOKE UPDATE, DELETE, TRUNCATE ON bank.ledger_entry FROM app_bank;
  CREATE FUNCTION bank.forbid_mutation() RETURNS trigger LANGUAGE plpgsql AS
    $$ BEGIN RAISE EXCEPTION 'ledger is append-only'; END $$;
  CREATE TRIGGER ledger_immutable BEFORE UPDATE OR DELETE ON bank.ledger_entry
    FOR EACH ROW EXECUTE FUNCTION bank.forbid_mutation();
  ```
- **Partie double** : utiliser un `CONSTRAINT TRIGGER ... DEFERRABLE INITIALLY DEFERRED` qui vérifie, au COMMIT, que `SUM(CASE direction WHEN 'D' THEN amount_minor ELSE -amount_minor END) = 0` pour chaque `txn_id` inséré. Une alternative plus simple est de passer par une fonction PL/pgSQL `post_transaction(lines jsonb)` qui valide l'équilibre avant d'insérer.
- **Chaînage de hachés** :
  - `row_hash = sha256(prev_hash || seq || txn_id || account_id || direction || amount_minor || currency || booked_at)`, calculé avec `pgcrypto` `digest()` ou en Java.
  - Il faut sérialiser l'insertion, par exemple avec `pg_advisory_xact_lock` ou un `SELECT ... FOR UPDATE` sur une ligne « tête de chaîne ». Sinon deux transactions prendraient le même `prev_hash`.
  - On publie régulièrement le haché de tête (par exemple dans le relevé quotidien de la banque) comme « ancre ».
- **Contre-passation** : une erreur se corrige par une nouvelle écriture de sens inverse, avec `reverses_seq` renseigné. Jamais par un UPDATE.
- **pgaudit** est l'extension d'audit de session et d'objet dans PostgreSQL, qui peut tracer les tentatives de DML sur le ledger (connaissance, non revérifié ; voir pgaudit.org).
- **Tests démonstratifs** :
  1. `UPDATE bank.ledger_entry SET amount_minor = 1` avec le rôle applicatif : `permission denied`. Avec le superuser : l'exception du trigger.
  2. Une transaction déséquilibrée (D 100, C 90) est rejetée au COMMIT.
  3. Test de falsification : désactiver le trigger en superuser, modifier une ligne, puis lancer `verifyChain()`. La méthode doit signaler la première ligne dont le `row_hash` ne correspond plus.
  4. 50 insertions concurrentes donnent une chaîne continue (aucun `prev_hash` en double).

### Gaps
- Je n'ai pas récupéré la documentation officielle de pgaudit.
- Le chaînage simple est **tamper-evident**, pas **tamper-proof** : un superuser peut recalculer toute la chaîne. D'où l'intérêt d'ancrer le haché de tête à l'extérieur, comme le préconisent Crosby et Wallach avec des engagements publiés. Je n'ai pas extrait le détail du protocole d'audit de l'article.

---

## 5. Rapprochement quotidien banque ↔ courtier (réconciliation, traitement des écarts) et exigences réglementaires (FCA CASS 7, MiFID)

### Takeaway
Le régulateur britannique impose deux rapprochements **chaque jour ouvré**. Le rapprochement **interne** compare ce que le courtier doit détenir pour ses clients avec ce qu'il détient. Le rapprochement **externe** compare ses registres avec ceux de la banque qui détient l'argent des clients. C'est exactement le rôle d'un « relevé de banque consulté » : la banque est la source externe qui permet de prouver que le registre du courtier est juste.

### Cited Findings
- CASS 7.15 (Records, accounts and reconciliations) : la firme doit faire un rapprochement interne de l'argent des clients chaque jour ouvré, à partir de ses registres à la clôture du jour ouvré précédent. CASS 7.16 décrit les « méthodes standard » de ce rapprochement interne. — [FCA Handbook CASS 7.15](https://handbook.fca.org.uk/handbook/CASS/7/15.html) ; [CASS 7.16](https://handbook.fca.org.uk/handbook/CASS/7/16.html)
- Le rapprochement externe se fait entre les comptes et registres internes de la firme et ceux des banques qui détiennent l'argent des clients. Pour les firmes à activité quotidienne, il est attendu chaque jour ouvré. Dans les résultats obtenus, l'exigence est formulée explicitement dans CASS 13.10, transposable à CASS 7. — [CASS 13.10](https://handbook.fca.org.uk/handbook/CASS/13/10.html) ; [Finextra, CASS 7 reconciliations](https://www.finextra.com/featurearticle/2289/cass-7-client-money--reconciliations-and-reporting)
- Selon CASS 7.15.5, la firme doit pouvoir déterminer le montant d'argent dû à chaque client dans un délai de deux jours ouvrés. — [FCA Handbook CASS 7.15](https://handbook.fca.org.uk/handbook/CASS/7/15.html)

### Inferences
- **Rapprochement à trois voies pour le simulateur** :
  - (a) Registre courtier `cash_entries` / ledger client ;
  - (b) Registre banque `bank.ledger_entry`, exposé sous forme de relevé type camt.053 ;
  - (c) Positions et ordres exécutés (trades), qui doivent expliquer chaque mouvement.
  - Clé de rapprochement : `endToEndId` ou `txn_id` porté de bout en bout. C'est la même logique que l'identifiant de bout en bout de pacs.008 (connaissance).
- **Job `@Scheduled` « EOD » sur l'horloge de jeu** (cohérent avec les trois marchés simulés) :
  1. récupérer le relevé banque J-1 ;
  2. faire une jointure complète `FULL OUTER JOIN` sur `txn_id` ;
  3. classer les « breaks » : manquant chez la banque, manquant chez le courtier, montant différent, date de valeur différente ;
  4. écrire dans `recon_break(id, run_id, type, broker_ref, bank_ref, delta_minor, status OPEN|EXPLAINED|RESOLVED, resolved_by, resolution_note)`.
- **Traitement des écarts** : on ne corrige jamais en modifiant une écriture. On résout par une écriture d'ajustement tracée (contre-passation), avec un statut et un auteur, sur le principe des 4 yeux. Un écart non résolu au-delà de N jours de jeu déclenche une alerte admin. C'est l'analogue de la notification au régulateur en cas de rapprochement non conforme.
- **Tests démonstratifs** :
  1. Scénario nominal : 0 break.
  2. Injecter une écriture uniquement côté banque (par exemple des frais) : 1 break `MISSING_IN_BROKER`.
  3. Modifier un montant côté banque de 1 centime : break `AMOUNT_MISMATCH` avec delta = 1.
  4. Rapprochement relancé deux fois pour le même jour : idempotent (`UNIQUE(run_date)`).

### Gaps
- La page FCA CASS 7.15 n'a pas pu être lue directement (contenu vide au fetch). Les formulations viennent des extraits de recherche des pages FCA. Il faut vérifier les numéros de règles exacts (par exemple 7.15.12, 7.15.20) avant de les citer.
- Je n'ai pas trouvé la source primaire MiFID II (directive déléguée (UE) 2017/593, article 2, sauvegarde des fonds des clients, rapprochements « on a regular basis ») : connaissance, non revérifié.
- Je n'ai pas trouvé de règle française spécifique AMF ou ACPR pendant cette recherche.

---

## 6. Concurrence et cohérence : niveaux d'isolation PostgreSQL, mise à jour perdue, double dépense, tests multi-threads

### Takeaway
En READ COMMITTED (le défaut), un « lire le solde puis décrémenter » en deux requêtes laisse passer la double dépense. Trois parades, au choix :
- un UPDATE atomique conditionnel (`UPDATE ... SET balance = balance - :x WHERE id = :id AND balance >= :x`) ;
- un verrou pessimiste (`SELECT ... FOR UPDATE`) ;
- le niveau SERIALIZABLE, à condition de **réessayer** sur SQLSTATE 40001.

On le démontre avec un test JUnit qui lance N threads simultanés sur une vraie base PostgreSQL locale.

### Cited Findings
- En Read Committed, lors d'un UPDATE concurrent, la clause WHERE est réévaluée sur la nouvelle version de la ligne : « The search condition of the command (the WHERE clause) is re-evaluated ». — [PostgreSQL 17, Transaction Isolation](https://www.postgresql.org/docs/17/transaction-iso.html)
- En Repeatable Read, un conflit produit « could not serialize access due to concurrent update ». Les échecs de sérialisation renvoient « an SQLSTATE value of '40001' ». L'application doit annuler la transaction et la rejouer entièrement : « retry the whole transaction ». — [PostgreSQL 17](https://www.postgresql.org/docs/17/transaction-iso.html)
- Dans PostgreSQL, Repeatable Read empêche aussi les lectures fantômes, mais pas les anomalies de sérialisation. Seul Serializable « emulates serial transaction execution for all committed transactions ». Read Uncommitted s'y comporte comme Read Committed. — [PostgreSQL 17](https://www.postgresql.org/docs/17/transaction-iso.html)
- Faire respecter des règles métier en Repeatable Read est « not likely to work correctly without careful use of explicit locks ». En Serializable, on peut supprimer les verrous explicites devenus inutiles. — [PostgreSQL 17](https://www.postgresql.org/docs/17/transaction-iso.html)
- `FOR UPDATE` / `NOWAIT` / `SKIP LOCKED` : avec `NOWAIT`, une erreur est levée immédiatement si la ligne est verrouillée. — [PostgreSQL 17, SELECT](https://www.postgresql.org/docs/17/sql-select.html)

### Inferences
- **Choix recommandé pour le simulateur** :
  - Rester en READ COMMITTED et utiliser l'UPDATE atomique conditionnel sur une table `bank.account_balance`, qui sert de projection du ledger. Si 0 ligne est affectée, on répond « fonds insuffisants ». C'est simple, performant et sans retry.
  - En complément, utiliser SERIALIZABLE pour les opérations multi-comptes (règlement achat : débit du cash client, crédit du compte de règlement), avec un `@Retryable` sur `CannotAcquireLockException` / `PSQLException` 40001.
  - Pour les verrous multi-lignes, verrouiller les comptes dans un ordre déterministe (tri par `account_id`) pour éviter les interblocages (deadlocks).
- **Anti-modèle à montrer au jury** : `select balance` en Java, `if (balance >= x)`, puis `save(balance - x)` avec JPA sans `@Version`. On obtient une mise à jour perdue. Correctifs possibles : `@Version` (verrouillage optimiste JPA), `@Lock(PESSIMISTIC_WRITE)`, ou l'UPDATE conditionnel.
- **Test démonstratif (sans Testcontainers, PostgreSQL local)** :
  - Créer un compte à 100 €. Lancer 50 threads via `ExecutorService` et un `CountDownLatch` de départ ; chaque thread tente de retirer 10 €.
  - Assertions : exactement 10 succès, 40 refus, solde final 0, et `SUM(ledger) = solde`.
  - Le même test sur la version naïve doit **échouer** (solde négatif ou plus de 10 succès). On montre ainsi le bug avant le correctif.
  - Variante SERIALIZABLE : compter les 40001 rattrapés par le retry.
  - Se connecter via un `application-test.yml` qui pointe vers la base locale du projet (port 5433 d'après la mémoire du projet), avec un schéma dédié qu'on vide avant chaque test.

### Gaps
- Je n'ai pas vérifié la documentation Spring Framework 7 / Spring Retry pour Spring Boot 4 (la résilience est maintenant intégrée au core de Spring Framework 7 ; connaissance, non revérifié).

---

## 7. Protection des données utilisateurs : chiffrement au repos (AES-GCM applicatif, pgcrypto, disque), pseudonymisation, OWASP Top 10 / ASVS, CNIL

### Takeaway
Pour un jury, la réponse attendue se fait en couches :
- TLS pour les flux, y compris internes (recommandé par la CNIL) ;
- chiffrement **applicatif** AES-256-GCM des champs sensibles (IBAN, pièce d'identité, téléphone), avec une clé hors base ;
- hachage (Argon2id ou bcrypt) des mots de passe ;
- pseudonymisation des journaux et des exports ;
- contrôle d'accès par propriétaire de ressource (anti-IDOR, A01 de l'OWASP) ;
- journalisation des accès, sans y écrire de données sensibles.

Attention : l'OWASP Top 10 a une **édition 2025** dont la numérotation diffère de 2021.

### Cited Findings
- **OWASP Top 10:2025** : A01 Broken Access Control ; A02 Security Misconfiguration ; A03 Software Supply Chain Failures ; A04 Cryptographic Failures ; A05 Injection ; A06 Insecure Design ; A07 Authentication Failures ; A08 Software or Data Integrity Failures ; A09 Security Logging and Alerting Failures ; A10 Mishandling of Exceptional Conditions. — [OWASP Top 10:2025](https://top10.owasp.org/2025)
- **OWASP ASVS 5.0.0** a été publié le 30 mai 2025 (Global AppSec EU, Barcelone). Il compte environ 350 exigences en 17 chapitres (V1 à V17), dont de nouveaux chapitres autonomes « Self-Contained Tokens » (V9) et « OAuth and OIDC » (V10). La version 4.0.3 comptait 14 chapitres. — [OWASP ASVS](https://owasp.org/www-project-application-security-verification-standard/) ; [GitHub OWASP/ASVS](https://github.com/OWASP/ASVS)
- **CNIL** : le « Guide de la sécurité des données personnelles », édition 2024 (26 mars 2024, 25 fiches en 5 parties), a été mis à jour en 2026. La CNIL l'utilise comme référence pour apprécier la sécurité des traitements. — [CNIL, édition 2024](https://www.cnil.fr/fr/guide-de-la-securite-des-donnees-personnelles-nouvelle-edition-2024?lang=en) ; [PDF mis à jour 2026](https://www.cnil.fr/sites/default/files/2026-05/cnil_guide_securite_personnelle.pdf) ; [Journal des modifications](https://cnil.fr/fr/modifications-guide-de-la-securite-des-donnees-personnelles)
- CNIL, fiche « Chiffrement, hachage, signature » : ajout de l'interdiction des algorithmes obsolètes et du chiffrement des **flux internes**. La checklist recommande de faire passer les communications dans un canal TLS. — [CNIL journal des modifications](https://cnil.fr/fr/modifications-guide-de-la-securite-des-donnees-personnelles) ; [Checklist CNIL](https://Cnil.fr/sites/cnil/files/2024-03/guide_securite_donnees_personnelles_checklist.pdf)
- CNIL, fiche journalisation (devenue fiche 17) : elle distingue traces applicatives et traces techniques, demande une supervision du système de journalisation et une analyse des traces, l'information des utilisateurs et la protection des équipements de journalisation. — [CNIL journal des modifications](https://cnil.fr/fr/modifications-guide-de-la-securite-des-donnees-personnelles) ; [Checklist CNIL](https://Cnil.fr/sites/cnil/files/2024-03/guide_securite_donnees_personnelles_checklist.pdf)
- Stripe recommande de ne jamais mettre de données personnelles (e-mail, identifiants) dans les clés techniques comme l'Idempotency-Key. — [Stripe](https://docs.stripe.com/api/idempotent_requests)

### Inferences
- **Comparaison des options de chiffrement au repos** (raisonnement d'ingénierie) :
  - *Disque / tablespace* (LUKS, BitLocker, chiffrement du volume) : protège contre le vol du support, mais **pas** contre un attaquant qui a accès à la base ou contre une injection SQL. C'est nécessaire, mais pas suffisant.
  - *pgcrypto* (`pgp_sym_encrypt`) : la clé circule dans les requêtes SQL. Elle risque d'apparaître dans les logs (`log_statement`) et dans `pg_stat_activity`. C'est moins bien.
  - *AES-256-GCM applicatif* : `Cipher.getInstance("AES/GCM/NoPadding")`, IV de 12 octets aléatoire et unique par chiffrement, tag de 128 bits. On stocke `keyVersion || iv || ciphertext` dans une colonne `bytea`. La clé maîtresse est hors base (variable d'environnement ou Vault), avec du chiffrement par enveloppe (DEK chiffrée par KEK) pour la rotation. Une base volée reste illisible. C'est **l'option recommandée**. GCM authentifie aussi la donnée : un chiffré altéré est rejeté.
  - Pour rechercher par IBAN sans déchiffrer, on ajoute une colonne « blind index » `HMAC-SHA256(cle_index, iban_normalise)`.
- **Pseudonymisation** : les journaux et les exports (rapports admin, données de stress-test) utilisent un `user_pseudo_id`, c'est-à-dire un HMAC de l'identifiant avec un secret, et non l'e-mail ou le nom. La table de correspondance est réservée au rôle admin. On masque les IBAN à l'affichage (`FR76 •••• •••• 1234`).
- **Correspondance OWASP 2025 ↔ composant banque** :
  - A01 (IDOR) : chaque `GET /bank/accounts/{id}` vérifie `account.ownerId == principal.userId` dans le service, pas seulement dans l'interface. Test : l'utilisateur B demande le compte de A et reçoit 403 ou 404.
  - A04 Cryptographic Failures : AES-GCM, TLS, pas de MD5 ou SHA-1, Argon2id ou bcrypt pour les mots de passe.
  - A06 Insecure Design : contrôles de limites (plafond de retrait, montant positif, devise valide) côté serveur.
  - A08 Software or Data Integrity Failures : signatures HMAC des messages (section 3) et chaîne de hachés du ledger (section 4).
  - A09 Security Logging and Alerting Failures : journal d'audit des accès banque (qui, quoi, quand, IP, résultat), sans IBAN en clair, avec une alerte sur les rejets de signature répétés.
  - A10 Mishandling of Exceptional Conditions : erreurs « fail-closed » (une exception pendant un débit annule la transaction et ne la valide jamais à moitié), et pas de stack trace renvoyée au client.
  - A03 Software Supply Chain : épingler les dépendances Maven et lancer OWASP Dependency-Check.
- **Tests démonstratifs** :
  1. Lire la colonne `iban_enc` directement en SQL : bytes illisibles. Via le service : IBAN en clair pour le propriétaire uniquement.
  2. Modifier 1 octet du chiffré : `AEADBadTagException`.
  3. Test IDOR (B → compte de A) : 403 ou 404.
  4. Grep des logs après un scénario complet : aucune occurrence d'IBAN, d'e-mail ou de mot de passe.

### Gaps
- Je n'ai pas trouvé de fiche CNIL dédiée à la pseudonymisation dans les résultats. Il faut consulter le guide 2024 (mis à jour 2026) directement. La CNIL a aussi publié des recommandations sur la pseudonymisation : non vérifié.
- Je n'ai pas trouvé de guide CNIL **spécifique aux données financières** pendant cette recherche. Le cadre général RGPD et le guide sécurité s'appliquent. Le secret bancaire (article L511-33 du Code monétaire et financier) relève de la connaissance, non revérifié.
- Je n'ai pas vérifié la liste exacte des 17 chapitres d'ASVS 5.0, notamment les numéros des chapitres cryptographie et journalisation. Il faut la vérifier dans le dépôt GitHub OWASP/ASVS (5.0/en) avant de citer un numéro d'exigence précis.
- Je n'ai pas consulté la recommandation de l'ANSSI sur les mécanismes cryptographiques (RGS, annexe B1), qui serait la référence française pour AES-GCM et les tailles de clés.
