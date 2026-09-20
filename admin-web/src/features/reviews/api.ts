import { ensureCsrfCookie } from '@/features/auth/api';
import { toSongDetail, type SongDetailView } from '@/features/songs/api';
import {
  toSubmissionDetail,
  toSubmissionSummary,
  type SubmissionArtistInput,
  type SubmissionDetailView,
  type SubmissionStatus,
  type SubmissionSummaryView,
  type SubmissionTagInput,
  type SubmissionType,
} from '@/features/submissions/api';
import {
  approveSubmission as approveSubmissionRequest,
  getSubmissionReview as getSubmissionReviewRequest,
  listReviewQueue as listReviewQueueRequest,
  rejectSubmission as rejectSubmissionRequest,
  startSubmissionReview as startSubmissionReviewRequest,
  updateSubmissionReview as updateSubmissionReviewRequest,
} from '@/services/kirakara/submissionReviewController';

export interface ReviewActionView {
  id: string;
  reviewerId: string;
  reviewerName: string;
  action: 'START_REVIEW' | 'UPDATE' | 'APPROVE' | 'REJECT';
  message?: string;
  createdAt?: string;
}

export interface SubmissionReviewDetailView {
  submission: SubmissionDetailView;
  currentSong?: SongDetailView;
  publishedSong?: SongDetailView;
  actions: ReviewActionView[];
}

export interface SubmissionReviewUpdateInput {
  title: string;
  artistLine: string;
  primaryArtistId?: string;
  coverColor?: string;
  reviewerMessage?: string;
  artists: SubmissionArtistInput[];
  categoryIds: string[];
  tags: SubmissionTagInput[];
  searchHints: string[];
}

const reviewActions: ReviewActionView['action'][] = [
  'START_REVIEW',
  'UPDATE',
  'APPROVE',
  'REJECT',
];

function required(value: string | undefined, message: string): string {
  if (!value) {
    throw new Error(message);
  }
  return value;
}

export function toReviewDetail(
  response: API.SubmissionReviewDetail,
): SubmissionReviewDetailView {
  if (!response.submission) {
    throw new Error('审核详情响应缺少投稿主体');
  }
  return {
    submission: toSubmissionDetail(response.submission),
    currentSong: response.currentSong
      ? toSongDetail(response.currentSong)
      : undefined,
    publishedSong: response.publishedSong
      ? toSongDetail(response.publishedSong)
      : undefined,
    actions: (response.actions ?? []).map((action) => {
      if (!reviewActions.includes(action.action as ReviewActionView['action'])) {
        throw new Error('审核记录响应包含未知操作');
      }
      return {
        id: required(action.id, '审核记录响应缺少 ID'),
        reviewerId: required(action.reviewerId, '审核记录响应缺少审核员 ID'),
        reviewerName: required(action.reviewerName, '审核记录响应缺少审核员名称'),
        action: action.action as ReviewActionView['action'],
        message: action.message,
        createdAt: action.createdAt,
      };
    }),
  };
}

export async function listReviewQueue(query: {
  query?: string;
  type?: SubmissionType;
  status?: Exclude<SubmissionStatus, 'DRAFT'>;
  page: number;
  pageSize: number;
}): Promise<{ items: SubmissionSummaryView[]; total: number }> {
  const response = await listReviewQueueRequest({
    q: query.query || undefined,
    type: query.type,
    status: query.status,
    page: query.page,
    pageSize: query.pageSize,
  });
  return {
    items: (response.items ?? []).map(toSubmissionSummary),
    total: response.total ?? 0,
  };
}

export async function getSubmissionReview(
  id: string,
): Promise<SubmissionReviewDetailView> {
  return toReviewDetail(await getSubmissionReviewRequest({ id }));
}

export async function startSubmissionReview(
  id: string,
): Promise<SubmissionReviewDetailView> {
  await ensureCsrfCookie();
  return toReviewDetail(await startSubmissionReviewRequest({ id }));
}

export async function saveSubmissionReview(
  id: string,
  input: SubmissionReviewUpdateInput,
): Promise<SubmissionReviewDetailView> {
  await ensureCsrfCookie();
  return toReviewDetail(await updateSubmissionReviewRequest({ id }, input));
}

export async function approveSubmission(
  id: string,
  message?: string,
): Promise<SubmissionReviewDetailView> {
  await ensureCsrfCookie();
  return toReviewDetail(await approveSubmissionRequest({ id }, { message }));
}

export async function rejectSubmission(
  id: string,
  message: string,
): Promise<SubmissionReviewDetailView> {
  await ensureCsrfCookie();
  return toReviewDetail(await rejectSubmissionRequest({ id }, { message }));
}
