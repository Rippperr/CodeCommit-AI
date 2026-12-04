import { createContext, StrictMode, useContext, useState } from 'react'
import { focusManager, onlineManager, useQueryClient } from '@tanstack/react-query'
import { createMemoryRouter } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { act, fireEvent, render, screen } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { createApiClient } from '../../src/api/client'
import { abortable, linkSignals } from '../../src/session/cancellation'
import { SessionProvider } from '../../src/session/SessionProvider'
import { AnonymousSessionRoute, RequireSession } from '../../src/session/SessionRoutes'
import { readReturnRoute, returnPath } from '../../src/session/returnRoute'
import { usePrivateRequest, useSession } from '../../src/session/sessionContext'
import { createSessionStore, type SessionClock } from '../../src/session/sessionStore'
import { id, repo, user } from './api-fixtures'

const credentials = { email: 'synthetic@example.test', password: 'synthetic-session-password' }
const token = { accessToken: 'synthetic.session.marker', tokenType: 'Bearer', expiresIn: 900 }
const deepPath = '/repositories/' + id + '/jobs'
const GuardVersion = createContext(0)

function sessionRouter(initialPath: string, privateRoute = <h1>Private route</h1>) {
  function ProtectedBoundary() { return <RequireSession key={useContext(GuardVersion)} /> }
  return createMemoryRouter([
    { Component: AnonymousSessionRoute, children: [
      { path: '/login', element: <h1>Login route</h1> }, { path: '/register', element: <h1>Registration route</h1> },
    ] },
    { Component: ProtectedBoundary, children: [
      { path: '/', element: <h1>Overview route</h1> }, { path: '/repositories/:id/jobs', element: privateRoute },
    ] },
  ], { initialEntries: [initialPath] })
}

function deferred<T>() {
  let resolve!: (value: T) => void
  const result = new Promise<T>(done => { resolve = done })
  return { result, resolve }
}

function setup() {
  const fetcher = vi.fn<(url: URL, init: RequestInit) => Promise<Response>>()
  const api = createApiClient({ origin: 'https://session.example.test' }, fetcher)
  const now = { wall: 100_000, mono: 100 }
  const timers = new Map<() => void, number>()
  const clock: SessionClock = {
    wall: () => now.wall, monotonic: () => now.mono,
    schedule(callback, delay) {
      timers.set(callback, now.mono + delay)
      return () => { timers.delete(callback) }
    },
  }
  const store = createSessionStore(api, clock)
  function advance(milliseconds: number, fire = true) {
    now.wall += milliseconds
    now.mono += milliseconds
    if (fire) {
      for (const [callback, due] of [...timers]) {
        if (due <= now.mono) { timers.delete(callback); callback() }
      }
    }
  }
  function pending() {
    const started = deferred<RequestInit>()
    const response = deferred<Response>()
    fetcher.mockImplementationOnce((_url, init) => {
      started.resolve(init)
      // Deliberately ignores the signal so the generation checks are exercised.
      return response.result
    })
    return { started: started.result, respond: response.resolve }
  }
  function privateSession() {
    const state = store.getSnapshot()
    if (state.phase !== 'authenticated') throw new Error('Expected authenticated test session')
    const session = store.getPrivate(state.generation)
    if (!session) throw new Error('Expected private cache')
    return session
  }
  async function login(accessToken = token.accessToken) {
    fetcher.mockResolvedValueOnce(Response.json({ ...token, accessToken })).mockResolvedValueOnce(Response.json(user))
    await store.login(credentials)
    return privateSession()
  }
  return { fetcher, store, now, timers, advance, pending, login, privateSession }
}

