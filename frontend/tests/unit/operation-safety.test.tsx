import { focusManager, onlineManager } from '@tanstack/react-query'
import { act, fireEvent, render, screen } from '@testing-library/react'
import { StrictMode, useLayoutEffect } from 'react'
import { expect, it, vi } from 'vitest'
import { createApiClient } from '../../src/api/client'
import { createOperationContext, operationsFor, type Admission, type OperationContext } from '../../src/operations/manager'
import { identifyOperation } from '../../src/operations/policy'
import { useOperationContext, useOperations } from '../../src/operations/useOperations'
import { PrivateSessionContext, usePrivateRequest } from '../../src/session/sessionContext'
import { createSessionStore } from '../../src/session/sessionStore'
import { id, job, user } from './api-fixtures'

const secondId = '00000000-0000-4000-8000-000000000002'
const credentials = { email: 'fixture@example.test', password: 'synthetic fixture password' }
const token = { accessToken: 'operation.fixture.token', tokenType: 'Bearer', expiresIn: 900 }
const context = createOperationContext

function deferred<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>(done => { resolve = done })
  return { promise, resolve }
}
async function fixture() {
  const fetcher = vi.fn<(url: URL, init: RequestInit) => Promise<Response>>()
  let time = 1
  const store = createSessionStore(createApiClient({ origin: 'https://operations.example.test' }, fetcher), {
    wall: () => time, monotonic: () => time, schedule: () => () => undefined,
  })
  async function login() {
    fetcher.mockResolvedValueOnce(Response.json(token)).mockResolvedValueOnce(Response.json(user))
    await store.login(credentials)
    const state = store.getSnapshot()
    if (state.phase !== 'authenticated') throw new Error('Expected verified test session')
    return store.getPrivate(state.generation)!
  }
  function hold() {
    const started = deferred<RequestInit>()
    const response = deferred<Response>()
    const read = deferred<void>()
    fetcher.mockImplementationOnce(async (_url, init) => {
      started.resolve(init)
      try { return await response.promise } finally { read.resolve() }
    })
    return { started: started.promise, respond: response.resolve, read: read.promise }
  }
  const session = await login()
  fetcher.mockClear()
  return { store, session, fetcher, hold, login, advance: () => { time += 900_000 } }
}
function pending<T>(admission: Admission<T>) {
  if (admission.state !== 'pending') throw new Error('Expected pending operation')
  return admission.completion
}

it('admits one synchronous flight per scoped identity and releases after validated success', async () => {
  const f = await fixture()
  const manager = operationsFor(f.session, () => true)
  expect(operationsFor(f.session)).toBe(manager)
  const scope = context()
  const held = f.hold()
  f.fetcher.mockResolvedValueOnce(Response.json(job, { status: 202 }))
  const original = { repositoryId: id }
  const first = pending(manager.run('startIndexing', original, scope))
  original.repositoryId = secondId
  expect(manager.run('startIndexing', { repositoryId: id }, scope)).toEqual({ state: 'rejected', reason: 'duplicate' })
  await held.started
  expect(f.fetcher.mock.calls[0]?.[0].pathname).toBe('/api/v1/indexing/repositories/' + id)
  expect(manager.run('startIndexing', { repositoryId: id }, scope)).toMatchObject({ reason: 'duplicate' })
  await expect(pending(manager.run('startIndexing', { repositoryId: secondId }, scope))).resolves.toMatchObject({ state: 'succeeded' })
  held.respond(Response.json(job, { status: 202 }))
  await expect(first).resolves.toMatchObject({ state: 'succeeded' })
  f.fetcher.mockResolvedValueOnce(Response.json(job, { status: 202 }))
  await expect(pending(manager.run('startIndexing', { repositoryId: id }, scope))).resolves.toMatchObject({ state: 'succeeded' })
  expect(f.fetcher.mock.calls.map(([url]) => url.pathname)).toEqual([id, secondId, id].map(value => '/api/v1/indexing/repositories/' + value))
  expect(f.session.client.getMutationCache().getAll()).toEqual([])
  expect(identifyOperation('importRepository', { owner: 'A-B', repositoryName: 'c' })?.key)
    .toBe(identifyOperation('importRepository', { owner: 'a-b', repositoryName: 'C' })?.key)
  expect(identifyOperation('importRepository', { owner: 'A-B', repositoryName: 'c' })?.key)
    .not.toBe(identifyOperation('importRepository', { owner: 'a', repositoryName: 'b-c' })?.key)
  expect(identifyOperation('chat', { repositoryId: id, question: 'private prompt' })?.key).not.toContain('private prompt')
})

