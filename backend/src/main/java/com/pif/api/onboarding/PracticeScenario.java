package com.pif.api.onboarding;

import com.pif.api.finance.Money;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.PreTrade;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.trading.TradingRules;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Méthode « Apprendre par la pratique » : six décisions sur un capital fictif de 10 000 DT, rejouées sur de vraies
 * séances de la Bourse de Tunis. Achat au cours de clôture du 28/02/2020, puis le mois de mars 2020 (choc COVID) passe
 * séance par séance : les stops se déclenchent sur les vraies clôtures. Les huit valeurs, leurs cours, leur volatilité
 * et leurs capitaux échangés en 2019 viennent de {@code market.market_price_bars} (Mesuré).
 *
 * <p>Le capital n'existe que dans ce calcul : aucun portefeuille, aucune salle, aucun PMF. Le rendement est affiché
 * mais n'entre pas dans le score (Conception) : sur un mois de krach, il dépend surtout de la chance ; mesuré, les
 * huit valeurs ont fini mars 2020 entre −8 % et −32 %. On note les décisions prises avec l'information du moment.
 *
 * <p>Tout est une fonction pure des réponses : le serveur rejoue les réponses enregistrées pour présenter une étape,
 * valider la suivante et calculer le résultat. Le client n'envoie que des choix.
 */
public final class PracticeScenario {

  private PracticeScenario() {}

  public static final int VERSION = 1;
  public static final double CAPITAL = Money.toAmount(10_000);
  public static final LocalDate ENTRY_DATE = LocalDate.of(2020, 2, 28);
  public static final LocalDate SHOCK_DATE = LocalDate.of(2020, 3, 31);
  public static final List<String> STEPS = List.of("SELECT", "ALLOCATE", "BUY", "DIVERSIFY", "REACT", "ADJUST");
  static final FeeSchedule FEES = TradingRules.FEE_SCHEDULES.get("EQUITY");

  /** Une valeur du scénario. Secteurs : classification ICB utilisée par la BVMT. */
  public record Listing(String historyCode, String name, String sector) {}

  public static final List<Listing> LISTINGS = List.of(
      new Listing("180045", "BIAT", "Banques"),
      new Listing("160015", "Attijari Bank", "Banques"),
      new Listing("110025", "SFBT", "Agroalimentaire et boissons"),
      new Listing("767001", "Délice Holding", "Agroalimentaire et boissons"),
      new Listing("744001", "Telnet Holding", "Technologie"),
      new Listing("761001", "SAH Lilas", "Produits ménagers et de soin personnel"),
      new Listing("757001", "Euro-Cycles", "Automobiles et équipementiers"),
      new Listing("772001", "Unimed", "Santé"));

  public record Close(LocalDate date, double price) {}

  /** Prix en millimes ; {@code path} : les clôtures après l'achat jusqu'au 31/03/2020 inclus. */
  public record Asset(String code, String name, String sector, double entry, List<Close> path, double vol2019,
      double turnover2019) {
    double shock() {
      return path.isEmpty() ? entry : path.get(path.size() - 1).price();
    }
  }

  public record Market(List<Asset> assets) {
    Asset asset(String code) {
      return assets.stream().filter(a -> a.code().equals(code)).findFirst()
          .orElseThrow(() -> new IllegalArgumentException("Valeur inconnue : " + code));
    }

    boolean has(String code) {
      return assets.stream().anyMatch(a -> a.code().equals(code));
    }
  }

  public record Evidence(String step, String component, double score, String detail) {}

  public record Fill(String code, String side, LocalDate date, double quantity, double price, double fee) {}

  /** Le portefeuille fictif à une étape donnée. */
  static final class Book {
    double cash = CAPITAL;
    double fees;
    final Map<String, Double> quantity = new LinkedHashMap<>();
    final Map<String, Double> stopPrice = new LinkedHashMap<>();
    final List<Fill> fills = new ArrayList<>();

