import { ApiError } from './errors'

export interface ApiConfig {
  origin: unknown
  development?: boolean
}

export function validateOrigin({ origin, development }: ApiConfig): string {
  if (typeof origin !== 'string' || !/^https?:\/\/[a-z0-9.:[\]-]+\/?$/i.test(origin) || origin.trim() !== origin) {
    throw new ApiError('configuration')
  }
  let url: URL
  try { url = new URL(origin) } catch { throw new ApiError('configuration') }
  const loopback = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
  // Compare the supplied hostname too, to reject URL parser aliases such as 127.1.
  const authority = origin.slice(origin.indexOf('://') + 3).replace(/\/$/, '').toLowerCase()
  const suppliedHost = authority.replace(/:\d+$/, '')
  if (suppliedHost !== url.hostname ||
      (url.protocol !== 'https:' && !(development && loopback))) {
    throw new ApiError('configuration')
  }
  return url.origin
}

// Spring's default firewall rejects encoded percent and semicolon in request paths.
const forbiddenSegment = /[/\\%;\p{Cc}\p{Zl}\p{Zp}]/u

export function encodeSegment(segment: string): string {
  if (!segment || segment === '.' || segment === '..' || forbiddenSegment.test(segment)) {
    throw new ApiError('request')
  }
  try { return encodeURIComponent(segment) } catch { throw new ApiError('request') }
}

export function encodeRepositoryPath(path: string): string {
  if (/^[a-z][a-z0-9+.-]*:/i.test(path)) throw new ApiError('request')
  return path.split('/').map(encodeSegment).join('/')
}

export type Query = Record<string, string | number | boolean | undefined>

export function operationUrl(origin: string, path: string, query: Query = {}): URL {
  const url = new URL(path, origin)
  if (url.origin !== origin || url.pathname !== path || path.includes('//') ||
      (path !== '/actuator/health' && !path.startsWith('/api/v1/'))) {
    throw new ApiError('request')
  }
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined) url.searchParams.set(key, String(value))
  }
  return url
}
