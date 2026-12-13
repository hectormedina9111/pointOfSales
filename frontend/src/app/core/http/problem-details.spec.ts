import { HttpErrorResponse } from '@angular/common/http';

import { readProblemDetail, resolveErrorCode } from './problem-details';

function httpError(status: number, error: unknown = null): HttpErrorResponse {
  return new HttpErrorResponse({ status, error, url: '/api/v1/products' });
}

describe('resolveErrorCode', () => {
  it('returns network for a status 0 error, even when the body carries a code', () => {
    expect(resolveErrorCode(httpError(0))).toBe('network');
    expect(resolveErrorCode(httpError(0, { code: 'PRODUCT_NOT_FOUND' }))).toBe('network');
  });

  it('returns the code from the problem body when it is present', () => {
    expect(resolveErrorCode(httpError(404, { code: 'PRODUCT_NOT_FOUND', detail: 'Not found' }))).toBe(
      'PRODUCT_NOT_FOUND',
    );
  });

  it('prefers the problem code over the status mapping', () => {
    expect(resolveErrorCode(httpError(423, { code: 'CUSTOM_LOCK' }))).toBe('CUSTOM_LOCK');
    expect(resolveErrorCode(httpError(400, { code: 'BAD_PRICE', errors: [] }))).toBe('BAD_PRICE');
  });

  it('maps a 423 without a code to ACCOUNT_LOCKED', () => {
    expect(resolveErrorCode(httpError(423, { detail: 'Locked' }))).toBe('ACCOUNT_LOCKED');
  });

  it('maps a 400 with field errors and no code to VALIDATION_FAILED', () => {
    const body = { errors: [{ field: 'name', message: 'must not be blank' }] };

    expect(resolveErrorCode(httpError(400, body))).toBe('VALIDATION_FAILED');
  });

  it('maps a 400 without field errors to generic', () => {
    expect(resolveErrorCode(httpError(400, { detail: 'Bad request' }))).toBe('generic');
  });

  // CLAUDE.md says a 401 without code is deduced as INVALID_CREDENTIALS, but resolveErrorCode
  // does not map it yet. These tests pin the current behaviour; see the report for the gap.
  it('returns generic for a 401 without a code (no INVALID_CREDENTIALS mapping in the code)', () => {
    expect(resolveErrorCode(httpError(401, { detail: 'Bad credentials' }))).toBe('generic');
  });

  // Same gap as above: CLAUDE.md lists the 403 of the password-change filter, but no mapping exists.
  it('returns generic for a 403 without a code (no mapping in the code)', () => {
    expect(resolveErrorCode(httpError(403, { detail: 'Forbidden' }))).toBe('generic');
  });

  it('returns generic for a 500 without a body', () => {
    expect(resolveErrorCode(httpError(500))).toBe('generic');
  });

  it('returns generic when the body is not JSON (a plain string)', () => {
    expect(resolveErrorCode(httpError(502, '<html>Bad gateway</html>'))).toBe('generic');
  });

  it('ignores a code that is not a string and falls back to the status mapping', () => {
    expect(resolveErrorCode(httpError(423, { code: 42 }))).toBe('ACCOUNT_LOCKED');
    expect(resolveErrorCode(httpError(500, { code: 42 }))).toBe('generic');
  });
});

describe('readProblemDetail', () => {
  it('returns the detail of a problem response', () => {
    expect(readProblemDetail(httpError(409, { detail: 'Stock is not enough' }))).toBe('Stock is not enough');
  });

  it('returns null when the body has no detail', () => {
    expect(readProblemDetail(httpError(409, { code: 'CONFLICT' }))).toBeNull();
  });

  it('returns null for errors that are not HTTP responses', () => {
    expect(readProblemDetail(new Error('boom'))).toBeNull();
  });
});
