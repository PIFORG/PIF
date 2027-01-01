# Génération de cours et volatilité : justification mathématique et calibrage sur données BVMT (journalières OHLCV 2018–2026)

> Convention : **[VÉRIFIÉ]** = lu dans une source consultée pendant cette recherche (lien donné). **[INFÉRÉ]** = calcul ou dérivation de ma part à partir des sources citées, ou rappel de formule standard non relu dans l'original pendant cette session. Les calculs numériques marqués [INFÉRÉ] sont reproductibles à partir des chiffres cités.

## Q1 — Mouvement brownien géométrique (Samuelson 1965, Black–Scholes 1973) : estimation de μ et σ, annualisation, intervalles de confiance

### Takeaway
Le GBM s'estime à partir des log-rendements journaliers r_t = ln(P_t/P_{t-1}) ; sur le TUNINDEX 2011–2019 on a σ_jour ≈ 0,516 % (≈ 8 % annualisé), une moyenne journalière non significativement différente de 0, une kurtosis de 15,4 et une autocorrélation d'ordre 1 de +0,24 : le GBM pur est donc une première approximation défendable pour σ, mais μ est très mal estimé et les queues épaisses / l'autocorrélation doivent être signalées ou modélisées (GARCH, correction de non-synchronisme). Le nombre de séances BVMT observé est ≈ 247/an, ce qui justifie √250 (ou le nombre réel compté en base) plutôt que √252.

