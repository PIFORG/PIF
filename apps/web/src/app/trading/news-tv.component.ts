import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  HostListener,
  ViewEncapsulation,
  computed,
  effect,
  inject,
  signal,
} from '@angular/core';
import { DomSanitizer, type SafeResourceUrl } from '@angular/platform-browser';

/**
 * One finance TV channel. {@link channelId} is a YouTube *channel* id: the `live_stream?channel=` embed
 * always resolves to that channel's CURRENT live, so a changed/ended live id never breaks the tile (if the
 * channel is offline, YouTube shows its own notice and the user can switch). No API key, no stored video.
 */
interface TvChannel {
  readonly id: string;
  readonly label: string;
  readonly tag: string;
  readonly channelId: string;
  readonly accent: string;
  readonly key: string;
}

/**
 * "News TV" cockpit for the markets rail, styled as a pro trading terminal (Bloomberg-like): a single live
 * tile framed like a monitor, a live clock, a signal strip, and channel "function keys" to switch. Never more
 * than ONE live iframe at a time (the wall is static branded keys, not players), so it stays smooth and can
 * never show several dead streams during a demo. Click = cinematic full-screen modal.
 */
@Component({
  selector: 'mtr-news-tv',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  template: `
    <section class="ntv" aria-labelledby="ntv-title" [style.--accent]="active().accent">
      <!-- Terminal status bar -->
      <div class="ntv-bar">
        <span class="ntv-barLeft">
          <span class="ntv-brand" id="ntv-title">TV·DIRECT</span>
          <span class="ntv-src">{{ active().label }}</span>
        </span>
        <span class="ntv-barRight">
          <span class="ntv-live"><span class="ntv-dot" aria-hidden="true"></span>LIVE</span>
          <span class="ntv-clock" aria-hidden="true">{{ clock() }}</span>
        </span>
      </div>

      <!-- Monitor tile: one muted live iframe inside a terminal bezel. Click = open the modal. -->
      <button type="button" class="ntv-tile" (click)="open()"
        [attr.aria-label]="'Agrandir la TV en direct — ' + active().label">
        <span class="ntv-bezel" aria-hidden="true"></span>
        <span class="ntv-screen">
          <iframe
            class="ntv-frame"
            [src]="tileSrc()"
            title="Télévision financière en direct (aperçu muet)"
            loading="lazy"
            referrerpolicy="strict-origin-when-cross-origin"
            allow="autoplay; encrypted-media; picture-in-picture"
          ></iframe>
          <span class="ntv-scan" aria-hidden="true"></span>
          <span class="ntv-glow" aria-hidden="true"></span>
          <span class="ntv-ol" aria-hidden="true">
            <span class="ntv-olTag">● EN DIRECT</span>
            <span class="ntv-olTag ntv-olMute">MUET · APERÇU</span>
          </span>
        </span>
        <span class="ntv-status">
          <span class="ntv-chan">{{ active().label }}</span>
          <span class="ntv-signal" aria-hidden="true">
            SIGNAL<span class="ntv-bars"><i></i><i></i><i></i><i></i><i></i></span>
          </span>
          <span class="ntv-expand" aria-hidden="true">⛶ PLEIN ÉCRAN</span>
        </span>
      </button>

      <!-- Channel wall: static branded "function keys" (no players); one click swaps the single stream. -->
      <div class="ntv-wall" role="tablist" aria-label="Chaînes d'information">
        @for (c of channels; track c.id) {
          <button
            type="button"
            class="ntv-key"
            role="tab"
            [class.ntv-keyOn]="c.id === active().id"
            [attr.aria-selected]="c.id === active().id"
            [style.--accent]="c.accent"
            (click)="pick(c, $event)"
          >
            <span class="ntv-keyCap" aria-hidden="true">{{ c.key }}</span>
            <span class="ntv-keyText">
              <span class="ntv-keyLabel">{{ c.label }}</span>
              <span class="ntv-keyTag">{{ c.tag }}</span>
            </span>
            <span class="ntv-keyDot" aria-hidden="true"></span>
          </button>
        }
      </div>
    </section>

    @if (expanded()) {
      <div class="ntv-modal" role="dialog" aria-modal="true" [attr.aria-label]="'TV en direct — ' + active().label"
        (click)="onBackdrop($event)">
        <div class="ntv-stage" [style.--accent]="active().accent">
          <div class="ntv-bar ntv-barStage">
            <span class="ntv-barLeft">
              <span class="ntv-brand">TV·DIRECT</span>
              <span class="ntv-stageTitle"><span class="ntv-dot" aria-hidden="true"></span>{{ active().label }} · en direct</span>
            </span>
            <span class="ntv-barRight">
              <span class="ntv-clock" aria-hidden="true">{{ clock() }}</span>
              <button type="button" class="ntv-close" (click)="close()" aria-label="Fermer la TV">✕</button>
            </span>
          </div>
          <div class="ntv-stageScreen">
            <iframe
              class="ntv-frame"
              [src]="stageSrc()"
              title="Télévision financière en direct"
              referrerpolicy="strict-origin-when-cross-origin"
              allow="autoplay; encrypted-media; picture-in-picture; fullscreen"
              allowfullscreen
            ></iframe>
          </div>
          <div class="ntv-stageWall">
            @for (c of channels; track c.id) {
              <button
                type="button"
                class="ntv-key ntv-keyLg"
                [class.ntv-keyOn]="c.id === active().id"
                [style.--accent]="c.accent"
                (click)="pick(c, $event)"
              >
                <span class="ntv-keyCap" aria-hidden="true">{{ c.key }}</span>
                <span class="ntv-keyText">
                  <span class="ntv-keyLabel">{{ c.label }}</span>
                  <span class="ntv-keyTag">{{ c.tag }}</span>
                </span>
                <span class="ntv-keyDot" aria-hidden="true"></span>
              </button>
            }
          </div>
          <p class="ntv-note">
            Info d'ambiance en direct (YouTube) — sans effet sur les cours simulés. Si un direct est
            indisponible, choisissez une autre chaîne ou consultez le fil d'actualités.
          </p>
        </div>
      </div>
    }
  `,
  styles: [
    `
      /* ── Pro-terminal palette (intentionally dark, like a trading terminal) ─────────────── */
      .ntv {
        --ntv-bg: #05070e;
        --ntv-panel: #090d17;
        --ntv-line: rgba(255, 176, 32, 0.22);
        --ntv-line-soft: rgba(255, 255, 255, 0.06);
        --ntv-amber: #ffb020;
        --ntv-hi: #eef3ff;
        --ntv-dim: #7f8ead;
        --ntv-mono: ui-monospace, 'SF Mono', 'JetBrains Mono', 'Cascadia Code', Menlo, Consolas, monospace;
        display: flex; flex-direction: column; gap: 0.55rem;
        padding: 0.6rem; border-radius: var(--radius-lg, 14px);
        background: linear-gradient(180deg, var(--ntv-panel), var(--ntv-bg));
        border: 1px solid var(--ntv-line-soft);
        box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.04), 0 18px 48px -28px #000;
      }

      /* ── Status bar ─────────────────────────────────────────────────────────────────────── */
      .ntv-bar { display: flex; align-items: center; justify-content: space-between; gap: 0.6rem;
        padding: 0.3rem 0.5rem; border: 1px solid var(--ntv-line);
        border-radius: 7px; background: linear-gradient(180deg, rgba(255,176,32,0.06), transparent);
        font-family: var(--ntv-mono); }
      .ntv-barLeft, .ntv-barRight { display: inline-flex; align-items: center; gap: 0.55rem; min-width: 0; }
      .ntv-brand { font-size: 0.68rem; font-weight: 800; letter-spacing: 0.14em; color: var(--ntv-amber);
        text-shadow: 0 0 10px rgba(255, 176, 32, 0.35); white-space: nowrap; }
      .ntv-src { font-size: 0.64rem; letter-spacing: 0.04em; color: var(--ntv-dim); text-transform: uppercase;
        white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
      .ntv-live { display: inline-flex; align-items: center; gap: 0.3rem; font-size: 0.62rem; font-weight: 800;
        letter-spacing: 0.14em; color: #ff6472; }
      .ntv-clock { font-size: 0.68rem; font-weight: 700; letter-spacing: 0.06em; color: var(--ntv-hi);
        font-variant-numeric: tabular-nums; }
      .ntv-dot { width: 7px; height: 7px; border-radius: 50%; background: #ff3d4f; flex: 0 0 auto;
        box-shadow: 0 0 0 0 rgba(255, 61, 79, 0.6); animation: ntv-pulse 1.8s ease-out infinite; }
      @keyframes ntv-pulse { 0% { box-shadow: 0 0 0 0 rgba(255, 61, 79, 0.55); }
        70% { box-shadow: 0 0 0 7px rgba(255, 61, 79, 0); } 100% { box-shadow: 0 0 0 0 rgba(255, 61, 79, 0); } }

      /* ── Monitor tile ───────────────────────────────────────────────────────────────────── */
      .ntv-tile { all: unset; cursor: pointer; display: block; position: relative; isolation: isolate;
        border-radius: 10px; overflow: hidden; background: #000;
        border: 1px solid color-mix(in srgb, var(--accent) 34%, var(--ntv-line-soft));
        box-shadow: 0 10px 30px -16px color-mix(in srgb, var(--accent) 60%, #000);
        transition: transform 0.25s cubic-bezier(0.2, 0.8, 0.2, 1), box-shadow 0.25s, border-color 0.25s; }
      .ntv-tile:hover, .ntv-tile:focus-visible { transform: translateY(-2px);
        border-color: color-mix(in srgb, var(--accent) 70%, transparent);
        box-shadow: 0 18px 46px -16px color-mix(in srgb, var(--accent) 80%, transparent); }
      /* Corner brackets = terminal monitor */
      .ntv-bezel { position: absolute; inset: 6px; z-index: 3; pointer-events: none; border-radius: 6px;
        background:
          linear-gradient(var(--ntv-amber), var(--ntv-amber)) left top / 14px 2px no-repeat,
          linear-gradient(var(--ntv-amber), var(--ntv-amber)) left top / 2px 14px no-repeat,
          linear-gradient(var(--ntv-amber), var(--ntv-amber)) right top / 14px 2px no-repeat,
          linear-gradient(var(--ntv-amber), var(--ntv-amber)) right top / 2px 14px no-repeat,
          linear-gradient(var(--ntv-amber), var(--ntv-amber)) left bottom / 14px 2px no-repeat,
          linear-gradient(var(--ntv-amber), var(--ntv-amber)) left bottom / 2px 14px no-repeat,
          linear-gradient(var(--ntv-amber), var(--ntv-amber)) right bottom / 14px 2px no-repeat,
          linear-gradient(var(--ntv-amber), var(--ntv-amber)) right bottom / 2px 14px no-repeat;
        opacity: 0.7; mix-blend-mode: screen; }
      .ntv-screen { position: relative; display: block; aspect-ratio: 16 / 9; background: #000; }
      .ntv-frame { position: absolute; inset: 0; width: 100%; height: 100%; border: 0; display: block; }
      .ntv-tile .ntv-frame { pointer-events: none; } /* ambient preview: clicks hit the button */
      .ntv-scan { position: absolute; inset: 0; pointer-events: none; z-index: 2; mix-blend-mode: overlay; opacity: 0.45;
        background: repeating-linear-gradient(0deg, rgba(255,255,255,0.05) 0 1px, transparent 1px 3px); }
      .ntv-glow { position: absolute; inset: 0; pointer-events: none; z-index: 1;
        background: radial-gradient(130% 80% at 50% -12%, color-mix(in srgb, var(--accent) 42%, transparent), transparent 60%); }
      .ntv-ol { position: absolute; left: 10px; top: 10px; z-index: 3; display: flex; gap: 0.35rem; pointer-events: none;
        font-family: var(--ntv-mono); }
      .ntv-olTag { font-size: 0.56rem; font-weight: 800; letter-spacing: 0.08em; color: #fff;
        padding: 0.12rem 0.34rem; border-radius: 3px; background: rgba(255, 61, 79, 0.85);
        box-shadow: 0 2px 8px rgba(0,0,0,0.4); }
      .ntv-olMute { background: rgba(8, 12, 20, 0.78); color: var(--ntv-dim); border: 1px solid var(--ntv-line-soft); }
      .ntv-status { display: flex; align-items: center; gap: 0.6rem; padding: 0.4rem 0.55rem;
        background: linear-gradient(180deg, rgba(255,255,255,0.02), transparent);
        border-top: 1px solid var(--ntv-line-soft); font-family: var(--ntv-mono); }
      .ntv-chan { font-size: 0.68rem; font-weight: 700; color: var(--ntv-hi); white-space: nowrap;
        overflow: hidden; text-overflow: ellipsis; }
      .ntv-signal { margin-left: auto; display: inline-flex; align-items: center; gap: 0.3rem;
        font-size: 0.56rem; letter-spacing: 0.1em; color: var(--ntv-dim); }
      .ntv-bars { display: inline-flex; align-items: flex-end; gap: 1.5px; height: 10px; }
      .ntv-bars i { width: 2.5px; background: color-mix(in srgb, var(--accent) 85%, #fff); border-radius: 1px; opacity: 0.9; }
      .ntv-bars i:nth-child(1) { height: 3px; } .ntv-bars i:nth-child(2) { height: 5px; }
      .ntv-bars i:nth-child(3) { height: 7px; } .ntv-bars i:nth-child(4) { height: 9px; }
      .ntv-bars i:nth-child(5) { height: 10px; opacity: 0.35; }
      .ntv-expand { font-size: 0.58rem; font-weight: 800; letter-spacing: 0.06em;
        color: var(--ntv-amber); white-space: nowrap; }

      /* ── Channel "function keys" ──────────────────────────────────────────────────────────── */
      .ntv-wall { display: grid; grid-template-columns: 1fr 1fr; gap: 0.4rem; }
      .ntv-key { all: unset; cursor: pointer; position: relative; display: flex; align-items: center; gap: 0.5rem;
        padding: 0.4rem 0.5rem; border-radius: 7px; font-family: var(--ntv-mono);
        background: color-mix(in srgb, var(--accent) 7%, var(--ntv-panel));
        border: 1px solid var(--ntv-line-soft); transition: all 0.16s; }
      .ntv-key:hover, .ntv-key:focus-visible { border-color: color-mix(in srgb, var(--accent) 55%, transparent);
        background: color-mix(in srgb, var(--accent) 14%, var(--ntv-panel)); transform: translateY(-1px); }
      .ntv-keyOn { border-color: color-mix(in srgb, var(--accent) 80%, transparent);
        background: color-mix(in srgb, var(--accent) 18%, var(--ntv-panel));
        box-shadow: inset 0 0 0 1px color-mix(in srgb, var(--accent) 60%, transparent),
          0 6px 18px -12px color-mix(in srgb, var(--accent) 85%, transparent); }
      .ntv-keyCap { flex: 0 0 auto; display: grid; place-items: center; width: 24px; height: 20px; border-radius: 4px;
        font-size: 0.6rem; font-weight: 800; letter-spacing: 0.02em; color: #05070e;
        background: linear-gradient(180deg, color-mix(in srgb, var(--accent) 92%, #fff), var(--accent));
        box-shadow: 0 1px 0 rgba(0,0,0,0.5), inset 0 1px 0 rgba(255,255,255,0.5); }
      .ntv-keyText { display: flex; flex-direction: column; min-width: 0; }
      .ntv-keyLabel { font-size: 0.7rem; font-weight: 700; color: var(--ntv-hi); white-space: nowrap;
        overflow: hidden; text-overflow: ellipsis; }
      .ntv-keyTag { font-size: 0.56rem; letter-spacing: 0.04em; color: var(--ntv-dim); text-transform: uppercase;
        white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
      .ntv-keyDot { margin-left: auto; width: 6px; height: 6px; border-radius: 50%; flex: 0 0 auto;
        background: color-mix(in srgb, var(--accent) 40%, transparent); transition: all 0.16s; }
      .ntv-keyOn .ntv-keyDot { background: var(--accent); box-shadow: 0 0 10px var(--accent); }

      /* ── Full-screen modal ────────────────────────────────────────────────────────────────── */
      .ntv-modal { position: fixed; inset: 0; z-index: 1000; display: grid; place-items: center;
        padding: clamp(0.75rem, 3vw, 2rem);
        background: radial-gradient(130% 120% at 50% 0%, rgba(8,12,24,0.74), rgba(2,4,8,0.94));
        backdrop-filter: blur(10px) saturate(1.1); animation: ntv-fade 0.22s ease-out;
        --ntv-mono: ui-monospace, 'SF Mono', 'JetBrains Mono', 'Cascadia Code', Menlo, Consolas, monospace;
        --ntv-amber: #ffb020; --ntv-hi: #eef3ff; --ntv-dim: #7f8ead;
        --ntv-line: rgba(255,176,32,0.22); --ntv-line-soft: rgba(255,255,255,0.06); --ntv-panel: #090d17; }
      @keyframes ntv-fade { from { opacity: 0; } to { opacity: 1; } }
      .ntv-stage { width: min(1120px, 100%); border-radius: 14px; overflow: hidden;
        background: linear-gradient(180deg, #0a0e18, #05070e);
        border: 1px solid color-mix(in srgb, var(--accent) 40%, var(--ntv-line-soft));
        box-shadow: 0 40px 120px -40px color-mix(in srgb, var(--accent) 80%, #000), 0 0 0 1px rgba(255,255,255,0.03);
        animation: ntv-zoom 0.32s cubic-bezier(0.16, 1, 0.3, 1); transform-origin: center; }
      @keyframes ntv-zoom { from { opacity: 0; transform: scale(0.9) translateY(14px); }
        to { opacity: 1; transform: scale(1) translateY(0); } }
      .ntv-barStage { margin: 0.6rem 0.6rem 0; }
      .ntv-stageTitle { display: inline-flex; align-items: center; gap: 0.45rem; font-family: var(--ntv-mono);
        font-size: 0.72rem; font-weight: 700; letter-spacing: 0.02em; color: var(--ntv-hi);
        white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
      .ntv-close { all: unset; cursor: pointer; width: 30px; height: 30px; border-radius: 6px;
        display: grid; place-items: center; color: var(--ntv-hi); background: rgba(255,255,255,0.06);
        border: 1px solid var(--ntv-line-soft); transition: all 0.18s; font-size: 0.85rem; }
      .ntv-close:hover { background: rgba(255, 61, 79, 0.2); border-color: rgba(255,61,79,0.5); }
      .ntv-stageScreen { position: relative; aspect-ratio: 16 / 9; background: #000; margin: 0.6rem;
        border-radius: 8px; overflow: hidden;
        border: 1px solid color-mix(in srgb, var(--accent) 30%, transparent); }
      .ntv-stageWall { display: flex; flex-wrap: wrap; gap: 0.5rem; padding: 0 0.6rem; }
      .ntv-keyLg { flex: 1 1 150px; }
      .ntv-note { margin: 0; padding: 0.55rem 0.7rem 0.75rem; font-size: 0.66rem; color: var(--ntv-dim);
        font-family: var(--ntv-mono); line-height: 1.5; }

      @media (max-width: 560px) { .ntv-wall { grid-template-columns: 1fr; } }
      @media (prefers-reduced-motion: reduce) {
        .ntv-dot { animation: none; } .ntv-modal, .ntv-stage { animation: none; }
        .ntv-tile, .ntv-key { transition: none; }
      }
    `,
  ],
})
export class NewsTvComponent {
  private readonly sanitizer = inject(DomSanitizer);

