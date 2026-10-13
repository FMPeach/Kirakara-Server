import type { AssetType } from './api';
import { prepareMp4FastStart } from './mp4-faststart';

export async function prepareSubmissionMedia(
  assetType: AssetType,
  file: File,
  onProgress?: (percent: number) => void,
): Promise<File> {
  if (assetType === 'video') {
    return prepareMp4FastStart(file, onProgress);
  }
  onProgress?.(100);
  return file;
}
