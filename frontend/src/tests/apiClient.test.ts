import { describe, it, expect } from 'vitest';
import { ApiError, apiErrorReason, describeApiError } from '../services/apiClient';

describe('API error presentation', () => {
  it('extracts structured errors and preserves plain codes', () => {
    expect(apiErrorReason('{"message":"STALE_RECOMMENDATION"}')).toBe('STALE_RECOMMENDATION');
    expect(apiErrorReason('BATCH_EXPIRED')).toBe('BATCH_EXPIRED');
  });
  it.each([
    [409, 'Batch code already exists in warehouse', 'Batch code already exists'],
    [409, 'STALE_RECOMMENDATION', 'Recommendations are outdated'],
    [409, 'BATCH_EXPIRED', 'Batch has expired'],
    [400, 'Expired batch cannot be ranked', 'Batch has expired'],
    [0, '', 'Connection unavailable'],
    [403, '', 'Access denied'],
    [404, '', 'Resource not found'],
    [404, 'Product not found', 'Product not found'],
    [404, 'Warehouse not found', 'Resource not found'],
    [500, 'internal stack trace', 'Server error'],
  ] as const)('maps %s %s', (status, reason, title) => {
    expect(describeApiError(new ApiError(status, reason), 'Try again').title).toBe(title);
  });
});
