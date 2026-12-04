import { useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { SessionContext } from './sessionContext'
import type { ReturnRoute } from './returnRoute'
import type { SessionStore } from './sessionStore'

export function SessionProvider({ store, children }: { store: SessionStore; children: ReactNode }) {
  const pending = useRef<{ store: SessionStore; route: ReturnRoute } | undefined>(undefined)
  // The provider shares the router's lifetime. Retain opaque keys, not private paths.
  const privateEntries = useRef(new Set<string>())
  const [binding, setBinding] = useState({ store, revision: 0 })
  if (binding.store !== store) setBinding({ store, revision: binding.revision + 1 })

  const boundary = useMemo(() => ({
    store,
    storeRevision: binding.revision,
    recordPrivateVisit(entry: string) { privateEntries.current.add(entry) },
    rememberAnonymousVisit(entry: string, route?: ReturnRoute) {
      pending.current = route && !privateEntries.current.has(entry) ? { store, route } : undefined
    },
    takeReturnRoute() {
      if (pending.current?.store !== store) return undefined
      const { route } = pending.current
      pending.current = undefined
      return route
    },
  }), [store, binding.revision])

  useLayoutEffect(() => () => {
    if (pending.current?.store === store) pending.current = undefined
    store.logout()
  }, [store])
  useEffect(() => {
    const check = () => store.recheck()
    window.addEventListener('focus', check)
    window.addEventListener('pageshow', check)
    document.addEventListener('visibilitychange', check)
    check()
    return () => {
      window.removeEventListener('focus', check)
      window.removeEventListener('pageshow', check)
      document.removeEventListener('visibilitychange', check)
    }
  }, [store])
  return <SessionContext.Provider value={boundary}>{children}</SessionContext.Provider>
}
