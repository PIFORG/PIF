import { type ElementRef, type Signal, afterRenderEffect } from '@angular/core';

/**
 * Brings the ticket into view when the price clicked is far from it (small screen, positions table). `key` names what
 * is being prepared: it stays the same when only the price is refreshed, so the page does not move by itself.
 */
export function keepInView(target: Signal<ElementRef<HTMLElement> | undefined>, key: Signal<string | null>): void {
  afterRenderEffect(() => {
    const element = target()?.nativeElement;
    if (key()) element?.scrollIntoView?.({ block: 'nearest' });
  });
}
