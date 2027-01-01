# Modèles mathématiques du crash et de la dynamique après crash (taille, fréquence, forme de la courbe) — calibration BVMT / TUNINDEX et références

Convention de marquage :
- **[VÉRIFIÉ]** : chiffre ou fait lu dans la source citée pendant cette recherche.
- **[FORMULE STANDARD]** : formule de manuel issue de l'article fondateur cité. L'article original n'a pas été relu dans cette session ; la formule est la forme canonique connue.
- **[INFÉRÉ]** : calcul ou déduction fait par le chercheur à partir de chiffres vérifiés (le calcul est montré pour pouvoir être refait).

Note sur les unités V-Lab (NYU Stern) : les paramètres GARCH sont estimés sur des rendements journaliers exprimés en %. ω est donc en %² par jour.

---

## Q1. Saut de Merton (1976) : intensité λ et taille des sauts (taille et fréquence d'un crash simulé)

### Takeaway
Le modèle de Merton fournit le cadre formel d'un crash « ponctuel » : un processus de Poisson d'intensité λ déclenche un saut log-normal. Je n'ai trouvé aucune estimation publiée et fiable de λ sur des données journalières pour un indice émergent ou pour le TUNINDEX. Les estimations sur le S&P 500 varient énormément selon la méthode (de quelques sauts par an à environ 54 par an). Pour le simulateur, le plus défendable est d'estimer λ et la loi des sauts directement sur les données BVMT 2018–2026 par une méthode de seuil (Lee–Mykland), puis de laisser le meneur de jeu choisir un saut dans la queue de cette distribution empirique.

