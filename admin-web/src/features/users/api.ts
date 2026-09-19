import { ensureCsrfCookie } from '@/features/auth/api';
import { isUserRole, type UserRole } from '@/features/auth/types';
import {
  createUser as createUserRequest,
  listUsers as listUsersRequest,
  resetUserPassword as resetUserPasswordRequest,
  updateUser as updateUserRequest,
} from '@/services/kirakara/userAdminController';

export type UserStatus = 'ACTIVE' | 'DISABLED';

export interface UserView {
  id: string;
  username: string;
  displayName: string;
  status: UserStatus;
  roles: UserRole[];
  createdAt?: string;
  updatedAt?: string;
}

export interface UserPage {
  items: UserView[];
  page: number;
  pageSize: number;
  total: number;
}

export interface UserQuery {
  query?: string;
  status?: UserStatus;
  page: number;
  pageSize: number;
}

export interface CreateUserInput {
  username: string;
  displayName: string;
  password: string;
  roles: UserRole[];
}

export interface UpdateUserInput {
  displayName: string;
  status: UserStatus;
  roles: UserRole[];
}

function toUserView(response: API.UserSummary): UserView {
  if (
    !response.id ||
    !response.username ||
    !response.displayName ||
    !response.status ||
    !response.roles
  ) {
    throw new Error('用户响应缺少必要字段');
  }

  if (response.status !== 'ACTIVE' && response.status !== 'DISABLED') {
    throw new Error('用户响应包含未知状态');
  }
  const roles = response.roles.filter(isUserRole);
  if (roles.length !== response.roles.length) {
    throw new Error('用户响应包含未知角色');
  }

  return {
    id: response.id,
    username: response.username,
    displayName: response.displayName,
    status: response.status,
    roles,
    createdAt: response.createdAt,
    updatedAt: response.updatedAt,
  };
}

export async function listUsers(query: UserQuery): Promise<UserPage> {
  const response = await listUsersRequest({
    q: query.query || undefined,
    status: query.status,
    page: query.page,
    pageSize: query.pageSize,
  });

  return {
    items: (response.items ?? []).map(toUserView),
    page: response.page ?? query.page,
    pageSize: response.pageSize ?? query.pageSize,
    total: response.total ?? 0,
  };
}

export async function createUser(input: CreateUserInput): Promise<UserView> {
  await ensureCsrfCookie();
  return toUserView(await createUserRequest(input));
}

export async function updateUser(
  id: string,
  input: UpdateUserInput,
): Promise<UserView> {
  await ensureCsrfCookie();
  return toUserView(await updateUserRequest({ id }, input));
}

export async function resetUserPassword(
  id: string,
  password: string,
): Promise<void> {
  await ensureCsrfCookie();
  await resetUserPasswordRequest({ id }, { password });
}
