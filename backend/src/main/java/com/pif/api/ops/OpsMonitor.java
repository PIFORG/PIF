package com.pif.api.ops;

import com.pif.api.data.Db;
import com.pif.api.market.BvmtReplay;
import com.pif.api.market.EuronextReplay;
import com.pif.api.market.LiveUsFeed;
import com.pif.api.market.MarketSessionControl;
import com.pif.api.market.UsReplay;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * What the administrator sees of the background: the job journal, how fresh each market's data is, and alerts raised
 * on symptoms. Reading it changes nothing and calls no provider: the live feed is read from its cache.
 *
 * <p>Each alert states its threshold and why (Conception unless a rule is cited): an alert is a symptom to look at, not
 * a verdict.
 */
@Service
public class OpsMonitor {

  /** One failure may be transient (network); two in a row is a pattern. */
  static final int FAILURES_IN_A_ROW = 2;
  /** The reconciliation runs every night: one day plus a two-hour margin. */
  static final Duration RECONCILIATION_GRACE = Duration.ofHours(26);
  /** During a New York session a Dow Jones share trades on IEX within minutes; 15 min without one is a symptom. */
  static final Duration DIRECT_STALE = Duration.ofMinutes(15);
  /** Real news are collected every 15 minutes when the sources are configured: a day without one is a symptom. */
  static final Duration NEWS_STALE = Duration.ofHours(24);

  public record Alert(String level, String code, String title, String detail, String threshold) {}

  private final JdbcClient jdbc;
  private final JobJournal journal;
  private final BvmtReplay bvmt;
  private final EuronextReplay euronext;
  private final UsReplay us;
  private final LiveUsFeed live;
  private final MarketSessionControl sessions;
  @Autowired(required = false)
  private com.pif.api.audit.AuditService audit;

  public OpsMonitor(JdbcClient jdbc, JobJournal journal, @Autowired(required = false) BvmtReplay bvmt,
      @Autowired(required = false) EuronextReplay euronext, @Autowired(required = false) UsReplay us,
      @Autowired(required = false) LiveUsFeed live, @Autowired(required = false) MarketSessionControl sessions) {
    this.jdbc = jdbc;
    this.journal = journal;
    this.bvmt = bvmt;
    this.euronext = euronext;
    this.us = us;
    this.live = live;
    this.sessions = sessions;
  }

  public Map<String, Object> snapshot(Instant now) {
    List<JobJournal.Run> runs = journal.recent(200);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("asOf", Db.iso(now));
    List<Map<String, Object>> fresh = freshness(now);
    m.put("freshness", fresh);
    Optional<com.pif.api.audit.AuditChain.Verification> chain =
        audit == null ? Optional.empty() : audit.verifyChain();
    m.put("auditChain", chain.map(com.pif.api.audit.AuditChain.Verification::json).orElse(null));
    m.put("alerts", alerts(now, runs, imports(), fresh, chain).stream().map(a -> {
      Map<String, Object> j = new LinkedHashMap<>();
      j.put("level", a.level());
      j.put("code", a.code());
      j.put("title", a.title());
      j.put("detail", a.detail());
      j.put("threshold", a.threshold());
      return j;
    }).toList());
    m.put("jobs", runs.stream().limit(50).map(JobJournal::json).toList());
    return m;
  }

  // ------------------------------------------------------------------ freshness

