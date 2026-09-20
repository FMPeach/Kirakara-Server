import { EditOutlined, PlusOutlined } from '@ant-design/icons';
import {
  type ActionType,
  ModalForm,
  PageContainer,
  type ProColumns,
  ProFormDependency,
  ProFormSelect,
  ProTable,
} from '@ant-design/pro-components';
import { history } from '@umijs/max';
import { App, Button, Space, Tag, Typography } from 'antd';
import { useRef } from 'react';
import { listSongs } from '@/features/songs/api';
import {
  createSubmission,
  listMySubmissions,
  type SubmissionStatus,
  type SubmissionSummaryView,
  type SubmissionType,
} from '@/features/submissions/api';

const typeLabels: Record<SubmissionType, string> = {
  NEW_SONG: '新歌投稿',
  EDIT_METADATA: '修改元数据',
  REPLACE_MEDIA: '替换资源',
};

const statusLabels: Record<SubmissionStatus, string> = {
  DRAFT: '草稿',
  SUBMITTED: '已提交',
  REVIEWING: '审核中',
  APPROVED: '已通过',
  REJECTED: '已驳回',
  PUBLISHED: '已发布',
};

const statusColors: Record<SubmissionStatus, string> = {
  DRAFT: 'default',
  SUBMITTED: 'processing',
  REVIEWING: 'blue',
  APPROVED: 'success',
  REJECTED: 'error',
  PUBLISHED: 'cyan',
};

interface CreateSubmissionValues {
  type: SubmissionType;
  targetSongId?: string;
}

function CreateSubmissionModal({ reload }: { reload: () => void }) {
  const { message } = App.useApp();
  return (
    <ModalForm<CreateSubmissionValues>
      title="创建投稿草稿"
      trigger={
        <Button icon={<PlusOutlined />} type="primary">
          创建投稿
        </Button>
      }
      initialValues={{ type: 'NEW_SONG' }}
      modalProps={{ destroyOnHidden: true }}
      onFinish={async ({ type, targetSongId }) => {
        if (type !== 'NEW_SONG' && !targetSongId) {
          message.warning('修改元数据或替换资源时必须选择现有歌曲');
          return false;
        }
        try {
          const detail = await createSubmission({
            type,
            targetSongId: type === 'NEW_SONG' ? undefined : targetSongId,
          });
          reload();
          history.push(`/submissions/${detail.submission.id}`);
          return true;
        } catch {
          message.error('草稿创建失败，请检查目标歌曲和账号权限');
          return false;
        }
      }}
    >
      <ProFormSelect
        label="投稿类型"
        name="type"
        options={Object.entries(typeLabels).map(([value, label]) => ({
          label,
          value,
        }))}
        rules={[{ required: true }]}
      />
      <ProFormDependency name={['type']}>
        {({ type }) =>
          type === 'NEW_SONG' ? (
            <Typography.Paragraph type="secondary">
              新歌从空白草稿开始；创建后可在编辑页填写元数据并上传或登记资源。
            </Typography.Paragraph>
          ) : (
            <ProFormSelect
              label="目标歌曲"
              name="targetSongId"
              showSearch
              debounceTime={300}
              request={async ({ keyWords }) => {
                const response = await listSongs({
                  query: keyWords,
                  pageSize: 20,
                });
                return response.items.map((song) => ({
                  label: `${song.title} · ${song.artistLine || '未填写歌手'}`,
                  value: song.id,
                }));
              }}
              rules={[{ required: true, message: '请选择目标歌曲' }]}
            />
          )
        }
      </ProFormDependency>
    </ModalForm>
  );
}

export default function SubmissionsPage() {
  const actionRef = useRef<ActionType | undefined>(undefined);
  const reload = () => void actionRef.current?.reload();
  const columns: ProColumns<SubmissionSummaryView>[] = [
    {
      title: '标题或外显歌手',
      dataIndex: 'title',
      render: (_, submission) => (
        <Space orientation="vertical" size={0}>
          <Typography.Text strong>
            {submission.title || '未命名草稿'}
          </Typography.Text>
          <Typography.Text type="secondary">
            {submission.artistLine || '尚未填写 artistLine'}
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
      valueEnum: Object.fromEntries(
        Object.entries(statusLabels).map(([key, text]) => [key, { text }]),
      ),
      render: (_, submission) => (
        <Tag color={statusColors[submission.status]}>
          {statusLabels[submission.status]}
        </Tag>
      ),
    },
    {
      title: '更新时间',
      dataIndex: 'updatedAt',
      valueType: 'dateTime',
      search: false,
      width: 180,
    },
    {
      title: '操作',
      valueType: 'option',
      width: 110,
      render: (_, submission) => [
        <Button
          icon={<EditOutlined />}
          key="edit"
          onClick={() => history.push(`/submissions/${submission.id}`)}
          type="link"
        >
          {submission.status === 'DRAFT' ? '继续填写' : '查看'}
        </Button>,
      ],
    },
  ];

  return (
    <PageContainer
      title="我的投稿"
      subTitle="草稿可随时恢复；自动建议只辅助录入，最终关联可手动修正"
    >
      <ProTable<SubmissionSummaryView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        search={{ labelWidth: 'auto' }}
        request={async (params) => {
          const response = await listMySubmissions({
            query: params.title,
            type: params.type as SubmissionType | undefined,
            status: params.status as SubmissionStatus | undefined,
            page: params.current ?? 1,
            pageSize: params.pageSize ?? 20,
          });
          return { data: response.items, total: response.total, success: true };
        }}
        pagination={{ defaultPageSize: 20, showSizeChanger: true }}
        toolBarRender={() => [
          <CreateSubmissionModal key="create" reload={reload} />,
        ]}
      />
    </PageContainer>
  );
}
