package com.pif.api.rooms;

import java.util.Map;
import java.util.UUID;

/**
 * Future hook for a learned Behavior-DNA / forecast model.
 * Current implementation uses {@link ForecastScenarioBuilder} (procedural).
 */
public interface ForecastModelPort {

  /** @return null to fall back to procedural generation */
  Map<String, Object> maybeGenerate(UUID userId, Map<String, Object> profileSnapshot, String sessionSalt);

  /** No-op port — always defer to procedural builder. */
  final class Noop implements ForecastModelPort {
    @Override
    public Map<String, Object> maybeGenerate(UUID userId, Map<String, Object> profileSnapshot, String sessionSalt) {
      return null;
    }
  }
}