it('rejects known-offline work before mutation creation and does not replay on focus or reconnect', async () => {
  const f = await fixture()
  // The global network guard stubs Navigator. Exercise real TanStack events through the injected policy.
  const manager = operationsFor(f.session, () => onlineManager.isOnline())
  const scope = context()
  const cache = f.session.client.getMutationCache()
  const originalOnline = onlineManager.isOnline()
  onlineManager.setOnline(false)
  f.session.client.mount()
  try {
    expect(manager.run('search', { repositoryId: id, query: 'test' }, scope)).toMatchObject({ state: 'rejected', reason: 'offline' })
    expect(cache.getAll()).toHaveLength(0)
    const queries = f.session.client.getQueryCache()
    const reconnect = vi.spyOn(queries, 'onOnline')
    const focus = vi.spyOn(queries, 'onFocus')
    onlineManager.setOnline(true)
    await vi.waitFor(() => expect(reconnect).toHaveBeenCalledOnce())
    focusManager.setFocused(false)
    focusManager.setFocused(true)
    await vi.waitFor(() => expect(focus).toHaveBeenCalledOnce())
    expect(f.fetcher).not.toHaveBeenCalled()
    expect(cache.getAll()).toHaveLength(0)
    const held = f.hold()
    const fresh = pending(manager.run('search', { repositoryId: id, query: 'test' }, scope))
    await held.started
    expect(cache.getAll()).toHaveLength(1)
    expect(cache.getAll()[0]?.options).toMatchObject({ retry: false, networkMode: 'always' })
    onlineManager.setOnline(false)
    held.respond(new Response(null, { status: 503 }))
    await expect(fresh).resolves.toMatchObject({ state: 'ambiguous', failure: { status: 503 } })
    onlineManager.setOnline(true)
    await vi.waitFor(() => expect(reconnect).toHaveBeenCalledTimes(2))
    expect(f.fetcher).toHaveBeenCalledOnce()
    expect(cache.getAll()).toHaveLength(0)
  } finally {
    f.session.client.unmount()
    f.store.logout()
    onlineManager.setOnline(originalOnline)
    focusManager.setFocused(undefined)
  }
})

it('rechecks dispatch admission and releases a pre-dispatch cancelled or invalid action', async () => {
  const f = await fixture()
  const online = vi.fn(() => true).mockReturnValueOnce(true).mockReturnValueOnce(true).mockReturnValueOnce(false)
  const manager = operationsFor(f.session, online)
  const scope = context()
  const input = { repositoryId: id, query: 'text' }
  await expect(pending(manager.run('search', input, scope))).resolves.toEqual({ state: 'rejected', reason: 'offline' })
  const controller = new AbortController()
  const cancelled = pending(manager.run('search', input, scope, controller.signal))
  controller.abort('private cancellation reason')
  await expect(cancelled).resolves.toEqual({ state: 'cancelled-before-dispatch' })
  await expect(pending(manager.run('search', { ...input, query: '' }, scope))).resolves.toMatchObject({
    state: 'definitively-rejected', at: 'before-dispatch', failure: { kind: 'request' },
  })
  expect(f.fetcher).not.toHaveBeenCalled()
  expect(f.session.client.getMutationCache().getAll()).toHaveLength(0)
  f.fetcher.mockResolvedValueOnce(Response.json([]))
  await expect(pending(manager.run('search', input, scope))).resolves.toMatchObject({ state: 'succeeded' })
})

