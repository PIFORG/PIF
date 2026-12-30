package com.pif.api.learning.stories;

import com.pif.api.finance.NumericRules;
import com.pif.api.web.NumberText;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * FinStories. Scenes are rendered by the web player as motion graphics;
 * every number shown is computed below from the stated assumptions, so the story and its arithmetic stay consistent.
 */
public final class StoryCatalog {

  private StoryCatalog() {}

  /** {@code visual} keeps the property order of the scene's visual object. */
  public record StoryScene(String id, String kind, int durationMs, String caption, Map<String, Object> visual) {
    public Map<String, Object> toJson() {
      Map<String, Object> out = new LinkedHashMap<>();
      out.put("id", id);
      out.put("kind", kind);
      out.put("durationMs", durationMs);
      out.put("caption", caption);
      out.put("visual", visual);
      return out;
    }
  }

  public record StoryDefinition(String slug, int version, String title, String character, String summary,
      String competency, String level, String relatedMissionSlug, List<StoryScene> scenes) {

    public StoryDefinition withVersion(int newVersion, List<StoryScene> newScenes) {
      return new StoryDefinition(slug, newVersion, title, character, summary, competency, level, relatedMissionSlug,
          newScenes);
    }
  }

  /** Media metadata only. No generated video exists, so the player renders the scenes itself. */
  public static Map<String, Object> media() {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("videoUrl", null);
    out.put("posterUrl", null);
    out.put("format", "MOTION_GRAPHICS");
    return out;
  }

  private static double round(double v) {
    return NumericRules.round(v * 100) / 100;
  }

  private static String fmt(double v) {
    return NumberText.toLocaleEnUs(v, 0, 2);
  }

  private static String locale(double v) {
    return NumberText.toLocaleEnUs(v);
  }

  private static final String ASK = "What would YOU do? A or B? Comment A or B.";

  /* --- Inès' First Week: mission 1 (rumor) --- */
  private static final double INES_START = 10_000;
  private static final double NOVATECH_OPEN = 48;
  private static final double NOVATECH_RUMOR = 52;
  private static final double RUMOR_FILL = 52.30;
  private static final int RUMOR_SHARES = (int) Math.floor(INES_START / RUMOR_FILL);
  private static final double RUMOR_COST = round(RUMOR_SHARES * RUMOR_FILL);
  private static final double RUMOR_CASH_LEFT = round(INES_START - RUMOR_COST);
  private static final double RUMOR_DENIAL_PRICE = 46;
  private static final double RUMOR_AFTER = round(RUMOR_SHARES * RUMOR_DENIAL_PRICE + RUMOR_CASH_LEFT);
  /** Brief shows −1203 (integer); exact mark-to-market is 1,203.30. */
  private static final double RUMOR_LOSS = NumericRules.round(INES_START - RUMOR_AFTER);

  /* --- mission 2 (stop) --- */
  private static final int STOP_SHARES = 50;
  private static final double STOP_ENTRY = 46;
  private static final double STOP_COST = round(STOP_SHARES * STOP_ENTRY);
  private static final double STOP_MAX_LOSS = 150;
  private static final double STOP_LEVEL = 43;
  private static final double STOP_FILL = 42.60;
  private static final double STOP_LOSS_A = round((STOP_FILL - STOP_ENTRY) * STOP_SHARES);
  private static final double STOP_HOLD_PRICE = 37;
  private static final double STOP_LOSS_B = round((STOP_HOLD_PRICE - STOP_ENTRY) * STOP_SHARES);

  /* --- mission 3 (leverage) --- */
  private static final double AERIS_PRICE = 20;
  private static final double LEVERAGE_RISK = 1_000;
  private static final int LEVERAGE_SHARES_A = 250;
  private static final int LEVERAGE_SHARES_B = 50;
  private static final double LEVERAGE_MOVE = -0.10;
  private static final double LEVERAGE_LOSS_A = round(LEVERAGE_SHARES_A * AERIS_PRICE * (-LEVERAGE_MOVE));
  private static final double LEVERAGE_LOSS_B = round(LEVERAGE_SHARES_B * AERIS_PRICE * (-LEVERAGE_MOVE));
  private static final double PHANTOM_RISKY = 7_847;
  private static final double PHANTOM_PRUDENT = 9_730;

  /* --- Harissa Challenge: mission 1 (PER/buzz) --- */
  private static final double HARISSA_START = 10_000;
  private static final double FELFLA_CLOSE = 8.000;
  private static final double FELFLA_OPEN = 8.320;
  private static final double FELFLA_BLOCKED = 8.480;
  private static final int FELFLA_SHARES = 1_000;
  private static final double FELFLA_FILL = 9.300;
  private static final double FELFLA_CLOSE_DAY = 8.450;
  private static final double INES_BUZZ_PNL = -1_028;
  private static final double MALEK_BUZZ_PNL = 804;

