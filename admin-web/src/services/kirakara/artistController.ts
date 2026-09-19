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
