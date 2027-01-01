# Microstructure à partir de données journalières : spread, profondeur et impact de prix (calibrage pour la BVMT)

Conventions de ce document :
- **[VÉRIFIÉ]** : formule ou chiffre lu dans la source primaire (texte du PDF extrait) ou dans au moins une source qui la restitue explicitement pendant cette recherche.
- **[SECONDAIRE]** : chiffre lu seulement dans un résumé ou une source secondaire.
- **[INFÉRÉ]** : déduction ou formule standard de la littérature que je n'ai pas pu re-lire dans le texte original pendant cette session. À vérifier avant de la citer devant le jury.
- Notation journalière : O_t, H_t, L_t, C_t (ouverture, plus haut, plus bas, clôture), Vol_t (titres échangés), Cap_t (capitaux échangés en TND), r_t = ln(C_t / C_{t-1}).

---

## 1. Estimateurs du spread à partir de données journalières (Roll, Corwin–Schultz, Abdi–Ranaldo, LOT/FHT) et comparaisons de précision

### Takeaway
Plusieurs estimateurs publiés donnent un spread à partir des seules séries OHLC journalières. Pour les marchés émergents, les comparaisons publiées recommandent les mesures fondées sur les jours à rendement nul (LOT, et sa version simplifiée FHT) et le Corwin–Schultz high-low. Le Roll est le moins fiable. Sur la BVMT, les spreads relatifs mesurés en intrajournalier vont de 0,5 % à près de 15 % selon le titre (2006). La constante actuelle de ±0,1 % est donc très inférieure à toutes les valeurs publiées pour ce marché.

### Cited Findings

