import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { AiApi, type AiModelCard } from '@pif/core/api/ai-api';
import { StressApi } from '@pif/core/api/stress-api';
import { NEUTRAL, aiEstimate, catalog, modelCard, result } from '@pif/stress/stress-testing.fixtures';
import { points, signedPercent, variableLabel, verdictOf } from './ai-text';
import { ExplainPage } from './explain.page';
import { barBounds } from './gap-bar.component';
import { StressPage } from './stress.page';

const text = (el: Element | null | undefined) => el?.textContent?.replace(/[\s\u00a0\u202f]+/g, ' ').trim() ?? '';
const wait = (ms = 0) => new Promise((done) => setTimeout(done, ms));

describe('what the laboratory says of a model', () => {
  const card = (test: object) => ({ metrics: { test: { n: 1000, r2OutOfSample: 0.01, icT: 3.4, hitRate: 0.53, majorityHitRate: 0.52, ...test } } }) as unknown as AiModelCard;

  it('claims a signal only when it is measurable and beats the more frequent direction', () => {
    expect(verdictOf(card({}))).toBe('modest');
    expect(verdictOf(card({ icT: 2.4 }))).toBe('weak');
    expect(verdictOf(card({ hitRate: 0.51 }))).toBe('weak');
    expect(verdictOf(card({ r2OutOfSample: -0.002 }))).toBe('none');
    expect(verdictOf(card({ n: 0 }))).toBe('unjudged');
  });

  it('writes signs and points the French way, and gives no sign to zero', () => {
    expect(text({ textContent: signedPercent(-0.0123) } as Element)).toBe('\u22121,23 %');
    expect(signedPercent(-0.00001)).not.toContain('\u2212');
    expect(text({ textContent: points(0.012) } as Element)).toBe('+1,2 pt');
    expect(variableLabel('momentum_20j')).toBe('Tendance du mois');
  });

  it('keeps zero inside the bars', () => {
    expect(barBounds([2, 5]).low).toBe(0);
    expect(barBounds([-4, -1]).high).toBeGreaterThanOrEqual(0);
  });
});

describe('explanation of a share (new look)', () => {
  it('asks the model again with the values on the sliders, then goes back to the real ones', async () => {
    const variable = (feature: string, value: number, contribution: number) => ({ feature, value, actual: value, min: -0.1, max: 0.1, contribution, curve: [-0.001, 0, 0.001] });
    const explainShare = vi.fn((_model: string, _market: string, symbol: string, values?: number[]) =>
      Promise.resolve({
        modelId: 'market-return-gbm', symbol, ticker: symbol, name: symbol, baseline: 0.0001, actualPrediction: 0.0005, prediction: values ? 0.002 : 0.0005,
        variables: [variable('rendement_1j', values?.[0] ?? 0.01, 0.0003), variable('momentum_20j', values?.[1] ?? 0.02, 0.0001)],
      }),
    );
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: AiApi,
          useValue: {
            explainShare,
            model: () => Promise.resolve({ globalImportance: [], metrics: { test: { n: 0 } } }),
            predictions: () => Promise.resolve({ market: 'TN', predictions: [{ symbol: 'AAA', ticker: 'AAA', name: 'Alpha', predictedReturn: 0.0005 }] }),
          },
        },
      ],
    });
    const page = TestBed.createComponent(ExplainPage);
    const el = page.nativeElement as HTMLElement;
    await page.whenStable();
    await wait();
    await page.whenStable();
    expect(explainShare).toHaveBeenCalled();
    const before = explainShare.mock.calls.length;
    const slider = el.querySelector<HTMLInputElement>('input[type="range"]')!;
    slider.value = '0.05';
    slider.dispatchEvent(new Event('input', { bubbles: true }));
    await wait(320);
    await page.whenStable();
    expect(explainShare.mock.calls.length).toBe(before + 1);
    const last = explainShare.mock.calls.at(-1) as unknown[];
    expect(last.some((x) => Array.isArray(x) && x.length === 2)).toBe(true);
    expect(text(el)).toContain('+0,200 %');
  });
});

describe('bank stress test (new look)', () => {
  async function open() {
    const run = vi.fn().mockResolvedValue(result());
    const preview = vi.fn().mockResolvedValue({
      ready: true, modelVersion: 'x', factors: NEUTRAL,
      banks: (['BIAT', 'ATTIJARI', 'WIFAK'] as const).map((id) => ({ id, cet1Ratio: 0.05, lcr: 1.4, estimate: aiEstimate(0.05), outsideTrainingRange: [] })),
    });
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: StressApi, useValue: { catalog: () => Promise.resolve(catalog), model: () => Promise.resolve(modelCard), run, preview } }],
    });
    const page = TestBed.createComponent(StressPage);
    const settle = async () => {
      for (let i = 0; i < 4; i++) {
        await wait();
        await page.whenStable();
      }
    };
    await settle();
    return { el: page.nativeElement as HTMLElement, settle, run, preview };
  }

  it('names the bank that does not hold, and what it lacks', async () => {
    const { el, run } = await open();
    expect(run).toHaveBeenCalledTimes(1);
    expect(text(el.querySelector('.head .big'))).toBe('Wifak ne tient pas');
    expect(text(el)).toContain('4,9');
    expect(text(el)).toContain('de capital');
  });

  it('opens each view of the selected bank without an empty page', async () => {
    const { el, settle } = await open();
    const views = [...el.querySelectorAll<HTMLButtonElement>('button.k-switch')].filter((b) => ["D'où vient la baisse", 'Qui paie', 'Avant et après', 'Crédits', 'Face à la banque participative', "Estimation de l'IA", 'La banque'].includes(text(b)));
    expect(views).toHaveLength(7);
    for (const v of views) {
      v.click();
      await settle();
      expect(v.getAttribute('aria-pressed')).toBe('true');
      expect(text(v.closest('section')).length).toBeGreaterThan(200);
    }
  });
});
