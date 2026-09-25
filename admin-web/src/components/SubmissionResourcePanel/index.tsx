import {
  CheckCircleOutlined,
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
import { getSong } from '@/features/songs/api';
import type { SubmissionDetailView } from '@/features/submissions/api';
import styles from './index.module.css';

const assetTypes: AssetType[] = ['video', 'vocal', 'inst', 'krl', 'cover'];

const assetLabels: Record<AssetType, string> = {
  video: '背景视频',
  vocal: '原唱音轨',
  inst: '伴奏音轨',
  krl: '歌词文件（KRL）',
  cover: 'Cover（可选）',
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
  const targetSongId = detail.submission.targetSongId;
  const currentSongQuery = useQuery({
    queryKey: ['current-song-assets', targetSongId],
    queryFn: () => getSong(targetSongId!),
    enabled: Boolean(targetSongId),
  });
  const storageReady = storageQuery.data?.ready === true;
  const canChangeResources = editable && detail.submission.type !== 'EDIT_METADATA';
  const [uploading, setUploading] = useState<AssetType>();
  const [progress, setProgress] = useState(0);
  const resources = new Map(
    detail.files
      .filter((resource) => isAssetType(resource.type))
      .map((resource) => [resource.type as AssetType, resource]),
  );
  const currentResources = new Map(
    (currentSongQuery.data?.assets ?? [])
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
      title="投稿文件"
      variant="outlined"
    >
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        {(storageQuery.isError || Boolean(storageQuery.data?.issues.length)) && (
          <Alert
            type="warning"
            showIcon
            title={storageQuery.isError ? '暂时无法上传文件' : '上传设置尚未就绪'}
            description={storageQuery.isError
              ? '无法读取默认上传目标，请刷新后重试。'
              : storageQuery.data?.issues.join('；')}
          />
        )}

        <div className={styles.resourceList}>
          {assetTypes.map((type) => {
            const resource = resources.get(type);
            const current = currentResources.get(type);
            const busy = uploading === type;
            const fileName = resource?.originalFilename
              ?? (current ? `线上版本 v${current.version}` : '尚未选择文件');
            const detailText = resource
              ? `${resource.provider} · ${formatSize(resource.size)} · ${resource.uri}`
              : current
                ? `沿用现有资源 · ${formatSize(current.size)}`
                : canChangeResources ? '点击这里选择文件' : '未登记';
            const slot = (
              <div className={`${styles.slot} ${canChangeResources ? styles.editableSlot : ''}`}>
                {resource || current
                  ? <CheckCircleOutlined className={styles.slotIcon} />
                  : <CloudUploadOutlined className={styles.slotIcon} />}
                <div className={styles.slotText}>
                  <Typography.Text strong ellipsis={{ tooltip: fileName }}>
                    {fileName}
                  </Typography.Text>
                  <Typography.Text type="secondary" ellipsis={{ tooltip: detailText }}>
                    {detailText}
                  </Typography.Text>
                </div>
                {resource ? (
                  <Tag color={resource.state === 'READY' ? 'success' : 'processing'}>
                    {resource.state === 'READY' ? '已上传' : resource.state}
                  </Tag>
                ) : current ? (
                  <Tag color="blue">沿用</Tag>
                ) : (
                  <Tag>{type === 'cover' ? '可选' : '必填'}</Tag>
                )}
              </div>
            );
            return (
              <div className={styles.resourceRow} key={type}>
                <div className={styles.resourceLabel}>
                  <Typography.Text strong>{assetLabels[type]}：</Typography.Text>
                </div>
                <div className={styles.resourceControl}>
                  {canChangeResources ? (
                    <Upload
                      accept={acceptTypes[type]}
                      className={styles.upload}
                      disabled={Boolean(uploading) || !storageReady}
                      maxCount={1}
                      showUploadList={false}
                      beforeUpload={(file) => {
                        void upload(type, file);
                        return Upload.LIST_IGNORE;
                      }}
                    >
                      {slot}
                    </Upload>
                  ) : slot}
                  {busy && (
                    <Progress className={styles.progress} percent={progress} size="small" />
                  )}
                </div>
              </div>
            );
          })}
        </div>

        {canChangeResources && (
          <div className={styles.footer}>
            <ModalForm<ExternalFormValues>
              title="登记外部 HTTP 资源"
              trigger={<Button icon={<LinkOutlined />} type="link">使用已有文件地址</Button>}
              modalProps={{ destroyOnHidden: true }}
              initialValues={{ assetType: 'video' }}
              onFinish={async (values) => {
                try {
                  await registerExternalResource({ submissionId, ...values });
                  await onChanged();
                  message.success('外部资源已通过 HEAD 检查并登记');
                  return true;
                } catch (error) {
                  message.error(error instanceof Error
                    ? error.message
                    : '登记失败；地址必须公开可访问、返回 Content-Length，且不能指向内网');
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
              />
              <ProFormText
                name="originalFilename"
                label="原始文件名"
                placeholder="background.mp4"
                rules={[{ required: true, max: 255 }]}
              />
            </ModalForm>
          </div>
        )}
      </Space>
    </ProCard>
  );
}
