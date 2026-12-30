import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { EchoApi, type EchoAnswer, type EchoEvidence } from '@pif/core/echo/echo-api';
import { EchoContextService } from '@pif/core/echo/echo-context.service';
import { EchoAvatar3dComponent } from '@pif/echo/echo-avatar-3d.component';
import { rememberInstrumentNames } from '@pif/shared/instrument-label/instrument-label';
import { Component, input } from '@angular/core';
import { AnswerCardComponent } from './answer-card.component';
import { figure, readable } from './answer-text';
import { FinboursaPanelComponent } from './finboursa-panel.component';

@Component({ selector: 'mtr-echo-avatar-3d', template: '' })
class StillAvatar {
  readonly speaking = input(false);
  readonly listening = input(false);
  readonly thinking = input(false);
}

const ev = (p: Partial<EchoEvidence>): EchoEvidence => ({ kind: 'CALCULATED', kindLabel: 'Calcul', label: 'x', value: null, unit: null, source: null, ...p });

function answer(p: Partial<EchoAnswer> = {}): EchoAnswer {
  return {
    intent: 'PORTFOLIO_PERFORMANCE', status: 'COMPLETE', answer: 'Réponse.', speech: null, context: {}, evidence: [], dataAsOf: null,
    riskFlags: [], suggestedActions: [], visualization: null, scenario: null, clarification: null, limitations: [], sources: [], toolsUsed: [],
    engine: 'echo-deterministic-v1', routing: null, ...p,
  };
}

const plain = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const still = () => vi.stubGlobal('matchMedia', () => ({ matches: true, addEventListener: vi.fn(), removeEventListener: vi.fn() }));

const SHOCK = answer({
  intent: 'STRESS_SCENARIO',
  context: { shockPct: -10, equity: 10_000, currency: 'EUR' },
  scenario: { kind: 'SIMULATION', hypothetical: true, label: 'Choc', rows: [{ label: 'AIR', value: 5000, impact: -500 }, { label: 'OR', value: 1000, impact: -100 }] },
});

describe('Finboursa: how answers are written', () => {
  it('shows names, currency signs and French dates, also in the answers kept from before', () => {
    rememberInstrumentNames([{ symbol: 'TN0001000108', name: 'MONOPRIX' }]);
    expect(readable('TN0001000108 vaut 12,50 TND le 2026-12-22 et SPY 3 USD')).toBe('MONOPRIX vaut 12,50 DT le 22/12/2026 et SPY 3 $');
  });

  it('writes figures in words, and never invents a missing one', () => {
    expect(figure(ev({ value: 1234.5, unit: 'EUR' })).replace(/\s/g, ' ')).toBe('1 234,50 €');
    expect(figure(ev({ value: { before: 0.1, after: 0.4 }, unit: 'ratio' })).replace(/\s/g, ' ')).toBe('10 % → 40 %');
    expect(figure(ev({ value: { side: 'BUY', quantity: 10, symbol: 'SPY', executedAt: '2026-12-22T10:00:00Z' } }))).toBe('Achat de 10 SPY le 22/12/2026');
    expect(figure(ev({ value: null, unit: 'EUR' }))).toBe('Indisponible');
  });
});

