import { Injectable, inject } from '@angular/core';
import { ApiClient } from './api-client';
import type { ExperienceLevel } from './types';

export type OnboardingMethod = 'PRACTICE' | 'KNOWLEDGE';
export type OnboardingStatus = 'LEGACY' | 'PENDING' | 'DEFERRED' | 'COMPLETED';

export interface Labelled {
  key: string;
  label: string;
}

export interface PracticeAsset {
  code: string;
  name: string;
  sector: string;
  price: number;
  volatilityPct: number;
  turnover: number;
}

export interface PortfolioLine {
  code: string;
  name: string;
  sector: string;
  quantity: number;
  price: number;
  value: number;
  weightPct: number;
  stop: number | null;
}

export interface PracticePortfolio {
  date: string;
  value: number;
  cash: number;
  cashPct: number;
  changePct: number;
  fees: number;
  lines: PortfolioLine[];
  sectors: { sector: string; weightPct: number }[];
  effectiveLines: number;
  sectorCount: number;
}

export interface Lesson {
  title: string;
  points: string[];
  linkLabel: string;
  link: string;
}

/** L'étape en cours ; jamais la bonne réponse. */
export interface OnboardingStep {
  kind: 'QUESTION' | 'SELECT' | 'ALLOCATE' | 'BUY' | 'DIVERSIFY' | 'REACT' | 'ADJUST';
  date?: string;
  // quiz
  key?: string;
  theme?: string;
  themeIndex?: number;
  themeCount?: number;
  lesson?: Lesson;
  prompt?: string;
  options?: string[];
  // pratique
  capital?: number;
  assets?: PracticeAsset[];
  min?: number;
  max?: number;
  orders?: { code: string; name: string; quantity: number; price: number; notional: number }[];
  feeRule?: string;
  stops?: number[];
  costQuestion?: { prompt: string; choices: number[] };
  portfolio?: PracticePortfolio;
  actions?: Labelled[];
  addable?: PracticeAsset[];
  stopFills?: { name: string; date: string; quantity: number; price: number }[];
  moves?: { name: string; entry: number; shock: number; changePct: number }[];
  lossQuestion?: { prompt: string; choices: number[] };
  reasons?: Labelled[];
}

export interface ResultComponent {
  key: string;
  label: string;
  score: number;
  weight: number;
}

export interface OnboardingResult {
  assessmentId: string;
  completedAt: string;
  method: OnboardingMethod;
  score: number;
  level: ExperienceLevel;
  levelLabel: string;
  riskCapped: boolean;
  components: ResultComponent[];
  strengths: string[];
  improve: string[];
  message: string;
  mission: { slug: string; title: string; link: string };
  grid: {
    weights: Record<string, number>;
    levels: { level: ExperienceLevel; min: number; max: number }[];
    advancedMinRisk: number;
  };
  simulator: { label: string; link: string };
  corrections?: { prompt: string; component: string; answer: string; expected: string; correct: boolean; explanation: string }[];
  evidence?: { step: number; component: string; score: number; detail: string }[];
  outcome?: { portfolio: PracticePortfolio; equalWeightChangePct: number; period: string; note: string };
}

export interface AssessmentSummary {
  id: string;
  method: OnboardingMethod;
  status: 'IN_PROGRESS' | 'COMPLETED' | 'ABANDONED';
  answered: number;
  totalSteps: number;
  score: number | null;
  level: ExperienceLevel | null;
  startedAt: string;
  endedAt: string | null;
}

export interface Assessment extends AssessmentSummary {
  step?: OnboardingStep;
  result?: OnboardingResult;
}

export interface OnboardingOverview {
  status: OnboardingStatus;
  needsOnboarding: boolean;
  initialLevel: ExperienceLevel | null;
  initialAssessedAt: string | null;
  currentLevel: ExperienceLevel;
  active: AssessmentSummary | null;
  history: AssessmentSummary[];
  lastResult: OnboardingResult | null;
}

/** Diagnostic d'onboarding : le client envoie des choix, le serveur calcule tout. */
@Injectable({ providedIn: 'root' })
export class OnboardingApi {
  private readonly api = inject(ApiClient);

  overview(): Promise<OnboardingOverview> {
    return this.api.request<OnboardingOverview>('/onboarding', { method: 'GET' });
  }

  start(method: OnboardingMethod): Promise<Assessment> {
    return this.api.request<Assessment>('/onboarding/assessments', { method: 'POST', body: { method } });
  }

  get(id: string): Promise<Assessment> {
    return this.api.request<Assessment>(`/onboarding/assessments/${encodeURIComponent(id)}`, { method: 'GET' });
  }

  answer(id: string, stepIndex: number, payload: Record<string, unknown>, idempotencyKey: string): Promise<Assessment> {
    return this.api.request<Assessment>(`/onboarding/assessments/${encodeURIComponent(id)}/answers`, {
      method: 'POST',
      body: { stepIndex, payload, idempotencyKey },
    });
  }

  abandon(id: string): Promise<OnboardingOverview> {
    return this.api.request<OnboardingOverview>(`/onboarding/assessments/${encodeURIComponent(id)}/abandon`, {
      method: 'POST',
    });
  }

  defer(): Promise<OnboardingOverview> {
    return this.api.request<OnboardingOverview>('/onboarding/defer', { method: 'POST' });
  }
}
