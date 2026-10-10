import { DeleteOutlined, MergeOutlined, PlusOutlined } from '@ant-design/icons';
import {
  type ActionType,
  ModalForm,
  PageContainer,
  type ProColumns,
  ProFormList,
  ProFormSelect,
  ProFormText,
  ProTable,
} from '@ant-design/pro-components';
import { App, Button, Descriptions, Tag } from 'antd';
import { useRef } from 'react';
import {
  BoundedHeading,
  BoundedText,
  BoundedTextStack,
} from '@/components/BoundedText';
import {
  createTag,
  deleteTag,
  getTag,
  listTags,
  mergeTag,
  previewTagDelete,
  previewTagMerge,
  suggestTags,
  type TagMutationInput,
  type TagStatus,
  type TagView,
  updateTag,
} from '@/features/tags/api';

const editableStatusOptions = [
  { label: '启用', value: 'ACTIVE' },
  { label: '待审核', value: 'PENDING' },
  { label: '停用', value: 'DISABLED' },
];

const statusLabels: Record<TagStatus, string> = {
  ACTIVE: '启用',
  PENDING: '待审核',
  MERGED: '已合并',
  DISABLED: '停用',
};

function TagFields() {
  return (
    <>
      <ProFormText
        label="标准名"
        name="name"
        rules={[{ required: true, max: 100 }]}
      />
      <ProFormSelect
        label="状态"
        name="status"
        options={editableStatusOptions}
        rules={[{ required: true }]}
      />
      <ProFormList
        name="aliases"
        label="别名"
        creatorButtonProps={{ creatorButtonText: '添加别名' }}
        copyIconProps={false}
      >
        <ProFormText
          label="别名"
          name="alias"
          rules={[{ required: true, max: 100 }]}
        />
      </ProFormList>
    </>
  );
}

function TagEditor({ tag, reload }: { tag?: TagView; reload: () => void }) {
  const { message } = App.useApp();
  return (
    <ModalForm<TagMutationInput>
      title={<BoundedHeading value={tag ? `编辑 ${tag.name}` : '创建标签'} />}
      trigger={
        tag ? (
          <Button type="link">编辑</Button>
        ) : (
          <Button icon={<PlusOutlined />} type="primary">
            创建标签
          </Button>
        )
      }
      request={tag
        ? async () => {
            const detail = await getTag(tag.id);
            if (detail.tag.status === 'MERGED') {
              throw new Error('已合并标签不能编辑');
            }
            return {
              name: detail.tag.name,
              status: detail.tag.status,
              aliases: detail.aliases.map(({ alias }) => ({ alias })),
            };
          }
        : undefined}
      initialValues={tag ? undefined : { status: 'ACTIVE', aliases: [] }}
      modalProps={{ destroyOnHidden: true }}
      onFinish={async (values) => {
        try {
          const input = { ...values, aliases: values.aliases ?? [] };
          if (tag) {
            await updateTag(tag.id, input);
          } else {
            await createTag(input);
          }
          message.success(tag ? '标签已更新' : '标签已创建');
          reload();
          return true;
        } catch {
          message.error('保存失败；标准名和别名不能与现有标签重复');
          return false;
        }
      }}
    >
      <TagFields />
    </ModalForm>
  );
}

function MergeTagModal({ source, reload }: { source: TagView; reload: () => void }) {
  const { message, modal } = App.useApp();
  return (
    <ModalForm<{ targetId: string }>
      title={<BoundedHeading value={`合并标签 ${source.name}`} />}
      trigger={
        <Button icon={<MergeOutlined />} type="link" danger>
          合并
        </Button>
      }
      modalProps={{ destroyOnHidden: true }}
      submitter={{ searchConfig: { submitText: '预览影响' } }}
      onFinish={async ({ targetId }) => {
        if (targetId === source.id) {
          message.warning('不能合并到自身');
          return false;
        }
        try {
          const preview = await previewTagMerge(source.id, targetId);
          const confirmed = await new Promise<boolean>((resolve) => {
            modal.confirm({
              title: (
                <BoundedHeading
                  value={`确认将“${preview.source.name}”合并到“${preview.target.name}”？`}
                />
              ),
              icon: <MergeOutlined />,
              width: 560,
              content: (
                <Descriptions
                  bordered
                  column={2}
                  items={[
                    { key: 'source', label: '源标签歌曲', children: preview.sourceSongCount },
                    { key: 'target', label: '目标标签歌曲', children: preview.targetSongCount },
                    { key: 'overlap', label: '重复关联', children: preview.overlappingSongCount },
                    { key: 'moved', label: '实际迁移', children: preview.movedSongCount },
                  ]}
                  size="small"
                />
              ),
              okText: '再次确认并合并',
              okButtonProps: { danger: true },
              cancelText: '取消',
              onOk: async () => {
                await mergeTag(source.id, targetId);
                resolve(true);
              },
              onCancel: () => resolve(false),
            });
          });
          if (confirmed) {
            message.success('标签已合并，歌曲关联已去重迁移');
            reload();
          }
          return confirmed;
        } catch {
          message.error('合并失败，目标必须是启用标签');
          return false;
        }
      }}
    >
      <ProFormSelect
        label="目标标签"
        name="targetId"
        showSearch
        debounceTime={300}
        request={async ({ keyWords }) => {
          if (keyWords?.trim()) {
            return (await suggestTags(keyWords, 20))
              .filter((tag) => tag.status === 'ACTIVE' && tag.id !== source.id)
              .map((tag) => ({ label: tag.name, value: tag.id }));
          }
          const response = await listTags({ status: 'ACTIVE', page: 1, pageSize: 100 });
          return response.items
            .filter((tag) => tag.id !== source.id)
            .map((tag) => ({ label: tag.name, value: tag.id }));
        }}
        rules={[{ required: true, message: '请选择目标标签' }]}
      />
    </ModalForm>
  );
}