### Cited Findings
- **[FORMULE STANDARD]** Merton (1976), « Option pricing when underlying stock returns are discontinuous », *Journal of Financial Economics* 3, 125–144 : dS/S = (μ − λk)dt + σ dW + (J − 1) dN, où N est un processus de Poisson d'intensité λ, ln J ~ N(μ_J, δ²) et k = E[J − 1] = exp(μ_J + δ²/2) − 1. Le terme −λk compense la dérive pour que l'espérance du rendement reste μ. En discret (pas Δt = 1 jour) : r_t = (μ − λk − σ²/2)Δt + σ√Δt·Z_t + Σ_{i=1}^{N_t} Y_i, avec N_t ~ Poisson(λΔt) et Y_i ~ N(μ_J, δ²). Les articles ci-dessous citent ce modèle comme modèle de référence à intensité constante — [Santa-Clara & Yan, NYU](https://pages.stern.nyu.edu/~dbackus/Disasters/SantaClaraYan%20crashes%20May%2008.pdf).
- **[VÉRIFIÉ, fiabilité faible]** Une étude du modèle MJD sur le S&P 500 (spot et options, 1996–2017) rapporte λ ≈ 54,14 sauts par an, de taille moyenne très petite (≈ −0,0024 sous la mesure physique). Ce chiffre est atypiquement élevé : à cette intensité, les « sauts » sont surtout de petites discontinuités, pas des crashs. Le tableau de l'extrait était mal mis en forme — [arXiv 2010.08113](https://arxiv.org/pdf/2010.08113).
- **[VÉRIFIÉ]** Santa-Clara & Yan (options S&P 500, 1996–2002) : l'intensité des sauts est stochastique (de ≈ 0 à plus de 99 % selon les périodes) et la taille espérée d'un saut est de −9,8 % — [Santa-Clara & Yan](https://pages.stern.nyu.edu/~dbackus/Disasters/SantaClaraYan%20crashes%20May%2008.pdf).
- **[VÉRIFIÉ]** Test de Lee & Mykland (2008, *Review of Financial Studies*) : la statistique est le rendement standardisé par une volatilité locale robuste (bipower variation), L_i = r_i / σ̂_i. Sous H0 (pas de saut), le maximum normalisé de |L_i| converge vers une loi de Gumbel. On rejette H0 si la statistique normalisée dépasse β* = −log(−log(1 − α)) ; l'argmax donne la date du plus grand saut — [UCT thesis / survey](https://open.uct.ac.za/bitstreams/ff10dc3b-5bdf-4ec6-92ef-a476cd47efc1/download) ; [Lee & Hannig 2009](https://www.scheller.gatech.edu/directory/research/finance/lee/pdf/leehannig09.pdf).
- **[VÉRIFIÉ]** Les constantes de normalisation publiées dans Lee & Mykland (2008) contiennent une coquille, reproduite par plusieurs implémentations. Elles sont asymptotiquement équivalentes aux bonnes mais doivent être vérifiées avant de coder — [Nunes & Ruas 2024, Finance Research Letters](https://ideas.repec.org:443/a/eee/finlet/v59y2024ics1544612323011868.html).
- **[VÉRIFIÉ]** Limite connue : quand la volatilité stochastique est très élevée, le test sépare mal diffusion et sauts — [arXiv 1708.09520](https://arxiv.org/pdf/1708.09520).

### Inferences
- **[INFÉRÉ] Procédure d'estimation défendable sur les données BVMT (journalières) :**
  1. Calculer r_t = ln(P_t / P_{t−1}).
  2. Estimer σ̂_t par bipower variation sur une fenêtre glissante K (par exemple K = 16 à 20 jours pour des données journalières) : σ̂²_t = (1/(K−2)) Σ |r_{j}||r_{j−1}|.
  3. Marquer un saut si |r_t/σ̂_t| dépasse le seuil de Gumbel (ou, plus simplement, un seuil 4σ̂_t).
  4. λ̂ = (nombre de sauts) / (nombre d'années) ; μ̂_J et δ̂ = moyenne et écart-type des rendements marqués.
  5. Optionnellement, affiner par maximum de vraisemblance : la densité de Merton est un mélange de lois normales pondérées par Poisson, f(r) = Σ_n e^{−λΔt}(λΔt)^n/n! · φ(r; m + nμ_J, σ²Δt + nδ²). On tronque la somme à n ≤ 10.
- **[INFÉRÉ]** Sur le marché tunisien, les seuils de réservation journaliers par titre plafonnent la taille d'un saut observable en une séance. Un crash « réel » à la BVMT s'étale donc sur plusieurs séances. Le 13–17 mars 2020 en est l'exemple : −10,2 % en 3 séances (voir Q6). Un saut de Merton calibré sur BVMT doit donc être lu comme un saut cumulé sur quelques séances, ou être découpé en séances consécutives bornées par les limites de variation.
- **[INFÉRÉ]** Pour les titres fictifs, on peut prendre μ_J ≈ −10 % (ordre de grandeur de Santa-Clara & Yan) et choisir δ de façon à ce que la probabilité d'une baisse supérieure à 20 % soit faible. λ sert alors à régler la fréquence (par exemple 1 crash majeur tous les 5 à 10 ans, soit λ = 0,1 à 0,2 par an). Ce sont des valeurs de calibrage illustratives, pas des chiffres publiés.

### Gaps
- Aucune estimation publiée de λ (Merton) pour le TUNINDEX ou les marchés MENA/frontières n'a été trouvée.
- Pas de valeur « consensus » de λ pour le S&P 500 en journalier : les estimations dépendent fortement de la méthode (options ou rendements, intensité constante ou stochastique).
- L'article original de Merton (1976) n'a pas été relu dans cette session (formule standard).

---

## Q2. Changement de régime de Hamilton (1989) : calme / turbulent

### Takeaway
Un modèle à régimes markoviens justifie qu'après un crash le marché reste un certain temps dans un régime « turbulent », puis revient au calme, avec une durée espérée de 1/(1−p_ii). Une estimation de la BCE sur 90 ans de S&P 500 (SWARCH à 3 régimes) donne des volatilités de 9 %, 14 % et 31 %, des durées de ≈ 80 et ≈ 50 semaines pour les régimes bas et moyen, et 10 % du temps passé en régime haut. Ce sont des chiffres directement exploitables pour le calibrage.

### Cited Findings
- **[FORMULE STANDARD]** Hamilton (1989, *Econometrica* 57(2), 357–384) : r_t = μ_{s_t} + σ_{s_t} ε_t, où s_t ∈ {1,…,K} est une chaîne de Markov de matrice P = (p_ij), p_ij = P(s_t = j | s_{t−1} = i). Durée espérée d'un régime : E[D_i] = 1/(1 − p_ii). Probabilité ergodique (K = 2) : π_1 = (1 − p_22)/(2 − p_11 − p_22). Estimation par maximum de vraisemblance avec le filtre de Hamilton, ou par EM.
- **[VÉRIFIÉ]** BCE, *Financial Stability Review* mai 2018, Box 3 (M. Kremer). Données : S&P 500 hebdomadaire, janvier 1928 – mai 2018. Modèle : SWARCH à 3 régimes (Hamilton & Susmel 1994) avec effet de levier et erreurs de Student. Résultats :
  - volatilité annualisée moyenne de **9 %** (régime bas), **14 %** (moyen) et **31 %** (haut) ;
  - durée espérée de **≈ 80 semaines** (bas) et **≈ 50 semaines** (moyen) ;
  - régimes bas et moyen présents chacun **45 %** des semaines, régime haut **10 %**, « much less persistent » hors années 1930 ;
  - en février 2018, une baisse d'environ 6,5 % en une semaine a fait monter la volatilité estimée à 25 % et le VIX à 32 %, puis la volatilité est vite retombée (≈ 12 % estimée, VIX ≈ 14 %) ;
  - la probabilité du régime moyen est passée de moins de 1 % à ≈ 75 % ;
  - le texte note qu'après un saut de volatilité suit une « fairly rapid reversion to lower levels » — [ECB FSR May 2018 Box 3](https://www.ecb.europa.eu/pub/financial-stability/fsr/focus/2018/pdf/ecb~bcaaae16c3.fsrbox201805_03.pdf).
- **[VÉRIFIÉ]** Maheu & McCurdy (2000, *JBES*) : marchés bull/bear avec probabilités de transition dépendant de la durée. Le hazard des marchés haussiers décroît avec l'âge du marché, et la volatilité augmente avec la durée en marché baissier — [IDEAS/RePEc](https://ideas.repec.org/a/bes/jnlbes/v18y2000i1p100-112.html).
- **[VÉRIFIÉ]** Maheu, McCurdy & Song : modèle à 4 états (bear, bear rally, bull correction, bull) estimé sur 123 ans de données. Une version COVID estimée sur données hebdomadaires 1885–2020 interdit certaines transitions directes — [U. Toronto WP 369](https://www.economics.utoronto.ca/index.php/index/research/workingPaperDetails/369) ; [Finance Research Letters 2021, PMC](https://pmc.ncbi.nlm.nih.gov/articles/PMC8450758).
- **[VÉRIFIÉ]** Cerboni Baiardi et al. (*Risks*, 2020) : S&P 500 2001–2020 avec 3 régimes (tranquille, volatil, turbulent) expliqués par le VIX. Matrices de transition non lues — [MDPI Risks 8(3):71](https://mdpi.com/2227-9091/8/3/71).

### Inferences
- **[INFÉRÉ]** À partir des durées BCE : p_bas,bas = 1 − 1/80 = 0,9875 et p_moy,moy = 1 − 1/50 = 0,98 (par semaine). En journalier (5 séances par semaine) : p_bas,bas ≈ 1 − 1/400 = 0,9975 et p_moy,moy ≈ 1 − 1/250 = 0,996.
- **[INFÉRÉ]** Pour le régime haut, la BCE ne donne pas la durée. Avec 10 % du temps en régime haut, des épisodes « courts » (2008 et 2020 apparaissent sur quelques dizaines de semaines dans le graphique A) et une durée hypothétique de 10 à 20 semaines, on obtient p_haut,haut ≈ 0,90–0,95 par semaine. Cette valeur est à estimer et ne doit pas être présentée comme publiée.
- **[INFÉRÉ] Simulation :**
  1. Tirer s_t à partir de s_{t−1} et de la ligne correspondante de P.
  2. Générer r_t = μ_{s_t} + σ_{s_t} ε_t.
  3. Le meneur de jeu peut forcer s_t = « turbulent ». Le retour au calme se fait ensuite naturellement, avec une durée géométrique de moyenne 1/(1 − p_TT).
  Ce mécanisme est justifiable et non arbitraire, car p_TT est estimé.
- **[INFÉRÉ]** Sur BVMT, on peut estimer un modèle à 2 régimes sur r_t journaliers 2018–2026 (par exemple statsmodels `MarkovRegression(..., switching_variance=True)`). On en tire σ_calme, σ_turb, p_11 et p_22, et les durées.

### Gaps
- Aucune estimation publiée de modèle à régimes markoviens sur le TUNINDEX ou la BVMT n'a été trouvée dans cette session.
- Les chiffres exacts de durée bull/bear de Maheu & McCurdy n'ont pas été lus (texte intégral non consulté).
- La durée du régime haut n'est pas donnée par la BCE.

---

## Q3. GARCH(1,1), GJR/EGARCH : pic de volatilité et décroissance (forme de la courbe après crash)

### Takeaway
C'est le meilleur fondement chiffré pour la forme de la courbe après un crash. Sur le TUNINDEX, V-Lab (NYU Stern) estime α = 0,269, β = 0,655, persistance 0,925 et demi-vie ≈ 9 jours de bourse. Un choc de volatilité à la BVMT se dissipe donc vite, beaucoup plus vite que sur le S&P 500 (persistance 0,981, demi-vie ≈ 36 jours, fort effet de levier). Ces paramètres peuvent être injectés tels quels dans le simulateur.

### Cited Findings
- **[FORMULE STANDARD]** Engle (1982, *Econometrica*) et Bollerslev (1986, *Journal of Econometrics*). On écrit r_t = μ + ε_t avec ε_t = σ_t z_t ; GARCH(1,1) : σ²_t = ω + α ε²_{t−1} + β σ²_{t−1}. Persistance = α + β < 1. Variance de long terme σ̄² = ω/(1 − α − β). Prévision : E[σ²_{t+h}] = σ̄² + (α+β)^{h−1}(σ²_{t+1} − σ̄²). Demi-vie d'un choc : h½ = ln(0,5)/ln(α+β).
- **[FORMULE STANDARD]** GJR-GARCH (Glosten, Jagannathan & Runkle 1993) : σ²_t = ω + (α + γ·1{ε_{t−1}<0}) ε²_{t−1} + β σ²_{t−1}. Persistance = α + β + γ/2. EGARCH (Nelson 1991) : ln σ²_t = ω + β ln σ²_{t−1} + α(|z_{t−1}| − E|z|) + γ z_{t−1}. Ces modèles formalisent l'effet de levier de Black (1976).
- **[VÉRIFIÉ] TUNINDEX, GARCH(1,1), V-Lab NYU Stern.** Estimation du 1/1/1998 au 16/12/2026 :
  - ω = 0,0239 (t = 8,03), α = 0,2692 (t = 9,31), β = 0,6554 (t = 22,03) ;
  - persistance **0,925**, demi-vie **9 jours** ;
  - prévisions du 18/12/2026 (volatilité annualisée) : 1 jour 5,24 %, 1 semaine 5,90 %, 1 mois 7,29 % — [V-Lab TUNINDEX GARCH](https://vlab.stern.nyu.edu/volatility/VOL.TUSISE%3AIND-R.GARCH).
- **[VÉRIFIÉ] TUNINDEX, GJR-GARCH, V-Lab.**
  - ω = 0,0239, α = 0,2667, β = 0,6556 ;
  - **γ = 0,0051 (t = 0,07, non significatif)** : pas d'effet de levier mesurable sur le TUNINDEX ;
  - persistance 0,925, demi-vie 9 jours — [V-Lab TUNINDEX GJR-GARCH](https://vlab.stern.nyu.edu/volatility/VOL.TUSISE%3AIND-R.GJR-GARCH).
- **[VÉRIFIÉ] S&P 500, GJR-GARCH, V-Lab.** Estimation du 1/1/1990 au 18/12/2026 :
  - ω = 0,0218, α = 0,0033 (non significatif), **γ = 0,1620** (t = 7,54), β = 0,8967 ;
  - persistance **0,981**, demi-vie **36 jours** ;
  - selon la page, la volatilité réagit « almost entirely to negative shocks » — [V-Lab SPX GJR-GARCH](https://vlab.stern.nyu.edu/volatility/VOL.SPX%3AIND-R.GJR-GARCH).
- **[VÉRIFIÉ]** Mise en garde méthodologique : des changements de paramètres non modélisés (ruptures structurelles) gonflent la persistance estimée vers 1. C'est un point pertinent pour un échantillon long comme 1998–2026 — résultats de recherche citant [KCL working paper](https://www.kcl.ac.uk/business/assets/pdf/dafm-working-papers/2021-papers/choosing-between-persistent-and-stationary-volatility.pdf).
- **[VÉRIFIÉ]** Les valeurs V-Lab sont générées automatiquement par un outil web et mises à jour ; ce ne sont pas des estimations publiées dans une revue à comité de lecture — [V-Lab](https://vlab.stern.nyu.edu/volatility/VOL.TUSISE%3AIND-R.GARCH).

### Inferences
- **[INFÉRÉ] Vérification de la demi-vie TUNINDEX :** α + β = 0,9246 ; ln 0,5 / ln 0,9246 = −0,6931 / −0,0784 = **8,8 jours**, cohérent avec les 9 jours affichés.
- **[INFÉRÉ] Volatilité de long terme du TUNINDEX :** σ̄² = 0,0239 / 0,0754 = 0,317 %², soit σ̄ = 0,563 % par jour, soit ≈ 0,563 × √252 = **8,9 % annualisé**. C'est cohérent avec les prévisions V-Lab (5 à 7 %), puisque la volatilité courante est sous sa moyenne.
- **[INFÉRÉ] Exemple chiffré d'injection d'un crash dans le GARCH TUNINDEX.** On part de σ²_t = σ̄² = 0,317 et le meneur de jeu impose ε_t = −5 % (seuil de suspension BVMT) :
  - σ²_{t+1} = 0,0239 + 0,2692 × 25 + 0,6554 × 0,317 = 6,96, soit σ = 2,64 %/jour (≈ 42 % annualisé, soit 4,7 fois la normale) ;
  - après 9 jours : E[σ²] = 0,317 + 0,5 × 6,645 = 3,64, soit σ ≈ 1,91 %/jour ;
  - après 30 jours : facteur 0,9246^29 ≈ 0,103, soit σ² ≈ 1,00 et σ ≈ 1,0 %/jour ;
  - après 60 jours : facteur ≈ 0,0098, soit σ ≈ 0,62 %/jour (presque retour à la normale).
  On obtient la courbe « pic puis décroissance exponentielle » justifiée par des paramètres estimés.
- **[INFÉRÉ] Même choc sur le S&P 500 (GJR), ε = −7 % (niveau 1 du MWCB)** :
  - σ̄² = 0,0218 / 0,019 = 1,147 (soit 1,07 %/jour, ≈ 17 % annualisé) ;
  - σ²_{t+1} = 0,0218 + (0,0033 + 0,162) × 49 + 0,8967 × 1,147 = 9,15, soit σ ≈ 3,0 %/jour (≈ 48 % annualisé) ;
  - décroissance de moitié en ≈ 36 jours.
  Un choc à la hausse de même taille ne produirait que σ² = 0,0218 + 0,0033 × 49 + 1,03 ≈ 1,21, soit quasiment aucun pic : c'est l'effet de levier.
- **[INFÉRÉ] Mise en œuvre dans le simulateur :** à chaque pas, σ²_t = ω + α ε²_{t−1} + β σ²_{t−1} et r_t = μ + σ_t z_t, avec z_t de Student-t (ν ≈ 5 à 8) pour les queues épaisses. Un crash consiste à imposer ε_{t−1} = choc choisi par le meneur de jeu ; la décroissance découle ensuite de α + β, sans réglage manuel. Paramètres : TUNINDEX/V-Lab pour le marché tunisien, S&P/V-Lab GJR pour le marché américain, avec γ > 0 pour que les baisses fassent plus monter la volatilité que les hausses.
- **[INFÉRÉ]** Le α élevé (0,27) et le β faible (0,66) du TUNINDEX sont compatibles avec un marché peu liquide, où les rendements journaliers sont autocorrélés à cause des seuils de réservation. Cette interprétation est à présenter comme une hypothèse.

### Gaps
- Je n'ai pas lu d'article académique à comité de lecture estimant un GARCH sur le TUNINDEX avec des valeurs de paramètres ; la recherche n'a renvoyé que V-Lab. Il en existe probablement dans des revues régionales, mais ils n'ont pas été trouvés ici.
- Pas d'estimation GARCH publiée et isolée sur les épisodes COVID-2020 ou 2008 du TUNINDEX.
- Les paramètres EGARCH du TUNINDEX n'ont pas été consultés.

---

## Q4. Retour à la moyenne après un choc (Ornstein–Uhlenbeck) et rebond partiel

### Takeaway
Le modèle d'Ornstein–Uhlenbeck donne une formule propre pour un rebond (demi-vie ln2/θ, estimable par régression AR(1)). La littérature empirique ne justifie cependant qu'un retour à la moyenne partiel et lent sur les prix (composante transitoire, demi-vie de plusieurs années selon Poterba–Summers), et cette preuve est contestée. Il est défendable de modéliser le crash comme une composante permanente plus une composante transitoire qui revient selon un OU. Il ne l'est pas de supposer un retour complet et automatique au niveau d'avant crash.

### Cited Findings
- **[FORMULE STANDARD]** OU : dX = θ(μ − X)dt + σ dW. Solution exacte : X_{t+Δ} = μ + (X_t − μ)e^{−θΔ} + σ√((1 − e^{−2θΔ})/(2θ))·Z. Demi-vie = ln2/θ. Estimation : régression AR(1) X_t = a + b X_{t−1} + e_t, puis θ̂ = −ln(b̂)/Δt, μ̂ = â/(1 − b̂) et σ̂ = σ_e·√(2θ̂/(1 − b̂²)). Équivalence exacte de la discrétisation, non relue dans une source ici.
- **[VÉRIFIÉ]** Poterba & Summers (1988, *Journal of Financial Economics* 22, 27–59), tests de ratio de variance sur les États-Unis 1871–1986 et 17 autres pays :
  - autocorrélation positive des rendements à court terme et négative à long terme ;
  - écart-type de la composante transitoire des prix compris entre 15 % et 25 % de la valeur selon la persistance supposée ;
  - cette composante explique plus de la moitié de la variance des rendements mensuels ;
  - les « fads » font dévier les prix de leur valeur fondamentale pendant plusieurs années — [MIT PDF](https://economics.mit.edu/sites/default/files/publications/1-s2.0-0304405X88900219-main.pdf) ; [NBER w2343](https://nber.org/papers/w2343).
- **[VÉRIFIÉ] Contradiction :** Kim, Nelson & Startz (NBER w2795, 1988) jugent la preuve de retour à la moyenne « substantially weaker ». Selon eux, elle tient surtout à la période 1926–1946, pas à l'après-1946 — [NBER w2795](https://www.nber.org/papers/w2795).
- **[VÉRIFIÉ]** Rebond COVID S&P 500 : −34 % entre le 19 février et le 23 mars 2020, puis +51,5 % depuis le creux. Retour au record le 18 août 2020 (3 389,78 contre 3 386,15) : un rebond complet en ≈ 6 mois — [NPR](https://www.npr.org/sections/coronavirus-live-updates/2020/08/18/903252878/the-big-comeback-s-p-500-closes-at-record-high-6-months-after-coronavirus-plunge) ; [Fortune](https://fortune.com/2020/08/18/sp-500-new-record-pandemic/).
- **[VÉRIFIÉ]** TUNINDEX 2020, rebond partiel : −15,11 % entre le 2 et le 17 mars, mais seulement −9,59 % sur l'ensemble du mois de mars (clôture à 6 483,38). L'indice a donc repris une partie de la baisse avant la fin du mois. Bilan 2020 : −3,33 % à 6 884,93 — [L'Economiste Maghrébin](https://leconomistemaghrebin.com/2020/04/16/bourse-tunis-fort-repli-959-mars-2020) ; [BVMT, bilan 2020 (cité via la recherche)](https://www.bvmt.com.tn/sites/default/files/actualites/review-stock-market-activity-during-year-2020.pdf).

### Inferences
- **[INFÉRÉ] Arithmétique du rebond :** après une baisse D, il faut une hausse de D/(1 − D) pour revenir au niveau initial. Pour D = 34 %, cela donne 0,34/0,66 = 51,5 %, exactement le rebond observé sur le S&P 500 en 2020. Cette asymétrie se montre facilement au jury.
- **[INFÉRÉ] TUNINDEX mars 2020 :** l'indice touche environ 0,8489 × P_0 le 17 mars et finit le mois à environ 0,9041 × P_0 (en supposant P_0 ≈ niveau de fin février, à vérifier). La remontée est d'environ +6,5 % depuis le creux, soit environ 37 % de la baisse effacée en deux semaines. C'est une approximation, car le 2 mars n'est pas exactement la fin février.
- **[INFÉRÉ] Modèle défendable pour le simulateur :** ln P_t = ln F_t + X_t.
  - F_t est la composante permanente (marche aléatoire) ;
  - X_t est un OU de moyenne 0 ;
  - un crash de taille D est réparti en une part permanente (1 − φ) appliquée à F et une part transitoire φ appliquée à X ;
  - X revient vers 0 avec une demi-vie ln2/θ.
  φ et θ s'estiment sur BVMT par AR(1) sur la déviation du log-prix à une moyenne mobile longue, ou par calibrage sur les épisodes de mars 2020 (rebond ≈ 37 % en 2 semaines) et de 2020 en entier (bilan −3,33 %, soit un rebond quasi complet sur l'année).
- **[INFÉRÉ]** Il est préférable de présenter φ comme un paramètre réglable par le meneur de jeu, avec des valeurs repères documentées (BVMT 2020 : rebond majoritaire en quelques mois ; S&P 2020 : rebond complet en 6 mois ; S&P 2008 : plusieurs années, chiffres non vérifiés ici).

### Gaps
- La littérature De Bondt & Thaler (1985) sur la surréaction n'a pas été consultée dans cette session (pas de chiffres vérifiés).
- Pas d'estimation publiée de la demi-vie OU des prix du TUNINDEX.
- Les dates de creux et de récupération du S&P 500 en 2008 (≈ −57 %, retour au record en 2013) n'ont pas été vérifiées dans une source pendant cette session.

---

## Q5. Coupe-circuits : TUNINDEX (−3 % / −5 %) et MWCB américain (7/13/20 %) ; effet aimant

### Takeaway
Les règles sont précises et peuvent être codées telles quelles. À la BVMT (article 3.7 des règles de négociation, selon une seule source de presse) : au-delà de −3 % du TUNINDEX, suspension d'une heure ; au-delà de −5 %, arrêt pour le reste de la séance, le dernier cours devenant le cours de clôture. Aux États-Unis : −7 % et −13 % du S&P 500 entraînent un arrêt de 15 minutes (si avant 15h25), −20 % la fermeture pour la journée ; le dispositif a été déclenché 4 fois en mars 2020. La littérature sur l'« effet aimant » est partagée.

### Cited Findings
- **[VÉRIFIÉ, source unique de presse]** BVMT : deux niveaux d'intervention selon l'article 3.7 des règles de négociation :
  - baisse de plus de 3 % : suspension d'une heure, pendant laquelle les ordres peuvent être annulés ;
  - pertes de plus de 5 % : suspension pour le reste de la séance, le dernier cours devenant le cours officiel de clôture.
  Événement du mardi 28 juillet 2026 (date déduite de la reprise « mercredi 29 juillet ») : séance suspendue jusqu'à la clôture ; le TUNINDEX avait déjà reculé de 1,90 % la séance précédente. L'article ne donne pas le pourcentage exact de baisse du jour — [Daba Finance, 29/07/2026](https://dabafinance.com/fr/nouvelles/tunis-stock-exchange-circuit-breaker-tunindex).
- **[VÉRIFIÉ]** MWCB américain, avec le S&P 500 comme indice de référence :
  - niveau 1 à −7 % et niveau 2 à −13 % par rapport à la clôture de la veille : arrêt de 15 minutes si le seuil est atteint avant 15h25 ;
  - niveau 3 à −20 % : arrêt pour le reste de la journée ;
  - déclenchements de niveau 1 les 9, 12, 16 et 18 mars 2020 ; auparavant, un seul déclenchement (27 octobre 1997, sous l'ancien régime) ;
  - le groupe de travail SRO juge que les arrêts ont calmé la volatilité « without causing harm » et que les seuils 7/13/20 % et la durée de 15 minutes sont appropriés — [SEC, rapport MWCB Working Group (exhibit)](https://www.sec.gov/file/exhibit-3-148) ; [SEC 34-92428](https://sec.gov/files/rules/sro/nyse/2021/34-92428.pdf).
- **[VÉRIFIÉ] Effet aimant, pour :** Subrahmanyam (1994) et Chen, Petukhov & Wang (2019, modèle) prédisent que la volatilité augmente à l'approche du seuil. Empiriquement, la volatilité monte quand la distance au seuil diminue. En Chine (2016), le second niveau (arrêt pour la journée) produit un effet aimant plus fort que le premier — [MIT Golub Center](https://mitsloan.mit.edu/centers-initiatives/mit-gcfp/are-circuit-breakers-doing-their-job) ; [RePEc IJFE 2023](https://econpapers.repec.org/RePEc:wly:ijfiec:v:28:y:2023:i:2:p:1450-1469).
- **[VÉRIFIÉ] Effet aimant, contre :** une étude européenne (2018) observe que l'agressivité, l'activité et la volatilité ralentissent à l'approche du seuil, et que les prix reviennent après des interruptions déclenchées à la baisse. Un papier de la WFE ne trouve pas d'effet aimant avant les arrêts de marché complets — [SSRN 3190316](https://papers.ssrn.com/abstract=3190316) ; [ESMA WP 2020-1](https://www.esma.europa.eu/sites/default/files/library/esmawp-2020-1_market_impacts_of_circuit_breakers.pdf).
- **[VÉRIFIÉ]** La Chine a suspendu son coupe-circuit en janvier 2016, quelques jours après son lancement, à la suite de déclenchements répétés — [Fortune 2016](https://fortune.com/2016/01/07/china-suspends-market-circuit-breaker-after-stock-rout/).

### Inferences
- **[INFÉRÉ] Implémentation :** à chaque tick intrajournalier simulé, calculer la baisse de l'indice par rapport à la clôture de la veille.
  - BVMT : au-delà de −3 %, état SUSPENDU pendant 60 minutes simulées (ordres annulables, aucune exécution) ; au-delà de −5 %, état FERMÉ jusqu'à la séance suivante, avec clôture = dernier cours.
  - US : niveaux −7 %/−13 % → 15 minutes (si avant 15h25), −20 % → fermeture.
  Comme l'effet aimant n'est pas établi, il est prudent de ne pas en programmer par défaut. On peut le proposer en option « hypothèse de recherche ».
- **[INFÉRÉ]** Un crash déclenché par le meneur de jeu au-delà de 5 % sur le TUNINDEX doit être tronqué à la séance, la baisse restante étant reportée sur les séances suivantes. C'est cohérent avec la règle et avec l'épisode de mars 2020 (−10,2 % en 3 séances).

### Gaps
- Le texte officiel de l'article 3.7 des règles de négociation de la BVMT n'a pas été consulté ; une seule source de presse. À confirmer sur bvmt.com.tn ou auprès du CMF.
- L'ampleur exacte de la baisse du TUNINDEX le 28/07/2026 n'est pas connue.
- L'article Lee, Ready & Seguin (1994) n'a pas été trouvé ni lu.

---

## Q6. Exemples réels de crashs chiffrés (COVID-2020, 2008, TUNINDEX)

### Takeaway
On dispose de repères chiffrés vérifiés pour COVID-2020 aux États-Unis (−34 % en 33 jours, VIX à 82,69, retour au record en ≈ 6 mois) et en Tunisie (−15,11 % du 2 au 17 mars 2020, −10,2 % en 3 séances, −9,59 % sur le mois, −3,33 % sur l'année). Ils servent de scénarios de référence « rejouables » pour justifier la taille du choc et la forme de la reprise.

### Cited Findings
- **[VÉRIFIÉ]** S&P 500 COVID : −34 % du sommet du 19 février 2020 au creux du 23 mars 2020. C'est le marché baissier le plus court de l'histoire (33 jours, contre une médiane de 302 jours pour 20 marchés baissiers depuis les années 1920). Nouveau record le 18 août 2020 à 3 389,78, avec +51,5 % depuis le creux — [Investing.com / Reuters](https://m.investing.com/news/stock-market-news/say-goodbye-to-the-shortest-bear-market-in-sp-500-history-2270085?ampMode=1) ; [NPR](https://www.npr.org/sections/coronavirus-live-updates/2020/08/18/903252878/the-big-comeback-s-p-500-closes-at-record-high-6-months-after-coronavirus-plunge).
- **[VÉRIFIÉ]** VIX : record de clôture 82,69 le 16 mars 2020 (+≈ 43 % dans la journée), au-dessus du pic de novembre 2008. Pour ce pic de 2008, CNBC donne 80,74 (21/11/2008) et Macroption 80,86 (20/11/2008) ; les sources divergent. Record intrajournalier de 89,53 le 24/10/2008 — [CNBC](https://www.cnbc.com/2020/03/16/wall-streets-fear-gauge-hits-highest-level-ever.html) ; [Macroption](https://macroption.com/vix-all-time-high) ; [Investing.com](https://investing.com/analysis/equities-rally-but-the-vix-remains-high-200519400).
- **[VÉRIFIÉ]** Avec un VIX au-dessus de 80, S&P DJI s'attend à des variations quotidiennes de l'ordre de 5 % sur le S&P 500 — [Indexology blog](https://www.indexologyblog.com/2020/03/19/with-vix-above-80-expect-5-daily-swings-in-the-sp-500/).
- **[VÉRIFIÉ]** TUNINDEX mars 2020 :
  - −10,2 % en trois séances (13, 16 et 17 mars) et −15,11 % du 2 au 17 mars ;
  - −9,59 % sur le mois, à 6 483,38 points ;
  - la BCT a abaissé son taux directeur à 6,75 %, ce qui a contribué à freiner la chute ;
  - −8,97 % sur le 1er trimestre 2020 ;
  - −3,33 % sur l'année 2020, à 6 884,93 points — [L'Economiste Maghrébin](https://leconomistemaghrebin.com/2020/04/16/bourse-tunis-fort-repli-959-mars-2020) ; [Webmanagercenter](https://www.webmanagercenter.com/2020/04/15/448313/la-bourse-de-tunis-a-lepreuve-du-covid-19/) ; [DG Trésor, brèves Tunisie 16–20 mars 2020](https://www.tresor.economie.gouv.fr/Articles/2020/03/20/breves-economiques-de-tunisie-et-de-libye-semaine-du-16-au-20-mars-2020).
- **[VÉRIFIÉ]** Une source de presse cite aussi un « −10,79 % à 2 804,18 points » qui semble concerner un autre indice (le Tunindex20, probablement). Il ne faut pas le confondre avec le TUNINDEX — [L'Economiste Maghrébin (résultats de recherche)](https://www.leconomistemaghrebin.com/?p=322125).
- **[VÉRIFIÉ]** TUNINDEX, juillet 2026 : séance du 28/07/2026 suspendue jusqu'à la clôture au titre du second niveau du coupe-circuit, après −1,90 % la veille — [Daba Finance](https://dabafinance.com/fr/nouvelles/tunis-stock-exchange-circuit-breaker-tunindex).

### Inferences
- **[INFÉRÉ] Échelle comparative :** le pire choc TUNINDEX de 2020 (−15 % en ≈ 11 séances) représente ≈ 8 écarts-types de sa volatilité de long terme cumulée sur la période (0,563 % × √11 ≈ 1,87 %, et 15,11/1,87 ≈ 8). Le S&P 500 (−34 % en 23 séances, volatilité de long terme ≈ 1,07 %/jour × √23 ≈ 5,1 %) représente ≈ 6,6 écarts-types. Les deux sont des événements de queue, ce qui justifie un composant de saut ou de régime en plus du GARCH gaussien.
- **[INFÉRÉ] Scénarios « presets » justifiés pour le meneur de jeu :**
  - « COVID-BVMT » : −15 % étalé sur 11 séances, avec −10 % sur les 3 dernières ; régime turbulent ; rebond partiel d'environ 1/3 en 2 semaines, puis retour vers −3 % à 9 mois.
  - « COVID-US » : −34 % en 23 séances ; VIX ou volatilité implicite jusqu'à ≈ 80 ; 4 déclenchements de niveau 1 ; retour au record ≈ 100 séances après le creux (≈ 6 mois après le sommet).
  - « Coupe-circuit BVMT 2026 » : chute supérieure à 5 % dans la séance, entraînant la fermeture.
- **[INFÉRÉ]** Le nombre de séances entre le creux du 23/03/2020 et le 18/08/2020 est d'environ 103 séances de bourse. À recompter sur les données avant de l'afficher.

### Gaps
- Le PDF du bilan 2020 de la BVMT n'a pas pu être lu (délai d'attente dépassé). Les chiffres BVMT 2020 proviennent de la presse, qui cite ce bilan.
- Les chiffres S&P 500 2008 (sommet du 9/10/2007, creux du 9/3/2009, ≈ −57 %, récupération en mars 2013) n'ont pas été vérifiés dans cette session.
- Pas de données vérifiées sur la volatilité réalisée du TUNINDEX pendant mars 2020, ni sur l'ampleur exacte de la séance du 28/07/2026.
- Les autres drawdowns du TUNINDEX entre 2018 et 2026 n'ont pas été recherchés ; ils peuvent être extraits directement de la base pif.market (données BVMT du projet).
