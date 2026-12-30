package com.pif.api.market;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Sector of each replayed BVMT share, by ISIN: the exchange's own classification ({@code bvmt-sectors.csv}, sources in
 * the file). A share without a verifiable sector is absent from the map.
 */
public final class BvmtSectors {

  private static final String RESOURCE = "/market/bvmt-sectors.csv";
  /** What the import wrote when it had no sector: the name of the exchange. */
  private static final String UNKNOWN = "BVMT";

  private static final Map<String, String> BY_ISIN = load();

  private BvmtSectors() {}

  public static Map<String, String> byIsin() {
    return BY_ISIN;
  }

  /** The sector to show for an instrument: the official one, else the stored one, else a plain « Non classé ». */
  public static String of(String isin, String assetClass, String stored) {
    String official = isin == null ? null : BY_ISIN.get(isin);
    if (official != null) return official;
    if (!UNKNOWN.equals(stored)) return stored;
    return "BOND".equals(assetClass) ? "Emprunts d'État" : "Non classé";
  }

  private static Map<String, String> load() {
    Map<String, String> out = new HashMap<>();
    try (var in = BvmtSectors.class.getResourceAsStream(RESOURCE)) {
      if (in == null) throw new IllegalStateException("Ressource absente : " + RESOURCE);
      var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
      for (String line; (line = reader.readLine()) != null; ) {
        String[] f = line.split(",", -1);
        if (!line.startsWith("#") && f.length > 1 && !f[0].equals("isin") && !f[1].isBlank()) out.put(f[0].trim(), f[1].trim());
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return Map.copyOf(out);
  }
}
