import {
  PageContainer,
  type ProColumns,
  ProTable,
} from '@ant-design/pro-components';
import { Space, Typography } from 'antd';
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
      render: (_, entry) => (
        <Space direction="vertical" size={0}>
          <Typography.Text>{entry.summary}</Typography.Text>
          <Typography.Text type="secondary">
            {entityLabels[entry.entityType] ?? entry.entityType} #{entry.entityId}
          </Typography.Text>
        </Space>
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
      render: (_, entry) => entry.actorDisplayName ?? entry.actorUsername ?? '系统',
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
    <PageContainer title="目录审计日志" subTitle="记录 Phase 3 目录管理的权威变更">
      <ProTable<AuditLogView>
        columns={columns}
        rowKey="id"
        search={{ labelWidth: 'auto' }}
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