it('blocks cancelled writes until the underlying request settles and reconciliation is explicitly acknowledged', async () => {
  const f = await fixture()
  const manager = operationsFor(f.session, () => true)
  const scope = context()
  const caller = new AbortController()
  const held = f.hold()
  const request = { jobId: id }
  const completion = pending(manager.run('executeIndexing', request, scope, caller.signal))
  await held.started
  caller.abort()
  const result = await completion
  expect(result).toMatchObject({ state: 'ambiguous', receipt: { policy: 'job-detail' } })
  if (result.state !== 'ambiguous' || !result.receipt) throw new Error('Expected reconciliation receipt')
  expect(manager.acknowledge(result.receipt, 'verified-state', scope)).toBe(false)
  expect(manager.run('executeIndexing', request, scope)).toMatchObject({ reason: 'duplicate' })
  held.respond(Response.json(job))
  await held.read
  await vi.waitFor(() => expect(manager.status('executeIndexing', request, scope)).toMatchObject({ reason: 'reconciliation-required' }))
  expect(manager.acknowledge({ policy: 'job-detail' }, 'verified-state', scope)).toBe(false)
  expect(manager.acknowledge(result.receipt, 'verified-state', scope)).toBe(true)
  expect(f.fetcher).toHaveBeenCalledOnce()
  f.fetcher.mockResolvedValueOnce(new Response(null, { status: 409 }))
  await expect(pending(manager.run('executeIndexing', request, scope))).resolves.toMatchObject({
    state: 'definitively-rejected', at: 'response', failure: { status: 409 },
  })
  expect(f.fetcher).toHaveBeenCalledTimes(2)
})

it('makes post-dispatch failures ambiguous and never resubmits a provider operation automatically', async () => {
  const f = await fixture()
  const manager = operationsFor(f.session, () => true)
  const scope = context()
  const errorStream = new Response(new ReadableStream({ start(c) { c.error(new Error('private source')) } }),
    { status: 202, headers: { 'Content-Type': 'application/json' } })
  for (const outcome of [new Response(null, { status: 422 }), new Response(null, { status: 500 }),
    Response.json(job, { status: 200 }), Response.json({ malformed: true }, { status: 202 }), errorStream]) {
    f.fetcher.mockResolvedValueOnce(outcome)
    const result = await pending(manager.run('startIndexing', { repositoryId: id }, scope))
    expect(result).toMatchObject({ state: 'ambiguous', receipt: { policy: 'repository-jobs' } })
    if (result.state === 'ambiguous' && result.receipt) {
      expect(manager.acknowledge(result.receipt, 'user-confirmed', scope)).toBe(true)
    }
  }
  f.fetcher.mockImplementationOnce(() => { throw new Error('private transport detail') })
  expect(await pending(manager.run('chat', { repositoryId: id, question: 'fixture' }, scope)))
    .toEqual({ state: 'ambiguous', failure: { kind: 'network' } })
  f.fetcher.mockRejectedValueOnce(new Error('asynchronous transport error'))
  expect(await pending(manager.run('chat', { repositoryId: id, question: 'fixture' }, scope)))
    .toEqual({ state: 'ambiguous', failure: { kind: 'network' } })
  expect(f.fetcher).toHaveBeenCalledTimes(7)
})

it('suppresses obsolete context without releasing an in-flight provider request early', async () => {
  const f = await fixture()
  const manager = operationsFor(f.session, () => true)
  const prior = context()
  const current = context()
  const held = f.hold()
  const query = { repositoryId: id, query: 'previous selection' }
  const completion = pending(manager.run('search', query, prior))
  await held.started
  prior.invalidate()
  await expect(completion).resolves.toEqual({ state: 'obsolete' })
  const replacement = { ...query, query: 'new selection' }
  expect(manager.run('search', replacement, current)).toMatchObject({ reason: 'duplicate' })
  held.respond(Response.json([]))
  await held.read
  await vi.waitFor(() => expect(manager.status('search', replacement, current)).toBeUndefined())
  const fresh = f.hold()
  const next = manager.run('search', replacement, current)
  await fresh.started
  fresh.respond(Response.json([]))
  await expect(pending(next)).resolves.toMatchObject({ state: 'succeeded' })
})

