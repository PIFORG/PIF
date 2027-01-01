package com.pif.api.trading;

import com.pif.api.market.PriceFeed;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * What the desk shows of the instrument catalogue. Nothing is deleted from the database: series the simulator cannot
 * price coherently are kept for consultation only.
 *
 * <ul>
 *   <li>{@link Role#LISTED}: fictional instruments, BVMT shares replayed on the game clock, and real series of
 *       other markets (with their own {@code tradable} metadata).</li>
 *   <li>{@link Role#DUPLICATE}: a second catalogue row for a replayed share (named by its ISIN while a row named by
 *       its ticker exists). Trading goes through the ticker row, so one share has one price and one position.</li>
 *   <li>{@link Role#ARCHIVE}: a BVMT series that is not replayed: 2018-2019 codes, allotment rights, bonds, old
 *       listing groups. Its price would stay frozen on a past session while the market moves: consultation only.</li>
 * </ul>
 */
@Component
public class InstrumentCatalog {

  public enum Role { LISTED, DUPLICATE, ARCHIVE }

  private static final String BVMT_SOURCE = "CMF_BVMT_HIST";

  private final TradingRepository repo;
  private final PriceFeed feed;
  private volatile Map<String, String> preferredByProvider;

  public InstrumentCatalog(TradingRepository repo, PriceFeed feed) {
    this.repo = repo;
    this.feed = feed;
  }

  public Role role(InstrumentRow instrument) {
    if (instrument.fictional()) return Role.LISTED;
    String provider = instrument.providerSymbol();
    if (feed.replayed(provider)) {
      String preferred = preferred().get(provider);
      return preferred == null || preferred.equals(instrument.symbol()) ? Role.LISTED : Role.DUPLICATE;
    }
    return isBvmt(instrument) ? Role.ARCHIVE : Role.LISTED;
  }

  public boolean listed(InstrumentRow instrument) {
    return role(instrument) == Role.LISTED;
  }

  /** Listed and allowed by its metadata (indices and consultation series stay non-tradable). */
  public boolean tradable(InstrumentRow instrument) {
    return listed(instrument) && PortfoliosService.isTradable(instrument);
  }

  /** The symbol to trade a share under (the ticker row when a duplicate exists). */
  public String preferredSymbol(InstrumentRow instrument) {
    String preferred = preferred().get(instrument.providerSymbol());
    return preferred == null ? instrument.symbol() : preferred;
  }

  private static boolean isBvmt(InstrumentRow instrument) {
    return BVMT_SOURCE.equals(instrument.providerId());
  }

  /** For each replayed share, the row to keep: the one not named by its provider symbol (the ticker), if any. */
  private Map<String, String> preferred() {
    Map<String, String> map = preferredByProvider;
    if (map != null) return map;
    Map<String, String> built = new HashMap<>();
    for (InstrumentRow i : repo.instruments()) {
      if (i.fictional() || !feed.replayed(i.providerSymbol())) continue;
      String current = built.get(i.providerSymbol());
      boolean ticker = !i.symbol().equals(i.providerSymbol());
      if (current == null || (ticker && current.equals(i.providerSymbol()))) built.put(i.providerSymbol(), i.symbol());
    }
    preferredByProvider = built;
    return built;
  }
}
