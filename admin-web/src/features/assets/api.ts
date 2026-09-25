import { apiErrorMessage } from '@/features/api/errors';
import { ensureCsrfCookie } from '@/features/auth/api';
import { readCsrfToken } from '@/features/auth/csrf';
import { registerExternalAsset as registerExternalAssetRequest } from '@/services/kirakara/externalAssetController';
import {
  confirmUpload as confirmUploadRequest,
  prepareUpload as prepareUploadRequest,
} from '@/services/kirakara/uploadController';

export type AssetType = 'video' | 'vocal' | 'inst' | 'cover' | 'krl';

export interface SubmissionResourceView {
  id: string;
  type: string;
  provider: string;
  uri: string;
  originalFilename: string;
  mimeType?: string;
  size: number;
  sha256?: string;
  state: string;
}

export interface ExternalResourceInput {
  submissionId: string;
  assetType: AssetType;
  uri: string;
  originalFilename: string;
}

function required(value: string | undefined, message: string): string {
  if (!value) {
    throw new Error(message);
  }
  return value;
}

export function toSubmissionResource(
  response: API.SubmissionFileView,
): SubmissionResourceView {
  return {
    id: required(response.id, '资源响应缺少 ID'),
    type: required(response.type, '资源响应缺少类型'),
    provider: required(response.provider, '资源响应缺少存储提供方'),
    uri: required(response.uri, '资源响应缺少 URI'),
    originalFilename: required(response.originalFilename, '资源响应缺少文件名'),
    mimeType: response.mimeType,
    size: response.size ?? 0,
    sha256: response.sha256,
    state: required(response.state, '资源响应缺少状态'),
  };
}

function putFile(
  url: string,
  method: string,
  headers: Record<string, unknown>,
  file: File,
  onProgress?: (percent: number) => void,
): Promise<void> {
  return new Promise((resolve, reject) => {
    const request = new XMLHttpRequest();
    const sameOrigin = url.startsWith('/');
    request.open(method, url);
    request.withCredentials = sameOrigin;
    Object.entries(headers).forEach(([name, value]) => {
      if (typeof value === 'string') {
        request.setRequestHeader(name, value);
      }
    });
    if (sameOrigin) {
      const csrf = readCsrfToken();
      if (!csrf) {
        reject(new Error('缺少 CSRF Cookie，请刷新页面后重试'));
        return;
      }
      request.setRequestHeader('X-XSRF-TOKEN', csrf);
    }
    request.upload.onprogress = (event) => {
      if (event.lengthComputable) {
        onProgress?.(Math.round((event.loaded / event.total) * 100));
      }
    };
    request.onload = () => {
      if (request.status >= 200 && request.status < 300) {
        onProgress?.(100);
        resolve();
      } else {
        reject(new Error(apiErrorMessage(
          request.responseText,
          `资源上传失败（HTTP ${request.status}）`,
        )));
      }
    };
    request.onerror = () => reject(new Error(
      sameOrigin
        ? '本机资源上传失败'
        : '对象存储直传失败，请检查 bucket CORS 和网络配置',
    ));
    request.onabort = () => reject(new Error('资源上传已取消'));
    request.send(file);
  });
}

export async function uploadSubmissionResource(
  submissionId: string,
  assetType: AssetType,
  file: File,
  onProgress?: (percent: number) => void,
): Promise<SubmissionResourceView> {
  await ensureCsrfCookie();
  let prepared: API.PreparedUploadResponse;
  try {
    prepared = await prepareUploadRequest({
      submissionId,
      assetType,
      originalFilename: file.name,
      mimeType: file.type || 'application/octet-stream',
      size: file.size,
    });
  } catch (error) {
    throw new Error(apiErrorMessage(error, '无法准备资源上传'), { cause: error });
  }
  const uploadId = required(prepared.uploadId, '准备上传响应缺少会话 ID');
  const uploadUrl = required(prepared.uploadUrl, '准备上传响应缺少目标 URL');
  await putFile(
    uploadUrl,
    prepared.method ?? 'PUT',
    prepared.headers ?? {},
    file,
    onProgress,
  );
  await ensureCsrfCookie();
  try {
    return toSubmissionResource(await confirmUploadRequest({ uploadId }));
  } catch (error) {
    throw new Error(apiErrorMessage(error, '无法确认已上传资源'), { cause: error });
  }
}

export async function registerExternalResource(
  input: ExternalResourceInput,
): Promise<SubmissionResourceView> {
  await ensureCsrfCookie();
  try {
    return toSubmissionResource(await registerExternalAssetRequest(input));
  } catch (error) {
    throw new Error(apiErrorMessage(error, '无法登记外部资源'), { cause: error });
  }
}
