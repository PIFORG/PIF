import { Injectable, signal } from '@angular/core';
import type { AiMarketCode, AiModelId } from '@pif/core/api/ai-api';

/** What is being looked at, kept from one laboratory tab to the next. */
@Injectable({ providedIn: 'root' })
export class LabChoice {
  readonly market = signal<AiMarketCode>('TN');
  readonly model = signal<AiModelId>('market-return-gbm');
  /** Symbol of the share explained; the first of the list when null. */
  readonly share = signal<string | null>(null);

  chooseMarket(market: AiMarketCode): void {
    if (market === this.market()) return;
    this.market.set(market);
    this.share.set(null);
  }
}

export const MODELS: { id: AiModelId; label: string }[] = [
  { id: 'market-return-gbm', label: 'Arbres de décision' },
  { id: 'market-return-linear', label: 'Régression linéaire' },
];
