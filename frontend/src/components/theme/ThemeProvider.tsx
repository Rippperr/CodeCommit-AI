import { useLayoutEffect, useState, type ReactNode } from 'react'
import { applyPreference, savePreference, systemAppearance, type ThemePreference } from './preference'
import { ThemeContext } from './ThemeContext'

export function ThemeProvider({ initialPreference, children }: {
  initialPreference: ThemePreference
  children: ReactNode
}) {
  const [preference, setPreference] = useState(initialPreference)
  useLayoutEffect(() => {
    const media = preference === 'system' ? systemAppearance() : undefined
    const update = () => applyPreference(preference, media)
    update()
    if (!media) return
    try {
      media.addEventListener('change', update)
    } catch {
      // Keep the resolved snapshot when live preference events are unavailable.
      return
    }
    return () => media.removeEventListener('change', update)
  }, [preference])

  function select(value: ThemePreference) {
    setPreference(value)
    savePreference(value)
  }
  return <ThemeContext.Provider value={{ preference, select }}>{children}</ThemeContext.Provider>
}