it('publishes verified identity only after the candidate current-user request succeeds', async () => {
  const { store, fetcher, pending, privateSession } = setup()
  expect(store.getSnapshot()).toEqual({ phase: 'anonymous' })
  fetcher.mockResolvedValueOnce(Response.json(token))
  const verify = pending()
  const login = store.login(credentials)
  expect(store.getSnapshot()).toMatchObject({ phase: 'authenticating' })
  const request = await verify.started
  const state = store.getSnapshot()
  expect(state.phase).toBe('verifying')
  expect('generation' in state && store.getPrivate(state.generation)).toBeUndefined()
  expect(new Headers(request.headers).get('Authorization')).toBe('Bearer ' + token.accessToken)
  expect(new Headers(fetcher.mock.calls[0]?.[1].headers).has('Authorization')).toBe(false)
  verify.respond(Response.json(user))
  await login
  expect(store.getSnapshot()).toMatchObject({ phase: 'authenticated', user })
  expect(JSON.stringify(store.getSnapshot())).not.toContain(token.accessToken)
  expect(privateSession().client.getQueryCache().getAll()).toEqual([])
  store.logout()
})

it('returns sanitized login and verification failures and rejects invalid token responses and lifetimes', async () => {
  const { store, fetcher, timers } = setup()
  for (const [response, kind] of [
    [new Response(null, { status: 401 }), 'authentication'],
    [Response.json({ ...token, accessToken: 'invalid token' }), 'contract'],
    [Response.json({ ...token, expiresIn: Number.MAX_SAFE_INTEGER + 1 }), 'contract'],
    [Response.json({ ...token, expiresIn: 901 }), 'contract'],
  ] as const) {
    fetcher.mockClear().mockResolvedValueOnce(response)
    await expect(store.login(credentials)).rejects.toMatchObject({ kind })
    expect(fetcher).toHaveBeenCalledOnce()
    expect(store.getSnapshot().phase).toBe('anonymous')
    expect(timers.size).toBe(0)
  }
  fetcher.mockResolvedValueOnce(Response.json(token)).mockResolvedValueOnce(new Response(null, { status: 401 }))
  await expect(store.login(credentials)).rejects.toMatchObject({ status: 401 })
  expect(store.getSnapshot().phase).toBe('anonymous')
  expect(timers.size).toBe(0)
})

it('cancels login and verification independently and ignores completion after logout', async () => {
  const { store, fetcher, pending, timers } = setup()
  for (const phase of ['authenticating', 'verifying']) {
    if (phase === 'verifying') fetcher.mockResolvedValueOnce(Response.json(token))
    const operation = pending()
    const caller = new AbortController()
    const login = store.login(credentials, caller.signal)
    const request = await operation.started
    expect(store.getSnapshot().phase).toBe(phase)
    caller.abort('internal information')
    await expect(login).rejects.toMatchObject({ kind: 'cancelled', message: 'The request was cancelled.' })
    expect(request.signal?.aborted).toBe(true)
    operation.respond(Response.json(phase === 'verifying' ? user : token))
    expect(store.getSnapshot().phase).toBe('anonymous')
    expect(timers.size).toBe(0)
  }
  const old = pending()
  const result = store.login(credentials)
  await old.started
  store.logout()
  store.logout()
  old.respond(Response.json(token))
  await expect(result).rejects.toMatchObject({ kind: 'cancelled' })
  expect(store.getSnapshot().phase).toBe('anonymous')
})

it('supersedes obsolete login or verification without letting either publish', async () => {
  const { store, fetcher, pending, login, timers } = setup()
  for (const stage of ['login', 'verify']) {
    if (stage === 'verify') fetcher.mockResolvedValueOnce(Response.json(token))
    const old = pending()
    const result = store.login(credentials).catch((reason: unknown) => reason)
    const init = await old.started
    const oldTimer = [...timers.keys()][0]
    await login('new.session.marker')
    old.respond(Response.json(stage === 'verify' ? { ...user, displayName: 'Obsolete' } : token))
    oldTimer?.()
    expect(await result).toMatchObject({ kind: 'cancelled' })
    expect(init.signal?.aborted).toBe(true)
    expect(store.getSnapshot()).toMatchObject({ phase: 'authenticated', user })
    expect(timers.size).toBe(1)
    store.logout()
  }
})

