import type { IconName } from '../shared/icon/icon.component';

/**
 * What the public page promises. Every line describes something that works today; nothing here is a forecast
 * and no figure is shown, since prices are only served to a signed-in account.
 */
export const PILLARS: { icon: IconName; title: string; body: string }[] = [
  {
    icon: 'trading',
    title: 'Trois marchés, cours réels',
    body: 'Tunisie, France et États-Unis : les séances passées sont rejouées, avec les frais et les règles de chaque pays.',
  },
  {
    icon: 'portfolio',
    title: 'Au-delà des actions',
    body: 'Options sur SPY, turbos sur le CAC 40, bons du Trésor tunisien et fonds de matières premières.',
  },
  {
    icon: 'risk',
    title: 'Portefeuilles et risque',
    body: 'Rendement, volatilité, pire baisse et perte possible, chaque mesure expliquée.',
  },
  {
    icon: 'strategy',
    title: 'Stratégies testées sur le passé',
    body: 'Rejouez une règle d\'achat et de vente sur les séances passées et comparez-la à un achat conservé.',
  },
  {
    icon: 'xai',
    title: 'IA de prédiction expliquée',
    body: 'Chaque prévision est montrée avec ses facteurs, sa fiabilité mesurée et ses limites.',
  },
  {
    icon: 'actuarial',
    title: 'Banque et assurance',
    body: 'Crise bancaire simulée, tarification, provisions et capital économique.',
  },
];

export const STEPS = [
  {
    title: 'Créez votre compte',
    body: 'Gratuit. Un e-mail l\'active ; la vérification en deux étapes est proposée ensuite.',
  },
  {
    title: 'Situez votre niveau',
    body: 'Dix à quinze minutes, par la pratique ou par un quiz. La première mission en dépend.',
  },
  {
    title: 'Négociez et progressez',
    body: 'Chaque mission se termine par un bilan de vos décisions, bonnes et mauvaises.',
  },
];

export const LIVE_NOW = [
  'Marchés tunisien, français et américain, séances réelles rejouées',
  'Salle « Direct » sur les cours réels américains',
  'Actions, options, turbos, bons du Trésor et matières premières',
  'Missions, FinStories, salles de jeu, défis et classement',
  'IA de prédiction, stress test bancaire et actuariat',
  'Vérification en deux étapes, gestion des sessions, export et suppression de vos données',
];

export const DISCLAIMER =
  "Simulation pédagogique : soldes, ordres et résultats sont virtuels et n'ont aucune valeur monétaire. " +
  'Rien ici ne constitue un conseil en investissement, et une performance simulée ne préjuge pas des résultats réels.';
