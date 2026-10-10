import {
  PageContainer,
  type ProColumns,
  ProTable,
} from '@ant-design/pro-components';
import { BoundedText, BoundedTextStack } from '@/components/BoundedText';
import {
  listAuditLogs,
  type AuditLogView,
} from '@/features/audit/api';

const entityLabels: Record<string, string> = {
  artist: '歌手',
  category: '分类',
  tag: '标签',
};

export default function AuditLogsPage() {
  const columns: ProColumns<AuditLogView>[] = [
    {
      title: '摘要关键字',
      dataIndex: 'summary',
      width: 420,
      render: (_, entry) => (
        <BoundedTextStack>
          <BoundedText value={entry.summary} />
          <BoundedText
            type="secondary"
            value={`${entityLabels[entry.entityType] ?? entry.entityType} #${entry.entityId}`}
          />
        </BoundedTextStack>
      ),
    },
    {
      title: '动作',
      dataIndex: 'action',
      width: 170,
    },
    {
      title: '实体类型',
      dataIndex: 'entityType',
      width: 120,
      valueEnum: {
        artist: { text: '歌手' },
        category: { text: '分类' },
        tag: { text: '标签' },
      },
    },
    {
      title: '操作者',
      dataIndex: 'actorUsername',
      search: false,
      width: 160,
      render: (_, entry) => (
        <BoundedText value={entry.actorDisplayName ?? entry.actorUsername ?? '系统'} />
      ),
    },
    {
      title: '时间',
      dataIndex: 'createdAt',
      search: false,
      valueType: 'dateTime',
      width: 190,
    },
  ];

  return (
    <PageContainer title="目录审计日志">
      <ProTable<AuditLogView>
        columns={columns}
        rowKey="id"
        scroll={{ x: 1060 }}
        search={{ labelWidth: 'auto' }}
        tableLayout="fixed"
        request={async (params) => {
          const response = await listAuditLogs({
            query: params.summary,
            action: params.action,
            entityType: params.entityType,
            page: params.current ?? 1,
            pageSize: params.pageSize ?? 20,
          });
          return { data: response.items, total: response.total, success: true };
        }}
        pagination={{ defaultPageSize: 20, showSizeChanger: true }}
      />
    </PageContainer>
  );
}
