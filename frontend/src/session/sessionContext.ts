import { createContext, useCallback, useContext, useSyncExternalStore } from 'react'
import { ApiError } from '../api/errors'
import { policies, type PersistedRead } from '../operations/policy'
import type { OperationInput, PrivateSession, SessionStore } from './sessionStore'
import type { ReturnRoute } from './returnRoute'

interface SessionContextValue {
  store: SessionStore
  storeRevision: number
  recordPrivateVisit(entry: string): void
  rememberAnonymousVisit(entry: string, route?: ReturnRoute): void
  takeReturnRoute(): ReturnRoute | undefined
}

export const SessionContext = createContext<SessionContextValue | null>(null)
export const PrivateSessionContext = createContext<PrivateSession | null>(null)

export function useSessionBoundary() {
  const boundary = useContext(SessionContext)
  if (!boundary) throw new Error('A session provider is required.')
  return boundary
}

export function useSession() {
  const { store } = useSessionBoundary()
  const state = useSyncExternalStore(store.subscribe, store.getSnapshot)
  return { state, login: store.login, logout: store.logout }
}

export function usePrivateRequest() {
  const { request } = usePrivateSession()
  return useCallback(<K extends PersistedRead>(name: K, input: OperationInput<K>, signal?: AbortSignal) => {
    if (!Object.hasOwn(policies, name) || policies[name].effect !== 'persisted-read') {
      return Promise.reject(new ApiError('request'))
    }
    return request(name, input, signal)
  }, [request])
}

export function usePrivateSession() {
  const session = useContext(PrivateSessionContext)
  if (!session) throw new Error('An authenticated route is required.')
  return session
}