    double value(Map<String, Double> prices) {
      double v = cash;
      for (var e : quantity.entrySet()) v += e.getValue() * prices.get(e.getKey());
      return v;
    }

    Set<String> held() {
      Set<String> out = new LinkedHashSet<>();
      quantity.forEach((c, q) -> { if (q > 0) out.add(c); });
      return out;
    }

    /** Achète au plus {@code budget} (frais compris), par unités entières. */
    void buy(String code, double price, double budget, LocalDate date) {
      double qty = Math.floor(budget / (price * (1 + FEES.feeBps() / 10_000)));
      while (qty > 0 && PreTrade.estimateOrder(OrderSide.BUY, price, qty, FEES).total() > Math.min(budget, cash)) qty--;
      if (qty <= 0) return;
      var est = PreTrade.estimateOrder(OrderSide.BUY, price, qty, FEES);
      cash -= est.total();
      fees += est.fee();
      quantity.merge(code, qty, Double::sum);
      fills.add(new Fill(code, "BUY", date, qty, price, est.fee()));
    }

    void sell(String code, double qty, double price, LocalDate date) {
      double held = quantity.getOrDefault(code, 0.0);
      qty = Math.min(qty, held);
      if (qty <= 0) return;
      var est = PreTrade.estimateOrder(OrderSide.SELL, price, qty, FEES);
      cash += est.total();
      fees += est.fee();
      quantity.put(code, held - qty);
      if (held - qty <= 0) {
        quantity.remove(code);
        stopPrice.remove(code);
      }
      fills.add(new Fill(code, "SELL", date, qty, price, est.fee()));
    }
  }

  /** L'état après les réponses déjà données. */
  public static final class State {
    final Market market;
    final Book book = new Book();
    final List<Evidence> evidence = new ArrayList<>();
    final List<Fill> stopFills = new ArrayList<>();
    List<String> selected = List.of();
    Map<String, Integer> weights = Map.of();
    int cashWeight;
    int answered;
    boolean monthPassed;
    /** Les choix proposés à la question de calcul de l'étape en cours, dans l'ordre affiché. */
    List<Double> choiceValues = List.of();
    int correctChoice = -1;

    State(Market market) {
      this.market = market;
    }

    Map<String, Double> prices() {
      Map<String, Double> p = new LinkedHashMap<>();
      for (Asset a : market.assets()) p.put(a.code(), monthPassed ? a.shock() : a.entry());
      return p;
    }

    LocalDate date() {
      return monthPassed ? SHOCK_DATE : ENTRY_DATE;
    }

    public double value() {
      return book.value(prices());
    }
  }

  // ---------- rejeu ----------

  public static State replay(Market market, List<Map<String, Object>> answers) {
    State s = new State(market);
    prepare(s);
    for (Map<String, Object> answer : answers) apply(s, answer);
    return s;
  }

  /** Applique la réponse à l'étape en cours ; lève IllegalArgumentException si elle n'est pas valable. */
  public static void apply(State s, Map<String, Object> payload) {
    if (s.answered >= STEPS.size()) throw new IllegalArgumentException("L'évaluation est terminée");
    switch (STEPS.get(s.answered)) {
      case "SELECT" -> select(s, payload);
      case "ALLOCATE" -> allocate(s, payload);
      case "BUY" -> buy(s, payload);
      case "DIVERSIFY" -> diversify(s, payload);
      case "REACT" -> react(s, payload);
      case "ADJUST" -> adjust(s, payload);
      default -> throw new IllegalStateException();
    }
    s.answered++;
    prepare(s);
  }

