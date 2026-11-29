import { LogoutOutlined, UserOutlined } from '@ant-design/icons';
import {
  history,
  type AxiosRequestConfig,
  type RequestConfig,
  type RunTimeLayoutConfig,
  type RuntimeReactQueryType,
} from '@umijs/max';
import { App as AntdApp, Dropdown, message } from 'antd';
import type { ReactNode } from 'react';
import {
  isHttpStatus,
  loadCurrentUser,
  signOut,
} from '@/features/auth/api';
import { isUnsafeMethod, readCsrfToken } from '@/features/auth/csrf';
import type { CurrentUser } from '@/features/auth/types';
import { serializeRequestParams } from '@/features/http/query-params';
import { buildSidebarMenu } from '@/features/navigation/sidebar';

export type InitialState = {
  currentUser?: CurrentUser;
  authUnavailable?: boolean;
};

export async function getInitialState(): Promise<InitialState> {
  try {
    return { currentUser: await loadCurrentUser() };
  } catch (error) {
    if (isHttpStatus(error, 401)) {
      return {};
    }
    return { authUnavailable: true };
  }
}

export function rootContainer(container: ReactNode) {
  return <AntdApp>{container}</AntdApp>;
}

export const layout: RunTimeLayoutConfig = ({
  initialState,
  setInitialState,
}) => {
  const handleLogout = async () => {
    try {
      await signOut();
      await setInitialState({});
      history.push('/login');
    } catch (error) {
      if (isHttpStatus(error, 401)) {
        await setInitialState({});
        history.push('/login');
        return;
      }
      message.error('注销失败，请稍后重试');
    }
  };

  return {
    title: 'Kirakara 管理后台',
    logo: false,
    layout: 'mix',
    fixedHeader: true,
    fixSiderbar: true,
    footerRender: false,
    menu: { type: 'group', locale: false },
    menuDataRender: buildSidebarMenu,
    avatarProps: initialState?.currentUser
      ? {
          icon: <UserOutlined />,
          title: initialState.currentUser.displayName,
          render: (_props, avatar) => (
            <Dropdown
              menu={{
                items: [
                  {
                    key: 'identity',
                    label: initialState.currentUser?.username,
                    disabled: true,
                    icon: <UserOutlined />,
                  },
                  { type: 'divider' },
                  {
                    key: 'logout',
                    label: '退出登录',
                    icon: <LogoutOutlined />,
                  },
                ],
                onClick: ({ key }) => {
                  if (key === 'logout') {
                    void handleLogout();
                  }
                },
              }}
            >
              {avatar}
            </Dropdown>
          ),
        }
      : undefined,
    onPageChange: () => {
      if (!initialState?.currentUser && history.location.pathname !== '/login') {
        history.push('/login');
      }
    },
  };
};

export const request: RequestConfig = {
  timeout: 15_000,
  withCredentials: true,
  paramsSerializer: serializeRequestParams,
  requestInterceptors: [
    (config: AxiosRequestConfig) => {
      if (!isUnsafeMethod(config.method)) {
        return config;
      }

      const token = readCsrfToken();
      if (!token) {
        return config;
      }

      return {
        ...config,
        headers: {
          ...config.headers,
          'X-XSRF-TOKEN': token,
        },
      };
    },
  ],
  errorConfig: {
    errorHandler: (error) => {
      if (
        isHttpStatus(error, 401) &&
        history.location.pathname !== '/login'
      ) {
        history.push('/login');
      }
      throw error;
    },
  },
};

export const reactQuery: RuntimeReactQueryType = {
  queryClient: {
    defaultOptions: {
      queries: {
        refetchOnWindowFocus: false,
        retry: 1,
        staleTime: 30_000,
      },
    },
  },
};
