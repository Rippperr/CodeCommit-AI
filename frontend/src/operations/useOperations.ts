import { useCallback, useLayoutEffect, useMemo, useRef } from 'react'
import { usePrivateSession } from '../session/sessionContext'
import type { OperationInput, PrivateOperation } from '../session/sessionStore'
import { createOperationContext, operationsFor, type OperationContext } from './manager'

/** Acquire the committed presentation from an event handler, then retain it through settlement. */
export function useOperationContext(workspace: string, selection?: string, snapshot?: string) {
  const current = useRef<OperationContext | undefined>(undefined)
  useLayoutEffect(() => {
    current.current = createOperationContext()
    return () => {
      const previous = current.current
      current.current = undefined
      previous?.invalidate()
    }
  }, [workspace, selection, snapshot])
  return useCallback(() => {
    if (current.current?.signal.aborted) current.current = createOperationContext()
    return current.current
  }, [])
}

export function useOperations() {
  const session = usePrivateSession()
  return useMemo(() => ({
    run: <K extends PrivateOperation>(name: K, input: OperationInput<K>, context: OperationContext, signal?: AbortSignal) =>
      operationsFor(session).run(name, input, context, signal),
    status: <K extends PrivateOperation>(name: K, input: OperationInput<K>, context: OperationContext) =>
      operationsFor(session).status(name, input, context),
    acknowledge: (...args: Parameters<ReturnType<typeof operationsFor>['acknowledge']>) =>
      operationsFor(session).acknowledge(...args),
  }), [session])
}