it('discards stale success, failure and 401 across sessions and expires before and during dispatch', async () => {
  const f = await fixture()
  const scope = context()
  const first = operationsFor(f.session, () => true)
  const stale: Array<{ hold: ReturnType<typeof f.hold>; response: Response; completion: Promise<unknown> }> = []
  for (const [jobId, response] of [[id, Response.json(job)], [secondId, new Response(null, { status: 500 })],
    ['00000000-0000-4000-8000-000000000003', new Response(null, { status: 401 })]] as const) {
    const hold = f.hold()
    const completion = pending(first.run('executeIndexing', { jobId }, scope))
    await hold.started
    stale.push({ hold, response, completion })
  }
  const preDispatch = pending(first.run('startIndexing', { repositoryId: id }, scope))
  f.store.logout()
  await expect(preDispatch).resolves.toEqual({ state: 'obsolete' })
  const replacement = await f.login()
  const second = operationsFor(replacement, () => true)
  const active = f.hold()
  const work = pending(second.run('executeIndexing', { jobId: id }, scope))
  await active.started
  for (const { hold, response, completion } of stale) {
    hold.respond(response)
    await expect(completion).resolves.toEqual({ state: 'obsolete' })
  }
  expect(f.store.getSnapshot().phase).toBe('authenticated')
  expect(second.run('executeIndexing', { jobId: id }, scope)).toMatchObject({ reason: 'duplicate' })
  expect(replacement.client).not.toBe(f.session.client)
  f.advance()
  active.respond(Response.json(job))
  await expect(work).resolves.toEqual({ state: 'obsolete' })
  expect(second.run('executeIndexing', { jobId: id }, scope)).toEqual({ state: 'obsolete' })
  const current = operationsFor(await f.login(), () => true)
  f.fetcher.mockResolvedValueOnce(new Response(null, { status: 401 }))
  await expect(pending(current.run('getIndexingJob', { jobId: id }, scope))).resolves.toEqual({ state: 'obsolete' })
  expect(f.store.getSnapshot().phase).toBe('anonymous')
})

it('does not dispatch on StrictMode mount or remount and rejects duplicates in one React gesture', async () => {
  const f = await fixture()
  operationsFor(f.session, () => true)
  const held = f.hold()
  const click = vi.fn()
  function Fixture() {
    const actions = useOperations()
    return <button type="button" onClick={() => {
      const presentation = context()
      click(actions.run('search', { repositoryId: id, query: 'fixture' }, presentation))
      click(actions.run('search', { repositoryId: id, query: 'fixture' }, presentation))
    }}>Run operation</button>
  }
  const tree = (key: string) => <StrictMode><PrivateSessionContext.Provider value={f.session}>
    <Fixture key={key} />
  </PrivateSessionContext.Provider></StrictMode>
  const view = render(tree('initial'))
  view.rerender(tree('remounted'))
  expect(f.fetcher).not.toHaveBeenCalled()
  fireEvent.click(screen.getByRole('button', { name: 'Run operation' }))
  await held.started
  expect(click.mock.calls.map(([value]) => value)).toEqual([
    expect.objectContaining({ state: 'pending' }), { state: 'rejected', reason: 'duplicate' },
  ])
  await act(async () => {
    held.respond(Response.json([]))
    await click.mock.calls[0]?.[0].completion
  })
  expect(f.fetcher).toHaveBeenCalledOnce()
  f.store.logout()
})