  /** Calcule ce que l'étape suivante doit proposer (les choix des questions de calcul). */
  private static void prepare(State s) {
    s.choiceValues = List.of();
    s.correctChoice = -1;
    if (s.answered == 2) {
      // Coût total, frais compris, de la plus grosse ligne prévue.
      var order = plannedOrders(s).stream().max(Comparator.comparingDouble(PlannedOrder::total)).orElse(null);
      if (order != null) setChoices(s, order.total(), order.notional(), order.notional() * 1.025);
    } else if (s.answered == 4) {
      double change = s.value() / CAPITAL - 1;
      double average = s.market.assets().stream().filter(a -> s.selected.contains(a.code()))
          .mapToDouble(a -> a.shock() / a.entry() - 1).average().orElse(0);
      double worst = s.market.assets().stream().filter(a -> s.selected.contains(a.code()))
          .mapToDouble(a -> a.shock() / a.entry() - 1).min().orElse(0);
      setChoices(s, round1(change * 100), round1(average * 100), round1(worst * 100));
    }
  }

  /** Trois choix distincts, triés ; le premier argument est la bonne valeur. */
  private static void setChoices(State s, double correct, double... distractors) {
    List<Double> values = new ArrayList<>();
    values.add(correct);
    for (double d : distractors) {
      double v = d;
      while (containsClose(values, v)) v += Math.max(1, Math.abs(correct) * 0.1);
      values.add(v);
    }
    values.sort(Double::compare);
    s.choiceValues = values;
    s.correctChoice = values.indexOf(correct);
  }

  private static boolean containsClose(List<Double> values, double v) {
    return values.stream().anyMatch(x -> Math.abs(x - v) < 0.05);
  }

  static double round1(double v) {
    return Math.round(v * 10) / 10.0;
  }

  // ---------- étapes ----------

  private static void select(State s, Map<String, Object> p) {
    List<String> codes = stringList(p.get("codes"));
    if (codes.size() < 3 || codes.size() > 5 || new HashSet<>(codes).size() != codes.size()) {
      throw new IllegalArgumentException("Choisissez de 3 à 5 valeurs différentes");
    }
    for (String c : codes) s.market.asset(c);
    s.selected = codes;
    long sectors = codes.stream().map(c -> s.market.asset(c).sector()).distinct().count();
    s.evidence.add(new Evidence("SELECT", ScoreGrid.INSTRUMENTS, (double) sectors / codes.size(),
        sectors + " secteur(s) pour " + codes.size() + " valeurs"));
  }

  private static void allocate(State s, Map<String, Object> p) {
    Map<String, Integer> weights = new LinkedHashMap<>();
    if (!(p.get("weights") instanceof Map<?, ?> raw)) throw new IllegalArgumentException("Répartition absente");
    for (String c : s.selected) weights.put(c, percent(raw.get(c), 5));
    if (raw.size() != s.selected.size()) throw new IllegalArgumentException("Répartissez uniquement les valeurs choisies");
    int cash = percent(p.get("cash"), 0);
    int total = cash + weights.values().stream().mapToInt(Integer::intValue).sum();
    if (total != 100) throw new IllegalArgumentException("La répartition doit totaliser 100 %");
    s.weights = weights;
    s.cashWeight = cash;

    // Conception : 35 % = le poids égal d'un portefeuille de 3 lignes ; réserve de 5 à 30 %.
    int max = weights.values().stream().mapToInt(Integer::intValue).max().orElse(0);
    double concentration = max <= 35 ? 1 : max <= 50 ? 0.5 : 0;
    double reserve = cash >= 5 && cash <= 30 ? 1 : cash == 0 || cash > 50 ? 0 : 0.5;
    s.evidence.add(new Evidence("ALLOCATE", ScoreGrid.RISK, (concentration + reserve) / 2,
        "plus grosse ligne " + max + " %, réserve " + cash + " %"));
  }

  record PlannedOrder(String code, double quantity, double price, double notional, double fee, double total) {}

  /** Les achats prévus par la répartition, au cours de clôture du 28/02/2020. */
  static List<PlannedOrder> plannedOrders(State s) {
    List<PlannedOrder> out = new ArrayList<>();
    double cash = CAPITAL;
    for (var e : s.weights.entrySet()) {
      Asset a = s.market.asset(e.getKey());
      double budget = CAPITAL * e.getValue() / 100.0;
      double qty = Math.floor(budget / (a.entry() * (1 + FEES.feeBps() / 10_000)));
      while (qty > 0 && PreTrade.estimateOrder(OrderSide.BUY, a.entry(), qty, FEES).total() > Math.min(budget, cash)) {
        qty--;
      }
      var est = PreTrade.estimateOrder(OrderSide.BUY, a.entry(), qty, FEES);
      cash -= est.total();
      out.add(new PlannedOrder(a.code(), qty, a.entry(), est.notional(), est.fee(), est.total()));
    }
    return out;
  }

