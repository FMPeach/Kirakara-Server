// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 分页读取目录管理审计日志 GET /api/manage/audit-logs */
export async function listAuditLogs(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listAuditLogsParams,
  options?: { [key: string]: any }
) {
  return request<API.PageResponseAuditLogView>("/api/manage/audit-logs", {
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
