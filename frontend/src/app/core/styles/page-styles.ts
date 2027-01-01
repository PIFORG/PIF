import { DOCUMENT } from '@angular/common';
import { inject } from '@angular/core';
import type { CanActivateFn } from '@angular/router';

/**
 * Style sheets of one area of the app, built apart from the start-up bundle (angular.json: `inject: false`, emitted as
 * `page-<name>.css`) and loaded the first time a page of that area opens. Every visitor no longer downloads the
 * styles of pages they never open, which keeps the start-up bundle inside its budget. Each sheet only styles classes
 * of its own prefix (st-, ac-, bs-, mp-, mk-, lr-/ch-), so the order it loads in changes nothing.
 */
export type PageStyleSheet =
  'stories' | 'actuarial' | 'stress' | 'module-preview' | 'marketing' | 'learning';

/** A sheet that never answers (offline, a test DOM that loads nothing) must not hold the page: it opens unstyled. */
export const PAGE_STYLES_TIMEOUT_MS = 4000;

const loading = new Map<PageStyleSheet, Promise<void>>();

export function loadPageStyles(doc: Document, name: PageStyleSheet): Promise<void> {
  const known = loading.get(name);
  if (known) return known;
  const done = new Promise<void>((resolve) => {
    const link = doc.createElement('link');
    link.rel = 'stylesheet';
    link.href = `page-${name}.css`;
    link.dataset['pageStyles'] = name;
    const timer = setTimeout(resolve, PAGE_STYLES_TIMEOUT_MS);
    link.onload = () => {
      clearTimeout(timer);
      resolve();
    };
    link.onerror = () => {
      clearTimeout(timer);
      loading.delete(name); // the next visit tries again
      link.remove();
      resolve();
    };
    doc.head.appendChild(link);
  });
  loading.set(name, done);
  return done;
}

/** Route guard: the page opens once its area's style sheet is loaded, so it never flashes unstyled. */
export function pageStyles(name: PageStyleSheet): CanActivateFn {
  return () => loadPageStyles(inject(DOCUMENT), name).then(() => true);
}
