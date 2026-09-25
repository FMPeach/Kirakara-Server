import { ensureCsrfCookie } from '@/features/auth/api';
import {
  createArtist as createArtistRequest,
  createPendingArtist as createPendingArtistRequest,
  deleteArtist as deleteArtistRequest,
  getArtist as getArtistRequest,
  getArtistDeletePreview as getArtistDeletePreviewRequest,
  listArtists as listArtistsRequest,
  listArtistSongReferences as listArtistSongReferencesRequest,
  suggestArtists as suggestArtistsRequest,
  updateArtist as updateArtistRequest,
} from '@/services/kirakara/artistController';

export type ArtistStatus = 'ACTIVE' | 'PENDING' | 'DISABLED';

export interface ArtistAlias {
  id?: string;
  alias: string;
  language?: string;
}

export interface ArtistView {
  id: string;
  name: string;
  type: string;
  note?: string;
  avatarUri?: string;
  status: ArtistStatus;
  categoryIds: string[];
}

export interface ArtistDetailView {
  artist: ArtistView;
  aliases: ArtistAlias[];
}

export interface ArtistMutationInput {
  name: string;
  type: string;
  note?: string;
  avatarUri?: string;
  status: ArtistStatus;
  aliases: Array<{ alias: string; language?: string }>;
  categoryIds: string[];
}

export interface ArtistSuggestionView {
  id: string;
  name: string;
  type: string;
  status: ArtistStatus;
  matchType: string;
  matchedText: string;
}

export interface ArtistDeletePreviewView {
  artistId: string;
  artistName: string;
  songCount: number;
  deletable: boolean;
}

export interface ArtistSongReferenceView {
  id: string;
  title: string;
  artistLine: string;
  status: string;
  primaryArtist: boolean;
  relatedArtist: boolean;
  credited: boolean;
}

export interface ArtistQuery {
  query?: string;
  status?: ArtistStatus;
  page: number;
  pageSize: number;
}

function artistStatus(value?: string): ArtistStatus {
  if (value !== 'ACTIVE' && value !== 'PENDING' && value !== 'DISABLED') {
    throw new Error('歌手响应包含未知状态');
  }
  return value;
}

function toArtist(response: API.ArtistSummary): ArtistView {
  if (!response.id || !response.name || !response.type) {
    throw new Error('歌手响应缺少必要字段');
  }
  return {
    id: response.id,
    name: response.name,
    type: response.type,
    note: response.note,
    avatarUri: response.avatarUri,
    status: artistStatus(response.status),
    categoryIds: response.categoryIds ?? [],
  };
}

function toDetail(response: API.ArtistDetail): ArtistDetailView {
  if (!response.artist) {
    throw new Error('歌手详情响应缺少主体');
  }
  return {
    artist: toArtist(response.artist),
    aliases: (response.aliases ?? []).map((alias) => {
      if (!alias.alias) {
        throw new Error('歌手别名响应缺少名称');
      }
      return { id: alias.id, alias: alias.alias, language: alias.language };
    }),
  };
}

export async function listArtists(query: ArtistQuery) {
  const response = await listArtistsRequest({
    q: query.query || undefined,
    status: query.status,
    page: query.page,
    pageSize: query.pageSize,
  });
  return {
    items: (response.items ?? []).map(toArtist),
    page: response.page ?? query.page,
    pageSize: response.pageSize ?? query.pageSize,
    total: response.total ?? 0,
  };
}

export async function getArtist(id: string): Promise<ArtistDetailView> {
  return toDetail(await getArtistRequest({ id }));
}

export async function createArtist(
  input: ArtistMutationInput,
): Promise<ArtistDetailView> {
  await ensureCsrfCookie();
  return toDetail(await createArtistRequest(input));
}

export async function createPendingArtist(name: string): Promise<ArtistDetailView> {
  await ensureCsrfCookie();
  return toDetail(await createPendingArtistRequest({ name }));
}

export async function updateArtist(
  id: string,
  input: ArtistMutationInput,
): Promise<ArtistDetailView> {
  await ensureCsrfCookie();
  return toDetail(await updateArtistRequest({ id }, input));
}

export async function getArtistDeletePreview(
  id: string,
): Promise<ArtistDeletePreviewView> {
  const response = await getArtistDeletePreviewRequest({ id });
  if (!response.artistId || !response.artistName) {
    throw new Error('歌手删除预检响应缺少必要字段');
  }
  return {
    artistId: response.artistId,
    artistName: response.artistName,
    songCount: response.songCount ?? 0,
    deletable: response.deletable ?? false,
  };
}

export async function listArtistSongReferences(
  id: string,
  page: number,
  pageSize: number,
): Promise<{ items: ArtistSongReferenceView[]; total: number }> {
  const response = await listArtistSongReferencesRequest({ id, page, pageSize });
  return {
    items: (response.items ?? []).map((song) => {
      if (!song.id || !song.title || !song.status) {
        throw new Error('歌手歌曲引用响应缺少必要字段');
      }
      return {
        id: song.id,
        title: song.title,
        artistLine: song.artistLine ?? '',
        status: song.status,
        primaryArtist: song.primaryArtist ?? false,
        relatedArtist: song.relatedArtist ?? false,
        credited: song.credited ?? false,
      };
    }),
    total: response.total ?? 0,
  };
}

export async function deleteArtist(id: string): Promise<void> {
  await ensureCsrfCookie();
  await deleteArtistRequest({ id });
}

export async function suggestArtists(
  query: string,
  limit = 10,
): Promise<ArtistSuggestionView[]> {
  const response = await suggestArtistsRequest({ q: query, limit });
  return response.map((suggestion) => {
    if (
      !suggestion.id ||
      !suggestion.name ||
      !suggestion.type ||
      !suggestion.matchType ||
      !suggestion.matchedText
    ) {
      throw new Error('歌手建议响应缺少必要字段');
    }
    return {
      id: suggestion.id,
      name: suggestion.name,
      type: suggestion.type,
      status: artistStatus(suggestion.status),
      matchType: suggestion.matchType,
      matchedText: suggestion.matchedText,
    };
  });
}
