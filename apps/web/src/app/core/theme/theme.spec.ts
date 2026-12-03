import { resolveTheme } from './theme';

describe('resolveTheme', () => {
  it('utilise le mode sombre par défaut sans préférence stockée', () => {
    expect(resolveTheme(null, false)).toBe('dark');
    expect(resolveTheme(null, true)).toBe('dark');
  });

  it('respecte le choix explicite stocké', () => {
    expect(resolveTheme('dark', true)).toBe('dark');
    expect(resolveTheme('light', false)).toBe('light');
  });
});
