package com.pif.api.actuarial;

import com.pif.api.actuarial.PumpEvents.Dataset;
import com.pif.api.actuarial.PumpEvents.Event;
import com.pif.api.web.ApiException;
import com.pif.api.web.JsonBodyCache;
import com.pif.api.web.RouteAnnotations.Throttle;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/**
 * Market Integrity tab of the Actuarial Lab: real pump-and-dump events, CUSUM monitoring, loss distribution. Reads the
 * local event file only; writes nothing and reads no portfolio, balance or order.
 */
@RestController
@RequestMapping("/actuarial/integrity")
@Throttle(limit = 60, ttlSeconds = 60)
@Tag(name = "Actuarial Lab")
public class MarketIntegrityController {

  private static final Set<String> SIMULATE_KEYS =
      Set.of("exposure", "horizonMonths", "simulations", "confidence", "seed", "lambda");
  private static final long TIMEOUT_NANOS = 20_000_000_000L;

  private final PumpEvents events;
  private final ObjectMapper mapper;
  private volatile MarketIntegrity.Detection detection;

  MarketIntegrityController(PumpEvents events, ObjectMapper mapper) {
    this.events = events;
    this.mapper = mapper;
  }

  @GetMapping
  @Operation(summary = "Market Integrity overview", description = "Real pump-and-dump scenarios, monitoring parameters and the measured detection rate.")
  public Object overview() {
    var d = events.dataset();
    if (d.isEmpty()) {
      return map("loaded", false, "instruction",
          "node market-data/crypto/fetch-pump-events.mjs market-data/crypto/data/PD_logs_cleaned.txt");
    }
    Dataset data = d.get();
    if (detection == null) detection = MarketIntegrity.detection(data.events());
    List<Object> scenarios = new ArrayList<>();
    for (Event e : PumpEvents.scenarios(data)) {
      scenarios.add(map("id", e.id(), "coin", e.coin(), "tau", e.tau().toString(), "channels", e.channels(),
          "maxGain", e.open() > 0 ? e.peak() / e.open() - 1 : null, "lossRate24h", e.lossRate()));
    }
    return map("loaded", true, "source", data.source(), "fetchedAt", data.fetchedAt().toString(),
        "events", data.announced().size(), "withBars", data.events().size(),
        "parameters", map("k", Cusum.K, "arl0Hours", MarketIntegrity.ARL0_HOURS,
            "hReturns", MarketIntegrity.returnThreshold(), "hVolumes", MarketIntegrity.volumeThreshold(),
            "estimationHours", PumpEvents.ESTIMATION_END, "monitorFromHoursBefore", PumpEvents.PUMP_BAR
                - PumpEvents.ESTIMATION_END, "requiredEstimation", MarketIntegrity.requiredEstimation(),
            "candidates", MarketIntegrity.CANDIDATES, "testStart", PumpEvents.TEST_START.toString()),
        "detection", detection, "scenarios", scenarios,
        "conventions", map("var", MarketIntegrity.VAR_CONVENTION, "tvar", MarketIntegrity.TVAR_CONVENTION,
            "capital", MarketIntegrity.CAPITAL_CONVENTION));
  }

  @GetMapping("/{id}")
  @Operation(summary = "CUSUM monitoring of one scenario", description = "Hourly returns and volumes around the pump, standardised on [τ − 30 d, τ − 72 h], with the CUSUM statistics and signals.")
  public Object scenario(@PathVariable String id) {
    Dataset data = loaded();
    Event e = find(data, id);
    MarketIntegrity.Monitor m = MarketIntegrity.monitor(e);
    List<Object> points = new ArrayList<>();
    List<Object> signals = new ArrayList<>();
    for (int i = PumpEvents.PUMP_BAR - MarketIntegrity.CHART_HOURS_BEFORE; i < e.close().length; i++) {
      Cusum.Point r = m.returns().points().get(i);
      Cusum.Point v = m.volumes().points().get(i);
      points.add(map("t", e.barClose(i).toString(), "hour", i - PumpEvents.PUMP_BAR, "ret", r.value(), "z", r.z(),
          "up", r.up(), "down", r.down(), "phase", r.phase().name(), "signal", r.signal(), "volumeZ", v.z(),
          "volumeSignal", v.signal()));
      if (r.signal()) signals.add(map("hour", i - PumpEvents.PUMP_BAR, "t", e.barClose(i).toString(), "series",
          "RETURN", "z", r.z(), "statistic", Math.max(r.up(), r.down())));
      if (v.signal()) signals.add(map("hour", i - PumpEvents.PUMP_BAR, "t", e.barClose(i).toString(), "series",
          "VOLUME", "z", v.z(), "statistic", v.up()));
    }
    int early = m.firstSignal(PumpEvents.ESTIMATION_END, PumpEvents.PUMP_BAR);
    return map("id", e.id(), "coin", e.coin(), "tau", e.tau().toString(), "channels", e.channels(),
        "sufficient", m.sufficient(),
        "estimation", map("returns", estimation(m.returns()), "volumes", estimation(m.volumes())),
        "earlySignalHoursBefore", early >= 0 ? PumpEvents.PUMP_BAR - early : null,
        "signalAtPump", m.firstSignal(PumpEvents.PUMP_BAR, PumpEvents.PUMP_BAR + 1) >= 0,
        "maxGain", e.open() > 0 ? e.peak() / e.open() - 1 : null, "lossRate24h", e.lossRate(),
        "calibration", calibration(data, e), "points", points, "signals", signals);
  }

