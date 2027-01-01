package com.pif.api.privacy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PublicNameTest {

  @Test
  void firstNameAndInitialOnly() {
    assertEquals("Amira B.", PublicName.of(" Amira ", "ben salah"));
  }

  @Test
  void neverTheEmailWhenTheNameIsMissing() {
    assertEquals("Joueur", PublicName.of(null, "  "));
    assertEquals("B.", PublicName.of("", "Ben Salah"));
    assertEquals("Amira", PublicName.of("Amira", null));
  }

  @Test
  void aVeryLongFirstNameIsCut() {
    assertEquals(PublicName.FIRST_NAME_MAX + 3, PublicName.of("x".repeat(90), "Y").length());
  }
}
