# État des lieux des salles (22/12/2026)

Question posée : les trois salles tournent-elles sur le même moteur que le bureau (séances BVMT rejouées,
carnet latent, seuils, réservation, fixing, fiche `MarketProfile.TUNISIA`) ?

Réponse : **non, aucune**. Vérifié dans le code (`backend/.../rooms/`) et en direct sur l'API, avec une salle
Archive COVID et une salle Arena créées pour l'occasion.

## Ce que fait chaque salle aujourd'hui

| | Arena | Forecast | Archive |
|---|---|---|---|
| Idée | Trader sous fausses nouvelles et rumeurs | Scénario généré selon le point faible du joueur | Revivre une crise historique |
| Titres négociés | Les 7 fictifs (CTB, TEK, SFX…) ; les actions BVMT au cours du bureau | Les 7 fictifs | En théorie les actions BVMT à la date de la salle |
| Cours | Générateur fictif (marche aléatoire, paramètres choisis à la main) × un multiplicateur de salle | Générateur fictif, sans lien avec le scénario | Clôture du jour, une fois par jour simulé |
| Chocs | 20 modèles d'événements (±0,7 à ±2,1 %), toutes les 12 à 40 s, cumulés, bornés entre ×0,25 et ×4 | Événements écrits (« jour 3 : −2 % ») | Dates réelles de l'épisode (Lehman, COVID…) |
| Graphique | Cours du générateur | Courbe dessinée dans le navigateur, partant de 100 | Repères S&P 500 reliés par des droites |

## Suivi (22/12/2026)

- **Corrigées (salle Archive) : 1, 2, 3.** L'Archive rejoue 5 épisodes mesurés sur les vraies séances BVMT 2022-2026, avec le moteur du bureau. Seules les actions cotées à la date se négocient ; le graphique est la série BVMT de la séance. Voir `docs/CALIBRATION.md`, « Salles Archive ».
- **Corrigées (salle Arena) : 4, 5, 6.** Arena rejoue les vraies séances BVMT et n'a plus de titre fictif. Un choc est un déplacement du cours dans le moteur : les seuils restent autour de la référence, donc un choc au-delà de ± 2 % réserve le titre 10 min, puis il rouvre au cours déplacé. La fréquence, la taille, le sens et la persistance sont mesurés sur les sauts BVMT 2022-2026. Vérifié en direct : BT +4,24 % est réservé, puis rouvre à 5,225 DT au lieu de 5,01 DT. Un achat de 100 BT est exécuté à 5,24 DT et valorisé à 5,22 DT au classement. Voir `docs/CALIBRATION.md`, « Salles Arena ».
- **Corrigée (salle Forecast) : 7.** Forecast rejoue les vraies séances BVMT avec le moteur du bureau. Le phénomène du scénario (krach, saut, fausse nouvelle, mandat, marché calme) est mesuré et déplace les cours. Le graphique est le cours traité. Voir `docs/CALIBRATION.md`, « Salles Forecast ».
- **Reste : 8.** Les 7 fictifs gardent des paramètres non mesurés ; aucune salle ne les utilise plus.

## Incohérences constatées

1. **Archive : rien de tunisien n'est négociable.** Les épisodes sont des crises américaines ou mondiales
   (2008, 2011, 2018, COVID 2020, 2022, 2023). Nos actions BVMT n'ont de données qu'à partir de 2022 (85 actions) :
   en 2020, une seule action est en base. Vérifié : dans une salle COVID, acheter SFBT ou BIAT renvoie
   « aucun cours disponible ».
2. **Archive : deux époques mélangées.** Dans la même salle COVID (horloge au 19/02/2020), CTB se négocie au cours
   fictif d'aujourd'hui (39,187 DT au 22/12/2026).
3. **Archive : le graphique est le S&P 500 dessiné à la règle.** Il compte 12 repères pour COVID, reliés par des
   droites, et aucune série S&P n'est en base. Le joueur voit l'indice américain, mais il ne peut le négocier.
4. **Arena : un choc ne déclenche jamais les règles BVMT.** Le choc multiplie le cours *et* les seuils par le même
   facteur. Le titre n'atteint donc jamais son seuil : pas de réservation, pas de fixing de reprise. Vérifié : CTB
   vaut 39,187 DT, et ×0,975 = 38,207 DT, seuils compris. Les seuils mis à l'échelle sortent même de la grille de
   cotation (37,44975 DT).
5. **Arena : deux marchés côte à côte.** Les fictifs subissent les chocs, mais pas les actions BVMT. SFBT y vaut
   13,18 DT, exactement le cours du bureau.
6. **Arena : chocs sans calibrage.** Leur taille, leur rythme et le plafond ×4 sont choisis à la main, pas mesurés.
   Deux modèles visent OILX et EURT, qui ne sont pas négociables : ces chocs ne font rien.
7. **Forecast : le scénario ne bouge pas les prix.** « Jour 3 : −2 % » ne sert qu'au graphique du navigateur.
   Le cours réellement négocié vient du générateur fictif. Ce que le joueur voit n'est donc pas ce qu'il traite.
8. **Fictifs : paramètres non mesurés.** Le cours de départ, la dérive, la volatilité et le bêta des 7 fictifs
   sont fixés à la main. Par exemple, TEK a une volatilité de 2,4 % par jour. Ces chiffres ne sont mesurés sur
   aucune action.

Corrigé en passant : les messages d'erreur affichaient « n''est » au lieu de « n'est » (47 messages).

## Ce qui est déjà bon et qu'on garde

- **Pédagogie :** la vérification des sources dans Arena, l'anti-mémorisation de Forecast, le récit des crises
  dans Archive, l'économie de salle (points, crédit), le classement et le portefeuille d'équipe.
- **Reproductibilité :** les tirages de salle sont tous pilotés par la graine de la salle.
- **Pas de triche sur l'avenir :** la salle ne révèle aucun cours postérieur à son horloge.

## Ce que donnerait « brancher les salles sur le moteur »

| Salle | Proposition |
|---|---|
| Arena | Les actions BVMT rejouées remplacent les fictifs. Un choc = un déplacement D de toute la salle sur les titres visés. Le seuil de ±2 % et la réservation se déclenchent donc vraiment. La taille et la fréquence des chocs sont mesurées sur les grands écarts BVMT 2022-2026 |
| Forecast | Le scénario déplace réellement les cours BVMT (couche D). Le graphique affiche le cours traité |
| Archive | À choisir : (a) des épisodes tunisiens mesurés dans nos données 2022-2026, rejoués séance par séance avec les vraies règles ; (b) garder les crises mondiales, mais clairement présentées comme marché américain, ce qui demande des données S&P (section 5) |
| Fictifs | Retirés des salles, comme du bureau (ils restent aux missions d'apprentissage) |
