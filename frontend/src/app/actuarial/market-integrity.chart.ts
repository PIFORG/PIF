import type { MonitorPoint } from '../core/api/actuarial-api';

/** Geometry of the two monitoring panels (hourly return, CUSUM statistic). Pure: same points, same drawing. */
export interface MonitorChart {
  width: number;
  returnHeight: number;
  statHeight: number;
  /** Hours not monitored: the estimation window and missing bars. */
  bands: { x: number; width: number; kind: 'ESTIMATION' | 'MISSING' }[];
  returnPath: string;
  zeroY: number;
  returnMax: number;
  statPath: string;
  statMax: number;
  thresholdY: number;
  pumpX: number;
  signals: { x: number; y: number; series: 'RETURN' | 'VOLUME'; hour: number }[];
  /** Every 24 h; {@code major} every 48 h (and τ), the only ones kept on small screens. */
  ticks: { x: number; label: string; major: boolean }[];
}

export const CHART_WIDTH = 1000;
const RETURN_HEIGHT = 170;
const STAT_HEIGHT = 110;

export function monitorChart(points: readonly MonitorPoint[], threshold: number): MonitorChart {
  const n = points.length;
  const x = (i: number) => (n > 1 ? (i / (n - 1)) * CHART_WIDTH : 0);
  const step = n > 1 ? CHART_WIDTH / (n - 1) : CHART_WIDTH;

  const returnMax = Math.max(1e-9, ...points.map((p) => Math.abs(p.ret ?? 0)));
  const yReturn = (r: number) => RETURN_HEIGHT / 2 - (r / returnMax) * (RETURN_HEIGHT / 2 - 6);
  const stat = (p: MonitorPoint) => (p.phase === 'MONITORED' ? Math.max(p.up, p.down) : 0);
  const statMax = Math.max(threshold * 1.4, ...points.map(stat));
  const yStat = (s: number) => STAT_HEIGHT - (s / statMax) * (STAT_HEIGHT - 4);

  const bands: MonitorChart['bands'] = [];
  points.forEach((p, i) => {
    if (p.phase === 'MONITORED') return;
    const last = bands.at(-1);
    const left = Math.max(0, x(i) - step / 2);
    if (last && last.kind === p.phase && Math.abs(last.x + last.width - left) < 1e-6) last.width = Math.min(CHART_WIDTH, x(i) + step / 2) - last.x;
    else bands.push({ x: left, width: Math.min(CHART_WIDTH, x(i) + step / 2) - left, kind: p.phase });
  });

  return {
    width: CHART_WIDTH,
    returnHeight: RETURN_HEIGHT,
    statHeight: STAT_HEIGHT,
    bands,
    returnPath: path(points.map((p, i) => (p.ret === null ? null : [x(i), yReturn(p.ret)]))),
    zeroY: yReturn(0),
    returnMax,
    statPath: path(points.map((p, i) => (p.phase === 'MONITORED' ? [x(i), yStat(stat(p))] : null))),
    statMax,
    thresholdY: yStat(threshold),
    pumpX: x(Math.max(0, points.findIndex((p) => p.hour === 0))),
    signals: points.flatMap((p, i) => [
      ...(p.signal ? [{ x: x(i), y: yReturn(p.ret ?? 0), series: 'RETURN' as const, hour: p.hour }] : []),
      ...(p.volumeSignal ? [{ x: x(i), y: 6, series: 'VOLUME' as const, hour: p.hour }] : []),
    ]),
    ticks: points.flatMap((p, i) => (p.hour % 24 === 0 ? [{ x: x(i), label: p.hour === 0 ? 'τ' : `${p.hour > 0 ? '+' : ''}${p.hour} h`, major: p.hour % 48 === 0 }] : [])),
  };
}

/** SVG path through the defined points; a null breaks the line. */
function path(coords: ([number, number] | null)[]): string {
  let d = '';
  let pen = false;
  for (const c of coords) {
    if (c === null) {
      pen = false;
      continue;
    }
    d += `${pen ? 'L' : 'M'}${c[0].toFixed(1)} ${c[1].toFixed(1)}`;
    pen = true;
  }
  return d;
}