describe('Finboursa: what one can handle in an answer', () => {
  let preTrade: ReturnType<typeof vi.fn>;
  beforeEach(() => {
    still();
    preTrade = vi.fn();
    TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: EchoApi, useValue: { preTrade } }] });
  });
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  async function card(a: EchoAnswer) {
    const fixture = TestBed.createComponent(AnswerCardComponent);
    fixture.componentRef.setInput('answer', a);
    await fixture.whenStable();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  it('replays the shock at another size, without asking the server again', async () => {
    const { fixture, el } = await card(SHOCK);
    expect(plain(el.querySelector('.impact b'))).toBe('−600,00 €');
    const slider = el.querySelector<HTMLInputElement>('input[type=range]')!;
    slider.value = '-25';
    slider.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(plain(el.querySelector('.impact b'))).toBe('−1 500,00 €');
    expect(plain(el.querySelector('.sum'))).toContain('8 500,00 €');
    expect(preTrade).not.toHaveBeenCalled();
  });

  it('checks another quantity with the order engine once the slider rests, up to what is held', async () => {
    preTrade.mockResolvedValue(
      answer({ answer: 'Vente de 20 AIR.', scenario: { kind: 'PRETRADE_COMPARISON', hypothetical: true, label: '', rows: [{ label: 'Situation actuelle', cash: 1 }, { label: "Après l'ordre", cash: 4321 }] } }),
    );
    const { fixture, el } = await card(
      answer({
        intent: 'WHATIF_SELL',
        context: { portfolioId: 'p1', held: 25, currency: 'EUR', orderDraft: { symbol: 'AIR', side: 'SELL', type: 'MARKET', quantity: 12 } },
        scenario: { kind: 'SIMULATION', hypothetical: true, label: 'Vente', rows: [{ label: 'Avant', cash: 1 }, { label: 'Après la vente', cash: 2 }] },
      }),
    );
    vi.useFakeTimers();
    const slider = el.querySelector<HTMLInputElement>('input[type=range]')!;
    expect(slider.max).toBe('25');
    for (const q of ['15', '20']) {
      slider.value = q;
      slider.dispatchEvent(new Event('input'));
    }
    expect(preTrade).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(500);
    vi.useRealTimers();
    await fixture.whenStable();
    expect(preTrade).toHaveBeenCalledTimes(1);
    expect(preTrade).toHaveBeenCalledWith('p1', expect.objectContaining({ symbol: 'AIR', side: 'SELL', quantity: 20 }));
    expect(plain(el)).toContain('4 321,00 €');
    expect(plain(el)).toContain('Vente de 20 AIR.');
  });

  it('keeps only the figures of the chosen nature, and tells where a figure comes from', async () => {
    const { fixture, el } = await card(
      answer({ evidence: [ev({ kind: 'OBSERVED', kindLabel: 'Observé', label: 'Valeur', value: 10, source: 'Portefeuilles' }), ev({ label: 'VaR', value: 2 }), ev({ label: 'ES', value: 3 })] }),
    );
    expect(el.querySelectorAll('.tile')).toHaveLength(3);
    el.querySelector<HTMLButtonElement>('.kinds [data-kind=OBSERVED]')!.click();
    await fixture.whenStable();
    expect(el.querySelectorAll('.tile')).toHaveLength(1);
    el.querySelector<HTMLButtonElement>('.tile')!.click();
    await fixture.whenStable();
    expect(plain(el.querySelector('.tile small'))).toBe('Observé · Portefeuilles');
  });

  it('does not repeat a warning the answer already states', async () => {
    const flag = (message: string) => ({ code: 'X', severity: 'WARNING' as const, message, basis: null });
    const { el } = await card(answer({ answer: 'Ordre refusé : liquidités insuffisantes.', riskFlags: [flag('liquidités insuffisantes.'), flag('Ligne trop lourde.')] }));
    expect(el.querySelectorAll('.flags li')).toHaveLength(1);
    expect(plain(el.querySelector('.flags'))).toContain('Ligne trop lourde.');
  });

  it('offers what to ask about the share picked in the chart', async () => {
    const { fixture, el } = await card(
      answer({ intent: 'PORTFOLIO_EXPOSURE', visualization: { type: 'bar', title: 'Poids', unit: 'ratio', points: [{ x: 'AIR', y: 0.5 }, { x: 'OR', y: 0.1 }] } }),
    );
    const asked: string[] = [];
    fixture.componentInstance.ask.subscribe((q) => asked.push(q));
    el.querySelector<HTMLButtonElement>('mtr-answer-chart li > button')!.click();
    await fixture.whenStable();
    [...el.querySelectorAll<HTMLButtonElement>('.ask button')].at(-1)!.click();
    expect(asked).toEqual(['Et si je vendais la moitié de AIR ?']);
  });
});