it('expires at the submission deadline even when verification or timers are delayed', async () => {
  const { store, fetcher, pending, advance, privateSession, timers } = setup()
  const candidate = pending()
  const promise = store.login(credentials)
  await candidate.started
  advance(890_000, false)
  fetcher.mockResolvedValueOnce(Response.json(user))
  candidate.respond(Response.json(token))
  await promise
  const session = privateSession()
  advance(9999, false)
  fetcher.mockResolvedValueOnce(Response.json([repo]))
  await expect(session.request('listRepositories', undefined)).resolves.toEqual([repo])
  advance(1, false)
  const count = fetcher.mock.calls.length
  await expect(session.request('listRepositories', undefined)).rejects.toMatchObject({ kind: 'expired' })
  expect(fetcher).toHaveBeenCalledTimes(count)
  expect(timers.size).toBe(0)

  fetcher.mockResolvedValueOnce(Response.json(token))
  const verify = pending()
  const expired = store.login(credentials)
  const verification = await verify.started
  advance(900_000)
  await expect(expired).rejects.toMatchObject({ kind: 'expired' })
  expect(verification.signal?.aborted).toBe(true)
  expect(store.getSnapshot().phase).toBe('anonymous')
  verify.respond(Response.json(user))
})

it('rejects a late candidate and fails closed on clock rollback or a forward wall jump', async () => {
  const { store, fetcher, pending, advance, login, now, timers } = setup()
  const candidate = pending()
  const late = store.login(credentials)
  await candidate.started
  advance(900_000, false)
  candidate.respond(Response.json(token))
  await expect(late).rejects.toMatchObject({ kind: 'expired' })
  expect(fetcher).toHaveBeenCalledOnce()
  await login()
  now.wall -= 1
  store.recheck()
  expect(store.getSnapshot().phase).toBe('anonymous')
  await login()
  now.wall += 900_000
  store.recheck()
  expect(store.getSnapshot().phase).toBe('anonymous')
  await login()
  now.mono += 900_000
  store.recheck()
  expect(store.getSnapshot().phase).toBe('anonymous')
  expect(timers.size).toBe(0)
})

it('cancels stale success, failure and HTTP 401 while disposing the isolated old cache', async () => {
  const { store, pending, login } = setup()
  const old = await login()
  old.client.setQueryData(['private'], 'old-private-marker')
  const mutation = old.client.getMutationCache().build(old.client, { mutationFn: async () => 'old-mutation-marker' })
  await mutation.execute(undefined)
  const requests = []
  for (const response of [Response.json([repo]), new Response(null, { status: 500 }), new Response(null, { status: 401 })]) {
    const late = pending()
    const result = old.request('listRepositories', undefined).catch((reason: unknown) => reason)
    const init = await late.started
    requests.push({ late, result, init, response })
  }
  const pendingQuery = pending()
  const query = old.client.fetchQuery({
    queryKey: ['pending'], queryFn: ({ signal }) => old.request('listRepositories', undefined, signal),
  }).catch((reason: unknown) => reason)
  const queryInit = await pendingQuery.started
  store.logout()
  expect(queryInit.signal?.aborted).toBe(true)
  const next = await login('next.session.marker')
  expect(next.client).not.toBe(old.client)
  expect(old.client.getQueryCache().getAll()).toEqual([])
  expect(old.client.getMutationCache().getAll()).toEqual([])
  next.client.setQueryData(['private'], 'current-private-marker')
  for (const { late, result, init, response } of requests) {
    expect(init.signal?.aborted).toBe(true)
    late.respond(response)
    expect(await result).toMatchObject({ kind: 'cancelled' })
  }
  pendingQuery.respond(Response.json([repo]))
  await query
  expect(next.client.getQueryData(['pending'])).toBeUndefined()
  expect(next.client.getQueryData(['private'])).toBe('current-private-marker')
  await expect(old.request('listRepositories', undefined)).rejects.toMatchObject({ kind: 'cancelled' })
  expect(store.getSnapshot().phase).toBe('authenticated')
  store.logout()
})

