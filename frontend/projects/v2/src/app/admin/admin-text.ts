import { labelSecurityOutcome } from '@pif/admin/admin-security-labels';
import type { OpsJobRun } from '@pif/core/api/admin-platform-api';
import type { UserRole, UserStatus } from '@pif/core/api/types';
import { formatMoney } from '@pif/core/format/finance';
import { ENTRY_LABEL } from '@pif/trading/trading-format';
import { atTime, onDay } from '../settings/when';

/** Words of the administration pages: the server speaks in codes, the screen in French. */
export const ROLE_LABEL: Record<UserRole, string> = {
  INVESTOR: 'Investisseur',
  ADMIN: 'Administrateur',
  GAME_MASTER: 'Animateur',
  AUDITOR: 'Auditeur',
};

export const STATUS_LABEL: Record<UserStatus, string> = {
  ACTIVE: 'Actif',
  PENDING_VERIFICATION: 'En attente de vérification',
  SUSPENDED: 'Suspendu',
  DEACTIVATED: 'Désactivé',
  DELETED: 'Supprimé',
};

export const JOBS: Record<string, { label: string; what: string }> = {
  NEWS_IMPORT: { label: 'Collecte des actualités', what: 'Titres et liens des sources configurées.' },
  AI_TRAINING: { label: "Entraînement des modèles d'IA", what: 'Un apprentissage par marché, sur les séances passées.' },
  STRESS_EMULATOR_TRAINING: { label: 'Entraînement du stress test', what: "Émulateur du modèle bancaire du Laboratoire." },
  BANK_RECONCILIATION: { label: 'Rapprochement banque et courtier', what: 'Chaque nuit : relevé de la banque contre comptes des joueurs.' },
  AUDIT_CHAIN_CHECK: { label: "Contrôle du journal d'audit", what: 'Chaque nuit : le sceau de chaque ligne et de la précédente.' },
};

export const jobLabel = (job: string): string => JOBS[job]?.label ?? job;

export const JOB_TONE: Record<OpsJobRun['status'], 'ok' | 'warn' | 'bad' | 'none'> = {
  SUCCESS: 'ok',
  PARTIAL: 'warn',
  FAILURE: 'bad',
  SKIPPED: 'none',
};

const ISO = /\d{4}-\d\d-\d\dT\d\d:\d\d(?::\d\d(?:\.\d+)?)?Z/g;

/** A sentence of the server, with its task codes and machine dates made readable. */
export function plain(text: string | null | undefined): string {
  if (!text) return '';
  let out = text.replace(ISO, (iso) => atTime(iso));
  for (const [code, job] of Object.entries(JOBS)) out = out.replaceAll(code, `« ${job.label} »`);
  return out;
}

export function duration(ms: number): string {
  if (ms < 1000) return `${ms} ms`;
  const s = Math.round(ms / 1000);
  return s < 60 ? `${s} s` : `${Math.floor(s / 60)} min ${String(s % 60).padStart(2, '0')} s`;
}

const MARKET = { TN: 'Tunisie', FR: 'France', US: 'États-Unis', EU: 'Zone euro', GLOBAL: 'Tous' } as Record<string, string>;
export const marketName = (code: unknown): string => MARKET[String(code)] ?? String(code ?? '—');

const KEY: Record<string, string> = {
  status: 'Statut',
  from: 'Avant',
  to: 'Après',
  role: 'Rôle',
  reason: 'Motif',
  field: 'Donnée consultée',
  scope: 'Portée',
  via: 'Par',
  lockMinutes: 'Durée du verrou',
  maxSessions: 'Limite de sessions',
  targetInUse: 'Adresse déjà prise',
  sessions: 'Sessions fermées',
  credentialRecords: 'Accès effacés',
  recoveryCodes: 'Codes effacés',
  auditEvents: 'Traces anonymisées',
  origin: 'Origine',
  portfolioId: 'Compte-titres',
  type: 'Nature',
  adviceId: 'Avis bancaire',
  executionId: 'Exécution',
  valueAt: 'Date de valeur',
  sessionId: 'Session',
  addressTag: 'Empreinte de l’adresse',
  route: 'Requête',
  refusal: 'Raison du refus',
};

const VALUE: Record<string, string> = {
  ...ROLE_LABEL,
  ...STATUS_LABEL,
  PLAYER: 'le joueur',
  SYSTEM: 'la plateforme',
  UNKNOWN_ACCOUNT: 'compte inconnu',
  BAD_PASSWORD: 'mot de passe faux',
  LOCKED: 'compte verrouillé',
  INSUFFICIENT_CASH: 'liquidités insuffisantes',
  email: 'adresse e-mail',
};
const UUID = /^[0-9a-f]{8}-[0-9a-f-]{27}$/i;

export const shortId = (id: string): string => id.slice(0, 8);

function valueText(key: string, value: unknown): string {
  if (value === null || value === undefined) return '—';
  if (typeof value === 'boolean') return value ? 'oui' : 'non';
  if (typeof value === 'object') return JSON.stringify(value);
  const text = String(value);
  if (key === 'type') return (ENTRY_LABEL as Record<string, string>)[text] ?? text;
  if (key === 'valueAt') return onDay(text);
  if (key === 'lockMinutes') return `${text} min`;
  if (UUID.test(text)) return shortId(text);
  return VALUE[text] ?? text.replace(ISO, (iso) => atTime(iso));
}

/** The details of an event, one readable line each; the amount keeps its currency. */
export function contextLines(context: Record<string, unknown> | null): { key: string; label: string; value: string; full: string }[] {
  const { amountMillimes, currency, ...rest } = context ?? {};
  const lines = Object.entries(rest).map(([key, value]) => ({
    key,
    label: KEY[key] ?? key,
    value: valueText(key, value),
    full: typeof value === 'string' ? value : '',
  }));
  if (typeof amountMillimes === 'number') {
    const amount = formatMoney(amountMillimes / 1000, String(currency ?? 'TND'));
    lines.unshift({ key: 'amount', label: 'Montant', value: amount, full: '' });
  }
  return lines;
}

/** The one thing worth reading without opening the line. */
export function contextHint(context: Record<string, unknown> | null): string {
  const lines = contextLines(context);
  const pick = (key: string) => lines.find((l) => l.key === key)?.value;
  if (pick('amount')) return `${pick('type') ?? ''} ${pick('amount')}`.trim();
  if (pick('from') && pick('to')) return `${pick('from')} → ${pick('to')}`;
  return pick('refusal') ?? pick('reason') ?? '';
}

export const outcomeText = labelSecurityOutcome;
export const isRefusal = (outcome: string): boolean => outcome !== 'SUCCESS';
