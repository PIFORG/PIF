import {
  ChangeDetectionStrategy,
  Component,
  HostListener,
  ViewEncapsulation,
  computed,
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
}

/**
 * "News TV" cockpit for the markets rail: a single live tile that plays by default (muted), a wall of
 * channel cards to switch, and a cinematic full-screen modal on click. Council-approved design — never more
 * than ONE live iframe at a time (the wall is static branded cards, not players), so it stays smooth and can
 * never show six dead streams during a demo.
 */
@Component({
  selector: 'mtr-news-tv',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  template: `
    <section class="ntv" aria-labelledby="ntv-title">
      <div class="ntv-head">
        <h2 id="ntv-title" class="tr-sectionTitle">TV · Direct</h2>
        <span class="ntv-live"><span class="ntv-dot" aria-hidden="true"></span>LIVE</span>
      </div>

      <!-- Default tile: one muted live iframe. Click = open the cinematic modal. -->
      <button type="button" class="ntv-tile" (click)="open()" [style.--accent]="active().accent"
        [attr.aria-label]="'Agrandir la TV en direct — ' + active().label">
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
        </span>
        <span class="ntv-cap">
          <span class="ntv-chan">{{ active().label }}</span>
          <span class="ntv-expand" aria-hidden="true">⛶ Agrandir</span>
        </span>
      </button>

      <!-- Channel wall: static branded cards (no players), one click swaps the single stream. -->
      <div class="ntv-wall" role="tablist" aria-label="Chaînes d'information">
        @for (c of channels; track c.id) {
          <button
            type="button"
            class="ntv-card"
            role="tab"
            [class.ntv-cardOn]="c.id === active().id"
            [attr.aria-selected]="c.id === active().id"
            [style.--accent]="c.accent"
            (click)="pick(c, $event)"
          >
            <span class="ntv-cardTv" aria-hidden="true"><span class="ntv-cardDot"></span></span>
            <span class="ntv-cardText">
              <span class="ntv-cardLabel">{{ c.label }}</span>
              <span class="ntv-cardTag">{{ c.tag }}</span>
            </span>
          </button>
        }
      </div>
    </section>

    @if (expanded()) {
      <div class="ntv-modal" role="dialog" aria-modal="true" [attr.aria-label]="'TV en direct — ' + active().label"
        (click)="onBackdrop($event)">
        <div class="ntv-stage" [style.--accent]="active().accent">
          <div class="ntv-stageTop">
            <span class="ntv-stageTitle"><span class="ntv-dot" aria-hidden="true"></span>{{ active().label }} · en direct</span>
            <button type="button" class="ntv-close" (click)="close()" aria-label="Fermer la TV">✕</button>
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
                class="ntv-card ntv-cardLg"
                [class.ntv-cardOn]="c.id === active().id"
                [style.--accent]="c.accent"
                (click)="pick(c, $event)"
              >
                <span class="ntv-cardTv" aria-hidden="true"><span class="ntv-cardDot"></span></span>
                <span class="ntv-cardText">
                  <span class="ntv-cardLabel">{{ c.label }}</span>
                  <span class="ntv-cardTag">{{ c.tag }}</span>
                </span>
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
      .ntv { display: flex; flex-direction: column; gap: 0.6rem; }
      .ntv-head { display: flex; align-items: center; justify-content: space-between; }
      .ntv-live { display: inline-flex; align-items: center; gap: 0.35rem; font-size: 0.66rem; font-weight: 700;
        letter-spacing: 0.08em; color: #ff5d6c; }
      .ntv-dot { width: 7px; height: 7px; border-radius: 50%; background: #ff3d4f;
        box-shadow: 0 0 0 0 rgba(255, 61, 79, 0.6); animation: ntv-pulse 1.8s ease-out infinite; }
      @keyframes ntv-pulse { 0% { box-shadow: 0 0 0 0 rgba(255, 61, 79, 0.55); }
        70% { box-shadow: 0 0 0 7px rgba(255, 61, 79, 0); } 100% { box-shadow: 0 0 0 0 rgba(255, 61, 79, 0); } }

      .ntv-tile { all: unset; cursor: pointer; display: block; border-radius: var(--radius-lg, 14px);
        overflow: hidden; position: relative; isolation: isolate;
        background: linear-gradient(160deg, color-mix(in srgb, var(--accent) 26%, #0a0f1c), #070b14);
        border: 1px solid color-mix(in srgb, var(--accent) 36%, transparent);
        box-shadow: 0 10px 30px -14px color-mix(in srgb, var(--accent) 60%, transparent);
        transition: transform 0.25s cubic-bezier(0.2, 0.8, 0.2, 1), box-shadow 0.25s; }
      .ntv-tile:hover, .ntv-tile:focus-visible { transform: translateY(-2px);
        box-shadow: 0 16px 42px -14px color-mix(in srgb, var(--accent) 75%, transparent); }
      .ntv-screen { position: relative; display: block; aspect-ratio: 16 / 9; background: #000; }
      .ntv-frame { position: absolute; inset: 0; width: 100%; height: 100%; border: 0; display: block; }
      /* The tile preview is ambient: clicks go to the tile button, not the muted iframe. */
      .ntv-tile .ntv-frame { pointer-events: none; }
      .ntv-scan { position: absolute; inset: 0; pointer-events: none; mix-blend-mode: overlay; opacity: 0.5;
        background: repeating-linear-gradient(0deg, rgba(255,255,255,0.05) 0 1px, transparent 1px 3px); }
      .ntv-glow { position: absolute; inset: 0; pointer-events: none;
        background: radial-gradient(120% 80% at 50% -10%, color-mix(in srgb, var(--accent) 45%, transparent), transparent 60%); }
      .ntv-cap { display: flex; align-items: center; justify-content: space-between; gap: 0.5rem;
        padding: 0.45rem 0.6rem; font-size: 0.72rem; }
      .ntv-chan { font-weight: 650; color: #eef3ff; }
      .ntv-expand { font-size: 0.66rem; font-weight: 650; color: color-mix(in srgb, var(--accent) 60%, #cdd8ef);
        opacity: 0.9; }

      .ntv-wall { display: grid; grid-template-columns: 1fr 1fr; gap: 0.4rem; }
      .ntv-card { all: unset; cursor: pointer; display: flex; align-items: center; gap: 0.5rem;
        padding: 0.42rem 0.5rem; border-radius: var(--radius-md, 10px);
        background: color-mix(in srgb, var(--accent) 10%, var(--color-surface, #0e1422));
        border: 1px solid color-mix(in srgb, var(--accent) 22%, transparent); transition: all 0.18s; }
      .ntv-card:hover, .ntv-card:focus-visible { border-color: color-mix(in srgb, var(--accent) 55%, transparent);
        background: color-mix(in srgb, var(--accent) 18%, var(--color-surface, #0e1422)); }
      .ntv-cardOn { border-color: var(--accent);
        box-shadow: inset 0 0 0 1px color-mix(in srgb, var(--accent) 70%, transparent),
          0 6px 18px -10px color-mix(in srgb, var(--accent) 80%, transparent); }
      .ntv-cardTv { position: relative; flex: 0 0 auto; width: 26px; height: 18px; border-radius: 4px;
        background: linear-gradient(150deg, color-mix(in srgb, var(--accent) 60%, #0a0f1c), #05070d);
        border: 1px solid color-mix(in srgb, var(--accent) 50%, transparent); display: grid; place-items: center; }
      .ntv-cardDot { width: 5px; height: 5px; border-radius: 50%; background: var(--accent);
        box-shadow: 0 0 8px var(--accent); }
      .ntv-cardText { display: flex; flex-direction: column; min-width: 0; }
      .ntv-cardLabel { font-size: 0.72rem; font-weight: 650; color: #eef3ff; white-space: nowrap;
        overflow: hidden; text-overflow: ellipsis; }
      .ntv-cardTag { font-size: 0.6rem; color: #8fa0bd; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

      .ntv-modal { position: fixed; inset: 0; z-index: 1000; display: grid; place-items: center;
        padding: clamp(0.75rem, 3vw, 2rem);
        background: radial-gradient(130% 120% at 50% 0%, rgba(10,16,30,0.72), rgba(3,5,10,0.92));
        backdrop-filter: blur(10px) saturate(1.1); animation: ntv-fade 0.22s ease-out; }
      @keyframes ntv-fade { from { opacity: 0; } to { opacity: 1; } }
      .ntv-stage { width: min(1120px, 100%); border-radius: 18px; overflow: hidden;
        background: linear-gradient(160deg, color-mix(in srgb, var(--accent) 14%, #0a0f1c), #06090f);
        border: 1px solid color-mix(in srgb, var(--accent) 40%, transparent);
        box-shadow: 0 40px 120px -40px color-mix(in srgb, var(--accent) 80%, #000), 0 0 0 1px rgba(255,255,255,0.03);
        animation: ntv-zoom 0.32s cubic-bezier(0.16, 1, 0.3, 1); transform-origin: center; }
      @keyframes ntv-zoom { from { opacity: 0; transform: scale(0.9) translateY(14px); }
        to { opacity: 1; transform: scale(1) translateY(0); } }
      .ntv-stageTop { display: flex; align-items: center; justify-content: space-between;
        padding: 0.7rem 0.9rem; }
      .ntv-stageTitle { display: inline-flex; align-items: center; gap: 0.5rem; font-weight: 700;
        letter-spacing: 0.01em; color: #f3f7ff; }
      .ntv-close { all: unset; cursor: pointer; width: 34px; height: 34px; border-radius: 50%;
        display: grid; place-items: center; color: #cfe; background: rgba(255,255,255,0.06);
        border: 1px solid rgba(255,255,255,0.12); transition: all 0.18s; font-size: 0.9rem; }
      .ntv-close:hover { background: rgba(255,255,255,0.14); transform: rotate(90deg); }
      .ntv-stageScreen { position: relative; aspect-ratio: 16 / 9; background: #000;
        border-top: 1px solid color-mix(in srgb, var(--accent) 30%, transparent);
        border-bottom: 1px solid color-mix(in srgb, var(--accent) 30%, transparent); }
      .ntv-stageWall { display: flex; gap: 0.5rem; padding: 0.7rem 0.9rem 0.2rem; overflow-x: auto; }
      .ntv-cardLg { flex: 0 0 auto; min-width: 150px; }
      .ntv-note { margin: 0; padding: 0.4rem 0.95rem 0.85rem; font-size: 0.68rem; color: #8293b0; line-height: 1.5; }

      @media (max-width: 560px) { .ntv-stageWall { padding-bottom: 0.5rem; } }
      @media (prefers-reduced-motion: reduce) {
        .ntv-dot { animation: none; } .ntv-modal, .ntv-stage { animation: none; }
        .ntv-tile { transition: none; } .ntv-close:hover { transform: none; }
      }
    `,
  ],
})
export class NewsTvComponent {
  private readonly sanitizer = inject(DomSanitizer);

  // Only channels VERIFIED to carry a reliable 24/7 YouTube live are shipped, so a demo never shows a dead
  // stream (council verdict: "less but controlled"). Add more once the graceful-offline fallback lands.
  // `channelId` is the YouTube *channel* id used by the live_stream embed. Editable without touching logic.
  protected readonly channels: readonly TvChannel[] = [
    { id: 'bloomberg', label: 'Bloomberg TV', tag: 'Marchés mondiaux', channelId: 'UCIALMKvObZNtJ6AmdCLP7Lg', accent: '#4b6bff' },
    { id: 'cnbc', label: 'CNBC', tag: 'Business · 24/7', channelId: 'UCvJJ_dzjViJCoLf5uKUTwoA', accent: '#2fb67d' },
  ];

  protected readonly active = signal<TvChannel>(this.channels[0]);
  protected readonly expanded = signal(false);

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
