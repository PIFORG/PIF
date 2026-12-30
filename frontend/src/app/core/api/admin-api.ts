import { Injectable, inject } from '@angular/core';
import { ApiClient } from './api-client';
import type {
  AdminOverview,
  AdminUserDetail,
  PaginatedAuditEvents,
  PaginatedUsers,
  UserRole,
  UserStatus,
} from './types';

export interface AdminUsersQuery {
  q?: string;
  status?: UserStatus | '';
  role?: UserRole | '';
  emailVerified?: 'true' | 'false' | '';
  page?: number;
  pageSize?: number;
}

export interface AdminAuditQuery {
  eventType?: string;
  outcome?: 'SUCCESS' | 'FAILURE' | 'DENIED' | '';
  actorUserId?: string;
  subjectUserId?: string;
  from?: string;
  to?: string;
  page?: number;
  pageSize?: number;
}

/** Administration endpoints. The server checks the role on each (StaffRole). */
@Injectable({ providedIn: 'root' })
export class AdminApi {
  private readonly api = inject(ApiClient);

  fetchAdminOverview(): Promise<AdminOverview> {
    return this.api.request<AdminOverview>('/admin/overview', { method: 'GET' });
  }

  fetchAdminUsers(query: AdminUsersQuery = {}): Promise<PaginatedUsers> {
    const params = new URLSearchParams();
    if (query.q) params.set('q', query.q);
    if (query.status) params.set('status', query.status);
    if (query.role) params.set('role', query.role);
    if (query.emailVerified) params.set('emailVerified', query.emailVerified);
    if (query.page) params.set('page', String(query.page));
    if (query.pageSize) params.set('pageSize', String(query.pageSize));
    const qs = params.toString();
    return this.api.request<PaginatedUsers>(`/admin/users${qs ? `?${qs}` : ''}`, { method: 'GET' });
  }

  /** The full email of one account, for a stated reason; the server writes the consultation to the audit log. */
  revealEmail(id: string, reason: string): Promise<{ email: string; revealedAt: string; note: string }> {
    return this.api.request(`/admin/users/${encodeURIComponent(id)}/email/reveal`, { method: 'POST', body: { reason } });
  }

  fetchAuditEvents(query: AdminAuditQuery = {}): Promise<PaginatedAuditEvents> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query)) {
      if (value !== undefined && value !== '') params.set(key, String(value));
    }
    const qs = params.toString();
    return this.api.request<PaginatedAuditEvents>(`/admin/audit-events${qs ? `?${qs}` : ''}`, { method: 'GET' });
  }

  fetchAdminUser(id: string): Promise<AdminUserDetail> {
    return this.api.request<AdminUserDetail>(`/admin/users/${id}`, { method: 'GET' });
  }

  updateAdminUserStatus(id: string, body: { status: UserStatus; reason: string }): Promise<AdminUserDetail> {
    return this.api.request<AdminUserDetail>(`/admin/users/${id}/status`, { method: 'PATCH', body });
  }

  updateAdminUserRole(id: string, body: { role: UserRole; password: string; totpCode?: string }): Promise<AdminUserDetail> {
    return this.api.request<AdminUserDetail>(`/admin/users/${id}/role`, { method: 'PATCH', body });
  }
}
