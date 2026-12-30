/** Libellés français pour les codes d'événements et résultats d'audit admin. */

/** Every code the server writes, by subject. */
export const EVENT_GROUPS: readonly { title: string; events: Record<string, string> }[] = [
  {
    title: 'Connexions et sessions',
    events: {
      LOGIN_SUCCESS: 'Connexion réussie',
      LOGIN_FAILURE: 'Échec de connexion',
      LOGIN_MFA_CHALLENGE: 'Code de deuxième étape demandé',
      MFA_LOGIN_FAILURE: 'Code de deuxième étape refusé',
      ACCOUNT_LOCKED: 'Compte verrouillé après trop d’essais',
      LOGOUT: 'Déconnexion',
      SESSION_REVOKED: 'Session fermée',
      SESSIONS_REVOKE_OTHERS: 'Autres sessions fermées',
      SESSIONS_REVOKE_ALL: 'Toutes les sessions fermées',
      SESSION_LIMIT_REVOKED: 'Session la plus ancienne fermée (limite atteinte)',
      REFRESH_REUSE_DETECTED: 'Jeton de session réutilisé, session coupée',
    },
  },
  {
    title: 'Compte',
    events: {
      REGISTER: 'Inscription',
      REGISTER_DUPLICATE: 'Inscription avec une adresse déjà connue',
      ACCOUNT_EXISTS_NOTICE: 'Avis « compte existant » envoyé',
      EMAIL_VERIFIED: 'E-mail vérifié',
      RESEND_VERIFICATION: 'Renvoi du lien de vérification',
      FORGOT_PASSWORD: 'Mot de passe oublié',
      PASSWORD_RESET: 'Mot de passe réinitialisé',
      PASSWORD_CHANGE: 'Mot de passe modifié',
      EMAIL_CHANGE_REQUESTED: 'Changement d’e-mail demandé',
      EMAIL_CHANGED: 'E-mail modifié',
      MFA_SETUP_STARTED: 'Deuxième étape : configuration commencée',
      MFA_ENABLED: 'Deuxième étape activée',
      MFA_DISABLED: 'Deuxième étape désactivée',
      MFA_RECOVERY_REGENERATED: 'Codes de récupération renouvelés',
      PERSONAL_DATA_EXPORTED: 'Données personnelles exportées',
      ACCOUNT_DEACTIVATED: 'Compte désactivé par son titulaire',
      ACCOUNT_DELETED: 'Compte supprimé',
      ONBOARDING_COMPLETED: 'Évaluation de départ terminée',
      REFERRAL_LINKED: 'Parrainage enregistré',
      REFERRAL_REWARDED: 'Parrainage récompensé',
    },
  },
  {
    title: 'Argent',
    events: {
      CASH_MOVEMENT: 'Mouvement d’argent',
      CASH_MOVEMENT_REFUSED: 'Opération d’argent refusée',
    },
  },
  {
    title: 'Administration',
    events: {
      ADMIN_BOOTSTRAP: 'Premier administrateur désigné',
      ADMIN_STATUS_CHANGE: 'Statut d’un compte modifié',
      ADMIN_ROLE_CHANGE: 'Rôle d’un compte modifié',
      PII_VIEW: 'Donnée personnelle consultée',
      ADMIN_MARKET_CLOSE: 'Marché fermé',
      ADMIN_MARKET_OPEN: 'Marché rouvert',
      ADMIN_INSTRUMENT_STATUS: 'Titre suspendu ou remis en jeu',
      ADMIN_AI_MODEL_FLAG: 'Modèle d’IA activé ou désactivé',
      ADMIN_MISSION_FLAG: 'Mission activée ou désactivée',
      ADMIN_STRESS_PRESET_FLAG: 'Scénario de crise activé ou désactivé',
      ADMIN_CHALLENGE_CREATE: 'Défi créé',
      ADMIN_NEWS_PUBLISH: 'Actualité publiée',
      ADMIN_NEWS_DELETE: 'Actualité retirée',
      ADMIN_SIM_PARAMS: 'Fil d’actualités mis en pause ou relancé',
      ADMIN_PLAYERS_EXPORT: 'Performances des joueurs exportées',
    },
  },
];

const EVENT_LABELS: Record<string, string> = Object.assign({}, ...EVENT_GROUPS.map((g) => g.events));

const OUTCOME_LABELS: Record<string, string> = {
  SUCCESS: 'Succès',
  FAILURE: 'Échec',
  DENIED: 'Refusé',
  ERROR: 'Erreur',
};

export function labelSecurityEvent(eventType: string | null | undefined): string {
  if (!eventType) return '—';
  const known = EVENT_LABELS[eventType];
  if (known) return known;
  const spaced = eventType.replaceAll('_', ' ').toLowerCase();
  return spaced.charAt(0).toUpperCase() + spaced.slice(1);
}

export function labelSecurityOutcome(outcome: string | null | undefined): string {
  if (!outcome) return '—';
  return OUTCOME_LABELS[outcome] ?? outcome;
}

export function formatSecurityEventLine(
  eventType: string,
  outcome: string,
  detail: string,
): string {
  return `${labelSecurityEvent(eventType)} · ${labelSecurityOutcome(outcome)} · ${detail}`;
}
