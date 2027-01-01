package com.pif.api.echo;

import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiException;
import com.pif.api.web.JsonBodyCache;
import com.pif.api.web.RouteAnnotations.Roles;
import com.pif.api.web.RouteAnnotations.Throttle;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/** Finboursa's neural voice and dictation, relayed to the local voice service (loopback only). INVESTOR only. */
@RestController
@RequestMapping("/echo/voice")
@Roles("INVESTOR")
@Tag(name = "Finboursa")
public class EchoVoiceController {

  private final EchoVoice voice;
  private final ObjectMapper mapper;

  public EchoVoiceController(EchoVoice voice, ObjectMapper mapper) {
    this.voice = voice;
    this.mapper = mapper;
  }

  @GetMapping
  @Throttle(limit = 60, ttlSeconds = 60)
  @Operation(summary = "Voix neuronale disponible et voix proposées")
  public Map<String, Object> status(HttpServletRequest req) {
    AuthUser.from(req);
    return voice.status();
  }

  @PostMapping("/speak")
  @Throttle(limit = 40, ttlSeconds = 60)
  @Operation(summary = "Lire un texte avec la voix neuronale (PCM 16 bits mono, envoyé au fil du calcul)")
  public void speak(HttpServletRequest req, HttpServletResponse res) throws IOException {
    AuthUser user = AuthUser.from(req);
    Map<String, Object> body = JsonBodyCache.get(req, mapper);
    Object text = body.get("text");
    Object voiceId = body.get("voice");
    Object rate = body.get("rate");
    if (!(text instanceof String t)) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Texte attendu.");
    int r = rate instanceof Number n ? n.intValue() : 0;
    EchoVoice.Speech speech = voice.speak(user.id(), t, voiceId instanceof String v ? v : null, r);
    try (InputStream in = speech.audio()) {
      res.setStatus(200);
      res.setContentType("audio/L16");
      res.setHeader("Cache-Control", "no-store");
      res.setHeader("X-Sample-Rate", String.valueOf(speech.sampleRate()));
      res.setHeader("X-Spoken-Chars", String.valueOf(speech.spokenChars()));
      res.setHeader("Access-Control-Expose-Headers", "X-Sample-Rate, X-Spoken-Chars");
      OutputStream out = res.getOutputStream();
      byte[] buffer = new byte[8_192];
      int n;
      while ((n = in.read(buffer)) > 0) {
        out.write(buffer, 0, n);
        out.flush(); // each piece reaches the player as soon as it is computed
      }
    } catch (IOException cut) {
      // the player stopped the answer (the copy fails) or asked a new one (the stream was cut): either way the
      // stream to the voice service is closed, and it stops computing
    }
  }

  @PostMapping("/transcribe")
  @Throttle(limit = 20, ttlSeconds = 60)
  @Operation(summary = "Transcrire une question dictée (WAV PCM 16 kHz mono, 60 s au plus)")
  public Map<String, Object> transcribe(HttpServletRequest req) throws IOException {
    AuthUser.from(req);
    String type = req.getContentType();
    if (type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("audio/wav")) {
      throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "VOICE_INVALID", "Audio WAV attendu.");
    }
    byte[] wav;
    try (InputStream in = req.getInputStream()) {
      wav = in.readNBytes(EchoVoice.MAX_AUDIO_BYTES + 1);
    }
    return Map.of("text", voice.transcribe(wav));
  }
}
