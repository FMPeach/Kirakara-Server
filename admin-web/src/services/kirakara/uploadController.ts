// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 检查上传结果并登记投稿资源 POST /api/manage/uploads/confirm */
export async function confirmUpload(
  body: API.ConfirmUploadRequest,
  options?: { [key: string]: any }
) {
  return request<API.SubmissionFileView>("/api/manage/uploads/confirm", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    data: body,
    ...(options || {}),
  });
}

/** 向本机开发存储写入资源 PUT /api/manage/uploads/local/${param0} */
export async function uploadLocalResource(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.uploadLocalResourceParams,
  options?: { [key: string]: any }
) {
  const { uploadId: param0, ...queryParams } = params;
  return request<any>(`/api/manage/uploads/local/${param0}`, {
    method: "PUT",
    params: { ...queryParams },
    ...(options || {}),
  });
}

/** 准备本机或 S3 兼容直传 POST /api/manage/uploads/prepare */
export async function prepareUpload(
  body: API.PrepareUploadRequest,
  options?: { [key: string]: any }
) {
  return request<API.PreparedUploadResponse>("/api/manage/uploads/prepare", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    data: body,
    ...(options || {}),
  });
}
