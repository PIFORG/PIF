package com.pif.api.echo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pif.api.web.ApiException;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EchoVoiceTest {

  private static final String HEALTH = "{\"tts\":\"xtts-v2\",\"stt\":\"whisper-small\",\"device\":\"cuda\","
      + "\"voices\":[{\"id\":\"ana\",\"label\":\"Ana\",\"gender\":\"F\"},{\"id\":\"damien\",\"label\":\"Damien\",\"gender\":\"M\"}]}";

  private record Call(String url, String contentType, byte[] body) {}

  private final List<Call> calls = new ArrayList<>();

  /** A clock the test moves forward. */
  private static final class Moving extends Clock {
    Instant now = Instant.parse("2026-12-26T12:00:00Z");

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  private final Moving clock = new Moving();

  /** A fake voice service: /health and /transcribe answer whole, /speak streams 3 bytes of audio. */
  private EchoVoice voice(int speakStatus, String transcript) {
    return new EchoVoice("http://127.0.0.1:3010", new EchoVoice.Transport() {
      @Override
      public EchoVoice.Reply call(String url, String type, byte[] body) {
        calls.add(new Call(url, type, body));
        if (url.endsWith("/health")) return new EchoVoice.Reply(200, HEALTH.getBytes(StandardCharsets.UTF_8));
        return new EchoVoice.Reply(200, ("{\"text\":\"" + transcript + "\"}").getBytes(StandardCharsets.UTF_8));
      }

      @Override
      public EchoVoice.Streamed open(String url, String type, byte[] body) {
        calls.add(new Call(url, type, body));
        Map<String, String> headers = speakStatus == 200
            ? Map.of("x-sample-rate", "24000", "x-spoken-chars", "42") : Map.of();
        return new EchoVoice.Streamed(speakStatus, headers, new ByteArrayInputStream(new byte[] {1, 2, 3}));
      }
    }, clock);
  }

  private static EchoVoice down(Clock clock) {
    return new EchoVoice("http://127.0.0.1:3010", new EchoVoice.Transport() {
      @Override
      public EchoVoice.Reply call(String url, String type, byte[] body) {
        return new EchoVoice.Reply(599, null);
      }

      @Override
      public EchoVoice.Streamed open(String url, String type, byte[] body) {
        return new EchoVoice.Streamed(599, Map.of(), null);
      }
    }, clock);
  }

  private static byte[] wav(double seconds, int sampleRate, int channels) {
    int data = (int) (seconds * sampleRate * 2 * channels);
    ByteBuffer b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN);
    b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + data).put("WAVE".getBytes(StandardCharsets.US_ASCII))
        .put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) channels)
        .putInt(sampleRate).putInt(sampleRate * 2 * channels).putShort((short) (2 * channels)).putShort((short) 16)
        .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(data);
    return b.array();
  }

  private static String code(Throwable t) {
    return ((ApiException) t).errorCode();
  }

  @Test
  void theVoicesComeFromTheLocalServiceAndStayOnTheLoopback() throws Exception {
    EchoVoice v = voice(200, "");
    assertThat(v.status()).containsEntry("available", true).containsEntry("dictation", true)
        .containsEntry("model", "xtts-v2").containsEntry("defaultVoice", "ana");
    EchoVoice.Speech speech = v.speak("Bonjour", null, 0);
    assertThat(speech.sampleRate()).isEqualTo(24_000);
    assertThat(speech.spokenChars()).isEqualTo(42);
    assertThat(speech.audio().readAllBytes()).containsExactly(1, 2, 3);
    assertThat(calls).allSatisfy(c -> assertThat(c.url()).startsWith("http://127.0.0.1:3010/"));
    String sent = new String(calls.getLast().body(), StandardCharsets.UTF_8);
    assertThat(sent).contains("\"text\":\"Bonjour\"").contains("\"voice\":\"ana\"").contains("\"rate\":0");
  }

  @Test
  void onlyTheOfferedVoicesAndRatesAreSent() {
    EchoVoice v = voice(200, "");
    assertThatThrownBy(() -> v.speak("Bonjour", "inconnue", 0)).satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_INVALID"));
    assertThatThrownBy(() -> v.speak("Bonjour", null, 21)).satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_INVALID"));
    assertThatThrownBy(() -> v.speak("x".repeat(1_001), null, 0)).satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_INVALID"));
    assertThatThrownBy(() -> v.speak("   ", null, 0)).satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_INVALID"));
    assertThat(calls).noneMatch(c -> c.url().endsWith("/speak"));
  }

  @Test
  void withoutTheServiceTheBrowserVoiceTakesOver() {
    EchoVoice v = down(clock);
    assertThat(v.status()).containsEntry("available", false).containsEntry("dictation", false);
    assertThatThrownBy(() -> v.speak("Bonjour", null, 0)).satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_UNAVAILABLE"));
  }

  @Test
  void healthIsReadAtMostEveryThirtySeconds() {
    EchoVoice v = voice(200, "");
    v.status();
    v.status();
    clock.now = clock.now.plus(Duration.ofSeconds(29));
    v.status();
    assertThat(calls).hasSize(1);
    clock.now = clock.now.plus(Duration.ofSeconds(2));
    v.status();
    assertThat(calls).hasSize(2);
  }

  @Test
  void aNewAnswerCutsTheSamePlayersSpeechOnly() throws Exception {
    List<boolean[]> closed = new ArrayList<>();
    EchoVoice v = new EchoVoice("http://127.0.0.1:3010", new EchoVoice.Transport() {
      @Override
      public EchoVoice.Reply call(String url, String type, byte[] body) {
        return new EchoVoice.Reply(200, HEALTH.getBytes(StandardCharsets.UTF_8));
      }

      @Override
      public EchoVoice.Streamed open(String url, String type, byte[] body) {
        boolean[] flag = {false};
        closed.add(flag);
        return new EchoVoice.Streamed(200, Map.of("x-sample-rate", "24000", "x-spoken-chars", "7"),
            new ByteArrayInputStream(new byte[] {1}) {
              @Override
              public void close() {
                flag[0] = true;
              }
            });
      }
    }, clock);
    java.util.UUID alice = java.util.UUID.randomUUID();
    java.util.UUID bob = java.util.UUID.randomUUID();
    v.speak(alice, "Première réponse", null, 0);
    v.speak(bob, "Réponse de Bob", null, 0);
    v.speak(alice, "Deuxième réponse", null, 0);
    assertThat(closed.get(0)[0]).as("Alice's first answer is cut").isTrue();
    assertThat(closed.get(1)[0]).as("Bob's answer goes on").isFalse();
    assertThat(closed.get(2)[0]).isFalse();
  }

  @Test
  void aStreamWithoutItsSampleRateIsRefused() {
    EchoVoice v = new EchoVoice("http://127.0.0.1:3010", new EchoVoice.Transport() {
      @Override
      public EchoVoice.Reply call(String url, String type, byte[] body) {
        return new EchoVoice.Reply(200, HEALTH.getBytes(StandardCharsets.UTF_8));
      }

      @Override
      public EchoVoice.Streamed open(String url, String type, byte[] body) {
        return new EchoVoice.Streamed(200, Map.of("x-sample-rate", "abc"), new ByteArrayInputStream(new byte[0]));
      }
    }, clock);
    assertThatThrownBy(() -> v.speak("Bonjour", null, 0))
        .satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_PROVIDER_ERROR"));
  }

  @Test
  void aServiceFailureIsReportedWithoutTheText() {
    EchoVoice v = voice(500, "");
    assertThatThrownBy(() -> v.speak("Mon portefeuille vaut 10 000 DT", null, 0))
        .satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_PROVIDER_ERROR"))
        .satisfies(t -> assertThat(t.getMessage()).doesNotContain("10 000"));
  }

  @Test
  void dictationAcceptsOnlyShortPcmWav() {
    EchoVoice v = voice(200, "Quelle est ma VaR ?");
    assertThat(v.transcribe(wav(2.5, 16_000, 1))).isEqualTo("Quelle est ma VaR ?");
    assertThat(calls.getLast().contentType()).isEqualTo("audio/wav");
    assertThat(EchoVoice.wavSeconds(wav(2.5, 16_000, 1))).isEqualTo(3);
    int before = calls.size();
    assertThatThrownBy(() -> v.transcribe(wav(2, 44_100, 1))).satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_INVALID"));
    assertThatThrownBy(() -> v.transcribe(wav(2, 16_000, 2))).satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_INVALID"));
    assertThatThrownBy(() -> v.transcribe(wav(61, 16_000, 1))).satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_INVALID"));
    assertThatThrownBy(() -> v.transcribe("pas un wav".getBytes(StandardCharsets.UTF_8)))
        .satisfies(t -> assertThat(code(t)).isEqualTo("VOICE_INVALID"));
    assertThat(calls).hasSize(before);
  }
}