  /* --- mission 2 (forced seller) --- */
  private static final double LIMIT_A = 8.200;
  private static final double LIMIT_B = 8.000;
  private static final double RESUME_FILL = 8.150;
  private static final double FORCE_SELL = 8.740;
  private static final double FORCE_PNL_A = 421;

  /* --- mission 3 (consensus) --- */
  private static final double CONSENSUS_PRICE = 9.000;
  private static final double RESULTS_OPEN = 8.640;
  private static final double CONSENSUS_LOSS_A = -180;
  private static final double WAIT_BUY = 8.600;
  private static final double WAIT_SELL = 9.000;
  private static final double CONSENSUS_PNL_B = 224;
  private static final double MALEK_TOTAL = 624;

  /*
   * --- Piazza Affari (Milan, advanced): the real days of content/stories/histoire-03-piazza-affari.md, section 9.
   * Each mission: 10,000 €, 0.1 % fees on every buy and sell, everything sold at the last price quoted.
   * 10-year BTP: modified duration 8.5 (one point of yield ≈ 8.5 % of price), interest accrued on actual/365 days.
   */
  private static final double PIAZZA_STAKE = 10_000;
  private static final double PIAZZA_FEE = 0.001;
  private static final double BTP_DURATION = 8.5;
  /** Spread over the German Bund, in basis points: end of April 2018, then 29 May 2018 (ANSA). */
  private static final double SPREAD_APRIL = 115;
  private static final double SPREAD_MAY29 = 300;
  /** 29 May 2018 close, deduced from the 30 May fall (3.02 % + 10 bp); 1 June: government sworn in (Bloomberg). */
  private static final double BTP_YIELD_MAY29 = 3.12;
  private static final double BTP_YIELD_JUNE1 = 2.63;
  private static final double SPREAD_JUNE1 = 225;
  /** 23 October 2018: the European Commission rejects the budget (ANSA). */
  private static final double BTP_YIELD_OCT23 = 3.59;
  private static final double SPREAD_OCT23 = 318;
  /** Price change of the BTP (%) and the P&L of a 10,000 € round trip, interest and both fees included. */
  private static double btpPricePct(double buyYield, double sellYield) {
    return -BTP_DURATION * (sellYield - buyYield);
  }

  private static double btpRoundTrip(double buyYield, double sellYield, int days) {
    double value = PIAZZA_STAKE * (1 + btpPricePct(buyYield, sellYield) / 100 + buyYield / 100 * days / 365);
    return round(value - PIAZZA_STAKE - PIAZZA_STAKE * PIAZZA_FEE - value * PIAZZA_FEE);
  }

  private static final double FEAR_PRICE_PCT = round(btpPricePct(BTP_YIELD_MAY29, BTP_YIELD_JUNE1));
  /** 29 May → 1 June 2018: +398.65 €. */
  private static final double FEAR_PNL = btpRoundTrip(BTP_YIELD_MAY29, BTP_YIELD_JUNE1, 3);
  private static final double RELIEF_PRICE_PCT = round(btpPricePct(BTP_YIELD_JUNE1, BTP_YIELD_OCT23));
  /** 1 June → 23 October 2018: −731.53 €. */
  private static final double RELIEF_PNL = btpRoundTrip(BTP_YIELD_JUNE1, BTP_YIELD_OCT23, 144);
  /** Intesa Sanpaolo, 7-8 August 2023: stop at −5 %, Tuesday open −8.01 %, close −8.7 % (CNBC, FinanzaOnline). */
  private static final double INTESA_STOP_PCT = 5;
  private static final double INTESA_OPEN_PCT = 8.01;
  private static final double INTESA_CLOSE_PCT = 8.7;
  /** Already held: only the sale fee counts. −810.20 €. */
  private static final double NIGHT_STOP_PNL = round(PIAZZA_STAKE * (1 - INTESA_OPEN_PCT / 100) * (1 - PIAZZA_FEE)
      - PIAZZA_STAKE);
  /** Billion € lost by Italian banks in market value on 8 August 2023, against the tax first estimated (Bloomberg). */
  private static final double BANKS_LOST_BN = 9;
  private static final double TAX_ESTIMATE_BN = 4.9;

