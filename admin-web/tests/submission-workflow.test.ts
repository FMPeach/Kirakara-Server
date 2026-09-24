import { describe, expect, it } from 'vitest';
import type { SubmissionStatus, SubmissionSummaryView } from '../src/features/submissions/api';
import { canWithdrawSubmission, publishedSongToEdit } from '../src/features/submissions/workflow';

describe('creator submission actions', () => {
  it('allows the owner to withdraw only unapproved states', () => {
    const statuses: SubmissionStatus[] = [
      'DRAFT', 'SUBMITTED', 'REVIEWING', 'REJECTED', 'APPROVED', 'PUBLISHED',
    ];
    expect(statuses.map(canWithdrawSubmission)).toEqual([
      true, true, true, true, false, false,
    ]);
  });

  it('opens song editing only for a published record with a song result', () => {
    const submission = {
      id: '1', submitterId: '2', submitterName: '创作者', type: 'NEW_SONG',
      title: 'Song', artistLine: 'Artist', status: 'PUBLISHED', resultSongId: '8',
    } as SubmissionSummaryView;
    expect(publishedSongToEdit(submission)).toBe('8');
    expect(publishedSongToEdit({ ...submission, status: 'REJECTED' })).toBeUndefined();
    expect(publishedSongToEdit({ ...submission, resultSongId: undefined })).toBeUndefined();
  });
});
