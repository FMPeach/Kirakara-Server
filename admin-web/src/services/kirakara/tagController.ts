// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 分页读取标签 GET /api/manage/tags */
export async function listTags(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listTagsParams,
  options?: { [key: string]: any }
) {
  return request<API.PageResponseTagView>("/api/manage/tags", {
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

/** 创建标签；非管理员只能创建待审核标签 POST /api/manage/tags */
export async function createTag(
  body: API.TagMutationRequest,
  options?: { [key: string]: any }
) {
  return request<API.TagDetail>("/api/manage/tags", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    data: body,
    ...(options || {}),
  });
}

/** 读取标签及其别名 GET /api/manage/tags/${param0} */
export async function getTag(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getTagParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.TagDetail>(`/api/manage/tags/${param0}`, {
    method: "GET",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 解绑歌曲和投稿后删除标签 DELETE /api/manage/tags/${param0} */
export async function deleteTag(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.deleteTagParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<any>(`/api/manage/tags/${param0}`, {
    method: "DELETE",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 更新、批准或停用标签 PATCH /api/manage/tags/${param0} */
export async function updateTag(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.updateTagParams,
  body: API.TagMutationRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.TagDetail>(`/api/manage/tags/${param0}`, {
    method: "PATCH",
    headers: {
      "Content-Type": "application/json",
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  });
}

/** 预览删除标签时解除的关联 GET /api/manage/tags/${param0}/delete-preview */
export async function previewTagDelete(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.previewTagDeleteParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.TagDeletePreview>(
    `/api/manage/tags/${param0}/delete-preview`,
    {
      method: "GET",
      params: { ...queryParams },
      ...(options || {}),
    }
  );
}

/** 将标签及歌曲关联合并到启用标签 POST /api/manage/tags/${param0}/merge */
export async function mergeTag(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.mergeTagParams,
  body: API.TagMergeRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.TagDetail>(`/api/manage/tags/${param0}/merge`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  });
}

/** 预览标签合并影响范围 GET /api/manage/tags/${param0}/merge-preview */
export async function previewTagMerge(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.previewTagMergeParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.TagMergePreview>(
    `/api/manage/tags/${param0}/merge-preview`,
    {
      method: "GET",
      params: {
        ...queryParams,
      },
      ...(options || {}),
    }
  );
}

/** 按标准名和别名建议标签 GET /api/manage/tags/suggest */
export async function suggestTags(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.suggestTagsParams,
  options?: { [key: string]: any }
) {
  return request<API.TagSuggestion[]>("/api/manage/tags/suggest", {
    method: "GET",
    params: {
      // limit has a default value: 10
      limit: "10",
      ...params,
    },
    ...(options || {}),
  });
}
