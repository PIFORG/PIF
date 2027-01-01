# Justification formelle du carnet d'ordres, du fixing, des robots de liquidité et des ordres conditionnels (stop-loss / take-profit)

Convention : **[V]** = vérifié dans le texte source (PDF extrait ou page lue) ; **[S]** = vu seulement dans un extrait de moteur de recherche ou une source secondaire ; **[I]** = inférence ou reconstruction de notre part (à présenter comme telle au jury).

Sources primaires lues en texte intégral : Gould et al. (2013) arXiv:1012.0349v4 ; Euronext Trading Manual (28 novembre 2022) ; Farmer, Patelli & Zovko (2005) arXiv:cond-mat/0309233v2 ; Avellaneda & Stoikov (2008), PDF NYU.
Sources inaccessibles : site BVMT (DNS en échec), PDF MIT de Kaminski & Lo (HTTP 405), Research Affiliates (403).

## 1. Double enchère continue avec priorité prix-temps

### Takeaway
La règle « priorité prix puis temps, exécution au prix de l'ordre en attente, exécutions partielles successives niveau par niveau » est la règle standard. Elle est définie formellement dans le survey de Gould et al. (2013) et figure presque mot pour mot dans le Trading Manual d'Euronext (Rule 1, §3.2.1). On peut donc la défendre comme une reproduction fidèle d'une règle de marché réelle, et non comme un choix arbitraire.

