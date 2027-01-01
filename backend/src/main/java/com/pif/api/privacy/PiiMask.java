package com.pif.api.privacy;

/**
 * Masks what a staff screen does not need to show by default (RGPD art. 25, data protection by default; CNIL
 * recommandation 2021-122 on logging who consults personal data). Revealing the full value is a separate, logged act.
 */
public final class PiiMask {

  private PiiMask() {}

  /**
   * {@code nessrine@example.org} → {@code n•••@example.org}: the first letter and the domain tell two accounts apart in
   * a list; the rest is hidden. Anything that is not an address is hidden whole.
   */
  public static String email(String email) {
    if (email == null) return null;
    int at = email.lastIndexOf('@');
    if (at <= 0 || at == email.length() - 1) return "•••";
    return email.charAt(0) + "•••" + email.substring(at);
  }
}
