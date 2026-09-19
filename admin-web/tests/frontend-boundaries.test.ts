import { readdirSync, readFileSync } from 'node:fs';
import { extname, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const sourceRoot = fileURLToPath(new URL('../src', import.meta.url));

function sourceFiles(directory: string): string[] {
  return readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const path = resolve(directory, entry.name);
    if (entry.isDirectory()) {
      if (entry.name.startsWith('.umi')) {
        return [];
      }
      return sourceFiles(path);
    }
    return ['.ts', '.tsx'].includes(extname(path)) ? [path] : [];
  });
}

describe('frontend architecture boundaries', () => {
  it('keeps generated API clients behind feature adapters', () => {
    const violations = sourceFiles(sourceRoot)
      .map((path) => ({
        path,
        relativePath: relative(sourceRoot, path).replaceAll('\\', '/'),
      }))
      .filter(({ relativePath }) => !relativePath.startsWith('services/kirakara/'))
      .filter(({ path }) => readFileSync(path, 'utf8').includes('@/services/kirakara/'))
      .map(({ relativePath }) => relativePath)
      .filter((path) => !path.startsWith('features/'));

    expect(violations).toEqual([]);
  });

  it('does not persist credentials or session tokens in browser storage', () => {
    const violations = sourceFiles(sourceRoot)
      .filter((path) => /\b(?:localStorage|sessionStorage)\b/.test(readFileSync(path, 'utf8')))
      .map((path) => relative(sourceRoot, path).replaceAll('\\', '/'));

    expect(violations).toEqual([]);
  });
});