  private List<Map<String, Object>> freshness(Instant now) {
    Map<String, Instant> lastImport = new LinkedHashMap<>();
    for (Map<String, Object> i : imports()) {
      if (i.get("lastSuccess") instanceof Instant at) lastImport.put((String) i.get("source"), at);
    }
    List<Map<String, Object>> out = new ArrayList<>();
    if (bvmt != null) {
      List<LocalDate> stored = bvmt.history();
      out.add(replayed("TN", "Tunisie (rejeu)", bvmt.session(now).map(BvmtReplay.Session::date),
          stored, lastImport.get("CMF_BVMT_HIST"), now));
    }
    if (euronext != null) {
      out.add(replayed("FR", "France (rejeu)", euronext.session(now).map(s -> s.date()),
          euronext.calendar(), lastImport.get("EURONEXT_EOD"), now));
    }
    if (us != null) {
      out.add(replayed("US", "États-Unis (rejeu)", us.session(now).map(s -> s.date()), us.calendar(),
          lastImport.get("ALPACA_SIP_EOD"), now));
    }
    if (live != null) {
      Map<String, Object> d = new LinkedHashMap<>();
      d.put("market", "DIRECT");
      d.put("label", "Salle Direct (cours réels américains)");
      d.put("configured", live.configured());
      Instant newest = live.lastTicks().values().stream().map(LiveUsFeed.Tick::tradedAt)
          .filter(java.util.Objects::nonNull).max(Instant::compareTo).orElse(null);
      d.put("lastTrade", newest == null ? null : Db.iso(newest));
      d.put("readAt", live.ticksReadAt() == null ? null : Db.iso(live.ticksReadAt()));
      d.put("phase", live.lastClock().map(LiveUsFeed.MarketClock::phase).orElse(null));
      d.put("lastError", live.lastError());
      out.add(d);
    }
    Map<String, Object> news = new LinkedHashMap<>();
    news.put("market", "NEWS");
    news.put("label", "Actualités réelles");
    Instant newestNews = newestNews();
    news.put("lastCollected", newestNews == null ? null : Db.iso(newestNews));
    news.put("ageHours", newestNews == null ? null : Duration.between(newestNews, now).toHours());
    out.add(news);
    return out;
  }

