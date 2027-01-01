package com.pif.api.privacy;

import java.util.Locale;

/**
 * The name other players see (rooms, chat, challenge rankings): first name and initial of the last name, never the
 * e-mail address. Only what the game needs to tell players apart is shown (loi 2004-63 art. 11 : « dans la limite
 * nécessaire » ; RGPD art. 5.1.c, minimisation).
 */
public final class PublicName {

  static final int FIRST_NAME_MAX = 40;
  static final String NO_NAME = "Joueur";

  private PublicName() {}

  public static String of(String firstName, String lastName) {
    String first = firstName == null ? "" : firstName.trim();
    String last = lastName == null ? "" : lastName.trim();
    if (first.length() > FIRST_NAME_MAX) first = first.substring(0, FIRST_NAME_MAX);
    String initial = last.isEmpty() ? "" : last.substring(0, 1).toUpperCase(Locale.ROOT) + ".";
    if (first.isEmpty()) return initial.isEmpty() ? NO_NAME : initial;
    return initial.isEmpty() ? first : first + " " + initial;
  }
}
