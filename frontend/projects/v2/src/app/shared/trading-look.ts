import { computed, inject, type Signal } from '@angular/core';
import { ThemeService } from '@pif/core/theme/theme.service';
import type { ChartPalette } from '@pif/trading/pro-terminal-chart.component';

/** Chart colors of the kit, on the PIF blues. */
const KIT_CHART: ChartPalette = {
  up: '#0fedbe',
  down: '#f63c6b',
  ma: '#8085ff',
  rsi: '#2dcaff',
  macd: '#2dcaff',
  signal: '#ffaa2b',
  background: '#0c1422',
  grid: 'rgba(160, 176, 200, 0.08)',
  text: '#a0b0c8',
  line: 'rgba(160, 176, 200, 0.3)',
  label: '#182640',
};

/** The same roles in the light theme: a canvas cannot read the CSS variables. */
const KIT_CHART_LIGHT: ChartPalette = {
  up: '#00735a',
  down: '#c4183f',
  ma: '#5a4fd6',
  rsi: '#0b5cc4',
  macd: '#0b5cc4',
  signal: '#8a5200',
  background: '#ffffff',
  grid: 'rgba(63, 80, 108, 0.1)',
  text: '#3f506c',
  line: 'rgba(63, 80, 108, 0.35)',
  label: '#3f506c',
};

/** Chart colors of the theme in use; called while a page is being created. */
export function kitChart(): Signal<ChartPalette> {
  const { theme } = inject(ThemeService);
  return computed(() => (theme() === 'light' ? KIT_CHART_LIGHT : KIT_CHART));
}

/** What an order has become, in one word. */
export const STATUS_LABEL: Record<string, string> = {
  OPEN: 'Ouvert',
  PARTIALLY_FILLED: 'Partiellement exécuté',
  FILLED: 'Exécuté',
  CANCELLED: 'Annulé',
  EXPIRED: 'Expiré',
  REJECTED: 'Refusé',
};
