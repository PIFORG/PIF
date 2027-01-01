package com.pif.api.web;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/** User-facing API strings (French default). Keys remain ASCII; values live in messages*.properties. */
public final class Messages {

  private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("messages", Locale.FRENCH);

  private Messages() {}

  /**
   * The message as shown to the user. The bundle is written in MessageFormat syntax (an apostrophe is doubled:
   * {@code n''est}), so a message read without arguments is unescaped the same way.
   */
  public static String get(String key) {
    return raw(key).replace("''", "'");
  }

  public static String format(String key, Object... args) {
    return MessageFormat.format(raw(key), args);
  }

  private static String raw(String key) {
    try {
      return BUNDLE.getString(key);
    } catch (MissingResourceException e) {
      return key;
    }
  }
}
