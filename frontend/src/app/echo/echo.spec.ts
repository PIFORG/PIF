import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { EchoAnswer, EchoEvidence } from '../core/echo/echo-api';
import { moduleOf } from '../core/echo/echo-context.service';
import { EchoApi } from '../core/echo/echo-api';
import { ApiError } from '../core/api/types';
import {
  EchoVoiceService,
  MIN_AHEAD,
  audioAhead,
  downsample,
  encodeWav,
  pcm16ToFloat,
  spokenText,
} from '../core/echo/echo-voice.service';
import { StoryNarrationService } from '../stories/story-narration.service';
import { EchoAnswerComponent } from './echo-answer.component';
import { evidenceValue } from './echo-format';

function ev(partial: Partial<EchoEvidence>): EchoEvidence {
  return { kind: 'CALCULATED', kindLabel: 'Calcul', label: 'x', value: null, unit: null, source: null, ...partial };
}

function answer(partial: Partial<EchoAnswer> = {}): EchoAnswer {
  return {
    intent: 'PORTFOLIO_PERFORMANCE',
    status: 'COMPLETE',
    answer: 'Réponse.',
    speech: null,
    context: {},
    evidence: [],
    dataAsOf: null,
    riskFlags: [],
    suggestedActions: [],
    visualization: null,
    scenario: null,
    clarification: null,
    limitations: [],
    sources: [],
    toolsUsed: [],
    engine: 'echo-deterministic-v1',
    routing: null,
    ...partial,
  };
}

describe('Finboursa context', () => {
  it('maps workspace paths to modules', () => {
    expect(moduleOf('/trading')).toBe('TRADING');
    expect(moduleOf('/learn/sessions/abc')).toBe('MISSION');
    expect(moduleOf('/learn')).toBe('MARKETQUEST');
    expect(moduleOf('/actuarial/pricing')).toBe('ACTUARIAL');
    expect(moduleOf('/unknown')).toBe('WORKSPACE');
  });
});

describe('Finboursa evidence formatting', () => {
  it('formats ratios, currencies, before/after pairs and missing values without inventing data', () => {
    expect(evidenceValue(ev({ value: 0.123, unit: 'ratio' }))).toBe('12,3 %');
    expect(evidenceValue(ev({ value: 1234.5, unit: 'TND' }))).toMatch(/^1\s?234,50 TND$/);
    expect(evidenceValue(ev({ value: { before: 0.1, after: 0.4 }, unit: 'ratio' }))).toBe('10 % → 40 %');
    expect(evidenceValue(ev({ value: null }))).toBe('Indisponible');
    expect(evidenceValue(ev({ value: Number.NaN }))).toBe('Indisponible');
  });
});

describe('EchoAnswerComponent', () => {
  it('shows kind badges, risk flags and a hypothetical scenario table', async () => {
    const fixture = TestBed.createComponent(EchoAnswerComponent);
    fixture.componentRef.setInput(
      'answer',
      answer({
        evidence: [ev({ kind: 'SIMULATION', kindLabel: 'Simulation', label: 'Impact simulé', value: -100, unit: 'TND' })],
        riskFlags: [{ code: 'CONCENTRATION_UP', severity: 'WARNING', message: 'Concentration en hausse.', basis: null }],
        scenario: {
          kind: 'SIMULATION',
          hypothetical: true,
          label: 'Avant / après',
          rows: [
            { label: 'Avant', largestWeight: 0.2 },
            { label: 'Après', largestWeight: 0.45 },
          ],
        },
      }),
    );
    fixture.detectChanges();
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelector('.ec-kind')?.textContent).toContain('Simulation');
    expect(root.querySelector('.ec-flags li')?.getAttribute('data-severity')).toBe('WARNING');
    expect(root.querySelector('.ec-tag')?.textContent).toContain('Hypothétique');
    expect(root.querySelectorAll('tbody tr').length).toBe(2);
  });

  it('never draws a chart from fewer than two points', () => {
    const fixture = TestBed.createComponent(EchoAnswerComponent);
    fixture.componentRef.setInput(
      'answer',
      answer({ visualization: { type: 'line', title: 't', unit: null, points: [{ x: 'a', y: 1 }] } }),
    );
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('svg')).toBeNull();
  });

  it('reveals the intent routing audit (classifier, latency, validation) under provenance', () => {
    const fixture = TestBed.createComponent(EchoAnswerComponent);
    fixture.componentRef.setInput(
      'answer',
      answer({
        routing: {
          classifier: 'ollama',
          provider: 'ollama',
          model: 'llama3.1:8b',
          llmRequested: true,
          latencyMs: 820,
          rawLlmIntent: 'WHATIF_SELL',
          validation: 'OK',
          fallbackReason: null,
          deterministicIntent: 'INSTRUMENT_ANALYSIS',
        },
      }),
    );
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    // Collapsed by default: reveal the provenance panel.
    root.querySelector<HTMLButtonElement>('.ec-link')!.click();
    fixture.detectChanges();
    const routing = root.querySelector('.ec-routing');
    expect(routing?.textContent).toContain('Modèle local');
    expect(routing?.textContent).toContain('llama3.1:8b');
    expect(routing?.textContent).toContain('820 ms');
    expect(routing?.textContent).toContain('WHATIF_SELL');
    expect(routing?.textContent).toContain('OK');
  });
});

