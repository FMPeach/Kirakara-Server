import { describe, expect, it } from 'vitest';
import { buildReviewUpdate } from '../src/features/reviews/form-model';

describe('review form model', () => {
  it('keeps artistLine independent and marks corrected relations as reviewer-owned', () => {
    const result = buildReviewUpdate(
      {
        title: 'Corrected title',
        artistLine: 'Raw Artist + Character (CV: Voice)',
        primaryArtistId: '12',
        categoryIds: ['4', '4'],
        searchHints: ['kira', 'kira'],
      },
      [{
        key: 'artist:12',
        artistId: '12',
        artistName: 'Canonical Artist',
        role: 'creator',
        display: true,
      }],
      [{
        key: 'tag:8',
        tagId: '8',
        name: 'Pending tag',
        status: 'PENDING',
        submittedText: 'Corrected tag',
        resolution: 'NEW_PENDING',
      }],
    );

    expect(result.artistLine).toBe('Raw Artist + Character (CV: Voice)');
    expect(result.artists).toEqual([{
      artistId: '12',
      role: 'creator',
      display: true,
      matchSource: 'REVIEWER',
    }]);
    expect(result.categoryIds).toEqual(['4']);
    expect(result.searchHints).toEqual(['kira']);
  });
});
