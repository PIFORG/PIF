package com.pif.api.rooms;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The game master's crash: on one share, on one sector or on the whole market, of a chosen size, for every player, a group of them
 * or one of them. It is a permanent displacement D in the engine, like a room shock: the static thresholds stop a
 * session's fall, so a crash larger than one threshold goes on over the next sessions (one threshold per session),
 * and a fall beyond ± 2 % reserves a continuous share for 10 minutes.
 *
 * <p>Measured on the BVMT sessions 2022-2026 (market-data/calibration/crash-betas.py, results/crash_betas.json):
 * <ul>
 *   <li>A market crash of −M moves share i by β_i·ln(1 − M) in log (one-factor market model, Sharpe 1963), β_i
 *   estimated by Scholes and Williams (1977) against the equal-weighted group-11 index, resource
 *   {@code market/bvmt-betas.csv}. A negative β, estimated on a share barely traded, is read as 0: no measured
 *   reaction. The β are divided by their mean over the index's shares (0.734 measured): the market's β against
 *   itself is 1, so a market crash of −M moves the room's index, the one the circuit breaker reads, by −M.</li>
 *   <li>A sector crash of −M is a fall of M of the sector's equal-weighted index: each share of the sector falls by
 *   its expectation given that fall, β_i^S·ln(1 − M), β_i^S the slope of its returns on the sector's index, itself
 *   included (Scholes and Williams 1977, market-data/calibration/sector-betas.py, resource
 *   {@code market/bvmt-sector-betas.csv}). With the share inside the index, the mean β of a sector is 1 by
 *   construction; the β (a negative one read as 0) are divided by their mean over the sector's shares quoted on the
 *   session, so that the sector's index falls by exactly M. Sectors: the BVMT's official classification (ICB),
 *   resource {@code market/bvmt-sectors.csv}, sources in the file. Bound: the worst fall measured on the sector's
 *   index; outside the sector nothing is moved, and the room's index falls by the sector's weight in it.</li>
 *   <li>Bounds: a share can fall by at most the worst fall measured on a replayed share (SERVICOM, −87.4 % from
 *   08/02/2022 to 19/12/2022); the market by at most the worst fall measured on the index, 2018-2026: the COVID crash,
 *   −14.5 % from 20/02/2020 to 23/03/2020 (2022-2026: −11.8 % from 17/07/2026 to 27/10/2026). The 2018-2021 falls are
 *   measured from October to April, outside the season of the dividends the base lacks for those years, and a move
 *   beyond 3 % under the BVMT's COVID regime (18/03 → 05/06/2020) counts as an event, not a market move
 *   (crash-betas.py). Larger crashes would need data the replay does not have (2008, 2011).</li>
 * </ul>
 */
public final class GameMasterCrash {

  private GameMasterCrash() {}

  /** Worst fall of a replayed share, peak to trough (SERVICOM, 2022). */
  public static final double SHARE_MAX_FALL = 0.874;
  /** Worst fall of the market (equal-weighted group-11 index), peak to trough: COVID, 20/02 → 23/03/2020, −14.54 %. */
  public static final double MARKET_MAX_FALL = 0.145;

