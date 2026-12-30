package com.pif.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * No real secret in what would be pushed. Reads the secrets of {@code backend/.env} and looks for them in every file
 * Git would take (tracked, or new and not ignored). Failure messages name the key and the file, never the value.
 */
class SecretsInRepositoryTest {

  private static final List<String> KEYS = List.of("JWT_ACCESS_SECRET", "AUTH_TOKEN_PEPPER", "AUTH_IP_HASH_PEPPER",
      "MFA_ENCRYPTION_KEY", "BANK_ADVICE_HMAC_KEY", "BANK_LEDGER_KEY", "SMTP_PASS", "NEWS_FINNHUB_KEY", "NEWS_MARKETAUX_KEY", "ALPACA_API_KEY_ID",
      "ALPACA_API_SECRET_KEY");

  private static Path repository() {
    Path here = Path.of("").toAbsolutePath();
    return here.getFileName().toString().equals("backend") ? here.getParent() : here;
  }

  private static List<String> git(Path repo, String... args) throws Exception {
    List<String> command = new ArrayList<>(List.of("git", "-C", repo.toString()));
    command.addAll(List.of(args));
    Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    p.waitFor(60, TimeUnit.SECONDS);
    return p.exitValue() == 0 ? List.of(out.split("\0")) : null;
  }

  private static Map<String, String> secrets(Path env) throws IOException {
    Map<String, String> all = new LinkedHashMap<>();
    for (String line : Files.readAllLines(env)) {
      int eq = line.indexOf('=');
      if (line.isBlank() || line.startsWith("#") || eq < 0) continue;
      all.put(line.substring(0, eq).strip(), line.substring(eq + 1).strip());
    }
    Map<String, String> found = new LinkedHashMap<>();
    for (String k : KEYS) {
      String v = all.getOrDefault(k, "");
      if (v.length() >= 8) found.put(k, v);
    }
    String url = all.getOrDefault("DATABASE_URL", "");
    if (!url.isBlank()) {
      String info = URI.create(url).getUserInfo();
      if (info != null && info.contains(":")) {
        String pw = URLDecoder.decode(info.split(":", 2)[1], StandardCharsets.UTF_8);
        found.put("DATABASE_URL (mot de passe)", ":" + pw + "@");
      }
    }
    return found;
  }

  @Test
  void noRealSecretInWhatGitWouldTake() throws Exception {
    Path repo = repository();
    Path env = repo.resolve("backend/.env");
    Assumptions.assumeTrue(Files.exists(env), "pas de backend/.env : test ignoré");
    List<String> files = git(repo, "ls-files", "-co", "--exclude-standard", "-z");
    Assumptions.assumeTrue(files != null, "pas de dépôt Git : test ignoré");
    Map<String, String> secrets = secrets(env);

    List<String> leaks = new ArrayList<>();
    int read = 0;
    for (String name : files) {
      if (name.isBlank()) continue;
      Path f = repo.resolve(name);
      if (!Files.isRegularFile(f) || Files.size(f) > 5_000_000) continue;
      String text = new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1);
      read++;
      secrets.forEach((k, v) -> {
        if (text.contains(v)) leaks.add(k + " -> " + name);
      });
    }
    assertTrue(read > 100, "le balayage doit lire le dépôt (" + read + " fichiers)");
    assertTrue(leaks.isEmpty(), "secrets trouvés dans des fichiers suivis par Git : " + leaks);
  }

  @Test
  void theSecretFilesAndBackupsAreIgnored() throws Exception {
    Path repo = repository();
    for (String path : List.of("backend/.env", "frontend/.env", ".env", "backups/base.dump")) {
      List<String> out = git(repo, "check-ignore", "-q", path);
      Assumptions.assumeTrue(out != null || Files.exists(repo.resolve(".git")), "pas de dépôt Git : test ignoré");
      assertEquals(true, out != null, path + " doit être ignoré par Git");
    }
  }
}
