package com.pif.api.market;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BvmtSectorsTest {

  @Test
  void aShareTakesTheOfficialSectorWhateverIsStored() {
    assertThat(BvmtSectors.byIsin()).hasSize(82).doesNotContainKey("isin");
    assertThat(BvmtSectors.of("TN0001100254", "EQUITY", "BVMT")).isEqualTo("Agroalimentaire et boissons");
    assertThat(BvmtSectors.of("TN0001100254", "EQUITY", "Consommation")).isEqualTo("Agroalimentaire et boissons");
  }

  @Test
  void theNameOfTheExchangeIsNeverShownAsASector() {
    assertThat(BvmtSectors.of("TN0000000000", "EQUITY", "BVMT")).isEqualTo("Non classé");
    assertThat(BvmtSectors.of("TN0008000366", "BOND", "BVMT")).isEqualTo("Emprunts d'État");
  }

  @Test
  void otherMarketsKeepTheirSector() {
    assertThat(BvmtSectors.of("FR0000120073", "EQUITY", "Chimie")).isEqualTo("Chimie");
    assertThat(BvmtSectors.of(null, "FUND", "Matières premières — énergie")).isEqualTo("Matières premières — énergie");
  }
}
