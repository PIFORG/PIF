package com.pif.api.learning.engine;

import com.pif.api.finance.Risk;
import com.pif.api.learning.LearningFr;
import com.pif.api.learning.engine.Definitions.MarketEventDefinition;
import com.pif.api.learning.engine.Definitions.ObjectiveDefinition;
import com.pif.api.learning.engine.SimState.Order;
import com.pif.api.learning.engine.SimState.StepRecord;
import com.pif.api.learning.engine.Simulator.Context;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Objective evaluation. PENDING: nothing decisive yet. ON_TRACK:
 * satisfied so far, can still be lost. AT_RISK: currently violated but still recoverable. MET / NOT_MET: final
 * outcome. FAILED: irrecoverably violated before the end.
 */
public final class Objectives {

  private Objectives() {}

  public record ObjectiveResult(String id, String kind, String label, boolean required, String status, String detail) {
    public Map<String, Object> toJson() {
      Map<String, Object> out = new LinkedHashMap<>();
      out.put("id", id);
      out.put("kind", kind);
      out.put("label", label);
      out.put("required", required);
      out.put("status", status);
      out.put("detail", detail);
      return out;
    }
  }

  private record Evaluation(String status, String detail) {}

  public static boolean isSatisfied(String status) {
    return "MET".equals(status) || "ON_TRACK".equals(status);
  }

