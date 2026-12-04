import type { ReactNode } from 'react'

type Tone = 'neutral' | 'information' | 'success' | 'warning' | 'error'
export function StatusBadge({ tone = 'neutral', children }: { tone?: Tone; children: string }) {
  return <span className="ui-badge" data-tone={tone}>{children}</span>
}
export function Alert({ tone = 'information', title, children, urgent = false }: {
  tone?: Tone; title: string; children: ReactNode; urgent?: boolean
}) {
  return <div className="ui-alert" data-tone={tone} role={urgent ? 'alert' : undefined}>
    <strong>{title}</strong><div>{children}</div>
  </div>
}
