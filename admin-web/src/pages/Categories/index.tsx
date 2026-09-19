import { PlusOutlined } from '@ant-design/icons';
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
import { App, Button } from 'antd';
import { useRef } from 'react';
import {
  createCategory,
  listCategories,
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
      title={category ? `编辑 ${category.name}` : '创建分类'}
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

export default function CategoriesPage() {
  const actionRef = useRef<ActionType | undefined>(undefined);
  const reload = () => void actionRef.current?.reload();
  const columns: ProColumns<CategoryView>[] = [
    { title: '名称', dataIndex: 'name' },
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
    { title: '备注', dataIndex: 'note', search: false, ellipsis: true },
    {
      title: '操作',
      valueType: 'option',
      width: 80,
      render: (_, category) => [
        <CategoryModal category={category} key="edit" reload={reload} />,
      ],
    },
  ];

  return (
    <PageContainer title="分类管理" subTitle="歌曲分类与歌手分组共享一套管理入口">
      <ProTable<CategoryView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        search={{ labelWidth: 'auto' }}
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
