// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 分页读取审核队列 GET /api/manage/reviews */
export async function listReviewQueue(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listReviewQueueParams,
  options?: { [key: string]: any }
) {
  return request<API.PageResponseSubmissionSummary>("/api/manage/reviews", {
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

/** 读取投稿审核详情和操作历史 GET /api/manage/reviews/${param0} */
export async function getSubmissionReview(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getSubmissionReviewParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SubmissionReviewDetail>(`/api/manage/reviews/${param0}`, {
    method: "GET",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 保存审核员对投稿的修正 PATCH /api/manage/reviews/${param0} */
export async function updateSubmissionReview(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.updateSubmissionReviewParams,
  body: API.SubmissionReviewUpdateRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SubmissionReviewDetail>(`/api/manage/reviews/${param0}`, {
    method: "PATCH",
    headers: {
      "Content-Type": "application/json",
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  });
}

/** 原子批准并发布投稿 POST /api/manage/reviews/${param0}/approve */
export async function approveSubmission(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.approveSubmissionParams,
  body: API.ApproveSubmissionRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SubmissionReviewDetail>(
    `/api/manage/reviews/${param0}/approve`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
      },
      params: { ...queryParams },
      data: body,
      ...(options || {}),
    }
  );
}

/** 驳回投稿 POST /api/manage/reviews/${param0}/reject */
export async function rejectSubmission(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.rejectSubmissionParams,
  body: API.RejectSubmissionRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SubmissionReviewDetail>(
    `/api/manage/reviews/${param0}/reject`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
      },
      params: { ...queryParams },
      data: body,
      ...(options || {}),
    }
  );
}

/** 领取投稿并开始审核 POST /api/manage/reviews/${param0}/start */
export async function startSubmissionReview(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.startSubmissionReviewParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SubmissionReviewDetail>(
    `/api/manage/reviews/${param0}/start`,
    {
      method: "POST",
      params: { ...queryParams },
      ...(options || {}),
    }
  );
}
