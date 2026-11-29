import { describe, expect, it } from 'vitest';
import { serializeRequestParams } from '../src/features/http/query-params';

describe('management request query parameters', () => {
  it('percent-encodes square brackets inside artist names', () => {
    expect(serializeRequestParams({
      limit: 20,
      q: 'SawanoHiroyuki[nZk]',
    })).toBe('limit=20&q=SawanoHiroyuki%5BnZk%5D');
  });

  it('preserves repeated values and omits missing parameters', () => {
    expect(serializeRequestParams({
      status: ['ACTIVE', 'PENDING'],
      q: undefined,
    })).toBe('status=ACTIVE&status=PENDING');
  });
});
