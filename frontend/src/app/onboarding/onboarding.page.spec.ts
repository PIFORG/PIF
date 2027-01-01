import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { OnboardingApi, type Assessment, type OnboardingOverview, type OnboardingResult } from '../core/api/onboarding-api';
import { OnboardingPage } from './onboarding.page';

const overview = (patch: Partial<OnboardingOverview> = {}): OnboardingOverview => ({
  status: 'PENDING',
  needsOnboarding: true,
  initialLevel: null,
  initialAssessedAt: null,
  currentLevel: 'BEGINNER',
  active: null,
  history: [],
  lastResult: null,
  ...patch,
});

const question = (answered: number): Assessment => ({
  id: 'a1',
  method: 'KNOWLEDGE',
  status: 'IN_PROGRESS',
  answered,
  totalSteps: 15,
  score: null,
  level: null,
  startedAt: '2026-12-24T10:00:00Z',
  endedAt: null,
  step: {
    kind: 'QUESTION',
    theme: 'Marchés et instruments',
    lesson: { title: 'Marchés et instruments', points: ['Une action est une part du capital.'], linkLabel: 'Voir', link: '/stories' },
    prompt: 'En achetant une action BIAT, vous détenez…',
    options: ['une part du capital', 'un prêt'],
  },
});

const result: OnboardingResult = {
  assessmentId: 'a1',
  completedAt: '2026-12-24T10:10:00Z',
  method: 'KNOWLEDGE',
  score: 68,
  level: 'INTERMEDIATE',
  levelLabel: 'Intermédiaire',
  riskCapped: false,
  components: [
    { key: 'KNOWLEDGE', label: 'Connaissances financières', score: 100, weight: 25 },
    { key: 'INSTRUMENTS', label: 'Analyse des instruments', score: 75, weight: 25 },
    { key: 'RISK', label: 'Gestion des risques', score: 50, weight: 30 },
    { key: 'DECISIONS', label: 'Qualité des décisions', score: 67, weight: 20 },
  ],
  strengths: ['Connaissances financières', 'Analyse des instruments'],
  improve: ['Gestion des risques'],
  message: 'Vous maîtrisez les fondamentaux. Poursuivez avec la gestion des risques.',
  mission: { slug: 'market-shock', title: 'Le choc de marché', link: '/learn/missions/market-shock' },
  simulator: { label: 'Bureau de trading, marché de Tunis', link: '/trading' },
  grid: {
    weights: { KNOWLEDGE: 25, INSTRUMENTS: 25, RISK: 30, DECISIONS: 20 },
    levels: [
      { level: 'BEGINNER', min: 0, max: 39 },
      { level: 'INTERMEDIATE', min: 40, max: 74 },
      { level: 'ADVANCED', min: 75, max: 100 },
    ],
    advancedMinRisk: 60,
  },
  corrections: [],
};

describe('Onboarding page', () => {
  let api: Record<string, ReturnType<typeof vi.fn>>;

  async function render() {
    TestBed.configureTestingModule({
      imports: [OnboardingPage],
      providers: [provideRouter([]), { provide: OnboardingApi, useValue: api }],
    });
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(OnboardingPage);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    api = {
      overview: vi.fn().mockResolvedValue(overview()),
      start: vi.fn().mockResolvedValue(question(0)),
      get: vi.fn().mockResolvedValue(question(3)),
      answer: vi.fn().mockResolvedValue(question(1)),
      abandon: vi.fn(),
      defer: vi.fn().mockResolvedValue(overview({ status: 'DEFERRED', needsOnboarding: false })),
    };
  });

  it('offers the two methods and "later" to a new account', async () => {
    const root = (await render()).nativeElement as HTMLElement;
    const methods = [...root.querySelectorAll('.ob-method-title')].map((e) => e.textContent?.trim());
    expect(methods).toEqual(['Apprendre par la pratique', 'Évaluer mes connaissances']);
    expect(root.textContent).toContain('Plus tard');
  });

  it('starts a method and sends only the chosen option, with a stable idempotency key', async () => {
    const fixture = await render();
    const root = fixture.nativeElement as HTMLElement;
    (root.querySelectorAll('.ob-method')[1] as HTMLButtonElement).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api['start']).toHaveBeenCalledWith('KNOWLEDGE');
    expect(root.querySelector('.ob-lesson')?.textContent).toContain('Micro-cours');

    const submit = root.querySelector('.ob-actions .btn-primary') as HTMLButtonElement;
    expect(submit.disabled).toBe(true);
    (root.querySelectorAll('.ob-choice input')[0] as HTMLInputElement).dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(submit.disabled).toBe(false);

    api['answer'].mockRejectedValueOnce(new Error('réseau'));
    submit.click();
    await fixture.whenStable();
    fixture.detectChanges();
    (root.querySelector('.ob-actions .btn-primary') as HTMLButtonElement).click();
    await fixture.whenStable();

    const calls = api['answer'].mock.calls;
    expect(calls).toHaveLength(2);
    expect(calls[0].slice(0, 3)).toEqual(['a1', 0, { choice: 0 }]);
    expect(calls[1][3]).toBe(calls[0][3]);
  });

  it('resumes an interrupted assessment', async () => {
    api['overview'].mockResolvedValue(overview({
      active: { id: 'a1', method: 'KNOWLEDGE', status: 'IN_PROGRESS', answered: 3, totalSteps: 15, score: null,
        level: null, startedAt: '2026-12-24T10:00:00Z', endedAt: null },
    }));
    const root = (await render()).nativeElement as HTMLElement;
    expect(api['get']).toHaveBeenCalledWith('a1');
    expect(root.textContent).toContain('Question 4 sur 15');
  });

  it('shows level, score, competencies and the recommended path', async () => {
    api['start'].mockResolvedValue({ ...question(15), status: 'COMPLETED', step: undefined, result });
    const fixture = await render();
    const root = fixture.nativeElement as HTMLElement;
    (root.querySelectorAll('.ob-method')[1] as HTMLButtonElement).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.querySelector('.ob-level')?.textContent).toContain('Intermédiaire');
    expect(root.querySelector('.ob-level')?.textContent).toContain('68/100');
    expect(root.querySelectorAll('.ob-components li')).toHaveLength(4);
    const mission = root.querySelector('.ob-actions .btn-primary') as HTMLAnchorElement;
    expect(mission.getAttribute('href')).toBe('/learn/missions/market-shock');
    expect(root.textContent).toContain('Gestion des risques');
  });
});
