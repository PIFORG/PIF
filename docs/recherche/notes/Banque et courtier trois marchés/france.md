# France / Euronext Paris : relation client, banque (teneur de compte-conservateur) et PSI pour les actions (CTO et PEA)

Notes de recherche, état au 23/12/2026. Certaines pages AMF (amf-france.org) renvoyaient une erreur HTTP 503 pendant la recherche. Les points qui en dépendent sont signalés dans les Gaps.

Légende : **[LÉGAL]** = obligation réglementaire ; **[PRATIQUE]** = pratique de marché ou contractuelle (conditions générales des établissements).

---

## 1. Qui détient les espèces du client ? (compte espèces, TCC, protection des fonds, PEA)

### Takeaway
Le client a un compte-titres (CTO ou PEA) **toujours associé à un compte espèces**. L'établissement qui tient ce compte (banque ou entreprise d'investissement agissant comme teneur de compte-conservateur) porte les achats, ventes, dividendes et frais. Si cet établissement est une **entreprise d'investissement**, elle doit cantonner les fonds des clients : comptes distincts de ses fonds propres, placés « sans délai » auprès d'une banque centrale, d'un établissement de crédit ou d'un fonds monétaire qualifié. Si c'est un **établissement de crédit**, les espèces sont de simples dépôts bancaires, couverts par la garantie des dépôts et non par le cantonnement MiFID.

### Cited Findings
- **[LÉGAL] MiFID II art. 16(8)** : pour les instruments financiers des clients, l'entreprise prend « des dispositions appropriées pour sauvegarder les droits de propriété desdits clients ». Elle ne les utilise pas pour compte propre « sauf consentement exprès des clients ». — [Directive 2014/65/UE, EUR-Lex](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32014L0065)
- **[LÉGAL] MiFID II art. 16(9)** : pour les fonds des clients, l'entreprise prend « des dispositions appropriées pour sauvegarder les droits desdits clients ». Sauf s'il s'agit d'un établissement de crédit, elle doit empêcher que ces fonds servent pour compte propre. — [Directive 2014/65/UE](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32014L0065)
- **[LÉGAL] MiFID II art. 16(10)** : « Une entreprise d'investissement ne conclut pas de contrats de garantie financière avec transfert de propriété » avec des clients de détail. — [Directive 2014/65/UE](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32014L0065)
- **[LÉGAL] Directive déléguée (UE) 2017/593, art. 2(1)** : l'entreprise doit :
  - a) tenir des registres permettant de distinguer les actifs « à tout moment et immédiatement » ;
  - b) tenir ses registres « d'une manière assurant leur fidélité » ;
  - c) faire des rapprochements réguliers avec les tiers détenteurs ;
  - e) détenir les fonds « sur un compte ou des comptes distincts » de ses fonds propres.
  — [Directive déléguée 2017/593, EUR-Lex](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017L0593)
- **[LÉGAL] Directive déléguée 2017/593, art. 4(1)** : « dès leur réception, elles placent sans délai tous les fonds de leurs clients ». Le placement se fait auprès d'une banque centrale, d'un établissement de crédit agréé, d'une banque agréée dans un pays tiers ou d'un « fonds du marché monétaire qualifié ». Les dépôts reçus par un établissement de crédit au sens de la directive 2013/36/UE sont exclus de cette obligation. — [Directive déléguée 2017/593](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017L0593)
- **[LÉGAL] Directive déléguée 2017/593, art. 4(2)-(3)** :
  - L'entreprise doit faire preuve de diligence dans le choix de l'établissement dépositaire et le réexaminer périodiquement.
  - Un placement en fonds monétaire exige le consentement exprès du client.
  - Les dépôts dans des entités du même groupe sont plafonnés à « 20 % » des fonds clients, avec une dérogation possible si ce plafond est disproportionné et que l'autorité est notifiée.
  — [Directive déléguée 2017/593](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017L0593)
