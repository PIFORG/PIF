package com.pif.api.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PiiMaskTest {

  @Test
  void keepsTheFirstLetterAndTheDomainOnly() {
    assertThat(PiiMask.email("nessrine@example.org")).isEqualTo("n•••@example.org");
    assertThat(PiiMask.email("a@b.tn")).isEqualTo("a•••@b.tn");
  }

  @Test
  void hidesWhateverIsNotAnAddress() {
    assertThat(PiiMask.email("@example.org")).isEqualTo("•••");
    assertThat(PiiMask.email("nobody@")).isEqualTo("•••");
    assertThat(PiiMask.email("plain")).isEqualTo("•••");
    assertThat(PiiMask.email(null)).isNull();
  }
}
