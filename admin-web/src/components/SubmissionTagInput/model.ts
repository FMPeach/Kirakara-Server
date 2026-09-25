import {
  normalizeTagTerm,
  type TagSuggestionView,
} from '@/features/tags/api';

export type TagSearchChoice =
  | { kind: 'existing'; suggestion: TagSuggestionView }
  | { kind: 'create'; name: string };

export function cleanTagInput(value: string): string {
  return value.normalize('NFKC').trim().replace(/\s+/gu, ' ');
}

export function isExactTagSuggestion(
  input: string,
  suggestion: TagSuggestionView,
): boolean {
  const normalized = normalizeTagTerm(input);
  return normalizeTagTerm(suggestion.name) === normalized
    || normalizeTagTerm(suggestion.matchedText) === normalized;
}

export function buildTagSearchChoices(
  input: string,
  suggestions: TagSuggestionView[],
): TagSearchChoice[] {
  const name = cleanTagInput(input);
  if (!name) {
    return [];
  }
  const available = [...new Map(
    suggestions
      .filter((suggestion) => (
        suggestion.status === 'ACTIVE' || suggestion.status === 'PENDING'
      ))
      .map((suggestion) => [suggestion.id, suggestion]),
  ).values()];
  const choices: TagSearchChoice[] = available.map((suggestion) => ({
    kind: 'existing',
    suggestion,
  }));
  if (!available.some((suggestion) => isExactTagSuggestion(name, suggestion))) {
    choices.push({ kind: 'create', name });
  }
  return choices;
}

export function tagChoiceForEnter(
  input: string,
  suggestions: TagSuggestionView[],
): TagSearchChoice | undefined {
  const name = cleanTagInput(input);
  if (!name) {
    return undefined;
  }
  const exact = suggestions.find((suggestion) => (
    (suggestion.status === 'ACTIVE' || suggestion.status === 'PENDING')
    && isExactTagSuggestion(name, suggestion)
  ));
  return exact
    ? { kind: 'existing', suggestion: exact }
    : { kind: 'create', name };
}