  /** A size the game master can pick, with where it comes from. */
  public record Marker(String scope, double fallPct, String label, String source) {
    Map<String, Object> toJson() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("scope", scope);
      m.put("fallPct", fallPct);
      m.put("label", label);
      m.put("source", source);
      return m;
    }
  }

  public static final List<Marker> MARKERS = List.of(
      new Marker("SHARE", 3.7, "Saut médian", "Médiane des 552 sauts mesurés, 2022-2026 (jump-aftermath.py)"),
      new Marker("SHARE", 6.6, "Plus grand saut", "Plus grand saut mesuré en une séance, 2022-2026"),
      new Marker("SHARE", 30.4, "Baisse médiane d'une action",
          "Médiane des pires baisses (sommet → creux) des 85 actions, 2022-2026 (crash-betas.py)"),
      new Marker("SHARE", 87.4, "Pire baisse mesurée", "SERVICOM, 08/02/2022 → 19/12/2022"),
      new Marker("MARKET", 3.5, "Pire séance du marché", "Indice équipondéré, 16/03/2020 (krach COVID)"),
      new Marker("MARKET", 3.0, "Seuil du coupe-circuit (1 h)",
          "Règlement de parquet de la BVMT, art. 3.7 : l'indice franchit −3 %, la cotation est suspendue une heure"),
      new Marker("MARKET", 5.0, "Seuil du coupe-circuit (fin de séance)",
          "Règlement de parquet de la BVMT, art. 3.7 : l'indice franchit −5 %, la séance est suspendue"),
      new Marker("MARKET", 11.8, "Pire baisse 2022-2026", "Indice équipondéré, 17/07/2026 → 27/10/2026"),
      new Marker("MARKET", 14.5, "Krach COVID (pire baisse mesurée)", "Indice équipondéré, 20/02/2020 → 23/03/2020"));

  /** A sector of the BVMT's classification, with its measured markers. */
  public record Sector(String name, int shares, double worstSession, String worstSessionDate, double worstFall,
      String worstFallPeriod) {
    Map<String, Object> toJson() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("name", name);
      m.put("shares", shares);
      m.put("maxFallPct", Math.round(worstFall * 1000) / 10.0);
      m.put("markers", List.of(
          new Marker("SECTOR", Math.round(worstSession * 1000) / 10.0, "Pire séance du secteur",
              "Indice équipondéré du secteur, " + frenchDate(worstSessionDate) + " (sector-betas.py)").toJson(),
          new Marker("SECTOR", Math.round(worstFall * 1000) / 10.0, "Pire baisse du secteur",
              "Indice équipondéré du secteur, " + frenchPeriod(worstFallPeriod) + " (sector-betas.py)").toJson()));
      return m;
    }
  }

  private static String frenchPeriod(String period) {
    String[] d = period.split(" → ");
    return d.length == 2 ? frenchDate(d[0]) + " → " + frenchDate(d[1]) : period;
  }

  private static String frenchDate(String iso) {
    String[] p = iso.trim().split("-");
    return p.length == 3 ? p[2] + "/" + p[1] + "/" + p[0] : iso;
  }

  /** Sector of each share (provider code), the BVMT's official classification. */
  private static final Map<String, String> SECTOR_OF = com.pif.api.market.BvmtSectors.byIsin();
  /** β of each share against its sector's index (the share included). */
  private static final Map<String, Double> SECTOR_BETAS = new HashMap<>();
  private static final Map<String, Sector> SECTORS = loadSectorBetas();

  private static Map<String, Sector> loadSectorBetas() {
    Map<String, double[]> session = new HashMap<>();
    Map<String, String> sessionDate = new HashMap<>();
    Map<String, double[]> fall = new HashMap<>();
    Map<String, String> fallPeriod = new HashMap<>();
    Map<String, Integer> shares = new HashMap<>();
    for (String[] f : rows("/market/bvmt-sector-betas.csv")) {
      if (f.length < 6) continue;
      switch (f[0].trim()) {
        case "session" -> {
          session.put(f[1].trim(), new double[] {-Double.parseDouble(f[2].trim())});
          sessionDate.put(f[1].trim(), f[4].trim());
        }
        case "drawdown" -> {
          fall.put(f[1].trim(), new double[] {-Double.parseDouble(f[2].trim())});
          fallPeriod.put(f[1].trim(), f[4].trim());
        }
        default -> {
          SECTOR_BETAS.put(f[0].trim(), Double.parseDouble(f[2].trim()));
          shares.merge(f[1].trim(), 1, Integer::sum);
        }
      }
    }
    Map<String, Sector> out = new java.util.TreeMap<>(java.text.Collator.getInstance(java.util.Locale.FRENCH));
    for (var e : fall.entrySet()) {
      String name = e.getKey();
      double[] worstDay = session.getOrDefault(name, new double[] {0});
      out.put(name, new Sector(name, shares.getOrDefault(name, 0), worstDay[0], sessionDate.getOrDefault(name, ""),
          e.getValue()[0], fallPeriod.get(name)));
    }
    return Collections.unmodifiableMap(out);
  }

  private static List<String[]> rows(String resource) {
    List<String[]> out = new ArrayList<>();
    InputStream in = GameMasterCrash.class.getResourceAsStream(resource);
    if (in == null) return out;
    try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      String line;
      boolean header = true;
      while ((line = r.readLine()) != null) {
        if (line.isBlank() || line.startsWith("#")) continue;
        if (header) {
          header = false;
          continue;
        }
        out.add(line.split(",", -1));
      }
    } catch (java.io.IOException e) {
      return new ArrayList<>();
    }
    return out;
  }

  /** The sector of a share (its provider code), or null when the classification has none. */
  public static String sector(String providerSymbol) {
    return SECTOR_OF.get(providerSymbol);
  }

  /** The sectors the game master can crash, with their measured markers. */
  public static Map<String, Sector> sectors() {
    return SECTORS;
  }

  /**
   * The relative displacement of each share of a sector in a sector crash of {@code fall}: β_i / β̄ · ln(1 − fall) in
   * log, β̄ the mean β (a negative one read as 0) of {@code members}, the sector's shares quoted on the session.
   */
  public static Map<String, Double> sectorImpacts(java.util.Collection<String> members, double fall) {
    Map<String, Double> beta = new java.util.TreeMap<>();
    for (String m : members) beta.put(m, Math.max(0, SECTOR_BETAS.getOrDefault(m, 1.0)));
    double mean = beta.values().stream().mapToDouble(Double::doubleValue).average().orElse(0);
    Map<String, Double> out = new java.util.TreeMap<>();
    for (var e : beta.entrySet()) {
      // no measured co-movement at all (cannot happen with the share inside its index): every share falls by M
      double loading = mean > 0 ? e.getValue() / mean : 1;
      out.put(e.getKey(), Math.expm1(loading * Math.log1p(-fall)));
    }
    return out;
  }

  private static final Map<String, String> GROUPS = new HashMap<>();
  private static final Map<String, Double> BETAS = loadBetas();
  /** Mean β (a negative one read as 0) over the index's shares, group 11 (0.734 measured). */
  private static final double INDEX_BETA = indexBeta(BETAS, GROUPS);

  private static double indexBeta(Map<String, Double> betas, Map<String, String> groups) {
    double sum = 0;
    int n = 0;
    for (var e : betas.entrySet()) {
      if (!"11".equals(groups.get(e.getKey()))) continue;
      sum += Math.max(0, e.getValue());
      n++;
    }
    return n == 0 || sum <= 0 ? 1 : sum / n;
  }

  /** The mean β of the index's shares, by which every β is divided. */
  public static double indexBeta() {
    return INDEX_BETA;
  }

  private static Map<String, Double> loadBetas() {
    Map<String, Double> out = new HashMap<>();
    InputStream in = GameMasterCrash.class.getResourceAsStream("/market/bvmt-betas.csv");
    if (in == null) return out;
    try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      String line;
      while ((line = r.readLine()) != null) {
        if (line.isBlank() || line.startsWith("#") || line.startsWith("isin,")) continue;
        String[] f = line.split(",");
        out.put(f[0].trim(), Double.parseDouble(f[1].trim()));
        if (f.length > 4) GROUPS.put(f[0].trim(), f[4].trim());
      }
    } catch (java.io.IOException | RuntimeException e) {
      return new HashMap<>();
    }
    return Collections.unmodifiableMap(out);
  }

  /** β of a share (its provider code); the median measured β (0.49) when the share was not measured. */
  public static double beta(String providerSymbol) {
    Double b = BETAS.get(providerSymbol);
    if (b != null) return b;
    List<Double> all = new ArrayList<>(BETAS.values());
    if (all.isEmpty()) return 1;
    Collections.sort(all);
    return all.get(all.size() / 2);
  }

  /**
   * Relative displacement of a share in a market crash of {@code fall} (0.05 = −5 %): β / β̄ · ln(1 − fall) in log, β̄
   * the mean β of the index's shares.
   */
  public static double marketImpact(double beta, double fall) {
    return Math.expm1(Math.max(0, beta) / INDEX_BETA * Math.log1p(-fall));
  }

  /** The largest fall allowed for that scope (for a sector, the worst fall measured on its index). */
  public static double maxFall(String scope) {
    return maxFall(scope, null);
  }

  public static double maxFall(String scope, String sector) {
    if ("SECTOR".equals(scope)) {
      Sector s = sector == null ? null : SECTORS.get(sector);
      return s == null ? 0 : Math.round(s.worstFall() * 1000) / 1000.0;
    }
    return "MARKET".equals(scope) ? MARKET_MAX_FALL : SHARE_MAX_FALL;
  }

  /**
   * Sessions a displacement takes to be reached when each session can move the price by at most {@code limit}
   * (a fall of 30 % with a 6 % threshold: 6 sessions).
   */
  public static int sessionsToReach(double impact, double limit) {
    if (impact >= 0 || limit <= 0) return 1;
    return Math.max(1, (int) Math.ceil(Math.log1p(impact) / Math.log1p(-limit) - 1e-9));
  }

  /** The bounds and markers shown to the game master. */
  public static Map<String, Object> options() {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("shareMaxFallPct", Math.round(SHARE_MAX_FALL * 1000) / 10.0);
    m.put("marketMaxFallPct", Math.round(MARKET_MAX_FALL * 1000) / 10.0);
    m.put("markers", MARKERS.stream().map(Marker::toJson).toList());
    m.put("sectors", SECTORS.values().stream().map(Sector::toJson).toList());
    m.put("method", "Crash de marché : chaque action baisse selon son β mesuré sur 2022-2026 (Scholes-Williams), "
        + "rapporté au β moyen des actions de l'indice : l'indice de la salle baisse de M. Crash d'un secteur "
        + "(classification officielle) : l'indice du secteur baisse de M, chaque action selon son β "
        + "mesuré face à son secteur ; le reste du marché ne bouge pas. Au-delà du seuil statique, "
        + "la baisse se poursuit sur les séances suivantes. Coupe-circuit (art. 3.7) : si l'indice franchit −3 % "
        + "par rapport à la clôture de la veille, la cotation est suspendue une heure ; à −5 %, jusqu'à la fin de "
        + "la séance, la clôture étant le dernier cours. Le crash s'ajoute au mouvement réel de la séance. Après-choc : "
        + "la volatilité monte puis décroît, selon le GJR-GARCH mesuré sur l'indice (demi-vie 2,3 séances) pour le "
        + "marché, selon la mesure des sauts de cours en Tunisie (demi-vie 1,1 séance) pour un titre ou un secteur.");
    return m;
  }

  // ------------------------------------------------------------------ the players' review

  /** A fill of a player's portfolio. */
  public record Fill(String symbol, String side, int quantity, double price, Instant at) {}

  /**
   * How a portfolio met one move: what it held when the move hit, the value the move took from it, and what it did
   * between the move and the end of the window, valued at the price at the end of the window.
   *
   * @param impacts the move by symbol (relative displacement)
   * @param before price of each symbol just before the move (DT)
   * @param after price of each symbol at the end of the window, or now if the window has not ended (DT)
   */
  public static Map<String, Object> review(Instant at, Instant windowEnd, Map<String, Double> impacts,
      Map<String, Double> before, Map<String, Double> after, List<Fill> fills, boolean falseNews) {
    Map<String, Integer> held = new HashMap<>();
    for (Fill f : fills) {
      if (!f.at().isBefore(at)) continue;
      held.merge(f.symbol(), "BUY".equals(f.side()) ? f.quantity() : -f.quantity(), Integer::sum);
    }
    double exposure = 0;
    double hit = 0;
    for (var e : impacts.entrySet()) {
      int q = held.getOrDefault(e.getKey(), 0);
      Double p = before.get(e.getKey());
      if (q <= 0 || p == null) continue;
      exposure += q * p;
      hit += q * p * e.getValue();
    }
    double sold = 0;
    double bought = 0;
    double effect = 0;
    for (Fill f : fills) {
      if (f.at().isBefore(at) || !f.at().isBefore(windowEnd) || !impacts.containsKey(f.symbol())) continue;
      Double ref = after.get(f.symbol());
      if (ref == null) continue;
      double value = f.quantity() * f.price();
      if ("SELL".equals(f.side())) {
        sold += value;
        effect += f.quantity() * (f.price() - ref);
      } else {
        bought += value;
        effect += f.quantity() * (ref - f.price());
      }
    }
    boolean down = impacts.values().stream().mapToDouble(Double::doubleValue).sum() < 0;
    String reaction;
    if (sold > 0 && bought > 0) reaction = "MIXED";
    else if (sold > 0) reaction = down ? "SOLD_INTO_FALL" : "SOLD_INTO_RISE";
    else if (bought > 0) reaction = down ? "BOUGHT_THE_DIP" : falseNews ? "BOUGHT_FALSE_NEWS" : "BOUGHT_INTO_RISE";
    else reaction = exposure > 0 ? "HELD" : "NOT_EXPOSED";
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("reaction", reaction);
    m.put("exposure", round(exposure));
    m.put("hit", round(hit));
    m.put("sold", round(sold));
    m.put("bought", round(bought));
    m.put("reactionEffect", round(effect));
    return m;
  }

  private static double round(double v) {
    return Math.round(v * 1000) / 1000.0;
  }
}
