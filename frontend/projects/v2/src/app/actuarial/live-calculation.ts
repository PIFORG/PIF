import { DestroyRef, type Signal, effect, inject, signal } from '@angular/core';
import { describeActuarialError } from '@pif/actuarial/actuarial-parts.components';

/** One request once the settings rest for this long: short enough to feel live, long enough not to send every step. */
const REST_MS = 250;

/**
 * Asks the server again each time the request changes, and keeps only the last answer. A null request (a value to
 * correct) asks nothing and leaves the previous answer on screen. Call it in a constructor or a field initialiser.
 */
export function liveCalculation<Q, R>(request: Signal<Q | null>, ask: (request: Q, signal: AbortSignal) => Promise<R>, failure: string) {
  const result = signal<R | null>(null);
  const busy = signal(false);
  const error = signal<string | null>(null);
  let current: AbortController | null = null;

  effect((onCleanup) => {
    const body = request();
    if (body === null) return;
    const timer = window.setTimeout(() => {
      current?.abort();
      const mine = new AbortController();
      current = mine;
      busy.set(true);
      ask(body, mine.signal)
        .then((r) => {
          if (mine.signal.aborted) return;
          result.set(r);
          error.set(null);
        })
        .catch((e: unknown) => {
          if (!mine.signal.aborted) error.set(describeActuarialError(e, failure));
        })
        .finally(() => {
          if (!mine.signal.aborted) busy.set(false);
        });
    }, REST_MS);
    onCleanup(() => window.clearTimeout(timer));
  });
  inject(DestroyRef).onDestroy(() => current?.abort());

  return { result, busy: busy.asReadonly(), error };
}
