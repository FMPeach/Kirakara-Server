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
