# États-Unis : client particulier, banque et broker-dealer (actions NYSE/Nasdaq, compte cash, sans marge)

Notes de recherche, état au 23 décembre 2026. Légende : **[LÉGAL]** = règle impérative (CFR, règle SEC/FINRA) ; **[PRATIQUE]** = politique commerciale de courtiers, non imposée telle quelle par la loi.

---

## 1. Qui détient le cash du client ? (free credit balances, Rule 15c3-3, sweep, SIPC)

### Takeaway
Aux États-Unis, le cash du client n'est pas dans « sa » banque : il est soit chez le broker-dealer comme « free credit balance » (une dette du courtier envers le client, protégée par la Customer Protection Rule 15c3-3 et sa réserve bancaire), soit « balayé » (sweep) vers une banque FDIC ou un fonds monétaire, avec l'accord écrit du client. SIPC protège jusqu'à 500 000 $ dont 250 000 $ de cash, uniquement en cas de faillite du courtier.

### Cited Findings
- **[LÉGAL]** Définition des free credit balances (17 CFR 240.15c3-3(a)(8)) : dettes du courtier envers les clients « subject to immediate cash payment to customers on demand ». — [17 CFR 240.15c3-3, Cornell LII](https://www.law.cornell.edu/cfr/text/17/240.15c3-3)
- **[LÉGAL]** Possession ou contrôle des titres (15c3-3(b)(1)) : le courtier doit « promptly obtain and shall thereafter maintain the physical possession or control » des titres entièrement payés des clients. — [17 CFR 240.15c3-3](https://www.law.cornell.edu/cfr/text/17/240.15c3-3)
- **[LÉGAL]** Compte de réserve (15c3-3(e)(1)) : le courtier tient des comptes bancaires de réserve séparés, Customer et PAB (Proprietary Accounts of Broker-dealers). Ils détiennent du cash ou des titres qualifiés, pour un montant calculé selon la formule de l'Exhibit A. — [17 CFR 240.15c3-3](https://www.law.cornell.edu/cfr/text/17/240.15c3-3)
- **[LÉGAL]** Fréquence de base (15c3-3(e)(3)(i)(A)) : le calcul « must be made weekly, as of the close of the last business day of the week ». — [17 CFR 240.15c3-3](https://www.law.cornell.edu/cfr/text/17/240.15c3-3)
- **[LÉGAL]** Calcul quotidien (15c3-3(e)(3)(i)(B)(1)) : obligatoire pour les courtiers dont les « average total credits » sont d'au moins 500 M$. Cette moyenne porte sur les Total Credits des 12 derniers rapports FOCUS mensuels (Form X-17A-5). Le calcul se fait « as of the close of the previous business day ». — [17 CFR 240.15c3-3](https://www.law.cornell.edu/cfr/text/17/240.15c3-3) ; [FINRA Information Notice 29/06/2026](https://www.finra.org/rules-guidance/notices/information-notice-20260629)
- **[LÉGAL]** Délai de dépôt : le dépôt requis en réserve est dû au plus tard une heure après l'ouverture des banques, le deuxième jour ouvré suivant le calcul. — [17 CFR 240.15c3-3](https://www.law.cornell.edu/cfr/text/17/240.15c3-3)
- **[LÉGAL]** Calendrier de l'amendement « daily reserve » : adopté en décembre 2024 et publié le 13/01/2025 (90 FR 2837). La date de conformité initiale était le 31/12/2025. Elle a été reportée au 30/06/2026 par la Release 34-103320 du 25/06/2025. — [SEC press release 2025-95](https://www.sec.gov/newsroom/press-releases/2025-95-sec-extends-compliance-date-help-broker-dealers-fully-test-implement-daily-reserve-computation) ; [SEC S7-11-23 (2025)](https://www.sec.gov/rules-regulations/2025/06/s7-11-23) ; [Federal Register 13/01/2025](https://www.federalregister.gov/documents/2025/01/13/2024-31178/daily-computation-of-customer-and-broker-dealer-reserve-requirements-under-the-broker-dealer)
- **[LÉGAL]** En pratique, selon FINRA, les membres concernés calculent chaque jour « beginning no later than June 30, 2026 ». Le premier calcul a lieu le 1er juillet 2026, sur les données de clôture du 30 juin. L'avis n'annonce aucun nouveau report. — [FINRA Information Notice 29/06/2026](https://www.finra.org/rules-guidance/notices/information-notice-20260629)
- **[LÉGAL]** Utilisation des free credits (15c3-3(j)(1)) : le courtier ne peut pas utiliser les free credit balances sans envoyer au client un relevé au moins tous les trois mois. Ce relevé indique le montant dû et précise qu'il est payable à la demande. — [17 CFR 240.15c3-3](https://www.law.cornell.edu/cfr/text/17/240.15c3-3)
- **[LÉGAL]** Sweep (15c3-3(a)(17) et (j)(2)) :
  - Le courtier « must not convert, invest, or transfer to another account or institution » les soldes créditeurs, sauf exceptions.
  - Le Sweep Program sert à « automatically transfer free credit balances » vers un fonds monétaire ou un compte bancaire assuré FDIC.
  - Conditions : consentement écrit préalable du client (pour les comptes ouverts après l'entrée en vigueur), informations obligatoires, avis trimestriel.
  - Tout changement de conditions est notifié « at least 30 calendar days before ». — [17 CFR 240.15c3-3](https://www.law.cornell.edu/cfr/text/17/240.15c3-3)
- **[LÉGAL]** SIPC : « The limit of SIPC protection is $500,000, which includes a $250,000 limit for cash ». SIPC ne couvre pas la baisse de valeur des titres. Les fonds monétaires sont protégés comme des titres. SIPC précise que sa protection n'est pas la même que l'assurance FDIC d'un dépôt bancaire. — [SIPC, What SIPC Protects](https://www.sipc.org/for-investors/what-sipc-protects)

### Inferences
- Pour un modèle fidèle, il faut trois entités : (1) la **banque du client** (compte courant, source et destination des virements ACH/wire) ; (2) le **broker-dealer**, qui tient le grand livre client (free credit balance, positions) et un **Special Reserve Bank Account** séparé ; (3) en option, une **banque de sweep** (FDIC) ou un fonds monétaire.
- La « banque qu'on consulte et qu'on informe » existe donc deux fois. La banque du client voit les débits et crédits ACH. La banque de réserve reçoit des dépôts dont le montant est recalculé selon la formule 15c3-3 (hebdomadaire, ou quotidien au-delà de 500 M$). Un simulateur peut lancer un job de « reserve computation » en fin de journée de jeu.
- Une fois balayé, le cash relève de la FDIC (assurance bancaire, en général jusqu'à 250 000 $ par déposant et par banque) et plus de SIPC. Ce chiffre FDIC n'a pas été vérifié dans cette session.

### Gaps
- Le contenu exact de la formule de l'Exhibit A (lignes de crédit et de débit) n'a pas été extrait.
- Les conditions de sweep d'Alpaca, Schwab et Fidelity (banques partenaires, rémunération) n'ont pas été consultées.
- La limite FDIC de 250 000 $ n'a pas été vérifiée sur fdic.gov.

---

## 2. Règlement-livraison : T+1 et moment du débit/crédit du cash

### Takeaway
Depuis le 28 mai 2024, le cycle de règlement standard des actions américaines est T+1. Le cash est juridiquement dû et livré à la date de règlement (T+1), mais le courtier comptabilise l'opération dès la date de transaction (T). Les fonds de vente restent « unsettled » jusqu'à T+1. D'où la distinction entre « settled cash » et « buying power » / « cash available to trade ».

### Cited Findings
- **[LÉGAL]** La SEC a raccourci le cycle de règlement standard de deux jours ouvrés après la transaction à un seul. Date de conformité : 28 mai 2024. — [SEC press release 2023-29](https://www.sec.gov/newsroom/press-releases/2023-29)
- **[LÉGAL]** Les broker-dealers doivent achever allocations, confirmations et affirmations (pour les clients institutionnels) « as soon as technologically practicable and no later than the end of trade date ». — [SEC press release 2023-29](https://www.sec.gov/newsroom/press-releases/2023-29)
- **[PRATIQUE]** Fidelity : seuls le cash ou le produit de vente de titres entièrement payés comptent comme « settled funds ». Sur un compte restreint, le solde « cash available to trade » exclut le produit de ventes non réglées. — [Fidelity, Avoiding cash account trading violations](https://www.fidelity.com/learning-center/trading-investing/trading/avoiding-cash-trading-violations) ; [Fidelity, Trading restrictions FAQ](https://www.fidelity.com/trading/faqs-trading)
- **[LÉGAL/PRATIQUE]** Dividendes et T+1 : depuis le passage à T+1, l'ex-date coïncide en général avec la record date pour les dividendes ordinaires. Pour les gros dividendes spéciaux, l'ex-date peut tomber après la payable date. — [Investor.gov, Ex-dividend dates](https://www.investor.gov/glossary-term-categories/how-markets-work) ; [DTCC, T+1 Dividend Processing FAQ](https://www.dtcc.com/-/media/Files/PDFs/T2/T1-Dividend-Processing-FAQ.pdf)

### Inferences
- Modèle conseillé :
  - à T, débit et crédit du cash « trade-date » et de la position, avec un statut `unsettled` ;
  - à T+1, bascule en `settled`, puis livraison contre paiement via la chambre de compensation (NSCC/DTC), contre le compte du courtier et non celui du client.
- La règle T+1 est codifiée à 17 CFR 240.15c6-1(a). Le communiqué consulté ne cite pas le numéro : à vérifier dans la release d'adoption.

### Gaps
- Le texte de 17 CFR 240.15c6-1 n'a pas été extrait. La règle de même jour (15c6-2) n'a été confirmée que par le contenu du communiqué, pas par son numéro.
- La gestion des jours fériés (calendrier de règlement SIFMA) n'a pas été recherchée.

---

## 3. Contrôle des fonds avant transaction (compte cash) : Reg T 220.8, violations, 15c3-5

### Takeaway
La Regulation T (12 CFR 220.8) n'impose pas de bloquer l'ordre si le cash manque. Elle exige soit des fonds suffisants, soit la promesse de bonne foi d'un paiement intégral dans la « payment period ». Elle prévoit un gel de 90 jours en cas de revente avant paiement. Les « good faith violations » sont une construction des courtiers. La Market Access Rule 15c3-5 impose, elle, un contrôle automatique avant transaction par seuils de crédit ou de capital.

### Cited Findings
- **[LÉGAL]** 12 CFR 220.8(a)(1) : un achat en compte cash est permis si « There are sufficient funds in the account ». À défaut, le créancier accepte de bonne foi l'engagement que le client « will promptly make full cash payment for the security » avant de le vendre. — [12 CFR 220.8, Cornell LII](https://www.law.cornell.edu/cfr/text/12/220.8)
- **[LÉGAL]** 220.8(b)(1) : paiement intégral exigé « Within one payment period of the date » de l'achat. La définition de « payment period » (220.2) n'a pas été extraite. — [12 CFR 220.8](https://www.law.cornell.edu/cfr/text/12/220.8)
- **[LÉGAL]** 220.8(c) « 90-day freeze » : si le titre est vendu avant d'avoir été payé intégralement, « the privilege of delaying payment beyond the trade date shall be withdrawn for 90 calendar days ». L'annulation d'une transaction, hors correction d'erreur, compte comme une vente. — [12 CFR 220.8](https://www.law.cornell.edu/cfr/text/12/220.8)
- **[PRATIQUE]** Good faith violation (Fidelity) : achat payé avec un produit de vente non réglé, puis revente avant que ce produit ne soit réglé. Il y a « freeriding » si aucun paiement n'est reçu avant le règlement. — [Fidelity Help, freeride restrictions](https://www.fidelity.com/webxpress/help/topics/learn_cash_account_trading_freeride_restrictions.shtml)
- **[PRATIQUE]** Sanctions chez Fidelity :
  - 3 good faith violations, 3 cash liquidation violations ou 1 freeriding sur 12 mois restreignent le compte aux achats sur cash réglé ;
  - la restriction expire après 90 jours.
  - Les seuils varient selon les courtiers (Public : restriction à la 4e violation). — [Fidelity FAQ](https://www.fidelity.com/trading/faqs-trading) ; [Schwab, Avoid violations in cash accounts](https://www.schwab.com/learn/story/avoid-these-violations-when-trading-cash) ; [Public Help](https://help.public.com/en/articles/2426107-cash-account-violations)
- **[LÉGAL]** SEC Rule 15c3-5(c)(1)(i) : contrôles pour « prevent the entry of orders that exceed appropriate pre-set credit or capital thresholds ». — [17 CFR 240.15c3-5, Cornell LII](https://www.law.cornell.edu/cfr/text/17/240.15c3-5)
- **[LÉGAL]** 15c3-5(c)(1)(ii) : contrôles pour « prevent the entry of erroneous orders » (limites de prix ou de taille, doublons). — [17 CFR 240.15c3-5](https://www.law.cornell.edu/cfr/text/17/240.15c3-5)
- **[LÉGAL]** 15c3-5(d) : les contrôles sont « under the direct and exclusive control of the broker or dealer ». — [17 CFR 240.15c3-5](https://www.law.cornell.edu/cfr/text/17/240.15c3-5)
- **[LÉGAL]** 15c3-5(e) : revue au moins annuelle, et certification annuelle par le CEO. — [17 CFR 240.15c3-5](https://www.law.cornell.edu/cfr/text/17/240.15c3-5)

### Inferences
- Modèle fidèle d'un courtier retail en compte cash :
  - un contrôle pré-trade 15c3-5 (rejet si coût estimé > buying power, ou si les limites prix/quantité sont dépassées) ;
  - un compteur de violations (GFV, freeriding) avec restriction de 90 jours (Reg T 220.8(c) pour le freeriding, politique maison pour les GFV) ;
  - le buying power d'un compte cash = settled cash + produits de vente non réglés (utilisables pour acheter, mais revendre avant leur règlement crée une GFV) − ordres d'achat ouverts.
- La réservation (« hold ») du montant des ordres limites ouverts est une pratique répandue. Elle découle logiquement de l'obligation 15c3-5 de ne pas dépasser un seuil, mais aucun texte ne l'impose expressément (voir Gaps).

### Gaps
- Aucune source primaire trouvée qui impose ou décrit la réservation des fonds pour les ordres limites ouverts. Les politiques précises (Schwab, Fidelity, Alpaca) n'ont pas été consultées.
- La définition de « payment period » (12 CFR 220.2, alignée sur le cycle standard + 2 jours ouvrés) n'a pas été vérifiée.
- L'accord client d'Alpaca pour les comptes cash n'a pas été consulté.

---

## 4. Avis d'opéré, relevés, conservation des enregistrements, CAT

### Takeaway
Chaque transaction donne lieu à une confirmation écrite (Rule 10b-10) envoyée au plus tard à la « completion » de la transaction (le règlement), avec un contenu imposé. Les relevés de compte sont au moins trimestriels (FINRA 2231). Les registres (17a-3) sont conservés 3 ou 6 ans (17a-4), sur support WORM ou, depuis 2022, avec un audit trail horodaté. Les ordres sont déclarés au CAT, dont les PII des clients personnes physiques ont été retirées en 2025.

### Cited Findings
- **[LÉGAL]** 10b-10 : délai de l'avis écrit « at or before completion of such transaction ». « Completion » a le sens donné par la Rule 15c1-1. — [17 CFR 240.10b-10, Cornell LII](https://www.law.cornell.edu/cfr/text/17/240.10b-10)
- **[LÉGAL]** Contenu de l'avis 10b-10 (agence, action) :
  - date et heure d'exécution (ou mention « disponible sur demande ») ;
  - identité du titre, prix, quantité, sens achat/vente ;
  - capacité (agent du client, d'un tiers, ou des deux) ;
  - contrepartie (ou « sur demande ») ;
  - rémunération perçue du client ;
  - payment for order flow sur les titres NMS ;
  - autres rémunérations ;
  - différentiel odd-lot ;
  - mention si le courtier n'est pas membre SIPC. — [17 CFR 240.10b-10](https://www.law.cornell.edu/cfr/text/17/240.10b-10)
- **[LÉGAL]** FINRA Rule 2231 : relevés « with a frequency of not less than once every calendar quarter ». Ils contiennent positions, soldes et activité, ainsi que les soldes d'ouverture et de clôture. La SM .05 exige aussi la mention de l'adhésion à la SIPC. — [FINRA Rule 2231](https://www.finra.org/rules-guidance/rulebooks/finra-rules/2231)
- **[LÉGAL]** 17a-4(a) : 6 ans, dont les 2 premiers « in an easily accessible place ». Cela couvre 17a-3(a)(1)–(3), (5), (21), (22). — [17 CFR 240.17a-4, Cornell LII](https://www.law.cornell.edu/cfr/text/17/240.17a-4)
- **[LÉGAL]** 17a-4(b)(1) : 3 ans (2 premiers accessibles). Cela couvre 17a-3(a)(4), (6)–(11), (16), (18)–(20), (25)–(31). — [17 CFR 240.17a-4](https://www.law.cornell.edu/cfr/text/17/240.17a-4)
- **[LÉGAL]** 17a-4(c) et (e)(5) : les fiches de compte client sont conservées 6 ans après la clôture du compte. — [17 CFR 240.17a-4](https://www.law.cornell.edu/cfr/text/17/240.17a-4)
- **[LÉGAL]** 17a-4(f)(2)(i), deux options pour le stockage électronique :
  - (A) audit trail : « complete time-stamped audit trail » des modifications et suppressions, avec l'auteur ;
  - (B) WORM : « exclusively in a non-rewriteable, non-erasable format ». — [17 CFR 240.17a-4](https://www.law.cornell.edu/cfr/text/17/240.17a-4)
- **[LÉGAL]** Amendement du 12/10/2022 (Release 34-96034, 87 FR 66412) :
  - il ajoute l'alternative audit trail et maintient WORM ;
  - il exige une copie de sauvegarde ou une redondance ;
  - il supprime la notification préalable à la DEA ;
  - entrée en vigueur le 03/01/2023, conformité au 03/05/2023. — [SEC FAQ amendments 17a-4](https://www.sec.gov/tm/faq-rule-amendments-broker-dealer-security-based-swap) ; [SEC final rule 34-96034](https://www.sec.gov/rules/final/2022/34-96034.pdf)
- **[LÉGAL]** CAT (Rule 613, CAT NMS Plan) : le 10/02/2025, la SEC a exempté la déclaration au CAT des noms, adresses et années de naissance des personnes physiques. Un amendement CAIS a suivi (déposé le 07/03/2025), puis des ordres de réduction des coûts (30/09/2025, 27/03/2026). — [SEC press release 2025-38](https://www.sec.gov/newsroom/press-releases/2025-38) ; [FINRA, Eliminating all PII from CAT](https://www.finra.org/media-center/blog/eliminating-all-pii-from-cat)

### Inferences
- Pour le simulateur :
  - une confirmation générée à l'exécution, en tout cas avant T+1, avec les champs 10b-10 ;
  - un relevé trimestriel minimum (mensuel en pratique s'il y a eu de l'activité, à vérifier) ;
  - un journal append-only horodaté, avec auteur et historique des modifications (équivalent « audit trail » 17a-4(f)(2)(i)(A)) ;
  - une conservation de 6 ans pour blotters et ledgers et de 3 ans pour les autres registres.
- Le tableau « quel registre 17a-3 = 3 ou 6 ans » demande le texte de 17a-3. Classiquement, blotters, ledgers et comptes clients relèvent de 6 ans, ordres et confirmations de 3 ans. Non vérifié ici.

### Gaps
- Le texte de 17a-3 n'a pas été extrait (correspondance entre paragraphes et types de registres).
- Le statut final de l'amendement CAIS (avis FR du 13/01/2026) n'a pas été confirmé.
- La règle de relevé mensuel (FINRA 2231 ne fixe que le minimum trimestriel) n'a pas été trouvée.

---

## 5. Flux de financement : ACH, wires, dividendes, frais à la vente

### Takeaway
Le client alimente son compte depuis sa banque par ACH (lent, réversible) ou wire (rapide, quasi irrévocable). Les retours ACH « non autorisé » sur un compte de particulier sont possibles jusqu'à 60 jours. C'est pourquoi les courtiers laissent trader un dépôt ACH tout de suite mais en bloquent le retrait plusieurs jours. Les ventes supportent le frais SEC Section 31 (20,60 $ par million depuis le 04/04/2026) et le TAF FINRA (0,000195 $ par action, plafond 9,79 $ en 2026).

### Cited Findings
- **[LÉGAL — règles Nacha]** La plupart des retours ACH (R01 à R04, R09) doivent être émis dans les 2 jours bancaires suivant le règlement. — [Plaid, ACH return codes](https://plaid.com/resources/ach/ach-return/index.html) ; [Nacha, Differentiating unauthorized return reasons](https://www.nacha.org/rules/differentiating-unauthorized-return-reasons)
- **[LÉGAL — règles Nacha]** Retours « non autorisé » sur compte de particulier (R10/R11) : jusqu'à 60 jours calendaires après le règlement, sur déclaration écrite (WSUD). Sur un compte professionnel, le délai est de 2 jours. — [Nacha, Which 60 days is it?](https://www.nacha.org/news/which-60-days-it-understanding-different-periods-regulation-e-and-nacha-rules) ; [Lead Bank, return codes](https://docs.lead.bank/api-integrations/ach/return-codes) ; [Nacha, Reversals and enforcement](https://www.nacha.org/rules/reversals-and-enforcement)
- **[LÉGAL]** Deux horloges de 60 jours : Nacha compte depuis le règlement, la Regulation E depuis l'envoi du relevé. — [Nacha, Which 60 days is it?](https://www.nacha.org/news/which-60-days-it-understanding-different-periods-regulation-e-and-nacha-rules)
- **[PRATIQUE]** Schwab : un ACH venant d'un autre établissement est disponible le 4e jour ouvré après le dépôt, et les fonds en attente ne peuvent pas être retirés pendant la période. Pour les comptes neufs, la retenue peut aller jusqu'au 5e jour ouvré. Le document consulté date de 2021. — [Schwab, Deposit holds (PDF)](https://client.schwab.com/secure/file/P-7111230/Deposit_holdsrev.pdf) ; [Schwab FAQs](https://www.schwab.com/faqs) ; [Interactive Brokers, ACH credit hold](https://www.interactivebrokers.com/support/faq/content/credit-hold-period-ach-deposits-41556596)
- **[LÉGAL]** Section 31 (exercice 2026) : 20,60 $ par million de dollars de ventes couvertes à compter du 04/04/2026. Le taux était de 0,00 $ jusqu'au 03/04/2026. La correction 34-104909a fixe le signe (taux positif). — [SEC Fee Rate Advisory 2026-2](https://www.sec.gov/rules-regulations/fee-rate-advisories/2026-2) ; [SEC Order 34-104909](https://www.sec.gov/files/rules/other/2026/34-104909.pdf) ; [FINRA Information Notice 17/03/2026](https://www.finra.org/rules-guidance/notices/information-notice-20260317)
- **[LÉGAL]** TAF FINRA 2026 : 0,000195 $ par action vendue, plafond 9,79 $ par transaction (même taux prévu pour 2027-2028, 0,000232 $ en 2029). — [FINRA fee adjustment schedule SR-FINRA-2024-019](https://www.finra.org/rules-guidance/rule-filings/sr-finra-2024-019/fee-adjustment-schedule)
- **[À VÉRIFIER]** FINRA a déposé SR-FINRA-2026-021 pour suspendre temporairement le TAF du 01/10 au 31/12/2026. Le dépôt n'a pas pu être lu (PDF illisible) et sa prise d'effet n'est pas confirmée. — [SR-FINRA-2026-021](https://www.finra.org/sites/default/files/2026-09/SR-FINRA-2026-021.pdf)
- **[PRATIQUE]** Le courtier crédite le dividende en cash quand il reçoit le paiement, c'est-à-dire à la payable date. Le droit au dividende est fixé par l'ex-date / record date. — [Investor.gov](https://www.investor.gov/glossary-term-categories/how-markets-work) ; [DTCC T+1 Dividend FAQ](https://www.dtcc.com/-/media/Files/PDFs/T2/T1-Dividend-Processing-FAQ.pdf)

### Inferences
- Flux à simuler :
  - **Dépôt ACH** : banque client → courtier (2-3 jours). Crédit provisoire possible pour trader, retrait bloqué environ 4 jours ouvrés. Risque de retour R10 pendant 60 jours, avec reprise du cash et liquidation éventuelle.
  - **Wire** : crédit le jour même, pas de retenue.
  - **Retrait** : uniquement du settled cash non retenu, courtier → banque client.
- Frais sur une vente :
  - Section 31 = montant × 20,60 / 1 000 000 ;
  - TAF = min(quantité × 0,000195 ; 9,79) $ ;
  - seuls les vendeurs paient. Les deux frais sont répercutés au client par le courtier ; la répercussion est une pratique, l'obligation légale pèse sur la bourse ou le membre.

### Gaps
- Le statut de la suspension du TAF (oct.-déc. 2026) n'est pas confirmé.
- Les délais de wire (Fedwire) et le texte officiel des Nacha Operating Rules n'ont pas été consultés directement.
- Les conditions d'Alpaca (instant deposit, délais) n'ont pas été vérifiées.

---

## 6. Protection des données et sécurité des flux : Reg S-P (2024), Reg S-ID, FINRA cybersécurité

### Takeaway
Depuis le 3 décembre 2025 (grands acteurs) et le 3 juin 2026 (petits), la Regulation S-P amendée impose aux broker-dealers trois choses : un programme écrit de réponse aux incidents ; la notification des clients au plus tard 30 jours après la découverte d'un accès non autorisé à des données sensibles ; une notification par les prestataires sous 72 heures. La Regulation S-ID impose un programme de détection de l'usurpation d'identité (red flags).

### Cited Findings
- **[LÉGAL]** Amendements Reg S-P adoptés le 16/05/2024 : programme d'incident response pour détecter les accès non autorisés aux données clients, y répondre et s'en remettre. — [SEC press release 2024-58](https://www.sec.gov/newsroom/press-releases/2024-58)
- **[LÉGAL]** Notification aux personnes touchées « as soon as practicable, but not later than 30 days » après la découverte, avec des exceptions limitées. La notice décrit l'incident, les données concernées et les mesures de protection possibles. — [SEC press release 2024-58](https://www.sec.gov/newsroom/press-releases/2024-58)
- **[LÉGAL]** Les prestataires doivent notifier l'établissement au plus tard 72 heures après avoir détecté une brèche. L'établissement reste responsable de la notification aux clients. — [SEC Reg S-P Small Entity Compliance Guide](https://sec.gov/files/rules/final/2024/regulation-s-p-small-entity-compliance-guide.pdf) ; [Paul Weiss](https://www.paulweiss.com/insights/client-memos/reminder-december-3-2025-compliance-date-for-regulation-s-p-amendments)
- **[LÉGAL]** Dates de conformité : 03/12/2025 pour les grands acteurs (18 mois après publication), 03/06/2026 pour les petits. — [SEC Small Entity Compliance Guide](https://sec.gov/files/rules/final/2024/regulation-s-p-small-entity-compliance-guide.pdf) ; [Holland & Knight, mai 2026](https://www.hklaw.com/en/insights/publications/2026/05/regulation-s-p-amendments-compliance-deadline-approaching) ; [FINRA 2026 Oversight Report, Cybersecurity](https://www.finra.org/rules-guidance/guidance/reports/2026-finra-annual-regulatory-oversight-report/cybersecurity)
- **[LÉGAL]** Regulation S-ID (17 CFR 248.201) : les membres qui offrent des « covered accounts » doivent avoir un programme écrit de prévention de l'usurpation d'identité. Il doit identifier, détecter et traiter les red flags, et être mis à jour périodiquement. — [17 CFR 248.201, Cornell LII](https://www.law.cornell.edu/cfr/text/17/248.201) ; [FINRA, Customer Information Protection](https://www.finra.org/rules-guidance/key-topics/customer-information-protection)
- **[LÉGAL/GUIDANCE]** Le rapport FINRA 2026 rattache la cybersécurité et la fraude à Reg S-P, Reg S-ID et FINRA Rule 3110 (supervision). — [FINRA 2026 Annual Regulatory Oversight Report](https://www.finra.org/rules-guidance/guidance/reports/2026-finra-annual-regulatory-oversight-report/cybersecurity)
- **[LÉGAL]** Les contrôles d'accès au marché (15c3-5) et les registres audit trail ou WORM (17a-4) participent aussi à l'intégrité des flux de transactions (voir sections 3 et 4). — [17 CFR 240.15c3-5](https://www.law.cornell.edu/cfr/text/17/240.15c3-5) ; [17 CFR 240.17a-4](https://www.law.cornell.edu/cfr/text/17/240.17a-4)

### Inferences
- Pour une soutenance sur la sécurité, les arguments transposables au simulateur sont :
  - **données utilisateurs** : minimisation (cf. retrait des PII du CAT en 2025), chiffrement, contrôle d'accès, programme d'incident response avec horloge de notification de 30 jours ;
  - **flux** : contrôle pré-trade 15c3-5, journal append-only horodaté (17a-4), séparation cash client / cash plateforme (15c3-3), rapprochement périodique avec la « banque » (calcul de réserve) ;
  - **identité** : red flags S-ID (changement d'adresse suivi d'un retrait, nouvel IBAN/RIB, connexion inhabituelle).

### Gaps
- Les exigences détaillées de conservation des registres Reg S-P (durées) et le contenu précis du programme d'incident response n'ont pas été extraits de la release finale (34-100155).
- Les constats détaillés du rapport FINRA 2026 (cybersécurité) n'ont pas été lus en entier.
- L'éventuelle Regulation S-P/S-ID « disposal rule » n'a pas été couverte.