it('ends only the owning session on authenticated HTTP 401 and preserves it on 403 or caller abort', async () => {
  const { store, fetcher, login, pending } = setup()
  const session = await login()
  const attempts = fetcher.mock.calls.length
  await expect(store.login(credentials)).rejects.toMatchObject({ kind: 'already-authenticated' })
  expect(fetcher).toHaveBeenCalledTimes(attempts)
  const aborted = new AbortController()
  aborted.abort()
  await expect(session.request('listRepositories', undefined, aborted.signal)).rejects.toMatchObject({ kind: 'cancelled' })
  expect(fetcher).toHaveBeenCalledTimes(attempts)
  const late = pending()
  const controller = new AbortController()
  const result = session.request('listRepositories', undefined, controller.signal)
  await late.started
  controller.abort()
  late.respond(new Response(null, { status: 401 }))
  await expect(result).rejects.toMatchObject({ kind: 'cancelled' })
  fetcher.mockResolvedValueOnce(new Response(null, { status: 403 }))
  await expect(session.request('listRepositories', undefined)).rejects.toMatchObject({ status: 403 })
  expect(store.getSnapshot().phase).toBe('authenticated')
  fetcher.mockResolvedValueOnce(new Response(null, { status: 401 }))
  await expect(session.request('listRepositories', undefined)).rejects.toMatchObject({ status: 401 })
  expect(store.getSnapshot().phase).toBe('anonymous')
})

it('suppresses generic paused-mutation resumption and clears a StrictMode provider on unmount', async () => {
  const { store, login, timers, pending } = setup()
  const windowAdd = vi.spyOn(window, 'addEventListener')
  const windowRemove = vi.spyOn(window, 'removeEventListener')
  const documentAdd = vi.spyOn(document, 'addEventListener')
  const documentRemove = vi.spyOn(document, 'removeEventListener')
  function Probe() { return <p>{useSession().state.phase}</p> }
  const view = render(<StrictMode><SessionProvider store={store}><Probe /></SessionProvider></StrictMode>)
  expect(screen.getByText('anonymous')).toBeVisible()
  await act(async () => { await login() })
  expect(screen.getByText('authenticated')).toBeVisible()
  const state = store.getSnapshot()
  if (state.phase !== 'authenticated') throw new Error('Expected authentication')
  const session = store.getPrivate(state.generation)!
  const resume = vi.spyOn(session.client.getMutationCache(), 'resumePausedMutations')
  await session.client.resumePausedMutations()
  expect(resume).not.toHaveBeenCalled()
  expect(session.client.getDefaultOptions().mutations).toMatchObject({ retry: false, networkMode: 'always' })
  const late = pending()
  const request = session.request('listRepositories', undefined)
  const init = await late.started
  view.unmount()
  await expect(request).rejects.toMatchObject({ kind: 'cancelled' })
  expect(init.signal?.aborted).toBe(true)
  expect(store.getSnapshot().phase).toBe('anonymous')
  expect(timers.size).toBe(0)
  for (const event of ['focus', 'pageshow']) {
    const registrations = windowAdd.mock.calls.filter(([name]) => name === event)
    expect(registrations).toHaveLength(2)
    for (const [name, listener] of registrations) expect(windowRemove).toHaveBeenCalledWith(name, listener)
  }
  const visibility = documentAdd.mock.calls.filter(([name]) => name === 'visibilitychange')
  expect(visibility).toHaveLength(2)
  for (const [name, listener] of visibility) expect(documentRemove).toHaveBeenCalledWith(name, listener)
  late.respond(Response.json([repo]))
})