it('allows persisted reads through the feature hook and rejects provider or writer calls before Fetch', async () => {
  const f = await fixture()
  const observed = deferred<ReturnType<typeof usePrivateRequest>>()
  function Probe() {
    const read = usePrivateRequest()
    useLayoutEffect(() => { observed.resolve(read) }, [read])
    return null
  }
  render(<PrivateSessionContext.Provider value={f.session}><Probe /></PrivateSessionContext.Provider>)
  const read = await observed.promise
  f.fetcher.mockResolvedValueOnce(Response.json([]))
  await expect(read('listRepositories', undefined)).resolves.toEqual([])
  await expect(read('search' as never, { repositoryId: id, query: 'fixture' } as never)).rejects.toMatchObject({ kind: 'request' })
  await expect(read('startIndexing' as never, { repositoryId: id } as never)).rejects.toMatchObject({ kind: 'request' })
  expect(f.fetcher).toHaveBeenCalledOnce()
  f.store.logout()
})

it('rechecks cancellation and session expiry after lifecycle callbacks and preserves URL validation', async () => {
  const f = await fixture()
  const api = createApiClient({ origin: 'https://operations.example.test' }, f.fetcher)
  const caller = new AbortController()
  const beforeDispatch = vi.fn(() => caller.abort('private reason'))
  await expect(api.health(undefined, { signal: caller.signal, beforeDispatch })).rejects.toMatchObject({ kind: 'cancelled' })
  expect(beforeDispatch).toHaveBeenCalledOnce()
  beforeDispatch.mockClear()
  await expect(api.listPathContents({ owner: 'example', repositoryName: 'fixture', path: '../escape' },
    { accessToken: token.accessToken, beforeDispatch })).rejects.toMatchObject({ kind: 'request' })
  expect(beforeDispatch).not.toHaveBeenCalled()
  await expect(f.session.request('listRepositories', undefined, undefined, {
    beforeDispatch: f.advance,
    settled() {},
  })).rejects.toMatchObject({ kind: 'expired' })
  expect(f.fetcher).not.toHaveBeenCalled()
  expect(f.store.getSnapshot().phase).toBe('anonymous')
})

it('does not count a write cancelled inside final admission as a transport attempt', async () => {
  const f = await fixture()
  const caller = new AbortController()
  const connectivity = vi.fn(() => true)
    .mockReturnValueOnce(true)
    .mockReturnValueOnce(true)
    .mockImplementationOnce(() => { caller.abort(); return true })
  const manager = operationsFor(f.session, connectivity)
  const presentation = context()
  const input = { jobId: id }
  try {
    const outcome = await pending(manager.run('executeIndexing', input, presentation, caller.signal))
    expect(connectivity).toHaveBeenCalledTimes(3)
    expect(f.fetcher).not.toHaveBeenCalled()
    expect(f.store.getSnapshot().phase).toBe('authenticated')
    expect(outcome).toEqual({ state: 'cancelled-before-dispatch' })
    expect(manager.status('executeIndexing', input, presentation)).toBeUndefined()
    expect(f.session.client.getMutationCache().getAll()).toEqual([])
    f.fetcher.mockResolvedValueOnce(Response.json(job))
    await expect(pending(manager.run('executeIndexing', input, presentation))).resolves.toMatchObject({ state: 'succeeded' })
    expect(f.fetcher).toHaveBeenCalledOnce()
  } finally {
    f.store.logout()
  }
})

