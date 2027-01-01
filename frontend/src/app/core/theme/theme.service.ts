import { DOCUMENT, Injectable, inject, signal } from '@angular/core';
import { isTheme, resolveTheme, THEME_STORAGE_KEY, type Theme } from './theme';

/** Dark or light, chosen by the player and kept on this device; dark until they choose. */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly root = inject(DOCUMENT).documentElement;
  private readonly current = signal<Theme>(this.initial());
  readonly theme = this.current.asReadonly();

  toggle(): void {
    this.set(this.current() === 'dark' ? 'light' : 'dark');
  }

  set(next: Theme): void {
    this.root.dataset['theme'] = next;
    try {
      window.localStorage.setItem(THEME_STORAGE_KEY, next);
    } catch {
      // Storage refused by the browser: the choice lasts until the page is closed.
    }
    this.current.set(next);
  }

  /** index.html has already set the theme, before the first paint. */
  private initial(): Theme {
    const applied = this.root.dataset['theme'];
    if (isTheme(applied)) return applied;
    let stored: string | null = null;
    try {
      stored = window.localStorage.getItem(THEME_STORAGE_KEY);
    } catch {
      // Same as no choice.
    }
    return resolveTheme(stored, false);
  }
}
