import { QueryClient } from '@tanstack/react-query'
import type { createApiClient } from '../api/client'
import type { DispatchAttempt } from '../api/dispatchAttempt'
import { ApiError } from '../api/errors'
import { abortable, linkSignals } from './cancellation'

type Api = ReturnType<typeof createApiClient>
type PrivateApi = Omit<Api, 'health' | 'login' | 'register'>
export type PrivateOperation = keyof PrivateApi
export type OperationInput<K extends PrivateOperation> = Parameters<PrivateApi[K]>[0]
export type OperationOutput<K extends PrivateOperation> = Awaited<ReturnType<PrivateApi[K]>>
interface RequestLifecycle {
  dispatchAttempt?: DispatchAttempt
  beforeDispatch(): void
  settled(): void
}
export type PrivateRequest = <K extends PrivateOperation>(operation: K, input: OperationInput<K>,
  signal?: AbortSignal, lifecycle?: RequestLifecycle) => Promise<OperationOutput<K>>
type User = Awaited<ReturnType<Api['currentUser']>>
type Credentials = Parameters<Api['login']>[0]

export type SessionState =
  | { phase: 'anonymous' }
  | { phase: 'authenticating' | 'verifying'; generation: number }
  | { phase: 'authenticated'; generation: number; user: Readonly<User> }

export interface SessionClock {
  wall(): number
  monotonic(): number
  schedule(callback: () => void, milliseconds: number): () => void
}

const browserClock: SessionClock = {
  wall: () => Date.now(),
  monotonic: () => performance.now(),
  schedule(callback, milliseconds) {
    const timer = setTimeout(callback, milliseconds)
    return () => clearTimeout(timer)
  },
}

const lifetimeSeconds = 900
const lifetimeMs = lifetimeSeconds * 1000
const anonymous: SessionState = { phase: 'anonymous' }

export class SessionError extends Error {
  constructor(readonly kind: 'expired' | 'already-authenticated' | 'unavailable') {
    super({
      expired: 'The session has expired.',
      'already-authenticated': 'Sign out before starting another session.',
      unavailable: 'An active session is required.',
    }[kind])
    this.name = 'SessionError'
  }
}

class PrivateQueryClient extends QueryClient {
  override resumePausedMutations(): Promise<void> {
    // TanStack calls this on focus and reconnect even with retries disabled.
    return Promise.resolve()
  }
}

export interface PrivateSession {
  client: QueryClient
  request: PrivateRequest
  signal: AbortSignal
  isCurrent(): boolean
}

interface Owner {
  generation: number
  controller: AbortController
  startedWall: number
  startedMonotonic: number
  lastWall: number
  lastMonotonic: number
  cancelTimer?: () => void
  expired?: true
  token?: string
  privateSession?: PrivateSession
}

