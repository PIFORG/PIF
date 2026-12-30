import { TestBed, type ComponentFixture } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { StressApi } from '../core/api/stress-api';
import { ApiError } from '../core/api/types';
import { NEUTRAL, catalog, modelCard, result } from './stress-testing.fixtures';
import { StressTestingPage } from './stress-testing.page';

async function settle(fixture: ComponentFixture<unknown>): Promise<void> {
  for (let i = 0; i < 4; i++) {
    await new Promise((r) => setTimeout(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }
}

describe('StressTestingPage', () => {
  let api: {
    catalog: ReturnType<typeof vi.fn>;
    run: ReturnType<typeof vi.fn>;
    model: ReturnType<typeof vi.fn>;
    preview: ReturnType<typeof vi.fn>;
  };

  async function render() {
    TestBed.configureTestingModule({
      imports: [StressTestingPage],
      providers: [provideRouter([]), { provide: StressApi, useValue: api }],
    });
    const fixture = TestBed.createComponent(StressTestingPage);
    await settle(fixture);
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }

  beforeEach(() => {
    api = {
      catalog: vi.fn().mockResolvedValue(catalog),
      run: vi.fn().mockResolvedValue(result()),
      model: vi.fn().mockResolvedValue(modelCard),
      preview: vi.fn().mockResolvedValue({
        ready: true,
        modelVersion: 'pif-stress-emulator-1.0.0',
        factors: NEUTRAL,
        banks: [
          { id: 'BIAT', cet1ChangePp: -9, lcrChangePp: 0, cet1Ratio: 0.062, lcr: 1.6, baselineCet1Ratio: 0.152, baselineLcr: 1.6 },
          { id: 'ATTIJARI', cet1ChangePp: -5, lcrChangePp: 0, cet1Ratio: 0.09, lcr: 1.9, baselineCet1Ratio: 0.14, baselineLcr: 1.9 },
          { id: 'WIFAK', cet1ChangePp: -7, lcrChangePp: 0, cet1Ratio: 0.085, lcr: 2.1, baselineCet1Ratio: 0.155, baselineLcr: 2.1 },
        ],
        outsideTrainingRange: [],
      }),
    };
  });

  it('runs the default preset on load and shows only server-computed results', async () => {
    const { root } = await render();
    expect(api.run).toHaveBeenCalledWith({ scenario: 'recession', intensity: 1 });
    expect(root.querySelector('h1')?.textContent).toBe('Simuler une crise bancaire');
    const verdicts = Array.from(root.querySelectorAll('.bs-verdict'));
    expect(verdicts).toHaveLength(3);
    expect(verdicts[0].getAttribute('data-tone')).toBe('positive');
    expect(verdicts[1].getAttribute('data-tone')).toBe('positive');
    expect(verdicts[2].getAttribute('data-tone')).toBe('negative');
    expect(verdicts[2].textContent).toContain('Wifak International Bank');
    expect(verdicts[2].textContent).toContain('4,90');
    expect(verdicts[2].textContent).toContain('135,2');
    expect(verdicts[0].textContent).toContain('7\u00a0% (BCT)');
    expect(root.textContent).toContain('Wifak est plus touchée que BIAT (phrase calculée par le serveur).');
    expect(root.textContent).toContain('Hypothèse renvoyée par le serveur.');
    expect(root.textContent).toContain('le résultat du moteur reste la référence');
  });

  it('shows the AI estimate next to the exact engine result, with an out-of-domain warning', async () => {
    const { root } = await render();
    const panel = Array.from(root.querySelectorAll('section')).find((s) => s.textContent?.includes("Estimation par l'IA"));
    if (!panel) throw new Error('AI panel missing');
    expect(panel.textContent).toContain('Moteur (exact)');
    expect(panel.textContent).toContain('−2,97 pp'); // engine value of the conventional bank
    expect(panel.textContent).toContain('écart +0,12 pp');
    expect(panel.querySelector('.bs-warning')?.textContent).toContain("Choc de taux d'intérêt");
    expect(panel.textContent).toContain('Même facteur principal que le calcul exact');
  });

  it('presents the model card: model comparison, breach detection, importance and limitations', async () => {
    const { root } = await render();
    expect(api.model).toHaveBeenCalled();
    const card = Array.from(root.querySelectorAll('section')).find((s) => s.textContent?.includes('Volet IA : fiche du modèle'));
    if (!card) throw new Error('model card missing');
    expect(card.textContent).toContain('0,9830');
    expect(card.textContent).toContain('0,6120');
    expect(card.textContent).toContain('98,1 %');
    expect(card.textContent).toContain('Hausse directe des défauts');
    expect(card.textContent).toContain('phrase du serveur');
    expect(card.textContent).toContain("pas l'histoire des banques");
  });

  it('previews with the AI while a slider moves, then computes the exact result when it is released', async () => {
    const { fixture, root } = await render();
    expect(root.querySelector('.bs-live')?.getAttribute('data-state')).toBe('exact');
    const slider = root.querySelector<HTMLInputElement>('#f-range-defaultMultiplier');
    if (!slider) throw new Error('slider missing');
    const runsBefore = api.run.mock.calls.length;
    slider.value = '2';
    slider.dispatchEvent(new Event('input'));
    await new Promise((r) => setTimeout(r, 150));
    await settle(fixture);
    expect(api.preview).toHaveBeenCalled();
    expect(api.preview.mock.calls.at(-1)?.[0].factors.defaultMultiplier).toBe(2);
    expect(api.run.mock.calls.length).toBe(runsBefore); // no exact run while sliding
    expect(root.querySelector('.bs-live')?.getAttribute('data-state')).toBe('preview');
    const first = root.querySelector('.bs-verdict');
    expect(first?.getAttribute('data-preview')).toBe('true');
    expect(first?.textContent).toContain('Aperçu IA');
    expect(first?.textContent).toContain('6,20');

    slider.dispatchEvent(new Event('change'));
    await new Promise((r) => setTimeout(r, 450));
    await settle(fixture);
    expect(api.run.mock.calls.length).toBe(runsBefore + 1);
    expect(api.run.mock.calls.at(-1)?.[0].factors.defaultMultiplier).toBe(2);
    expect(root.querySelector('.bs-live')?.getAttribute('data-state')).toBe('exact');
    expect(root.querySelector('.bs-verdict')?.getAttribute('data-preview')).toBe('false');
    // The confirmed preview stays visible with its error against the engine (6,20 % vs 12,23 %).
    const check = root.querySelector('.bs-previewCheck')?.textContent ?? '';
    expect(check).toContain('6,20');
    expect(check).toContain('−6,03');
  });

  it('shows who bears the shock, with investment-account holders only for the participative bank', async () => {
    const { root } = await render();
    const mirrors = Array.from(root.querySelectorAll('.bs-mirror'));
    expect(mirrors).toHaveLength(3);
    expect(mirrors[0].querySelector('[data-kind="PSIA"]')).toBeNull();
    expect(mirrors[1].querySelector('[data-kind="PSIA"]')).toBeNull();
    expect(mirrors[2].querySelector('.bs-block[data-kind="PSIA"]')).not.toBeNull();
    expect(mirrors[2].textContent).toContain('Titulaires des comptes participatifs');
    // Same height scale: Wifak's 300 M DT column is the tallest.
    const heights = mirrors.map((m) => parseFloat((m.querySelector('.bs-mirrorCol') as HTMLElement).style.height));
    expect(heights[0]).toBeCloseTo(200 / 3, 3);
    expect(heights[2]).toBe(100);
  });

  it('compares each conventional bank with Wifak, one pair at a time', async () => {
    const { fixture, root } = await render();
    const panel = () => Array.from(root.querySelectorAll('section')).find((s) => s.textContent?.includes('Banque conventionnelle ou participative'));
    expect(panel()?.textContent).toContain('plus touchée que BIAT');
    const pair = Array.from(panel()?.querySelectorAll<HTMLButtonElement>('button') ?? []).find((b) => b.textContent?.includes('Attijari face à Wifak'));
    if (!pair) throw new Error('comparison selector missing');
    pair.click();
    await settle(fixture);
    expect(panel()?.textContent).toContain('plus touchée que ATTIJARI');
    expect(panel()?.textContent).not.toContain('plus touchée que BIAT');
  });

  it('shows the Tier 1 attribution of the three banks and no leverage ratio', async () => {
    const { root } = await render();
    const table = root.querySelector('table.bs-attribution');
    const heads = Array.from(table?.querySelectorAll('thead th') ?? []).map((h) => h.textContent?.trim());
    expect(heads).toEqual(['Facteur', 'BIAT', 'Attijari', 'Wifak', '']);
    expect(table?.querySelectorAll('tbody tr')[1].querySelectorAll('.bs-bar')).toHaveLength(3);
    expect(root.textContent).not.toContain('levier');
    expect(root.textContent).not.toContain('CET1');
  });

  it('shows where each parameter comes from and the published figures it reproduces', async () => {
    const { root } = await render();
    const profile = Array.from(root.querySelectorAll('section')).find((s) => s.textContent?.includes('Profil · Banque Internationale Arabe de Tunisie'));
    if (!profile) throw new Error('profile missing');
    expect(profile.textContent).toContain('publiés au CMF');
    const validation = profile.querySelector('table.bs-validation');
    expect(validation?.textContent).toContain('385,3');
    expect(validation?.textContent).toContain('non publié');
    expect(profile.textContent).toContain('sous plafond de 120\u00a0%');
    const badges = Array.from(profile.querySelectorAll('.bs-provenance .badge'));
    expect(badges.map((b) => b.getAttribute('data-status'))).toEqual(['MEASURED', 'PANEL', 'DESIGN']);
    expect(badges[1].textContent).toContain('Mesuré (panel externe)');
    expect(profile.textContent).toContain('BCE, document de travail 1515.');
  });

  it('draws the SHAP-style waterfall from the baseline to the stressed ratio', async () => {
    const { root } = await render();
    const rows = Array.from(root.querySelectorAll('.bs-waterfall .bs-wfRow'));
    expect(rows[0].textContent).toContain('Central à 1 an');
    expect(rows.at(-1)?.textContent).toContain('Sous stress à 1 an');
    expect(rows.some((r) => r.textContent?.includes('Hausse directe des défauts'))).toBe(true);
    expect(rows.some((r) => r.textContent?.includes("Choc de taux d'intérêt"))).toBe(false); // zero contribution
  });

  it('keeps the stress results when the model card cannot be loaded', async () => {
    api.model.mockRejectedValue(new ApiError(503, 'Modèle indisponible.'));
    const { root } = await render();
    expect(root.querySelectorAll('.bs-verdict')).toHaveLength(3);
    expect(Array.from(root.querySelectorAll('[role="alert"]')).map((a) => a.textContent).join(' ')).toContain('Modèle indisponible.');
  });

  it('runs a preset by name and a customised scenario with its factors', async () => {
    const { fixture, root } = await render();
    const rate = Array.from(root.querySelectorAll<HTMLButtonElement>('.bs-presets .bs-preset')).find((b) => b.textContent?.includes('Choc de taux'));
    rate?.click();
    await settle(fixture);
    expect(api.run).toHaveBeenLastCalledWith({ scenario: 'rate-shock', intensity: 1 });

    const input = root.querySelector<HTMLInputElement>('#f-defaultMultiplier');
    if (!input) throw new Error('factor input missing');
    input.value = '2.5';
    input.dispatchEvent(new Event('change'));
    root.querySelector<HTMLFormElement>('form.bs-builder')?.dispatchEvent(new Event('submit'));
    await settle(fixture);
    const last = api.run.mock.calls.at(-1)?.[0];
    expect(last.scenario).toBeUndefined();
    expect(last.factors.defaultMultiplier).toBe(2.5);
    expect(last.factors.rateShockBps).toBe(300);
    expect(root.querySelector('.bs-scenarioName')?.textContent).toContain('Scénario personnalisé');
  });

  it('clamps a typed factor to its accepted range', async () => {
    const { fixture, root } = await render();
    const input = root.querySelector<HTMLInputElement>('#f-rateShockBps');
    if (!input) throw new Error('factor input missing');
    input.value = '5000';
    input.dispatchEvent(new Event('change'));
    root.querySelector<HTMLFormElement>('form.bs-builder')?.dispatchEvent(new Event('submit'));
    await settle(fixture);
    expect(api.run.mock.calls.at(-1)?.[0].factors.rateShockBps).toBe(800);
  });

  it('switches the detail panels between the three banks', async () => {
    const { fixture, root } = await render();
    expect(root.textContent).not.toContain('Mécanismes propres à la banque participative');
    const tabs = Array.from(root.querySelectorAll<HTMLButtonElement>('.bs-bankTabs button'));
    expect(tabs.map((t) => t.textContent?.trim())).toEqual(['BIAT', 'Attijari', 'Wifak']);
    tabs[2].click();
    await settle(fixture);
    expect(root.textContent).toContain('Mécanismes propres à la banque participative');
    expect(root.textContent).toContain('Explication calculée pour WIFAK.');
  });

  it('reports a failed run without inventing results', async () => {
    api.run.mockRejectedValue(new ApiError(503, 'Service indisponible.'));
    const { root } = await render();
    expect(root.querySelector('[role="alert"]')?.textContent).toContain('Service indisponible.');
    expect(root.querySelectorAll('.bs-verdict')).toHaveLength(0);
  });
});