  @PostMapping("/{id}/simulate")
  @Operation(summary = "Loss distribution of a late participant", description = "Poisson frequency, severity measured on earlier events, Monte Carlo with a fixed seed; VaR, TVaR and indicative capital.")
  public Object simulate(@PathVariable String id, HttpServletRequest request) {
    Dataset data = loaded();
    Event e = find(data, id);
    Map<String, Object> body = JsonBodyCache.get(request, mapper);
    for (String key : body.keySet()) {
      if (!SIMULATE_KEYS.contains(key)) throw invalid("champ inconnu : " + key);
    }
    MarketIntegrity.Input input = new MarketIntegrity.Input(number(body, "exposure", 10_000),
        whole(body, "horizonMonths", 12), whole(body, "simulations", 20_000), number(body, "confidence", 0.99),
        whole(body, "seed", 20_260_101), body.get("lambda") == null ? null : number(body, "lambda", 0));
    long start = System.nanoTime();
    try {
      var law = MarketIntegrity.lossLaw(MarketIntegrity.pastLossRates(data.events(), e.tau()));
      var outcome = MarketIntegrity.simulate(input, MarketIntegrity.referenceLambda(data, e.tau()), law, () -> {
        if (System.nanoTime() - start > TIMEOUT_NANOS) {
          throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SIMULATION_TIMEOUT", "Simulation trop longue.");
        }
      });
      return map("scenario", e.id(), "input", input, "lossLaw", law, "outcome", outcome);
    } catch (AssumptionException ex) {
      throw invalid(ex.getMessage());
    }
  }

  private Map<String, Object> calibration(Dataset data, Event e) {
    try {
      return map("referenceLambda", MarketIntegrity.referenceLambda(data, e.tau()),
          "lossLaw", MarketIntegrity.lossLaw(MarketIntegrity.pastLossRates(data.events(), e.tau())));
    } catch (AssumptionException ex) {
      return map("unavailable", ex.getMessage());
    }
  }

  private static Map<String, Object> estimation(Cusum.Result r) {
    return map("sufficient", r.sufficient(), "count", r.estimationCount(), "required", r.requiredEstimation(),
        "mean", Double.isFinite(r.mean()) ? r.mean() : null, "sd", Double.isFinite(r.sd()) ? r.sd() : null,
        "h", r.h());
  }

  private Dataset loaded() {
    return events.dataset().orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
        "INTEGRITY_DATA_MISSING", "Le jeu d'événements n'est pas chargé sur ce poste."));
  }

  private static Event find(Dataset data, String id) {
    return PumpEvents.scenarios(data).stream().filter(e -> e.id().equals(id)).findFirst()
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SCENARIO_NOT_FOUND", "Scénario inconnu."));
  }

  private static double number(Map<String, Object> body, String key, double fallback) {
    Object v = body.get(key);
    if (v == null) return fallback;
    if (!(v instanceof Number n) || !Double.isFinite(n.doubleValue())) throw invalid(key + " doit être un nombre");
    return n.doubleValue();
  }

  private static int whole(Map<String, Object> body, String key, int fallback) {
    double v = number(body, key, fallback);
    if (v != Math.rint(v) || Math.abs(v) > Integer.MAX_VALUE) throw invalid(key + " doit être un nombre entier");
    return (int) v;
  }

  private static ApiException invalid(String message) {
    return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_ASSUMPTIONS", message);
  }

  private static Map<String, Object> map(Object... kv) {
    Map<String, Object> m = new LinkedHashMap<>();
    for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
    return m;
  }
}