**Corwin & Schultz (2012), estimateur high-low** [VÉRIFIÉ, formule restituée par plusieurs sources]
- Référence : Corwin, S. & Schultz, P. (2012), "A Simple Way to Estimate Bid-Ask Spreads from Daily High and Low Prices", *Journal of Finance* 67(2), 719-760 — [EconPapers](https://econpapers.repec.org/RePEc:bla:jfinan:v:67:y:2012:i:2:p:719-760)
- Hypothèse : le plus haut du jour est presque toujours une transaction à l'achat (au ask) et le plus bas une vente (au bid). Le range H/L contient donc la volatilité plus le spread. La variance croît proportionnellement au temps, alors que le spread ne dépend pas de l'horizon. En comparant le range sur 1 jour et sur 2 jours, on sépare les deux composantes — [Corwin & Schultz, NBER draft](https://projects.nber.org/confer/2009/mms09/Corwin_Schultz.pdf) ; [metricgate](https://metricgate.com/docs/corwin-schultz-bid-ask-spread/)
- Formules (pour chaque paire de jours consécutifs t, t+1) — [metricgate](https://metricgate.com/docs/corwin-schultz-bid-ask-spread/) ; [arXiv 2602.07018](https://arxiv.org/pdf/2602.07018) :
  - β = [ln(H_t / L_t)]² + [ln(H_{t+1} / L_{t+1})]²
  - γ = [ln(H_{t,t+1} / L_{t,t+1})]², avec H_{t,t+1} = max(H_t, H_{t+1}) et L_{t,t+1} = min(L_t, L_{t+1})
  - α = (√(2β) − √β) / (3 − 2√2) − √(γ / (3 − 2√2))
  - S = 2(e^α − 1) / (1 + e^α) (spread proportionnel)
- Valeurs négatives : la plupart des implémentations ramènent α < 0 à 0. Une étude note qu'il s'agit d'une borne de l'estimateur et non d'un spread réellement nul. Dans son échantillon, environ 32 % des observations ont été tronquées — [arXiv 2602.07018](https://arxiv.org/pdf/2602.07018)
- Biais connu : la méthode s'appuie sur l'inégalité de Jensen et sur des ajustements ad hoc pour les périodes sans cotation (week-ends, jours fériés) — [Abdi & Ranaldo, via résumé de recherche](https://www.alexandria.unisg.ch/server/api/core/bitstreams/dfb85399-5bcf-465c-8b63-9bfc97ad2ee0/content)
- Le package R `bidask` (v2.1.5) implémente CS et CS2 (version 2 périodes), « ajustés pour les rendements overnight (close-to-open) », ainsi que AR et AR2 (Abdi–Ranaldo), ROLL et EDGE (Ardia, Guidotti & Kroencke, *JFE* 2024). Il offre une option `sign` pour conserver les estimations signées (négatives) — [CRAN bidask](https://cran.r-project.org/web/packages/bidask/bidask.pdf)
- Selon le résumé de l'article original, le high-low est très précis et domine les estimateurs Roll et Effective Tick auxquels il a été comparé — [résultats de recherche, Corwin–Schultz](https://academicnewsletter.sufe.edu.cn/info/360309)

**Abdi & Ranaldo (2017), estimateur close-high-low (CHL)**
- Référence : Abdi, F. & Ranaldo, A. (2017), "A Simple Estimation of Bid-Ask Spreads from Daily Close, High, and Low Prices", *Review of Financial Studies* 30(12), 4437-4480 — [IDEAS](https://ideas.repec.org/a/oup/rfinst/v30y2017i12p4437-4480..html)
- Principe [VÉRIFIÉ] : l'estimateur exploite un ensemble d'informations plus large (clôture, plus haut, plus bas). Il repose sur la covariance des écarts entre la clôture et le milieu du range autour d'une même clôture — [EconPapers](https://econpapers.repec.org/RePEc:oup:rfinst:v:30:y:2017:i:12:p:4437-4480.)
- Formule [INFÉRÉ, forme standard non re-lue dans le PDF, l'accès ayant échoué (403)] :
  - η_t = (ln H_t + ln L_t) / 2 (milieu du range, en log)
  - c_t = ln C_t
  - S² = 4 · E[(c_t − η_t)(c_t − η_{t+1})], puis S = √max(S², 0)
  - Une source secondaire (indicateur TradingView) donne une variante, E[c'_t · c'_{t+1}] = −S²/4 avec c'_t = c_t − η_t. Elle ne coïncide pas exactement avec la forme ci-dessus. Il faut vérifier les constantes dans l'article ou dans le code de `bidask` (méthode "AR") — [TradingView](https://cn.tradingview.com/script/34R4Mh5W-Market-Microstructure-Analytics/) ; [CRAN bidask](https://cran.r-project.org/web/packages/bidask/bidask.pdf)

**Roll (1984)**
- Référence : Roll, R. (1984), *Journal of Finance*, doi:10.1111/j.1540-6261.1984.tb03897.x — implémentée dans [CRAN bidask](https://cran.r-project.org/web/packages/bidask/bidask.pdf)
- Formule [INFÉRÉ, standard] : S = 2√(−Cov(ΔP_t, ΔP_{t−1})), non définie si la covariance est ≥ 0. En pratique on met alors 0 ou NA. En version relative, on utilise les rendements log.
- Précision : dans 21 marchés émergents, les corrélations de Spearman entre ROLL (ou HASB, le high-low) et les spreads de référence intrajournaliers sont généralement de 0,20 à 0,40, contre 0,50 à 0,80 pour LOT — [Ahn, Cai & Yang 2018, *Economies*](https://mdpi.com/2227-7099/6/4/67)

**Lesmond–Ogden–Trzcinka (1999) / zéros / FHT (2017)**
- Idée [VÉRIFIÉ] : si les coûts de transaction sont élevés, les investisseurs ne traitent pas, et le rendement du jour est nul. La proportion de jours à rendement nul mesure donc le coût — [résultats de recherche, Fong et al.](https://revfin.org/?p=406)
- FHT [VÉRIFIÉ partiellement] : nouvelle mesure de coût en pourcentage qui simplifie LOT Mixed. Elle est plus simple à calculer et fait aussi bien que les meilleures mesures existantes. Variables : σ, l'écart-type des rendements journaliers sur le mois ; z, la proportion de jours à rendement nul dans le mois ; N, la loi normale — [Fong, Holden & Trzcinka 2017, *Review of Finance* 21(4) 1355-1401](https://ideas.repec.org/a/oup/revfin/v21y2017i4p1355-1401..html)
- Formule FHT [INFÉRÉ, de mémoire, à vérifier dans la section 2 de l'article] : S_FHT = 2σ · N⁻¹((1 + z) / 2)
- Ahn, Cai & Yang (2018) [VÉRIFIÉ] : 1 183 actions de 21 marchés émergents, données tick (Bloomberg), février à mai 2004. LOT est le meilleur proxy du spread effectif dans 14 marchés sur 21. Les spreads cotés médians vont de 0,18 % (Chine) à 6,76 % (Venezuela), avec 0,30 % pour la Corée du Sud. Le ratio médian spread effectif / spread coté vaut 76 % — [MDPI Economies 6(4) 67](https://mdpi.com/2227-7099/6/4/67)

**Comparaisons globales (Fong, Holden & Trzcinka 2017)** [VÉRIFIÉ via résumés]
- Les proxies journaliers sont comparés à des benchmarks intrajournaliers. Ils permettent une économie de calcul de 1 000 à 10 000 fois — [résultats de recherche](https://revfin.org/?p=406)
- Le *Closing Percent Quoted Spread* (spread coté à la clôture) est le meilleur proxy mensuel du coût en pourcentage, lorsqu'il est disponible. Pour les États-Unis, High-Low est le meilleur proxy disponible avant 1996 — [IDEAS](https://ideas.repec.org/a/oup/revfin/v21y2017i4p1355-1401..html)
- Amihud est le meilleur proxy journalier de l'impact de prix sur les marchés internationaux. Il est ex aequo avec les versions « Impact » de Closing Percent Quoted Spread, LOT Mixed, High-Low et FHT — [résultats de recherche, Fong et al.](https://econpapers.repec.org/RePEc:oup:revfin:v:21:y:2017:i:4:p:1355-1401.)

**Valeurs mesurées sur la BVMT (Tunisie)** [VÉRIFIÉ, texte du PDF extrait]
- Rouetbi, E. & Mamoghli, C. (2014), "Measuring Liquidity Risk in an Emerging Market: Liquidity Adjusted Value at Risk Approach for High Frequency Data", *International Journal of Economics and Financial Issues* 4(1), 40-53. Carnet d'ordres reconstitué pour 6 titres sur 14 en continu, janvier à juin 2006, séance de 10h00 à 11h30, plateforme UTP inspirée d'Euronext — [dergipark PDF](https://dergipark.org.tr/en/download/article-file/362840)
- Spread relatif moyen (spread / mid), tableau 5 : STPIL 0,53 %, SFBT 0,77 %, STB 2,89 %, BIAT 4,26 %, UIB 8,60 %, MG 14,78 %. Les distributions sont leptokurtiques (kurtosis de 5,4 à 51,1) et asymétriques à droite (skewness de 1,5 à 9,0) — [dergipark PDF](https://dergipark.org.tr/en/download/article-file/362840)
- Le coût de liquidité exogène représente de 24,50 % (STPIL) à 43,57 % (BIAT) de la LIVaR à 99,5 %. Ignorer la liquidité sur ce marché sous-estime le risque d'environ 25 à 30 % — [dergipark PDF](https://dergipark.org.tr/en/download/article-file/362840)
- Autres études tunisiennes (non lues en détail) :
  - Mosbeh & Mosbahi (2016) : spread de Stoll, 2005 à 2012 — [IDEAS](https://ideas.repec.org/a/mth/ber888/v6y2016i2p65-78.html)
  - Tissaoui, Ftiti & Aloui : communalité de la liquidité (spread et profondeur) — [CORE](https://core.ac.uk/download/268105482.pdf)
  - Rouetbi (2014) : mesure VNET de liquidité intrajournalière à la BVMT — [IDEAS](https://ideas.repec.org/a/eco/journ1/2014-04-18.html)

### Inferences
- **Le ±0,1 % actuel est injustifiable** : le titre le plus liquide de 2006 avait un spread moyen de 0,53 %, soit 5 fois plus. Les titres peu liquides dépassaient 4 à 15 %. Même le marché émergent le plus liquide d'Ahn et al. (Chine, 0,18 %) est au-dessus de 0,1 %.
- Pour la BVMT sur 2018 à 2026, je recommande un **spread par titre et par fenêtre glissante** (21 ou 63 séances) :
  - S_jour = max(tick / P, médiane(S_CS, S_AR, S_FHT)) ;
  - on garde les trois estimateurs en parallèle pour montrer au jury leur cohérence, avec LOT/FHT en priorité, comme recommandé pour les marchés émergents.
- **Biais spécifiques BVMT à signaler** :
  - les seuils de variation (±6 % / ±4,5 %) tronquent H et L les jours de réservation, ce qui biaise CS et AR ;
  - les jours sans échange (H = L = C, Vol = 0) font gonfler z, donc FHT, ce qui est voulu, mais ils annulent CS (α < 0 → 0) ;
  - les titres traités au fixing ont un range artificiellement faible.
  Il faut exclure les jours à Vol = 0 du CS et de l'AR, mais les garder pour FHT.
- Esquisse SQL (PostgreSQL, table `daily_bar(symbol, d, o, h, l, c, vol, cap)`) pour Corwin–Schultz :
  ```sql
  WITH x AS (
    SELECT symbol, d,
           ln(h/l)^2 + ln(lead(h) OVER w / lead(l) OVER w)^2                         AS beta,
           ln(greatest(h, lead(h) OVER w) / least(l, lead(l) OVER w))^2              AS gamma
    FROM daily_bar WHERE vol > 0
    WINDOW w AS (PARTITION BY symbol ORDER BY d)),
  a AS (SELECT symbol, d,
           (sqrt(2*beta) - sqrt(beta))/(3 - 2*sqrt(2)) - sqrt(gamma/(3 - 2*sqrt(2))) AS alpha
        FROM x WHERE gamma IS NOT NULL)
  SELECT symbol, d,
         avg(greatest(2*(exp(alpha)-1)/(1+exp(alpha)), 0))
           OVER (PARTITION BY symbol ORDER BY d ROWS 20 PRECEDING) AS spread_cs_21j
  FROM a;
  ```
  Pour FHT : `z = avg((c = lag(c))::int)` et `sigma = stddev(ln(c/lag(c)))` sur la fenêtre. Puis, en Java : `S = 2*sigma*NormalDist.inverseCdf((1+z)/2)`, par exemple avec `org.apache.commons.math3.distribution.NormalDistribution`.

### Gaps
- Je n'ai pas pu lire le PDF d'Abdi–Ranaldo (403) : constantes exactes et version 2 jours à confirmer. Idem pour la formule exacte de FHT et celle d'EDGE (Ardia et al. 2024).
- Aucune étude trouvée qui applique CS, AR ou FHT à la BVMT sur données journalières récentes (2018 à 2026). Les seuls chiffres tunisiens trouvés sont des spreads intrajournaliers de 2006. Le calcul sur la base PIF serait donc une contribution originale.
- Les tailles de tick de la BVMT n'ont pas été vérifiées dans cette recherche.

---

## 2. Ratio d'illiquidité d'Amihud (2002) : calcul, mise à l'échelle, valeurs publiées

### Takeaway
ILLIQ est la moyenne de |r| / volume en monnaie. On l'interprète comme la variation de prix (en %) par unité monétaire échangée, c'est-à-dire un « λ de Kyle » journalier. C'est le meilleur proxy journalier de l'impact de prix, à l'international comme dans 16 marchés émergents sur 21. Il se calcule directement sur la base BVMT, en TND.

### Cited Findings
- Définition [VÉRIFIÉ, texte original] : ILLIQ_iy = (1/D_iy) · Σ_d |R_iyd| / VOLD_iyd. R est le rendement journalier, VOLD le volume du jour en dollars, D le nombre de jours avec données. Le ratio donne la variation de prix absolue (en %) par dollar échangé, donc « l'impact de prix journalier du flux d'ordres ». Il suit le concept d'illiquidité de Kyle — [Amihud 2002, *Journal of Financial Markets* 5, 31-56](https://www.cis.upenn.edu/~mkearns/finread/amihud.pdf)
- Mise à l'échelle et filtres [VÉRIFIÉ] : l'ILLIQ de marché est « multiplié par 10⁶ ». Sont retenus les titres avec plus de 200 jours de données et un prix de fin d'année supérieur à 5 $. Les 1 % extrêmes sont exclus. Données NYSE 1963 à 1996 — [Amihud 2002](https://www.cis.upenn.edu/~mkearns/finread/amihud.pdf)
- Valeurs NYSE [VÉRIFIÉ, tableau 1] : moyenne des moyennes annuelles 0,337, écart-type moyen 0,512, médiane 0,308, minimum annuel 0,056, maximum 0,967. Corr(ILLIQ, ln SIZE) = −0,614 — [Amihud 2002](https://www.cis.upenn.edu/~mkearns/finread/amihud.pdf)
- Lien avec Kyle [VÉRIFIÉ] : la régression transversale de 1984 donne ILLIQ_i = −0,292 + 247,9·λ_i + 49,2·ψ_i (t = −12,25 ; 13,78 ; 17,33 ; R² = 0,30), où λ est le λ de Kyle et ψ la composante fixe liée au spread (méthode Glosten–Harris). Interprétation : ILLIQ est « positivement et fortement lié » aux mesures microstructurelles — [Amihud 2002](https://www.cis.upenn.edu/~mkearns/finread/amihud.pdf)
- Marchés émergents [VÉRIFIÉ] : Amihud est le proxy le plus efficace de l'impact, et le meilleur pour LAMBDA dans 16 marchés sur 21. Mais les corrélations ne montrent « pas de vainqueur clair » parmi AMIHUD, AMIVEST et PASTOR. Le Pérou a l'AMIHUD le plus élevé (31,92), la Corée du Sud le plus bas (0,00), dans les unités de l'article — [Ahn, Cai & Yang 2018](https://mdpi.com/2227-7099/6/4/67)
- Tunisie [SECONDAIRE] :
  - Loukil, Zayani & Omri (2010) trouvent une prime significative pour les titres à fort impact de prix et faible fréquence de transaction, et une prime liée à l'illiquidité cumulée sur 3 à 12 mois — [EconPapers](https://econpapers.repec.org/RePEc:taf:macfem:v:3:y:2010:i:2:p:261-283)
  - Une étude de 2014 utilise le modèle d'Amihud sur 40 titres (février 2011 à janvier 2013) — [dergipark](https://dergipark.org.tr/en/download/article-file/362926)
  - Les investisseurs tunisiens n'exigeraient pas de rendement supplémentaire quand l'illiquidité de marché anticipée augmente, contrairement aux États-Unis — [résultats de recherche, dergipark](https://dergipark.org.tr/tr/download/article-file/362897)

### Inferences
- Calcul BVMT : ILLIQ_i,fenêtre = moyenne sur les jours où Cap > 0 de |r_t| / Cap_t × 10⁶. L'unité est la variation (décimale) par million de TND. Le préciser dans l'interface, car l'unité exacte de R chez Amihud (décimale ou %) n'est pas explicitée dans les passages lus. Avec un ILLIQ en ×10⁶ par TND, un ordre de valeur Q·P (TND) donne un impact linéaire ≈ ILLIQ × Q·P / 10⁶.
- SQL : `avg(abs(ln(c/lag(c))) / nullif(cap,0)) * 1e6 OVER (PARTITION BY symbol ORDER BY d ROWS 62 PRECEDING)`.
- Usage dans le simulateur : servir de **contrôle croisé** de l'impact en racine carrée (section 4). Amihud est linéaire en volume : il surestime l'impact des gros ordres et sous-estime celui des petits.

### Gaps
- Aucune valeur publiée d'ILLIQ pour la BVMT trouvée avec ses unités. Les études tunisiennes n'ont été lues qu'en résumé.
- L'unité exacte de R (décimale ou %) dans le tableau 1 d'Amihud n'a pas été confirmée.

---

## 3. Profondeur, lien avec volume et volatilité, et λ de Kyle (1985) estimé à partir de données journalières

### Takeaway
Dans le cadre de Kyle, la profondeur est l'inverse de λ (impact par unité de flux net). À partir de données journalières, le λ se mesure via Amihud. On peut aussi tirer une profondeur cohérente de la loi en racine carrée et du spread estimé. Cela remplace la profondeur fixe de 10 000 titres par une profondeur par titre et par jour, qui dépend de V et σ.

### Cited Findings
- Kyle définit l'étroitesse (*tightness*), la résilience et la profondeur. La profondeur est le volume qui peut être échangé sans faire bouger les prix. Ces trois dimensions sont reprises explicitement pour la BVMT par Rouetbi & Mamoghli — [dergipark PDF](https://dergipark.org.tr/en/download/article-file/362840)
- Quand la quantité dépasse la profondeur affichée aux meilleures limites, le coût d'exécution dépasse le demi-spread coté (BVMT) — [dergipark PDF](https://dergipark.org.tr/en/download/article-file/362840)
- ILLIQ est empiriquement relié au λ de Kyle (coefficient 247,9, t = 13,78) — [Amihud 2002](https://www.cis.upenn.edu/~mkearns/finread/amihud.pdf)
- Amihud est le meilleur proxy journalier de LAMBDA dans 16 marchés émergents sur 21 — [Ahn, Cai & Yang 2018](https://mdpi.com/2227-7099/6/4/67)
- Obizhaeva & Wang (2013) : la stratégie optimale ne dépend pas des propriétés statiques (spread, profondeur), mais de la résilience, c'est-à-dire la vitesse de retour de l'offre et de la demande à l'état stationnaire. Exemples illustratifs : demi-vie de 0,90 min → économie de 0,33 % ; 5,40 min → 1,88 % ; 27,03 min → 7,41 %. Ces valeurs sont des illustrations de modèle, pas des estimations empiriques — [résultats de recherche sur OW 2013](https://pages.nes.ru/aobizhaeva/OW-2013.pdf) ; [NBER w11444](https://www.nber.org/papers/w11444)
- Bucci, Lillo, Bouchaud & Benzaquen (ANcerno) : l'« exchanged risk » R = σ × volume × prix suit une loi en N^{3/2} (N = nombre de paris). L'invariant de Kyle–Obizhaeva I = R/N^{3/2} n'est **pas** invariant, mais il est corrélé à plus de 0,8 (R²) au coût total (spread + impact) — [arXiv 1902.03457](https://arxiv.org/abs/1902.03457)

### Inferences
- Formule de Kyle [INFÉRÉ, standard] : ΔP = λ · (x + u), avec λ = σ_v / (2σ_u) à l'équilibre à une période. Profondeur ≡ 1/λ.
- **Estimation journalière proposée** [INFÉRÉ] :
  - (a) λ_Amihud ≈ ILLIQ (en % par TND) ;
  - (b) régression r_t = λ · signe_t · Cap_t + ε, où signe_t = sgn(C_t − O_t) (règle de signe journalière grossière) ;
  - (c) profondeur implicite de la loi en racine carrée : la quantité Q* qui fait bouger le prix d'un demi-spread vérifie S/2 = Y·σ·√(Q*/V), donc **Q* = V · (S / (2Yσ))²**.
  Exemple numérique : V = 20 000 titres/jour, σ = 1,5 %, S = 1 %, Y = 1 → Q* = 20 000 × (0,01/0,03)² ≈ 2 222 titres. C'est la profondeur « au meilleur prix » à afficher, au lieu de 10 000 fixes.
- Résilience : faute d'estimation BVMT, utiliser la décroissance mesurée par Bucci et al. (section 4) comme loi de retour.

### Gaps
- Aucune estimation publiée de profondeur au meilleur prix ni de λ pour la BVMT récente.
- Aucune estimation empirique du paramètre de résilience ρ d'Obizhaeva–Wang trouvée.

---

## 4. Loi de l'impact en racine carrée, impact permanent et temporaire, décroissance transitoire

### Takeaway
La loi empirique la plus robuste est ΔP/P ≈ Y·σ_jour·√(Q/V_jour), avec Y « de l'ordre de l'unité ». L'exposant mesuré varie de 0,4 à 0,7 selon les études (0,5 à 0,6 le plus souvent). Après l'exécution, environ 2/3 de l'impact maximal subsistent en fin de journée, puis environ la moitié à long terme (~50 jours). Almgren et al. (2005) fournissent des coefficients universels pour séparer l'impact permanent (linéaire) de l'impact temporaire (exposant 3/5).

### Cited Findings
- **Tóth et al. (2011)** [VÉRIFIÉ, texte extrait] : « Anomalous price impact and the critical nature of liquidity » — [arXiv 1105.1694](https://arxiv.org/pdf/1105.1694)
  - I(Q) = Y · σ · √(Q/V), où σ est la volatilité journalière et V le volume journalier, mesurés le jour du trade. « La constante numérique Y est de l'ordre de l'unité. »
  - Plus généralement, I ∝ Q^δ avec δ entre 0,4 et 0,7. Mesures citées : Almgren et al. (700 000 ordres Citigroup) δ ≈ 0,6 ; Moro et al. δ ≈ 0,5 (Madrid) et δ ≈ 0,7 (Londres) ; CFM, près de 500 000 trades sur futures (juin 2007 à décembre 2010), δ ≈ 0,5 pour les petits ticks et δ ≈ 0,6 pour les gros ticks, pour **Q/V allant de quelques 10⁻⁴ à quelques %**. Leurs données actions sont « compatibles avec δ ≈ 0,5, bien que plus bruitées ».
  - Une petite intercept positive I/σ = 0,0015 à Q = 0 a été retirée de la figure 1.
  - Le modèle théorique explique la racine carrée par un profil d'offre et de demande latente en V autour du prix (liquidité locale anormalement faible).
- **Almgren, Thum, Hauptmann & Li (2005)**, « Direct Estimation of Equity Market Impact », *Risk* 18, 57-62 [VÉRIFIÉ, texte extrait] — [PDF](https://www.cis.upenn.edu/~mkearns/finread/costestim.pdf)
  - Notations : X = taille de l'ordre, V = volume journalier moyen, T = durée (en jours), Θ = nombre de titres en circulation.
  - Impact permanent : I = γ · σ · (X/V) · (Θ/V)^{1/4} + bruit.
  - Coût réalisé : J = I/2 + sgn(X) · η · σ · |X/(V·T)|^{3/5} + bruit.
  - Estimation libre : α = 0,891 ± 0,10 (exposant permanent, linéarité non rejetée, fixé à 1) ; δ = 0,267 ± 0,22 (fixé à 1/4) ; β = 0,600 ± 0,038. La racine carrée β = 1/2 est **rejetée à 95 %**, d'où β = 3/5.
  - Coefficients « universels » : γ = 0,314 ± 0,041 (t = 7,7) ; η = 0,142 ± 0,0062 (t = 23). Le R² est inférieur à 1 %, ce qui est attendu vu le bruit de volatilité.
  - Exemple (tableau 3, achat de 10 % du volume journalier) :
    - IBM : σ = 1,57 %, Θ/V = 263, I/σ = 0,126, impact permanent ≈ 20 bp. Coût temporaire 22 / 15 / 8 bp et coût total J 32 / 25 / 18 bp pour T = 0,1 / 0,2 / 0,5 jour.
    - DRI : σ = 2,26 %, Θ/V = 87, I ≈ 22 bp. Coût temporaire 32 / 21 / 12 bp et J 43 / 32 / 23 bp.
  - Données : uniquement des grandes capitalisations américaines. Les auteurs préviennent que coefficients et exposants doivent être réestimés pour d'autres marchés.
- **Frazzini, Israel & Moskowitz (2018)**, « Trading Costs », SSRN 3229719, données réelles d'AQR — [SSRN](https://papers.ssrn.com/abstract=3229719)
  - Coûts réels d'un ordre de grandeur inférieurs aux études antérieures.
  - [SECONDAIRE] Impact moyen « juste sous 9 bp » pour les trades exécutés dans la journée, dont environ 85 % semble permanent — [Alpha Architect](https://alphaarchitect.com/2018/08/14/the-best-research-paper-ever-written-on-trading-costs/)
- **Bucci, Benzaquen, Lillo & Bouchaud (2019)**, « Slow decay of impact in equity markets: insights from the ANcerno database », plus de 8 millions de méta-ordres institutionnels américains [VÉRIFIÉ, abstract] — [arXiv 1901.05332](https://arxiv.org/abs/1901.05332)
  - Environ 2/3 de l'impact maximal subsiste à la fin de la journée où le méta-ordre se termine.
  - L'impact tombe ensuite à environ 1/2 de l'impact de fin de premier jour, aux grandes échelles de temps (~50 jours).
  - La décroissance suit une loi de puissance aux courtes échelles. L'exposant n'est pas donné dans l'abstract.
- Almgren–Chriss (2000) : séparation permanent (information) / temporaire (demande de liquidité). Reprise et étendue au non-linéaire par Almgren (2003), selon le texte d'Almgren et al. 2005 — [PDF](https://www.cis.upenn.edu/~mkearns/finread/costestim.pdf)

### Inferences
- **Modèle d'impact proposé pour le simulateur** (chaque terme rattaché à une source) :
  - Impact instantané d'un ordre joueur de Q titres au jour t : ΔP/P = sgn(Q) · [ S_t/2 + Y · σ_t · (|Q|/V_t)^δ ].
    - Le demi-spread S_t/2 vient de la section 1.
    - δ = 0,5 (Tóth). On peut proposer δ = 0,6 en variante « Almgren ».
    - Y = 1 par défaut, avec une plage de sensibilité 0,5 à 1,5. Pour une petite capitalisation à gros tick, la valeur CFM « gros tick » (δ ≈ 0,6) est plus prudente.
    - σ_t et V_t sont la volatilité et le volume médian sur 21 séances.
  - Décomposition dans le temps (Bucci) : après exécution, l'écart au prix historique rejoué décroît de 1 à ~2/3 à la clôture, puis vers ~1/2 en ~50 séances. Forme en loi de puissance, par exemple G(τ) = (2/3)·(1 + τ/τ₀)^{−β}, avec β ajusté pour atteindre 1/2 à τ = 50 jours. C'est une forme **inférée** : seuls les points 2/3 et 1/2 sont publiés dans l'abstract.
  - Alternative « Almgren » : part permanente I = 0,314·σ·(X/V)·(Θ/V)^{1/4} et part temporaire 0,142·σ·(X/(VT))^{0,6}, disparaissant à la fin de l'exécution.
- Exemple chiffré : titre BVMT avec σ = 1,5 %, V = 20 000 titres, ordre de 2 000 titres (Q/V = 10 %). Impact racine carrée = 1 × 1,5 % × √0,1 ≈ 0,47 %, plus un demi-spread d'environ 0,5 %, soit environ 0,97 % au total. Rémanent ≈ 0,32 % à la clôture et ≈ 0,24 % à long terme, sur la base des ratios de Bucci.
- **Validité pour les titres illiquides** : la loi a été vérifiée pour Q/V allant de 10⁻⁴ à quelques %. Au-delà de ~10 à 20 % du volume journalier, ce qui est fréquent sur la BVMT où V est faible, c'est une extrapolation. Il faut l'annoncer au jury et plafonner par les seuils de cotation (section 5).
- Propagateur de Bouchaud et al. (2004) [INFÉRÉ, non lu] : p_t = Σ_{t'<t} G(t − t') ε_{t'} f(v_{t'}) + bruit, avec un noyau G en loi de puissance décroissante. C'est la justification théorique d'une décroissance de type G(τ).

### Gaps
- Je n'ai pas pu lire le livre de Bouchaud, Bonart, Donier & Gould (*Trades, Quotes and Prices*, 2018), ni l'article du propagateur de 2004 : exposants du noyau et valeurs de Y du livre non vérifiés.
- Le coefficient exact de la racine carrée chez Frazzini et al. n'a pas été trouvé (seulement la moyenne d'environ 9 bp, en source secondaire).
- Aucune estimation de Y ou de δ pour un marché MENA ou frontière trouvée.

---

## 5. Seuils de variation (±6 % / ±4,5 % BVMT) et interaction avec l'impact

### Takeaway
Aucune source sur l'interaction impact / seuils pour la BVMT n'a été trouvée dans cette recherche. Les éléments ci-dessous sont des conséquences logiques des sections précédentes et doivent être présentés comme telles.

### Cited Findings
- Rouetbi & Mamoghli rappellent qu'au-delà de la profondeur affichée, le coût dépasse le demi-spread, et qu'en période de forte volatilité les gros ordres subissent un risque accru — [dergipark PDF](https://dergipark.org.tr/en/download/article-file/362840)
- Le biais de troncature lié aux jours tronqués et sans cotation est reconnu pour Corwin–Schultz (ajustements ad hoc) — [résultats de recherche](https://www.alexandria.unisg.ch/server/api/core/bitstreams/dfb85399-5bcf-465c-8b63-9bfc97ad2ee0/content)

### Inferences
- Règle proposée : P_simulé,t = clamp(P_hist,t × (1 + impact cumulé), P_ref × (1 − seuil), P_ref × (1 + seuil)). Le seuil est de 6 % ou 4,5 % selon le groupe de cotation, et P_ref est le cours de référence de la veille.
- Si l'impact demandé dépasse le seuil, il faut reproduire le mécanisme réel : cotation « réservée » et quantité non exécutée reportée, plutôt qu'une exécution au-delà du seuil. Cela rend l'impact concave et borné, ce qui est cohérent avec la loi en racine carrée.
- Pour l'estimation des spreads, exclure ou signaler les jours où H ou L touche le seuil (range tronqué).

### Gaps
- Le règlement exact de la BVMT (seuils statiques et dynamiques, réservation, groupes de cotation, pas de cotation) n'a pas été vérifié ici. À confirmer dans le règlement général de la BVMT avant de l'implémenter.
- Aucune étude empirique trouvée sur l'effet magnétique des seuils (*magnet effect*) à Tunis.
