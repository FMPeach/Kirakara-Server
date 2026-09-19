import { ensureCsrfCookie } from '@/features/auth/api';
import {
  createCategory as createCategoryRequest,
  listCategories as listCategoriesRequest,
  updateCategory as updateCategoryRequest,
} from '@/services/kirakara/categoryController';

export type CategoryType = 'song' | 'artist';
export type CategoryStatus = 'ACTIVE' | 'DISABLED';

export interface CategoryView {
  id: string;
  type: CategoryType;
  name: string;
  note?: string;
  order: number;
  status: CategoryStatus;
  usageCount: number;
}

export interface CategoryMutationInput {
  type: CategoryType;
  name: string;
  note?: string;
  order: number;
  status: CategoryStatus;
}

export interface CategoryQuery {
  query?: string;
  type?: CategoryType;
  page: number;
  pageSize: number;
}

function toCategory(response: API.CategoryView): CategoryView {
  if (
    !response.id ||
    !response.name ||
    (response.type !== 'song' && response.type !== 'artist') ||
    (response.status !== 'ACTIVE' && response.status !== 'DISABLED')
  ) {
    throw new Error('分类响应缺少必要字段或包含未知值');
  }
  return {
    id: response.id,
    type: response.type,
    name: response.name,
    note: response.note,
    order: response.order ?? 0,
    status: response.status,
    usageCount: response.usageCount ?? 0,
  };
}

export async function listCategories(query: CategoryQuery) {
  const response = await listCategoriesRequest({
    q: query.query || undefined,
    type: query.type,
    page: query.page,
    pageSize: query.pageSize,
  });
  return {
    items: (response.items ?? []).map(toCategory),
    page: response.page ?? query.page,
    pageSize: response.pageSize ?? query.pageSize,
    total: response.total ?? 0,
  };
}

export async function createCategory(
  input: CategoryMutationInput,
): Promise<CategoryView> {
  await ensureCsrfCookie();
  return toCategory(await createCategoryRequest(input));
}

export async function updateCategory(
  id: string,
  input: CategoryMutationInput,
): Promise<CategoryView> {
  await ensureCsrfCookie();
  return toCategory(await updateCategoryRequest({ id }, input));
}
