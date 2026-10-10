import { DeleteOutlined, MergeOutlined, PlusOutlined } from '@ant-design/icons';
import {
  type ActionType,
  ModalForm,
  PageContainer,
  type ProColumns,
  ProFormDigit,
  ProFormSelect,
  ProFormText,
  ProFormTextArea,
  ProTable,
} from '@ant-design/pro-components';
import { App, Button, Descriptions } from 'antd';
import { useRef } from 'react';
import { BoundedHeading, BoundedText } from '@/components/BoundedText';
import {
  createCategory,
  deleteCategory,
  listCategories,
  mergeCategory,
  previewCategoryDelete,
  previewCategoryMerge,
  type CategoryMutationInput,
  type CategoryType,
  type CategoryView,
  updateCategory,
} from '@/features/categories/api';

const typeOptions = [
  { label: '歌曲分类', value: 'song' },
  { label: '歌手分组', value: 'artist' },
];

const statusOptions = [
  { label: '启用', value: 'ACTIVE' },
  { label: '停用', value: 'DISABLED' },
];

function CategoryFields() {
  return (
    <>
      <ProFormSelect
        label="用途"
        name="type"
        options={typeOptions}
        rules={[{ required: true }]}
      />
      <ProFormText
        label="名称"
        name="name"
        rules={[{ required: true, max: 200 }]}
      />
      <ProFormDigit
        label="排序"
        name="order"
        min={0}
        fieldProps={{ precision: 0 }}
        rules={[{ required: true }]}
      />
      <ProFormSelect
        label="状态"
        name="status"
        options={statusOptions}
        rules={[{ required: true }]}
      />
      <ProFormTextArea label="备注" name="note" rules={[{ max: 2000 }]} />
    </>
  );
}

function CategoryModal({
  category,
  reload,
}: {
  category?: CategoryView;
  reload: () => void;
}) {
  const { message } = App.useApp();
  return (
    <ModalForm<CategoryMutationInput>
      title={<BoundedHeading value={category ? `编辑 ${category.name}` : '创建分类'} />}
      trigger={
        category ? (
          <Button type="link">编辑</Button>
        ) : (
          <Button icon={<PlusOutlined />} type="primary">
            创建分类
          </Button>
        )
      }
      initialValues={category ?? { type: 'song', order: 0, status: 'ACTIVE' }}
      modalProps={{ destroyOnHidden: true }}
      onFinish={async (values) => {
        try {
          if (category) {
            await updateCategory(category.id, values);
          } else {
            await createCategory(values);
          }
          message.success(category ? '分类已更新' : '分类已创建');
          reload();
          return true;
        } catch {
          message.error('保存失败；同用途名称不能重复，已使用分类不能切换用途');
          return false;
        }
      }}
    >
      <CategoryFields />
    </ModalForm>
  );
}

function MergeCategoryModal({
  source,
  reload,
}: {
  source: CategoryView;
  reload: () => void;
}) {
  const { message, modal } = App.useApp();
  return (
    <ModalForm<{ targetId: string }>
      title={<BoundedHeading value={`合并分类 ${source.name}`} />}
      trigger={
        <Button danger icon={<MergeOutlined />} type="link">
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
          const preview = await previewCategoryMerge(source.id, targetId);
          const confirmed = await new Promise<boolean>((resolve) => {
            modal.confirm({
              title: (
                <BoundedHeading
                  value={`确认将“${preview.source.name}”合并到“${preview.target.name}”？`}
                />
              ),
              icon: <MergeOutlined />,
              width: 620,
              content: (
                <Descriptions
                  bordered
                  column={2}
                  items={[
                    { key: 'source', label: '源分类曲库关联', children: preview.sourceUsageCount },
                    { key: 'target', label: '目标分类曲库关联', children: preview.targetUsageCount },
                    { key: 'overlap', label: '重复曲库关联', children: preview.overlappingUsageCount },
                    { key: 'moved', label: '实际迁移曲库关联', children: preview.movedUsageCount },
                    { key: 'source-submission', label: '源分类投稿关联', children: preview.sourceSubmissionCount },
                    { key: 'target-submission', label: '目标分类投稿关联', children: preview.targetSubmissionCount },
                    { key: 'overlap-submission', label: '重复投稿关联', children: preview.overlappingSubmissionCount },
                    { key: 'moved-submission', label: '实际迁移投稿关联', children: preview.movedSubmissionCount },
                  ]}
                  size="small"
                />
              ),
              okText: '再次确认并合并',
              okButtonProps: { danger: true },
              cancelText: '取消',
              onOk: async () => {
                await mergeCategory(source.id, targetId);
                resolve(true);
              },
              onCancel: () => resolve(false),
            });
          });
          if (confirmed) {
            message.success('分类已合并，关联已去重迁移');
            reload();
          }
          return confirmed;
        } catch {
          message.error('合并失败，目标必须是同用途的启用分类');
          return false;
        }
      }}
    >
      <ProFormSelect
        label="目标分类"
        name="targetId"
        showSearch
        debounceTime={300}
        request={async ({ keyWords }) => {
          const response = await listCategories({
            query: keyWords?.trim() || undefined,
            type: source.type,
            page: 1,
            pageSize: 100,
          });
          return response.items
            .filter((category) =>
              category.status === 'ACTIVE' && category.id !== source.id)
            .map((category) => ({ label: category.name, value: category.id }));
        }}
        rules={[{ required: true, message: '请选择目标分类' }]}
      />
    </ModalForm>
  );
}