  private static Evaluation evaluate(Context ctx, SimState state, ObjectiveDefinition objective) {
    boolean fin = !"ACTIVE".equals(state.status);
    StepRecord current = state.history.get(state.history.size() - 1);

    switch (objective.kind()) {
      case "EXECUTE_ORDER": {
        int count = 0;
        for (Order o : state.orders) {
          if (o.filledQuantity > 0 && (objective.side() == null || objective.side().isEmpty() || o.side.equals(objective.side()))
              && (objective.orderType() == null || objective.orderType().isEmpty() || o.type.equals(objective.orderType()))) {
            count++;
          }
        }
        int needed = objective.minCount() == null ? 1 : objective.minCount();
        return open(fin, count >= needed, count + " ordre(s) éligible(s) exécuté(s).",
            count + " sur " + needed + " ordre(s) éligible(s) exécuté(s) pour l'instant.");
      }
      case "PROTECTIVE_STOP": {
        boolean protectedOnce = state.history.stream().anyMatch(h -> !h.protectedSymbols().isEmpty())
            || state.orders.stream().anyMatch(o -> "STOP".equals(o.type) && o.filledQuantity > 0);
        return open(fin, protectedOnce, "Un ordre stop a protégé une position.",
            "Aucune position n'a encore été protégée par un ordre stop.");
      }
      case "MAX_DRAWDOWN": {
        double dd = Risk.maxDrawdown(Metrics.equitySeries(state)) * 100;
        String limit = LearningFr.plain(objective.limitPct());
        return holding(fin, dd <= objective.limitPct(), "Perte maximale depuis le plus haut : " + LearningFr.fixed(dd, 2) + " % (limite " + limit + " %).",
            "Perte depuis le plus haut : " + LearningFr.fixed(dd, 2) + " %, au-dessus de la limite de " + limit + " %.");
      }
      case "MAX_LOSS": {
        double worst = Double.POSITIVE_INFINITY;
        for (StepRecord h : state.history) worst = Math.min(worst, h.equity());
        double lossPct = Math.max(0, ((state.initialEquity - worst) / state.initialEquity) * 100);
        String limit = LearningFr.plain(objective.limitPct());
        return holding(fin, lossPct < objective.limitPct(),
            "Plus forte perte depuis le départ " + LearningFr.fixed(lossPct, 2) + " % (limite " + limit + " %).",
            "Perte à " + LearningFr.fixed(lossPct, 2) + " %, dépassant la limite de " + limit + " %.");
      }
      case "MAX_POSITION_WEIGHT": {
        String limit = LearningFr.plain(objective.limitPct());
        int fromStep = objective.fromStep();
        for (StepRecord h : state.history) {
          if (h.step() >= fromStep && (fin || h.step() < state.step) && h.maxWeight() * 100 > objective.limitPct()) {
            return new Evaluation("FAILED", "Au jour " + h.step() + ", une position représentait "
                + LearningFr.fixed(h.maxWeight() * 100, 1) + " % des fonds propres (limite " + limit + " %).");
          }
        }
        if (!fin && current.maxWeight() * 100 > objective.limitPct() && state.step >= fromStep) {
          return new Evaluation("AT_RISK", "Une position fait " + LearningFr.fixed(current.maxWeight() * 100, 1)
              + " % des fonds propres ; repassez sous " + limit + " % avant d'avancer.");
        }
        if (!fin && state.step < fromStep) {
          return new Evaluation("PENDING", "La limite de " + limit + " % s'applique à partir du jour " + fromStep + ".");
        }
        return new Evaluation(fin ? "MET" : "ON_TRACK", "Chaque position est restée à " + limit + " % des fonds propres ou moins.");
      }
      case "MIN_ASSETS_HELD": {
        int held = current.heldSymbols().size();
        int count = objective.count();
        if (fin) {
          return held >= count ? new Evaluation("MET", "Vous terminez avec " + held + " actif(s).")
              : new Evaluation("NOT_MET", "Vous terminez avec " + held + " actif(s) sur " + count + " requis.");
        }
        return held >= count ? new Evaluation("ON_TRACK", held + " actif(s) détenu(s).")
            : new Evaluation("PENDING", held + " actif(s) sur " + count + " requis.");
      }
      case "MIN_INVESTED": {
        List<StepRecord> judged = new ArrayList<>();
        for (StepRecord h : state.history) {
          if (h.step() >= 1) judged.add(h);
        }
        List<StepRecord> sample = judged.isEmpty() ? List.of(current) : judged;
        double sum = 0;
        for (StepRecord h : sample) sum = sum + h.exposure();
        double exposure = (sum / sample.size()) * 100;
        boolean ok = exposure >= objective.pct();
        String detail = "Exposition moyenne " + LearningFr.fixed(exposure, 1) + " % depuis le jour 1 (objectif "
            + LearningFr.plain(objective.pct()) + " %).";
        if (fin) return new Evaluation(ok ? "MET" : "NOT_MET", detail);
        return new Evaluation(ok ? "ON_TRACK" : "AT_RISK", detail);
      }
      case "RUN_STRESS_TEST": {
        Integer deadline = objective.beforeStep();
        boolean done = state.stressTests.stream().anyMatch(t -> deadline == null || t.step() < deadline);
        if (done) return new Evaluation("MET", "Vous avez lancé un test de résistance à temps.");
        if (deadline != null && state.step >= deadline) {
          return new Evaluation(fin ? "NOT_MET" : "FAILED", "Aucun test de résistance avant le jour " + deadline + ".");
        }
        return new Evaluation(fin ? "NOT_MET" : "PENDING",
            deadline == null ? "Aucun test de résistance pour l'instant."
                : "Lancez un test de résistance avant le jour " + deadline + ".");
      }
      case "REACT_TO_EVENT": {
        MarketEventDefinition event = null;
        for (MarketEventDefinition e : ctx.mission().scenario().events()) {
          if (e.id().equals(objective.eventId())) {
            event = e;
            break;
          }
        }
        if (event == null) return new Evaluation("NOT_MET", "L'événement référencé ne fait pas partie de ce scénario.");
        int start = event.step();
        int end = event.step() + objective.withinSteps();
        boolean reacted = state.orders.stream()
            .anyMatch(o -> !"REJECTED".equals(o.status) && o.createdStep >= start && o.createdStep <= end);
        String headline = LearningFr.get("mission." + ctx.mission().slug() + ".event." + event.id() + ".headline",
            event.headline());
        if (reacted) return new Evaluation("MET", "Vous avez passé un ordre après « " + headline + " ».");
        if (state.step < event.step()) return new Evaluation(fin ? "NOT_MET" : "PENDING", "Surveillez le fil d'actualité.");
        if (state.step > end || fin) {
          return new Evaluation(fin ? "NOT_MET" : "FAILED",
              "Aucun ordre passé dans les " + objective.withinSteps() + " jour(s) suivant l'événement.");
        }
        return new Evaluation("PENDING", "Passez un ordre avant le jour " + (end + 1) + ", même un simple stop de protection.");
      }
      case "MAX_TRADES": {
        long trades = state.orders.stream().filter(o -> o.filledQuantity > 0).count();
        int count = objective.count();
        return holding(fin, trades <= count, trades + " ordre(s) exécuté(s) (limite " + count + ").",
            trades + " ordres exécutés dépassent la limite de " + count + ".");
      }
      default:
        throw new IllegalArgumentException("Unknown objective kind " + objective.kind());
    }
  }

  private static Evaluation open(boolean fin, boolean done, String detail, String pendingDetail) {
    return done ? new Evaluation("MET", detail) : new Evaluation(fin ? "NOT_MET" : "PENDING", pendingDetail);
  }

  private static Evaluation holding(boolean fin, boolean ok, String okDetail, String failDetail) {
    return ok ? new Evaluation(fin ? "MET" : "ON_TRACK", okDetail) : new Evaluation("FAILED", failDetail);
  }

  public static List<ObjectiveResult> evaluate(Context ctx, SimState state) {
    List<ObjectiveResult> out = new ArrayList<>();
    for (ObjectiveDefinition objective : ctx.mission().objectives()) {
      Evaluation e = evaluate(ctx, state, objective);
      String label = LearningFr.get("mission." + ctx.mission().slug() + ".objective." + objective.id(), objective.label());
      out.add(new ObjectiveResult(objective.id(), objective.kind(), label, objective.required(), e.status(), e.detail()));
    }
    return out;
  }
}
