package com.pif.api.learning;

import static com.pif.api.learning.LearningRepository.map;

import com.pif.api.data.Db;
import com.pif.api.learning.CommentModerator.Decision;
import com.pif.api.learning.stories.StoryCatalog;
import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiException;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Likes, moderated comments and A/B votes for FinStories. */
@Service
public class StorySocialService {

  private static final int AUTHOR_NAME_MAX = 16;

  private final LearningRepository repo;
  private final TransactionTemplate tx;
  private final Clock clock;
  private final CommentModerator moderator;

  public StorySocialService(
      LearningRepository repo,
      TransactionTemplate tx,
      Clock clock,
      StoryCommentModerator moderator) {
    this.repo = repo;
    this.tx = tx;
    this.clock = clock;
    this.moderator = moderator;
  }

  private void requireStory(String slug) {
    if (StoryCatalog.find(slug) == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "STORY_NOT_FOUND",
          com.pif.api.web.Messages.get("learning.story_not_found"));
    }
  }

  public Map<String, Object> social(AuthUser user, String slug) {
    requireStory(slug);
    return map(
        "likeCount", likeCount(slug),
        "likedByMe", likedByMe(user.id(), slug),
        "comments", listVisibleComments(slug),
        "voteCounts", voteCounts(slug),
        "myVote", myVote(user.id(), slug));
  }

  public Map<String, Object> toggleLike(AuthUser user, String slug) {
    requireStory(slug);
    return tx.execute(status -> {
      Integer existing = repo.jdbc().query(
          "SELECT 1 FROM story_likes WHERE user_id=? AND story_slug=? LIMIT 1",
          (r, n) -> 1, user.id(), slug).stream().findFirst().orElse(null);
      boolean liked;
      if (existing != null) {
        repo.jdbc().update("DELETE FROM story_likes WHERE user_id=? AND story_slug=?", user.id(), slug);
        liked = false;
      } else {
        repo.jdbc().update(
            "INSERT INTO story_likes (id, user_id, story_slug, created_at) VALUES (?,?,?,?)",
            Db.newId(), user.id(), slug, Db.ts(clock.instant()));
        liked = true;
      }
      return map("liked", liked, "likeCount", likeCount(slug));
    });
  }

  public Map<String, Object> addComment(AuthUser user, String slug, String body, String vote) {
    requireStory(slug);
    Decision decision = moderator.moderate(body);
    String status = switch (decision) {
      case BLOCK -> "REMOVED";
      case FLAG -> "FLAGGED";
      case ALLOW -> "VISIBLE";
    };
    if ("REMOVED".equals(status)) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMENT_REJECTED",
          "Ce commentaire a été rejeté car il contient un langage inapproprié.");
    }

    UUID id = Db.newId();
    var now = clock.instant();
    return tx.execute(txStatus -> {
      repo.jdbc().update(
          "INSERT INTO story_comments (id, user_id, story_slug, body, status, vote, created_at, moderated_at) "
              + "VALUES (?,?,?,?,?,?,?,?)",
          id, user.id(), slug, body, status, vote, Db.ts(now), Db.ts(now));

      if ("A".equals(vote) || "B".equals(vote)) {
        applyVoteReflection(user.id(), slug, vote, now);
      }

      if ("FLAGGED".equals(status)) {
        return map(
            "id", id.toString(),
            "status", "FLAGGED",
            "message",
            "Votre commentaire est en cours de modération et n'apparaîtra pas tant qu'il n'est pas validé.");
      }

      return map(
          "id", id.toString(),
          "body", body,
          "vote", vote,
          "createdAt", Db.iso(now),
          "authorFirstName", truncateName(user.user().firstName()),
          "status", "VISIBLE");
    });
  }

  public Map<String, Object> comments(AuthUser user, String slug) {
    requireStory(slug);
    return map("comments", listVisibleComments(slug));
  }

  /**
   * Batch like / visible-comment counts for feed badges.
   * @return map slug → {@code [likeCount, commentCount]}
   */
  public Map<String, long[]> socialCounts(List<String> slugs) {
    Map<String, long[]> out = new LinkedHashMap<>();
    for (String slug : slugs) out.put(slug, new long[] {0L, 0L});
    if (slugs.isEmpty()) return out;

    String placeholders = String.join(",", slugs.stream().map(s -> "?").toList());
    Object[] args = slugs.toArray();

    repo.jdbc().query(
        "SELECT story_slug, COUNT(*) AS c FROM story_likes WHERE story_slug IN (" + placeholders
            + ") GROUP BY story_slug",
        (r, n) -> {
          long[] counts = out.get(r.getString("story_slug"));
          if (counts != null) counts[0] = r.getLong("c");
          return null;
        },
        args);

    repo.jdbc().query(
        "SELECT story_slug, COUNT(*) AS c FROM story_comments WHERE status='VISIBLE' AND story_slug IN ("
            + placeholders + ") GROUP BY story_slug",
        (r, n) -> {
          long[] counts = out.get(r.getString("story_slug"));
          if (counts != null) counts[1] = r.getLong("c");
          return null;
        },
        args);
    return out;
  }

  /** Updates reflection without touching playback position (ProgressUpdate path). */
  private void applyVoteReflection(UUID userId, String slug, String vote, java.time.Instant now) {
    String reflection = "A".equals(vote) ? "WOULD_CHOOSE_A" : "WOULD_CHOOSE_B";
    int updated = repo.jdbc().update(
        "UPDATE story_progress SET reflection=?, updated_at=? WHERE user_id=? AND story_slug=?",
        reflection, Db.ts(now), userId, slug);
    if (updated > 0) return;

    var story = StoryCatalog.find(slug);
    String sceneId = story.scenes().isEmpty() ? null : story.scenes().getFirst().id();
    repo.jdbc().update(
        "INSERT INTO story_progress (id,user_id,story_slug,story_version,position_ms,scene_id,completed,"
            + "completed_at,completed_version,reflection,updated_at,created_at) "
            + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
        Db.newId(), userId, slug, story.version(), 0, sceneId, false, null, null,
        reflection, Db.ts(now), Db.ts(now));
  }

  private long likeCount(String slug) {
    Long n = repo.jdbc().queryForObject(
        "SELECT COUNT(*) FROM story_likes WHERE story_slug=?", Long.class, slug);
    return n == null ? 0L : n;
  }

  private boolean likedByMe(UUID userId, String slug) {
    Integer row = repo.jdbc().query(
        "SELECT 1 FROM story_likes WHERE user_id=? AND story_slug=? LIMIT 1",
        (r, n) -> 1, userId, slug).stream().findFirst().orElse(null);
    return row != null;
  }

  private List<Map<String, Object>> listVisibleComments(String slug) {
    return repo.jdbc().query(
        "SELECT c.id, c.body, c.vote, c.created_at, u.first_name "
            + "FROM story_comments c JOIN users u ON u.id = c.user_id "
            + "WHERE c.story_slug=? AND c.status='VISIBLE' "
            + "ORDER BY c.created_at DESC",
        (r, n) -> map(
            "id", Db.uuid(r, "id").toString(),
            "body", r.getString("body"),
            "vote", r.getString("vote"),
            "createdAt", Db.iso(Db.instant(r, "created_at")),
            "authorFirstName", truncateName(r.getString("first_name"))),
        slug);
  }

  private Map<String, Integer> voteCounts(String slug) {
    int a = 0;
    int b = 0;
    List<Map<String, Object>> rows = repo.jdbc().query(
        "SELECT vote, COUNT(*) AS c FROM story_comments "
            + "WHERE story_slug=? AND vote IS NOT NULL AND status <> 'REMOVED' "
            + "GROUP BY vote",
        (r, n) -> map("vote", r.getString("vote"), "c", r.getInt("c")),
        slug);
    for (Map<String, Object> row : rows) {
      if ("A".equals(row.get("vote"))) a = (Integer) row.get("c");
      if ("B".equals(row.get("vote"))) b = (Integer) row.get("c");
    }
    Map<String, Integer> counts = new LinkedHashMap<>();
    counts.put("A", a);
    counts.put("B", b);
    return counts;
  }

  private String myVote(UUID userId, String slug) {
    List<String> votes = repo.jdbc().query(
        "SELECT vote FROM story_comments WHERE user_id=? AND story_slug=? AND vote IS NOT NULL "
            + "AND status <> 'REMOVED' ORDER BY created_at DESC LIMIT 1",
        (r, n) -> r.getString("vote"), userId, slug);
    if (!votes.isEmpty()) return votes.getFirst();

    List<String> reflections = repo.jdbc().query(
        "SELECT reflection FROM story_progress WHERE user_id=? AND story_slug=?",
        (r, n) -> r.getString("reflection"), userId, slug);
    if (reflections.isEmpty() || reflections.getFirst() == null) return null;
    return switch (reflections.getFirst()) {
      case "WOULD_CHOOSE_A" -> "A";
      case "WOULD_CHOOSE_B" -> "B";
      default -> null;
    };
  }

  static String truncateName(String firstName) {
    if (firstName == null || firstName.isBlank()) return "?";
    String trimmed = firstName.trim();
    if (trimmed.length() <= AUTHOR_NAME_MAX) return trimmed;
    return trimmed.substring(0, AUTHOR_NAME_MAX);
  }
}
