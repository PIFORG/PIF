# Turbos infinis BEST sur le CAC 40 : mesures du 23/12/2026

## Sources lues

- Brochure « Les Turbos Infinis BEST », BNP Paribas, janvier 2026 (produitsdebourse.bnpparibas.fr) :
  - prix d'un call = (cours − prix d'exercice) / parité + prime de risque de gap ; put symétrique ;
  - le prix d'exercice évolue chaque jour : K × (1 + coût de financement)^(jours / 360), coût = taux sans risque plus
    une marge (call) ou moins une marge (put) ;
  - barrière = prix d'exercice ; si elle est touchée, le turbo est désactivé et vaut 0 ;
  - la barrière peut être touchée en dehors des heures de cotation du turbo ;
  - les dividendes anticipés sont intégrés : le détachement n'a pas d'effet sur le prix du turbo ;
  - produit non éligible au PEA.
- Règlement délégué (UE) 2017/565, article 62 § 2 (EUR-Lex) : le prestataire qui tient le compte d'un client de détail
  l'informe quand la valeur d'un instrument à effet de levier a baissé de 10 % par rapport à sa valeur initiale, puis à
  chaque multiple de 10 %, au plus tard à la fin du jour ouvrable du franchissement (du jour ouvrable suivant si le
  seuil est franchi un jour non ouvrable).

## Cote relevée (Boursorama, 23/12/2026 vers 18 h 30, après la clôture du CAC à 8 355,68)

1 642 turbos infinis BEST sur le CAC 40 : Société Générale 413, Goldman Sachs 377, BNP Paribas 395, Vontobel 457
(calls et puts). 1 459 ont un achat et une vente affichés.

| Mesure | Résultat |
|---|---|
| Parité | 100 pour tous les produits lus (262 fiches) ; Vontobel l'écrit 0,01 |
| Fourchette | fixe en euros : 0,01 € (Goldman Sachs, Vontobel), 0,02 € (SG, BNP) ; p10 = p90 pour chaque émetteur ; médiane des 1 459 produits 0,01 € |
| Horaires du turbo | 8 h – 22 h (fiches SG et Vontobel) ; le CAC 40 n'est calculé que de 9 h à 17 h 30 |
| Grille d'émission | 5 points (SG : 8 240, 8 235, 8 230… à l'émission) |
| Distance des émissions récentes | 1,4 à 1,7 % du cours (SG, 22/12) |

**Prime de gap.** Pour un call, 100 × milieu + K = S + 100 g ; pour un put, K − 100 × milieu = S − 100 g. À même
distance d de la barrière, la différence des deux élimine le cours de référence S (inconnu après 17 h 30, l'émetteur
cotant sur le contrat à terme) : g(d) = (S_call − S_put) / 200, en euros par turbo. Médianes par tranche de distance :

| Distance | SG | BNP | GS | Vontobel | Médiane | en % du CAC (S ≈ 8 375) |
|---|---|---|---|---|---|---|
| < 2 % | 0,137 | – | – | 0,166 | 0,151 | 0,18 % |
| 2-3 % | 0,152 | – | 0,095 | 0,146 | 0,146 | 0,17 % |
| 3-5 % | 0,095 | 0,101 | 0,065 | 0,116 | 0,098 | 0,12 % |
| 5-8 % | 0,079 | 0,093 | 0,032 | 0,062 | 0,071 | 0,084 % |
| 8-12 % | 0,067 | 0,104 | 0,005 | 0,048 | 0,058 | 0,069 % |
| ≥ 12 % | 0,045-0,053 | 0,092-0,105 | ≈ 0 | 0,047-0,050 | 0,049 | 0,058 % |

Contrôle : Vontobel DE000BE8YX26 (call, K = 8 064,63) à 3,17 / 3,18 € pour un CAC indicatif de 8 372,46 : valeur
intrinsèque 3,078 €, prime 0,097 € à 3,67 % de distance.

**Financement.** Émissions SG sur la grille de 5 points, sans dividende entre-temps (CAC 40 GR) :
- émises le 22/12 : K / K₀ − 1 = 2,007 × 10⁻⁴ au 23/12 (1 jour) → 7,23 % par an (base 360) ;
- émises le 21/12 : 3,918 × 10⁻⁴ (2 jours) → 1,911 × 10⁻⁴ le 22/12 → 6,88 % ;
- Vontobel émis le 21/12 (8 063,18 pour 8 060) : 7,11 % ;
- put SG émis le 11/12 (8 379,71 pour 8 385, dividende de 0,24 point le 14/12) : taux du put −1,80 %.
Avec le €STR à 2,445 % : marges 4,78 %, 4,43 %, 4,66 % (calls) et 4,25 % (put). **Marge retenue : 4,55 %**, la
médiane. Limite : quatre émissions d'une seule semaine ; le prix d'émission est supposé sur la grille.

## Dividendes de l'indice (CAC 40 GR)

`measure_dividends.py` : D(t) = P(t−1) × GR(t) / GR(t−1) − P(t). 509 séances, 62 jours de détachement (D > 0,5 point),
aucun jour négatif, bruit médian 0,004 point. 2025 : 267,4 points (3,40 % du CAC moyen) ; 2026 : 251,3 points. Plus
gros jour : 05/05/2025, 36,1 points (0,47 %). Résultat : `cac40_dividend_points.csv`.

## Reproduire le relevé de la cote

Dans un onglet de boursorama.com, page de résultats `/bourse/produits-de-bourse/levier/turbos/resultats` filtrée sur
`turbos_filter[eUSIPACode]=infiniteTurbosBest`, `turbos_filter[strategy]=C|P`, `turbos_filter[issuer]=soge|goldman|bnp|vontobel`,
`turbos_filter[underlyingName][0]=CAC 40`, paramètre `page=1, 2…` jusqu'à une page sans produit nouveau ; colonnes
ISIN, barrière, achat, vente, levier. Fiches produit `/bourse/produits-de-bourse/cours/turbos-best/<préfixe><ISIN>/`
pour la date d'émission et la parité.
