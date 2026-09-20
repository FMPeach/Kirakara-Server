import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('@/features/auth/api', () => ({
  ensureCsrfCookie: vi.fn().mockResolvedValue(undefined),
}));
vi.mock('@/services/kirakara/catalogPublicationController', () => ({
  getPublicationStatus: vi.fn(),
  rebuildCatalog: vi.fn(),
}));

import { ensureCsrfCookie } from '@/features/auth/api';
import {
  getPublicationStatus,
  rebuildCatalog,
  toPublicationStatus,
} from '@/features/publication/api';
import {
  getPublicationStatus as getPublicationStatusRequest,
  rebuildCatalog as rebuildCatalogRequest,
} from '@/services/kirakara/catalogPublicationController';

describe('publication feature adapter', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('maps generated optional fields into a stable page model', async () => {
    vi.mocked(getPublicationStatusRequest).mockResolvedValue({
      dirty: true,
      files: ['artists.json', 'songs.json'],
      publicBasePath: '/catalog/',
      rankingSource: 'FIXED_SONG_STATS',
    });

    await expect(getPublicationStatus()).resolves.toEqual({
      dirty: true,
      publishing: false,
      filesReady: false,
      dirtyAt: undefined,
      lastPublishedAt: undefined,
      lastError: undefined,
      publicBasePath: '/catalog/',
      files: ['artists.json', 'songs.json'],
      rankingSource: 'FIXED_SONG_STATS',
    });
    expect(toPublicationStatus({})).toMatchObject({
      dirty: false,
      publishing: false,
      filesReady: false,
      publicBasePath: '/catalog/',
      files: [],
    });
  });

  it('gets CSRF state before requesting a rebuild', async () => {
    vi.mocked(rebuildCatalogRequest).mockResolvedValue({
      publishing: true,
      files: [],
    });

    await expect(rebuildCatalog()).resolves.toMatchObject({ publishing: true });
    expect(ensureCsrfCookie).toHaveBeenCalledOnce();
    expect(rebuildCatalogRequest).toHaveBeenCalledOnce();
    expect(vi.mocked(ensureCsrfCookie).mock.invocationCallOrder[0])
      .toBeLessThan(vi.mocked(rebuildCatalogRequest).mock.invocationCallOrder[0]);
  });
});
