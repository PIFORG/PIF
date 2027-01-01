import type { Type } from '@angular/core';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { ChallengesApi, type ChallengeDetail } from '@pif/core/api/challenges-api';
import { RoomsApi } from '@pif/core/api/rooms-api';
import { MarketApi } from '@pif/core/api/trading-api';
import { ApiError } from '@pif/core/api/types';
import { AuthService } from '@pif/core/auth/auth.service';
import { ChallengesPage } from './challenges.page';
import { RoomPage } from './room.page';
import { RoomsPage } from './rooms.page';

/* Shapes of the API responses; the figures are test data, not engine output. */
const text = (el: Element | null | undefined) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

const summary = (over: Record<string, unknown> = {}) => ({
  id: 'r1', code: 'ABC123', title: 'Salle test', roomKind: 'ARENA', status: 'ACTIVE', visibility: 'PUBLIC', mode: 'COMPETITION',
  maxParticipants: 8, participantCount: 2, createdAt: '2026-12-20T10:00:00Z', member: true, host: false, teamEnabled: false, ...over,
});

const room = (over: Record<string, unknown> = {}) => ({
  ...summary(),
  simClockDate: '2023-03-14', sessionMinutes: 20, marketScope: 'BVMT', rules: {}, members: [], leaderboard: [], decisions: [],
  you: { memberId: 'm1', portfolioId: 'p1', learningPoints: 0, convertiblePoints: 0, creditDebt: 0, dtPerPmf: 5, claimableMissions: [] },
  isHost: false, canModerate: false, market: {}, eventSeq: 0, ...over,
});

const preview = (over: Record<string, unknown> = {}) => ({
  accepted: true, rejection: null, referencePrice: 100, estimate: { notional: 1000, fee: 5, total: 1005 }, executesNow: true, fillableNow: 10,
  availableCash: 100_000, held: 0, equity: 100_000, warnings: [], portfolioVersion: 3, quote: { asOf: '2023-03-14T10:00:00Z' }, ...over,
});

const order = (over: Record<string, unknown> = {}) => ({
  id: 'o1', symbol: 'BIAT', side: 'BUY', type: 'LIMIT', quantity: 10, filledQuantity: 0, remainingQuantity: 10, limitPrice: 95, stopPrice: null,
  status: 'OPEN', averagePrice: null, statusReason: null, submittedAt: '2023-03-14T10:00:00Z', ...over,
});

const challenge = (over: Partial<ChallengeDetail> = {}): ChallengeDetail => ({
  id: 'c1', title: 'Diversifier', description: 'Même capital pour tous.', startingCapital: 100_000, open: true, createdAt: '2026-12-01T00:00:00Z',
  currency: 'TND', participants: 1, minSessions: 5, scoreRule: 'Classement au ratio de Sharpe.', ranking: [],
  me: { joined: true, accountId: 'a1', submitted: false, progress: null }, ...over,
}) as ChallengeDetail;

const metrics = (sessions: number) => ({
  sessions, returnPct: 2, volatilityPct: 5, sharpe: 1.2, sharpeStandardError: 0.4, maxDrawdownPct: 1, effectivePositions: 3, ranked: sessions >= 5, reason: null,
});

