import { ensureCsrfCookie } from '@/features/auth/api';
import {
  createCategory as createCategoryRequest,
  deleteCategory as deleteCategoryRequest,
  listCategories as listCategoriesRequest,
  mergeCategory as mergeCategoryRequest,
  previewCategoryDelete as previewCategoryDeleteRequest,
  previewCategoryMerge as previewCategoryMergeRequest,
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

export interface CategoryMergePreviewView {
  source: CategoryView;
  target: CategoryView;
  sourceUsageCount: number;
  targetUsageCount: number;
  overlappingUsageCount: number;
  movedUsageCount: number;
  sourceSubmissionCount: number;
  targetSubmissionCount: number;
  overlappingSubmissionCount: number;
  movedSubmissionCount: number;
}

export interface CategoryDeletePreviewView {
  category: CategoryView;
  usageCount: number;
  submissionCount: number;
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

export async function previewCategoryMerge(
  sourceId: string,
  targetId: string,
): Promise<CategoryMergePreviewView> {
  const response = await previewCategoryMergeRequest({ id: sourceId, targetId });
  if (!response.source || !response.target) {
    throw new Error('分类合并预览缺少源或目标');
  }
  return {
    source: toCategory(response.source),
    target: toCategory(response.target),
    sourceUsageCount: response.sourceUsageCount ?? 0,
    targetUsageCount: response.targetUsageCount ?? 0,
    overlappingUsageCount: response.overlappingUsageCount ?? 0,
    movedUsageCount: response.movedUsageCount ?? 0,
    sourceSubmissionCount: response.sourceSubmissionCount ?? 0,
    targetSubmissionCount: response.targetSubmissionCount ?? 0,
    overlappingSubmissionCount: response.overlappingSubmissionCount ?? 0,
    movedSubmissionCount: response.movedSubmissionCount ?? 0,
  };
}

export async function mergeCategory(
  sourceId: string,
  targetId: string,
): Promise<CategoryView> {
  await ensureCsrfCookie();
  return toCategory(await mergeCategoryRequest({ id: sourceId }, { targetId }));
}

export async function previewCategoryDelete(
  id: string,
): Promise<CategoryDeletePreviewView> {
  const response = await previewCategoryDeleteRequest({ id });
  if (!response.category) {
    throw new Error('分类删除预览缺少主体');
  }
  return {
    category: toCategory(response.category),
    usageCount: response.usageCount ?? 0,
    submissionCount: response.submissionCount ?? 0,
  };
}

export async function deleteCategory(id: string): Promise<void> {
  await ensureCsrfCookie();
  await deleteCategoryRequest({ id });
}
