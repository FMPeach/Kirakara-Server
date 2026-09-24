import { ensureCsrfCookie } from '@/features/auth/api';
import {
  beginSongEdit as beginSongEditRequest,
  createSubmission as createSubmissionRequest,
  deleteSubmission as deleteSubmissionRequest,
  getSubmission as getSubmissionRequest,
  listMySubmissions as listMySubmissionsRequest,
  matchSubmissionArtists as matchSubmissionArtistsRequest,
  reopenSubmission as reopenSubmissionRequest,
  submitSubmission as submitSubmissionRequest,
  updateSubmission as updateSubmissionRequest,
} from '@/services/kirakara/submissionController';

export type SubmissionType = 'NEW_SONG' | 'EDIT_METADATA' | 'REPLACE_MEDIA' | 'UPDATE_SONG';
export type SubmissionStatus =
  | 'DRAFT'
  | 'SUBMITTED'
  | 'REVIEWING'
  | 'APPROVED'
  | 'REJECTED'
  | 'PUBLISHED';
export type MatchSource = 'AUTO' | 'USER' | 'REVIEWER';
export type TagResolution = 'MATCHED' | 'NEW_PENDING' | 'MERGED' | 'REJECTED';

export interface SubmissionSummaryView {
  id: string;
  submitterId: string;
  submitterName: string;
  targetSongId?: string;
  type: SubmissionType;
  title: string;
  artistLine: string;
  primaryArtistId?: string;
  coverColor?: string;
  status: SubmissionStatus;
  submitterMessage?: string;
  reviewerMessage?: string;
  reviewerId?: string;
  reviewerName?: string;
  resultSongId?: string;
  publishedRevisionId?: string;
  createdAt?: string;
  updatedAt?: string;
  submittedAt?: string;
  reviewedAt?: string;
}

export interface SubmissionArtistView {
  id: string;
  name: string;
  status: 'ACTIVE' | 'PENDING' | 'DISABLED';
  role: string;
  display: boolean;
  order: number;
  matchSource: MatchSource;
  matchScore?: number;
}

export interface SubmissionTagView {
  id: string;
  name: string;
  status: 'ACTIVE' | 'PENDING' | 'MERGED' | 'DISABLED';
  submittedText: string;
  resolution: TagResolution;
  order: number;
}

export interface SubmissionValidationView {
  validForSubmit: boolean;
  issues: Array<{
    level: 'ERROR' | 'WARNING';
    code: string;
    field: string;
    message: string;
  }>;
  unmatchedArtistKeywords: string[];
  pendingArtistNames: string[];
  pendingTagNames: string[];
  missingResourceTypes: string[];
}

export interface SubmissionDetailView {
  submission: SubmissionSummaryView;
  artists: SubmissionArtistView[];
  categories: Array<{ id: string; name: string; status: string }>;
  tags: SubmissionTagView[];
  searchHints: string[];
  files: Array<{
    id: string;
    type: string;
    provider: string;
    uri: string;
    originalFilename: string;
    mimeType?: string;
    size: number;
    sha256?: string;
    state: string;
  }>;
  validation: SubmissionValidationView;
}

export interface SubmissionArtistInput {
  artistId: string;
  role: string;
  display: boolean;
  matchSource: MatchSource;
  matchScore?: number;
}

export interface SubmissionTagInput {
  tagId: string;
  submittedText: string;
  resolution: TagResolution;
}

export interface SubmissionDraftInput {
  title: string;
  artistLine: string;
  primaryArtistId?: string;
  coverColor?: string;
  submitterMessage?: string;
  artists: SubmissionArtistInput[];
  categoryIds: string[];
  tags: SubmissionTagInput[];
  searchHints: string[];
}

export interface ArtistKeywordMatchView {
  keyword: string;
  recommendedArtistId?: string;
  suggestions: Array<{
    id: string;
    name: string;
    type: string;
    matchType: string;
    matchedText: string;
  }>;
}

