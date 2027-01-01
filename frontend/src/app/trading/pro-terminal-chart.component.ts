import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  output,
  untracked,
  viewChild,
} from '@angular/core';
import {
  CandlestickSeries,
  ColorType,
  CrosshairMode,
  HistogramSeries,
  LineSeries,
  createChart,
  createSeriesMarkers,
  type IChartApi,
  type ISeriesApi,
  type SeriesMarker,
  type SeriesType,
  type Time,
  type UTCTimestamp,
} from 'lightweight-charts';
import type { PriceHistoryPoint } from '../core/api/trading-api';

const UP = '#3cb87e';
const DOWN = '#e85a74';
const MA = '#5b9cff';
const RSI_COLOR = '#c9d4ef';
const MACD_LINE = '#5b9cff';
const SIGNAL_LINE = '#e8b86d';
const BG = '#070f22';
const GRID = 'rgba(91, 156, 255, 0.08)';
const TEXT = '#9aa8c7';

/** Colors of the chart. A view may pass its own palette; the default is the desk's navy terminal. */
export interface ChartPalette {
  up: string;
  down: string;
  ma: string;
  rsi: string;
  macd: string;
  signal: string;
  background: string;
  grid: string;
  text: string;
  /** Crosshair, pane separators and scale borders. */
  line: string;
  /** Background of the crosshair labels. */
  label: string;
}

export const DEFAULT_CHART_PALETTE: ChartPalette = {
  up: UP,
  down: DOWN,
  ma: MA,
  rsi: RSI_COLOR,
  macd: MACD_LINE,
  signal: SIGNAL_LINE,
  background: BG,
  grid: GRID,
  text: TEXT,
  line: 'rgba(91, 156, 255, 0.35)',
  label: '#0b1733',
};

interface Candle {
  time: UTCTimestamp;
  open: number;
  high: number;
  low: number;
  close: number;
}

interface TimedValue {
  time: UTCTimestamp;
  value: number;
}

interface TimedHist {
  time: UTCTimestamp;
  value: number;
  color: string;
}

/** Build OHLC candles from API points; synthesize from mid when OHLC is absent. */
/** A price leg is usable only when it is a positive number; illiquid BVMT lines (droits / delisted)
 * export open/high/low = 0 with only a real close, which would otherwise draw a candle from zero. */
function isPositivePrice(v: number | null | undefined): v is number {
  return v != null && Number.isFinite(v) && v > 0;
}

export function buildCandles(points: PriceHistoryPoint[]): Candle[] {
  const out: Candle[] = [];
  let prevMid: number | null = null;
  for (const p of points) {
    const time = toUtcTs(p.at);
    if (time == null) continue;
    // Real OHLC candle only when every leg is a positive price.
    if (isPositivePrice(p.open) && isPositivePrice(p.high) && isPositivePrice(p.low) && isPositivePrice(p.close)) {
      out.push({ time, open: p.open, high: p.high, low: p.low, close: p.close });
      prevMid = p.close;
      continue;
    }
    // Close-only (or partial) bar — e.g. an illiquid line with open/high/low = 0. Anchor on the real
    // close (then mid, then open) and draw a thin candle around it instead of a column from zero.
    const ref = isPositivePrice(p.close) ? p.close : isPositivePrice(p.mid) ? p.mid : isPositivePrice(p.open) ? p.open : null;
    if (ref == null) continue;
    const open = prevMid ?? ref;
    const close = ref;
    out.push({
      time,
      open,
      close,
      high: Math.max(open, close),
      low: Math.min(open, close),
    });
    prevMid = close;
  }
  // Lightweight Charts requires strictly ascending unique times.
  out.sort((a, b) => a.time - b.time);
  const dedup: Candle[] = [];
  for (const c of out) {
    if (dedup.length && dedup[dedup.length - 1].time === c.time) dedup[dedup.length - 1] = c;
    else dedup.push(c);
  }
  return dedup;
}

export function ema(closes: number[], period: number): (number | null)[] {
  const out: (number | null)[] = closes.map(() => null);
  if (closes.length < period || period < 1) return out;
  let sum = 0;
  for (let i = 0; i < period; i++) sum += closes[i];
  let prev = sum / period;
  out[period - 1] = prev;
  const k = 2 / (period + 1);
  for (let i = period; i < closes.length; i++) {
    prev = closes[i] * k + prev * (1 - k);
    out[i] = prev;
  }
  return out;
}

