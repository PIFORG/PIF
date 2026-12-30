# Rendre réaliste le rejeu en boucle du marché tunisien (BVMT 2018–2026) avec impact des joueurs

Contexte : données journalières OHLCV seulement, environ 1 165 instruments (actions, obligations, fonds), simulateur pédagogique multi-joueurs, marché « hybride » (trajectoire historique rejouée + perturbations dues aux ordres des joueurs), implémentation Java par des étudiants.

---

## 1. Impact des ordres des joueurs sur le prix (racine carrée, Almgren–Chriss, impact transitoire, mélange avec la trajectoire historique)

### Takeaway
La loi empirique la plus robuste est la loi en racine carrée, I(Q) = Y·σ·√(Q/V), avec Y « d'ordre 1 » et un exposant entre 0,4 et 0,7. Une partie de l'impact disparaît après l'ordre : environ 2/3 du pic reste à la fin de la journée, puis environ la moitié de cette valeur à long terme. Pour un rejeu, le modèle le plus simple à défendre est donc : prix affiché = prix historique × exp(D), où D est une déviation créée par les joueurs, avec une composante transitoire qui décroît vite et une composante « permanente » qu'on fait revenir lentement vers 0 pour rejoindre la trajectoire réelle.

### Cited Findings
- **Formule de la loi racine carrée.** I(Q) = Y·σ·√(Q/V), où σ est la volatilité journalière et V le volume journalier, tous deux mesurés au moment du trade. Y est « of order unity » (d'ordre 1). Plus généralement I ∝ Q^δ avec δ entre 0,4 et 0,7 — [Tóth et al. 2011, arXiv:1105.1694](https://arxiv.org/abs/1105.1694)
- **Valeurs empiriques de δ.** Almgren et al. trouvent δ ≈ 0,6 sur 700 000 ordres actions US (Citigroup). Moro et al. trouvent δ ≈ 0,5 à Madrid et ≈ 0,7 à Londres. Les données CFM (environ 500 000 trades sur contrats futures) donnent δ ≈ 0,5 pour les petits ticks et ≈ 0,6 pour les gros ticks, sur des Q/V allant de quelques 10⁻⁴ à quelques %. Les modèles numériques des auteurs sont tracés avec Y = 1 pour δ = 0,5 — [Tóth et al. 2011 (PDF)](https://arxiv.org/pdf/1105.1694)
- **Impact d'un ordre isolé ≠ impact d'un méta-ordre.** L'impact immédiat d'un seul ordre au marché de taille q est fortement concave (q^ψ avec ψ ≈ 0,2, voire ln q). La loi racine carrée concerne le méta-ordre complet, c'est-à-dire un gros ordre découpé en plusieurs morceaux — [Tóth et al. 2011 (PDF)](https://arxiv.org/pdf/1105.1694)
- **Mécanisme.** La liquidité latente forme un profil « en V » qui s'annule près du prix courant. C'est cette liquidité locale anormalement faible qui produit la loi racine carrée. Si le méta-ordre dure plus longtemps que la durée de vie du carnet, on retrouve un impact linéaire — [Tóth et al. 2011](https://arxiv.org/abs/1105.1694)
- **Robustesse contestée.** Une revisite par Mastromatteo, Tóth et Bouchaud soutient que la loi racine carrée est une propriété générique et robuste — [arXiv:1311.6262](https://arxiv.org/html/1311.6262). Zarinelli et al. trouvent au contraire qu'une dépendance logarithmique ajuste mieux, la racine carrée n'étant bonne que sur environ deux ordres de grandeur de taille — [arXiv:1412.2152](https://ar5iv.arxiv.org/html/1412.2152)
- **Almgren et al. 2005 : modèle ajusté.**
  - Impact permanent : I/σ = γ·(X/V)·(Θ/V)^(1/4), avec Θ le nombre d'actions en circulation, donc Θ/V = inverse de la rotation (turnover).
  - Impact temporaire : J/σ = η·|X/(V·T)|^(3/5) + I/2, avec T la durée d'exécution en jours.
  - Coefficients : γ = 0,314 ± 0,041 et η = 0,142 ± 0,0062. Exposants libres estimés : α = 0,891 ± 0,10, puis fixé à 1 (impact permanent linéaire) ; δ = 0,267 ± 0,22, puis fixé à 1/4 ; β = 0,600 ± 0,038, et la racine carrée β = 1/2 est rejetée à 95 %.
  - Exemple : acheter 10 % du volume moyen journalier déplace le prix de façon permanente de 0,1·σ (DRI, rotation 1/87 par jour) à 0,13·σ (IBM, rotation 1/263) — [Almgren, Thum, Hauptmann, Li 2005, « Direct Estimation of Equity Market Impact »](https://www.cis.upenn.edu/~mkearns/finread/costestim.pdf)
- **Almgren–Chriss 2000, structure.** L'impact se décompose en une composante permanente (information) et une composante temporaire (demande de liquidité), toutes deux linéaires dans la vitesse de trading dans le papier original. Attention : selon les auteurs, γ et η désignent l'un ou l'autre coefficient — [Wikipédia, Almgren–Chriss model](https://en.wikipedia.org/wiki/Almgren%E2%80%93Chriss_model) ; [arXiv:1302.4592](https://arxiv.org/pdf/1302.4592)
- **Obizhaeva–Wang 2013.** La résilience du carnet, c'est-à-dire la vitesse à laquelle il se reconstruit après un trade, joue un rôle critique : plus la demi-vie de reconstruction est courte, plus le coût d'exécution est faible. Le modèle suppose une récupération exponentielle de la profondeur, et donc un impact ni instantané ni entièrement permanent, qui décroît exponentiellement — [Obizhaeva & Wang, J. Financial Markets 16(1), 2013](https://econpapers.repec.org/RePEc:eee:finmar:v:16:y:2013:i:1:p:1-32) ; [PDF auteur](https://pages.nes.ru/aobizhaeva/OW-2013.pdf) ; [NBER w11444](https://www.nber.org/system/files/working_papers/w11444/w11444.pdf)
- **Modèle du propagateur (Bouchaud, Gefen, Potters, Wyart 2004).** Le prix à un instant donné est la somme des impacts de tous les trades passés, pondérés par un « propagateur » non constant dans le temps, qui décroît en loi de puissance — [arXiv:cond-mat/0307332](https://arxiv.org/abs/cond-mat/0307332). Un papier de 2017 indique que le noyau décroît en t^(−β), avec β = (1−γ)/2 où γ est l'exposant d'autocorrélation du signe des ordres. La valeur empirique de β est d'environ 1/4 — [arXiv:1704.02638](https://pdf.arxiv.org/pdf/1704.02638)
- **Décroissance après le méta-ordre.** Par un argument de « fair pricing », le plateau de long terme devrait valoir 2/3 du pic quand δ = 1/2 — [Brokmann et al., arXiv:1407.3390](https://arxiv.org/pdf/1407.3390). Sur la base ANcerno, l'impact vaut environ 2/3 du pic à la fin de la même journée, puis continue de décroître les jours suivants (en loi de puissance à court terme) jusqu'à un plateau non nul vers 50 jours, d'environ la moitié de l'impact de fin du premier jour — [Bucci et al. 2019, arXiv:1901.05332](https://arxiv.org/pdf/1901.05332)
- **Précédent « rejeu + impact » (ABIDES).** ABIDES propose une configuration « marketreplay » qui reproduit une période historique à partir de données de carnet. Les auteurs soulignent qu'un rejeu pur ne réagit pas à la stratégie testée, ce qui rend les performances optimistes. ABIDES ajoute donc des agents de fond qui réagissent : dans leur expérience, un « impact trader » envoie de gros ordres et l'impact croît avec la taille de l'ordre — [ABIDES, arXiv:1904.12066](https://arxiv.org/pdf/1904.12066) ; [comparaison rejeu/simulation interactive, arXiv:1906.12010](https://arxiv.org/pdf/1906.12010) ; [usage du marketreplay, arXiv:2006.05574](https://arxiv.org/pdf/2006.05574)

### Inferences
Modèle proposé, implémentable en Java. C'est une synthèse personnelle construite à partir des sources ci-dessus, pas un modèle publié tel quel.

- **Prix affiché.** P_aff(t) = P_hist(t) · exp(D_perm(t) + D_temp(t)). On travaille en log pour que la déviation reste un pourcentage et que le prix reste toujours positif. Les deux composantes évoluent ainsi :
  - D_temp(t+Δt) = D_temp(t)·exp(−Δt/τ_temp) : résilience à la Obizhaeva–Wang, avec τ_temp de quelques minutes simulées.
  - D_perm(t+Δt) = D_perm(t)·exp(−Δt/τ_perm), avec τ_perm de l'ordre de 5 à 20 séances. C'est la « force de rappel » vers la trajectoire réelle. Ce rappel n'est pas réaliste au sens strict : les sources indiquent un plateau non nul. C'est un choix de conception, nécessaire pour que le rejeu garde son sens.
- **Choc à chaque exécution d'un joueur.** On tient, par instrument et par séance, le flux net signé cumulé des joueurs, Q_net (en titres). L'impact « cible » est I = sgn(Q_net)·Y·σ_j·√(|Q_net|/V_j). On ajoute au total D la différence entre le nouvel I et l'ancien : la concavité est ainsi respectée pour le méta-ordre, et dix petits ordres ne coûtent pas plus qu'un gros. On répartit ce choc en 1/3 dans D_temp et 2/3 dans D_perm, d'après le « 2/3 du pic à la fin de la journée » de Bucci et al.
- **Paramètres.**
  - Y entre 0,5 et 1 ; prendre Y = 1 par défaut pour un marché illiquide.
  - σ_j : écart-type des log-rendements close-to-close sur 60 séances, en excluant les jours sans transaction.
  - V_j : médiane des volumes non nuls sur 60 séances, avec un plancher, par exemple 1 % du flottant journalier moyen ou une valeur fixe (100 titres), pour éviter Q/V → ∞.
  - Alternative à σ_j : l'estimateur de Parkinson σ² = (ln(H/L))²/(4·ln2), à partir de l'OHLC (voir Gaps).
- **Variante plus fidèle à Almgren et al.** Impact permanent linéaire, I = γ·σ·(Q/V)·(Θ/V)^(1/4) avec γ ≈ 0,314. Impact temporaire J = η·σ·(q/(V·T))^(3/5) avec η ≈ 0,142, appliqué comme glissement (slippage) sur le prix d'exécution du joueur, sans modifier le prix affiché. C'est utile pour montrer au jury la séparation permanent/temporaire.
- **Bornes de sécurité.** Plafonner |D| (par exemple 3·σ_j). Respecter les seuils BVMT (section 4) : le prix affiché ne doit jamais sortir de ±6 % (groupe continu) ou ±4,5 % (groupe fixing) du cours de référence. Arrondir au pas de 0,010 TND.
- **Marchés illiquides.** Sur ce marché, beaucoup de jours ont un volume nul et une rotation faible. Q/V devient donc vite grand pour les joueurs. Il est préférable de laisser l'impact saturer, via le plafond et les seuils de réservation BVMT, plutôt que de réduire Y. C'est d'ailleurs pédagogique : c'est le vrai problème de liquidité tunisien.

### Gaps
- La valeur de Y n'a jamais été calibrée sur le marché tunisien, et aucune étude d'impact de méta-ordres sur la BVMT n'a été trouvée.
- L'estimateur de Parkinson est une formule classique (Parkinson 1980), mais sa source primaire n'a pas été vérifiée dans cette recherche.
- Aucune publication ne décrit exactement le schéma « prix historique × (1 + déviation qui décroît vers le chemin réel) ». ABIDES fait un rejeu de carnet avec agents réactifs, ce qui est différent. Le choix de τ_perm est donc arbitraire et doit être justifié comme choix pédagogique.

---

## 2. Générer des trajectoires intrajournalières à partir de l'OHLC journalier

### Takeaway
Il n'existe pas d'échantillonneur « clé en main » documenté dans les sources consultées. Une approche simple et défendable consiste à :
- fixer l'ordre et les instants du plus haut et du plus bas ;
- relier O → extremum 1 → extremum 2 → C par des ponts browniens en log-prix, en les contraignant à rester dans [L, H] ;
- répartir le volume selon un profil en U (ou en « J inversé »).

À la BVMT, seuls les titres cotés en continu ont un sens intrajournalier. Les titres au fixing n'ont qu'un ou deux prix par séance.

### Cited Findings
- **Pont brownien.** L'interpolation par pont brownien revient à échantillonner une loi gaussienne conditionnelle entre deux états connus — [MathWorks, sde.interpolate](https://ch.mathworks.com/help/finance/sde.interpolate.html)
- **Valeur informative de H et L.** Si l'on modélise le prix comme un mouvement brownien, connaître H, L et C en plus de O réduit la variance moyennée dans le temps à environ 42 % de celle obtenue avec O et C seuls. Riedel calcule l'espérance et la variance conditionnelles de la trajectoire sachant H, L et C — [Riedel, arXiv:1911.05280](https://web3.arxiv.org/pdf/1911.05280)
- **Estimateurs fondés sur les ponts.** Les extrema d'un pont construit sur le log-prix contiennent plus d'information sur la variabilité que ceux du processus brut — [arXiv:0912.1617](https://ar5iv.labs.arxiv.org/html/0912.1617) ; [arXiv:1108.2611](https://ar5iv.arxiv.org/html/1108.2611)
- **Volume intrajournalier.** Le volume suit un profil en U, souvent plutôt en « J inversé » (plus fort à l'ouverture qu'à la clôture). Jain & Joh (1988) l'ont documenté empiriquement. Admati & Pfleiderer (1988) l'expliquent par la concentration des échanges des traders informés et non informés aux mêmes moments, pour minimiser les coûts — [synthèse, U. Toronto WP tecipa-365](https://www.economics.utoronto.ca/public/workingPapers/tecipa-365.pdf) ; [Southampton CRR-05-01](https://eprints.soton.ac.uk/36849/1/CRR-05-01.pdf) ; [Warwick WP](https://warwick.ac.uk/fac/soc/economics/staff/mdbernhardt/what_you_didnt_know_ms.pdf)
- **Profil de volume dans l'exécution.** Almgren et al. modélisent l'exécution en « temps de volume » qui suit le profil moyen de la journée. Pour les titres peu traités, ils suggèrent une fonction cubique ajustée sur un large échantillon — [Almgren et al. 2005](https://www.cis.upenn.edu/~mkearns/finread/costestim.pdf)
- **Continu ou fixing.** À la BVMT, seules les valeurs présentant une liquidité suffisante, ou ayant un teneur de marché, sont cotées en continu. Les moins liquides sont cotées au fixing — [Règlement de parquet BVMT, oct. 2023, art. 3.2](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)

### Inferences
Algorithme proposé (synthèse personnelle).

1. **Grille.** N pas sur la séance, par exemple N = 60 ou 300. Travailler en x = ln P.
2. **Ordre des extrema.** Si |ln(H/O)| < |ln(O/L)|, le haut est plus proche de l'ouverture : le placer en premier avec une probabilité d'environ 0,6–0,7, sinon tirer au hasard. Si C > O, privilégier l'ordre « bas puis haut ».
3. **Instants des extrema.** Tirer t₁ < t₂ uniformément dans (0, N), en réservant un peu de marge aux bords.
4. **Ponts browniens.** Sur chaque segment [t_a, t_b] reliant x_a à x_b, avec Δ = 1 pas : x_{k+1} = x_k + (x_b − x_k)/(t_b − k) + σ_b·√((t_b − k − 1)/(t_b − k))·Z, avec Z ~ N(0,1). Choisir σ_b ≈ ln(H/L)/√N × un facteur de 0,5 à 1.
5. **Contrainte [L, H].** Rejeter et retirer le segment si la trajectoire dépasse ]ln L, ln H[ (simple et sûr), ou réfléchir sur les bornes. Les points t₁ et t₂ valent exactement ln H et ln L, ce qui garantit que l'OHLC est respecté.
6. **Arrondi.** Arrondir chaque prix au pas de 0,010 TND. Pour les actions tunisiennes à bas prix (moins de 5 TND), la trajectoire devient « en escalier », ce qui est réaliste.
7. **Volume.** Poids w(u) = a + b·(u − 0,5)² + c·(1 − u), avec u ∈ [0, 1] la fraction de séance et c > 0 pour obtenir un J inversé. Normaliser pour que Σ = V_j. Échantillonner le nombre de transactions par une loi de Poisson.
8. **Titres au fixing.** Générer seulement un ou deux prix par séance :
   - groupe 12 : deux fixings, prendre O au premier fixing et C au second ;
   - groupe 99 : un seul fixing, à 12h00 en horaire d'hiver ou 10h00 en horaire d'été.

   Ne pas inventer d'intraday continu.
9. **Jours à volume nul.** Prix constant, aucune transaction historique. Seuls les joueurs et les bots peuvent créer un cours, dans les seuils.

### Gaps
- Je n'ai pas trouvé de source primaire validant un échantillonneur « O–H–L–C » exact. La référence théorique citée par Riedel est le compendium de Devroye, non consulté.
- Aucune donnée intrajournalière de la BVMT n'a été trouvée pour calibrer la forme du U tunisien. Les études intrajournalières BVMT existent mais n'ont pas été lues en détail. Une étude indique que le risque de liquidité représente environ 25 % du coût total supporté par un day trader sur les titres les plus actifs — voir la section 4.

---

## 3. Boucler le rejeu : couture, dividendes, divisions, période et vitesse

### Takeaway
Pour boucler sans saut, il faut enchaîner des rendements (log-returns ajustés des opérations sur titres) plutôt que des niveaux de prix, et redémarrer chaque boucle au dernier prix affiché. Les opérations sur titres doivent être traitées explicitement : la BVMT ajuste le cours de référence et annule les ordres en carnet lors des dividendes, divisions et détachements.

### Cited Findings
- **Opérations sur titres à la BVMT.** Une opération sur titres met automatiquement à jour le référentiel de la valeur et annule les ordres restant en carnet. Sont concernés notamment : la division ou le regroupement du nominal, la mise en paiement des dividendes, toute distribution, le détachement de droits, l'offre publique, le transfert de groupe ou de marché et la radiation — [Règlement de parquet BVMT 2023, art. 4.2.1–4.2.2](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
- **Cours de référence.** C'est le dernier cours coté de la séance précédente, « éventuellement ajusté d'une opération sur titre », ou le dernier cours indicatif. Celui-ci peut être le dernier seuil de réservation statique de la veille, ou un prix tenant compte d'une information pertinente (offre publique, introduction) — [Règlement de parquet 2023, art. 8.3](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
- **Nouvelles introductions.** Pendant les deux premières séances, la fourchette est de ±30 % autour du cours de référence, avec un seul fixing par séance — [Règlement de parquet 2023, art. 8.4.2](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
- **Durée d'une séance réelle.** Continu de 09h00 à 14h00 en horaire d'hiver, ou de 09h00 à 12h00 en horaire d'été. La pré-ouverture commence à 08h30 et le fixing de clôture a lieu à 14h05 (hiver) ou 12h05 (été) — [BVMT, Horaires](https://tunis-stockexchange.com/en/horaires)

### Inferences
Recommandations (synthèse personnelle).

- **Rendements enchaînés.** Stocker par instrument r_t = ln(C_t^adj / C_{t−1}^adj), où C^adj est corrigé des divisions et des dividendes. La boucle n°k reconstruit P_k(t) = P_aff_fin(k−1) · exp(Σ_{s≤t} r_s). Il n'y a ainsi aucune discontinuité à la couture, et les rapports intra-séance (O/C, H/C, L/C) sont conservés tels quels.
- **Dérive cumulée.** Si le TUNINDEX a fortement monté sur 2018–2026, chaque boucle multiplie le niveau d'autant, et les prix explosent après quelques boucles. Trois options :
  - (a) retirer la dérive moyenne : r_t − r̄, ce qui donne un rendement net nul sur la boucle ;
  - (b) alterner la boucle à l'endroit et en miroir (rendements négatifs) — attention, cela casse l'asymétrie réelle des krachs ;
  - (c) recoller par blocs de séances tirés au hasard (bootstrap par blocs).

  L'option (a) est la plus simple et la plus honnête à expliquer au jury.
- **Corrélation entre titres.** Pour qu'elle soit conservée, tous les instruments doivent boucler au même moment, sur le même calendrier.
- **Dividendes.** Deux choix cohérents :
  - (i) rejouer les prix bruts et créditer en cash le dividende aux porteurs le jour du détachement : le prix chute, mais le joueur est compensé. C'est le plus réaliste et le plus pédagogique.
  - (ii) rejouer une série ajustée et ne rien verser.

  Ne jamais rejouer le prix brut sans verser le dividende, sinon les porteurs subissent une perte artificielle. À chaque opération sur titres, annuler les ordres des joueurs en carnet, comme le fait la BVMT (art. 4.2).
- **Instruments introduits ou radiés en cours de période.** Désactiver l'instrument hors de sa fenêtre de vie dans chaque boucle (introduction, puis radiation), ou ne garder que les titres présents sur toute la période.
- **Vitesse.** Environ 8 ans × environ 250 séances ≈ 2 000 séances. À 1 séance = 10 minutes réelles, une boucle dure environ 333 h, soit à peu près 14 jours en continu. À 1 séance = 2 minutes, environ 67 h, soit à peu près 3 jours. Rendre la vitesse configurable par « salle » de jeu. Conserver les phases réelles même compressées : pré-ouverture, fixing d'ouverture, continu, fixing de clôture, négociation au dernier cours.

### Gaps
- La disponibilité, dans les données de l'utilisateur, d'un historique des dividendes et opérations sur titres BVMT 2018–2026 n'a pas été vérifiée. Sans lui, la série ajustée doit être reconstruite à partir des avis de la Bourse.
- Aucune littérature spécifique sur le « looping » de séries historiques dans les simulateurs pédagogiques n'a été trouvée. Ces recommandations sont des inférences.

---

## 4. Règles BVMT que la simulation doit respecter

### Takeaway
Les règles actuelles de la BVMT diffèrent de la consigne « ±3 % avec réservation, ±6 % maximum ». Le Règlement de parquet d'octobre 2023 et la page horaires prévoient, pour le marché principal en continu (groupe 11) :
- un seuil statique de ±6 % autour du cours de référence ;
- un seuil dynamique de ±2 % autour du dernier cours ;
- un seuil de ±4 % pendant les fixings ;
- une réservation de 10 minutes.

Les groupes au fixing (12 et 99) ont un seuil statique de ±4,5 %, et le marché alternatif ±15 %. Le pas de cotation est unique, à 0,010 TND. Un coupe-circuit sur le TUNINDEX suspend la cotation pendant 1 h à −3 % et jusqu'à la fin de la séance à −5 %. Les ±3 % / ±6,09 % correspondent à un ancien régime : un avis de 2021 affichait encore 3 %, 4,5 % et 6,09 %.

### Cited Findings
- **Horaires et seuils par groupe** (page officielle, deux tableaux : séance jusqu'à 12h00 en été, jusqu'à 14h00 en hiver) — [BVMT, Horaires](https://tunis-stockexchange.com/en/horaires)
  - **Groupe 11** (principal, continu) : pré-ouverture 08h30, continu de 09h00 à 14h00 (hiver) ou de 09h00 à 12h00 (été), fixing de clôture à 14h05 ou 12h05, négociation au dernier cours de 14h05 à 14h15 (ou de 12h05 à 12h15). Seuils : 4 % pendant le fixing, 2 % dynamique, 6 % statique. Réservation de 10 min ; en dernier cours, réservations dynamiques successives de 5, 3 puis 2 min.
  - **Groupe 12** (principal, fixing) : deux fixings, à 09h00 et 14h00 (ou 12h00 en été). Seuil statique de 4,5 %.
  - **Groupe 99** (principal, fixing) : un fixing à 12h00 (ou 10h00 en été). Seuil statique de 4,5 %.
  - **Marché alternatif** (groupes 52 et 95) : un fixing à 12h00 (ou 10h00). Seuil de 15 %.
  - **Obligations** (groupes 21 et 41 en continu, 22 et 42 au fixing), **sukuk** et **fonds de créance** : seuil statique de 10 %, réservation de 10 min pour les groupes en continu.
  - **Hors-cote** (groupe 13) : un fixing, seuil de 3 %.
  - **Règle générale** : si le seuil haut et le seuil bas sont égaux au cours de référence, le système les ajuste d'un pas de cotation.
  - **Blocs** : montant minimum de 1 000 000 TND (100 000 TND pour les lignes secondaires), écart maximal de 10 % par rapport au dernier cours (20 % si le montant atteint 10 × le minimum).
- **Version antérieure (2021).** Un avis de 2021 sur les horaires d'été listait pour les actions du marché principal 3 %, 4,5 % et 6,09 % — [BVMT, trading hours 17 mai 2021](https://www.bvmt.com.tn/sites/default/files/avis-decisions/trading-hours-17th-may-2021.pdf). Ce chiffre provient d'un extrait de recherche : le PDF n'a pas pu être ouvert, car le site bvmt.com.tn était injoignable.
- **Seuils statiques et dynamiques** (Règlement de parquet oct. 2023, art. 8.5) — [Règlement de parquet 2023](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
  - Les seuils statiques sont calculés par rapport au cours de référence de la journée.
  - Les seuils dynamiques sont calculés autour d'un prix de référence dynamique et sont eux-mêmes bornés par les seuils statiques.
  - En phase d'accumulation (pré-ouverture, pré-clôture, valeur réservée), les seuils dynamiques sont élargis par un coefficient d'expansion.
  - Le premier prix de référence dynamique est le cours d'ouverture (à défaut, le prix de la première exécution). Il est ensuite ajusté en permanence sur le dernier cours coté.
- **Réservation** (art. 8.5.1 et 4.3.2) — [même source](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
  - **Titres en continu** : un ordre qui provoquerait une réservation est exécuté partiellement aux prix situés à l'intérieur des seuils, et son solde est inscrit au carnet. Pendant la réservation, les ordres sont acceptés mais non exécutés. À la fin de la réservation, les ordres sont confrontés. Si aucun prix n'est possible dans les seuils statiques, la valeur reste réservée jusqu'à la séance suivante, avec un prix de clôture indicatif égal au seuil de réservation statique.
  - **Titres au fixing** : si le cours théorique sort des seuils, la valeur est réservée jusqu'au fixing suivant ou jusqu'à la séance suivante.
- **Coupe-circuit** (art. 3.7). Niveau 1 : si l'indice phare franchit −3 %, la cotation est suspendue 1 h et l'annulation des ordres est autorisée ; les valeurs réservées rouvrent 5 minutes après la reprise. Niveau 2 : à −5 %, la séance est suspendue pour le reste de la journée et le cours de clôture est le dernier cours coté — [Règlement de parquet 2023](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf). Le mécanisme a été déclenché les 28 et 29 juillet 2026 — [L'Économiste Maghrébin, 28/07/2026](https://www.leconomistemaghrebin.com/2026/07/28/bourse-de-tunis-le-tunindex-franchit-le-seuil-dalerte-la-cotation-interrompue-pendant-une-heure/) ; [L'Économiste Maghrébin, 29/07/2026](https://www.leconomistemaghrebin.com/2026/07/29/deuxieme-coup-arret-bourse-tunis/) ; [Business News](https://businessnews.com.tn/2026/07/28/bourse-de-tunis-la-cotation-suspendue-une-heure-apres-une-chute-de-plus-de-3-du-tunindex/1412151/)
- **Pas de cotation** (art. 8.1.4) : pas unique de 10 millimes (0,010 TND) pour les titres en dinars, de 0,01 % pour les titres cotés en pourcentage, et de 0,001 TND pour les blocs — [Règlement de parquet 2023](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf). Le pas des blocs a été révisé de 0,010 à 0,001 TND le 20 juin 2023 — [BVMT, actualité approbation règlement de parquet](https://bvmt.com.tn/sites/default/files/actualites/actualite-marche-approbation-des-nouvelles-dispositions-du-reglement-de-parquet-de-la-bourse-de.pdf)
- **Affectation au continu ou au fixing** (art. 8.2) — [Règlement de parquet 2023](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
  - Ne sont cotées en continu l'année N+1 que les valeurs ayant au moins 1 200 transactions du 01/12/N−1 au 30/11/N, avec au moins 300 transactions sur au moins deux trimestres.
  - Une valeur nouvellement introduite passe en continu si elle atteint 500 transactions sur 3 mois.
  - La Bourse peut aussi affecter au continu un titre doté d'un mécanisme de liquidité.
- **Types d'ordres** (art. 5.5–5.6) — [Règlement de parquet 2023](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
  - Ordres : à cours limité, au marché limité (exécuté à la meilleure limite opposée, solde transformé en ordre limité ; rejeté s'il n'y a pas de contrepartie), au marché (sans limite, exécuté aux prix successifs, solde conservé « au marché »), stop (à seuil de déclenchement, qui devient un ordre au marché, ou à plage de déclenchement, qui devient un ordre limité), et application (cross).
  - Modalités : quantité dévoilée (iceberg, au moins 100 titres et au moins 10 % de l'ordre), quantité minimale, Fill-or-Kill, Fill-and-Kill (IOC).
  - Validités : jour, et jusqu'à 365 jours au maximum.
  - Priorité d'exécution : prix, puis origine, puis temps.
  - Pendant la négociation au dernier cours, seuls les ordres limités au dernier cours coté sont acceptés.
- **Cours de clôture** (art. 3.3.4) : le dernier cours coté est celui du fixing de clôture ; à défaut, le dernier cours traité en continu ; à défaut, le cours de référence — [Règlement de parquet 2023](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
- **Teneurs de marché et apporteurs de liquidité** (art. 3.2.1) — [Règlement de parquet 2023](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)
  - Le teneur de marché s'engage à être présent à l'achat et à la vente, avec un spread maximal et une taille minimale.
  - L'apporteur de liquidité, un seul par titre, opère dans le cadre d'un contrat de liquidité.
- **Règlement-livraison** : J+3. Pour les négociations hors marché central, la séance de compensation a lieu à J+3 — [Règlement de parquet 2023](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf) ; cycle T+3 indiqué par [african-markets.com](https://www.african-markets.com/fr/bourse/bvmt/a-propos), source secondaire.
- **Liquidité tunisienne**
  - Les études BVMT utilisent la mesure de Liu (nombre de jours sans transaction, ajusté de la rotation, standardisé à 252 jours), car le spread moyen et le ratio d'Amihud ne sont pas calculables les jours sans transaction — [arXiv:1304.4852](https://arxiv.org/pdf/1304.4852)
  - Le ratio de « zero-return » prédit significativement la relation rendement–illiquidité sur les marchés émergents, dont la Tunisie — [DergiPark](https://dergipark.org.tr/en/download/article-file/362926)
  - Il existe une prime positive pour les titres à fort impact-prix et faible fréquence de transaction — [Loukil, Zayani & Omri 2010](https://econpapers.repec.org/RePEc:taf:macfem:v:3:y:2010:i:2:p:261-283)
  - Le risque de liquidité représente environ 25 % du coût total supporté par un day trader sur les titres les plus actifs — [DergiPark 362840](https://dergipark.org.tr/en/download/article-file/362840), cité via un résumé de recherche et non vérifié dans le texte intégral.

### Inferences
- **Moteur de règles par groupe.** Implémenter une table `GroupeCotation` (mode, horaires, seuil statique, seuil dynamique, seuil pendant le fixing, durée de réservation) et rattacher chaque instrument à un groupe. Pour la période 2018–2026, l'affectation continu/fixing a varié chaque année selon la règle des 1 200 transactions. À défaut de la liste historique, on peut l'approximer : nombre de jours avec volume non nul sur 12 mois glissants, puis seuil choisi pour reproduire la proportion réelle.
- **Les règles comme amortisseurs naturels de l'impact.** Les seuils dynamiques de ±2 %, la réservation de 10 minutes et la borne statique de ±6 % empêchent un joueur riche de faire « exploser » un titre illiquide. C'est un argument fort devant un jury : le réalisme réglementaire sert de garde-fou.
- **Coupe-circuit.** Calculer un TUNINDEX simulé à partir des prix affichés et appliquer l'art. 3.7. Comme les joueurs peuvent provoquer une baisse, on peut faire une démonstration pédagogique du coupe-circuit.
- **Ancien et nouveau régime.** Les ±6,09 % de 2021 correspondent à 1,03² − 1 = 6,09 %, c'est-à-dire deux paliers successifs de 3 %. Cela laisse penser que l'ancien régime fonctionnait par seuil de 3 % avec réservation, puis un second palier de 3 %. Dans les données historiques 2018–2023, les variations journalières seront donc bornées à environ 6,09 % pour le groupe continu. Pour rester cohérent avec les données rejouées, il vaut mieux appliquer le régime en vigueur à la date rejouée, ou bien systématiquement le régime actuel et le documenter.

### Gaps
- L'annexe du Règlement de parquet (tableau officiel des seuils et durées) n'était pas extractible en texte ; les valeurs proviennent de la page « Horaires » du site officiel.
- Les avis BVMT de 2018 à 2021 (régime 3 % / 6,09 %, durées de réservation de l'époque) n'ont pas pu être ouverts, le domaine bvmt.com.tn ne répondant pas.
- La méthodologie officielle du TUNINDEX (pondération par capitalisation flottante, plafonnement, base) n'a pas été recherchée ici.
- Les statistiques précises sur la part de jours à volume nul par titre à la BVMT n'ont pas été trouvées ; les calculer directement sur la base de données du projet.

---

## 5. Liquidité de fond : bots (zero-intelligence, teneurs de marché) pour que le carnet ne soit jamais vide

### Takeaway
Des agents « zero-intelligence », qui envoient des ordres aléatoires par processus de Poisson avec annulations, suffisent à reproduire beaucoup de propriétés statistiques d'un carnet (Farmer et al. 2005). Avec une contrainte budgétaire, ils produisent aussi une allocation quasi efficiente (Gode & Sunder 1993). En ajoutant un bot « teneur de marché » calqué sur les obligations BVMT (présence des deux côtés, spread maximal, taille minimale) et ancré sur le prix historique, on obtient un carnet toujours alimenté qui ramène naturellement le prix vers la trajectoire réelle, c'est-à-dire la résilience.

### Cited Findings
- **Modèle de Farmer, Patelli & Zovko** (PNAS 2005). Des agents « zero-intelligence » placent des ordres au hasard. La taille des ordres est constante. Les ordres limités non exécutés sont stockés dans le carnet et annulés selon un processus de Poisson de taux δ par unité de temps. Le modèle a été testé sur des données de la Bourse de Londres — [arXiv:cond-mat/0309233](https://arxiv.org/abs/cond-mat/0309233) ; [PMC548562](https://pmc.ncbi.nlm.nih.gov/articles/PMC548562)
- **Limite de ces modèles.** Ils prédisent assez bien les propriétés statistiques de long terme du carnet, mais mal les mouvements de prix — [arXiv:1512.03492](https://arxiv.org/pdf/1512.03492)
- **Gode & Sunder 1993.** Des programmes qui envoient des offres et des demandes aléatoires, mais qui ne peuvent ni acheter au-dessus de leur valeur ni vendre sous leur coût (la « discipline du marché »), donnent une efficience allocative proche de 100 % dans une double enchère. L'efficience vient donc largement de la structure du marché — [JPE 101(1), 1993](https://econpapers.repec.org/RePEc:ucp:jpolec:v:101:y:1993:i:1:p:119-37). Des critiques notent que cette contrainte impose en fait la rationalité individuelle et que les prix ne convergent pas toujours — [Purdue WP](https://Krannert.purdue.edu/research/working-papers-series/2007/1204.pdf) ; [arXiv:2103.11341](https://arxiv.org/pdf/2103.11341)
- **Profil de liquidité en V.** La liquidité latente forme un profil en V qui s'annule au prix courant et fait émerger la loi racine carrée. Si la durée du méta-ordre dépasse la durée de vie du carnet, l'impact redevient linéaire — [Tóth et al. 2011](https://arxiv.org/pdf/1105.1694)
- **ABIDES.** Il permet de simuler des dizaines de milliers d'agents qui interagissent avec un agent « exchange », avec des messages calqués sur les protocoles ITCH et OUCH du NASDAQ. Des agents de fond réagissent aux ordres expérimentaux — [arXiv:1904.12066](https://arxiv.org/pdf/1904.12066)
- **Teneurs de marché à la BVMT.** Obligations de présence à l'achat et à la vente, de spread maximal (en % ou en prix) et de taille minimale, fixées par contrat avec la Bourse — [Règlement de parquet 2023, art. 3.2.1.2](https://tunis-stockexchange.com/sites/default/files/documentation/reglement_de_parquet-_octobre_2023.pdf)

### Inferences
Conception proposée (synthèse personnelle).

- **Ancre.** Les bots cotent autour d'un « prix juste » F(t) = P_hist(t)·exp(D_perm(t)), et non autour du dernier prix. Ils consomment et reconstituent la déviation temporaire, ce qui implémente concrètement la résilience à la Obizhaeva–Wang.
- **Bot teneur de marché.** Une fois par pas de temps, il place une offre et une demande de taille q_MM autour de F(t), avec un demi-spread s/2. Le spread s est égal à max(2 ticks, k·σ_j/√N) : il est plus large pour les titres illiquides. Il imite les contrats de liquidité BVMT.
- **Bots ZI (Farmer et al.).** Paramètres par titre :
  - α : taux d'arrivée d'ordres limités par tick ;
  - μ : taux d'ordres au marché ;
  - δ : taux d'annulation.

  Prix limites tirés uniformément ou en exponentielle à une distance de 0 à K ticks de F(t). Calibrer μ·(taille moyenne)·(durée de la séance) ≈ V_j historique, pour que les bots reproduisent le volume réel. Les jours à volume nul, mettre μ = 0 : les bots fournissent seulement des limites, sans échanger entre eux.
- **Calibrer la profondeur pour que la loi racine carrée émerge** (inférence tirée du profil en V de Tóth et al.). Si la densité de liquidité à la distance relative x du prix est ρ(x) = L·|x| (en titres par unité de x), alors consommer Q titres déplace le prix de x tel que L·x²/2 = Q, soit x = √(2Q/L). Pour retrouver x = Y·σ·√(Q/V), il faut L = 2V/(Y²σ²). Discrétisation au tick : profondeur au niveau k ≈ L·x_k·Δx, avec x_k = k·tick/P et Δx = tick/P. Ainsi, le carnet de bots produit lui-même l'impact sans formule « plaquée ». La formule de la section 1 sert alors de vérification, ou de solution de repli si l'on n'implémente pas de carnet.
- **Budget des bots.** Leur imposer une contrainte « à la Gode–Sunder » : position et cash bornés, pas de vente à découvert. Ils ne peuvent alors pas absorber indéfiniment un joueur qui achète massivement, et le prix finit par réserver selon les règles BVMT.
- **Simplicité pour des étudiants.** Un carnet par instrument (TreeMap<prix, file FIFO> en Java, priorité prix puis temps comme à la BVMT, art. 6.2.2), des bots déclenchés par un ordonnanceur à pas fixe et des tirages de Poisson. Ne simuler les bots que pour les instruments ouverts par au moins un joueur, afin d'éviter 1 165 carnets actifs.

### Gaps
- Aucune valeur de α, μ ou δ propre à la BVMT n'a été trouvée. Il faut les calibrer sur les volumes et nombres de transactions de la base de données du projet.
- Le PDF de Farmer et al. n'a pas été lu en détail pour les valeurs numériques des paramètres sur la Bourse de Londres.
