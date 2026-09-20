// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 检查并登记外部 HTTP 资源 POST /api/manage/assets/register-external */
export async function registerExternalAsset(
  body: API.RegisterExternalResourceRequest,
  options?: { [key: string]: any }
) {
  return request<API.SubmissionFileView>(
    "/api/manage/assets/register-external",
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
      },
      data: body,
      ...(options || {}),
    }
  );
}
