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
import { useEffect, useRef, useState } from 'react';
import {
  type AssetType,
  registerExternalResource,
  uploadSubmissionResource,
} from '@/features/assets/api';
import {
  enqueueUpload,
  finishUpload,
  markUploadStarted,
  startNextUpload,
  type UploadQueueItem,
  updateUploadProgress,
} from '@/features/assets/upload-queue';
import { prepareSubmissionMedia } from '@/features/assets/media-preparation';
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
  const [uploadQueue, setUploadQueue] = useState<UploadQueueItem[]>([]);
  const uploadSequence = useRef(0);
  const onChangedRef = useRef(onChanged);
  onChangedRef.current = onChanged;
  const activeUpload = uploadQueue.find((item) => item.status !== 'queued');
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

  const queueUpload = (type: AssetType, file: File) => {
    uploadSequence.current += 1;
    setUploadQueue((current) => enqueueUpload(current, {
      id: uploadSequence.current,
      type,
      file,
    }));
  };

  useEffect(() => {
    if (activeUpload || uploadQueue.length === 0) {
      return;
    }
    setUploadQueue((current) => startNextUpload(current));
  }, [activeUpload, uploadQueue.length]);

  useEffect(() => {
    if (!activeUpload) {
      return;
    }
    let active = true;
    const task = activeUpload;
    void (async () => {
      try {
        const preparedFile = await prepareSubmissionMedia(
          task.type,
          task.file,
          (nextProgress) => {
            if (active) {
              setUploadQueue((current) => updateUploadProgress(
                current,
                task.id,
                nextProgress,
              ));
            }
          },
        );
        if (!active) {
          return;
        }
        setUploadQueue((current) => markUploadStarted(
          current,
          task.id,
          preparedFile,
        ));
        await uploadSubmissionResource(
          submissionId,
          task.type,
          preparedFile,
          (nextProgress) => {
            if (active) {
              setUploadQueue((current) => updateUploadProgress(
                current,
                task.id,
                nextProgress,
              ));
            }
          },
          task.sourceFilename,
        );
        if (active) {
          await onChangedRef.current();
          message.success(`${assetLabels[task.type]}已上传并登记`);
        }
      } catch (error) {
        if (active) {
          message.error(error instanceof Error ? error.message : '资源上传失败');
        }
      } finally {
        if (active) {
          setUploadQueue((current) => finishUpload(current, task.id));
        }
      }
    })();
    return () => {
      active = false;
    };
  }, [activeUpload?.id, message, submissionId]);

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
            const task = uploadQueue.find((item) => item.type === type);
            const busy = task?.status === 'uploading';
            const preparing = task?.status === 'preparing';
            const queuedPosition = task?.status === 'queued'
              ? uploadQueue.filter((item) => item.status === 'queued')
                .findIndex((item) => item.id === task.id) + 1
              : 0;
            const fileName = task?.sourceFilename ?? resource?.originalFilename
              ?? (current ? `线上版本 v${current.version}` : '尚未选择文件');
            const detailText = preparing
              ? `正在优化文件 · ${formatSize(task.file.size)}`
              : busy
              ? `正在上传 · ${formatSize(task.file.size)}`
              : task
                ? `等待上传 · 队列第 ${queuedPosition} 个`
                : resource
              ? `${resource.provider} · ${formatSize(resource.size)} · ${resource.uri}`
              : current
                ? `沿用现有资源 · ${formatSize(current.size)}`
                : canChangeResources ? '点击这里选择文件' : '未登记';
            const slot = (
              <div className={`${styles.slot} ${canChangeResources ? styles.editableSlot : ''}`}>
                {task || resource || current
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
                {preparing ? (
                  <Tag color="processing">处理中</Tag>
                ) : busy ? (
                  <Tag color="processing">上传中</Tag>
                ) : task ? (
                  <Tag color="blue">等待中</Tag>
                ) : resource ? (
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
                      disabled={!storageReady}
                      maxCount={1}
                      multiple={false}
                      showUploadList={false}
                      beforeUpload={(file) => {
                        queueUpload(type, file);
                        return Upload.LIST_IGNORE;
                      }}
                    >
                      {slot}
                    </Upload>
                  ) : slot}
                  {(preparing || busy) && (
                    <Progress
                      className={styles.progress}
                      percent={task.progress}
                      size="small"
                    />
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
