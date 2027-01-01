import type { Type } from '@angular/core';
import { TestBed, type ComponentFixture } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { LearningApi } from '../core/api/learning-api';
import { ApiError } from '../core/api/types';
import { assessment, briefing, comparison, session, summary, timeline } from './learning-fixtures';
import { MissionBriefingPage } from './mission-briefing.page';
import { MissionPlayerPage } from './mission-player.page';
import { SessionReviewPage } from './session-review.page';

/* ---------------------------------------------------------------- harness */

let api: Record<string, ReturnType<typeof vi.fn>>;

beforeEach(() => {
  api = {
    missions: vi.fn().mockResolvedValue({ unlockedLevel: 'ROOKIE', missions: [summary()] }),
    mission: vi.fn().mockResolvedValue(briefing()),
    start: vi.fn(),
    session: vi.fn().mockResolvedValue(session()),
    command: vi.fn(),
    previewOrder: vi.fn(),
    abandon: vi.fn(),
    assessment: vi.fn().mockResolvedValue(assessment()),
    mentor: vi.fn(),
    timeline: vi.fn().mockResolvedValue(timeline()),
    branch: vi.fn(),
    compare: vi.fn().mockResolvedValue(comparison()),
  };
});

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

async function settle<T>(fixture: ComponentFixture<T>) {
  for (let i = 0; i < 4; i += 1) {
    await wait(0);
    await fixture.whenStable();
  }
}

async function render<T>(page: Type<T>, params: Record<string, string>) {
  const paramMap = convertToParamMap(params);
  TestBed.configureTestingModule({
    imports: [page],
    providers: [
      provideRouter([]),
      { provide: LearningApi, useValue: api },
      { provide: ActivatedRoute, useValue: { paramMap: of(paramMap), snapshot: { paramMap } } },
    ],
  });
  const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  const fixture = TestBed.createComponent(page);
  await settle(fixture);
  return { fixture, root: fixture.nativeElement as HTMLElement, navigate };
}

const text = (el: Element | null | undefined) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
/** Text of each text node joined by spaces, so adjacent cells or definition terms read as separate words. */
const words = (el: Element | null | undefined) => {
  if (!el) return '';
  const parts: string[] = [];
  const walker = el.ownerDocument.createTreeWalker(el, NodeFilter.SHOW_TEXT);
  for (let node = walker.nextNode(); node; node = walker.nextNode()) parts.push(node.textContent ?? '');
  return parts.join(' ').replace(/\s+/g, ' ').trim();
};
const button = (root: HTMLElement, name: string | RegExp) =>
  Array.from(root.querySelectorAll('button')).find((b) => (typeof name === 'string' ? text(b) === name : name.test(text(b))));
const link = (root: Element, name: string | RegExp) =>
  Array.from(root.querySelectorAll('a')).find((a) => (typeof name === 'string' ? text(a) === name : name.test(text(a))));
const panel = (root: HTMLElement, id: string) => root.querySelector<HTMLElement>(`section#${id}`);

function setField(root: HTMLElement, selector: string, value: string, event: 'input' | 'change') {
  const field = root.querySelector<HTMLInputElement | HTMLSelectElement>(selector)!;
  field.value = value;
  field.dispatchEvent(new Event(event));
}

/* ---------------------------------------------------------------- briefing */

