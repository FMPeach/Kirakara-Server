import { ensureCsrfCookie } from '@/features/auth/api';
import {
  approveArtistReview as approveArtistReviewRequest,
  listArtistReviews as listArtistReviewsRequest,
  rejectArtistReview as rejectArtistReviewRequest,
} from '@/services/kirakara/artistReviewController';

export type ArtistReviewStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

export interface ArtistReviewView {
  id: string;
  artistId: string;
  name: string;
  type: string;
  note?: string;
  artistStatus: 'ACTIVE' | 'PENDING' | 'DISABLED';
  status: ArtistReviewStatus;
  submitterId: string;
  submitterName: string;
  reviewerId?: string;
  reviewerName?: string;
  reviewerMessage?: string;
  createdAt?: string;
  reviewedAt?: string;
}

export interface ArtistReviewDecisionInput {
  name: string;
  type: string;
  note?: string;
  message?: string;
}

const required = (value: string | undefined, message: string) => {
  if (!value) {
    throw new Error(message);
  }
  return value;
};

function toReview(response: API.ArtistReviewSummary): ArtistReviewView {
  const status = response.status;
  const artistStatus = response.artistStatus;
  if (!['PENDING', 'APPROVED', 'REJECTED'].includes(status ?? '')) {
    throw new Error('歌手审核响应包含未知状态');
  }
  if (!['ACTIVE', 'PENDING', 'DISABLED'].includes(artistStatus ?? '')) {
    throw new Error('歌手审核响应包含未知歌手状态');
  }
  return {
    id: required(response.id, '歌手审核响应缺少 ID'),
    artistId: required(response.artistId, '歌手审核响应缺少歌手 ID'),
    name: required(response.name, '歌手审核响应缺少名称'),
    type: required(response.type, '歌手审核响应缺少类型'),
    note: response.note,
    artistStatus: artistStatus as ArtistReviewView['artistStatus'],
    status: status as ArtistReviewStatus,
    submitterId: required(response.submitterId, '歌手审核响应缺少投稿者 ID'),
    submitterName: required(response.submitterName, '歌手审核响应缺少投稿者名称'),
    reviewerId: response.reviewerId,
    reviewerName: response.reviewerName,
    reviewerMessage: response.reviewerMessage,
    createdAt: response.createdAt,
    reviewedAt: response.reviewedAt,
  };
}

export async function listArtistReviews(query: {
  query?: string;
  status?: ArtistReviewStatus;
  page: number;
  pageSize: number;
}): Promise<{ items: ArtistReviewView[]; total: number }> {
  const response = await listArtistReviewsRequest({
    q: query.query || undefined,
    status: query.status,
    page: query.page,
    pageSize: query.pageSize,
  });
  return {
    items: (response.items ?? []).map(toReview),
    total: response.total ?? 0,
  };
}

export async function approveArtistReview(
  id: string,
  input: ArtistReviewDecisionInput,
): Promise<ArtistReviewView> {
  await ensureCsrfCookie();
  return toReview(await approveArtistReviewRequest({ id }, input));
}

export async function rejectArtistReview(
  id: string,
  message: string,
): Promise<ArtistReviewView> {
  await ensureCsrfCookie();
  return toReview(await rejectArtistReviewRequest({ id }, { message }));
}
