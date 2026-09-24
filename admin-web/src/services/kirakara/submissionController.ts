// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 分页读取当前用户的投稿 GET /api/manage/submissions */
export async function listMySubmissions(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listMySubmissionsParams,
  options?: { [key: string]: any }
) {
  return request<API.PageResponseSubmissionSummary>("/api/manage/submissions", {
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

/** 创建投稿草稿 POST /api/manage/submissions */
export async function createSubmission(
  body: API.SubmissionCreateRequest,
  options?: { [key: string]: any }
) {
  return request<API.SubmissionDetail>("/api/manage/submissions", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    data: body,
    ...(options || {}),
  });
}

/** 读取投稿草稿或已提交内容 GET /api/manage/submissions/${param0} */
export async function getSubmission(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getSubmissionParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SubmissionDetail>(`/api/manage/submissions/${param0}`, {
    method: "GET",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 投稿者撤掉尚未通过的投稿 DELETE /api/manage/submissions/${param0} */
export async function deleteSubmission(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.deleteSubmissionParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<any>(`/api/manage/submissions/${param0}`, {
    method: "DELETE",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 保存投稿草稿 PATCH /api/manage/submissions/${param0} */
export async function updateSubmission(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.updateSubmissionParams,
  body: API.SubmissionDraftRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SubmissionDetail>(`/api/manage/submissions/${param0}`, {
    method: "PATCH",
    headers: {
      "Content-Type": "application/json",
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  });
}

/** 根据已保存的 artistLine 重新生成自动歌手匹配 POST /api/manage/submissions/${param0}/match-artists */
export async function matchSubmissionArtists(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.matchSubmissionArtistsParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.ArtistMatchResult>(
    `/api/manage/submissions/${param0}/match-artists`,
    {
      method: "POST",
      params: { ...queryParams },
      ...(options || {}),
    }
  );
}

/** 按审核反馈重新编辑已驳回投稿 POST /api/manage/submissions/${param0}/reopen */
export async function reopenSubmission(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.reopenSubmissionParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SubmissionDetail>(
    `/api/manage/submissions/${param0}/reopen`,
    {
      method: "POST",
      params: { ...queryParams },
      ...(options || {}),
    }
  );
}

/** 完成服务端校验并提交审核 POST /api/manage/submissions/${param0}/submit */
export async function submitSubmission(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.submitSubmissionParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SubmissionDetail>(
    `/api/manage/submissions/${param0}/submit`,
    {
      method: "POST",
      params: { ...queryParams },
      ...(options || {}),
    }
  );
}

/** 打开或创建当前用户对歌曲的统一编辑工单 POST /api/manage/submissions/song/${param0}/edit */
export async function beginSongEdit(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.beginSongEditParams,
  options?: { [key: string]: any }
) {
  const { songId: param0, ...queryParams } = params;
  return request<API.SubmissionDetail>(
    `/api/manage/submissions/song/${param0}/edit`,
    {
      method: "POST",
      params: { ...queryParams },
      ...(options || {}),
    }
  );
}
