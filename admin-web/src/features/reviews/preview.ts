import type { SubmissionReviewDetailView } from './api';
import type { SongDetailView } from '@/features/songs/api';

export const previewAssetTypes = ['video', 'vocal', 'inst', 'krl', 'cover'] as const;

export type PreviewAssetType = (typeof previewAssetTypes)[number];
export type PreviewAssetOrigin = 'SUBMISSION' | 'CURRENT' | 'PUBLISHED';

export interface ReviewPreviewAsset {
  id: string;
  type: PreviewAssetType;
  uri: string;
  mimeType?: string;
  origin: PreviewAssetOrigin;
}

export interface ReviewPreviewSource {
  key: 'proposed' | 'current';
  label: string;
  assets: Partial<Record<PreviewAssetType, ReviewPreviewAsset>>;
}

function isPreviewAssetType(value: string): value is PreviewAssetType {
  return previewAssetTypes.includes(value as PreviewAssetType);
}

function previewUri(uri: string): string {
  const localPrefix = '/media/';
  if (uri.startsWith(localPrefix)) {
    return `/api/manage/media/${uri.slice(localPrefix.length)}`;
  }
  return uri;
}

function songAssets(
  assets: SongDetailView['assets'],
  origin: Extract<PreviewAssetOrigin, 'CURRENT' | 'PUBLISHED'>,
): Partial<Record<PreviewAssetType, ReviewPreviewAsset>> {
  const result: Partial<Record<PreviewAssetType, ReviewPreviewAsset>> = {};
  (assets ?? []).forEach((asset) => {
    if (!isPreviewAssetType(asset.type) || !asset.uri || asset.state !== 'READY') {
      return;
    }
    result[asset.type] = {
      id: asset.id,
      type: asset.type,
      uri: previewUri(asset.uri),
      mimeType: asset.mimeType,
      origin,
    };
  });
  return result;
}

function submissionAssets(
  detail: SubmissionReviewDetailView,
): Partial<Record<PreviewAssetType, ReviewPreviewAsset>> {
  const result: Partial<Record<PreviewAssetType, ReviewPreviewAsset>> = {};
  detail.submission.files.forEach((asset) => {
    if (!isPreviewAssetType(asset.type) || !asset.uri || asset.state !== 'READY') {
      return;
    }
    result[asset.type] = {
      id: asset.id,
      type: asset.type,
      uri: previewUri(asset.uri),
      mimeType: asset.mimeType,
      origin: 'SUBMISSION',
    };
  });
  return result;
}

function sameAssets(
  left: ReviewPreviewSource['assets'],
  right: ReviewPreviewSource['assets'],
): boolean {
  return previewAssetTypes.every((type) => left[type]?.uri === right[type]?.uri);
}

export function buildReviewPreviewSources(
  detail: SubmissionReviewDetailView,
): ReviewPreviewSource[] {
  const currentAssets = songAssets(detail.currentSong?.assets ?? [], 'CURRENT');
  const publishedAssets = songAssets(detail.publishedSong?.assets ?? [], 'PUBLISHED');
  const submittedAssets = submissionAssets(detail);

  const proposedAssets = detail.submission.submission.status === 'PUBLISHED'
    && Object.keys(publishedAssets).length > 0
    ? publishedAssets
    : { ...currentAssets, ...submittedAssets };
  const proposed: ReviewPreviewSource = {
    key: 'proposed',
    label: detail.submission.submission.status === 'PUBLISHED'
      ? '已发布结果'
      : '本次投稿',
    assets: proposedAssets,
  };
  if (
    Object.keys(currentAssets).length === 0
    || sameAssets(proposedAssets, currentAssets)
  ) {
    return [proposed];
  }
  return [
    proposed,
    { key: 'current', label: '当前线上', assets: currentAssets },
  ];
}
