import { PlusOutlined } from '@ant-design/icons';
import {
  type ActionType,
  ModalForm,
  PageContainer,
  type ProColumns,
  ProFormList,
  ProFormSelect,
  ProFormText,
  ProFormTextArea,
  ProTable,
} from '@ant-design/pro-components';
import { useQuery } from '@tanstack/react-query';
import { App, Button, Space, Tag, Typography } from 'antd';
import { useRef } from 'react';
import {
  createArtist,
  getArtist,
  listArtists,
  type ArtistMutationInput,
  type ArtistStatus,
  type ArtistView,
  updateArtist,
} from '@/features/artists/api';
import { listCategories } from '@/features/categories/api';

const artistTypeOptions = [
  { label: '歌手', value: 'solo' },
  { label: '组合', value: 'group' },
  { label: '社团', value: 'circle' },
  { label: '角色', value: 'character' },
  { label: '声优', value: 'voice_actor' },
  { label: '声库', value: 'vocal_synth' },
  { label: '创作者', value: 'creator' },
  { label: '乐队', value: 'band' },
  { label: '其他', value: 'other' },
];

const artistTypeLabels = Object.fromEntries(
  artistTypeOptions.map((option) => [option.value, option.label]),
);

const statusOptions = [
  { label: '启用', value: 'ACTIVE' },
  { label: '停用', value: 'DISABLED' },
];

function ArtistFields({
  categoryOptions,
}: {
  categoryOptions: Array<{ label: string; value: string }>;
}) {
  return (
    <>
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
      <ProFormSelect
        fieldProps={{ mode: 'multiple' }}
        label="歌手分组"
        name="categoryIds"
        options={categoryOptions}
        extra="仅关联启用的歌手分组；标准名、别名和分组各自独立保存。"
      />
      <ProFormSelect
        label="状态"
        name="status"
        options={statusOptions}
        rules={[{ required: true }]}
      />
      <ProFormText label="头像 URI" name="avatarUri" rules={[{ max: 2048 }]} />
      <ProFormTextArea label="备注" name="note" rules={[{ max: 2000 }]} />
      <ProFormList
        name="aliases"
        label="检索别名"
        creatorButtonProps={{ creatorButtonText: '添加别名' }}
        copyIconProps={false}
      >
        <Space align="start">
          <ProFormText
            label="别名"
            name="alias"
            rules={[{ required: true, max: 200 }]}
          />
          <ProFormText label="语言" name="language" rules={[{ max: 32 }]} />
        </Space>
      </ProFormList>
    </>
  );
}

function CreateArtistModal({
  categoryOptions,
  reload,
}: {
  categoryOptions: Array<{ label: string; value: string }>;
  reload: () => void;
}) {
  const { message } = App.useApp();
  return (
    <ModalForm<ArtistMutationInput>
      title="创建歌手"
      trigger={
        <Button icon={<PlusOutlined />} type="primary">
          创建歌手
        </Button>
      }
      initialValues={{ status: 'ACTIVE', aliases: [], categoryIds: [] }}
      modalProps={{ destroyOnHidden: true }}
      onFinish={async (values) => {
        try {
          await createArtist({
            ...values,
            aliases: values.aliases ?? [],
            categoryIds: values.categoryIds ?? [],
          });
          message.success('歌手已创建');
          reload();
          return true;
        } catch {
          message.error('创建失败，请检查别名、分组和输入内容');
          return false;
        }
      }}
    >
      <ArtistFields categoryOptions={categoryOptions} />
    </ModalForm>
  );
}

function EditArtistModal({
  artist,
  categoryOptions,
  reload,
}: {
  artist: ArtistView;
  categoryOptions: Array<{ label: string; value: string }>;
  reload: () => void;
}) {
  const { message } = App.useApp();
  return (
    <ModalForm<ArtistMutationInput>
      title={`编辑 ${artist.name}`}
      trigger={<Button type="link">编辑</Button>}
      request={async () => {
        const detail = await getArtist(artist.id);
        return {
          ...detail.artist,
          aliases: detail.aliases.map(({ alias, language }) => ({
            alias,
            language,
          })),
        };
      }}
      modalProps={{ destroyOnHidden: true }}
      onFinish={async (values) => {
        try {
          await updateArtist(artist.id, {
            ...values,
            aliases: values.aliases ?? [],
            categoryIds: values.categoryIds ?? [],
          });
          message.success('歌手已更新');
          reload();
          return true;
        } catch {
          message.error('更新失败，请检查别名、分组和输入内容');
          return false;
        }
      }}
    >
      <ArtistFields categoryOptions={categoryOptions} />
    </ModalForm>
  );
}

export default function ArtistsPage() {
  const actionRef = useRef<ActionType | undefined>(undefined);
  const categoriesQuery = useQuery({
    queryKey: ['categories', 'artist-options'],
    queryFn: () =>
      listCategories({ type: 'artist', page: 1, pageSize: 100 }),
  });
  const categoryOptions = (categoriesQuery.data?.items ?? [])
    .filter((category) => category.status === 'ACTIVE')
    .map((category) => ({ label: category.name, value: category.id }));
  const categoryLabels = Object.fromEntries(
    categoryOptions.map((option) => [option.value, option.label]),
  );
  const reload = () => void actionRef.current?.reload();

  const columns: ProColumns<ArtistView>[] = [
    {
      title: '标准名或别名',
      dataIndex: 'name',
      render: (_, artist) => (
        <Space direction="vertical" size={0}>
          <Typography.Text strong>{artist.name}</Typography.Text>
          {artist.note && (
            <Typography.Text type="secondary" ellipsis>
              {artist.note}
            </Typography.Text>
          )}
        </Space>
      ),
    },
    {
      title: '类型',
      dataIndex: 'type',
      width: 130,
      search: false,
      renderText: (type) => artistTypeLabels[type] ?? type,
    },
    {
      title: '分组',
      dataIndex: 'categoryIds',
      search: false,
      render: (_, artist) => (
        <Space size={[4, 4]} wrap>
          {artist.categoryIds.map((id) => (
            <Tag key={id}>{categoryLabels[id] ?? `#${id}`}</Tag>
          ))}
        </Space>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 110,
      valueEnum: {
        ACTIVE: { text: '启用', status: 'Success' },
        DISABLED: { text: '停用', status: 'Default' },
      },
    },
    {
      title: '操作',
      valueType: 'option',
      width: 90,
      render: (_, artist) => [
        <EditArtistModal
          artist={artist}
          categoryOptions={categoryOptions}
          key="edit"
          reload={reload}
        />,
      ],
    },
  ];

  return (
    <PageContainer
      title="歌手管理"
      subTitle="标准名、别名和歌曲 artistLine 互不自动覆盖"
    >
      <ProTable<ArtistView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        search={{ labelWidth: 'auto' }}
        request={async (params) => {
          const response = await listArtists({
            query: params.name,
            status: params.status as ArtistStatus | undefined,
            page: params.current ?? 1,
            pageSize: params.pageSize ?? 20,
          });
          return { data: response.items, total: response.total, success: true };
        }}
        pagination={{ defaultPageSize: 20, showSizeChanger: true }}
        toolBarRender={() => [
          <CreateArtistModal
            categoryOptions={categoryOptions}
            key="create"
            reload={reload}
          />,
        ]}
      />
    </PageContainer>
  );
}
