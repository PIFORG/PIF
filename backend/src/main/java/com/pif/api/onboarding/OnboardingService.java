package com.pif.api.onboarding;

import com.pif.api.audit.AuditService;
import com.pif.api.data.Db;
import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Le diagnostic d'onboarding : choix de la méthode, réponses une à une (reprise possible, double envoi sans effet),
 * puis score, niveau et parcours, tous calculés ici. Le client n'envoie que des choix ; aucun score venu d'Angular
 * n'est lu.
 *
 * <p>Le niveau attribué devient le niveau actuel ({@code users.experience_level}). Le premier diagnostic terminé fixe
 * aussi le niveau initial ({@code user_onboarding.initial_level}), qui ne se réécrit plus.
 */
@Service
public class OnboardingService {

  static final int MAX_PAYLOAD_CHARS = 4_000;

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final PracticeMarketData practice;
  private final ObjectMapper mapper;
  private final ScoreGrid grid;

  @Autowired(required = false)
  private AuditService audit;

  public OnboardingService(JdbcClient jdbc, TransactionTemplate tx, PracticeMarketData practice, ObjectMapper mapper,
      @Value("${pif.onboarding.grid:25,25,30,20,40,75,60}") String grid) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.practice = practice;
    this.mapper = mapper;
    this.grid = parseGrid(grid);
  }

  /** « poids connaissances, instruments, risques, décisions, seuil intermédiaire, seuil avancé, risque minimum ». */
  static ScoreGrid parseGrid(String text) {
    String[] p = text.split(",");
    if (p.length != 7) throw new IllegalArgumentException("pif.onboarding.grid : 7 entiers attendus");
    int[] v = new int[7];
    for (int i = 0; i < 7; i++) v[i] = Integer.parseInt(p[i].trim());
    return new ScoreGrid(v[0], v[1], v[2], v[3], v[4], v[5], v[6]);
  }

  record Row(UUID id, String method, int contentVersion, String status, int answered, int totalSteps,
      Instant startedAt, Instant endedAt, Integer score, String level, String levelBefore, String result) {}

  private static final String ROW_COLUMNS = """
      id, method, content_version, status, answered, total_steps, started_at, ended_at, score,
      level::text AS level, level_before::text AS level_before, result::text AS result
      """;

  private Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
    Integer score = rs.getObject("score") == null ? null : rs.getInt("score");
    return new Row(rs.getObject("id", UUID.class), rs.getString("method"), rs.getInt("content_version"),
        rs.getString("status"), rs.getInt("answered"), rs.getInt("total_steps"), instant(rs, "started_at"),
        instant(rs, "ended_at"), score, rs.getString("level"), rs.getString("level_before"), rs.getString("result"));
  }

  private static Instant instant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
    OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
    return t == null ? null : t.toInstant();
  }

  private static OffsetDateTime utc(Instant i) {
    return OffsetDateTime.ofInstant(i, ZoneOffset.UTC);
  }

  // ---------- lecture ----------

  public Map<String, Object> overview(AuthUser user) {
    UUID userId = user.user().id();
    Map<String, Object> state = jdbc.sql("""
            SELECT o.status, o.initial_level::text AS initial_level, o.initial_assessed_at,
                   u.experience_level::text AS current_level
            FROM users u LEFT JOIN user_onboarding o ON o.user_id = u.id
            WHERE u.id = ?
            """)
        .param(userId)
        .query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          String status = rs.getString("status");
          m.put("status", status == null ? "PENDING" : status);
          m.put("initialLevel", rs.getString("initial_level"));
          Instant at = instant(rs, "initial_assessed_at");
          m.put("initialAssessedAt", at == null ? null : Db.iso(at));
          m.put("currentLevel", rs.getString("current_level"));
          return m;
        })
        .single();
    state.put("needsOnboarding", "PENDING".equals(state.get("status")));
    List<Row> history = jdbc.sql("SELECT " + ROW_COLUMNS
            + " FROM onboarding_assessments WHERE user_id = ? ORDER BY started_at DESC LIMIT 20")
        .param(userId).query((rs, i) -> row(rs)).list();
    state.put("active", history.stream().filter(r -> r.status().equals("IN_PROGRESS")).findFirst()
        .map(OnboardingService::summary).orElse(null));
    state.put("history", history.stream().filter(r -> !r.status().equals("IN_PROGRESS"))
        .map(OnboardingService::summary).toList());
    state.put("lastResult", history.stream().filter(r -> r.status().equals("COMPLETED")).findFirst()
        .map(this::readResult).orElse(null));
    return state;
  }

  private static Map<String, Object> summary(Row r) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", r.id());
    m.put("method", r.method());
    m.put("status", r.status());
    m.put("answered", r.answered());
    m.put("totalSteps", r.totalSteps());
    m.put("score", r.score());
    m.put("level", r.level());
    m.put("startedAt", Db.iso(r.startedAt()));
    m.put("endedAt", r.endedAt() == null ? null : Db.iso(r.endedAt()));
    return m;
  }

  public Map<String, Object> get(AuthUser user, UUID id) {
    return view(find(user.user().id(), id, false).orElseThrow(OnboardingService::notFound));
  }

  private Optional<Row> find(UUID userId, UUID id, boolean lock) {
    return jdbc.sql("SELECT " + ROW_COLUMNS + " FROM onboarding_assessments WHERE id = ? AND user_id = ?"
            + (lock ? " FOR UPDATE" : ""))
        .params(id, userId).query((rs, i) -> row(rs)).optional();
  }

  private List<Map<String, Object>> answers(UUID assessmentId) {
    return jdbc.sql("SELECT payload::text FROM onboarding_answers WHERE assessment_id = ? ORDER BY step_index")
        .param(assessmentId).query((rs, i) -> json(rs.getString(1))).list();
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> json(String text) {
    return mapper.readValue(text, Map.class);
  }

  private Map<String, Object> view(Row r) {
    Map<String, Object> m = summary(r);
    if (r.status().equals("IN_PROGRESS")) {
      m.put("step", r.method().equals("KNOWLEDGE")
          ? OnboardingViews.quizStep(r.answered())
          : OnboardingViews.practiceStep(PracticeScenario.replay(practice.market(), answers(r.id()))));
    } else if (r.status().equals("COMPLETED")) {
      m.put("result", readResult(r));
    }
    return m;
  }

  private Map<String, Object> readResult(Row r) {
    Map<String, Object> result = json(r.result());
    result.put("assessmentId", r.id());
    result.put("completedAt", Db.iso(r.endedAt()));
    return result;
  }

  // ---------- écriture ----------

  public Map<String, Object> start(AuthUser user, String method) {
    if (!"PRACTICE".equals(method) && !"KNOWLEDGE".equals(method)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Méthode inconnue : PRACTICE ou KNOWLEDGE.");
    }
    if (method.equals("PRACTICE")) marketOrUnavailable();
    UUID userId = user.user().id();
    Row existing = active(userId);
    if (existing != null) return view(existing);
    boolean quiz = method.equals("KNOWLEDGE");
    Instant now = Db.now();
    UUID id = Db.newId();
    try {
      jdbc.sql("""
              INSERT INTO onboarding_assessments (id, user_id, method, content_version, status, total_steps,
                                                  started_at, updated_at)
              VALUES (?, ?, ?, ?, 'IN_PROGRESS', ?, ?, ?)
              """)
          .params(id, userId, method, quiz ? QuizBank.VERSION : PracticeScenario.VERSION,
              quiz ? QuizBank.QUESTIONS.size() : PracticeScenario.STEPS.size(), utc(now), utc(now))
          .update();
    } catch (DuplicateKeyException e) {
      // Double clic ou deuxième onglet : l'index unique n'admet qu'une évaluation en cours ; on renvoie celle-là.
      return view(active(userId));
    }
    return view(find(userId, id, false).orElseThrow());
  }

  private Row active(UUID userId) {
    return jdbc.sql("SELECT " + ROW_COLUMNS + " FROM onboarding_assessments WHERE user_id = ? AND status = 'IN_PROGRESS'")
        .param(userId).query((rs, i) -> row(rs)).optional().orElse(null);
  }

  private PracticeScenario.Market marketOrUnavailable() {
    try {
      return practice.market();
    } catch (IllegalStateException e) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PRACTICE_DATA_UNAVAILABLE",
          "Les séances tunisiennes du scénario ne sont pas disponibles : choisissez l'évaluation par quiz.");
    }
  }

  public Map<String, Object> answer(AuthUser user, UUID id, int stepIndex, Map<String, Object> payload,
      String idempotencyKey) {
    if (idempotencyKey == null || !idempotencyKey.matches("^[A-Za-z0-9_-]{8,80}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Clé d'idempotence invalide.");
    }
    String payloadJson = mapper.writeValueAsString(payload == null ? Map.of() : payload);
    if (payloadJson.length() > MAX_PAYLOAD_CHARS) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Réponse trop longue.");
    }
    UUID userId = user.user().id();
    Completed completed = tx.execute(status -> {
      Row r = find(userId, id, true).orElseThrow(OnboardingService::notFound);
      boolean replay = jdbc.sql("SELECT 1 FROM onboarding_answers WHERE assessment_id = ? AND idempotency_key = ?")
          .params(id, idempotencyKey).query((rs, i) -> 1).optional().isPresent();
      if (replay) return null;
      if (!r.status().equals("IN_PROGRESS")) {
        throw new ApiException(HttpStatus.CONFLICT, "ASSESSMENT_CLOSED", "Cette évaluation est terminée.");
      }
      if (stepIndex != r.answered()) {
        throw new ApiException(HttpStatus.CONFLICT, "STEP_MISMATCH",
            "Cette étape a déjà été enregistrée. Rechargez l'évaluation.");
      }
      List<Map<String, Object>> previous = answers(id);
      String stepKey;
      PracticeScenario.State state = null;
      List<Integer> choices = null;
      try {
        if (r.method().equals("KNOWLEDGE")) {
          QuizBank.Question q = QuizBank.QUESTIONS.get(stepIndex);
          Object choice = payload == null ? null : payload.get("choice");
          if (!(choice instanceof Integer c) || c < 0 || c >= q.options().size()) {
            throw new IllegalArgumentException("Choisissez une réponse");
          }
          stepKey = q.key();
          choices = new ArrayList<>();
          for (Map<String, Object> a : previous) choices.add((Integer) a.get("choice"));
          choices.add(c);
        } else {
          stepKey = PracticeScenario.STEPS.get(stepIndex);
          state = PracticeScenario.replay(marketOrUnavailable(), previous);
          PracticeScenario.apply(state, payload == null ? Map.of() : payload);
        }
      } catch (IllegalArgumentException e) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", e.getMessage());
      }
      Instant now = Db.now();
      jdbc.sql("""
              INSERT INTO onboarding_answers (id, assessment_id, step_index, step_key, payload, idempotency_key,
                                              created_at)
              VALUES (?, ?, ?, ?, ?::jsonb, ?, ?)
              """)
          .params(Db.newId(), id, stepIndex, stepKey, payloadJson, idempotencyKey, utc(now)).update();
      int answered = stepIndex + 1;
      if (answered < r.totalSteps()) {
        jdbc.sql("UPDATE onboarding_assessments SET answered = ?, updated_at = ? WHERE id = ?")
            .params(answered, utc(now), id).update();
        return null;
      }
      return complete(userId, r, choices, state, now);
    });
    if (completed != null && audit != null) {
      Map<String, Object> context = new LinkedHashMap<>();
      context.put("method", completed.method());
      context.put("level", completed.level());
      context.put("score", completed.score());
      audit.record(new AuditService.Event("ONBOARDING_COMPLETED", "SUCCESS", userId, userId, null, context));
    }
    return view(find(userId, id, false).orElseThrow());
  }

  record Completed(String method, String level, int score) {}

  private Completed complete(UUID userId, Row r, List<Integer> choices, PracticeScenario.State state, Instant now) {
    boolean quiz = r.method().equals("KNOWLEDGE");
    ScoreGrid.Outcome outcome = grid.apply(quiz ? QuizBank.fractions(choices) : PracticeScenario.fractions(state));

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("method", r.method());
    result.put("score", outcome.score());
    result.put("level", outcome.level());
    result.put("levelLabel", Recommendation.LEVEL_LABELS.get(outcome.level()));
    result.put("riskCapped", outcome.riskCapped());
    List<Map<String, Object>> components = new ArrayList<>();
    for (String c : ScoreGrid.COMPONENTS) {
      components.add(Map.of("key", c, "label", ScoreGrid.LABELS.get(c), "score", outcome.components().get(c),
          "weight", grid.weight(c)));
    }
    result.put("components", components);
    result.putAll(Recommendation.build(outcome));
    result.put("grid", grid.toJson());
    if (quiz) {
      result.put("corrections", OnboardingViews.quizCorrections(choices));
    } else {
      result.put("evidence", OnboardingViews.practiceEvidence(state));
      result.put("outcome", OnboardingViews.practiceOutcome(state));
    }
    result.put("contentVersion", r.contentVersion());

    String levelBefore = jdbc.sql("SELECT experience_level::text FROM users WHERE id = ? FOR UPDATE")
        .param(userId).query(String.class).single();
    jdbc.sql("""
            UPDATE onboarding_assessments
            SET answered = total_steps, status = 'COMPLETED', score = ?, level = ?::experience_level,
                level_before = ?::experience_level, result = ?::jsonb, ended_at = ?, updated_at = ?
            WHERE id = ?
            """)
        .params(outcome.score(), outcome.level(), levelBefore, mapper.writeValueAsString(result), utc(now), utc(now),
            r.id())
        .update();
    jdbc.sql("UPDATE users SET experience_level = ?::experience_level, updated_at = ? WHERE id = ?")
        .params(outcome.level(), Db.ts(now), userId).update();
    jdbc.sql("""
            INSERT INTO user_onboarding (user_id, status, initial_level, initial_assessment_id, initial_assessed_at,
                                         last_assessment_id, last_assessed_at, updated_at)
            VALUES (?, 'COMPLETED', ?::experience_level, ?, ?, ?, ?, ?)
            ON CONFLICT (user_id) DO UPDATE SET
              status = 'COMPLETED',
              initial_level = coalesce(user_onboarding.initial_level, EXCLUDED.initial_level),
              initial_assessment_id = coalesce(user_onboarding.initial_assessment_id, EXCLUDED.initial_assessment_id),
              initial_assessed_at = coalesce(user_onboarding.initial_assessed_at, EXCLUDED.initial_assessed_at),
              last_assessment_id = EXCLUDED.last_assessment_id,
              last_assessed_at = EXCLUDED.last_assessed_at,
              updated_at = EXCLUDED.updated_at
            """)
        .params(userId, outcome.level(), r.id(), utc(now), r.id(), utc(now), utc(now)).update();
    return new Completed(r.method(), outcome.level(), outcome.score());
  }

  public Map<String, Object> abandon(AuthUser user, UUID id) {
    UUID userId = user.user().id();
    Instant now = Db.now();
    int updated = jdbc.sql("""
            UPDATE onboarding_assessments SET status = 'ABANDONED', ended_at = ?, updated_at = ?
            WHERE id = ? AND user_id = ? AND status = 'IN_PROGRESS'
            """)
        .params(utc(now), utc(now), id, userId).update();
    if (updated == 0 && find(userId, id, false).isEmpty()) throw notFound();
    return overview(user);
  }

  /** « Plus tard » : le compte n'est plus redirigé vers le diagnostic ; il peut le passer quand il veut. */
  public Map<String, Object> defer(AuthUser user) {
    jdbc.sql("""
            INSERT INTO user_onboarding (user_id, status) VALUES (?, 'DEFERRED')
            ON CONFLICT (user_id) DO UPDATE SET status = 'DEFERRED', updated_at = now()
            WHERE user_onboarding.status = 'PENDING'
            """)
        .param(user.user().id()).update();
    return overview(user);
  }

  private static ApiException notFound() {
    return new ApiException(HttpStatus.NOT_FOUND, "ASSESSMENT_NOT_FOUND", "Évaluation introuvable.");
  }
}
