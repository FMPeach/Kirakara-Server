import { describe, expect, it, vi } from 'vitest';
import {
  normalizeTagTerm,
  resolveTagEntryWith,
  type TagSuggestionView,
} from '../src/features/tags/resolution';

const existing: TagSuggestionView = {
  id: '7',
  name: 'Future Bass',
  status: 'ACTIVE',
  matchType: 'ALIAS_EXACT',
  matchedText: 'FutureBass',
};

describe('tag Enter-chip resolution', () => {
  it('normalizes compatibility width, whitespace and case', () => {
    expect(normalizeTagTerm('  Ｆｕｔｕｒｅ\u3000 ＢＡＳＳ ')).toBe('future bass');
  });

  it('binds an existing canonical tag when a name or alias matches', async () => {
    const createPending = vi.fn();
    const result = await resolveTagEntryWith(
      '  futurebass ',
      async () => [existing],
      createPending,
    );

    expect(result).toEqual({ source: 'existing', tag: existing });
    expect(createPending).not.toHaveBeenCalled();
  });

  it('creates a pending tag when no exact suggestion exists', async () => {
    const pending: TagSuggestionView = {
      id: '8',
      name: 'New Tag',
      status: 'PENDING',
      matchType: 'NAME_EXACT',
      matchedText: 'New Tag',
    };
    const createPending = vi.fn(async () => pending);
    const result = await resolveTagEntryWith(
      '  New   Tag ',
      async () => [],
      createPending,
    );

    expect(createPending).toHaveBeenCalledWith('New Tag');
    expect(result).toEqual({ source: 'created-pending', tag: pending });
  });
});
