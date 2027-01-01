# Marché français (Euronext Paris) : mécanismes de négociation et règles investisseur à reproduire dans le simulateur

Notes de recherche, état décembre 2026. Les manuels de négociation Euronext (Trading Manual, Notice 4-01) ont été téléchargés en PDF mais n'ont pas pu être lus (aucun extracteur PDF disponible). Les points qui en dépendent, surtout l'algorithme exact du fixing, sont donc signalés en « Gaps ».

## 1. Calendrier et phases de négociation (actions en continu CAC 40 / SBF 120 et groupes « fixing »)

### Takeaway
Les actions en continu suivent cette journée : pré-ouverture à 07:15, fixing d'ouverture à 09:00, continu de 09:00 à 17:30, pré-clôture de 17:30 à 17:35, fixing de clôture à 17:35, puis « trading at last » (TAL) au cours de clôture de 17:35 à 17:40. Les valeurs peu liquides sont cotées au double fixing, à 11:30 et 16:30. La Bourse est fermée cinq jours en 2026 et ouvre deux demi-journées.

### Cited Findings
- La Bourse de Paris cote en continu de 9h00 à 17h30. La pré-ouverture commence à 7h15 et le fixing de clôture couvre 17h30 à 17h35. Le Trading at Last va de 17h35 à 17h40 et n'exécute qu'au cours de clôture — [newtrading.fr](https://newtrading.fr/ouverture-bourse-paris/)
- Un courtier reproduit le tableau Euronext pour le groupe principal : pré-ouverture 07:15, fixing 09:00, pré-ouverture(2) 17:30, fixing(2) 17:35, session(2) = TAL, clôture et arrêt 17:40. Une autre colonne, qui correspond au double fixing, donne : pré-ouverture 07:15, fixing 11:30, pré-ouverture(2) 12:00, fixing(2) 16:30, arrêt 17:00. Deux colonnes supplémentaires donnent un fixing à 09:05 ou 12:00 avec fin à 17:30. La correspondance colonnes/groupes est ambiguë sur la page — [Keytrade Bank, Transaction rules Paris](https://www.keytradebank.be/en/transaction-rules-paris)
- Le Trading Manual Euronext découpe la journée en : Pre-opening (accumulation des ordres), Opening auction, continu, pre-closing, Closing auction, Trading-at-last et after-hours (TAH). Il prévoit aussi un segment « auction-only » avec son propre TAL — [Euronext Trading Manual 2020](https://www.euronext.com/sites/default/files/2020-11/Trading%20Manual_EN_2020_11_30.pdf)
- Jours fermés en 2026 à Paris : 1er janvier, 3 avril (Vendredi saint), 6 avril (lundi de Pâques), 1er mai et 25 décembre. Demi-séances les 24 et 31 décembre. L'Ascension (14 mai) et le lundi de Pentecôte (25 mai) sont des jours ouvrés. En 2027 : fermeture les 1er janvier, 26 et 29 mars, demi-séances les 24 et 31 décembre, sans TAH ces jours-là — [Euronext Trading Hours & Holidays](https://www.euronext.com/en/trade/trading-hours-holidays)
- Lors des demi-séances, la clôture intervient vers 14:05 au plus tard (notice de 2020) — [Euronext notice 2020](https://connect2.euronext.com/sites/default/files/documentation/projects-notices/ON20201124CADE%20Trading%20Hours%20Euronext%20Cash%20and%20Derivatives%20Markets%2023%20December%202020%20to%204%20January%202021_0.pdf)
- Le tableau officiel des horaires du marché au comptant est publié sous forme de fichier Excel (euronext.com/en/media/1927/download). Je n'ai pas pu le lire — [Euronext](https://www.euronext.com/en/trade/trading-hours-holidays)

### Inferences
- Pour le simulateur, on peut retenir la machine à états suivante : `PRE_OPEN (07:15–09:00) → OPENING_AUCTION (09:00, uncrossing) → CONTINUOUS (09:00–17:30) → PRE_CLOSE (17:30–17:35) → CLOSING_AUCTION (17:35) → TRADING_AT_LAST (17:35–17:40) → CLOSED`. Pour les valeurs au double fixing : `PRE_OPEN 07:15 → AUCTION 11:30 → PRE_OPEN 12:00 → AUCTION 16:30 → (TAL) → CLOSED 17:00`. Ce double fixing est la grande différence avec la BVMT, et il permet de montrer au jury deux modes de cotation.
- En accéléré (une journée simulée en quelques minutes), il suffit de conserver l'ordre des phases et les proportions.

### Gaps
- Les horaires exacts du double fixing n'ont pas été confirmés sur une source primaire Euronext lisible (fichier Excel non lu). Euronext applique aussi une légère randomisation de l'heure d'uncrossing (quelques secondes), mais je n'en ai trouvé aucune confirmation sourcée.

## 2. Carnet d'ordres central (Optiq) : priorité prix-temps et détermination du prix de fixing

### Takeaway
En continu, le carnet est apparié selon la priorité prix puis temps. Au fixing, le prix d'équilibre est celui qui maximise le volume échangé. Les critères de départage (plus faible déséquilibre, pression du marché, proximité du prix de référence) relèvent de la pratique standard des enchères européennes mais n'ont pas pu être vérifiés mot pour mot dans le manuel Euronext.

### Cited Findings
- Un document Euronext indique qu'à 9h00 « l'ordinateur procède à la confrontation de tous les ordres enregistrés » pour déterminer le prix d'équilibre, celui qui permet l'échange du plus grand volume. Pendant la pré-ouverture, les ordres s'accumulent sans aucune transaction — [ordresbourse nov2001 (doc Euronext, via Selectra)](https://selectra.info/sites/selectra.info/files/pdf/ordresbourse_nov2001.pdf)
- La littérature académique sur les enchères d'actions européennes définit le prix indicatif comme celui qui maximise le volume apparié puis minimise le déséquilibre résiduel (surplus) — [arXiv 2401.06724, Equity auction dynamics](https://arxiv.org/html/2401.06724v2)
- Le Trading Manual consacre des sections au « Maximum Execution Principle », à la « Determination of prices… during an UNCROSSING » et au « Reference Price ». Le cours d'ouverture est le dernier cours théorique d'ouverture calculé avant l'appariement. Sans prix au fixing de clôture, le cours de clôture est le dernier cours traité de la séance — [Euronext Trading Manual 2019](https://www.euronext.com/sites/default/files/2019-12/Trading%20Manual_EN_2019_06_04.pdf) ; [copie Scribd d'un ancien manuel](https://www.scribd.com/document/471878425/EURONEXT-Trading-Manual)
- Les ordres « Auction Volume Discovery » (AVD), non affichés, s'exécutent au prix d'ouverture ou de clôture sans participer à sa détermination — [Euronext AVD](https://www.euronext.com/en/trading/trading-services/auction-volume-discovery-avd)
- L'AMF a publié une fiche pédagogique sur les règles de priorité d'exécution des ordres — [AMF, « Un ordre de bourse peut en cacher un autre »](https://www.amf-france.org/sites/institutionnel/files/pdf/60305/fr/Attention_%21_Un_ordre_de_bourse_peut_en_cacher_un_autre__qu%27en_est-il_des_regles_de_priorite_d%27execution_des_ordres_.pdf?1779119592)

### Inferences
- Algorithme d'uncrossing recommandé, qui reprend la pratique standard compatible avec les sources ci-dessus :
  1. Pour chaque prix candidat (les limites présentes dans le carnet), calculer le volume exécutable = min(demande cumulée ≥ p, offre cumulée ≤ p). Garder le ou les prix qui le maximisent.
  2. En cas d'égalité, garder le prix au plus faible surplus |demande − offre|.
  3. Si l'égalité persiste, appliquer la pression du marché : surplus acheteur → prix le plus haut, surplus vendeur → prix le plus bas.
  4. Si l'égalité persiste encore, prendre le prix le plus proche du prix de référence (dernier cours ou clôture de la veille).
  5. Pendant la pré-ouverture, publier en temps réel le « cours théorique d'ouverture » (TOP) et son volume. C'est très parlant visuellement pour un jury.
- En continu : un ordre entrant s'exécute contre la meilleure limite opposée. Au sein d'une même limite, l'ordre arrivé le premier est servi en premier (FIFO). Le reste de l'ordre entrant est inscrit dans le carnet, sauf pour un ordre IOC ou FOK.

### Gaps
- Je n'ai pas pu vérifier dans le texte du Trading Manual Optiq l'ordre exact des critères 2 à 4, ni la définition précise du prix de référence. Les PDF sont téléchargés mais non lisibles : euronext.com/sites/default/files/2022-11/Notice 4-01 Trading Manual 28 November.pdf.

## 3. Types d'ordres et validités (noms français)

### Takeaway
Les ordres disponibles pour les particuliers sont : à cours limité, au marché, à la meilleure limite (équivalent du « market to limit » Euronext), à seuil de déclenchement (stop), à plage de déclenchement (stop limit), iceberg, et parfois stop suiveur chez certains courtiers. Côté validité : jour, à date déterminée (GTD), à révocation (GTC, au plus un an). L'ordre « tout ou rien » n'existe plus sur Euronext.

### Cited Findings
- **À cours limité** : l'investisseur fixe un prix maximum à l'achat ou minimum à la vente. C'est l'ordre le plus utilisé — [AMF](https://www.amf-france.org/fr/espace-epargnants/comprendre-les-marches-financiers/les-ordres-de-bourse/choisir-et-passer-un-ordre-de-bourse-ce-quil-faut-savoir) ; [ABC Bourse](https://www.abcbourse.com/apprendre/2_les_ordres_de_bourse1.html)
- **Au marché** : ordre sans limite de prix, prioritaire. Il garantit la quantité mais pas le prix — [AMF](https://www.amf-france.org/fr/espace-epargnants/comprendre-les-marches-financiers/les-ordres-de-bourse/choisir-et-passer-un-ordre-de-bourse-ce-quil-faut-savoir)
- **À la meilleure limite** : ordre sans prix qui devient, en séance, un ordre limité à la meilleure limite opposée au moment de son entrée dans le carnet — [Fortuneo](https://www.fortuneo.fr/faq/quels-sont-les-differents-types-dordres-en-bourse) ; [La Banque Postale](https://www.labanquepostale.fr/particulier/faq-centre-aide/epargne/investissements/investir-en-bourse/differents-types-ordre.html)
- **À seuil de déclenchement** : une fois le seuil atteint, l'ordre devient un ordre au marché. **À plage de déclenchement** : il faut un seuil et une limite. Une fois déclenché, l'ordre devient un ordre limité et peut n'être exécuté que partiellement — [Boursorama, guide des ordres](https://www.boursorama.com/pub/banque/nl/Les_ordres_de_Bourse-Le_Guide.pdf) ; [SG](https://particuliers.sg.fr/epargner-placer-son-argent/les-cles-de-l-epargne/choisir-type-d-ordre-a-placer-en-bourse)
- Détails courtier (Keytrade, Paris) :
  - Le stop limit exige un écart stop/limite multiple de 0,1, avec un minimum de 0,1.
  - Le stop suiveur (trailing stop) n'est pas disponible sur les warrants et turbos.
  - L'iceberg doit afficher au moins 10 fois l'unité minimale et n'existe qu'en ordre limité.
  - Le « stop on quote » est réservé aux warrants et turbos : il se déclenche sur la fourchette du teneur de marché.
  - Euronext n'autorise plus l'ordre All Or None.
  - Validité : « Jour » ; « GTC » valable 365 jours.
  - [Keytrade Bank](https://www.keytradebank.be/en/transaction-rules-paris)
- L'AMF exige que tout ordre précise son type, sa limite éventuelle et sa durée de validité — [AMF](https://www.amf-france.org/fr/espace-epargnants/comprendre-les-marches-financiers/les-ordres-de-bourse/choisir-et-passer-un-ordre-de-bourse-ce-quil-faut-savoir)

### Inferences
- Liste minimale à implémenter, avec les libellés français pour l'interface : `LIMIT` (à cours limité), `MARKET` (au marché), `MARKET_TO_LIMIT` (à la meilleure limite), `STOP` (à seuil de déclenchement), `STOP_LIMIT` (à plage de déclenchement), `ICEBERG` (quantité affichée < quantité totale ; chaque nouvelle tranche perd la priorité temps). Validités : `DAY` (jour), `GTD` (à date déterminée), `GTC` (à révocation, 1 an max), `IOC`/`FOK` (exécuter et annuler, tout ou rien immédiat), et une validité « valable pour le fixing » (VFA/VFC). Ces deux dernières familles sont classiques sur Optiq mais n'ont pas été sourcées ici.
- Un ordre au marché pendant la pré-ouverture est prioritaire au fixing. Il est bon de le montrer, ainsi que le risque d'exécution à un prix défavorable.

### Gaps
- La liste officielle des validités Optiq (VFA = Valid For Auction, VFC = Valid For Closing, GTD, etc.) n'a pas été confirmée sur une source primaire lisible.

## 4. Pas de cotation (tick sizes, régime MiFID II)

### Takeaway
Le pas de cotation dépend de deux choses : la tranche de liquidité de l'action (6 bandes, selon le nombre moyen de transactions quotidiennes, ADNT) et le prix de l'ordre. Le tableau complet ci-dessous (Règlement délégué UE 2017/588, RTS 11) peut être codé tel quel.

### Cited Findings
- Tableau de l'annexe du Règlement délégué (UE) 2017/588. Bandes de liquidité selon l'ADNT : B1 0–10, B2 10–80, B3 80–600, B4 600–2 000, B5 2 000–9 000, B6 ≥ 9 000 — [legislation.gov.uk, copie de l'annexe 2017/588](https://www.legislation.gov.uk/eur/2017/588/annex)

| Prix (€) | B1 | B2 | B3 | B4 | B5 | B6 |
|---|---|---|---|---|---|---|
| 0–0,1 | 0,0005 | 0,0002 | 0,0001 | 0,0001 | 0,0001 | 0,0001 |
| 0,1–0,2 | 0,001 | 0,0005 | 0,0002 | 0,0001 | 0,0001 | 0,0001 |
| 0,2–0,5 | 0,002 | 0,001 | 0,0005 | 0,0002 | 0,0001 | 0,0001 |
| 0,5–1 | 0,005 | 0,002 | 0,001 | 0,0005 | 0,0002 | 0,0001 |
| 1–2 | 0,01 | 0,005 | 0,002 | 0,001 | 0,0005 | 0,0002 |
| 2–5 | 0,02 | 0,01 | 0,005 | 0,002 | 0,001 | 0,0005 |
| 5–10 | 0,05 | 0,02 | 0,01 | 0,005 | 0,002 | 0,001 |
| 10–20 | 0,1 | 0,05 | 0,02 | 0,01 | 0,005 | 0,002 |
| 20–50 | 0,2 | 0,1 | 0,05 | 0,02 | 0,01 | 0,005 |
| 50–100 | 0,5 | 0,2 | 0,1 | 0,05 | 0,02 | 0,01 |
| 100–200 | 1 | 0,5 | 0,2 | 0,1 | 0,05 | 0,02 |
| 200–500 | 2 | 1 | 0,5 | 0,2 | 0,1 | 0,05 |
| 500–1 000 | 5 | 2 | 1 | 0,5 | 0,2 | 0,1 |
| 1 000–2 000 | 10 | 5 | 2 | 1 | 0,5 | 0,2 |
| 2 000–5 000 | 20 | 10 | 5 | 2 | 1 | 0,5 |
| 5 000–10 000 | 50 | 20 | 10 | 5 | 2 | 1 |
| 10 000–20 000 | 100 | 50 | 20 | 10 | 5 | 2 |
| 20 000–50 000 | 200 | 100 | 50 | 20 | 10 | 5 |
| ≥ 50 000 | 500 | 200 | 100 | 50 | 20 | 10 |

- La bande dépend de l'ADNT sur le marché le plus pertinent, et la tranche de prix dépend du prix de l'ordre — [FCA handbook, art. 6 RTS 11](https://www.handbook.fca.org.uk/techstandards/MIFID-MIFIR/2017/reg_del_2017_588_oj/006.html)
- La liquidité est recalculée chaque année (moyenne de transactions par jour). Les pas suivent la séquence 1-2-5 — [ESMA briefing 2015/1468](https://www.esma.europa.eu/sites/default/files/library/2015/11/2015-1468_trading_venue_briefing.pdf)
- Note : la copie britannique est marquée « revoked » pour le Royaume-Uni (post-Brexit). Le règlement reste applicable dans l'UE — [legislation.gov.uk](https://www.legislation.gov.uk/eur/2017/588/annex) ; [EUR-Lex](https://eur-lex.europa.eu/eli/reg_del/2017/588/oj/eng)

### Inferences
- Exemple : une action du CAC 40 très liquide (bande 6) cotant 150 € a un pas de 0,02 € ; à 30 €, le pas est de 0,005 €. Une petite valeur au double fixing (bande 1) à 30 € a un pas de 0,2 €. Au moment du choix du marché, il suffit de stocker `liquidityBand` par instrument.

### Gaps
- Le site n'a pas été vérifié pour la bande effectivement attribuée à chaque valeur du CAC 40 (Euronext publie les bandes). On sait par ailleurs que la plupart des valeurs du CAC 40 sont en bande 6, mais ce point n'est pas sourcé ici.

## 5. Interruptions de volatilité : seuils de réservation statiques et dynamiques

### Takeaway
Pour les valeurs du CAC 40, le seuil dynamique est de ±3 % autour du dernier cours et le seuil statique de ±8 % autour du cours d'ouverture (ou de la clôture de la veille). Pour les autres actions, ces seuils passent à ±5 % et ±10 %. Un franchissement provoque une « réservation » d'au moins 3 minutes : la valeur repasse en phase d'accumulation puis en fixing. Une réservation statique consécutive dans le même sens dure au moins 10 minutes pour le CAC 40. Je n'ai trouvé aucun coupe-circuit à l'échelle du marché entier pour les actions.

### Cited Findings
- Tableau Euronext pour le marché au comptant :

| Catégorie | Seuil dynamique | Seuil statique | Réservation minimale | Réservation consécutive même sens |
|---|---|---|---|---|
| Valeurs AEX, BEL 20, CAC 40, ISEQ 20, PSI 20 | ±3 % | ±8 % | 3 min | dynamique : N/A ; statique : 10 min |
| Autres actions | ±5 % | ±10 % | 3 min | non précisé |

  — [Euronext, Trading safeguards](https://www.euronext.com/en/trading/market-quality/trading-safeguards-euronext-markets)
- Prix de référence dynamique = dernier cours traité, mis à jour à chaque transaction. Prix de référence statique = cours d'ouverture du jour si la valeur a coté, sinon dernier cours de référence de la veille ; il ne change que par une intervention de Market Operations. Seuils dynamiques et statiques forment les 1re et 2e couches du mécanisme de coupe-circuit — [Euronext, Trading safeguards](https://www.euronext.com/en/trading/market-quality/trading-safeguards-euronext-markets)
- Côté courtier : un ordre limité hors seuil déclenche un avertissement mais peut être confirmé. Un ordre au marché peut s'exécuter hors seuil. Les fixings, ETF et trackers n'ont pas de « collar » chez ce courtier — [Keytrade Bank](https://www.keytradebank.be/en/transaction-rules-paris)
- La page Euronext ne mentionne aucun coupe-circuit de marché entier — [Euronext, Trading safeguards](https://www.euronext.com/en/trading/market-quality/trading-safeguards-euronext-markets)

### Inferences
- Implémentation : avant chaque exécution en continu, vérifier que le prix reste dans [ref_dyn × (1 ± 3 %)] et [ref_stat × (1 ± 8 %)]. Sinon, passer la valeur en état `RESERVED_UP`/`RESERVED_DOWN`, accumuler les ordres pendant au moins 3 minutes (accéléré en simulation), faire un uncrossing, puis revenir au continu. Les termes « réservée à la hausse/baisse » sont des marqueurs forts de crédibilité pour un jury français.
- C'est une différence nette avec la BVMT (seuils journaliers fixes). Le simulateur peut montrer les deux philosophies.

### Gaps
- La règle d'élargissement des seuils après réservation et la gestion des seuils pendant les fixings n'ont pas été trouvées en détail.

## 6. Règlement-livraison (T+2 → T+1), TTF et frais de courtage

### Takeaway
Le règlement-livraison est aujourd'hui à T+2. L'UE passe à T+1 le **11 octobre 2027**, et le cadre réglementaire est finalisé. La TTF française est de **0,4 %** du prix d'acquisition depuis le 1er avril 2025. Elle vise les actions de sociétés françaises cotées sur un marché réglementé dont la capitalisation dépasse 1 Md€ au 1er décembre de l'année précédente : 121 sociétés pour 2027. Le courtage particulier pour un ordre de 1 000 € coûte d'environ 1 € (néo-courtier) à environ 6,50 € (banque de réseau).

### Cited Findings
- Euronext (Bruxelles, Amsterdam, Paris) règle à J+2 — [Keytrade Bank](https://www.keytradebank.be/en/transaction-rules-paris)
- Le passage de T+2 à T+1 a été adopté par modification du règlement CSDR (accord politique de juin 2025). La date cible est le 11 octobre 2027. Le règlement délégué (UE) 2026/1536 (RTS discipline de règlement) a été publié le 14 octobre 2026. Selon l'ESMA, à un an de l'échéance, le cadre est complet — [ESMA, One year to go for T+1](https://esma.europa.eu/press-news/esma-news/one-year-go-t1-settlement-regulatory-framework-complete-now-lets-make-it) ; [Commission européenne](https://finance.ec.europa.eu/news/shorter-settlement-cycle-2025-07-03_en) ; [Euronext T+1 programme](https://www.euronext.com/en/regulation/t1-programme)
- TTF (art. 235 ter ZD du CGI) :
  - Taux : 0,4 % pour les acquisitions depuis le 1er avril 2025 (art. 98 LF 2025 ; 0,3 % auparavant).
  - Conditions cumulatives : titre admis sur un marché réglementé, siège social en France, capitalisation > 1 Md€ au 1er décembre de l'année précédente.
  - Assiette : le prix d'acquisition. Exonérations : émissions primaires, tenue de marché, opérations intragroupe, épargne salariale.
  - Liste au 1er décembre 2026 : 121 sociétés. Entrées : Derichebourg, FREY, Maurel & Prom, Medincell, Nanobiotix, Soitec, Vetoquinol. Sorties : Altamir, Compagnie des Alpes, Eramet, Mercialys, Neurones, Tarkett, Wavestone.
  - [Legifiscal](https://www.legifiscal.fr/actualites-fiscales/4794-taxe-transactions-financieres-liste-societes-concernees-1er-decembre-2026.html) ; [BOFiP BOI-ANNX-000467-20261216](https://bofip.impots.gouv.fr/bofip/9789-PGP.html/identifiant=BOI-ANNX-000467-20261216) ; [BOFiP ACTU-2026-00186](https://bofip.impots.gouv.fr/bofip/15254-PGP.html/ACTU-2026-00186)
- Un amendement portant la TTF à 0,5 % a été voté le 2 novembre 2026. Il est tombé avec le rejet de la première partie du PLF 2027 le 4 novembre 2026, et le taux reste donc à 0,4 % — [Mediaterranee](https://www.mediaterranee.com/2422026-taxe-sur-les-transactions-financieres-121-actions-taxees-04.html). À revérifier selon l'issue finale de la loi de finances 2027.
- Courtage : selon une étude AMF du 27 avril 2026 rapportée par la presse, un ordre de 1 000 € coûte d'environ 1,50 € (néo-courtier) à environ 6,50 € (banque de réseau). Exemples : Trade Republic 1 € fixe ; Bourse Direct 1,90 € (500–1 000 €) ; Fortuneo 0,05 % avec minimum de 3 € (selon l'offre) ; BoursoBank de 0,50 € à 1,99 €, ou 5 € selon la formule. En PEA, les frais d'ordre en ligne sont plafonnés à 0,5 % — [MoneyVox](https://www.moneyvox.fr/bourse/frais-courtage.php) ; [Toutsurmesfinances 2026](https://www.toutsurmesfinances.com/actualites/a/frais-de-courtage-en-bourse-ce-que-facturent-banques-courtiers-en-ligne-et-neo-brokers-en-2026) ; [Sinvestir](https://sinvestir.fr/comparatif-courtiers-en-bourse-en-ligne)

### Inferences
- Modèle de coût suggéré par ordre exécuté :
  - courtage = max(minimum, taux × montant), paramétrable avec un profil « néo-courtier » et un profil « banque » ;
  - TTF de 0,4 % à l'achat seulement, pour les valeurs françaises de plus de 1 Md€ (marquer `ttfEligible` par instrument) ;
  - règlement : afficher « date de règlement-livraison = J+2 ouvrés », en prévoyant un paramètre T+1 pour la bascule d'octobre 2027. Le jury peut juger positivement cette actualité réglementaire.

### Gaps
- Je n'ai trouvé aucune source sur l'exonération des opérations intrajournalières (achat-revente dans la journée sans transfert de propriété au dénouement). C'est la pratique connue, mais elle n'est pas vérifiée ici : à confirmer dans BOI-TCA-FIN-10-20.
- Le taux de la « TTF » sur dérivés et le régime gré à gré (0,2 % cité par une source isolée) ne sont pas corroborés.

## 7. Comptes investisseur : PEA, compte-titres ordinaire, SRD

### Takeaway
Le PEA est plafonné à 150 000 € de versements (225 000 € cumulés avec le PEA-PME), un seul par personne. Il est réservé aux actions UE/EEE, et ses gains sont exonérés d'impôt sur le revenu après 5 ans, hors prélèvements sociaux. Le SRD, disponible uniquement sur compte-titres ordinaire, offre un levier jusqu'à environ 5 à l'achat comme à la vente à découvert, avec liquidation mensuelle, report possible et commission (CRD).

### Cited Findings
- PEA : plafond de versements de 150 000 €, un PEA par personne. Titres éligibles : principalement actions de sociétés ayant leur siège dans l'UE ou l'EEE. Plafond cumulé PEA + PEA-PME de 225 000 € — [Service-public.fr F2385](https://www.service-public.gouv.fr/particuliers/vosdroits/F2385) ; [AMF, FAQ PEA](https://www.amf-france.org/sites/institutionnel/files/pdf/59241/fr/FAQ_PEA_et_PEA_PME-ETI.pdf?1772813436)
- Après 5 ans, les gains sont exonérés d'impôt sur le revenu (art. 157 CGI), et un retrait partiel ne clôt pas le plan. Avant 5 ans, tout retrait entraîne en principe la clôture — [Legifiscal, PEA](https://www.legifiscal.fr/placements/epargne/bourse-pea/le-pea-fonctionnement-et-fiscalite.html) ; [Service-public.fr](https://www.service-public.gouv.fr/particuliers/vosdroits/F2385)
- Les prélèvements sociaux restent dus. Le taux de 17,2 % passe à 18,6 % depuis le 1er janvier 2026 (art. 12 LFSS 2026), mais certaines sources affichent encore 17,2 %. Le périmètre exact (PEA concerné ou non) est à confirmer — [Service-public.fr](https://www.service-public.gouv.fr/particuliers/vosdroits/F2385)
- SRD : report du règlement-livraison à la fin du mois boursier, à l'achat comme à la vente à découvert. Couverture minimale de 20 % (en espèces), d'où un levier jusqu'à 5. Il n'est disponible que sur compte-titres ordinaire, et seulement sur des valeurs éligibles et certains trackers d'Euronext Paris — [Saxo](https://www.home.saxo/fr-fr/content/articles/margin/quest-ce-que-le-srd-09112023) ; [Euronext, fiche SRD](https://www.euronext.com/sites/default/files/srd_factsheet_fr.pdf) ; [BoursoBank](https://www.boursobank.com/aide-en-ligne/bourse/comment-investir-en-bourse/investir-au-srd/question/qu-est-ce-qu-un-effet-de-levier-et-une-couverture-au-srd-732)
- La date de liquidation est décrite différemment selon les sources. Bourse Direct la place à la clôture de la 4e séance avant la fin du mois, alors que Saxo présente le règlement-livraison le dernier jour ouvré du mois. Faute d'instruction, les positions sont prorogées (reportées) automatiquement — [Bourse Direct](https://www.boursedirect.fr/fr/support/guide/srd) ; [Saxo](https://www.home.saxo/fr-fr/content/articles/margin/quest-ce-que-le-srd-09112023)
- La CRD (commission de règlement différé) varie selon le courtier. Une source ancienne l'estime entre 0,5 et 1 % par mois. Un report entraîne des frais supplémentaires — [Fortuneo](https://www.fortuneo.fr/faq/qu-est-ce-que-le-service-de-reglement-differe-srd) ; [Revue Banque](https://www.revue-banque.fr/binrepository/0000000000000000000_BRB01538_MG108001307.pdf)
- L'AMF le qualifie de service spéculatif à effet de levier — [AMF, médiateur](https://www.amf-france.org/fr/le-mediateur/journal-de-bord-du-mediateur/dossiers-du-mois/service-de-reglement-differe-quand-le-client-dument-alerte-investit-ses-risques-et-perils)

### Inferences
- Ce qui a du sens à simuler :
  - un choix d'enveloppe à l'ouverture du compte virtuel (PEA ou CTO), avec ces contrôles : plafond de 150 000 € de versements, univers restreint aux actions UE en PEA, pas de SRD en PEA ;
  - un affichage pédagogique de la fiscalité théorique à la sortie (PEA de plus de 5 ans contre PFU sur CTO) ;
  - le SRD en option sur CTO : achat ou vente à découvert avec 20 % de couverture, liquidation mensuelle simulée (débit ou crédit du solde), report payant et appel de couverture. C'est très « français » et cela démontre la gestion du levier et du risque.

### Gaps
- Le taux de couverture selon la nature des actifs remis en garantie (espèces, obligations, actions) et le calendrier officiel des liquidations SRD 2026–2027 ne sont pas confirmés. Pour le calendrier, voir la fiche Euronext SRD.

## 8. Produits dérivés listés à Paris : contrats à terme et options CAC 40, options sur actions, turbos, warrants, certificats

### Takeaway
- FCE (future CAC 40) : 10 € par point, pas de 0,5 point (5 €), règlement en espèces sur la moyenne de l'indice de 15:40 à 16:00 le 3e vendredi.
- PXA (option CAC 40) : européenne, 10 € par point, pas de 0,10 point, règlement en espèces, échéances de 1 mois à 5 ans.
- Options sur actions (Paris) : américaines, quotité de 100 actions, livraison physique.
- Turbos, warrants et certificats sont les produits à levier des particuliers. Les turbos ont une barrière désactivante, l'AMF les réserve aux investisseurs avertis et impose une alerte en cas de baisse de 10 %.

### Cited Findings
- **FCE (future CAC 40)** :
  - 10 € par point d'indice (par exemple 41 000 € à 4 100,0) ; pas sur le carnet central : 0,5 point = 5 € par contrat.
  - Échéances : 1, 2 et 3 mois ; puis trimestrielles (mars, juin, septembre, décembre) à 6, 9 et 12 mois ; puis semestrielles jusqu'à 60 mois.
  - Prix de règlement final : moyenne des valeurs de l'indice diffusées entre 15:40 et 16:00, arrondie.
  - Il existe aussi des versions Mini (MFC) et Weekly (1FC). Pour le Mini : arrêt de cotation à 16:00 le 3e vendredi, règlement en espèces sur l'EDSP.
  - [Euronext, FCE contract spec](https://live.euronext.com/en/product/index-futures/FCE-DPAR/contract-specification) ; [CAC 40 Mini](https://live.euronext.com/en/product/index-futures/MFC-DPAR/contract-specification)
- **PXA (option CAC 40)** :
  - 10 € par point ; pas de 0,10 point = 1 € par contrat ; style européen.
  - Échéances : 1, 2 et 3 mois ; 6 à 24 mois (cycle trimestriel) ; 36, 48 et 60 mois (décembre).
  - Dernier jour : 3e vendredi à 16:00 ; exercice automatique des options dans la monnaie.
  - Règlement en espèces sur l'EDSP (moyenne 15:40–16:00), au premier jour ouvré suivant.
  - Horaires du carnet central : 09:01–17:30 (09:01–16:00 le jour d'échéance).
  - Des options hebdomadaires existent.
  - [Euronext, CAC 40 index options](https://live.euronext.com/en/resources/contracts-specifications/index-options-cac-40) ; [CAC 40 weekly](https://live.euronext.com/en/resources/contracts-specifications/index-options-cac-40-weekly)
- **Options sur actions Paris (classe 100A)** :
  - 100 actions par contrat, avec ajustements possibles en cas d'opération sur titres ; style américain, exercice possible jusqu'à 19:45 chaque jour ouvré.
  - Livraison physique via Euronext Clearing, deux jours ouvrés après l'exercice.
  - Fin de cotation le 3e vendredi ; échéances hebdomadaires également. Une classe à 10 actions (10A) existe aussi.
  - [Euronext, Stock options Paris 100A](https://live.euronext.com/en/resources/contracts-specifications/stock-options-paris-100a) ; [10A](https://live.euronext.com/en/resources/contracts-specifications/stock-options-paris-10a)
- Les dérivés Euronext ont leurs propres garde-fous (Optiq) : collars dynamiques calculés autour d'un prix de référence (DCRP) à partir d'un multiplicateur et du spread de référence. DCRP = mid BBO si spread ≤ AQS, sinon fair value — [Euronext, Trading safeguards](https://www.euronext.com/en/trading/market-quality/trading-safeguards-euronext-markets)
- **Turbos** : produits spéculatifs de court terme, à la hausse ou à la baisse. Ils comportent une barrière désactivante : si elle est touchée, le produit est désactivé avant l'échéance et l'investisseur peut perdre toute sa mise. Ils sont réservés aux investisseurs très avertis et entraînent des frais de transaction comme les actions — [AMF, Les Turbos](https://www.amf-france.org/sites/institutionnel/files/pdf/59288/fr/Les_Turbos.pdf?1769238056) ; [AMF, produits complexes](https://www.amf-france.org/fr/espace-epargnants/comprendre-les-produits-financiers/produits-complexes/turbos)
- L'intermédiaire doit alerter le client particulier quand la valeur d'un instrument à effet de levier baisse de 10 % — [AMF](https://www.amf-france.org/sites/institutionnel/files/pdf/69734/fr/L%27alerte_en_cas_de_baisse_de_10%25_de_la_valeur_d%27un_instrument_financier_a_effet_de_levier__une_obligation_pour_l%27intermediaire.pdf?1764991981)
- Euronext publie des rapports mensuels d'activité « Warrants & Certificates » (Paris) et une liste des produits structurés cotés. Les turbos et warrants y sont cotés avec un teneur de marché émetteur, et des horaires étendus existent sur Euronext Access Paris — [Euronext, statistiques W&C](https://live.euronext.com/fr/resources/statistics/warrants-certificates) ; [Rapport déc. 2025](https://live.euronext.com/sites/default/files/documentation/sp-reports/Euronext-Warrants-Certificates_Activity-report_20251231.pdf) ; [Extended trading hours](https://live.euronext.com/en/products/structured-products/extended-trading-hours)

### Inferences
- Le plus simple et le plus « français » à simuler est probablement le **turbo sur CAC 40 ou sur une action**. On calcule :
  - valeur = max(0, (S − K) × parité) pour un turbo call ;
  - désactivation si S ≤ barrière ;
  - prix affiché par un teneur de marché simulé (fourchette autour de la valeur théorique) ;
  - alerte à −10 % (obligation AMF).
  - On évite ainsi un carnet d'options complet tout en introduisant la notion de produit dérivé.
- Variante plus « académique » pour un jury de finance : la **PXA européenne** (pricing Black-Scholes, règlement en espèces sur la moyenne 15:40–16:00 le 3e vendredi). Le **FCE** est simple à ajouter (10 €/point, appel de marge quotidien).
- Les options sur actions américaines à livraison physique sont plus coûteuses à modéliser (exercice anticipé, livraison de 100 titres).

### Gaps
- Je n'ai pas trouvé de chiffre fiable sur la part de marché ou les volumes des turbos chez les particuliers français en 2025–2026 : les rapports Euronext existent mais n'ont pas été lus en détail. Aucune étude AMF récente chiffrant les pertes des particuliers sur turbos n'a été trouvée dans cette recherche.
- La politique d'introduction des prix d'exercice (strikes) de la PXA est dans un document séparé (« Series Introduction Policy »), non consulté.
- Les dépôts de garantie (marges) Euronext Clearing pour FCE et PXA ne sont pas couverts.
