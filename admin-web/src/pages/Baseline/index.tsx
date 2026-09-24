import { ApiOutlined, ClockCircleOutlined, ReloadOutlined } from '@ant-design/icons';
import { PageContainer, ProCard } from '@ant-design/pro-components';
import { useQuery } from '@tanstack/react-query';
import { Alert, Button, Col, Row, Space, Tag, Typography } from 'antd';
import { systemStatusQueryOptions } from '@/features/system/queries';
import styles from './index.module.css';

function formatTime(value?: string | number) {
  return value ? new Date(value).toLocaleString('zh-CN') : '尚未获取';
}

export default function OverviewPage() {
  const statusQuery = useQuery(systemStatusQueryOptions());
  const online = statusQuery.isSuccess && statusQuery.data.status === 'ok';

  return (
    <PageContainer
      title="总览"
      extra={
        <Button
          icon={<ReloadOutlined />}
          loading={statusQuery.isFetching}
          onClick={() => void statusQuery.refetch()}
        >
          刷新状态
        </Button>
      }
    >
      <Space className={styles.content} orientation="vertical" size={20}>
        <Alert
          showIcon
          type={statusQuery.isPending ? 'info' : online ? 'success' : 'error'}
          title={statusQuery.isPending
            ? '正在连接管理服务'
            : online ? '管理服务在线' : '管理服务暂时不可用'}
        />
        <Row gutter={[16, 16]}>
          <Col lg={12} xs={24}>
            <ProCard className={styles.card} title="管理 API" variant="outlined">
              <Space orientation="vertical" size={12}>
                <ApiOutlined className={styles.icon} />
                <Tag color={online ? 'success' : statusQuery.isPending ? 'processing' : 'error'}>
                  {statusQuery.isPending ? '检查中' : online ? '在线' : '无法连接'}
                </Tag>
                <Typography.Text type="secondary">
                  {statusQuery.data?.service ?? 'kirakara-server'} · GET /api/manage/system/status
                </Typography.Text>
              </Space>
            </ProCard>
          </Col>
          <Col lg={12} xs={24}>
            <ProCard className={styles.card} title="状态时间" variant="outlined">
              <Space orientation="vertical" size={12}>
                <ClockCircleOutlined className={styles.icon} />
                <Typography.Text>服务器响应：{formatTime(statusQuery.data?.time)}</Typography.Text>
                <Typography.Text type="secondary">
                  最近检查：{formatTime(statusQuery.dataUpdatedAt)}
                </Typography.Text>
              </Space>
            </ProCard>
          </Col>
        </Row>
      </Space>
    </PageContainer>
  );
}
