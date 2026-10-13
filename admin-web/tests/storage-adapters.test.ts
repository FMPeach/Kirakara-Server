import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('@/features/auth/api', () => ({
  ensureCsrfCookie: vi.fn().mockResolvedValue(undefined),
}));
vi.mock('@/features/auth/csrf', () => ({
  readCsrfToken: vi.fn(() => 'csrf-test-token'),
}));
vi.mock('@/services/kirakara/storageController', () => ({
  getStorageSettings: vi.fn(),
  getStorageStatus: vi.fn(),
  updateStorageSettings: vi.fn(),
}));
vi.mock('@/services/kirakara/uploadController', () => ({
  prepareUpload: vi.fn(),
  confirmUpload: vi.fn(),
}));
vi.mock('@/services/kirakara/externalAssetController', () => ({
  registerExternalAsset: vi.fn(),
}));

import {
  registerExternalResource,
  uploadSubmissionResource,
} from '@/features/assets/api';
import {
  getStorageSettings,
  updateStorageSettings,
} from '@/features/storage/api';
import { registerExternalAsset } from '@/services/kirakara/externalAssetController';
import {
  getStorageSettings as getStorageSettingsRequest,
  updateStorageSettings as updateStorageSettingsRequest,
} from '@/services/kirakara/storageController';
import {
  confirmUpload,
  prepareUpload,
} from '@/services/kirakara/uploadController';

class FakeXmlHttpRequest {
  static instances: FakeXmlHttpRequest[] = [];
  static nextStatus = 204;
  static nextResponseText = '';
  static responses: Array<{
    status?: number;
    responseText?: string;
    headers?: Record<string, string>;
  }> = [];

  method = '';
  url = '';
  status: number;
  responseText: string;
  withCredentials = false;
  headers = new Map<string, string>();
  responseHeaders = new Map<string, string>();
  upload: { onprogress?: (event: ProgressEvent) => void } = {};
  onload?: () => void;
  onerror?: () => void;
  onabort?: () => void;

  constructor() {
    const response = FakeXmlHttpRequest.responses.shift();
    this.status = response?.status ?? FakeXmlHttpRequest.nextStatus;
    this.responseText = response?.responseText ?? FakeXmlHttpRequest.nextResponseText;
    Object.entries(response?.headers ?? {}).forEach(([name, value]) => {
      this.responseHeaders.set(name.toLowerCase(), value);
    });
    FakeXmlHttpRequest.instances.push(this);
  }

  open(method: string, url: string) {
    this.method = method;
    this.url = url;
  }

  setRequestHeader(name: string, value: string) {
    this.headers.set(name, value);
  }

  getResponseHeader(name: string) {
    return this.responseHeaders.get(name.toLowerCase()) ?? null;
  }

  send(file?: Blob) {
    const size = file?.size ?? 0;
    this.upload.onprogress?.({
      lengthComputable: true,
      loaded: size,
      total: size,
    } as ProgressEvent);
    this.onload?.();
  }
}

