import {
  CheckCircleOutlined,
  CloudUploadOutlined,
  ReloadOutlined,
  WarningOutlined,
} from '@ant-design/icons';
import { PageContainer, ProCard, ProDescriptions } from '@ant-design/pro-components';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, App, Button, Result, Space, Spin, Tag, Typography } from 'antd';
import {
  publicationStatusQueryOptions,
  rebuildCatalog,
} from '@/features/publication/api';

function time(value?: string) {
  return value ? new Date(value).toLocaleString('zh-CN') : '尚无记录';
}

export default function PublicationStatusPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const statusQuery = useQuery(publicationStatusQueryOptions());
  const rebuildMutation = useMutation({ mutationFn: rebuildCatalog });

  if (statusQuery.isPending) {
    return (
      <PageContainer title="静态曲库发布">
        <Spin size="large" />
      </PageContainer>
    );
  }
  if (statusQuery.isError) {
    return (
      <PageContainer title="静态曲库发布">
        <Result status="error" title="无法读取发布状态" />
      </PageContainer>
    );
  }

  const status = statusQuery.data;
  const healthy = status.filesReady && !status.dirty && !status.lastError;

  return (
    <PageContainer
      title="静态曲库发布"
      subTitle="生成固定 JSON 后由 NGINX 独立提供给 App"
      extra={[
        <Button
          key="rebuild"
          type="primary"
          icon={<ReloadOutlined />}
          loading={rebuildMutation.isPending || status.publishing}
          onClick={async () => {
            try {
              const queued = await rebuildMutation.mutateAsync();
              queryClient.setQueryData(['publication-status'], queued);
              message.success('已提交重新生成任务');
            } catch {
              message.error('无法提交重新生成任务');
            }
          }}
        >
          立即重新生成
        </Button>,
      ]}
    >
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        <Alert
          showIcon
          type={status.lastError ? 'error' : healthy ? 'success' : 'warning'}
          icon={status.lastError
            ? <WarningOutlined />
            : healthy
              ? <CheckCircleOutlined />
              : <CloudUploadOutlined />}
          title={status.lastError
            ? '最近一次发布失败，现有静态文件未被破坏'
            : status.publishing
              ? '正在后台生成静态曲库'
              : status.dirty
                ? '数据库有尚未发布的变更'
                : status.filesReady
                  ? '静态曲库已就绪'
                  : '尚未生成完整静态曲库'}
          description={status.lastError ?? '连续变更会自动合并；Java 停止后，NGINX 仍可提供最后一次成功生成的文件。'}
        />

        <ProCard title="发布状态" variant="outlined">
          <ProDescriptions
            column={2}
            dataSource={status}
            columns={[
              {
                title: '待发布',
                render: () => status.dirty
                  ? <Tag color="warning">是</Tag>
                  : <Tag color="success">否</Tag>,
              },
              {
                title: '执行状态',
                render: () => status.publishing
                  ? <Tag color="processing">生成中</Tag>
                  : <Tag>空闲</Tag>,
              },
              {
                title: '最后变更时间',
                render: () => time(status.dirtyAt),
              },
              {
                title: '最后成功发布时间',
                render: () => time(status.lastPublishedAt),
              },
              {
                title: '榜单来源',
                render: () => 'PostgreSQL 固定 song_stats（暂不上报 App 行为）',
              },
              {
                title: '公开路径',
                render: () => <Typography.Text code>{status.publicBasePath}</Typography.Text>,
              },
            ]}
          />
        </ProCard>

        <ProCard title="固定文件" variant="outlined">
          <Space wrap>
            {status.files.map((file) => (
              <Typography.Text code key={file}>
                {status.publicBasePath}{file}
              </Typography.Text>
            ))}
          </Space>
          <Typography.Paragraph type="secondary" style={{ marginTop: 16, marginBottom: 0 }}>
            兼容旧 mock 的 /api/catalog/artists、songs、categories、rankings 由 NGINX
            精确重定向到这些文件。手动刷新可追加 ?r=&lt;timestamp&gt;，不会创建版本目录。
          </Typography.Paragraph>
        </ProCard>
      </Space>
    </PageContainer>
  );
}
