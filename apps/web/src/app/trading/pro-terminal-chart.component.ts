import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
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
  type SeriesMarker,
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
  for (const s of shocks) {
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
  out.sort((a, b) => Number(a.time) - Number(b.time));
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

/**
 * TradingView-style multi-pane terminal chart for the desk: candles + WMA + RSI + MACD.
 * Indicators are computed client-side from closes already loaded with history.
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
  readonly shocks = input<ChartShock[]>([]);

  private readonly host = viewChild<ElementRef<HTMLDivElement>>('canvasHost');
  private readonly destroyRef = inject(DestroyRef);

  private chart: IChartApi | null = null;
  private resizeObs: ResizeObserver | null = null;

  protected readonly summary = computed(() => {
    const symbol = this.symbol();
    const pts = this.points();
    const n = pts.length;
    if (n === 0) return `Graphique ${symbol} : aucune donnée.`;
    const first = pts[0];
    const last = pts[n - 1];
    const hasOhlc = last.open != null && last.close != null;
    return `${symbol}, ${n} barres${hasOhlc ? ' OHLC' : ' (synthèse mid)'} : de ${first.mid.toFixed(3)} à ${last.mid.toFixed(3)} DT.`;
  });

  constructor() {
    effect(() => {
      const pts = this.points();
      const symbol = this.symbol();
      const h = this.height();
      const shocks = this.shocks();
      // Ensure view child is resolved after first render.
      const el = this.host()?.nativeElement;
      if (!el) return;
      untracked(() => this.render(el, pts, symbol, h, shocks));
    });

    this.destroyRef.onDestroy(() => this.teardown());
  }

  private teardown(): void {
    this.resizeObs?.disconnect();
    this.resizeObs = null;
    this.chart?.remove();
    this.chart = null;
  }

  private render(el: HTMLDivElement, points: PriceHistoryPoint[], _symbol: string, height: number, shocks: ChartShock[] = []): void {
    this.teardown();
    const candles = buildCandles(points);
    if (candles.length < 2) {
      el.replaceChildren();
      return;
    }

    const closes = candles.map((c) => c.close);
    const times = candles.map((c) => c.time);
    const wma9 = wma(closes, 9);
    const rsi = rsiWilder(closes, 14);
    const macdSeries = macd(closes, 12, 26, 9);

    const chart = createChart(el, {
      width: el.clientWidth || el.parentElement?.clientWidth || 640,
      height,
      layout: {
        background: { type: ColorType.Solid, color: BG },
        textColor: TEXT,
        fontSize: 11,
        panes: {
          separatorColor: 'rgba(91, 156, 255, 0.18)',
          separatorHoverColor: 'rgba(91, 156, 255, 0.28)',
        },
      },
      grid: {
        vertLines: { color: GRID },
        horzLines: { color: GRID },
      },
      crosshair: {
        mode: CrosshairMode.Normal,
        vertLine: { color: 'rgba(91, 156, 255, 0.35)', width: 1, style: 2, labelBackgroundColor: '#0b1733' },
        horzLine: { color: 'rgba(91, 156, 255, 0.35)', width: 1, style: 2, labelBackgroundColor: '#0b1733' },
      },
      rightPriceScale: {
        borderColor: 'rgba(91, 156, 255, 0.15)',
        scaleMargins: { top: 0.08, bottom: 0.08 },
      },
      timeScale: {
        borderColor: 'rgba(91, 156, 255, 0.15)',
        timeVisible: true,
        secondsVisible: false,
      },
    });
    this.chart = chart;

    const candlesApi = chart.addSeries(
      CandlestickSeries,
      {
        upColor: UP,
        downColor: DOWN,
        borderVisible: false,
        wickUpColor: UP,
        wickDownColor: DOWN,
        lastValueVisible: true,
        priceLineVisible: true,
        priceLineColor: 'rgba(91, 156, 255, 0.55)',
        priceLineWidth: 1,
      },
      0,
    );
    candlesApi.setData(candles);
    const markers = shockMarkers(candles, shocks);
    if (markers.length) createSeriesMarkers(candlesApi, markers);

    const maApi = chart.addSeries(
      LineSeries,
      {
        color: MA,
        lineWidth: 2,
        lastValueVisible: false,
        priceLineVisible: false,
        crosshairMarkerVisible: false,
      },
      0,
    );
    maApi.setData(lineData(times, wma9));

    const rsiApi = chart.addSeries(
      LineSeries,
      {
        color: RSI_COLOR,
        lineWidth: 1,
        lastValueVisible: true,
        priceLineVisible: false,
        priceFormat: { type: 'price', precision: 1, minMove: 0.1 },
      },
      1,
    );
    rsiApi.setData(lineData(times, rsi));
    rsiApi.createPriceLine({ price: 70, color: 'rgba(232, 90, 116, 0.45)', lineWidth: 1, lineStyle: 2, axisLabelVisible: false });
    rsiApi.createPriceLine({ price: 30, color: 'rgba(60, 184, 126, 0.45)', lineWidth: 1, lineStyle: 2, axisLabelVisible: false });

    const hist: TimedHist[] = [];
    for (let i = 0; i < times.length; i++) {
      const v = macdSeries.histogram[i];
      if (v == null || !Number.isFinite(v)) continue;
      hist.push({ time: times[i], value: v, color: v >= 0 ? 'rgba(60, 184, 126, 0.55)' : 'rgba(232, 90, 116, 0.55)' });
    }
    const histApi = chart.addSeries(
      HistogramSeries,
      {
        priceLineVisible: false,
        lastValueVisible: false,
        priceFormat: { type: 'price', precision: 4, minMove: 0.0001 },
      },
      2,
    );
    histApi.setData(hist);

    const macdApi = chart.addSeries(
      LineSeries,
      {
        color: MACD_LINE,
        lineWidth: 1,
        lastValueVisible: false,
        priceLineVisible: false,
      },
      2,
    );
    macdApi.setData(lineData(times, macdSeries.macd));

    const signalApi = chart.addSeries(
      LineSeries,
      {
        color: SIGNAL_LINE,
        lineWidth: 1,
        lastValueVisible: false,
        priceLineVisible: false,
      },
      2,
    );
    signalApi.setData(lineData(times, macdSeries.signal));

    const panes = chart.panes();
    if (panes[1]) panes[1].setHeight(Math.max(56, Math.round(height * 0.16)));
    if (panes[2]) panes[2].setHeight(Math.max(64, Math.round(height * 0.2)));

    chart.timeScale().fitContent();

    this.resizeObs = new ResizeObserver((entries) => {
      const w = entries[0]?.contentRect.width;
      if (!w || !this.chart) return;
      this.chart.applyOptions({ width: Math.floor(w), height });
    });
    this.resizeObs.observe(el);
  }
}
