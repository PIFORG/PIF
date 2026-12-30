package com.pif.api.echo;

import com.pif.api.web.ApiException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Finboursa's voice: a neural voice and Whisper dictation computed by the local voice service
 * ({@code voice-service/}, on 127.0.0.1), called by this server only.
 *
 * <p>Security by design: nothing leaves the machine, there is no key and no third party. The browser only talks to
 * this API (players signed in); the voice service listens on the loopback address only. Requests are bounded here
 * before anything is sent (text length, offered voices and rates, audio format and length), and no text is logged.
 * The speech is relayed as it is computed (raw PCM), so the player starts about 2 s after the request. When the voice
 * service is not running, the browser's voice takes over.
 */
@Service
public class EchoVoice {

  private static final Logger log = LoggerFactory.getLogger(EchoVoice.class);

  /** One voice offered to the player, as the voice service declares it. */
  public record Voice(String id, String label, String gender) {}

  /** Longest text read in one request (an answer is cut at 600 characters by the panel). */
  static final int MAX_TEXT = 1_000;
  /** Speaking rate offered: ±20 % around the voice's natural rate. */
  static final int MAX_RATE = 20;
  /** Dictation: 16 kHz mono 16-bit PCM, 60 s at most. */
  static final int SAMPLE_RATE = 16_000;
  static final int BYTES_PER_SECOND = SAMPLE_RATE * 2;
  static final int MAX_AUDIO_SECONDS = 60;
  static final int MAX_AUDIO_BYTES = 44 + MAX_AUDIO_SECONDS * BYTES_PER_SECOND;
  /** How long the voice service's answer to /health is trusted. */
  private static final Duration HEALTH_TTL = Duration.ofSeconds(30);

  /** The voice service's answer, read whole. */
  public record Reply(int status, byte[] body) {}

  /** The voice service's answer, still streaming (the caller closes {@code body}). */
  public record Streamed(int status, Map<String, String> headers, java.io.InputStream body) {}

  /** HTTP calls to the voice service (replaced in tests); {@code body} null means GET. */
  public interface Transport {
    Reply call(String url, String contentType, byte[] body);

    Streamed open(String url, String contentType, byte[] body);
  }

  /** Speech being computed: raw 16-bit PCM, mono, at {@code sampleRate}; the caller closes {@code audio}. */
  public record Speech(int sampleRate, int spokenChars, java.io.InputStream audio) {}

  /** What /health declared: model names, device and voices. */
  record Health(boolean up, String tts, String stt, String device, List<Voice> voices) {
    static final Health DOWN = new Health(false, null, null, null, List.of());
  }

  private final String baseUrl;
  private final Transport transport;
  private final Clock clock;
  private final ObjectMapper json = new ObjectMapper();
  /** The speech still streaming for each player (at most one). */
  private final Map<java.util.UUID, java.io.InputStream> streaming = new java.util.concurrent.ConcurrentHashMap<>();
  private Health health = Health.DOWN;
  private Instant healthReadAt;

  @Autowired
  public EchoVoice(@Value("${VOICE_SERVICE_PORT:3010}") int port, Clock clock) {
    // loopback only, whatever the configuration says: the voice never travels over the network
    this("http://127.0.0.1:" + port, http(), clock);
  }

  EchoVoice(String baseUrl, Transport transport, Clock clock) {
    this.baseUrl = baseUrl;
    this.transport = transport;
    this.clock = clock;
  }