/** Period-weighted moving average (WMA). */
export function wma(closes: number[], period: number): (number | null)[] {
  const out: (number | null)[] = closes.map(() => null);
  if (closes.length < period || period < 1) return out;
  const denom = (period * (period + 1)) / 2;
  for (let i = period - 1; i < closes.length; i++) {
    let sum = 0;
    for (let j = 0; j < period; j++) sum += closes[i - period + 1 + j] * (j + 1);
    out[i] = sum / denom;
  }
  return out;
}

/** Wilder RSI. */
export function rsiWilder(closes: number[], period = 14): (number | null)[] {
  const out: (number | null)[] = closes.map(() => null);
  if (closes.length <= period) return out;
  let avgGain = 0;
  let avgLoss = 0;
  for (let i = 1; i <= period; i++) {
    const d = closes[i] - closes[i - 1];
    if (d >= 0) avgGain += d;
    else avgLoss -= d;
  }
  avgGain /= period;
  avgLoss /= period;
  out[period] = avgLoss === 0 ? 100 : 100 - 100 / (1 + avgGain / avgLoss);
  for (let i = period + 1; i < closes.length; i++) {
    const d = closes[i] - closes[i - 1];
    const gain = d > 0 ? d : 0;
    const loss = d < 0 ? -d : 0;
    avgGain = (avgGain * (period - 1) + gain) / period;
    avgLoss = (avgLoss * (period - 1) + loss) / period;
    out[i] = avgLoss === 0 ? 100 : 100 - 100 / (1 + avgGain / avgLoss);
  }
  return out;
}

export function macd(closes: number[], fast = 12, slow = 26, signalPeriod = 9): {
  macd: (number | null)[];
  signal: (number | null)[];
  histogram: (number | null)[];
} {
  const emaFast = ema(closes, fast);
  const emaSlow = ema(closes, slow);
  const macdLine: (number | null)[] = closes.map((_, i) =>
    emaFast[i] != null && emaSlow[i] != null ? (emaFast[i] as number) - (emaSlow[i] as number) : null,
  );
  // Signal EMA only on defined MACD points (skip leading nulls).
  const defined: number[] = [];
  const definedIdx: number[] = [];
  for (let i = 0; i < macdLine.length; i++) {
    if (macdLine[i] != null) {
      defined.push(macdLine[i] as number);
      definedIdx.push(i);
    }
  }
  const signalOnDefined = ema(defined, signalPeriod);
  const signal: (number | null)[] = closes.map(() => null);
  for (let j = 0; j < definedIdx.length; j++) {
    signal[definedIdx[j]] = signalOnDefined[j];
  }
  const histogram: (number | null)[] = closes.map((_, i) =>
    macdLine[i] != null && signal[i] != null ? (macdLine[i] as number) - (signal[i] as number) : null,
  );
  return { macd: macdLine, signal, histogram };
}

function toUtcTs(iso: string): UTCTimestamp | null {
  const ms = Date.parse(iso);
  if (!Number.isFinite(ms)) return null;
  return Math.floor(ms / 1000) as UTCTimestamp;
}

function shockMarkers(candles: Candle[], shocks: ChartShock[]): SeriesMarker<Time>[] {
  if (!shocks.length || !candles.length) return [];
  const byDay = new Map<string, UTCTimestamp>();
  for (const c of candles) byDay.set(new Date(c.time * 1000).toISOString().slice(0, 10), c.time);
  const out: SeriesMarker<Time>[] = [];
  for (const s of [...shocks].sort((a, b) => a.date.localeCompare(b.date))) {
    const time = byDay.get(s.date.slice(0, 10));
    if (time == null) continue;
    const hot = s.severity === 'CRITICAL' || s.severity === 'HIGH';
    const label = s.label.length > 32 ? `${s.label.slice(0, 30)}…` : s.label;
    out.push({
      time,
      position: 'aboveBar',
      color: hot ? '#e85a74' : '#e8b86d',
      shape: 'arrowDown',
      text: label,
    });
  }
  // Two events a few sessions apart would write over each other: the second keeps its arrow only.
  const at = new Map(candles.map((c, i) => [c.time as Time, i]));
  let labelled = -Infinity;
  for (const m of out) {
    const i = at.get(m.time)!;
    if (i - labelled < candles.length / 4) m.text = undefined;
    else labelled = i;
  }
  return out;
}

