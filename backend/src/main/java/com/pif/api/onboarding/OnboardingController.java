package com.pif.api.onboarding;

import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiException;
import com.pif.api.web.JsonBodyCache;
import com.pif.api.web.RouteAnnotations.Throttle;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/onboarding")
@Throttle(limit = 120, ttlSeconds = 60)
@Tag(name = "Onboarding diagnostic")
public class OnboardingController {
  private final OnboardingService onboarding;
  private final ObjectMapper mapper;

  public OnboardingController(OnboardingService onboarding, ObjectMapper mapper) {
    this.onboarding = onboarding;
    this.mapper = mapper;
  }

  @GetMapping
  @Operation(summary = "Diagnostic state", description = "Status, initial and current level, active assessment, history.")
  public Map<String, Object> overview(HttpServletRequest req) {
    return onboarding.overview(AuthUser.from(req));
  }

  @PostMapping("/assessments")
  @Operation(summary = "Start or resume", description = "Returns the assessment in progress if there is one.")
  public Map<String, Object> start(HttpServletRequest req) {
    Object method = JsonBodyCache.get(req, mapper).get("method");
    return onboarding.start(AuthUser.from(req), method instanceof String m ? m : "");
  }

  @GetMapping("/assessments/{id}")
  @Operation(summary = "Current step or result")
  public Map<String, Object> get(HttpServletRequest req, @PathVariable("id") UUID id) {
    return onboarding.get(AuthUser.from(req), id);
  }

  @PostMapping("/assessments/{id}/answers")
  @Operation(summary = "Answer the current step", description = "Choices only; the score is computed by the server. "
      + "Replaying the same idempotencyKey has no effect.")
  @SuppressWarnings("unchecked")
  public Map<String, Object> answer(HttpServletRequest req, @PathVariable("id") UUID id) {
    Map<String, Object> body = JsonBodyCache.get(req, mapper);
    if (!(body.get("stepIndex") instanceof Integer step) || !(body.get("payload") instanceof Map<?, ?> payload)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "stepIndex et payload sont requis.");
    }
    Object key = body.get("idempotencyKey");
    return onboarding.answer(AuthUser.from(req), id, step, (Map<String, Object>) payload,
        key instanceof String k ? k : null);
  }

  @PostMapping("/assessments/{id}/abandon")
  @Operation(summary = "Abandon the assessment in progress")
  public Map<String, Object> abandon(HttpServletRequest req, @PathVariable("id") UUID id) {
    return onboarding.abandon(AuthUser.from(req), id);
  }

  @PostMapping("/defer")
  @Operation(summary = "Later", description = "Stops the redirection to the diagnostic; it stays available.")
  public Map<String, Object> defer(HttpServletRequest req) {
    return onboarding.defer(AuthUser.from(req));
  }
}
