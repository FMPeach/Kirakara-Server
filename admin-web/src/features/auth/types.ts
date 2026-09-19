export const userRoles = ['SUBMITTER', 'REVIEWER', 'ADMIN'] as const;

export type UserRole = (typeof userRoles)[number];

export interface CurrentUser {
  id: string;
  username: string;
  displayName: string;
  roles: UserRole[];
}

const roleLevel: Record<UserRole, number> = {
  SUBMITTER: 1,
  REVIEWER: 2,
  ADMIN: 3,
};

export function isUserRole(value: string): value is UserRole {
  return userRoles.includes(value as UserRole);
}

export function hasEffectiveRole(
  roles: readonly UserRole[],
  requiredRole: UserRole,
): boolean {
  return roles.some((role) => roleLevel[role] >= roleLevel[requiredRole]);
}