it('reconstructs validated internal targets and discards sensitive navigation components', () => {
  const path = '/repositories/' + id + '/impact'
  expect(returnPath(readReturnRoute(path + '?private=marker#private-marker'))).toBe(path)
  expect(returnPath(readReturnRoute('/repositories/' + id))).toBe('/repositories/' + id)
  for (const destination of ['https://example.test' + path, '//' + path, 'javascript:alert(1)', '/\\evil.test',
    path + '/', path + '/..', '/repositories/%2e%2e/impact', path.replace('/impact', '/%69mpact'),
    '/repositories/' + id + '/upload', '/login', '/register', '/missing']) {
    expect(readReturnRoute(destination)).toBeUndefined()
    expect(returnPath(readReturnRoute(destination))).toBe('/')
  }
  expect(returnPath({ kind: 'repository', id: id + '?private=marker' })).toBe('/')
})

it('redirects a retained anonymous guard for an equal generation from a replacement store', async () => {
  const first = setup(), next = setup()
  await first.login()
  await next.login()
  expect(first.store.getSnapshot()).toMatchObject({ generation: 1 })
  expect(next.store.getSnapshot()).toMatchObject({ generation: 1 })
  const router = sessionRouter('/login')
  // Model navigation that has not changed the current route, retaining the same guard.
  const navigation = vi.spyOn(router, 'navigate').mockResolvedValueOnce(undefined)
  const view = render(<SessionProvider store={first.store}><RouterProvider router={router} /></SessionProvider>)
  expect(navigation).toHaveBeenCalledExactlyOnceWith('/', expect.objectContaining({ replace: true }))
  view.rerender(<SessionProvider store={next.store}><RouterProvider router={router} /></SessionProvider>)
  expect(await screen.findByRole('heading', { name: 'Overview route' })).toBeVisible()
  expect(navigation).toHaveBeenCalledTimes(2)
  expect(first.store.getSnapshot().phase).toBe('anonymous')
  expect(first.timers.size).toBe(0)
})

it('does not retain the terminated account target when the protected guard remounts', async () => {
  for (const reason of ['logout', 'expiry', '401', 'store replacement']) {
    const fixture = setup()
    const next = reason === 'store replacement' ? setup() : fixture
    const session = await fixture.login()
    const router = sessionRouter(deepPath)
    const application = (version: number, store = fixture.store) => <GuardVersion.Provider value={version}>
      <SessionProvider store={store}><RouterProvider router={router} /></SessionProvider>
    </GuardVersion.Provider>
    const view = render(application(0))
    expect(screen.getByRole('heading', { name: 'Private route' })).toBeVisible()
    await act(async () => {
      if (reason === 'logout') fixture.store.logout()
      if (reason === 'expiry') fixture.advance(900_000)
      if (reason === '401') {
        fixture.fetcher.mockResolvedValueOnce(new Response(null, { status: 401 }))
        await expect(session.request('listRepositories', undefined)).rejects.toMatchObject({ status: 401 })
      }
      view.rerender(application(1, next.store))
    })
    expect(await screen.findByRole('heading', { name: 'Login route' })).toBeVisible()
    await act(async () => { await next.login('replacement.account.fixture') })
    expect(await screen.findByRole('heading', { name: 'Overview route' })).toBeVisible()
    view.unmount()
  }
})

it('remounts private presentation state for equal-generation store replacement', async () => {
  const first = setup(), next = setup()
  const previous = await first.login()
  const replacement = await next.login()
  previous.client.setQueryData(['marker'], 'Private first account')
  replacement.client.setQueryData(['marker'], 'Private second account')
  function PrivateProbe() {
    const client = useQueryClient()
    const [viewState] = useState(() => client.getQueryData<string>(['marker']))
    return <h1>{viewState}</h1>
  }
  const router = sessionRouter(deepPath, <PrivateProbe />)
  const view = render(<SessionProvider store={first.store}><RouterProvider router={router} /></SessionProvider>)
  expect(screen.getByRole('heading', { name: 'Private first account' })).toBeVisible()
  view.rerender(<SessionProvider store={next.store}><RouterProvider router={router} /></SessionProvider>)
  expect(screen.getByRole('heading', { name: 'Private second account' })).toBeVisible()
  expect(screen.queryByText('Private first account')).toBeNull()
})

