import { type Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it } from 'vitest';
import { NewsApi } from '@pif/core/api/news-api';
import { MarketApi } from '@pif/core/api/trading-api';
import { NewsTapeComponent } from './news-tape.component';
import { QuotesTapeComponent } from './quotes-tape.component';

/** Round test figures, not market data. */
const text = (el: Element | null | undefined) => el?.textContent?.replace(/[\s\u00a0\u202f]+/g, ' ').trim() ?? '';
const headline = { id: 'n1', title: 'Titre de test', summary: 'Résumé.', symbol: null, sector: 'Banques', publishedAt: '2026-12-01T10:00:00Z', provenance: 'RSS', originalUrl: 'https://example.org/a' };

async function open<T>(component: Type<T>, provide: unknown, useValue: object) {
  TestBed.configureTestingModule({ providers: [provideRouter([]), { provide, useValue }] });
  const page = TestBed.createComponent(component);
  await page.whenStable();
  await page.whenStable();
  return { page, el: page.nativeElement as HTMLElement };
}

describe('banners above the pages', () => {
  it('scrolls prices with their currency; the copy that makes the loop is hidden from assistive tools', async () => {
    const share = { symbol: 'AAA', name: 'Alpha', market: 'TN', currency: 'TND', assetClass: 'EQUITY', changePct: -1.5, priceDecimals: 2, dataKind: 'REPLAY', quote: { mid: 10 } };
    const { page, el } = await open(QuotesTapeComponent, MarketApi, { instruments: async () => ({ asOf: '2026-12-01T10:00:00Z', instruments: [share] }) });
    const [first, copy] = [...el.querySelectorAll('ul')];
    expect(text(first)).toContain('10,00 DT');
    expect(first.querySelector('.down')).toBeTruthy();
    expect(first.querySelector('a')!.getAttribute('href')).toBe('/trading?symbol=AAA');
    expect(copy.getAttribute('aria-hidden')).toBe('true');
    expect(copy.querySelector('a')!.getAttribute('tabindex')).toBe('-1');
    el.querySelector<HTMLButtonElement>(':scope > button')!.click();
    await page.whenStable();
    expect(el.querySelector('.track')!.classList).toContain('still');
  });

  it('opens a headline with its article and closes it with Escape', async () => {
    const { page, el } = await open(NewsTapeComponent, NewsApi, { feed: async () => ({ items: [headline], limitations: [] }) });
    el.querySelector<HTMLButtonElement>('li button')!.click();
    await page.whenStable();
    expect(text(el.querySelector('[role="dialog"]'))).toContain('Résumé.');
    expect(el.querySelector('[role="dialog"] a')!.getAttribute('rel')).toContain('noopener');
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await page.whenStable();
    expect(el.querySelector('[role="dialog"]')).toBeNull();
  });

  it('says when the administrator stopped the feed', async () => {
    const { el } = await open(NewsTapeComponent, NewsApi, { feed: async () => ({ items: [], availability: 'PAUSED_BY_ADMIN', limitations: [] }) });
    expect(text(el)).toContain("à la demande de l'administrateur");
  });
});