it('separates locally rejected writes from synchronous and asynchronous invoked transport failures', async () => {
  const f = await fixture()
  const online = vi.fn(() => false)
  const manager = operationsFor(f.session, online)
  const presentation = context()
  const request = { githubId: 42, name: 'example', owner: 'fixture', fullName: 'fixture/example' }
  const cache = f.session.client.getMutationCache()
  const build = vi.spyOn(cache, 'build')
  try {
    expect(manager.run('createRepository', request, presentation)).toEqual({ state: 'rejected', reason: 'offline' })
    expect(build).not.toHaveBeenCalled()
    online.mockReturnValue(true)
    await expect(pending(manager.run('createRepository', { ...request, name: '' }, presentation))).resolves.toEqual({
      state: 'definitively-rejected', at: 'before-dispatch', failure: { kind: 'request' },
    })
    expect(f.fetcher).not.toHaveBeenCalled()
    expect(manager.status('createRepository', request, presentation)).toBeUndefined()

    f.fetcher
      .mockImplementationOnce(() => { throw new Error('synthetic synchronous failure') })
      .mockRejectedValueOnce(new Error('synthetic asynchronous failure'))
    for (const expectedAttempts of [1, 2]) {
      const outcome = await pending(manager.run('createRepository', request, presentation))
      expect(f.fetcher).toHaveBeenCalledTimes(expectedAttempts)
      expect(outcome).toMatchObject({ state: 'ambiguous', failure: { kind: 'network' },
        receipt: { policy: 'owned-repositories' } })
      if (outcome.state !== 'ambiguous' || !outcome.receipt) throw new Error('Expected reconciliation receipt')
      expect(manager.acknowledge(outcome.receipt, 'user-confirmed', presentation)).toBe(true)
      expect(f.fetcher).toHaveBeenCalledTimes(expectedAttempts)
    }
    expect(cache.getAll()).toEqual([])
  } finally {
    f.store.logout()
  }
})

it('rejects a write before transport when the session expires during final admission', async () => {
  const f = await fixture()
  const online = vi.fn(() => true)
    .mockReturnValueOnce(true)
    .mockReturnValueOnce(true)
    .mockImplementationOnce(() => { f.advance(); return true })
  const presentation = context()
  const request = { jobId: id }
  try {
    const old = operationsFor(f.session, online)
    await expect(pending(old.run('executeIndexing', request, presentation))).resolves.toEqual({ state: 'obsolete' })
    expect(online).toHaveBeenCalledTimes(3)
    expect(f.fetcher).not.toHaveBeenCalled()
    expect(f.store.getSnapshot().phase).toBe('anonymous')
    expect(f.session.client.getMutationCache().getAll()).toEqual([])
    const replacement = operationsFor(await f.login(), () => true)
    expect(replacement.status('executeIndexing', request, presentation)).toBeUndefined()
  } finally {
    f.store.logout()
  }
})

it('renews committed presentation ownership and suppresses old success, failure and navigation', async () => {
  const f = await fixture()
  operationsFor(f.session, () => true)
  const observed: Array<OperationContext | undefined> = []
  const published = vi.fn()
  const navigation = vi.fn()
  const settled: Promise<void>[] = []
  let acquire: (() => OperationContext | undefined) | undefined
  function Probe({ repository, node, snapshot, label }: { repository: string; node: string; snapshot: string; label: string }) {
    const presentation = useOperationContext(repository, node, snapshot)
    const operations = useOperations()
    useLayoutEffect(() => { acquire = presentation; observed.push(presentation()) })
    return <button type="button" onClick={() => {
      const current = presentation()
      if (!current) return
      const result = operations.run('search', { repositoryId: repository, query: 'fixture' }, current)
      settled.push(pending(result).then(outcome => {
        if (current.signal.aborted || outcome.state === 'obsolete') return
        published(outcome)
        if (outcome.state === 'succeeded') navigation()
      }))
    }}>{label}</button>
  }
  const tree = (repository: string, node: string, snapshot: string, label = 'Run search') => (
    <StrictMode><PrivateSessionContext.Provider value={f.session}>
      <Probe {...{ repository, node, snapshot, label }} />
    </PrivateSessionContext.Provider></StrictMode>
  )
  const view = render(tree(id, 'node-a', 'snapshot-a'))
  expect(observed).toHaveLength(2)
  expect(observed[0]?.signal.aborted).toBe(true)
  const initial = observed[1]!
  expect(initial.signal.aborted).toBe(false)
  view.rerender(tree(id, 'node-a', 'snapshot-a', 'Search again'))
  expect(observed.at(-1)).toBe(initial)
  expect(f.fetcher).not.toHaveBeenCalled()

  const oldSuccess = f.hold()
  fireEvent.click(screen.getByRole('button', { name: 'Search again' }))
  await oldSuccess.started
  view.rerender(tree(secondId, 'node-a', 'snapshot-a'))
  expect(initial.signal.aborted).toBe(true)
  const second = observed.at(-1)!
  await act(async () => { oldSuccess.respond(Response.json([])); await settled[0] })
  expect(published).not.toHaveBeenCalled()
  expect(navigation).not.toHaveBeenCalled()

  const oldFailure = f.hold()
  fireEvent.click(screen.getByRole('button', { name: 'Run search' }))
  await oldFailure.started
  view.rerender(tree(secondId, 'node-b', 'snapshot-a'))
  expect(second.signal.aborted).toBe(true)
  const nodeContext = observed.at(-1)!
  view.rerender(tree(secondId, 'node-b', 'snapshot-b'))
  expect(nodeContext.signal.aborted).toBe(true)
  await act(async () => { oldFailure.respond(new Response(null, { status: 503 })); await settled[1] })
  expect(published).not.toHaveBeenCalled()
  expect(navigation).not.toHaveBeenCalled()

  observed.at(-1)?.invalidate()
  const renewed = acquire?.()
  expect(renewed?.signal.aborted).toBe(false)
  view.unmount()
  expect(renewed?.signal.aborted).toBe(true)
  expect(acquire?.()).toBeUndefined()
  f.store.logout()
})

