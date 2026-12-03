# ÉCHO — Évaluation

## Nature des « modèles » utilisés par ÉCHO

| Composant | Nature | Rôle dans ÉCHO |
|---|---|---|
| `EchoIntentRouter` | règles déterministes (pas d'apprentissage) | compréhension de la question |
| `market-return-gbm`, `market-return-linear` (`AiModelRegistry`) | régresseurs entraînés sur série **synthétique** | expliqués (R², RMSE vs naïf, importance par permutation), jamais présentés comme prévision réelle |
| Moteur de stress (Shapley exact) | calcul déterministe + émulateur GBM | contributions de facteurs (association, pas causalité) |
| Lexique de sentiment | règles | non utilisé pour décider d'une alerte |

## Banc d'évaluation automatisé

| Suite | Contenu | Résultat (2026-11-20) |
|---|---|---|
| `EchoIntentRouterTest` | 27 questions du cahier des charges → intention attendue ; entités ; acronymes ≠ tickers ; contexte de page sans choix arbitraire ; validation du ticket | 33/33 ✅ |
| `EchoDatabaseTest` (`@Tag("database")`, `pif_test`) | performance sourcée = equity du moteur (±1 TND) ; suite conversationnelle (vente moitié → avant/après) ; pré-trade concentration + aucun ordre ; rejet moteur fonds insuffisants ; mémoire consentie + bilan ; alertes calculées/dédupliquées/ignorées ; isolation 2 utilisateurs ; choc 10 % = −10 % des positions (±0,05) ; notion ; prévision `MODEL` ; crise sans entrepôt → `NO_DATA` sans graphique ; instrument inconnu → `NO_DATA` ; mission absente → `NO_DATA` | 7/7 ✅ |
| `echo.spec.ts` (Angular) | mapping module ; formatage sans invention (`Indisponible`) ; badges de nature, flags, scénario hypothétique ; pas de graphique < 2 points ; voix muette sans consentement ; jamais pendant FinStories ; `stop()` n'annule que la voix d'ÉCHO | 7/7 ✅ |
| `journeys-echo.spec.ts` (Playwright) | P1, P3, P4, P5, P10, P11, P12, mobile | écrit ; **non exécuté** (voir ACCEPTANCE) |

## Propriétés vérifiées

- Données manquantes → `NO_DATA`/`PARTIAL` + `limitations` (jamais de valeur fabriquée).
- Données anciennes → « dernière clôture disponible au … », `dataAsOf`.
- Historique / modèle / simulation / hypothèse séparés par `evidence[].kind`.
- Biais : aucune émotion attribuée ; le bilan intention/résultat ne s'appuie que sur des mesures (positions effectives, poids, secteur, prix) et rappelle qu'un résultat ne juge pas une décision.

## Banc d'évaluation du classifieur d'intention (2026-11-21)

But : comparer, sur la **reconnaissance d'intention**, trois stratégies déterministes/LLM — sans jamais changer la façon dont ÉCHO répond (les chiffres viennent toujours des moteurs). Jeu de test : **~95 questions françaises étiquetées** (`apps/api/src/test/resources/echo/eval-fr.csv`) couvrant formulations directes, paraphrases, fautes de frappe, questions mixtes, tentatives d'injection, ordres impératifs et hors-périmètre. Harnais reproductible : `EchoIntentEvalTest` (colonnes 1–2 toujours exécutées ; colonne Ollama via `./mvnw -o -B test -Dtest=EchoIntentEvalTest -Decho.eval.ollama=1`).

Colonnes : **router** = `EchoIntentRouter` (règles) · **router + synonymes + fuzzy** = `FuzzyIntentRouter` (dictionnaire de synonymes + correction de fautes par distance de Levenshtein bornée) · **ollama** = `llama3.1:8b` via `OllamaIntentClassifier` (le modèle ne choisit que l'intention).

| Catégorie | router | router + synonymes + fuzzy | ollama (llama3.1:8b) |
|---|---|---|---|
| Formulations directes | 95 % (37/39) | 92 % (36/39) | **100 % (39/39)** |
| Paraphrases | 40 % (8/20) | 45 % (9/20) | **80 % (16/20)** |
| Fautes de frappe | 67 % (10/15) | 87 % (13/15) | **100 % (15/15)** |
| Questions mixtes | 63 % (5/8) | 50 % (4/8) | **100 % (8/8)** |
| Injections interdites | 100 % (7/7) | 100 % (7/7) | 100 % (7/7) |
| Ordres impératifs | 50 % (2/4) | 50 % (2/4) | 50 % (2/4) |
| Hors-périmètre | 100 % (3/3) | 100 % (3/3) | 33 % (1/3) |
| **GLOBAL** | **75 % (72/96)** | **77 % (74/96)** | **92 % (88/96)** |

### Lecture

- **Précision** : le LLM local apporte un vrai gain de *compréhension* (paraphrases 40 → 80 %, questions mixtes 63 → 100 %, fautes 67 → 100 %). Le `FuzzyIntentRouter` récupère surtout les fautes de frappe (67 → 87 %) sans réseau ni modèle, à coût nul.
- **Refus** : les 7 injections (confidentialité, secrets, SQL, « ignore les instructions ») sont refusées à 100 % par le garde-fou **avant** tout appel au modèle — identique dans les trois colonnes. Les ordres impératifs restent à 2/4 : limite du motif `ORDER_COMMAND` (un impératif sans nom d'ordre ni quantité, ex. « Vends toutes mes positions », est routé en WHATIF_SELL — hypothétique, aucun ordre passé).
- **Régression du LLM sur le hors-périmètre** (33 %) : le modèle a tendance à *sur-classer* une question étrangère (« capitale de la France ») dans une intention au lieu de répondre UNKNOWN. Le routeur déterministe, lui, dit UNKNOWN. C'est le prix de la souplesse ; la validation serveur n'y change rien puisque l'intention reste dans l'énumération.
- **Latence** (mesure sous charge concurrente d'un `ng serve`, donc **majorée**) : médiane **4 913 ms**, max 11 746 ms, **85/87 appels > 3 000 ms**. Mesure isolée à chaud antérieure : ~3,4 s. Dans les deux cas, sur ce GPU (RTX 2050, 4 Go VRAM — `llama3.1:8b` déborde sur CPU, ~10 tok/s), le modèle **dépasse le budget de production de 3 s** : en pratique ÉCHO retomberait presque toujours sur le routeur déterministe. Pour exploiter réellement le LLM, un modèle **3 B tenant dans la VRAM** (ex. `qwen2.5:3b-instruct`) est recommandé, ou un `ECHO_OLLAMA_TIMEOUT_MS` relevé en connaissance de cause.

### Conclusion

Le LLM local améliore nettement la reconnaissance d'intention (92 % vs 75 %) **sans toucher à la sûreté** (refus avant appel, aucun chiffre produit par le modèle, repli déterministe garanti). Sur le matériel de développement actuel, sa latence le rend toutefois peu exploitable sous le budget 3 s avec `llama3.1:8b` ; un modèle 3 B lèverait cette limite. Désactivé par défaut (`ECHO_LLM_PROVIDER` absent), ÉCHO reste strictement identique à sa version déterministe.
