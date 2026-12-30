package com.pif.api.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The tone of the real news: read with the Loughran-McDonald lists, put on the session whose close comes after it,
 * never read past the last close of the game, and measured before it can weigh on anything.
 */
class NewsSentimentTest {

  static final LocalDate GAME_DATE = AiServiceTest.GAME_DATE;

  static AiPanel usPanel() {
    AiPanel p = AiServiceTest.panel(7, Map.of());
    return new AiPanel(AiMarket.US, p.calendar(), p.series());
  }

  static NewsSentiment.Headline at(LocalDate day, int hour, int minute, String title, String... symbols) {
    return new NewsSentiment.Headline(ZonedDateTime.of(day, LocalTime.of(hour, minute), NewsSentiment.NEW_YORK)
        .toInstant(), title, "https://example.org/" + title.hashCode(), List.of(symbols));
  }

  static AiService service(AiPanel panel, LocalDate gameDate, List<NewsSentiment.Headline> headlines) {
    return new AiService(AiPanelLoader.of(Map.of(AiMarket.US, panel)), null, null,
        m -> m == AiMarket.US ? Optional.of(gameDate) : Optional.empty(), NewsSentiment.of(headlines));
  }

  @Test
  void theToneCountsTheWordsOfTheLoughranMcDonaldLists() {
    LoughranMcDonald lm = LoughranMcDonald.load();
    var good = lm.score("Apple beats estimates as profit gains strongly");
    assertThat(good.positive()).isPositive();
    assertThat(good.negative()).isZero();
    assertThat(good.tone()).isEqualTo(1.0);
    var bad = lm.score("Boeing warns of losses after recall and lawsuit");
    assertThat(bad.negative()).isGreaterThanOrEqualTo(2);
    assertThat(bad.tone()).isEqualTo(-1.0);
    var mixed = lm.score("Strong sales but a loss on the quarter");
    assertThat(mixed.tone()).isEqualTo((double) (mixed.positive() - mixed.negative())
        / (mixed.positive() + mixed.negative()));
    assertThat(lm.score("Disney opens a park in Florida").tone()).isZero();
    // a positive word negated within three words does not count
    assertThat(lm.score("Results were not good").positive()).isZero();
    assertThat(lm.score("Results were good").positive()).isEqualTo(1);
  }

  @Test
  void aHeadlineBelongsToTheFirstSessionWhoseCloseComesAfterIt() {
    List<LocalDate> calendar = AiServiceTest.weekdays(LocalDate.of(2020, 6, 1), LocalDate.of(2020, 6, 30));
    LocalDate friday = LocalDate.of(2020, 6, 12);
    LocalDate monday = LocalDate.of(2020, 6, 15);
    assertThat(NewsSentiment.session(calendar, at(friday, 15, 59, "a").publishedAt())).contains(friday);
    assertThat(NewsSentiment.session(calendar, at(friday, 16, 0, "b").publishedAt())).contains(monday);
    assertThat(NewsSentiment.session(calendar, at(LocalDate.of(2020, 6, 13), 10, 0, "c").publishedAt()))
        .contains(monday);
    assertThat(NewsSentiment.session(calendar, at(LocalDate.of(2020, 6, 30), 17, 0, "d").publishedAt())).isEmpty();
  }

