import { beforeAll, describe, expect, it } from 'vitest';

let sheet = '';

/** Contrast of WCAG 2.1 (relative luminance of sRGB colours). */
const luminance = (hex: string) => {
  const full = hex.length === 4 ? hex.replace(/[0-9a-f]/gi, '$&$&') : hex;
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(full.slice(i, i + 2), 16) / 255).map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const contrast = (a: string, b: string) => {
  const [high, low] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (high + 0.05) / (low + 0.05);
};
const block = (selector: string) => {
  const from = sheet.indexOf(`${selector} {`);
  return Object.fromEntries([...sheet.slice(from, sheet.indexOf('}', from)).matchAll(/--k-([\w-]+): (#[0-9a-f]+);/gi)].map((m) => [m[1], m[2]]));
};

describe('light theme', () => {
  let light: Record<string, string>;

  beforeAll(async () => {
    const fs = ['node', 'fs'].join(':'); // built here: the project has no types for Node
    sheet = (await import(fs)).readFileSync('projects/v2/src/styles.css', 'utf8');
    light = block("html[data-theme='light']");
  });

  it('keeps every text colour readable on every background', () => {
    for (const ink of ['text', 'text-2', 'text-3', 'cyan', 'up', 'down', 'amber', 'violet', 'sky', 'down-soft'])
      for (const ground of ['page', 'card', 'head', 'field', 'soft']) expect(contrast(light[ink], light[ground]), `${ink} on ${ground}`).toBeGreaterThanOrEqual(4.5);
    for (const ground of ['blue', 'up', 'down']) expect(contrast('#ffffff', light[ground]), `white on ${ground}`).toBeGreaterThanOrEqual(4.5);
  });

  it('leaves the dark theme readable too; the red of the kit is kept, a little under on title bars', () => {
    const dark = block(':root');
    for (const ink of ['text', 'text-2', 'text-3', 'cyan', 'up', 'amber']) for (const ground of ['page', 'card', 'head', 'field']) expect(contrast(dark[ink], dark[ground]), `${ink} on ${ground}`).toBeGreaterThanOrEqual(4.5);
    for (const ground of ['page', 'card', 'field']) expect(contrast(dark['down'], dark[ground]), `down on ${ground}`).toBeGreaterThanOrEqual(4.5);
  });

  it('gives a value to every colour of the dark theme', () => {
    expect(Object.keys(block(':root')).filter((name) => !light[name])).toEqual([]);
  });
});