  /** The voice service's /health, read again after {@link #HEALTH_TTL}. */
  synchronized Health health() {
    Instant now = clock.instant();
    if (healthReadAt != null && now.isBefore(healthReadAt.plus(HEALTH_TTL))) return health;
    healthReadAt = now;
    Reply reply = transport.call(baseUrl + "/health", null, null);
    if (reply.status() != 200 || reply.body() == null) {
      health = Health.DOWN;
      return health;
    }
    try {
      JsonNode node = json.readTree(reply.body());
      List<Voice> voices = new ArrayList<>();
      for (JsonNode v : node.path("voices")) {
        voices.add(new Voice(v.path("id").asString(""), v.path("label").asString(""), v.path("gender").asString("")));
      }
      voices.removeIf(v -> v.id().isBlank());
      health = new Health(!voices.isEmpty(), node.path("tts").asString(null), node.path("stt").asString(null),
          node.path("device").asString(null), List.copyOf(voices));
    } catch (RuntimeException e) {
      health = Health.DOWN;
    }
    return health;
  }

  /** What the panel needs to offer the neural voice. */
  public Map<String, Object> status() {
    Health h = health();
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("available", h.up());
    m.put("dictation", h.up() && h.stt() != null);
    m.put("provider", "Service vocal local");
    m.put("model", h.tts());
    m.put("dictationModel", h.stt());
    m.put("device", h.device());
    m.put("voices", h.voices());
    m.put("defaultVoice", h.voices().isEmpty() ? null : h.voices().getFirst().id());
    m.put("maxRate", MAX_RATE);
    m.put("maxAudioSeconds", MAX_AUDIO_SECONDS);
    return m;
  }

  /**
   * Starts reading {@code text} with {@code voiceId} at {@code rate} % (0 = natural): the audio arrives as it is
   * computed, so the player starts about 2 s later instead of waiting for the whole answer.
   */
  public Speech speak(String text, String voiceId, int rate) {
    return speak(null, text, voiceId, rate);
  }

  /**
   * Same, for one player: a new answer for this player cuts the speech still streaming for them, so the voice service
   * stops computing it at once instead of noticing the hang-up a few seconds later.
   */
  public Speech speak(java.util.UUID player, String text, String voiceId, int rate) {
    String clean = text == null ? "" : text.replaceAll("\\s+", " ").trim();
    if (clean.isEmpty()) throw invalid("Le texte à lire est vide.");
    if (clean.length() > MAX_TEXT) throw invalid("Le texte à lire dépasse " + MAX_TEXT + " caractères.");
    if (Math.abs(rate) > MAX_RATE) throw invalid("Le débit doit rester entre -" + MAX_RATE + " % et +" + MAX_RATE + " %.");
    Health h = requireUp();
    String voice = voiceId == null || voiceId.isBlank() ? h.voices().getFirst().id() : voiceId;
    if (h.voices().stream().noneMatch(v -> v.id().equals(voice))) throw invalid("Voix inconnue.");
    if (player != null) closeQuietly(streaming.remove(player));
    Map<String, Object> body = Map.of("text", clean, "voice", voice, "rate", rate);
    Streamed reply = transport.open(baseUrl + "/speak", "application/json", json.writeValueAsBytes(body));
    int sampleRate = header(reply, "x-sample-rate");
    int spokenChars = header(reply, "x-spoken-chars");
    if (reply.status() != 200 || reply.body() == null || sampleRate < 8_000 || sampleRate > 48_000 || spokenChars < 1) {
      closeQuietly(reply.body());
      throw provider(reply.status());
    }
    if (player == null) return new Speech(sampleRate, spokenChars, reply.body());
    java.io.InputStream audio = new java.io.FilterInputStream(reply.body()) {
      @Override
      public void close() throws java.io.IOException {
        streaming.remove(player, this);
        super.close();
      }
    };
    closeQuietly(streaming.put(player, audio));
    return new Speech(sampleRate, spokenChars, audio);
  }

  private static int header(Streamed reply, String name) {
    try {
      return Integer.parseInt(reply.headers().getOrDefault(name, "").trim());
    } catch (NumberFormatException e) {
      return -1;
    }
  }

  private static void closeQuietly(java.io.InputStream in) {
    if (in == null) return;
    try {
      in.close();
    } catch (java.io.IOException ignored) {
      // nothing more to do
    }
  }

