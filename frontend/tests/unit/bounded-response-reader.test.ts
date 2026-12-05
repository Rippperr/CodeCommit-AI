import { describe, expect, it, vi } from 'vitest'
import { BoundedResponseError, readBoundedResponse } from '../../src/api/boundedResponseReader'

const encoder = new TextEncoder()
const slabSize = 16 * 1024

function bytes(text: string) {
  return encoder.encode(text)
}

function streamOf(...chunks: Uint8Array[]) {
  let next = 0
  return new ReadableStream<Uint8Array>({
    pull(controller) {
      const chunk = chunks[next++]
      if (chunk) controller.enqueue(chunk)
      else controller.close()
    },
  }, { highWaterMark: 0 })
}

function deferred() {
  let resolve!: () => void
  let reject!: (reason: Error) => void
  const promise = new Promise<void>((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}

function controlled(first?: Uint8Array, cancel: (reason: unknown) => void | Promise<void> = vi.fn()) {
  let controller!: ReadableStreamDefaultController<Uint8Array>
  let pulls = 0
  const waiting = deferred()
  const stream = new ReadableStream<Uint8Array>({
    start(value) { controller = value },
    pull(value) {
      if (++pulls === 1 && first) value.enqueue(first)
      else waiting.resolve()
    },
    cancel(reason: unknown) {
      waiting.resolve()
      return cancel(reason)
    },
  }, { highWaterMark: 0 })
  return {
    stream, cancel, controller, waiting: waiting.promise,
    close() { waiting.resolve(); controller.close() },
    error(error: Error) { waiting.resolve(); controller.error(error) },
  }
}

async function waitingForRead(read: Promise<string>, pending: Promise<void>) {
  const state = await Promise.race([pending.then(() => 'reading'), read.then(() => 'completed')])
  expect(state).toBe('reading')
}

function failure(read: Promise<string>, kind: BoundedResponseError['kind']) {
  return expect(read).rejects.toMatchObject({
    kind, name: 'BoundedResponseError', message: new BoundedResponseError(kind).message,
  })
}

function observeCleanup(signal: AbortSignal) {
  const add = vi.spyOn(signal, 'addEventListener')
  const remove = vi.spyOn(signal, 'removeEventListener')
  const release = vi.spyOn(ReadableStreamDefaultReader.prototype, 'releaseLock')
  return (stream: ReadableStream<Uint8Array>) => {
    expect(add).toHaveBeenCalledExactlyOnceWith('abort', expect.any(Function), { once: true })
    expect(remove).toHaveBeenCalledExactlyOnceWith('abort', add.mock.calls[0]?.[1])
    expect(release).toHaveBeenCalledTimes(1)
    expect(stream.locked).toBe(false)
  }
}

describe('bounded response bytes', () => {
  it('validates a nonnegative safe integer before acquiring the stream', async () => {
    const stream = streamOf()
    const acquire = vi.spyOn(stream, 'getReader')
    for (const invalid of [-1, 0.5, NaN, Infinity, Number.MAX_SAFE_INTEGER + 1]) {
      await failure(readBoundedResponse(stream, invalid), 'invalid-budget')
    }
    expect(acquire).not.toHaveBeenCalled()
    expect(stream.locked).toBe(false)
  })

  it('accepts an empty stream and consecutive empty chunks, including at zero budget', async () => {
    await expect(readBoundedResponse(streamOf(), Number.MAX_SAFE_INTEGER)).resolves.toBe('')
    const empty = new Uint8Array()
    await expect(readBoundedResponse(streamOf(empty, empty), 0)).resolves.toBe('')
    await failure(readBoundedResponse(streamOf(empty, bytes('x')), 0), 'oversized')
  })

  it.each([128, 1280, 1792, 4608, 524288])('qualifies below, exact and plus one at %i bytes', async (budget) => {
    const full = 'x'.repeat(budget)
    const encoded = bytes(full)
    await expect(readBoundedResponse(streamOf(encoded.subarray(1)), budget)).resolves.toBe(full.slice(1))
    await expect(readBoundedResponse(streamOf(encoded, new Uint8Array()), budget)).resolves.toBe(full)
    await failure(readBoundedResponse(streamOf(encoded, bytes('!')), budget), 'oversized')
  })

  it('waits for end-of-stream after exactly the budget', async () => {
    const source = controlled(bytes('ok'))
    const read = readBoundedResponse(source.stream, 2)
    try {
      await waitingForRead(read, source.waiting)
    } finally {
      source.close()
    }
    await expect(read).resolves.toBe('ok')
    expect(source.cancel).not.toHaveBeenCalled()
  })

  it('rejects before copying any oversized chunk and issues no further read', async () => {
    const fixtures = [
      { chunks: [bytes('12345')], readCount: 1, copies: [] },
      { chunks: [bytes('ab'), Uint8Array.of(0xff, 0xff, 0xff)], readCount: 2, copies: [2] },
    ]
    for (const { chunks, readCount, copies } of fixtures) {
      const cancel = vi.fn(() => Promise.reject(new Error('private cleanup failure')))
      const request = vi.spyOn(ReadableStreamDefaultReader.prototype, 'read')
      const copy = vi.spyOn(Uint8Array.prototype, 'set')
      let index = 0
      const stream = new ReadableStream<Uint8Array>({
        pull(controller) {
          const next = chunks[index++]
          if (next) controller.enqueue(next)
          else controller.close()
        },
        cancel,
      }, { highWaterMark: 0 })
      try {
        await failure(readBoundedResponse(stream, 4), 'oversized')
        expect(request).toHaveBeenCalledTimes(readCount)
        expect(copy.mock.calls.map(([value]) => value.length)).toEqual(copies)
        expect(cancel).toHaveBeenCalledExactlyOnceWith(undefined)
        expect(stream.locked).toBe(false)
      } finally {
        request.mockRestore()
        copy.mockRestore()
      }
    }
  })

  it('coalesces tiny chunks and copies large chunks across slabs in order', async () => {
    const tiny = Array.from({ length: 257 }, (_, index) => bytes(String(index % 10)))
    const large = 'a'.repeat(slabSize) + 'b'.repeat(slabSize) + 'c'
    const tail = 'D'.repeat(slabSize)
    const expected = tiny.map(chunk => new TextDecoder().decode(chunk)).join('') + large + tail
    await expect(readBoundedResponse(streamOf(...tiny, bytes(large), bytes(tail)), expected.length))
      .resolves.toBe(expected)
  })

  it('bounds slab capacity and assembles once only after end-of-stream', async () => {
    const part = bytes('a'.repeat(slabSize))
    const last = bytes('123')
    const source = controlled()
    const capacities: number[] = []
    const NativeUint8Array = Uint8Array
    vi.stubGlobal('Uint8Array', new Proxy(NativeUint8Array, {
      construct(target, args, newTarget) {
        const value = Reflect.construct(target, args, newTarget) as Uint8Array
        if (typeof args[0] === 'number') capacities.push(value.byteLength)
        return value
      },
    }))
    const read = readBoundedResponse(source.stream, slabSize + 9)
    try {
      expect(capacities).toEqual([])
      source.controller.enqueue(part)
      source.controller.enqueue(last)
      source.close()
      await expect(read).resolves.toBe('a'.repeat(slabSize) + '123')
      expect(capacities).toEqual([slabSize, 9, slabSize + 3])
    } finally {
      if (source.stream.locked) source.error(new Error('test fixture cleanup'))
      await read.catch(() => {})
      vi.unstubAllGlobals()
    }
  })

  it('counts and copies only the delivered view without retaining its backing buffer', async () => {
    const backing = new Uint8Array(slabSize * 2).fill(88)
    const view = backing.subarray(124, 127)
    view.set(bytes('one'))
    const source = controlled(view)
    const read = readBoundedResponse(source.stream, 3)
    try {
      await waitingForRead(read, source.waiting)
      backing.fill(89)
    } finally {
      source.close()
    }
    await expect(read).resolves.toBe('one')
  })
})

describe('strict UTF-8', () => {
  it('decodes ASCII and sequences of two, three and four bytes across chunk and slab boundaries', async () => {
    const expected = 'a'.repeat(slabSize - 1) + 'é€🌍'
    const encoded = bytes(expected)
    const rest = Array.from(encoded.subarray(slabSize), byte => Uint8Array.of(byte))
    await expect(readBoundedResponse(streamOf(encoded.subarray(0, slabSize), ...rest), encoded.length))
      .resolves.toBe(expected)
  })

  it('preserves the existing BOM behavior even when the leading BOM is split', async () => {
    const encoded = bytes('\uFEFFA\uFEFF')
    await expect(readBoundedResponse(streamOf(encoded.subarray(0, 1), encoded.subarray(1)), encoded.length))
      .resolves.toBe('A\uFEFF')
  })

  it.each([
    ['leading byte', [0xff]],
    ['continuation byte', [0xe2, 0x28, 0xa1]],
    ['overlong encoding', [0xc0, 0xaf]],
    ['surrogate', [0xed, 0xa0, 0x80]],
    ['incomplete sequence', [0xf0, 0x9f, 0x8c]],
  ] as const)('rejects an invalid %s', async (_name, malformed) => {
    const stream = streamOf(bytes('prefix'), Uint8Array.from(malformed))
    await failure(readBoundedResponse(stream, 32), 'encoding')
    expect(stream.locked).toBe(false)
  })
})

describe('stream ownership and cancellation', () => {
  it('leaves a pre-aborted stream with the caller and suppresses its abort reason', async () => {
    const source = controlled()
    const abort = new AbortController()
    abort.abort(new Error('private abort reason'))
    const acquire = vi.spyOn(source.stream, 'getReader')
    await failure(readBoundedResponse(source.stream, 8, abort.signal), 'cancelled')
    expect(acquire).not.toHaveBeenCalled()
    expect(source.cancel).not.toHaveBeenCalled()
    expect(source.stream.locked).toBe(false)
    source.close()
  })

  it.each([
    ['before the first read settles', undefined, 5],
    ['after partial consumption', 'ab', 5],
    ['at the exact limit before EOF', 'abcde', 5],
  ] as const)('aborts a pending native read %s', async (_name, first, budget) => {
    const abort = new AbortController()
    const cleanup = observeCleanup(abort.signal)
    const source = controlled(first === undefined ? undefined : bytes(first))
    const read = readBoundedResponse(source.stream, budget, abort.signal)
    try {
      await waitingForRead(read, source.waiting)
    } finally {
      abort.abort(new Error('private abort reason'))
    }
    await failure(read, 'cancelled')
    expect(source.cancel).toHaveBeenCalledExactlyOnceWith(undefined)
    cleanup(source.stream)
  })

  it('prefers observed cancellation to a queued EOF without cancelling the finished source', async () => {
    const abort = new AbortController()
    const cleanup = observeCleanup(abort.signal)
    const source = controlled()
    const read = readBoundedResponse(source.stream, 0, abort.signal)
    await waitingForRead(read, source.waiting)
    source.close()
    abort.abort()
    await failure(read, 'cancelled')
    expect(source.cancel).not.toHaveBeenCalled()
    cleanup(source.stream)
  })

  it('removes its listener and unlocks after success, overflow, read failure and encoding failure', async () => {
    const outcomes = ['success', 'oversized', 'stream', 'encoding'] as const
    for (const outcome of outcomes) {
      const abort = new AbortController()
      const cleanup = observeCleanup(abort.signal)
      const source = controlled(bytes('ab'))
      const read = readBoundedResponse(source.stream, outcome === 'encoding' ? 3 : 2, abort.signal)
      try {
        await waitingForRead(read, source.waiting)
        if (outcome === 'success') {
          source.close()
          await expect(read).resolves.toBe('ab')
        } else {
          if (outcome === 'stream') source.error(new Error('private read failure'))
          else source.controller.enqueue(Uint8Array.of(0xff))
          if (outcome === 'encoding') source.close()
          await failure(read, outcome)
        }
        cleanup(source.stream)
        abort.abort()
        expect(source.cancel).toHaveBeenCalledTimes(outcome === 'oversized' ? 1 : 0)
      } finally {
        abort.abort()
        await read.catch(() => {})
        vi.restoreAllMocks()
      }
    }
  })

  it('rejects a locked stream without touching the existing reader', async () => {
    const stream = streamOf(bytes('owned'))
    const owner = stream.getReader()
    try {
      await failure(readBoundedResponse(stream, 8), 'stream')
      expect(stream.locked).toBe(true)
      await expect(owner.read()).resolves.toEqual({ done: false, value: bytes('owned') })
    } finally {
      owner.releaseLock()
    }
  })

  it('rejects a non-binary chunk and cleans up the unfinished stream', async () => {
    const source = controlled('not a byte view' as unknown as Uint8Array)
    await failure(readBoundedResponse(source.stream, 32), 'stream')
    expect(source.cancel).toHaveBeenCalledExactlyOnceWith(undefined)
    expect(source.stream.locked).toBe(false)
  })

  it('settles cancellation and releases the lock without waiting for source acknowledgement', async ({ onTestFinished }) => {
    const acknowledgement = deferred()
    const cancel = vi.fn(() => acknowledgement.promise)
    const source = controlled(undefined, cancel)
    const abort = new AbortController()
    onTestFinished(() => { abort.abort(); acknowledgement.resolve() })
    const cleanup = observeCleanup(abort.signal)
    const read = readBoundedResponse(source.stream, 5, abort.signal)
    try {
      await waitingForRead(read, source.waiting)
      abort.abort()
      await failure(read, 'cancelled')
      cleanup(source.stream)
      expect(cancel).toHaveBeenCalledExactlyOnceWith(undefined)
    } finally {
      acknowledgement.reject(new Error('private late cancellation failure'))
      await acknowledgement.promise.catch(() => {})
    }
  })
})
