# Stress test sur trois banques cotées à Tunis (§3.5.2)

Le stress test ne porte plus sur deux banques fictives. Il porte sur trois banques cotées à la Bourse de Tunis,
reconstituées à partir de leurs états financiers audités au 31/12/2025 :

| Banque | Type | Taille (total du bilan) | Pourquoi elle |
|---|---|---|---|
| BIAT | Conventionnelle | 26 595 M DT | Première banque privée, très liquide |
| Attijari bank | Conventionnelle | 13 763 M DT | Seule des trois à publier son ratio Tier 1 et son ratio de liquidité : sert de contrôle |
| Wifak International Bank | Participative | 2 046 M DT | Seule banque participative cotée |

La STB a été écartée : ses états financiers ne donnent pas le montant des créances classées, donc sa perte en cas
de défaut ne peut pas être mesurée.

Chaque paramètre porte un statut, affiché à l'écran dans le profil de la banque :
- **Mesuré** : lu dans les comptes de la banque ou dans une publication de la BCT ;
- **Imposé** : règle de la BCT ou norme comptable ;
- **Mesuré (panel externe)** : estimé par une étude publiée, faute de mesure tunisienne exploitable ;
- **Conception** : choix du modèle, quand aucune source ne publie la valeur.

## 1. Les données

- États financiers individuels au 31/12/2025, publiés sur le site du CMF :
  `biat_efd311225.pdf`, `attijari_bank_efd311225.pdf`, `wifak_bank_efd311225.pdf` (copie dans `data/raw/banks/`).
- BCT : rapports sur la supervision bancaire 2011-2025, rapports annuels, et circulaires 2018-06 (adéquation des
  fonds propres), 2014-14 (ratio de liquidité), 2018-10 (ratio crédits / dépôts), dans `data/raw/bct/`.
- BCE : Beck, Jakubik et Piloiu (2013), *Non-performing loans: what matters in addition to the economic cycle?*,
  document de travail n° 1515.

## 2. Le modèle reproduit les comptes publiés

Sans choc, la projection à un an redonne le résultat net et le coût du risque publiés de 2025. Le Tier 1 et le
ratio de liquidité sont comparés là où la banque les publie.

| | BIAT | Attijari bank | Wifak |
|---|---|---|---|
| Résultat net 2025 publié / recalculé (M DT) | 385,264 / 385,264 | 232,101 / 232,101 | 8,319 / 8,319 |
| Coût du risque 2025 publié / recalculé (M DT) | 210,503 / 210,503 | 24,442 / 24,442 | 18,610 / 18,610 |
| Ratio Tier 1 publié / recalculé | non publié / 13,25 % | **11,26 % / 11,47 %** | non publié / 8,84 % |
| Ratio de liquidité publié / recalculé | non publié / 1 014 % | **469 % / 404 %** | non publié / 342 % |
| Crédits / dépôts (plafond BCT 120 %) | 66,1 % | 68,0 % | 113,9 % |

L'écart sur Attijari vient de deux approximations, affichées comme telles :
- les fonds propres de base sont les capitaux propres moins les immobilisations incorporelles, car les déductions
  de l'art. 7 de la circulaire 2018-06 ne sont pas publiées ;
- le taux de retrait des dépôts à vue est celui du secteur, pas celui de la banque.

## 3. La méthode

**Pertes de crédit = PD × LGD × encours.**
- **LGD (Mesuré).** La LGD est la couverture des créances classées par les provisions et les agios réservés.
  - BIAT : (690,1 + 235,5) / 1 126,6 = 82,2 %.
  - Attijari : (272,9 − 94,9 de provisions collectives + 83,7) / 493,9 = 53,0 %.
  - Wifak : 45,9 %, son ratio de couverture publié.
- **PD (Mesuré).** La PD vaut coût du risque 2025 / (LGD × crédits nets). Le scénario central redonne donc
  exactement le coût du risque publié.

**Sensibilité des défauts aux chocs (Mesuré, panel externe).**
- On a d'abord mesuré la sensibilité sur la Tunisie. Sur 2010-2025, la variation du logit du taux de créances
  classées du secteur (BCT) a été régressée sur la croissance du PIB et la variation du chômage (Banque mondiale).
  Résultat : R² ≈ 0,003, et aucun coefficient n'a un t supérieur à 1.
- Ce résultat nul s'explique :
  - en 2020, les reports d'échéances (circulaires 2020-06, 2020-07, 2020-08 et 2020-21) n'ont pas été comptés
    comme impayés ;
  - des radiations massives ont fait baisser le taux de créances classées (465 M DT en 2019, environ 1 milliard de
    DT en 2022, 719 M DT en 2025).
