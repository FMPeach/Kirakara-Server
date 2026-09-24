import type { SubmissionType } from './api';

export const submissionTypeLabels: Record<SubmissionType, string> = {
  NEW_SONG: '新歌投稿',
  EDIT_METADATA: '修改元数据',
  REPLACE_MEDIA: '替换资源',
  UPDATE_SONG: '歌曲更新',
};
