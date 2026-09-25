type UnknownRecord = Record<string, unknown>;

function asRecord(value: unknown): UnknownRecord | undefined {
  return typeof value === 'object' && value !== null
    ? value as UnknownRecord
    : undefined;
}

function parseJson(value: string): unknown {
  try {
    return JSON.parse(value) as unknown;
  } catch {
    return undefined;
  }
}

function errorPayload(error: unknown): UnknownRecord | undefined {
  if (typeof error === 'string') {
    return asRecord(parseJson(error));
  }

  const record = asRecord(error);
  if (!record) {
    return undefined;
  }

  const response = asRecord(record.response);
  const responseData = response ? asRecord(response.data) : undefined;
  return responseData ?? asRecord(record.data) ?? record;
}

function violationMessages(payload: UnknownRecord): string[] {
  if (!Array.isArray(payload.violations)) {
    return [];
  }
  return payload.violations.flatMap((value) => {
    const violation = asRecord(value);
    if (!violation || typeof violation.message !== 'string') {
      return [];
    }
    return typeof violation.field === 'string'
      ? [`${violation.field}：${violation.message}`]
      : [violation.message];
  });
}

/**
 * Keeps transport details out of pages while preserving the server's unified
 * ApiErrorResponse message. It also accepts a raw XHR response body.
 */
export function apiErrorMessage(error: unknown, fallback: string): string {
  const payload = errorPayload(error);
  const message = payload && typeof payload.message === 'string'
    ? payload.message.trim()
    : '';
  const violations = payload ? violationMessages(payload) : [];
  if (message && violations.length > 0) {
    return `${message}（${violations.join('；')}）`;
  }
  if (message) {
    return message;
  }
  return error instanceof Error && error.message.trim()
    ? error.message
    : fallback;
}
