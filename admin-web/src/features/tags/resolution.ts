export type ResolvableTagStatus = 'ACTIVE' | 'PENDING';

export interface TagSuggestionView {
  id: string;
  name: string;
  status: ResolvableTagStatus;
  matchType: string;
  matchedText: string;
}

export interface ResolvedTagEntry {
  source: 'existing' | 'created-pending';
  tag: TagSuggestionView;
}

export function normalizeTagTerm(value: string): string {
  return value.normalize('NFKC').trim().replace(/\s+/gu, ' ').toLowerCase();
}

export async function resolveTagEntryWith(
  rawTerm: string,
  findSuggestions: (term: string) => Promise<TagSuggestionView[]>,
  createPending: (name: string) => Promise<TagSuggestionView>,
): Promise<ResolvedTagEntry> {
  const name = rawTerm.normalize('NFKC').trim().replace(/\s+/gu, ' ');
  const normalized = normalizeTagTerm(name);
  if (!normalized) {
    throw new Error('标签名称不能为空');
  }

  const suggestions = await findSuggestions(name);
  const existing = suggestions.find(
    (suggestion) =>
      normalizeTagTerm(suggestion.name) === normalized ||
      normalizeTagTerm(suggestion.matchedText) === normalized,
  );
  if (existing) {
    return { source: 'existing', tag: existing };
  }
  return { source: 'created-pending', tag: await createPending(name) };
}
