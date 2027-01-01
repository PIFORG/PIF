import { Directive, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { describeApiError } from '../core/api/errors';
import { newIdempotencyKey } from '../core/api/learning-api';
import {
  OnboardingApi,
  type Assessment,
  type OnboardingMethod,
  type OnboardingOverview,
  type OnboardingResult,
  type OnboardingStep,
} from '../core/api/onboarding-api';

type Screen = 'loading' | 'choose' | 'assess' | 'result';

const STEP_TITLES: Record<string, string> = {
  SELECT: 'Choisissez vos valeurs',
  ALLOCATE: 'Répartissez votre capital',
  BUY: 'Passez vos ordres',
  DIVERSIFY: 'Vérifiez la diversification',
  REACT: 'Le marché chute',
  ADJUST: 'Ajustez et justifiez',
};

const NUMBER = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 3, maximumFractionDigits: 3 });
const PERCENT = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 1, maximumFractionDigits: 1, signDisplay: 'exceptZero' });
const INTEGER = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 });

/**
 * Starting assessment: choose a method, take it, see one's level. The score and the level come from the server;
 * the page only sends choices.
 */
@Directive()
export abstract class OnboardingController implements OnInit {
  private readonly api = inject(OnboardingApi);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly levelLabels: Record<string, string> = {
    BEGINNER: 'débutant',
    INTERMEDIATE: 'intermédiaire',
    ADVANCED: 'avancé',
  };
  protected readonly overview = signal<OnboardingOverview | null>(null);
  protected readonly assessment = signal<Assessment | null>(null);
  protected readonly shownResult = signal<OnboardingResult | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly screen = computed<Screen>(() => {
    if (this.shownResult()) return 'result';
    if (this.assessment()?.step) return 'assess';
    if (this.overview()) return 'choose';
    return 'loading';
  });
  protected readonly step = computed<OnboardingStep | null>(() => this.assessment()?.step ?? null);
  protected readonly progress = computed(() => {
    const a = this.assessment();
    return a ? Math.round((a.answered / a.totalSteps) * 100) : 0;
  });
  protected readonly stepTitle = computed(() => {
    const s = this.step();
    if (!s) return '';
    return s.kind === 'QUESTION' ? (s.theme ?? '') : (STEP_TITLES[s.kind] ?? '');
  });

  // Réponses en cours de saisie, remises à zéro à chaque étape.
  protected readonly choice = signal<number | null>(null);
  protected readonly selected = signal<string[]>([]);
  protected readonly weights = signal<Record<string, number>>({});
  protected readonly cash = signal(0);
  protected readonly orderType = signal<'LIMIT' | 'MARKET' | null>(null);
  protected readonly stopPct = signal<number | null>(null);
  protected readonly action = signal<string | null>(null);
  protected readonly addCode = signal<string>('');
  protected readonly reason = signal<string | null>(null);
  private idempotency = { step: -1, key: '' };

  protected readonly allocationTotal = computed(
    () => this.cash() + Object.values(this.weights()).reduce((sum, w) => sum + w, 0),
  );

  protected readonly canSubmit = computed(() => {
    const s = this.step();
    if (!s || this.busy()) return false;
    switch (s.kind) {
      case 'QUESTION':
        return this.choice() !== null;
      case 'SELECT':
        return this.selected().length >= (s.min ?? 3) && this.selected().length <= (s.max ?? 5);
      case 'ALLOCATE':
        return this.allocationTotal() === 100 && Object.values(this.weights()).every((w) => w >= 5);
      case 'BUY':
        return this.orderType() !== null && this.stopPct() !== null && this.choice() !== null;
      case 'DIVERSIFY':
        return this.action() !== null && (this.action() !== 'ADD_LINE' || this.addCode() !== '');
      case 'REACT':
        return this.action() !== null && this.choice() !== null;
      case 'ADJUST':
        return this.action() !== null && this.reason() !== null && (this.action() !== 'ADD_DIVERSIFY' || this.addCode() !== '');
    }
  });

  async ngOnInit(): Promise<void> {
    await this.refresh();
  }

  private async refresh(): Promise<void> {
    this.error.set(null);
    try {
      const overview = await this.api.overview();
      this.overview.set(overview);
      if (overview.active) {
        this.setAssessment(await this.api.get(overview.active.id));
      } else if (this.route.snapshot.queryParamMap.get('vue') === 'resultat' && overview.lastResult) {
        this.shownResult.set(overview.lastResult);
      }
    } catch (err) {
      this.error.set(describeApiError(err, 'Impossible de charger votre évaluation.'));
    }
  }

  private setAssessment(a: Assessment): void {
    this.assessment.set(a);
    if (a.result) {
      this.shownResult.set(a.result);
      return;
    }
    this.resetInputs(a.step ?? null);
  }