function lineData(times: UTCTimestamp[], values: (number | null)[]): TimedValue[] {
  const out: TimedValue[] = [];
  for (let i = 0; i < times.length; i++) {
    const v = values[i];
    if (v == null || !Number.isFinite(v)) continue;
    out.push({ time: times[i], value: v });
  }
  return out;
}

/** Candles plus every overlay, index-aligned. All indicators are causal: value i only uses bars 0..i. */
export interface ChartFrames {
  candles: Candle[];
  wma: (number | null)[];
  rsi: (number | null)[];
  macd: (number | null)[];
  signal: (number | null)[];
  histogram: (number | null)[];
}

export function buildFrames(points: PriceHistoryPoint[]): ChartFrames {
  const candles = buildCandles(points);
  const closes = candles.map((c) => c.close);
  const m = macd(closes, 12, 26, 9);
  return { candles, wma: wma(closes, 9), rsi: rsiWilder(closes, 14), macd: m.macd, signal: m.signal, histogram: m.histogram };
}

/** Bars drawn at once before a replay starts unrolling (gives the price scale a first range). */
export const REPLAY_SEED_BARS = 30;
/** One recorded session every 16 ms ≈ 60 sessions per second, shown to users as "×60". */
export const REPLAY_INTERVAL_MS = 16;
/** Speeds offered to users: ×N = N recorded sessions per second. */
export const REPLAY_SPEEDS = [1, 10, 60] as const;
export type ReplaySpeed = (typeof REPLAY_SPEEDS)[number];

/** Delay between two replayed bars at speed ×N (×60 → 16 ms, ×10 → 100 ms, ×1 → 1000 ms). */
export function replayIntervalForSpeed(speed: number): number {
  return Math.max(1, Math.floor(1000 / Math.max(1, speed)));
}

export interface ReplayProgress {
  /** Bars currently drawn. */
  shown: number;
  total: number;
  /** Session date (YYYY-MM-DD) of the last drawn bar. */
  date: string;
  done: boolean;
}

/** Bars that should be on screen {@code elapsedMs} after the replay started (time-based, frame-rate independent). */
export function replayBarsDue(seed: number, elapsedMs: number, stepMs: number, total: number): number {
  const extra = Math.floor(Math.max(0, elapsedMs) / Math.max(1, stepMs));
  return Math.min(total, seed + extra);
}

/** Progress once {@code shown} bars are on screen (clamped to the series). */
export function replayProgressAt(candles: { time: number }[], shown: number): ReplayProgress {
  const total = candles.length;
  const n = Math.max(0, Math.min(shown, total));
  const last = n > 0 ? candles[n - 1] : null;
  return {
    shown: n,
    total,
    date: last ? new Date(last.time * 1000).toISOString().slice(0, 10) : '',
    done: n >= total,
  };
}

function histBar(time: UTCTimestamp, v: number): TimedHist {
  return { time, value: v, color: v >= 0 ? 'rgba(60, 184, 126, 0.55)' : 'rgba(232, 90, 116, 0.55)' };
}

interface ChartSeries {
  candles: ISeriesApi<SeriesType>;
  wma: ISeriesApi<SeriesType>;
  rsi: ISeriesApi<SeriesType>;
  histogram: ISeriesApi<SeriesType>;
  macd: ISeriesApi<SeriesType>;
  signal: ISeriesApi<SeriesType>;
}

/**
 * TradingView-style multi-pane terminal chart for the desk: candles + WMA + RSI + MACD.
 * Indicators are computed client-side from closes already loaded with history.
 * With [replay] the recorded bars unroll one by one through series.update() instead of being drawn at once.
 */
export interface ChartShock {
  date: string;
  label: string;
  severity?: string;
}

