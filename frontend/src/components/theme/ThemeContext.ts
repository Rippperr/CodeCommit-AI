import { createContext } from 'react'
import type { ThemePreference } from './preference'

export const ThemeContext = createContext<{
  preference: ThemePreference
  select: (value: ThemePreference) => void
} | null>(null)
