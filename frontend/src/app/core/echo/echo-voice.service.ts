import { Injectable, inject, signal } from '@angular/core';
import { StoryNarrationService } from '../../stories/story-narration.service';
import { ApiError } from '../api/types';
import { EchoApi, type NeuralVoice, type VoiceStatus } from './echo-api';

export type VoicePriority = 'alert' | 'answer';
export type ListenState =
  'idle' | 'listening' | 'transcribing' | 'unsupported' | 'denied' | 'error';
export type VoiceEngine = 'neural' | 'browser';

interface Queued {
  text: string;
  priority: VoicePriority;
}

interface RecognitionLike {
  lang: string;
  interimResults: boolean;
  continuous: boolean;
  maxAlternatives: number;
  onresult: ((ev: { results: ArrayLike<ArrayLike<{ transcript: string }>> }) => void) | null;
  onerror: ((ev: { error: string }) => void) | null;
  onend: (() => void) | null;
  start(): void;
  stop(): void;
  abort(): void;
}

/** Dictation: 16 kHz mono, stop after this much silence once speech was heard, or at the limit (Conception). */
export const DICTATION = {
  sampleRate: 16_000,
  silenceMs: 1_200,
  noSpeechMs: 6_000,
  maxMs: 20_000,
  /** RMS above which a frame counts as speech (normalised samples). */
  speechRms: 0.02,
} as const;

const STORAGE = {
  voice: 'finboursa.voice',
  rate: 'finboursa.rate',
  handsFree: 'finboursa.handsFree',
} as const;

