import type { ComponentProps } from 'react'

export function Card({ as: Element = 'div', className = '', ...props }: ComponentProps<'div'> & { as?: 'section' | 'div' }) {
  return <Element {...props} className={`page-panel rounded-xl border border-outline bg-surface ${className}`} />
}