  private Map<String, Object> replayed(String market, String label, Optional<LocalDate> session,
      List<LocalDate> stored, Instant lastImport, Instant now) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("market", market);
    m.put("label", label);
    m.put("replayedSession", session.map(LocalDate::toString).orElse(null));
    m.put("firstStored", stored.isEmpty() ? null : stored.get(0).toString());
    m.put("lastStored", stored.isEmpty() ? null : stored.get(stored.size() - 1).toString());
    m.put("storedSessions", stored.size());
    m.put("lastImport", lastImport == null ? null : Db.iso(lastImport));
    m.put("closedByOperator", sessions != null && sessions.isClosed(market, now));
    return m;
  }

  private List<Map<String, Object>> imports() {
    try {
      return jdbc.sql("""
          SELECT source_id,
                 max(finished_at) FILTER (WHERE status IN ('SUCCESS', 'DONE')) AS last_success,
                 (array_agg(status ORDER BY coalesce(finished_at, started_at) DESC))[1] AS last_status,
                 max(coalesce(finished_at, started_at)) AS last_run
          FROM market.market_import_batches GROUP BY source_id ORDER BY source_id
          """).query((rs, n) -> {
            Map<String, Object> i = new LinkedHashMap<>();
            i.put("source", rs.getString("source_id"));
            i.put("lastSuccess", rs.getTimestamp("last_success") == null ? null
                : rs.getTimestamp("last_success").toInstant());
            i.put("lastStatus", rs.getString("last_status"));
            return i;
          }).list();
    } catch (DataAccessException e) {
      return List.of();
    }
  }

  private Instant newestNews() {
    try {
      return jdbc.sql("SELECT max(collected_at) FROM market.market_news_items_real")
          .query((rs, n) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant())
          .optional().orElse(null);
    } catch (DataAccessException e) {
      return null;
    }
  }

  // ------------------------------------------------------------------ alerts

  static List<Alert> alerts(Instant now, List<JobJournal.Run> runsNewestFirst, List<Map<String, Object>> imports,
      List<Map<String, Object>> freshness) {
    return alerts(now, runsNewestFirst, imports, freshness, Optional.empty());
  }

  /** Pure over what was read: the symptoms, most severe first. */
  static List<Alert> alerts(Instant now, List<JobJournal.Run> runsNewestFirst, List<Map<String, Object>> imports,
      List<Map<String, Object>> freshness, Optional<com.pif.api.audit.AuditChain.Verification> chain) {
    List<Alert> out = new ArrayList<>();
    chain.ifPresent(v -> {
      if (!v.intact()) {
        var first = v.broken().get(0);
        out.add(new Alert("CRITICAL", "AUDIT_CHAIN_BROKEN", "Chaîne du journal d'audit rompue",
            v.broken().size() + " rupture(s) ; première à la ligne n° " + first.seq() + " : " + first.reason() + ".",
            "toute rupture de la chaîne (HMAC-SHA256 de chaque ligne et de la précédente)"));
      }
      long recorded = runsNewestFirst.stream().filter(r -> "AUDIT_CHAIN_CHECK".equals(r.job()) && r.detail() != null)
          .map(r -> r.detail().get("headSeq")).filter(x -> x instanceof Number).mapToLong(x -> ((Number) x).longValue())
          .max().orElse(0);
      if (v.headSeq() != null && v.headSeq() < recorded) {
        out.add(new Alert("CRITICAL", "AUDIT_HEAD_BACKWARDS", "Fin du journal d'audit retirée",
            "La dernière ligne est la n° " + v.headSeq() + " alors que la vérification de nuit en avait noté la n° "
                + recorded + ".", "tête de chaîne en recul par rapport à la dernière vérification enregistrée"));
      }
    });
    Map<String, List<JobJournal.Run>> byJob = new LinkedHashMap<>();
    for (JobJournal.Run r : runsNewestFirst) byJob.computeIfAbsent(r.job(), k -> new ArrayList<>()).add(r);

    for (var e : byJob.entrySet()) {
      List<JobJournal.Run> rs = e.getValue();
      if (rs.size() >= FAILURES_IN_A_ROW
          && rs.subList(0, FAILURES_IN_A_ROW).stream().allMatch(r -> "FAILURE".equals(r.status()))) {
        out.add(new Alert("CRITICAL", "JOB_FAILED_TWICE", "La tâche " + e.getKey() + " échoue",
            "Deux dernières exécutions en échec ; dernier message : " + rs.get(0).message(),
            "2 échecs consécutifs (Conception : un échec isolé peut être passager)"));
      }
    }

    List<JobJournal.Run> rec = byJob.getOrDefault("BANK_RECONCILIATION", List.of());
    if (!rec.isEmpty() && "PARTIAL".equals(rec.get(0).status())) {
      out.add(new Alert("CRITICAL", "RECONCILIATION_GAP", "Écart au rapprochement banque / courtier",
          rec.get(0).message(), "tout écart, avis non apparié, sceau invalide ou chaîne rompue"));
    }
    if (rec.isEmpty() || Duration.between(rec.get(0).finishedAt(), now).compareTo(RECONCILIATION_GRACE) > 0) {
      out.add(new Alert("WARNING", "RECONCILIATION_LATE", "Rapprochement non exécuté récemment",
          rec.isEmpty() ? "Aucune exécution enregistrée dans le journal des tâches."
              : "Dernière exécution le " + Db.iso(rec.get(0).finishedAt()) + ".",
          "26 h (exécution chaque nuit à 23 h 30, plus 2 h de marge)"));
    }

    for (Map<String, Object> i : imports) {
      String status = (String) i.get("lastStatus");
      if (status != null && !"SUCCESS".equals(status) && !"DONE".equals(status)) {
        out.add(new Alert("WARNING", "IMPORT_FAILED", "Import " + i.get("source") + " non abouti",
            "Dernier lot au statut " + status + " ; les données déjà importées restent utilisées.",
            "dernier lot d'une source qui n'a pas abouti"));
      }
    }

    for (Map<String, Object> f : freshness) {
      if (Boolean.TRUE.equals(f.get("closedByOperator"))) {
        out.add(new Alert("INFO", "MARKET_CLOSED", f.get("label") + " fermé par l'opérateur",
            "Aucun ordre n'est accepté avant la réouverture.", "décision de l'opérateur"));
      }
      if ("DIRECT".equals(f.get("market"))) {
        if (f.get("lastError") != null) {
          out.add(new Alert("WARNING", "DIRECT_FEED_ERROR", "Flux Direct en erreur", (String) f.get("lastError"),
              "dernière lecture du fournisseur en échec"));
        }
        if ("core".equals(f.get("phase")) && f.get("lastTrade") instanceof String t
            && Duration.between(Instant.parse(t), now).compareTo(DIRECT_STALE) > 0) {
          out.add(new Alert("WARNING", "DIRECT_STALE", "Cours Direct anciens",
              "Dernière transaction lue le " + t + " alors que le marché américain est en séance.",
              "15 min sans transaction pendant la séance"));
        }
      }
      if ("NEWS".equals(f.get("market")) && f.get("ageHours") instanceof Number h
          && h.longValue() > NEWS_STALE.toHours()) {
        out.add(new Alert("INFO", "NEWS_STALE", "Aucune actualité réelle collectée depuis " + h + " h",
            "Les sources ne sont peut-être pas configurées ; le fil garde les actualités déjà collectées.",
            "24 h (collecte toutes les 15 min quand les sources sont configurées)"));
      }
    }
    out.sort(java.util.Comparator.comparingInt(a -> List.of("CRITICAL", "WARNING", "INFO").indexOf(a.level())));
    return out;
  }
}