- On utilise donc l'étude de la BCE, dont l'échantillon de 75 pays inclut la Tunisie (tableau 3, colonne 3,
  estimateur d'Arellano-Bond) :
  - un point de PIB en moins ajoute 0,0366 au logit de la PD, soit environ +3,7 % de défauts ;
  - une baisse des cours boursiers de x (en log) ajoute 0,267 × x ;
  - le taux débiteur n'agit qu'avec un an de retard, donc pas dans l'horizon d'un an ;
  - le chômage n'est pas une variable du modèle : son effet passe par le PIB.

**Garanties (Conception, fondée sur la circulaire 91-24).** La provision porte sur le risque net des garanties.
Une baisse des prix immobiliers relève donc la LGD des crédits à l'habitat et de l'ijara :
LGD + (1 − LGD) × baisse.

**Taux et marge.**
- La marge varie avec l'impasse de taux : (actifs révisés dans l'année − passifs révisés dans l'année) × Δtaux.
- L'épargne suit le taux directeur : la BCT fixe le TRE à 1 point sous le taux directeur à chaque décision
  2022-2026 (Mesuré).
- Les dépôts à vue ne sont pas rémunérés.
- Les dépôts à terme sont révisés à leur échéance publiée.
- Les titres d'investissement sont tenus au coût (NCT 25, Imposé). Une hausse des taux ne réduit donc pas les fonds
  propres, mais elle réduit la valeur de marché des bons du Trésor comptés dans les actifs liquides.

**Capital (Imposé, circulaire 2018-06).**
- Pondérations : État et BCT 0 %, banques 20 %, habitat 50 %, autres crédits et titres 100 % (art. 10).
- Risque opérationnel : 15 % du PNB moyen sur trois ans (art. 17).
- Seuils : Tier 1 ≥ 7 % (art. 9).
- Le ratio de solvabilité (≥ 10 %) demande les fonds propres complémentaires (Tier 2), que les comptes ne détaillent
  pas : il n'est pas calculé.
- La BCT n'impose ni coussin de conservation ni ratio de levier. Ils ont donc été retirés de l'écran.

**Liquidité (Imposé, circulaire 2014-14).**
- Actifs liquides : caisse, BCT et titres de l'État.
- Les entrées sont plafonnées à 75 % des sorties.
- Taux de retrait :
  - épargne 1 % ;
  - autres sommes dues 40 % ;
  - certificats de dépôt à moins de 30 jours 75 %.
- Dépôts à vue : les taux réglementaires (particuliers 5 %, entreprises 15 %, institutionnels 30 %) sont pondérés
  par la répartition des dépôts du secteur en 2025 (BCT), soit 12,16 % (Mesuré).

**Banque participative (Wifak).**
- Alpha de 80 % pour les actifs financés par les comptes d'investissement (art. 49, Imposé).
- Les titulaires des comptes Istithmar portent 1 − alpha = 20 % des pertes sur ces actifs (Conception).
- Risque commercial déplacé : quand les taux montent, la banque doit servir le taux du marché sur les comptes
  Istithmar renouvelés dans l'année, soit 56,6 % d'après l'échéancier publié (Mesuré).
- La mourabaha est à marge fixe : elle ne se réévalue pas (Imposé par le contrat).
- Wifak n'a ni réserve PER ou IRR, ni moucharaka, ni bons du Trésor en 2025 (Mesuré).

**Choix de conception restants** (aucune source ne les publie) :
- 70 % des crédits conventionnels sont à taux variable (indexés sur le TMM) ;
- la duration des bons du Trésor est de 4,5 ans ;
- les dépôts à terme « jusqu'à 3 mois » arrivent à échéance pour un tiers dans les 30 jours ;
- Attijari ne publie pas sa part de crédits à l'habitat : tous ses crédits sont pondérés à 100 %, le choix le plus
  prudent.

## 4. Résultats à un an

Ratio Tier 1 sous stress, avec le ratio de liquidité quand il bouge. Les seuils de la BCT sont 7 % et 100 %.

| Scénario | BIAT | Attijari bank | Wifak |
|---|---|---|---|
| Central (aucun choc) | 15,42 % | 13,83 % | 9,27 % |
| Choc de taux | 15,96 % | 14,01 % | 8,68 % |
| Krach boursier | 12,79 % | 12,24 % | 8,18 % |
| Récession économique | 14,27 % | 13,13 % | 8,56 % |
| Hausse des défauts | 14,88 % | 13,69 % | 8,65 % |
| Dégradation des actifs | 15,14 % | 13,76 % | 8,90 % |
| Baisse des revenus | 14,79 % | 13,20 % | 8,78 % |
| Choc de liquidité | 14,73 % · liquidité 435 % | 13,43 % · liquidité 171 % | 8,99 % · **liquidité 97 %** |
| Combiné sévère | 12,09 % · liquidité 480 % | 11,81 % · liquidité 198 % | **6,22 %** · liquidité 185 % |

Le Tier 1 du scénario central monte, parce que le bilan est statique : le résultat de l'année est gardé en
réserve, sans dividende.

**Ce que le modèle montre.**
- **Wifak est la plus fragile.** C'est la seule banque à franchir un seuil :
  - son Tier 1 passe sous 7 % dans le scénario combiné sévère ;
  - son ratio de liquidité passe sous 100 % dans le choc de liquidité.
  Elle part avec le Tier 1 le plus bas (8,84 %) et le ratio crédits / dépôts le plus haut (113,9 %).
- **Un choc de taux profite aux banques conventionnelles et coûte à Wifak.**
  - BIAT et Attijari ont beaucoup de dépôts à vue non rémunérés et des crédits à taux variable : leur marge monte.
  - Wifak finance en mourabaha à marge fixe, mais doit rémunérer au prix du marché ses comptes Istithmar
    renouvelés. Son résultat passe de +8,3 à −2,9 M DT.
- **Les comptes d'investissement absorbent une part des pertes de Wifak** sur les actifs qu'ils financent. Une
  banque conventionnelle porte seule ces pertes.

## 5. Le volet IA (émulateur)

L'émulateur apprend le moteur sur des scénarios tirés au hasard, une ligne par banque et par scénario. La banque est
codée par deux indicateurs, Attijari et Wifak, BIAT servant de référence. Sur le jeu de test :

| Cible | Régression linéaire | Gradient boosting |
|---|---|---|
| Variation du Tier 1 : R² | 0,808 | 0,995 |
| Variation du ratio de liquidité : R² | 0,816 | 0,9997 |
| Franchissement d'un seuil : précision / rappel | 49 % / 88 % | 95 % / 97 % |

Le moteur reste la référence. L'émulateur sert seulement à donner un aperçu pendant qu'on déplace un curseur.

## 6. Limites

- La sensibilité des défauts vient d'un panel international, pas de données tunisiennes : la mesure tunisienne est
  nulle pour les raisons dites au §3.
- Le Tier 1 est approché ; le ratio de solvabilité et les engagements hors bilan ne sont pas calculés.
- Il n'y a ni croissance du bilan, ni dividende, ni réaction de la direction pendant l'année.
- Les paramètres de conception sont signalés à l'écran. Les changer change les résultats.

## 7. Tests

- `StressEngineTest` (18 tests) :
  - les trois bilans sont équilibrés et égaux aux totaux publiés ;
  - le scénario central redonne le résultat net et le coût du risque publiés ;
  - LGD = couverture publiée, et PD × LGD × encours = coût du risque ;
  - actifs pondérés selon la circulaire 2018-06 ;
  - Tier 1 recalculé d'Attijari à moins d'un point du publié ;
  - mécanismes : taux, risque commercial déplacé, mourabaha, satellite de la BCE, partage des pertes ;
  - chaque banque porte les quatre statuts de provenance ;
  - Shapley exact.
- `StressServiceTest` (11 tests) :
  - catalogue : trois banques, provenance, validation, seuils de la BCT sans coussin ni levier ;
  - une comparaison par banque conventionnelle face à Wifak, avec des notes ramenées à la taille de chaque banque ;
  - seul Wifak est vulnérable dans le scénario combiné sévère.
- `StressModelServiceTest`, `MachineLearningTest` : l'émulateur sur trois banques.
- Écran (`stress-testing.page.spec.ts`, 14 tests) :
  - trois verdicts ;
  - le sélecteur de comparaison ;
  - la décomposition sur trois banques, sans ratio de levier ni CET1 ;
  - le tableau publié / recalculé ;
  - les badges de provenance.

## Sources

- CMF, états financiers des sociétés cotées au 31/12/2025 :
  https://www.cmf.tn/sites/default/files/pdfs/emetteurs/informations/rapports-societes/
- BCT, circulaires 2018-06, 2014-14 et 2018-10, et rapports sur la supervision bancaire 2011-2025 :
  https://www.bct.gov.tn/bct/siteprod/documents/
- Beck, R., Jakubik, P., Piloiu, A. (2013), BCE, document de travail n° 1515 :
  https://www.ecb.europa.eu/pub/pdf/scpwps/ecbwp1515.pdf
- TRE à 1 point sous le taux directeur : articles de presse sur chaque décision de la BCT 2022-2026
  (tunisienumerique.com, webdo.tn, managers.tn).
- Banque mondiale, Tunisie : croissance du PIB et chômage 2010-2025 (pour la mesure tunisienne).
