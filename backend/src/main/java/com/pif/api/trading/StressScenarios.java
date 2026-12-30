package com.pif.api.trading;

import com.pif.api.finance.BondMove;
import com.pif.api.market.BtaMarket;
import com.pif.api.market.BvmtReplay;
import com.pif.api.market.EodReplay;
import com.pif.api.market.PriceFeed;
import com.pif.api.market.SimulatedMarketProvider;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The shocks of the risk page. None is chosen by hand:
 * <ul>
 *   <li>measured: the worst session, week (5 sessions) and month (21 sessions) the account's market has really had in
 *       the replayed data, up to the session replayed now (a player never learns a crash still to come). Each line
 *       takes its own real move of those days, dividends given back;</li>
 *   <li>imposed: the equity shocks European insurers must be able to absorb, 39 % for shares listed in an EEA or OECD
 *       country, 49 % for the others and for commodities (delegated regulation (EU) 2015/35, art. 168 and 169, without
 *       the symmetric adjustment), and its minimum rise of interest rates, one point (art. 166 § 2).</li>
 * </ul>
 */
public final class StressScenarios {

  /** What a scenario reads of a holding. */
  public record Target(String symbol, String assetClass, String sector) {}

  /**
   * Where the move of a line comes from: its own price, the market's (a share not quoted then), a rule, no effect of
   * this shock, or nothing known (a bond not quoted then).
   */
  public enum Basis { OWN, MARKET, RULE, NONE, UNKNOWN }

  /** The move of one line, a fraction of its value. */
  public record Move(double fraction, Basis basis) {}

  /** {@code status}: MEASURED or IMPOSED. */
  public record Scenario(String id, String name, String description, String status, Function<Target, Move> moveOf) {}

  /** The worst run of {@code sessions} sessions ending at {@code to} (positions in the calendar), and its move. */
  public record Fall(int sessions, int to, double move) {}

  static final double OECD_EQUITY = -0.39;
  static final double OTHER_EQUITY = -0.49;
  static final double RATE_RISE = 0.01;
  /** One session, one week, one month of sessions (the platform's trading month). */
  private static final int[] HORIZONS = {1, 5, 21};
  private static final int MIN_SHARES = 20;
  private static final long DAY_MS = Duration.ofDays(1).toMillis();
  private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

  private StressScenarios() {}

  /** The scenarios of an account in {@code currency}; {@code provider} gives the replay's symbol of a holding. */
  public static List<Scenario> of(PriceFeed feed, String currency, Instant now, Function<String, String> provider) {
    long day = Math.floorDiv(now.toEpochMilli() - SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli(), DAY_MS);
    List<Scenario> out = new ArrayList<>();
    if ("TND".equalsIgnoreCase(currency)) {
      BvmtReplay replay = feed.replay();
      int start = (int) -replay.firstDay();
      addFalls(out, replay.history(), replay.marketReturns(MIN_SHARES), completed(day, start, replay.history().size()),
          "le marché tunisien (moyenne de ses actions principales)", fall -> t -> {
            String symbol = provider.apply(t.symbol());
            if (feed.bonds().supports(symbol)) {
              return own(bondMove(feed.bonds(), symbol, (long) fall.to() - fall.sessions() - start,
                  (long) fall.to() - start));
            }
            return share(replay.supports(symbol) ? replay.sessionReturns(symbol) : null, fall);
          });
    } else {
      EodReplay replay = "EUR".equalsIgnoreCase(currency) ? feed.paris() : feed.us();
      addFalls(out, replay.calendar(), replay.marketReturns(), completed(day, 0, replay.calendar().size()),
          "EUR".equalsIgnoreCase(currency) ? "le CAC 40" : "le S&P 500 (fonds SPY)", fall -> t -> {
            String symbol = provider.apply(t.symbol());
            return share(replay.supports(symbol) ? replay.sessionReturns(symbol) : null, fall);
          });
    }
    out.add(new Scenario("solvency-equity", "Choc réglementaire sur les actions",
        "Baisse que les assureurs européens doivent pouvoir absorber : −39 % pour les actions cotées dans l'OCDE, "
            + "−49 % pour les autres et les matières premières (règlement (UE) 2015/35, art. 168 et 169).",
        "IMPOSED", t -> regulatory(t, currency)));
    if ("TND".equalsIgnoreCase(currency)) {
      out.add(new Scenario("rate-rise", "Hausse des taux d'un point",
          "Les bons du Trésor perdent −D·Δy + ½·C·Δy². Un point est la hausse minimale du règlement (UE) 2015/35, "
              + "art. 166 § 2. Les actions ne bougent pas dans ce calcul.",
          "IMPOSED", t -> feed.bonds().dayAt(provider.apply(t.symbol()), now)
              .map(d -> new Move(BondMove.ofYield(d.valuation().modifiedDuration(), d.valuation().convexity(),
                  RATE_RISE), Basis.RULE))
              .orElse(new Move(0, Basis.NONE))));
    }
    return List.copyOf(out);
  }

