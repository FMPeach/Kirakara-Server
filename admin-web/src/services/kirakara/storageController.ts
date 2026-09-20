// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 读取存储设置 GET /api/manage/storage/settings */
export async function getStorageSettings(options?: { [key: string]: any }) {
  return request<API.StorageSettingsView>("/api/manage/storage/settings", {
    method: "GET",
    ...(options || {}),
  });
}

/** 更新非敏感存储设置 PUT /api/manage/storage/settings */
export async function updateStorageSettings(
  body: API.StorageSettingsUpdateRequest,
  options?: { [key: string]: any }
) {
  return request<API.StorageSettingsView>("/api/manage/storage/settings", {
    method: "PUT",
    headers: {
      "Content-Type": "application/json",
    },
    data: body,
    ...(options || {}),
  });
}

/** 读取当前投稿存储状态 GET /api/manage/storage/status */
export async function getStorageStatus(options?: { [key: string]: any }) {
  return request<API.StorageStatusView>("/api/manage/storage/status", {
    method: "GET",
    ...(options || {}),
  });
}
