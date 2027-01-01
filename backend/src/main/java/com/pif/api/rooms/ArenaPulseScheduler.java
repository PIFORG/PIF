package com.pif.api.rooms;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Keeps Arena rooms alive: a perturbation lands while the session is active. */
@Component
public class ArenaPulseScheduler {

  private final MarketRoomsService rooms;

  public ArenaPulseScheduler(MarketRoomsService rooms) {
    this.rooms = rooms;
  }

  @Scheduled(fixedDelayString = "${ARENA_PULSE_MS:8000}", initialDelayString = "${ARENA_PULSE_INITIAL_MS:8000}")
  public void pulse() {
    rooms.pulseArenas();
  }
}
