import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import Ajv2020, { type AnySchema } from 'ajv/dist/2020';
import { describe, expect, it } from 'vitest';

const repositoryRoot = fileURLToPath(new URL('../..', import.meta.url));
const fixtureRoot = `${repositoryRoot}/backend/src/test/resources/fixtures/catalog`;
const schemaRoot = `${repositoryRoot}/admin-web/tests/fixtures/catalog-schema`;
const zeroHash = `sha256:${'0'.repeat(64)}`;

function readJson(path: string): unknown {
  return JSON.parse(readFileSync(path, 'utf8').replace(/^\uFEFF/, ''));
}

function validatorFor(name: string) {
  const ajv = new Ajv2020({ allErrors: true });
  return ajv.compile(readJson(`${schemaRoot}/${name}.schema.json`) as AnySchema);
}

describe('public catalog fixtures', () => {
  for (const name of ['artists', 'categories', 'rankings']) {
    it(`${name}.json matches its public schema`, () => {
      const validate = validatorFor(name);
      const fixture = readJson(`${fixtureRoot}/${name}.json`);

      expect(validate(fixture), JSON.stringify(validate.errors)).toBe(true);
    });
  }

  it('keeps artistLine as independent source text', () => {
    const songs = readJson(`${fixtureRoot}/songs.json`) as Array<{
      artistLine: string;
      artistRefs: Array<{ id: string }>;
    }>;

    expect(songs[3].artistLine).toBe('Aiobahn +81; 超てんちゃん (CV: 天城サリー)');
    expect(songs[3].artistRefs.map(({ id }) => id)).toEqual(['6', '7', '8']);
  });

  it('rejects all-zero hashes and accepts the fixture after dropping only those hashes', () => {
    const validate = validatorFor('songs');
    const original = readJson(`${fixtureRoot}/songs.json`) as Array<{
      artistLine: string;
      assets: Array<{ hash?: string }>;
    }>;

    expect(validate(original)).toBe(false);
    expect(original.some((song) => song.assets.some((asset) => asset.hash === zeroHash))).toBe(true);

    const sanitized = structuredClone(original);
    for (const song of sanitized) {
      for (const asset of song.assets) {
        if (asset.hash === zeroHash) {
          delete asset.hash;
        }
      }
    }

    expect(validate(sanitized), JSON.stringify(validate.errors)).toBe(true);
    expect(sanitized.map(({ artistLine }) => artistLine)).toEqual(
      original.map(({ artistLine }) => artistLine),
    );
  });
});
