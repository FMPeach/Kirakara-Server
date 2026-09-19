import { history } from '@umijs/max';
import { Button, Result } from 'antd';

export default function NotFoundPage() {
  return (
    <Result
      status="404"
      title="页面不存在"
      subTitle="该页面尚未进入当前实施阶段。"
      extra={
        <Button onClick={() => history.push('/baseline')} type="primary">
          返回工程基线
        </Button>
      }
    />
  );
}

