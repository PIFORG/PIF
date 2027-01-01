import { Injectable, inject } from '@angular/core';
import { ApiClient } from './api-client';

export interface Referee {
  firstName: string;
  joinedAt: string;
  status: 'PENDING' | 'QUALIFIED';
  qualifiedAt: string | null;
  points: number;
}

export interface MyReferrals {
  code: string;
  points: number;
  rewardPoints: number;
  maxRewarded: number;
  referrals: Referee[];
}

@Injectable({ providedIn: 'root' })
export class ReferralApi {
  private readonly api = inject(ApiClient);

  mine(): Promise<MyReferrals> {
    return this.api.request<MyReferrals>('/referrals/me', { method: 'GET' });
  }
}
