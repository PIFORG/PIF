import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { settle, waitFor } from '../actuarial/actuarial-testing';
import { ChallengesApi, type ChallengeDetail } from '../core/api/challenges-api';
import { AuthService } from '../core/auth/auth.service';
import { ChallengesPage } from './challenges.page';

/** A challenge shaped like the API response; the figures are illustrative test data, not engine output. */
const detail: ChallengeDetail = {
  id: 'challenge-demo-diversify',
  title: 'Diversifier sans s’exposer',
  description: 'Même capital pour tous.',
  startingCapital: 100_000,
  open: true,
  createdAt: '2026-12-01T00:00:00Z',
  currency: 'TND',
  participants: 2,
  minSessions: 5,
  me: { joined: true, accountId: 'a1', submitted: false },
  scoreRule: 'Classement au ratio de Sharpe.',
  ranking: [
    {
      displayName: 'Régulier',
      sharpe: 6.3,
      finalEquity: 102_000,
      submittedAt: '2026-12-20T10:00:00Z',
      metrics: {
        sessions: 6, returnPct: 2.02, volatilityPct: 1.98, sharpe: 6.3, sharpeStandardError: 6.9,
        maxDrawdownPct: 0, effectivePositions: 4.2, ranked: true, reason: null,
      },
    },
    {
      displayName: 'Tout sur un titre',
      sharpe: 1.3,
      finalEquity: 106_900,
      submittedAt: '2026-12-21T10:00:00Z',
      metrics: {
        sessions: 6, returnPct: 6.9, volatilityPct: 100.4, sharpe: 1.3, sharpeStandardError: 6.5,
        maxDrawdownPct: 6, effectivePositions: 1, ranked: true, reason: null,
      },
    },
  ],
};

describe('ChallengesPage', () => {
  it('ranks on the Sharpe ratio and shows return, risk and diversification beside it', async () => {
    const api = {
      list: vi.fn().mockResolvedValue({ challenges: [detail], note: '' }),
      detail: vi.fn().mockResolvedValue(detail),
    };
    TestBed.configureTestingModule({
      imports: [ChallengesPage],
      providers: [
        provideRouter([]),
        { provide: ChallengesApi, useValue: api },
        { provide: AuthService, useValue: { user: signal({ role: 'INVESTOR' }) } },
      ],
    });
    const fixture = TestBed.createComponent(ChallengesPage);
    const root = fixture.nativeElement as HTMLElement;
    await settle(fixture);
    await waitFor(fixture, () => expect(root.querySelectorAll('tbody tr').length).toBe(2));
    const heads = [...root.querySelectorAll('thead th')].map((th) => th.textContent?.trim());
    expect(heads).toEqual(['#', 'Participant', 'Sharpe', 'Rendement', 'Volatilité', 'Perte max.', 'Positions eff.', 'Fonds propres']);
    const first = root.querySelector('tbody tr')!.textContent ?? '';
    expect(first).toContain('Régulier');
    expect(first).toContain('6,30');
    expect(first).toContain('± 6,90');
    expect(first).toContain('2,02 %');
    expect(first).toContain('4,2');
    expect(root.textContent).toContain('après 5 séances terminées');
  });
});
