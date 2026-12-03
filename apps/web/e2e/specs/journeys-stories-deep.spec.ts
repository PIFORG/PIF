import { test, expect } from '../fixtures/auth';

test.describe('FinStories Reels', () => {
  test('poster → Reel plein écran → j’aime → commentaires avec vote A/B et modération', async ({ asInvestor: page }) => {
    await page.goto('/stories');
    await expect(page).not.toHaveURL(/\/login/);
    await expect(page.getByRole('heading', { level: 1, name: 'Histoires financières' })).toBeVisible({ timeout: 15_000 });
    // The vote happens in the comments now; the old "choose mentally" copy is gone.
    await expect(page.getByText(/mentalement|pas de bouton/i)).toHaveCount(0);

    // Each episode is a vertical poster; it opens full screen.
    const poster = page.getByRole('button', { name: /^Épisode 1 sur 4 : .+ — / }).first();
    await expect(poster).toBeVisible();
    await poster.click();
    const viewer = page.getByRole('dialog', { name: /^Histoire \d+ sur \d+ : / });
    await expect(viewer).toBeVisible();
    await expect(viewer.locator('video')).toHaveAttribute('src', /stories\/ines-(premiere-semaine|harissa-challenge)\/ep1\.mp4$/);

    // Next reel: the next episode of the series.
    await page.keyboard.press('ArrowDown');
    await expect(viewer.locator('.st-reelEp')).toContainText('Épisode 2/4');

    // Like rail: pressed state, then back to how it was.
    const like = viewer.getByRole('button', { name: /^(J’aime|Retirer le j’aime)$/ });
    const before = await like.getAttribute('aria-pressed');
    await like.click();
    await expect(like).toHaveAttribute('aria-pressed', before === 'true' ? 'false' : 'true');
    await like.click();
    await expect(like).toHaveAttribute('aria-pressed', before ?? 'false');

    // No A/B buttons on the reel itself: the vote lives in the comment sheet.
    await expect(viewer.getByRole('button', { name: /^Vote [AB]$/ })).toHaveCount(0);
    const comments = viewer.getByRole('button', { name: 'Ouvrir les commentaires' });
    await expect(comments).toHaveAttribute('aria-expanded', 'false');
    await comments.click();
    await expect(comments).toHaveAttribute('aria-expanded', 'true');
    const sheet = page.getByRole('dialog', { name: /^Commentaires/ });
    await expect(sheet.getByRole('button', { name: 'Vote A' })).toBeVisible();
    await expect(sheet.getByRole('button', { name: 'Vote B' })).toBeVisible();
    await expect(sheet.getByRole('group', { name: 'Répartition des votes A et B' })).toBeVisible();

    // Moderation: an insult is refused by the API, nothing is stored and the draft stays.
    await sheet.getByLabel('Votre commentaire').fill('Quel connard ce Malek');
    await sheet.getByRole('button', { name: 'Envoyer le commentaire' }).click();
    await expect(sheet.getByRole('alert')).toContainText(/rejeté/i);
    await expect(sheet.getByLabel('Votre commentaire')).toHaveValue('Quel connard ce Malek');

    // Escape closes the sheet (focus back on its button), then the reel.
    await page.keyboard.press('Escape');
    await expect(comments).toHaveAttribute('aria-expanded', 'false');
    await expect(comments).toBeFocused();
    await page.keyboard.press('Escape');
    await expect(viewer).toBeHidden();
  });
});