function DeleteCategoryButton({
  category,
  reload,
}: {
  category: CategoryView;
  reload: () => void;
}) {
  const { message, modal } = App.useApp();

  const previewAndConfirm = async () => {
    try {
      const preview = await previewCategoryDelete(category.id);
      modal.confirm({
        title: <BoundedHeading value={`删除“${preview.category.name}”？`} />,
        icon: <DeleteOutlined />,
        width: 520,
        content: (
          <Descriptions
            bordered
            column={1}
            items={[
              {
                key: 'catalog',
                label: preview.category.type === 'song'
                  ? '解除歌曲关联'
                  : '解除歌手关联',
                children: preview.usageCount,
              },
              {
                key: 'submissions',
                label: '解除投稿关联',
                children: preview.submissionCount,
              },
            ]}
            size="small"
          />
        ),
        okText: '解绑并删除',
        okButtonProps: { danger: true },
        cancelText: '取消',
        onOk: async () => {
          await deleteCategory(category.id);
          reload();
          message.success('分类已删除');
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

export default function CategoriesPage() {
  const actionRef = useRef<ActionType | undefined>(undefined);
  const reload = () => void actionRef.current?.reload();
  const columns: ProColumns<CategoryView>[] = [
    {
      title: '名称',
      dataIndex: 'name',
      width: 240,
      render: (_, category) => <BoundedText strong value={category.name} />,
    },
    {
      title: '用途',
      dataIndex: 'type',
      width: 130,
      valueEnum: {
        song: { text: '歌曲分类' },
        artist: { text: '歌手分组' },
      },
    },
    { title: '排序', dataIndex: 'order', search: false, width: 90 },
    { title: '使用数', dataIndex: 'usageCount', search: false, width: 100 },
    {
      title: '状态',
      dataIndex: 'status',
      search: false,
      width: 110,
      valueEnum: {
        ACTIVE: { text: '启用', status: 'Success' },
        DISABLED: { text: '停用', status: 'Default' },
      },
    },
    {
      title: '备注',
      dataIndex: 'note',
      search: false,
      width: 300,
      render: (_, category) => <BoundedText value={category.note} />,
    },
    {
      title: '操作',
      valueType: 'option',
      width: 220,
      render: (_, category) => [
        <CategoryModal category={category} key="edit" reload={reload} />,
        <MergeCategoryModal key="merge" reload={reload} source={category} />,
        <DeleteCategoryButton category={category} key="delete" reload={reload} />,
      ],
    },
  ];

  return (
    <PageContainer title="分类管理">
      <ProTable<CategoryView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        scroll={{ x: 1190 }}
        search={{ labelWidth: 'auto' }}
        tableLayout="fixed"
        request={async (params) => {
          const response = await listCategories({
            query: params.name,
            type: params.type as CategoryType | undefined,
            page: params.current ?? 1,
            pageSize: params.pageSize ?? 20,
          });
          return { data: response.items, total: response.total, success: true };
        }}
        pagination={{ defaultPageSize: 20, showSizeChanger: true }}
        toolBarRender={() => [<CategoryModal key="create" reload={reload} />]}
      />
    </PageContainer>
  );
}
