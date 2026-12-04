import { ApiError } from '../api/errors'

export function linkSignals(owner: AbortSignal, caller?: AbortSignal) {
  const controller = new AbortController()
  const cancel = () => controller.abort()
  if (owner.aborted || caller?.aborted) cancel()
  else {
    owner.addEventListener('abort', cancel, { once: true })
    caller?.addEventListener('abort', cancel, { once: true })
  }
  return {
    signal: controller.signal,
    dispose() {
      owner.removeEventListener('abort', cancel)
      caller?.removeEventListener('abort', cancel)
    },
  }
}

export async function abortable<T>(signal: AbortSignal, dispatch: () => Promise<T>): Promise<T> {
  if (signal.aborted) throw new ApiError('cancelled')
  let cancel!: () => void
  const cancellation = new Promise<never>((_, reject) => {
    cancel = () => reject(new ApiError('cancelled'))
    signal.addEventListener('abort', cancel, { once: true })
  })
  // Defer dispatch until the race is installed, including for synchronous throws.
  const result = Promise.resolve().then(() => {
    if (signal.aborted) throw new ApiError('cancelled')
    return dispatch()
  })
  try { return await Promise.race([cancellation, result]) } finally {
    signal.removeEventListener('abort', cancel)
  }
}