describe('MissionBriefingPage', () => {
  it('shows the briefing, rules, objectives and scoring from the server', async () => {
    const { root } = await render(MissionBriefingPage, { slug: 'protect-your-capital' });
    expect(api['mission']).toHaveBeenCalledWith('protect-your-capital');
    expect(text(root.querySelector('nav[aria-label="Breadcrumb"]'))).toBe("Parcours d'apprentissage / Briefing de mission");
    expect(text(root.querySelector('h1'))).toBe('Protect Your Capital');
    expect(text(root.querySelector('.eyebrow'))).toBe('Trader débutant');
    const start = words(panel(root, 'start'));
    expect(start).toContain('Espèces 9 000 DT');
    expect(start).toContain('10 jours de bourse');
    expect(start).toContain('Alpha Bank 100 × AAA');
    expect(start).toContain('Négociables : AAA (Secteur bancaire), BBB (Télécoms).');
    const rules = text(panel(root, 'rules'));
    expect(rules).toContain("Types d'ordre : marché, limite, stop.");
    expect(rules).toContain('Commission 0,25 % par exécution, minimum 0,50 DT.');
    expect(rules).toContain('Les achats au-dessus de 40 % de la valeur dans un seul actif sont rejetés.');
    expect(rules).toContain("La mission s'arrête immédiatement si vous perdez 15 % de votre valeur de départ.");
    expect(words(panel(root, 'objectives'))).toContain('Protect a position Facultatif');
    expect(panel(root, 'scoring')?.querySelector('[role="meter"][aria-label="Gestion du risque · poids"]')?.getAttribute('aria-valuenow')).toBe('40');
    expect(text(panel(root, 'scoring'))).toContain('Compétences : Gestion du risque, Exécution des ordres.');
    expect(root.querySelector<HTMLInputElement>('#mentor-mode-GUIDED')?.checked).toBe(true);
    expect(text(root.querySelector('label[for="mentor-mode-GUIDED"]'))).toContain('Guidé (par défaut pour cette mission)');
    expect(link(root, "Ouvrir l'histoire")?.getAttribute('href')).toBe('/stories?story=ines-premiere-semaine');
  });

  it('starts the mission with the chosen mentor style and opens the player', async () => {
    api['start'].mockResolvedValue({ resumed: false, session: session({ id: 'new-1' }) });
    const { fixture, root, navigate } = await render(MissionBriefingPage, { slug: 'protect-your-capital' });
    root.querySelector<HTMLInputElement>('#mentor-mode-SOCRATIC')!.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    button(root, 'Commencer la mission')!.click();
    await settle(fixture);
    expect(api['start']).toHaveBeenCalledWith('protect-your-capital', 'SOCRATIC');
    expect(navigate).toHaveBeenCalledWith('/learn/sessions/new-1');
  });

  it('offers to resume an attempt in progress and locks the mentor style', async () => {
    api['missions'].mockResolvedValue({ unlockedLevel: 'ROOKIE', missions: [summary({ progress: { attempts: 1, passed: false, bestScore: null, activeSessionId: 's-9' } })] });
    const { root } = await render(MissionBriefingPage, { slug: 'protect-your-capital' });
    expect(link(root, 'Reprendre la mission')?.getAttribute('href')).toBe('/learn/sessions/s-9');
    expect(button(root, 'Commencer la mission')).toBeUndefined();
    expect(root.querySelector<HTMLFieldSetElement>('fieldset')?.disabled).toBe(true);
    expect(root.textContent).toContain('La tentative en cours conserve le style choisi au démarrage.');
  });

  it('never offers to start a planned mission', async () => {
    api['mission'].mockResolvedValue(briefing({ availability: 'PLANNED' }));
    api['missions'].mockResolvedValue({ unlockedLevel: 'ROOKIE', missions: [summary({ availability: 'PLANNED', playable: false })] });
    const { root } = await render(MissionBriefingPage, { slug: 'protect-your-capital' });
    expect(button(root, 'Pas encore jouable')?.disabled).toBe(true);
  });

  it('reports load and start failures honestly', async () => {
    api['start'].mockRejectedValue(new ApiError(409, 'Mission locked.'));
    const ok = await render(MissionBriefingPage, { slug: 'protect-your-capital' });
    button(ok.root, 'Commencer la mission')!.click();
    await settle(ok.fixture);
    expect(text(ok.root.querySelector('.form-error-banner'))).toBe('Mission locked.');
    expect(button(ok.root, 'Commencer la mission')?.disabled).toBe(false);
    TestBed.resetTestingModule();

    api['mission'].mockRejectedValue(new ApiError(404, 'Mission not found.'));
    const { root } = await render(MissionBriefingPage, { slug: 'nope' });
    expect(text(root.querySelector('.form-error-banner'))).toBe('Mission not found.');
    expect(text(root.querySelector('.ws-empty[data-tone="error"]'))).toContain('Mission indisponible');
    expect(link(root, "Retour au parcours d'apprentissage")?.getAttribute('href')).toBe('/learn');
  });
});

/* ---------------------------------------------------------------- player */

