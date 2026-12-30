/** Geometry of the « avant / pendant / après » chart: mean cumulated abnormal return, sessions −5 to +5. */
export interface NewsPathChart {
  width: number;
  height: number;
  positive: string;
  negative: string;
  zeroY: number;
  dayZeroX: number;
  /** Largest absolute value on the axis, as a fraction (the axis is symmetric). */
  yMax: number;
  ticks: { x: number; label: string }[];
  points: { x: number; y: number; series: 'POSITIVE' | 'NEGATIVE'; value: number; day: number }[];
}

const WIDTH = 1000;
const HEIGHT = 300;
const PAD = 24;

export function newsPathChart(positive: readonly number[], negative: readonly number[]): NewsPathChart {
  const n = Math.max(positive.length, negative.length);
  const all = [...positive, ...negative].map(Math.abs);
  const yMax = Math.max(0.001, ...all) * 1.15;
  const x = (i: number) => PAD + (i / Math.max(1, n - 1)) * (WIDTH - 2 * PAD);
  const y = (v: number) => HEIGHT / 2 - (v / yMax) * (HEIGHT / 2 - PAD);
  const line = (values: readonly number[]) => values.map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(v).toFixed(1)}`).join(' ');
  const half = Math.floor(n / 2);
  return {
    width: WIDTH,
    height: HEIGHT,
    positive: line(positive),
    negative: line(negative),
    zeroY: y(0),
    dayZeroX: x(half),
    yMax,
    ticks: Array.from({ length: n }, (_, i) => ({ x: x(i), label: i === half ? 'J' : `${i - half > 0 ? '+' : ''}${i - half}` })),
    points: [
      ...positive.map((v, i) => ({ x: x(i), y: y(v), series: 'POSITIVE' as const, value: v, day: i - half })),
      ...negative.map((v, i) => ({ x: x(i), y: y(v), series: 'NEGATIVE' as const, value: v, day: i - half })),
    ],
  };
}