@Component({
  selector: 'mtr-pro-terminal-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'tr-proChartHost' },
  template: `
    <figure class="tr-proChart" [attr.aria-label]="summary()">
      <figcaption class="tr-proChartLegend">
        <span class="tr-proChip tr-proChipMa">WMA 9 · moyenne pondérée</span>
        <span class="tr-proChip">RSI 14</span>
        <span class="tr-proChip">MACD 12/26/9</span>
      </figcaption>
      <div #canvasHost class="tr-proChartCanvas" role="img" [attr.aria-label]="summary()"></div>
    </figure>
  `,
})
export class ProTerminalChartComponent {
  readonly symbol = input.required<string>();
  readonly points = input.required<PriceHistoryPoint[]>();
  readonly height = input(420);
  readonly palette = input<ChartPalette>(DEFAULT_CHART_PALETTE);
  readonly shocks = input<ChartShock[]>([]);
  /** Unroll the bars one by one (accelerated replay of recorded sessions) instead of drawing them at once. */
  readonly replay = input(false);
  /** Delay between two replayed bars. */
  readonly replayIntervalMs = input(REPLAY_INTERVAL_MS);
  /** Bump to restart the replay from the beginning. */
  readonly replayRun = input(0);
  /** Freeze the replay on the current bar; resuming continues from there (no restart). */
  readonly replayPaused = input(false);
  /** Emitted after every replayed bar (and once when the replay starts). */
  readonly replayProgress = output<ReplayProgress>();
  /**
   * Live tape: continuously append synthetic random-walk bars so the curve keeps moving. For SIMULATED
   * (fictional) instruments only — faking live ticks on real market data would be dishonest. Mutually
   * exclusive with [replay].
   */
  readonly live = input(false);
  /** Delay between two live ticks, in ms. */
  readonly liveIntervalMs = input(1500);

  private readonly host = viewChild<ElementRef<HTMLDivElement>>('canvasHost');
  private readonly destroyRef = inject(DestroyRef);

  private chart: IChartApi | null = null;
  private resizeObs: ResizeObserver | null = null;
  private replayTimer: number | null = null;
  private liveTimer: number | null = null;
  private liveSeries: ChartSeries | null = null;
  private livePoints: PriceHistoryPoint[] = [];
  /**
   * Live replay state. Pacing is anchored: bars due = anchorShown + elapsed-since-anchorTime / step, so pausing or
   * changing speed re-anchors and continues from the current bar instead of redrawing the chart.
   */
  private run: {
    series: ChartSeries;
    frames: ReturnType<typeof buildFrames>;
    shown: number;
    anchorShown: number;
    anchorTime: number;
    step: number;
  } | null = null;

  protected readonly summary = computed(() => {
    const symbol = this.symbol();
    const pts = this.points();
    const n = pts.length;
    if (n === 0) return `Graphique ${symbol} : aucune donnée.`;
    const first = pts[0];
    const last = pts[n - 1];
    const hasOhlc = last.open != null && last.close != null;
    const kind = this.replay() ? ' — rejeu historique accéléré' : '';
    return `${symbol}, ${n} barres${hasOhlc ? ' OHLC' : ' (synthèse mid)'}${kind} : de ${first.mid.toFixed(3)} à ${last.mid.toFixed(3)} DT.`;
  });

  constructor() {
    effect(() => {
      const pts = this.points();
      const symbol = this.symbol();
      const h = this.height();
      const shocks = this.shocks();
      const replay = this.replay();
      const live = this.live();
      this.palette();
      this.replayRun();
      // Ensure view child is resolved after first render.
      const el = this.host()?.nativeElement;
      if (!el) return;
      untracked(() => this.render(el, pts, symbol, h, shocks, replay, live));
    });

    // Pause / resume / speed: never redraws, only re-anchors the clock of the running replay.
    effect(() => {
      const paused = this.replayPaused();
      const step = Math.max(1, this.replayIntervalMs());
      untracked(() => {
        const run = this.run;
        if (!run) return;
        this.stopReplay();
        run.step = step;
        if (!paused) this.startReplay();
      });
    });

    this.destroyRef.onDestroy(() => this.teardown());
  }

  private stopReplay(): void {
    if (this.replayTimer != null) window.cancelAnimationFrame(this.replayTimer);
    this.replayTimer = null;
  }

  /** (Re)starts the animation from the current bar at the current step. */
  private startReplay(): void {
    const run = this.run;
    if (!run || run.shown >= run.frames.candles.length) return;
    run.anchorShown = run.shown;
    run.anchorTime = performance.now();
    const tick = (now: number) => {
      if (!this.chart || this.run !== run) return this.stopReplay();
      const due = replayBarsDue(run.anchorShown, now - run.anchorTime, run.step, run.frames.candles.length);
      while (run.shown < due) {
        this.updateFrame(run.series, run.frames, run.shown);
        run.shown += 1;
      }
      const progress = replayProgressAt(run.frames.candles, run.shown);
      this.replayProgress.emit(progress);
      if (progress.done) return this.stopReplay();
      this.replayTimer = window.requestAnimationFrame(tick);
    };
    this.replayTimer = window.requestAnimationFrame(tick);
  }

