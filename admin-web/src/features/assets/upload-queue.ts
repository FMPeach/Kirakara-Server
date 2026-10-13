import type { AssetType } from './api';

export type UploadQueueStatus = 'queued' | 'preparing' | 'uploading';

export interface UploadQueueItem {
  id: number;
  type: AssetType;
  file: File;
  sourceFilename: string;
  status: UploadQueueStatus;
  progress: number;
}

export function enqueueUpload(
  queue: UploadQueueItem[],
  item: Pick<UploadQueueItem, 'id' | 'type' | 'file'>,
): UploadQueueItem[] {
  const queuedIndex = queue.findIndex(
    (current) => current.type === item.type && current.status === 'queued',
  );
  const next = {
    ...item,
    sourceFilename: item.file.name,
    status: 'queued' as const,
    progress: 0,
  };
  if (queuedIndex < 0) {
    return [...queue, next];
  }
  return queue.map((current, index) => index === queuedIndex ? next : current);
}

export function startNextUpload(queue: UploadQueueItem[]): UploadQueueItem[] {
  if (queue.some((item) => item.status !== 'queued')) {
    return queue;
  }
  const nextIndex = queue.findIndex((item) => item.status === 'queued');
  if (nextIndex < 0) {
    return queue;
  }
  return queue.map((item, index) => index === nextIndex
    ? { ...item, status: 'preparing' as const }
    : item);
}

export function markUploadStarted(
  queue: UploadQueueItem[],
  id: number,
  file: File,
): UploadQueueItem[] {
  return queue.map((item) => item.id === id
    ? { ...item, file, status: 'uploading' as const, progress: 0 }
    : item);
}

export function updateUploadProgress(
  queue: UploadQueueItem[],
  id: number,
  progress: number,
): UploadQueueItem[] {
  const normalized = Math.max(0, Math.min(100, progress));
  return queue.map((item) => item.id === id
    ? { ...item, progress: Math.max(item.progress, normalized) }
    : item);
}

export function finishUpload(
  queue: UploadQueueItem[],
  id: number,
): UploadQueueItem[] {
  return queue.filter((item) => item.id !== id);
}
