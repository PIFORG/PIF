package com.pif.api.market;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Published annual accounts of the BVMT-listed companies (resource {@code market/bvmt-fundamentals.csv}, sources in
 * its header), by ISIN.
 *
 * <p><b>No look-ahead.</b> A fiscal year Y is shown only from {@link #publishedFrom(int) 1 July Y+1}: the ordinary
 * general meeting meets within six months of the year end (Code des sociétés commerciales, art. 275) and the annual
 * statements are published before it. A room replaying the session of 23/05/2023 therefore sees the 2021 accounts,
 * not the 2022 ones its investors did not have yet.
 */
public final class BvmtFundamentals {

  /** One fiscal year, in dinars. Missing figures are null (not published, or not cross-checked). */
  public record Year(int fiscalYear, Double revenue, Double netIncome, Double dividendPerShare, Double equity,
      Double operatingIncome, Double reportedEps) {

    /**
     * Shares of the fiscal year divided by the shares today (net income / reported EPS ÷ shares today): the factor
     * that puts a per-share figure of that year on today's share basis, which is the basis of the replayed prices
     * (scaled by the corporate actions that followed). Null when the reported EPS cannot give it.
     */
    public Double shareBasis(long sharesToday) {
      if (netIncome == null || reportedEps == null || reportedEps == 0 || netIncome == 0 || sharesToday <= 0) return null;
      double shares = netIncome / reportedEps;
      return shares > 0 ? shares / sharesToday : null;
    }
  }

  public record Company(String isin, long sharesOutstanding, List<Year> years) {}

  private static final String RESOURCE = "/market/bvmt-fundamentals.csv";
  private static volatile BvmtFundamentals loaded;

  private final Map<String, Company> byIsin;

  BvmtFundamentals(Map<String, Company> byIsin) {
    this.byIsin = byIsin;
  }

  public static BvmtFundamentals get() {
    BvmtFundamentals f = loaded;
    if (f == null) {
      try (InputStream in = BvmtFundamentals.class.getResourceAsStream(RESOURCE)) {
        if (in == null) throw new IllegalStateException("Missing resource " + RESOURCE);
        f = parse(in);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      loaded = f;
    }
    return f;
  }

  static BvmtFundamentals parse(InputStream in) throws IOException {
    Map<String, List<Year>> years = new HashMap<>();
    Map<String, Long> shares = new HashMap<>();
    try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      String line;
      boolean header = true;
      while ((line = r.readLine()) != null) {
        if (line.isBlank() || line.startsWith("#")) continue;
        if (header) {
          header = false;
          continue;
        }
        String[] c = line.split(",", -1);
        String isin = c[0];
        years.computeIfAbsent(isin, k -> new ArrayList<>()).add(new Year(Integer.parseInt(c[1]), num(c[2]), num(c[3]),
            num(c[4]), num(c[5]), num(c[6]), num(c[7])));
        Double s = num(c[8]);
        if (s != null) shares.put(isin, Math.round(s));
      }
    }
    Map<String, Company> byIsin = new HashMap<>();
    years.forEach((isin, list) -> {
      list.sort(Comparator.comparingInt(Year::fiscalYear));
      byIsin.put(isin, new Company(isin, shares.getOrDefault(isin, 0L), List.copyOf(list)));
    });
    return new BvmtFundamentals(byIsin);
  }

  private static Double num(String s) {
    return s == null || s.isBlank() ? null : Double.valueOf(s);
  }

  public Optional<Company> company(String isin) {
    return Optional.ofNullable(isin == null ? null : byIsin.get(isin));
  }

  /** First day fiscal year {@code fiscalYear} may be shown: 1 July of the next year. */
  public static LocalDate publishedFrom(int fiscalYear) {
    return LocalDate.of(fiscalYear + 1, 7, 1);
  }

  /** The years already published on {@code session}, oldest first. */
  public static List<Year> publishedBy(Company company, LocalDate session) {
    return company.years().stream().filter(y -> !session.isBefore(publishedFrom(y.fiscalYear()))).toList();
  }
}
