import { createContext, useContext, useSyncExternalStore } from 'react'
import type { PrivateRequest, SessionStore } from './sessionStore'
import type { ReturnRoute } from './returnRoute'

interface SessionContextValue {
  store: SessionStore
  storeRevision: number
  recordPrivateVisit(entry: string): void
  rememberAnonymousVisit(entry: string, route?: ReturnRoute): void
  takeReturnRoute(): ReturnRoute | undefined
}

export const SessionContext = createContext<SessionContextValue | null>(null)
export const PrivateRequestContext = createContext<PrivateRequest | null>(null)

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
  const request = useContext(PrivateRequestContext)
  if (!request) throw new Error('An authenticated route is required.')
  return request
}
