function appendQueryValue(
  target: URLSearchParams,
  key: string,
  value: unknown,
): void {
  if (value === undefined || value === null) {
    return;
  }
  if (Array.isArray(value)) {
    value.forEach((item) => appendQueryValue(target, key, item));
    return;
  }
  if (value instanceof Date) {
    target.append(key, value.toISOString());
    return;
  }
  if (typeof value === 'object') {
    target.append(key, JSON.stringify(value));
    return;
  }
  target.append(key, String(value));
}

export function serializeRequestParams(params: unknown): string {
  if (!params || typeof params !== 'object') {
    return '';
  }

  const encoded = new URLSearchParams();
  Object.entries(params as Record<string, unknown>)
    .forEach(([key, value]) => appendQueryValue(encoded, key, value));
  return encoded.toString();
}
