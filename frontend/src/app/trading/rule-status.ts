import type { FxRuleStatus, RuleStatus } from '../core/api/trading-api';

/** Badge of each provenance status, as on the stress-test page. */
export const FX_STATUS: Record<FxRuleStatus, { label: string; badge: string }> = {
  MEASURED: { label: 'Mesuré', badge: 'badge badge-active' },
  IMPOSED: { label: 'Imposé', badge: 'badge badge-pending' },
  DESIGN: { label: 'Conception', badge: 'badge badge-muted' },
};

/** What the game does with a market rule. */
export const RULE_STATUS_LABEL: Record<RuleStatus, string> = {
  APPLIED: 'Appliqué',
  ROOMS: 'Dans les salles',
  NOT_APPLIED: 'Non simulé',
  PLANNED: 'Prévu',
};