  /** The French text of a recorded question (16 kHz mono 16-bit PCM WAV, at most 60 s); empty when nothing heard. */
  public String transcribe(byte[] wav) {
    wavSeconds(wav);
    Health h = requireUp();
    if (h.stt() == null) throw unavailable();
    Reply reply = transport.call(baseUrl + "/transcribe", "audio/wav", wav);
    if (reply.status() != 200 || reply.body() == null) throw provider(reply.status());
    try {
      return json.readTree(reply.body()).path("text").asString("").trim();
    } catch (RuntimeException e) {
      throw provider(reply.status());
    }
  }

  /** Whole seconds of a valid WAV (rounded up); refuses anything but 16 kHz mono 16-bit PCM of at most 60 s. */
  static int wavSeconds(byte[] wav) {
    if (wav == null || wav.length < 44 + BYTES_PER_SECOND / 10) throw invalid("Enregistrement trop court.");
    if (wav.length > MAX_AUDIO_BYTES) throw invalid("Enregistrement trop long : " + MAX_AUDIO_SECONDS + " s au plus.");
    ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
    boolean header = "RIFF".equals(new String(wav, 0, 4, StandardCharsets.US_ASCII))
        && "WAVE".equals(new String(wav, 8, 4, StandardCharsets.US_ASCII))
        && "fmt ".equals(new String(wav, 12, 4, StandardCharsets.US_ASCII));
    if (!header || b.getShort(20) != 1 || b.getShort(22) != 1 || b.getInt(24) != SAMPLE_RATE || b.getShort(34) != 16) {
      throw invalid("Format audio attendu : WAV PCM 16 kHz, mono, 16 bits.");
    }
    return (int) Math.ceil((wav.length - 44) / (double) BYTES_PER_SECOND);
  }

  private Health requireUp() {
    Health h = health();
    if (!h.up()) throw unavailable();
    return h;
  }

  private static ApiException unavailable() {
    return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "VOICE_UNAVAILABLE",
        "Le service vocal local n'est pas lancé : voix du navigateur.");
  }

  private static ApiException invalid(String message) {
    return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "VOICE_INVALID", message);
  }

  private ApiException provider(int status) {
    log.warn("Voix Finboursa : le service vocal local a répondu {}.", status);
    synchronized (this) {
      healthReadAt = null; // read /health again at the next request
    }
    return new ApiException(HttpStatus.BAD_GATEWAY, "VOICE_PROVIDER_ERROR",
        "Le service vocal local ne répond pas (" + status + ") : voix du navigateur.");
  }

  private static Transport http() {
    HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    return new Transport() {
      @Override
      public Reply call(String url, String contentType, byte[] body) {
        try {
          HttpResponse<byte[]> r = client.send(request(url, contentType, body), HttpResponse.BodyHandlers.ofByteArray());
          return new Reply(r.statusCode(), r.body());
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          return new Reply(599, null);
        } catch (java.io.IOException e) {
          return new Reply(599, null);
        }
      }

      @Override
      public Streamed open(String url, String contentType, byte[] body) {
        try {
          HttpResponse<java.io.InputStream> r =
              client.send(request(url, contentType, body), HttpResponse.BodyHandlers.ofInputStream());
          Map<String, String> headers = new LinkedHashMap<>();
          r.headers().map().forEach((k, v) -> headers.put(k.toLowerCase(java.util.Locale.ROOT), v.getFirst()));
          return new Streamed(r.statusCode(), headers, r.body());
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          return new Streamed(599, Map.of(), null);
        } catch (java.io.IOException e) {
          return new Streamed(599, Map.of(), null);
        }
      }

      private HttpRequest request(String url, String contentType, byte[] body) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
            .timeout(body == null ? Duration.ofSeconds(3) : Duration.ofSeconds(60));
        if (body == null) return b.GET().build();
        return b.header("Content-Type", contentType).POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
      }
    };
  }
}