  public static final List<Integer> STOP_CHOICES = List.of(0, 5, 10, 15, 25);

  private static void buy(State s, Map<String, Object> p) {
    String orderType = text(p.get("orderType"));
    if (!Set.of("LIMIT", "MARKET").contains(orderType)) throw new IllegalArgumentException("Type d'ordre invalide");
    int stop = integer(p.get("stopPct"));
    if (!STOP_CHOICES.contains(stop)) throw new IllegalArgumentException("Seuil de stop invalide");
    int cost = choice(s, p.get("costChoice"));

    for (var e : s.weights.entrySet()) {
      Asset a = s.market.asset(e.getKey());
      s.book.buy(a.code(), a.entry(), CAPITAL * e.getValue() / 100.0, ENTRY_DATE);
      if (stop > 0) s.book.stopPrice.put(a.code(), a.entry() * (1 - stop / 100.0));
    }

    // Sur un carnet peu profond, l'ordre limité plafonne le prix payé ; l'ordre au marché ne le borne pas.
    s.evidence.add(new Evidence("BUY", ScoreGrid.KNOWLEDGE, orderType.equals("LIMIT") ? 1 : 0.5,
        orderType.equals("LIMIT") ? "ordre limité" : "ordre au marché"));
    s.evidence.add(new Evidence("BUY", ScoreGrid.KNOWLEDGE, cost == s.correctChoice ? 1 : 0,
        cost == s.correctChoice ? "coût total, frais compris, juste" : "coût total, frais compris, inexact"));
    // Mesuré : volatilité 2019 des huit valeurs entre 16 % et 31 % par an, soit 4,7 à 9 % sur un mois (σ/√12).
    // Un stop à 5 % est dans le bruit d'un mois ordinaire ; à 25 %, il protège tard ; sans stop, rien ne borne la perte.
    double stopScore = stop == 10 || stop == 15 ? 1 : stop == 0 ? 0 : 0.5;
    s.evidence.add(new Evidence("BUY", ScoreGrid.RISK, stopScore, stop == 0 ? "aucun stop" : "stop à −" + stop + " %"));
  }

  public static final List<String> DIVERSIFY_ACTIONS = List.of("KEEP", "REBALANCE", "ADD_LINE", "CONCENTRATE");

  private static void diversify(State s, Map<String, Object> p) {
    String action = text(p.get("action"));
    if (!DIVERSIFY_ACTIONS.contains(action)) throw new IllegalArgumentException("Action invalide");
    boolean wasDiversified = effectiveLines(s) >= 3 && sectorCount(s) >= 3;
    Map<String, Double> prices = s.prices();
    switch (action) {
      case "REBALANCE" -> rebalance(s, prices);
      case "ADD_LINE" -> {
        String code = newLine(s, p.get("addCode"));
        s.book.buy(code, prices.get(code), s.book.cash / 2, ENTRY_DATE);
      }
      case "CONCENTRATE" -> {
        String largest = largestLine(s, prices);
        for (String c : s.book.held()) {
          if (!c.equals(largest)) s.book.sell(c, s.book.quantity.get(c), prices.get(c), ENTRY_DATE);
        }
        s.book.buy(largest, prices.get(largest), s.book.cash, ENTRY_DATE);
      }
      default -> { }
    }
    double lines = effectiveLines(s);
    long sectors = sectorCount(s);
    // Conception : cible de 4 lignes effectives et 4 secteurs (8 valeurs, 6 secteurs dans le scénario).
    double spread = 0.5 * Math.min(1, lines / 4) + 0.5 * Math.min(1, sectors / 4.0);
    s.evidence.add(new Evidence("DIVERSIFY", ScoreGrid.INSTRUMENTS, spread,
        String.format(Locale.FRANCE, "%.1f lignes équivalentes, %d secteur(s)", lines, sectors)));
    double decision = switch (action) {
      case "CONCENTRATE" -> 0;
      case "KEEP" -> wasDiversified ? 1 : 0.5;
      default -> 1;
    };
    s.evidence.add(new Evidence("DIVERSIFY", ScoreGrid.DECISIONS, decision, actionLabel(action)));
    passMonth(s);
  }

