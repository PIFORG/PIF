import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import type { ExperienceLevel } from '@pif/core/api/types';
import { ThemeService } from '@pif/core/theme/theme.service';
import { ProfileController } from '@pif/settings/profile/profile.controller';
import { FormFieldComponent } from '@pif/shared/fields/form-field.component';
import { FormErrorComponent, FormSuccessComponent } from '@pif/shared/form-messages.component';
import { LevelCardComponent, SponsorCardComponent } from './profile-cards.components';
import { ago, onDay } from './when';

const LEVELS: { id: ExperienceLevel; label: string }[] = [
  { id: 'BEGINNER', label: 'Débutant' },
  { id: 'INTERMEDIATE', label: 'Intermédiaire' },
  { id: 'ADVANCED', label: 'Avancé' },
];

/** /settings/profile: identity, level, and display choices. Only the settings that change something are shown. */
@Component({
  selector: 'mtr-profile-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, FormFieldComponent, FormErrorComponent, FormSuccessComponent, LevelCardComponent, SponsorCardComponent],
  host: { class: 'k-forms' },
  templateUrl: './profile.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './settings.css'],
})
export class ProfilePage extends ProfileController {
  protected readonly theme = inject(ThemeService);
  protected readonly levels = LEVELS;
  protected readonly since = computed(() => onDay(this.user()?.createdAt));
  protected readonly lastSeen = computed(() => ago(this.user()?.lastLoginAt));
  protected readonly initials = computed(() => {
    const u = this.user();
    return u ? `${u.firstName.charAt(0)}${u.lastName.charAt(0)}`.toUpperCase() : '';
  });
  protected readonly changed = computed(() => {
    const u = this.user();
    const f = this.form();
    return !!u && (f.firstName !== u.firstName || f.lastName !== u.lastName || f.experienceLevel !== u.experienceLevel);
  });

  /** The display choices are saved on their own, as soon as they are made. */
  protected override preferencesOf(): null {
    return null;
  }
}
