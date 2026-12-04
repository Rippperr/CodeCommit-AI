import type { ComponentProps, ReactNode } from 'react'
import { Spinner } from './Spinner'

type Props = ComponentProps<'button'> & {
  variant?: 'primary' | 'secondary' | 'ghost' | 'destructive'
  size?: 'regular' | 'large'
  loading?: boolean
  leading?: ReactNode
  trailing?: ReactNode
}

export function Button({ variant = 'primary', size = 'regular', loading, disabled, leading, trailing,
  type = 'button', children, className = '', ...props }: Props) {
  return <button {...props} type={type} disabled={disabled || loading} aria-busy={loading || undefined}
    className={`ui-button ${className}`} data-variant={variant} data-size={size}>
    {loading ? <Spinner /> : leading && <span aria-hidden="true">{leading}</span>}
    {children}{loading && ' '}{loading && <span className="sr-only"> in progress</span>}
    {trailing && <span aria-hidden="true">{trailing}</span>}
  </button>
}

export function IconButton({ label, children, ...props }: Omit<Props, 'aria-label'> & { label: string }) {
  return <Button {...props} aria-label={props.loading ? label + ' in progress' : label}>
    <span aria-hidden="true">{children}</span>
  </Button>
}
