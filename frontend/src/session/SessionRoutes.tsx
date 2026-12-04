import { QueryClientProvider } from '@tanstack/react-query'
import { useLayoutEffect, useRef } from 'react'
import { Outlet, useLocation, useNavigate } from 'react-router'
import { readReturnRoute, returnPath } from './returnRoute'
import { PrivateRequestContext, useSession, useSessionBoundary } from './sessionContext'

export function RequireSession() {
  const { state } = useSession()
  const boundary = useSessionBoundary()
  const navigate = useNavigate()
  const { pathname, key } = useLocation()
  const privateSession = state.phase === 'authenticated' ? boundary.store.getPrivate(state.generation) : undefined

  useLayoutEffect(() => {
    const { store } = boundary
    store.recheck()
    if (store.getSnapshot() !== state) return
    if (privateSession) {
      boundary.recordPrivateVisit(key)
      return
    }
    boundary.rememberAnonymousVisit(key, readReturnRoute(pathname))
    void navigate('/login', { replace: true })
  }, [boundary, key, navigate, pathname, privateSession, state])

  return privateSession && state.phase === 'authenticated'
    ? <QueryClientProvider key={boundary.storeRevision + ':' + state.generation} client={privateSession.client}>
        <PrivateRequestContext.Provider value={privateSession.request}><Outlet /></PrivateRequestContext.Provider>
      </QueryClientProvider>
    : null
}

export function AnonymousSessionRoute() {
  const { state } = useSession()
  const boundary = useSessionBoundary()
  const navigate = useNavigate()
  const redirectStarted = useRef<{ store: typeof boundary.store; generation: number } | undefined>(undefined)

  useLayoutEffect(() => {
    if (state.phase !== 'authenticated') return
    if (redirectStarted.current?.store === boundary.store && redirectStarted.current.generation === state.generation) return
    if (!boundary.store.getPrivate(state.generation)) {
      boundary.store.recheck()
      return
    }
    redirectStarted.current = { store: boundary.store, generation: state.generation }
    void navigate(returnPath(boundary.takeReturnRoute()), { replace: true })
  }, [boundary, navigate, state])

  return state.phase === 'authenticated' ? null : <Outlet />
}
