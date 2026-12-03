import { focusManager, onlineManager, QueryClient } from '@tanstack/react-query'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'

let client: QueryClient
let initialOnline: boolean

beforeEach(() => {
  initialOnline = onlineManager.isOnline()
  client = new QueryClient({ defaultOptions: { mutations: { retry: false, gcTime: Infinity } } })
  client.mount()
  onlineManager.setOnline(false)
})

afterEach(() => {
  client.unmount()
  client.clear()
  onlineManager.setOnline(initialOnline)
  focusManager.setFocused(undefined)
})

// The mounted client's query-cache notification follows its awaited mutation resumption.
async function reconnectAndFocus() {
  const online = vi.spyOn(client.getQueryCache(), 'onOnline')
  onlineManager.setOnline(true)
  await vi.waitFor(() => expect(online).toHaveBeenCalledTimes(1))
  const focus = vi.spyOn(client.getQueryCache(), 'onFocus')
  focusManager.setFocused(false)
  focusManager.setFocused(true)
  await vi.waitFor(() => expect(focus).toHaveBeenCalledTimes(1))
}

test('default online mode defers the first invocation even with retries disabled', async () => {
  const transport = vi.fn(async () => 'done')
  const mutation = client.getMutationCache().build(client, { mutationFn: transport })
  const result = mutation.execute(undefined)
  try {
    await vi.waitFor(() => expect(mutation.state.isPaused).toBe(true))
    expect(transport).toHaveBeenCalledTimes(0)
  } finally {
    onlineManager.setOnline(true)
    await result
  }
  expect(transport).toHaveBeenCalledTimes(1)
})

test('always mode attempts immediately and a rejection is not replayed', async () => {
  const transport = vi.fn(async () => { throw new Error('synthetic failure') })
  const mutation = client.getMutationCache().build(client, { networkMode: 'always', mutationFn: transport })
  await expect(mutation.execute(undefined)).rejects.toThrow('synthetic failure')
  expect(transport).toHaveBeenCalledTimes(1)
  await reconnectAndFocus()
  expect(transport).toHaveBeenCalledTimes(1)
})

test('rejecting offline before creating a mutation leaves nothing to resume', async () => {
  const transport = vi.fn(async () => 'done')
  async function submit() {
    if (!onlineManager.isOnline()) throw new Error('offline')
    return client.getMutationCache().build(client, {
      networkMode: 'always', mutationFn: transport,
    }).execute(undefined)
  }
  await expect(submit()).rejects.toThrow('offline')
  expect(client.getMutationCache().getAll()).toHaveLength(0)
  expect(transport).toHaveBeenCalledTimes(0)
  await reconnectAndFocus()
  expect(transport).toHaveBeenCalledTimes(0)
  await expect(submit()).resolves.toBe('done')
  expect(transport).toHaveBeenCalledTimes(1)
})
