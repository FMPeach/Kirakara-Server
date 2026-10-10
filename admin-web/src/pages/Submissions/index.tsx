import { DeleteOutlined, EditOutlined, PlusOutlined } from '@ant-design/icons';
import {
  PageContainer,
  type ActionType,
  type ProColumns,
  ProTable,
} from '@ant-design/pro-components';
import { history } from '@umijs/max';
import { App, Button, Grid, Space, Tag } from 'antd';
import { useRef, useState } from 'react';
import {
  BoundedHeading,
  BoundedText,
  BoundedTextStack,
} from '@/components/BoundedText';
import { apiErrorMessage } from '@/features/api/errors';
import {
  beginSongEdit,
  deleteSubmission,
  listMySubmissions,
  reopenSubmission,
  type SubmissionStatus,
  type SubmissionSummaryView,
  type SubmissionType,
} from '@/features/submissions/api';
import { submissionTypeLabels } from '@/features/submissions/labels';
import { canWithdrawSubmission, publishedSongToEdit } from '@/features/submissions/workflow';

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

export default function SubmissionsPage() {
  const { message, modal } = App.useApp();
  const screens = Grid.useBreakpoint();
  const compact = !screens.xl;
  const actionRef = useRef<ActionType | undefined>(undefined);
  const [workingId, setWorkingId] = useState<string>();

  const openSongEdit = async (songId: string) => {
    setWorkingId(songId);
    try {
      const detail = await beginSongEdit(songId);
      history.push(`/submissions/${detail.submission.id}`);
    } catch (error) {
      message.error(apiErrorMessage(error, '无法打开歌曲编辑，请重试'));
    } finally {
      setWorkingId(undefined);
    }
  };

  const reopen = async (submissionId: string) => {
    setWorkingId(submissionId);
    try {
      await reopenSubmission(submissionId);
      history.push(`/submissions/${submissionId}`);
    } catch (error) {
      message.error(apiErrorMessage(error, '无法重新编辑这份投稿，请刷新后重试'));
    } finally {
      setWorkingId(undefined);
    }
  };

  const confirmDelete = (submission: SubmissionSummaryView) => {
    modal.confirm({
      title: (
        <BoundedHeading value={`删除“${submission.title || '未命名草稿'}”？`} />
      ),
      content:
        '投稿将从你的列表和审核队列撤下，无法在页面恢复；仅属于该草稿且未被曲库引用的上传文件，会在上传地址失效并经过安全等待期后清理。',
      okText: '删除投稿',
      okButtonProps: { danger: true },
      onOk: async () => {
        await deleteSubmission(submission.id);
        void actionRef.current?.reload();
        message.success('投稿已删除');
      },
    });
  };

  const submissionActions = (submission: SubmissionSummaryView) => [
    <Button
      icon={<EditOutlined />}
      key="open"
      onClick={() => history.push(`/submissions/${submission.id}`)}
      type="link"
    >
      {submission.status === 'DRAFT' ? '编辑' : '查看'}
    </Button>,
    submission.status === 'REJECTED' ? (
      <Button
        key="reopen"
        type="link"
        loading={workingId === submission.id}
        onClick={() => void reopen(submission.id)}
      >
        按反馈修改
      </Button>
    ) : null,
    publishedSongToEdit(submission) ? (
      <Button
        icon={<EditOutlined />}
        key="edit-song"
        type="link"
        loading={workingId === submission.resultSongId}
        onClick={() => void openSongEdit(submission.resultSongId!)}
      >
        编辑歌曲
      </Button>
    ) : null,
    canWithdrawSubmission(submission.status) ? (
      <Button
        danger
        icon={<DeleteOutlined />}
        key="delete"
        type="link"
        onClick={() => confirmDelete(submission)}
      >
        删除
      </Button>
    ) : null,
  ];

  const columns: ProColumns<SubmissionSummaryView>[] = compact ? [
    {
      title: '标题或外显歌手',
      dataIndex: 'title',
      render: (_, submission) => (
        <Space orientation="vertical" size={8} style={{ width: '100%' }}>
          <Space wrap>
            <Tag color={statusColors[submission.status]}>
              {statusLabels[submission.status]}
            </Tag>
            <Tag>{submissionTypeLabels[submission.type]}</Tag>
          </Space>
          <BoundedText strong value={submission.title} fallback="未命名草稿" />
          <BoundedText
            type="secondary"
            value={submission.artistLine}
            fallback="尚未填写 artistLine"
          />
          <BoundedText
            fontSize={12}
            type="secondary"
            value={`最近更新：${submission.updatedAt
              ? new Date(submission.updatedAt).toLocaleString('zh-CN')
              : '—'}`}
          />
          <Space wrap size={[0, 0]}>{submissionActions(submission)}</Space>
        </Space>
      ),
    },
  ] : [
    {
      title: '标题或外显歌手',
      dataIndex: 'title',
      width: 280,
      render: (_, submission) => (
        <BoundedTextStack>
          <BoundedText strong value={submission.title} fallback="未命名草稿" />
          <BoundedText
            type="secondary"
            value={submission.artistLine}
            fallback="尚未填写 artistLine"
          />
        </BoundedTextStack>
      ),
    },
    {
      title: '类型',
      dataIndex: 'type',
      width: 130,
      valueEnum: Object.fromEntries(
        Object.entries(submissionTypeLabels).map(([key, text]) => [key, { text }]),
      ),
      render: (_, submission) => <Tag>{submissionTypeLabels[submission.type]}</Tag>,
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
      width: 260,
      render: (_, submission) => submissionActions(submission),
    },
  ];

  return (
    <PageContainer title="我的投稿">
      <ProTable<SubmissionSummaryView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        scroll={{ x: compact ? undefined : 970 }}
        search={{ labelWidth: 'auto' }}
        tableLayout="fixed"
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
          <Button
            key="create"
            icon={<PlusOutlined />}
            type="primary"
            onClick={() => history.push('/submissions/new')}
          >
            新建投稿
          </Button>,
        ]}
      />
    </PageContainer>
  );
}
