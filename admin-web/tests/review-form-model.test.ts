import { describe, expect, it, vi } from 'vitest';
import { buildReviewUpdate } from '../src/features/reviews/form-model';
import { tagValue } from '../src/features/submissions/form-model';

describe('review form model', () => {
  it('keeps artistLine independent and maps tag chips to review decisions', async () => {
    const resolveTag = vi.fn(async () => ({
      tagId: '8',
      submittedText: 'Corrected tag',
      resolution: 'NEW_PENDING' as const,
    }));
    const result = await buildReviewUpdate(
      {
        title: 'Corrected title',
        artistLine: 'Raw Artist + Character (CV: Voice)',
        primaryArtistId: '12',
        categoryIds: ['4', '4'],
        tagValues: [tagValue('8')],
        searchHints: ['kira', 'kira'],
      },
      [{
        key: 'artist:12',
        artistId: '12',
        artistName: 'Canonical Artist',
        role: 'creator',
        display: true,
      }],
      resolveTag,
    );

    expect(result.artistLine).toBe('Raw Artist + Character (CV: Voice)');
    expect(result.artists).toEqual([{
      artistId: '12',
      role: 'creator',
      display: true,
      matchSource: 'REVIEWER',
    }]);
    expect(result.categoryIds).toEqual(['4']);
    expect(result.tags).toEqual([{
      tagId: '8',
      submittedText: 'Corrected tag',
      resolution: 'NEW_PENDING',
    }]);
    expect(result.searchHints).toEqual(['kira']);
    expect(resolveTag).toHaveBeenCalledWith('tag:8');
  });

  it('defaults newly added review artist relations to vocal', async () => {
    const result = await buildReviewUpdate(
      { title: 'Song', artistLine: 'Artist' },
      [{ artistId: '13', display: false }],
      vi.fn(),
    );

    expect(result.artists).toEqual([{
      artistId: '13',
      role: 'vocal',
      display: false,
      matchSource: 'REVIEWER',
    }]);
  });
});
