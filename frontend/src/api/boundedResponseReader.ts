const slabSize = 16 * 1024

const messages = {
  'invalid-budget': 'The response byte budget is invalid.',
  oversized: 'The response exceeds its byte budget.',
  cancelled: 'The response read was cancelled.',
  encoding: 'The response is not valid UTF-8.',
  stream: 'The response stream could not be read.',
}

export class BoundedResponseError extends Error {
  constructor(readonly kind: keyof typeof messages) {
    super(messages[kind])
    this.name = 'BoundedResponseError'
  }
}

/** Reads a complete byte stream. Ownership transfers only if getReader succeeds. */
export async function readBoundedResponse(
  stream: ReadableStream<Uint8Array>, budget: number, signal?: AbortSignal,
): Promise<string> {
  if (!Number.isSafeInteger(budget) || budget < 0) throw new BoundedResponseError('invalid-budget')
  const checkAbort = () => {
    if (signal?.aborted) throw new BoundedResponseError('cancelled')
  }
  checkAbort()

  let reader: ReadableStreamDefaultReader<Uint8Array>
  try {
    reader = stream.getReader()
  } catch {
    checkAbort()
    throw new BoundedResponseError('stream')
  }

  const slabs: Uint8Array<ArrayBuffer>[] = []
  let consumed = 0
  let capacity = 0
  let used = 0
  let finished = false
  let cancelling = false
  const cancel = () => {
    if (finished || cancelling) return
    cancelling = true
    // A native pending read settles independently of the source's cancel acknowledgement.
    try {
      void reader.cancel().catch(() => {})
    } catch {
      // A cleanup failure must not change the primary outcome.
    }
  }

  try {
    signal?.addEventListener('abort', cancel, { once: true })
    for (;;) {
      checkAbort()
      let result: ReadableStreamReadResult<Uint8Array>
      try {
        result = await reader.read()
      } catch {
        checkAbort()
        throw new BoundedResponseError('stream')
      }
      finished = result.done
      checkAbort()
      if (result.done) break

      const chunk = result.value
      if (!ArrayBuffer.isView(chunk) || Object.prototype.toString.call(chunk) !== '[object Uint8Array]') {
        throw new BoundedResponseError('stream')
      }
      const chunkLength = chunk.byteLength
      if (chunkLength > budget - consumed) throw new BoundedResponseError('oversized')

      let offset = 0
      while (offset < chunkLength) {
        let slab = slabs.at(-1)
        if (!slab || used === slab.length) {
          slab = new Uint8Array(Math.min(slabSize, budget - capacity))
          slabs.push(slab)
          capacity += slab.length
          used = 0
        }
        const length = Math.min(chunkLength - offset, slab.length - used)
        slab.set(chunk.subarray(offset, offset + length), used)
        used += length
        offset += length
      }
      consumed += chunkLength
    }

    let bytes: Uint8Array<ArrayBuffer> | undefined
    if (slabs.length <= 1) {
      bytes = slabs[0]?.subarray(0, used)
    } else {
      bytes = new Uint8Array(consumed)
      let offset = 0
      for (const page of slabs) {
        const populated = page.subarray(0, consumed - offset)
        bytes.set(populated, offset)
        offset += populated.length
      }
      slabs.length = 0
    }
    if (!bytes) return ''
    try {
      return new TextDecoder('utf-8', { fatal: true }).decode(bytes)
    } catch {
      throw new BoundedResponseError('encoding')
    }
  } finally {
    slabs.length = 0
    signal?.removeEventListener('abort', cancel)
    cancel()
    reader.releaseLock()
  }
}
