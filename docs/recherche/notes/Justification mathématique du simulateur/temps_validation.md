# Mathématiques du temps (accélération, pause, retour arrière) et validation du simulateur face aux données réelles (BVMT 2018–2026)

Convention de marquage utilisée dans ces notes :
- **[V]** = vérifié dans une source consultée pendant cette recherche (lien fourni).
- **[S]** = formule statistique standard de manuel, écrite de mémoire, non relue dans une source consultée ici (à recouper avant la soutenance).
- **[I]** = inférence / calcul de l'auteur des notes à partir des éléments [V] ou [S].

---

## Question 1 — Mise à l'échelle temporelle des rendements et de la volatilité (σ√Δt, ses limites, correspondance temps simulé / temps réel)

### Takeaway
La règle σ_Δt = σ_annuel·√Δt n'est exacte que si les rendements sont i.i.d. ; sur la BVMT elle est doublement fausse : les rendements quotidiens du TUNINDEX ont une autocorrélation positive (~0,2, marché peu liquide) et une volatilité conditionnelle GARCH (α+β ≈ 0,82). Le simulateur doit donc agréger le temps via le ratio de variance (Lo–MacKinlay) et la récurrence GARCH, et non via √Δt ; l'accélération du meneur de jeu doit changer la **vitesse d'horloge** (secondes réelles par séance), jamais la **distribution** des rendements par séance.

