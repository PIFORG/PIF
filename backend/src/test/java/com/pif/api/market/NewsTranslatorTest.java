package com.pif.api.market;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NewsTranslatorTest {

  private static final String TITLE = "RBI survey: Banks see vendor concentration as major AI risk";

  @Test
  void keepsATitleWithoutItsQuotes() {
    assertThat(NewsTranslator.clean(TITLE, " « Les banques craignent la concentration » \n"))
        .contains("Les banques craignent la concentration");
  }

  @Test
  void leavesAQuotationThatEndsTheTitle() {
    assertThat(NewsTranslator.clean(TITLE, "Des clients traités « comme des vaches »"))
        .contains("Des clients traités « comme des vaches »");
  }

  @Test
  void refusesAnythingThatIsNotATitle() {
    assertThat(NewsTranslator.clean(TITLE, "Voici la traduction :\nLes banques…")).isEmpty();
    assertThat(NewsTranslator.clean(TITLE, "mot ".repeat(80))).isEmpty();
    assertThat(NewsTranslator.clean(TITLE, "  ")).isEmpty();
  }
}
