import type {
  MatchSource,
  SubmissionDraftInput,
  SubmissionTagInput,
} from './api';

export const MAX_SUBMISSION_TAGS = 10;
export const TAG_VALUE_PREFIX = 'tag:';

export interface SubmissionArtistFormRow {
  artistId?: string;
  role?: string;
  display?: boolean;
  matchSource?: MatchSource;
  matchScore?: number;
}

export interface SubmissionFormValues {
  title?: string;
  artistLine?: string;
  primaryArtistId?: string;
  coverColor?: string;
  submitterMessage?: string;
  artists?: SubmissionArtistFormRow[];
  categoryId?: string;
  tagValues?: string[];
  searchHints?: string[];
}

export type ResolveTagValue = (value: string) => Promise<SubmissionTagInput>;

export function tagValue(id: string): string {
  return `${TAG_VALUE_PREFIX}${id}`;
}

function uniqueSearchHints(values: string[]): string[] {
  const unique = new Map<string, string>();
  values.forEach((input) => {
    const value = input.trim();
    const normalized = value.normalize('NFKC').replace(/\s+/g, ' ').toLowerCase();
    if (normalized && !unique.has(normalized)) {
      unique.set(normalized, value);
    }
  });
  return [...unique.values()];
}

export async function buildSubmissionDraft(
  values: SubmissionFormValues,
  resolveTagValue: ResolveTagValue,
): Promise<SubmissionDraftInput> {
  const tagValues = [...new Set(values.tagValues ?? [])];
  if (tagValues.length > MAX_SUBMISSION_TAGS) {
    throw new Error(`每首歌曲最多选择 ${MAX_SUBMISSION_TAGS} 个标签`);
  }
  const resolvedTags = await Promise.all(
    tagValues.map((value) => resolveTagValue(value)),
  );
  const tags = [...new Map(
    resolvedTags.map((tag) => [tag.tagId, tag]),
  ).values()];
  return {
    title: values.title ?? '',
    // artistLine is intentionally copied verbatim. Artist relations are separate data.
    artistLine: values.artistLine ?? '',
    primaryArtistId: values.primaryArtistId || undefined,
    coverColor: values.coverColor?.replace(/^#/, '') || undefined,
    submitterMessage: values.submitterMessage?.trim() || undefined,
    artists: (values.artists ?? [])
      .filter((artist) => artist.artistId && artist.role?.trim())
      .map((artist) => ({
        artistId: artist.artistId as string,
        role: artist.role?.trim() as string,
        display: artist.display ?? true,
        matchSource: artist.matchSource ?? 'USER',
        matchScore: artist.matchScore,
      })),
    categoryIds: values.categoryId ? [values.categoryId] : [],
    tags,
    searchHints: uniqueSearchHints(values.searchHints ?? []),
  };
}
