import {
  getCsrfToken,
  getCurrentUser,
  login,
  logout,
} from '@/services/kirakara/authController';
import { readCsrfToken } from './csrf';
import { type CurrentUser, isUserRole } from './types';

export interface LoginCredentials {
  username: string;
  password: string;
}

export function isHttpStatus(error: unknown, status: number): boolean {
  return (
    typeof error === 'object' &&
    error !== null &&
    'response' in error &&
    typeof error.response === 'object' &&
    error.response !== null &&
    'status' in error.response &&
    error.response.status === status
  );
}

function toCurrentUser(response: API.CurrentUserResponse): CurrentUser {
  if (
    !response.id ||
    !response.username ||
    !response.displayName ||
    !response.roles
  ) {
    throw new Error('当前用户响应缺少必要字段');
  }

  const roles = response.roles.filter(isUserRole);
  if (roles.length !== response.roles.length) {
    throw new Error('当前用户响应包含未知角色');
  }

  return {
    id: response.id,
    username: response.username,
    displayName: response.displayName,
    roles,
  };
}

async function refreshCsrfCookie(): Promise<void> {
  await getCsrfToken();
  if (!readCsrfToken()) {
    throw new Error('浏览器未接受 CSRF Cookie');
  }
}

export async function ensureCsrfCookie(): Promise<void> {
  if (!readCsrfToken()) {
    await refreshCsrfCookie();
  }
}

export async function loadCurrentUser(): Promise<CurrentUser> {
  return toCurrentUser(await getCurrentUser());
}

export async function signIn(
  credentials: LoginCredentials,
): Promise<CurrentUser> {
  await refreshCsrfCookie();
  return toCurrentUser(await login(credentials));
}

export async function signOut(): Promise<void> {
  await ensureCsrfCookie();
  await logout();
}
