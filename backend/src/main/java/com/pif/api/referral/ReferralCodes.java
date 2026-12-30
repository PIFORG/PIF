package com.pif.api.referral;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Codes de parrainage : 8 caractères parmi 32 (lettres et chiffres sans I, O, 0 ni 1, qui se confondent à la lecture),
 * soit 32^8 ≈ 1,1 × 10^12 codes tirés au hasard cryptographique. Un code ne donne accès à rien : il relie seulement un
 * nouveau compte à son parrain.
 */
public final class ReferralCodes {

  private ReferralCodes() {}

  public static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  public static final int LENGTH = 8;
  private static final SecureRandom RANDOM = new SecureRandom();

  public static String generate() {
    StringBuilder b = new StringBuilder(LENGTH);
    for (int i = 0; i < LENGTH; i++) b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
    return b.toString();
  }

  /** Majuscules, sans espaces ni tirets : « ab3d-ef7h » et « AB3DEF7H » désignent le même code. */
  public static String normalize(String raw) {
    return raw == null ? null : raw.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
  }

  public static boolean isValid(String code) {
    if (code == null || code.length() != LENGTH) return false;
    for (int i = 0; i < code.length(); i++) {
      if (ALPHABET.indexOf(code.charAt(i)) < 0) return false;
    }
    return true;
  }
}
