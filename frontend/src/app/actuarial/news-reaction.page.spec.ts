import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AiApi, type NewsReaction, type NewsToneGroup, type NewsWindowStat } from '../core/api/ai-api';
import { getText, settle, waitFor } from './actuarial-testing';
import { newsPathChart } from './news-reaction.chart';
import { NewsReactionPage } from './news-reaction.page';

/** Fixtures shaped like the API response; the figures are illustrative test data, not engine output. */
function stat(label: string, mean: number, p: number): NewsWindowStat {
  return { label, mean, t: mean > 0 ? 2.1 : -2.1, p, sessions: 150, shareAbove: 0.5, shareAboveInterval: { lower: 0.46, upper: 0.54 } };
}

function group(events: number, sign: number): NewsToneGroup {
  return {
    events,
    windows: {
      BEFORE: stat('Avant (5 séances)', 0.004 * sign, 0.01),
      SESSION: stat('Séance de la nouvelle', 0.001 * sign, 0.02),
      NEXT: stat('Séance suivante', -0.0004 * sign, 0.7),
      AFTER: stat('Après (5 séances)', -0.001 * sign, 0.9),
    },
    path: Array.from({ length: 11 }, (_, i) => sign * 0.001 * Math.min(i, 6)),
  };
}

const study: NewsReaction = {
  market: 'US',
  marketLabel: 'New York',
  method: 'Étude d’événement',
  scope: 'Étude rétrospective',
  available: true,
  lastSession: '2026-12-22',
  events: 3745,
  sessions: 160,
  from: '2026-04-29',
  to: '2026-12-15',
  byTone: { POSITIVE: group(673, 1), NEGATIVE: group(802, -1), NEUTRAL: group(2270, 0) },
  gap: { events: 3745, BEFORE: { label: 'Avant', gap: 0.009, p: 0.0004 }, SESSION: { label: 'Séance', gap: 0.003, p: 0.003 }, NEXT: { label: 'Suivante', gap: 0, p: 0.65 }, AFTER: { label: 'Après', gap: -0.0013, p: 0.57 } },
  gapOutsideSession: { events: 1179, BEFORE: { label: 'Avant', gap: 0.0026, p: 0.58 }, SESSION: { label: 'Séance', gap: 0.0038, p: 0.075 } },
  eventsOutsideSession: 1179,
  extreme: { withNews: 0.066, withNewsCount: 3745, withoutNews: 0.044, withoutNewsCount: 1055, z: 2.68, p: 0.0037 },
  neutralShare: 0.606,
};

let api: { newsReaction: ReturnType<typeof vi.fn> };

async function render() {
  TestBed.configureTestingModule({ imports: [NewsReactionPage], providers: [provideRouter([]), { provide: AiApi, useValue: api }] });
  const fixture = TestBed.createComponent(NewsReactionPage);
  const root = fixture.nativeElement as HTMLElement;
  await settle(fixture);
  return { fixture, root };
}

describe('newsPathChart', () => {
  it('puts day J in the middle and the zero line in the middle of a symmetric axis', () => {
    const c = newsPathChart(group(1, 1).path!, group(1, -1).path!);
    expect(c.ticks.map((t) => t.label)).toEqual(['-5', '-4', '-3', '-2', '-1', 'J', '+1', '+2', '+3', '+4', '+5']);
    expect(c.dayZeroX).toBeCloseTo(c.width / 2, 6);
    expect(c.zeroY).toBeCloseTo(c.height / 2, 6);
    expect(c.points.find((p) => p.series === 'POSITIVE' && p.day === 5)!.y).toBeLessThan(c.zeroY);
    expect(c.points.find((p) => p.series === 'NEGATIVE' && p.day === 5)!.y).toBeGreaterThan(c.zeroY);
  });
});

describe('NewsReactionPage', () => {
  beforeEach(() => {
    api = { newsReaction: vi.fn().mockResolvedValue(study) };
  });

  it('asks New York and shows the three times of the analogy with their measured gaps', async () => {
    const { fixture, root } = await render();
    await waitFor(fixture, () => getText(root, 'Pré-pump → avant la nouvelle'));
    expect(api.newsReaction).toHaveBeenCalledWith('US');
    expect(root.textContent).toContain('+0,90 pt');
    expect(root.textContent).toContain('p < 0,001');
    expect(root.textContent).toContain('6,6 %');
    expect(root.querySelectorAll('.nr-table tbody tr').length).toBe(3);
    expect(root.querySelector('.nr-svg')).not.toBeNull();
  });

  it('says the pre-news move fades on news published while the market was closed', async () => {
    const { fixture, root } = await render();
    await waitFor(fixture, () => getText(root, 'Pré-pump → avant la nouvelle'));
    expect(root.textContent).toContain('ce n’est pas la preuve d’une fuite d’information');
    expect(root.textContent).not.toMatch(/prédit la hausse/i);
  });

  it('explains why the study is unavailable instead of inventing figures', async () => {
    api.newsReaction.mockResolvedValue({ market: 'US', marketLabel: 'New York', method: '', scope: '', available: false, summary: 'Trop peu de séances.' });
    const { fixture, root } = await render();
    await waitFor(fixture, () => getText(root, 'Étude indisponible'));
    expect(root.textContent).toContain('Trop peu de séances.');
    expect(root.querySelector('.nr-table')).toBeNull();
  });
});
