import type { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { LearningApi, StoriesFeedApi, type LearningProfile } from '@pif/core/api/learning-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { assessment, briefing, comparison, session, summary, timeline } from '@pif/learning/learning-fixtures';
import { of } from 'rxjs';
import { BriefingPage } from './briefing.page';
import { MissionsPage } from './missions.page';
import { PlayerPage } from './player.page';
import { ReviewPage } from './review.page';

const text = (el: Element | null | undefined) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

const profile = (over: Partial<LearningProfile> = {}): LearningProfile => ({
  experienceLevel: 'BEGINNER',
  unlockedLevel: 'ROOKIE',
  competencies: [
    { competency: 'RISK_MANAGEMENT', score: 62, unassistedScore: 70, assistedScore: 45, evidence: 1.7, evidenceLevel: 'DEVELOPING', observations: 2, trend: 3 },
    { competency: 'DIVERSIFICATION', score: null, unassistedScore: null, assistedScore: null, evidence: 0, evidenceLevel: 'NONE', observations: 0, trend: null },
  ],
  stats: { missionsPassed: 1, missionsAttempted: 2, assessedSessions: 3, implementedMissions: 5, playableMissions: 6 },
  activeSessions: [],
  recentAssessments: [],
  recommendations: [],
  calibration: { ratedOrders: 0, observations: 0, minimumOrders: 10, interpretable: false, brierScore: null, meanConfidence: null, hitRate: null, signals: 0, note: '' },
  ...over,
});

describe('missions (new look)', () => {
  let api: Record<string, ReturnType<typeof vi.fn>>;

  beforeEach(() => {
    api = {
      missions: vi.fn().mockResolvedValue({ unlockedLevel: 'ROOKIE', missions: [] }),
      profile: vi.fn().mockResolvedValue(profile()),
      mission: vi.fn().mockResolvedValue(briefing()),
      start: vi.fn().mockResolvedValue({ created: true, session: session() }),
      session: vi.fn().mockResolvedValue(session()),
      command: vi.fn().mockResolvedValue({ outcome: 'ACCEPTED', message: 'Ordre reçu.', session: session({ lastSeq: 99 }) }),
      previewOrder: vi.fn().mockReturnValue(new Promise(() => undefined)),
      abandon: vi.fn().mockResolvedValue(session({ status: 'ABANDONED' })),
      assessment: vi.fn().mockResolvedValue(assessment()),
      mentor: vi.fn(),
      timeline: vi.fn().mockResolvedValue(timeline()),
      branch: vi.fn().mockResolvedValue(session({ id: 'r-9', kind: 'REPLAY', status: 'COMPLETED' })),
      compare: vi.fn().mockResolvedValue(comparison()),
    };
  });

  async function open<T>(page: Type<T>, params: Record<string, string> = {}) {
    const paramMap = convertToParamMap(params);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(paramMap), snapshot: { paramMap } } },
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        { provide: LearningApi, useValue: api },
        { provide: StoriesFeedApi, useValue: { feed: vi.fn().mockResolvedValue({ weakestCompetency: null, stories: [] }) } },
      ],
    });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(page);
    const root = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let i = 0; i < 4; i++) {
        await new Promise((resolve) => setTimeout(resolve, 0));
        fixture.detectChanges();
        await fixture.whenStable();
      }
    };
    await settle();
    const button = (label: string) => [...root.querySelectorAll('button')].find((b) => text(b).startsWith(label));
    const click = async (label: string) => {
      button(label)!.click();
      await settle();
    };
    const type = async (selector: string, value: string, event = 'input') => {
      const field = root.querySelector(selector) as HTMLInputElement;
      field.value = value;
      field.dispatchEvent(new Event(event, { bubbles: true }));
      await settle();
    };
    const section = (id: string) => root.querySelector(`[aria-labelledby="${id}"]`);
    return { root, settle, button, click, type, section, navigate };
  }

  it('lists every mission with where the learner stands, and opens the ones that can be played', async () => {
    const at = (slug: string, over: Parameters<typeof summary>[0] = {}) => summary({ slug, title: slug, playable: true, levelLocked: false, availability: 'IMPLEMENTED', ...over });
    api['missions'].mockResolvedValue({
      unlockedLevel: 'ROOKIE',
      missions: [
        at('reussie', { progress: { attempts: 1, passed: true, bestScore: 81.5, activeSessionId: null } }),
        at('ouverte', { progress: { attempts: 1, passed: false, bestScore: null, activeSessionId: 's-1' } }),
        at('ratee', { progress: { attempts: 2, passed: false, bestScore: 55, activeSessionId: null } }),
        at('loin', { levelLocked: true, progress: { attempts: 0, passed: false, bestScore: null, activeSessionId: null } }),
        at('coupee', { playable: false, availability: 'DISABLED_BY_ADMIN', progress: { attempts: 0, passed: false, bestScore: null, activeSessionId: null } }),
      ],
    });
    const page = await open(MissionsPage);
    const tiles = [...page.root.querySelectorAll('.tile')];
    expect(tiles.map((t) => text(t.querySelector('.state')))).toEqual([
      'Réussie, 81,5 / 100',
      'En cours',
      'À retenter, 55 / 100',
      'Conseillée plus tard',
      'Désactivée par un administrateur',
    ]);
    expect(tiles.map((t) => t.getAttribute('href'))).toEqual(['/learn/missions/reussie', '/learn/sessions/s-1', '/learn/missions/ratee', '/learn/missions/loin', null]);
    expect(text(page.section('ms-progress'))).toContain('Missions réussies1 sur 6');
    expect(text(page.section('ms-skills'))).toContain('62 / 100');
  });

  it('offers to try again when the missions cannot be read', async () => {
    api['missions'].mockRejectedValueOnce(new Error('offline'));
    const page = await open(MissionsPage);
    expect(page.root.querySelector('[role="alert"]')).toBeTruthy();
    await page.click('Réessayer');
    expect(page.section('ms-all')).toBeTruthy();
  });

  it('presents a mission with French figures and starts it with the chosen mentor', async () => {
    const page = await open(BriefingPage, { slug: 'protect-your-capital' });
    expect(text(page.root)).toContain('Commission de 0,25 % par exécution');
    expect(text(page.section('br-wallet'))).toContain('9 000 DT');
    const mode = page.root.querySelector<HTMLInputElement>('input[value="CRITICAL"]')!;
    mode.click();
    await page.click('Commencer la mission');
    expect(api['start'].mock.calls[0]).toContain('CRITICAL');
    expect(page.navigate.mock.calls[0][0]).toBe('/learn/sessions/s-1');
  });

  it('does not start a mission an administrator switched off', async () => {
    api['mission'].mockResolvedValue(briefing({ availability: 'DISABLED_BY_ADMIN' }));
    api['missions'].mockResolvedValue({ unlockedLevel: 'ROOKIE', missions: [summary({ slug: 'protect-your-capital', playable: false, availability: 'DISABLED_BY_ADMIN' })] });
    const page = await open(BriefingPage, { slug: 'protect-your-capital' });
    expect(page.button('Commencer')!.disabled).toBe(true);
    expect(text(page.section('br-start'))).toContain('Un administrateur a désactivé cette mission');
  });

  it('sends an order with its reason, its confidence and a price typed with a comma', async () => {
    const page = await open(PlayerPage, { id: 's-1' });
    await page.type('#lt-type', 'LIMIT', 'change');
    await page.type('#lt-quantity', '10');
    await page.type('#lt-price', '9,875');
    page.root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(api['command']).not.toHaveBeenCalled(); // no reason given yet
    const reason = (page.root.querySelector('#lt-reason') as HTMLSelectElement).options[1].value;
    await page.type('#lt-reason', reason, 'change');
    await page.type('#lt-confidence', '0', 'change');
    page.root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(api['command']).toHaveBeenCalledTimes(1);
    expect(api['command'].mock.calls[0][1].command).toMatchObject({ type: 'PLACE_ORDER', orderType: 'LIMIT', quantity: 10, limitPrice: 9.875, rationale: reason, confidence: 0 });
  });

  it('shows the market in French figures and asks before giving up', async () => {
    const page = await open(PlayerPage, { id: 's-1' });
    expect(text(page.section('pl-value'))).toContain('10 000,000 DT');
    expect(text(page.section('pl-market'))).toContain('0,20 %');
    await page.click('Abandonner');
    expect(api['abandon']).not.toHaveBeenCalled();
    await page.click('Oui, abandonner');
    expect(api['abandon']).toHaveBeenCalledTimes(1);
  });

  it('takes the ticket away once the mission is over', async () => {
    api['session'].mockResolvedValue(session({ status: 'COMPLETED' }));
    const page = await open(PlayerPage, { id: 's-1' });
    expect(page.root.querySelector('form')).toBeNull();
    expect(page.root.querySelector('a[href="/learn/sessions/s-1/review"]')).toBeTruthy();
  });

  it('explains the score, then replays the mission from a decision', async () => {
    api['session'].mockResolvedValue(session({ status: 'COMPLETED' }));
    const page = await open(ReviewPage, { id: 's-1' });
    expect(text(page.section('rv-score'))).toMatch(/\/ 100/);
    expect(text(page.section('rv-confidence'))).toContain('0,210');
    expect(page.button('Choisissez une décision')!.disabled).toBe(true);
    page.root.querySelector<HTMLInputElement>('input[name="branch-point"]')!.click();
    await page.settle();
    await page.click('Rejouer à partir de là');
    expect(api['branch']).toHaveBeenCalledTimes(1);
    expect(text(page.section('rv-compare'))).toContain('Valeur finale');
  });
});
