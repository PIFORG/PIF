package com.pif.api.bonds;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Price, accrued interest, yield and duration of a Tunisian government bond, from the day's official zero-coupon
 * curve. The rules are the Treasury's (ministère des Finances, « Les Bons du Trésor Assimilables ») and the Bourse's:
 * <ul>
 *   <li>fixed coupon, paid once a year at term (« payés annuellement à terme échu »), on the maturity's anniversary;</li>
 *   <li>accrued interest on actual days over a 365-day year, from the previous coupon to the settlement date;</li>
 *   <li>quoted clean (« prix pied de coupon »), as a percentage of the nominal still owed;</li>
 *   <li>repaid at par: at maturity for a BTA (in fine); for a national-loan category with deferred amortization (AP),
 *       in equal yearly instalments over its last years.</li>
 * </ul>
 * The curve (Tunisie Clearing for the Comité de supervision des courbes: BCT, CMF, ministère des Finances, Tunisie
 * Clearing) gives actuarial zero-coupon rates, exact/365, for 1 day and 1 to 20 years: a flow at t years is worth
 * (1 + r(t))^−t, as the published discount factors are. Between two published maturities, r is interpolated
 * linearly; before the first and after the last it is held flat (Conception: the curve is a smooth Nelson-Siegel fit,
 * so a yearly grid loses little).
 */
public final class BondPricer {

  private BondPricer() {}

  /** One point of the day's curve: maturity in years (exact/365) and actuarial zero-coupon rate (0.0769 = 7.69 %). */
  public record CurvePoint(double years, double rate) {}

  /** The day's zero-coupon curve. */
  public record Curve(LocalDate date, List<CurvePoint> points) {
    public Curve {
      if (points == null || points.isEmpty()) throw new IllegalArgumentException("empty curve");
      points = points.stream().sorted(Comparator.comparingDouble(CurvePoint::years)).toList();
    }

    /** Zero-coupon rate for a maturity in years. */
    public double rate(double years) {
      CurvePoint first = points.getFirst();
      CurvePoint last = points.getLast();
      if (years <= first.years()) return first.rate();
      if (years >= last.years()) return last.rate();
      for (int i = 1; i < points.size(); i++) {
        CurvePoint b = points.get(i);
        if (years <= b.years()) {
          CurvePoint a = points.get(i - 1);
          return a.rate() + (b.rate() - a.rate()) * (years - a.years()) / (b.years() - a.years());
        }
      }
      return last.rate();
    }

    /** Value today of 1 dinar paid in {@code years}. */
    public double discount(double years) {
      return years <= 0 ? 1 : Math.pow(1 + rate(years), -years);
    }
  }

  /**
   * A bond line. {@code instalments} is the number of equal yearly repayments, the last on the maturity date: 1 for a
   * BTA (in fine); for « 7 ans dont 2 ans de franchise », 5. {@code years} is the number of coupon dates, the
   * maturity's anniversaries. {@code accrualStart} is the « date de jouissance » when it is not an anniversary (a
   * line opened between two of them): the first coupon then runs from it, exact/365 (null: a whole first year).
   */
  public record Bond(double nominal, double couponRate, LocalDate maturity, int years, int instalments,
      LocalDate accrualStart) {
    public Bond {
      if (!(nominal > 0) || couponRate < 0 || couponRate > 0.5) throw new IllegalArgumentException("bad bond terms");
      if (years < 1 || instalments < 1 || instalments > years) throw new IllegalArgumentException("bad schedule");
      if (accrualStart != null && (!accrualStart.isAfter(maturity.minusYears(years))
          || !accrualStart.isBefore(maturity.minusYears(years - 1)))) {
        throw new IllegalArgumentException("accrual start outside the first coupon period");
      }
    }

    public Bond(double nominal, double couponRate, LocalDate maturity, int years, int instalments) {
      this(nominal, couponRate, maturity, years, instalments, null);
    }

    public static Bond inFine(double nominal, double couponRate, LocalDate maturity, int years) {
      return new Bond(nominal, couponRate, maturity, years, 1);
    }

    /**
     * A BTA from its term sheet: in fine, coupons on the maturity's anniversaries after the date de jouissance, the
     * first from the jouissance.
     */
    public static Bond bta(double nominal, double couponRate, LocalDate maturity, LocalDate jouissance) {
      int years = 0;
      while (maturity.minusYears(years).isAfter(jouissance)) years++;
      LocalDate anniversary = maturity.minusYears(years);
      return new Bond(nominal, couponRate, maturity, years, 1, anniversary.equals(jouissance) ? null : jouissance);
    }

    /** First day interest runs: the date de jouissance, else the maturity {@code years} years earlier. */
    public LocalDate start() {
      return accrualStart != null ? accrualStart : maturity.minusYears(years);
    }
  }

  /** One scheduled payment: coupon and repayment of capital, per bond. */
  public record Flow(LocalDate date, double coupon, double principal) {
    public double total() {
      return coupon + principal;
    }
  }

  /** The bond's payments, coupon date by coupon date, from the first to maturity. */
  public static List<Flow> schedule(Bond bond) {
    List<Flow> flows = new ArrayList<>();
    double owed = bond.nominal();
    double instalment = bond.nominal() / bond.instalments();
    for (int k = bond.years() - 1; k >= 0; k--) {
      LocalDate date = bond.maturity().minusYears(k);
      double coupon = owed * bond.couponRate();
      // A first coupon from a date de jouissance between two anniversaries: exact/365 from it.
      if (k == bond.years() - 1 && bond.accrualStart() != null) {
        coupon = owed * bond.couponRate() * ChronoUnit.DAYS.between(bond.accrualStart(), date) / 365.0;
      }
      double principal = k < bond.instalments() ? instalment : 0;
      if (k == 0) principal = owed;
      flows.add(new Flow(date, coupon, principal));
      owed -= principal;
    }
    return flows;
  }

