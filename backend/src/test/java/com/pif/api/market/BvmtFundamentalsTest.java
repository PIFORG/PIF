package com.pif.api.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class BvmtFundamentalsTest {

  private static final String MONOPRIX = "TN0001000108";
  private static final String BIAT = "TN0001800457";

  @Test
  void everyReplayedShareWithASeriesIsLoaded() {
    BvmtFundamentals f = BvmtFundamentals.get();
    BvmtFundamentals.Company mnp = f.company(MONOPRIX).orElseThrow();
    assertThat(mnp.years()).extracting(BvmtFundamentals.Year::fiscalYear).containsExactly(2021, 2022, 2023, 2024, 2025);
    assertThat(mnp.sharesOutstanding()).isEqualTo(25_345_736L);
    BvmtFundamentals.Year y2025 = mnp.years().getLast();
    assertThat(y2025.revenue()).isEqualTo(854_342_000d);
    assertThat(y2025.netIncome()).isEqualTo(14_038_000d);
    // Official equity is taken: the BVMT sheet's net income (14 037 927) agrees with the series within 1 %.
    assertThat(y2025.equity()).isEqualTo(59_595_626d);
    assertThat(f.company("TN9999999999")).isEmpty();
  }

  @Test
  void aFiscalYearIsShownFromTheFirstOfJulyOfTheNextYear() {
    BvmtFundamentals.Company mnp = BvmtFundamentals.get().company(MONOPRIX).orElseThrow();
    assertThat(BvmtFundamentals.publishedFrom(2022)).isEqualTo(LocalDate.of(2023, 7, 1));
    // 23/05/2023: the 2022 accounts may not be out yet (general meeting by 30/06/2023), so 2021 is the last.
    assertThat(BvmtFundamentals.publishedBy(mnp, LocalDate.of(2023, 5, 23)).getLast().fiscalYear()).isEqualTo(2021);
    assertThat(BvmtFundamentals.publishedBy(mnp, LocalDate.of(2023, 7, 1)).getLast().fiscalYear()).isEqualTo(2022);
    assertThat(BvmtFundamentals.publishedBy(mnp, LocalDate.of(2022, 3, 1))).isEmpty();
  }

  @Test
  void perShareFiguresAreBroughtToTodaysShareBasis() {
    BvmtFundamentals.Company biat = BvmtFundamentals.get().company(BIAT).orElseThrow();
    BvmtFundamentals.Year y2025 = biat.years().getLast();
    // 467 148 000 / 22.90 = 20.4 M shares in 2025, 40.8 M today: a 2025 dividend of 6 DT is 3 DT per share today.
    assertThat(y2025.shareBasis(biat.sharesOutstanding())).isCloseTo(0.5, within(0.001));
    assertThat(new BvmtFundamentals.Year(2021, 1d, -5d, null, null, null, null).shareBasis(10)).isNull();
  }
}