describe('play (new look)', () => {
  let rooms: Record<string, ReturnType<typeof vi.fn>>;
  let challenges: Record<string, ReturnType<typeof vi.fn>>;

  beforeEach(() => {
    rooms = {
      list: vi.fn().mockResolvedValue({
        rooms: [summary(), summary({ id: 'r2', title: 'Salle voisine', member: false })],
        doors: ['ARCHIVE', 'ARENA', 'FORECAST', 'DIRECT'].map((id) => ({ id, title: id, subtitle: '', promise: '', durationHint: '', accent: '' })),
        crises: [{ id: 'UKRAINE_2022', title: 'Guerre en Ukraine', startDate: '2022-02-01', endDate: '2022-06-30' }],
        onboarding: {}, disclaimer: '',
      }),
      create: vi.fn().mockResolvedValue(room({ id: 'new' })),
      detail: vi.fn().mockResolvedValue(room()),
      state: vi.fn().mockResolvedValue({ status: 'ACTIVE', simClockDate: '2023-03-14', events: [], roomQuotes: { BIAT: 100, SFBT: 12 }, roomChangesPct: { BIAT: -1.5 } }),
      messages: vi.fn().mockResolvedValue({ messages: [] }),
      credit: vi.fn().mockResolvedValue({ availableCredit: 0, minLearningPoints: 50, eligible: false }),
      portfolio: vi.fn().mockResolvedValue({ netWorth: 100_000, availableCash: 100_000, positions: [], twrCalculable: true, timeWeightedReturnPct: 0 }),
      orders: vi.fn().mockResolvedValue({ orders: [] }),
      archiveReplay: vi.fn().mockResolvedValue({ symbol: 'BIAT', points: [], disclaimer: '' }),
      previewOrder: vi.fn().mockResolvedValue(preview()),
      submitOrder: vi.fn().mockResolvedValue({ order: order({ status: 'FILLED', filledQuantity: 10, averagePrice: 100 }) }),
      cancelOrder: vi.fn().mockResolvedValue({}),
      proposeDecision: vi.fn().mockResolvedValue({}),
      end: vi.fn().mockResolvedValue({}),
    };
    challenges = {
      list: vi.fn().mockResolvedValue({ challenges: [challenge()], note: 'Capital fictif.' }),
      detail: vi.fn().mockResolvedValue(challenge()),
      submit: vi.fn().mockResolvedValue(challenge({ me: { joined: true, accountId: 'a1', submitted: true } })),
    };
  });

  async function open<T>(page: Type<T>) {
    const paramMap = convertToParamMap({ id: 'r1' });
    const shares = ['BIAT', 'SFBT'].map((symbol) => ({ symbol, name: symbol, dataKind: 'REPLAY', quote: null, changePct: null }));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap } } },
        { provide: AuthService, useValue: { user: signal({ firstName: 'Ada', lastName: 'Test', role: 'INVESTOR' }) } },
        { provide: RoomsApi, useValue: rooms },
        { provide: ChallengesApi, useValue: challenges },
        { provide: MarketApi, useValue: { instruments: vi.fn().mockResolvedValue({ instruments: shares }) } },
      ],
    });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(page);
    const root = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let i = 0; i < 6; i++) {
        await new Promise((resolve) => setTimeout(resolve, 0));
        fixture.detectChanges();
        await fixture.whenStable();
      }
    };
    await settle();
    const button = (label: string) => [...root.querySelectorAll('button')].find((b) => text(b).startsWith(label));
    const click = async (label: string) => {
      button(label)!.click();
      await settle();
    };
    const type = async (selector: string, value: string, event = 'input') => {
      const field = root.querySelector(selector) as HTMLInputElement;
      field.value = value;
      field.dispatchEvent(new Event(event, { bubbles: true }));
      await settle();
    };
    const section = (id: string) => root.querySelector(`[aria-labelledby="${id}"]`);
    return { root, button, click, type, section, navigate };
  }

  it('separates the rooms the player is in from the ones to join', async () => {
    const { section } = await open(RoomsPage);
    expect(text(section('rm-mine'))).toContain('Salle test');
    expect(text(section('rm-mine'))).not.toContain('Salle voisine');
    expect(text(section('rm-others'))).toContain('Salle voisine');
  });

  it('opens an Archive alone as a private room, and in committee as one portfolio with two votes', async () => {
    const { click, navigate } = await open(RoomsPage);
    await click('ARCHIVE');
    await click('Ouvrir la salle');
    expect(rooms['create']).toHaveBeenLastCalledWith(
      expect.objectContaining({ roomKind: 'ARCHIVE', visibility: 'PRIVATE', mode: 'PRACTICE', teamEnabled: false, rules: { maxParticipants: 1 } }),
    );
    expect(navigate).toHaveBeenCalledWith(['/rooms', 'new']);
    await click('En comité');
    await click('Ouvrir la salle');
    expect(rooms['create']).toHaveBeenLastCalledWith(
      expect.objectContaining({ mode: 'LEARNING', teamEnabled: true, votesRequired: 2, visibility: 'PUBLIC', crisisEpisodeId: 'UKRAINE_2022' }),
    );
  });

  it('prices an order then sends it, and starts again with the same id when the price moved', async () => {
    rooms['submitOrder'].mockRejectedValueOnce(new ApiError(409, 'Le cours a changé.', 'QUOTE_CHANGED'));
    const { root, click } = await open(RoomPage);
    await click('Acheter');
    expect(rooms['previewOrder']).toHaveBeenCalledTimes(2);
    const sent = rooms['submitOrder'].mock.calls.map((c) => c[1]);
    expect(sent.length).toBe(2);
    expect(sent[0].clientOrderId).toBe(sent[1].clientOrderId);
    expect(sent[1]).toEqual(expect.objectContaining({ symbol: 'BIAT', side: 'BUY', quantity: 10, expectedVersion: 3, quoteAsOf: '2023-03-14T10:00:00Z' }));
    expect(text(root)).toContain('Ordre exécuté : 10 à 100');
  });

  it('does not send an order the server would refuse', async () => {
    rooms['previewOrder'].mockResolvedValue(preview({ accepted: false, rejection: { code: 'INSUFFICIENT_CASH', message: 'Argent insuffisant.' } }));
    const { root, click } = await open(RoomPage);
    await click('Acheter');
    expect(rooms['submitOrder']).not.toHaveBeenCalled();
    expect(text(root)).toContain('Argent insuffisant.');
  });

  it('lets a committee member propose, never send', async () => {
    rooms['detail'].mockResolvedValue(room({ teamEnabled: true }));
    const { button, click, type } = await open(RoomPage);
    expect(button('Acheter')).toBeUndefined();
    expect(button('Soumettre au vote')!.disabled).toBe(true);
    await type('#ro-why', 'La banque résiste.');
    await click('Soumettre au vote');
    expect(rooms['proposeDecision']).toHaveBeenCalledWith('r1', expect.objectContaining({ symbol: 'BIAT', type: 'MARKET', quantity: 10, rationale: 'La banque résiste.' }));
    expect(rooms['submitOrder']).not.toHaveBeenCalled();
  });

  it('cancels a waiting order', async () => {
    rooms['orders'].mockResolvedValue({ orders: [order()] });
    const { section } = await open(RoomPage);
    const cancel = section('ro-orders')!.querySelector('button')!;
    expect(text(cancel)).toBe('Annuler');
    cancel.click();
    expect(rooms['cancelOrder']).toHaveBeenCalledWith('r1', 'o1');
  });

  it('shows the host controls to the host only, and asks before ending', async () => {
    const player = await open(RoomPage);
    expect(player.button('Terminer')).toBeUndefined();
    TestBed.resetTestingModule();
    rooms['detail'].mockResolvedValue(room({ isHost: true, canModerate: true }));
    const host = await open(RoomPage);
    await host.click('Terminer');
    expect(rooms['end']).not.toHaveBeenCalled();
    await host.click('Oui, terminer');
    expect(rooms['end']).toHaveBeenCalledWith('r1');
  });

  it('says in an Archive that more is to come, never when, and asks the host before jumping', async () => {
    rooms['revealTrough'] = vi.fn().mockResolvedValue(room());
    rooms['archive'] = vi.fn().mockResolvedValue({ briefsRevealed: [{ date: '2023-03-10', title: 'Chute mesurée', body: 'Texte.' }] });
    rooms['detail'].mockResolvedValue(room({ roomKind: 'ARCHIVE', isHost: true, host: true, canModerate: true }));
    rooms['archiveReplay'].mockResolvedValue({ symbol: 'BIAT', points: [], disclaimer: '', moreEvents: true, drawdownFromPeakPct: -2, maxDrawdownPct: -7 });
    const { root, click } = await open(RoomPage);
    expect(text(root.querySelector('.wire'))).toContain('Chute mesurée');
    expect(text(root)).toContain('au pire jusqu\'ici');
    await click('Aller au creux');
    expect(text(root)).toContain('On ne revient pas en arrière.');
    expect(rooms['revealTrough']).not.toHaveBeenCalled();
  });

  it('shows the code of the room, its Sharpe ratio and the learning score of each player', async () => {
    rooms['detail'].mockResolvedValue(
      room({
        you: { memberId: 'm1', portfolioId: 'p1', learningPoints: 0, convertiblePoints: 0, creditDebt: 0, dtPerPmf: 5, claimableMissions: [], sharpe: 1.25, ipg: 61.5 },
        leaderboard: [{ memberId: 'm1', displayName: 'Ada', netWorth: 100_000, ipg: 61.5 }],
      }),
    );
    const { root } = await open(RoomPage);
    expect(text(root)).toContain('Code ABC123');
    expect(text(root)).toContain('1,25');
    expect(text(root)).toContain('61,5 / 100');
  });

  it('dates the crises that can be replayed', async () => {
    rooms['list'].mockResolvedValue({ rooms: [], doors: [{ id: 'ARCHIVE', title: 'ARCHIVE', subtitle: '', promise: '', durationHint: '', accent: '' }], disclaimer: '', crises: ['A', 'B'].map((id) => ({ id, title: `Crise ${id}`, startDate: '2022-02-01', endDate: '2022-06-30' })), onboarding: { steps: ['Choisissez une porte.'] } });
    const { root, click } = await open(RoomsPage);
    await click('ARCHIVE');
    expect(text(root.querySelector('.dates'))).toMatch(/Crise A.*2022/);
  });

  it('gives no ticket to a visitor or in a finished room', async () => {
    rooms['detail'].mockResolvedValue(room({ you: null }));
    const visitor = await open(RoomPage);
    expect(visitor.root.querySelector('.ticket')).toBeNull();
    expect(visitor.button('Rejoindre la salle')).toBeDefined();
    TestBed.resetTestingModule();
    rooms['detail'].mockResolvedValue(room({ status: 'ENDED' }));
    const late = await open(RoomPage);
    expect(late.root.querySelector('.ticket')).toBeNull();
    expect(text(late.root)).toContain('La partie est terminée.');
  });

  it('lets a challenge result go only after enough sessions', async () => {
    challenges['detail'].mockResolvedValue(challenge({ me: { joined: true, accountId: 'a1', submitted: false, progress: { equity: 101_000, contributions: 0, metrics: metrics(2) } } }));
    const early = await open(ChallengesPage);
    expect(text(early.root)).toContain('2 sur 5');
    expect(early.button('Envoyer mon résultat')!.disabled).toBe(true);
    TestBed.resetTestingModule();
    challenges['detail'].mockResolvedValue(challenge({ me: { joined: true, accountId: 'a1', submitted: false, progress: { equity: 101_000, contributions: 0, metrics: metrics(5) } } }));
    const ready = await open(ChallengesPage);
    await ready.click('Envoyer mon résultat');
    expect(challenges['submit']).toHaveBeenCalledWith('c1');
    expect(text(ready.root)).toContain('Résultat envoyé');
  });
});
