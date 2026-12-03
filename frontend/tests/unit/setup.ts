import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach, beforeEach, expect, vi } from 'vitest'

const attempts: string[] = []

function blocked(transport: string): never {
  attempts.push(transport)
  throw new Error('Unexpected test transport: ' + transport)
}

beforeEach(() => {
  attempts.length = 0
  vi.stubGlobal('fetch', () => blocked('fetch'))
  vi.spyOn(XMLHttpRequest.prototype, 'send').mockImplementation(() => blocked('XHR'))
  for (const name of ['WebSocket', 'EventSource']) {
    vi.stubGlobal(name, class { constructor() { blocked(name) } })
  }
  vi.stubGlobal('navigator', Object.create(navigator, {
    sendBeacon: { value: () => blocked('sendBeacon') },
  }))
})

afterEach(() => {
  try {
    cleanup()
    expect(attempts).toEqual([])
  } finally {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
    vi.useRealTimers()
  }
})
