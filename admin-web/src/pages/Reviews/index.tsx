import { EyeOutlined } from '@ant-design/icons';
import {
  PageContainer,
  type ProColumns,
  ProTable,
} from '@ant-design/pro-components';
import { history } from '@umijs/max';
import { Button, Space, Tag, Typography } from 'antd';
import { listReviewQueue } from '@/features/reviews/api';
import type {
  SubmissionStatus,
  SubmissionSummaryView,
  SubmissionType,
} from '@/features/submissions/api';

const typeLabels: Record<SubmissionType, string> = {
  NEW_SONG: '新歌投稿',
  EDIT_METADATA: '修改元数据',
  REPLACE_MEDIA: '替换资源',
};

const statusLabels: Partial<Record<SubmissionStatus, string>> = {
  SUBMITTED: '待领取',
  REVIEWING: '审核中',
  APPROVED: '已通过',
  REJECTED: '已驳回',
  PUBLISHED: '已发布',
};

export default function ReviewsPage() {
  const columns: ProColumns<SubmissionSummaryView>[] = [
    {
      title: '标题、外显歌手或投稿者',
      dataIndex: 'title',
      render: (_, submission) => (
        <Space orientation="vertical" size={0}>
          <Typography.Text strong>{submission.title || '未命名投稿'}</Typography.Text>
          <Typography.Text type="secondary">
            {submission.artistLine || '未填写 artistLine'} · {submission.submitterName}
          </Typography.Text>
        </Space>
      ),
    },
    {
      title: '类型',
      dataIndex: 'type',
      width: 130,
      valueEnum: Object.fromEntries(
        Object.entries(typeLabels).map(([key, text]) => [key, { text }]),
      ),
      render: (_, submission) => <Tag>{typeLabels[submission.type]}</Tag>,
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 120,
      valueEnum: {
        SUBMITTED: { text: '待领取', status: 'Warning' },
        REVIEWING: { text: '审核中', status: 'Processing' },
        REJECTED: { text: '已驳回', status: 'Error' },
        PUBLISHED: { text: '已发布', status: 'Success' },
      },
      render: (_, submission) => (
        <Tag color={submission.status === 'SUBMITTED'
          ? 'gold'
          : submission.status === 'REVIEWING'
            ? 'blue'
            : submission.status === 'PUBLISHED'
              ? 'success'
              : 'default'}>
          {statusLabels[submission.status] ?? submission.status}
        </Tag>
      ),
    },
    {
      title: '负责人',
      dataIndex: 'reviewerName',
      search: false,
      width: 140,
      renderText: (value) => value || '尚未领取',
    },
    {
      title: '提交时间',
      dataIndex: 'submittedAt',
      valueType: 'dateTime',
      search: false,
      width: 180,
    },
    {
      title: '操作',
      valueType: 'option',
      width: 100,
      render: (_, submission) => [
        <Button
          icon={<EyeOutlined />}
          key="review"
          type="link"
          onClick={() => history.push(`/reviews/${submission.id}`)}
        >
          {submission.status === 'SUBMITTED' ? '领取/查看' : '查看'}
        </Button>,
      ],
    },
  ];

  return (
    <PageContainer
      title="投稿审核"
      subTitle="默认只显示待领取和审核中的投稿；领取后仅负责人能修改或决策"
    >
      <ProTable<SubmissionSummaryView>
        columns={columns}
        rowKey="id"
        search={{ labelWidth: 'auto' }}
        request={async (params) => {
          const response = await listReviewQueue({
            query: params.title,
            type: params.type as SubmissionType | undefined,
            status: params.status as Exclude<SubmissionStatus, 'DRAFT'> | undefined,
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
