import { CheckOutlined, CloseOutlined } from '@ant-design/icons';
import {
  type ActionType,
  ModalForm,
  PageContainer,
  type ProColumns,
  ProFormSelect,
  ProFormText,
  ProFormTextArea,
  ProTable,
} from '@ant-design/pro-components';
import { App, Button, Tag, Typography } from 'antd';
import { useRef } from 'react';
import {
  BoundedHeading,
  BoundedText,
  BoundedTextStack,
} from '@/components/BoundedText';
import {
  approveArtistReview,
  type ArtistReviewDecisionInput,
  type ArtistReviewStatus,
  type ArtistReviewView,
  listArtistReviews,
  rejectArtistReview,
} from '@/features/artist-reviews/api';
import { artistTypeLabels, artistTypeOptions } from '@/features/artists/options';

const reviewStatusLabels: Record<ArtistReviewStatus, string> = {
  PENDING: '待审核',
  APPROVED: '已通过',
  REJECTED: '已驳回',
};

function ApproveArtistModal({
  review,
  reload,
}: {
  review: ArtistReviewView;
  reload: () => void;
}) {
  const { message } = App.useApp();
  return (
    <ModalForm<ArtistReviewDecisionInput>
      title={<BoundedHeading value={`审核歌手 · ${review.name}`} />}
      trigger={<Button icon={<CheckOutlined />} type="link">通过</Button>}
      initialValues={{
        name: review.name,
        type: review.type,
        note: review.note,
      }}
      modalProps={{ destroyOnHidden: true }}
      onFinish={async (values) => {
        try {
          await approveArtistReview(review.id, values);
          message.success('歌手已通过审核');
          reload();
          return true;
        } catch {
          message.error('审核失败，请检查名称是否与正式歌手重复');
          return false;
        }
      }}
    >
      <ProFormText
        label="标准名"
        name="name"
        rules={[{ required: true, max: 200 }]}
      />
      <ProFormSelect
        label="类型"
        name="type"
        options={artistTypeOptions}
        rules={[{ required: true }]}
      />
      <ProFormTextArea label="歌手备注" name="note" rules={[{ max: 2000 }]} />
      <ProFormTextArea label="审核备注" name="message" rules={[{ max: 2000 }]} />
    </ModalForm>
  );
}

function RejectArtistModal({
  review,
  reload,
}: {
  review: ArtistReviewView;
  reload: () => void;
}) {
  const { message } = App.useApp();
  return (
    <ModalForm<{ message: string }>
      title={<BoundedHeading value={`驳回歌手 · ${review.name}`} />}
      trigger={<Button danger icon={<CloseOutlined />} type="link">驳回</Button>}
      modalProps={{ destroyOnHidden: true }}
      onFinish={async (values) => {
        try {
          await rejectArtistReview(review.id, values.message);
          message.success('歌手已驳回');
          reload();
          return true;
        } catch {
          message.error('驳回失败');
          return false;
        }
      }}
    >
      <ProFormTextArea
        label="驳回原因"
        name="message"
        rules={[{ required: true, max: 2000 }]}
      />
    </ModalForm>
  );
}

export default function ArtistReviewsPage() {
  const actionRef = useRef<ActionType | undefined>(undefined);
  const columns: ProColumns<ArtistReviewView>[] = [
    {
      title: '歌手名称或投稿者',
      dataIndex: 'name',
      width: 320,
      render: (_, review) => (
        <BoundedTextStack>
          <BoundedText strong value={review.name} />
          <BoundedText type="secondary" value={review.submitterName} />
        </BoundedTextStack>
      ),
    },
    {
      title: '类型',
      dataIndex: 'type',
      search: false,
      width: 120,
      renderText: (value) => artistTypeLabels[String(value)] ?? String(value),
    },
    {
      title: '状态',
      dataIndex: 'status',
      initialValue: 'PENDING',
      width: 120,
      valueEnum: {
        PENDING: { text: '待审核', status: 'Warning' },
        APPROVED: { text: '已通过', status: 'Success' },
        REJECTED: { text: '已驳回', status: 'Error' },
      },
      render: (_, review) => (
        <Tag color={review.status === 'PENDING'
          ? 'gold'
          : review.status === 'APPROVED' ? 'success' : 'error'}>
          {reviewStatusLabels[review.status]}
        </Tag>
      ),
    },
    {
      title: '审核人',
      dataIndex: 'reviewerName',
      search: false,
      width: 140,
      renderText: (value) => value || '-',
    },
    {
      title: '创建时间',
      dataIndex: 'createdAt',
      valueType: 'dateTime',
      search: false,
      width: 180,
    },
    {
      title: '操作',
      valueType: 'option',
      width: 150,
      render: (_, review) => review.status === 'PENDING'
        ? [
            <ApproveArtistModal
              key="approve"
              review={review}
              reload={() => actionRef.current?.reload()}
            />,
            <RejectArtistModal
              key="reject"
              review={review}
              reload={() => actionRef.current?.reload()}
            />,
          ]
        : [<Typography.Text key="done">已处理</Typography.Text>],
    },
  ];

  return (
    <PageContainer title="歌手审核">
      <ProTable<ArtistReviewView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        scroll={{ x: 1030 }}
        search={{ labelWidth: 'auto' }}
        tableLayout="fixed"
        request={async (params) => {
          const response = await listArtistReviews({
            query: params.name,
            status: params.status as ArtistReviewStatus | undefined,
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
