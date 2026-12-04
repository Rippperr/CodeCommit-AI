import { useId, useLayoutEffect, useRef, type ReactNode, type RefObject } from 'react'
import { Button } from './Button'

type Props = { open: boolean; onDismiss: () => void; title: string; description?: string; children: ReactNode;
  initialFocus?: RefObject<HTMLElement | null> | undefined; returnFocusFallback?: RefObject<HTMLElement | null>; dismissLabel?: string }

export function Dialog({ open, onDismiss, title, description, children, initialFocus, returnFocusFallback,
  dismissLabel = 'Close' }: Props) {
  const ref = useRef<HTMLDialogElement>(null)
  const dismiss = useRef<HTMLButtonElement>(null)
  const id = useId()
  const focusOptions = useRef({ initialFocus, returnFocusFallback })
  useLayoutEffect(() => {
    focusOptions.current = { initialFocus, returnFocusFallback }
  }, [initialFocus, returnFocusFallback])

  useLayoutEffect(() => {
    const dialog = ref.current
    if (!open || !dialog) return
    const trigger = document.activeElement
    dialog.showModal()
    const target = focusOptions.current.initialFocus?.current
    if (target && dialog.contains(target)) target.focus()
    if (document.activeElement !== target || !target) dismiss.current?.focus()
    return () => {
      if (dialog.open) dialog.close()
      if (trigger instanceof HTMLElement && trigger !== document.body && trigger.isConnected) {
        trigger.focus()
        if (document.activeElement === trigger) return
      }
      const fallback = focusOptions.current.returnFocusFallback?.current
      if (fallback?.isConnected && !dialog.contains(fallback)) fallback.focus()
    }
  }, [open])
  return <dialog ref={ref} className="ui-dialog" aria-labelledby={id}
    aria-describedby={description ? id + '-description' : undefined}
    onCancel={event => { event.preventDefault(); onDismiss() }}
    onClose={event => { if (open && !event.currentTarget.open) onDismiss() }}>
    <h2 id={id}>{title}</h2>{description && <p id={id + '-description'}>{description}</p>}
    <Button ref={dismiss} variant="secondary" onClick={onDismiss}>{dismissLabel}</Button>
    {children}
  </dialog>
}

export function ConfirmationDialog({ onConfirm, confirmLabel, ...props }: Omit<Props, 'children' | 'initialFocus' | 'dismissLabel'> &
  { confirmLabel: string; onConfirm: () => void }) {
  return <Dialog {...props} dismissLabel="Cancel">
    <Button variant="destructive" onClick={onConfirm}>{confirmLabel}</Button>
  </Dialog>
}