describe('MissionPlayerPage', () => {
  it('shows the market, portfolio, orders, news and objectives up to the current step', async () => {
    const { root } = await render(MissionPlayerPage, { id: 's-1' });
    expect(api['session']).toHaveBeenCalledWith('s-1');
    const toolbar = root.querySelector('[aria-label="Commandes de la mission"]')!;
    expect(text(toolbar)).toContain('Jour 2 sur 10');
    expect(text(toolbar)).toContain('10 000,00 DT');
    expect(text(toolbar.querySelector('.badge'))).toBe('Limite de perte 15 % · utilisé 0,0 %');
    expect(root.querySelector('#chart figure svg')?.getAttribute('aria-label')).toBe('AAA, cours médian, de 2 jours avant la mission jusqu\'au jour 2.');
    expect(text(panel(root, 'chart')?.querySelector('.ws-panelTitle'))).toBe('AAA · Alpha Bank');
    expect(text(panel(root, 'chart')?.querySelector('.ch-legend'))).toContain('Votre coût moyen');
    expect(root.querySelector('.lr-quoteRow[data-selected="true"]')?.textContent).toContain('AAA');
    expect(words(panel(root, 'quotes')?.querySelector('tbody tr'))).toContain('AAA Secteur bancaire 9,990 10,010 0,20 % 1 200');
    expect(text(panel(root, 'positions')?.querySelector('.ws-panelDescription'))).toBe('Espèces 9 000,00 DT · réservé pour les achats ouverts 195,00 DT');
    const orders = panel(root, 'orders')!.querySelectorAll('tbody tr');
    expect(words(orders[0])).toContain('Achat 10 BBB · limite 0/10 ≤ 19,500 ouvert Diversifier');
    expect(button(orders[0] as HTMLElement, 'Annuler')).toBeDefined();
    expect(button(orders[1] as HTMLElement, 'Annuler')).toBeUndefined();
    expect(root.querySelector('.lr-news[data-fresh="true"]')?.textContent).toContain('Alpha beats forecasts');
    expect(words(panel(root, 'objectives'))).toContain('Keep drawdown under 8 % En bonne voie · Drawdown 1.2 %');
    expect(words(panel(root, 'risk'))).toContain('VaR 1 jour 95 % 42 DT');
    expect(text(panel(root, 'mentor')?.querySelector('.lr-source'))).toBe('Règles fixes · aucun fournisseur d\'IA');
    expect(root.textContent).toContain('Fictional deterministic scenario.');
  });

  it('previews an order on the server, places it with the expected sequence and resets the ticket', async () => {
    api['previewOrder'].mockResolvedValue({ seq: 2, accepted: true, code: null, message: null, estimate: { price: 10.01, notional: 100.1, fee: 0.5, total: 100.6 }, warnings: ['Thin depth.'] });
    api['command'].mockResolvedValue({
      replayed: false,
      outcome: 'ACCEPTED',
      message: 'Bought 10 AAA at 10.010 DT.',
      session: session({ lastSeq: 3 }, { step: 2 }),
    });
    const { fixture, root } = await render(MissionPlayerPage, { id: 's-1' });
    const ticket = root.querySelector<HTMLFormElement>('form.lr-ticket')!;
    expect(words(ticket.querySelector('#ticket-preview'))).toContain('Cours estimé —');
    setField(root, '#ticket-qty', ' 10 ', 'input');
    setField(root, '#ticket-rationale', 'LONG_TERM_VIEW', 'change');
    await fixture.whenStable();
    expect(root.querySelector<HTMLInputElement>('#ticket-qty')!.value).toBe('10');
    await wait(300);
    await settle(fixture);
    expect(api['previewOrder']).toHaveBeenCalledWith('s-1', { type: 'PLACE_ORDER', symbol: 'AAA', side: 'BUY', orderType: 'MARKET', quantity: 10, rationale: 'LONG_TERM_VIEW' });
    const preview = words(ticket.querySelector('#ticket-preview'));
    expect(preview).toContain('Cours estimé 10,010 DT');
    expect(preview).toContain('Coût estimé 100,60 DT');
    expect(preview).toContain('Espèces disponibles 8 805,00 DT');
    expect(ticket.textContent).toContain('Thin depth.');

    ticket.dispatchEvent(new Event('submit'));
    await settle(fixture);
    expect(api['command']).toHaveBeenCalledWith('s-1', {
      idempotencyKey: expect.any(String),
      expectedSeq: 2,
      command: { type: 'PLACE_ORDER', symbol: 'AAA', side: 'BUY', orderType: 'MARKET', quantity: 10, rationale: 'LONG_TERM_VIEW' },
    });
    expect(text(root.querySelector('.lr-toast'))).toBe('Bought 10 AAA at 10.010 DT.');
    expect(root.querySelector('.lr-toast')?.getAttribute('role')).toBe('status');
    expect(root.querySelector<HTMLInputElement>('#ticket-qty')!.value).toBe('');
  });

  it('lists form errors and blocks orders the server preview refuses', async () => {
    api['previewOrder'].mockResolvedValue({ seq: 2, accepted: false, code: 'INSUFFICIENT_CASH', message: 'Not enough cash for this order.', estimate: null, warnings: [] });
    const { fixture, root } = await render(MissionPlayerPage, { id: 's-1' });
    const ticket = root.querySelector<HTMLFormElement>('form.lr-ticket')!;
    ticket.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    const errors = Array.from(ticket.querySelectorAll('ul.field-error li')).map((li) => li.textContent);
    expect(errors).toEqual(['Saisissez un nombre entier de titres (au moins 1).', 'Indiquez pourquoi vous passez cet ordre.']);
    expect(root.querySelector('#ticket-rationale')?.getAttribute('aria-invalid')).toBe('true');

    setField(root, '#ticket-qty', '5000', 'input');
    setField(root, '#ticket-rationale', 'REACT_TO_NEWS', 'change');
    await wait(300);
    await settle(fixture);
    expect(text(ticket.querySelector('#ticket-preview .field-error'))).toBe('Not enough cash for this order.');
    ticket.dispatchEvent(new Event('submit'));
    await settle(fixture);
    expect(api['command']).not.toHaveBeenCalled();
  });

  it('says when the order check is unavailable', async () => {
    api['previewOrder'].mockRejectedValue(new TypeError('Failed to fetch'));
    const { fixture, root } = await render(MissionPlayerPage, { id: 's-1' });
    setField(root, '#ticket-qty', '1', 'input');
    setField(root, '#ticket-rationale', 'DIVERSIFY', 'change');
    await wait(300);
    await settle(fixture);
    expect(root.textContent).toContain("La vérification de l'ordre est indisponible pour le moment.");
  });

  it('prefills a protective stop from a position', async () => {
    const { fixture, root } = await render(MissionPlayerPage, { id: 's-1' });
    button(panel(root, 'positions')!, 'Protéger')!.click();
    await fixture.whenStable();
    expect(root.querySelector<HTMLSelectElement>('#ticket-type')!.value).toBe('STOP');
    expect(root.querySelector<HTMLInputElement>('#ticket-price')!.value).toBe('9,490');
    expect(root.querySelector<HTMLInputElement>('#ticket-qty')!.value).toBe('100');
    expect(root.querySelector<HTMLSelectElement>('#ticket-rationale')!.value).toBe('LIMIT_DOWNSIDE');
    expect(button(root.querySelector('form.lr-ticket')!, 'Acheter')?.disabled).toBe(true);
    expect(text(root.querySelector('form.lr-ticket button[type="submit"]'))).toBe("Passer l'ordre de vente");
  });

  it('advances the market and reloads after a sequence conflict', async () => {
    api['command'].mockResolvedValueOnce({ replayed: false, outcome: 'ACCEPTED', message: 'Day 3.', session: session({ lastSeq: 3 }, { step: 3 }) });
    const { fixture, root } = await render(MissionPlayerPage, { id: 's-1' });
    button(root, /^Jour suivant/)!.click();
    await settle(fixture);
    expect(api['command']).toHaveBeenCalledWith('s-1', expect.objectContaining({ expectedSeq: 2, command: { type: 'ADVANCE' } }));
    expect(text(root.querySelector('[aria-label="Commandes de la mission"]'))).toContain('Jour 3 sur 10');

    api['command'].mockRejectedValueOnce(new ApiError(409, 'This mission changed in another tab.', 'SEQUENCE_CONFLICT'));
    api['session'].mockResolvedValue(session({ lastSeq: 5 }, { step: 4 }));
    button(root, /^Jour suivant/)!.click();
    await settle(fixture);
    expect(api['command']).toHaveBeenLastCalledWith('s-1', expect.objectContaining({ expectedSeq: 3 }));
    expect(text(root.querySelector('[aria-label="Commandes de la mission"]'))).toContain('Jour 4 sur 10');
    const toast = root.querySelector('.lr-toast')!;
    expect(toast.getAttribute('data-tone')).toBe('amber');
    expect(text(toast)).toBe('This mission changed in another tab. Le dernier état est affiché.');
  });

  it('asks the rule-based mentor with the chosen style', async () => {
    api['mentor'].mockResolvedValue({
      mentor: {
        mode: 'SOCRATIC',
        source: 'RULE_BASED',
        sourceLabel: 'Rule-based mentor',
        topic: 'Concentration',
        message: 'What happens if Alpha falls 20 %?',
        questions: ['How much could you lose?'],
        evidence: ['AAA is 10 % of equity.'],
        ruleId: 'concentration',
      },
      session: session({ assisted: true }, { hintsUsed: 1 }),
    });
    const { fixture, root } = await render(MissionPlayerPage, { id: 's-1' });
    setField(root, '#mentor-mode', 'SOCRATIC', 'change');
    button(root, 'Demander')!.click();
    await settle(fixture);
    expect(api['mentor']).toHaveBeenCalledWith('s-1', 'SOCRATIC');
    const mentor = text(panel(root, 'mentor'));
    expect(mentor).toContain('Rule-based mentor · Concentration');
    expect(mentor).toContain('What happens if Alpha falls 20 %?');
    expect(mentor).toContain('Fondé sur');
    expect(mentor).toContain('Mentor consulté 1 fois dans cette tentative.');
    expect(text(root.querySelector('[aria-label="Commandes de la mission"]'))).toContain('Assisté');
  });

  it('runs a stress test and lists the newest result first', async () => {
    const tests = [
      { scenarioId: 'crash', name: 'Market crash', step: 1, impact: -150, impactPct: -1.5, breakdown: [] },
      { scenarioId: 'crash', name: 'Market crash', step: 2, impact: -200, impactPct: -2, breakdown: [] },
    ];
    api['command'].mockResolvedValue({ replayed: false, outcome: 'ACCEPTED', message: 'Stress test run.', session: session({ lastSeq: 3 }, { stressTests: tests }) });
    const { fixture, root } = await render(MissionPlayerPage, { id: 's-1' });
    button(panel(root, 'stress')!, 'Lancer')!.click();
    await settle(fixture);
    expect(api['command']).toHaveBeenCalledWith('s-1', expect.objectContaining({ command: { type: 'RUN_STRESS_TEST', scenarioId: 'crash' } }));
    const results = Array.from(panel(root, 'stress')!.querySelectorAll('li.lr-preview')).map(words);
    expect(results[0]).toContain('Jour 2 Impact estimé −200,00 DT (−2,0 %)');
    expect(results[1]).toContain('Jour 1');
  });

  it('abandons only after confirmation and then opens the Time Machine', async () => {
    api['abandon'].mockResolvedValue(session({ status: 'ABANDONED' }));
    const { fixture, root } = await render(MissionPlayerPage, { id: 's-1' });
    button(root, 'Abandonner')!.click();
    await fixture.whenStable();
    expect(root.textContent).toContain('Abandonner cette tentative ? Elle ne sera pas évaluée.');
    button(root, 'Continuer à jouer')!.click();
    await fixture.whenStable();
    expect(button(root, 'Oui, abandonner')).toBeUndefined();
    button(root, 'Abandonner')!.click();
    await fixture.whenStable();
    button(root, 'Oui, abandonner')!.click();
    await settle(fixture);
    expect(api['abandon']).toHaveBeenCalledWith('s-1');
    expect(text(root.querySelector('.lr-banner'))).toBe('Mission abandonnée.');
    expect(link(root, 'Ouvrir la machine à remonter le temps')?.getAttribute('href')).toBe('/learn/sessions/s-1/review');
    expect(root.querySelector<HTMLButtonElement>('form.lr-ticket button[type="submit"]')?.disabled).toBe(true);
    expect(text(panel(root, 'ticket')?.querySelector('.ws-panelDescription'))).toBe('Cette mission est terminée.');
  });

  it('shows the finish step when the market has closed and the result once completed', async () => {
    api['session'].mockResolvedValue(session({}, { marketClosed: true, step: 10 }));
    api['command'].mockResolvedValue({
      replayed: false,
      outcome: 'ACCEPTED',
      message: 'Mission complete.',
      session: session({ status: 'COMPLETED', lastSeq: 3 }, { marketClosed: true, step: 10, status: 'COMPLETED' }),
    });
    const { fixture, root } = await render(MissionPlayerPage, { id: 's-1' });
    expect(root.textContent).toContain('Le marché est clos pour cette mission.');
    expect(link(root, "Ticket d'ordre")).toBeUndefined();
    button(root, 'Terminer et obtenir le bilan')!.click();
    await settle(fixture);
    expect(api['command']).toHaveBeenCalledWith('s-1', expect.objectContaining({ command: { type: 'FINISH' } }));
    const banner = root.querySelector('.lr-banner')!;
    expect(banner.getAttribute('data-tone')).toBe('pos');
    expect(text(banner)).toBe('Mission terminée. Vos décisions ont été évaluées.');
    expect(link(root, 'Voir votre bilan')?.getAttribute('href')).toBe('/learn/sessions/s-1/review');
  });

  it('shows an error state when the session cannot be loaded', async () => {
    api['session'].mockRejectedValue(new ApiError(404, 'Session not found.'));
    const { root } = await render(MissionPlayerPage, { id: 'missing' });
    const empty = root.querySelector('.ws-empty[data-tone="error"]');
    expect(text(empty)).toContain('Mission indisponible');
    expect(text(empty)).toContain('Session not found.');
    expect(link(root, "Retour au parcours d'apprentissage")?.getAttribute('href')).toBe('/learn');
  });
});

