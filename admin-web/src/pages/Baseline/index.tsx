import {
  ApiOutlined,
  CheckCircleFilled,
  CloudServerOutlined,
  DatabaseOutlined,
} from '@ant-design/icons';
import { PageContainer, ProCard } from '@ant-design/pro-components';
import { useQuery } from '@tanstack/react-query';
import { Alert, Col, Row, Space, Tag, Typography } from 'antd';
import { systemStatusQueryOptions } from '@/features/system/queries';
import styles from './index.module.css';

const foundations = [
  {
    icon: <CloudServerOutlined />,
    title: '单体 Java 服务',
    detail: 'Java 21 · Spring Boot 4.1.1 · Maven Wrapper',
  },
  {
    icon: <DatabaseOutlined />,
    title: '唯一元数据源',
    detail: 'PostgreSQL 18 · Flyway；媒体文件不进入数据库',
  },
  {
    icon: <ApiOutlined />,
    title: '契约驱动',
    detail: 'Java 输出 OpenAPI，管理前端生成 TypeScript 客户端',
  },
];

export default function BaselinePage() {
  const statusQuery = useQuery(systemStatusQueryOptions());

  const apiStatus = statusQuery.isPending
    ? { color: 'processing', label: '检查中' }
    : statusQuery.isError
      ? { color: 'error', label: '无法连接' }
      : { color: 'success', label: statusQuery.data.status ?? '正常' };

  return (
    <PageContainer
      title="工程和契约基线"
      subTitle="Phase 0-5"
      extra={<Tag color="success" icon={<CheckCircleFilled />}>精简模板</Tag>}
    >
      <Space className={styles.content} orientation="vertical" size={20}>
        <Alert
          title="后台骨架已就绪"
          description="工程基线、账户权限、目录管理、投稿草稿与可切换资源存储已经就绪；审核与发布将在后续阶段实现。生产环境由 NGINX 托管本页面，不需要 Node.js。"
          showIcon
          type="success"
        />
        <Row gutter={[16, 16]}>
          {foundations.map((item) => (
            <Col key={item.title} lg={8} md={12} xs={24}>
              <ProCard className={styles.card} variant="outlined">
                <div className={styles.icon}>{item.icon}</div>
                <Typography.Title level={4}>{item.title}</Typography.Title>
                <Typography.Text type="secondary">{item.detail}</Typography.Text>
              </ProCard>
            </Col>
          ))}
        </Row>
        <ProCard title="固定公开路径" variant="outlined">
          <Space size={[8, 8]} wrap>
            <Tag>/catalog/artists.json</Tag>
            <Tag>/catalog/songs.json</Tag>
            <Tag>/catalog/categories.json</Tag>
            <Tag>/catalog/rankings.json</Tag>
          </Space>
        </ProCard>
        <ProCard title="管理 API 契约连通性" variant="outlined">
          <Space>
            <Tag color={apiStatus.color}>{apiStatus.label}</Tag>
            <Typography.Text type="secondary">
              GET /api/manage/system/status · OpenAPI 生成客户端 · React Query
            </Typography.Text>
          </Space>
        </ProCard>
      </Space>
    </PageContainer>
  );
}
