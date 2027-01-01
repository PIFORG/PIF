# Marché américain pour le simulateur PIF : sources de données (historique, temps réel, options), règles de marché et combinaison recommandée

Notes rédigées le 22/12/2026. Contexte : le simulateur PIF (Spring Boot + PostgreSQL) a déjà un marché tunisien (BVMT, peu liquide, rejeu de données journalières) et va ajouter Euronext Paris. Le marché américain doit montrer un **autre type de marché** : intraday, très liquide, sessions étendues, coupe-circuits dynamiques, culture des options.

Avertissement général : beaucoup de comparatifs « meilleure API boursière 2026 » sont écrits par des concurrents (Massive, FMP, Alpha Vantage…) ou sont des pages SEO. Je donne la priorité aux pages officielles des fournisseurs et des régulateurs, et je signale les contradictions.

---

## 1. Données historiques US gratuites (profondeur, qualité, licence)

### Takeaway
La meilleure source historique gratuite pour un projet étudiant en 2026 est **Alpaca Market Data (plan Basic gratuit)** : barres historiques depuis 2016, 200 appels/min, avec la seule restriction de ne pas interroger les 15 dernières minutes. Cela permet de **rejouer de l'intraday (barres minute)**, ce qui différencie nettement le marché US du rejeu journalier BVMT. Stooq (fichiers en masse) et Tiingo sont de bons compléments pour le journalier long terme. yfinance est fragile et ses données sont réservées à un usage personnel. IEX Cloud n'existe plus.