/* ---------------------------------------------------------------- review + Time Machine */

describe('SessionReviewPage', () => {
  beforeEach(() => {
    api['session'].mockResolvedValue(session({ status: 'COMPLETED' }, { status: 'COMPLETED', step: 10 }));
  });

  it('explains the assessment with evidence, objectives, competencies and calibration', async () => {
    const { root } = await render(SessionReviewPage, { id: 's-1' });
    expect(api['assessment']).toHaveBeenCalledWith('s-1');
    expect(text(root.querySelector('nav[aria-label="Breadcrumb"]'))).toBe("Parcours d'apprentissage / Protect Your Capital / Bilan");
    const score = root.querySelector('.ws-kpi')!;
    expect(score.getAttribute('data-tone')).toBe('positive');
    expect(text(score.querySelector('.ws-kpiValue'))).toBe('72Réussie');
    expect(text(score.querySelector('.ws-kpiHint'))).toBe('Seuil de réussite 60');
    expect(text(root.querySelectorAll('.ws-kpi')[3].querySelector('.ws-kpiValue'))).toBe('2 aide(s)');
    const risk = root.querySelector('section[aria-label="Gestion du risque"]')!;
    expect(text(risk.querySelector('.num'))).toBe('80 / 100 · poids 50 % (configuré 40 %)');
    expect(text(risk.querySelector('li'))).toBe('Drawdown (82): Max drawdown 3.1 %.');
    expect(text(root.querySelector('section[aria-label="Raisonnement"] .num'))).toBe('Non jugé · poids 0 % (configuré 20 %)');
    expect(text(panel(root, 'objectives'))).toContain('Atteint · Drawdown 3.1 %');
    expect(words(panel(root, 'competency-evidence'))).toContain('Exécution des ordres 65');
    expect(words(panel(root, 'competency-evidence'))).toContain('Compréhension des marchés Non observé');
    expect(text(panel(root, 'improvements'))).toContain('Rien de majeur à améliorer.');
    const calibration = words(panel(root, 'calibration'));
    expect(calibration).toContain('Confiance moyenne 70 %');
    expect(calibration).toContain('A battu le marché à la fin 67 %');
    expect(calibration).toContain('Score de Brier 0,210');
    expect(calibration).toContain('3 résultat(s) comparé(s). Il en faut au moins 10');
    expect(calibration).toContain('You rated two orders 90 % sure.');
  });

  it('loads the rule-based debrief on request', async () => {
    api['mentor'].mockResolvedValue({
      mentor: { mode: 'DEBRIEF', source: 'RULE_BASED', sourceLabel: 'Rule-based debrief', topic: 'Risk', message: 'You kept losses small.', questions: [], evidence: [], ruleId: 'debrief' },
      session: session({ status: 'COMPLETED' }),
    });
    const { fixture, root } = await render(SessionReviewPage, { id: 's-1' });
    button(root, 'Afficher le débriefing')!.click();
    await settle(fixture);
    expect(api['mentor']).toHaveBeenCalledWith('s-1', 'DEBRIEF');
    expect(words(panel(root, 'debrief'))).toContain('Rule-based debrief · Risk You kept losses small.');
    expect(button(root, 'Afficher le débriefing')).toBeUndefined();
  });

  it('lists decisions without mentor requests and rewinds with "do nothing more" into a comparison', async () => {
    api['branch'].mockResolvedValue(session({ id: 'r-3', kind: 'REPLAY', status: 'COMPLETED', parentSessionId: 's-1', branchFromSeq: 3 }));
    const { fixture, root } = await render(SessionReviewPage, { id: 's-1' });
    const items = Array.from(root.querySelectorAll('.lr-timeline li'));
    expect(items.map((li) => words(li))).toEqual([
      'Jour 0 · Achat 100 AAA au marché · Vision long terme #1',
      'Jour 1 · Vente 500 AAA au marché · Prendre des bénéfices · rejeté #3',
      'Jour 1 · Advance #4',
    ]);
    expect(items[1].getAttribute('data-outcome')).toBe('REJECTED');
    expect(button(root, /Sélectionnez une décision pour remonter/)?.disabled).toBe(true);

    items[1].querySelector<HTMLInputElement>('input[type="radio"]')!.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(items[1].getAttribute('data-selected')).toBe('true');
    button(root, /Remonter à la décision n° 3/)!.click();
    await settle(fixture);
    expect(api['branch']).toHaveBeenCalledWith('s-1', 3, 'HOLD');
    expect(api['session']).toHaveBeenCalledTimes(2);
    expect(api['timeline']).toHaveBeenCalledTimes(2);
    expect(api['compare']).toHaveBeenCalledWith('s-1', 'r-3');
    const compare = panel(root, 'comparison')!;
    const cells = Array.from(compare.querySelectorAll('[role="row"]')).map((row) => Array.from(row.children).map(text));
    expect(cells[0]).toEqual(['Mesure', 'Tentative initiale', 'Rejeu depuis la décision 3']);
    expect(cells[2]).toEqual(['Note', '72 · réussie', 'Non évaluée']);
    expect(cells[3]).toEqual(['Valeur finale', '10 250,00 DT', '9 800,00 DT']);
    expect(text(compare.querySelector('p.lr-muted'))).toBe('Les trajectoires divergent à la décision 3. Replays use exactly the same market path.');
  });

  it('opens the player when replaying manually', async () => {
    api['branch'].mockResolvedValue(session({ id: 'r-9', kind: 'REPLAY', status: 'ACTIVE', parentSessionId: 's-1', branchFromSeq: 1 }));
    const { fixture, root, navigate } = await render(SessionReviewPage, { id: 's-1' });
    root.querySelector<HTMLInputElement>('.lr-timeline input[value="1"]')!.dispatchEvent(new Event('change'));
    setField(root, '#branch-strategy', 'MANUAL', 'change');
    await fixture.whenStable();
    button(root, /Remonter à la décision n° 1/)!.click();
    await settle(fixture);
    expect(api['branch']).toHaveBeenCalledWith('s-1', 1, 'MANUAL');
    expect(navigate).toHaveBeenCalledWith('/learn/sessions/r-9');
    expect(api['compare']).not.toHaveBeenCalled();
  });

  it('lists existing replays with continue and compare actions', async () => {
    const { fixture, root } = await render(SessionReviewPage, { id: 's-1' });
    const replays = Array.from(root.querySelectorAll('#time-machine .lr-spread'));
    expect(text(replays[0])).toContain('Depuis la décision n° 1 · en cours');
    expect(link(replays[0], 'Continuer')?.getAttribute('href')).toBe('/learn/sessions/r-1');
    expect(text(replays[1])).toContain('Depuis la décision n° 3 · terminée · note 65');
    expect(link(replays[1], 'Continuer')).toBeUndefined();
    button(replays[1] as HTMLElement, 'Comparer')!.click();
    await settle(fixture);
    expect(api['compare']).toHaveBeenCalledWith('s-1', 'r-2');
    expect(panel(root, 'comparison')).not.toBeNull();
  });

  it('keeps the Time Machine closed while the mission is in progress', async () => {
    api['session'].mockResolvedValue(session());
    api['timeline'].mockResolvedValue(timeline({ status: 'ACTIVE', canBranch: false, branches: [] }));
    const { root } = await render(SessionReviewPage, { id: 's-1' });
    expect(api['assessment']).not.toHaveBeenCalled();
    expect(root.textContent).toContain('Cette mission est encore en cours.');
    expect(link(root, 'Reprendre la mission')?.getAttribute('href')).toBe('/learn/sessions/s-1');
    expect(root.querySelector<HTMLFieldSetElement>('#time-machine fieldset')?.disabled).toBe(true);
    expect(root.querySelector('#branch-strategy')).toBeNull();
  });

  it('treats an assessment that is not ready as absent and explains abandoned attempts', async () => {
    api['session'].mockResolvedValue(session({ status: 'ABANDONED' }));
    const abandoned = await render(SessionReviewPage, { id: 's-1' });
    expect(abandoned.root.textContent).toContain("Cette tentative a été abandonnée, elle n'a donc pas été évaluée.");
    expect(link(abandoned.root, 'Réessayer')?.getAttribute('href')).toBe('/learn/missions/protect-your-capital');
    TestBed.resetTestingModule();

    api['session'].mockResolvedValue(session({ status: 'FAILED' }));
    api['assessment'].mockRejectedValue(new ApiError(409, 'Not ready.', 'ASSESSMENT_NOT_READY'));
    const { root } = await render(SessionReviewPage, { id: 's-1' });
    expect(root.querySelector('.ws-empty[data-tone="error"]')).toBeNull();
    expect(root.querySelector('.lr-kpis')).toBeNull();
    expect(panel(root, 'time-machine')).not.toBeNull();
  });

  it('compares a replay with its original attempt', async () => {
    api['session'].mockResolvedValue(session({ id: 'r-2', kind: 'REPLAY', status: 'COMPLETED', parentSessionId: 's-1', branchFromSeq: 3, countsTowardProfile: false }));
    api['assessment'].mockResolvedValue(assessment({ countsTowardProfile: false }));
    const { fixture, root } = await render(SessionReviewPage, { id: 'r-2' });
    expect(text(root.querySelector('.eyebrow'))).toBe('Rejeu · entraînement uniquement');
    expect(text(panel(root, 'competency-evidence')?.querySelector('.ws-panelDescription'))).toBe("Rejeu d'entraînement : non ajouté à votre profil.");
    button(root, "Comparer avec l'originale")!.click();
    await settle(fixture);
    expect(api['compare']).toHaveBeenCalledWith('r-2', 's-1');
  });

  it('shows load and action failures honestly', async () => {
    api['compare'].mockRejectedValue(new ApiError(422, 'Only sessions of the same mission version can be compared.', 'NOT_COMPARABLE'));
    const ok = await render(SessionReviewPage, { id: 's-1' });
    button(ok.root.querySelectorAll<HTMLElement>('#time-machine .lr-spread')[1], 'Comparer')!.click();
    await settle(ok.fixture);
    expect(text(ok.root.querySelector('.form-error-banner'))).toBe('Only sessions of the same mission version can be compared.');
    TestBed.resetTestingModule();

    api['timeline'].mockRejectedValue(new ApiError(404, 'Session not found.'));
    const { root } = await render(SessionReviewPage, { id: 'missing' });
    expect(text(root.querySelector('.ws-empty[data-tone="error"]'))).toContain('Bilan indisponible');
    expect(link(root, "Retour au parcours d'apprentissage")?.getAttribute('href')).toBe('/learn');
  });
});