/** Words and signs read aloud the way a person says them (shared by the neural and browser voices). */
const SPOKEN: [RegExp, string][] = [
  [/[*_#`>]+/g, ' '],
  [/[•▪►→←↑↓✓✕■]/g, ' '],
  [/\bVaR\b/g, 'valeur à risque'],
  [/\bP&L\b/g, 'résultat'],
  [/(\d)\s*x\s*(\d)/g, '$1 fois $2'],
  [/\bJ\+(\d)/g, 'J plus $1'],
  [/±/g, 'plus ou moins '],
  [/≈/g, 'environ '],
  [/\s\/\s?|\b\/\b/g, ' par '],
  [/(\d)\s*(DT|TND)\b/g, '$1 dinars'],
  [/\b(DT|TND)\b/g, 'dinars'],
  [/\s*(€|\bEUR\b)/g, ' euros'],
  [/\s*(\$|\bUSD\b)/g, ' dollars'],
];

export function spokenText(text: string): string {
  let s = text;
  for (const [re, by] of SPOKEN) s = s.replace(re, by);
  return s.replace(/\s+/g, ' ').trim();
}

/** 16-bit PCM WAV of mono samples (−1..1). */
export function encodeWav(samples: Float32Array, sampleRate: number): Blob {
  const buffer = new ArrayBuffer(44 + samples.length * 2);
  const v = new DataView(buffer);
  const text = (at: number, s: string) =>
    [...s].forEach((c, i) => v.setUint8(at + i, c.charCodeAt(0)));
  text(0, 'RIFF');
  v.setUint32(4, 36 + samples.length * 2, true);
  text(8, 'WAVE');
  text(12, 'fmt ');
  v.setUint32(16, 16, true);
  v.setUint16(20, 1, true);
  v.setUint16(22, 1, true);
  v.setUint32(24, sampleRate, true);
  v.setUint32(28, sampleRate * 2, true);
  v.setUint16(32, 2, true);
  v.setUint16(34, 16, true);
  text(36, 'data');
  v.setUint32(40, samples.length * 2, true);
  samples.forEach((x, i) => v.setInt16(44 + i * 2, Math.max(-1, Math.min(1, x)) * 0x7fff, true));
  return new Blob([buffer], { type: 'audio/wav' });
}

/** Averages the input down to the target rate (the microphone runs at 44.1 or 48 kHz). */
export function downsample(input: Float32Array, from: number, to: number): Float32Array {
  if (from === to) return input;
  const ratio = from / to;
  const out = new Float32Array(Math.floor(input.length / ratio));
  for (let i = 0; i < out.length; i++) {
    const start = Math.floor(i * ratio);
    const end = Math.min(input.length, Math.floor((i + 1) * ratio));
    let sum = 0;
    for (let j = start; j < end; j++) sum += input[j];
    out[i] = sum / Math.max(1, end - start);
  }
  return out;
}

/** Characters spoken per second by the local voice: 15.8 to 17.6 measured; the lower bound keeps a margin. */
export const SPOKEN_CHARS_PER_SECOND = 15;
/** Audio always held before playing, in seconds. */
export const MIN_AHEAD = 0.5;

/**
 * Seconds of audio to hold before playing a streamed answer so that it never runs dry. Playback starts with B
 * seconds ahead; the sample at x is needed at x and computed at (x - B) * r (r = computation time per second of
 * speech), so the worst case is the last one: (D - B) * r <= D, hence B >= D * (1 - 1/r), plus 10 % of margin.
 */
export function audioAhead(estimatedSeconds: number, ratio: number): number {
  if (!(ratio > 1)) return MIN_AHEAD;
  return Math.max(MIN_AHEAD, estimatedSeconds * (1 - 1 / ratio) * 1.1);
}

/** 16-bit little-endian PCM to samples in [-1, 1]; an odd byte left over is carried to the next chunk. */
export function pcm16ToFloat(
  bytes: Uint8Array,
  carry: number | null,
): { samples: Float32Array; rest: number | null } {
  const all = carry === null ? bytes : new Uint8Array([carry, ...bytes]);
  const count = all.length >> 1;
  const view = new DataView(all.buffer, all.byteOffset, count * 2);
  const samples = new Float32Array(count);
  for (let i = 0; i < count; i++) samples[i] = view.getInt16(i * 2, true) / 32768;
  return { samples, rest: all.length % 2 ? all[all.length - 1] : null };
}

/**
 * Single owner of Finboursa's audio. Speech is opt-in (preferences), queued by priority (alerts first, at most 3
 * pending), cancelled on navigation, and never overlaps FinStories. The local neural voice (through the server) is used
 * when available; the browser's voice takes over otherwise, per sentence, without the player doing anything.
 * Dictation records only after an explicit click (or, in conversation mode, right after Finboursa has spoken), and
 * stops by itself on silence.
 */
@Injectable({ providedIn: 'root' })
export class EchoVoiceService {
  private readonly narration = inject(StoryNarrationService);
  private readonly api = inject(EchoApi);
  private readonly queue: Queued[] = [];
  private speakingNow = false;
  private audioContext: AudioContext | null = null;
  private readonly sources = new Set<AudioBufferSourceNode>();
  private reader: ReadableStreamDefaultReader<Uint8Array> | null = null;
  private audioDone: (() => void) | null = null;
  /** Bumped by every new answer and by stop(): an older answer still loading is dropped. */
  private generation = 0;
  private recognition: RecognitionLike | null = null;
  private stopRecording: (() => void) | null = null;
  private idleWaiters: (() => void)[] = [];

  readonly speaking = signal(false);
  readonly listen = signal<ListenState>('idle');
  readonly enabled = signal(false);
  /** Microphone level 0..1 while recording (for the meter). */
  readonly level = signal(0);
  readonly neural = signal<VoiceStatus | null>(null);
  readonly engine = signal<VoiceEngine>('browser');
  readonly voiceId = signal<string>(this.read(STORAGE.voice) ?? '');
  readonly rate = signal<number>(Number(this.read(STORAGE.rate) ?? 0) || 0);
  readonly handsFree = signal<boolean>(this.read(STORAGE.handsFree) === 'true');

  get browserSynthesis(): boolean {
    return (
      typeof window !== 'undefined' &&
      'speechSynthesis' in window &&
      typeof SpeechSynthesisUtterance !== 'undefined'
    );
  }

  get synthesisSupported(): boolean {
    return !!this.neural()?.available || this.browserSynthesis;
  }

  private get browserRecognition(): boolean {
    if (typeof window === 'undefined') return false;
    const w = window as unknown as Record<string, unknown>;
    return (
      typeof w['SpeechRecognition'] === 'function' ||
      typeof w['webkitSpeechRecognition'] === 'function'
    );
  }

  private get neuralDictation(): boolean {
    return (
      !!this.neural()?.dictation &&
      typeof navigator !== 'undefined' &&
      !!navigator.mediaDevices?.getUserMedia &&
      typeof AudioContext !== 'undefined'
    );
  }

  get recognitionSupported(): boolean {
    return this.neuralDictation || this.browserRecognition;
  }

  /** Voices offered in the settings: the neural ones when the server has them. */
  get voices(): NeuralVoice[] {
    const s = this.neural();
    return s?.available ? s.voices : [];
  }

  /**
   * Reads what the server offers. While the chosen voice is not running the browser's speaks instead, so the
   * question is asked again when the panel opens and at each answer: the chosen voice comes back without reloading the page.
   */
  async init(): Promise<void> {
    if (this.neural()?.available) return;
    try {
      const s = await this.api.voiceStatus();
      this.neural.set(s);
      const chosen = this.read(STORAGE.voice) ?? '';
      this.voiceId.set(s.voices.some((v) => v.id === chosen) ? chosen : (s.defaultVoice ?? ''));
      this.engine.set(s.available ? 'neural' : 'browser');
    } catch {
      this.neural.set(null);
      this.engine.set('browser');
    }
  }

  setVoice(id: string): void {
    this.voiceId.set(id);
    this.write(STORAGE.voice, id);
  }

  setRate(rate: number): void {
    const max = this.neural()?.maxRate ?? 20;
    const r = Math.max(-max, Math.min(max, Math.round(rate)));
    this.rate.set(r);
    this.write(STORAGE.rate, String(r));
  }

  setHandsFree(on: boolean): void {
    this.handsFree.set(on);
    this.write(STORAGE.handsFree, String(on));
  }

  private reducedMotion(): boolean {
    return (
      typeof window !== 'undefined' &&
      !!window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
    );
  }

  private storyHoldsAudio(): boolean {
    const s = this.narration.status();
    return s === 'loading' || s === 'speaking' || s === 'paused';
  }

  private frenchVoice(): SpeechSynthesisVoice | null {
    const voices = window.speechSynthesis
      .getVoices()
      .filter((v) => v.lang?.toLowerCase().startsWith('fr'));
    // the most natural first: online neural voices, then any French voice of France
    return (
      voices.find((v) => /natural|neural|online/i.test(v.name)) ??
      voices.find((v) => v.lang === 'fr-FR') ??
      voices[0] ??
      null
    );
  }

  /** Speaks only when the user enabled voice. Returns false when the text was not queued. */
  say(text: string | null | undefined, priority: VoicePriority = 'answer'): boolean {
    const clean = spokenText(text ?? '');
    if (!clean || !this.enabled() || !this.synthesisSupported || this.storyHoldsAudio())
      return false;
    if (priority === 'alert') {
      this.queue.unshift({ text: clean.slice(0, 400), priority });
    } else {
      // A new answer replaces older pending answers; alerts stay.
      for (let i = this.queue.length - 1; i >= 0; i--)
        if (this.queue[i].priority === 'answer') this.queue.splice(i, 1);
      this.queue.push({ text: clean.slice(0, 600), priority });
    }
    this.queue.splice(3);
    if (!this.speakingNow) this.next();
    return true;
  }

  /** Plays a short sample of the chosen voice (settings). */
  preview(): void {
    const was = this.enabled();
    this.enabled.set(true);
    this.say(
      'Bonjour, je suis Finboursa. Votre portefeuille vaut 10 080,258 DT, en hausse de 2,4 %.',
      'answer',
    );
    this.enabled.set(was);
  }

  /** Resolves once Finboursa has nothing left to say. */
  whenIdle(): Promise<void> {
    if (!this.speakingNow) return Promise.resolve();
    return new Promise((resolve) => this.idleWaiters.push(resolve));
  }

  private next(): void {
    const item = this.queue.shift();
    if (!item || this.storyHoldsAudio()) {
      this.speakingNow = false;
      this.speaking.set(false);
      const waiters = this.idleWaiters;
      this.idleWaiters = [];
      waiters.forEach((w) => w());
      return;
    }
    this.speakingNow = true;
    this.speaking.set(true);
    if (this.neural()?.available) void this.speakNeural(item.text);
    else {
      this.speakBrowser(item.text);
      void this.init(); // for the next answer
    }
  }

  /**
   * The local voice streams the answer as it computes it, a little slower than it speaks (1.19 times the speech,
   * measured on the team's card). Playback starts once enough audio is held for the rest never to run dry
   * (`audioAhead`): about 2 to 5 s after the question, then no silence.
   */
  private async speakNeural(text: string): Promise<void> {
    const gen = ++this.generation;
    const voice = this.voiceId() || (this.neural()?.defaultVoice ?? '');
    const stopped = () => gen !== this.generation || !this.speakingNow;
    try {
      const res = await this.api.speak(text, voice, this.rate());
      if (stopped()) {
        void res.body?.cancel();
        return;
      }
      if (!res.body) throw new Error('flux audio absent');
      const sampleRate = Number(res.headers.get('X-Sample-Rate')) || 24_000;
      const spokenChars = Number(res.headers.get('X-Spoken-Chars')) || text.length;
      const estimated = spokenChars / SPOKEN_CHARS_PER_SECOND;
      const reader = res.body.getReader();
      this.reader = reader;
      const ctx = this.audioContext ?? (this.audioContext = new AudioContext());
      if (ctx.state === 'suspended') await ctx.resume();
      this.engine.set('neural');

      const held: Float32Array[] = [];
      const tail = { source: null as AudioBufferSourceNode | null, at: 0 };
      let carry: number | null = null;
      let produced = 0;
      let first: { time: number; seconds: number } | null = null;
      let playing = false;
      const schedule = (samples: Float32Array) => {
        if (!samples.length) return;
        const buffer = ctx.createBuffer(1, samples.length, sampleRate);
        buffer.getChannelData(0).set(samples);
        const source = ctx.createBufferSource();
        source.buffer = buffer;
        source.connect(ctx.destination);
        const at = Math.max(tail.at, ctx.currentTime + 0.05);
        source.start(at);
        tail.at = at + buffer.duration;
        tail.source = source;
        this.sources.add(source);
        source.onended = () => this.sources.delete(source);
      };

      for (;;) {
        const { done, value } = await reader.read();
        if (stopped()) return;
        if (value?.length) {
          const { samples, rest } = pcm16ToFloat(value, carry);
          carry = rest;
          produced += samples.length / sampleRate;
          if (playing) schedule(samples);
          else held.push(samples);
          if (!first) first = { time: performance.now(), seconds: produced };
        }
        if (!playing && first) {
          // computation time per second of speech, after the first piece (whose delay is paid only once)
          const spoken = produced - first.seconds;
          const ratio = spoken > 0 ? (performance.now() - first.time) / 1000 / spoken : Infinity;
          if (done || produced >= audioAhead(estimated, ratio)) {
            playing = true;
            held.splice(0).forEach(schedule);
          }
        }
        if (done) break;
      }
      this.reader = null;
      const last = tail.source;
      if (last) {
        await new Promise<void>((resolve) => {
          this.audioDone = resolve;
          last.onended = () => {
            this.sources.delete(last);
            this.audioDone = null;
            resolve();
          };
        });
      }
      if (stopped()) return;
      this.next();
    } catch (err) {
      // the local voice service is down: the browser reads this answer and the next ones
      if (
        err instanceof ApiError &&
        ['VOICE_UNAVAILABLE', 'VOICE_PROVIDER_ERROR'].includes(err.code ?? '')
      ) {
        this.neural.update((s) => (s ? { ...s, available: false } : s));
      }
      if (stopped()) return;
      if (this.browserSynthesis) this.speakBrowser(text);
      else this.next();
    }
  }

  private speakBrowser(text: string): void {
    this.engine.set('browser');
    const synth = window.speechSynthesis;
    const u = new SpeechSynthesisUtterance(text);
    const voice = this.frenchVoice();
    if (voice) u.voice = voice;
    u.lang = voice?.lang ?? 'fr-FR';
    u.rate = (this.reducedMotion() ? 0.9 : 1) * (1 + this.rate() / 100);
    u.onend = () => this.next();
    u.onerror = () => this.next();
    try {
      synth.speak(u);
    } catch {
      this.next();
    }
  }

  private releaseAudio(): void {
    void this.reader?.cancel().catch(() => undefined); // hangs up: the voice service stops computing
    this.reader = null;
    for (const source of this.sources) {
      source.onended = null;
      try {
        source.stop();
      } catch {
        // not started yet
      }
    }
    this.sources.clear();
    const done = this.audioDone;
    this.audioDone = null;
    done?.();
  }

  pause(): void {
    if (!this.speakingNow) return;
    if (this.engine() === 'neural' && this.audioContext) void this.audioContext.suspend();
    else if (this.browserSynthesis) window.speechSynthesis.pause();
  }

  resume(): void {
    if (!this.speakingNow) return;
    if (this.engine() === 'neural' && this.audioContext) void this.audioContext.resume();
    else if (this.browserSynthesis) window.speechSynthesis.resume();
  }

  /** Stops Finboursa's own speech (not FinStories'): only cancels when Finboursa owns the engine. */
  stop(): void {
    this.queue.length = 0;
    this.generation++;
    const owned = this.speakingNow;
    this.speakingNow = false;
    this.releaseAudio();
    if (owned && this.browserSynthesis) {
      try {
        window.speechSynthesis.cancel();
      } catch {
        // ignore
      }
    }
    this.speaking.set(false);
    const waiters = this.idleWaiters;
    this.idleWaiters = [];
    waiters.forEach((w) => w());
  }

  /** One question, French, started by a click. Resolves with the transcript or null. */
  listenOnce(): Promise<string | null> {
    if (!this.recognitionSupported) {
      this.listen.set('unsupported');
      return Promise.resolve(null);
    }
    this.stop();
    return this.neuralDictation ? this.recordAndTranscribe() : this.browserListen();
  }

  stopListening(): void {
    this.stopRecording?.();
    this.recognition?.stop();
  }

  private async recordAndTranscribe(): Promise<string | null> {
    let stream: MediaStream;
    try {
      stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          channelCount: 1,
          echoCancellation: true,
          noiseSuppression: true,
          autoGainControl: true,
        },
      });
    } catch (err) {
      this.listen.set((err as DOMException)?.name === 'NotAllowedError' ? 'denied' : 'error');
      return null;
    }
    this.listen.set('listening');
    const ctx = new AudioContext();
    const source = ctx.createMediaStreamSource(stream);
    // ScriptProcessor is deprecated but universal and enough for a few seconds of speech
    const node = ctx.createScriptProcessor(4096, 1, 1);
    const chunks: Float32Array[] = [];
    const started = performance.now();
    let heard = false;
    let lastSpeech = started;
    const recorded = await new Promise<Float32Array>((resolve) => {
      const finish = () => {
        node.onaudioprocess = null;
        this.stopRecording = null;
        node.disconnect();
        source.disconnect();
        stream.getTracks().forEach((t) => t.stop());
        void ctx.close();
        this.level.set(0);
        const total = chunks.reduce((n, c) => n + c.length, 0);
        const all = new Float32Array(total);
        let at = 0;
        for (const c of chunks) {
          all.set(c, at);
          at += c.length;
        }
        resolve(heard ? all : new Float32Array(0));
      };
      this.stopRecording = finish;
      node.onaudioprocess = (e) => {
        const frame = new Float32Array(e.inputBuffer.getChannelData(0));
        chunks.push(frame);
        let sum = 0;
        for (const x of frame) sum += x * x;
        const rms = Math.sqrt(sum / frame.length);
        this.level.set(Math.min(1, rms * 8));
        const now = performance.now();
        if (rms > DICTATION.speechRms) {
          heard = true;
          lastSpeech = now;
        }
        const silent = heard && now - lastSpeech > DICTATION.silenceMs;
        const nothing = !heard && now - started > DICTATION.noSpeechMs;
        if (silent || nothing || now - started > DICTATION.maxMs) finish();
      };
      source.connect(node);
      node.connect(ctx.destination);
    });
    if (!recorded.length) {
      this.listen.set('idle');
      return null;
    }
    this.listen.set('transcribing');
    try {
      const text = await this.api.transcribe(
        encodeWav(downsample(recorded, ctx.sampleRate, DICTATION.sampleRate), DICTATION.sampleRate),
      );
      this.listen.set('idle');
      return text.trim() || null;
    } catch (err) {
      if (
        err instanceof ApiError &&
        ['VOICE_UNAVAILABLE', 'VOICE_PROVIDER_ERROR'].includes(err.code ?? '')
      ) {
        this.neural.update((s) => (s ? { ...s, dictation: false } : s));
      }
      this.listen.set('error');
      return null;
    }
  }

  private browserListen(): Promise<string | null> {
    const w = window as unknown as Record<string, new () => RecognitionLike>;
    const Ctor = w['SpeechRecognition'] ?? w['webkitSpeechRecognition'];
    const rec = new Ctor();
    rec.lang = 'fr-FR';
    rec.interimResults = false;
    rec.continuous = false;
    rec.maxAlternatives = 1;
    this.recognition = rec;
    this.listen.set('listening');
    return new Promise((resolve) => {
      let transcript: string | null = null;
      rec.onresult = (ev) => {
        transcript = ev.results[0]?.[0]?.transcript ?? null;
      };
      rec.onerror = (ev) => {
        this.listen.set(
          ev.error === 'not-allowed' || ev.error === 'service-not-allowed' ? 'denied' : 'error',
        );
      };
      rec.onend = () => {
        this.recognition = null;
        if (this.listen() === 'listening') this.listen.set('idle');
        resolve(transcript);
      };
      try {
        rec.start();
      } catch {
        this.listen.set('error');
        resolve(null);
      }
    });
  }

  private read(key: string): string | null {
    try {
      return typeof localStorage === 'undefined' ? null : localStorage.getItem(key);
    } catch {
      return null;
    }
  }

  private write(key: string, value: string): void {
    try {
      localStorage.setItem(key, value);
    } catch {
      // private mode: the choice lasts for the session only
    }
  }
}
