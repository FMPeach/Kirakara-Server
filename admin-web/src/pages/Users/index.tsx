import { KeyOutlined, PlusOutlined } from '@ant-design/icons';
import {
  type ActionType,
  ModalForm,
  PageContainer,
  type ProColumns,
  ProFormSelect,
  ProFormText,
  ProTable,
} from '@ant-design/pro-components';
import { Alert, App, Button, Space, Tag } from 'antd';
import { useRef } from 'react';
import {
  BoundedHeading,
  BoundedText,
  BoundedTextStack,
} from '@/components/BoundedText';
import type { UserRole } from '@/features/auth/types';
import {
  createUser,
  type CreateUserInput,
  listUsers,
  resetUserPassword,
  type UpdateUserInput,
  updateUser,
  type UserStatus,
  type UserView,
} from '@/features/users/api';

const roleOptions: Array<{ label: string; value: UserRole }> = [
  { label: '投稿者', value: 'SUBMITTER' },
  { label: '审核者', value: 'REVIEWER' },
  { label: '管理员', value: 'ADMIN' },
];

const roleLabels: Record<UserRole, string> = {
  SUBMITTER: '投稿者',
  REVIEWER: '审核者',
  ADMIN: '管理员',
};

const roleColors: Record<UserRole, string> = {
  SUBMITTER: 'blue',
  REVIEWER: 'gold',
  ADMIN: 'red',
};

const statusOptions = [
  { label: '启用', value: 'ACTIVE' },
  { label: '停用', value: 'DISABLED' },
];

interface ReloadProps {
  reload: () => void;
}

function CreateUserModal({ reload }: ReloadProps) {
  const { message } = App.useApp();

  return (
    <ModalForm<CreateUserInput>
      title="创建用户"
      trigger={
        <Button icon={<PlusOutlined />} type="primary">
          创建用户
        </Button>
      }
      modalProps={{ destroyOnHidden: true }}
      onFinish={async (values) => {
        try {
          await createUser(values);
          message.success('用户已创建');
          reload();
          return true;
        } catch {
          message.error('创建失败，请检查用户名是否重复及输入是否有效');
          return false;
        }
      }}
    >
      <ProFormText
        label="用户名"
        name="username"
        rules={[
          { required: true, message: '请输入用户名' },
          { min: 3, max: 64 },
          {
            pattern: /^[A-Za-z0-9._-]+$/,
            message: '仅允许字母、数字、点、下划线和短横线',
          },
        ]}
      />
      <ProFormText
        label="显示名称"
        name="displayName"
        rules={[{ required: true, max: 100 }]}
      />
      <ProFormText.Password
        fieldProps={{ autoComplete: 'new-password' }}
        label="初始密码"
        name="password"
        rules={[{ required: true, min: 10, max: 256 }]}
      />
      <ProFormSelect<UserRole[]>
        fieldProps={{ mode: 'multiple' }}
        label="角色"
        name="roles"
        options={roleOptions}
        rules={[{ required: true, type: 'array', min: 1 }]}
      />
    </ModalForm>
  );
}

function EditUserModal({ user, reload }: { user: UserView } & ReloadProps) {
  const { message } = App.useApp();

  return (
    <ModalForm<UpdateUserInput>
      title={<BoundedHeading value={`编辑 ${user.username}`} />}
      trigger={<Button type="link">编辑权限</Button>}
      initialValues={{
        displayName: user.displayName,
        status: user.status,
        roles: user.roles,
      }}
      modalProps={{ destroyOnHidden: true }}
      onFinish={async (values) => {
        try {
          await updateUser(user.id, values);
          message.success('用户权限已更新');
          reload();
          return true;
        } catch {
          message.error('更新失败；系统必须至少保留一名启用的管理员');
          return false;
        }
      }}
    >
      <ProFormText
        label="显示名称"
        name="displayName"
        rules={[{ required: true, max: 100 }]}
      />
      <ProFormSelect<UserStatus>
        label="状态"
        name="status"
        options={statusOptions}
        rules={[{ required: true }]}
      />
      <ProFormSelect<UserRole[]>
        fieldProps={{ mode: 'multiple' }}
        label="角色"
        name="roles"
        options={roleOptions}
        rules={[{ required: true, type: 'array', min: 1 }]}
      />
    </ModalForm>
  );
}

function ResetPasswordModal({ user, reload }: { user: UserView } & ReloadProps) {
  const { message } = App.useApp();

  return (
    <ModalForm<{ password: string }>
      title={<BoundedHeading value={`重置 ${user.username} 的密码`} />}
      trigger={
        <Button icon={<KeyOutlined />} type="link">
          重置密码
        </Button>
      }
      modalProps={{ destroyOnHidden: true }}
      onFinish={async ({ password }) => {
        try {
          await resetUserPassword(user.id, password);
          message.success('密码已重置，该用户的现有会话已撤销');
          reload();
          return true;
        } catch {
          message.error('密码重置失败');
          return false;
        }
      }}
    >
      <Alert
        message="保存后会立即注销该用户的所有现有会话。"
        showIcon
        type="warning"
      />
      <ProFormText.Password
        fieldProps={{ autoComplete: 'new-password' }}
        label="新密码"
        name="password"
        rules={[{ required: true, min: 10, max: 256 }]}
      />
    </ModalForm>
  );
}

export default function UsersPage() {
  const actionRef = useRef<ActionType | undefined>(undefined);

  const reload = () => {
    void actionRef.current?.reload();
  };

  const columns: ProColumns<UserView>[] = [
    {
      title: '用户名或显示名称',
      dataIndex: 'username',
      width: 220,
      render: (_, record) => (
        <BoundedTextStack>
          <BoundedText strong value={record.username} />
          <BoundedText type="secondary" value={record.displayName} />
        </BoundedTextStack>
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
      title: '直接授予角色',
      dataIndex: 'roles',
      search: false,
      width: 220,
      render: (_, record) => (
        <Space size={[4, 4]} wrap>
          {record.roles.map((role) => (
            <Tag color={roleColors[role]} key={role}>
              {roleLabels[role]}
            </Tag>
          ))}
        </Space>
      ),
    },
    {
      title: '创建时间',
      dataIndex: 'createdAt',
      search: false,
      valueType: 'dateTime',
      width: 180,
    },
    {
      title: '操作',
      valueType: 'option',
      width: 210,
      render: (_, record) => [
        <EditUserModal key="edit" reload={reload} user={record} />,
        <ResetPasswordModal key="password" reload={reload} user={record} />,
      ],
    },
  ];

  return (
    <PageContainer title="用户与权限">
      <ProTable<UserView>
        actionRef={actionRef}
        columns={columns}
        rowKey="id"
        scroll={{ x: 960 }}
        search={{ labelWidth: 'auto' }}
        tableLayout="fixed"
        request={async (params) => {
          const response = await listUsers({
            query: params.username,
            status: params.status as UserStatus | undefined,
            page: params.current ?? 1,
            pageSize: params.pageSize ?? 20,
          });
          return {
            data: response.items,
            total: response.total,
            success: true,
          };
        }}
        pagination={{ defaultPageSize: 20, showSizeChanger: true }}
        toolBarRender={() => [
          <CreateUserModal key="create" reload={reload} />,
        ]}
      />
    </PageContainer>
  );
}
