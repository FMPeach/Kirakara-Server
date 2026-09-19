import type { InitialState } from './app';
import { hasEffectiveRole } from './features/auth/types';

export function buildAccess(initialState?: InitialState) {
  const roles = initialState?.currentUser?.roles ?? [];

  return {
    isAuthenticated: Boolean(initialState?.currentUser),
    canSubmit: hasEffectiveRole(roles, 'SUBMITTER'),
    canReview: hasEffectiveRole(roles, 'REVIEWER'),
    canAdmin: hasEffectiveRole(roles, 'ADMIN'),
    canManageUsers: hasEffectiveRole(roles, 'ADMIN'),
    canManageCatalog: hasEffectiveRole(roles, 'ADMIN'),
    canViewAuditLogs: hasEffectiveRole(roles, 'ADMIN'),
  };
}

export default function access(initialState?: InitialState) {
  return buildAccess(initialState);
}
