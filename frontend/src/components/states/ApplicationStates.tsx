import type { ReactNode } from 'react'
import { Spinner } from '../ui/Spinner'

export function Skeleton() {
  return <div aria-hidden="true" className="ui-skeleton" />
}
export function LoadingState({ label }: { label: string }) {
  return <div role="status"><Spinner /> {label}</div>
}
export function EmptyState({ title, description, action }: { title: string; description: string; action?: ReactNode }) {
  return <div><h2>{title}</h2><p>{description}</p>{action}</div>
}
export function ErrorState({ kind = 'error', action }: { kind?: 'error' | 'offline' | 'unavailable'; action?: ReactNode }) {
  const copy = {
    error: ['Something went wrong', 'Please try again.'],
    offline: ['You are offline', 'Check your connection and try again.'],
    unavailable: ['Currently unavailable', 'This functionality is unavailable.'],
  }[kind]
  return <div><h2>{copy[0]}</h2><p>{copy[1]}</p>{action}</div>
}
