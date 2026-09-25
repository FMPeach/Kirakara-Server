import { ensureCsrfCookie } from '@/features/auth/api';
import {
  activateSongRevision as activateSongRevisionRequest,
  cancelSongDeletion as cancelSongDeletionRequest,
  getSong as getSongRequest,
  hideSong as hideSongRequest,
  listSongRevisions as listSongRevisionsRequest,
  listSongs as listSongsRequest,
  requestSongDeletion as requestSongDeletionRequest,
  restoreSong as restoreSongRequest,
} from '@/services/kirakara/songController';

export type SongStatus = 'DRAFT' | 'PUBLISHED' | 'HIDDEN' | 'DELETED';
export type SongDeletionState = 'PENDING' | 'PURGING' | 'PURGED' | 'FAILED';

export interface SongDeletionView {
  state: SongDeletionState;
  requestedAt: string;
  purgeAfter: string;
  purgedAt?: string;
  attemptCount: number;
  lastError?: string;
}

export interface SongOptionView {
  id: string;
  title: string;
  artistLine: string;
  status: SongStatus;
  currentRevisionId?: string;
  playCount: number;
  deletion?: SongDeletionView;
}

export interface SongDetailView extends SongOptionView {
  primaryArtistId?: string;
  coverColor?: string;
  artistRefs: Array<{ id: string; role?: string; display?: boolean; order?: number }>;
  categoryIds: string[];
  tags: string[];
  searchHints: string[];
  assets: Array<{
    id: string;
    type: string;
    uri: string;
    version: number;
    mimeType?: string;
    size: number;
    hash?: string;
    state: string;
  }>;
}

export interface SongRevisionView {
  id: string;
  songId: string;
  revisionNumber: number;
  status: 'DRAFT' | 'PUBLISHED' | 'RETIRED';
  note?: string;
  createdBy?: string;
  createdByName?: string;
  sourceSubmissionId?: string;
  createdAt?: string;
  publishedAt?: string;
  current: boolean;
  assets: Array<{
    id: string;
    type: string;
    version: number;
    mimeType?: string;
    size: number;
    sha256?: string;
    state: string;
    locations: Array<{
      id: string;
      provider: string;
      uri: string;
      priority: number;
      enabled: boolean;
    }>;
  }>;
}

const songStatuses: SongStatus[] = ['DRAFT', 'PUBLISHED', 'HIDDEN', 'DELETED'];

function required(value: string | undefined, message: string): string {
  if (!value) {
    throw new Error(message);
  }
  return value;
}

function songStatus(value?: string): SongStatus {
  if (!songStatuses.includes(value as SongStatus)) {
    throw new Error('歌曲响应包含未知状态');
  }
  return value as SongStatus;
}

function songDeletion(response?: API.SongDeletionView): SongDeletionView | undefined {
  if (!response) {
    return undefined;
  }
  if (
    response.state !== 'PENDING'
    && response.state !== 'PURGING'
    && response.state !== 'PURGED'
    && response.state !== 'FAILED'
  ) {
    throw new Error('歌曲删除响应包含未知状态');
  }
  return {
    state: response.state,
    requestedAt: required(response.requestedAt, '歌曲删除响应缺少请求时间'),
    purgeAfter: required(response.purgeAfter, '歌曲删除响应缺少清理时间'),
    purgedAt: response.purgedAt,
    attemptCount: response.attemptCount ?? 0,
    lastError: response.lastError,
  };
}

