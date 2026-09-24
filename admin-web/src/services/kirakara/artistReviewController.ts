// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 分页读取待审核歌手 GET /api/manage/artist-reviews */
export async function listArtistReviews(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listArtistReviewsParams,
  options?: { [key: string]: any }
) {
  return request<API.PageResponseArtistReviewSummary>(
    "/api/manage/artist-reviews",
    {
      method: "GET",
      params: {
        // page has a default value: 1
        page: "1",
        // pageSize has a default value: 20
        pageSize: "20",
        ...params,
      },
      ...(options || {}),
    }
  );
}

/** 批准待审核歌手 POST /api/manage/artist-reviews/${param0}/approve */
export async function approveArtistReview(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.approveArtistReviewParams,
  body: API.ArtistReviewDecisionRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.ArtistReviewSummary>(
    `/api/manage/artist-reviews/${param0}/approve`,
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

/** 驳回待审核歌手 POST /api/manage/artist-reviews/${param0}/reject */
export async function rejectArtistReview(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.rejectArtistReviewParams,
  body: API.RejectArtistRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.ArtistReviewSummary>(
    `/api/manage/artist-reviews/${param0}/reject`,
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
