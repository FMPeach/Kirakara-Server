// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 异步重新生成固定静态曲库 POST /api/manage/publication/rebuild */
export async function rebuildCatalog(options?: { [key: string]: any }) {
  return request<API.PublicationStatusView>("/api/manage/publication/rebuild", {
    method: "POST",
    ...(options || {}),
  });
}

/** 读取静态曲库发布状态 GET /api/manage/publication/status */
export async function getPublicationStatus(options?: { [key: string]: any }) {
  return request<API.PublicationStatusView>("/api/manage/publication/status", {
    method: "GET",
    ...(options || {}),
  });
}