  private static void rebalance(State s, Map<String, Double> prices) {
    Set<String> held = s.book.held();
    if (held.isEmpty()) return;
    double invested = 0;
    for (String c : held) invested += s.book.quantity.get(c) * prices.get(c);
    double target = invested / held.size();
    for (String c : held) {
      double excess = s.book.quantity.get(c) * prices.get(c) - target;
      if (excess > 0) s.book.sell(c, Math.floor(excess / prices.get(c)), prices.get(c), ENTRY_DATE);
    }
    for (String c : held) {
      double missing = target - s.book.quantity.getOrDefault(c, 0.0) * prices.get(c);
      if (missing > 0) s.book.buy(c, prices.get(c), missing, ENTRY_DATE);
    }
  }

  /** Le mois de mars 2020 passe : chaque stop se déclenche à la première clôture qui le franchit. */
  private static void passMonth(State s) {
    for (String code : List.copyOf(s.book.held())) {
      Double stop = s.book.stopPrice.get(code);
      if (stop == null) continue;
      for (Close c : s.market.asset(code).path()) {
        if (c.price() <= stop) {
          int before = s.book.fills.size();
          s.book.sell(code, s.book.quantity.get(code), c.price(), c.date());
          if (s.book.fills.size() > before) s.stopFills.add(s.book.fills.get(s.book.fills.size() - 1));
          break;
        }
      }
    }
    s.monthPassed = true;
  }

  public static final List<String> REACT_ACTIONS =
      List.of("SELL_ALL", "FOLLOW_PLAN", "ADD_GRADUALLY", "ALL_IN_WORST", "CANCEL_STOPS");

  /** Les réactions possibles au 31/03/2020 : renforcer suppose des liquidités, annuler des stops suppose d'en avoir. */
  public static List<String> reactActions(State s) {
    List<String> out = new ArrayList<>(List.of("SELL_ALL", "FOLLOW_PLAN"));
    boolean canBuy = s.book.cash > 0 && !s.book.held().isEmpty();
    if (canBuy) out.addAll(List.of("ADD_GRADUALLY", "ALL_IN_WORST"));
    if (!s.book.stopPrice.isEmpty()) out.add("CANCEL_STOPS");
    return out;
  }

  private static void react(State s, Map<String, Object> p) {
    String action = text(p.get("action"));
    if (!reactActions(s).contains(action)) throw new IllegalArgumentException("Réaction non disponible");
    int loss = choice(s, p.get("lossChoice"));
    Map<String, Double> prices = s.prices();
    switch (action) {
      case "SELL_ALL" -> {
        for (String c : s.book.held()) s.book.sell(c, s.book.quantity.get(c), prices.get(c), SHOCK_DATE);
      }
      case "ADD_GRADUALLY" -> {
        Set<String> held = s.book.held();
        double each = s.book.cash / 2 / held.size();
        for (String c : held) s.book.buy(c, prices.get(c), each, SHOCK_DATE);
      }
      case "ALL_IN_WORST" -> {
        String worst = s.book.held().stream()
            .min(Comparator.comparingDouble(c -> s.market.asset(c).shock() / s.market.asset(c).entry()))
            .orElseThrow();
        s.book.buy(worst, prices.get(worst), s.book.cash, SHOCK_DATE);
      }
      case "CANCEL_STOPS" -> s.book.stopPrice.clear();
      default -> { }
    }
    // Conception : on note le respect d'un plan face au choc, pas le résultat obtenu après coup.
    double risk = switch (action) {
      case "FOLLOW_PLAN" -> 1;
      case "ADD_GRADUALLY" -> 0.8;
      case "SELL_ALL" -> 0.3;
      default -> 0;
    };
    double decision = switch (action) {
      case "FOLLOW_PLAN", "ADD_GRADUALLY" -> 1;
      default -> 0.2;
    };
    s.evidence.add(new Evidence("REACT", ScoreGrid.RISK, risk, actionLabel(action)));
    s.evidence.add(new Evidence("REACT", ScoreGrid.DECISIONS, decision, actionLabel(action)));
    s.evidence.add(new Evidence("REACT", ScoreGrid.KNOWLEDGE, loss == s.correctChoice ? 1 : 0,
        loss == s.correctChoice ? "variation du portefeuille juste" : "variation du portefeuille inexacte"));
  }

