import { Injectable, type Signal, effect, inject, signal, untracked } from '@angular/core';
import type { ActuarialPreset } from '@pif/core/api/actuarial-api';

/** The fictional insurance portfolio chosen, kept from one actuarial page to the next. */
@Injectable({ providedIn: 'root' })
export class PortfolioChoice {
  readonly id = signal<string | null>(null);
}

/** Opens a page on the portfolio chosen on another one. Call it in a constructor. */
export function followPortfolio(presets: Signal<ActuarialPreset[] | null>, apply: (id: string) => void): PortfolioChoice {
  const choice = inject(PortfolioChoice);
  let done = false;
  effect(() => {
    const list = presets();
    if (!list || done) return;
    done = true;
    untracked(() => {
      const id = choice.id();
      if (id && list.some((p) => p.id === id)) apply(id);
    });
  });
  return choice;
}
