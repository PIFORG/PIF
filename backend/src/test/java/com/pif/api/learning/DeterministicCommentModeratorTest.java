package com.pif.api.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.learning.CommentModerator.Decision;
import org.junit.jupiter.api.Test;

class DeterministicCommentModeratorTest {

  private final DeterministicCommentModerator mod = new DeterministicCommentModerator();

  @Test
  void allowsCleanFrenchAndEnglish() {
    assertThat(mod.moderate("Belle histoire, j'aurais choisi A.")).isEqualTo(Decision.ALLOW);
    assertThat(mod.moderate("Great story about diversification.")).isEqualTo(Decision.ALLOW);
    assertThat(mod.moderate("")).isEqualTo(Decision.ALLOW);
    assertThat(mod.moderate(null)).isEqualTo(Decision.ALLOW);
  }

  @Test
  void blocksStrongInsultsCaseInsensitive() {
    assertThat(mod.moderate("Quel connard")).isEqualTo(Decision.BLOCK);
    assertThat(mod.moderate("SALOPE")).isEqualTo(Decision.BLOCK);
    assertThat(mod.moderate("go fuck yourself")).isEqualTo(Decision.BLOCK);
    assertThat(mod.moderate("nique ta mère")).isEqualTo(Decision.BLOCK);
  }

  @Test
  void flagsMilderSwears() {
    assertThat(mod.moderate("Putain c'était serré")).isEqualTo(Decision.FLAG);
    assertThat(mod.moderate("merde alors")).isEqualTo(Decision.FLAG);
    assertThat(mod.moderate("damn that was close")).isEqualTo(Decision.FLAG);
  }

  @Test
  void blocksShitAndFuck() {
    assertThat(mod.moderate("this is shit")).isEqualTo(Decision.BLOCK);
    assertThat(mod.moderate("what the fuck")).isEqualTo(Decision.BLOCK);
  }

  @Test
  void matchesBasicLeetspeakAndSeparators() {
    assertThat(mod.moderate("c0nnard")).isEqualTo(Decision.BLOCK);
    assertThat(mod.moderate("f.u.c.k")).isEqualTo(Decision.BLOCK);
    assertThat(mod.moderate("m3rde")).isEqualTo(Decision.FLAG);
    assertThat(mod.moderate("put@in")).isEqualTo(Decision.FLAG);
  }

  @Test
  void doesNotMatchSubstringsInsideInnocentWords() {
    // "con" as a FLAG word must not trip on "contre" / "concept"
    assertThat(mod.moderate("Je suis contre cette option.")).isEqualTo(Decision.ALLOW);
    assertThat(mod.moderate("Le concept est clair.")).isEqualTo(Decision.ALLOW);
  }

  @Test
  void normalizeStripsLeetspeak() {
    assertThat(DeterministicCommentModerator.normalize("C0nn@rd")).isEqualTo("connard");
    assertThat(DeterministicCommentModerator.normalize("M3RDE")).isEqualTo("merde");
  }
}
