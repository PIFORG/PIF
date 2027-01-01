package com.pif.api.ai;

import java.util.Locale;

/** The three replayed markets the prediction models learn from. */
enum AiMarket {
  TN("Tunisie", "TND"),
  FR("France", "EUR"),
  US("États-Unis", "USD");

  final String label;
  final String currency;

  AiMarket(String label, String currency) {
    this.label = label;
    this.currency = currency;
  }

  /** The market named by a request parameter; Tunis when none is given. */
  static AiMarket of(String code) {
    if (code == null || code.isBlank()) return TN;
    try {
      return valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new com.pif.api.web.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "Marché inconnu : choisissez TN, FR ou US.");
    }
  }
}
