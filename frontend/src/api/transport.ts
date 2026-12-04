import { ApiError, httpError } from './errors'
import { DispatchAttempt } from './dispatchAttempt'
import { operationUrl, type Query } from './url'
import { bearerToken } from './wire'
import { z } from 'zod'

export type FetchTransport = (url: URL, init: RequestInit) => Promise<Response>
export type Options = { signal?: AbortSignal; beforeDispatch?: () => void; dispatchAttempt?: DispatchAttempt }
export type BearerOptions = Options & { accessToken: string }

export type OperationRequest = {
  method: 'GET' | 'POST'
  path: string
  query?: Query
  body?: object
  validationFields?: readonly string[]
}
type Success<T> = { status: 200 | 201 | 202 | 204; schema: z.ZodType<T> }

const validationError = z.object({
  timestamp: z.iso.datetime({ offset: true }), status: z.literal(400),
  error: z.string(), message: z.string(), validationErrors: z.record(z.string(), z.string()).nullable(),
})

function checkAbort(signal?: AbortSignal, status?: number) {
  if (signal?.aborted) throw new ApiError('cancelled', status)
}

function jsonMedia(response: Response) {
  return /^application\/json$/i.test(response.headers.get('content-type')?.split(';')[0]?.trim() ?? '')
}

async function decodeJson(response: Response, signal?: AbortSignal): Promise<unknown> {
  let bytes: ArrayBuffer
  try { bytes = await response.arrayBuffer() } catch {
    checkAbort(signal, response.status)
    throw new ApiError('network', response.status)
  }
  checkAbort(signal, response.status)
  try {
    const value: unknown = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(bytes))
    return value
  } catch {
    throw new ApiError('encoding', response.status)
  }
}

async function validationFields(response: Response, fields: readonly string[], signal?: AbortSignal) {
  if (!fields.length || !jsonMedia(response)) return []
  try {
    const raw = await decodeJson(response, signal)
    const parsed = validationError.safeParse(raw)
    const map = parsed.success ? parsed.data.validationErrors : null
    return map ? fields.filter(key => Object.hasOwn(map, key)) : []
  } catch {
    checkAbort(signal, response.status)
    return []
  }
}

/** Internal transport. Feature code uses the named operations in client.ts. */
export function createTransport(origin: string, fetcher: FetchTransport) {
  return async function send<T>(request: OperationRequest, success: Success<T>, authenticated: boolean,
    options: Options | BearerOptions): Promise<T> {
    const { signal, dispatchAttempt } = options
    checkAbort(signal)
    const headers = new Headers({ Accept: 'application/json' })
    if (authenticated) {
      const token = bearerToken.safeParse('accessToken' in options ? options.accessToken : undefined)
      if (!token.success) throw new ApiError('request')
      headers.set('Authorization', 'Bearer ' + token.data)
    }

    const url = operationUrl(origin, request.path, request.query)
    const init: RequestInit = {
      method: request.method, headers, credentials: 'omit', redirect: 'error',
      cache: 'no-store', mode: 'cors', signal: signal ?? null,
    }
    if (request.method === 'POST' && request.body !== undefined) {
      headers.set('Content-Type', 'application/json')
      init.body = JSON.stringify(request.body)
    }

    let response: Response
    checkAbort(signal)
    options.beforeDispatch?.()
    checkAbort(signal)
    try {
      if (dispatchAttempt) DispatchAttempt.record(dispatchAttempt)
      response = await fetcher(url, init)
    } catch {
      checkAbort(signal)
      throw new ApiError('network')
    }
    checkAbort(signal, response.status)
    if (response.redirected || response.type === 'opaqueredirect') throw httpError(response.status)
    if (response.status !== success.status) {
      const fields = response.status === 400
        ? await validationFields(response, request.validationFields ?? [], signal) : []
      checkAbort(signal, response.status)
      throw httpError(response.status, fields)
    }
    let raw: unknown
    if (success.status !== 204) {
      if (!jsonMedia(response)) throw new ApiError('encoding', response.status)
      raw = await decodeJson(response, signal)
    }
    checkAbort(signal, response.status)
    const result = success.schema.safeParse(raw)
    checkAbort(signal, response.status)
    if (!result.success) throw new ApiError('contract', response.status)
    return result.data
  }
}