describe('EchoVoiceService', () => {
  let speak: ReturnType<typeof vi.fn>;
  let cancel: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    speak = vi.fn();
    cancel = vi.fn();
    vi.stubGlobal('speechSynthesis', { speak, cancel, pause: vi.fn(), resume: vi.fn(), getVoices: () => [] });
    vi.stubGlobal(
      'SpeechSynthesisUtterance',
      class {
        lang = '';
        rate = 1;
        voice: unknown = null;
        onend: (() => void) | null = null;
        onerror: (() => void) | null = null;
        constructor(public text: string) {}
      },
    );
  });

  afterEach(() => vi.unstubAllGlobals());

  it('stays silent until the user enables voice', () => {
    const voice = TestBed.inject(EchoVoiceService);
    expect(voice.say('Bonjour')).toBe(false);
    voice.enabled.set(true);
    expect(voice.say('Bonjour')).toBe(true);
    expect(speak).toHaveBeenCalledTimes(1);
  });

  it('never talks over a FinStories narration', () => {
    const narration = TestBed.inject(StoryNarrationService);
    vi.spyOn(narration, 'status').mockReturnValue('speaking');
    const voice = TestBed.inject(EchoVoiceService);
    voice.enabled.set(true);
    expect(voice.say('Attention', 'alert')).toBe(false);
    expect(speak).not.toHaveBeenCalled();
  });

  it('stop() only cancels speech that Finboursa owns', () => {
    const voice = TestBed.inject(EchoVoiceService);
    voice.stop();
    expect(cancel).not.toHaveBeenCalled();
    voice.enabled.set(true);
    voice.say('Un');
    voice.stop();
    expect(cancel).toHaveBeenCalledTimes(1);
  });
});

describe('Finboursa spoken text and audio', () => {
  it('holds just enough streamed audio for the rest never to run dry', () => {
    // 20 s answer computed 1.25 times slower than spoken: B >= 20 * (1 - 1/1.25) = 4 s, plus 10 %
    expect(audioAhead(20, 1.25)).toBeCloseTo(4.4, 5);
    expect(audioAhead(20, 0.9)).toBe(MIN_AHEAD); // computed faster than spoken: start at once
    expect(audioAhead(1, 1.2)).toBe(MIN_AHEAD);
    expect(audioAhead(20, Infinity)).toBeCloseTo(22, 5); // nothing measured yet: hold
  });

  it('decodes 16-bit PCM chunks, carrying an odd byte to the next one', () => {
    const first = pcm16ToFloat(new Uint8Array([0x00, 0x40, 0x00]), null); // 16384, then half a sample
    expect(Array.from(first.samples)).toEqual([0.5]);
    expect(first.rest).toBe(0x00);
    const next = pcm16ToFloat(new Uint8Array([0xc0]), first.rest); // 0xc000 = -16384
    expect(Array.from(next.samples)).toEqual([-0.5]);
    expect(next.rest).toBeNull();
  });

  it('reads amounts, signs and abbreviations as a person says them', () => {
    expect(spokenText('**VaR** : 217,25 DT')).toBe('valeur à risque : 217,25 dinars');
    expect(spokenText('10 x 70,000 DT, règlement à J+2')).toBe('10 fois 70,000 dinars, règlement à J plus 2');
    expect(spokenText('Prix ≈ 921 DT/titre ± 0,475')).toBe('Prix environ 921 dinars par titre plus ou moins 0,475');
  });

  it('encodes 16 kHz mono 16-bit PCM WAV and downsamples the microphone', () => {
    const wav = encodeWav(new Float32Array([0, 1, -1]), 16_000);
    expect(wav.size).toBe(44 + 6);
    expect(wav.type).toBe('audio/wav');
    const down = downsample(new Float32Array([1, 1, 1, 0, 0, 0]), 48_000, 16_000);
    expect(Array.from(down)).toEqual([1, 0]);
  });
});

