export default [
  {
    path: '/baseline',
    name: '工程基线',
    icon: 'SafetyCertificateOutlined',
    access: 'canViewBaseline',
    component: './Baseline',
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
