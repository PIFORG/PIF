package com.pif.api.options;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.options.OptionPricer.Greeks;
import com.pif.api.options.OptionPricer.Right;
import org.junit.jupiter.api.Test;

/** Black-Scholes-Merton: published values, put-call parity, Greeks against finite differences. */
class OptionPricerTest {

  @Test
  void normalDistributionMatchesTables() {
    // erfc values from Abramowitz & Stegun, table 7.1
    assertThat(OptionPricer.erfc(0.5)).isCloseTo(0.4795001221869535, within(1e-14));
    assertThat(OptionPricer.erfc(1)).isCloseTo(0.1572992070502851, within(1e-14));
    assertThat(OptionPricer.erfc(2)).isCloseTo(0.004677734981047266, within(1e-15));
    assertThat(OptionPricer.erfc(5) / 1.5374597944280349e-12).isCloseTo(1, within(1e-12));
    assertThat(OptionPricer.erfc(-1)).isCloseTo(2 - 0.1572992070502851, within(1e-14));
    assertThat(OptionPricer.cdf(1.959963984540054)).isCloseTo(0.975, within(1e-12));
    assertThat(OptionPricer.cdf(0)).isEqualTo(0.5);
  }

  @Test
  void hullTextbookExample() {
    // Hull, Options, Futures and Other Derivatives, example 15.6: S = 42, K = 40, r = 10 %, σ = 20 %, T = 0.5
    assertThat(OptionPricer.price(Right.CALL, 42, 40, 0.5, 0.10, 0, 0.20)).isCloseTo(4.76, within(0.005));
    assertThat(OptionPricer.price(Right.PUT, 42, 40, 0.5, 0.10, 0, 0.20)).isCloseTo(0.81, within(0.005));
  }

  @Test
  void putCallParityWithDividendYield() {
    double s = 731.5;
    double r = 0.042;
    double q = 0.0118;
    for (double k : new double[] {660, 700, 730, 760, 805}) {
      for (double t : new double[] {2 / 365.0, 30 / 365.0, 91 / 365.0}) {
        for (double sigma : new double[] {0.08, 0.15, 0.60}) {
          double call = OptionPricer.price(Right.CALL, s, k, t, r, q, sigma);
          double put = OptionPricer.price(Right.PUT, s, k, t, r, q, sigma);
          assertThat(call - put).isCloseTo(s * Math.exp(-q * t) - k * Math.exp(-r * t), within(1e-9));
        }
      }
    }
  }

  @Test
  void greeksMatchFiniteDifferences() {
    double s = 731.5;
    double k = 720;
    double t = 30 / 365.0;
    double r = 0.042;
    double q = 0.0118;
    double sigma = 0.13;
    for (Right right : Right.values()) {
      Greeks g = OptionPricer.greeks(right, s, k, t, r, q, sigma);
      double h = 0.01;
      double up = OptionPricer.price(right, s + h, k, t, r, q, sigma);
      double down = OptionPricer.price(right, s - h, k, t, r, q, sigma);
      assertThat(g.delta()).isCloseTo((up - down) / (2 * h), within(1e-6));
      assertThat(g.gamma()).isCloseTo((up - 2 * g.price() + down) / (h * h), within(1e-4));
      double vegaFd = (OptionPricer.price(right, s, k, t, r, q, sigma + 1e-5)
          - OptionPricer.price(right, s, k, t, r, q, sigma - 1e-5)) / 2e-5 / 100;
      assertThat(g.vega()).isCloseTo(vegaFd, within(1e-6));
      double dt = 1e-6;
      double thetaFd = (OptionPricer.price(right, s, k, t - dt, r, q, sigma)
          - OptionPricer.price(right, s, k, t + dt, r, q, sigma)) / (2 * dt) / 365;
      assertThat(g.theta()).isCloseTo(thetaFd, within(1e-6));
      double rhoFd = (OptionPricer.price(right, s, k, t, r + 1e-6, q, sigma)
          - OptionPricer.price(right, s, k, t, r - 1e-6, q, sigma)) / 2e-6 / 100;
      assertThat(g.rho()).isCloseTo(rhoFd, within(1e-6));
    }
  }

  @Test
  void atExpiryThePayoff() {
    assertThat(OptionPricer.price(Right.CALL, 735, 730, 0, 0.04, 0.01, 0.13)).isEqualTo(5);
    assertThat(OptionPricer.price(Right.PUT, 735, 730, 0, 0.04, 0.01, 0.13)).isZero();
    assertThat(OptionPricer.payoff(Right.PUT, 700, 730)).isEqualTo(30);
  }
}
