import {
  CloudServerOutlined,
  FolderOpenOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons';
import {
  PageContainer,
  ProCard,
  ProForm,
  ProFormRadio,
  ProFormSwitch,
  ProFormText,
} from '@ant-design/pro-components';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, App, Result, Space, Spin, Tag, Typography } from 'antd';
import { BoundedText } from '@/components/BoundedText';
import {
  type StorageSettingsInput,
  storageSettingsQueryOptions,
  updateStorageSettings,
} from '@/features/storage/api';

export default function StorageSettingsPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const settingsQuery = useQuery(storageSettingsQueryOptions());
  const updateMutation = useMutation({ mutationFn: updateStorageSettings });

  if (settingsQuery.isPending) {
    return (
      <PageContainer title="资源存储设置">
        <Spin size="large" />
      </PageContainer>
    );
  }
  if (settingsQuery.isError) {
    return (
      <PageContainer title="资源存储设置">
        <Result status="error" title="无法读取存储设置" />
      </PageContainer>
    );
  }

  const settings = settingsQuery.data;

  return (
    <PageContainer title="资源存储设置">
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        <Alert
          type={settings.activeReady ? 'success' : 'warning'}
          showIcon
          title={settings.activeReady ? '当前存储已就绪' : '当前存储尚未就绪'}
          description={settings.issues.length > 0
            ? <BoundedText value={settings.issues.join('；')} />
            : undefined}
        />
        <ProForm<StorageSettingsInput>
          key={settings.updatedAt ?? 'storage-settings'}
          initialValues={{
            activeMode: settings.activeMode,
            publicBaseUri: settings.publicBaseUri,
            localPublicBaseUri: settings.localPublicBaseUri,
            s3Endpoint: settings.s3Endpoint,
            s3Region: settings.s3Region,
            s3Bucket: settings.s3Bucket,
            s3KeyPrefix: settings.s3KeyPrefix,
            s3PublicBaseUri: settings.s3PublicBaseUri,
            s3PathStyle: settings.s3PathStyle,
          }}
          submitter={{
            searchConfig: { submitText: '保存存储设置', resetText: '恢复表单' },
            submitButtonProps: { loading: updateMutation.isPending },
          }}
          onFinish={async (values) => {
            try {
              const saved = await updateMutation.mutateAsync(values);
              queryClient.setQueryData(['storage-settings'], saved);
              await queryClient.invalidateQueries({ queryKey: ['storage-status'] });
              message.success(`投稿默认存储已设为 ${saved.activeMode}`);
              return true;
            } catch {
              message.error('保存失败；启用 S3 前必须填完连接信息并配置服务器凭据');
              return false;
            }
          }}
        >
          <ProCard
            title="默认上传目标"
            extra={settings.activeReady
              ? <Tag color="success">可用</Tag>
              : <Tag color="warning">配置不完整</Tag>}
            variant="outlined"
          >
            <ProFormRadio.Group
              name="activeMode"
              label="新投稿资源默认存储"
              options={[
                {
                  label: '本机服务器（LOCAL）',
                  value: 'LOCAL',
                },
                {
                  label: 'S3 兼容对象存储（B2 等）',
                  value: 'S3',
                },
              ]}
              rules={[{ required: true }]}
            />
          </ProCard>

          <ProCard
            title={<Space><FolderOpenOutlined />本机服务器</Space>}
            variant="outlined"
          >
            <Typography.Paragraph>
              文件目录：<BoundedText code value={settings.localRoot} />
            </Typography.Paragraph>
            <ProFormText
              name="publicBaseUri"
              label="Base URL"
              placeholder="https://song.kirakara.moe/"
              rules={[{ required: true, max: 1000, type: 'url' }]}
            />
            <ProFormText
              name="localPublicBaseUri"
              label="本机服务器访问前缀"
              placeholder="/media/"
              rules={[{ required: true, max: 1000 }]}
            />
          </ProCard>

          <ProCard
            title={<Space><CloudServerOutlined />S3 兼容对象存储</Space>}
            extra={settings.s3CredentialsConfigured
              ? <Tag color="success" icon={<SafetyCertificateOutlined />}>服务器凭据已配置</Tag>
              : <Tag color="default">服务器凭据未配置</Tag>}
            variant="outlined"
          >
            <ProFormText
              name="s3Endpoint"
              label="S3 Endpoint"
              placeholder="https://s3.<region>.backblazeb2.com"
              rules={[{ max: 1000 }]}
            />
            <ProFormText
              name="s3Region"
              label="Region"
              placeholder="由对象存储提供商给出"
              rules={[{ max: 64 }]}
            />
            <ProFormText
              name="s3Bucket"
              label="Bucket"
              placeholder="购买或创建后填写"
              rules={[{ max: 255 }]}
            />
            <ProFormText
              name="s3KeyPrefix"
              label="对象 Key 前缀"
              placeholder="例如 incoming"
              rules={[{ max: 500 }]}
            />
            <ProFormText
              name="s3PublicBaseUri"
              label="公开访问前缀"
              placeholder="部署 Cloudflare/CDN 后填写公开地址"
              rules={[{ max: 1000 }]}
            />
            <ProFormSwitch
              name="s3PathStyle"
              label="使用 Path-style 寻址"
            />
          </ProCard>
        </ProForm>
      </Space>
    </PageContainer>
  );
}
