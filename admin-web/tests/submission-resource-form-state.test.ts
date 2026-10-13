import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const submissionEditor = readFileSync(fileURLToPath(
  new URL('../src/pages/SubmissionEditor/index.tsx', import.meta.url),
), 'utf8');
const reviewEditor = readFileSync(fileURLToPath(
  new URL('../src/pages/ReviewEditor/index.tsx', import.meta.url),
), 'utf8');

function resourceRefreshBlock(source: string): string {
  const match = source.match(
    /const refreshResources = useCallback\(async \(\) => \{(?<body>[\s\S]*?)\n  \}, \[id\]\);/,
  );
  if (!match?.groups?.body) {
    throw new Error('页面缺少独立的资源刷新回调');
  }
  return match.groups.body;
}

describe('submission resource refresh', () => {
  it.each([
    ['投稿编辑页', submissionEditor],
    ['审核编辑页', reviewEditor],
  ])('%s does not overwrite the in-progress form after an upload', (_, source) => {
    const refresh = resourceRefreshBlock(source);

    expect(source).toContain('onChanged={refreshResources}');
    expect(refresh).toContain('setDetail(await getSubmission');
    expect(refresh).not.toContain('applyDetail');
    expect(refresh).not.toContain('setFieldsValue');
    expect(refresh).not.toContain('setArtists');
  });
});
