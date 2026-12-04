export type ApiErrorKind = 'configuration' | 'request' | 'cancelled' | 'network' | 'status'
  | 'authentication' | 'authorization' | 'not-found' | 'conflict' | 'rate-limit' | 'server'
  | 'encoding' | 'contract'

const messages: Record<ApiErrorKind, string> = {
  configuration: 'The API origin is invalid.',
  request: 'The request is invalid.',
  cancelled: 'The request was cancelled.',
  network: 'The API request could not be completed.',
  status: 'The API returned an unexpected status.',
  authentication: 'Authentication failed.',
  authorization: 'This operation is forbidden.',
  'not-found': 'Resource not found.',
  conflict: 'The operation conflicts with the current state.',
  'rate-limit': 'The API rate limit was reached.',
  server: 'The server could not complete the operation.',
  encoding: 'The response could not be decoded.',
  contract: 'The response did not match the API contract.',
}

export class ApiError extends Error {
  constructor(readonly kind: ApiErrorKind, readonly status?: number, readonly fields: readonly string[] = []) {
    super(messages[kind])
    this.name = 'ApiError'
  }
}

export function httpError(status: number, fields: readonly string[] = []) {
  const kinds: Partial<Record<number, ApiErrorKind>> = {
    400: 'request', 401: 'authentication', 403: 'authorization', 404: 'not-found',
    409: 'conflict', 429: 'rate-limit',
  }
  return new ApiError(kinds[status] ?? (status >= 500 && status < 600 ? 'server' : 'status'), status, fields)
}
