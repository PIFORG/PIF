/** UI strings for the French (fr) locale — user-visible copy only. */

const FR = {
  nav: {
    groupWorkspace: 'Espace de travail',
    groupResearch: 'Analyses',
    groupLearn: 'Apprentissage',
    groupInsurance: 'Assurance',
    groupAccount: 'Compte',
    groupAdmin: 'Administration',
    overview: "Vue d'ensemble",
    markets: 'Marchés financiers',
    tradingDesk: 'Négociation',
    portfolios: 'Portefeuilles',
    riskAnalytics: 'Analyser les risques',
    backtesting: 'Tester une stratégie',
    strategies: 'Catalogue de stratégies',
    aiInsights: 'Prévisions de marché',
    tradingAgent: 'Agent de trading',
    bankStress: 'Simuler une crise bancaire',
    explainableAi: 'Comprendre les prévisions',
    marketQuest: 'Mon parcours',
    finStories: 'Histoires financières',
    challenges: 'Défis boursiers',
    marketRooms: "Salles d'apprentissage",
    actuarialLab: 'Assurance et actuariat',
    profile: 'Profil',
    security: 'Sécurité',
    sessions: 'Sessions',
    platform: 'Tableau de bord',
    users: 'Utilisateurs',
    audit: "Journal d'activité",
    settings: 'Paramètres',
    admin: 'Espace administration',
  },
  status: {
    live: 'Disponible',
    demo: 'Démo',
    preview: 'Aperçu',
    previewBackendPending: 'Aperçu · moteur en attente',
    on: 'Activée',
    off: 'Désactivée',
    active: 'Actif',
    pendingVerification: 'Vérification en attente',
    suspended: 'Suspendu',
    deactivated: 'Désactivé',
    deleted: 'Supprimé',
  },
  common: {
    signIn: 'Se connecter',
    signOut: 'Se déconnecter',
    createAccount: 'Créer un compte',
    loading: 'Chargement…',
    tryAgain: 'Réessayer',
    manage: 'Gérer',
    open: 'Ouvrir',
    cancel: 'Annuler',
    save: 'Enregistrer',
    saving: 'Enregistrement…',
    search: 'Rechercher',
    back: 'Retour',
    continue: 'Continuer',
    email: 'E-mail',
    password: 'Mot de passe',
    confirm: 'Confirmer',
    working: 'Traitement…',
    previous: 'Précédent',
    next: 'Suivant',
    clear: 'Effacer',
    view: 'Voir',
    any: 'Tous',
    never: 'Jamais',
    notAvailableYet: 'pas encore disponible',
    sampleData: "Données d'exemple",
    workspace: 'Espace de travail',
    research: 'Recherche',
    account: 'Compte',
    backToSignIn: 'Retour à la connexion',
    continueToSignIn: 'Continuer vers la connexion',
  },
  auth: {
    twoStepVerification: 'Vérification en deux étapes',
    forgotPassword: 'Mot de passe oublié ?',
    register: "S'inscrire",
    welcomeBack: 'Bon retour',
    accessDenied: 'Accès refusé',
  },
  settings: {
    title: 'Paramètres',
    description: 'Profil, sécurité, appareils.',
    navAria: 'Paramètres',
  },
  admin: {
    title: 'Administration',
    description: 'Comptes, rôles, journal de sécurité.',
    navAria: 'Administration',
  },
  dashboard: {
    goodMorning: 'Bonjour',
    goodAfternoon: 'Bon après-midi',
    goodEvening: 'Bonsoir',
    welcomeBack: 'Bon retour, ',
    administrator: 'Administrateur',
    investor: 'Investisseur',
    beginner: 'Débutant',
    intermediate: 'Intermédiaire',
    advanced: 'Avancé',
  },
  risk: {
    title: 'Risques',
    pageDescription: 'VaR, concentration et chocs — calculés serveur.',
  },
  backtesting: {
    title: 'Backtest',
    pageDescription: 'Stratégie sur les clôtures réelles des séances déjà rejouées.',
  },
  learn: {
    eyebrow: 'Apprentissage',
    hubTitle: 'Parcours',
    hubDescription: 'Missions notées sur risque, décisions et exécution.',
    storiesTitle: 'Reels',
    storiesDescription: 'Dilemme · deux issues · votez A ou B.',
    backToHub: 'Parcours',
  },
  actuarial: {
    eyebrow: 'Assurance',
    labTitle: 'Actuariat',
    labDescription: 'Prime, pertes, provisions, capital, ALM.',
    pricingTitle: 'Prime',
    pricingDescription: 'Fréquence, sévérité, chargements.',
    monteCarloTitle: 'Monte Carlo',
    monteCarloDescription: 'Queue, quantiles, déficit.',
    reservingTitle: 'Provisions',
    reservingDescription: 'Chain ladder, ELR, Bornhuetter–Ferguson.',
    openPricing: 'Ouvrir',
  },
  modules: {
    backToOverview: "Vue d'ensemble",
  },
  landing: {
    heroTitleAccent: 'sans risque réel.',
    tagline: 'Marchés financiers, sans risque réel.',
  },
  validation: {
    emailInvalid: 'Saisissez une adresse e-mail valide',
    passwordRequired: 'Le mot de passe est obligatoire',
    passwordMin: 'Le mot de passe doit contenir au moins 8 caractères',
    passwordMax: 'Le mot de passe est trop long',
    passwordLetter: 'Le mot de passe doit contenir une lettre',
    passwordNumber: 'Le mot de passe doit contenir un chiffre',
    passwordSymbol: 'Le mot de passe doit contenir un symbole',
    passwordsDiffer: 'Les mots de passe ne correspondent pas',
    passwordHint: 'Au moins 8 caractères, dont une lettre, un chiffre et un symbole.',
    mfaCode: 'Saisissez un code à 6 chiffres ou un code de récupération',
    mfaTotp: "Saisissez le code à 6 chiffres de l'application d'authentification",
    firstNameRequired: 'Le prénom est obligatoire',
    lastNameRequired: 'Le nom est obligatoire',
    currentPasswordRequired: 'Le mot de passe actuel est obligatoire',
    currencyCode: 'Choisissez un code devise à 3 lettres',
    timezone: 'Choisissez un fuseau horaire',
  },
} as const;

function resolve(obj: Record<string, unknown>, path: string): string | undefined {
  const parts = path.split('.');
  let cur: unknown = obj;
  for (const p of parts) {
    if (cur === null || typeof cur !== 'object' || !(p in (cur as object))) return undefined;
    cur = (cur as Record<string, unknown>)[p];
  }
  return typeof cur === 'string' ? cur : undefined;
}

/** Resolve a dot-separated key into a French UI string. */
export function t(key: string): string {
  return resolve(FR as unknown as Record<string, unknown>, key) ?? key;
}

export { FR };
