import { onlineManager } from '@tanstack/react-query'
import { DispatchAttempt } from '../api/dispatchAttempt'
import { ApiError } from '../api/errors'
import { linkSignals } from '../session/cancellation'
import type { OperationInput, OperationOutput, PrivateOperation, PrivateSession } from '../session/sessionStore'
import { identifyOperation, type Reconciliation } from './policy'

export function createOperationContext() {
  const owner = new AbortController()
  return { signal: owner.signal, invalidate: () => owner.abort() }
}

export type OperationContext = ReturnType<typeof createOperationContext>
export interface ReconciliationReceipt {
  readonly policy: Reconciliation
}

type Rejected = { state: 'rejected'; reason: 'offline' | 'duplicate' | 'invalid' | 'capacity' }
  | { state: 'rejected'; reason: 'reconciliation-required'; receipt: ReconciliationReceipt }
type Abandoned = { state: 'cancelled-before-dispatch' } | { state: 'obsolete' }
type Failure = { kind: ApiError['kind']; status?: number }
export type Outcome<T> = Rejected | Abandoned | { state: 'succeeded'; value: T }
  | { state: 'definitively-rejected'; at: 'before-dispatch' | 'response'; failure: Failure }
  | { state: 'ambiguous'; failure: Failure; receipt?: ReconciliationReceipt }
export type Admission<T> = Rejected | Abandoned | { state: 'pending'; completion: Promise<Outcome<T>> }

interface Slot {
  attempt: DispatchAttempt
  settled: boolean
  completed: boolean
  receipt?: ReconciliationReceipt
}

class AdmissionFailure extends Error {
  constructor(readonly result: Rejected | Abandoned) { super('Operation was not admitted.') }
}

const maxSlots = 128
const connected = () => onlineManager.isOnline() && globalThis.navigator?.onLine !== false

function createOperationManager(session: PrivateSession, isOnline: () => boolean) {
  const slots = new Map<string, Slot>()
  session.signal.addEventListener('abort', () => slots.clear(), { once: true })

  function reservation(key: string): Rejected | undefined {
    const previous = slots.get(key)
    if (!previous) return undefined
    if (previous.completed && previous.settled && previous.receipt) {
      return { state: 'rejected', reason: 'reconciliation-required', receipt: previous.receipt }
    }
    return { state: 'rejected', reason: 'duplicate' }
  }

  function status<K extends PrivateOperation>(name: K, input: OperationInput<K>, context: OperationContext) {
    if (!session.isCurrent() || context.signal.aborted) return { state: 'obsolete' } as const
    const identity = identifyOperation(name, input)
    return identity ? reservation(identity.key) : { state: 'rejected', reason: 'invalid' } as const
  }

  function run<K extends PrivateOperation>(name: K, input: OperationInput<K>, context: OperationContext,
    caller?: AbortSignal): Admission<OperationOutput<K>> {
    function checkAdmission(): Rejected | Abandoned | undefined {
      if (!session.isCurrent() || context.signal.aborted) return { state: 'obsolete' }
      if (caller?.aborted) return { state: 'cancelled-before-dispatch' }
      if (!isOnline()) return { state: 'rejected', reason: 'offline' }
    }

    const rejection = checkAdmission()
    if (rejection) return rejection
    // Current operation inputs are flat DTOs. Bind the same snapshot to the key and request.
    const request = input && typeof input === 'object' ? { ...input } : input
    const identity = identifyOperation(name, request)
    if (!identity) return { state: 'rejected', reason: 'invalid' }
    const { key, policy } = identity
    const blocked = reservation(key)
    if (blocked) return blocked
    if (slots.size >= maxSlots) return { state: 'rejected', reason: 'capacity' }

    const slot: Slot = { attempt: new DispatchAttempt(), settled: false, completed: false }
    slots.set(key, slot)
    return { state: 'pending', completion: execute() }

    function release() {
      if (slots.get(key) === slot && slot.completed && (!slot.attempt.invoked || slot.settled) && !slot.receipt) slots.delete(key)
    }

    function assertAdmission() {
      const blocked = checkAdmission()
      if (blocked) throw new AdmissionFailure(blocked)
    }

    async function execute(): Promise<Outcome<OperationOutput<K>>> {
      const linked = linkSignals(context.signal, caller)
      let value: { output: OperationOutput<K> } | undefined
      let dispatchRejection: Rejected | Abandoned | undefined
      const cache = session.client.getMutationCache()
      let remove: (() => void) | undefined
      try {
        const mutation = cache.build<void, Error, void, unknown>(session.client, {
          retry: false, networkMode: 'always', gcTime: 0,
          mutationFn: async () => {
            assertAdmission()
            value = { output: await session.request(name, request, linked.signal, {
              dispatchAttempt: slot.attempt,
              beforeDispatch() {
                dispatchRejection = checkAdmission()
                if (dispatchRejection) throw new AdmissionFailure(dispatchRejection)
              },
              settled() {
                slot.settled = true
                release()
              },
            }) }
          },
        })
        remove = () => cache.remove(mutation)
        await mutation.execute(undefined)
        if (!session.isCurrent() || context.signal.aborted) return { state: 'obsolete' }
        if (!value) throw new ApiError('contract')
        return { state: 'succeeded', value: value.output }
      } catch (error) {
        const current = session.isCurrent()
        const obsolete = !current || context.signal.aborted
        const failure: Failure = error instanceof ApiError
          ? { kind: error.kind, ...(error.status === undefined ? {} : { status: error.status }) }
          : { kind: 'network' }
        const definitive = slot.attempt.invoked && failure.status !== undefined &&
          !['cancelled', 'network', 'encoding', 'contract'].includes(failure.kind) &&
          policy.definitive?.includes(failure.status)
        if (slot.attempt.invoked && !definitive && current && policy.reconcile) {
          slot.receipt = Object.freeze({ policy: policy.reconcile })
        }
        if (obsolete) return { state: 'obsolete' }
        if (dispatchRejection) return dispatchRejection
        if (error instanceof AdmissionFailure) return error.result
        if (!slot.attempt.invoked) {
          if (caller?.aborted || failure.kind === 'cancelled') return { state: 'cancelled-before-dispatch' }
          return { state: 'definitively-rejected', at: 'before-dispatch', failure }
        }
        if (definitive) return { state: 'definitively-rejected', at: 'response', failure }
        return { state: 'ambiguous', failure, ...(slot.receipt ? { receipt: slot.receipt } : {}) }
      } finally {
        linked.dispose()
        remove?.()
        slot.completed = true
        release()
      }
    }
  }

  function acknowledge(receipt: ReconciliationReceipt, resolution: 'verified-state' | 'user-confirmed',
    context: OperationContext) {
    if (!session.isCurrent() || context.signal.aborted ||
        (resolution !== 'verified-state' && resolution !== 'user-confirmed')) return false
    for (const [key, slot] of slots) {
      if (slot.receipt === receipt && slot.completed && slot.settled) {
        slots.delete(key)
        return true
      }
    }
    return false
  }

  return { run, status, acknowledge }
}

type Manager = ReturnType<typeof createOperationManager>
const managers = new WeakMap<PrivateSession, Manager>()

export function operationsFor(session: PrivateSession, isOnline = connected): Manager {
  const existing = managers.get(session)
  if (existing) return existing
  const manager = createOperationManager(session, isOnline)
  managers.set(session, manager)
  return manager
}
