package com.pif.api.options;

/**
 * Black-Scholes-Merton price and Greeks of a European option on an underlying paying a continuous dividend yield q
 * (Merton 1973). With d1 = [ln(S/K) + (r − q + σ²/2)T] / (σ√T) and d2 = d1 − σ√T:
 * <ul>
 *   <li>call = S·e^(−qT)·N(d1) − K·e^(−rT)·N(d2), put = K·e^(−rT)·N(−d2) − S·e^(−qT)·N(−d1);</li>
 *   <li>parity: call − put = S·e^(−qT) − K·e^(−rT).</li>
 * </ul>
 * The contracts of the simulator are European and cash-settled (like Cboe's SPX and XSP options), so the formula is
 * exact for them, not an approximation of an American option (docs/CALIBRATION.md, « Options sur SPY »).
 */
public final class OptionPricer {

  private OptionPricer() {}

  public enum Right {
    CALL, PUT;

    public char code() {
      return this == CALL ? 'C' : 'P';
    }

    public static Right of(char code) {
      return switch (Character.toUpperCase(code)) {
        case 'C' -> CALL;
        case 'P' -> PUT;
        default -> throw new IllegalArgumentException("Unknown option right: " + code);
      };
    }
  }

  /**
   * Price and sensitivities, per share of underlying. Vega is per volatility point (σ + 0.01), theta per calendar day
   * (T − 1/365), rho per rate point (r + 0.01).
   */
  public record Greeks(double price, double delta, double gamma, double vega, double theta, double rho) {}

  /** Standard normal distribution function, Φ(x) = erfc(−x/√2)/2. */
  public static double cdf(double x) {
    return 0.5 * erfc(-x / Math.sqrt(2));
  }

  /** Standard normal density. */
  public static double pdf(double x) {
    return Math.exp(-x * x / 2) / Math.sqrt(2 * Math.PI);
  }

  /** What the option pays at expiry, per share: max(S − K, 0) for a call, max(K − S, 0) for a put. */
  public static double payoff(Right right, double spot, double strike) {
    return Math.max(0, right == Right.CALL ? spot - strike : strike - spot);
  }

  public static double price(Right right, double s, double k, double t, double r, double q, double sigma) {
    return greeks(right, s, k, t, r, q, sigma).price();
  }

  public static Greeks greeks(Right right, double s, double k, double t, double r, double q, double sigma) {
    if (!(s > 0) || !(k > 0)) throw new IllegalArgumentException("spot and strike must be positive");
    if (t <= 0 || sigma <= 0) {
      // at expiry: the payoff, a step delta
      double pay = payoff(right, s, k);
      double delta = right == Right.CALL ? (s > k ? 1 : 0) : (s < k ? -1 : 0);
      return new Greeks(pay, delta, 0, 0, 0, 0);
    }
    double sqrtT = Math.sqrt(t);
    double v = sigma * sqrtT;
    double d1 = (Math.log(s / k) + (r - q + sigma * sigma / 2) * t) / v;
    double d2 = d1 - v;
    double dq = Math.exp(-q * t);
    double dr = Math.exp(-r * t);
    double gamma = dq * pdf(d1) / (s * v);
    double vega = s * dq * pdf(d1) * sqrtT / 100;
    double price;
    double delta;
    double thetaYear;
    double rho;
    if (right == Right.CALL) {
      price = s * dq * cdf(d1) - k * dr * cdf(d2);
      delta = dq * cdf(d1);
      thetaYear = -s * dq * pdf(d1) * sigma / (2 * sqrtT) - r * k * dr * cdf(d2) + q * s * dq * cdf(d1);
      rho = k * t * dr * cdf(d2) / 100;
    } else {
      price = k * dr * cdf(-d2) - s * dq * cdf(-d1);
      delta = -dq * cdf(-d1);
      thetaYear = -s * dq * pdf(d1) * sigma / (2 * sqrtT) + r * k * dr * cdf(-d2) - q * s * dq * cdf(-d1);
      rho = -k * t * dr * cdf(-d2) / 100;
    }
    return new Greeks(price, delta, gamma, vega, thetaYear / 365, rho);
  }

  /**
   * Complementary error function, W. J. Cody's rational Chebyshev approximations (Math. Comp. 23, 1969), relative
   * error below 1e-15 over the real line.
   */
  static double erfc(double x) {
    double ax = Math.abs(x);
    double result;
    if (ax < 0.5) {
      double t = x * x;
      double top = (((0.185777706184603153 * t + 3.16112374387056560) * t + 113.864154151050156) * t
          + 377.485237685302021) * t + 3209.37758913846947;
      double bottom = (((t + 23.6012909523441209) * t + 244.024637934444173) * t + 1282.61652607737228) * t
          + 2844.23683343917062;
      return 1 - x * top / bottom;
    } else if (ax < 4) {
      double top = (((((((2.15311535474403846e-8 * ax + 0.564188496988670089) * ax + 8.88314979438837594) * ax
          + 66.1191906371416295) * ax + 298.635138197400131) * ax + 881.952221241769090) * ax
          + 1712.04761263407058) * ax + 2051.07837782607147) * ax + 1230.33935479799725;
      double bottom = (((((((ax + 15.7449261107098347) * ax + 117.693950891312499) * ax + 537.181101862009858) * ax
          + 1621.38957456669019) * ax + 3290.79923573345963) * ax + 4362.61909014324716) * ax
          + 3439.36767414372164) * ax + 1230.33935480374942;
      result = Math.exp(-ax * ax) * top / bottom;
    } else {
      double z = 1 / (ax * ax);
      double top = ((((0.0163153871373020978 * z + 0.305326634961232344) * z + 0.360344899949804439) * z
          + 0.125781726111229246) * z + 0.0160837851487422766) * z + 6.58749161529837803e-4;
      double bottom = ((((z + 2.56852019228982242) * z + 1.87295284992346725) * z + 0.527905102951428412) * z
          + 0.0605183413124413191) * z + 0.00233520497626869185;
      result = Math.exp(-ax * ax) / ax * (0.564189583547756287 - z * top / bottom);
    }
    return x < 0 ? 2 - result : result;
  }
}
