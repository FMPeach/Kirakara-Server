import { queryOptions } from '@tanstack/react-query';
import { ensureCsrfCookie } from '@/features/auth/api';
import {
  getPublicationStatus as getPublicationStatusRequest,
  rebuildCatalog as rebuildCatalogRequest,
} from '@/services/kirakara/catalogPublicationController';

export interface PublicationStatus {
  dirty: boolean;
  publishing: boolean;
  filesReady: boolean;
  dirtyAt?: string;
  lastPublishedAt?: string;
  lastError?: string;
  publicBasePath: string;
  files: string[];
  rankingSource: 'FIXED_SONG_STATS';
}

export function toPublicationStatus(
  response: API.PublicationStatusView,
): PublicationStatus {
  return {
    dirty: response.dirty ?? false,
    publishing: response.publishing ?? false,
    filesReady: response.filesReady ?? false,
    dirtyAt: response.dirtyAt,
    lastPublishedAt: response.lastPublishedAt,
    lastError: response.lastError,
    publicBasePath: response.publicBasePath ?? '/catalog/',
    files: response.files ?? [],
    rankingSource: 'FIXED_SONG_STATS',
  };
}

export async function getPublicationStatus(): Promise<PublicationStatus> {
  return toPublicationStatus(await getPublicationStatusRequest());
}

export async function rebuildCatalog(): Promise<PublicationStatus> {
  await ensureCsrfCookie();
  return toPublicationStatus(await rebuildCatalogRequest());
}

export function publicationStatusQueryOptions() {
  return queryOptions({
    queryKey: ['publication-status'] as const,
    queryFn: getPublicationStatus,
    refetchInterval: 2_000,
  });
}
