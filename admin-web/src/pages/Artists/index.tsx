import { DeleteOutlined, PlusOutlined } from '@ant-design/icons';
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
import { history, Link } from '@umijs/max';
import { App, Button, Drawer, Space, Tag } from 'antd';
import { useRef, useState } from 'react';
import {
  BoundedHeading,
  BoundedTag,
  BoundedTagList,
  BoundedText,
  BoundedTextStack,
} from '@/components/BoundedText';
import { apiErrorMessage } from '@/features/api/errors';
import {
  createArtist,
  deleteArtist,
  getArtist,
  getArtistDeletePreview,
  listArtists,
  listArtistSongReferences,
  type ArtistMutationInput,
  type ArtistSongReferenceView,
  type ArtistStatus,
  type ArtistView,
  updateArtist,
} from '@/features/artists/api';
import { artistTypeLabels, artistTypeOptions } from '@/features/artists/options';
import { listCategories } from '@/features/categories/api';
import { beginSongEdit } from '@/features/submissions/api';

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
        fieldProps={{ maxTagTextLength: 40, mode: 'multiple' }}
        label="歌手分组"
        name="categoryIds"
        options={categoryOptions}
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
      title={<BoundedHeading value={`编辑 ${artist.name}`} />}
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

function ArtistReferencesDrawer({
  artist,
  openingSongId,
  onClose,
  onOpenSong,
}: {
  artist?: ArtistView;
  openingSongId?: string;
  onClose: () => void;
  onOpenSong: (songId: string) => void;
}) {
  const columns: ProColumns<ArtistSongReferenceView>[] = [
    {
      title: '歌曲',
      dataIndex: 'title',
      width: 360,
      render: (_, song) => (
        <BoundedTextStack>
          <Button
            loading={openingSongId === song.id}
            style={{
              display: 'block',
              fontWeight: 600,
              height: 'auto',
              maxWidth: '100%',
              overflow: 'hidden',
              padding: 0,
              textAlign: 'left',
              textOverflow: 'ellipsis',
              whiteSpace: 'nowrap',
              width: '100%',
            }}
            title={song.title}
            type="link"
            onClick={() => onOpenSong(song.id)}
          >
            {song.title}
          </Button>
          <BoundedText type="secondary" value={song.artistLine} />
        </BoundedTextStack>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 110,
    },
    {
      title: '关联位置',
      search: false,
      width: 260,
      render: (_, song) => (
        <Space size={[4, 4]} wrap>
          {song.primaryArtist && <Tag color="blue">主歌手</Tag>}
          {song.relatedArtist && <Tag color="purple">歌手关联</Tag>}
          {song.credited && <Tag color="cyan">制作人员</Tag>}
        </Space>
      ),
    },
  ];

  return (
    <Drawer
      destroyOnHidden
      open={Boolean(artist)}
      onClose={onClose}
      title={<BoundedHeading value={artist ? `${artist.name} · 绑定歌曲` : '绑定歌曲'} />}
      width="min(820px, 92vw)"
    >
      {artist && (
        <ProTable<ArtistSongReferenceView>
          columns={columns}
          rowKey="id"
          scroll={{ x: 730 }}
          search={false}
          options={false}
          tableLayout="fixed"
          request={async (params) => {
            const response = await listArtistSongReferences(
              artist.id,
              params.current ?? 1,
              params.pageSize ?? 20,
            );
            return { data: response.items, total: response.total, success: true };
          }}
          pagination={{ defaultPageSize: 20, showSizeChanger: true }}
        />
      )}
    </Drawer>
  );
}

export default function ArtistsPage() {
  const { message, modal } = App.useApp();
  const actionRef = useRef<ActionType | undefined>(undefined);
  const [referenceArtist, setReferenceArtist] = useState<ArtistView>();
  const [deletingArtistId, setDeletingArtistId] = useState<string>();
  const [openingSongId, setOpeningSongId] = useState<string>();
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

  const openSongEdit = async (songId: string) => {
    setOpeningSongId(songId);
    try {
      const detail = await beginSongEdit(songId);
      history.push(`/submissions/${detail.submission.id}`);
    } catch (error) {
      message.error(apiErrorMessage(error, '无法打开歌曲编辑，请重试'));
    } finally {
      setOpeningSongId(undefined);
    }
  };

  const tryDeleteArtist = async (artist: ArtistView) => {
    setDeletingArtistId(artist.id);
    try {
      const preview = await getArtistDeletePreview(artist.id);
      if (!preview.deletable) {
        modal.confirm({
          title: <BoundedHeading value={`暂时不能删除“${artist.name}”`} />,
          content: `当前还有 ${preview.songCount} 首歌曲绑定了这个歌手，请先解除关联。`,
          okText: '查看详情',
          cancelText: '关闭',
          onOk: () => setReferenceArtist(artist),
        });
        return;
      }
      modal.confirm({
        title: <BoundedHeading value={`删除“${artist.name}”？`} />,
        content: '歌手没有歌曲引用。删除时会解除投稿历史中的结构化关联，但不会改写歌曲或投稿的外显歌手文本。',
        okText: '确认删除',
        okButtonProps: { danger: true },
        onOk: async () => {
          await deleteArtist(artist.id);
          reload();
          message.success('歌手已删除');
        },
      });
    } catch {
      message.error('无法检查歌手引用，请刷新后重试');
    } finally {
      setDeletingArtistId(undefined);
    }
  };

  const columns: ProColumns<ArtistView>[] = [
    {
      title: '标准名或别名',
      dataIndex: 'name',
      width: 480,
      render: (_, artist) => (
        <BoundedTextStack>
          <BoundedText strong value={artist.name} />
          {artist.note && <BoundedText type="secondary" value={artist.note} />}
        </BoundedTextStack>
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
      width: 260,
      render: (_, artist) => (
        <BoundedTagList>
          {artist.categoryIds.map((id) => (
            <BoundedTag key={id} text={categoryLabels[id] ?? `#${id}`} />
          ))}
        </BoundedTagList>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 110,
      valueEnum: {
        ACTIVE: { text: '启用', status: 'Success' },
        PENDING: { text: '待审核', status: 'Warning' },
        DISABLED: { text: '停用', status: 'Default' },
      },
    },
    {
      title: '操作',
      valueType: 'option',
      width: 180,
      render: (_, artist) => artist.status === 'PENDING'
        ? [
            <Link key="review" to="/reviews/artists">前往审核</Link>,
            <Button
              danger
              icon={<DeleteOutlined />}
              key="delete"
              loading={deletingArtistId === artist.id}
              type="link"
              onClick={() => void tryDeleteArtist(artist)}
            >
              删除
            </Button>,
          ]
        : [
            <EditArtistModal
              artist={artist}
              categoryOptions={categoryOptions}
              key="edit"
              reload={reload}
            />,
            <Button
              danger
              icon={<DeleteOutlined />}
              key="delete"
              loading={deletingArtistId === artist.id}
              type="link"
              onClick={() => void tryDeleteArtist(artist)}
            >
              删除
            </Button>,
          ],
    },
  ];

  return (
    <PageContainer title="歌手管理">
      <ProTable<ArtistView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        scroll={{ x: 1160 }}
        search={{ labelWidth: 'auto' }}
        tableLayout="fixed"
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
      <ArtistReferencesDrawer
        artist={referenceArtist}
        openingSongId={openingSongId}
        onClose={() => setReferenceArtist(undefined)}
        onOpenSong={(songId) => void openSongEdit(songId)}
      />
    </PageContainer>
  );
}
