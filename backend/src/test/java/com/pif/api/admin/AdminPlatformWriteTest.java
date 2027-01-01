package com.pif.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.pif.api.ai.AiService;
import com.pif.api.audit.AuditService;
import com.pif.api.challenges.ChallengeService;
import com.pif.api.data.UserRow;
import com.pif.api.market.NewsService;
import com.pif.api.security.AuthUser;
import com.pif.api.stress.StressService;
import com.pif.api.trading.TradingRepository;
import com.pif.api.web.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AdminPlatformWriteTest {

  private PlatformAdminStore store;
  private AdminPlatformService service;
  private AuthUser admin;

  @BeforeEach
  void setUp() {
    store = new PlatformAdminStore(null);
    AuditService audit = new AuditService(null, null) {
      @Override
      public void record(Event event) {}
    };
    service = new AdminPlatformService(
        mock(AiService.class),
        mock(StressService.class),
        new ChallengeService(),
        store,
        audit,
        new NewsService(store, mock(com.pif.api.market.MarketDataWarehouseRepository.class),
            new com.pif.api.market.NewsPreviews()));
    admin = user("ADMIN");
  }

  @Test
  void publishesAndRemovesAdminNews() {
    Map<String, Object> item = service.publishNews(admin, "Titre pedagogique assez long", "Resume", "CTB", "Banque");
    assertThat(item.get("adminManaged")).isEqualTo(true);
    assertThat(store.newsItems()).hasSize(1);
    Map<String, Object> feed = service.news(admin);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> items = (List<Map<String, Object>>) feed.get("items");
    assertThat(items.get(0).get("title")).isEqualTo("Titre pedagogique assez long");
    assertThat(items.get(0).get("adminManaged")).isEqualTo(true);
    service.deleteNews(admin, String.valueOf(item.get("id")));
    assertThat(store.newsItems()).isEmpty();
  }

  @Test
  void disablesMissionFlag() {
    String slug = com.pif.api.learning.engine.MissionCatalog.MISSIONS.get(0).slug();
    service.setMissionDisabled(admin, slug, true);
    assertThat(store.isDisabled(PlatformAdminStore.FLAG_MISSION_PREFIX + slug)).isTrue();
  }

  @Test
  void updatesSimulationParamsAndPausesNews() {
    service.updateSimulationParams(admin, true);
    Map<String, Object> feed = service.news(admin);
    assertThat(feed.get("availability")).isEqualTo("PAUSED_BY_ADMIN");
    assertThat(feed.get("items")).asList().isEmpty();
  }

  @Test
  void rejectsInvestorNewsPublish() {
    assertThatThrownBy(() -> service.publishNews(user("INVESTOR"), "Titre pedagogique assez long", null, null, null))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void theGameMasterRunsTheGameButNeitherManagesReferenceDataNorReadsOperations() {
    AuthUser master = user("GAME_MASTER");
    assertThat(service.publishNews(master, "Titre pedagogique assez long", null, null, null)).isNotNull();
    assertThat(service.setMissionDisabled(master, com.pif.api.learning.engine.MissionCatalog.MISSIONS.get(0).slug(),
        true)).isNotNull();
    assertThatThrownBy(() -> service.setInstrumentStatus(master, "BIAT", "HALTED"))
        .isInstanceOf(ApiException.class).hasMessageContaining("rôle");
    assertThatThrownBy(() -> service.setAiModelDisabled(master, "x", true)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.operations(master)).isInstanceOf(ApiException.class);
  }

  @Test
  void theAuditorReadsButChangesNothing() {
    AuthUser auditor = user("AUDITOR");
    assertThat(service.news(auditor)).isNotNull();
    assertThat(service.simulationParams(auditor)).isNotNull();
    assertThatThrownBy(() -> service.publishNews(auditor, "Titre pedagogique assez long", null, null, null))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.updateSimulationParams(auditor, true)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.players(auditor)).isInstanceOf(ApiException.class);
  }

  @Test
  void onlyAHaltDecidedByTheAdministrationCanBeLifted() {
    TradingRepository trading = mock(TradingRepository.class);
    var biat = instrument("BIAT", "BIAT", "ACTIVE", false);
    var bond = instrument("TN0008000838", "BTA sans fiche", "HALTED", false);
    when(trading.instruments()).thenReturn(List.of(bond, biat));
    when(trading.instrumentBySymbol("BIAT")).thenReturn(java.util.Optional.of(biat));
    when(trading.updateInstrumentStatus(anyString(), anyString())).thenReturn(1);
    AuditService audit = new AuditService(null, null) {
      @Override
      public void record(Event event) {}
    };
    AdminPlatformService withTrading = new AdminPlatformService(mock(AiService.class), mock(StressService.class),
        new ChallengeService(), store, audit, mock(NewsService.class), null, null, null, null, trading, null, null);

    assertThatThrownBy(() -> withTrading.setInstrumentStatus(admin, "TN0008000838", "ACTIVE"))
        .isInstanceOf(ApiException.class).hasMessageContaining("faute de données");
    assertThat(store.flagsSnapshot()).isEmpty();

    withTrading.setInstrumentStatus(admin, "biat", "HALTED");
    assertThat(store.isDisabled("instrument:BIAT")).isTrue();
    withTrading.setInstrumentStatus(admin, "biat", "ACTIVE");
    assertThat(store.flagsSnapshot()).isEmpty();
  }

  @Test
  void aSearchReachesEveryInstrumentAndTheOnesInTheGameComeFirst() {
    TradingRepository trading = mock(TradingRepository.class);
    List<TradingRepository.InstrumentRow> rows = new java.util.ArrayList<>();
    for (int i = 0; i < 70; i++) rows.add(instrument("AA" + i, "Droit " + i, "HALTED", false));
    rows.add(instrument("ZZ", "Zitouna", "ACTIVE", false));
    when(trading.instruments()).thenReturn(rows);
    AdminPlatformService withTrading = new AdminPlatformService(mock(AiService.class), mock(StressService.class),
        new ChallengeService(), store, new AuditService(null, null), mock(NewsService.class), null, null, null, null,
        trading, null, null);
    assertThat(withTrading.markets(admin, null).get("instruments")).asList().hasSize(60).first()
        .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP).containsEntry("symbol", "ZZ");
    assertThat(withTrading.markets(admin, "droit 69").get("instruments")).asList().hasSize(1);
  }

  private static TradingRepository.InstrumentRow instrument(String symbol, String name, String status,
      boolean fictional) {
    return new TradingRepository.InstrumentRow(UUID.randomUUID(), symbol, name, "EQUITY", "Banque", "TND", status, 3,
        0, 1, "CMF_BVMT_HIST", symbol, fictional, "{}");
  }

  private static AuthUser user(String role) {
    UUID id = UUID.randomUUID();
    UserRow row = new UserRow(id, "a@b.test", "Ada", "Lovelace", "hash", role, "BEGINNER", true, Instant.now(),
        "ACTIVE", 0, null, false, null, null, null, 0, null, Instant.now(), Instant.now(), null, null);
    return new AuthUser(row, null);
  }
}