export function createSessionStore(api: Api, clock: SessionClock = browserClock) {
  let state = anonymous
  let generation = 0
  let current: Owner | undefined
  const subscribers = new Set<() => void>()

  function notify() {
    for (const notifySubscriber of subscribers) notifySubscriber()
  }

  function dispose(owner: Owner) {
    const privateSession = owner.privateSession
    delete owner.token
    delete owner.privateSession
    owner.cancelTimer?.()
    delete owner.cancelTimer
    owner.controller.abort()
    if (privateSession) {
      void privateSession.client.cancelQueries()
      privateSession.client.clear()
    }
  }

  function end(owner: Owner, expired = false) {
    if (current !== owner) return
    current = undefined
    state = anonymous
    if (expired) owner.expired = true
    dispose(owner)
    notify()
  }

  function remaining(owner: Owner, remember: boolean) {
    const wall = clock.wall()
    const monotonic = clock.monotonic()
    if (!Number.isSafeInteger(wall) || !Number.isFinite(monotonic) ||
        wall < owner.lastWall || monotonic < owner.lastMonotonic) return 0
    if (remember) {
      owner.lastWall = wall
      owner.lastMonotonic = monotonic
    }
    return lifetimeMs - Math.max(wall - owner.startedWall, monotonic - owner.startedMonotonic)
  }

  function requireOwner(owner: Owner) {
    if (current === owner && remaining(owner, true) <= 0) end(owner, true)
    if (owner.expired) throw new SessionError('expired')
    if (current !== owner) throw new ApiError('cancelled')
  }

  function schedule(owner: Owner) {
    const delay = remaining(owner, true)
    if (delay <= 0) end(owner, true)
    else owner.cancelTimer = clock.schedule(() => {
      if (current === owner) schedule(owner)
    }, Math.ceil(delay))
  }

  function recheck() {
    if (current && remaining(current, true) <= 0) end(current, true)
  }

  function requestFor(owner: Owner): PrivateRequest {
    return async <K extends PrivateOperation>(name: K, input: OperationInput<K>, signal?: AbortSignal,
      lifecycle?: RequestLifecycle): Promise<OperationOutput<K>> => {
      requireOwner(owner)
      if (!owner.token || !owner.privateSession) throw new SessionError('unavailable')
      if (!Object.hasOwn(api, name) || ['health', 'login', 'register'].includes(name)) throw new ApiError('request')
      const linked = linkSignals(owner.controller.signal, signal)
      try {
        const result = await abortable<OperationOutput<K>>(linked.signal, () => {
          requireOwner(owner)
          const token = owner.token
          if (!token) throw new SessionError('unavailable')
          // The key and arguments are paired by PrivateRequest. TS loses that pairing on a generic indexed call.
          const operation = api[name] as (data: OperationInput<K>,
            options: { accessToken: string; signal: AbortSignal; beforeDispatch?: () => void;
              dispatchAttempt?: DispatchAttempt }) => Promise<OperationOutput<K>>
          const pending = operation(input, { accessToken: token, signal: linked.signal,
            ...(lifecycle?.dispatchAttempt ? { dispatchAttempt: lifecycle.dispatchAttempt } : {}),
            ...(lifecycle ? { beforeDispatch: () => {
              requireOwner(owner)
              lifecycle.beforeDispatch()
              requireOwner(owner)
            } } : {}) })
          return lifecycle ? pending.finally(() => lifecycle.settled()) : pending
        })
        requireOwner(owner)
        if (linked.signal.aborted) throw new ApiError('cancelled')
        return result
      } catch (error) {
        requireOwner(owner)
        if (linked.signal.aborted) throw new ApiError('cancelled')
        if (error instanceof ApiError && error.status === 401) end(owner)
        throw error instanceof ApiError ? error : new ApiError('network')
      } finally {
        linked.dispose()
      }
    }
  }

  async function login({ email, password }: Credentials, signal?: AbortSignal): Promise<void> {
    if (signal?.aborted) throw new ApiError('cancelled')
    recheck()
    if (state.phase === 'authenticated') throw new SessionError('already-authenticated')
    const wall = clock.wall()
    const monotonic = clock.monotonic()
    if (!Number.isSafeInteger(wall + lifetimeMs) || !Number.isFinite(monotonic + lifetimeMs)) {
      throw new SessionError('expired')
    }
    const owner: Owner = {
      generation: ++generation, controller: new AbortController(), startedWall: wall, startedMonotonic: monotonic,
      lastWall: wall, lastMonotonic: monotonic,
    }
    const previous = current
    current = owner
    state = { phase: 'authenticating', generation: owner.generation }
    if (previous) dispose(previous)
    const linked = linkSignals(owner.controller.signal, signal)
    if (current === owner) schedule(owner)
    notify()
    try {
      const candidate = await abortable(linked.signal, () => {
        try {
          requireOwner(owner)
          return api.login({ email, password }, { signal: linked.signal })
        } finally {
          email = ''
          password = ''
        }
      })
      requireOwner(owner)
      if (linked.signal.aborted) throw new ApiError('cancelled')
      if (candidate.expiresIn !== lifetimeSeconds) throw new ApiError('contract', 200)
      state = { phase: 'verifying', generation: owner.generation }
      notify()
      const user = await abortable(linked.signal, () => {
        requireOwner(owner)
        return api.currentUser(undefined, { accessToken: candidate.accessToken, signal: linked.signal })
      })
      requireOwner(owner)
      if (linked.signal.aborted) throw new ApiError('cancelled')
      const client = new PrivateQueryClient({
        defaultOptions: {
          queries: { retry: false, networkMode: 'always', refetchOnWindowFocus: false, refetchOnReconnect: false, refetchOnMount: false },
          mutations: { retry: false, networkMode: 'always' },
        },
      })
      owner.token = candidate.accessToken
      owner.privateSession = {
        client, request: requestFor(owner), signal: owner.controller.signal,
        isCurrent() {
          if (current !== owner) return false
          recheck()
          return current === owner
        },
      }
      state = { phase: 'authenticated', generation: owner.generation, user: Object.freeze({ ...user }) }
      notify()
      requireOwner(owner)
    } catch (error) {
      requireOwner(owner)
      const cancelled = linked.signal.aborted
      end(owner)
      if (cancelled) throw new ApiError('cancelled')
      throw error instanceof ApiError ? error : new ApiError('network')
    } finally {
      linked.dispose()
    }
  }

  return {
    subscribe(callback: () => void) {
      subscribers.add(callback)
      return () => { subscribers.delete(callback) }
    },
    getSnapshot: () => state,
    getPrivate(generation: number) {
      return current?.generation === generation && remaining(current, false) > 0 ? current.privateSession : undefined
    },
    login,
    logout() { if (current) end(current) },
    recheck,
  }
}

export type SessionStore = ReturnType<typeof createSessionStore>
