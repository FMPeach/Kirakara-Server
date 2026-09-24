import { describe, expect, it } from 'vitest';
import type { MenuDataItem } from '@ant-design/pro-components';
import routes from '../config/routes';
import { buildAccess } from '../src/access';
import type { InitialState } from '../src/app';
import type { UserRole } from '../src/features/auth/types';
import { buildSidebarMenu } from '../src/features/navigation/sidebar';

function menuFor(...roles: UserRole[]) {
  const state: InitialState = {
    currentUser: { id: '1', username: 'preview', displayName: '预览', roles },
  };
  const access = buildAccess(state);
  const allowed = routes.filter((route) =>
    route.name && !route.hideInMenu &&
    (!route.access || access[route.access as keyof typeof access]),
  );
  return buildSidebarMenu(allowed as MenuDataItem[]);
}

function menuNames(menu: MenuDataItem[]) {
  return menu.map((section) => [
    section.name,
    section.children?.map((item) => item.name),
  ]);
}

describe('role-aware sidebar', () => {
  it('shows only the overview to an authenticated account without roles', () => {
    expect(menuNames(menuFor())).toEqual([['工作台', ['总览']]]);
  });

  it('shows submission links but no review or admin groups to submitters', () => {
    expect(menuNames(menuFor('SUBMITTER'))).toEqual([
      ['工作台', ['总览']],
      ['投稿', ['新建投稿', '我的投稿']],
    ]);
  });

  it('inherits submission links for reviewers without exposing admin groups', () => {
    expect(menuNames(menuFor('REVIEWER'))).toEqual([
      ['工作台', ['总览']],
      ['投稿', ['新建投稿', '我的投稿']],
      ['审核', ['歌曲审核', '歌手审核']],
    ]);
  });

  it('keeps admin groups and the existing catalog submenu in order', () => {
    const menu = menuFor('ADMIN');
    expect(menuNames(menu)).toEqual([
      ['工作台', ['总览']],
      ['投稿', ['新建投稿', '我的投稿']],
      ['审核', ['歌曲审核', '歌手审核']],
      ['曲库', ['曲库管理']],
      ['设置', ['存储设置', 'JSON设置']],
      ['账户', ['用户管理']],
    ]);
    expect(routes.find((route) => route.path === '/catalog')?.routes
      ?.map((route) => route.name).filter(Boolean)).toEqual([
      '歌曲与版本', '歌手', '分类', '标签',
    ]);
    expect(menu.flatMap((section) => section.children ?? [])
      .some((item) => item.path === '/audit-logs')).toBe(false);
  });

  it('retains the original catalog and submission editor links', () => {
    expect(routes.find((route) => route.path === '/baseline')?.redirect)
      .toBe('/overview');
    expect(routes.find((route) => route.path === '/submissions/:id')?.component)
      .toBe('./SubmissionEditor');
    expect(routes.find((route) => route.path === '/submissions/new')?.component)
      .toBe('./NewSubmission');
  });
});
