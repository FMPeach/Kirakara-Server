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