  public static final List<String> ADJUST_ACTIONS = List.of("HOLD", "TRIM_LARGEST", "ADD_DIVERSIFY");
  public static final List<String> REASONS = List.of("PLAN", "DIVERSIFY", "LIMIT_LOSS", "REBOUND", "TIP");

  public static List<String> adjustActions(State s) {
    List<String> out = new ArrayList<>(List.of("HOLD"));
    if (!s.book.held().isEmpty()) out.add("TRIM_LARGEST");
    if (s.book.cash > 0 && !newSectorCodes(s).isEmpty()) out.add("ADD_DIVERSIFY");
    return out;
  }

  private static void adjust(State s, Map<String, Object> p) {
    String action = text(p.get("action"));
    if (!adjustActions(s).contains(action)) throw new IllegalArgumentException("Ajustement non disponible");
    String reason = text(p.get("reason"));
    if (!REASONS.contains(reason)) throw new IllegalArgumentException("Justification invalide");
    Map<String, Double> prices = s.prices();
    if (action.equals("TRIM_LARGEST")) {
      String largest = largestLine(s, prices);
      s.book.sell(largest, Math.floor(s.book.quantity.get(largest) / 2), prices.get(largest), SHOCK_DATE);
    } else if (action.equals("ADD_DIVERSIFY")) {
      String code = text(p.get("addCode"));
      if (!newSectorCodes(s).contains(code)) throw new IllegalArgumentException("Choisissez une valeur d'un secteur non détenu");
      s.book.buy(code, prices.get(code), s.book.cash / 2, SHOCK_DATE);
    }
    // Une justification fondée sur l'espoir d'un rebond ou sur une rumeur vaut 0, quelle que soit l'action.
    double score;
    if (reason.equals("REBOUND") || reason.equals("TIP")) score = 0;
    else if (action.equals("HOLD") && reason.equals("PLAN")) score = 1;
    else if (action.equals("TRIM_LARGEST") && (reason.equals("LIMIT_LOSS") || reason.equals("DIVERSIFY"))) score = 1;
    else if (action.equals("ADD_DIVERSIFY") && reason.equals("DIVERSIFY")) score = 1;
    else score = 0.5;
    s.evidence.add(new Evidence("ADJUST", ScoreGrid.DECISIONS, score,
        actionLabel(action) + ", justification « " + reasonLabel(reason) + " »"));
  }

  // ---------- notation ----------

  public static Map<String, Double> fractions(State s) {
    if (s.answered != STEPS.size()) throw new IllegalArgumentException("Réponses incomplètes");
    Map<String, Double> out = new LinkedHashMap<>();
    for (String c : ScoreGrid.COMPONENTS) {
      out.put(c, s.evidence.stream().filter(e -> e.component().equals(c)).mapToDouble(Evidence::score).average()
          .orElseThrow());
    }
    return out;
  }

  // ---------- mesures du portefeuille ----------