- **[LÉGAL] RD 2017/565 art. 47(1)(g)** : l'entreprise qui détient des instruments ou des fonds de clients leur donne « une brève description des mesures qu'elle prend pour assurer leur protection ». Elle mentionne aussi les systèmes d'indemnisation des investisseurs et de garantie des dépôts applicables. — [Règlement délégué 2017/565, EUR-Lex](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017R0565)
- **[LÉGAL] RG AMF, Livre III, titre II, chapitre II (art. 322-1 et s.)** : il régit l'activité de teneur de compte-conservateur. L'art. 322-7 (version du 03/01/2018) rend applicables à tous les TCC, même non-PSI, les articles 26, 30 et 31 du RD 2017/565 et les articles 312-6 à 312-16 du RG AMF. — [AMF, art. 322-7 annoté](https://www.amf-france.org/sites/institutionnel/files/pdf/64833/fr/Article-322-7-en-vigueur-au-20180103_notes.pdf?1769110701) (contenu connu par extrait de recherche ; page indisponible, HTTP 503)
- **[LÉGAL] RG AMF art. 312-7** : les TCC envoient à l'AMF le rapport de leur commissaire aux comptes sur la protection des avoirs en titres financiers de leurs clients. — [AMF, mise en œuvre de l'art. 312-7](https://www.amf-france.org/sites/institutionnel/files/pdf/62874/fr/Mise_en_oeuvre_de_l%27article_312-7_du_reglement_general_relatif_a_l%27envoi_a_l%27Autorite_des_marches_financiers%2C_par_les_teneurs_de_compte_conservateurs%2C_du_rapport_de_leur_commissaire_aux_comptes_sur_la_protection_des_avoirs_en_titres_financiers_de__.pdf?1713506248)
- **[LÉGAL] PEA, art. L221-30 CMF** : le PEA prend la forme d'un compte de titres associé à un compte en espèces, ou d'un contrat de capitalisation chez un assureur.
  - Le plafond des versements en numéraire est de 150 000 € (20 000 € pour un majeur rattaché au foyer fiscal).
  - Le plafond est de 225 000 € cumulés avec le PEA-PME (L221-32-1).
  — [Légifrance L221-30](https://www.legifrance.gouv.fr/codes/id/LEGIARTI000049720217/2024-06-15) ; [Légifrance L221-32-1](https://www.legifrance.gouv.fr/codes/id/LEGIARTI000028406049/2026-08-06)
- **[LÉGAL] PEA, versements et solde** : les versements se font en numéraire et sont portés au compte espèces du plan, qui ne peut pas être débiteur (art. R221-111 CMF, d'après le BOFiP ; version à vérifier). Les gains réalisés dans le plan ne comptent pas comme des versements. — [BOFiP BOI-RPPM-RCM-40-50-20-10](https://bofip.impots.gouv.fr/bofip/1552-PGP)
- **[PRATIQUE] Fortuneo** : le compte espèces (CTO, PEA, PEA-PME) est celui que l'investisseur « peut approvisionner par virement interbancaire, carte bancaire ou par chèque ». C'est aussi celui « sur lequel sont versés les résultats des cessions de titres », ainsi que les coupons et dividendes. — [Fortuneo FAQ](https://www.fortuneo.fr/faq/quelles-sont-les-fonctions-du-compte-espece)

### Inferences
- Modèle fidèle pour le simulateur, à trois acteurs :
  1. le **client** ;
  2. le **teneur de compte-conservateur** (banque), qui tient le compte espèces et le compte-titres ;
  3. le **PSI / courtier**, qui reçoit et transmet l'ordre (RTO) ou l'exécute sur Euronext.
- Chez les courtiers en ligne bancaires (BoursoBank, Fortuneo), le TCC et le PSI sont souvent le même établissement de crédit. Le simulateur peut les fusionner, mais doit garder deux registres distincts (espèces et titres).
- Pour un PEA, le compte espèces ne peut jamais être débiteur. C'est une contrainte dure (pas de découvert). Elle justifie un contrôle de provision strict.

### Gaps
- Le texte actuel complet des art. 322-1 à 322-?? du RG AMF n'a pas pu être lu (amf-france.org en HTTP 503). Le libellé exact des obligations de « restitution » du TCC n'est donc pas cité.
- Le texte exact de l'art. R221-111 CMF (interdiction du solde débiteur du compte espèces PEA) n'a pas été vérifié sur Légifrance : l'information provient du BOFiP.
- Les plafonds de la garantie des dépôts (FGDR) et de la garantie des titres n'ont pas été recherchés.

---

## 2. Cycle de règlement-livraison : T+2 aujourd'hui, T+1 le 11/10/2027. Quand le compte espèces est-il débité ou crédité ?

### Takeaway
Les actions négociées sur Euronext Paris se règlent aujourd'hui à **T+2** (CSDR art. 5(2)). Le règlement (UE) **2025/2075**, publié au JOUE le 14/10/2025, fait passer l'UE à **T+1 le 11 octobre 2027**. En décembre 2026, ESMA et la CSSF jugent le cadre réglementaire « complet ». Pour un particulier, la pratique observée est double :
- le montant d'un achat est **réservé dès la saisie** de l'ordre, ce qui réduit le solde disponible ;
- le débit ou crédit comptable intervient à l'exécution, avec une **date de valeur** liée au dénouement.

Aucune source primaire trouvée ne fixe ce second point de façon uniforme.

### Cited Findings
- **[LÉGAL] Texte de la réforme** : le règlement (UE) 2025/2075 du 8 octobre 2025 modifie le CSDR (909/2014) pour raccourcir le cycle de règlement. Il a été publié au JOUE le 14 octobre 2025. À partir du 11 octobre 2027, les transactions sur valeurs mobilières exécutées sur plate-forme doivent se régler à T+1. Les parts de fonds ne sont pas concernées. — [AMF, dossier « Le règlement-livraison T+1 »](https://www.amf-france.org/fr/actualites-publications/dossiers-thematiques/le-reglement-livraison-t1) ; [Regulation Tomorrow, texte du Conseil](https://www.regulationtomorrow.com/2025/09/council-of-eu-publishes-text-of-draft-regulation-amending-csdr-to-t1-settlement-cycle/) ; [CMS, « Un règlement-livraison à T+1 bientôt applicable »](https://cms.law/en/fra/news-information/un-reglement-livraison-a-t-1-bientot-applicable-dans-l-union-europeenne) (synthèse de recherche ; la page AMF elle-même renvoyait HTTP 503)
- **[LÉGAL] Mesures d'application** : le règlement délégué (UE) 2026/1536 modifie les normes techniques sur la discipline de règlement. Il a été publié au JOUE le 14/10/2026 ; ses articles modifiés s'appliquent pour partie au 7/12/2026. D'autres échéances suivent le 1/07/2027 et le 11/10/2027. — [CSSF, « Plus qu'un an avant le passage au règlement en T+1 »](https://www.cssf.lu/fr/2026/10/plus-quun-an-avant-le-passage-au-reglement-en-t1-le-cadre-reglementaire-est-complet-il-ne-reste-plus-qua-passer-a-laction/) ; [ESMA, « One year to go for T+1 settlement »](https://www.esma.europa.eu/node/235946)
- **[LÉGAL] Discordance de sources** : une fiche pratique de l'AFG présente la date du 14/10/2025 comme celle d'une « proposition ». Les autres sources parlent d'un règlement adopté et publié. — [AFG, fiche T+1](https://www.afg.asso.fr/app/uploads/2025/11/T1-reglement-des-titres-fiche-pratique.pdf)
- **[LÉGAL] Discipline de règlement** : la Banque de France et l'AMF présentent 2026 comme « une année décisive » pour la préparation au T+1. — [Banque de France](https://www.banque-france.fr/fr/actualites/denouement-en-t1-une-annee-decisive)
- **[PRATIQUE] Contrôle et réservation à la saisie** : d'après le médiateur de l'AMF, le teneur de compte contrôle la provision au moment où l'ordre est donné, et non à son exécution. Le contrôle se fait sur le dernier cours connu, dans la limite des liquidités du solde espèces. — [AMF Médiateur, « le cours retenu pour le contrôle de provision ne doit pas être obsolète »](https://www.amf-france.org/fr/le-mediateur/journal-de-bord-du-mediateur/dossiers-du-mois/ordre-de-bourse-le-cours-retenu-pour-le-controle-de-provision-ne-doit-pas-etre-obsolete) (extrait de recherche ; page en HTTP 503 au fetch)
- **[PRATIQUE] Belfius** : la contre-valeur indicative de l'achat est réservée automatiquement sur le compte de liquidation choisi. Si le solde est insuffisant, l'achat ne peut pas être confirmé. — [Belfius](https://www.belfius.be/webapps/fr/selfcare/belfius/ReBel/Ordres-Transactions/Placer-des-ordres/Pourquoi-ne-puis-je-pas-acheter-des-actions,-immédiatement-après-lintroduction-dune-vente-Pourquoi-l)
- **[PRATIQUE] Bolero** : « Si vous avez des ordres en cours, ceux-ci sont déduits du solde disponible ». — [Bolero](https://www.bolero.be/fr/support/questions-frequemment-posees/que-signifie-disponible-pour-negoce)
- **[PRATIQUE] UBS** : la plupart des transactions suivent un cycle T+2, les fonds étant crédités deux jours après l'ordre. — [UBS](https://www.ubs.com/ch/fr/help/e-banking/trading.html)
- **[PRATIQUE] N26** : le produit d'une vente n'est « pas immédiatement disponible » ; un « pouvoir d'achat » permet de réinvestir en attendant. — [N26](https://support.n26.com/fr-fr/application-et-produits/epargne-et-investir/pouvoir-achat-stocks-etfs)

### Inferences
- Modèle recommandé pour le simulateur. Chaque compte espèces affiche au moins trois montants :
  1. **Solde comptable**, ou « solde espèces » ;
  2. **Montant réservé**, ou « en-cours d'ordres », soit la somme des ordres d'achat non exécutés plus une marge de frais ;
  3. **Solde disponible**, qui vaut le solde comptable moins le montant réservé, moins les opérations en attente de dénouement.
- À l'exécution, on passe l'écriture avec deux dates :
  - date d'opération = T ;
  - date de valeur = T+2, puis T+1 à partir du 11/10/2027.
- Le paramètre de cycle doit être configurable (2, puis 1) pour suivre la transition.

### Gaps
- Je n'ai trouvé aucune source primaire, ni conditions générales françaises, fixant explicitement que le compte espèces d'un particulier est débité « en date d'exécution » et « en valeur J+2 ». Les CG BoursoBank n'ont pas été lues en détail : [conditions générales](https://www.boursorama.com/content/pdf/conditions-generales/conditions-generales.pdf).
- Le texte exact de CSDR art. 5(2) (« au plus tard le deuxième jour ouvrable ») n'a pas été re-fetché. L'information vient des sources secondaires ci-dessus.

---

## 3. Contrôle de couverture avant d'accepter un ordre (provision préalable, hors SRD)

### Takeaway
Pour les ordres au comptant, le teneur de compte ou le PSI vérifie la **provision espèces (achat) ou titres (vente) dès la saisie**. Les courtiers français bloquent le montant de l'ordre, souvent majoré d'une marge correspondant aux frais. La base historique est le RG AMF sur le contrôle de la provision, et le dispositif est décrit dans les conditions générales. Je n'ai pas pu confirmer le numéro d'article actuel du RG AMF.

### Cited Findings
- **[LÉGAL / doctrine]** : une analyse AMF de 2003 explique que le PSI transmetteur qui ne tient pas le compte du client doit, avant de transmettre l'ordre, vérifier auprès du TCC l'existence de la couverture requise. — [AMF, « Analyse des rapports spécifiques 2003 : le contrôle de la provision des comptes »](https://www.amf-france.org/sites/institutionnel/files/contenu_simple/rapport_etude_analyse/epargne_prestataire/Analyse%20des%20rapports%20specifiques%202003%20%20le%20controle%20de%20la%20provision%20des%20comptes%20.pdf) (extrait de recherche ; PDF en HTTP 503 ; document ancien citant des articles 517-4 à 517-15 aujourd'hui renumérotés)
- **[LÉGAL] RG AMF art. 322-5-1** : il vise les TCC qui ne fournissent pas de service de réception-transmission ou d'exécution d'ordres, et règle leur traitement des instructions de règlement et de la provision. — [AMF, art. 322-5-1 annoté](https://www.amf-france.org/sites/institutionnel/files/pdf/66777/fr/Article-322-5-1-en-vigueur-au-20180103_notes.pdf?1781758508) (texte non lu, HTTP 503)
- **[PRATIQUE] Médiateur de l'AMF** : dans un dossier, le contrôle s'est fait sur le cours de clôture de la veille augmenté d'une marge de précaution, conformément aux CG de la banque. Le médiateur rappelle qu'un ordre doit pouvoir être annulé ou modifié tant qu'il n'est pas exécuté. — [AMF Médiateur](https://www.amf-france.org/sites/institutionnel/files/pdf/68994/fr/Un_ordre_de_bourse_doit_pouvoir_etre_annule_ou_modifie_tant_qu%27il_n%27est_pas_execute.pdf?1713994306)
- **[PRATIQUE] BoursoBank, compte-titres** : « une marge correspondant à votre tarification est appliquée au montant total de l'ordre ».
  - PEA/PEA-PME actions : la marge s'applique seulement à l'achat.
  - Le blocage est une mesure de sécurité qui ne peut pas être levée.
  - « il conviendra d'alimenter votre solde espèces d'un montant légèrement supérieur à votre ordre ».
  — [BoursoBank, aide en ligne](https://www.boursobank.com/aide-en-ligne/bourse/gestion-du-compte/passage-d-ordre/question/je-souhaite-passer-un-ordre-d-achat-mais-j-ai-le-message-solde-especes-insuffisant-pourquoi-28813483)
- **[PRATIQUE] BoursoBank, coût d'un ordre non exécuté** : passer ou annuler un ordre est gratuit ; seule l'exécution est facturée. — [BoursoBank](https://www.boursobank.com/aide-en-ligne/bourse/comment-gerer-mon-compte-bourse/passage-d-ordre/question/comment-passer-consulter-ou-annuler-un-ordre-en-bourse-198)
- **[PRATIQUE] BNP Paribas** : le montant disponible pour un ordre est calculé à la passation à partir du solde comptable de la veille et des opérations à venir (cartes, prélèvements). — [BNP, aide à la passation d'ordre](https://mabanqueprivee.bnpparibas/rsc/contrib/document/bourse/BNP_Aide_a_la_passation_d_ordre_Pro.pdf)
- **[PRATIQUE] Fortuneo** : le compte espèces sert aussi de base de couverture pour les ordres à effet de levier (SRD). — [Fortuneo](https://www.fortuneo.fr/faq/quelles-sont-les-fonctions-du-compte-espece)

### Inferences
- Règle à implémenter, par type d'ordre :

| Ordre | Contrôle | Réservation | Cas de refus |
|---|---|---|---|
| Achat à cours limité | limite × quantité + frais estimés ≤ solde disponible | bloquée jusqu'à exécution, annulation ou expiration | solde disponible insuffisant |
| Achat au marché | dernier cours connu (ou seuil de réservation) + marge de précaution | idem | idem |
| Vente | titres disponibles non déjà engagés par un autre ordre de vente | quantité de titres | titres insuffisants |

- En PEA, le refus est strict : pas de découvert possible.
- Le SRD est hors périmètre : sa couverture fait l'objet de règles distinctes de type marge ou levier.

### Gaps
- Le numéro et le libellé actuels de l'article du RG AMF imposant la provision préalable des ordres au comptant n'ont pas été confirmés. Les pages AMF étaient indisponibles et le document de 2003 cite une ancienne numérotation.
- Les règles Euronext (Rule Book) sur la couverture n'ont pas été consultées : à ma connaissance, Euronext ne fixe pas de couverture client de détail, qui relève du PSI. Ce point n'est pas vérifié.

---

## 4. Avis d'opéré (RD 2017/565 art. 59), relevés périodiques (art. 63), coûts et frais (art. 50)

### Takeaway
Après chaque exécution, le PSI envoie au client de détail, sur support durable, un avis d'opéré « au plus tard au cours du premier jour ouvrable suivant son exécution ». Son contenu minimal est fixé par l'art. 59(4). Il envoie aussi un relevé des instruments et des fonds au moins une fois par trimestre (art. 63). L'information sur les coûts et frais est donnée ex ante et ex post (art. 50).

### Cited Findings
- **[LÉGAL] Délai, art. 59(1)(b)** : l'avis de confirmation est envoyé « au plus tard au cours du premier jour ouvrable suivant son exécution ». — [RD 2017/565, EUR-Lex](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017R0565)
- **[LÉGAL] Contenu, art. 59(4)** : l'extraction a confirmé les éléments suivants :
  - identification de l'entreprise ;
  - nom ou désignation du client ;
  - jour et heure de négociation ;
  - type d'ordre ;
  - identification de la plate-forme d'exécution ;
  - identification de l'instrument ;
  - indicateur achat/vente ;
  - quantité ;
  - prix unitaire ;
  - prix total ;
  - montant total des commissions et frais ;
  - taux de change en cas de conversion ;
  - mention indiquant si la contrepartie était l'entreprise, une entité de son groupe ou un autre client.

  — [RD 2017/565](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017R0565)
- **[LÉGAL] Relevés, art. 63(1)** : le relevé des instruments et des fonds est adressé « au moins une fois par trimestre », sur support durable.
  - Art. 63(2) : il indique les instruments ou fonds détenus en fin de période, leur usage éventuel en opérations de financement sur titres et leur valeur de marché ou estimée.
  - Il distingue les actifs protégés par MiFID II de ceux qui ne le sont pas.
  — [RD 2017/565](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017R0565)

### Inferences
- L'avis d'opéré du simulateur doit au minimum contenir :
  - les champs de l'art. 59(4) ;
  - les dates de négociation et de valeur (règlement) ;
  - le montant net débité ou crédité sur le compte espèces ;
  - le détail courtage, TTF et autres frais.
- Délai : génération immédiate, au plus tard J+1 ouvré.
- Relevé trimestriel : positions titres et espèces avec valorisation ; on peut le générer à la fin de chaque trimestre du calendrier de jeu.

### Gaps
- Je crois que l'art. 59(4) comprend aussi un point sur les responsabilités du client quant au règlement (délai de paiement ou de livraison, coordonnées de compte), ainsi qu'un point sur la nature de l'ordre s'il ne s'agit pas d'un achat ou d'une vente. L'extraction ne les a pas restitués explicitement : à vérifier dans le texte EUR-Lex avant de les citer comme obligation.
- Le libellé de l'**art. 50** (coûts et frais : information ex ante, relevé ex post au moins annuel, agrégation, illustration de l'effet cumulé sur le rendement) n'a pas pu être extrait : la page EUR-Lex est trop longue pour l'outil. Le contenu indiqué ici entre parenthèses est de mémoire et non sourcé.

---

## 5. Flux sur le compte espèces : dépôts et retraits, dividendes, courtage, TTF

### Takeaway
Tous les flux espèces liés aux titres passent par le compte espèces associé :
- versements (virement, carte, chèque) et retraits ;
- débit des achats, frais inclus ;
- crédit des ventes ;
- crédit des coupons et dividendes ;
- débit des frais ;
- débit de la **TTF** sur les achats d'actions françaises éligibles.

Le taux de la TTF est de **0,4 %** depuis la loi de finances 2025 (0,3 % auparavant). Elle est due par le PSI qui exécute l'ordre ou reçoit l'ordre de l'acquéreur final, refacturée au client, et généralement acquittée via un adhérent d'Euroclear France.

### Cited Findings
- **[LÉGAL] TTF, redevable (CGI art. 235 ter ZD, VI)** : la taxe est due par le PSI qui exécute des ordres d'achat pour le compte de tiers ou achète pour compte propre, quel que soit son lieu d'établissement.
  - Si plusieurs PSI interviennent, c'est le premier qui reçoit l'ordre de l'acquéreur final qui la liquide (VI, al. 2).
  - Sans PSI, c'est l'établissement teneur du compte-conservation qui la doit (VI, al. 3).
  — [BOFiP BOI-TCA-FIN-10-30](https://bofip.impots.gouv.fr/doctrine/BOI-TCA-FIN-10-30) ; [BOFiP 7575-PGP](https://bofip.impots.gouv.fr/bofip/7575-PGP)
- **[LÉGAL] TTF, taux** : le taux est porté à 0,4 % par la loi n° 2025-127 du 14 février 2025, art. 98. Une source secondaire indique une application à compter du 1er avril 2025. — [Legifiscal, TTF](https://www.legifiscal.fr/patrimoine-placements/taxe-transactions-financieres.html) ; [CGI commenté, art. 235 ter ZD](https://advizexperts.fr/code-general-impots/article-235-ter-zd-cgi-taxe-transactions-financieres/)
- **[LÉGAL] TTF, exigibilité et paiement** :
  - La taxe est exigible le premier jour du mois suivant le fait générateur (IV).
  - Le redevable peut opter pour un paiement par l'intermédiaire d'un adhérent du dépositaire central (Euroclear France), en informant le Trésor avant le 1er novembre. L'option vaut un an et se renouvelle tacitement.
  — [BOFiP BOI-TCA-FIN-10-30](https://bofip.impots.gouv.fr/doctrine/BOI-TCA-FIN-10-30)
- **[LÉGAL / secondaire] Rôle d'Euroclear** : selon un exposé d'amendement parlementaire, le dépositaire central assure le recouvrement et transmet le produit de la taxe au Trésor. Ce n'est pas une source fiscale officielle. — [Assemblée nationale, amendement](https://www.assemblee-nationale.fr/dyn/17/amendements/1906A/AN/2523.pdf)
- **[PRATIQUE] Flux du compte espèces chez Fortuneo** : approvisionnement par virement, carte ou chèque ; crédit des cessions, coupons et dividendes. — [Fortuneo](https://www.fortuneo.fr/faq/quelles-sont-les-fonctions-du-compte-espece)
- **[PRATIQUE] Courtage** : il n'est facturé qu'à l'exécution, jamais à la passation ou à l'annulation (BoursoBank). — [BoursoBank](https://www.boursobank.com/aide-en-ligne/bourse/comment-gerer-mon-compte-bourse/passage-d-ordre/question/comment-passer-consulter-ou-annuler-un-ordre-en-bourse-198)
- **[LÉGAL] PEA** : les versements se font uniquement en numéraire, dans la limite du plafond de 150 000 €. Les dividendes et plus-values restent dans le plan et ne comptent pas comme versements. — [BOFiP BOI-RPPM-RCM-40-50-20-10](https://bofip.impots.gouv.fr/bofip/1552-PGP)

### Inferences
- Journal des mouvements espèces (cash entries) à typer : `DEPOT`, `RETRAIT`, `ACHAT` (débit brut), `VENTE` (crédit brut), `COURTAGE`, `TTF`, `DIVIDENDE` (net de prélèvements le cas échéant), `FRAIS_TENUE`.
  - Chaque mouvement porte une date d'opération et une date de valeur.
  - Il référence l'ordre ou l'exécution (avis d'opéré).
- TTF : 0,4 % du prix d'acquisition, uniquement à l'**achat** d'actions françaises entrant dans le champ (capitalisation supérieure à 1 Md€). Elle est débitée au client avec l'achat ; le PSI la reverse ensuite au Trésor via Euroclear le mois suivant.
- PEA : interdire les versements au-delà du plafond et les dépôts de titres. Le PEA ne peut porter que des espèces versées.

### Gaps
- Le seuil de capitalisation de la TTF (1 Md€) et la liste annuelle des sociétés concernées (publiée par l'administration fiscale) n'ont pas été re-vérifiés dans cette session.
- La procédure Euroclear exacte (déclaration mensuelle via un adhérent) n'a pas été lue sur euroclear.com.
- La fiscalité des dividendes en CTO (PFU, prélèvement à la source de 12,8 % + PS) n'a pas été recherchée.

---

## 6. Conservation des enregistrements (MiFID II art. 16(6)-(7), RD 2017/565 art. 72-76) et RGPD

### Takeaway
L'entreprise d'investissement enregistre tout service fourni et toute transaction, ainsi que chaque ordre client « immédiatement » (art. 74). Les enregistrements de conversations et communications sont conservés **5 ans**, et jusqu'à **7 ans** sur demande de l'autorité. Ils sont stockés sur un support inaltérable qui permet de « reconstituer chaque étape essentielle » du traitement d'une transaction. Le RGPD s'applique aux données clients. La base légale est l'obligation légale (MiFID, LCB-FT) ou le contrat ; la durée de conservation est alignée sur ces obligations ; la sécurité relève de l'art. 32.

### Cited Findings
- **[LÉGAL] MiFID II art. 16(6)** : « Toute entreprise d'investissement veille à conserver un enregistrement de tout service fourni » et de toute transaction, de façon à permettre le contrôle par l'autorité compétente. — [Directive 2014/65/UE](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32014L0065)
- **[LÉGAL] MiFID II art. 16(7)** : « Les enregistrements incluent l'enregistrement des conversations téléphoniques ou des communications électroniques » relatives aux transactions. Ils sont « conservés pendant cinq ans », et sur demande de l'autorité « pendant une durée pouvant aller jusqu'à sept ans ». — [Directive 2014/65/UE](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32014L0065)
- **[LÉGAL] RD 2017/565 art. 72** : le support doit permettre à l'autorité de « reconstituer chaque étape essentielle du traitement de chaque transaction ». Les enregistrements ne doivent pas pouvoir être altérés. Cet article ne fixe pas lui-même de durée. — [RD 2017/565](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017R0565)
- **[LÉGAL] RD 2017/565 art. 73** : les enregistrements des droits et obligations de l'entreprise et du client sont conservés « au moins sur la durée de la relation avec le client ». — [RD 2017/565](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017R0565)
- **[LÉGAL] RD 2017/565 art. 74** : pour chaque ordre initial d'un client, l'entreprise « enregistre immédiatement et tient à la disposition de l'autorité compétente » les informations de l'annexe IV, section 1. — [RD 2017/565](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017R0565)
- **[LÉGAL] RD 2017/565 art. 75** : juste après l'exécution d'un ordre, l'entreprise enregistre les informations de l'annexe IV, section 2 (transactions et traitement des ordres). — [RD 2017/565](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017R0565)
- **[LÉGAL] RD 2017/565 art. 76** : les enregistrements de conversations sont disponibles « pendant cinq ans » et, sur demande de l'autorité, « pendant sept ans », à compter de leur création (§11). Ils sont stockés sur support durable, sous une forme qui interdit de modifier ou d'effacer l'original. — [RD 2017/565](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32017R0565)
- **[LÉGAL] RGPD, règlement (UE) 2016/679** :
  - art. 6(1)(b)-(c) : licéité du traitement nécessaire à l'exécution du contrat ou au respect d'une obligation légale ;
  - art. 5(1)(e) : limitation de la conservation ;
  - art. 32 : « mesures techniques et organisationnelles appropriées afin de garantir un niveau de sécurité adapté au risque », par exemple pseudonymisation, chiffrement, capacité à garantir confidentialité, intégrité et disponibilité, tests réguliers.
  — [Règlement (UE) 2016/679, EUR-Lex](https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:32016R0679) (texte de référence ; formulations rappelées de mémoire, non re-fetchées dans cette session)

### Inferences
Pour le simulateur, et pour la soutenance (sécurité des données utilisateurs et des flux) :
- **Journal d'ordres append-only (inaltérable)** :
  - horodatage à la réception, à la transmission, à l'exécution et à l'annulation ;
  - identifiant client, instrument, sens, quantité, type, limite, validité ;
  - statut et motif de refus (provision insuffisante).
  - Cela correspond à l'esprit des art. 72, 74 et 75 : reconstituer chaque étape.
- **Journal espèces append-only** : pas d'UPDATE ni de DELETE ; les corrections se font par écritures de contre-passation.
  - Rapprochement périodique entre la somme des mouvements et le solde (esprit de la directive 2017/593, art. 2(1)(c)).
- **Conservation** : 5 ans pour les ordres et transactions ; données de relation client pendant la durée de la relation plus 5 ans. Une purge ou anonymisation au-delà répond au RGPD art. 5(1)(e).
- **Sécurité (RGPD art. 32)** :
  - chiffrement en transit (TLS) et au repos des données sensibles ;
  - hachage des mots de passe ;
  - contrôle d'accès par rôles (client, banque, courtier, admin) ;
  - journal d'audit des accès ;
  - séparation des registres espèces et titres.

### Gaps
- La durée générale de 5 ans pour les données relatives à tous les ordres et transactions figure, à ma connaissance, à l'**art. 25(1) MiFIR (règlement 600/2014)**. Je ne l'ai pas vérifiée dans cette session : à confirmer avant citation.
- Le détail des champs de l'annexe IV (sections 1 et 2) du RD 2017/565 n'a pas été extrait.
- Les recommandations CNIL spécifiques au secteur bancaire (référentiels, durées LCB-FT de 5 ans après la fin de la relation, art. L561-12 CMF) n'ont pas été consultées dans cette session.