### Cited Findings
- [VÉRIFIÉ] Étude Neifar (MPRA 99140, 2020) : rendements calculés en log, R_t = ln(TUNINDEX_t) − ln(TUNINDEX_{t−1}), données de la Bourse de Tunis, « 5 jours par semaine », 2191 observations du 03/01/2011 au 19/11/2019, jours fériés exclus — [Neifar, MPRA paper 99140](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf)
- [VÉRIFIÉ] Statistiques descriptives du rendement journalier TUNINDEX (même étude) : moyenne 0,000138 ; écart-type 0,005157 ; max 0,041086 ; min −0,041439 ; skewness −0,631 ; kurtosis 15,447 ; Jarque–Bera 14354,22 (p = 0,000) → rejet net de la normalité — [Neifar, MPRA 99140](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf)
- [VÉRIFIÉ] Ajustement AR(1) du rendement TUNINDEX : coefficient de r_{t−1} = 0,242874 (e.s. 0,0206, t = 11,79, p = 0,0000) ; constante 0,000167 (e.s. 0,000101, p = 0,098, non significative à 5 %) ; Durbin–Watson 1,987 — [Neifar, MPRA 99140, Table 2](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf)
- [VÉRIFIÉ] Test ARCH-LM sur le TUNINDEX : statistiques 537,40 (q=1), 567,54 (q=2), 591,84 (q=3), toutes p = 0,0000 → hétéroscédasticité conditionnelle (volatility clustering) — [Neifar, MPRA 99140, Table 1](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf)
- [VÉRIFIÉ] GARCH(1,1) estimé sur TUNINDEX (loi normale) : ω = 4,03·10⁻⁶, α = 0,300366, β = 0,517285 ; (loi de Student) : ω = 4,11·10⁻⁶, α = 0,268236, β = 0,546047 ; persistance α+β ≈ 0,8177 (GARCH) et 0,8171 (GARCH-M) ; l'auteur conclut que les chocs de volatilité sont peu persistants (somme < 1, processus stationnaire) — [Neifar, MPRA 99140, Table 4 et note 20](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf)
- [VÉRIFIÉ] Même étude : EGARCH sans effet de levier significatif (γ = −0,028, non significatif) ; le modèle GJR a la meilleure courbe d'impact des nouvelles parmi ceux testés — [Neifar, MPRA 99140](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf) ; résumé : [EconPapers](https://econpapers.repec.org/RePEc:pra:mprapa:99140)
- [VÉRIFIÉ] Le NYU V-Lab publie des estimations GARCH, GJR-GARCH, Spline-GARCH, GAS-GARCH-t du TUNINDEX actualisées (données depuis 1998) — [V-Lab TUNINDEX GARCH](https://vlab.stern.nyu.edu/volatility/VOL.TUSISE%3AIND-R.GARCH) ; [V-Lab GJR-GARCH](https://vlab.stern.nyu.edu/volatility/VOL.TUSISE%3AIND-R.GJR-GARCH)

### Inferences
- [INFÉRÉ] **Modèle GBM** (rappel standard Samuelson 1965 / Black–Scholes 1973, cf. Hull) : dS = μS dt + σS dW ⇒ S_{t+Δt} = S_t · exp((μ − σ²/2)Δt + σ√Δt · Z), Z ~ N(0,1). En discret journalier, les log-rendements sont i.i.d. N((μ−σ²/2)Δt, σ²Δt).
- [INFÉRÉ] **Estimateurs** (n rendements journaliers) : r̄ = (1/n)Σr_t ; s² = (1/(n−1))Σ(r_t − r̄)². Annualisation avec N séances/an : σ_an = s·√N ; μ_an = r̄·N + σ_an²/2 (drift du GBM) ; le rendement log annuel espéré est r̄·N.
- [INFÉRÉ] **Choix de N** : 2191 observations sur 03/01/2011–19/11/2019 (≈ 8,88 ans) ⇒ ≈ 247 séances/an pour la BVMT. N = 252 (convention US) surestime l'annualisation d'environ √(252/247) − 1 ≈ 1 %. Recommandation : compter N directement dans la base (SQL : `SELECT EXTRACT(YEAR FROM d) y, COUNT(DISTINCT d) FROM cotations_tunindex GROUP BY y`) et utiliser la moyenne ; ou N = 250 justifié comme arrondi.
- [INFÉRÉ] **Exemple numérique** (chiffres Neifar) : σ_an = 0,005157·√247 ≈ 8,1 % (8,2 % avec √252) ; r̄·N = 0,000138·247 ≈ 3,4 %/an.
- [INFÉRÉ] **Intervalles de confiance** :
  - μ : e.s.(r̄) = s/√n. Exemple : 0,005157/√2191 ≈ 0,000110 ⇒ t ≈ 1,25 (non significatif, cohérent avec p = 0,098 de la constante AR(1)). IC 95 % annualisé : 3,4 % ± 1,96·0,000110·247 ≈ [−1,9 % ; +8,7 %]. ⇒ μ est quasi-inestimable sur 9 ans ; c'est un argument mathématique pour fixer μ par hypothèse documentée (ex. 0 ou taux sans risque) plutôt que par estimation brute par titre.
  - σ (loi normale) : e.s.(s) ≈ s/√(2n) ⇒ ±1,5 % relatif pour n = 2191. IC exact : (n−1)s²/χ²_{n−1;0,975} ≤ σ² ≤ (n−1)s²/χ²_{n−1;0,025}.
  - σ (queues épaisses, kurtosis κ) : Var(s²) ≈ σ⁴(κ − 1)/n ⇒ e.s. relative de s ≈ ½·√((κ−1)/n). Avec κ = 15,45 : ≈ 4,1 % relatif (contre 1,5 % sous normalité). À afficher dans le simulateur pour justifier la précision.
- [INFÉRÉ] **Écarts au GBM à documenter devant le jury** : (1) kurtosis 15 ⇒ innovations Student-t ou GARCH plutôt que gaussiennes ; (2) AR(1) = 0,24 sur l'indice, signature classique du trading non synchrone des composantes peu liquides (effet « Fisher »/Lo–MacKinlay) — donc à ne pas reproduire naïvement au niveau titre ; (3) clustering (ARCH-LM). Un GARCH(1,1) calibré (ω, α, β ci-dessus) se simule en Java en trois lignes : h_t = ω + α ε²_{t−1} + β h_{t−1} ; ε_t = √h_t · Z_t. Variance de long terme = ω/(1−α−β) = 4,03·10⁻⁶/0,1823 ≈ 2,21·10⁻⁵ ⇒ σ_jour ≈ 0,47 %, cohérent avec l'écart-type empirique 0,52 %.
- [INFÉRÉ] Le drift d'un pont brownien n'intervient pas (cf. Q4) : seule σ compte pour l'intrajournalier, ce qui renforce l'intérêt d'estimer σ précisément (Q3) plutôt que μ.

### Gaps
- Je n'ai pas relu les articles originaux Samuelson (1965) et Black–Scholes (1973) ; les formules GBM sont des rappels standards (Hull, *Options, Futures and Other Derivatives*, chapitre « Wiener processes and Itô's lemma »).
- Pas de statistique publiée trouvée sur la période 2018–2026 spécifiquement ; les valeurs V-Lab n'ont pas été extraites (pages non lues). À recalculer sur la base du projet.
- Nombre officiel de séances BVMT par an (rapports annuels CMF/BVMT) non vérifié ; l'estimation ≈ 247 est inférée du décompte de Neifar.

