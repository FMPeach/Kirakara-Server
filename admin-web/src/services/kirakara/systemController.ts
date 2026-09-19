// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 读取管理服务基础状态 GET /api/manage/system/status */
export async function getSystemStatus(options?: { [key: string]: any }) {
  return request<API.SystemStatusResponse>("/api/manage/system/status", {
    method: "GET",
    ...(options || {}),
  });
}
