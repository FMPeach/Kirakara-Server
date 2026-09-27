import type {
  SubmissionArtistView,
  SubmissionDetailView,
  SubmissionTagInput,
} from '@/features/submissions/api';
import { tagValue } from '@/features/submissions/form-model';
import type { SubmissionReviewUpdateInput } from './api';

export const MAX_REVIEW_TAGS = 10;

export interface ReviewArtistRow {
  key: string;
  artistId?: string;
  artistName?: string;
  role?: string;
  display?: boolean;
}

export interface ReviewFormValues {
  title?: string;
  artistLine?: string;
  primaryArtistId?: string;
  coverColor?: string;
  reviewerMessage?: string;
  categoryIds?: string[];
  tagValues?: string[];
  searchHints?: string[];
}

export type ResolveReviewTagValue = (value: string) => Promise<SubmissionTagInput>;

function artistRow(artist: SubmissionArtistView, index: number): ReviewArtistRow {
  return {
    key: `artist:${artist.id}:${artist.role}:${index}`,
    artistId: artist.id,
    artistName: artist.name,
    role: artist.role,
    display: artist.display,
  };
}

export function reviewValuesFromDetail(detail: SubmissionDetailView): {
  form: ReviewFormValues;
  artists: ReviewArtistRow[];
} {
  return {
    form: {
      title: detail.submission.title,
      artistLine: detail.submission.artistLine,
      primaryArtistId: detail.submission.primaryArtistId,
      coverColor: detail.submission.coverColor,
      reviewerMessage: detail.submission.reviewerMessage,
      categoryIds: detail.categories.map((category) => category.id),
      tagValues: detail.tags
        .filter((tag) => tag.resolution !== 'REJECTED')
        .map((tag) => tagValue(tag.id)),
      searchHints: detail.searchHints,
    },
    artists: detail.artists.map(artistRow),
  };
}

export async function buildReviewUpdate(
  values: ReviewFormValues,
  artists: ReviewArtistRow[],
  resolveTagValue: ResolveReviewTagValue,
): Promise<SubmissionReviewUpdateInput> {
  const tagValues = [...new Set(values.tagValues ?? [])];
  if (tagValues.length > MAX_REVIEW_TAGS) {
    throw new Error(`每首歌曲最多保留 ${MAX_REVIEW_TAGS} 个标签`);
  }
  const resolvedTags = await Promise.all(
    tagValues.map((value) => resolveTagValue(value)),
  );
  const tags = [...new Map(
    resolvedTags.map((tag) => [tag.tagId, tag]),
  ).values()];
  const cleanArtists = artists.filter(
    (artist) => artist.artistId && artist.role?.trim(),
  );
  if (cleanArtists.length !== artists.length) {
    throw new Error('请补全或删除未完成的歌手关联行');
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
    tags: tags.map((tag) => ({
      tagId: tag.tagId,
      submittedText: tag.submittedText.trim(),
      resolution: tag.resolution,
    })),
    searchHints: [...new Set(
      (values.searchHints ?? []).map((value) => value.trim()).filter(Boolean),
    )],
  };
}
