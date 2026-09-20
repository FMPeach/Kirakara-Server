import type {
  SubmissionArtistView,
  SubmissionDetailView,
  SubmissionTagView,
} from '@/features/submissions/api';
import type { SubmissionReviewUpdateInput } from './api';

export const MAX_REVIEW_TAGS = 10;

export interface ReviewArtistRow {
  key: string;
  artistId?: string;
  artistName?: string;
  role?: string;
  display?: boolean;
}

export interface ReviewTagRow {
  key: string;
  tagId?: string;
  name?: string;
  status?: SubmissionTagView['status'];
  submittedText?: string;
  resolution?: SubmissionTagView['resolution'];
}

export interface ReviewFormValues {
  title?: string;
  artistLine?: string;
  primaryArtistId?: string;
  coverColor?: string;
  reviewerMessage?: string;
  categoryIds?: string[];
  searchHints?: string[];
}

function artistRow(artist: SubmissionArtistView, index: number): ReviewArtistRow {
  return {
    key: `artist:${artist.id}:${artist.role}:${index}`,
    artistId: artist.id,
    artistName: artist.name,
    role: artist.role,
    display: artist.display,
  };
}

function tagRow(tag: SubmissionTagView, index: number): ReviewTagRow {
  return {
    key: `tag:${tag.id}:${index}`,
    tagId: tag.id,
    name: tag.name,
    status: tag.status,
    submittedText: tag.submittedText,
    resolution: tag.resolution,
  };
}

export function reviewValuesFromDetail(detail: SubmissionDetailView): {
  form: ReviewFormValues;
  artists: ReviewArtistRow[];
  tags: ReviewTagRow[];
} {
  return {
    form: {
      title: detail.submission.title,
      artistLine: detail.submission.artistLine,
      primaryArtistId: detail.submission.primaryArtistId,
      coverColor: detail.submission.coverColor,
      reviewerMessage: detail.submission.reviewerMessage,
      categoryIds: detail.categories.map((category) => category.id),
      searchHints: detail.searchHints,
    },
    artists: detail.artists.map(artistRow),
    tags: detail.tags.map(tagRow),
  };
}

export function buildReviewUpdate(
  values: ReviewFormValues,
  artists: ReviewArtistRow[],
  tags: ReviewTagRow[],
): SubmissionReviewUpdateInput {
  if (tags.length > MAX_REVIEW_TAGS) {
    throw new Error(`每首歌曲最多保留 ${MAX_REVIEW_TAGS} 个标签`);
  }
  const cleanArtists = artists.filter(
    (artist) => artist.artistId && artist.role?.trim(),
  );
  const cleanTags = tags.filter(
    (tag) => tag.tagId && tag.submittedText?.trim() && tag.resolution,
  );
  if (cleanArtists.length !== artists.length) {
    throw new Error('请补全或删除未完成的歌手关联行');
  }
  if (cleanTags.length !== tags.length) {
    throw new Error('请补全或删除未完成的标签处理行');
  }
  return {
    title: values.title ?? '',
    // artistLine is a verbatim display string and never derives from artist rows.
    artistLine: values.artistLine ?? '',
    primaryArtistId: values.primaryArtistId || undefined,
    coverColor: values.coverColor?.replace(/^#/, '') || undefined,
    reviewerMessage: values.reviewerMessage?.trim() || undefined,
    artists: cleanArtists.map((artist) => ({
      artistId: artist.artistId as string,
      role: artist.role?.trim() as string,
      display: artist.display ?? true,
      matchSource: 'REVIEWER',
    })),
    categoryIds: [...new Set(values.categoryIds ?? [])],
    tags: cleanTags.map((tag) => ({
      tagId: tag.tagId as string,
      submittedText: tag.submittedText?.trim() as string,
      resolution: tag.resolution as SubmissionTagView['resolution'],
    })),
    searchHints: [...new Set(
      (values.searchHints ?? []).map((value) => value.trim()).filter(Boolean),
    )],
  };
}
