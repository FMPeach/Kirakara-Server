export default [
  {
    path: '/login',
    component: './Login',
    layout: false,
  },
  {
    path: '/baseline',
    name: '工程基线',
    icon: 'SafetyCertificateOutlined',
    access: 'canSubmit',
    component: './Baseline',
  },
  {
    path: '/submissions',
    name: '我的投稿',
    icon: 'FormOutlined',
    access: 'canSubmit',
    component: './Submissions',
  },
  {
    path: '/submissions/:id',
    name: '编辑投稿',
    access: 'canSubmit',
    hideInMenu: true,
    component: './SubmissionEditor',
  },
  {
    path: '/catalog',
    name: '目录管理',
    icon: 'DatabaseOutlined',
    access: 'canManageCatalog',
    routes: [
      {
        path: '/catalog',
        redirect: '/catalog/artists',
      },
      {
        path: '/catalog/artists',
        name: '歌手',
        component: './Artists',
      },
      {
        path: '/catalog/categories',
        name: '分类',
        component: './Categories',
      },
      {
        path: '/catalog/tags',
        name: '标签',
        component: './Tags',
      },
    ],
  },
  {
    path: '/audit-logs',
    name: '审计日志',
    icon: 'AuditOutlined',
    access: 'canViewAuditLogs',
    component: './AuditLogs',
  },
  {
    path: '/settings/storage',
    name: '资源存储',
    icon: 'CloudServerOutlined',
    access: 'canAdmin',
    component: './StorageSettings',
  },
  {
    path: '/users',
    name: '用户与权限',
    icon: 'TeamOutlined',
    access: 'canManageUsers',
    component: './Users',
  },
  {
    path: '/',
    redirect: '/baseline',
  },
  {
    path: '/*',
    component: './NotFound',
    layout: false,
  },
];