  /** Capital still owed on {@code settlement}, after the repayments already made. */
  public static double outstanding(Bond bond, LocalDate settlement) {
    double owed = bond.nominal();
    for (Flow f : schedule(bond)) {
      if (!f.date().isAfter(settlement)) owed -= f.principal();
    }
    return Math.max(0, owed);
  }

  /** The coupon date on or before {@code settlement}, or the start of interest. */
  public static LocalDate previousCoupon(Bond bond, LocalDate settlement) {
    LocalDate prev = bond.start();
    for (Flow f : schedule(bond)) {
      if (!f.date().isAfter(settlement)) prev = f.date();
    }
    return prev;
  }

  /** Accrued interest per bond, actual days / 365 from the previous coupon to the settlement date. */
  public static double accrued(Bond bond, LocalDate settlement) {
    if (!settlement.isBefore(bond.maturity()) || settlement.isBefore(bond.start())) return 0;
    long days = ChronoUnit.DAYS.between(previousCoupon(bond, settlement), settlement);
    return outstanding(bond, settlement) * bond.couponRate() * days / 365.0;
  }

  /** Years, exact/365, from the settlement date to a payment. */
  static double years(LocalDate settlement, LocalDate date) {
    return ChronoUnit.DAYS.between(settlement, date) / 365.0;
  }

  /** Everything the screen and the engine need about a line on one day. */
  public record Valuation(
      LocalDate settlement,
      double outstanding,
      double dirty,
      double accrued,
      double clean,
      double cleanPct,
      double yield,
      double modifiedDuration,
      double convexity,
      LocalDate nextCoupon,
      double nextCouponAmount) {}

  /** Value on the curve for settlement on {@code settlement}: the payments still to come, discounted. */
  public static Valuation value(Bond bond, Curve curve, LocalDate settlement) {
    if (!settlement.isBefore(bond.maturity())) throw new IllegalArgumentException("bond has matured");
    double dirty = 0;
    Flow next = null;
    for (Flow f : schedule(bond)) {
      if (!f.date().isAfter(settlement)) continue;
      if (next == null) next = f;
      dirty += f.total() * curve.discount(years(settlement, f.date()));
    }
    double accrued = accrued(bond, settlement);
    double owed = outstanding(bond, settlement);
    double clean = dirty - accrued;
    double y = BondPricer.yield(bond, settlement, dirty);
    return new Valuation(settlement, owed, dirty, accrued, clean, 100 * clean / owed, y,
        modifiedDuration(bond, settlement, y), convexity(bond, settlement, y), next.date(), next.total());
  }

  /** Dirty price per bond at a flat actuarial yield y (exact/365). */
  public static double dirtyAtYield(Bond bond, LocalDate settlement, double y) {
    double p = 0;
    for (Flow f : schedule(bond)) {
      if (f.date().isAfter(settlement)) p += f.total() * Math.pow(1 + y, -years(settlement, f.date()));
    }
    return p;
  }

  /** Clean price, as a percentage of the nominal owed, at a flat yield: what the board shows for a yield. */
  public static double cleanPctAtYield(Bond bond, LocalDate settlement, double y) {
    return 100 * (dirtyAtYield(bond, settlement, y) - accrued(bond, settlement)) / outstanding(bond, settlement);
  }

  /** Actuarial yield to maturity: the flat rate that gives back the dirty price (bisection, to 1e-10). */
  public static double yield(Bond bond, LocalDate settlement, double dirty) {
    if (!(dirty > 0)) throw new IllegalArgumentException("price must be positive");
    double lo = -0.5;
    double hi = 2.0;
    if (dirtyAtYield(bond, settlement, lo) < dirty || dirtyAtYield(bond, settlement, hi) > dirty) {
      throw new IllegalArgumentException("no yield between -50 % and 200 % for this price");
    }
    for (int i = 0; i < 200 && hi - lo > 1e-10; i++) {
      double mid = (lo + hi) / 2;
      if (dirtyAtYield(bond, settlement, mid) > dirty) lo = mid;
      else hi = mid;
    }
    return (lo + hi) / 2;
  }

  /** Macaulay duration over (1 + y): the relative price change for one point of yield, in years. */
  public static double modifiedDuration(Bond bond, LocalDate settlement, double y) {
    double p = 0;
    double weighted = 0;
    for (Flow f : schedule(bond)) {
      if (!f.date().isAfter(settlement)) continue;
      double t = years(settlement, f.date());
      double pv = f.total() * Math.pow(1 + y, -t);
      p += pv;
      weighted += t * pv;
    }
    return weighted / p / (1 + y);
  }

  /** Convexity: (1/P)·d²P/dy². */
  public static double convexity(Bond bond, LocalDate settlement, double y) {
    double p = 0;
    double c = 0;
    for (Flow f : schedule(bond)) {
      if (!f.date().isAfter(settlement)) continue;
      double t = years(settlement, f.date());
      double pv = f.total() * Math.pow(1 + y, -t);
      p += pv;
      c += t * (t + 1) * pv;
    }
    return c / p / ((1 + y) * (1 + y));
  }
}
