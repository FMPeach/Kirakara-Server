// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 分页读取歌曲 GET /api/manage/songs */
export async function listSongs(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listSongsParams,
  options?: { [key: string]: any }
) {
  return request<API.PageResponseSongSummary>("/api/manage/songs", {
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

/** 读取歌曲详情 GET /api/manage/songs/${param0} */
export async function getSong(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getSongParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SongDetail>(`/api/manage/songs/${param0}`, {
    method: "GET",
    params: { ...queryParams },
    ...(options || {}),
  });
}
