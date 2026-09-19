import { listSongs as listSongsRequest } from '@/services/kirakara/songController';

export interface SongOptionView {
  id: string;
  title: string;
  artistLine: string;
  status: string;
}

export async function listSongs(query: {
  query?: string;
  page?: number;
  pageSize?: number;
}): Promise<{ items: SongOptionView[]; total: number }> {
  const response = await listSongsRequest({
    q: query.query || undefined,
    page: query.page ?? 1,
    pageSize: query.pageSize ?? 20,
  });
  return {
    items: (response.items ?? []).map((song) => {
      if (!song.id || !song.title) {
        throw new Error('歌曲响应缺少必要字段');
      }
      return {
        id: song.id,
        title: song.title,
        artistLine: song.artistLine ?? '',
        status: song.status ?? 'DRAFT',
      };
    }),
    total: response.total ?? 0,
  };
}
