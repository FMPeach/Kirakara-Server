import {
  CloudUploadOutlined,
  LinkOutlined,
} from '@ant-design/icons';
import {
  ModalForm,
  ProCard,
  ProFormSelect,
  ProFormText,
} from '@ant-design/pro-components';
import { useQuery } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Descriptions,
  Progress,
  Space,
  Tag,
  Typography,
  Upload,
} from 'antd';
import { useState } from 'react';
import {
  type AssetType,
  registerExternalResource,
  uploadSubmissionResource,
} from '@/features/assets/api';
import { storageStatusQueryOptions } from '@/features/storage/api';
import type { SubmissionDetailView } from '@/features/submissions/api';

const assetTypes: AssetType[] = ['video', 'vocal', 'inst', 'cover', 'krl'];

const assetLabels: Record<AssetType, string> = {
  video: '纯画面视频',
  vocal: '原唱音频',
  inst: '伴奏音频',
  cover: '封面（可选）',
  krl: 'KRL 歌词与渲染配置',
};

const acceptTypes: Record<AssetType, string> = {
  video: 'video/*',
  vocal: 'audio/*',
  inst: 'audio/*',
  cover: 'image/*',
  krl: '.krl,.json,application/json,text/plain,application/octet-stream',
};

interface ExternalFormValues {
  assetType: AssetType;
  uri: string;
  originalFilename: string;
}

interface Props {
  submissionId: string;
  detail: SubmissionDetailView;
  editable: boolean;
  onChanged: () => Promise<void>;
}

function isAssetType(value: string): value is AssetType {
  return assetTypes.includes(value as AssetType);
}

function formatSize(size: number): string {
  if (size < 1024) {
    return `${size} B`;
  }
  if (size < 1024 * 1024) {
    return `${(size / 1024).toFixed(1)} KiB`;
  }
  if (size < 1024 * 1024 * 1024) {
    return `${(size / 1024 / 1024).toFixed(1)} MiB`;
  }
  return `${(size / 1024 / 1024 / 1024).toFixed(2)} GiB`;
}

export default function SubmissionResourcePanel({
  submissionId,
  detail,
  editable,
  onChanged,
}: Props) {
  const { message } = App.useApp();
  const storageQuery = useQuery(storageStatusQueryOptions());
  const storageReady = storageQuery.data?.ready === true;
  const [uploading, setUploading] = useState<AssetType>();
  const [progress, setProgress] = useState(0);
  const resources = new Map(
    detail.files
      .filter((resource) => isAssetType(resource.type))
      .map((resource) => [resource.type as AssetType, resource]),
  );

  const upload = async (type: AssetType, file: File) => {
    setUploading(type);
    setProgress(0);
    try {
      await uploadSubmissionResource(
        submissionId,
        type,
        file,
        setProgress,
      );
      await onChanged();
      message.success(`${assetLabels[type]}已上传并登记`);
    } catch (error) {
      message.error(error instanceof Error ? error.message : '资源上传失败');
    } finally {
      setUploading(undefined);
      setProgress(0);
    }
  };

  return (
    <ProCard
      title="投稿资源"
      subTitle="资源字节不进入 PostgreSQL；数据库只保存可审核的元数据和位置"
      variant="outlined"
    >
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        <Alert
          type={storageReady ? 'info' : 'warning'}
          showIcon
          title={storageQuery.isError
            ? '无法读取默认上传目标'
            : storageQuery.data
              ? `当前默认上传目标：${storageQuery.data.activeMode}`
              : '正在读取默认上传目标'}
          description={storageQuery.isError
            ? '上传已暂时禁用，请刷新后重试。'
            : storageQuery.data?.issues.length
              ? storageQuery.data.issues.join('；')
              : storageQuery.data?.activeMode === 'S3'
                ? '浏览器将直接 PUT 到对象存储，大文件不会经过 Java；确认时 Java 只执行 HEAD 检查并登记。'
                : '本机模式由 Java 流式写入配置目录并计算可信 SHA-256，适合开发或自托管。'}
        />
        <Alert
          type="warning"
          showIcon
          title="主 Java 服务不做媒体转码"
          description="独立 Worker 尚未接入时，请上传已经符合发布要求的纯画面 video、vocal、inst 与 KRL。cover 为可选资源。"
        />

        {assetTypes.map((type) => {
          const resource = resources.get(type);
          const busy = uploading === type;
          return (
            <ProCard key={type} variant="outlined" size="small">
              <Descriptions
                column={{ xs: 1, sm: 1, md: 2 }}
                items={[
                  {
                    key: 'type',
                    label: assetLabels[type],
                    children: resource
                      ? <Tag color={resource.state === 'READY' ? 'success' : 'processing'}>{resource.state}</Tag>
                      : <Tag>未登记</Tag>,
                  },
                  {
                    key: 'file',
                    label: '文件',
                    children: resource
                      ? `${resource.originalFilename} · ${formatSize(resource.size)}`
                      : '—',
                  },
                  {
                    key: 'provider',
                    label: '位置',
                    children: resource
                      ? <Typography.Text copyable={{ text: resource.uri }}>{resource.provider} · {resource.uri}</Typography.Text>
                      : '—',
                  },
                  {
                    key: 'hash',
                    label: 'SHA-256',
                    children: resource?.sha256
                      ? <Typography.Text code>{resource.sha256}</Typography.Text>
                      : <Typography.Text type="secondary">未知或未可信验证，保持为空</Typography.Text>,
                  },
                ]}
              />
              {editable && (
                <Space style={{ marginTop: 12 }} wrap>
                  <Upload
                    accept={acceptTypes[type]}
                    disabled={Boolean(uploading) || !storageReady}
                    maxCount={1}
                    showUploadList={false}
                    beforeUpload={(file) => {
                      void upload(type, file);
                      return Upload.LIST_IGNORE;
                    }}
                  >
                    <Button
                      icon={<CloudUploadOutlined />}
                      loading={busy}
                      disabled={Boolean(uploading) || !storageReady}
                    >
                      {resource ? '上传并替换草稿资源' : '选择文件上传'}
                    </Button>
                  </Upload>
                  {busy && <Progress percent={progress} size="small" style={{ width: 180 }} />}
                </Space>
              )}
            </ProCard>
          );
        })}

        {editable && (
          <ModalForm<ExternalFormValues>
            title="登记外部 HTTP 资源"
            trigger={<Button icon={<LinkOutlined />}>登记已有 HTTP/CDN 地址</Button>}
            modalProps={{ destroyOnHidden: true }}
            initialValues={{ assetType: 'video' }}
            onFinish={async (values) => {
              try {
                await registerExternalResource({ submissionId, ...values });
                await onChanged();
                message.success('外部资源已通过 HEAD 检查并登记');
                return true;
              } catch {
                message.error('登记失败；地址必须公开可访问、返回 Content-Length，且不能指向内网');
                return false;
              }
            }}
          >
            <ProFormSelect<AssetType>
              name="assetType"
              label="资源类型"
              options={assetTypes.map((type) => ({
                value: type,
                label: `${type} · ${assetLabels[type]}`,
              }))}
              rules={[{ required: true }]}
            />
            <ProFormText
              name="uri"
              label="稳定公开 URL"
              placeholder="https://media.example.com/path/file"
              rules={[{ required: true, type: 'url', max: 2000 }]}
              extra="不接受带签名查询参数、用户信息、片段或内网地址。"
            />
            <ProFormText
              name="originalFilename"
              label="原始文件名"
              placeholder="background.mp4"
              rules={[{ required: true, max: 255 }]}
            />
          </ModalForm>
        )}
      </Space>
    </ProCard>
  );
}
