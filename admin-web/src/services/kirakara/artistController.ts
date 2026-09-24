// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 分页读取歌手 GET /api/manage/artists */
export async function listArtists(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listArtistsParams,
  options?: { [key: string]: any }
) {
  return request<API.PageResponseArtistSummary>("/api/manage/artists", {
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

/** 创建歌手及其别名 POST /api/manage/artists */
export async function createArtist(
  body: API.ArtistMutationRequest,
  options?: { [key: string]: any }
) {
  return request<API.ArtistDetail>("/api/manage/artists", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    data: body,
    ...(options || {}),
  });
}

/** 读取歌手详情 GET /api/manage/artists/${param0} */
export async function getArtist(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getArtistParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.ArtistDetail>(`/api/manage/artists/${param0}`, {
    method: "GET",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 更新歌手及其别名 PATCH /api/manage/artists/${param0} */
export async function updateArtist(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.updateArtistParams,
  body: API.ArtistMutationRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.ArtistDetail>(`/api/manage/artists/${param0}`, {
    method: "PATCH",
    headers: {
      "Content-Type": "application/json",
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  });
}

/** 创建或复用待审核歌手 POST /api/manage/artists/pending */
export async function createPendingArtist(
  body: API.PendingArtistRequest,
  options?: { [key: string]: any }
) {
  return request<API.ArtistDetail>("/api/manage/artists/pending", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    data: body,
    ...(options || {}),
  });
}

/** 按标准名和别名建议歌手 GET /api/manage/artists/suggest */
export async function suggestArtists(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.suggestArtistsParams,
  options?: { [key: string]: any }
) {
  return request<API.ArtistSuggestion[]>("/api/manage/artists/suggest", {
    method: "GET",
    params: {
      // limit has a default value: 10
      limit: "10",
      ...params,
    },
    ...(options || {}),
  });
}
