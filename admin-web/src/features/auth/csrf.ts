const csrfCookieName = 'XSRF-TOKEN';

export function readCsrfToken(): string | undefined {
  if (typeof document === 'undefined') {
    return undefined;
  }

  const prefix = `${csrfCookieName}=`;
  const encodedValue = document.cookie
    .split(';')
    .map((part) => part.trim())
    .find((part) => part.startsWith(prefix))
    ?.slice(prefix.length);

  if (!encodedValue) {
    return undefined;
  }

  try {
    return decodeURIComponent(encodedValue);
  } catch {
    return encodedValue;
  }
}

export function isUnsafeMethod(method?: string): boolean {
  return !['GET', 'HEAD', 'OPTIONS', 'TRACE'].includes(
    (method ?? 'GET').toUpperCase(),
  );
}
