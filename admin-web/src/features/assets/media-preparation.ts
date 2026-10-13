import type { AssetType } from './api';
import { prepareAdtsAacAsM4a } from './adts-m4a';
import { prepareMp4FastStart } from './mp4-faststart';

export async function prepareSubmissionMedia(
  assetType: AssetType,
  file: File,
  onProgress?: (percent: number) => void,
): Promise<File> {
  if (assetType === 'video') {
    return prepareMp4FastStart(file, onProgress);
  }
  if (assetType === 'vocal' || assetType === 'inst') {
    return prepareAdtsAacAsM4a(file, onProgress);
  }
  onProgress?.(100);
  return file;
}
