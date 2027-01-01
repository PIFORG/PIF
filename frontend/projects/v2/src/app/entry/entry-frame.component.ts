import { ChangeDetectionStrategy, Component, ViewEncapsulation, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ThemeSwitchComponent } from '../shared/theme-switch.component';

/** Brand shown on the pages outside the shell; the name in full is the one that signs the e-mails. */
@Component({
  selector: 'mtr-entry-brand',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ThemeSwitchComponent],
  host: { style: 'display: contents' },
  styleUrl: './entry-brand.component.css',
  template: `
    <a class="entryBrand" routerLink="/">
      <img src="icon.svg" alt="" width="32" height="32" />
      <span>Market Trading Room</span>
    </a>
    <span class="entryTheme"><mtr-theme-switch /></span>
  `,
})
export class EntryBrandComponent {}

/** Frame of the pages seen before signing in: brand, then one card with one thing to do. */
@Component({
  selector: 'mtr-entry-frame',
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  imports: [EntryBrandComponent],
  host: { class: 'entry' },
  styleUrl: './entry.css',
  template: `
    <header class="entryTop"><mtr-entry-brand /></header>
    <main class="entryMain">
      <section class="k-card entryCard" aria-labelledby="entry-title">
        <header>
          <h1 id="entry-title">{{ heading() }}</h1>
          @if (lead(); as text) {
            <p>{{ text }}</p>
          }
        </header>
        <div class="entryBody"><ng-content /></div>
        <footer class="entryFoot"><ng-content select="[entryFoot]" /></footer>
      </section>
    </main>
  `,
})
export class EntryFrameComponent {
  readonly heading = input.required<string>();
  readonly lead = input<string>();
}