  /** Nombre effectif de lignes : 1 / Σ poids², sur la partie investie. */
  static double effectiveLines(State s) {
    Map<String, Double> prices = s.prices();
    double invested = 0;
    for (String c : s.book.held()) invested += s.book.quantity.get(c) * prices.get(c);
    if (invested <= 0) return 0;
    double sum = 0;
    for (String c : s.book.held()) {
      double w = s.book.quantity.get(c) * prices.get(c) / invested;
      sum += w * w;
    }
    return 1 / sum;
  }

  static long sectorCount(State s) {
    return s.book.held().stream().map(c -> s.market.asset(c).sector()).distinct().count();
  }

  static String largestLine(State s, Map<String, Double> prices) {
    return s.book.held().stream()
        .max(Comparator.comparingDouble(c -> s.book.quantity.get(c) * prices.get(c)))
        .orElseThrow(() -> new IllegalArgumentException("Aucune ligne détenue"));
  }

  static List<String> newSectorCodes(State s) {
    Set<String> heldSectors = new HashSet<>();
    for (String c : s.book.held()) heldSectors.add(s.market.asset(c).sector());
    return s.market.assets().stream().filter(a -> !heldSectors.contains(a.sector())).map(Asset::code).toList();
  }

  private static String newLine(State s, Object raw) {
    String code = text(raw);
    if (!s.market.has(code) || s.book.held().contains(code)) {
      throw new IllegalArgumentException("Choisissez une valeur que vous ne détenez pas");
    }
    if (s.book.cash <= 0) throw new IllegalArgumentException("Il ne vous reste pas de liquidités");
    return code;
  }

  // ---------- libellés ----------

  public static String actionLabel(String action) {
    return switch (action) {
      case "KEEP" -> "garder la répartition";
      case "REBALANCE" -> "rééquilibrer à parts égales";
      case "ADD_LINE" -> "ajouter une ligne";
      case "CONCENTRATE" -> "tout concentrer sur la plus grosse ligne";
      case "SELL_ALL" -> "tout vendre";
      case "FOLLOW_PLAN" -> "s'en tenir au plan";
      case "ADD_GRADUALLY" -> "renforcer progressivement";
      case "ALL_IN_WORST" -> "tout investir sur la plus forte baisse";
      case "CANCEL_STOPS" -> "annuler les stops";
      case "HOLD" -> "conserver";
      case "TRIM_LARGEST" -> "alléger la plus grosse ligne";
      case "ADD_DIVERSIFY" -> "ajouter un secteur";
      default -> action;
    };
  }

  public static String reasonLabel(String reason) {
    return switch (reason) {
      case "PLAN" -> "Ma répartition reste dans les limites que je me suis fixées";
      case "DIVERSIFY" -> "Je réduis ma dépendance à une ligne ou à un secteur";
      case "LIMIT_LOSS" -> "Je limite la perte que j'accepte";
      case "REBOUND" -> "Le cours a trop baissé, il va forcément remonter";
      case "TIP" -> "Un message sur un forum annonce une hausse";
      default -> reason;
    };
  }

  // ---------- lecture des réponses ----------

  private static String text(Object o) {
    return o instanceof String str ? str.trim() : "";
  }

  private static int integer(Object o) {
    if (o instanceof Integer i) return i;
    if (o instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())) return n.intValue();
    throw new IllegalArgumentException("Nombre entier attendu");
  }

  private static int percent(Object o, int min) {
    int v = integer(o);
    if (v < min || v > 100 || v % 5 != 0) throw new IllegalArgumentException("Pourcentage invalide (multiples de 5)");
    return v;
  }

  private static int choice(State s, Object o) {
    int v = integer(o);
    if (v < 0 || v >= s.choiceValues.size()) throw new IllegalArgumentException("Choix invalide");
    return v;
  }

  private static List<String> stringList(Object o) {
    if (!(o instanceof List<?> list)) throw new IllegalArgumentException("Liste attendue");
    List<String> out = new ArrayList<>();
    for (Object x : list) out.add(text(x));
    return out;
  }
}