### Cited Findings
**Alpaca (gratuit, compte requis)**
- Plan Basic (gratuit) : historique actions disponible « depuis 2016 », restriction « Latest 15 minutes only » sur l'historique, 200 appels/min pour l'historique (10 000/min sur Algo Trader Plus à 99 $/mois) — [Alpaca, About Market Data API](https://docs.alpaca.markets/docs/about-market-data-api)
- Basic est le plan par défaut des comptes Paper et Live, gratuit. La « Trading API » est destinée aux particuliers qui tradent via Alpaca ou construisent des applications de trading personnelles, la « Broker API » aux entreprises — [Alpaca, About Market Data API](https://docs.alpaca.markets/docs/about-market-data-api)
- Les plans plus anciens (30 symboles websocket, palier à 9 $/mois) décrits dans la doc « deprecated » ne sont plus à jour — [Alpaca deprecated docs](https://alpaca.markets/deprecated/docs/trading-on-alpaca/market-data) (signalé comme obsolète)

**Tiingo**
- Offre gratuite : 50 requêtes/heure, 1 000/jour, 1 Go/mois de bande passante, 500 symboles uniques/mois. Les comptes gratuits sont « individual, internal use only », données pour usage interne et personnel, pas de redistribution sans contacter les ventes — [Tiingo documentation](https://api.tiingo.com/documentation) ; le plafond de 500 symboles vient d'une page concurrente [Massive vs Tiingo](https://massive.com/compare/massive-vs-tiingo) (à vérifier)

**Stooq**
- Depuis début 2026 environ, l'accès scripté exige une clé API obtenue via un CAPTCHA (lien du type `stooq.com/q/d/?s=TICKER&get_apikey`). Sans clé, Stooq renvoie une page HTML au lieu du CSV. Un quota journalier s'applique (« Exceeded the daily hits limit ») — [pandas-datareader issue #1012](https://github.com/pydata/pandas-datareader/issues/1012) ; [pystooq](https://github.com/wegar-2/pystooq)
- Des instantanés en masse de toute la base (12 000+ titres) existent en ZIP de CSV sur `stooq.com/db/h/`, à télécharger manuellement derrière un CAPTCHA (non scriptable) — [QuantStart, Introduction to Stooq](https://www.quantstart.com/articles/an-introduction-to-stooq-pricing-data) ; [ChartOasis](https://www.chartoasis.com/?p=1001)
- Je n'ai trouvé aucune annonce officielle de Stooq datant ce changement.

**Yahoo Finance / yfinance**
- Le README de yfinance rappelle que l'API Yahoo est « intended for personal use only » et renvoie aux conditions de Yahoo pour les droits sur les données ; le code est sous licence Apache, mais les données appartiennent à Yahoo — [yfinance README](https://raw.githubusercontent.com/ranaroussi/yfinance/main/README.md)
- Erreurs fréquentes `YFRateLimitError: Too Many Requests` en 2025 (versions 0.2.57 à 0.2.59), et cassures quand Yahoo change ses endpoints (ex. mai 2025, erreurs de « crumb ») — [yfinance issue #2422](https://github.com/ranaroussi/yfinance/issues/2422) ; [discussion #2431](https://github.com/ranaroussi/yfinance/discussions/2431)
- Une page vendeur affirme que les conditions de l'API Yahoo interdisent d'en tirer un revenu sans autorisation écrite — [Massive vs yfinance](https://massive.com/compare/massive-vs-yfinance) (source intéressée)

**Alpha Vantage / Twelve Data**
- Alpha Vantage gratuit : jusqu'à 25 requêtes/jour sur la plupart des jeux de données — [Alpha Vantage, Free API key](https://www.alphavantage.co/support/) ; une limite de 5 req/min est citée par des tiers seulement — [Macroption](https://www.macroption.com/alpha-vantage-api-limits/)
- Twelve Data Basic (gratuit) : 8 crédits/min, 800/jour (remise à zéro à minuit UTC), plan réservé à l'évaluation, non licencié pour un usage commercial — [Twelve Data pricing](https://twelvedata.com/pricing)

**Massive (ex-Polygon.io)**
- Stocks Basic à 0 $ (« Great for trying our APIs »), décrit par des tiers comme fin de journée à 5 appels/min. Le différé 15 min commence à Stocks Starter (29 $/mois, 5 ans d'historique). Le temps réel commence à Stocks Advanced (199 $/mois, 20+ ans d'historique, websockets, « individual use only ») — [Massive pricing](https://massive.com/pricing) ; [apicostcalc, rebrand Polygon→Massive](https://apicostcalc.com/blog/polygon-massive-rebrand-api-pricing.html)
- La date du changement de nom est incohérente selon les sources (30/10/2025 vs début 2026) — [apicostcalc](https://apicostcalc.com/blog/polygon-massive-rebrand-api-pricing.html)

**Kaggle**
- « Huge Stock Market Dataset » : actions et ETF NYSE/NASDAQ/NYSE MKT, OHLCV journalier, **mis à jour au 10/11/2017** (donc figé, obsolète pour 2026) — [GTS, fiche du dataset](https://gts.ai/dataset-download/huge-stock-market/) (page tierce)
- Dataset jacksoncrow (NASDAQ) : construit à partir de Yahoo via yfinance, donc hérite des conditions Yahoo — [Baselight, jacksoncrow](https://baselight.app/u/kaggle/dataset/jacksoncrow_stock_market_dataset)

**IEX Cloud (fermé)**
- IEX Cloud a cessé ses produits de données le **31 août 2024** (clients prévenus le 31 mai). Activité déficitaire, moins de 2 % du chiffre d'affaires d'IEX Group — [WatersTechnology](https://waterstechnology.com/data-management/7951882/iex-cloud-closure-forces-fintech-clients-to-seek-data-alternatives) ; [Integrity Research](https://www.integrity-research.com/iex-cloud-shuttered-though-former-execs-acquire-assets/)
- D'anciens dirigeants ont racheté les actifs juste avant la fermeture — [WatersTechnology](https://waterstechnology.com/trading-tech/7951983/facing-platform-shutdown-former-iex-cloud-head-buys-its-assets-in-11th-hour-bid). Tout tutoriel qui cite IEX Cloud est obsolète.

### Inferences
- Pour le rejeu, **Alpaca** donne en principe des barres minute consolidées sur 10 ans gratuitement, puisque la restriction du plan Basic ne concerne que les 15 dernières minutes. C'est l'atout pédagogique majeur : on rejoue une séance US minute par minute, avec le pic d'ouverture et de clôture, ce que la BVMT ne permet pas.
- Stratégie d'ingestion recommandée : un import unique (job Spring Batch ou script) d'une liste fermée (≈ 20 à 50 tickers : AAPL, MSFT, NVDA, SPY, QQQ, TSLA, JPM…) stocké dans PostgreSQL. Le simulateur rejoue ensuite depuis la base, sans dépendre de l'API à l'exécution.
- yfinance et Kaggle sont à éviter comme source principale (fragilité, licence Yahoo, datasets figés). Ils restent utilisables en secours pour un prototype.

### Gaps
- Je n'ai pas vérifié si les barres historiques Alpaca du plan Basic sont ajustées des splits et dividendes (paramètre `adjustment`) ni quel flux (SIP ou IEX) est servi par défaut pour l'historique gratuit. À tester avec une clé.
- Je n'ai trouvé ni le texte officiel des conditions Yahoo ni la licence exacte du dataset Kaggle.
- Nasdaq Data Link (ex-Quandl) : non couvert (pas de source 2026 trouvée sur une offre US gratuite). L'ancien jeu WIKI gratuit est réputé arrêté, mais ce n'est pas vérifié ici.
- Je n'ai pas vérifié si Stooq fournit des cours ajustés.

---

## 2. Cotations US temps réel ou quasi temps réel, gratuites ou peu chères (2026)

### Takeaway
Deux options gratuites crédibles avec websocket : **Alpaca Basic** (temps réel, **bourse IEX uniquement**, 30 symboles en websocket) et **Finnhub Free** (US, websocket 50 symboles, environ 60 appels/min selon des tiers). Tiingo donne aussi le flux IEX gratuit (avec 15 ms de délai) mais pour un usage interne seulement. Massive n'a pas de temps réel gratuit (199 $/mois). Aucun plan gratuit n'autorise clairement la **redistribution** à plusieurs utilisateurs. Pour un projet étudiant non commercial et une démo de jury, c'est acceptable, à condition de le mentionner.

### Cited Findings
- **Alpaca Basic** : flux temps réel « IEX exchange only », 30 symboles en websocket actions ; Algo Trader Plus (99 $/mois) : toutes les bourses US (SIP), symboles illimités — [Alpaca, About Market Data API](https://docs.alpaca.markets/docs/about-market-data-api)
- Alpaca : sur le plan gratuit, certains endpoints « latest » qui reposent uniquement sur le SIP ne sont pas accessibles — [Alpaca Market Data FAQ](https://docs.alpaca.markets/us/docs/market-data-faq.md)
- **Finnhub Free** : la page tarifaire officielle indique une couverture US et une limite websocket de 50 symboles (illimité sur les plans payants) — [Finnhub pricing](https://finnhub.io/pricing) (vu via l'extrait de recherche ; la page n'a pas pu être rendue par l'outil). Le chiffre de 60 appels/min vient de tiers seulement — [DataGlobeHub, Finnhub API](https://dataglobehub.com/api-finder/finnhub-api/)
- Finnhub : contradiction sur le délai. Certaines pages parlent de temps réel US sur le plan gratuit, d'autres de 15 min de délai. Les prix des plans payants varient aussi selon les sources (2 500 $ vs 3 500 $/mois pour « All-in-One ») — [Massive vs Finnhub](https://massive.com/compare/massive-vs-finnhub) (concurrent) ; [Finnhub pricing](https://finnhub.io/pricing)
- **Tiingo IEX** : websocket `wss://api.tiingo.com/iex` (top-of-book et dernière transaction IEX), accessible au plan gratuit. Un délai de 15 ms est imposé depuis juin 2022 par IEX pour que la donnée reste gratuite ; le flux non retardé coûte 500 $/mois payés directement à IEX — [Tiingo IEX API](https://api.tiingo.com/products/iex-api) ; [Tiingo websocket IEX docs](https://api.tiingo.com/docs/iex/realtime)
- **Massive** : temps réel uniquement à partir de Stocks Advanced (199 $/mois, 159 $ en annuel), mention « Individual use only » ; différé 15 min à partir de Starter (29 $/mois) — [Massive pricing](https://massive.com/pricing)
- **Twelve Data** Basic : 8 crédits/min, 800/jour, non licencié commercial — [Twelve Data pricing](https://twelvedata.com/pricing)
- **Alpha Vantage** gratuit : 25 requêtes/jour, inadapté au temps réel — [Alpha Vantage](https://www.alphavantage.co/support/)
- **IEX Cloud** : fermé le 31/08/2024 (voir section 1) — [WatersTechnology](https://waterstechnology.com/data-management/7951882/iex-cloud-closure-forces-fintech-clients-to-seek-data-alternatives)

### Inferences
- Architecture conseillée : **une seule connexion websocket côté backend** (Spring Boot, client WebSocket vers Alpaca ou Finnhub) qui alimente un cache ou une table `live_quote`, puis une diffusion aux navigateurs via STOMP/SSE. Cela respecte les plafonds de 30 ou 50 symboles et une connexion par clé.
- « IEX only » signifie que le prix temps réel est celui d'une seule bourse (dernière transaction IEX), pas le NBBO consolidé. C'est un point pédagogique à expliquer (fragmentation du marché US en plusieurs bourses, SIP, NBBO), et non un défaut à cacher.
- Le flux « live » n'est utile qu'aux heures de cotation US (15 h 30 à 22 h, heure de Tunis/Paris, hors décalages d'heure d'été). En dehors, le simulateur bascule sur le rejeu, ce qui justifie la combinaison des deux modes.
- Licence : tous les plans gratuits examinés sont « personal / internal / individual / non-commercial ». Une démo académique non commerciale est le cas d'usage le plus défendable, mais un déploiement public ouvert à des tiers nécessiterait un plan licencié pour l'affichage (« display ») ou la redistribution.

### Gaps
- Je n'ai pas pu lire le texte complet de la page tarifaire Finnhub ni ses conditions (rendu JS). La limite exacte d'appels et le caractère réel ou différé du flux gratuit restent à confirmer en créant une clé.
- Je n'ai pas trouvé les clauses précises d'Alpaca sur l'affichage des données du plan Basic à d'autres utilisateurs.
- Pas de chiffre sourcé dans cette recherche sur la part de marché d'IEX dans le volume US (souvent citée à 2-3 %).

---

## 3. Données d'options US (chaînes, bid/ask, volatilité implicite, grecques) et VIX

### Takeaway
Il n'existe pas de source d'options US à la fois gratuite, complète et clairement licenciée. Les options réalistes pour un étudiant : **Alpaca Basic (flux « indicative » gratuit, historique options depuis février 2024)**, **Tradier (chaînes avec grecques et volatilité implicite fournies par ORATS, paramètre `greeks=true`)**, et Yahoo via yfinance (non officiel). Le flux OPRA réel est payant (99 $/mois chez Alpaca ; Intrinio et Massive sont plus chers). Les **données VIX journalières sont gratuites chez Cboe** (depuis 1990). La solution la plus robuste pédagogiquement : récupérer le sous-jacent et la volatilité implicite et le VIX réels, et **calculer prix et grecques en interne (Black-Scholes)**.

### Cited Findings
- **Alpaca options** : plan Basic = « Indicative Pricing Feed » (200 cotations en websocket) ; Algo Trader Plus (99 $/mois) = flux OPRA (1 000 cotations) — [Alpaca, About Market Data API](https://docs.alpaca.markets/docs/about-market-data-api)
- Alpaca : historique options disponible **depuis février 2024** seulement. Le flux indicatif est un dérivé gratuit de l'OPRA : ses cotations « are not actual OPRA quotes », et les transactions du flux indicatif sont retardées de 15 min — [Alpaca, Historical Option Data](https://docs.alpaca.markets/docs/historical-option-data)
- Alpaca liste les grecques parmi les données historiques disponibles, sans préciser si les endpoints snapshot/chain les incluent — [Alpaca, Historical Option Data](https://docs.alpaca.markets/docs/historical-option-data)
- **Tradier** : l'endpoint « Get options chains » fournit « comprehensive Greek metrics and implied volatility data powered by ORATS », avec le paramètre `greeks` (faux par défaut) — [Tradier docs, options chains](https://docs.tradier.com/reference/brokerage-api-markets-get-options-chains)
- **Massive options** : pas de prix d'options sur la page tarifaire individuelle ; la page « business » mentionne des trades et cotations différés de 15 min sur toutes les bourses US d'options à 499 $/mois — [Massive pricing](https://massive.com/pricing) ; [Massive business options](https://massive.com/business-options). Un client open source affirme que le palier gratuit donne des options différées de 15 min, ce qui **contredit** les autres sources — [market-feed docs](https://piyushgupta344.github.io/market-feed/modules/options.html)
- **Intrinio** : produit d'options différées de 15 min avec IV et grecques. L'essai gratuit est limité au flux différé pour éviter des frais OPRA — [Intrinio 15-min delayed options](https://intrinio.com/options/options-15-minutes-delayed) ; [Intrinio options FAQ](https://help.intrinio.com/options-faqs)
- **Flux différé public Cboe** : une API tierce dit servir des chaînes d'options US à partir du flux public « delayed quotes » de Cboe (≈ 15 min), avec IV, open interest et grecques ; l'accès gratuit y est limité à quelques appels de test — [Stock Options Chain API (Oanor)](https://www.oanor.com/api/optionschain-api)
- Avertissement : des noms de champs identiques ne garantissent pas des calculs de grecques identiques d'un fournisseur à l'autre — [QVeris, free options API](https://qveris.ai/guides/free-options-api)
- **VIX** : téléchargement gratuit sur le site officiel Cboe ; VIX (nouvelle méthodologie) en clôture depuis 1990, OHLC depuis 1992 ; VXO arrêté au 23/09/2021 — [Cboe, VIX historical data](https://www.cboe.com/tradable_products/vix/vix_historical_data) ; [Macroption, VIX historical data](https://www.macroption.com/vix-historical-data/)
- Copie CSV du VIX sur datahub.io (licence domaine public annoncée, page datée) — [DataHub finance-vix](https://www.datahub.io/core/finance-vix)

### Inferences
- Alpaca est la seule source où **la même clé gratuite** donne actions (historique et live IEX) **et** options (indicatif). Cela simplifie l'intégration Spring Boot (un seul client HTTP et WebSocket).
- Le flux indicatif n'étant pas un vrai prix OPRA, il convient de le présenter dans l'UI comme « prix indicatif », ou de l'utiliser seulement pour amorcer la volatilité implicite, puis de **valoriser les options en interne** (Black-Scholes ou binomial) à partir du prix simulé ou rejoué du sous-jacent. Cela fonctionne aussi en mode rejoué, hors séance, et sur les marchés tunisien et français (options « synthétiques »), avec un seul moteur d'options pour les trois marchés.
- Le VIX journalier Cboe (gratuit, depuis 1990) peut servir de paramètre de volatilité pour SPY/QQQ en rejeu, et de contenu pédagogique (« indice de la peur »).
- Tradier exige un compte (sandbox développeur) ; délai et limites du sandbox non vérifiés. C'est une solution de secours si l'on veut des grecques ORATS « officielles ».

### Gaps
- Non vérifié : délai et limites de débit du sandbox Tradier, conditions d'ouverture de compte depuis la Tunisie ou la France.
- Non vérifié : présence des grecques et de l'IV dans les snapshots d'options Alpaca du plan gratuit (indiquées comme disponibles en historique, mais à tester).
- Yahoo : je n'ai pas de source officielle sur les champs de `option_chain` (IV oui, grecques non, de mémoire, non vérifié) ; mêmes réserves de licence que la section 1.
- La page « delayed quotes » de Cboe elle-même (conditions d'usage) n'a pas été consultée. ORATS et Market Chameleon (échantillons gratuits) n'ont pas été couverts faute de temps.

---

## 4. Ce qui distingue le marché US pour un apprenant (règles exactes)

### Takeaway
Le marché US se démarque de la BVMT (seuils de variation journaliers fixes, faible liquidité) par : des **bandes de prix dynamiques LULD** et non des limites journalières fixes, des **coupe-circuits à l'échelle du marché à 7/13/20 %** sur le S&P 500, un **règlement-livraison T+1** (depuis le 28/05/2024), des **sessions étendues** (pré-ouverture, après-clôture, et depuis décembre 2026 une session de nuit sur Nasdaq, soit 23 h/24, 5 jours sur 7), une **fragmentation** entre bourses (SIP/NBBO), un **pas de cotation de 0,01 $** (passage au demi-cent repoussé à novembre 2027), et une **culture des options**, avec les options 0DTE à environ 59 % du volume SPX en 2025.

### Cited Findings
**LULD (Limit Up-Limit Down, par titre)** — [FINRA, Guardrails for Market Volatility](https://www.finra.org/investors/insights/guardrails-market-volatility) (publié le 26/11/2024, mis à jour le 07/12/2026)
- Bandes calculées autour du prix moyen des 5 minutes précédentes, recalculées en continu.
- Bandes (séance 9 h 30 à 16 h ET) : prix supérieur à 3 $ : **5 % (Tier 1 : S&P 500, Russell 1000, certains ETP)** / **10 % (Tier 2)** ; de 0,75 $ à 3 $ : 20 % ; inférieur à 0,75 $ : le moindre de 0,15 $ ou 75 %.
- De 15 h 35 à 16 h ET, les bandes doublent pour tout le Tier 1 et pour le Tier 2 dont le prix est inférieur ou égal à 3 $.
- Si le prix touche la bande (« Limit State ») et ne revient pas sous 15 secondes : **pause de 5 minutes**, prolongeable de 5 minutes par la bourse de cotation en cas de déséquilibre.
- Session de nuit (21 h à 4 h ET) : bandes statiques de 20 % autour d'un prix de référence.
- Exclus : droits, warrants, titres OTC.

**Coupe-circuits à l'échelle du marché (MWCB)** — [FINRA](https://www.finra.org/investors/insights/guardrails-market-volatility) ; [SEC, bulletin circuit breakers](https://www.sec.gov/investor/alerts/circuitbreakersbulletin.htm) ; [SEC communiqué 2012-107](https://sec.gov/news/press/2012/2012-107.htm)
- Référence : baisse du **S&P 500** par rapport à la clôture de la veille. Niveau 1 = 7 %, Niveau 2 = 13 %, Niveau 3 = 20 % (seuils abaissés en 2012 depuis 10/20/30 %).
- Niveaux 1 et 2 avant 15 h 25 ET : arrêt de 15 minutes sur toutes les valeurs cotées ; à partir de 15 h 25 : pas d'arrêt.
- Niveau 3 : suspension jusqu'à au moins 4 h 00 le jour de bourse suivant (formulation FINRA mise à jour pour les horaires étendus ; l'ancien bulletin SEC disait « pour le reste de la journée », version plus ancienne).

**Règlement T+1** — [SEC/Investor.gov, New T+1 settlement cycle](https://www.investor.gov/introduction-investing/general-resources/news-alerts/alerts-bulletins/investor-bulletins/new-t1-settlement-cycle-what-investors-need-know-investor-bulletin) ; [SEC communiqué 2024-62](https://www.sec.gov/news/press-release/2024-62)
- Règle adoptée le 15/02/2023, en vigueur le **28/05/2024** : passage de T+2 à T+1 pour actions, obligations, municipales, ETF, etc.

**Horaires et sessions étendues** — [Nasdaq 23/5 trading](https://www.nasdaq.com/23-5-trading) ; [Federal Register / SEC approbation](https://public-inspection.federalregister.gov/2026-07259.pdf) ; [AP via ABC7, lancement](https://abc7.com/post/us-stock-markets-launch-overnight-trading-late-sunday/20126657/) ; [Jones Day](https://www.jonesday.com/de/insights/2026/09/nyse-and-nasdaq-move-to-23hour-trading-day-overnight-session-is-an-evolution-but-not-yet-a-revolution)
- Séance principale inchangée : 9 h 30 à 16 h ET. Pré-ouverture 4 h à 9 h 30, après-clôture 16 h à 20 h.
- SEC a approuvé le 10/04/2026 le passage de Nasdaq à 23 h/5 j. Nouvelle session de nuit **21 h à 4 h ET à partir du 06/12/2026** (« Global Trading Session »). Un article AP du 07/12/2026 rapporte le lancement du trading de nuit.
- Volume de nuit très faible : moins de 1 % du volume quotidien moyen en août 2026 (données SEC citées par [Jones Day](https://www.jonesday.com/de/insights/2026/09/nyse-and-nasdaq-move-to-23hour-trading-day-overnight-session-is-an-evolution-but-not-yet-a-revolution)).
- DTCC/NSCC visait un fonctionnement 24 h/5 j à partir du 28/06/2026 — [Cooley](https://governancebeat.cooley.com/24-hour-trading-nasdaqs-faqs-and-secs-roundtable/) ; [TheCorporateCounsel](https://www.thecorporatecounsel.net/blog/?p=58687)

**Pas de cotation (tick size)** — [SEC communiqué 2024-137](https://sec.gov/newsroom/press-releases/2024-137) ; [Federal Register, 17/11/2025](https://www.govinfo.gov/content/pkg/FR-2025-11-17/html/2025-19926.htm) ; [TradeInformer](https://tradeinformer.com/?p=16166)
- Aujourd'hui : 0,01 $ pour les cours d'au moins 1 $ (Règle 612).
- Amendements de septembre 2024 : pas de **0,005 $** pour certains titres à spread serré. La SEC estime qu'environ 74,3 % des titres seraient concernés (données 2023).
- Date de mise en conformité repoussée : d'abord à novembre 2026 (exemption du 31/10/2025), puis **au premier jour ouvré de novembre 2027**. Le président de la SEC, Atkins, a demandé une revue des règles 610(c) et 612. Point à présenter comme « en cours ».

**Options et 0DTE** — [Cboe 0DTE](https://www.cboe.com/tradable-products/0dte) ; [Cboe, State of the Options Industry Q3 2025](https://www.cboe.com/insights/posts/the-state-of-the-options-industry-quarter-three-2025) ; [Cboe, record 62 % en août](https://www.cboe.com/insights/posts/spx-0-dte-options-jump-to-record-62-share-in-august)
- En 2025, les options SPX 0DTE (échéance le jour même) ont représenté en moyenne 2,3 millions de contrats par jour, **59 %** du volume SPX ; record mensuel de 62,4 % en août 2025.

**PFOF (payment for order flow)** — [SEC, Final Rule 1994 PFOF](https://www.sec.gov/rules-regulations/1994/10/payment-order-flow) ; [SEC communiqué 2018-253](https://www.sec.gov/newsroom/press-releases/2018-253)
- Depuis 1994, obligation de divulguer le PFOF aux clients. Les amendements de 2018 à la Règle 606 imposent de publier les montants nets de PFOF reçus et les conditions de routage.

### Inferences
- Contraste BVMT / Euronext / US à exploiter dans le simulateur :
  - BVMT : seuils de variation fixes par séance, rejeu journalier, faible liquidité.
  - Euronext : réservations et collars statiques et dynamiques, à couvrir par l'autre note.
  - US : LULD dynamique (fenêtre glissante de 5 min, pause de 5 min), MWCB à l'échelle de l'indice, sessions étendues, intraday, options.
  Les règles LULD et MWCB sont simples à coder dans le moteur de rejeu ou de simulation : bande = moyenne 5 min ± x % ; état « limit » ; pause.
- T+1 vs le règlement de la BVMT ou d'Euronext (T+2 en UE jusqu'au passage prévu à T+1 en octobre 2027, à vérifier dans la note France) : bon point de comparaison pour l'onglet « portefeuille / liquidités disponibles ».
- Le PFOF est un sujet de débat très « jury français » : il est interdit en UE par MiFIR révisé à partir de 2026, ce qui reste à confirmer par la note France. C'est un excellent contraste US/UE à mettre dans le contenu pédagogique.

### Gaps
- La page FINRA ne mentionne plus de doublement des bandes LULD à l'ouverture (9 h 30 à 9 h 45). Je n'ai pas vérifié l'amendement du plan LULD qui l'aurait supprimé ; ne pas l'implémenter sans source.
- Contenu final des amendements 2024 à la Règle 605 (qualité d'exécution) non trouvé.
- Statut opérationnel de la session de nuit après le 07/12/2026 (incidents, volumes réels) non documenté.

---

## 5. Combinaison recommandée pour PIF (Spring Boot + PostgreSQL)

### Takeaway
**Recommandation : « rejeu intraday historique (Alpaca, barres minute) + cotations live IEX pour une liste courte de tickers (Alpaca websocket, Finnhub en secours) + module d'options valorisé en interne (Black-Scholes), amorcé par la volatilité implicite indicative d'Alpaca et le VIX Cboe, avec les règles LULD/MWCB/T+1/sessions étendues codées dans le moteur. »** Coût : 0 $. Un seul fournisseur principal (Alpaca) couvre actions historiques, live et options.

### Cited Findings
- Alpaca Basic gratuit : historique depuis 2016 (hors 15 dernières minutes), 200 appels/min, live IEX 30 symboles, options indicatives 200 cotations, historique options depuis 02/2024 — [Alpaca, About Market Data API](https://docs.alpaca.markets/docs/about-market-data-api) ; [Alpaca, Historical Option Data](https://docs.alpaca.markets/docs/historical-option-data)
- Finnhub gratuit : US, websocket 50 symboles — [Finnhub pricing](https://finnhub.io/pricing)
- Upgrade éventuel unique : Alpaca Algo Trader Plus à 99 $/mois (SIP + OPRA) — [Alpaca](https://docs.alpaca.markets/docs/about-market-data-api) ; temps réel Massive à 199 $/mois — [Massive pricing](https://massive.com/pricing)
- VIX gratuit depuis 1990 — [Cboe](https://www.cboe.com/tradable_products/vix/vix_historical_data)
- Règles LULD/MWCB — [FINRA](https://www.finra.org/investors/insights/guardrails-market-volatility) ; T+1 — [Investor.gov](https://www.investor.gov/introduction-investing/general-resources/news-alerts/alerts-bulletins/investor-bulletins/new-t1-settlement-cycle-what-investors-need-know-investor-bulletin)

### Inferences
Architecture proposée, en 3 couches :
1. **Mode « Rejeu US » (cœur, toujours disponible)** : job d'import unique des barres 1 min et 1 jour d'environ 20 à 30 tickers (méga-caps, SPY, QQQ, quelques valeurs volatiles) depuis Alpaca vers PostgreSQL (`us_bar(ticker, ts, o, h, l, c, v)`). Le moteur rejoue une séance intraday (accélérée ×N) et applique les perturbations liées aux ordres des utilisateurs, comme pour la BVMT, mais à l'échelle de la minute, avec LULD et MWCB actifs. On peut rejouer des journées historiques marquantes (ex. 9, 12, 16 et 18 mars 2020, avec les déclenchements MWCB de niveau 1, si Alpaca couvre 2020 : historique depuis 2016).
2. **Mode « Live US » (si séance ouverte)** : un `WebSocketClient` Spring unique vers Alpaca (IEX, ≤ 30 symboles) ou Finnhub (≤ 50), cache mémoire et table `live_quote`, diffusion STOMP aux clients. Badge UI « temps réel IEX – une seule bourse » et, hors séance, bascule automatique vers le rejeu. Pas de perturbation par les ordres utilisateurs en live : le prix est réel, les ordres sont exécutés au prix IEX. Cela distingue « simulé perturbable » (rejeu) et « réel non perturbable » (live), comme souhaité.
3. **Module Options (différenciateur pédagogique)** : chaîne d'options générée en interne sur quelques sous-jacents (SPY, AAPL, QQQ). Prix et grecques calculés par Black-Scholes à partir du prix du sous-jacent (rejoué ou live) et d'une volatilité implicite amorcée par Alpaca indicatif ou par le VIX (pour SPY). Échéances hebdomadaires et **0DTE** pour illustrer le phénomène. Ce moteur, indépendant des licences, peut ensuite être réutilisé pour des options « synthétiques » sur la BVMT et sur le CAC 40.
- Pourquoi cette combinaison : (a) coût nul ; (b) robuste en démo de jury, car le rejeu fonctionne sans Internet ni heures de marché ; (c) montre un marché vraiment différent (intraday, sessions, LULD/MWCB, options) ; (d) licence défendable (usage personnel ou académique, données stockées pour usage interne, pas de revente) ; (e) une seule intégration fournisseur principale.
- Alternatives écartées : Massive (pas de temps réel ni d'options gratuits, mention « individual use only ») ; yfinance (fragile, licence Yahoo) ; IEX Cloud (fermé) ; Alpha Vantage et Twelve Data (quotas trop faibles pour du live).
- Risques à documenter dans le rapport : conditions de redistribution des plans gratuits, ouverture d'un compte Alpaca depuis la Tunisie (non vérifiée), flux options « indicatif » et non OPRA.

### Gaps
- Ouverture d'un compte Alpaca (même paper/data-only) pour un résident tunisien ou français : non vérifiée. Si c'est impossible, Finnhub (live) + Tiingo/Stooq (historique journalier) + options 100 % internes constitue le plan B.
- Les conditions d'usage (ToS) précises d'Alpaca et de Finnhub sur l'affichage à plusieurs utilisateurs n'ont pas été lues intégralement.