const submissionTypes: SubmissionType[] = [
  'NEW_SONG',
  'EDIT_METADATA',
  'REPLACE_MEDIA',
  'UPDATE_SONG',
];
const submissionStatuses: SubmissionStatus[] = [
  'DRAFT',
  'SUBMITTED',
  'REVIEWING',
  'APPROVED',
  'REJECTED',
  'PUBLISHED',
];
const matchSources: MatchSource[] = ['AUTO', 'USER', 'REVIEWER'];
const tagResolutions: TagResolution[] = [
  'MATCHED',
  'NEW_PENDING',
  'MERGED',
  'REJECTED',
];

function required(value: string | undefined, message: string): string {
  if (!value) {
    throw new Error(message);
  }
  return value;
}

function oneOf<T extends string>(
  value: string | undefined,
  values: readonly T[],
  message: string,
): T {
  if (!value || !values.includes(value as T)) {
    throw new Error(message);
  }
  return value as T;
}

export function toSubmissionSummary(
  response: API.SubmissionSummary,
): SubmissionSummaryView {
  return {
    id: required(response.id, '投稿响应缺少 ID'),
    submitterId: required(response.submitterId, '投稿响应缺少投稿者 ID'),
    submitterName: required(response.submitterName, '投稿响应缺少投稿者名称'),
    targetSongId: response.targetSongId,
    type: oneOf(response.type, submissionTypes, '投稿响应包含未知类型'),
    title: response.title ?? '',
    artistLine: response.artistLine ?? '',
    primaryArtistId: response.primaryArtistId,
    coverColor: response.coverColor,
    status: oneOf(response.status, submissionStatuses, '投稿响应包含未知状态'),
    submitterMessage: response.submitterMessage,
    reviewerMessage: response.reviewerMessage,
    reviewerId: response.reviewerId,
    reviewerName: response.reviewerName,
    resultSongId: response.resultSongId,
    publishedRevisionId: response.publishedRevisionId,
    createdAt: response.createdAt,
    updatedAt: response.updatedAt,
    submittedAt: response.submittedAt,
    reviewedAt: response.reviewedAt,
  };
}

export function toSubmissionDetail(
  response: API.SubmissionDetail,
): SubmissionDetailView {
  if (!response.submission) {
    throw new Error('投稿详情响应缺少主体');
  }
  return {
    submission: toSubmissionSummary(response.submission),
    artists: (response.artists ?? []).map((artist, order) => ({
      id: required(artist.id, '投稿歌手响应缺少 ID'),
      name: required(artist.name, '投稿歌手响应缺少名称'),
      status: oneOf(
        artist.status,
        ['ACTIVE', 'PENDING', 'DISABLED'] as const,
        '投稿歌手响应包含未知状态',
      ),
      role: required(artist.role, '投稿歌手响应缺少角色'),
      display: artist.display ?? true,
      order: artist.order ?? order,
      matchSource: oneOf(
        artist.matchSource,
        matchSources,
        '投稿歌手响应包含未知匹配来源',
      ),
      matchScore: artist.matchScore,
    })),
    categories: (response.categories ?? []).map((category) => ({
      id: required(category.id, '投稿分类响应缺少 ID'),
      name: required(category.name, '投稿分类响应缺少名称'),
      status: category.status ?? 'ACTIVE',
    })),
    tags: (response.tags ?? []).map((tag, order) => ({
      id: required(tag.id, '投稿标签响应缺少 ID'),
      name: required(tag.name, '投稿标签响应缺少名称'),
      status: oneOf(
        tag.status,
        ['ACTIVE', 'PENDING', 'MERGED', 'DISABLED'] as const,
        '投稿标签响应包含未知状态',
      ),
      submittedText: tag.submittedText ?? tag.name ?? '',
      resolution: oneOf(
        tag.resolution,
        tagResolutions,
        '投稿标签响应包含未知处理结果',
      ),
      order: tag.order ?? order,
    })),
    searchHints: response.searchHints ?? [],
    files: (response.files ?? []).map((file) => ({
      id: required(file.id, '投稿文件响应缺少 ID'),
      type: required(file.type, '投稿文件响应缺少类型'),
      provider: required(file.provider, '投稿文件响应缺少存储提供方'),
      uri: required(file.uri, '投稿文件响应缺少 URI'),
      originalFilename: required(file.originalFilename, '投稿文件响应缺少文件名'),
      mimeType: file.mimeType,
      size: file.size ?? 0,
      sha256: file.sha256,
      state: required(file.state, '投稿文件响应缺少状态'),
    })),
    validation: {
      validForSubmit: response.validation?.validForSubmit ?? false,
      issues: (response.validation?.issues ?? []).map((issue) => ({
        level: oneOf(
          issue.level,
          ['ERROR', 'WARNING'] as const,
          '投稿校验响应包含未知级别',
        ),
        code: required(issue.code, '投稿校验响应缺少代码'),
        field: required(issue.field, '投稿校验响应缺少字段'),
        message: required(issue.message, '投稿校验响应缺少说明'),
      })),
      unmatchedArtistKeywords:
        response.validation?.unmatchedArtistKeywords ?? [],
      pendingArtistNames: response.validation?.pendingArtistNames ?? [],
      pendingTagNames: response.validation?.pendingTagNames ?? [],
      missingResourceTypes: response.validation?.missingResourceTypes ?? [],
    },
  };
}

