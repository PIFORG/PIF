package com.pif.api.rooms;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A massive order of a fictional player, set by the game master: a share, a side, and a size R in multiples of the
 * share's mean daily volume V (the 21 sessions before, the V of the engine's impact). It goes through the same latent
 * book as a player's order (BvmtReplay): buying Q = R·V shares moves the marginal price by κ√Q = Y·σ·√R, Y = 1; the
 * move stops at the thresholds in force (a move beyond ± 2 % reserves the share for 10 minutes) and then decays as a
 * trade's footprint (Bucci et al. 2019: 2/3 at the session's close, 1/3 fifty sessions later).
 *
 * <p>Measured on the BVMT continuous shares 2022-2026 (market-data/calibration/massive-orders.py,
 * results/massive_orders.json), 56 478 sessions of 49 shares, R = volume / mean volume of the 21 sessions before:
 * <ul>
 *   <li>Sessions whose volume went through the book (trades up at least half as much as volume): the median
 *   |r| / σ grows as √R, 0.51 to 0.56 × √R from R = 1.2 to R = 12.6, slope 0.495 in log, the exponent of the
 *   square-root law. Sessions whose volume came in a few large trades (negotiated blocks, 35 % of the sessions at
 *   R ≥ 5) do not move the price (|r| / σ ≈ 0.25-0.55): a fictional massive order is an order through the book.</li>
 *   <li>Sizes: R reaches 2.6 one session in 10 and 4.5 one in 20; among sessions at R ≥ 5 through the book, the
 *   median is 6.8 and the 90th percentile 12.9. Bound: R = 20, the top of the last bracket with at least 100 sessions
 *   through the book, where the law is verified.</li>
 *   <li>Arrivals are not drawn at random: sessions of large volume are often news days, which the rooms already draw
 *   (RoomShock); drawing both would count the same days twice. The game master sets them.</li>
 * </ul>
 *
 * <p>What a player is told depends on their declared level (users.experience_level, a pedagogical setting): an
 * advanced player sees what a real BVMT screen shows (the price and an unusual volume, neither the side nor who); an
 * intermediate one also the side; a beginner the order, its size and the law that moves the price. The game master
 * and the review name it.
 */
public final class MassiveOrder {

  private MassiveOrder() {}

  /** Largest size, in multiples of the mean daily volume. */
  public static final double MAX_MULTIPLE = 20;

  /** A size the game master can pick (multiple of the mean daily volume), with where it comes from. */
  public record Marker(double multiple, String label, String source) {
    Map<String, Object> toJson() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("multiple", multiple);
      m.put("label", label);
      m.put("source", source);
      return m;
    }
  }

  public static final List<Marker> MARKERS = List.of(
      new Marker(2.6, "Séance chargée",
          "Volume atteint une séance sur 10, actions du marché continu, 2022-2026 (massive-orders.py)"),
      new Marker(4.5, "Grosse séance",
          "Volume atteint une séance sur 20, 2022-2026 (massive-orders.py)"),
      new Marker(6.8, "Gros ordre médian",
          "Médiane des séances à 5 fois le volume moyen ou plus passées par le carnet (massive-orders.py)"),
      new Marker(12.9, "Très gros ordre",
          "90e centile des séances à 5 fois le volume moyen ou plus passées par le carnet (massive-orders.py)"));

  /**
   * The relative move of the marginal price after buying (or selling) {@code quantity} shares at once in a latent
   * book of depth κ: +κ√Q for a buy (the Q-th share costs ask·(1 + κ√Q)), −κ√Q for a sale, floored above −100 %.
   */
  public static double impact(double kappa, double quantity, boolean buy) {
    double move = kappa * Math.sqrt(Math.max(0, quantity));
    return buy ? move : -Math.min(move, 0.99);
  }

  /** The bounds and markers shown to the game master. */
  public static Map<String, Object> options() {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("maxMultiple", MAX_MULTIPLE);
    m.put("markers", MARKERS.stream().map(Marker::toJson).toList());
    m.put("method", "Ordre massif d'un joueur fictif : R fois le volume moyen des 21 dernières séances, passé dans le "
        + "carnet de la salle comme l'ordre d'un joueur. Loi en racine carrée : le prix bouge de σ × √R (vérifiée sur "
        + "le marché tunisien, pente 0,495), s'arrête aux seuils (réservation au-delà de ± 2 %), puis l'impact se résorbe : 2/3 "
        + "à la clôture, 1/3 après 50 séances. Les joueurs avancés voient le prix et un volume inhabituel, comme sur "
        + "un écran réel ; les intermédiaires aussi le sens ; les débutants l'ordre et la loi.");
    return m;
  }

  /** The level texts of a massive order: what each declared level is told. */
  public static Map<String, Map<String, Object>> byLevel(String share, boolean buy, double multiple, long quantity,
      double sigma, double impact) {
    String r = number(multiple, 1);
    Map<String, Map<String, Object>> out = new LinkedHashMap<>();
    out.put("ADVANCED", text("Volume inhabituel sur " + share,
        "Le volume échangé atteint " + r + " fois sa moyenne des 21 dernières séances.", false));
    out.put("INTERMEDIATE", text("Gros ordre " + (buy ? "à l'achat" : "à la vente") + " sur " + share,
        "Un intervenant " + (buy ? "achète" : "vend") + " " + r + " fois le volume moyen d'une séance. Le prix "
            + (buy ? "monte" : "baisse") + " tant que l'ordre traverse le carnet, puis une partie du mouvement se "
            + "résorbe.", true));
    out.put("BEGINNER", text("Un gros " + (buy ? "acheteur" : "vendeur") + " fictif entre sur " + share,
        "Il " + (buy ? "achète" : "vend") + " " + String.format(Locale.FRANCE, "%,d", quantity).replace('\u202f', ' ')
            + " titres, " + r + " fois le volume moyen d'une séance. Loi en racine carrée : le prix bouge d'environ "
            + "σ × √R = " + number(sigma * 100, 2) + " % × √" + r + " ≈ " + (buy ? "+" : "−")
            + number(Math.abs(impact) * 100, 1) + " % (dans la limite des seuils de la séance). Ensuite l'impact se "
            + "résorbe en partie : 2/3 restent à la clôture, 1/3 après 50 séances.", true));
    return out;
  }

  private static Map<String, Object> text(String headline, String body, boolean sideShown) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("headline", headline);
    m.put("body", body);
    m.put("sideShown", sideShown);
    return m;
  }

  static String number(double v, int decimals) {
    String t = String.format(Locale.ROOT, "%." + decimals + "f", v);
    if (t.contains(".")) t = t.replaceAll("0+$", "").replaceAll("\\.$", "");
    return t.replace('.', ',');
  }

  /** The level a user's text is chosen by: their declared experience level, BEGINNER by default. */
  public static String level(String experienceLevel) {
    return experienceLevel == null || !List.of("BEGINNER", "INTERMEDIATE", "ADVANCED").contains(experienceLevel)
        ? "BEGINNER" : experienceLevel;
  }
}