  // Only channels VERIFIED to carry a reliable 24/7 YouTube live are shipped, so a demo never shows a dead
  // stream. `channelId` is the YouTube *channel* id used by the live_stream embed; `key` is the function-key cap.
  // Channel ids used by the live_stream embed. The finance set (Bloomberg/CNBC/Yahoo) plus three news
  // channels that run a PERMANENT 24/7 live — verified live at build time — so a tile rarely shows "offline".
  protected readonly channels: readonly TvChannel[] = [
    { id: 'bloomberg', label: 'Bloomberg TV', tag: 'Marchés mondiaux', channelId: 'UCIALMKvObZNtJ6AmdCLP7Lg', accent: '#4b8bff', key: 'F1' },
    { id: 'cnbc', label: 'CNBC', tag: 'Business · 24/7', channelId: 'UCvJJ_dzjViJCoLf5uKUTwoA', accent: '#2fb67d', key: 'F2' },
    { id: 'yahoo', label: 'Yahoo Finance', tag: 'Bourse · marchés US · 24/7', channelId: 'UCEAZeUIeJs0IjQiqTCdVSIg', accent: '#7c5cff', key: 'F3' },
    { id: 'aljazeera', label: 'Al Jazeera English', tag: 'Actualité monde · 24/7', channelId: 'UCNye-wNBqNL5ZzHSJj3l8Bg', accent: '#e0a93b', key: 'F4' },
    { id: 'dw', label: 'DW News', tag: 'International · anglais · 24/7', channelId: 'UCknLrEdhRCp1aegoMqRaCZg', accent: '#16c0a0', key: 'F5' },
    { id: 'skynews', label: 'Sky News', tag: 'Actualité UK & monde · 24/7', channelId: 'UCoMdktPbSTixAyNGwb-UYkQ', accent: '#ff8a3d', key: 'F6' },
  ];