it('keeps a genuine anonymous destination through verification failure and consumes it once', async () => {
  const fixture = setup()
  const router = sessionRouter(deepPath + '?discard=marker#fragment')
  render(<SessionProvider store={fixture.store}><RouterProvider router={router} /></SessionProvider>)
  expect(await screen.findByRole('heading', { name: 'Login route' })).toBeVisible()
  fixture.fetcher.mockResolvedValueOnce(Response.json(token)).mockResolvedValueOnce(new Response(null, { status: 401 }))
  await act(async () => {
    await expect(fixture.store.login(credentials)).rejects.toMatchObject({ status: 401 })
  })
  expect(router.state.location.pathname).toBe('/login')
  await act(async () => { await fixture.login() })
  expect(await screen.findByRole('heading', { name: 'Private route' })).toBeVisible()
  expect(router.state.location).toMatchObject({ pathname: deepPath, search: '', hash: '' })
  for (const path of ['/register', '/login']) {
    await act(async () => { await router.navigate(path) })
    expect(await screen.findByRole('heading', { name: 'Overview route' })).toBeVisible()
    expect(router.state.location.pathname).toBe('/')
  }
})

it('removes private UI on expiry even when its request finishes after a new login', async () => {
  const fixture = setup()
  await fixture.login()
  const late = fixture.pending()
  const displayed = vi.fn()
  function PrivateProbe() {
    const request = usePrivateRequest()
    const [label, setLabel] = useState('Private route')
    return <><h1>{label}</h1><button type="button" onClick={() => {
      void request('listRepositories', undefined).then(result => {
        displayed()
        setLabel(result[0]?.name ?? 'Empty')
      }, () => undefined)
    }}>Read private data</button></>
  }
  const router = sessionRouter(deepPath, <PrivateProbe />)
  render(<SessionProvider store={fixture.store}><RouterProvider router={router} /></SessionProvider>)
  fireEvent.click(screen.getByRole('button', { name: 'Read private data' }))
  const init = await late.started
  act(() => fixture.advance(900_000))
  expect(await screen.findByRole('heading', { name: 'Login route' })).toBeVisible()
  expect(screen.queryByRole('heading', { name: 'Private route' })).toBeNull()
  expect(init.signal?.aborted).toBe(true)
  await act(async () => { await fixture.login('new.account.fixture') })
  await act(async () => { late.respond(Response.json([repo])) })
  expect(displayed).not.toHaveBeenCalled()
  expect(screen.getByRole('heading', { name: 'Overview route' })).toBeVisible()
})

it('releases the linked and race listeners on every supported dispatch outcome', async () => {
  for (const mode of ['owner pre-aborted', 'caller pre-aborted', 'early abort', 'owner abort', 'caller abort',
    'success', 'failed', 'synchronous throw']) {
    const owner = new AbortController()
    const caller = new AbortController()
    if (mode === 'owner pre-aborted') owner.abort('private owner reason')
    if (mode === 'caller pre-aborted') caller.abort('private caller reason')
    const ownerAdd = vi.spyOn(owner.signal, 'addEventListener')
    const ownerRemove = vi.spyOn(owner.signal, 'removeEventListener')
    const callerAdd = vi.spyOn(caller.signal, 'addEventListener')
    const callerRemove = vi.spyOn(caller.signal, 'removeEventListener')
    const link = linkSignals(owner.signal, caller.signal)
    const raceAdd = vi.spyOn(link.signal, 'addEventListener')
    const raceRemove = vi.spyOn(link.signal, 'removeEventListener')
    const response = deferred<string>()
    const started = deferred<void>()
    const failure = new Error('synthetic transport failure')
    const dispatch = vi.fn(() => {
      started.resolve()
      if (mode === 'synchronous throw') throw failure
      if (mode === 'failed') return Promise.reject(failure)
      return response.result
    })
    const result = abortable(link.signal, dispatch).finally(link.dispose).catch((error: unknown) => error)
    const preAborted = mode.endsWith('pre-aborted')
    if (mode === 'early abort') caller.abort('private early reason')
    if (!preAborted && mode !== 'early abort') await started.result
    if (mode === 'owner abort') owner.abort('private owner reason')
    if (mode === 'caller abort') caller.abort('private caller reason')
    if (mode === 'success') response.resolve('completed')
    const settled = await result
    if (mode === 'success') expect(settled).toBe('completed')
    else if (mode === 'failed' || mode === 'synchronous throw') expect(settled).toBe(failure)
    else expect(settled).toMatchObject({ kind: 'cancelled', message: 'The request was cancelled.' })
    expect(dispatch, mode).toHaveBeenCalledTimes(preAborted || mode === 'early abort' ? 0 : 1)
    for (const [add, remove] of [[ownerAdd, ownerRemove], [callerAdd, callerRemove], [raceAdd, raceRemove]] as const) {
      expect(add, mode).toHaveBeenCalledTimes(preAborted ? 0 : 1)
      for (const [event, listener] of add.mock.calls) expect(remove, mode).toHaveBeenCalledWith(event, listener)
    }
    response.resolve('late synthetic response')
  }
})

