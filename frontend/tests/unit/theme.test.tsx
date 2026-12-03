import { StrictMode } from 'react'
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { ThemeProvider } from '../../src/components/theme/ThemeProvider'
import { ThemeSelect } from '../../src/components/theme/ThemeSelect'
import { initializeTheme, parsePreference, themeKey } from '../../src/components/theme/preference'

let originalTheme: string | undefined
let stored: string | null
beforeEach(() => {
  originalTheme = document.documentElement.dataset.theme
  stored = localStorage.getItem(themeKey)
  localStorage.removeItem(themeKey)
})
afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  if (originalTheme === undefined) delete document.documentElement.dataset.theme
  else document.documentElement.dataset.theme = originalTheme
  if (stored === null) localStorage.removeItem(themeKey)
  else localStorage.setItem(themeKey, stored)
})

test.each(['dark', 'light', 'system'] as const)('accepts the %s preference', value => {
  expect(parsePreference(value)).toBe(value)
})

test.each([null, 'LIGHT', 'other'])('falls back to dark for %s', value => {
  if (value !== null) localStorage.setItem(themeKey, value)
  expect(initializeTheme()).toBe('dark')
  expect(document.documentElement.dataset.theme).toBe('dark')
})

test('remains usable when reads, writes and media detection fail', () => {
  vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('blocked') })
  vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('blocked') })
  vi.stubGlobal('matchMedia', () => { throw new Error('unavailable') })
  render(<ThemeProvider initialPreference={initializeTheme()}><ThemeSelect /></ThemeProvider>)
  const control = screen.getByRole('combobox', { name: 'Appearance' })
  fireEvent.change(control, { target: { value: 'light' } })
  expect(document.documentElement.dataset.theme).toBe('light')
  fireEvent.change(control, { target: { value: 'system' } })
  expect(control).toHaveValue('system')
  expect(document.documentElement.dataset.theme).toBe('dark')
})

test('system tracks OS changes and StrictMode releases every subscription', () => {
  const listeners = new Set<() => void>()
  const media = {
    matches: true,
    addEventListener: vi.fn((_: string, update: () => void) => listeners.add(update)),
    removeEventListener: vi.fn((_: string, update: () => void) => listeners.delete(update)),
  }
  vi.stubGlobal('matchMedia', () => media)
  localStorage.setItem(themeKey, 'system')
  const initial = initializeTheme()
  expect(document.documentElement.dataset.theme).toBe('light')
  const view = render(<StrictMode><ThemeProvider initialPreference={initial}><ThemeSelect /></ThemeProvider></StrictMode>)
  expect(listeners.size).toBe(1)
  act(() => { media.matches = false; listeners.forEach(update => update()) })
  expect(document.documentElement.dataset.theme).toBe('dark')
  const control = screen.getByRole('combobox', { name: 'Appearance' })
  for (const value of ['light', 'dark']) {
    fireEvent.change(control, { target: { value } })
    expect(listeners.size).toBe(0)
    media.matches = value === 'dark'
    listeners.forEach(update => update())
    expect(document.documentElement.dataset.theme).toBe(value)
    expect(localStorage.getItem(themeKey)).toBe(value)
  }
  fireEvent.change(control, { target: { value: 'system' } })
  view.unmount()
  expect(listeners.size).toBe(0)
  expect(media.addEventListener.mock.calls.length).toBe(media.removeEventListener.mock.calls.length)
})