## Q2 — Modèle de marché à un facteur (Sharpe 1963), β contre TUNINDEX, corrections de trading peu fréquent, jours sans transaction

### Takeaway
Le β OLS est biaisé vers le bas sur un marché très peu liquide comme la BVMT ; la littérature tunisienne (Hasnaoui 2014) confirme ce biais et montre qu'un modèle à sélectivité (traitant les rendements nuls comme censurés) le corrige mieux en moyenne que la correction de Dimson. La proportion de rendements nuls (mesure de Lesmond–Ogden–Trzcinka 1999) est la mesure de liquidité standard pour les marchés émergents (Bekaert–Harvey–Lundblad 2007) et se calcule directement en SQL.

### Cited Findings
- [VÉRIFIÉ] Hasnaoui (2014), « Alternative Beta Risk Estimators in Emerging Markets: The Case of Tunisia », *International Journal of Empirical Finance* 2(2), pp. 96–105 : contexte de « trading extrêmement mince » où les rendements nuls censurent les données ; modèle de sélectivité en deux étapes (une composante de sélection pour la discrétisation, une régression sur les rendements non nuls) ; comparé au β OLS et au β de Dimson ; conclusion : le modèle de sélectivité corrige mieux, en moyenne, le biais à la baisse des β OLS que la correction de Dimson — [IDEAS/RePEc](https://ideas.repec.org/a/rss/jnljef/v2i2p5.html) ; [EconPapers](https://econpapers.repec.org/RePEc:rss:jnljef:v2i2p5)
- [VÉRIFIÉ] Le même article cite Scholes & Williams (1977) « Estimating betas from nonsynchronous data » comme référence fondatrice — [IDEAS/RePEc](https://ideas.repec.org/a/rss/jnljef/v2i2p5.html)
- [VÉRIFIÉ] Même méthode appliquée au trading extrêmement mince au Canada (Brooks, Faff, Fry, Bissoondoyal-Bheenick), comparée à OLS et Dimson — [Bond University](https://research.bond.edu.au/en/publications/alternative-beta-risk-estimators-in-cases-of-extreme-thin-trading/)
- [VÉRIFIÉ] Une étude sur la Bourse d'Athènes (marché mince) rappelle que Scholes–Williams (1977) et Dimson (1979) ont montré que le trading non synchrone biaise les β et applique ces corrections — [Spoudai, Univ. Pirée](https://spoudai.unipi.gr/index.php/spoudai/article/download/768/847)
- [VÉRIFIÉ] Bekaert, Harvey & Lundblad, « Liquidity and Expected Returns: Lessons from Emerging Markets », *Review of Financial Studies* 20(6), 2007, pp. 1783–1831 : la mesure principale de liquidité est une transformation de la proportion de rendements journaliers nuls, moyennée sur le mois ; elle est fortement corrélée aux mesures classiques de coûts de transaction là où elles sont disponibles, et prédit les rendements futurs — [NBER w11413](https://www.nber.org/papers/w11413) ; [EconPapers RFS](https://econpapers.repec.org/RePEc:oup:rfinst:v:20:y:2007:i:6:p:1783-1831)
- [VÉRIFIÉ] Logique de Lesmond, Ogden & Trzcinka (1999) : si la valeur de l'information ne couvre pas les coûts de transaction, les investisseurs ne traitent pas, d'où des jours à rendement nul — [Bekaert–Harvey–Lundblad, NBER](https://www.nber.org/papers/w11413.pdf)
- [VÉRIFIÉ] Travaux ultérieurs (Hund & Lesmond) : l'estimateur LOT (spread « fantôme » déduit des zéros) et le bid-ask sont des mesures de risque de liquidité plus puissantes que le simple pourcentage de zéros — [Lesmond, Bayes Business School](https://www.bayes.city.ac.uk/__data/assets/pdf_file/0009/76941/Lesmond-75.pdf)

### Inferences
- [INFÉRÉ] **Modèle de marché** (Sharpe 1963) : r_{i,t} = α_i + β_i r_{m,t} + ε_{i,t}, ε i.i.d. de variance σ²_ε. OLS : β̂ = Cov(r_i, r_m)/Var(r_m) ; α̂ = r̄_i − β̂ r̄_m ; e.s.(β̂) = σ̂_ε / (s_m √(n−1)) ; R² = β̂² s²_m / s²_i. En SQL PostgreSQL : `REGR_SLOPE(r_i, r_m)`, `REGR_INTERCEPT`, `REGR_R2` sur la jointure par date.
- [INFÉRÉ] **Dimson (1979)** (rappel standard) : r_{i,t} = α + Σ_{k=−K}^{+K} β_k r_{m,t+k} + ε ; β_Dimson = Σ_k β_k (en pratique K = 1 ou 2).
- [INFÉRÉ] **Scholes–Williams (1977)** (rappel standard) : β_SW = (β₋₁ + β₀ + β₊₁) / (1 + 2ρ_m), où β₋₁, β₀, β₊₁ sont les pentes OLS simples de r_{i,t} sur r_{m,t−1}, r_{m,t}, r_{m,t+1} et ρ_m l'autocorrélation d'ordre 1 de l'indice. Avec ρ_m ≈ 0,24 sur le TUNINDEX (Q1), le dénominateur vaut ≈ 1,49 : la correction n'est pas négligeable sur la BVMT.
- [INFÉRÉ] **Fowler–Rorke (1983)** : généralisation de Scholes–Williams à plusieurs retards avec pondérations fonction des autocorrélations de l'indice (formule non relue ici).
- [INFÉRÉ] **Mesure des zéros (LOT 1999)** : Z_i = (nombre de jours avec r_{i,t} = 0 ou sans transaction) / (nombre de séances). SQL : `AVG(CASE WHEN volume = 0 OR close = prev_close THEN 1 ELSE 0 END)` par titre et par mois. Utilisation dans le simulateur : (1) classer les titres liquides/illiquides ; (2) ne pas estimer β/σ par OLS standard pour les titres à Z élevé (seuil à justifier par la distribution observée) ; (3) générer des jours « sans transaction » avec probabilité Z_i pour reproduire le comportement réel.
- [INFÉRÉ] **Traitement des jours sans transaction pour σ** : soit calculer les rendements uniquement entre jours de transaction consécutifs en normalisant par √(nombre de jours écoulés) (rendement sur k jours ~ N(·, kσ²)), soit retenir l'approche « sélectivité » de Hasnaoui pour β.

### Gaps
- Les chiffres détaillés de Hasnaoui (nombre de titres, période, proportion de zéros, β moyens OLS/Dimson/sélectivité) n'ont pas pu être lus : le PDF (rassweb.org) n'a pas répondu. Lien de téléchargement indiqué par RePEc : http://rassweb.org/admin/pages/ResearchPapers/Paper%205_1497043253.pdf
- Pas de chiffre publié trouvé sur la proportion de rendements nuls par titre à la BVMT ; à calculer sur la base du projet (≈ 1 165 instruments).
- Les articles originaux Sharpe 1963, Scholes–Williams 1977, Dimson 1979, Fowler–Rorke 1983, Lesmond et al. 1999 n'ont pas été relus ; formules données comme rappels standards.

## Q3 — Estimateurs de volatilité par l'étendue (OHLC) : Parkinson, Garman–Klass, Rogers–Satchell, Yang–Zhang

### Takeaway
Avec les OHLC journaliers de la base, les estimateurs d'étendue sont 5 à 14 fois plus efficaces que l'estimateur close-to-close, mais ils sont biaisés vers le bas en trading discret (le vrai max/min n'est pas observé) et en présence de sauts d'ouverture ; Yang–Zhang est le seul à gérer drift et sauts d'ouverture. Sur la BVMT (titres peu traités, peu de transactions par séance), le biais de discrétisation sera fort : il faut comparer empiriquement à close-to-close.

### Cited Findings
- [VÉRIFIÉ] Formules (notation o, h, l, c ; N jours), d'après le mémoire Fiorin (Master Probabilités et Finance, Paris 6 / Polytechnique, arXiv 2208.03164) :
  - Parkinson : σ² = (1/(4 ln 2)) · (1/N) Σ (ln(h_i/l_i))², « jusqu'à 5,2 fois » plus efficace que close-to-close ; ne gère pas le drift ni les sauts.
  - Garman–Klass : σ² = (1/N) Σ [½ (ln(h_i/l_i))² − (2 ln 2 − 1)(ln(c_i/o_i))²] ; efficacité 7,4 ; le plus puissant pour un brownien sans drift et sans saut d'ouverture ; sous-estime la volatilité.
  - Rogers–Satchell : σ² = (1/N) Σ [ln(h_i/c_i)·ln(h_i/o_i) + ln(l_i/c_i)·ln(l_i/o_i)] ; gère un drift non nul, efficacité comparable à GK, mais ne gère pas les sauts d'ouverture.
  - Extension Yang–Zhang de GK : ajoute le terme (ln(o_i/c_{i−1}))² ; efficacité 8.
  - Yang–Zhang : σ²_YZ = σ²_overnight + k σ²_open-to-close + (1 − k) σ²_RS ; σ²_overnight = (1/(N−1)) Σ (ln(o_i/c_{i−1}) − moyenne)² ; σ²_open-to-close = (1/(N−1)) Σ (ln(c_i/o_i) − moyenne)² ; k = 0,34 / (1,34 + (N+1)/(N−1)) ; « jusqu'à 14 fois » plus efficace que close-to-close ; gère drift et sauts d'ouverture.
  — [Fiorin, arXiv 2208.03164](https://arxiv.org/pdf/2208.03164)
- [VÉRIFIÉ] Biais (même source) : close-to-close tend à être trop grand ; les estimateurs alternatifs sont trop petits car ils supposent un trading continu, or en trading discret l'écart max–min observé est plus faible ; biais croissant avec la volatilité de la volatilité ; environ un sixième de la volatilité des actions se produit hors séance ; Parkinson/GK/RS sous-estiment en présence de sauts d'ouverture ; ignorer le drift (Parkinson, GK) surestime légèrement ; Yang–Zhang sous-estime si rendements overnight et intrajournaliers sont corrélés (effet faible) — [Fiorin, arXiv 2208.03164](https://arxiv.org/pdf/2208.03164)
- [VÉRIFIÉ] Saichev, Sornette & Filimonov (« Most Efficient Homogeneous Volatility Estimators ») : écriture de GK en variance D̂_GK = k₁(H−L)² − k₂(C(H+L) − 2HL) − k₃C² avec k₁ = 0,511, k₂ = 0,019, k₃ = 0,383 (H, L, C en log relatifs à l'ouverture) ; RS : H(H−C) + L(L−C), sans biais pour tout drift ; GK biaisé si drift ≠ 0 ; variances normalisées des estimateurs de variance à drift nul : ≈ 0,27 (GK), ≈ 0,331 (RS), ≈ 0,258 (estimateur le plus efficace) ; en simulation discrète à N = 10⁶ pas, l'espérance RS vaut 0,9987 contre 1 théorique — [arXiv 0908.1677 (ar5iv)](https://ar5iv.labs.arxiv.org/html/0908.1677)
- [VÉRIFIÉ] Yang–Zhang (2000) : estimateur multipériode (n > 1) sans biais, de variance minimale ; ne s'applique pas à une seule barre — [arXiv 0908.1677](https://arxiv.org/pdf/0908.1677) ; [Fiorin, arXiv 2208.03164](https://arxiv.org/pdf/2208.03164)

### Inferences
- [INFÉRÉ] **Efficacité** = Var(σ̂²_CC)/Var(σ̂²_X) : une efficacité de 7,4 signifie que GK sur 10 jours vaut à peu près close-to-close sur 74 jours. Argument pour le jury : on peut estimer une volatilité « locale » (fenêtre courte) fiable, utile après un crash simulé.
- [INFÉRÉ] **Implémentation SQL** (PostgreSQL, colonnes open/high/low/close) : `ln(high/low)^2/(4*ln(2))` (Parkinson par jour), `0.5*ln(high/low)^2 - (2*ln(2)-1)*ln(close/open)^2` (GK), `ln(high/close)*ln(high/open)+ln(low/close)*ln(low/open)` (RS) ; moyenne sur fenêtre par `AVG(...) OVER (PARTITION BY instrument ORDER BY d ROWS BETWEEN 19 PRECEDING AND CURRENT ROW)` ; σ_an = √(moyenne · N_séances). YZ : variances d'échantillon de ln(o/c_{−1}) et ln(c/o) via `VAR_SAMP` + `LAG(close)`.
- [INFÉRÉ] **Spécificité BVMT** : sur un titre avec peu de transactions, h et l sont souvent proches de o et c (voire h = l les jours à une seule transaction) ⇒ biais vers le bas des estimateurs d'étendue plus fort que sur NYSE. Contrôle recommandé : ratio σ_YZ/σ_CC par classe de liquidité (Z de Q2) ; si le ratio ≪ 1 pour les illiquides, retenir close-to-close (corrigé des jours sans transaction) pour eux.
- [INFÉRÉ] Les jours sans transaction (h = l = o = c = clôture précédente) doivent être exclus de la moyenne des estimateurs d'étendue, sinon σ est mécaniquement sous-estimée.

### Gaps
- Articles originaux (Parkinson 1980 *J. Business* ; Garman–Klass 1980 *J. Business* ; Rogers–Satchell 1991 *Ann. Appl. Prob.* ; Yang–Zhang 2000 *J. Business*) non relus ; formules et efficacités vérifiées via le mémoire Fiorin et Saichev et al. Les chiffres d'efficacité (5,2 ; 7,4 ; 6 ; 8 ; 14) proviennent de cette source secondaire et sont des valeurs théoriques sous hypothèses idéales.
- Aucune étude trouvée appliquant ces estimateurs à la BVMT/TUNINDEX.

## Q4 — Génération de trajectoires intrajournalières à partir des OHLC journaliers : pont brownien, extrêmes, profil en U

### Takeaway
Le pont brownien fournit une génération exacte et justifiée d'un chemin intrajournalier conditionné par l'ouverture et la clôture réelles ; la loi du maximum d'un pont (principe de réflexion) donne une formule fermée P(M > h) = exp(−2(h−a)(h−b)/(σ²T)), qui permet soit de tirer un high/low cohérent, soit de vérifier/rejeter un chemin pour qu'il touche les high/low réels. Le profil intrajournalier en U (volatilité plus forte à l'ouverture et à la clôture) est documenté (Wood, McInish & Ord 1985) mais je n'ai pas trouvé de chiffres exploitables ni de données BVMT intrajournalières.

### Cited Findings
- [VÉRIFIÉ] Pont brownien standard : B(t) = W(t) − tW(1), Cov(B(s), B(t)) = min(s,t) − st ; pont de a à b sur [0,T] : B_{a,b}(t) = a + (t/T)(b − a) + √T·B(t/T), covariance min(s,t) − st/T, variance t(1 − t/T) — [Wikipedia, Brownian bridge](https://en.wikipedia.org/wiki/Brownian_bridge)
- [VÉRIFIÉ] Échantillonnage séquentiel : pour s < t < 1, B(t) | B(s) = x ~ N( x(1−t)/(1−s), (t−s)(1−t)/(1−s) ) ; échantillonnage récursif par point milieu : milieu = (a+b)/2 + N(0, h/4) pour un intervalle de longueur h — [Wikipedia, Brownian bridge](https://en.wikipedia.org/wiki/Brownian_bridge)
- [VÉRIFIÉ] Loi du maximum : pont standard P(M > x) = e^{−2x²}, x ≥ 0 ; pont de a à b sur [t₁,t₂], pour c ≥ max(a,b) : P(M > c) = exp(−2(c−a)(c−b)/(t₂−t₁)) — [Wikipedia, Brownian bridge](https://en.wikipedia.org/wiki/Brownian_bridge)
- [VÉRIFIÉ] Riedel (arXiv 1911.05280) étudie la loi conditionnelle d'un mouvement brownien étant donnés son high, son low et sa clôture (cadre OHLC), et montre que connaître le high est plus informatif que connaître la clôture — [arXiv 1911.05280](https://web3.arxiv.org/pdf/1911.05280) ; [Springer](https://link.springer.com/article/10.1007/s11203-020-09229-x)
- [VÉRIFIÉ] Simulation non biaisée de ponts conditionnés par leurs extrema — [arXiv 1911.10972 (ar5iv)](https://ar5iv.arxiv.org/html/1911.10972) ; tirage du maximum d'un pont par inversion de la fonction de répartition conditionnelle appliquée à un uniforme — [arXiv 0904.1157](https://arxiv.org/pdf/0904.1157) ; la loi de l'étendue (range) du Wiener n'est connue que sous forme de séries infinies, ce qui empêche un tirage direct simple de l'étendue — [econwpa 0205001](https://econwpa.ub.uni-muenchen.de/econ-wp/comp/papers/0205/0205001.pdf)
- [VÉRIFIÉ] Wood, McInish & Ord (1985), « An Investigation of Transactions Data for NYSE Stocks » : rendements et écarts-types inhabituellement élevés en début et en fin de séance ; l'autocorrélation du rendement de marché baisse nettement quand on exclut ces effets — [résumé via Univ. Memphis](https://digitalcommons.memphis.edu/facpubs/11516) ; motif en U de la volatilité, matinée la plus volatile — [Van Tassel, Duke](https://sites.duke.edu/djepapers/files/2016/11/Van-Tassel.pdf) ; rendements et volatilité plus élevés en début et fin de séance — [Heston, Korajczyk & Sadka, NBER](https://conference.nber.org/confer/2008/mms08/korajczyk.pdf)
- [VÉRIFIÉ] McInish & Wood (1990), données de transactions 1980–1984 : la variabilité des rendements de l'indice en fonction de l'heure présente un motif en U « grossier » — [Univ. Memphis](https://digitalcommons.memphis.edu/facpubs/11503)

### Inferences
- [INFÉRÉ] **Pont en log-prix avec volatilité σ** : X(t) = ln S(t), X(0) = ln O, X(T) = ln C ; X(t) = X(0) + (t/T)(X(T) − X(0)) + σ√T·B(t/T). Le drift μ disparaît par conditionnement sur l'extrémité (propriété classique du pont), donc seule σ (Q3) est nécessaire — justification forte : aucun paramètre arbitraire hors σ.
- [INFÉRÉ] **Algorithme Java (pas à pas, m pas, Δ = T/m)** : x₀ = ln O ; pour k = 0..m−1, t_k = kΔ, x_{k+1} = x_k + (x_T − x_k)·Δ/(T − t_k) + σ√(Δ(T − t_{k+1})/(T − t_k))·Z. Exact (pas de biais de discrétisation).
- [INFÉRÉ] **Tirage d'un high/low cohérents** (dérivé de la formule Wikipedia avec a = 0, b = c = ln(C/O), variance σ²T) : P(M > h) = exp(−2h(h−c)/(σ²T)) = U ⇒ h = [c + √(c² − 2σ²T ln U)]/2 ; de même pour le minimum : l = [c − √(c² − 2σ²T ln U′)]/2. Utile pour générer des barres OHLC synthétiques (marché simulé) cohérentes avec σ.
- [INFÉRÉ] **Rejouer une séance réelle en respectant H et L observés** — trois options, de la plus simple à la plus exacte :
  1. Rejet : générer des ponts O→C, garder le premier dont max ≈ H et min ≈ L (tolérance ε) ; coût élevé si H−L est atypique.
  2. Construction en points d'ancrage : tirer l'ordre (high avant low ou l'inverse — probabilité ½ par symétrie à drift nul, à affiner), tirer les instants t_H, t_L, puis enchaîner des ponts O→H, H→L, L→C et rejeter ceux qui dépassent [L, H] ; chaque segment se vérifie par la formule P(M > c) ci-dessus (probabilité de ne pas franchir H : 1 − exp(−2(H−a)(H−b)/(σ²Δt))).
  3. Exact : méthodes de Riedel (2020) ou de simulation non biaisée conditionnée par les extrema (arXiv 1911.10972).
  L'option 2 est implémentable en Java et entièrement justifiée par la formule de réflexion.
- [INFÉRÉ] **Profil en U** : remplacer le temps calendaire par un temps « de marché » τ(t) = ∫₀ᵗ w(u)du / ∫₀ᵀ w(u)du, où w est un profil de variance intrajournalière en U ; on applique le pont dans le temps τ. Cela conserve la variance journalière totale et place plus de mouvement à l'ouverture/clôture. Le profil w doit être calibré (données intrajournalières BVMT ou valeurs publiées) sinon il reste une hypothèse — à présenter honnêtement au jury comme telle.

### Gaps
- Aucun chiffre précis du profil en U (rapport variance ouverture/milieu de séance) n'a été trouvé dans des sources lues ; Admati & Pfleiderer (1988) non consulté. Les données intrajournalières de la BVMT (séances, fixing d'ouverture/clôture) n'ont pas été trouvées.
- Pas de formule fermée lue pour la loi jointe (max, min) d'un pont (elle existe sous forme de séries) ; l'algorithme exact de Riedel n'a pas été détaillé ici.
- Mécanisme de cotation BVMT (fixing vs continu, seuils de variation journalière) non couvert ici : il borne pourtant H et L et doit être intégré au générateur (voir notes d'un autre chercheur le cas échéant).

## Q5 — Faits empiriques publiés sur la BVMT / TUNINDEX

### Takeaway
La littérature donne pour le TUNINDEX une volatilité journalière ≈ 0,5 % (≈ 8 %/an, faible par rapport aux grands marchés), des queues très épaisses (kurtosis ≈ 15), une autocorrélation positive significative (AR(1) ≈ 0,24), un clustering de volatilité modéré (α+β ≈ 0,82), peu de levier, une faible liaison avec les marchés européens, et une efficience faible contestée (tests de ratio de variance non rejetés au niveau multiple, mais tests de rang et études par titre concluant à l'inefficience).

### Cited Findings
- [VÉRIFIÉ] TUNINDEX 2011–2019 : σ_jour 0,005157, kurtosis 15,447, skewness −0,631, AR(1) 0,2429, GARCH(1,1) α ≈ 0,30, β ≈ 0,52, ω ≈ 4·10⁻⁶ — [Neifar, MPRA 99140](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf)
- [VÉRIFIÉ] Lagoarde-Segot & Lucey (IIIS DP 92, 2005), données journalières 1/1/1998–16/11/2004, indice national (Tunis BVM) : nombre de sociétés cotées 21 (1994) → 45 (2003), capitalisation/PIB 0,11 → 0,10 ; test multiple de Chow–Denning robuste MV1 = 1,05 (p bootstrap 0,61) en dollars et 1,04 (p 0,56) en monnaie locale, non significatif (seuil 5 % : 2,79) ; mais les tests non paramétriques de Wright concluent que la Tunisie est inefficiente au sens faible ; le marché tunisien s'est contracté sur la période — [Lagoarde-Segot & Lucey, TCD IIIS DP 92](https://www.tcd.ie/triss/assets/PDFs/iiis/iiisdp92.pdf)
- [VÉRIFIÉ] Aloui & Ben Hamida (2011), données journalières 1997–2007, exposant de Hurst glissant sur rendements filtrés AR-GARCH(1,1) : mémoire longue, l'exposant filtré se rapproche ensuite de 0,5 en alternant persistance/anti-persistance ; réformes (cotation électronique 1998) associées à cette évolution — d'après le résumé, [Economics Bulletin 2011, vol. 31](https://accessecon.com/Pubs/EB/2011/Volume31/EB-11-V31-I1-P80.pdf)
- [VÉRIFIÉ] Theiri & Ati (2020), entreprises tunisiennes 2014–2018, tests ADF, Box-Pierce, ARCH : l'efficience faible n'est pas vérifiée pour la majorité des sociétés de l'échantillon (confirmée pour 10 seulement) — d'après le résumé, [EconPapers IJFR 11(5)](https://econpapers.repec.org/RePEc:jfr:ijfr11:v:11:y:2020:i:5:p:137-149)
- [VÉRIFIÉ] Neifar (données mensuelles TUNINDEX 2010–2019) conclut à l'efficience faible du marché tunisien — d'après le résumé, [MPRA 103232](https://mpra.ub.uni-muenchen.de/103232/)
- [VÉRIFIÉ] GARCH-BEKK, données mensuelles 01/2000–01/2025 : faible corrélation et faibles débordements de volatilité entre le TUNINDEX et cinq grands indices européens (découplage relatif), volatilité persistante — d'après le résumé, [MDPI](https://www.mdpi.com/2813-0324/11/1/36)
- [VÉRIFIÉ] Trading extrêmement mince et rendements nuls fréquents sur les actions tunisiennes — [Hasnaoui 2014, IDEAS](https://ideas.repec.org/a/rss/jnljef/v2i2p5.html)

### Inferences
- [INFÉRÉ] Conséquences pour le simulateur « marché tunisien » : (a) σ calibrée par titre (Q3), innovations Student-t ou GARCH(1,1) avec (ω, α, β) ≈ (4·10⁻⁶ ; 0,30 ; 0,52) pour l'indice comme valeurs de référence citables ; (b) introduction de jours sans transaction avec probabilité = proportion de zéros observée par titre (Q2) ; (c) l'autocorrélation positive de l'indice ne doit pas être injectée artificiellement : elle émerge du non-synchronisme des titres illiquides (à vérifier par simulation — test de cohérence intéressant à présenter au jury) ; (d) le découplage TUNINDEX/Europe justifie de modéliser le marché français séparément (pas de β commun).
- [INFÉRÉ] Le contraste « efficience au niveau indice mensuel » vs « inefficience par titre / journalier » est cohérent avec le trading mince : il ne faut pas présenter le GBM comme décrivant parfaitement chaque titre BVMT, mais comme modèle de référence calibré, avec écarts mesurés.

### Gaps
- Pas de statistiques publiées trouvées sur 2018–2026 (période de la base du projet), ni de β publiés par titre contre le TUNINDEX ; à calculer en interne et à comparer aux valeurs ci-dessus.
- Rapports annuels CMF/BVMT (nombre de séances, taux de rotation, capitalisation récente) non consultés.
- Les estimations V-Lab du TUNINDEX (paramètres GARCH actuels, volatilité annualisée) n'ont pas été extraites.
- Les ratios de variance individuels de Lagoarde-Segot & Lucey pour la Tunisie sont illisibles dans l'extraction du PDF (mise en page) ; seuls les résultats du test multiple sont rapportés.