describe('Finboursa neural voice', () => {
  let speak: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    speak = vi.fn();
    vi.stubGlobal('speechSynthesis', { speak, cancel: vi.fn(), pause: vi.fn(), resume: vi.fn(), getVoices: () => [] });
    vi.stubGlobal(
      'SpeechSynthesisUtterance',
      class {
        lang = '';
        rate = 1;
        voice: unknown = null;
        onend: (() => void) | null = null;
        onerror: (() => void) | null = null;
        constructor(public text: string) {}
      },
    );
  });

  afterEach(() => vi.unstubAllGlobals());

  const status = {
    available: true,
    dictation: true,
    provider: 'Service vocal local',
    model: 'xtts-v2',
    dictationModel: 'whisper-small',
    device: 'cuda',
    voices: [{ id: 'fr-FR-DeniseNeural', label: 'Denise', gender: 'F' as const }],
    defaultVoice: 'fr-FR-DeniseNeural',
    maxRate: 20,
    maxAudioSeconds: 60,
  };

  it('asks the server voice first, with the chosen voice and rate', async () => {
    const api = TestBed.inject(EchoApi);
    vi.spyOn(api, 'voiceStatus').mockResolvedValue(status);
    const speakApi = vi.spyOn(api, 'speak').mockReturnValue(new Promise(() => undefined));
    const voice = TestBed.inject(EchoVoiceService);
    await voice.init();
    voice.setRate(10);
    voice.enabled.set(true);
    voice.say('La VaR monte');
    await vi.waitFor(() =>
      expect(speakApi).toHaveBeenCalledWith('La valeur à risque monte', 'fr-FR-DeniseNeural', 10),
    );
    expect(speak).not.toHaveBeenCalled();
  });

  it('streams the whole answer in one request', async () => {
    const api = TestBed.inject(EchoApi);
    vi.spyOn(api, 'voiceStatus').mockResolvedValue(status);
    const speakApi = vi.spyOn(api, 'speak').mockReturnValue(new Promise(() => undefined));
    const voice = TestBed.inject(EchoVoiceService);
    await voice.init();
    voice.setRate(0);
    voice.enabled.set(true);
    voice.say('Votre portefeuille monte. Attention à la concentration !');
    await vi.waitFor(() => expect(speakApi).toHaveBeenCalledTimes(1));
    expect(speakApi).toHaveBeenCalledWith(
      'Votre portefeuille monte. Attention à la concentration !',
      'fr-FR-DeniseNeural',
      0,
    );
  });

  it('takes the chosen voice back once its service runs, without reloading the page', async () => {
    localStorage.setItem('finboursa.voice', 'b');
    const api = TestBed.inject(EchoApi);
    const down = { ...status, available: false, voices: [], defaultVoice: null };
    const up = { ...status, voices: [{ id: 'a', label: 'A', gender: 'F' }, { id: 'b', label: 'B', gender: 'F' }], defaultVoice: 'a' };
    vi.spyOn(api, 'voiceStatus').mockResolvedValueOnce(down as never).mockResolvedValue(up as never);
    const speakApi = vi.spyOn(api, 'speak').mockReturnValue(new Promise(() => undefined));
    const voice = TestBed.inject(EchoVoiceService);
    await voice.init();
    expect(voice.engine()).toBe('browser');
    await voice.init();
    expect(voice.voiceId()).toBe('b');
    voice.enabled.set(true);
    voice.say('Bonjour');
    await vi.waitFor(() => expect(speakApi).toHaveBeenCalledWith('Bonjour', 'b', expect.anything()));
  });

  it('falls back to the browser voice when the server voice is unavailable', async () => {
    const api = TestBed.inject(EchoApi);
    vi.spyOn(api, 'voiceStatus').mockResolvedValue(status);
    vi.spyOn(api, 'speak').mockRejectedValue(new ApiError(503, 'non configurée', 'VOICE_UNAVAILABLE'));
    const voice = TestBed.inject(EchoVoiceService);
    await voice.init();
    voice.enabled.set(true);
    voice.say('Bonjour');
    await vi.waitFor(() => expect(speak).toHaveBeenCalledTimes(1));
    expect(voice.neural()?.available).toBe(false);
    expect(voice.engine()).toBe('browser');
  });
});