  private static Map<String, Object> visual(Object... keyValues) {
    Map<String, Object> out = new LinkedHashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) out.put((String) keyValues[i], keyValues[i + 1]);
    return out;
  }

  private static Map<String, Object> slice(String label, double pct) {
    return visual("label", label, "pct", pct);
  }

  private static StoryScene scene(String id, String kind, int durationMs, String caption, Map<String, Object> visual) {
    return new StoryScene(id, kind, durationMs, caption, visual);
  }

  public static final List<StoryDefinition> STORIES = List.of(
      new StoryDefinition("ines-premiere-semaine", 1, "Inès' First Week", "INES",
          "Inès opens a 10,000 DT training account. Three decisions — a rumor, a stop-loss, and leverage — shape her first week.",
          "MARKET_UNDERSTANDING", "ROOKIE", "my-first-trade", List.of(
              /* Mission 1 — rumor */
              scene("i1", "SETUP", 6000, "Meet Inès. She has a " + fmt(INES_START) + " DT training account. Her mentor "
                  + "Karim watches as NovaTech trades near " + fmt(NOVATECH_OPEN) + " DT.",
                  visual("type", "intro", "character", "INES", "amount", INES_START)),
              scene("i2", "SETUP", 6000, "A rumor hits the chat: NovaTech may win a big contract. The price climbs from "
                  + fmt(NOVATECH_OPEN) + " to " + fmt(NOVATECH_RUMOR) + " DT — up about 8 %.",
                  visual("type", "chart", "series", List.of(48, 48.5, 49.2, 50.1, 51.4, NOVATECH_RUMOR), "tone", "up",
                      "label", "NovaTech price (DT)")),
              scene("i3", "DECISION", 7000, "A: buy everything now at the market. B: wait for an official announcement. "
                  + ASK,
                  visual("type", "headline", "text", "Rumor: NovaTech contract about to land", "sentiment", "POSITIVE")),
              scene("i4", "PATH_A", 7000, "If you chose A: her market buy fills at " + locale(RUMOR_FILL) + " DT. Later "
                  + "the company denies the rumor. Her account is down about " + fmt(RUMOR_LOSS) + " DT.",
                  visual("type", "outcome", "from", INES_START, "to", RUMOR_AFTER, "label", "After the denial")),
              scene("i5", "REWIND", 3000, "Let's rewind — back to the rumor.", visual("type", "rewind")),
              scene("i6", "PATH_B", 6000, "If you chose B: Inès waits. No trade. Her account stays at "
                  + fmt(INES_START) + " DT.",
                  visual("type", "outcome", "from", INES_START, "to", INES_START, "label", "No trade — cash intact")),
              scene("i7", "LESSON", 7000, "A rumor is not information. And if the tip were true but still secret, acting "
                  + "on it could be insider trading.",
                  visual("type", "lesson", "points", List.of("Rumor ≠ information.",
                      "Buying the buzz can fill at a worse price than the last print.",
                      "True but secret tips can be illegal to trade on."))),
              /* Mission 2 — stop */
              scene("i8", "SETUP", 6000, "Karim resets the account to " + fmt(INES_START) + " DT. Inès buys "
                  + STOP_SHARES + " NovaTech at " + fmt(STOP_ENTRY) + " DT (" + fmt(STOP_COST) + " DT). She wants to "
                  + "risk at most " + fmt(STOP_MAX_LOSS) + " DT.",
                  visual("type", "intro", "character", "INES", "amount", STOP_COST)),
              scene("i9", "DECISION", 7000, "A: place a stop-loss at " + fmt(STOP_LEVEL) + " DT. B: hold with no stop. "
                  + ASK,
                  visual("type", "headline", "text", "Where do you exit before you enter?", "sentiment", "NEUTRAL")),
              scene("i10", "PATH_A", 6000, "If you chose A: the stop triggers and fills at " + locale(STOP_FILL)
                  + " DT — a loss of " + fmt(Math.abs(STOP_LOSS_A)) + " DT, a little past her plan.",
                  visual("type", "outcome", "from", STOP_COST, "to", round(STOP_COST + STOP_LOSS_A), "label",
                      "Stop filled at " + locale(STOP_FILL))),
              scene("i11", "REWIND", 3000, "Let's rewind.", visual("type", "rewind")),
              scene("i12", "PATH_B", 7000, "If you chose B: she holds while NovaTech slides to " + fmt(STOP_HOLD_PRICE)
                  + " DT. The position is down " + fmt(Math.abs(STOP_LOSS_B)) + " DT.",
                  visual("type", "chart", "series", List.of(46, 44.5, 42, 40, 38.5, STOP_HOLD_PRICE), "tone", "down",
                      "label", "NovaTech without a stop (DT)")),
              scene("i13", "LESSON", 6000, "Set your exit before you enter. A planned stop turns a surprise into a "
                  + "known cost.",
                  visual("type", "lesson", "points", List.of("Decide the maximum loss before the trade.",
                      "Stops can slip past the trigger price.", "No stop means the market picks your exit."))),
              /* Mission 3 — leverage */
              scene("i14", "SETUP", 6000, "Next ticker: Aeris at " + fmt(AERIS_PRICE) + " DT. Inès wants to risk "
                  + fmt(LEVERAGE_RISK) + " DT on the idea.",
                  visual("type", "intro", "character", "INES", "amount", LEVERAGE_RISK)),
              scene("i15", "DECISION", 7000, "A: use 5× leverage (" + LEVERAGE_SHARES_A + " shares). B: no leverage ("
                  + LEVERAGE_SHARES_B + " shares). " + ASK,
                  visual("type", "allocation", "slices",
                      List.of(slice("Cash", 50), slice("Aeris x5", 50)))),
              scene("i16", "PATH_A", 7000, "If you chose A: Aeris drops 10 %. The leveraged book loses "
                  + fmt(LEVERAGE_LOSS_A) + " DT and the broker closes the margin.",
                  visual("type", "outcome", "from", LEVERAGE_RISK, "to",
                      round(LEVERAGE_RISK - LEVERAGE_LOSS_A), "label", "5× leverage after −10 %")),
              scene("i17", "REWIND", 3000, "Let's rewind.", visual("type", "rewind")),
              scene("i18", "PATH_B", 6000, "If you chose B: the same −10 % costs only " + fmt(LEVERAGE_LOSS_B)
                  + " DT — painful, but survivable.",
                  visual("type", "outcome", "from", LEVERAGE_RISK, "to",
                      round(LEVERAGE_RISK - LEVERAGE_LOSS_B), "label", "No leverage after −10 %")),
              scene("i19", "LESSON", 8000, "Three rules for week one: verify before you buy, plan the exit, and size "
                  + "without borrowed firepower. A phantom scorecard of the risky path lands near "
                  + fmt(PHANTOM_RISKY) + " DT; the prudent path near " + fmt(PHANTOM_PRUDENT) + " DT.",
                  visual("type", "lesson", "points", List.of("Verify before you buy.",
                      "Plan the exit before the entry.",
                      "Leverage turns a small move into a large loss."))))),
      new StoryDefinition("ines-harissa-challenge", 1, "Harissa Challenge", "INES",
          "Inès duels Malek in the FELFLA challenge. Buzz, a forced seller, and results day — who really wins?",
          "TRADING_EXECUTION", "STRATEGIST", "diversification-challenge", List.of(
              /* Mission 1 — PER/buzz */
              scene("h1", "SETUP", 6000, "Welcome to the FELFLA challenge. Inès vs Malek, each with "
                  + fmt(HARISSA_START) + " DT. FELFLA closed at " + locale(FELFLA_CLOSE) + ", opens at "
                  + locale(FELFLA_OPEN) + ", then hits the " + locale(FELFLA_BLOCKED) + " block (+6 %).",
                  visual("type", "intro", "character", "INES", "amount", HARISSA_START)),
              scene("h2", "SETUP", 6000, "Views explode. Capacity looks full. The PER keeps climbing with the buzz.",
                  visual("type", "chart", "series",
                      List.of(FELFLA_CLOSE, 8.1, FELFLA_OPEN, 8.4, FELFLA_BLOCKED, 8.5), "tone", "up",
                      "label", "FELFLA price (DT)")),
              scene("h3", "DECISION", 7000, "A: buy " + FELFLA_SHARES + " at market (GTC). B: wait — capacity is full "
                  + "and the PER is rising. " + ASK,
                  visual("type", "headline", "text", "FELFLA blocked at +6 % — chase or wait?",
                      "sentiment", "POSITIVE")),
              scene("h4", "PATH_A", 8000, "If you chose A: filled Wednesday at " + locale(FELFLA_FILL)
                  + ". Malek was the seller. The close is " + locale(FELFLA_CLOSE_DAY) + ". Inès: "
                  + fmt(INES_BUZZ_PNL) + " DT. Malek: +" + fmt(MALEK_BUZZ_PNL) + " DT.",
                  visual("type", "outcome", "from", round(FELFLA_SHARES * FELFLA_FILL),
                      "to", round(FELFLA_SHARES * FELFLA_CLOSE_DAY), "label", "Inès long vs Malek the seller")),
              scene("h5", "REWIND", 3000, "Let's rewind.", visual("type", "rewind")),
              scene("h6", "PATH_B", 6000, "If you chose B: Inès stays flat (0). Malek still books +"
                  + fmt(MALEK_BUZZ_PNL) + " DT selling into the chase.",
                  visual("type", "outcome", "from", 0, "to", 0, "label", "Inès waits — no fill")),
              scene("h7", "LESSON", 7000, "Views are not sales. Always ask: who sold to you — and why?",
                  visual("type", "lesson", "points", List.of("Buzz can fill you at the top.",
                      "Someone is on the other side of every trade.",
                      "A rising PER is not a reason by itself."))),
              /* Mission 2 — forced seller / pause */
              scene("h8", "SETUP", 7000, "A fund dumps 10,000 shares. Trading pauses for 10 minutes. The book shows "
                  + "thin depth under the last print.",
                  visual("type", "headline", "text", "Trading pause — forced seller on the book",
                      "sentiment", "NEGATIVE")),
              scene("h9", "DECISION", 7000, "A: leave a limit at " + locale(LIMIT_A) + ". B: join Malek with a limit at "
                  + locale(LIMIT_B) + ". " + ASK,
                  visual("type", "chart", "series", List.of(8.48, 8.3, 8.2, 8.15, 8.05, 8.0), "tone", "down",
                      "label", "FELFLA into the pause (DT)")),
              scene("h10", "PATH_A", 7000, "If you chose A: resume prints near " + locale(RESUME_FILL)
                  + ". Later she sells at " + locale(FORCE_SELL) + " — about +" + fmt(FORCE_PNL_A) + " DT.",
                  visual("type", "outcome", "from", RESUME_FILL, "to", FORCE_SELL, "label",
                      "Limit filled, then sold higher")),
              scene("h11", "REWIND", 3000, "Let's rewind.", visual("type", "rewind")),
              scene("h12", "PATH_B", 6000, "If you chose B: the " + locale(LIMIT_B) + " limit never fills. Score: 0 / 0.",
                  visual("type", "outcome", "from", 0, "to", 0, "label", "Limit too low — never filled")),
              scene("h13", "LESSON", 6000, "Place a limit where you actually accept a fill — not where you wish the "
                  + "market would go.",
                  visual("type", "lesson", "points", List.of("A pause hides real supply.",
                      "Limits only work if they can trade.",
                      "Accept the fill price before you send the order."))),
              /* Mission 3 — consensus */
              scene("h14", "SETUP", 7000, "Eve of results. FELFLA already trades at " + locale(CONSENSUS_PRICE)
                  + " — pricing roughly +50 % consensus growth.",
                  visual("type", "intro", "character", "INES", "amount", CONSENSUS_PRICE)),
              scene("h15", "DECISION", 7000, "A: buy now at " + locale(CONSENSUS_PRICE) + ". B: wait for the numbers. "
                  + ASK,
                  visual("type", "headline", "text", "Results tomorrow — already in the price?",
                      "sentiment", "NEUTRAL")),
              scene("h16", "PATH_A", 7000, "If you chose A: they publish +35 %, not +50 %. The stock opens at "
                  + locale(RESULTS_OPEN) + ", then recovers to " + locale(CONSENSUS_PRICE) + ". With fees Inès is "
                  + "about " + fmt(Math.abs(CONSENSUS_LOSS_A)) + " DT down.",
                  visual("type", "outcome", "from", CONSENSUS_PRICE, "to", RESULTS_OPEN, "label",
                      "Buy the rumor — sell the news")),
              scene("h17", "REWIND", 3000, "Let's rewind.", visual("type", "rewind")),
              scene("h18", "PATH_B", 8000, "If you chose B: she buys the dip at " + locale(WAIT_BUY) + " and sells at "
                  + locale(WAIT_SELL) + " — about +" + fmt(CONSENSUS_PNL_B) + " DT. Malek, who bought early, is "
                  + fmt(CONSENSUS_LOSS_A) + " DT.",
                  visual("type", "outcome", "from", WAIT_BUY, "to", WAIT_SELL, "label", "Wait, then buy the dip")),
              scene("h19", "LESSON", 8000, "Buy the rumor, sell the news — when the good news is already priced. Three "
                  + "rules: don't chase blocked prints, place limits you accept, wait when consensus is in the price. "
                  + "Malek totals +" + fmt(MALEK_TOTAL) + " DT; only the B–A–B path beats him.",
                  visual("type", "lesson", "points", List.of("Don't chase a blocked print.",
                      "Place limits where a fill is acceptable.",
                      "When consensus is priced in, waiting can win."))))),
      new StoryDefinition("ines-piazza-affari", 1, "Piazza Affari", "INES",
          "Inès spends a week in Milan against Lorenzo. Real days of the Italian market: the spread, relief, a night "
              + "tax and a stop that fills too low.",
          "RISK_MANAGEMENT", "COMMANDER", "survive-the-market-crash", List.of(
              /* Reel 1 — mission 1: buying fear (29 May 2018) */
              scene("p1", "SETUP", 14000, "Inès spends a week on Giulia's desk in Milan. Lorenzo, her rival, is already "
                  + "there. The simulator replays real days: five missions, " + fmt(PIAZZA_STAKE) + " € each.",
                  visual("type", "intro", "character", "INES", "amount", PIAZZA_STAKE)),
              scene("p2", "SETUP", 22000, "29 May 2018: no government, talk of leaving the euro. The spread over Germany "
                  + "jumps from " + fmt(SPREAD_APRIL) + " to " + fmt(SPREAD_MAY29) + ". One point of yield costs about "
                  + locale(BTP_DURATION) + " % of a 10-year BTP's price.",
                  visual("type", "chart", "series", List.of(SPREAD_APRIL, SPREAD_MAY29), "tone", "down",
                      "label", "Italy–Germany 10-year spread (bp)")),
              scene("p3", "DECISION", 26000, "A: buy " + fmt(PIAZZA_STAKE) + " € of 10-year BTP at " + locale(BTP_YIELD_MAY29)
                  + " % — the fear is in the price. B: wait for a government — the spread can widen further. "
                  + "Lorenzo buys. " + ASK,
                  visual("type", "headline", "text", "Spread at 300 — buy the fear or wait?", "sentiment", "NEGATIVE")),
              /* Reel 2 — mission 1 results, mission 2: buying relief (1 June 2018) */
              scene("p4", "PATH_A", 22000, "If you chose A: on 1 June the government is sworn in and the yield falls to "
                  + locale(BTP_YIELD_JUNE1) + " %. Price +" + locale(FEAR_PRICE_PCT) + " %, three days of interest, "
                  + "fees deducted: Inès +" + fmt(Math.round(FEAR_PNL)) + " €, like Lorenzo.",
                  visual("type", "outcome", "from", PIAZZA_STAKE, "to", round(PIAZZA_STAKE + FEAR_PNL),
                      "label", "Bought the fear")),
              scene("p5", "REWIND", 3000, "Let's rewind.", visual("type", "rewind")),
              scene("p6", "PATH_B", 12000, "If you chose B: the government is formed, but the rebound is gone. Inès 0, "
                  + "Lorenzo +" + fmt(Math.round(FEAR_PNL)) + " €.",
                  visual("type", "outcome", "from", 0, "to", 0, "label", "Waited for a government")),
              scene("p7", "LESSON", 14000, "You were paid to be afraid in other people's place — on one condition: that "
                  + "the country repays. Greece wiped out more than half of its private debt in 2012.",
                  visual("type", "lesson", "points", List.of("A high yield pays for fear.",
                      "That pay assumes the state repays.", "Greece 2012: more than half of private debt erased."))),
              scene("p8", "SETUP", 12000, "Mission 2 — 1 June 2018: yield " + locale(BTP_YIELD_JUNE1) + " %, spread "
                  + fmt(SPREAD_JUNE1) + ". Everyone is relieved. In autumn comes the budget.",
                  visual("type", "chart", "series", List.of(SPREAD_MAY29, SPREAD_JUNE1), "tone", "up",
                      "label", "Spread (bp)")),
              scene("p9", "DECISION", 13000, "A: buy " + fmt(PIAZZA_STAKE) + " € of 10-year BTP — the worst is over. "
                  + "B: wait for the autumn budget — relief may not last. " + ASK,
                  visual("type", "headline", "text", "Italy is saved — buy now?", "sentiment", "POSITIVE")),
              /* Reel 3 — mission 2 results, mission 3: a stop overnight (7 August 2023) */
              scene("p10", "PATH_A", 26000, "If you chose A: on 23 October 2018 the European Commission rejects Italy's "
                  + "budget, a first. Yield " + locale(BTP_YIELD_OCT23) + " %, spread " + fmt(SPREAD_OCT23) + ". Price "
                  + locale(RELIEF_PRICE_PCT) + " %, interest and fees included: Inès " + fmt(Math.round(RELIEF_PNL))
                  + " €.",
                  visual("type", "outcome", "from", PIAZZA_STAKE, "to", round(PIAZZA_STAKE + RELIEF_PNL),
                      "label", "Bought the relief")),
              scene("p11", "REWIND", 3000, "Let's rewind.", visual("type", "rewind")),
              scene("p12", "PATH_B", 9000, "If you chose B: Inès waits for the budget. Inès 0, Lorenzo 0.",
                  visual("type", "outcome", "from", 0, "to", 0, "label", "Waited for the budget")),
              scene("p13", "LESSON", 12000, "Buy fear, yes. Buying relief means paying the price of those already "
                  + "reassured. When the yield rises, the price falls: the spread measures fear.",
                  visual("type", "lesson", "points", List.of("Buy fear, not relief.",
                      "When the yield rises, the price falls.", "The spread measures fear."))),
              scene("p14", "SETUP", 20000, "Mission 3 — Monday 7 August 2023, 8 pm. Inès holds " + fmt(PIAZZA_STAKE)
                  + " € of Intesa Sanpaolo with a stop at −" + fmt(INTESA_STOP_PCT) + " %. The government taxes banks' "
                  + "windfall profits at 40 %, and the exchange is closed until 9 am.",
                  visual("type", "headline", "text", "40 % tax on bank windfall profits", "sentiment", "NEGATIVE")),
              scene("p15", "DECISION", 12500, "A: keep the stop at −" + fmt(INTESA_STOP_PCT) + " % — it will limit the "
                  + "damage. B: cancel the stop and keep the shares — decide when you know more. " + ASK,
                  visual("type", "headline", "text", "Exchange closed — keep the stop overnight?",
                      "sentiment", "NEUTRAL")),
              /* Reel 4 — mission 3 results, mission 4: a panic you can measure (8 August 2023) */
              scene("p16", "SETUP", 10000, "Tuesday, 9:00: Intesa opens at −" + locale(INTESA_OPEN_PCT) + " %. Milan has no "
                  + "daily limit: a two-minute volatility auction, then trading resumes.",
                  visual("type", "chart", "series", List.of(100.0, round(100 - INTESA_OPEN_PCT)), "tone", "down",
                      "label", "Intesa Sanpaolo (base 100)")),
              scene("p17", "PATH_A", 12000, "If you chose A: the stop becomes a market order and fills at the first "
                  + "price — not at −" + fmt(INTESA_STOP_PCT) + " %, at −" + locale(INTESA_OPEN_PCT) + " %. Inès "
                  + fmt(Math.round(NIGHT_STOP_PNL)) + " €, like Lorenzo.",
                  visual("type", "outcome", "from", PIAZZA_STAKE, "to", round(PIAZZA_STAKE + NIGHT_STOP_PNL),
                      "label", "The stop fills at the open")),
              scene("p18", "REWIND", 3000, "Let's rewind.", visual("type", "rewind")),
              scene("p19", "PATH_B", 10000, "If you chose B: Tuesday's close is −" + locale(INTESA_CLOSE_PCT) + " %. Inès "
                  + "still holds — result to follow. Lorenzo " + fmt(Math.round(NIGHT_STOP_PNL)) + " €.",
                  visual("type", "outcome", "from", 100, "to", round(100 - INTESA_CLOSE_PCT),
                      "label", "Still holding at the close")),
              scene("p20", "SETUP", 22000, "Mission 4 — Tuesday, 5:29 pm. Banks lost " + fmt(BANKS_LOST_BN) + " billion "
                  + "in market value today; the tax was estimated at " + locale(TAX_ESTIMATE_BN) + " billion. The market "
                  + "erased almost twice the tax.",
                  visual("type", "headline", "text", "9 billion lost against a 4.9 billion tax", "sentiment",
                      "NEGATIVE")),
              scene("p21", "DECISION", 18750, "A: buy " + fmt(PIAZZA_STAKE) + " € of Intesa now — the market erased "
                  + "almost twice the tax. B: wait for the official text — a government can still harden its tax. "
                  + ASK,
                  visual("type", "headline", "text", "Last minute before the close — buy the panic?",
                      "sentiment", "NEUTRAL")))));

  /**
   * The computed amounts each caption quotes, in the order of its {@code {n}} placeholders in the French overlay
   * (learning_fr.properties). The English captions above embed the same constants, so both languages always show
   * the same arithmetic. Scenes without a computed amount have no entry.
   */
  private static final Map<String, List<Double>> CAPTION_VALUES = Map.ofEntries(
      Map.entry("ines-premiere-semaine.i1", List.of(INES_START, NOVATECH_OPEN)),
      Map.entry("ines-premiere-semaine.i2", List.of(NOVATECH_OPEN, NOVATECH_RUMOR)),
      Map.entry("ines-premiere-semaine.i4", List.of(RUMOR_FILL, RUMOR_LOSS)),
      Map.entry("ines-premiere-semaine.i6", List.of(INES_START)),
      Map.entry("ines-premiere-semaine.i8", List.of(INES_START, (double) STOP_SHARES, STOP_ENTRY, STOP_COST, STOP_MAX_LOSS)),
      Map.entry("ines-premiere-semaine.i9", List.of(STOP_LEVEL)),
      Map.entry("ines-premiere-semaine.i10", List.of(STOP_FILL, Math.abs(STOP_LOSS_A))),
      Map.entry("ines-premiere-semaine.i12", List.of(STOP_HOLD_PRICE, Math.abs(STOP_LOSS_B))),
      Map.entry("ines-premiere-semaine.i14", List.of(AERIS_PRICE, LEVERAGE_RISK)),
      Map.entry("ines-premiere-semaine.i15", List.of((double) LEVERAGE_SHARES_A, (double) LEVERAGE_SHARES_B)),
      Map.entry("ines-premiere-semaine.i16", List.of(LEVERAGE_LOSS_A)),
      Map.entry("ines-premiere-semaine.i18", List.of(LEVERAGE_LOSS_B)),
      Map.entry("ines-premiere-semaine.i19", List.of(PHANTOM_RISKY, PHANTOM_PRUDENT)),
      Map.entry("ines-harissa-challenge.h1", List.of(HARISSA_START, FELFLA_CLOSE, FELFLA_OPEN, FELFLA_BLOCKED)),
      Map.entry("ines-harissa-challenge.h3", List.of((double) FELFLA_SHARES)),
      Map.entry("ines-harissa-challenge.h4", List.of(FELFLA_FILL, FELFLA_CLOSE_DAY, INES_BUZZ_PNL, MALEK_BUZZ_PNL)),
      Map.entry("ines-harissa-challenge.h6", List.of(MALEK_BUZZ_PNL)),
      Map.entry("ines-harissa-challenge.h9", List.of(LIMIT_A, LIMIT_B)),
      Map.entry("ines-harissa-challenge.h10", List.of(RESUME_FILL, FORCE_SELL, FORCE_PNL_A)),
      Map.entry("ines-harissa-challenge.h12", List.of(LIMIT_B)),
      Map.entry("ines-harissa-challenge.h14", List.of(CONSENSUS_PRICE)),
      Map.entry("ines-harissa-challenge.h15", List.of(CONSENSUS_PRICE)),
      Map.entry("ines-harissa-challenge.h16", List.of(RESULTS_OPEN, CONSENSUS_PRICE, Math.abs(CONSENSUS_LOSS_A))),
      Map.entry("ines-harissa-challenge.h18", List.of(WAIT_BUY, WAIT_SELL, CONSENSUS_PNL_B, CONSENSUS_LOSS_A)),
      Map.entry("ines-harissa-challenge.h19", List.of(MALEK_TOTAL)),
      Map.entry("ines-piazza-affari.p1", List.of(PIAZZA_STAKE)),
      Map.entry("ines-piazza-affari.p2", List.of(SPREAD_APRIL, SPREAD_MAY29, BTP_DURATION)),
      Map.entry("ines-piazza-affari.p3", List.of(PIAZZA_STAKE, BTP_YIELD_MAY29)),
      Map.entry("ines-piazza-affari.p4", List.of(BTP_YIELD_JUNE1, FEAR_PRICE_PCT, (double) Math.round(FEAR_PNL))),
      Map.entry("ines-piazza-affari.p6", List.of((double) Math.round(FEAR_PNL))),
      Map.entry("ines-piazza-affari.p8", List.of(BTP_YIELD_JUNE1, SPREAD_JUNE1)),
      Map.entry("ines-piazza-affari.p9", List.of(PIAZZA_STAKE)),
      Map.entry("ines-piazza-affari.p10", List.of(BTP_YIELD_OCT23, SPREAD_OCT23, RELIEF_PRICE_PCT,
          (double) Math.round(RELIEF_PNL))),
      Map.entry("ines-piazza-affari.p14", List.of(PIAZZA_STAKE, INTESA_STOP_PCT)),
      Map.entry("ines-piazza-affari.p15", List.of(INTESA_STOP_PCT)),
      Map.entry("ines-piazza-affari.p16", List.of(INTESA_OPEN_PCT)),
      Map.entry("ines-piazza-affari.p17", List.of(INTESA_STOP_PCT, INTESA_OPEN_PCT, (double) Math.round(NIGHT_STOP_PNL))),
      Map.entry("ines-piazza-affari.p19", List.of(INTESA_CLOSE_PCT, (double) Math.round(NIGHT_STOP_PNL))),
      Map.entry("ines-piazza-affari.p20", List.of(BANKS_LOST_BN, TAX_ESTIMATE_BN)),
      Map.entry("ines-piazza-affari.p21", List.of(PIAZZA_STAKE)));

  /** Computed amounts quoted by a scene's caption, in placeholder order; empty when the caption quotes none. */
  public static List<Double> captionValues(String storySlug, String sceneId) {
    return CAPTION_VALUES.getOrDefault(storySlug + "." + sceneId, List.of());
  }

  public static StoryDefinition find(String slug) {
    for (StoryDefinition s : STORIES) {
      if (s.slug().equals(slug)) return s;
    }
    return null;
  }

  public static int storyDuration(StoryDefinition story) {
    int sum = 0;
    for (StoryScene scene : story.scenes()) sum += scene.durationMs();
    return sum;
  }
}
