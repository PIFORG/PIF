package com.pif.api.market;

/**
 * The rules of one stock market, read by the engine instead of being written into it. The engine (replay, latent
 * book, order execution) is the same for every market; a market is a profile plus its data. Prices are in the
 * smallest unit of the currency (millimes for the dinar).
 *
 * @param id market code (TN, FR, US)
 * @param name market shown to the user
 * @param currency quote currency
 * @param rulebook the text the figures come from
 * @param tick price step, in the smallest currency unit
 * @param staticContinuous static threshold of a share quoted continuously, around the reference price
 * @param staticFixing static threshold of a share quoted by fixing
 * @param staticOffList static threshold of the off-list market
 * @param dynamicContinuous dynamic threshold around the last price, in continuous trading
 * @param dynamicAuction dynamic threshold around the last price, at an auction
 * @param reservationMs how long a share stays reserved after crossing a dynamic threshold, before its reopening auction
 * @param dividendWithholding tax withheld on dividends paid to a resident individual, as a fraction of the gross
 * @param priceScale price units per currency unit: 1 000 (millimes of the dinar, thousandths of the euro), the
 *     platform's money unit, so a quote and a cash balance read alike. The MiFID II grid goes down to 0.0001 €, but
 *     only below 1 € in the most liquid bands; the CAC 40 shares never quote finer than 0.001 € ({@code tickAt}
 *     never returns less than one unit)
 * @param tickTable the price-dependent tick grid, or null when {@code tick} applies at every price
 * @param timetable the trading day, or null when the replay does not model it
 */
