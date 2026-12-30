import { Directive, inject, signal, type OnInit } from '@angular/core';
import { describeApiError } from '../../core/api/errors';
import { OnboardingApi, type OnboardingOverview } from '../../core/api/onboarding-api';
import { ReferralApi, type MyReferrals } from '../../core/api/referral-api';

const LEVELS: Record<string, string> = { BEGINNER: 'Débutant', INTERMEDIATE: 'Intermédiaire', ADVANCED: 'Avancé' };

function day(iso: string | null): string {
  return iso ? new Date(iso).toLocaleDateString('fr-FR', { day: '2-digit', month: 'short', year: 'numeric' }) : '';
}

/** The level given by the assessment, and where it stands. */
@Directive()
export abstract class DiagnosticController implements OnInit {
  private readonly api = inject(OnboardingApi);
  protected readonly state = signal<OnboardingOverview | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly levels = LEVELS;
  protected readonly day = day;

  protected actionLabel(s: OnboardingOverview): string {
    if (s.active) return "Reprendre l'évaluation";
    return s.lastResult ? 'Refaire une évaluation' : "Passer l'évaluation";
  }

  async ngOnInit(): Promise<void> {
    try {
      this.state.set(await this.api.overview());
    } catch (err) {
      this.error.set(describeApiError(err, 'Niveau indisponible pour le moment.'));
    }
  }
}

/** Referral code, its link and the people who used it. */
@Directive()
export abstract class ReferralController implements OnInit {
  private readonly api = inject(ReferralApi);
  protected readonly data = signal<MyReferrals | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly copied = signal(false);
  protected readonly day = day;

  async ngOnInit(): Promise<void> {
    try {
      this.data.set(await this.api.mine());
    } catch (err) {
      this.error.set(describeApiError(err, 'Parrainage indisponible pour le moment.'));
    }
  }

  protected async copy(code: string): Promise<void> {
    const link = `${window.location.origin}/register?ref=${encodeURIComponent(code)}`;
    try {
      await navigator.clipboard.writeText(link);
      this.copied.set(true);
    } catch {
      window.prompt('Lien de parrainage', link);
    }
  }
}
