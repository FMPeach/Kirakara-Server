import { describe, expect, it, vi } from 'vitest';
import {
  buildSubmissionDraft,
  MAX_SUBMISSION_TAGS,
  tagValue,
} from '../src/features/submissions/form-model';

describe('submission form model', () => {
  it('keeps artistLine independent while preserving editable artist sources', async () => {
    const artistLine = 'Aiobahn +81; 超てんちゃん (CV: 天城サリー)';
    const resolveTag = vi.fn(async () => ({
      tagId: '20',
      submittedText: 'Future Bass',
      resolution: 'MATCHED' as const,
    }));

    const draft = await buildSubmissionDraft(
      {
        title: ' INTERNET YAMERO ',
        artistLine,
        coverColor: '#12abEF',
        artists: [
          {
            artistId: '3',
            role: 'lead_vocal',
            display: true,
            matchSource: 'USER',
          },
        ],
        categoryId: '8',
        tagValues: [tagValue('20')],
        searchHints: ['  Internet ', 'internet', 'ＮＡＮＡ', 'nana', '电波'],
      },
      resolveTag,
    );

    expect(draft.artistLine).toBe(artistLine);
    expect(draft.artists).toEqual([
      {
        artistId: '3',
        role: 'lead_vocal',
        display: true,
        matchSource: 'USER',
        matchScore: undefined,
      },
    ]);
    expect(draft.coverColor).toBe('12abEF');
    expect(draft.categoryIds).toEqual(['8']);
    expect(draft.tags).toHaveLength(1);
    expect(draft.searchHints).toEqual(['Internet', 'ＮＡＮＡ', '电波']);
    expect(resolveTag).toHaveBeenCalledWith('tag:20');
  });

  it('rejects more than ten unique tag chips before creating pending tags', async () => {
    const resolveTag = vi.fn();
    await expect(buildSubmissionDraft(
      {
        tagValues: Array.from(
          { length: MAX_SUBMISSION_TAGS + 1 },
          (_, index) => `new-${index}`,
        ),
      },
      resolveTag,
    )).rejects.toThrow('最多选择 10 个标签');
    expect(resolveTag).not.toHaveBeenCalled();
  });

  it('defaults newly added artist relations to vocal', async () => {
    const draft = await buildSubmissionDraft(
      {
        artists: [{ artistId: '4', display: true }],
      },
      vi.fn(),
    );

    expect(draft.artists).toEqual([{
      artistId: '4',
      role: 'vocal',
      display: true,
      matchSource: 'USER',
      matchScore: undefined,
    }]);
  });
});
