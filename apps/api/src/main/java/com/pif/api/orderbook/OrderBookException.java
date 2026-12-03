package com.pif.api.orderbook;

/** A refused order-book action; the code maps to an HTTP status in {@link OrderBookService}. */
public final class OrderBookException extends RuntimeException {

  public enum Code {
    VALIDATION_ERROR,
    INSUFFICIENT_CASH,
    /** Selling more than is held (minus shares already offered): short selling is not allowed. */
    INSUFFICIENT_POSITION,
    NO_LIQUIDITY,
    SELF_TRADE,
    NOT_FOUND,
    NOT_CANCELLABLE
  }

  private final Code code;

  public OrderBookException(Code code, String message) {
    super(message);
    this.code = code;
  }

  public Code code() {
    return code;
  }
}
