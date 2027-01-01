package com.pif.api.rooms;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.BvmtReplay.Decay;
import com.pif.api.market.BvmtReplay.Footprint;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * A shock in a room replaying BVMT sessions: a jump of one share's price, with a piece of news the players must
 * verify. The shock is a displacement D of the share in that room only, applied by the same engine as the desk (the
 * static and dynamic thresholds, the 10-minute reservation and the reopening fixing apply), so a shock beyond ± 2 %
 * reserves the share and one beyond the static threshold carries over to the next session.
 *
 * <p>Everything is measured on the BVMT sessions 2022-2026 (market-data/calibration/jump-aftermath.py, results in
 * market-data/calibration/results/jump_aftermath.json): jumps of continuous-market shares detected by the Lee and
 * Mykland (2008) test on returns net of the market and of dividends.
 * <ul>
 *   <li>Frequency: {@value #RATE_PER_SHARE_PER_SESSION} jumps per share per session (3.51 a year), arrivals of a
 *   Poisson process over the continuous shares quoted on the room's session.</li>
 *   <li>Size: |J| drawn from the measured distribution (inverse cumulative distribution, 21 quantiles); downward with
 *   probability {@value #NEGATIVE_SHARE}.</li>
 *   <li>Persistence: a BVMT jump does not reverse (103 % of it is still there after 5 sessions), so the displacement
 *   is permanent. News later shown to be false reverses over a year (Kogan, Moskowitz and Niessner 2023), which is
 *   almost nothing within a game: trading on it leaves the player at a price the facts never justified.</li>
 * </ul>
 * Draws are seeded by the room's salt and the shock's index: the same room replays the same shocks.
 */
public final class RoomShock {

  private RoomShock() {}

  /** Jumps per continuous share per session (median over 32 shares, 2022-2026). */
  public static final double RATE_PER_SHARE_PER_SESSION = 0.014;
  /** Share of downward jumps. */
  public static final double NEGATIVE_SHARE = 0.303;
  /** |J| (log, net of the market) at q = 0, 0.05, …, 1. */
  static final double[] ABS_QUANTILES = {0.0096, 0.0179, 0.0209, 0.0236, 0.0254, 0.0275, 0.0289, 0.0304, 0.0320,
      0.0343, 0.0368, 0.0387, 0.0406, 0.0430, 0.0461, 0.0486, 0.0511, 0.0535, 0.0549, 0.0573, 0.0658};

  private static final long DAY_MS = Footprints.DAY_MS;

  /** A news item: its kind, how verifiable it is, and its text ({@code %s}: the share). */
  record Template(String id, String type, String verification, boolean up, String headline, String body) {}

  /**
   * The news mix is a teaching choice (it is not in the price data): within a direction, each kind is equally
   * likely. FALSE: proven false later; UNVERIFIED: no source can confirm it; CONFIRMED: published by the company.
   */
  static final List<Template> TEMPLATES = List.of(
      new Template("fn-dividend", "FAKE_NEWS", "FALSE", true, "Dividende exceptionnel annoncé sur %s",
          "Un visuel circule sur les réseaux. Ni la société ni la Bourse n'ont publié de communiqué."),
      new Template("fn-buyback", "FAKE_NEWS", "FALSE", true, "Rachat d'actions « confirmé » sur %s",
          "Une diapositive sans en-tête ni signature. Le titre bouge avant que quelqu'un ne vérifie."),
      new Template("rumor-bid", "RUMOR", "UNVERIFIED", true, "Rumeur d'offre publique sur %s",
          "Un compte anonyme parle d'une offre « dans les 48 h ». Le CMF n'a rien publié."),
      new Template("rumor-flow", "RUMOR", "UNVERIFIED", true, "Gros ordre acheteur étranger sur %s",
          "Un intermédiaire aurait reçu un ordre important. Personne ne signe l'information."),
      new Template("news-results-up", "SHOCK", "CONFIRMED", true, "Résultats de %s au-dessus des attentes",
          "Communiqué de la société (exercice de la salle) : chiffre d'affaires et résultat en hausse."),
      new Template("fn-ceo", "FAKE_NEWS", "FALSE", false, "Démission inventée du directeur général de %s",
          "Une capture d'écran circule sans source primaire. La société n'a rien annoncé."),
      new Template("fn-hack", "FAKE_NEWS", "FALSE", false, "Cyberattaque inventée chez %s",
          "Un fil affirme que les systèmes sont tombés. Aucune autorité ne le confirme."),
      new Template("rumor-tax", "RUMOR", "UNVERIFIED", false, "Rumeur de redressement fiscal chez %s",
          "Source unique, non nommée. Rien dans les publications officielles."),
      new Template("rumor-seller", "RUMOR", "UNVERIFIED", false, "« Gros vendeur avant l'ouverture » sur %s",
          "Aucun carnet public ne le montre. Piège classique du biais de confirmation."),
      new Template("news-warning", "SHOCK", "CONFIRMED", false, "Avertissement sur résultats de %s",
          "Communiqué de la société (exercice de la salle) : résultat attendu en baisse."));

  /** A drawn shock: when, on which share, its relative displacement, and its news. */
  public record Draw(Instant at, String symbol, String providerSymbol, double impact, Template news) {

    public Decay decay() {
      return "FALSE".equals(news.verification()) ? Decay.ONE_YEAR : Decay.PERMANENT;
    }
  }

  /** A share that can take a shock at that instant: quoted on the session and traded continuously. */
  public record Candidate(String symbol, String providerSymbol, String name) {}

  /** A generator per (room, shock): SplittableRandom mixes its seed, so neighbouring indices draw independently. */
  private static SplittableRandom rng(String salt, int index) {
    return new SplittableRandom((salt == null ? "room" : salt).hashCode() * 1_000_003L + index * 7_919L);
  }

  /**
   * Arrival of the shock number {@code index} after {@code from}: the waiting time of a Poisson process of rate
   * λ = {@link #RATE_PER_SHARE_PER_SESSION} × n sessions⁻¹ (n continuous shares), drawn by inversion.
   */
  public static Instant nextArrival(String salt, int index, Instant from, int shares) {
    if (shares <= 0) return null;
    double u = rng(salt, index).nextDouble();
    double sessions = -Math.log(1 - u) / (RATE_PER_SHARE_PER_SESSION * shares);
    return from.plusMillis(Math.max(1, Math.round(sessions * DAY_MS)));
  }

  /** The shock number {@code index} at {@code at}: share, direction, size and news, from the same seed. */
  public static Draw draw(String salt, int index, Instant at, List<Candidate> candidates) {
    SplittableRandom r = rng(salt + ":shock", index);
    Candidate share = candidates.get(r.nextInt(candidates.size()));
    boolean down = r.nextDouble() < NEGATIVE_SHARE;
    double size = absQuantile(r.nextDouble());
    List<Template> same = TEMPLATES.stream().filter(t -> t.up() != down).toList();
    Template news = same.get(r.nextInt(same.size()));
    double impact = Math.expm1(down ? -size : size);
    return new Draw(at, share.symbol(), share.providerSymbol(), impact, news);
  }

  /** The news template {@code id}. */
  static Template template(String id) {
    return TEMPLATES.stream().filter(t -> t.id().equals(id)).findFirst().orElse(TEMPLATES.get(0));
  }

  /** Inverse cumulative distribution of |J|, linear between the measured quantiles. */
  static double absQuantile(double u) {
    double x = Math.max(0, Math.min(1, u)) * (ABS_QUANTILES.length - 1);
    int i = Math.min(ABS_QUANTILES.length - 2, (int) Math.floor(x));
    return ABS_QUANTILES[i] + (ABS_QUANTILES[i + 1] - ABS_QUANTILES[i]) * (x - i);
  }

  /** The room event for a shock (its news, the move and what the engine does with it). */
  public static Map<String, Object> event(Draw d, String name, int index, Instant reservedUntil, String trigger) {
    Map<String, Object> m = new LinkedHashMap<>();
    String label = label(d, name);
    m.put("perturbationId", d.news().id() + "#" + index);
    m.put("templateId", d.news().id());
    m.put("type", d.news().type());
    m.put("headline", String.format(d.news().headline(), label));
    m.put("body", d.news().body());
    m.put("verification", d.news().verification());
    m.put("fiction", true);
    m.put("disclaimer", "Fiction pédagogique Arena : ce n'est pas une information réelle sur cette société.");
    m.put("tickIndex", index);
    m.put("trigger", trigger);
    m.put("roomTime", d.at().toString());
    double pct = Math.round(d.impact() * 10_000.0) / 100.0;
    m.put("shockPct", pct);
    m.put("symbols", List.of(d.symbol()));
    m.put("share", d.providerSymbol());
    m.put("moves", List.of(Map.of("symbol", d.symbol(), "shockPct", pct)));
    m.put("decay", d.decay().name());
    if (reservedUntil != null) m.put("reservedUntil", reservedUntil.toString());
    return m;
  }

  /** The share as players know it: its usual name, else its symbol. */
  static String label(Draw d, String name) {
    return name == null || name.isBlank() ? d.symbol() : name;
  }

  /** The shock as stored in the room's state ({@code share}: the share's code, whatever line lists it). */
  public static Map<String, Object> stored(Draw d, String name, int index, Instant reservedUntil) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("perturbationId", d.news().id() + "#" + index);
    m.put("at", d.at().toString());
    m.put("symbol", d.symbol());
    m.put("share", d.providerSymbol());
    m.put("impact", d.impact());
    m.put("decay", d.decay().name());
    if (reservedUntil != null) m.put("reservedUntil", reservedUntil.toString());
    m.put("headline", d.news().headline().formatted(label(d, name)));
    m.put("body", d.news().body());
    m.put("type", d.news().type());
    m.put("verification", d.news().verification());
    m.put("shockPct", Math.round(d.impact() * 10_000.0) / 100.0);
    return m;
  }

  /** The room's shocks every player sees, by share (its provider code), as engine footprints. */
  public static RoomShocks footprints(Map<String, Object> state) {
    return footprints(state, null);
  }

  /**
   * What displaces a portfolio's view of the room's market: the shocks by share (keyed by provider code), and the
   * circuit-breaker suspensions, which apply to every share.
   */
  public record RoomShocks(Map<String, List<Footprint>> byShare, List<Footprint> suspensions) {
    public static final RoomShocks NONE = new RoomShocks(Map.of(), List.of());

    /** Everything that displaces or suspends this share. */
    public List<Footprint> on(String providerSymbol) {
      List<Footprint> own = providerSymbol == null ? List.of() : byShare.getOrDefault(providerSymbol, List.of());
      if (suspensions.isEmpty()) return own;
      List<Footprint> all = new ArrayList<>(own);
      all.addAll(suspensions);
      return all;
    }
  }

  /**
   * The shocks a portfolio sees, by share: those of the whole room, and those the game master aimed at it (an entry
   * with {@code portfolios} applies to those portfolios only).
   */
  public static RoomShocks footprints(Map<String, Object> state, java.util.UUID portfolioId) {
    return new RoomShocks(byShare(state, portfolioId), suspensions(state, portfolioId));
  }

  /** The circuit-breaker suspensions a portfolio sees. */
  public static List<Footprint> suspensions(Map<String, Object> state, java.util.UUID portfolioId) {
    return halts(state, portfolioId).stream().map(CircuitBreaker.Halt::footprint).toList();
  }

  /** The suspensions stored in the room's state that apply to {@code portfolioId}. */
  public static List<CircuitBreaker.Halt> halts(Map<String, Object> state, java.util.UUID portfolioId) {
    List<CircuitBreaker.Halt> out = new ArrayList<>();
    if (state == null || !(state.get("halts") instanceof List<?> list)) return out;
    for (Object item : list) {
      if (!(item instanceof Map<?, ?> h) || !aimsAt(h, portfolioId)) continue;
      if (h.get("excludes") instanceof List<?> ex && portfolioId != null && ex.contains(portfolioId.toString())) continue;
      try {
        out.add(new CircuitBreaker.Halt(((Number) h.get("level")).intValue(), Instant.parse(String.valueOf(h.get("at"))),
            Instant.parse(String.valueOf(h.get("until"))), ((Number) h.get("indexPct")).doubleValue()));
      } catch (RuntimeException ignored) {
        // a malformed entry is skipped, never fatal to quoting
      }
    }
    return out;
  }

  /** The room's shocks a portfolio sees, by share. */
  public static Map<String, List<Footprint>> byShare(Map<String, Object> state, java.util.UUID portfolioId) {
    Map<String, List<Footprint>> out = new LinkedHashMap<>();
    if (state == null || !(state.get("shocks") instanceof List<?> list)) return out;
    // the size of each market crash: its after-shock moves every share with the market
    Map<String, Double> marketFalls = new java.util.HashMap<>();
    // a sector crash: its shares' after-shocks share one draw (the sector moves together), each by its own size
    java.util.Set<String> sectorCrashes = new java.util.HashSet<>();
    if (state.get("crashes") instanceof List<?> crashes) {
      for (Object o : crashes) {
        if (o instanceof Map<?, ?> c && "MARKET".equals(c.get("scope")) && c.get("fallPct") instanceof Number f) {
          marketFalls.put(String.valueOf(c.get("crashId")), f.doubleValue() / 100);
        }
        if (o instanceof Map<?, ?> c && "SECTOR".equals(c.get("scope"))) sectorCrashes.add(String.valueOf(c.get("crashId")));
      }
    }
    for (Object item : list) {
      if (!(item instanceof Map<?, ?> s)) continue;
      if (!aimsAt(s, portfolioId)) continue;
      try {
        Instant at = Instant.parse(String.valueOf(s.get("at")));
        double impact = ((Number) s.get("impact")).doubleValue();
        Instant reserved = s.get("reservedUntil") == null ? null : Instant.parse(String.valueOf(s.get("reservedUntil")));
        Decay decay = Decay.valueOf(String.valueOf(s.get("decay")));
        String share = String.valueOf(s.get("share") != null ? s.get("share") : s.get("symbol"));
        List<Footprint> fp = out.computeIfAbsent(share, k -> new ArrayList<>());
        fp.add(new Footprint(at, impact, reserved, decay));
        // the after-shock: more volatility for a few sessions (AfterShock)
        double limit = s.get("limit") instanceof Number l ? l.doubleValue() : BvmtReplay.PROFILE.staticContinuous();
        Double fall = s.get("crashId") == null ? null : marketFalls.get(String.valueOf(s.get("crashId")));
        if (fall != null) {
          double loading = Math.log1p(impact) / Math.log1p(-fall);
          fp.addAll(AfterShock.afterMarket(at, fall, BvmtReplay.PROFILE.staticContinuous(), loading,
              String.valueOf(s.get("crashId")).hashCode()));
        } else if (s.get("orderId") != null) {
          // a massive order is a trade, not news: its footprint decays (Bucci et al. 2019), no after-shock is measured
        } else if (s.get("crashId") != null && sectorCrashes.contains(String.valueOf(s.get("crashId")))) {
          fp.addAll(AfterShock.afterShare(at, impact, limit, String.valueOf(s.get("crashId")).hashCode()));
        } else {
          fp.addAll(AfterShock.afterShare(at, impact, limit, at.toEpochMilli() * 31 + share.hashCode()));
        }
      } catch (RuntimeException ignored) {
        // a malformed entry is skipped, never fatal to quoting
      }
    }
    return out;
  }

  /** Whether a stored shock applies to {@code portfolioId} (a shock without target applies to everyone). */
  static boolean aimsAt(Map<?, ?> shock, java.util.UUID portfolioId) {
    if (!(shock.get("portfolios") instanceof List<?> targets)) return true;
    return portfolioId != null && targets.contains(portfolioId.toString());
  }

  /** The state after several shocks at once (a game master's crash), the next arrival unchanged. */
  public static Map<String, Object> appendAll(Map<String, Object> state, List<Map<String, Object>> shocks,
      Map<String, Object> crash) {
    Map<String, Object> out = append(state, null, null);
    List<Object> all = new ArrayList<>((List<?>) out.get("shocks"));
    all.addAll(shocks);
    out.put("shocks", all);
    List<Object> crashes = new ArrayList<>();
    if (out.get("crashes") instanceof List<?> l) crashes.addAll(l);
    crashes.add(crash);
    out.put("crashes", crashes);
    return out;
  }

  /** The next scheduled arrival stored in the room's state, or null. */
  public static Instant nextAt(Map<String, Object> state) {
    if (state == null || state.get("nextShockAt") == null) return null;
    try {
      return Instant.parse(String.valueOf(state.get("nextShockAt")));
    } catch (RuntimeException e) {
      return null;
    }
  }

  /** The state after one more shock (and the next arrival, if known). */
  public static Map<String, Object> append(Map<String, Object> state, Map<String, Object> shock, Instant next) {
    Map<String, Object> out = state == null ? new LinkedHashMap<>() : new LinkedHashMap<>(state);
    List<Object> shocks = new ArrayList<>();
    if (out.get("shocks") instanceof List<?> l) shocks.addAll(l);
    if (shock != null) shocks.add(shock);
    out.put("shocks", shocks);
    out.remove("book");
    out.remove("nextPulseAt");
    if (next != null) out.put("nextShockAt", next.toString());
    return out;
  }

  /** Constants of the replay used here. */
  static final class Footprints {
    static final long DAY_MS = com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY
        * com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;

    private Footprints() {}
  }

  /** Whether a shock of this size on a continuous share crosses the dynamic threshold (it then reserves the share). */
  public static boolean reserves(double impact) {
    return Math.abs(impact) > BvmtReplay.PROFILE.dynamicContinuous();
  }
}
