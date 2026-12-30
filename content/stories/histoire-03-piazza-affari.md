# Brief vidéo : Saison 1, Histoire 3 « Piazza Affari » (v2, niveau avancé)

Projet : PIF MarketLab, simulateur de salle de marché
Niveau : **avancé** (dans l'appli : niveau « Commandant risque », compétence « Gestion du risque »)
Cadre : **Bourse de Milan** (Piazza Affari), montants en euros (€)
Langue :
- en français : Inès, Giulia et les textes lus ;
- **répliques italiennes courtes, accent italien**, sous-titrées en français ;
- Lorenzo parle français avec l'accent italien et passe à l'italien quand il tranche.

Notions :
- obligation d'État : relation taux / prix, spread, duration ;
- acheter la peur, pas le soulagement ;
- risque de nuit : un stop n'a pas de prix garanti ;
- chiffrer une nouvelle : perte en Bourse contre coût réel ;
- cohérence des comptes et fraude ;
- enchère de volatilité à Milan : pas de plafond journalier comme à Tunis.

**Ce qui rend ce niveau avancé** :
- Le spectateur doit **lire une obligation**, **chiffrer une nouvelle**, se méfier d'**un stop pendant la nuit** et **recouper deux chiffres** qui ne peuvent pas être vrais ensemble.
- Le piège : le réflexe « acheter la panique » paie en missions 1 et 4, puis coûte 6 643 € en mission 5.
- La mission 3 n'a pas de bon choix, seulement un moins mauvais. Même le meilleur parcours finit à −55 €.

**Ce qui est réel** : les cinq journées, les dates, les taux, les variations de cours et les montants (sources en section 9). Inès, Lorenzo, Giulia, Karim et Sami sont fictifs.
- On nomme les entreprises réelles (Intesa Sanpaolo, Parmalat), sans aucun logo.
- On ne montre ni ne nomme aucun responsable politique : on dit « le gouvernement », « le ministère », « la Commission européenne ».

**Place dans la saison** : histoire à thème autonome, l'Italie. L'Histoire 2 garde sa fin ouverte (l'annonce de la Bourse de Tunis arrêtée sera tenue par une prochaine histoire).

---

## 1. Règles de production

1. **Format** : 6 reels verticaux 9:16, **55 à 65 secondes**, de **105 à 165 mots lus par reel**, cartes comprises. Le reel 5, qui boucle deux missions, est le plus dense. On répartit le scénario sur 6 reels plutôt que de le couper.
2. **Cinq choix A/B** :
   - les reels 1 à 5 finissent chacun sur un choix ;
   - le reel 6 donne le dernier résultat et le verdict ;
   - chaque reel qui suit un choix montre la branche A, puis ⏪ REWIND (image qui recule et son de cassette), puis la branche B.
3. **Tout ce qui est écrit à l'écran est lu à voix haute** par un personnage déjà présent. Les dialogues, italien compris, gardent leurs sous-titres ; les lectures n'ont pas de sous-titre en double.
4. **Pas de mentions légales en bas d'écran.**
5. **Un seul gros chiffre à la fois.** Format français : « 3,1 % », « 0,89 € », « −6 643 € ». Les résultats du tableau sont arrondis à l'euro.
6. **Rappel de 3 secondes** au début des reels 2 à 6. Accroches toujours neutres.
7. **Le tableau du duel** (en haut à droite, hors des zones cachées par l'interface) :
   - **INÈS** et **LORENZO**, avec le résultat de la mission en cours ;
   - remis à 0 / 0 à chaque mission, avec l'étiquette « MISSION 1 » à « MISSION 5 » ;
   - le mot d'ordre claque au centre, puis rétrécit vers le coin.
8. **Fin de mission = tout est vendu** au dernier prix indiqué, frais compris.
9. **Le motif de la moka** (en haut à gauche, dans les 6 reels), la moka de Giulia :
   - **calme** : éteinte ;
   - **tension** : elle glougloute ;
   - **krach** : le café déborde ;
   - **fin de mission** : une tasse se remplit.
10. **Images clés** (une notion = une image) :
    - le **thermomètre SPREAD** ;
    - la **balançoire TAUX / PRIX** ;
    - le **parachute du stop**, qui s'ouvre bien plus bas que prévu ;
    - la **serviette en papier** de Giulia ;
    - le **scanner** du faux document.
11. **Bandeaux** :
    - « ENCHÈRE · 2 MIN » quand Giulia explique la règle de Milan (reel 4) ;
    - « SUSPENDUE » pour Parmalat (reel 6), qui revient plusieurs fois.
12. **Fin de chaque reel, sans bleu.** Les portails cyan et le fond bleu des Histoires 1 et 2 disparaissent.
    - **Écran du choix (reels 1 à 5)** :
      - deux espressos géants posés sur une nappe à carreaux rouges et blancs ;
      - la mousse de chaque tasse dessine la lettre : **A** en rouge brique, **B** en vert tram ;
      - Lorenzo fait le geste des doigts joints au-dessus des tasses.
    - **Carte finale (reel 6)** : voir la fin du reel 6.
    - **Musique de fin** : tarentelle à la mandoline, au tambourin et à l'accordéon, en 6/8, rapide.
13. **Style** : on garde le trait Sitcom Toon des Histoires 1 et 2 (même Inès), avec la palette « Milano » :
    - pierre grise de Palazzo Mezzanotte, siège de la Bourse ;
    - jaune ocre des façades ;
    - vert des trams ;
    - rouge brique ;
    - noir du café.

    **Musique** : originale, en mode majeur, autour de 108 BPM : mandoline en pizzicato, contrebasse, petit motif d'accordéon. La tarentelle est réservée aux fins de reel.
14. **Voix** (outils déjà utilisés, voix edge-tts) :
    - **Lorenzo** : `it-IT-GiuseppeMultilingualNeural`. Il parle un français naturel avec l'accent italien, et ses répliques en italien.
    - **Giulia** : mots italiens avec `it-IT-IsabellaNeural`. Ses phrases en français sont à tester au reel 1 avec `it-IT-IsabellaNeural` ou `it-IT-ElsaNeural`, pour l'accent. Si c'est trop difficile à comprendre, voix française pour le français et Isabella pour les mots italiens.
    - **Inès, Karim et Sami** : mêmes voix que les Histoires 1 et 2.
15. **Personnages** (à copier mot pour mot dans chaque prompt) :
    - **Inès** : 22 ans, cheveux bruns attachés, veste bleu marine, badge autour du cou. Curieuse, un peu impulsive.
    - **Lorenzo** : 25 ans, Milanais, arrivé sur le desk la même semaine qu'Inès. Costume beige cintré, lunettes de soleil relevées sur la tête, cheveux gominés, une minuscule tasse d'espresso toujours à la main. Parle avec les mains (le geste des doigts joints). Rapide, charmeur, très sûr de lui.
    - **Giulia** : 52 ans, responsable du desk, cheveux gris courts, lunettes rondes, foulard vert, sa moka à portée de main. Ironique, précise. Dit « Allora » avant d'expliquer.
    - **Karim** : 45 ans, mentor d'Inès, chemise blanche, lunettes, thé à la menthe. N'apparaît qu'au téléphone.
    - **Sami** : l'ami d'Inès qui « trade sur son téléphone ». N'apparaît que via ses stories.

---

## 2. Cadre de l'histoire

- Karim envoie Inès une semaine à Milan, sur le desk de Giulia, à deux pas de Piazza Affari. Lorenzo vient d'y arriver : un nouveau rival.
- **Le simulateur de Giulia ne prend pas de chiffres inventés** : il rejoue de vraies journées de la Bourse italienne, sans dire lesquelles à l'avance.
  - **Cinq missions**, chacune avec **10 000 €**.
  - Le meilleur total gagne.
- **Le fil rouge** : un État, puis une banque, puis une entreprise aux comptes certifiés. « Du plus solide au plus fragile… en apparence. »

| Mission | Vraie journée | Question |
|---|---|---|
| 1 | 29 mai 2018 | Acheter la peur ? |
| 2 | 1er juin 2018 | Acheter le soulagement ? |
| 3 | 7 août 2023, 20h | Garder son stop pendant la nuit ? |
| 4 | 8 août 2023, 17h29 | Acheter une panique qu'on peut chiffrer ? |
| 5 | 18 décembre 2003 | Acheter une panique qu'on ne peut pas chiffrer ? |

- **Règle réelle de Milan** :
  - pas de plafond journalier comme à Tunis ;
  - quand un prix s'écarte trop d'un coup, l'action passe en **enchère de volatilité de 2 minutes**, puis la cotation reprend ;
  - cotation en continu de 9h00 à 17h30 ;
  - une action peut donc perdre beaucoup en une séance : Parmalat a perdu 66,32 % le 19 décembre 2003.
- **Hypothèses du simulateur** :
  - frais de **0,1 %** à chaque achat et à chaque vente ;
  - **BTP à 10 ans** : un point de taux en plus fait perdre environ **8,5 %** au prix (duration modifiée 8,5), et l'obligation rapporte son taux au jour le jour ;
  - **position déjà en portefeuille** (mission 3) : seuls les frais de vente comptent.

---

## 3. Reel 1 : « Lo spread » (≈ 60 s)

**0 à 3 s, accroche** : Piazza Affari, Palazzo Mezzanotte. Inès lit : « Milan. Niveau avancé. »

**3 à 7 s** : Karim, au téléphone, son thé à la main : « Une semaine chez Giulia. Ton rival est déjà arrivé. »

**7 à 14 s** : Lorenzo pose sa tasse et fait le geste des doigts joints.
- Lorenzo : « Ciao ! Lorenzo, il nuovo. » Sous-titre : « Salut ! Lorenzo, le nouveau. »
- Puis, en français avec l'accent : « Ici, les chiffres sont vrais. »

**14 à 21 s** : Giulia, la moka à la main : « Allora. Le simulateur rejoue de vraies journées. Cinq missions. » Le mot d'ordre « MISSION 1 » claque ; Giulia lit : « Inès, zéro. Lorenzo, zéro. »

**21 à 38 s, 29 mai 2018**
- Carte lue par Inès : « 29 mai 2018. »
- Giulia : « Pas de gouvernement. On parle de sortir de l'euro. »
- Le thermomètre SPREAD monte. Inès lit : « Spread : 115 fin avril… 300 aujourd'hui. »
- Giulia : « Ce que l'Italie paie de plus que l'Allemagne pour emprunter. Le thermomètre de la peur. »
- La balançoire TAUX / PRIX. Giulia : « Un point de taux en plus, et un BTP à dix ans perd environ 8,5 %. » Inès : « Là, il rapporte plus de 3 %. »

**38 à 44 s** : Lorenzo clique « Acheter ». Lorenzo : « Compro quando tutti hanno paura. » Sous-titre : « J'achète quand tout le monde a peur. »

**44 à 60 s, choix**
- Giulia : « Trente-deux parcours. Un seul bat Lorenzo. Tu fais quoi ? »
- Inès lit les cartes :
  - **A** : « J'achète 10 000 € de BTP à dix ans : plus de 3 %, la peur est déjà dans le prix. »
  - **B** : « J'attends un gouvernement : le spread peut encore monter. »
- Écran des espressos, tarentelle. « Commente A ou B 👇 »

---

## 4. Reel 2 : « Le soulagement » (≈ 60 s)

**0 à 3 s, rappel** : « Précédemment : le spread dépasse 300. Lorenzo achète. »

**3 à 14 s, branche A**
- Inès achète à 3,1 %. Carte « Vendredi 1er juin » : le gouvernement prête serment, le taux tombe à 2,63 %.
- La balançoire bascule, la moka se calme. Inès revend tout.
- Tableau : **INÈS +399 / LORENZO +399**. Lorenzo : « Pareggio ! » Sous-titre : « Égalité ! »

**14 à 16 s, ⏪ REWIND**

**16 à 23 s, branche B** : Inès attend. Le gouvernement est formé… le rebond est passé. Tableau : **INÈS 0 / LORENZO +399**.

**23 à 31 s, leçon** : Giulia : « Tu as été payée pour avoir peur à la place des autres. À une condition : que le pays rembourse. La Grèce, en 2012, a effacé plus de la moitié de sa dette privée. »

**31 à 47 s, mission 2**
- Le mot d'ordre « MISSION 2 » claque. Carte « 1er juin 2018 ».
- Le thermomètre redescend ; Inès lit : « Spread : 225. »
- Story de Sami : « L'Italie est sauvée ! »
- Lorenzo range son téléphone : « In autunno arriva la manovra. » Sous-titre : « À l'automne, il y a le budget. »

**47 à 60 s, choix**
- Giulia : « Tout le monde est soulagé. Tu fais quoi ? »
- Inès lit les cartes :
  - **A** : « J'achète 10 000 € de BTP à dix ans : le pire est passé. »
  - **B** : « J'attends le budget de l'automne : le soulagement peut ne pas durer. »
- Écran des espressos. « Commente A ou B 👇 »

---

## 5. Reel 3 : « Le budget » (≈ 60 s)

**0 à 3 s, rappel** : « Précédemment : le gouvernement est formé. Tout le monde est soulagé. »

**3 à 14 s, branche A**
- Inès achète à 2,63 %. Le calendrier s'effeuille jusqu'à la carte « 23 octobre 2018 ».
- Giulia : « La Commission européenne rejette le budget italien. Du jamais-vu. »
- La moka déborde. Inès lit : « Taux : 3,59 %. Spread : 318. » Elle revend tout.
- Tableau : **INÈS −732 / LORENZO 0**.

**14 à 16 s, ⏪ REWIND**

**16 à 21 s, branche B** : Inès attend. Tableau : **INÈS 0 / LORENZO 0**. Lorenzo, à lui-même : « Te l'avevo detto. » Sous-titre : « Je te l'avais dit. »

**21 à 28 s, leçon**
- Giulia : « Acheter la peur, oui. Acheter le soulagement, c'est payer le prix de ceux qui sont rassurés. »
- Texte lu par Inès : « Quand le taux monte, le prix baisse. Le spread mesure la peur. »

**28 à 46 s, mission 3**
- Le mot d'ordre « MISSION 3 » claque. Carte « 7 août 2023, 20h ».
- Giulia : « Le simulateur te confie 10 000 € d'actions Intesa Sanpaolo, une grande banque. Avec un stop à −5 %. »
- Le téléphone de Giulia vibre ; elle lit l'alerte : « Le gouvernement taxe à 40 % les surprofits des banques. »
- Inès : « Et la Bourse est fermée jusqu'à demain 9h. »
- Lorenzo tapote son écran : « Lo stop mi protegge. » Sous-titre : « Le stop me protège. »

**46 à 60 s, choix**
- Giulia : « Lundi soir. Tu fais quoi ? »
- Inès lit les cartes :
  - **A** : « Je garde mon stop à −5 % : il limitera la casse. »
  - **B** : « J'annule le stop et je garde : je déciderai quand j'en saurai plus. »
- Écran des espressos. « Commente A ou B 👇 »

---

## 6. Reel 4 : « La nuit » (≈ 60 s)

**0 à 3 s, rappel** : « Précédemment : une taxe surprise, annoncée Bourse fermée. »

**3 à 10 s, scène commune**
- Carte « Mardi, 9h00 », lue par Inès. Elle lit : « Intesa ouvre à −8 %. »
- Giulia montre le bandeau « ENCHÈRE · 2 MIN » : « À Milan, pas de plafond : deux minutes d'enchère, et ça repart. »

**10 à 20 s, branche A**
- Le parachute du stop s'ouvre bien plus bas que prévu.
- Giulia : « Ton stop devient un ordre au marché : il part au premier prix. Pas à −5 %. À −8 %. »
- Tableau : **INÈS −810 / LORENZO −810**. Lorenzo : « Mamma mia… »

**20 à 22 s, ⏪ REWIND**

**22 à 28 s, branche B**
- Inès a annulé son stop. Mardi, clôture : −8,7 %.
- Inès : « Je suis toujours dedans… » Tableau : **INÈS … / LORENZO −810**. Le résultat d'Inès arrive au prochain épisode.

**28 à 45 s, mission 4**
- Le mot d'ordre « MISSION 4 » claque. Carte « Mardi, 17h29 ».
- Inès lit : « Les banques ont perdu 9 milliards en Bourse aujourd'hui. »
- Giulia griffonne sur une serviette et la lit : « Taxe estimée : 4,9 milliards. »
- Bulle de Giulia : « La Bourse a effacé presque deux fois la taxe. »
- Lorenzo achète d'un geste : « Andiamo ! » Sous-titre : « On y va ! »

**45 à 60 s, choix**
- Giulia : « Dernière minute avant la clôture. Tu fais quoi ? »
- Inès lit les cartes :
  - **A** : « J'achète 10 000 € d'Intesa maintenant : la Bourse a effacé presque deux fois la taxe. »
  - **B** : « J'attends le texte officiel : un gouvernement peut encore durcir sa taxe. »
- Écran des espressos. « Commente A ou B 👇 »

---

## 7. Reel 5 : « La note du soir » (≈ 65 s)

**0 à 3 s, rappel** : « Précédemment : les banques perdent 9 milliards. Lorenzo achète à la clôture. »

**3 à 10 s, scène commune**
- Carte « Mardi soir ». Giulia lit la note du ministère : « La taxe ne pourra pas dépasser 0,1 % du total de l'actif. »
- Giulia barre sa serviette : « 4,9 milliards… plutôt 2,5. »
- Carte « Mercredi » : Intesa reprend **+2,33 %**.

**10 à 17 s, fin de la mission 3 (branche B du reel 4)**
- Inès revend. Tableau : **INÈS −667 / LORENZO −810**.
- Inès : « J'ai perdu moins… mais j'ai eu de la chance. »
- Giulia : « Contre un trou de nuit, ton vrai stop, c'est la taille de ta position. »

**17 à 24 s, mission 4, branche A** : Inès a acheté à 17h29 : +2,33 %. Tableau : **INÈS +213 / LORENZO +213**.

**24 à 26 s, ⏪ REWIND**

**26 à 31 s, branche B** : Inès attend le texte… le rebond est passé. Tableau : **INÈS 0 / LORENZO +213**.

**31 à 38 s, leçon** : Giulia : « Une nouvelle, ça se chiffre. Et en octobre, la loi a permis de ne rien payer en mettant la somme en réserve. Intesa n'a rien versé à l'État. »

**38 à 52 s, mission 5**
- Le mot d'ordre « MISSION 5 » claque. Carte « 18 décembre 2003 ».
- Des briques de lait et de jus défilent, sans logo. Giulia : « Parmalat. Du lait, des jus, une multinationale de Parme. »
- Inès lit :
  - « Novembre : 4,2 milliards de liquidités. »
  - « 8 décembre : obligation de 150 millions, non remboursée. »
  - « L'action : 0,89 €. »
- Story de Sami : « C'est donné 😎 »
- Lorenzo pose sa tasse et ne dit rien.

**52 à 65 s, choix**
- Giulia : « 18 décembre, à la clôture. Tu fais quoi ? »
- Inès lit les cartes :
  - **A** : « J'achète 10 000 € de Parmalat à 0,89 € : avec 4 milliards en caisse, c'est un simple retard. »
  - **B** : « Je n'achète pas : 4 milliards en caisse, et pas 150 millions ? Un des deux chiffres est faux. »
- Écran des espressos. « Commente A ou B 👇 Dernier épisode demain. »

---

## 8. Reel 6 : « Le trou » (≈ 65 s, final)

**0 à 3 s, rappel** : « Précédemment : 4,2 milliards annoncés, 150 millions non remboursés. »

**3 à 12 s, scène commune**
- Carte « 19 décembre 2003 ». Giulia lit la lettre de la banque américaine : « Le compte de 3,95 milliards n'existe pas. Le document était un faux. »
- Le scanner : une feuille entre, une fausse attestation sort.
- Le bandeau « SUSPENDUE » claque une fois, deux fois, dix fois. La moka déborde.
- Inès lit : « 0,30 €. −66 % en une séance. »

**12 à 20 s, branche A**
- Inès avait acheté à 0,89 €. Tableau : **INÈS −6 643 / LORENZO 0**.
- On découvre que Lorenzo n'a rien acheté. Il baisse les yeux : « Mio nonno aveva i bond Parmalat. » Sous-titre : « Mon grand-père avait des obligations Parmalat. »

**20 à 22 s, ⏪ REWIND**

**22 à 28 s, branche B**
- Tableau : **INÈS 0 / LORENZO 0**.
- Inès lit : « 24 décembre : faillite. Un trou de 14 milliards. 80 000 épargnants. »

**28 à 34 s, leçon** : Giulia : « Quatre milliards en caisse, et pas cent cinquante millions ? Quand deux chiffres ne tiennent pas ensemble, l'un des deux est faux. »

**34 à 42 s, les 3 règles** (une par tasse qui se remplit, lues par Giulia)
1. « Achète la peur, pas le soulagement. Et seulement si le pays rembourse. »
2. « Un stop n'a pas de prix garanti. Une panique, ça se chiffre. »
3. « Deux chiffres incompatibles : l'un des deux est faux. »

**42 à 50 s, le verdict**
- Le tableau du duel s'agrandit au centre. Giulia lit : « Lorenzo : −199 € sur cinq missions. Un seul parcours le bat. Indice : même lui ne gagne pas d'argent. »
- Inès : « Commente tes 5 lettres. »

**50 à 65 s, carte finale italienne** (sans bleu, sur la tarentelle)
- Fond en trois bandes, vert, blanc et rouge, sur une nappe à carreaux.
- La moka de Giulia fait « pop » comme un bouchon de prosecco.
- La phrase finale s'écrit en spaghettis dans une assiette, et Inès la lit : « Entraîne-toi sans risque dans nos simulateurs. »
- Lorenzo fait le geste des doigts joints : « Perfetto ! » Un pigeon de Piazza Affari lui vole son cornetto ; il crie : « Ma dai ! » Sous-titres : « Parfait ! », puis « Non mais ! ».
- Karim, au téléphone, lève son thé à la menthe.

---

## 9. Récap des chiffres (vérification de cohérence)

**Hypothèses** : 10 000 € par mission, frais de 0,1 % à l'achat et à la vente. Tout est revendu en fin de mission au dernier prix indiqué. En mission 3, la position est déjà en portefeuille : seuls les frais de vente comptent.

| Mission | Situation réelle | A | B | Lorenzo |
|---|---|---|---|---|
| 1 · 29 mai 2018 | BTP à 10 ans à environ 3,12 % à la clôture (3,02 % le 30, après −10 points de base) ; 2,63 % le 1er juin, quand le gouvernement prête serment. | achat à 3,12 %, revente à 2,63 % : prix +4,165 %, intérêts de 3 jours +0,026 %, frais 20,42 €. **+398,65 €** | n'achète pas : **0 €** | A : **+398,65 €** |
| 2 · 1er juin 2018 | Taux à 2,63 %, spread à 225. Le 23 octobre 2018, la Commission rejette le budget : taux à 3,59 %, spread à 318. | achat à 2,63 %, revente à 3,59 % : prix −8,16 %, intérêts de 144 jours +1,04 %, frais 19,28 €. **−731,53 €** | attend : **0 €** | B : **0 €** |
| 3 · 7-9 août 2023 | Taxe de 40 % annoncée le lundi soir. Mardi : Intesa ouvre à −8,01 % et clôture à −8,7 %. Mardi soir : plafond à 0,1 % de l'actif. Mercredi : +2,33 %. | le stop part à l'ouverture, à −8,01 % : 9 199 €, frais de vente 9,20 €. **−810,20 €** | garde jusqu'à mercredi : 0,913 × 1,0233 = −6,57 %, frais 9,34 €. **−666,61 €** | A : **−810,20 €** |
| 4 · 8-9 août 2023 | Les banques perdent environ 9 milliards en Bourse ; la taxe était estimée à 4,9 milliards, puis à 2,5 après le plafond. | achat mardi à la clôture, revente mercredi : +2,33 %, frais 20,23 €. **+212,77 €** | attend le texte : **0 €** | A : **+212,77 €** |
| 5 · 18-19 décembre 2003 | 4,2 milliards de liquidités annoncés en novembre ; obligation de 150 millions non remboursée le 8 décembre. Clôture du 18 vers 0,89 € (0,30 ÷ (1 − 0,6632) = 0,8907). Le 19 : 0,30 €, −66,32 %. | achat à 0,89 €, revente à 0,30 € : 3 370,79 €, frais 13,37 €. **−6 642,58 €** | n'achète pas : **0 €** | B : **0 €** |

**Total de Lorenzo** (parcours ABAAB) : 398,65 + 0 − 810,20 + 212,77 + 0 = **−198,79 €**

**Les 32 parcours** (lettres dans l'ordre des missions, pour répondre aux commentaires) :

| Parcours | Total | Contre Lorenzo |
|---|---|---|
| **ABBAB** | **−55,20 €** | **devant (le seul)** |
| ABAAB | −198,79 € | parcours de Lorenzo |
| ABBBB | −267,97 € | derrière |
| ABABB | −411,55 € | derrière |
| BBBAB | −453,85 € | derrière |
| BBAAB | −597,43 € | derrière |
| BBBBB | −666,61 € | derrière |
| AABAB | −786,73 € | derrière |
| BBABB | −810,20 € | derrière |
| AAAAB | −930,32 € | derrière |
| AABBB | −999,50 € | derrière |
| AAABB | −1 143,08 € | derrière |
| BABAB | −1 185,38 € | derrière |
| BAAAB | −1 328,96 € | derrière |
| BABBB | −1 398,14 € | derrière |
| BAABB | −1 541,73 € | derrière |
| ABBAA | −6 697,79 € | derrière |
| ABAAA | −6 841,37 € | derrière |
| ABBBA | −6 910,55 € | derrière |
| ABABA | −7 054,14 € | derrière |
| BBBAA | −7 096,43 € | derrière |
| BBAAA | −7 240,02 € | derrière |
| BBBBA | −7 309,20 € | derrière |
| AABAA | −7 429,31 € | derrière |
| BBABA | −7 452,78 € | derrière |
| AAAAA | −7 572,90 € | derrière |
| AABBA | −7 642,08 € | derrière |
| AAABA | −7 785,67 € | derrière |
| BABAA | −7 827,96 € | derrière |
| BAAAA | −7 971,55 € | derrière |
| BABBA | −8 040,73 € | derrière |
| BAABA | −8 184,31 € | derrière |

**Le parcours gagnant ABBAB** : acheter la peur (1), pas le soulagement (2), ne pas se fier au stop la nuit (3), acheter la panique qu'on peut chiffrer (4), fuir celle qu'on ne peut pas chiffrer (5).

**Contrôles** :
- 9 ÷ 4,9 = 1,84 : « presque deux fois la taxe ».
- Intesa : taxe d'environ 797 millions, remplacée par environ 1 991 millions de réserve (2,5 fois) ; rien versé à l'État.
- La clôture du BTP le 29 mai est déduite de la baisse du 30 (3,02 % + 0,10). D'autres sources donnent 3,18 %. Avec ce chiffre, Lorenzo et les parcours en A pour la mission 1 gagnent environ 50 € de plus, et le classement ne change pas.
- Le prix de Parmalat le 18 décembre est déduit de la baisse de −66,32 % jusqu'à 0,30 € le 19 ; aucune source ne donne la clôture du 9 décembre.
- On ne prétend pas qu'Intesa est passée en enchère de volatilité le 8 août : le bandeau sert seulement à expliquer la règle.

**Sources des faits réels** :
- Mai-juin 2018 :
  - [Reuters via Investing.com : pire séance depuis plus de 25 ans](https://investing.com/news/stock-market-news/italian-bonds-suffer-worst-day-in-more-than-25-years-1465772) ;
  - [ANSA : spread à 300](https://www.ansa.it/english/news/politics/2018/05/29/spread-hits-300-points_c440aff0-1540-4ee4-987f-cdadfea810db.html) ;
  - [RTÉ, 30 mai 2018](https://www.rte.ie/news/business/2018/0530/967067-degree-of-calm-returns-to-italys-rattled-bond-market) ;
  - [Bloomberg, 1er juin 2018 : 2,63 %, spread à 225](https://www.bloombergquint.com/onweb/2018/06/01/italy-bonds-gain-as-populists-take-power-but-skepticism-lingers) ;
  - Grèce : accord d'échange de dette privée (PSI) de mars 2012, décote nominale de 53,5 %.
- Octobre 2018 :
  - [ANSA, 23 octobre : clôture à 318 points, taux à 3,59 %](https://www.ansa.it/english/news/business/2018/10/23/spread-closes-on-318_5284026f-a60e-4dc8-ad88-1962cd970f9a.html) ;
  - [CNBC : l'UE rejette le budget italien](https://www.cnbc.com/2018/10/23/eu-rejects-italys-budget-plan-for-2019.html) ;
  - [BNN Bloomberg : rappel à l'ordre sans précédent](https://www.bnnbloomberg.ca/eu-hands-italy-unprecedented-budget-rebuke-for-breaching-rules-1.1156666).
- Août 2023 :
  - [CNBC](https://www.cnbc.com/2023/08/08/italian-bank-shares-tank-after-government-surprises-with-windfall-tax.html) ;
  - [Bloomberg Tax : environ 9 milliards effacés](https://news.bloombergtax.com/daily-tax-report-international/italys-new-tax-wipes-out-11-billion-from-market-value-of-banks) ;
  - [Bloomberg : plafond à 0,1 %](https://www.bloomberg.com/news/articles/2023-08-08/italy-says-new-windfall-tax-can-t-exceed-0-1-of-a-bank-s-assets) ;
  - [ANSA, 9 août](https://ansa.it/english/newswire/english_service/2023/08/09/bank-stocks-recover-on-windfall-tax-clarification_f2341406-9dc5-4e97-ba48-0c46db9a070f.html) ;
  - [FinanzaOnline, clôture du 9 août](https://www.finanzaonline.com/?p=722813) ;
  - [Intesa Sanpaolo, octobre 2023](https://group.intesasanpaolo.com/en/investor-relations/press-releases/2023/10/202310-axsoc-uk) ;
  - [ANSA : les banques n'ont pas payé](https://ansa.it/english/news/business/2023/11/09/banks-opt-out-of-windfall-tax-put-funds-into-reserve_0a9d7b33-31e7-40d8-9dcd-7b8fef3c190c.html).
- Décembre 2003 :
  - [SEC, plainte contre Parmalat](https://www.sec.gov/litigation/litreleases/lr18527.htm) ;
  - [Risk.net](https://www.risk.net/node/1500033) ;
  - [L'Unità, 14 décembre 2003](https://archivio.unita.news/assets/main/2003/12/14/page_013.pdf) ;
  - [L'Unità, 20 décembre 2003](https://archivio.unita.news/assets/main/2003/12/20/page_003.pdf) ;
  - [AGI : 80 000 épargnants](https://www.agi.it/economia/news/2022-01-01/ascesa-caduta-calisto-tanzi-invento-parmalat-15088084/) ;
  - [Wikipédia, chronologie](https://en.wikipedia.org/wiki/Parmalat_bankruptcy_timeline).
- Règle de Milan : [Borsa Italiana, paramètres d'écart](https://www.borsaitaliana.it/etf/perintermediari/parametridiscostamento/parametridiscostamento.htm).