it('acknowledges only the exact settled receipt in its owning manager and a live presentation', async () => {
  const f = await fixture()
  const other = await fixture()
  const manager = operationsFor(f.session, () => true)
  const old = context()
  const fresh = context()
  try {
    const first = { jobId: id }, second = { jobId: secondId }
    f.fetcher.mockResolvedValueOnce(new Response(null, { status: 503 }))
    f.fetcher.mockResolvedValueOnce(new Response(null, { status: 503 }))
    const a = await pending(manager.run('executeIndexing', first, old))
    const b = await pending(manager.run('executeIndexing', second, old))
    if (a.state !== 'ambiguous' || !a.receipt || b.state !== 'ambiguous' || !b.receipt) {
      throw new Error('Expected both reconciliation receipts')
    }
    old.invalidate()
    // An independent test facade shares the session request but owns a distinct manager.
    const sibling = operationsFor({ ...f.session }, () => true)
    expect(sibling.acknowledge(a.receipt, 'verified-state', fresh)).toBe(false)
    expect(operationsFor(other.session, () => true).acknowledge(a.receipt, 'verified-state', fresh)).toBe(false)
    expect(manager.acknowledge({ policy: a.receipt.policy }, 'verified-state', fresh)).toBe(false)
    expect(manager.acknowledge(a.receipt, 'verified-state', old)).toBe(false)
    expect(manager.acknowledge(a.receipt, 'user-confirmed', fresh)).toBe(true)
    expect(manager.acknowledge(a.receipt, 'user-confirmed', fresh)).toBe(false)
    expect(manager.status('executeIndexing', first, fresh)).toBeUndefined()
    expect(manager.status('executeIndexing', second, fresh)).toMatchObject({ receipt: b.receipt })
    expect(f.fetcher).toHaveBeenCalledTimes(2)
    expect(other.fetcher).not.toHaveBeenCalled()
    f.fetcher.mockResolvedValueOnce(Response.json(job))
    await expect(pending(manager.run('executeIndexing', first, fresh))).resolves.toMatchObject({ state: 'succeeded' })
    expect(f.fetcher).toHaveBeenCalledTimes(3)
  } finally {
    f.store.logout()
    other.store.logout()
  }
})

