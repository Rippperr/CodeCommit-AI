import { useId, type ReactNode } from 'react'

export function PagePanel({ title, children }: { title: string; children: ReactNode }) {
  const headingId = useId()
  return (
    <section aria-labelledby={headingId} className="w-full max-w-xl rounded-xl border border-outline bg-surface p-6 sm:p-10">
      <div aria-hidden="true" className="mb-6 h-1 w-10 rounded-full bg-accent" />
      <h1 id={headingId} className="text-3xl font-semibold tracking-tight sm:text-4xl">{title}</h1>
      {children}
    </section>
  )
}