  @Test
  void nothingPublishedAfterTheLastCloseOfTheGameIsRead() {
    AiPanel panel = usPanel();
    int g = java.util.Collections.binarySearch(panel.calendar(), GAME_DATE);
    LocalDate lastClose = panel.calendar().get(g - 1);
    List<NewsSentiment.Headline> past = List.of(at(lastClose, 9, 0, "S1 profit gains", "S1"),
        at(lastClose, 11, 0, "S2 warns of losses", "S2"));
    List<NewsSentiment.Headline> withFuture = new ArrayList<>(past);
    withFuture.add(at(lastClose, 16, 30, "S3 record growth after the close", "S3"));
    withFuture.add(at(GAME_DATE, 10, 0, "S4 bankruptcy during the game session", "S4"));
    Map<String, Object> a = service(panel, GAME_DATE, past).sentiment("US");
    Map<String, Object> b = service(panel, GAME_DATE, withFuture).sentiment("US");
    assertThat(b.get("headlines")).isEqualTo(a.get("headlines"));
    assertThat(b.get("measure")).isEqualTo(a.get("measure"));
    assertThat(b.get("lastSession")).isEqualTo(a.get("lastSession"));
    @SuppressWarnings("unchecked")
    var headlines = (List<Map<String, Object>>) a.get("headlines");
    assertThat(headlines).extracting(h -> h.get("headline")).containsExactly("S2 warns of losses", "S1 profit gains");
    assertThat(headlines.getFirst().get("label")).isEqualTo("NEGATIF");
  }

  @Test
  void beforeTheFirstNewsAndOutsideNewYorkTheServiceSaysSo() {
    AiPanel panel = usPanel();
    var later = List.of(at(LocalDate.of(2020, 11, 2), 10, 0, "S1 profit gains", "S1"));
    Map<String, Object> early = service(panel, GAME_DATE, later).sentiment("US");
    assertThat(early.get("available")).isEqualTo(false);
    assertThat((String) early.get("summary")).contains("aucune n'est encore publiée");
    Map<String, Object> tunis = AiServiceTest.service(AiServiceTest.panel(7, Map.of()), GAME_DATE).sentiment("TN");
    assertThat(tunis.get("available")).isEqualTo(false);
    assertThat((String) tunis.get("summary")).contains("Pas de nouvelles par société");
  }

  @Test
  void alphabetsNewsFiledUnderGoogGoToGoogl() {
    AiPanel base = usPanel();
    List<AiPanel.Series> series = new ArrayList<>(base.series());
    AiPanel.Series s0 = series.getFirst();
    series.set(0, new AiPanel.Series("GOOGL", "GOOGL", "Alphabet", s0.logClose(), s0.volume(), s0.traded(),
        s0.corporate()));
    AiPanel panel = new AiPanel(AiMarket.US, base.calendar(), series);
    LocalDate day = LocalDate.of(2020, 3, 2);
    NewsSentiment news = NewsSentiment.of(List.of(at(day, 10, 0, "Alphabet profit gains", "GOOG", "GOOGL")));
    var days = news.days(panel);
    assertThat(days.get("GOOGL").get(day).count()).isEqualTo(1);
  }

  @Test
  void theMeasureFindsAToneThatTellsTheNextSessionAndNoneInNoise() {
    AiPanel panel = usPanel();
    int last = panel.calendar().size() - 1;
    List<NewsSentiment.Headline> telling = new ArrayList<>();
    List<NewsSentiment.Headline> noise = new ArrayList<>();
    java.util.Random rng = new java.util.Random(3);
    for (int t = 300; t < 500; t++) {
      for (AiPanel.Series s : panel.series()) {
        double next = s.logClose()[t + 1] - s.logClose()[t];
        LocalDate day = panel.calendar().get(t);
        telling.add(at(day, 10, 0, next > 0 ? "strong gains" : "heavy losses", s.symbol()));
        noise.add(at(day, 10, 0, rng.nextBoolean() ? "strong gains" : "heavy losses", s.symbol()));
      }
    }
    var good = SentimentMeasure.measure(SentimentMeasure.points(panel, NewsSentiment.of(telling).days(panel), last));
    var bad = SentimentMeasure.measure(SentimentMeasure.points(panel, NewsSentiment.of(noise).days(panel), last));
    assertThat(((Number) ((Map<?, ?>) good.get("nextSession")).get("icT")).doubleValue()).isGreaterThan(10);
    assertThat(Math.abs(((Number) ((Map<?, ?>) bad.get("nextSession")).get("icT")).doubleValue())).isLessThan(3);
  }
}
