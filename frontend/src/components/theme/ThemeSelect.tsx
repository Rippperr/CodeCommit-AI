import { useContext } from 'react'
import { ThemeContext } from './ThemeContext'
import { parsePreference } from './preference'

export function ThemeSelect() {
  const theme = useContext(ThemeContext)
  if (!theme) return null
  return (
    <label className="theme-row">
      <span>Appearance</span>
      <select value={theme.preference} onChange={event => theme.select(parsePreference(event.target.value))}>
        <option value="dark">Dark</option>
        <option value="light">Light</option>
        <option value="system">System</option>
      </select>
    </label>
  )
}