export async function listMySubmissions(query: {
  query?: string;
  type?: SubmissionType;
  status?: SubmissionStatus;
  page: number;
  pageSize: number;
}) {
  const response = await listMySubmissionsRequest({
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

export async function createSubmission(input: {
  type: SubmissionType;
  targetSongId?: string;
}): Promise<SubmissionDetailView> {
  await ensureCsrfCookie();
  return toSubmissionDetail(await createSubmissionRequest(input));
}

export async function beginSongEdit(songId: string): Promise<SubmissionDetailView> {
  await ensureCsrfCookie();
  return toSubmissionDetail(await beginSongEditRequest({ songId }));
}

export async function deleteSubmission(id: string): Promise<void> {
  await ensureCsrfCookie();
  await deleteSubmissionRequest({ id });
}

export async function reopenSubmission(id: string): Promise<SubmissionDetailView> {
  await ensureCsrfCookie();
  return toSubmissionDetail(await reopenSubmissionRequest({ id }));
}

export async function getSubmission(id: string): Promise<SubmissionDetailView> {
  return toSubmissionDetail(await getSubmissionRequest({ id }));
}

export async function saveSubmission(
  id: string,
  input: SubmissionDraftInput,
): Promise<SubmissionDetailView> {
  await ensureCsrfCookie();
  return toSubmissionDetail(await updateSubmissionRequest({ id }, input));
}

export async function matchSubmissionArtists(id: string): Promise<{
  submission: SubmissionDetailView;
  keywordMatches: ArtistKeywordMatchView[];
}> {
  await ensureCsrfCookie();
  const response = await matchSubmissionArtistsRequest({ id });
  if (!response.submission) {
    throw new Error('歌手匹配响应缺少投稿详情');
  }
  return {
    submission: toSubmissionDetail(response.submission),
    keywordMatches: (response.keywordMatches ?? []).map((match) => ({
      keyword: required(match.keyword, '歌手匹配响应缺少关键词'),
      recommendedArtistId: match.recommendedArtistId,
      suggestions: (match.suggestions ?? []).map((suggestion) => ({
        id: required(suggestion.id, '歌手建议响应缺少 ID'),
        name: required(suggestion.name, '歌手建议响应缺少名称'),
        type: required(suggestion.type, '歌手建议响应缺少类型'),
        matchType: required(suggestion.matchType, '歌手建议响应缺少匹配类型'),
        matchedText: required(suggestion.matchedText, '歌手建议响应缺少匹配文本'),
      })),
    })),
  };
}

export async function submitSubmission(id: string): Promise<SubmissionDetailView> {
  await ensureCsrfCookie();
  return toSubmissionDetail(await submitSubmissionRequest({ id }));
}
