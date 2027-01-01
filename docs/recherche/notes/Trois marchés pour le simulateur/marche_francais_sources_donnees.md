# Sources de données pour le marché français (Euronext Paris) — simulateur pédagogique

Notes rédigées le 22/12/2026. Convention : « [vérifié page fournisseur] » = lu sur la page officielle du fournisseur pendant cette recherche ; « [rapport communautaire] » = GitHub, blog, comparatif tiers ; « [non vérifié] » = connaissance générale non confirmée par une source cette fois-ci (placé en Inférences/Lacunes).

## 1. L'offre d'Euronext elle-même (live.euronext.com, licences, règles d'affichage, programme éducatif)

### Takeaway
L'usage **interne** de données différées est gratuit chez Euronext, et la directive MiFID II oblige Euronext à publier gratuitement des données différées de 15 minutes maximum. En revanche, toute **redistribution** à des tiers (donc l'affichage à des utilisateurs d'une application) relève d'une licence payante. Les pages « historique » de live.euronext.com permettent un téléchargement manuel CSV/Excel. Aucun programme académique n'a été trouvé.

### Cited Findings
- « The use of delayed market data is free of charge if it is used for internal purposes only. » [vérifié page fournisseur] — [Euronext – Market data pricing policies](https://www.euronext.com/en/data/market-data/market-data-pricing-policies)
- Redistribuer des données Euronext à des tiers nécessite une licence et des frais. Le temps réel redistribué est « subject to a licence and fees ». Il existe deux catégories : la distribution en environnement fermé (réseaux, terminaux, datafeeds, avec un Access ID) et l'affichage public sur un site web ou une chaîne TV, **limité à de courts extraits** de données temps réel [vérifié page fournisseur] — [Euronext – Market data pricing policies](https://www.euronext.com/en/data/market-data/market-data-pricing-policies)
- Pour certains produits temps réel, un tarif réduit existe pour les clients particuliers (« retail ») [vérifié page fournisseur] — [Euronext – Market data pricing policies](https://www.euronext.com/en/data/market-data/market-data-pricing-policies)
- Au titre de MiFID II, Euronext est tenu de mettre à disposition gratuitement des données différées, avec un délai maximal de 15 minutes après la publication initiale (résumé du résultat de recherche ; la page n'a pas été relue en entier) — [Euronext – MiFID II](https://euronext.com/data/market-data/mifid-ii)
- La grille tarifaire en vigueur est l'« Information Product Fee Schedule » (version effective au 1er octobre 2026). Le contact licences est databyeuronext@euronext.com — [Fee Schedule 1 Oct 2026 (PDF)](https://connect2.euronext.com/sites/default/files/documentation/data/Information%20Product%20Fee%20Schedule%20%28effective%201%20October%202026%29_4.pdf) ; [Euronext – pricing policies](https://www.euronext.com/en/data/market-data/market-data-pricing-policies)
- Changements au 1er octobre 2026 : suppression des frais d'affichage professionnel pour Euronext Milan All Markets, et passage des frais « Page View » à une base par utilisateur (résumé du résultat de recherche, PDF non lu en entier) — [Fee Schedule 1 Oct 2026](https://connect2.euronext.com/sites/default/files/documentation/data/Information%20Product%20Fee%20Schedule%20%28effective%201%20October%202026%29_4.pdf)
- Exemple chez Euronext Athens : l'usage « non-display » de données différées de 15 minutes ou plus est exempt de frais de la bourse — [Euronext Athens Annex B 2026](https://athens.euronext.com/sites/default/files/2026-05/Euronext_Athens_260101_04.ANNEX-B-NON-DISPLAY-PRICE-LIST-2026.pdf)
- Les pages « popout » de live.euronext.com affichent l'historique quotidien (ouverture, plus haut, plus bas, clôture), par exemple pour le CAC 40 (FR0003500008-XPAR). Elles proposent aussi un dialogue de téléchargement au format Excel (.xls), CSV ou TXT, avec des champs de dates « from/to ». Des pages « getIntradayPrice » existent également par ISIN — [CAC 40 historique](https://live.euronext.com/fr/popout-page/getHistoricalPrice/FR0003500008-XPAR) ; [exemple intraday CAC 40 Equal Weight](https://live.euronext.com/popout-page/getIntradayPrice/QS0011159777-XPAR)
- L'offre « Historical Data » d'Euronext (CSV compressé ou PCAP brut via SFTP, CAC 40 inclus) passe par datasolutions@euronext.com, ce qui en fait une offre commerciale ou professionnelle — [Euronext – Historical Data](https://euronext.com/fr/node/539)
- La page de pricing ne mentionne **aucun** programme académique ou éducatif — [Euronext – Market data pricing policies](https://www.euronext.com/en/data/market-data/market-data-pricing-policies)

### Inferences
- Un simulateur étudiant qui **stocke** des cours différés ou EOD téléchargés depuis live.euronext.com, puis les **ré-affiche** à des utilisateurs, se situe juridiquement dans la « redistribution ». Pour un prototype non commercial présenté à un jury, l'argument défendable est le suivant : usage interne et pédagogique, pas de diffusion publique, et mention de la source. Il faut toutefois dire clairement au jury qu'une mise en production publique exigerait une licence Euronext.
- Le téléchargement CSV manuel depuis les pages popout constitue la source **la plus officielle** pour constituer une base de replay CAC 40 et des constituants. Il ne s'agit pas d'une API : l'automatiser reviendrait à du scraping, ce que les CGU pourraient interdire (non vérifié).

### Gaps
- Le montant exact du frais d'affichage « non-professional » pour les données différées ou EOD n'a pas été trouvé (le PDF de la grille 2026 n'a pas été lu en entier).
- La profondeur d'historique proposée en téléchargement sur les pages popout n'est pas confirmée (deux ans ? plus ?). Il faut ouvrir la page et tester.
- Les conditions d'utilisation de live.euronext.com (euronext.com/terms-use) n'ont pas été lues, notamment sur le scraping et la réutilisation.

## 2. Comparatif des fournisseurs tiers (couverture .PA, historique, intraday, délai, quotas, prix, CGU)

### Takeaway
Pour Euronext Paris à coût faible, **EODHD** est l'option payante la plus claire : 19,99 $/mois pour l'EOD sur 30 ans et plus, 29,99 $ avec intraday, et 50 % de réduction pour les étudiants. Son offre gratuite se limite à 20 appels par jour et un an d'historique. **Twelve Data** ne donne l'UE qu'à partir de son plan Pro (99 $/mois et plus) et interdit l'affichage externe sur les plans individuels. **Massive (ex-Polygon) ne couvre que les États-Unis.** Yahoo/yfinance reste gratuit, mais non officiel et réservé à un usage personnel. Stooq exige une clé API depuis début 2026.

### Cited Findings

**EODHD** [vérifié page fournisseur]
- Plan Sandbox gratuit : 20 appels par jour, 20 requêtes par minute, 1 an d'historique EOD, données « live » différées de 15 minutes, pas d'intraday ni de fondamentaux. Bonus de bienvenue de 500 appels — [EODHD Pricing](https://eodhd.com/pricing)
- Historian (EOD monde entier) : 19,99 $/mois (199 $/an), 100 000 appels par jour, historique de 30 ans et plus. Active Trader (EOD + intraday) : 29,99 $/mois, avec WebSocket limité à 50 tickers. ALL-IN-ONE : 99,99 $/mois — [EODHD Pricing](https://eodhd.com/pricing)
- Coût par requête : 1 appel pour l'EOD ou le live, 5 pour l'intraday ou les news, 10 pour les fondamentaux, 100 et plus pour le bulk (résumé du résultat de recherche) — [EODHD Pricing](https://eodhd.com/pricing)
- **Remise étudiante de 50 % sur tous les abonnements pendant 12 mois** pour un usage éducatif — [EODHD Pricing](https://eodhd.com/pricing)
- Plans « Personal use », distincts des plans « Commercial / B2B ». Les données ne proviennent pas d'un flux de bourse : elles sont agrégées par VWAP à partir de plus de 100 sources et sont « not necessarily real-time nor accurate » — [EODHD Pricing](https://eodhd.com/pricing)
- Des fiches EODHD existent pour des tickers .PA, par exemple l'indice CAC 40 NR (PX1NR.PA), ce qui atteste la couverture de Paris — [EODHD PX1NR.PA](https://eodhd.com/financial-summary/PX1NR.PA)

**Twelve Data** [vérifié page fournisseur]
- Basic gratuit : 8 crédits par minute, 800 par jour, couvrant les actions US, le forex et la crypto (3 marchés) ; plan non licencié pour un usage commercial. Grow (29 à 79 $/mois) ajoute l'**EOD actions mondiales**. Pro (99 à 229 $/mois) ajoute les « Real-time EU market data ». Ultra : 329 à 999 $/mois — [Twelve Data Pricing](https://twelvedata.com/pricing.md)
- Les plans individuels sont « licensed for personal or internal use » : les données ne doivent pas être montrées hors de l'organisation. Un affichage à des clients, des utilisateurs ou au public exige un plan Business — [Twelve Data Pricing](https://twelvedata.com/pricing.md)
- L'article de support Euronext Paris (XPAR) indiquerait un délai de 15 minutes [rapport via résultat de recherche ; la page renvoie aujourd'hui une erreur 404] — [Twelve Data – XPAR](https://support.twelvedata.com/en/articles/5740081-euronext-paris-xpar)

**Alpha Vantage**
- Clé gratuite limitée à 25 requêtes par jour, avec une mention d'usage illimité pour les projets open source ou éducatifs vérifiés [page officielle, via résultat de recherche] — [Alpha Vantage – API key](https://www.alphavantage.co/support/api-key)
- Limite de 5 requêtes par minute [rapport communautaire] — [Macroption](https://www.macroption.com/alpha-vantage-api-limits/). Avec une clé gratuite, la série quotidienne serait limitée aux 100 derniers points [rapport communautaire] — [Improvado](https://improvado.io/docs/alpha-vantage-troubleshooting)
- Couverture internationale contestée : Coupler.io affirme qu'Alpha Vantage couvre les actions internationales, tandis qu'APILayer le décrit comme « primarily US centric » — [Coupler FAQ](https://docs.coupler.io/sources/category/finance-and-accounting/alpha-vantage/faq) ; [APILayer](https://apilayer.com/marketstack-vs-alphavantage)

**Finnhub**
- Finnhub vend un abonnement de données Euronext à **49,99 $/mois**, qui couvre Paris (PA), Amsterdam, Lisbonne, Bruxelles, Oslo, Londres et Dublin (résumé du résultat de recherche) — [Finnhub – Euronext EOD Level 1](https://finnhub.io/euronext-end-of-day-level-1-data)
- La page pricing liste des « International Market Data » (TSX, LSE, Euronext, Deutsche Börse) et précise que les autres marchés internationaux sont en EOD uniquement. L'attribution par palier est ambiguë et la page n'a pas pu être lue (contenu chargé en JavaScript) — [Finnhub Pricing](https://finnhub.io/pricing)

**Marketstack (APILayer)**
- Plan gratuit : 100 requêtes **par mois**, EOD uniquement, 12 mois d'historique. L'intraday commence au plan Basic. Starter : 9,99 $/mois pour 10 000 requêtes. Professional : 49,99 $/mois pour 100 000 requêtes, intraday inclus — [Marketstack Pricing](https://marketstack.com/pricing) ; [Marketstack FAQ](https://marketstack.com/faq) ; [APILayer](https://apilayer.com/products/marketstack/)
- La couverture XPAR n'a pas été confirmée par cette recherche.

**Massive (ex-Polygon.io)**
- « We currently only support US markets » [vérifié base de connaissances fournisseur, non datée] — [Massive KB](https://massive.com/knowledge-base/article/does-massive-offer-international-data)
- Polygon.io a été renommé Massive le 30/10/2025 [rapport communautaire] — [DEV Community](https://dev.to/pickuma/tiingo-vs-polygonio-market-data-apis-for-indie-quant-projects-in-2026-2j2e)

**Tiingo**
- Couverture internationale documentée pour l'Amérique du Nord et l'Asie-Pacifique ; l'Europe n'est pas mentionnée. L'offre gratuite donne de l'EOD avec des plafonds horaires et journaliers modestes [rapport communautaire] — [DEV Community](https://dev.to/pickuma/tiingo-vs-polygonio-market-data-apis-for-indie-quant-projects-in-2026-2j2e)

**Yahoo Finance / yfinance** [rapports communautaires]
- yfinance n'est ni affilié ni approuvé par Yahoo. Le README renvoie aux CGU de Yahoo et précise que l'API est destinée à un usage personnel — [yfinance README](https://raw.githubusercontent.com/ranaroussi/yfinance/main/README.md)
- Les CGU de l'API Yahoo interdiraient de générer des revenus sans accord écrit (selon un concurrent) — [Massive vs yfinance](https://massive.com/compare/massive-vs-yfinance)
- Yahoo ne publie pas ses limites de débit. Un utilisateur a signalé des erreurs 429 après environ 950 tickers (novembre 2024). Des erreurs « bad crumb » ont été signalées en mai 2025 — [GitHub issue #2128](https://github.com/ranaroussi/yfinance/issues/2128) ; [Massive vs yfinance](https://massive.com/compare/massive-vs-yfinance)
- Un concurrent affirme, sans confirmation de Yahoo, que les téléchargements historiques auraient été réservés aux abonnés payants début 2025 — [DEV Community](https://dev.to/kevin_menesesgonzlez/i-replaced-yahoo-finance-with-eodhd-heres-what-changed-1c8k)

**Stooq** [rapports communautaires]
- Depuis début 2026 (mars 2026 selon une issue GitHub), le téléchargement CSV de Stooq exige une clé API, obtenue via un CAPTCHA sur le site. Sans clé, le service renvoie une page HTML au lieu du CSV, ce qui casse la source « stooq » de pandas-datareader — [pandas-datareader #1012](https://github.com/pydata/pandas-datareader/issues/1012)
- Un quota journalier s'appliquerait — [apis.io Stooq](https://apis.io/apis/stooq/stooq-q-api/)

**Boursorama**
- Les mentions légales soumettent la reproduction, totale ou partielle, des bases de données du site à une autorisation expresse et préalable de l'éditeur, quel que soit le procédé — [Boursorama – mentions légales et CGU](https://www.boursorama.com/aide/mentions-legales-et-cgu)

### Inferences
- Le scraping de Boursorama est à exclure pour un projet présenté à un jury français : la clause sur les bases de données s'y oppose. Investing.com relève très probablement du même cas (non vérifié).
- Stooq reste utilisable pour constituer un jeu de données initial une seule fois, mais l'obtention de la clé par CAPTCHA rend son automatisation fragile. Le bot ne doit pas résoudre le CAPTCHA : c'est l'étudiant qui le fait à la main.
- Le rapport qualité/prix/clarté juridique est meilleur chez EODHD avec la remise étudiante (environ 10 $/mois pour l'EOD sur 30 ans et plus, environ 15 $/mois avec intraday) que chez Twelve Data. Ce dernier exige le plan Pro à 99 $ et plus pour l'UE, avec une licence d'usage interne seulement.
- Couverture .PA de Yahoo (suffixe .PA) et de Stooq (Paris) : il est connu qu'elle existe, mais cette recherche ne l'a pas vérifiée [non vérifié].

### Gaps
- Investing.com : couverture, API et CGU non recherchés faute de budget.
- Couverture exacte de Paris dans le plan gratuit de Finnhub (page pricing illisible).
- CGU d'EODHD sur l'affichage aux utilisateurs finaux d'une application (le pricing ne le dit pas ; les Terms & Conditions n'ont pas été lus).
- Couverture de Paris par Stooq, Marketstack et Tiingo, et profondeur de l'historique .PA sur Yahoo : non confirmées.

## 3. Sources publiques et officielles (data.gouv.fr, Banque de France, AMF, BCE, INSEE)

### Takeaway
Pour les **taux**, la BCE (€STR, courbes de taux de la zone euro depuis 2004) et Webstat de la Banque de France offrent des données gratuites accessibles par API. La Banque de France **ne publie plus les taux OAT depuis juillet 2024** et renvoie vers l'Agence France Trésor. Aucune de ces sources ne fournit de cours d'actions.

### Cited Findings
- La BCE ne facture pas le €STR et n'en licencie pas l'usage. Le taux est publié à 08h00 CET chaque jour ouvré TARGET2, et la série est disponible sur l'ECB Data Portal — [BCE – €STR](https://www.ecb.europa.eu/stats/financial_markets_and_interest_rates/euro_short-term_rate/html/index.en.html) ; [ECB Data Portal EST](https://data.ecb.europa.eu/data/datasets/EST/data-information)
- Les courbes de taux de la zone euro sont mises à jour chaque jour ouvré TARGET à 12h00 CET, avec un historique quotidien depuis le 06/09/2004 et un format SDMX — [BCE – Euro area yield curves](https://www.ecb.europa.eu/stats/financial_markets_and_interest_rates/euro_area_yield_curves/html/index.en.html)
- Webstat (Banque de France) propose une série €STR, une rubrique « taux d'intérêt de marché » et une API via un portail développeur — [Webstat €STR](https://webstat.banque-france.fr/fr/catalogue/ESTR) ; [Webstat taux de marché](https://webstat.banque-france.fr/fr/themes/taux-et-cours/taux-interet-de-marche/)
- Depuis le 10/07/2024, la Banque de France ne publie plus les taux OAT et renvoie vers l'Agence France Trésor — [Banque de France – Taux et cours](https://www.banque-france.fr/en/publications-et-statistiques/statistiques/themes-statistiques-et-series-webstat-associees/taux-et-cours)
- Une série mensuelle FM.M.FR.EUR.FR2.BB.FR10YT_RR.YLD (probablement le rendement souverain français à 10 ans) existe sur Webstat ; son statut de mise à jour n'est pas confirmé — [Webstat FR10YT](https://webstat.banque-france.fr/fr/catalogue/fm/FM.M.FR.EUR.FR2.BB.FR10YT_RR.YLD)

### Inferences
- Le €STR (BCE) peut servir de **taux sans risque** pour le simulateur : rémunération du cash, et paramètre r pour valoriser des options CAC 40 par Black-Scholes. C'est gratuit, officiel et défendable devant un jury français.

### Gaps
- AMF (BDIF : déclarations, franchissements de seuils), INSEE (macro) et data.gouv.fr n'ont pas été explorés. Ce sont des sources utiles pour le contexte, pas pour les prix.
- Le format et l'accès des taux OAT quotidiens de l'Agence France Trésor n'ont pas été vérifiés.

## 4. Données de dérivés Euronext gratuites (options et futures CAC 40, volatilité implicite, VCAC)

### Takeaway
Aucune source **gratuite et structurée** de prix d'options CAC 40 n'a été trouvée. Euronext publie gratuitement les **spécifications de contrat** (PXA : 10 € par point d'indice, style européen), mais les cotations passent par des vendeurs comme Bloomberg ou LSEG. Rien n'a été trouvé sur l'indice VCAC.

### Cited Findings
- Option sur indice CAC 40 (PXA, Euronext Paris) : 10 € par point d'indice, tick minimum de 0,10 point (soit 1 € par contrat), style européen avec exercice à l'échéance uniquement, carnet central de 09h01 à 17h30 CET. Il existe aussi des options quotidiennes et hebdomadaires — [Euronext – PXA spécifications](https://live.euronext.com/en/product/index-options/PXA-DPAR/contract-specification) ; [Liste des options sur indices Paris](https://live.euronext.com/en/markets/paris/index-derivatives/options/list)
- La page produit PXA n'affiche aucun prix lisible sans JavaScript, ni volatilité implicite, ni téléchargement. Elle indique seulement les codes vendeurs : Bloomberg « CAC<index>OMON » et LSEG « 0#FCHI*.p » — [Euronext – PXA](https://live.euronext.com/en/product/index-options/PXA-DPAR)
- Twelve Data, EODHD et Massive ne proposent des options que sur le marché US. EODHD annonce une « API options US EOD sur plus de 6 000 actions » — [EODHD](https://eodhd.com/financial-summary/TELEP.AS) ; [Massive KB](https://massive.com/knowledge-base/article/does-massive-offer-international-data)

### Inferences
- Approche la plus défendable pour un volet « options » du marché français : **générer synthétiquement** les prix d'options CAC 40 par Black-Scholes. On prendrait le sous-jacent CAC 40 réel (historique EOD), le €STR de la BCE comme taux, et une volatilité historique calculée sur le CAC 40 en guise de proxy de volatilité implicite. Les spécifications réelles du PXA (multiplicateur 10 €, style européen, échéances) donneraient le réalisme. Il faut le présenter honnêtement au jury comme des « options simulées sur sous-jacent réel ».
- Les pages live.euronext.com affichent probablement les cotations différées des options (chargées en JavaScript). Les extraire serait du scraping, et leur redistribution relève de la licence Euronext.

### Gaps
- VCAC : aucune source trouvée, ni sur sa disponibilité gratuite (historique) ni sur son statut actuel.
- Il n'a pas été vérifié si live.euronext.com propose un historique téléchargeable des settlement prices des options et futures CAC 40 (FCE).
- Les fichiers EOD de dérivés et leur tarif chez Euronext Data Solutions n'ont pas été vérifiés.

## 5. Combinaison la plus défendable : (a) base de replay historique, (b) flux « quasi temps réel »

### Takeaway
(a) **Replay** : télécharger l'EOD une fois puis le stocker dans PostgreSQL. La source peut être EODHD Historian (avec remise étudiante, 30 ans et plus, tickers .PA) ou, gratuitement, l'export CSV manuel des pages historiques de live.euronext.com, qui est la source primaire et la plus officielle. (b) **Quasi temps réel** : le différé 15 minutes d'EODHD est inclus même dans le plan gratuit, mais limité à 20 appels par jour ; il faut donc un plan payant ou un cache agressif. L'intraday et le WebSocket (50 tickers) demandent EODHD Active Trader. Twelve Data et Finnhub (add-on Euronext à 49,99 $) sont plus chers ou plus restrictifs.

### Cited Findings
- EODHD : le plan gratuit inclut le live différé de 15 minutes avec 1 an d'EOD et 20 appels par jour. Historian à 19,99 $ pour 30 ans et plus. Active Trader à 29,99 $ pour l'intraday et le WebSocket sur 50 tickers. Remise étudiante de 50 % — [EODHD Pricing](https://eodhd.com/pricing)
- Les plans individuels de Twelve Data interdisent l'affichage hors organisation, et l'UE n'est accessible qu'à partir du plan Pro — [Twelve Data Pricing](https://twelvedata.com/pricing.md)
- L'usage interne des données différées Euronext est gratuit, mais leur redistribution est soumise à licence — [Euronext – pricing policies](https://www.euronext.com/en/data/market-data/market-data-pricing-policies)
- Taux : €STR et courbes de taux BCE gratuits et non licenciés — [BCE – €STR](https://www.ecb.europa.eu/stats/financial_markets_and_interest_rates/euro_short-term_rate/html/index.en.html)

### Inferences
- Architecture défendable devant un jury :
  1. Un job d'ingestion Spring Boot charge l'EOD des 40 valeurs du CAC 40 et de l'indice dans PostgreSQL, depuis EODHD (clé personnelle étudiante) ou depuis des CSV Euronext importés à la main. C'est le marché « rejoué en boucle », sur le modèle du marché tunisien existant.
  2. Un mode « réel » interroge le différé 15 minutes d'EODHD à faible fréquence, par exemple une requête par lot toutes les N minutes et uniquement pour les valeurs consultées, puis met le résultat en cache. On affiche explicitement « différé 15 min – source EODHD / Euronext ».
  3. Le €STR de la BCE sert de taux.
  4. Les options CAC 40 sont simulées par Black-Scholes avec les spécifications PXA.
- Arguments juridiques à présenter :
  - usage pédagogique interne, non commercial et non public ;
  - mention des sources ;
  - aucun scraping de Boursorama, Yahoo ou Investing ;
  - conscience qu'une diffusion publique exigerait une licence Euronext ou un plan B2B du fournisseur.
- yfinance peut servir en **secours de développement**, mais ne doit pas apparaître comme source officielle dans la soutenance, car son statut est non officiel et réservé à un usage personnel.

### Gaps
- Délai réel effectif du « live » EODHD sur les tickers .PA, et éventuel quota spécifique : à tester avec une clé.
- Les CGU d'EODHD sur l'affichage des données dans une application multi-utilisateurs n'ont pas été vérifiées.
- Prix et conditions de l'offre « Business » de Twelve Data et des plans commerciaux d'EODHD non relevés.
