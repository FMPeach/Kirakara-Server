import { join } from 'node:path';
import { defineConfig } from '@umijs/max';
import routes from './routes';

export default defineConfig({
  npmClient: 'pnpm',
  base: '/admin/',
  publicPath: '/admin/',
  hash: true,
  history: {
    type: 'browser',
  },
  title: 'Kirakara 管理后台',
  routes,
  fastRefresh: true,
  mfsu: false,
  esbuildMinifyIIFE: true,
  model: {},
  initialState: {},
  access: {},
  layout: {
    title: 'Kirakara 管理后台',
    locale: false,
  },
  antd: {
    configProvider: {
      theme: {
        token: {
          colorPrimary: '#7159c1',
          borderRadius: 8,
        },
      },
    },
  },
  locale: {
    default: 'zh-CN',
    antd: true,
    baseNavigator: false,
  },
  request: {
    dataField: '',
  },
  reactQuery: {
    devtool: false,
  },
  plugins: ['@umijs/max-plugin-openapi'],
  openAPI: [
    {
      projectName: 'kirakara',
      requestLibPath: "import { request } from '@umijs/max'",
      schemaPath: join(__dirname, '../../backend/openapi/kirakara-manage.openapi.json'),
      mock: false,
    },
  ],
  proxy: {
    '/api/manage': {
      target: 'http://127.0.0.1:8080',
      changeOrigin: true,
    },
  },
});
