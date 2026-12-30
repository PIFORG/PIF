package com.pif.api.bank;

import com.pif.api.market.MarketDataWarehouseRepository;
import com.pif.api.market.SimulatedMarketProvider;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The bank's exchange desk: converts money between a holder's cash accounts in dinars, euros and dollars. The bank
 * does the conversion (an exchange operation is the bank's, as an intermédiaire agréé); the courtier only asks.
 *
 * <p><b>Rate.</b> The average interbank rates the Banque Centrale de Tunisie publishes each day for the dollar and the
 * euro (series PL203130, 5 decimals; « à titre indicatif », circular 2016-01, art. 14). They are replayed like the
 * markets: game day n shows fixing n mod T of the T stored fixings (04/12/2017 → 22/12/2026), on its own calendar as
 * each market is on its own. Euro against dollar is the cross of the two dinar rates, as the BCT computes no other.
 *
 * <p><b>Bid and ask.</b> An average rate is neither: the bank buys a currency at the mid minus half a spread and sells
 * it at the mid plus half a spread. The spread is the widest a market maker may show on EUR/TND and USD/TND, 15 pips
 * (art. 17 of the same circular); the dinar has none against itself.
 *
 * <p><b>Commission.</b> 2 ‰ of the amount converted, taken from it before the conversion: the rate a Tunisian bank
 * publishes for « achat et vente de devises » on accounts (BTK general tariff in force from 16/06/2025).
 *
 * <p>Amounts are in thousandths of the currency. The amount credited is rounded down to the thousandth: the bank never
 * pays out a fraction it did not receive.
 */
@Component
public class ForeignExchange {

  public static final String SOURCE = "BCT";
  public static final List<String> CURRENCIES = List.of("TND", "EUR", "USD");
  /** One pip of a dinar rate quoted to four decimals. */
  public static final double PIP = 0.0001;
  /** Art. 17 of BCT circular 2016-01: a market maker's bid-ask on EUR/TND and USD/TND is at most 15 pips. */
  public static final double SPREAD = 15 * PIP;
  /** BTK general tariff (16/06/2025): achat et vente de devises, 2 ‰. */
  public static final double COMMISSION = 0.002;

  /** One day's average rates: dinars for one dollar, for one euro. */
  public record Fixing(LocalDate date, double usd, double eur) {
    double mid(String currency) {
      return switch (currency) {
        case "TND" -> 1;
        case "USD" -> usd;
        case "EUR" -> eur;
        default -> throw new IllegalArgumentException(currency);
      };
    }
  }

  /**
   * A conversion of {@code debited} thousandths of {@code from} into {@code to}. {@code mid}: the average rate (units of
   * {@code to} for one {@code from}); {@code rate}: the rate the bank applies (bid of {@code from} over ask of
   * {@code to}, in dinars).
   */
  public record Quote(String from, String to, LocalDate fixingDate, double mid, double rate, long debited,
      long commission, long credited, Fixing fixing) {

    /** What the spread costs, in thousandths of {@code to}: the amount at the mid minus the amount at the rate. */
    public long spreadCost() {
      return Math.max(0, (long) Math.floor((debited - commission) * mid + 1e-9) - credited);
    }

    /** « 1 USD = 3,13438 TND »: the rate applied, said per unit of the foreign currency (the euro against the dollar). */
    public String rateText() {
      boolean perTo = "TND".equals(from) || ("USD".equals(from) && "EUR".equals(to));
      double r = perTo ? 1 / rate : rate;
      return "1 " + (perTo ? to : from) + " = " + String.format(java.util.Locale.FRANCE, "%.5f", r) + " "
          + (perTo ? from : to);
    }
  }

  private final Supplier<List<Fixing>> loader;
  private volatile List<Fixing> fixings;

  @Autowired
  public ForeignExchange(MarketDataWarehouseRepository warehouse) {
    this(() -> warehouse.tablesPresent()
        ? fixings(warehouse.macroSeries(SOURCE, "USD_TND"), warehouse.macroSeries(SOURCE, "EUR_TND"))
        : List.of());
  }

  ForeignExchange(Supplier<List<Fixing>> loader) {
    this.loader = loader;
  }

  /** The days the BCT quoted both currencies, oldest first. */
  static List<Fixing> fixings(TreeMap<LocalDate, Double> usd, TreeMap<LocalDate, Double> eur) {
    List<Fixing> out = new ArrayList<>();
    for (Map.Entry<LocalDate, Double> u : usd.entrySet()) {
      Double e = eur.get(u.getKey());
      if (e != null && u.getValue() > 0 && e > 0) out.add(new Fixing(u.getKey(), u.getValue(), e));
    }
    return List.copyOf(out);
  }

  private List<Fixing> all() {
    List<Fixing> f = fixings;
    if (f == null) {
      synchronized (this) {
        if (fixings == null) fixings = loader.get();
        f = fixings;
      }
    }
    return f;
  }

  public boolean available() {
    return !all().isEmpty();
  }

  /** The fixing in force at {@code at}: game day n shows fixing n mod T. */
  public Fixing fixing(Instant at) {
    List<Fixing> f = all();
    if (f.isEmpty()) throw new IllegalStateException("Aucun cours de change BCT en base.");
    long bucket = Math.floorDiv(at.toEpochMilli() - SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli(),
        SimulatedMarketProvider.BUCKET_MS);
    long day = Math.floorDiv(bucket, SimulatedMarketProvider.BUCKETS_PER_DAY);
    return f.get((int) Math.floorMod(day, (long) f.size()));
  }

  /** The bank's bid for one unit of {@code currency}, in dinars (the dinar itself: 1). */
  static double bid(Fixing f, String currency) {
    return "TND".equals(currency) ? 1 : f.mid(currency) - SPREAD / 2;
  }

  /** The bank's ask for one unit of {@code currency}, in dinars. */
  static double ask(Fixing f, String currency) {
    return "TND".equals(currency) ? 1 : f.mid(currency) + SPREAD / 2;
  }

  /** The conversion of {@code debited} thousandths of {@code from} into {@code to}, at the fixing in force at {@code at}. */
  public Quote quote(String from, String to, long debited, Instant at) {
    return quote(from, to, debited, fixing(at));
  }

  static Quote quote(String from, String to, long debited, Fixing f) {
    if (!CURRENCIES.contains(from) || !CURRENCIES.contains(to) || from.equals(to)) {
      throw new IllegalArgumentException("Conversion " + from + " → " + to + " impossible.");
    }
    if (debited <= 0) throw new IllegalArgumentException("Montant à convertir non positif.");
    double mid = f.mid(from) / f.mid(to);
    double rate = bid(f, from) / ask(f, to);
    long commission = Math.round(debited * COMMISSION);
    // 1e-9: a product that is a whole thousandth in decimal is not floored one below by binary rounding
    long credited = (long) Math.floor((debited - commission) * rate + 1e-9);
    return new Quote(from, to, f.date(), mid, rate, debited, commission, credited, f);
  }
}
