import type { MenuDataItem } from '@ant-design/pro-components';

const sections = [
  { id: 'overview', name: '工作台', paths: ['/overview'] },
  { id: 'submissions', name: '投稿', paths: ['/submissions/new', '/submissions'] },
  { id: 'reviews', name: '审核', paths: ['/reviews/songs', '/reviews/artists'] },
  { id: 'catalog', name: '曲库', paths: ['/catalog'] },
  { id: 'settings', name: '设置', paths: ['/settings/storage', '/settings/publication'] },
  { id: 'users', name: '账户', paths: ['/users'] },
] as const;

// Only arrange the already authorized menu entries. Routes and backend access
// checks remain independent of this presentation-only grouping.
export function buildSidebarMenu(menuData: MenuDataItem[]): MenuDataItem[] {
  const visible = new Map(
    menuData
      .filter((item) => !item.hideInMenu && !item.unaccessible)
      .map((item) => [item.path, item]),
  );

  return sections.flatMap(({ id, name, paths }) => {
    const children = paths.flatMap((path) => {
      const item = visible.get(path);
      return item ? [item] : [];
    });
    return children.length > 0
      ? [{ path: `/__sidebar/${id}`, name, children }]
      : [];
  });
}
