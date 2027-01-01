import { loadPageStyles } from './page-styles';

describe('loadPageStyles', () => {
  afterEach(() => document.head.querySelectorAll('link[data-page-styles]').forEach((l) => l.remove()));

  it('adds the area sheet once and waits for it before the page opens', async () => {
    const first = loadPageStyles(document, 'stress');
    const again = loadPageStyles(document, 'stress');
    const links = document.head.querySelectorAll<HTMLLinkElement>('link[data-page-styles="stress"]');
    expect(links.length).toBe(1);
    expect(links[0].getAttribute('href')).toBe('page-stress.css');
    expect(again).toBe(first);
    links[0].dispatchEvent(new Event('load'));
    await expect(first).resolves.toBeUndefined();
  });

  it('never holds the page on a failed sheet, and tries again on the next visit', async () => {
    const failed = loadPageStyles(document, 'marketing');
    document.head.querySelector('link[data-page-styles="marketing"]')!.dispatchEvent(new Event('error'));
    await expect(failed).resolves.toBeUndefined();
    expect(document.head.querySelector('link[data-page-styles="marketing"]')).toBeNull();
    void loadPageStyles(document, 'marketing');
    expect(document.head.querySelectorAll('link[data-page-styles="marketing"]').length).toBe(1);
  });
});
