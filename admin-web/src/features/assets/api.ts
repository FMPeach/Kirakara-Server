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

const LOCAL_CHUNK_RETRY_LIMIT = 3;

interface UploadStatusHeaders {
  offset: number;
  length: number;
  complete: boolean;
}

class UploadHttpError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.name = 'UploadHttpError';
    this.status = status;
  }
}

function numericHeader(request: XMLHttpRequest, name: string): number | undefined {
  const raw = request.getResponseHeader(name);
  if (raw === null) {
    return undefined;
  }
  const value = Number(raw);
  if (!Number.isSafeInteger(value) || value < 0) {
    throw new Error(`上传响应包含无效的 ${name}`);
  }
  return value;
}

function uploadStatusHeaders(
  request: XMLHttpRequest,
): UploadStatusHeaders | undefined {
  const offset = numericHeader(request, 'Upload-Offset');
  const length = numericHeader(request, 'Upload-Length');
  const completeHeader = request.getResponseHeader('Upload-Complete');
  if (offset === undefined && length === undefined && completeHeader === null) {
    return undefined;
  }
  if (offset === undefined || length === undefined
    || (completeHeader !== 'true' && completeHeader !== 'false')) {
    throw new Error('上传响应缺少有效的服务端进度');
  }
  return {
    offset,
    length,
    complete: completeHeader === 'true',
  };
}

function sendBlob(
  url: string,
  method: string,
  headers: Record<string, unknown>,
  body: Blob,
  progressBase: number,
  totalSize: number,
  onProgress?: (loadedBytes: number) => void,
): Promise<UploadStatusHeaders | undefined> {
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
        onProgress?.(Math.min(totalSize, progressBase + event.loaded));
      }
    };
    request.onload = () => {
      if (request.status >= 200 && request.status < 300) {
        onProgress?.(Math.min(totalSize, progressBase + body.size));
        try {
          resolve(uploadStatusHeaders(request));
        } catch (error) {
          reject(error);
        }
      } else {
        reject(new UploadHttpError(
          request.status,
          apiErrorMessage(
            request.responseText,
            `资源上传失败（HTTP ${request.status}）`,
          ),
        ));
      }
    };
    request.onerror = () => reject(new UploadHttpError(
      0,
      sameOrigin
        ? '本机资源上传失败'
        : '对象存储直传失败，请检查 bucket CORS 和网络配置',
    ));
    request.onabort = () => reject(new UploadHttpError(0, '资源上传已取消'));
    request.send(body);
  });
}

function readLocalUploadStatus(url: string): Promise<UploadStatusHeaders> {
  return new Promise((resolve, reject) => {
    const request = new XMLHttpRequest();
    request.open('HEAD', url);
    request.withCredentials = true;
    request.onload = () => {
      if (request.status >= 200 && request.status < 300) {
        try {
          const status = uploadStatusHeaders(request);
          if (!status) {
            reject(new Error('上传状态响应缺少服务端进度'));
            return;
          }
          resolve(status);
        } catch (error) {
          reject(error);
        }
      } else {
        reject(new UploadHttpError(
          request.status,
          apiErrorMessage(
            request.responseText,
            `无法读取上传进度（HTTP ${request.status}）`,
          ),
        ));
      }
    };
    request.onerror = () => reject(new UploadHttpError(0, '无法读取上传进度'));
    request.send();
  });
}

function retryableUploadError(error: unknown): boolean {
  return error instanceof UploadHttpError
    && (error.status === 0
      || error.status === 408
      || error.status === 409
      || error.status === 425
      || error.status === 429
      || error.status >= 500);
}

function retryDelay(attempt: number): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, 500 * (2 ** Math.max(0, attempt - 1)));
  });
}

export async function uploadLocalFileInChunks(
  url: string,
  method: string,
  headers: Record<string, unknown>,
  file: File,
  chunkSize: number,
  onProgress?: (percent: number) => void,
): Promise<void> {
  if (!Number.isSafeInteger(chunkSize) || chunkSize <= 0) {
    throw new Error('服务器返回的上传分片大小无效');
  }

  let offset = 0;
  let attempts = 0;
  let reportedPercent = 0;
  const reportBytes = (loadedBytes: number) => {
    const percent = Math.round((loadedBytes / file.size) * 100);
    reportedPercent = Math.max(reportedPercent, Math.min(100, percent));
    onProgress?.(reportedPercent);
  };

  while (offset < file.size) {
    const end = Math.min(file.size, offset + chunkSize);
    const body = file.slice(offset, end, file.type || 'application/octet-stream');
    const chunkHeaders = {
      ...headers,
      'Content-Range': `bytes ${offset}-${end - 1}/${file.size}`,
    };
    try {
      const response = await sendBlob(
        url,
        method,
        chunkHeaders,
        body,
        offset,
        file.size,
        reportBytes,
      );
      const nextOffset = response?.offset ?? end;
      if (response && response.length !== file.size) {
        throw new Error('服务器上传长度与本地文件不一致');
      }
      if (nextOffset <= offset || nextOffset > file.size) {
        throw new Error('服务器返回的上传偏移无效');
      }
      offset = nextOffset;
      attempts = 0;
      reportBytes(offset);
    } catch (error) {
      if (error instanceof UploadHttpError && error.status === 413) {
        throw new Error('上传分片仍被网关拒绝，请检查 Cloudflare 最大上传大小');
      }
      if (!retryableUploadError(error)) {
        throw error;
      }

      let status: UploadStatusHeaders | undefined;
      try {
        status = await readLocalUploadStatus(url);
      } catch {
        status = undefined;
      }
      if (status) {
        if (status.length !== file.size || status.offset > file.size) {
          throw new Error('服务器上传进度与本地文件不一致');
        }
        if (status.complete) {
          reportBytes(file.size);
          return;
        }
        if (status.offset !== offset) {
          offset = status.offset;
          attempts = 0;
          reportBytes(offset);
          continue;
        }
      }

      attempts += 1;
      if (attempts > LOCAL_CHUNK_RETRY_LIMIT) {
        throw error;
      }
      await retryDelay(attempts);
    }
  }
  reportBytes(file.size);
}

export async function uploadSubmissionResource(
  submissionId: string,
  assetType: AssetType,
  file: File,
  onProgress?: (percent: number) => void,
  sourceFilename = file.name,
): Promise<SubmissionResourceView> {
  await ensureCsrfCookie();
  let prepared: API.PreparedUploadResponse;
  try {
    prepared = await prepareUploadRequest({
      submissionId,
      assetType,
      originalFilename: sourceFilename,
      uploadFilename: file.name,
      mimeType: file.type || 'application/octet-stream',
      size: file.size,
    });
  } catch (error) {
    throw new Error(apiErrorMessage(error, '无法准备资源上传'), { cause: error });
  }
  const uploadId = required(prepared.uploadId, '准备上传响应缺少会话 ID');
  const uploadUrl = required(prepared.uploadUrl, '准备上传响应缺少目标 URL');
  if (prepared.transferMode === 'CHUNKED') {
    await uploadLocalFileInChunks(
      uploadUrl,
      prepared.method ?? 'PUT',
      prepared.headers ?? {},
      file,
      prepared.chunkSize ?? 0,
      onProgress,
    );
  } else {
    await sendBlob(
      uploadUrl,
      prepared.method ?? 'PUT',
      prepared.headers ?? {},
      file,
      0,
      file.size,
      (loadedBytes) => onProgress?.(Math.round((loadedBytes / file.size) * 100)),
    );
  }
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
