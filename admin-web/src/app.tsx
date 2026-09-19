import type {
  RequestConfig,
  RunTimeLayoutConfig,
  RuntimeReactQueryType,
} from '@umijs/max';

export type InitialState = {
  currentUser?: {
    displayName: string;
    roles: string[];
  };
};

export async function getInitialState(): Promise<InitialState> {
  // Phase 2 will load the authenticated user from /api/manage/auth/me.
  return {};
}

export const layout: RunTimeLayoutConfig = () => ({
  title: 'Kirakara 管理后台',
  logo: false,
  layout: 'mix',
  fixedHeader: true,
  fixSiderbar: true,
  actionsRender: () => [],
  footerRender: false,
});

export const request: RequestConfig = {
  timeout: 15_000,
  withCredentials: true,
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