  private resetInputs(step: OnboardingStep | null): void {
    this.choice.set(null);
    this.orderType.set(null);
    this.stopPct.set(null);
    this.action.set(null);
    this.addCode.set('');
    this.reason.set(null);
    if (step?.kind === 'ALLOCATE') {
      const assets = step.assets ?? [];
      const share = Math.floor(80 / assets.length / 5) * 5;
      this.weights.set(Object.fromEntries(assets.map((a) => [a.code, share])));
      this.cash.set(100 - share * assets.length);
    }
    if (step?.kind === 'SELECT') this.selected.set([]);
  }

  protected async begin(method: OnboardingMethod): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      this.shownResult.set(null);
      this.setAssessment(await this.api.start(method));
    } catch (err) {
      this.error.set(describeApiError(err, 'Impossible de démarrer l\'évaluation.'));
    } finally {
      this.busy.set(false);
    }
  }

  protected async later(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    try {
      await this.api.defer();
      await this.router.navigateByUrl('/dashboard');
    } catch (err) {
      this.error.set(describeApiError(err, 'Action impossible pour le moment.'));
    } finally {
      this.busy.set(false);
    }
  }

  /** Asks first; `abandonNow` is for a page that has already asked. */
  protected async abandon(): Promise<void> {
    if (confirm('Abandonner cette évaluation ? Vos réponses ne seront pas notées.')) await this.abandonNow();
  }

  protected async abandonNow(): Promise<void> {
    const a = this.assessment();
    if (!a || this.busy()) return;
    this.busy.set(true);
    try {
      this.overview.set(await this.api.abandon(a.id));
      this.assessment.set(null);
    } catch (err) {
      this.error.set(describeApiError(err, 'Abandon impossible pour le moment.'));
    } finally {
      this.busy.set(false);
    }
  }

  protected async submit(): Promise<void> {
    const a = this.assessment();
    const s = this.step();
    if (!a || !s || !this.canSubmit()) return;
    // Même clé tant que l'étape n'a pas changé : un double clic ou une nouvelle tentative ne crée qu'une réponse.
    if (this.idempotency.step !== a.answered) this.idempotency = { step: a.answered, key: newIdempotencyKey() };
    this.busy.set(true);
    this.error.set(null);
    try {
      const next = await this.api.answer(a.id, a.answered, this.payload(s), this.idempotency.key);
      this.setAssessment(next);
      if (next.result) this.overview.set(await this.api.overview());
      window.scrollTo({ top: 0, behavior: 'smooth' });
    } catch (err) {
      this.error.set(describeApiError(err, 'Réponse non enregistrée. Réessayez.'));
      if ((err as { status?: number }).status === 409) this.setAssessment(await this.api.get(a.id));
    } finally {
      this.busy.set(false);
    }
  }

  private payload(s: OnboardingStep): Record<string, unknown> {
    switch (s.kind) {
      case 'QUESTION':
        return { choice: this.choice() };
      case 'SELECT':
        return { codes: this.selected() };
      case 'ALLOCATE':
        return { weights: this.weights(), cash: this.cash() };
      case 'BUY':
        return { orderType: this.orderType(), stopPct: this.stopPct(), costChoice: this.choice() };
      case 'DIVERSIFY':
        return { action: this.action(), addCode: this.addCode() || null };
      case 'REACT':
        return { action: this.action(), lossChoice: this.choice() };
      case 'ADJUST':
        return { action: this.action(), reason: this.reason(), addCode: this.addCode() || null };
    }
  }

  protected toggle(code: string): void {
    const current = this.selected();
    this.selected.set(current.includes(code) ? current.filter((c) => c !== code) : [...current, code]);
  }

  protected setWeight(code: string, value: string): void {
    this.weights.set({ ...this.weights(), [code]: this.clampPercent(value) });
  }

  protected setCash(value: string): void {
    this.cash.set(this.clampPercent(value));
  }

  private clampPercent(value: string): number {
    const n = Math.round(Number(value) / 5) * 5;
    return Number.isFinite(n) ? Math.min(100, Math.max(0, n)) : 0;
  }

  protected restart(): void {
    this.shownResult.set(null);
    this.assessment.set(null);
  }

  protected showResult(result: OnboardingResult): void {
    this.shownResult.set(result);
  }

  protected methodLabel(method: OnboardingMethod): string {
    return method === 'PRACTICE' ? 'Apprendre par la pratique' : 'Évaluer mes connaissances';
  }

  protected dt(value: number): string {
    return `${NUMBER.format(value)} DT`;
  }

  protected pct(value: number): string {
    return `${PERCENT.format(value)} %`;
  }

  protected int(value: number): string {
    return INTEGER.format(value);
  }

  protected date(iso: string): string {
    return new Date(iso).toLocaleDateString('fr-FR', { day: '2-digit', month: 'long', year: 'numeric' });
  }
}
