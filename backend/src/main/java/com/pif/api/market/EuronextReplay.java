package com.pif.api.market;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Euronext Paris: the real sessions of the CAC 40 and of its 40 shares (Euronext « Historical data », source
 * EURONEXT_EOD) replayed in a loop on the game clock, one session per game day, with Euronext's rules
 * ({@link MarketProfile#FRANCE_CAC40}). Same principles as the BVMT replay ({@link BvmtReplay}); what differs is the
 * market's rules.
 *
 * <p><b>Calendar.</b> The index's sessions (24/12/2024 → 22/12/2026 in base: Euronext's free export covers two years).
 * Game day n replays session t = n mod T of loop n div T; loop L shows x_t + L·D, D the share's log-return over the
 * period, so the next loop starts where the previous one ended.
 *
 * <p><b>Prices.</b> Stored in base in 0.0001 € (Euronext's precision), replayed in thousandths of a euro, the
 * platform's money unit (the profile's price scale): every CAC 40 tick is a whole number of them. Corporate actions recorded with the share (a free share
 * attribution, an exceptional dividend: the factor read in Euronext's adjusted / unadjusted prices) scale the
 * sessions before them; ordinary dividends are not in base yet: an ex-dividend session shows its real fall.
 *
 * <p><b>Within a session</b> (Appendix 4-01 of Euronext's Trading Manual): period 0 is the opening auction, at the
 * real opening price; the continuous session follows a Brownian bridge from the open to the close, of the session's
 * Parkinson volatility; the last period is the closing auction, at the real close.
 *
 * <p><b>Collars and reservations.</b> Static collar around the static reference price (the day's opening price), dynamic
 * collar around the last price (± 8 % and ± 3 % for the CAC 40). When the replayed path crosses one, as the real price
 * did on a day such as Stellantis −29 %, the share is reserved and reopens by an auction, and the static reference
 * becomes the reopening price. Euronext's reservation lasts 3 minutes, less than a 5-minute quote period: the period
 * where a collar is crossed is that reopening auction (conception). A portfolio's own orders and the rooms' shocks move
 * the price by their footprint, and an order crossing a collar reserves the share for the profile's 3 minutes.
 *
 * <p><b>Spread and depth.</b> The quoted spread is one tick of the MiFID II grid at the share's liquidity band (the
 * smallest possible spread; the CAC 40 shares quote at it most of the time, and the daily spread estimators are
 * biased upwards on such liquid shares: Jahan-Parvar and Zikes, FEDS 2017-045; FHT is undefined without zero-return
 * days). Behind the touch, the latent book of the square-root law, κ = Y·σ/√V over the 21 previous sessions, as on the
 * BVMT.
 */
@Component
public class EuronextReplay extends EodReplay {

  public static final String SOURCE = "EURONEXT_EOD";
  public static final String INDEX = "FR0003500008";
  /** Base units (0.0001 €) per replayed unit (0.001 €). */
  static final double STORED_PER_UNIT = 10;

  public static final Provenance PROVENANCE = new Provenance("pif-euronext-replay-v1", "REPLAY", "EUR",
      "Séances françaises réelles (l'indice CAC 40 et ses 40 valeurs, 24/12/2024 au 22/12/2026) rejouées en boucle, une "
          + "séance par jour de jeu : fixings d'ouverture et de clôture aux vrais cours, seuils ± 3 % / ± 8 %, "
          + "réservation puis reprise par fixing, pas de cotation MiFID II.");

  @Autowired
  public EuronextReplay(MarketDataWarehouseRepository warehouse) {
    super(warehouse);
  }

  /** A fixed universe (tests): bars and instruments as the warehouse returns them. */
  public static EuronextReplay of(List<MarketDataWarehouseRepository.EodBar> bars,
      List<MarketDataWarehouseRepository.EodInstrument> instruments) {
    EuronextReplay r = new EuronextReplay(null);
    r.fix(bars, instruments);
    return r;
  }

  @Override
  protected String source() {
    return SOURCE;
  }

  @Override
  protected String calendarSymbol() {
    return INDEX;
  }

  @Override
  protected double storedPerUnit() {
    return STORED_PER_UNIT;
  }

  @Override
  protected String seedPrefix() {
    return "pif-euronext-replay-v1";
  }

  @Override
  protected MarketProfile profileOf(JsonNode meta, boolean index) {
    return "CAC40".equals(meta.path("group").asText()) || index ? MarketProfile.FRANCE_CAC40 : MarketProfile.FRANCE;
  }

  @Override
  protected int bandOf(JsonNode meta) {
    return meta.path("mifidBand").asInt(6);
  }

  @Override
  public Provenance provenance() {
    return PROVENANCE;
  }

  @Override
  public MarketProfile profile(String symbol) {
    MarketProfile p = super.profile(symbol);
    return p == null ? MarketProfile.FRANCE : p;
  }
}