function DeleteTagButton({ tag, reload }: { tag: TagView; reload: () => void }) {
  const { message, modal } = App.useApp();

  const previewAndConfirm = async () => {
    try {
      const preview = await previewTagDelete(tag.id);
      if (preview.mergedSourceCount > 0) {
        modal.warning({
          title: <BoundedHeading value={`不能删除“${preview.tag.name}”`} />,
          content: `仍有 ${preview.mergedSourceCount} 个已合并标签指向它，请先处理这些标签。`,
          okText: '知道了',
        });
        return;
      }
      modal.confirm({
        title: <BoundedHeading value={`删除“${preview.tag.name}”？`} />,
        icon: <DeleteOutlined />,
        width: 520,
        content: (
          <Descriptions
            bordered
            column={1}
            items={[
              { key: 'songs', label: '解除歌曲关联', children: preview.songCount },
              { key: 'submissions', label: '解除投稿关联', children: preview.submissionCount },
            ]}
            size="small"
          />
        ),
        okText: '解绑并删除',
        okButtonProps: { danger: true },
        cancelText: '取消',
        onOk: async () => {
          await deleteTag(tag.id);
          reload();
          message.success('标签已删除');
        },
      });
    } catch {
      message.error('无法读取删除影响，请刷新后重试');
    }
  };

  return (
    <Button
      danger
      icon={<DeleteOutlined />}
      type="link"
      onClick={() => void previewAndConfirm()}
    >
      删除
    </Button>
  );
}

export default function TagsPage() {
  const actionRef = useRef<ActionType | undefined>(undefined);
  const reload = () => void actionRef.current?.reload();
  const columns: ProColumns<TagView>[] = [
    {
      title: '标准名或别名',
      dataIndex: 'name',
      width: 320,
      render: (_, tag) => (
        <BoundedTextStack>
          <BoundedText strong value={tag.name} />
          {tag.mergedIntoName && (
            <BoundedText type="secondary" value={`已合并至 ${tag.mergedIntoName}`} />
          )}
        </BoundedTextStack>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 120,
      valueEnum: {
        ACTIVE: { text: '启用', status: 'Success' },
        PENDING: { text: '待审核', status: 'Warning' },
        MERGED: { text: '已合并', status: 'Processing' },
        DISABLED: { text: '停用', status: 'Default' },
      },
    },
    {
      title: '歌曲数',
      dataIndex: 'usageCount',
      search: false,
      width: 100,
    },
    {
      title: '说明',
      search: false,
      width: 120,
      render: (_, tag) => (
        <Tag>{statusLabels[tag.status]}</Tag>
      ),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 220,
      render: (_, tag) =>
        tag.status === 'MERGED'
          ? [<DeleteTagButton key="delete" reload={reload} tag={tag} />]
          : [
              <TagEditor key="edit" reload={reload} tag={tag} />,
              <MergeTagModal key="merge" reload={reload} source={tag} />,
              <DeleteTagButton key="delete" reload={reload} tag={tag} />,
            ],
    },
  ];

  return (
    <PageContainer title="标签管理">
      <ProTable<TagView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        scroll={{ x: 880 }}
        search={{ labelWidth: 'auto' }}
        tableLayout="fixed"
        request={async (params) => {
          const response = await listTags({
            query: params.name,
            status: params.status as TagStatus | undefined,
            page: params.current ?? 1,
            pageSize: params.pageSize ?? 20,
          });
          return { data: response.items, total: response.total, success: true };
        }}
        pagination={{ defaultPageSize: 20, showSizeChanger: true }}
        toolBarRender={() => [<TagEditor key="create" reload={reload} />]}
      />
    </PageContainer>
  );
}
