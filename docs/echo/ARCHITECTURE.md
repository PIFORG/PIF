# Finboursa — Architecture

Finboursa est intégré à l'architecture existante : **Angular (`frontend/`) + Spring Boot (`backend/`) + PostgreSQL**. Aucun backend parallèle, aucune dépendance nouvelle (ni Maven, ni npm).

## Principe

> Finboursa orchestre les moteurs existants ; il ne les remplace pas.

```
Angular                                   Spring Boot (com.pif.api.echo)                 Moteurs existants
───────                                   ─────────────────────────────                  ─────────────────
EchoContextService (route, module,  ──►   EchoController  (/echo/*, @Roles INVESTOR)
 symbole, portefeuille, ordre, session)    │
EchoPanelComponent (lanceur + panneau)     ├─ EchoConversationService  validation, contexte autorisé,
EchoAnswerComponent (réponse typée)        │    routage d'intention, mémoire de travail bornée
EchoVoiceService (TTS + push-to-talk)      ├─ EchoIntentRouter     règles françaises déterministes
                                           ├─ EchoFinancialTools   allowlist d'outils LECTURE SEULE ──►  PortfoliosService, MarketService,
                                           ├─ EchoRiskAdvisor      pré-trade                              AiService, LearningService,
                                           ├─ EchoScenarioService  « et si… »                              StoriesService, ActuarialService,
                                           ├─ EchoMemoryService    préférences + journal                  StressService, NewsService,
                                           ├─ EchoAlertService     alertes vérifiables                    RiskStudio, Risk, Valuation
                                           └─ EchoRepository       JDBC (5 tables echo_*)
```

## Stratégie d'inférence (décision)

Audit du 2026-11-20 : **aucun modèle conversationnel n'est installé** (pas d'Ollama, pas de Spring AI, pas de clé fournisseur). Les modèles existants sont des régresseurs (GBM, linéaire) sur série synthétique, un lexique de sentiment et un agent à règles.

Décision : Finboursa utilise
1. un **routeur d'intentions français déterministe** (`EchoIntentRouter`, 24 intentions, règles ordonnées et testées, extraction d'entités : symboles, pourcentages, fractions, années) ;
2. le **contexte de page** pour lever l'ambiguïté (jamais un choix arbitraire de portefeuille/mission : clarification sinon) ;
3. des **outils typés** qui appellent les services métier existants ;
4. des **réponses structurées** construites à partir des seuls résultats de ces outils.

Conséquence assumée : Finboursa ne comprend pas les questions très libres hors de ses intentions ; il le dit (`status: CLARIFICATION`) et propose des questions. Le champ `engine` (`echo-deterministic-v1`) et `GET /echo/capabilities` l'exposent honnêtement.

### Classifieur d'intention enfichable (option LLM local)

La reconnaissance d'intention passe par l'interface `IntentClassifier` (`classify(message) → Parsed + bloc routing`) :

- **`DeterministicIntentClassifier`** (par défaut) : le routeur de règles ci-dessus. Aucun modèle, aucun réseau.
- **`OllamaIntentClassifier`** : actif uniquement si `ECHO_LLM_PROVIDER=ollama` dans `backend/.env`. Un modèle local (Ollama, via le `RestClient` de Spring — aucune dépendance nouvelle) **choisit UNE intention** dans l'énumération `Intent` (sortie structurée `format` avec `enum`). **Le modèle ne voit aucun résultat et n'écrit aucun chiffre** : symboles, pourcentages, fractions, années et toutes les valeurs restent produits par `EchoIntentRouter`/les moteurs. Le modèle ne fait que remplacer le choix de l'intention.

Garanties (identiques avec ou sans LLM) :

1. Les refus (`EchoGuards` : confidentialité, secrets, injection de prompt, commandes d'ordre) sont évalués **avant** tout appel au modèle ; un message interdit n'atteint jamais Ollama.
2. Les textes d'actualité ne sont jamais injectés dans le prompt (seuls le prompt système et la question).
3. Repli déterministe sur JSON invalide, intention hors énumération, timeout (`ECHO_OLLAMA_TIMEOUT_MS`, défaut 3 000 ms) ou modèle injoignable. Le système se comporte à l'identique si Ollama est éteint.
4. Chaque réponse porte un bloc `routing` (classifieur utilisé, latence, intention brute du modèle, validation, motif de repli), affiché dans le panneau sous « Voir la provenance ».

Variables (`backend/.env`, toutes optionnelles) : `ECHO_LLM_PROVIDER` (`ollama` pour activer), `ECHO_OLLAMA_URL` (défaut `http://localhost:11434`), `ECHO_OLLAMA_MODEL` (défaut `llama3.1:8b`), `ECHO_OLLAMA_TIMEOUT_MS` (défaut `3000`). Une troisième voie déterministe, `FuzzyIntentRouter` (synonymes + correspondance approximative), sert de comparateur au banc d'évaluation (voir MODEL_EVALUATION.md).

## Contrat de réponse

`EchoAnswer.toJson()` : `intent`, `status` (COMPLETE/PARTIAL/NO_DATA/CLARIFICATION/REFUSED/ERROR), `answer`, `speech`, `context`, `evidence[]` (chaque valeur porte son `kind` : OBSERVED, CALCULATED, MODEL, ASSUMPTION, SIMULATION, INTERPRETATION + `source`), `dataAsOf`, `riskFlags[]` (code, gravité, base chiffrée), `suggestedActions[]` (ASK / NAVIGATE — jamais d'action métier), `visualization` (uniquement à partir de ≥ 2 points serveur), `scenario` (`hypothetical: true` pour toute simulation), `clarification`, `limitations[]`, `sources[]`, `toolsUsed[]`, `engine`. Aucun score de confiance n'est inventé.

## Mémoire

- **Travail** : `echo_conversations.state` (portefeuille, symbole, symboles récents, dernier scénario) — bornée, rechargée par tour ; les chiffres sont toujours relus dans les tables métier.
- **Historique** : `echo_messages` (60 derniers messages renvoyés ; 30 conversations max par utilisateur).
- **Décisions** : `echo_decisions`, uniquement si `memory_enabled`, 200 entrées max, snapshot de concentration au moment de la décision (via `RiskStudio.snapshot`).

## Événementiel

Pas de nouvelle infrastructure : l'unique flux SSE existant (`RoomEventHub`) est propre aux salles de marché. Les alertes sont évaluées à la demande (`GET /echo/alerts`, throttle 30 s/utilisateur) et interrogées par le panneau toutes les 60 s.

## Modification d'un module existant

Un seul ajout hors du paquet `echo` côté serveur : `LearningService.whatIfHold(...)`, rejeu HOLD **en mémoire** de la Machine à remonter le temps (réutilise `TimeMachine.branchCommands/play`, ne persiste rien, n'ajoute aucune commande, ne modifie pas le score). `LearningService.mentor()` n'est jamais appelé par Finboursa car il enregistre un `REQUEST_HINT` qui affecte l'évaluation.
