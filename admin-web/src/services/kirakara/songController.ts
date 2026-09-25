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

/** 让歌曲进入三天删除冷静期 POST /api/manage/songs/${param0}/deletion */
export async function requestSongDeletion(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.requestSongDeletionParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SongDetail>(`/api/manage/songs/${param0}/deletion`, {
    method: "POST",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 在冷静期内撤销歌曲删除 DELETE /api/manage/songs/${param0}/deletion */
export async function cancelSongDeletion(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.cancelSongDeletionParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SongDetail>(`/api/manage/songs/${param0}/deletion`, {
    method: "DELETE",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 隐藏已发布歌曲 POST /api/manage/songs/${param0}/hide */
export async function hideSong(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.hideSongParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SongDetail>(`/api/manage/songs/${param0}/hide`, {
    method: "POST",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 恢复隐藏歌曲 POST /api/manage/songs/${param0}/restore */
export async function restoreSong(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.restoreSongParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SongDetail>(`/api/manage/songs/${param0}/restore`, {
    method: "POST",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 读取歌曲媒体 revision 和全部位置 GET /api/manage/songs/${param0}/revisions */
export async function listSongRevisions(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listSongRevisionsParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params;
  return request<API.SongRevisionView[]>(
    `/api/manage/songs/${param0}/revisions`,
    {
      method: "GET",
      params: { ...queryParams },
      ...(options || {}),
    }
  );
}

/** 切换当前媒体 revision POST /api/manage/songs/${param0}/revisions/${param1}/activate */
export async function activateSongRevision(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.activateSongRevisionParams,
  options?: { [key: string]: any }
) {
  const { id: param0, revisionId: param1, ...queryParams } = params;
  return request<API.SongDetail>(
    `/api/manage/songs/${param0}/revisions/${param1}/activate`,
    {
      method: "POST",
      params: { ...queryParams },
      ...(options || {}),
    }
  );
}