### Cited Findings
- [V] Diebold, Hickman, Inoue et Schuermann (Wharton FIC WP 97-34) montrent que convertir une volatilité à 1 jour en volatilité à h jours en multipliant par √h est inapproprié et surestime la variabilité de la volatilité longue ; sous GARCH(1,1), la bonne conversion est la formule d'agrégation temporelle de Drost–Nijman, qui « ne ressemble pas du tout » à la règle √h ; le √h amplifie les fluctuations de volatilité alors que l'agrégation correcte les fait s'estomper avec l'horizon — [Diebold et al., IDEAS/RePEc](https://ideas.repec.org/p/wop/pennin/97-34.html) ; [UPenn](https://economics.sas.upenn.edu/node/10078) ; résumé dans [Christoffersen, Diebold & Schuermann, FRBNY Economic Policy Review, oct. 1998](https://www.newyorkfed.org/research/epr/98v04n3/9810chri.pdf).
- [V] Test du ratio de variance de Lo–MacKinlay : la statistique robuste à l'hétéroscédasticité s'écrit z*(q) = √n·(VR(q) − 1)/√θ̂(q) → N(0,1) sous H0 ; l'hypothèse nulle autorise une hétéroscédasticité générale (ARCH, changements déterministes de variance) ; la version i.i.d. (homoscédastique) n'est pas valide sous hétéroscédasticité — [Zivot, slides return predictability (U. Washington)](https://faculty.washington.edu/ezivot/econ589/returnpredictabilitySlides.pdf) ; [Lo & MacKinlay 1989, taille et puissance du test VR, MIT](https://web.mit.edu/~alo/www/Papers/lo-mackinlay-89.html) ; [NBER t0066](https://www.nber.org/papers/t0066).
- [V] Sous RW1 (i.i.d.), Zivot donne √(Tq)·(VR(q) − 1) ~ N(0, 2(q − 1)) (version non chevauchante) — [Zivot, slides](https://faculty.washington.edu/ezivot/econ589/returnpredictabilitySlides.pdf).
- [S] Définitions (Lo & MacKinlay 1988, *Review of Financial Studies*) :
  - VR(q) = Var(r_t + … + r_{t−q+1}) / (q·Var(r_t)) = 1 + 2·Σ_{j=1}^{q−1} (1 − j/q)·ρ_j.
  - Version chevauchante homoscédastique : √(nq)·(VR(q) − 1) → N(0, 2(2q − 1)(q − 1)/(3q)).
  - Version robuste : θ̂(q) = Σ_{j=1}^{q−1} [2(q − j)/q]²·δ̂_j, avec δ̂_j = n·Σ_t (x_t − μ̂)²(x_{t−j} − μ̂)² / [Σ_t (x_t − μ̂)²]².
  - (Formules à recouper dans l'article de 1988 ou la documentation du package R `vrtest` ; la page d'aide EViews sur le test VR a renvoyé une erreur 403 pendant la recherche.)
- [V] TUNINDEX, données quotidiennes du 03/01/2011 au 19/11/2019 (2201 obs.) : écart-type quotidien des rendements = 0,005157 ; dans le modèle de moyenne, les coefficients AR sont positifs pour tous les modèles et valent environ 0,2 (note 18 de l'article) ; persistance GARCH(1,1) α+β = 0,817651 (GARCH-M : 0,817116 ; TGARCH : 0,761878) ; l'auteur conclut que les chocs de volatilité ne sont « pas persistants » — [Neifar 2020, MPRA 99140](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf). Attention : document de travail MPRA, non évalué par des pairs.
- [V] Pour la saisonnalité intrajournalière, la littérature de microstructure retient une courbe de volume en U (forte activité à l'ouverture et à la clôture), ajustée par une quadratique dans Vyetrenko et al. ; la configuration ABIDES rmsc01 reproduit le profil inverse (activité plus faible à l'ouverture et à la clôture), donc un échec — [Vyetrenko et al., « Get Real », arXiv 1912.04941](https://ar5iv.labs.arxiv.org/html/1912.04941). (Mesuré sur le NASDAQ, pas sur la BVMT.)
- [V] Les faits stylisés dépendent de l'horloge : Revisiting Cont (2023) les teste en « temps calendaire » (1 min) et en « temps événementiel » (nombre de transactions) ; la corrélation volume/volatilité n'est vérifiée qu'en temps calendaire, et la normalité par agrégation apparaît plus nettement en temps événementiel — [Revisiting Cont's Stylized Facts, arXiv 2311.07738](https://arxiv.org/html/2311.07738v2).

### Inferences
- [I] **Annualisation TUNINDEX** (convention 252 séances) : σ_annuel ≈ 0,005157 × √252 ≈ 0,005157 × 15,87 ≈ **8,2 %** par an (à recalculer sur 2018–2026 depuis `pif.market`).
- [I] **Pourquoi √Δt échoue sur la BVMT (chiffré)** : avec un AR(1) de coefficient φ ≈ 0,2, le ratio de variance exact vaut
  VR(q) = (1 + φ)/(1 − φ) − 2φ(1 − φ^q) / [q(1 − φ)²].
  Pour q = 5 (une semaine) : VR(5) ≈ 1,375 ; pour q → ∞ : VR → (1 + φ)/(1 − φ) = 1,5. La règle √q **sous-estime donc la volatilité hebdomadaire d'environ √1,375 − 1 ≈ 17 %**, et celle de long terme d'environ √1,5 − 1 ≈ 22 %. C'est un argument quantitatif très présentable devant un jury : « notre générateur ne suppose pas l'indépendance, parce que la BVMT ne l'est pas ».
- [I] **Volatilité conditionnelle et retour au calme après un crash** [S pour la formule] : prévision GARCH(1,1) à h pas : E[σ²_{t+h}] = σ̄² + (α + β)^{h−1}·(σ²_{t+1} − σ̄²), avec σ̄² = ω/(1 − α − β). Avec α+β = 0,8177, la **demi-vie d'un choc de volatilité** vaut ln(0,5)/ln(0,8177) ≈ **3,4 séances**. Cela fournit une justification mathématique non arbitraire de la courbe « après crash » : l'excès de variance injecté par le meneur de jeu doit décroître géométriquement selon (α+β)^h, calibré sur la BVMT.
- [I] **Correspondance temps simulé / temps réel** : définir une horloge affine par morceaux t_sim = t_sim,0 + k·(t_réel − t_réel,0), où k = (durée d'une séance simulée)/(N minutes réelles). Pause ⇒ k = 0 ; accélération ⇒ k plus grand. Le point clé à défendre : **k ne change que la vitesse de lecture, pas la loi des rendements par séance** (les rendements sont indexés par le numéro de séance, pas par les secondes réelles). Ainsi accélérer ×10 ne multiplie pas la volatilité.
- [I] **Granularité intrajournalière à partir de barres quotidiennes** [S pour le pont brownien] : pour animer une séance (ouverture → clôture) à partir de données quotidiennes, un pont brownien en log-prix entre ln O et ln C, de moyenne ln O + (t/T)(ln C − ln O) et de variance σ²·t(T − t)/T, contraint à rester dans [Bas, Haut] (rejet/rééchantillonnage), puis modulé par un profil en U de l'activité, donne un chemin intrajournalier cohérent avec la barre réelle. La variance intrajournalière totale est calée sur la variance quotidienne.
- [I] **Jours de bourse vs jours calendaires** : le simulateur doit avancer en **séances de bourse** (le week-end et les jours fériés n'existent pas dans l'horloge simulée), en cohérence avec la convention des 252 jours ; les gaps du week-end sont absorbés dans le rendement de clôture à ouverture.

### Gaps
- Je n'ai pas vérifié dans une source primaire les horaires exacts de la séance de cotation en continu de la BVMT ni le nombre exact de séances par an (environ 250 ?) — à prendre sur le site de la BVMT.
- Je n'ai pas trouvé d'étude appliquant le test VR de Lo–MacKinlay au TUNINDEX ; le calcul de VR ci-dessus est une inférence fondée sur le coefficient AR ≈ 0,2 de Neifar. À faire soi-même sur 2018–2026 (c'est simple et ça impressionne en soutenance).
- Formule exacte de Drost–Nijman non extraite (référence citée seulement via Diebold et al.).
- Aucune donnée intrajournalière BVMT trouvée pour estimer un profil en U tunisien ; le profil en U est documenté pour les marchés américains.

---

## Question 2 — Reproductibilité et retour arrière (« rewind ») : générateurs à graine, event sourcing, instantanés, équité

### Takeaway
La justification standard est : (1) une seule graine maîtresse dérivant une graine indépendante par agent/instrument (choix d'ABIDES), (2) idéalement un générateur « à compteur » (Philox, Random123) ou découpable (SplitMix, `java.util.SplittableRandom`) pour qu'un tirage dépende de (graine, instrument, séance) et non de l'historique, et (3) un journal d'événements (event sourcing) avec instantanés pour reconstruire l'état exact (portefeuilles, ordres) à n'importe quelle date ; « revenir en arrière » = restaurer un instantané + rejouer les événements de façon déterministe, ce qui ouvre une branche de ligne temporelle.

### Cited Findings
- [V] ABIDES : le noyau accepte une seule graine PRNG à l'initialisation ; le système étant mono-thread, la simulation entière est garantie identique avec la même graine et la même configuration — [Byrd, Hybinette & Balch, ABIDES, arXiv 1904.12066](https://arxiv.org/pdf/1904.12066).
- [V] ABIDES : le PRNG principal sert seulement à créer une graine pour le PRNG propre à chaque agent, de sorte que modifier un agent (A/B test) ne change pas la séquence aléatoire reçue par les autres agents — [ABIDES, arXiv 1904.12066](https://arxiv.org/pdf/1904.12066).
- [V] ABIDES : le noyau maintient le temps de simulation courant, une « heure courante » distincte par agent et un journal d'événements centralisé et synchronisé ; il empêche le traitement d'événements dans le désordre — [ABIDES, arXiv 1904.12066](https://arxiv.org/pdf/1904.12066) ; [version NSF PAR / SIGSIM-PADS '20](https://par.nsf.gov/biblio/10185795).
- [V] Salmon, Moraes, Dror & Shaw (D. E. Shaw Research), « Parallel Random Numbers: As Easy as 1, 2, 3 » (SC11, Best Paper) : générateurs à compteur (CBRNG) ARS, Threefry et Philox, qui passent TestU01 BigCrush et fournissent au moins 2^64 flux parallèles indépendants ; non destinés à la cryptographie — [article SC11 (PDF)](https://users.cs.utah.edu/~hari/teaching/bigdata/random123sc11.pdf) ; [Random123 doc](https://www.thesalmons.org/john/random123/releases/1.00/docs/index.html) ; [Wikipédia CBRNG](https://en.wikipedia.org/wiki/Counter-based_random_number_generator).
- [V] Steele, Lea & Flood, « Fast Splittable Pseudorandom Number Generators », OOPSLA 2014, p. 453–472, DOI 10.1145/2660193.2660195 : SplitMix, 9 opérations arithmétiques/logiques 64 bits par sortie de 64 bits, intégré au JDK 8 sous le nom `java.util.SplittableRandom` ; non adapté à un usage cryptographique — [Hackage splitmix](https://hackage.haskell.org/package/splitmix) ; [SPLASH 2014](https://2014.splashcon.org/details/oopsla2014/48/Fast-Splittable-Pseudorandom-Number-Generators).
- [V] Fowler, Event Sourcing : « Capture all changes to an application state as a sequence of events » ; on peut jeter l'état et le reconstruire en rejouant les événements ; requête temporelle : déterminer l'état à n'importe quel instant ; plusieurs lignes temporelles possibles (comme des branches en gestion de versions) ; instantanés (snapshots) pour ne rejouer que les événements récents ; l'inversion est plus facile si les événements sont des différences (« +10 $ ») que des affectations ; les systèmes externes doivent être derrière des passerelles désactivées pendant le rejeu, et les réponses des requêtes externes (ex. un prix consulté) doivent être enregistrées et réutilisées au rejeu — [Martin Fowler, Event Sourcing](https://martinfowler.com/eaaDev/EventSourcing.html).

### Inferences
- [I] **Formule de tirage sans état (recommandée)** : u = Philox_k(graine, id_instrument, n°_séance, n°_tick) ⇒ le choc aléatoire de la séance d tient en O(1) et ne dépend pas de l'ordre d'exécution ; revenir à la séance d puis réavancer redonne exactement les mêmes chocs de base. Avec SplittableRandom (Java), équivalent pratique : `new SplittableRandom(hash(graine, instrument, séance))` à chaque séance (à vérifier : la qualité statistique de graines dérivées par hachage — SplitMix applique déjà un mélange 64 bits à la graine).
- [I] **Prix simulé = trajectoire de base déterministe + perturbation endogène** : P_t = P_t^{base}(graine) × exp(impact cumulé des ordres des joueurs + chocs du meneur de jeu). Comme la base est rejouable, le rewind n'a besoin d'enregistrer que les événements non déterministes : ordres des joueurs, actions du meneur de jeu (crash, choc de volatilité), changements de vitesse. C'est exactement la séparation « événements journalisés / état dérivé » de Fowler.
- [I] **Deux implémentations du rewind** : (a) restaurer l'instantané le plus proche avant la date cible + rejouer le journal jusqu'à la cible (coût O(événements depuis l'instantané)) ; (b) événements inversibles stockés en différences (Fowler). Recommandation : (a), plus simple à prouver correct ; test d'acceptation : hash(état après restauration + rejeu) == hash(état enregistré à l'aller).
- [I] **Équité / lignes temporelles** : si le meneur de jeu recule de la séance 120 à la séance 100, les ordres passés entre 100 et 120 ont été exécutés à des prix que les joueurs connaissent désormais (biais d'anticipation). Options défendables : (1) créer une **branche** (nouvel identifiant de ligne temporelle), l'ancienne branche étant archivée en lecture seule et ses ordres annulés dans la nouvelle ; (2) dans la nouvelle branche, changer la graine des chocs futurs (ou du bruit idiosyncratique) pour que l'avenir « rejoué » ne soit pas identique à celui déjà vu, sauf en mode démo/pédagogique où la répétabilité est voulue. Sur des données BVMT rejouées, le futur est connu par construction : il faut l'assumer comme mode « rejeu historique » et le distinguer du mode « génératif ».
- [I] Le mono-thread d'ABIDES est la condition de son déterminisme ; dans un serveur web multi-utilisateurs, il faut sérialiser les événements d'une même partie (file d'événements ordonnée par horodatage simulé puis par numéro de séquence) pour retrouver cette garantie.

### Gaps
- Pas de source consultée décrivant précisément comment ABIDES ou d'autres simulateurs gèrent un retour arrière en cours de partie (ABIDES rejoue une simulation entière par graine ; il n'offre pas, d'après ce que j'ai lu, de rewind interactif).
- La littérature sur le « time warp » (Jefferson 1985, simulation distribuée optimiste avec rollback) serait la référence académique naturelle pour le rollback ; non consultée ici.
- Pas de source sur l'équité des lignes temporelles dans les jeux de bourse pédagogiques ; les options ci-dessus sont des inférences.

---

## Question 3 — Validation par les faits stylisés (Cont 2001) : statistiques, tests, seuils, chiffres TUNINDEX publiés

### Takeaway
Le protocole de référence consiste à calculer la même batterie de statistiques (kurtosis/Jarque–Bera, indice de queue de Hill, ACF des rendements et de |r|, ARCH-LM, effet de levier, normalité par agrégation) sur les données réelles et sur N trajectoires simulées, puis à les comparer dans un tableau ; mais pour la BVMT, la cible n'est **pas** les faits « américains » : le TUNINDEX présente une autocorrélation linéaire positive (~0,2), un kurtosis très élevé (≈ 15,4), une asymétrie négative et un effet de levier faible voire inversé, et c'est ce profil que le simulateur doit reproduire.

### Cited Findings
**Faits de Cont (2001)**
- [V] Référence : Cont, « Empirical properties of asset returns: stylized facts and statistical issues », *Quantitative Finance* 1(2), 223–236 — [RePEc](https://ideas.repec.org/a/taf/quantf/v1y2001i2p223-236.html).
- [V] Queues épaisses : indice de queue fini, supérieur à 2 et inférieur à 5 pour la plupart des jeux de données (citation de Cont par des sources secondaires) ; « loi cubique inverse » α ≈ 3 souvent citée — [Revisiting Cont, arXiv 2311.07738](https://arxiv.org/html/2311.07738v2) ; [arXiv 1604.08824](https://arxiv.org/pdf/1604.08824). Les sources secondaires diffèrent légèrement sur la plage (2–5 vs 3–6).
- [V] Décroissance lente de l'autocorrélation de |r| : approximativement en loi de puissance d'exposant β ∈ [0,2 ; 0,4] — [Revisiting Cont](https://arxiv.org/html/2311.07738v2) ; [Get Real](https://ar5iv.labs.arxiv.org/html/1912.04941).
- [V] Liste et mesures utilisées par Revisiting Cont (Dow 30, intrajournalier, 18/10/2018–19/03/2019) : absence d'autocorrélation linéaire (ACF au retard τ comparée à un bruit blanc simulé ; les rendements 1 min deviennent non corrélés après ~8 min) ; queues épaisses (kurtosis en excès ≈ 10 à > 10³ à 1 min) ; normalité par agrégation (le kurtosis baisse avec l'échelle) ; intermittence (facteur de Fano des comptages de rendements extrêmes au-delà du 99e percentile, ≈ 1 pour Poisson, observé 2,6–4,7) ; agrégats de volatilité (ACF de |r| > 0,1 et au-dessus du bruit blanc pendant > 100 retards) ; queues lourdes conditionnelles (kurtosis réduit mais positif après normalisation par la volatilité) ; corrélation volume/volatilité ; asymétrie gains/pertes ; effet de levier L(τ) = corr(r(t), |r(t+τ)|), attendu L(1) < 0 et L(τ) < L(−τ) ; asymétrie des échelles de temps D(τ) = A(τ) − A(−τ) — [Revisiting Cont](https://arxiv.org/html/2311.07738v2).
- [V] Résultat : 8 faits sur 11 confirmés ; **non confirmés** sur actions individuelles intrajournalières : asymétrie gains/pertes, effet de levier, asymétrie des échelles de temps — [Revisiting Cont](https://arxiv.org/html/2311.07738v2).

**Chiffres TUNINDEX publiés**
- [V] Neifar (2020), TUNINDEX quotidien 03/01/2011–19/11/2019, 2201 obs. : moyenne 0,000138 ; médiane 8,54e-05 ; max 0,041086 ; min −0,041439 ; écart-type 0,005157 ; **asymétrie −0,631433** ; **kurtosis 15,44691** ; **Jarque–Bera 14 354,22 (p = 0,0000)** — [Neifar, MPRA 99140](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf).
- [V] Neifar (2020) : test ARCH-LM d'Engle (1982), statistique T·R² = **537,40 (q = 1), 567,54 (q = 2), 591,84 (q = 3)**, p = 0,0000 ⇒ effets ARCH présents ; agrégats de volatilité visibles graphiquement — [Neifar, MPRA 99140](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf).
- [V] Neifar (2020) : coefficient d'asymétrie γ = −0,028 (EGARCH, non significatif), 0,115 (TGARCH, significatif), 0,104 (APGARCH, significatif) ; l'auteur interprète le signe positif comme « les bonnes nouvelles augmentent la volatilité future davantage que les mauvaises », i.e. l'effet de levier classique n'est pas confirmé ; la loi de Student est préférée à la gaussienne (vraisemblance) — [Neifar, MPRA 99140](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf). Remarque : l'interprétation du signe dépend de la paramétrisation TGARCH utilisée par EViews ; à vérifier avant de la citer.
- [V] Un fichier du forum EViews (non évalué par des pairs, auteur et période non confirmés) rapporte sur une série étiquetée TUNINDEX : JB = 4129,7, kurtosis ≈ 9,07, 2672 obs. — [forum EViews](https://forums.eviews.com/download/file.php?id=3699). À traiter comme indicatif seulement.
- [V] NYU V-Lab publie des ajustements GARCH, GJR-GARCH, Spline-GARCH et GAS-GARCH-t du TUNINDEX mis à jour (prévisions datées de février 2026) — [V-Lab GJR-GARCH TUNINDEX](https://vlab.stern.nyu.edu/volatility/VOL.TUSISE%3AIND-R.GJR-GARCH) ; [V-Lab GARCH](https://vlab.stern.nyu.edu/volatility/VOL.TUSISE%3AIND-R.GARCH). Paramètres non extraits ici.
- [V] Efficience faible : Theiri & Ati (2020), tests ADF, Box-Pierce et ARCH sur 52 sociétés (2014–2018) : efficience faible vérifiée pour seulement 10 sociétés — [IJFR 11(5), RePEc](https://ideas.repec.org/a/jfr/ijfr11/v11y2020i5p137-149.html). En revanche, Neifar (2020, données mensuelles du TUNINDEX 2010–2019, BDS + racine unitaire) conclut à l'efficience faible de la Tunisie — [MPRA 103232](https://mpra.ub.uni-muenchen.de/103232/). **Contradiction apparente** expliquée par la fréquence (quotidien/titres vs mensuel/indice). Aloui & Ben Hamida (2011) étudient la mémoire longue (exposant de Hurst sur résidus AR-GARCH) — [Economics Bulletin](https://accessecon.com/Pubs/EB/2011/Volume31/EB-11-V31-I1-P80.pdf).

**Tests et seuils**
- [V] Hill : avec X(1) ≥ … ≥ X(n) les |r| triés, γ̂(k) = (1/k)·Σ_{i=1}^{k} ln(X(i)/X(k+1)), α̂ = 1/γ̂ ; consistant si k → ∞ et k/n → 0 ; arbitrage biais/variance sur k ; choix de k via le Hill plot (zone de stabilité), la minimisation de l'EQM asymptotique, ou l'estimateur séquentiel de Drees–Kaufmann — [arXiv physics/0607014 (marchés indiens)](https://arxiv.org/pdf/physics/0607014) ; [Resnick & Stărică, « How to make a Hill plot », Annals of Statistics 28(1)](https://projecteuclid.org/journals/annals-of-statistics/volume-28/issue-1/How-to-make-a-Hill-plot/10.1214/aos/1016120372.pdf).
- [V] ARCH-LM (Engle 1982) : régression des résidus au carré sur q retards, statistique T·R², H0 : α1 = … = αq = 0 — [Neifar, MPRA 99140](https://mpra.ub.uni-muenchen.de/99140/1/MPRA_paper_99140.pdf). [S] T·R² ~ χ²(q) sous H0.
- [S] Jarque–Bera : JB = (n/6)·[S² + (K − 3)²/4] ~ χ²(2) ; valeur critique 5,99 à 5 %.
- [S] Ljung–Box : Q(m) = n(n + 2)·Σ_{k=1}^{m} ρ̂_k²/(n − k) ~ χ²(m) ; à appliquer à r (autocorrélation linéaire) et à r² ou |r| (agrégats de volatilité). Bandes de Bartlett pour l'ACF : ±1,96/√n.
- [S] Kolmogorov–Smirnov à deux échantillons : D = sup_x |F_réel(x) − F_sim(x)| ; rejet à 5 % si D > 1,358·√((n + m)/(nm)).

**Comment les papiers ABM/LOB rapportent la validation**
- [V] Vyetrenko et al. (J.P. Morgan AI Research), « Get Real » : métriques en deux familles (distribution des rendements ; volumes et flux d'ordres) ; comparaison par histogrammes réel vs simulé : distributions des rendements log à 1 min et 10 min (queues épaisses et normalité par agrégation), distribution de l'autocorrélation au retard 1 calculée sur des fenêtres de 30 min, ACF moyenne des rendements au carré en fonction du retard, distribution des corrélations volume/volatilité, nombre d'ordres par fenêtre de 5 min ajusté par une loi gamma, profil intrajournalier du volume (ajustement quadratique), temps inter-arrivées ajustés par une loi de Weibull ; données réelles : 50 actions US en 2011 et JPM sur le NASDAQ en juin 2019 — [Get Real, arXiv 1912.04941](https://ar5iv.labs.arxiv.org/html/1912.04941).
- [V] Get Real, résultats : la configuration ABIDES diversifiée rmsc01 (1 teneur de marché, 50 agents à intelligence nulle, 25 agents HBL, 24 agents momentum) est plus réaliste que 100 agents à intelligence nulle, surtout pour la distribution des rendements ; aucune ne reproduit le pic d'autocorrélation nulle, la distribution des corrélations volume/volatilité ni le profil intrajournalier ; les auteurs suggèrent que les comportements corrélés (grégarisme) nécessitent des agents adaptatifs — [Get Real](https://ar5iv.labs.arxiv.org/html/1912.04941). Ces métriques sont implémentées dans ABIDES — [arXiv 2006.05574](https://arxiv.org/pdf/2006.05574).
- [V] Les faits stylisés servent aussi de critère pour choisir l'époque d'entraînement et comparer des générateurs (CGAN de LOB) — [arXiv 2306.12806](https://arxiv.org/pdf/2306.12806).

### Inferences
- [I] **Message clé pour le jury** : « réaliste » ne veut pas dire « conforme aux faits stylisés des grands marchés ». Pour la BVMT, il faut reproduire : (1) ρ₁ > 0 significatif (marché étroit / trading peu fréquent) au lieu de ρ ≈ 0 ; (2) kurtosis ≫ 3 (≈ 15 sur 2011–2019) ; (3) asymétrie négative (≈ −0,63) ; (4) effets ARCH forts mais persistance modérée (α+β ≈ 0,82, demi-vie ≈ 3,4 séances), plus faible que les ≈ 0,98–0,99 habituels sur les grands indices (ce dernier ordre de grandeur est une connaissance générale, non vérifiée ici) ; (5) effet de levier faible ou absent. Un générateur purement gaussien i.i.d. échouerait sur (1)–(4) ; un GARCH-t avec composante AR(1) calibré sur 2018–2026 les capture par construction.
- [I] Un kurtosis de 15 sur un indice est cohérent avec la présence de seuils de variation journalière (réservation des cotations) et de journées extrêmes rares ; à vérifier sur les données : les max/min ≈ ±4,1 % de Neifar suggèrent un plafonnement de l'indice (hypothèse, non vérifiée).
- [I] Le test KS suppose des observations i.i.d. ; avec des agrégats de volatilité, ses p-valeurs sont trop optimistes. Remèdes : appliquer KS aux résidus standardisés r_t/σ̂_t, ou utiliser un bootstrap par blocs ; le dire explicitement montre la maîtrise du sujet.
- [I] Le test de Hill sur ~2000 rendements quotidiens est instable ; présenter un Hill plot avec k entre ~2 % et ~10 % de n et un intervalle (asymptotiquement α̂·(1 ± 1,96/√k) [S]).

### Gaps
- Aucune statistique publiée trouvée pour la période 2018–2026 précisément (Neifar couvre 2011–2019) ; il faut la calculer sur la base `pif.market` (c'est l'étape « données réelles » du tableau de validation).
- Pas d'estimation publiée de l'indice de queue de Hill ni de l'exposant β de décroissance de l'ACF de |r| pour le TUNINDEX.
- Pas de Ljung–Box sur r et r² du TUNINDEX extrait (Neifar rapporte ARCH-LM mais je n'ai pas trouvé de Q-stats dans l'extrait lu).
- Chakraborti et al. (2011) et les revues de LeBaron n'ont pas été consultés ; les tableaux comparatifs réel/simulé typiques des modèles agents (p. ex. Franke & Westerhoff) restent à documenter.
- Le texte de l'article Neifar extrait du PDF est partiellement dégradé (symboles grecs perdus) ; le coefficient AR « ≈ 0,2 » provient d'une note de bas de page lisible mais dont le symbole d'inégalité est perdu.

---

## Question 4 — Présenter la validation du simulateur en soutenance (backtest du générateur, QQ-plots, KS, séparation calibration/validation)

### Takeaway
La démonstration la plus convaincante est un protocole en trois volets : (1) **calibrer** le générateur sur 2018–2023 et le **valider hors échantillon** sur 2024–2026, (2) présenter un **tableau des faits stylisés** « réel BVMT vs simulé (moyenne et IC à 95 % sur N graines) » avec verdict par ligne, accompagné de QQ-plots et d'ACF de r et |r|, et (3) des **tests de la machinerie temporelle** (même graine ⇒ trajectoire identique au bit près ; rewind + rejeu ⇒ même hash d'état ; vitesse ×k ⇒ distribution des rendements par séance inchangée).

### Cited Findings
- [V] Get Real formalise l'idée d'énumérer des faits stylisés mesurables, de les calculer sur données réelles et simulées, puis de comparer, en motivant par le risque que des stratégies validées en simulation ne se transfèrent pas au marché réel — [Get Real](https://ar5iv.labs.arxiv.org/html/1912.04941) ; [NSF PAR](https://par.nsf.gov/biblio/10311499).
- [V] Revisiting Cont compare chaque statistique réelle à une référence « bruit blanc simulé », ce qui donne une bande de non-significativité visuelle sur les graphiques d'ACF — [Revisiting Cont](https://arxiv.org/html/2311.07738v2).
- [V] ABIDES garantit qu'une même graine et une même configuration donnent une simulation identique, ce qui permet de présenter des expériences A/B reproductibles — [ABIDES](https://arxiv.org/pdf/1904.12066).
- [V] Lo & MacKinlay (1989) ont étudié par Monte Carlo la taille et la puissance du test VR en échantillon fini, exemple de validation d'un test statistique par simulation — [MIT](https://web.mit.edu/~alo/www/Papers/lo-mackinlay-89.html).

### Inferences
- [I] **Tableau de validation proposé** (une ligne par fait, colonnes : statistique | BVMT réel 2024–2026 | simulé, moyenne [IC 95 %] sur 100 graines | seuil/test | verdict) :
  | Fait | Statistique | Seuil / test |
  |---|---|---|
  | Queues épaisses | kurtosis, JB, Hill α̂ | JB > 5,99 ; α̂ ∈ [2 ; 5] |
  | Autocorrélation linéaire | ρ̂₁…ρ̂₁₀, Ljung–Box Q(10) sur r | réel : ρ̂₁ ≈ +0,2 attendu ; même signe et ordre de grandeur |
  | Agrégats de volatilité | ACF de |r|, Q(10) sur r², ARCH-LM(q) | p < 0,05 sur réel et simulé |
  | Persistance | α+β GARCH(1,1), demi-vie | simulé dans l'IC du réel |
  | Normalité par agrégation | kurtosis à 1, 5, 20 séances | décroissant avec l'échelle |
  | Mise à l'échelle | VR(2), VR(5), VR(20), z*(q) | VR simulé dans l'IC du réel |
  | Asymétrie / levier | asymétrie, L(τ) = corr(r_t, |r_{t+τ}|) | même signe que le réel |
  | Distribution | KS sur résidus standardisés, QQ-plot vs Student-t | D < valeur critique |
- [I] **Graphiques** : QQ-plot des rendements réels et simulés contre la loi normale (la courbure en S montre les queues épaisses) ; ACF de r et |r| avec bandes ±1,96/√n ; Hill plot ; courbe de volatilité après un crash simulé superposée à la décroissance théorique (α+β)^h.
- [I] **Tests de la machinerie temporelle** (à montrer en direct ou en tests automatisés) : (a) déterminisme : deux exécutions avec la même graine ⇒ même empreinte SHA-256 de la série de prix ; (b) rewind : état(séance 100) enregistré à l'aller == état après saut à 120 puis retour à 100 ; (c) invariance à la vitesse : rendements par séance identiques à ×1 et ×10 ; (d) mode rejeu historique : les prix rejoués sans ordres de joueurs coïncident exactement avec les clôtures BVMT (erreur = 0).
- [I] **Séparation calibration/validation** : estimer les paramètres (μ, φ, ω, α, β, ν de Student) sur 2018–2023 uniquement ; mesurer les écarts sur 2024–2026. Mentionner le risque de rupture structurelle (p. ex. période COVID 2020) et éventuellement un test de stabilité des paramètres.

### Gaps
- Pas de source consultée donnant un « gabarit » officiel de présentation de validation de simulateur en soutenance ; la structure proposée est une synthèse des pratiques de Get Real et Revisiting Cont.
- Le seuil d'acceptation « simulé dans l'IC du réel » est un choix méthodologique, pas une norme publiée ; à présenter comme tel.
- La partie « perturbation par les ordres des joueurs » (modèle d'impact de marché, p. ex. M ≈ α·P^β mentionné dans Get Real) relève d'une autre question de recherche et n'est pas couverte ici.