describe('Finboursa: the panel', () => {
  let api: Record<string, ReturnType<typeof vi.fn>>;
  beforeEach(() => {
    still();
    api = {
      preferences: vi.fn().mockResolvedValue({ memoryEnabled: false, voiceEnabled: false, proactiveVoice: false, alertsEnabled: true, helpLevel: 'DEBUTANT' }),
      alerts: vi.fn().mockResolvedValue({ alertsEnabled: true, proactiveVoice: false, evaluated: true, raised: [], alerts: [] }),
      voiceStatus: vi.fn().mockRejectedValue(new Error('off')),
      ask: vi.fn().mockResolvedValue({ conversationId: 'c1', title: 't', message: answer({ answer: 'Votre portefeuille vaut 10 €.' }) }),
      conversations: vi.fn().mockResolvedValue({ conversations: [{ id: 'c0', title: 'Hier', updatedAt: '2026-12-28T10:00:00Z', messages: 2 }] }),
      conversation: vi.fn().mockResolvedValue({
        id: 'c0', title: 'Hier',
        messages: [
          { role: 'USER', content: 'Bonjour', intent: null, payload: { context: {} }, createdAt: '' },
          { role: 'ECHO', content: 'Réponse gardée', intent: 'HELP', payload: answer({ answer: 'Réponse gardée' }), createdAt: '' },
        ],
      }),
      deleteConversations: vi.fn().mockResolvedValue({ deleted: 1 }),
    };
    TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: EchoApi, useValue: api }] });
    TestBed.overrideComponent(FinboursaPanelComponent, { remove: { imports: [EchoAvatar3dComponent] }, add: { imports: [StillAvatar] } });
  });
  afterEach(() => vi.unstubAllGlobals());

  async function panel() {
    const fixture = TestBed.createComponent(FinboursaPanelComponent);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    const click = async (selector: string) => {
      el.querySelector<HTMLButtonElement>(selector)!.click();
      await new Promise((r) => setTimeout(r));
      await fixture.whenStable();
    };
    return { fixture, el, click };
  }

  it('opens from the robot, answers a suggestion and lets one change the question', async () => {
    const { el, click } = await panel();
    await click('.launcher');
    expect(el.querySelector('.launcher')).toBeNull();
    await click('.welcome .card');
    expect(api['ask']).toHaveBeenCalledTimes(1);
    expect(plain(el.querySelector('.reply'))).toContain('Votre portefeuille vaut 10 €.');
    await click('.question .icon');
    expect(el.querySelector('textarea')!.value).toBe('Quelle est la performance de mon portefeuille ?');
  });

  it('does not unfold again an answer already read', async () => {
    const { fixture, el, click } = await panel();
    await click('.launcher');
    await click('.welcome .card');
    expect(el.querySelector('.turn.read')).toBeNull();
    await click('[role=tab]:nth-of-type(2)');
    await click('[role=tab]:nth-of-type(1)');
    await fixture.whenStable();
    expect(el.querySelector('.turn.read .reply')).not.toBeNull();
  });

  it('opens with the question asked by a page', async () => {
    const { fixture, el } = await panel();
    TestBed.inject(EchoContextService).askEcho('Examiner le risque de cet ordre');
    await fixture.whenStable();
    expect(el.querySelector('.panel')).not.toBeNull();
    expect(api['ask'].mock.calls[0][0]).toBe('Examiner le risque de cet ordre');
  });

  it('reopens a past conversation and continues it', async () => {
    const { fixture, el, click } = await panel();
    await click('.launcher');
    await click('[aria-label="Conversations passées"]');
    await click('.line .open');
    expect(plain(el.querySelector('.reply'))).toContain('Réponse gardée');
    const field = el.querySelector('textarea')!;
    field.value = 'Et la VaR ?';
    field.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    await click('.send');
    expect(api['ask'].mock.calls[0][2]).toBe('c0');
  });

  it('names the shares its alerts cite by ISIN', async () => {
    api['alerts'].mockResolvedValue({
      alertsEnabled: true, proactiveVoice: false, evaluated: true, raised: [], instrumentNames: { TN0007570013: 'ATTIJARI BANK' },
      alerts: [{ id: 'a', code: 'X', severity: 'WARNING', title: 'Concentration : TN0007570013', message: 'm', evidence: {}, action: null, status: 'ACTIVE', read: false, createdAt: '2026-12-28T10:00:00Z' }],
    });
    const { el, click } = await panel();
    await click('.launcher');
    await click('.welcome .warn');
    expect(plain(el.querySelector('.note h3'))).toBe('Concentration : ATTIJARI BANK');
  });

  it('asks twice before erasing every conversation', async () => {
    const { el, click } = await panel();
    await click('.launcher');
    await click('[role=tab]:last-of-type');
    await click('.k-ghost.danger');
    expect(api['deleteConversations']).not.toHaveBeenCalled();
    expect(plain(el)).toContain('effacées définitivement');
    await click('.k-pill.danger');
    expect(api['deleteConversations']).toHaveBeenCalledTimes(1);
  });
});
