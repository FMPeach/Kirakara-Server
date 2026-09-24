import type { SubmissionStatus, SubmissionSummaryView } from './api';

export function canWithdrawSubmission(status: SubmissionStatus): boolean {
  return status !== 'APPROVED' && status !== 'PUBLISHED';
}

export function publishedSongToEdit(submission: SubmissionSummaryView): string | undefined {
  return submission.status === 'PUBLISHED' ? submission.resultSongId : undefined;
}
