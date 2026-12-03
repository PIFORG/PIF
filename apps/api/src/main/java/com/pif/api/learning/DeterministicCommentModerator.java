package com.pif.api.learning;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Fail-closed FR/EN swear denylist with word-boundary-ish matching, case folding and basic leetspeak
 * normalisation. Strong insults → {@link Decision#BLOCK}; milder gros mots → {@link Decision#FLAG}.
 */
@Component
public final class DeterministicCommentModerator implements CommentModerator {

  /** Hard insults / slurs — never shown. */
  private static final List<String> BLOCK_WORDS = List.of(
      "salope", "connard", "connasse", "encule", "enculer", "nique", "niquer", "pute",
      "pd", "fdp", "ntm", "tg", "fuck", "fucking", "fucker", "motherfucker", "shit", "bullshit",
      "asshole", "bitch", "cunt", "dickhead", "retard", "whore");

  /** Milder swears — hidden pending review. */
  private static final List<String> FLAG_WORDS = List.of(
      "putain", "merde", "bordel", "chier", "chiant", "con", "conne", "foutre", "cul",
      "damn", "bastard", "crap");

  private static final List<Pattern> BLOCK = compile(BLOCK_WORDS);
  private static final List<Pattern> FLAG = compile(FLAG_WORDS);

  @Override
  public Decision moderate(String body) {
    if (body == null || body.isBlank()) return Decision.ALLOW;
    String normalized = normalize(body);
    for (Pattern p : BLOCK) {
      if (p.matcher(normalized).find()) return Decision.BLOCK;
    }
    for (Pattern p : FLAG) {
      if (p.matcher(normalized).find()) return Decision.FLAG;
    }
    return Decision.ALLOW;
  }

  /** Lowercase, strip accents used in common variants, map basic leetspeak, collapse separators. */
  static String normalize(String raw) {
    String s = raw.toLowerCase(Locale.ROOT);
    s = s.replace('é', 'e').replace('è', 'e').replace('ê', 'e').replace('ë', 'e')
        .replace('à', 'a').replace('â', 'a').replace('ä', 'a')
        .replace('ù', 'u').replace('û', 'u').replace('ü', 'u')
        .replace('ô', 'o').replace('ö', 'o')
        .replace('î', 'i').replace('ï', 'i')
        .replace('ç', 'c');
    StringBuilder out = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '*') continue; // f*ck → fck is imperfect; punctuation pass below also helps f.u.c.k
      out.append(switch (c) {
        case '0' -> 'o';
        case '1' -> 'i';
        case '3' -> 'e';
        case '4' -> 'a';
        case '5' -> 's';
        case '7' -> 't';
        case '@' -> 'a';
        case '$' -> 's';
        default -> c;
      });
    }
    // Drop punctuation that often splits swears (f.u.c.k / m-e-r-d-e) while keeping spaces as boundaries.
    return out.toString().replaceAll("[._\\-/'\"!?;:]+", "");
  }

  private static List<Pattern> compile(List<String> words) {
    return words.stream()
        .map(DeterministicCommentModerator::normalize)
        .map(w -> Pattern.compile("(?<![a-z0-9])" + Pattern.quote(w) + "(?![a-z0-9])"))
        .toList();
  }
}
