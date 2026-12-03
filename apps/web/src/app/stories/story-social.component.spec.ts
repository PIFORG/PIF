import { TestBed, type ComponentFixture } from '@angular/core/testing';
import { StoriesApi } from '../core/api/stories-api';
import { ApiError } from '../core/api/types';
import { StorySocialComponent } from './story-social.component';

describe('StorySocial (Reels rail and comment sheet)', () => {
  let api: {
    social: ReturnType<typeof vi.fn>;
    toggleLike: ReturnType<typeof vi.fn>;
    comments: ReturnType<typeof vi.fn>;
    postComment: ReturnType<typeof vi.fn>;
  };

  const comment = { id: 'c1', body: 'Le chemin B, sans hésiter.', vote: 'B' as const, createdAt: new Date().toISOString(), authorFirstName: 'Yasmine' };

  async function settle(fixture: ComponentFixture<unknown>) {
    for (let i = 0; i < 3; i += 1) {
      await new Promise((resolve) => setTimeout(resolve, 0));
      await fixture.whenStable();
      fixture.detectChanges();
    }
  }

  async function render() {
    TestBed.configureTestingModule({ imports: [StorySocialComponent], providers: [{ provide: StoriesApi, useValue: api }] });
    const fixture = TestBed.createComponent(StorySocialComponent);
    fixture.componentRef.setInput('slug', 'ines-harissa-challenge');
    fixture.componentRef.setInput('character', 'INES');
    fixture.detectChanges();
    await settle(fixture);
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }

  const button = (root: HTMLElement, name: string) => root.querySelector<HTMLButtonElement>(`button[aria-label="${name}"]`);
  const byText = (root: HTMLElement, text: string) =>
    Array.from(root.querySelectorAll<HTMLButtonElement>('button')).find((b) => {
      const label = b.textContent?.replace(/\s+/g, ' ').trim() ?? '';
      return label === text || label.endsWith(text);
    }) ?? null;

  async function openSheet(fixture: ComponentFixture<unknown>, root: HTMLElement) {
    button(root, 'Ouvrir les commentaires')!.click();
    fixture.detectChanges();
    await settle(fixture);
  }

  async function send(fixture: ComponentFixture<unknown>, root: HTMLElement, text: string) {
    const input = root.querySelector<HTMLTextAreaElement>('#st-comment-input')!;
    input.value = text;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    await settle(fixture);
  }

  beforeEach(() => {
    api = {
      social: vi.fn().mockResolvedValue({ likeCount: 128, likedByMe: false, comments: [comment], voteCounts: { A: 7, B: 12 }, myVote: null }),
      toggleLike: vi.fn().mockResolvedValue({ liked: true, likeCount: 129 }),
      comments: vi.fn().mockResolvedValue({ comments: [comment] }),
      postComment: vi.fn(),
    };
  });

  it('likes with a pressed state and a heart pop', async () => {
    const { fixture, root } = await render();
    expect(root.querySelector('.st-rail')?.getAttribute('aria-label')).toBe('Réactions · Inès');
    const like = button(root, 'J’aime')!;
    expect(like.getAttribute('aria-pressed')).toBe('false');
    like.click();
    fixture.detectChanges();
    expect(like.getAttribute('aria-pressed')).toBe('true');
    expect(like.getAttribute('data-pop')).toBe('true');
    await settle(fixture);
    expect(api.toggleLike).toHaveBeenCalledWith('ines-harissa-challenge');
    expect(root.querySelector('.st-railCount')?.textContent).toBe('129');
    expect(like.getAttribute('aria-label')).toBe('Retirer le j’aime');
  });

  it('opens the comment sheet with the A/B vote and the tally', async () => {
    const { fixture, root } = await render();
    const toggle = button(root, 'Ouvrir les commentaires')!;
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    // The vote only exists inside the sheet.
    expect(byText(root, 'Vote A')).toBeNull();

    await openSheet(fixture, root);
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
    const sheet = root.querySelector<HTMLElement>('.st-sheet[role="dialog"]')!;
    expect(sheet.querySelector('h2')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Commentaires 1');
    expect(sheet.querySelector('.st-voteAsk')?.textContent).toBe('Quel chemin auriez-vous pris ?');
    expect(sheet.querySelector<HTMLElement>('.st-tallyA')?.style.width).toBe('37%');
    expect(sheet.querySelector<HTMLElement>('.st-tallyB')?.style.width).toBe('63%');
    expect(sheet.querySelector('.st-tallyMeta')?.textContent).toBe('19 votes');

    const voteB = byText(root, 'Vote B')!;
    voteB.click();
    fixture.detectChanges();
    expect(voteB.getAttribute('aria-pressed')).toBe('true');
    expect(byText(root, 'Vote A')!.getAttribute('aria-pressed')).toBe('false');
    expect(sheet.querySelector('.st-composerVote')?.textContent).toBe('Votre vote B sera envoyé avec ce commentaire.');

    sheet.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(root.querySelector('.st-sheet')).toBeNull();
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    expect(document.activeElement).toBe(toggle);
  });

  it('shows the API message when a comment is rejected, and keeps the draft to reword it', async () => {
    api.postComment.mockRejectedValue(
      new ApiError(422, 'Ce commentaire a été rejeté car il contient un langage inapproprié.', 'COMMENT_REJECTED'),
    );
    const { fixture, root } = await render();
    await openSheet(fixture, root);
    await send(fixture, root, 'Quel connard');
    expect(api.postComment).toHaveBeenCalledWith('ines-harissa-challenge', { body: 'Quel connard' });
    expect(root.querySelector('.st-composerMsg[role="alert"]')?.textContent).toBe(
      'Ce commentaire a été rejeté car il contient un langage inapproprié.',
    );
    expect(root.querySelector<HTMLTextAreaElement>('#st-comment-input')?.value).toBe('Quel connard');
    expect(root.querySelectorAll('.st-comment').length).toBe(1);
  });

  it('says a flagged comment is in moderation, and counts its vote', async () => {
    api.postComment.mockResolvedValue({
      id: 'f1',
      status: 'FLAGGED',
      message: "Votre commentaire est en cours de modération et n'apparaîtra pas tant qu'il n'est pas validé.",
    });
    const { fixture, root } = await render();
    await openSheet(fixture, root);
    byText(root, 'Vote A')!.click();
    fixture.detectChanges();
    await send(fixture, root, 'Merde, j’aurais vendu');
    expect(api.postComment).toHaveBeenCalledWith('ines-harissa-challenge', { body: 'Merde, j’aurais vendu', vote: 'A' });
    const status = root.querySelector('.st-composerMsg[role="status"]')?.textContent?.replace(/\s+/g, ' ').trim();
    expect(status).toBe("En modération — Votre commentaire est en cours de modération et n'apparaîtra pas tant qu'il n'est pas validé.");
    expect(root.querySelector<HTMLTextAreaElement>('#st-comment-input')?.value).toBe('');
    // Hidden from the list, but its vote counts (the API counts flagged votes too).
    expect(root.querySelectorAll('.st-comment').length).toBe(1);
    expect(root.querySelector('.st-tallyMeta')?.textContent).toBe('20 votes');
    expect(root.querySelector<HTMLElement>('.st-tallyA')?.style.width).toBe('40%');
  });

  it('adds a visible comment at the top of the list', async () => {
    api.postComment.mockResolvedValue({
      id: 'n1',
      status: 'VISIBLE',
      body: 'Très clair, merci.',
      vote: null,
      createdAt: new Date().toISOString(),
      authorFirstName: 'Nour',
    });
    const { fixture, root } = await render();
    await openSheet(fixture, root);
    await send(fixture, root, 'Très clair, merci.');
    const authors = Array.from(root.querySelectorAll('.st-commentAuthor')).map((a) => a.textContent);
    expect(authors).toEqual(['Nour', 'Yasmine']);
    expect(root.querySelector('.st-composerMsg')).toBeNull();
  });
});