it('bounds active and unresolved slots, recovers capacity and isolates late settlement across sessions', async () => {
  const f = await fixture()
  const manager = operationsFor(f.session, () => true)
  const presentation = context()
  const caller = new AbortController()
  const build = vi.spyOn(f.session.client.getMutationCache(), 'build')
  const all: Array<ReturnType<typeof f.hold>> = []
  const completions: Promise<unknown>[] = []
  const jobAt = (index: number) => ({
    jobId: '00000000-0000-4000-8000-' + index.toString(16).padStart(12, '0'),
  })
  function start(index: number, signal?: AbortSignal) {
    const transport = f.hold()
    all.push(transport)
    const completion = pending(manager.run('executeIndexing', jobAt(index), presentation, signal))
    completions.push(completion)
    return { ...transport, completion }
  }
  function assertFull() {
    const mutations = build.mock.calls.length
    const dispatches = f.fetcher.mock.calls.length
    expect(manager.run('executeIndexing', jobAt(999), presentation)).toEqual({ state: 'rejected', reason: 'capacity' })
    expect(build).toHaveBeenCalledTimes(mutations)
    expect(f.fetcher).toHaveBeenCalledTimes(dispatches)
  }
  try {
    const active = Array.from({ length: 128 }, (_, index) => start(index, index === 3 ? caller.signal : undefined))
    await Promise.all(active.map(entry => entry.started))
    expect(build).toHaveBeenCalledTimes(128)
    expect(f.fetcher).toHaveBeenCalledTimes(128)
    assertFull()

    const cancelled = active[3]!
    caller.abort()
    const uncertainty = await cancelled.completion
    if (uncertainty.state !== 'ambiguous' || !uncertainty.receipt) throw new Error('Expected receipt for dispatched abort')
    expect(manager.acknowledge(uncertainty.receipt, 'verified-state', presentation)).toBe(false)
    assertFull()

    active[0]!.respond(Response.json(job))
    await expect(active[0]!.completion).resolves.toMatchObject({ state: 'succeeded' })
    const beforeInvalid = f.fetcher.mock.calls.length
    await expect(pending(manager.run('search', { repositoryId: id, query: '' }, presentation))).resolves.toMatchObject({
      state: 'definitively-rejected', at: 'before-dispatch',
    })
    expect(f.fetcher).toHaveBeenCalledTimes(beforeInvalid)
    await start(128).started
    assertFull()

    active[1]!.respond(new Response(null, { status: 409 }))
    await expect(active[1]!.completion).resolves.toMatchObject({ state: 'definitively-rejected', at: 'response' })
    await start(129).started
    assertFull()

    active[2]!.respond(new Response(null, { status: 503 }))
    const ambiguous = await active[2]!.completion
    if (ambiguous.state !== 'ambiguous' || !ambiguous.receipt) throw new Error('Expected receipt for uncertain write')
    assertFull()
    expect(manager.acknowledge(ambiguous.receipt, 'verified-state', presentation)).toBe(true)
    await start(130).started
    assertFull()

    f.store.logout()
    const next = operationsFor(await f.login(), () => true)
    const replacement = f.hold()
    all.push(replacement)
    const fresh = pending(next.run('executeIndexing', jobAt(4), presentation))
    completions.push(fresh)
    await replacement.started
    for (const entry of all.slice(0, -1)) entry.respond(Response.json(job))
    await Promise.all(all.slice(0, -1).map(entry => entry.read))
    for (const entry of active.slice(4)) await expect(entry.completion).resolves.toEqual({ state: 'obsolete' })
    expect(next.run('executeIndexing', jobAt(4), presentation)).toMatchObject({ reason: 'duplicate' })
    expect(manager.acknowledge(uncertainty.receipt, 'user-confirmed', presentation)).toBe(false)
    expect(f.session.client.getMutationCache().getAll()).toEqual([])
    replacement.respond(Response.json(job))
    await expect(fresh).resolves.toMatchObject({ state: 'succeeded' })
  } finally {
    f.store.logout()
    for (const entry of all) entry.respond(Response.json(job))
    await Promise.all(completions)
  }
})