describe('storage feature adapters', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    FakeXmlHttpRequest.instances = [];
    FakeXmlHttpRequest.nextStatus = 204;
    FakeXmlHttpRequest.nextResponseText = '';
    FakeXmlHttpRequest.responses = [];
    vi.stubGlobal('XMLHttpRequest', FakeXmlHttpRequest);
  });

  it('keeps storage secrets outside the UI contract and maps safe defaults', async () => {
    vi.mocked(getStorageSettingsRequest).mockResolvedValue({
      activeMode: 'LOCAL',
      localRoot: 'D:\\media',
      publicBaseUri: 'https://song.example.test/',
      localPublicBaseUri: '/media/',
      s3CredentialsConfigured: false,
      activeReady: true,
      issues: [],
    });

    const settings = await getStorageSettings();

    expect(settings).toMatchObject({
      activeMode: 'LOCAL',
      publicBaseUri: 'https://song.example.test/',
      localPublicBaseUri: '/media/',
      s3KeyPrefix: '',
      s3PathStyle: true,
      s3CredentialsConfigured: false,
    });
    expect(settings).not.toHaveProperty('accessKey');
    expect(settings).not.toHaveProperty('secretKey');
  });

  it('passes only non-sensitive settings back to the generated client', async () => {
    vi.mocked(updateStorageSettingsRequest).mockResolvedValue({
      activeMode: 'S3',
      localRoot: 'D:\\media',
      publicBaseUri: 'https://song.example.test/',
      localPublicBaseUri: '/media/',
      s3Endpoint: 'https://s3.example.test',
      s3Region: 'test-1',
      s3Bucket: 'kirakara-test',
      s3KeyPrefix: 'incoming/',
      s3PublicBaseUri: 'https://media.example.test/',
      s3PathStyle: true,
      s3CredentialsConfigured: true,
      activeReady: true,
      issues: [],
    });

    await updateStorageSettings({
      activeMode: 'S3',
      publicBaseUri: 'https://song.example.test/',
      localPublicBaseUri: '/media/',
      s3Endpoint: 'https://s3.example.test',
      s3Region: 'test-1',
      s3Bucket: 'kirakara-test',
      s3KeyPrefix: 'incoming',
      s3PublicBaseUri: 'https://media.example.test/',
      s3PathStyle: true,
    });

    expect(updateStorageSettingsRequest).toHaveBeenCalledWith(
      expect.not.objectContaining({ accessKey: expect.anything(), secretKey: expect.anything() }),
    );
  });

  it('uploads local resources with same-origin credentials and CSRF before confirming', async () => {
    vi.mocked(prepareUpload).mockResolvedValue({
      uploadId: '00000000-0000-0000-0000-000000000001',
      assetType: 'krl',
      provider: 'local',
      method: 'PUT',
      uploadUrl: '/api/manage/uploads/local/test',
      headers: { 'Content-Type': 'application/json' },
    });
    vi.mocked(confirmUpload).mockResolvedValue({
      id: '9',
      type: 'krl',
      provider: 'local',
      uri: '/media/submissions/1/krl/test.krl',
      originalFilename: 'lyrics.krl',
      mimeType: 'application/json',
      size: 2,
      sha256: 'a'.repeat(64),
      state: 'READY',
    });
    const progress: number[] = [];
    const file = new File(['{}'], 'lyrics.krl', { type: 'application/json' });

    const resource = await uploadSubmissionResource('1', 'krl', file, (value) => {
      progress.push(value);
    });

    const direct = FakeXmlHttpRequest.instances[0];
    expect(direct).toMatchObject({ method: 'PUT', withCredentials: true });
    expect(direct.headers.get('X-XSRF-TOKEN')).toBe('csrf-test-token');
    expect(progress).toContain(100);
    expect(confirmUpload).toHaveBeenCalledWith({
      uploadId: '00000000-0000-0000-0000-000000000001',
    });
    expect(resource.sha256).toBe('a'.repeat(64));
  });

  it('sends the selected filename separately from the prepared upload filename', async () => {
    vi.mocked(prepareUpload).mockResolvedValue({
      uploadId: '00000000-0000-0000-0000-000000000007',
      assetType: 'vocal',
      provider: 'local',
      method: 'PUT',
      uploadUrl: '/api/manage/uploads/local/source-name-test',
      headers: { 'Content-Type': 'audio/mp4' },
    });
    vi.mocked(confirmUpload).mockResolvedValue({
      id: '18',
      type: 'vocal',
      provider: 'local',
      uri: '/media/submissions/1/vocal/prepared.m4a',
      originalFilename: 'selected.aac',
      mimeType: 'audio/mp4',
      size: 8,
      state: 'READY',
    });
    const prepared = new File(['prepared'], 'prepared.m4a', { type: 'audio/mp4' });

    await uploadSubmissionResource('1', 'vocal', prepared, undefined, 'selected.aac');

    expect(prepareUpload).toHaveBeenCalledWith({
      submissionId: '1',
      assetType: 'vocal',
      originalFilename: 'selected.aac',
      uploadFilename: 'prepared.m4a',
      mimeType: 'audio/mp4',
      size: prepared.size,
    });
  });

  it('splits local resources into server-sized chunks before confirming', async () => {
    vi.mocked(prepareUpload).mockResolvedValue({
      uploadId: '00000000-0000-0000-0000-000000000004',
      assetType: 'video',
      provider: 'local',
      method: 'PUT',
      uploadUrl: '/api/manage/uploads/local/chunked-test',
      transferMode: 'CHUNKED',
      chunkSize: 4,
      headers: { 'Content-Type': 'video/mp4' },
    });
    vi.mocked(confirmUpload).mockResolvedValue({
      id: '12',
      type: 'video',
      provider: 'local',
      uri: '/media/submissions/1/video/test.mp4',
      originalFilename: 'test.mp4',
      mimeType: 'video/mp4',
      size: 10,
      sha256: 'b'.repeat(64),
      state: 'READY',
    });
    FakeXmlHttpRequest.responses = [
      {
        headers: {
          'Upload-Offset': '4',
          'Upload-Length': '10',
          'Upload-Complete': 'false',
        },
      },
      {
        headers: {
          'Upload-Offset': '8',
          'Upload-Length': '10',
          'Upload-Complete': 'false',
        },
      },
      {
        headers: {
          'Upload-Offset': '10',
          'Upload-Length': '10',
          'Upload-Complete': 'true',
        },
      },
    ];
    const progress: number[] = [];

    await uploadSubmissionResource(
      '1',
      'video',
      new File(['0123456789'], 'test.mp4', { type: 'video/mp4' }),
      (value) => progress.push(value),
    );

    expect(FakeXmlHttpRequest.instances).toHaveLength(3);
    expect(FakeXmlHttpRequest.instances.map((request) => (
      request.headers.get('Content-Range')
    ))).toEqual([
      'bytes 0-3/10',
      'bytes 4-7/10',
      'bytes 8-9/10',
    ]);
    expect(FakeXmlHttpRequest.instances.every((request) => (
      request.withCredentials
        && request.headers.get('X-XSRF-TOKEN') === 'csrf-test-token'
    ))).toBe(true);
    expect(progress.at(-1)).toBe(100);
    expect(confirmUpload).toHaveBeenCalledWith({
      uploadId: '00000000-0000-0000-0000-000000000004',
    });
  });

  it('does not attach cookies or CSRF to an object-storage signed URL', async () => {
    vi.mocked(prepareUpload).mockResolvedValue({
      uploadId: '00000000-0000-0000-0000-000000000002',
      assetType: 'video',
      provider: 's3',
      method: 'PUT',
      uploadUrl: 'https://s3.example.test/bucket/key?X-Amz-Signature=test',
      headers: { 'Content-Type': 'video/mp4' },
    });
    vi.mocked(confirmUpload).mockResolvedValue({
      id: '10',
      type: 'video',
      provider: 's3',
      uri: 'https://media.example.test/key',
      originalFilename: 'video.mp4',
      mimeType: 'video/mp4',
      size: 5,
      state: 'READY',
    });

    await uploadSubmissionResource(
      '1',
      'video',
      new File(['video'], 'video.mp4', { type: 'video/mp4' }),
    );

    const direct = FakeXmlHttpRequest.instances[0];
    expect(direct.withCredentials).toBe(false);
    expect(direct.headers.has('X-XSRF-TOKEN')).toBe(false);
    expect(direct.headers.get('Content-Type')).toBe('video/mp4');
  });

  it('preserves the backend reason when preparing an upload is rejected', async () => {
    vi.mocked(prepareUpload).mockRejectedValue({
      response: {
        status: 400,
        data: {
          code: 'invalid_asset',
          message: '资源 MIME 类型与 video 不匹配',
        },
      },
    });

    await expect(uploadSubmissionResource(
      '17',
      'video',
      new File(['not-video'], 'background.bin', { type: 'application/pdf' }),
    )).rejects.toThrow('资源 MIME 类型与 video 不匹配');
    expect(FakeXmlHttpRequest.instances).toHaveLength(0);
  });

  it('preserves the backend reason when a local PUT is rejected', async () => {
    vi.mocked(prepareUpload).mockResolvedValue({
      uploadId: '00000000-0000-0000-0000-000000000003',
      assetType: 'video',
      provider: 'local',
      method: 'PUT',
      uploadUrl: '/api/manage/uploads/local/test',
      headers: { 'Content-Type': 'video/mp4' },
    });
    FakeXmlHttpRequest.nextStatus = 400;
    FakeXmlHttpRequest.nextResponseText = JSON.stringify({
      code: 'upload_size_mismatch',
      message: '请求体大小与准备上传时声明的大小不一致',
    });

    await expect(uploadSubmissionResource(
      '17',
      'video',
      new File(['video'], 'background.mp4', { type: 'video/mp4' }),
    )).rejects.toThrow('请求体大小与准备上传时声明的大小不一致');
    expect(confirmUpload).not.toHaveBeenCalled();
  });

  it('maps external registrations without inventing a hash', async () => {
    vi.mocked(registerExternalAsset).mockResolvedValue({
      id: '11',
      type: 'cover',
      provider: 'http',
      uri: 'https://media.example.test/cover.jpg',
      originalFilename: 'cover.jpg',
      mimeType: 'image/jpeg',
      size: 100,
      state: 'READY',
    });

    const resource = await registerExternalResource({
      submissionId: '1',
      assetType: 'cover',
      uri: 'https://media.example.test/cover.jpg',
      originalFilename: 'cover.jpg',
    });

    expect(resource.sha256).toBeUndefined();
  });
});
