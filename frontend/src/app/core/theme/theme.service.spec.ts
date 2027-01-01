import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { THEME_STORAGE_KEY } from './theme';
import { ThemeService } from './theme.service';

describe('theme choice', () => {
  const clear = () => {
    localStorage.removeItem(THEME_STORAGE_KEY);
    delete document.documentElement.dataset['theme'];
  };
  beforeEach(clear);
  afterEach(clear);

  it('is dark until the player chooses, then keeps the choice on this device', () => {
    const theme = TestBed.inject(ThemeService);
    expect(theme.theme()).toBe('dark');
    theme.toggle();
    expect(theme.theme()).toBe('light');
    expect(document.documentElement.dataset['theme']).toBe('light');
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('light');
  });

  it('starts from the choice already kept, and ignores an unknown value', () => {
    localStorage.setItem(THEME_STORAGE_KEY, 'light');
    expect(TestBed.inject(ThemeService).theme()).toBe('light');
    TestBed.resetTestingModule();
    localStorage.setItem(THEME_STORAGE_KEY, 'rose');
    expect(TestBed.inject(ThemeService).theme()).toBe('dark');
  });
});
