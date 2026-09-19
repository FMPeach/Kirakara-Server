import { listAuditLogs as listAuditLogsRequest } from '@/services/kirakara/auditLogController';

export interface AuditLogView {
  id: string;
  actorUserId?: string;
  actorUsername?: string;
  actorDisplayName?: string;
  action: string;
  entityType: string;
  entityId: string;
  summary: string;
  createdAt: string;
}

export async function listAuditLogs(query: {
  query?: string;
  action?: string;
  entityType?: string;
  page: number;
  pageSize: number;
}) {
  const response = await listAuditLogsRequest({
    q: query.query || undefined,
    action: query.action || undefined,
    entityType: query.entityType || undefined,
    page: query.page,
    pageSize: query.pageSize,
  });
  return {
    items: (response.items ?? []).map((entry) => {
      if (
        !entry.id ||
        !entry.action ||
        !entry.entityType ||
        !entry.entityId ||
        !entry.summary ||
        !entry.createdAt
      ) {
        throw new Error('审计日志响应缺少必要字段');
      }
      return {
        id: entry.id,
        actorUserId: entry.actorUserId,
        actorUsername: entry.actorUsername,
        actorDisplayName: entry.actorDisplayName,
        action: entry.action,
        entityType: entry.entityType,
        entityId: entry.entityId,
        summary: entry.summary,
        createdAt: entry.createdAt,
      } satisfies AuditLogView;
    }),
    page: response.page ?? query.page,
    pageSize: response.pageSize ?? query.pageSize,
    total: response.total ?? 0,
  };
}