  private stopLive(): void {
    if (this.liveTimer != null) window.clearInterval(this.liveTimer);
    this.liveTimer = null;
    this.liveSeries = null;
    this.livePoints = [];
  }

  /** Simulated-instrument live tape: append a fresh random-walk bar every tick so the curve keeps advancing. */
  private startLive(series: ChartSeries, basePoints: PriceHistoryPoint[]): void {
    this.liveSeries = series;
    this.livePoints = basePoints.slice();
    const step = Math.max(300, this.liveIntervalMs());
    this.liveTimer = window.setInterval(() => this.liveTick(), step);
  }

  private liveTick(): void {
    const pts = this.livePoints;
    const series = this.liveSeries;
    if (!this.chart || !series || pts.length < 2) return;
    const last = pts[pts.length - 1];
    const base = last.close ?? last.mid;
    if (!Number.isFinite(base) || base <= 0) return;
    // ≈ Gaussian around 0 (sum of three uniforms), ~0.6 % std move per tick — visible but not wild.
    const g = Math.random() + Math.random() + Math.random() - 1.5;
    const close = Math.max(0.001, base * (1 + g * 0.006));
    const open = base;
    const high = Math.max(open, close) * (1 + Math.random() * 0.002);
    const low = Math.min(open, close) * (1 - Math.random() * 0.002);
    const at = new Date(Date.parse(last.at) + 60_000).toISOString();
    pts.push({ at, mid: close, open, high, low, close } as PriceHistoryPoint);
    if (pts.length > 2000) pts.splice(0, pts.length - 2000);
    const frames = buildFrames(pts);
    this.updateFrame(series, frames, frames.candles.length - 1);
  }

  private teardown(): void {
    this.stopReplay();
    this.stopLive();
    this.run = null;
    this.resizeObs?.disconnect();
    this.resizeObs = null;
    this.chart?.remove();
    this.chart = null;
  }

  private render(
    el: HTMLDivElement,
    points: PriceHistoryPoint[],
    _symbol: string,
    height: number,
    shocks: ChartShock[] = [],
    replay = false,
    live = false,
  ): void {
    this.teardown();
    const frames = buildFrames(points);
    const { candles } = frames;
    if (candles.length < 2) {
      el.replaceChildren();
      return;
    }

    const c = this.palette();
    const chart = createChart(el, {
      width: el.clientWidth || el.parentElement?.clientWidth || 640,
      height,
      layout: {
        background: { type: ColorType.Solid, color: c.background },
        textColor: c.text,
        fontSize: 11,
        panes: {
          separatorColor: c.line,
          separatorHoverColor: c.line,
        },
      },
      grid: {
        vertLines: { color: c.grid },
        horzLines: { color: c.grid },
      },
      crosshair: {
        mode: CrosshairMode.Normal,
        vertLine: { color: c.line, width: 1, style: 2, labelBackgroundColor: c.label },
        horzLine: { color: c.line, width: 1, style: 2, labelBackgroundColor: c.label },
      },
      rightPriceScale: {
        borderColor: c.line,
        scaleMargins: { top: 0.08, bottom: 0.08 },
      },
      timeScale: {
        borderColor: c.line,
        timeVisible: true,
        secondsVisible: false,
      },
    });
    this.chart = chart;
    const series = this.addSeries(chart, height);

    // Replay: draw a short seed, then unroll the remaining recorded bars one by one.
    const seed = replay ? Math.min(REPLAY_SEED_BARS, candles.length) : candles.length;
    this.setFrames(series, frames, seed);
    if (!replay) {
      const markers = shockMarkers(candles, shocks);
      if (markers.length) createSeriesMarkers(series.candles, markers);
    }
    chart.timeScale().fitContent();

    this.resizeObs = new ResizeObserver((entries) => {
      const w = entries[0]?.contentRect.width;
      if (!w || !this.chart) return;
      this.chart.applyOptions({ width: Math.floor(w), height });
    });
    this.resizeObs.observe(el);

    if (live && !replay) this.startLive(series, points);
    if (!replay) return;
    // Pace by elapsed time, not by timer ticks: each animation frame appends every bar that is due, so the
    // replay keeps its rate even when frames or timers are slowed by a busy page.
    this.run = { series, frames, shown: seed, anchorShown: seed, anchorTime: 0, step: Math.max(1, this.replayIntervalMs()) };
    this.replayProgress.emit(replayProgressAt(candles, seed));
    if (!this.replayPaused()) this.startReplay();
  }

