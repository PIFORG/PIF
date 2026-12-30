/**
 * Relative change of a bond's price, in %, when its yield moves by `points` (1 = one percentage point):
 * second-order expansion, -D x dy + C x dy^2 / 2, with D the modified duration and C the convexity.
 */
export function priceMove(modifiedDuration: number, convexity: number, points: number): number {
  const dy = points / 100;
  return 100 * (-modifiedDuration * dy + (convexity * dy * dy) / 2);
}