public record MarketProfile(String id, String name, String currency, String rulebook, long tick,
    double staticContinuous, double staticFixing, double staticOffList, double dynamicContinuous,
    double dynamicAuction, long reservationMs, double dividendWithholding, int priceScale, TickTable tickTable,
    Timetable timetable) {

  /** A market whose tick is the same at every price, quoted in thousandths of its currency. */
  public MarketProfile(String id, String name, String currency, String rulebook, long tick, double staticContinuous,
      double staticFixing, double staticOffList, double dynamicContinuous, double dynamicAuction, long reservationMs,
      double dividendWithholding) {
    this(id, name, currency, rulebook, tick, staticContinuous, staticFixing, staticOffList, dynamicContinuous,
        dynamicAuction, reservationMs, dividendWithholding, 1_000, null, null);
  }

  /**
   * The trading day of a share quoted continuously (local time of the market): pre-opening, opening auction, end of
   * continuous trading, closing auction, end of trading at last.
   */
  public record Timetable(String preOpening, String openingAuction, String continuousEnd, String closingAuction,
      String tradingAtLastEnd) {}

  /**
   * The tick, in the smallest price units, of an order at {@code priceUnits} on a share of liquidity band
   * {@code band} (1 to 6; ignored by a fixed-tick market).
   */
  public long tickAt(long priceUnits, int band) {
    if (tickTable == null) return tick;
    double price = (double) priceUnits / priceScale;
    return Math.max(1, Math.round(tickTable.tick(price, band) * priceScale));
  }

  /**
   * Bourse de Tunis. Règlement de parquet applicable from 2 October 2023: tick 0.010 DT; static thresholds ±6 %
   * (continuous), ±4.5 % (fixing), ±3 % (off-list); dynamic thresholds ±2 % (continuous) and ±4 % (auctions);
   * reservation of 10 minutes then a reopening auction. Withholding on dividends: 10 %, final for a resident
   * individual (loi de finances 2018, art. 46; code de l'IRPP et de l'IS, art. 52). Sources and examples:
   * docs/CALIBRATION.md, « Règles de cotation BVMT » and « Dividendes ».
   */
  public static final MarketProfile TUNISIA = new MarketProfile("TN", "Tunisie", "TND",
      "Règlement de parquet de la BVMT, applicable au 02/10/2023", 10, 0.06, 0.045, 0.03, 0.02, 0.04,
      10 * 60_000L, 0.10);

  /**
   * Euronext Paris, shares of the CAC 40 (trading groups F1 and F2), from Euronext's own documents:
   * <ul>
   *   <li>Collars (Appendix 4-01 of the Trading Manual, « Cash Trading hours », effective 14/12/2026, columns Col U,
   *   Col C, Static Col): ± 6 % in the auctions (uncrossing), ± 3 % dynamic in continuous trading around the last
   *   price, ± 8 % static around the opening price of the day or else the previous reference price. Same figures on
   *   euronext.com, « Trading safeguards on our markets » (constituents of the flagship indices: ± 3 % / ± 8 %).</li>
   *   <li>A breached collar reserves the share for 3 minutes at least (« Minimum trading reservation: 3 minutes »;
   *   Appendix 4-01: 180 s), 10 minutes for a static collar breached again in the same direction (index
   *   constituents).</li>
   *   <li>Tick: the MiFID II grid ({@link TickTable#MIFID_II}), by price and by the share's liquidity band.</li>
   *   <li>Trading day (Appendix 4-01, CET): pre-opening 07:30, opening auction 09:00 (random within 30 s), continuous
   *   trading to 17:30, closing auction 17:35 (random within 30 s), trading at last to 17:40.</li>
   *   <li>Dividends paid to a resident individual: 31.4 % withheld at payment, the 12.8 % levy (code général des
   *   impôts, art. 117 quater) plus 18.6 % social contributions since 1 January 2026 (CSG raised from 9.2 % to
   *   10.6 % by the loi de financement de la sécurité sociale pour 2026, art. 12; impots.gouv.fr, « Nouveautés IR
   *   2026 »); 30 % before. The simulator applies today's rule to every replayed year, as it applies the BVMT's
   *   2023 rulebook. A PEA account is taxed otherwise (to be modelled with the accounts).</li>
   * </ul>
   * Off-list shares do not exist on this market: its fixing collar stands for the static one there.
   */
  public static final MarketProfile FRANCE_CAC40 = new MarketProfile("FR", "France, indice et ses valeurs", "EUR",
      "Euronext, Trading Manual, appendix 4-01 (effective 14/12/2026) ; Euronext, Trading safeguards ; "
          + "règlement délégué (UE) 2017/588 (grille de pas MiFID II)",
      1, 0.08, 0.06, 0.06, 0.03, 0.06, 3 * 60_000L, 0.314, 1_000, TickTable.MIFID_II,
      new Timetable("07:30", "09:00", "17:30", "17:35", "17:40"));

  /**
   * Euronext Paris, other shares quoted continuously (trading groups 11, 16, 17: « Equities SRD », « Equities »):
   * collars ± 10 % in the auctions, ± 5 % dynamic, ± 10 % static (Appendix 4-01; euronext.com: « Other Equities »
   * ± 5 % / ± 10 %); same reservation, tick grid, trading day and withholding as {@link #FRANCE_CAC40}.
   */
  public static final MarketProfile FRANCE = new MarketProfile("FR", "France, autres actions", "EUR",
      FRANCE_CAC40.rulebook(), 1, 0.10, 0.10, 0.10, 0.05, 0.10, 3 * 60_000L, 0.314, 1_000, TickTable.MIFID_II,
      FRANCE_CAC40.timetable());

  /**
   * The American markets (NYSE, Nasdaq), shares of the S&P 500 and the funds that follow it (LULD Plan « Tier 1 »):
   * <ul>
   *   <li>Tick: 0.01 $ from 1 $ (Regulation NMS, Rule 612; the half-penny of the 2024 amendment is deferred to November
   *   2027 by the SEC order of 11/06/2026). No replayed share ever traded under 3 $.</li>
   *   <li>Limit Up-Limit Down bands (luldplan.com): ± 5 % above 3 $ around the reference price, the mean price of the
   *   previous five minutes; doubled in the last 25 minutes. A band reached and not left within 15 seconds makes a
   *   trading pause of 5 minutes, then a reopening auction: the reservation.</li>
   *   <li>No other collar: the static and dynamic limits are the LULD band; the auctions keep it too.</li>
   *   <li>Dividends paid to a non-resident: 30 % withheld at source unless a tax treaty lowers it (Internal Revenue
   *   Code, § 1441).</li>
   * </ul>
   * Prices in thousandths of a dollar, the platform's money unit: one tick is 10 of them.
   */
  public static final MarketProfile UNITED_STATES = new MarketProfile("US", "États-Unis", "USD",
      "Plan LULD ; Regulation NMS, Rule 612 ; règles des coupe-circuits de marché (NYSE Rule 7.12)", 10, 0.05, 0.05,
      0.05, 0.05, 0.05, 5 * 60_000L, 0.30, 1_000, null, null);
}
