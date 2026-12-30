# Administration d'un simulateur de marché : gouvernance des modèles d'IA et gestion des contenus (actualités, modules de formation)

Notes de recherche, 24/12/2026. Périmètre : (A) ce qu'un administrateur doit voir et faire sur les modèles (IA de prédiction walk-forward, agent de trading, sentiment Loughran-McDonald, stress test bancaire) ; (B) gestion des missions et scénarios pédagogiques et du fil d'actualités (réelles importées + pédagogiques publiées par l'admin).

AVERTISSEMENT MAJEUR POUR LE RÉDACTEUR : **SR 11-7 n'est plus en vigueur.** Il a été remplacé le 17 avril 2026 par **SR 26-2** (Fed, OCC, FDIC), qui « supersedes » SR 11-7 et SR 21-8. Le rapport doit citer SR 26-2 comme texte actuel et SR 11-7 comme texte historique fondateur, connu des jurys sous ce nom. Le texte complet de SR 11-7 n'a pas pu être récupéré (les URL federalreserve.gov et occ.gov ont renvoyé 404). Les citations ci-dessous viennent donc de SR 26-2, lu en entier (PDF de l'annexe).

---

## (A1) Ce qu'exige la guidance américaine sur le risque de modèle (SR 11-7, remplacé par SR 26-2) : inventaire, validation, suivi, analyse des résultats, documentation, rôles

### Takeaway
SR 26-2 garde l'ossature de SR 11-7 : définition du modèle, développement et usage, validation (solidité conceptuelle, analyse des résultats, suivi continu), gouvernance (rôles, inventaire, documentation), modèles de fournisseurs et « effective challenge ». Il est en revanche explicitement non prescriptif, proportionné au risque, et vise les banques de plus de 30 Md$. Pour un simulateur étudiant, c'est une grille de bonnes pratiques à reprendre en version très allégée, pas une obligation.

### Cited Findings
**Statut et portée**
- SR 26-2 a été publié le 17 avril 2026 par le Federal Reserve Board, l'OCC et la FDIC. Il remplace SR 11-7 (« Guidance on Model Risk Management », 4 avril 2011) et SR 21-8 (BSA/AML) — [SR 26-2, lettre de couverture](https://federalreserve.gov/supervisionreg/srletters/SR2602.htm)
- L'approche est « tailored to a banking organization's model risk profile and the size and complexity of its operations » — [SR 26-2, Attachment, §II Purpose and Scope](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Le texte est non contraignant : « does not set forth enforceable standards or prescriptive requirements ». Le non-respect « will not result in supervisory criticism » — [SR 26-2 Attachment, §I Introduction](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Il est surtout pertinent pour les banques de plus de 30 Md$ d'actifs ; les plus petites en sont « generally » exclues — [SR 26-2 Attachment, §II](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Définition du modèle : « a complex quantitative method, system, or approach that applies statistical, economic, or financial theories to process input data into quantitative estimates ». Sont exclus les calculs arithmétiques simples et les « deterministic rule-based processes » sans théorie statistique, économique ou financière — [SR 26-2 Attachment, §II](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Note 3 : les modèles d'IA générative et agentique sont « not within the scope of this guidance ». Les principes s'appliquent en revanche aux modèles statistiques classiques et aux « non-generative, non-agentic AI models » — [SR 26-2 Attachment, note 3](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- SR 11-7 existe toujours comme document d'archive (lettre du 4 avril 2011, émise avec l'OCC, sections développement/usage, validation, gouvernance), indiqué ici seulement par les résultats de recherche ; le PDF n'a pas pu être lu — [federalreserve.gov sr1107.htm](https://www.federalreserve.gov/supervisionreg/srletters/sr1107.htm) ; [KPMG, Reg Alert 2026](https://kpmg.com/us/en/articles/2026/model-risk-management-revised-interagency-guidance-reg-alert.html)

**Matérialité et proportionnalité (§III)**
- Le risque de modèle dépend du risque inhérent (hypothèses, complexité, qualité des données), de l'exposition (poids de la sortie dans les décisions), de la finalité et de l'usage. Les modèles « immaterial » peuvent se limiter à « identifying those models and monitoring model performance » — [SR 26-2 Attachment, §III](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Un modèle sain peut présenter un risque élevé « if it is misapplied or misused ». Le risque doit aussi être apprécié en agrégé, car les modèles partagent données et hypothèses — [SR 26-2 Attachment, §III](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- « Effective challenge » : analyse critique par des experts objectifs, avec compétence, indépendance suffisante et « organizational standing and influence to effect any change » — [SR 26-2 Attachment, §III](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)

**Développement et usage (§IV)**
- Le développement part d'une « clear statement of purpose ». Les tests vont du « out-of-sample and out-of-time testing » à la comparaison d'hypothèses alternatives et à l'examen de la qualité des données. Leur rigueur est « commensurate with model complexity and materiality » — [SR 26-2 Attachment, §IV](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Usage : il faut une « clear understanding of a model's limitations ». Employer un modèle au-delà de sa finalité ajoute du risque et demande une analyse supplémentaire — [SR 26-2 Attachment, §IV Model Use](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)

**Validation et suivi (§V)**
- La validation a lieu en général « prior to a model's first use ». Si l'usage précède la validation, il faut informer les parties prenantes des limites et poser des contrôles (« placing limits on model use or more closely monitoring its performance ») — [SR 26-2 Attachment, §V](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- La fréquence de validation dépend de la finalité, de la méthode, de la fréquence des changements et des données. SR 26-2 ne fixe pas de périodicité annuelle — [SR 26-2 Attachment, §V](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf). (Lecture courante : SR 11-7 demandait une revue « at least annually ». La citation n'a pas pu être vérifiée, voir Gaps.)
- Solidité conceptuelle : évaluer et documenter les choix de conception, les hypothèses, les jugements qualitatifs, la sélection des données et les tests de développement. L'interprétabilité ou le benchmarking peuvent remplacer l'analyse théorique — [SR 26-2 Attachment, §V Conceptual Soundness](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Analyse des résultats : comparer les sorties « to corresponding real-world outcomes ». Elle prend notamment la forme du « back-testing or outlier analysis ». Les écarts persistants hors des « established performance thresholds » peuvent justifier ajustement, recalibrage ou refonte — [SR 26-2 Attachment, §V Outcomes Analysis](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Suivi continu : vérifier que le modèle performe comme prévu malgré les changements de produits, de données ou de « market conditions », avec des procédures de réponse « before and after a model is approved for use » — [SR 26-2 Attachment, §V Ongoing Model Monitoring](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)

**Gouvernance (§VI) et fournisseurs (§VII)**
- Les politiques fixent un cadre pour mesurer le risque et appliquer des pratiques « commensurate with that risk » — [SR 26-2 Attachment, §VI](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Rôles : il faut des « clear roles and responsibilities with well-defined accountability », attentives aux conflits d'intérêts entre « model development and validation groups ». L'audit interne évalue le dispositif sans refaire la validation — [SR 26-2 Attachment, §VI Roles and Responsibilities](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Inventaire : un « comprehensive set of information for models under development or in use », proportionné, avec « sufficient information to understand model risks » au niveau individuel et agrégé — [SR 26-2 Attachment, §VI Model Inventory](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Documentation : elle sert la continuité d'activité et le « tracking of recommendations, responses, and exceptions », ainsi que la remédiation — [SR 26-2 Attachment, §VI Documentation](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Les modèles et données de fournisseurs restent soumis aux principes : comprendre le modèle, assurer suivi continu et analyse des résultats, documenter les personnalisations — [SR 26-2 Attachment, §VII](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)

### Inferences
- Les rôles « model owner / validator / approver » ne sont pas nommés tels quels dans SR 26-2, qui parle de développeurs, d'utilisateurs, de validation et d'audit interne avec séparation des responsabilités. Dans le simulateur, une transposition proportionnée serait : le développeur (l'étudiant ou l'équipe) entraîne et documente ; l'administrateur joue le rôle d'approbateur qui active ou désactive un modèle pour les joueurs ; la « validation » est un rapport de métriques walk-forward hors échantillon, généré automatiquement et consultable avant activation. Une vraie équipe de validation indépendante serait disproportionnée.
- Application aux quatre composants :
  - L'IA de prédiction walk-forward entre dans la définition (statistique, estimations quantitatives) : inventaire, métriques hors échantillon par année, suivi des résultats (taux de bonne direction, erreur) par rapport aux séances rejouées.
  - Le stress test bancaire est un modèle financier à scénarios. L'admin doit voir les hypothèses de chaque scénario et leur version.
  - Le sentiment Loughran-McDonald est un comptage par dictionnaire, à la frontière de l'exclusion des « deterministic rule-based processes ». Une version du dictionnaire et un suivi léger (part d'articles classés) suffisent.
  - L'agent de trading : si c'est un agent génératif/LLM, il est hors champ de SR 26-2 (note 3). Les principes de gouvernance restent recommandés.
- SR 26-2 confirme que, pour un modèle « immaterial » (aucune décision financière réelle en jeu, comme dans un simulateur pédagogique), identifier le modèle et suivre sa performance est une réponse proportionnée. C'est l'argument central à opposer au jury : inventaire + métriques + activation/désactivation, pas de comité de validation.

### Gaps
- Texte intégral de SR 11-7 non récupéré (sr1107.pdf, sr1107a1.pdf et OCC bulletin-2011-12a.pdf en 404 au moment de l'accès). Les formules historiques souvent citées (« at least annually », documentation « so that parties unfamiliar with a model can understand », sous-éléments « process verification » et « benchmarking » du suivi continu) n'ont donc **pas** été vérifiées. Les présenter comme « selon SR 11-7 (2011) » seulement après vérification sur une copie archivée.
- Résumés de cabinets sur les écarts SR 11-7 / SR 26-2 non consultés en détail (KPMG et EY seulement repérés).

---

## (A2) Apports européens : EBA/BCE et règlement IA (UE) 2024/1689, art. 12, 14 et 50, annexe III point 3

### Takeaway
Le simulateur n'entre pas dans les catégories à haut risque de l'annexe III, point 3 : il n'est pas utilisé pour l'admission, l'évaluation certificative, l'orientation ou la surveillance d'examens. Si la plateforme notait les étudiants pour leur cursus, une analyse au titre de l'art. 6(3) s'imposerait. Les art. 12 (journalisation) et 14 (contrôle humain) ne visent que le haut risque : à reprendre comme bonnes pratiques volontaires. L'art. 50 (transparence) est le seul article potentiellement pertinent, si un contenu est généré par IA, et il s'applique depuis le 2 août 2026.

### Cited Findings
**Annexe III, point 3 (éducation et formation professionnelle)** : quatre usages à haut risque — [AI Act, Annexe III](https://artificialintelligenceact.eu/annex/3/) ; texte officiel : [EUR-Lex, Règlement (UE) 2024/1689](https://eur-lex.europa.eu/eli/reg/2024/1689/oj)
- (a) « intended to be used to determine access or admission » ou affecter des personnes à des établissements ;
- (b) « intended to be used to evaluate learning outcomes », y compris quand ces résultats servent à orienter le parcours ;
- (c) évaluer le niveau d'éducation approprié ;
- (d) « monitoring and detecting prohibited behaviour of students during tests ».

**Annexe III, point 5(b)/(c)** : l'évaluation de la solvabilité des personnes physiques et la tarification en assurance vie/santé sont à haut risque. Le stress test bancaire du simulateur, qui porte sur des banques fictives ou des portefeuilles et non sur des personnes, n'en relève pas — [AI Act, Annexe III](https://artificialintelligenceact.eu/annex/3/)

**Article 6(3) (dérogation) et 6(4) (documentation)**
- Un système de l'annexe III n'est pas à haut risque s'il ne pose pas de « significant risk of harm », notamment en ne « materially influencing the outcome of decision making ». Les cas visés : (a) tâche procédurale étroite, (b) amélioration d'une activité humaine déjà réalisée, (c) détection de schémas de décision sans remplacer l'évaluation humaine, (d) tâche préparatoire — [AI Act, art. 6](https://artificialintelligenceact.eu/article/6/)
- Le système reste à haut risque s'il « performs profiling of natural persons » — [AI Act, art. 6(3)](https://artificialintelligenceact.eu/article/6/)
- Le fournisseur qui conclut à l'absence de haut risque doit « document its assessment before that system is placed on the market or put into service » et s'enregistrer (art. 49(2)) — [AI Act, art. 6(4)](https://artificialintelligenceact.eu/article/6/)

**Article 12 (journalisation)** : réservé au haut risque. Les systèmes doivent permettre « the automatic recording of events (logs) over the lifetime of the system », pour repérer les risques et les modifications substantielles, et pour faciliter la surveillance après mise sur le marché (art. 72) et le suivi par le déployeur (art. 26(5)) — [AI Act, art. 12](https://artificialintelligenceact.eu/article/12/)

**Article 14 (contrôle humain)** : réservé au haut risque. Le contrôle doit être proportionné au risque, à l'autonomie et au contexte (§3). Le §4 demande de permettre à la personne chargée du contrôle de :
- (a) comprendre les capacités et limites du système et surveiller les anomalies ;
- (b) rester consciente du biais d'automatisation ;
- (c) interpréter correctement les sorties ;
- (d) décider de ne pas utiliser le système, d'ignorer, de passer outre ou d'inverser sa sortie ;
- (e) intervenir ou interrompre le système via « a 'stop' button or a similar procedure ».

Source : [AI Act, art. 14](https://artificialintelligenceact.eu/article/14/)

**Article 50 (transparence)**, applicable au 2 août 2026 — [AI Act, art. 50](https://artificialintelligenceact.eu/article/50/)
- §1 : informer les personnes qu'elles interagissent avec un système d'IA, sauf si c'est évident pour une personne raisonnablement informée.
- §2 : les fournisseurs de systèmes générant du texte, de l'image, du son ou de la vidéo synthétiques doivent les marquer « in a machine-readable format and detectable as artificially generated or manipulated ».
- §4 : le déployeur qui publie un texte généré par IA « to inform the public on matters of public interest » doit le signaler. Exception : le contenu « has undergone a process of human review or editorial control » et une personne en assume la responsabilité éditoriale.

**Dates d'application** : selon artificialintelligenceact.eu, l'art. 6(2) (annexe III), l'art. 12 et l'art. 14 s'appliquent aux systèmes de l'annexe III à partir du 2 décembre 2027, et aux systèmes de l'annexe I à partir du 2 août 2028 — [art. 6](https://artificialintelligenceact.eu/article/6/), [art. 12](https://artificialintelligenceact.eu/article/12/), [art. 14](https://artificialintelligenceact.eu/article/14/). Le texte initial de l'art. 113 prévoyait le 2 août 2026 pour la plupart des dispositions : la date de 2027 semble refléter un report ultérieur (« omnibus numérique »), non vérifié ici sur le Journal officiel.

**EBA/GL/2020/06 (octroi et suivi des prêts)** : publiées le 29 mai 2020, applicables depuis le 30 juin 2021. Elles encadrent l'usage de modèles automatisés dans l'évaluation de la solvabilité, avec des exigences de gouvernance propres à ces modèles — [EBA, Guidelines on loan origination and monitoring](https://www.eba.europa.eu/regulation-and-policy/credit-risk/guidelines-on-loan-origination-and-monitoring) ; [note explicative](https://www.dirittobancario.it/sites/default/files/allegati/explanatory_note_on_guidelines_on_loan_origination_and_monitoring.pdf)

### Inferences
- Le simulateur sert à l'entraînement et non à noter, admettre ou orienter : il ne relève pas de l'annexe III point 3. Le risque de requalification apparaît si le classement ou la performance des joueurs sert à **noter officiellement** un module (point 3(b), « evaluate learning outcomes »). Le classement n'étant pas produit par l'IA mais par un calcul de P&L, il ne s'agit d'ailleurs pas d'un système d'IA évaluant l'apprentissage. Recommandation : écrire dans le rapport que les sorties d'IA ne servent jamais à évaluer les étudiants, et le documenter (esprit de l'art. 6(4), sans obligation formelle).
- Mesures volontaires inspirées des art. 12 et 14, proportionnées :
  - journal des activations, désactivations et changements de version des modèles (qui, quand, pourquoi) ;
  - interrupteur d'arrêt par modèle (« stop button » de l'art. 14(4)(e)) : un modèle désactivé ne sert plus de prédiction aux joueurs ;
  - affichage des limites et des métriques à côté de chaque prédiction pour lutter contre le biais d'automatisation (art. 14(4)(b)), par exemple « prédiction indicative, précision hors échantillon X % ».
- Art. 50 :
  - Si l'agent ou l'assistant converse avec le joueur, l'informer qu'il s'agit d'une IA (§1).
  - Si l'admin publie des actualités pédagogiques rédigées par un LLM : le marquage machine (§2) incombe au fournisseur du modèle génératif, l'obligation du §4 vise le déployeur. Le fil est interne à une classe, ce n'est sans doute pas une information du public sur des sujets d'intérêt public, et la relecture humaine par l'admin déclenche l'exception du §4. Un libellé « généré avec assistance IA, relu par l'administrateur » reste une bonne pratique peu coûteuse.
- EBA/GL/2020/06 et le guide BCE des modèles internes concernent des banques réelles (octroi de crédit, modèles IRB). Ils sont hors sujet pour le simulateur, sauf à titre de culture. Les citer brièvement, ou pas du tout.

### Gaps
- Guide BCE des modèles internes (ECB guide to internal models) non consulté : pas de citation possible.
- Texte exact de la section des EBA/GL/2020/06 sur les modèles automatisés (explicabilité, section 4.3.4 supposée) non vérifié.
- Durée minimale de conservation des journaux (art. 19 et 26(6), « au moins six mois » selon la lecture courante) non vérifiée.
- Le report au 2 décembre 2027 (omnibus) n'a pas été confirmé sur EUR-Lex.

---

## (A3) Fonctions MLOps d'administration (registres de modèles) et ce qui est raisonnable pour un projet étudiant

### Takeaway
Les registres de modèles reposent sur quelques primitives : modèle enregistré, versions numérotées, lien vers l'entraînement (lignage), tags et descriptions, pointeur mutable « champion » (alias MLflow), statut d'approbation (SageMaker : PendingManualApproval / Approved / Rejected). Un tableau admin « modèles » qui reproduit ces primitives dans la base, sans installer MLflow, est proportionné. Le champion/challenger en production, la détection de dérive automatisée et la CI/CD de déploiement sont disproportionnés.

### Cited Findings
- MLflow :
  - un registered model contient versions, alias, tags et métadonnées ; chaque nouvel enregistrement incrémente la version ; chaque version est liée au run qui l'a produite (lignage) — [MLflow Model Registry](https://mlflow.org/docs/latest/ml/model-registry/)
  - alias : pointeur nommé et mutable vers une version, adressé par `models:/MyModel@champion`. Le registre évoque le « reassigning the champion alias to a different model version » : promouvoir revient à déplacer l'alias, revenir en arrière à le remettre sur la version précédente — [MLflow Model Registry](https://mlflow.org/docs/latest/ml/model-registry/)
  - tags clé-valeur sur modèles et versions (exemple de la doc : `validation_status:approved`) et descriptions Markdown par version — [MLflow Model Registry](https://mlflow.org/docs/latest/ml/model-registry/)
  - la page mentionne encore les « stages » Staging/Production mais met l'accent sur les alias pour le déploiement — [MLflow Model Registry](https://mlflow.org/docs/latest/ml/model-registry/)
- SageMaker :
  - statuts `PendingManualApproval`, `Approved`, `Rejected` ; passer une version à `Approved` « can initiate CI/CD deployment » ; passer `Approved` à `Rejected` redéploie « the latest model version with an Approved status », ce qui équivaut à un rollback — [AWS, Update the Approval Status of a Model](https://docs.aws.amazon.com/sagemaker/latest/dg/model-registry-approve.html)
  - le statut se change manuellement (console, avec champ Comment facultatif) ou automatiquement selon une métrique d'évaluation — [AWS](https://docs.aws.amazon.com/sagemaker/latest/dg/model-registry-approve.html)

### Inferences
Grille de proportionnalité pour l'admin du simulateur, à confronter au code :

| Fonction | Raisonnable ? | Justification |
|---|---|---|
| Inventaire des modèles (nom, type, finalité, données, version, propriétaire, date) | Oui, essentiel | Cœur de SR 26-2 §VI ; peu coûteux |
| Versions par année walk-forward + métriques hors échantillon (lecture) | Oui | « out-of-time testing », outcomes analysis (§IV, §V) |
| Statut approuvé/rejeté ou actif/inactif + commentaire obligatoire | Oui | Équivalent SageMaker, trace d'approbation |
| Interrupteur d'arrêt par modèle (prédiction, agent, sentiment) | Oui | Art. 14(4)(e) en esprit ; maîtrise en cas d'anomalie |
| Retour à la version précédente (rollback) | Oui, si les versions sont conservées | Alias MLflow ; un simple pointeur « version active » suffit |
| Journal d'audit des changements | Oui | SR 26-2 (tracking of exceptions), art. 12 en esprit |
| Bandeau de limites et de métriques côté joueur | Oui | Biais d'automatisation, art. 14(4)(b) |
| Champion/challenger en parallèle, A/B en production | Non, disproportionné | Pas d'enjeu, pas de trafic |
| Détection de dérive automatisée (PSI, KS) et alertes | Optionnel | Un graphique précision par période suffit |
| Installation de MLflow/SageMaker, CI/CD de déploiement | Non | Infrastructure sans valeur pédagogique ici |
| Réentraînement déclenché par l'admin depuis l'UI | À éviter | Coûteux, risque de bloquer le serveur ; préférer un script hors ligne |

- Le stress test : l'admin gère les scénarios comme du contenu versionné (créer, publier, archiver, sans édition destructive d'un scénario déjà joué). Ce n'est pas une gestion de modèle au sens ML.
- Dans le simulateur, « Approved » signifie seulement « visible et utilisé par les joueurs » ; il ne déclenche aucun déploiement.

### Gaps
- Le statut exact des « stages » MLflow (dépréciés depuis la version 2.9 selon la lecture courante) n'est pas confirmé par la page consultée.
- Aucune source académique sur la gouvernance des modèles dans les simulateurs pédagogiques n'a été trouvée.

---

## (B1) Gestion des contenus pédagogiques : Moodle/Open edX, et usage des scénarios (cases) dans RIT et StockTrak

### Takeaway
Les LMS donnent à l'administrateur ou à l'enseignant des contrôles de disponibilité : dates d'ouverture et de fermeture, conditions de prérequis (achèvement, note), visible ou masqué. Les simulateurs de marché pédagogiques fonctionnent par « cases » : un fichier de scénario chargé par l'enseignant, avec ses risques, ses actualités et ses objectifs, que l'enseignant lance, met en pause et évalue (RIT). Sur une plateforme d'actifs réels (StockTrak), l'enseignant règle plutôt les règles de la classe : univers d'actifs, cash initial, date de fin, limites de transactions, critères de classement, exports.

### Cited Findings
**Moodle**
- Les restrictions d'accès se combinent par jeux de conditions, toutes (ALL) ou au moins une (ANY) : date « from or until », note minimale ou maximale (cours, activité), achèvement d'une activité ou de la « Previous activity with completion », champs de profil — [Moodle docs, Restrict access settings](https://docs.moodle.org/en/Restrict_access_settings)
- Affichage : œil fermé, l'activité est invisible pour qui ne remplit pas la condition ; œil ouvert, l'étudiant voit le nom et la raison du blocage — [Moodle docs](https://docs.moodle.org/en/Restrict_access_settings)
- L'administrateur active la fonction via « Enable restricted access » (Site administration > Advanced features) et active ou désactive chaque type de restriction dans Plugins > Availability restrictions — [Moodle docs](https://docs.moodle.org/en/Restrict_access_settings)

**RIT (Rotman Interactive Trader)**
- Architecture serveur/client : l'enseignant installe le serveur, charge un fichier de case, les étudiants se connectent. L'enseignant peut mettre la simulation en pause pour expliquer. Les étudiants se connectent en anonyme ou avec les identifiants d'un fichier préchargé (résumé de recherche) — [rit.rotman.utoronto.ca](https://rit.rotman.utoronto.ca/) ; [Getting started RITC](https://inside.rotman.utoronto.ca/financelab/competition/getting-started-ritc/)
- Contenu des cases (présentation de T. McCurdy, Rotman) — [McCurdy, RETC workshop (PDF)](https://retc.luiss.it/wp-content/uploads/2012/09/Tom_McCurdys_RETC_workshop.pdf)
  - chaque case porte des objectifs pédagogiques en environnement stochastique, dans une progression de « introductory (generally 1 source of risk) » à des cases multi-risques ;
  - les traders ANON fournisseurs de liquidité peuvent être « informed or uninformed » et ajustés en cours de séance ;
  - chaque case est livré avec « Case brief, teaching notes, discussion questions, and solution hints » ;
  - certains cases reposent sur des actualités : COM2 demande d'« Analyze news affecting supply & demand for natural gas », le Commodities Capstone de réagir à « various news releases affecting the price of oil ».
- Évaluation (même source) — [McCurdy, RETC workshop](https://retc.luiss.it/wp-content/uploads/2012/09/Tom_McCurdys_RETC_workshop.pdf)
  - ne pas noter sur peu de réplications à cause de l'aléa ; le rang moyen sur plusieurs réplications vaut souvent mieux que le P&L moyen ;
  - le profit n'est pas toujours le bon critère : dans le case H2, c'est l'efficacité de la couverture ;
  - rapport de case exigé, avec l'historique de trading « must be output from the RIT case ».
- RPM (Rotman Portfolio Manager, cotations réelles) : les enseignants disposent de « customizable monitoring and evaluation tools that generate meaningful data about student performance » — [McCurdy, RETC workshop](https://retc.luiss.it/wp-content/uploads/2012/09/Tom_McCurdys_RETC_workshop.pdf)

**StockTrak** (aides éditeur, lues via résultats de recherche)
- L'enseignant restreint l'univers d'actifs par type ou par place. Une liste personnalisée peut servir de liste blanche ou noire de tickers. Des limites de transactions journalières existent — [StockTrak, Setting Up Your Class](https://www.stocktrak.com/setting-class-guide/) ; [Custom Exchanges](https://www.stocktrak.com/custom-exchanges/)
- « Edit Portfolio Simulation Rules » dans le menu Admin permet de régler le cash initial, la date de fin et la marge. Les critères de classement (Sharpe, Treynor, alpha de Jensen) se choisissent dans Portfolio Settings — [StockTrak, Editing Class Rules and Viewing Reports](https://www.stocktrak.com/editing-class-rules-viewing-reports/)
- Le classement est recalculé chaque nuit, avec une version intrajournalière. Les exports couvrent relevés de compte, valeurs historiques et notes de trades. Les comptes TA ont accès aux rapports mais « NOT able to edit class settings » — [StockTrak, Editing Class Rules and Viewing Reports](https://www.stocktrak.com/editing-class-rules-viewing-reports/) ; [Professor FAQ](https://www.stocktrak.com/professor-stocktrak-support-faq/)

### Inferences
Fonctions admin proportionnées pour les « modules de formation / missions » :
- Cycle de vie : brouillon, publié, archivé. Ne jamais modifier en place une mission déjà jouée : en créer une nouvelle version pour garder des résultats comparables (logique « case file » de RIT).
- Fenêtres d'ouverture et de fermeture (dates) et prérequis : mission N ouverte si la mission N-1 est réussie, sur le modèle des conditions « activity completion » de Moodle.
- Bouton ouvrir/fermer par mission (cohérent avec le choix utilisateur « Retirer, ouvrir/fermer »).
- Pause ou reprise d'une session collective seulement si le simulateur a des sessions synchronisées (comme RIT) ; sinon inutile.
- Tableau de suivi en lecture : achèvement par joueur, score, nombre de tentatives, avec export CSV (StockTrak, Moodle). Cohérent avec le choix « Tableau en lecture ».
- Séparer les rôles : un rôle « observateur/TA » en lecture seule, sur le modèle des comptes TA de StockTrak, est une bonne réponse sécurité. L'admin est le seul à pouvoir modifier.
- Pour la notation, retenir la leçon RIT : le rang sur plusieurs réplications et des critères adaptés à l'objectif (couverture, respect du risque) plutôt que le seul P&L.

### Gaps
- Pages Open edX (release dates, visibilité, sous-sections à prérequis) non récupérées (404). Pas de citation Open edX.
- Fonctions Moodle de journaux, de versionnement et d'export des notes non vérifiées dans cette recherche. Ne pas citer sans source.
- Documentation officielle RIT sur l'éditeur de cases et le format des news du case non trouvée : la description serveur/case/pause vient d'un résumé de recherche et de la présentation McCurdy.

---

## (B2) Fil d'actualités dans les simulateurs : qui publie, programme, modère, retire ; étiquetage des actualités simulées

### Takeaway
Dans RIT, les actualités font partie du scénario et sont écrites par le concepteur du case. Dans StockTrak/Investopedia, les actualités sont réelles et non produites par la plateforme. Le simulateur mélange les deux : un étiquetage visible et non ambigu de chaque actualité pédagogique est indispensable, avec un circuit admin brouillon > programmé > publié > retiré, plutôt qu'une suppression. Le droit de la presse n'est pas nécessaire. L'art. 50 du règlement IA ne joue que si le texte est généré par IA, et la relecture humaine vaut exception au §4.

### Cited Findings
- Dans RIT, les news sont un élément du case : « Analyze news affecting supply & demand for natural gas » (COM2), « various news releases affecting the price of oil » (Commodities Capstone). Elles sont fournies avec le case brief et les teaching notes — [McCurdy, RETC workshop](https://retc.luiss.it/wp-content/uploads/2012/09/Tom_McCurdys_RETC_workshop.pdf)
- Le case de gaz naturel RIT demande de réagir à des news-releases telles que pannes de pipeline et événements météo (résumé de recherche sur les communiqués Rotman) — [Rotman, News Releases](https://www.rotman.utoronto.ca/Connect/MediaCentre/NewsReleases/20160209)
- RPM et StockTrak reposent sur des cotations réelles (« real-time quotes for actual securities ») — [McCurdy, RETC workshop](https://retc.luiss.it/wp-content/uploads/2012/09/Tom_McCurdys_RETC_workshop.pdf)
- Art. 50(4) du règlement IA : obligation de signaler un texte généré par IA publié « to inform the public on matters of public interest », sauf « human review or editorial control » avec responsabilité éditoriale. Art. 50(2) : marquage lisible par machine des contenus synthétiques, à la charge des fournisseurs de systèmes génératifs — [AI Act, art. 50](https://artificialintelligenceact.eu/article/50/)

### Inferences
Circuit de publication recommandé pour les actualités pédagogiques :
- Statuts : brouillon, programmé (date et heure de jeu ou réelle), publié, retiré.
- « Retirer » masque l'actualité aux joueurs sans l'effacer : le journal et l'historique des séances déjà jouées restent cohérents.
- Une correction crée une nouvelle version avec mention « corrigé ».

Étiquetage obligatoire côté joueur :
- badge permanent « Actualité pédagogique, fictive » ou « Scénario » distinct du badge « Actualité réelle » avec source et lien d'origine ;
- couleur et texte différents, jamais seulement la couleur (accessibilité) ;
- interdiction d'imiter la mise en forme et le nom d'un média réel, et de signer du nom d'une vraie agence. C'est le point de risque « contenu trompeur » : une fausse dépêche sur une société cotée réelle sortie du contexte, par capture d'écran, pourrait passer pour une vraie.

Règles de contenu à afficher dans l'écran de publication :
- préférer des sociétés fictives, ou dire explicitement « scénario hypothétique » si la société est réelle ;
- jamais de fausse citation attribuée à une personne réelle.

Effet sur le marché simulé :
- si une actualité pédagogique déclenche un choc de prix scripté (comme les news de case RIT), l'admin doit voir ce lien (actualité vers choc) ;
- le choc ne doit jamais toucher la salle « Direct » adossée au marché réel.

Modération des actualités réelles importées :
- l'admin peut masquer une dépêche importée (doublon, hors sujet, contenu inapproprié) sans la modifier ;
- le score de sentiment Loughran-McDonald reste calculé et attaché à la version source.

Si un LLM aide à rédiger, ajouter la mention « rédigée avec assistance IA, relue par l'administrateur » : bonne pratique, l'exception du §4 couvrant déjà la relecture humaine.

### Gaps
- Pas de source primaire trouvée décrivant les outils de publication de news de StockTrak ou d'Investopedia (l'origine réelle des news est déduite de leur modèle « actifs réels », non vérifiée dans une page d'aide).
- Pas de texte normatif spécifique (hors art. 50) imposant l'étiquetage de fausses actualités pédagogiques. La recommandation relève de la bonne pratique et de la prévention du contenu trompeur, pas d'une obligation citée.
- Format interne des news dans les fichiers de case RIT (horodatage, effet sur prix) non documenté publiquement dans les sources consultées.

---

## (B3) Audit et visibilité des changements de contenu (qui a publié quoi, quand, versions)

### Takeaway
Les textes consultés convergent vers une traçabilité des changements : SR 26-2 (suivi des recommandations, réponses et exceptions ; inventaire), règlement IA art. 12 (journalisation sur toute la durée de vie, pour le haut risque) et registres ML (versions, lignage, commentaires d'approbation). Pour le simulateur, un journal d'audit append-only unique, couvrant modèles, missions, scénarios de stress test et actualités, est la mesure proportionnée et défendable devant le jury.

### Cited Findings
- Documentation SR 26-2 : « tracking of recommendations, responses, and exceptions » et continuité d'activité — [SR 26-2 Attachment, §VI Documentation](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Inventaire couvrant les modèles « under development or in use » — [SR 26-2 Attachment, §VI Model Inventory](https://www.federalreserve.gov/supervisionreg/srletters/SR2602a1.pdf)
- Art. 12 : « automatic recording of events (logs) over the lifetime of the system », y compris pour repérer les modifications substantielles (haut risque seulement) — [AI Act, art. 12](https://artificialintelligenceact.eu/article/12/)
- MLflow : numérotation automatique des versions et lien de chaque version vers le run producteur — [MLflow Model Registry](https://mlflow.org/docs/latest/ml/model-registry/)
- SageMaker : changement de statut avec champ Comment, transitions de statut tracées — [AWS SageMaker](https://docs.aws.amazon.com/sagemaker/latest/dg/model-registry-approve.html)
- StockTrak sépare l'accès aux rapports (TA) et la modification des règles (enseignant) — [StockTrak](https://www.stocktrak.com/editing-class-rules-viewing-reports/)

### Inferences
Contenu minimal d'une entrée d'audit :
- horodatage serveur ;
- identifiant de l'admin (jamais d'adresse e-mail en clair dans les exports si ce n'est pas nécessaire) ;
- action (créer, publier, programmer, retirer, activer ou désactiver un modèle, changer de version) ;
- type et identifiant de l'objet ;
- version avant et après ;
- motif saisi (obligatoire pour les actions sur modèles et les retraits d'actualité) ;
- adresse IP facultative.

Propriétés du journal :
- append-only : aucune route de modification ou de suppression, et l'admin ne peut pas effacer ses propres traces. Point sécurité à souligner au jury ;
- consultable et filtrable dans l'admin ;
- export CSV.

Versionnement :
- les objets pédagogiques (missions, scénarios de stress test, actualités) ne se modifient pas en place une fois publiés : toute modification crée une version ;
- les résultats des joueurs référencent la version jouée.

Disproportionné pour un projet étudiant : signature cryptographique ou chaînage par hachage du journal, workflow à quatre yeux (deux admins pour publier), conservation légale définie. Ces options peuvent être citées comme perspectives.

### Gaps
- Aucune source sur une durée de conservation recommandée pour les journaux d'un outil pédagogique. Le RGPD (minimisation, durée limitée) relève d'un autre lot de recherche.
- Fonctionnalités de journaux Moodle (Reports > Logs) non vérifiées dans cette recherche.
