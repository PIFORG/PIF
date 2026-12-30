package com.pif.api.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class QuizBankTest {

  private static List<Integer> correct() {
    return QuizBank.QUESTIONS.stream().map(QuizBank.Question::correct).toList();
  }

  @Test
  void everyComponentIsMeasuredAndEveryThemeHasALesson() {
    Map<String, Long> perComponent = QuizBank.QUESTIONS.stream()
        .collect(Collectors.groupingBy(QuizBank.Question::component, Collectors.counting()));
    assertThat(perComponent).containsOnlyKeys(ScoreGrid.COMPONENTS);
    assertThat(perComponent.values()).allMatch(n -> n >= 3);
    for (var q : QuizBank.QUESTIONS) assertThat(QuizBank.lesson(q.theme())).isNotNull();
    assertThat(QuizBank.QUESTIONS.stream().map(QuizBank.Question::key).distinct()).hasSize(15);
  }

  @Test
  void allRightIsAdvancedAllWrongIsBeginner() {
    assertThat(ScoreGrid.DEFAULT.apply(QuizBank.fractions(correct())).level()).isEqualTo("ADVANCED");
    List<Integer> wrong = new ArrayList<>();
    for (var q : QuizBank.QUESTIONS) wrong.add((q.correct() + 1) % q.options().size());
    var o = ScoreGrid.DEFAULT.apply(QuizBank.fractions(wrong));
    assertThat(o.score()).isZero();
    assertThat(o.level()).isEqualTo("BEGINNER");
  }

  @Test
  void riskMistakesCapAnOtherwiseAdvancedScore() {
    List<Integer> answers = new ArrayList<>(correct());
    // Deux erreurs sur les quatre questions de risque : 50/100 en risque, total 85.
    for (int i = 0, wrong = 0; i < QuizBank.QUESTIONS.size() && wrong < 2; i++) {
      var q = QuizBank.QUESTIONS.get(i);
      if (q.component().equals(ScoreGrid.RISK)) {
        answers.set(i, (q.correct() + 1) % q.options().size());
        wrong++;
      }
    }
    var o = ScoreGrid.DEFAULT.apply(QuizBank.fractions(answers));
    assertThat(o.components().get(ScoreGrid.RISK)).isEqualTo(50);
    assertThat(o.score()).isEqualTo(85);
    assertThat(o.level()).isEqualTo("INTERMEDIATE");
    assertThat(o.riskCapped()).isTrue();
  }

  @Test
  void questionViewNeverCarriesTheAnswer() {
    var view = OnboardingViews.quizStep(0);
    assertThat(view).containsKeys("prompt", "options", "lesson").doesNotContainKeys("correct", "explanation");
    assertThat(OnboardingViews.quizStep(1)).doesNotContainKey("lesson");
  }
}