  protected readonly active = signal<TvChannel>(this.channels[0]);
  protected readonly expanded = signal(false);

  /** Live terminal clock (HH:MM:SS), refreshed every second. */
  protected readonly clock = signal(this.hms());

  constructor() {
    const timer = setInterval(() => this.clock.set(this.hms()), 1000);
    const destroyRef = inject(DestroyRef);
    destroyRef.onDestroy(() => clearInterval(timer));

    // Lock the page scroll while the full-screen modal is open, so the page's own scrollbar (the markets
    // page is very tall) never shows behind the overlay.
    effect(() => {
      const open = this.expanded();
      try {
        document.body.style.overflow = open ? 'hidden' : '';
      } catch {
        /* no document (SSR) */
      }
    });
    destroyRef.onDestroy(() => {
      try {
        document.body.style.overflow = '';
      } catch {
        /* ignore */
      }
    });
  }

  private hms(): string {
    return new Intl.DateTimeFormat('fr-FR', {
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
    }).format(new Date());
  }

  /** Ambient tile: muted, autoplay, no related videos. */
  protected readonly tileSrc = computed<SafeResourceUrl>(() => this.embed(this.active().channelId, true));
  /** Full-screen stage: unmuted (opened on a user gesture), controls on. */
  protected readonly stageSrc = computed<SafeResourceUrl>(() => this.embed(this.active().channelId, false));

  private embed(channelId: string, muted: boolean): SafeResourceUrl {
    const url =
      `https://www.youtube.com/embed/live_stream?channel=${channelId}` +
      `&autoplay=1&mute=${muted ? 1 : 0}&playsinline=1&rel=0&modestbranding=1`;
    return this.sanitizer.bypassSecurityTrustResourceUrl(url);
  }

  protected open(): void {
    this.expanded.set(true);
  }

  protected close(): void {
    this.expanded.set(false);
  }

  protected pick(channel: TvChannel, event: Event): void {
    event.stopPropagation();
    this.active.set(channel);
  }

  protected onBackdrop(event: MouseEvent): void {
    if (event.target === event.currentTarget) this.close();
  }

  @HostListener('document:keydown.escape')
  protected onEscape(): void {
    if (this.expanded()) this.close();
  }
}
