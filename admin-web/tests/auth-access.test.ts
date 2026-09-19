import { describe, expect, it } from 'vitest';
import { buildAccess } from '../src/access';
import type { InitialState } from '../src/app';
import type { UserRole } from '../src/features/auth/types';

function state(...roles: UserRole[]): InitialState {
  return {
    currentUser: {
      id: '1',
      username: 'test-user',
      displayName: '测试用户',
      roles,
    },
  };
}

describe('management role hierarchy', () => {
  it('keeps anonymous users outside management routes', () => {
    expect(buildAccess()).toEqual({
      isAuthenticated: false,
      canSubmit: false,
      canReview: false,
      canAdmin: false,
      canManageUsers: false,
      canManageCatalog: false,
      canViewAuditLogs: false,
    });
  });

  it('makes reviewer inherit submitter permissions', () => {
    const access = buildAccess(state('REVIEWER'));
    expect(access.canSubmit).toBe(true);
    expect(access.canReview).toBe(true);
    expect(access.canAdmin).toBe(false);
  });

  it('makes admin inherit reviewer and submitter permissions', () => {
    const access = buildAccess(state('ADMIN'));
    expect(access.canSubmit).toBe(true);
    expect(access.canReview).toBe(true);
    expect(access.canAdmin).toBe(true);
    expect(access.canManageUsers).toBe(true);
    expect(access.canManageCatalog).toBe(true);
    expect(access.canViewAuditLogs).toBe(true);
  });
});
