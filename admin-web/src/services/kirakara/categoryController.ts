// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 分页读取分类 GET /api/manage/categories */
export async function listCategories(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listCategoriesParams,
  options?: { [key: string]: any }
) {
  return request<API.PageResponseCategoryView>("/api/manage/categories", {
    method: "GET",
    params: {
      // page has a default value: 1
      page: "1",
      // pageSize has a default value: 20
      pageSize: "20",
      ...params,
    },
    ...(options || {}),
  });
}

/** 创建歌曲分类或歌手分组 POST /api/manage/categories */
export async function createCategory(
  body: API.CategoryMutationRequest,
  options?: { [key: string]: any }
) {
  return request<API.CategoryView>("/api/manage/categories", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    data: body,
    ...(options || {}),
  });
}

/** 更新歌曲分类或歌手分组 PATCH /api/manage/categories/${param0} */
export async function updateCategory(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.updateCategoryParams,
  body: API.CategoryMutationRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.CategoryView>(`/api/manage/categories/${param0}`, {
    method: "PATCH",
    headers: {
      "Content-Type": "application/json",
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  });
}

/** 迁移关联并合并同用途分类 POST /api/manage/categories/${param0}/merge */
export async function mergeCategory(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.mergeCategoryParams,
  body: API.CategoryMergeRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.CategoryView>(`/api/manage/categories/${param0}/merge`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  });
}

/** 预览分类合并影响 GET /api/manage/categories/${param0}/merge-preview */
export async function previewCategoryMerge(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.previewCategoryMergeParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.CategoryMergePreview>(
    `/api/manage/categories/${param0}/merge-preview`,
    {
      method: "GET",
      params: {
        ...queryParams,
      },
      ...(options || {}),
    }
  );
}