### Cited Findings
- **[V] Définitions formelles (Gould et al.).** Un ordre est noté x = (p_x, ω_x, t_x) (prix, taille signée, date). Le « lot size σ » est la plus petite quantité négociable, et toute taille vérifie ω_x ∈ {±kσ | k = 1, 2, …}. Le « tick size π » est le plus petit écart de prix permis entre deux ordres. σ et π sont les « resolution parameters » du carnet. b(t) est le prix le plus haut auquel on peut vendre immédiatement au moins un lot, et a(t) le prix le plus bas auquel on peut acheter immédiatement au moins un lot. — [Gould et al., Limit order books, arXiv:1012.0349](https://arxiv.org/abs/1012.0349)
- **[V] Algorithme d'appariement (Gould et al.).** L'ordre entrant x est apparié à l'ordre actif de plus haute priorité y du côté opposé. Si |ω_x| > |ω_y|, le reliquat est apparié à l'ordre suivant, et ainsi de suite jusqu'à épuisement des contreparties éligibles. Le reliquat devient alors un ordre actif au prix p_x, sauf si x a été entièrement exécuté. Le nouveau meilleur prix est celui de l'ordre actif de plus haute priorité après appariement. — [Gould et al.](https://arxiv.org/abs/1012.0349)
- **[V] Priorité prix-temps.** C'est « de loin » le mécanisme le plus courant. Côté achat, la priorité va au prix le plus haut ; côté vente, au prix le plus bas. À prix égal, la priorité va à l'ordre soumis le plus tôt. Les alternatives existantes sont le pro-rata (marchés à terme : chaque ordre reçoit une part proportionnelle à sa fraction de la profondeur au prix) et la priorité prix-taille (NASDAQ OMX PSX, 2010). — [Gould et al.](https://arxiv.org/abs/1012.0349)
- **[V] Justification économique de la règle.** Selon Gould et al., la priorité prix-temps incite les traders à soumettre leurs ordres à cours limité tôt. Les priorités prix-taille et pro-rata récompensent plutôt les gros ordres, donc la fourniture de liquidité en volume. — [Gould et al.](https://arxiv.org/abs/1012.0349)
- **[V] Euronext, ordre à cours limité.** Un ordre non exécuté est inscrit au carnet « in descending buy-price order or ascending sell-price order (the price-priority principle) » et rejoint la file des ordres de même prix (« time-priority principle »). Il peut être exécuté totalement ou partiellement. — [Euronext Trading Manual, 28/11/2022, §2.1.2](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Euronext, prix d'exécution en continu (Rule 1, §3.2.1).** Quand un ordre entrant rencontre uniquement des ordres limités de l'autre côté, la meilleure limite du carnet fixe le prix de la quantité exécutable. La limite suivante fixe le prix du reliquat, et ainsi de suite. Autrement dit, **l'exécution se fait au prix de l'ordre en attente**, avec un balayage niveau par niveau. Le manuel précise que chaque ordre entrant peut générer « none, one or several trades ». — [Euronext Trading Manual §3.2.1](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Euronext, ordres au marché.** Les ordres au marché « have priority over all other orders ». Un ordre « market-to-limit » est converti en ordre limité au meilleur prix opposé. — [Euronext Trading Manual §2.1.1–2.1.3](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Ordre de grandeur empirique.** À la Bourse de Stockholm, Hollifield et al. (2004) trouvent que les ordres au marché qui « remontent le carnet » au-delà du premier niveau ne représentent que 0,1 % des ordres au marché soumis (cité par Gould et al.). — [Gould et al.](https://arxiv.org/abs/1012.0349)
- **[S] Instruction BVMAC.** Les ordres à cours limité y sont classés par prix puis par heure (extrait de recherche seulement). — [BVMAC instruction n°2](https://www.bvm-ac.org/wp-content/uploads/2019/11/BVMAC-instruction-n2-relative-aux-regles-de-marche-de-bvmac.pdf)

### Inferences
- [I] Pour le jury, le pseudo-code du moteur peut être présenté comme l'implémentation directe des équations de Gould et al. (meilleur prix après un ordre au marché, éq. 8–9) et de la Rule 1 d'Euronext. Les deux sources donnent la même règle.
- [I] Exemple chiffré de démonstration (construit par nous). Carnet vendeur : 10 @ 20,10 (t1), 5 @ 20,10 (t2), 8 @ 20,15. On reçoit un achat au marché de 18. Exécutions : 10 @ 20,10 (contre t1), puis 5 @ 20,10 (contre t2), puis 3 @ 20,15. Il reste 5 @ 20,15. Le prix moyen payé est (10×20,10 + 5×20,10 + 3×20,15)/18 = 20,108. Le nouveau meilleur prix vendeur a(t) vaut 20,15.

### Gaps
- Le texte officiel BVMT sur la priorité « prix → origine → temps » n'a pas pu être consulté (bvmt.com.tn injoignable). Ce critère « origine » reste donc **non vérifié** ici, et il faut le sourcer depuis le Règlement général BVMT disponible localement ou sur un autre miroir.
- Le Harris (2003) *Trading and Exchanges* n'a pas été consulté en ligne.

## 2. Enchère d'ouverture/clôture (fixing) : détermination du prix

### Takeaway
L'algorithme d'Euronext est vérifié mot pour mot dans le manuel :
1. maximiser le volume exécutable ;
2. en cas d'égalité, minimiser le surplus (déséquilibre non servi) ;
3. en cas d'égalité persistante, choisir le prix le plus proche du prix de référence.

L'allocation au prix d'équilibre se fait ensuite par priorité prix, puis temps pour les ordres limités exactement à ce prix. Gould et al. en donnent la forme mathématique : p̂ = argmax_p C_p.

### Cited Findings
- **[V] Formalisation (Gould et al.).** À la fin de l'enchère, pour chaque prix p où il existe de la profondeur, on calcule C_p, le volume total qui pourrait s'échanger entre les acheteurs de limite ≥ p et les vendeurs de limite ≤ p. Le prix d'équilibre est **p̂ = argmax_p C_p** (éq. 10). Toutes les transactions se font au même prix p̂. Si l'offre et la demande ne s'équilibrent pas, les ex aequo sont départagés par la priorité temporelle. Pendant l'enchère, le p̂ indicatif est visible de tous. Sur le SETS de Londres, l'enchère d'ouverture dure 10 min (07:50–08:00) et celle de clôture 5 min (16:30–16:35). — [Gould et al.](https://arxiv.org/abs/1012.0349)
- **[V] Euronext §3.1.1, Maximum Execution Principle.** « The uncrossing price is the price with the highest executable volume for each limit. » Le calcul se fait sur l'état du carnet à la fin de la phase d'accumulation. — [Euronext Trading Manual §3.1](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Euronext §3.1.2, Minimum Surplus.** Si plusieurs limites atteignent le volume maximal, « the lowest surplus for each limit is taken into account as a further criterion ». — [Euronext Trading Manual](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Euronext §3.1.3, Reference Price.** S'il reste plusieurs candidats, on retient le prix le plus proche du prix de référence. Ce prix de référence est le cours de clôture de la veille pour l'ouverture, et le dernier cours traité pour les fixings suivants de la séance. Si seuls des ordres au marché se croisent, ils sont exécutés au prix de référence. Si aucun ordre n'est exécutable, aucun prix n'est fixé et la meilleure limite est affichée. — [Euronext Trading Manual](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Euronext §3.1.4, Allocation.** Sont servis intégralement les ordres au marché (dans la limite de la contrepartie), les achats de limite strictement supérieure au prix d'équilibre et les ventes de limite strictement inférieure. Les ordres dont la limite est égale au prix d'équilibre sont servis « first-come/first-served » (priorité temporelle). Les uncrossings ont lieu à un instant aléatoire dans une fenêtre fixée (« on a random basis »). — [Euronext Trading Manual](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Ordres stop pendant l'enchère.** Les ordres stop ne sont pas pris en compte dans le calcul du prix théorique d'ouverture. Ils interviennent dans une seconde phase pour générer des exécutions supplémentaires au prix d'ouverture. — [Euronext Trading Manual §2.1.4](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Coupe-circuits (« collars ») et réservation.** Si un ordre agressif produirait un prix hors des seuils dynamiques ou statiques, la valeur est « réservée ». Pendant au moins 3 minutes, on peut saisir, modifier ou annuler des ordres sans appariement, puis la cotation reprend **par un fixing** (uncrossing). Le seuil statique est référencé sur le cours d'ouverture ; le seuil dynamique suit le dernier cours. — [Euronext Trading Manual §4.2](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[S] BVMT.** Le règlement de parquet (oct. 2023) indique qu'un « cours théorique d'ouverture » est calculé automatiquement et mis à jour au fil du carnet, avec une phase de fixing d'ouverture. Le détail n'a pas été lu. — [BVMT, Règlement de parquet oct. 2023](https://bvmt.com.tn/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
- **[S] BRVM.** Le cours de fixing est le « cours d'équilibre » qui maximise le volume échangé. — [Règlement général BRVM 2020](https://www.brvm.org/sites/default/files/reglement_general_brvm_modifie_fevrier_2020.pdf)

### Inferences
- [I] Formules implémentables, pour chaque prix candidat p :
  - D(p) = Σ quantités d'achat de limite ≥ p (ordres au marché inclus) ;
  - O(p) = Σ quantités de vente de limite ≤ p (ordres au marché inclus) ;
  - V(p) = min(D(p), O(p)) ;
  - Surplus(p) = |D(p) − O(p)|.

  Règle : p̂ = argmax V(p), puis argmin Surplus(p), puis argmin |p − p_ref|.
- [I] Exemple chiffré construit (à présenter comme illustratif, pas comme tiré d'un document officiel). Achats : 100 @ 10,20 ; 150 @ 10,10 ; 200 @ 10,00. Ventes : 120 @ 9,90 ; 130 @ 10,00 ; 180 @ 10,10.

  | p | D(p) | O(p) | V(p) | Surplus |
  |---|---|---|---|---|
  | 9,90 | 450 | 120 | 120 | 330 |
  | 10,00 | 450 | 250 | 250 | 200 |
  | 10,10 | 250 | 430 | 250 | 180 |
  | 10,20 | 100 | 430 | 100 | 330 |

  Le volume maximal (250) est atteint à 10,00 et à 10,10. Le surplus minimal (180) désigne **p̂ = 10,10**. À ce prix, les vendeurs à 9,90 et 10,00 sont servis intégralement (250). L'acheteur à 10,20 est servi en entier (100), et l'acheteur à 10,10 reçoit 150 (tout). Le côté vendeur à 10,10 (180) n'est pas servi : c'est le surplus.
- [I] Pour un « crash » déclenché par le meneur de jeu, le mécanisme réel à imiter est celui des collars : réservation, puis fixing de reprise. C'est la façon défendable de gérer la « courbe après perturbation » : le marché ne saute pas au hasard, il repasse par un fixing.

### Gaps
- Le critère « market pressure » (pression du marché : côté du surplus) n'apparaît **pas** dans le manuel Euronext 2022. Euronext enchaîne volume max → surplus min → prix de référence. La « market pressure » est utilisée par d'autres bourses (par ex. Xetra), ce qui n'a pas été vérifié ici.
- Aucun exemple numérique officiel d'Euronext ou de la BVMT n'a été trouvé. L'exemple ci-dessus est construit.

## 3. Robots de liquidité : zéro-intelligence, flux poissonniens, teneur de marché Avellaneda–Stoikov, calibrage

### Takeaway
Le modèle zéro-intelligence de Farmer–Patelli–Zovko (2005) utilise des ordres au marché, des ordres limités et des annulations, tous poissonniens. Il donne une loi d'échelle explicite du spread moyen, ŝ = (μ/α)·f(σδ/μ). Sur 11 actions du LSE, la régression log-log donne une pente de 0,99 ± 0,10. Les robots « bruit » du simulateur ont donc une justification empirique publiée. Pour un robot teneur de marché, Avellaneda–Stoikov (2008) donne un prix de réservation et un spread optimal en forme fermée, avec des paramètres numériques publiés et réutilisables.

### Cited Findings
- **[V] Modèle FPZ (Daniels et al. 2003 ; Smith et al. 2003).**
  - Des agents « impatients » envoient des ordres au marché de taille σ au taux **μ** (actions par unité de temps).
  - Des agents « patients » envoient des ordres limités de taille σ avec une densité constante **α** (actions par unité de prix et par unité de temps).
  - Les ordres en attente sont annulés au taux constant **δ** (dimension 1/temps).
  - Le tick vaut **dp**. Les taux sont égaux à l'achat et à la vente, et tous les processus sont de Poisson.
  - Les ordres limités d'achat arrivent uniformément sur −∞ < p < a(t), ceux de vente sur b(t) < p < ∞, où p est le log du prix.
  - a(t) et b(t) suivent des marches aléatoires, mais le spread s(t) = a(t) − b(t) est stationnaire.

  — [Farmer, Patelli & Zovko, PNAS 2005 / arXiv:cond-mat/0309233](https://arxiv.org/abs/cond-mat/0309233)
- **[V] Loi du spread (éq. 1).** Par champ moyen, dans la limite dp → 0, **ŝ = (μ/α)·f(σδ/μ)**, avec ε = σδ/μ, le rapport entre retrait par annulation et retrait par ordres au marché. f est lentement croissante, avec l'approximation **f(ε) = 0,28 + 1,86 ε^{3/4}**. — [FPZ](https://arxiv.org/abs/cond-mat/0309233)
- **[V] Loi de diffusion du prix (éq. 2).** **D̂ = k·μ^{5/2}·δ^{1/2}·α^{−2}·σ^{−1/2}** (k constant), avec V(t) = D·t. (Nous avons vérifié la cohérence dimensionnelle : prix²/temps.) — [FPZ](https://arxiv.org/abs/cond-mat/0309233)
- **[V] Échelles caractéristiques.** N_c = μ/δ (actions), p_c = μ/α (prix), t_c = 1/δ (temps), ε = σ/N_c = δσ/μ. La granularité ε compte beaucoup plus que le tick relatif dp/p_c. Les deux temps de relaxation du modèle sont σ/μ et 1/δ. — [FPZ, annexe A1](https://arxiv.org/abs/cond-mat/0309233)
- **[V] Validation empirique.**
  - Données : LSE (SETS), 11 actions, du 1er août 1998 au 30 avril 2000, soit 434 jours et environ 6 millions d'événements.
  - Spread : log s̄ = A log ŝ + B donne A = 0,99 ± 0,10 et B = 0,06 ± 0,29.
  - Diffusion : A = 1,33 ± 0,25 et B = 2,43 ± 1,75.
  - Le résumé annonce 96 % de la variance du spread expliquée et 76 % de celle de la diffusion, avec un seul paramètre libre (repris de l'extrait de recherche, cohérent avec le texte).

  — [FPZ](https://arxiv.org/abs/cond-mat/0309233)
- **[V] Mesure des paramètres sur données réelles (méthode FPZ).**
  - Le temps est mesuré en « event time », c'est-à-dire en nombre d'événements : ordres au marché effectifs, ordres limités effectifs et annulations.
  - μ_t = actions des ordres au marché effectifs (achats et ventes) / nombre d'événements du jour.
  - σ_t = taille moyenne des ordres limités du jour.
  - α et δ sont mesurés sur un intervalle de prix proche du meilleur prix, parce que dans les données réelles les ordres se concentrent près des meilleures limites.
  - Les paramètres sont mesurés jour par jour, et l'enchère d'ouverture est exclue.

  — [FPZ, annexe A3](https://arxiv.org/abs/cond-mat/0309233)
- **[V] Limites assumées par les auteurs.** Taux achat = vente, taille identique pour les ordres limités et au marché, placement uniforme, taux insensibles au prix. Les auteurs les jugent « economically unreasonable » face à des agents intelligents, mais le modèle isole l'effet de l'institution (la double enchère). — [FPZ](https://arxiv.org/abs/cond-mat/0309233)
- **[V] Gode & Sunder (1993).** FPZ les citent : dans une expérience d'économie classique, des agents zéro-intelligence remplaçant des étudiants obtiennent des résultats « surprisingly well ». Référence : *J. of Political Economy* 101, 119. — [FPZ, intro](https://arxiv.org/abs/cond-mat/0309233)
- **[V] Généalogie des modèles ZI (Gould et al.).** Daniels et al. (2003) ont proposé le premier modèle ZI en temps continu, avec arrivées et annulations poissonniennes indépendantes. Gould et al. relèvent une faiblesse : quand π → 0, au plus un ordre par prix, donc plus de files d'attente. Pour notre moteur, il faut donc garder un tick fini. — [Gould et al.](https://arxiv.org/abs/1012.0349)
- **[V] Avellaneda–Stoikov (2008), cadre.**
  - Prix médian : dS = σ dW.
  - Utilité : −exp(−γ(X_T + q_T S_T)).
  - Intensité d'exécution d'une cotation à distance δ du prix médian : λ(δ) = A·exp(−kδ).
  - Le prix de réservation r(s,q,t) est la moyenne des prix de réservation acheteur et vendeur (prix d'indifférence) : un teneur long (q > 0) cote en dessous du prix médian pour se délester.
  - Le spread est indépendant de l'inventaire, conséquence des intensités exponentielles.

  — [Avellaneda & Stoikov, High-frequency trading in a limit order book, Quantitative Finance 2008](https://math.nyu.edu/~avellane/HighFrequencyTrading.pdf)
- **[S] Formules fermées A–S** (confirmées par des sources secondaires concordantes ; les glyphes du PDF original étaient illisibles à l'extraction) :
  - **r(s,q,t) = s − q·γ·σ²·(T − t)** ;
  - **δ^a + δ^b = γσ²(T − t) + (2/γ)·ln(1 + γ/k)**.

  — [Hummingbot, guide A–S](https://medium.com/hummingbot/a-comprehensive-guide-to-avellaneda-stoikovs-market-making-strategy-102d64bf5df6) ; [arXiv 2507.18680](https://arxiv.org/pdf/2507.18680)
- **[V] Paramètres et résultats publiés par A–S.**
  - Paramètres : s = 100, T = 1, σ = 2, dt = 0,005, q₀ = 0, γ = 0,1, k = 1,5, A = 140.
  - À chaque pas, la vente se produit avec probabilité λ^a(δ^a)·dt et l'achat avec probabilité λ^b(δ^b)·dt. Le prix médian évolue de ±σ√dt.
  - Sur 1000 simulations avec γ = 0,1, la stratégie « inventaire » obtient un spread de 1,49, un profit de 65,0 (écart-type 6,6) et un q final de 0,08 (écart-type 2,9). La stratégie « symétrique » de même spread obtient un profit de 68,4 (écart-type 12,7) et un q final de 0,26 (écart-type 8,4).
  - Avec γ = 0,01 : inventaire, spread 1,35, profit 68,6 (8,7) ; symétrique, 68,8 (12,8).
  - Avec γ = 1 : inventaire, spread 3,02, profit 31,4 (5,0).
  - Conclusion : un rendement légèrement inférieur, mais une variance du P&L nettement plus faible.

  — [Avellaneda & Stoikov 2008](https://math.nyu.edu/~avellane/HighFrequencyTrading.pdf)
- **[V] Origine de λ(δ) chez A–S.** Elle s'appuie sur l'éconophysique : la loi de taille des ordres a une queue en puissance x^{−1−α}, avec α = 1,53 pour les actions US (Gopikrishnan et al. 2000), 1,4 pour le NASDAQ (Maslov & Mills 2001) et 1,5 pour la Bourse de Paris (Gabaix et al. 2006). — [Avellaneda & Stoikov 2008](https://math.nyu.edu/~avellane/HighFrequencyTrading.pdf)

### Inferences
- [I] **Calibrage depuis un volume journalier V et un nombre de transactions N** (méthode dérivée de FPZ, à présenter comme notre adaptation) :
  - taille moyenne d'ordre σ ≈ V/N ;
  - taux d'ordres au marché par seconde μ ≈ V/T_séance, en actions (par ex. V = 50 000 titres sur 5 h, soit 18 000 s, donne μ ≈ 2,8 titres/s) ;
  - inter-arrivées exponentielles de moyenne Δt = T_séance/N.

  On choisit ensuite α et δ pour reproduire un spread cible avec ŝ = (μ/α)·f(σδ/μ). En résolvant pour α : α = μ·f(ε)/ŝ.
- [I] Exemple : μ = 2,8/s, σ = 100, δ = 0,01/s, donc ε = 0,01×100/2,8 ≈ 0,357 et f(ε) ≈ 0,28 + 1,86 × 0,357^{0,75} ≈ 0,28 + 1,86 × 0,462 ≈ 1,14. Pour un spread cible de 0,2 % (ŝ = 0,002 en log-prix), α ≈ 2,8 × 1,14/0,002 ≈ 1 600 actions par unité de log-prix et par seconde. C'est un calcul illustratif, à recalculer avec les données BVMT réelles.
- [I] Le robot teneur de marché du simulateur peut reprendre les formules A–S avec l'inventaire q du robot. Les paramètres publiés (γ = 0,1, k = 1,5, A = 140) servent de valeurs par défaut citables.
- [I] La règle « le marché bouge quand les utilisateurs achètent ou vendent » trouve son fondement dans la fonction d'impact de FPZ et de Gould. Les ordres au marché consomment la profondeur, ce qui déplace a(t) ou b(t) (éq. 8–9 de Gould). L'impact moyen mesuré est concave, en puissance de pente β ≈ 0,26 à l'achat et 0,23 à la vente en coordonnées adimensionnelles (FPZ, fig. 10).

### Gaps
- Le Santa Fe Artificial Stock Market (Arthur, Holland, LeBaron, Palmer, Tayler) n'a pas été recherché, faute de budget.
- Les chiffres d'efficience allocative de Gode & Sunder (souvent cités autour de 97–99 %) n'ont **pas** été vérifiés.
- Les équations originales d'A–S (numéros 29–30) étaient illisibles à l'extraction PDF. Les formules fermées reposent sur des sources secondaires concordantes.
- La statistique « 96 % / 76 % » vient de l'extrait du résumé ; elle est cohérente avec le texte, mais la phrase exacte n'a pas été relue.

## 4. Stop-loss, take-profit, OCO, stop suiveur : sémantique réelle et analyses académiques

### Takeaway
Chez Euronext, un ordre stop se déclenche sur le **dernier cours traité** (ou le cours de fixing), et non sur le bid/ask. Une fois déclenché, il devient un ordre au marché (« à seuil ») ou un ordre limité (« à plage »). D'où le risque de gap et de glissement, que l'AMF met explicitement en garde. Kaminski & Lo (2014) montrent que sous marche aléatoire, un stop-loss réduit toujours le rendement espéré, mais qu'il peut l'augmenter en présence de momentum.

### Cited Findings
- **[V] Euronext §2.1.4, déclenchement.** Le seuil d'un stop d'achat doit être supérieur au dernier cours traité, celui d'un stop de vente inférieur. Un stop d'achat se déclenche quand « the last traded price or the uncrossing price is equal or higher » que le seuil ; un stop de vente quand ce cours est inférieur ou égal. Le « stop pure market » déclenché « behaves like a pure market order » ; le « stop-limit » devient un ordre limité. Les stops sont exclus du calcul du prix théorique d'ouverture. — [Euronext Trading Manual](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Euronext §3.2.1.** « Each new incoming order (except a stop order) is immediately checked for execution. » Un stop reste donc dormant jusqu'à son déclenchement. — [Euronext Trading Manual](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[V] Euronext §2.1.6, variante sur cotation.** Il existe une variante « stop-on-quote » (modèle LP quote-driven) déclenchée par l'indication d'intérêt du côté opposé, c'est-à-dire sur le bid/ask plutôt que sur le dernier cours. Les deux conventions existent donc. — [Euronext Trading Manual](https://www.euronext.com/sites/default/files/2022-11/Notice%204-01%20Trading%20Manual%2028%20November.pdf)
- **[S] AMF.** Un ordre à seuil de déclenchement « ne permet pas de maîtriser le prix d'exécution » (titre de la fiche). Il devient un ordre au marché une fois le seuil atteint, ce qui est risqué sur les titres peu liquides ou en marché agité. Seuls les ordres « à plage de déclenchement » permettent d'en maîtriser le prix. — [AMF, fiche ordre à seuil](https://www.amf-france.org/sites/institutionnel/files/pdf/69349/fr/Un_ordre_a_seuil_de_declenchement_ne_permet_pas_de_maitriser_le_prix_d%27execution_.pdf?1765619119)
- **[S] Ordre à plage de déclenchement.** C'est la combinaison d'un ordre à seuil (stop order) et d'un ordre à cours limité. — [OQLF, Grand dictionnaire terminologique](https://vitrinelinguistique.oqlf.gouv.qc.ca/fiche-gdt/fiche/507333/ordre-a-plage-de-declenchement). Exemple BNP Paribas : seuil 134 €, limite 137 €, donc une exécution seulement pour un cours compris entre 134 € et 137 €. — [BNP Paribas, aide à la passation d'ordre](https://mabanqueprivee.bnpparibas/rsc/contrib/document/bourse/BNP_Aide_a_la_passation_d_ordre_Pro.pdf)
- **[S] Kaminski & Lo (2014), *J. of Financial Markets*, DOI 10.1016/j.finmar.2013.07.001.**
  - Ils définissent la « stopping premium », c'est-à-dire la variation du rendement espéré due à la règle de stop par rapport à la stratégie sous-jacente.
  - Sous marche aléatoire, elle est **négative** : les règles simples 0/1 réduisent toujours le rendement espéré.
  - Avec du momentum (ou dans certains régimes), elle peut être positive.
  - Empiriquement, sur 1950–2004 en données mensuelles, certaines règles ajoutent 50 à 100 points de base par mois pendant les périodes de stop-out.

  — [MIT DSpace, Kaminski & Lo](https://dspace.mit.edu/handle/1721.1/114876) ; [RePEc](https://ideas.repec.org/p/hhs/sifrwp/0063.html)

### Inferences
- [I] Règle défendable pour le simulateur : déclencher le stop-loss et le take-profit sur le **dernier prix d'exécution** (convention Euronext), puis injecter un ordre au marché (stop « à seuil ») ou limité (« à plage ») dans le moteur de matching normal. Le glissement n'est alors pas inventé : c'est la conséquence mécanique du balayage du carnet (section 1). Le gap correspond au cas où le cours saute au-delà du seuil, par exemple lors d'un fixing de reprise après réservation.
- [I] Take-profit = ordre limité de sens opposé (ou stop inversé). OCO = deux ordres liés, où l'exécution (ou le déclenchement) de l'un annule l'autre. Stop suiveur : seuil_t = max_{u ≤ t}(P_u) × (1 − x %) pour une position longue. Ces définitions sont standard chez les courtiers, mais **aucune source primaire n'a été lue ici**.
- [I] Formalisation Kaminski–Lo de mémoire, **NON VÉRIFIÉE** (PDF inaccessible), à contrôler avant présentation. Règle S(γ, δ, J) : sortie si le rendement cumulé sur J périodes passe sous −γ, retour quand le rendement redevient ≥ δ. Prime Δμ = E[r_st] − E[r_t] = p_o·(r_f − E[r_t | sorti]), où p_o est la probabilité d'être sorti. Sous marche aléatoire, Δμ = −p_o·π (π = prime de risque).

### Gaps
- Aucune page officielle Euronext en français sur « ordre à seuil / à plage » n'a été lue. Les sources sont l'AMF, l'OQLF et les courtiers.
- Le PDF de Kaminski & Lo n'a pu être téléchargé (405). Les formules exactes restent à vérifier.
- Pas de source primaire lue pour les OCO et les stops suiveurs (les règles NYSE/Nasdaq n'ont pas été consultées).

## 5. Bonnes pratiques de backtesting

### Takeaway
Le ratio de Sharpe « dégonflé » (DSR) de Bailey & López de Prado (2014) corrige le biais de sélection quand on teste N stratégies. Le seuil devient le Sharpe maximal attendu sous l'hypothèse nulle, environ μ + σ·[(1−γ)Φ⁻¹(1−1/N) + γΦ⁻¹(1−1/(Ne))], où γ est la constante d'Euler-Mascheroni. Les autres règles (exécution à la barre suivante, coûts, biais du survivant) n'ont pas pu être sourcées ici de façon primaire.

### Cited Findings
- **[S] Référence.** Bailey & López de Prado, « The Deflated Sharpe Ratio: Correcting for Selection Bias, Backtest Overfitting, and Non-Normality », *Journal of Portfolio Management* 40(5), 2014, p. 94–107. — [Wikipedia, Deflated Sharpe ratio](https://en.wikipedia.org/wiki/Deflated_Sharpe_ratio)
- **[S] Sharpe maximal attendu.** E[max SR] ≈ μ_SR + σ_SR·[(1−γ)·Φ⁻¹(1 − 1/N) + γ·Φ⁻¹(1 − 1/(N·e))], avec γ ≈ 0,5772. Le DSR est le Probabilistic Sharpe Ratio dont le seuil passe de 0 à E[max SR]. Il inclut aussi des termes d'asymétrie et de kurtosis. Les sources secondaires divergent légèrement sur l'écriture du terme de variance. — [Wikipedia](https://en.wikipedia.org/wiki/Deflated_Sharpe_ratio) ; [G. Marti, blog](https://gmarti.gitlab.io/qfin/2018/05/30/deflated-sharpe-ratio.html) ; [endgame-ml, code source](https://endgame-ml.readthedocs.io/en/latest/_modules/endgame/utils/sharpe.html)
- **[S] Contrôle numérique.** Pour N = 100, le facteur entre crochets vaut environ 2,53 (en unités de σ_SR), et la simulation concorde. — [G. Marti](https://gmarti.gitlab.io/qfin/2018/05/30/deflated-sharpe-ratio.html)

### Inferences
- [I] Le PSR de référence (Bailey & López de Prado 2012), cité de mémoire et **non vérifié** : PSR(SR*) = Φ[ (SR̂ − SR*)·√(n−1) / √(1 − γ₃·SR̂ + ((γ₄−1)/4)·SR̂²) ], où γ₃ est l'asymétrie et γ₄ la kurtosis des rendements. Le DSR = PSR(E[max SR]).
- [I] Règles à appliquer dans le module de backtest du simulateur. Un signal calculé sur la barre t s'exécute au prix d'ouverture de t+1 (pas de biais d'anticipation). Les coûts incluent commission + demi-spread + impact. Ces deux derniers peuvent être mesurés directement dans notre propre carnet simulé, au lieu d'être supposés, ce qui est un argument fort devant le jury.

### Gaps
- Harvey & Liu (« Backtesting », 2015 ; « …and the Cross-Section of Expected Returns », 2016) n'ont pas été recherchés : budget d'outils épuisé.
- Aucune source primaire n'a été lue sur le biais du survivant ni sur la règle « exécution à la barre suivante ».
- La formule exacte du DSR doit être vérifiée dans le papier original (SSRN 2460551, non consulté).
