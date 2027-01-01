package com.pif.api.market;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class NewsPreviewsTest {

  @Test
  void readsThePictureOfAnItem() {
    assertThat(NewsPreviews.read("<item><media:content width=\"644\" url=\"https://img.example.test/a.jpg?w=1&amp;h=2\"/></item>"))
        .contains("https://img.example.test/a.jpg?w=1&h=2");
  }

  @Test
  void keepsNoPictureThatIsNotServedOverHttps() {
    assertThat(NewsPreviews.read("<enclosure url=\"http://img.example.test/a.jpg\"/>")).isEmpty();
    assertThat(NewsPreviews.read("<enclosure url=\"javascript:alert(1)\"/>")).isEmpty();
    assertThat(NewsPreviews.read("<item></item>")).isEmpty();
    assertThat(NewsPreviews.secure("")).isEmpty();
  }

  @Test
  void leavesOutTheLogoAnAgencyPutsOnSeveralArticles() {
    NewsPreviews previews = new NewsPreviews();
    previews.replace("S", Map.of("https://a", "https://i/same.png", "https://b", "https://i/same.png",
        "https://c", "https://i/photo.jpg", "https://d", "https://i/agency_Logo.png"));
    assertThat(previews.of("S", "https://a")).isEmpty();
    assertThat(previews.of("S", "https://d")).isEmpty();
    assertThat(previews.of("S", "https://c")).contains("https://i/photo.jpg");
  }

  @Test
  void anInstitutionsHomePageIsNoArticle() {
    assertThat(NewsIngestService.isHomePage("Reserve Bank of India - Official Website")).isTrue();
    assertThat(NewsIngestService.isHomePage("Fed official sees no rate cut")).isFalse();
  }

  @Test
  void forgetsTheArticlesASourceNoLongerLists() {
    NewsPreviews previews = new NewsPreviews();
    previews.replace("S", Map.of("https://a", "https://i"));
    previews.replace("S", Map.of());
    assertThat(previews.of("S", "https://a")).isEmpty();
    assertThat(previews.of(null, null)).isEmpty();
  }
}