  /** Position of the last completed session: the one in progress is not known yet. Past the first loop, all are. */
  static int completed(long day, int start, int length) {
    return (int) Math.min(length - 1L, start + day - 1);
  }

  private static void addFalls(List<Scenario> out, List<LocalDate> calendar, double[] market, int last, String name,
      Function<Fall, Function<Target, Move>> moves) {
    for (int h : HORIZONS) {
      Fall fall = worst(market, last, h);
      if (fall == null) continue;
      String to = DAY.format(calendar.get(fall.to()));
      String when = h == 1 ? "Le " + to : "Du " + DAY.format(calendar.get(fall.to() - h)) + " au " + to;
      out.add(new Scenario("worst-" + h, h == 1 ? "La pire séance" : h == 5 ? "La pire semaine" : "Le pire mois",
          when + ", " + name + " a perdu " + String.format(Locale.FRANCE, "%.1f", -100 * fall.move())
              + " %. Chaque titre reprend sa propre variation de ces séances.",
          "MEASURED", moves.apply(fall)));
    }
  }

  /** The largest fall of the market over {@code sessions} sessions up to position {@code last}; null when none. */
  static Fall worst(double[] logReturns, int last, int sessions) {
    Fall worst = null;
    for (int to = sessions; to <= Math.min(last, logReturns.length - 1); to++) {
      Double move = move(logReturns, to, sessions);
      if (move != null && move < (worst == null ? 0 : worst.move())) worst = new Fall(sessions, to, move);
    }
    return worst;
  }

  /** The simple return over the {@code sessions} sessions ending at {@code to}; null when one is missing. */
  static Double move(double[] logReturns, int to, int sessions) {
    double sum = 0;
    for (int t = to - sessions + 1; t <= to; t++) sum += logReturns[t];
    return Double.isNaN(sum) ? null : Math.expm1(sum);
  }

  /** The share's own move, or the market's when it was not quoted yet. */
  private static Move share(double[] logReturns, Fall fall) {
    Double own = logReturns == null ? null : move(logReturns, fall.to(), fall.sessions());
    return own == null ? new Move(fall.move(), Basis.MARKET) : new Move(own, Basis.OWN);
  }

  private static Move own(Double move) {
    return move == null ? new Move(0, Basis.UNKNOWN) : new Move(move, Basis.OWN);
  }

  /** The change of the clean price in part of the price paid (a coupon is not a loss); null when not quoted then. */
  private static Double bondMove(BtaMarket bonds, String symbol, long from, long to) {
    var before = bonds.day(symbol, from);
    var after = bonds.day(symbol, to);
    if (before.isEmpty() || after.isEmpty()) return null;
    return (after.get().valuation().clean() - before.get().valuation().clean()) / before.get().valuation().dirty();
  }

  private static Move regulatory(Target t, String currency) {
    boolean fund = "FUND".equals(t.assetClass());
    if ("BOND".equals(t.assetClass()) || fund && "Fixed income".equals(t.sector())) return new Move(0, Basis.NONE);
    boolean commodity = fund && t.sector() != null && t.sector().startsWith("Matières premières");
    return new Move("TND".equalsIgnoreCase(currency) || commodity ? OTHER_EQUITY : OECD_EQUITY, Basis.RULE);
  }
}
