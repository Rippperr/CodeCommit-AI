import { fireEvent, render, screen } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { Button, IconButton } from '../../src/components/ui/Button'
import { ConfirmationDialog } from '../../src/components/ui/Dialog'
import { Input, Textarea } from '../../src/components/ui/Field'
import { Alert, StatusBadge } from '../../src/components/ui/Feedback'
import { Card } from '../../src/components/ui/Card'
import { EmptyState, ErrorState, LoadingState, Skeleton } from '../../src/components/states/ApplicationStates'

it('keeps submission explicit and blocks disabled and pending actions', () => {
  const submit = vi.fn(), activate = vi.fn()
  render(<form onSubmit={e => { e.preventDefault(); submit() }}>
    <Button variant="secondary">Preview</Button><Button type="submit">Send</Button>
    <Button loading onClick={activate}>Save</Button><Button disabled variant="destructive" onClick={activate}>Delete</Button>
    <IconButton label="Details" variant="ghost"><svg><title>Decoration</title></svg></IconButton>
  </form>)
  for (const name of ['Preview', 'Save in progress', 'Delete', 'Details']) fireEvent.click(screen.getByRole('button', { name }))
  expect(submit).not.toHaveBeenCalled()
  expect(activate).not.toHaveBeenCalled()
  fireEvent.click(screen.getByRole('button', { name: 'Send' }))
  expect(submit).toHaveBeenCalledOnce()
})

it('preserves native attributes, IDs and all relevant field descriptions', () => {
  render(<><p id="external">External</p><Input label="Name" id="name" aria-describedby="external"
    required helper="Use letters." error="Name is required." autoComplete="name" />
    <Textarea label="Notes" defaultValue="Initial" readOnly /><Input label="Other" disabled /></>)
  const name = screen.getByLabelText('Name (required)')
  expect(name).toHaveAttribute('id', 'name')
  expect(name).toHaveAccessibleDescription('External Use letters. Name is required.')
  expect(name).toBeInvalid()
  expect(name).toHaveAttribute('autocomplete', 'name')
  expect(screen.getByLabelText('Notes')).toHaveValue('Initial')
  expect(screen.getByLabelText('Notes').id).not.toBe(screen.getByLabelText('Other').id)
  expect(screen.getByLabelText('Other')).toBeDisabled()
})

it('keeps static feedback quiet and reserves alerts for urgent updates', () => {
  const { rerender } = render(<Card><h2>Settings</h2><StatusBadge tone="neutral">Draft</StatusBadge>
    <Alert tone="warning" title="Attention">Review the changes.</Alert></Card>)
  expect(screen.getByRole('heading', { level: 2 })).toHaveTextContent('Settings')
  expect(screen.queryByRole('region')).toBeNull()
  expect(screen.queryByRole('alert')).toBeNull()
  rerender(<Alert urgent tone="error" title="Save failed">Try again.</Alert>)
  expect(screen.getByRole('alert')).toHaveTextContent('Save failed')
})

it('distinguishes pending, empty, failed, offline and unavailable content', () => {
  const { rerender } = render(<><Skeleton /><LoadingState label="Loading settings" /></>)
  expect(screen.getByRole('status')).toHaveTextContent('Loading settings')
  rerender(<EmptyState title="No items" description="Your list is empty." />)
  expect(screen.getByRole('heading')).toHaveTextContent('No items')
  for (const [kind, title] of [['error', 'Something went wrong'], ['offline', 'You are offline'], ['unavailable', 'Currently unavailable']] as const) {
    rerender(<ErrorState kind={kind} action={<Button>Retry</Button>} />)
    expect(screen.getByRole('heading')).toHaveTextContent(title)
    expect(screen.getByRole('button')).toHaveAccessibleName('Retry')
  }
})

it('keeps confirmation controlled and separates cancellation from confirmation', () => {
  const confirm = vi.fn(), dismiss = vi.fn()
  const props = { title: 'Discard edits?', confirmLabel: 'Discard', onConfirm: confirm, onDismiss: dismiss }
  const { rerender } = render(<ConfirmationDialog {...props} open={false} />)
  const dialog = document.querySelector('dialog')!
  dialog.showModal = () => { dialog.open = true }
  dialog.close = () => { dialog.open = false }
  rerender(<ConfirmationDialog {...props} open />)
  expect(screen.getByRole('button', { name: 'Cancel' })).toHaveFocus()
  fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
  expect(dismiss).toHaveBeenCalledOnce()
  expect(confirm).not.toHaveBeenCalled()
  fireEvent.click(screen.getByRole('button', { name: 'Discard' }))
  expect(confirm).toHaveBeenCalledOnce()
  rerender(<ConfirmationDialog {...props} open={false} />)
  expect(dialog.open).toBe(false)
})

it('preserves read-only and required attributes and follows controlled updates', () => {
  const change = vi.fn()
  const { rerender } = render(<Input label="Title" required value="Draft" onChange={change} />)
  const input = screen.getByRole('textbox')
  expect(input).toBeRequired()
  fireEvent.change(input, { target: { value: 'Edited' } })
  expect(change).toHaveBeenCalledOnce()
  expect(input).toHaveValue('Draft')
  rerender(<Input label="Title" value="Edited" readOnly />)
  expect(input).toHaveValue('Edited')
  expect(input).toHaveAttribute('readonly')
})
