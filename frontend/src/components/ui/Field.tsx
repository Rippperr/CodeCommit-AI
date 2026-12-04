import { useId, type ComponentProps } from 'react'

type FieldProps = { label: string; helper?: string | undefined; error?: string | undefined }
export function Label(props: ComponentProps<'label'>) {
  return <label {...props} />
}

function useField({ id, helper, error, 'aria-describedby': external }: FieldProps & {
  id?: string | undefined; 'aria-describedby'?: string | undefined
}) {
  const generated = useId()
  const control = id ?? generated
  const helperId = helper ? generated + '-help' : undefined
  const errorId = error ? generated + '-error' : undefined
  const descriptions = [external, helperId, errorId].filter(Boolean).join(' ') || undefined
  return { helperId, errorId, attributes: { id: control, 'aria-describedby': descriptions } }
}

type FrameProps = FieldProps & ReturnType<typeof useField> & { children: React.ReactNode; required?: boolean | undefined }
function FieldFrame({ attributes, helperId, errorId, label, helper, error, children, required }: FrameProps) {
  return <div className="ui-field"><Label htmlFor={attributes.id}>{label}{required && ' (required)'}</Label>
    {children}{helper && <p id={helperId}>{helper}</p>}{error && <p id={errorId} className="text-error">{error}</p>}
  </div>
}

export function Input({ label, helper, error, ...props }: FieldProps & ComponentProps<'input'>) {
  const field = useField({ ...props, label, helper, error })
  return <FieldFrame {...field} {...{ label, helper, error }} required={props.required}>
    <input {...props} {...field.attributes} aria-invalid={error ? true : props['aria-invalid']} />
  </FieldFrame>
}
export function Textarea({ label, helper, error, ...props }: FieldProps & ComponentProps<'textarea'>) {
  const field = useField({ ...props, label, helper, error })
  return <FieldFrame {...field} {...{ label, helper, error }} required={props.required}>
    <textarea {...props} {...field.attributes} aria-invalid={error ? true : props['aria-invalid']} />
  </FieldFrame>
}
