import { queryOptions } from '@tanstack/react-query';
import { ensureCsrfCookie } from '@/features/auth/api';
import {
  getStorageSettings as getStorageSettingsRequest,
  getStorageStatus as getStorageStatusRequest,
  updateStorageSettings as updateStorageSettingsRequest,
} from '@/services/kirakara/storageController';

export type StorageMode = 'LOCAL' | 'S3';

export interface StorageSettingsView {
  activeMode: StorageMode;
  localRoot: string;
  publicBaseUri: string;
  localPublicBaseUri: string;
  s3Endpoint?: string;
  s3Region?: string;
  s3Bucket?: string;
  s3KeyPrefix: string;
  s3PublicBaseUri?: string;
  s3PathStyle: boolean;
  s3CredentialsConfigured: boolean;
  activeReady: boolean;
  issues: string[];
  updatedAt?: string;
}

export interface StorageSettingsInput {
  activeMode: StorageMode;
  publicBaseUri: string;
  localPublicBaseUri: string;
  s3Endpoint?: string;
  s3Region?: string;
  s3Bucket?: string;
  s3KeyPrefix?: string;
  s3PublicBaseUri?: string;
  s3PathStyle: boolean;
}

export interface StorageStatusView {
  activeMode: StorageMode;
  provider: string;
  ready: boolean;
  issues: string[];
}

function mode(value: string | undefined): StorageMode {
  if (value !== 'LOCAL' && value !== 'S3') {
    throw new Error('存储响应包含未知模式');
  }
  return value;
}

function toSettings(response: API.StorageSettingsView): StorageSettingsView {
  return {
    activeMode: mode(response.activeMode),
    localRoot: response.localRoot ?? '',
    publicBaseUri: response.publicBaseUri ?? 'http://localhost:7392/',
    localPublicBaseUri: response.localPublicBaseUri ?? '/media/',
    s3Endpoint: response.s3Endpoint,
    s3Region: response.s3Region,
    s3Bucket: response.s3Bucket,
    s3KeyPrefix: response.s3KeyPrefix ?? '',
    s3PublicBaseUri: response.s3PublicBaseUri,
    s3PathStyle: response.s3PathStyle ?? true,
    s3CredentialsConfigured: response.s3CredentialsConfigured ?? false,
    activeReady: response.activeReady ?? false,
    issues: response.issues ?? [],
    updatedAt: response.updatedAt,
  };
}

export async function getStorageSettings(): Promise<StorageSettingsView> {
  return toSettings(await getStorageSettingsRequest());
}

export async function updateStorageSettings(
  input: StorageSettingsInput,
): Promise<StorageSettingsView> {
  await ensureCsrfCookie();
  return toSettings(await updateStorageSettingsRequest(input));
}

export async function getStorageStatus(): Promise<StorageStatusView> {
  const response = await getStorageStatusRequest();
  return {
    activeMode: mode(response.activeMode),
    provider: response.provider ?? '',
    ready: response.ready ?? false,
    issues: response.issues ?? [],
  };
}

export function storageSettingsQueryOptions() {
  return queryOptions({
    queryKey: ['storage-settings'] as const,
    queryFn: getStorageSettings,
  });
}

export function storageStatusQueryOptions() {
  return queryOptions({
    queryKey: ['storage-status'] as const,
    queryFn: getStorageStatus,
  });
}