  private addSeries(chart: IChartApi, height: number): ChartSeries {
    const c = this.palette();
    const candles = chart.addSeries(
      CandlestickSeries,
      {
        upColor: c.up,
        downColor: c.down,
        borderVisible: false,
        wickUpColor: c.up,
        wickDownColor: c.down,
        lastValueVisible: true,
        priceLineVisible: true,
        priceLineColor: c.line,
        priceLineWidth: 1,
      },
      0,
    );
    const wmaApi = chart.addSeries(
      LineSeries,
      { color: c.ma, lineWidth: 2, lastValueVisible: false, priceLineVisible: false, crosshairMarkerVisible: false },
      0,
    );
    const rsiApi = chart.addSeries(
      LineSeries,
      {
        color: c.rsi,
        lineWidth: 1,
        lastValueVisible: true,
        priceLineVisible: false,
        priceFormat: { type: 'price', precision: 1, minMove: 0.1 },
      },
      1,
    );
    rsiApi.createPriceLine({ price: 70, color: 'rgba(232, 90, 116, 0.45)', lineWidth: 1, lineStyle: 2, axisLabelVisible: false });
    rsiApi.createPriceLine({ price: 30, color: 'rgba(60, 184, 126, 0.45)', lineWidth: 1, lineStyle: 2, axisLabelVisible: false });
    const histApi = chart.addSeries(
      HistogramSeries,
      { priceLineVisible: false, lastValueVisible: false, priceFormat: { type: 'price', precision: 4, minMove: 0.0001 } },
      2,
    );
    const macdApi = chart.addSeries(
      LineSeries,
      { color: c.macd, lineWidth: 1, lastValueVisible: false, priceLineVisible: false },
      2,
    );
    const signalApi = chart.addSeries(
      LineSeries,
      { color: c.signal, lineWidth: 1, lastValueVisible: false, priceLineVisible: false },
      2,
    );
    const panes = chart.panes();
    if (panes[1]) panes[1].setHeight(Math.max(56, Math.round(height * 0.16)));
    if (panes[2]) panes[2].setHeight(Math.max(64, Math.round(height * 0.2)));
    return { candles, wma: wmaApi, rsi: rsiApi, histogram: histApi, macd: macdApi, signal: signalApi };
  }

  /** Draws the first {@code count} frames at once. */
  private setFrames(s: ChartSeries, f: ChartFrames, count: number): void {
    const candles = f.candles.slice(0, count);
    const times = candles.map((c) => c.time);
    s.candles.setData(candles);
    s.wma.setData(lineData(times, f.wma));
    s.rsi.setData(lineData(times, f.rsi));
    const hist: TimedHist[] = [];
    for (let i = 0; i < times.length; i++) {
      const v = f.histogram[i];
      if (v != null && Number.isFinite(v)) hist.push(histBar(times[i], v));
    }
    s.histogram.setData(hist);
    s.macd.setData(lineData(times, f.macd));
    s.signal.setData(lineData(times, f.signal));
  }

  /** Appends frame {@code i} with series.update() — the live-unrolling path of the replay. */
  private updateFrame(s: ChartSeries, f: ChartFrames, i: number): void {
    const c = f.candles[i];
    if (!c) return;
    s.candles.update(c);
    const put = (api: ISeriesApi<SeriesType>, v: number | null) => {
      if (v != null && Number.isFinite(v)) api.update({ time: c.time, value: v });
    };
    put(s.wma, f.wma[i]);
    put(s.rsi, f.rsi[i]);
    const h = f.histogram[i];
    if (h != null && Number.isFinite(h)) s.histogram.update(histBar(c.time, h));
    put(s.macd, f.macd[i]);
    put(s.signal, f.signal[i]);
  }
}
