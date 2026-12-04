import { StrictMode, useRef, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { Button } from '../../../src/components/ui/Button'
import { ConfirmationDialog, Dialog } from '../../../src/components/ui/Dialog'
import { Input } from '../../../src/components/ui/Field'
import '../../../src/styles.css'

type TriggerState = 'available' | 'hidden' | 'disabled' | 'removed'

function Fixture() {
  const [open, setOpen] = useState(false)
  const [mounted, setMounted] = useState(false)
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [confirmCount, setConfirmCount] = useState(0)
  const [dismissCount, setDismissCount] = useState(0)
  const [closeOnConfirm, setCloseOnConfirm] = useState(false)
  const [triggerState, setTriggerState] = useState<TriggerState>('available')
  const [activations, setActivations] = useState(0)
  const fallback = useRef<HTMLButtonElement>(null)
  const field = useRef<HTMLInputElement>(null)
  const [useFieldFocus, setUseFieldFocus] = useState(false)

  return <>
    <style>{'main { padding: 1rem; } .fixture-content { min-height: 45rem; }'}</style>
    {triggerState !== 'removed' &&
      <Button hidden={triggerState === 'hidden'} disabled={triggerState === 'disabled'}
        onClick={() => setOpen(true)}>Open sample</Button>}
    <Button ref={fallback} onClick={() => setTriggerState('available')}>Restore sample trigger</Button>
    <Button disabled onClick={() => setActivations(count => count + 1)}>Disabled action</Button>
    <Button loading onClick={() => setActivations(count => count + 1)}>Pending action</Button>
    <p>Activations: {activations}</p>
    <Button onClick={() => setMounted(true)}>Mount open dialog</Button>
    <Button onClick={() => setConfirmOpen(true)}>Open confirmation</Button>
    <label><input type="checkbox" checked={closeOnConfirm} onChange={event => setCloseOnConfirm(event.target.checked)} />
      Close after confirmation
    </label>
    <p>Confirmations: {confirmCount}</p>
    <p>Cancellations: {dismissCount}</p>
    <Dialog open={open} onDismiss={() => setOpen(false)} title="Sample" description="Review sample." dismissLabel="Cancel"
      returnFocusFallback={fallback} initialFocus={useFieldFocus ? field : undefined}>
      <form method="dialog">
        <Input ref={field} label="Value" required />
        <Button type="submit">Accept</Button>
      </form>
      <Button onClick={() => setUseFieldFocus(true)}>Change initial focus</Button>
      <div className="fixture-content"><p>Additional sample information.</p></div>
      {(['hidden', 'disabled', 'removed'] as const).map(state =>
        <Button key={state} onClick={() => { setTriggerState(state); setOpen(false) }}>Close with trigger {state}</Button>
      )}
    </Dialog>
    {mounted && <Dialog open title="Mounted open" onDismiss={() => setMounted(false)}>
      <Button onClick={() => setMounted(false)}>Unmount dialog</Button>
    </Dialog>}
    <ConfirmationDialog open={confirmOpen} title="Discard sample?" confirmLabel="Discard"
      onDismiss={() => { setDismissCount(count => count + 1); setConfirmOpen(false) }}
      onConfirm={() => { setConfirmCount(count => count + 1); if (closeOnConfirm) setConfirmOpen(false) }} />
  </>
}
createRoot(document.getElementById('root')!).render(<StrictMode><Fixture /></StrictMode>)
