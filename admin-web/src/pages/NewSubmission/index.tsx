import { PlusOutlined } from '@ant-design/icons';
import { PageContainer, ProCard } from '@ant-design/pro-components';
import { history } from '@umijs/max';
import { App, Button } from 'antd';
import { useState } from 'react';
import { createSubmission } from '@/features/submissions/api';

export default function NewSubmissionPage() {
  const { message } = App.useApp();
  const [creating, setCreating] = useState(false);

  const createDraft = async () => {
    setCreating(true);
    try {
      const detail = await createSubmission({ type: 'NEW_SONG' });
      history.push(`/submissions/${detail.submission.id}`);
    } catch {
      message.error('草稿创建失败，请检查账号权限后重试');
    } finally {
      setCreating(false);
    }
  };

  return (
    <PageContainer
      title="新建投稿"
      extra={<Button onClick={() => history.push('/submissions')}>查看我的投稿</Button>}
    >
      <ProCard variant="outlined" style={{ maxWidth: 800 }}>
        <Button
          type="primary"
          icon={<PlusOutlined />}
          loading={creating}
          onClick={() => void createDraft()}
        >
          创建新歌草稿
        </Button>
      </ProCard>
    </PageContainer>
  );
}