it('terminates pending login and verification on unmount and detaches a replaced store', async () => {
  for (const stage of ['login', 'verify', 'replacement']) {
    const fixture = setup()
    const next = setup()
    if (stage === 'verify') fixture.fetcher.mockResolvedValueOnce(Response.json(token))
    const stageResponse = fixture.pending()
    const view = render(<SessionProvider store={fixture.store}><p>First provider</p></SessionProvider>)
    const attempt = fixture.store.login(credentials).catch((reason: unknown) => reason)
    const init = await stageResponse.started
    const timer = [...fixture.timers.keys()][0]
    if (stage === 'replacement') {
      await next.login()
      view.rerender(<SessionProvider store={next.store}><p>Replacement provider</p></SessionProvider>)
    } else {
      view.unmount()
    }
    expect(init.signal?.aborted).toBe(true)
    expect(fixture.timers.size).toBe(0)
    expect(fixture.store.getSnapshot().phase).toBe('anonymous')
    expect(await attempt).toMatchObject({ kind: 'cancelled' })
    timer?.()
    stageResponse.respond(Response.json(stage === 'verify' ? user : token))
    if (stage === 'replacement') {
      expect(next.store.getSnapshot().phase).toBe('authenticated')
      view.unmount()
    }
  }
})

it('does not resume a genuinely paused private mutation on reconnect or focus', async () => {
  const fixture = setup()
  const { client } = await fixture.login()
  const online = onlineManager.isOnline()
  const operation = vi.fn(async () => 'synthetic result')
  onlineManager.setOnline(false)
  client.mount()
  // Force a legacy paused entry without changing the private client's always-mode default.
  const mutation = client.getMutationCache().build(client, { networkMode: 'online', mutationFn: operation })
  const completed = mutation.execute(undefined)
  try {
    await vi.waitFor(() => expect(mutation.state.isPaused).toBe(true))
    expect(operation).not.toHaveBeenCalled()
    const reconnect = vi.spyOn(client.getQueryCache(), 'onOnline')
    onlineManager.setOnline(true)
    await vi.waitFor(() => expect(reconnect).toHaveBeenCalledOnce())
    expect(mutation.state.isPaused).toBe(true)
    expect(operation).not.toHaveBeenCalled()
    const focus = vi.spyOn(client.getQueryCache(), 'onFocus')
    focusManager.setFocused(false)
    focusManager.setFocused(true)
    await vi.waitFor(() => expect(focus).toHaveBeenCalledOnce())
    expect(mutation.state.isPaused).toBe(true)
    expect(operation).not.toHaveBeenCalled()
  } finally {
    client.unmount()
    onlineManager.setOnline(true)
    // Settle the local test promise explicitly after the event assertions.
    try { await mutation.continue(); await completed } finally {
      fixture.store.logout()
      onlineManager.setOnline(online)
      focusManager.setFocused(undefined)
    }
  }
})
