import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const adminRoot = fileURLToPath(new URL('..', import.meta.url));

function source(path: string): string {
  return readFileSync(`${adminRoot}/${path}`, 'utf8');
}

describe('bounded management text layout', () => {
  it('keeps the shared text and tag treatments ellipsized', () => {
    const styles = source('src/components/BoundedText/index.module.css');

    expect(styles).toContain('text-overflow: ellipsis;');
    expect(styles).toContain('white-space: nowrap;');
    expect(styles).toContain('min-width: 0;');
  });

  it.each([
    'src/pages/ArtistReviews/index.tsx',
    'src/pages/Artists/index.tsx',
    'src/pages/AuditLogs/index.tsx',
    'src/pages/Categories/index.tsx',
    'src/pages/Reviews/index.tsx',
    'src/pages/Songs/index.tsx',
    'src/pages/Submissions/index.tsx',
    'src/pages/Tags/index.tsx',
    'src/pages/Users/index.tsx',
  ])('%s prevents long cells from collapsing fixed columns', (path) => {
    const page = source(path);

    expect(page).toContain('tableLayout="fixed"');
    expect(page).toContain('scroll={{ x:');
  });
});