export function toSongDetail(response: API.SongDetail): SongDetailView {
  return {
    id: required(response.id, '歌曲响应缺少 ID'),
    title: required(response.title, '歌曲响应缺少标题'),
    artistLine: response.artistLine ?? '',
    status: songStatus(response.status),
    currentRevisionId: response.currentRevisionId,
    playCount: response.playCount ?? 0,
    deletion: songDeletion(response.deletion),
    primaryArtistId: response.primaryArtistId,
    coverColor: response.coverColor,
    artistRefs: (response.artistRefs ?? []).map((artist) => ({
      id: required(artist.id, '歌曲歌手响应缺少 ID'),
      role: artist.role,
      display: artist.display,
      order: artist.order,
    })),
    categoryIds: response.categoryIds ?? [],
    tags: response.tags ?? [],
    searchHints: response.searchHints ?? [],
    assets: (response.assets ?? []).map((asset) => ({
      id: required(asset.id, '歌曲资源响应缺少 ID'),
      type: required(asset.type, '歌曲资源响应缺少类型'),
      uri: required(asset.uri, '歌曲资源响应缺少 URI'),
      version: asset.version ?? 0,
      mimeType: asset.mimeType,
      size: asset.size ?? 0,
      hash: asset.hash,
      state: required(asset.state, '歌曲资源响应缺少状态'),
    })),
  };
}

export async function listSongs(query: {
  query?: string;
  status?: SongStatus;
  categoryId?: string;
  page?: number;
  pageSize?: number;
}): Promise<{ items: SongOptionView[]; total: number }> {
  const response = await listSongsRequest({
    q: query.query || undefined,
    status: query.status,
    categoryId: query.categoryId,
    page: query.page ?? 1,
    pageSize: query.pageSize ?? 20,
  });
  return {
    items: (response.items ?? []).map((song) => {
      return {
        id: required(song.id, '歌曲响应缺少 ID'),
        title: required(song.title, '歌曲响应缺少标题'),
        artistLine: song.artistLine ?? '',
        status: songStatus(song.status),
        currentRevisionId: undefined,
        playCount: song.playCount ?? 0,
        deletion: songDeletion(song.deletion),
      };
    }),
    total: response.total ?? 0,
  };
}

export async function getSong(id: string): Promise<SongDetailView> {
  return toSongDetail(await getSongRequest({ id }));
}

export async function listSongRevisions(id: string): Promise<SongRevisionView[]> {
  const response = await listSongRevisionsRequest({ id });
  return response.map((revision) => ({
    id: required(revision.id, 'revision 响应缺少 ID'),
    songId: required(revision.songId, 'revision 响应缺少歌曲 ID'),
    revisionNumber: revision.revisionNumber ?? 0,
    status: revision.status as SongRevisionView['status'],
    note: revision.note,
    createdBy: revision.createdBy,
    createdByName: revision.createdByName,
    sourceSubmissionId: revision.sourceSubmissionId,
    createdAt: revision.createdAt,
    publishedAt: revision.publishedAt,
    current: revision.current ?? false,
    assets: (revision.assets ?? []).map((asset) => ({
      id: required(asset.id, '媒体资源响应缺少 ID'),
      type: required(asset.type, '媒体资源响应缺少类型'),
      version: asset.version ?? 0,
      mimeType: asset.mimeType,
      size: asset.size ?? 0,
      sha256: asset.sha256,
      state: required(asset.state, '媒体资源响应缺少状态'),
      locations: (asset.locations ?? []).map((location) => ({
        id: required(location.id, '资源位置响应缺少 ID'),
        provider: required(location.provider, '资源位置响应缺少提供方'),
        uri: required(location.uri, '资源位置响应缺少 URI'),
        priority: location.priority ?? 0,
        enabled: location.enabled ?? false,
      })),
    })),
  }));
}

export async function hideSong(id: string): Promise<SongDetailView> {
  await ensureCsrfCookie();
  return toSongDetail(await hideSongRequest({ id }));
}

export async function restoreSong(id: string): Promise<SongDetailView> {
  await ensureCsrfCookie();
  return toSongDetail(await restoreSongRequest({ id }));
}

export async function requestSongDeletion(id: string): Promise<SongDetailView> {
  await ensureCsrfCookie();
  return toSongDetail(await requestSongDeletionRequest({ id }));
}

export async function cancelSongDeletion(id: string): Promise<SongDetailView> {
  await ensureCsrfCookie();
  return toSongDetail(await cancelSongDeletionRequest({ id }));
}

export async function activateSongRevision(
  id: string,
  revisionId: string,
): Promise<SongDetailView> {
  await ensureCsrfCookie();
  return toSongDetail(await activateSongRevisionRequest({ id, revisionId }));
}
