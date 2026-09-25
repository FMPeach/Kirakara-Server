import { describe, expect, it } from 'vitest';
import type { TagSuggestionView } from '../src/features/tags/api';
import {
  buildTagSearchChoices,
  tagChoiceForEnter,
} from '../src/components/SubmissionTagInput/model';

const futureBass: TagSuggestionView = {
  id: '7',
  name: 'Future Bass',
  status: 'ACTIVE',
  matchType: 'NAME_PREFIX',
  matchedText: 'Future Bass',
};

describe('submission tag input suggestions', () => {
  it('does not show choices before the user searches', () => {
    expect(buildTagSearchChoices('  ', [futureBass])).toEqual([]);
  });

  it('offers creation alongside related results without an exact match', () => {
    expect(buildTagSearchChoices('Future', [futureBass])).toEqual([
      { kind: 'existing', suggestion: futureBass },
      { kind: 'create', name: 'Future' },
    ]);
  });

  it('omits creation and binds the existing tag for an exact match', () => {
    const exact = { ...futureBass, matchType: 'NAME_EXACT' };
    expect(buildTagSearchChoices(' future   bass ', [exact])).toEqual([
      { kind: 'existing', suggestion: exact },
    ]);
    expect(tagChoiceForEnter('future bass', [exact])).toEqual({
      kind: 'existing',
      suggestion: exact,
    });
  });

  it('keeps Enter available for creating a new normalized chip', () => {
    expect(tagChoiceForEnter('  New   Tag  ', [futureBass])).toEqual({
      kind: 'create',
      name: 'New Tag',
    });
  });
});
