package com.pif.api.rooms;

import com.pif.api.security.AuthUser;
import com.pif.api.web.JsonBodyCache;
import tools.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/rooms")
@Tag(name = "Market Rooms")
public class MarketRoomsController {

  private final MarketRoomsService rooms;
  private final RoomEventHub hub;
  private final ObjectMapper mapper;

  public MarketRoomsController(MarketRoomsService rooms, RoomEventHub hub, ObjectMapper mapper) {
    this.rooms = rooms;
    this.hub = hub;
    this.mapper = mapper;
  }

  @GetMapping
  @Operation(summary = "List joinable market rooms")
  public Map<String, Object> list(HttpServletRequest req) {
    return rooms.catalog(AuthUser.from(req));
  }

  @GetMapping("/doors")
  @Operation(summary = "Three learning room doors + crisis catalog")
  public Map<String, Object> doors(HttpServletRequest req) {
    AuthUser.from(req);
    return rooms.doors();
  }

  @PostMapping
  @Operation(summary = "Create a market room")
  public Map<String, Object> create(HttpServletRequest req) {
    return rooms.create(AuthUser.from(req), JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/join")
  @Operation(summary = "Join a room by id or invite code")
  public Map<String, Object> join(HttpServletRequest req) {
    return rooms.join(AuthUser.from(req), JsonBodyCache.get(req, mapper));
  }

  @GetMapping("/{id}")
  @Operation(summary = "Room detail")
  public Map<String, Object> detail(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.detail(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/leave")
  public Map<String, Object> leave(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.leave(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/start")
  public Map<String, Object> start(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.start(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/pause")
  public Map<String, Object> pause(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.pause(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/end")
  public Map<String, Object> end(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.end(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/clock/advance")
  public Map<String, Object> advance(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.advanceClock(AuthUser.from(req), id);
  }

  @GetMapping("/{id}/state")
  public Map<String, Object> state(HttpServletRequest req, @PathVariable("id") UUID id,
      @RequestParam(value = "sinceSeq", defaultValue = "0") long sinceSeq) {
    return rooms.state(AuthUser.from(req), id, sinceSeq);
  }

  @GetMapping(path = "/{id}/events/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  @Operation(summary = "SSE room events (membership required for private rooms)")
  public SseEmitter stream(HttpServletRequest req, @PathVariable("id") UUID id) {
    AuthUser user = AuthUser.from(req);
    rooms.detail(user, id); // authz
    // each subscriber sees what it may: aimed crashes, massive orders told by level
    return hub.subscribe(id, rooms.eventView(user, id));
  }

  @GetMapping("/{id}/market")
  public Map<String, Object> market(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.marketSnapshot(AuthUser.from(req), id);
  }

  @GetMapping("/{id}/portfolio")
  public Map<String, Object> portfolio(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.portfolio(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/orders/preview")
  public Map<String, Object> previewOrder(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.previewOrder(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/{id}/orders")
  public Map<String, Object> submitOrder(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.submitOrder(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @GetMapping("/{id}/orders")
  @Operation(summary = "The member's orders in the room, resting ones matched up to the room's clock")
  public Map<String, Object> orders(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.orders(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/orders/{orderId}/cancel")
  @Operation(summary = "Cancel a resting order (also while quotation is suspended)")
  public Map<String, Object> cancelOrder(HttpServletRequest req, @PathVariable("id") UUID id,
      @PathVariable("orderId") UUID orderId) {
    return rooms.cancelOrder(AuthUser.from(req), id, orderId);
  }

  @GetMapping("/{id}/credit")
  public Map<String, Object> creditPreview(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.creditPreview(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/credit/request")
  public Map<String, Object> creditRequest(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.requestCredit(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/{id}/credit/repay")
  public Map<String, Object> creditRepay(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.repayCredit(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/{id}/points/convert")
  public Map<String, Object> convert(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.convertPoints(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/{id}/rewards/claim")
  public Map<String, Object> claim(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.awardLearning(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @GetMapping("/{id}/messages")
  public Map<String, Object> messages(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.messages(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/messages")
  public Map<String, Object> postMessage(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.postMessage(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @GetMapping("/{id}/archive")
  @Operation(summary = "Archive timeline, phases and revealed historical briefs")
  public Map<String, Object> archive(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.archiveView(AuthUser.from(req), id);
  }

  @GetMapping("/{id}/archive/replay")
  @Operation(summary = "Archive price path clipped to the simulation clock, with revealed shocks")
  public Map<String, Object> archiveReplay(HttpServletRequest req, @PathVariable("id") UUID id,
      @RequestParam(value = "symbol", required = false) String symbol) {
    return rooms.archiveReplay(AuthUser.from(req), id, symbol);
  }

  @PostMapping("/{id}/clock/next-shock")
  @Operation(summary = "Advance the archive clock to the next historical shock date")
  public Map<String, Object> nextShock(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.advanceToNextShock(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/clock/trough")
  @Operation(summary = "Start the archive if needed and jump the clock to the trough")
  public Map<String, Object> trough(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.revealTrough(AuthUser.from(req), id);
  }

  @GetMapping("/{id}/forecast")
  @Operation(summary = "Forecast procedural scenario brief")
  public Map<String, Object> forecast(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.forecastView(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/forecast/debrief")
  @Operation(summary = "Submit Forecast self-debrief (anti-adaptation coaching)")
  public Map<String, Object> forecastDebrief(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.forecastDebrief(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/{id}/massive-order")
  @Operation(summary = "Game master's fictional player: a massive order through the room's latent book")
  public Map<String, Object> massiveOrder(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.massiveOrder(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/{id}/crash")
  @Operation(summary = "Game master's crash on a share or the market, for everyone or chosen players")
  public Map<String, Object> crash(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.crash(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @GetMapping("/{id}/review")
  @Operation(summary = "Players' review of the room's moves (crashes and news shocks)")
  public Map<String, Object> review(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.review(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/agent/tick")
  @Operation(summary = "Arena agent: inject a random pedagogical perturbation")
  public Map<String, Object> agentTick(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.tickArenaAgent(AuthUser.from(req), id);
  }

  @GetMapping("/{id}/decisions")
  @Operation(summary = "Committee proposals and votes")
  public Map<String, Object> decisions(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.listDecisions(AuthUser.from(req), id);
  }

  @PostMapping("/{id}/decisions")
  @Operation(summary = "Propose a committee trade with rationale")
  public Map<String, Object> propose(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.proposeDecision(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/{id}/decisions/{decisionId}/vote")
  @Operation(summary = "Vote on a committee proposal")
  public Map<String, Object> vote(HttpServletRequest req, @PathVariable("id") UUID id,
      @PathVariable("decisionId") UUID decisionId) {
    return rooms.voteDecision(AuthUser.from(req), id, decisionId, JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/{id}/decisions/{decisionId}/execute")
  @Operation(summary = "Execute an approved committee decision via the trading engine")
  public Map<String, Object> executeDecision(HttpServletRequest req, @PathVariable("id") UUID id,
      @PathVariable("decisionId") UUID decisionId) {
    return rooms.executeDecision(AuthUser.from(req), id, decisionId);
  }

  @PostMapping("/{id}/facilitator")
  @Operation(summary = "Assign FACILITATOR role scoped to this room (host or existing facilitator)")
  public Map<String, Object> facilitator(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.assignFacilitator(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }

  @PostMapping("/{id}/function-role")
  @Operation(summary = "Assign committee function role (analyst/trader/risk/PM)")
  public Map<String, Object> functionRole(HttpServletRequest req, @PathVariable("id") UUID id) {
    return rooms.assignFunctionRole(AuthUser.from(req), id, JsonBodyCache.get(req, mapper));
  }
}
