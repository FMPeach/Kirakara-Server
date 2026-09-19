import { LockOutlined, UserOutlined } from '@ant-design/icons';
import { LoginForm, ProFormText } from '@ant-design/pro-components';
import { history, useModel } from '@umijs/max';
import { Alert, App, Typography } from 'antd';
import { useState } from 'react';
import {
  isHttpStatus,
  signIn,
  type LoginCredentials,
} from '@/features/auth/api';
import styles from './index.module.css';

export default function LoginPage() {
  const { message } = App.useApp();
  const { initialState, setInitialState } = useModel('@@initialState');
  const [errorMessage, setErrorMessage] = useState<string | undefined>(
    initialState?.authUnavailable
      ? '暂时无法连接管理服务，请检查网络后重试。'
      : undefined,
  );

  const submit = async (values: LoginCredentials) => {
    setErrorMessage(undefined);
    try {
      const currentUser = await signIn(values);
      await setInitialState({ currentUser });
      message.success(`欢迎，${currentUser.displayName}`);
      history.replace('/baseline');
      return true;
    } catch (error) {
      if (isHttpStatus(error, 401)) {
        setErrorMessage('用户名或密码错误，或当前账户已停用。');
      } else if (isHttpStatus(error, 403)) {
        setErrorMessage('安全校验已失效，请刷新页面后重试。');
      } else {
        setErrorMessage('暂时无法连接管理服务，请检查网络后重试。');
      }
      return false;
    }
  };

  return (
    <main className={styles.page}>
      <div className={styles.panel}>
        <LoginForm<LoginCredentials>
          title="Kirakara"
          subTitle="管理后台"
          onFinish={submit}
          submitter={{ searchConfig: { submitText: '登录' } }}
        >
          {errorMessage ? (
            <Alert
              className={styles.alert}
              message={errorMessage}
              showIcon
              type="error"
            />
          ) : null}
          <ProFormText
            fieldProps={{
              autoComplete: 'username',
              prefix: <UserOutlined />,
            }}
            name="username"
            placeholder="用户名"
            rules={[{ required: true, message: '请输入用户名' }]}
          />
          <ProFormText.Password
            fieldProps={{
              autoComplete: 'current-password',
              prefix: <LockOutlined />,
            }}
            name="password"
            placeholder="密码"
            rules={[{ required: true, message: '请输入密码' }]}
          />
        </LoginForm>
        <Typography.Paragraph className={styles.notice} type="secondary">
          登录状态只保存在同源 HttpOnly Cookie 中；本页面不会把令牌或密码写入浏览器存储。
        </Typography.Paragraph>
      </div>
    </main>
  );
}
