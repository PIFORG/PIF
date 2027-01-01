package com.pif.api.orderbook;

import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiException;
import com.pif.api.web.JsonBodyCache;
import com.pif.api.web.RouteAnnotations.Roles;
import com.pif.api.web.RouteAnnotations.Throttle;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

/**
 * Peer-to-peer order book (CLOB, BVMT priority: price, origin, time; every player is a client). Investors only; a
 * caller only ever sees their own orders.
 */
@RestController
@RequestMapping("/orderbook")
@Roles("INVESTOR")
@Throttle(limit = 240, ttlSeconds = 60)
@Tag(name = "Order book")
public class OrderBookController {

  private final OrderBookService book;
  private final ObjectMapper mapper;

  public OrderBookController(OrderBookService book, ObjectMapper mapper) {
    this.book = book;
    this.mapper = mapper;
  }

  @GetMapping("/{symbol}")
  @Operation(summary = "Order book", description = "Resting bids and asks aggregated by price level (quantity, "
      + "order count, cumulative depth), best prices first; the caller's own orders and the latest trades.")
  public Map<String, Object> get(HttpServletRequest req, @PathVariable("symbol") String symbol) {
    return book.book(AuthUser.from(req), symbol);
  }

  @PostMapping("/{symbol}/orders")
  @Operation(summary = "Place a book order", description = "MARKET or LIMIT, BUY or SELL, from one of your "
      + "portfolios. Matches resting orders by price, then origin (clients first, art. 5.3.1 of the BVMT rules), then time, at the resting price; a LIMIT remainder rests, a "
      + "MARKET remainder is cancelled. Short selling is refused.")
  public Map<String, Object> place(HttpServletRequest req, @PathVariable("symbol") String symbol) {
    return book.submit(AuthUser.from(req), symbol, JsonBodyCache.get(req, mapper));
  }

  @DeleteMapping("/{symbol}/orders/{id}")
  @Operation(summary = "Cancel the remainder of one of your resting orders")
  public Map<String, Object> cancel(HttpServletRequest req, @PathVariable("symbol") String symbol,
      @PathVariable("id") String id) {
    UUID orderId;
    try {
      orderId = UUID.fromString(id);
    } catch (IllegalArgumentException e) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Identifiant d'ordre invalide.");
    }
    return book.cancel(AuthUser.from(req), symbol, orderId);
  }

  @GetMapping("/{symbol}/trades")
  @Operation(summary = "Latest book trades", description = "Price, quantity, time; 'mine' marks your own side.")
  public Map<String, Object> trades(HttpServletRequest req, @PathVariable("symbol") String symbol,
      @RequestParam(name = "limit", required = false) Integer limit) {
    return book.trades(AuthUser.from(req), symbol, limit);
  }

  @GetMapping(path = "/{symbol}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  @Operation(summary = "Live book updates (SSE)", description = "BOOK_UPDATE after every order, trade or cancel.")
  public SseEmitter stream(HttpServletRequest req, @PathVariable("symbol") String symbol) {
    return book.subscribe(AuthUser.from(req), symbol);
  }
}
