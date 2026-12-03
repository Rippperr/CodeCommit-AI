export type ThemePreference = 'dark' | 'light' | 'system'
export const themeKey = 'codecommit-ai.theme'

export function parsePreference(value: string | null): ThemePreference {
  return value === 'light' || value === 'system' ? value : 'dark'
}

export function readPreference(): ThemePreference {
  try {
    return parsePreference(window.localStorage.getItem(themeKey))
  } catch {
    return 'dark'
  }
}

export function savePreference(preference: ThemePreference) {
  try {
    window.localStorage.setItem(themeKey, preference)
  } catch {
    // React state still holds the choice for this visit.
  }
}

export function systemAppearance() {
  try {
    return window.matchMedia('(prefers-color-scheme: light)')
  } catch {
    return undefined
  }
}

export function applyPreference(preference: ThemePreference, media?: MediaQueryList) {
  const light = preference === 'light' || (preference === 'system' && media?.matches === true)
  document.documentElement.dataset.theme = light ? 'light' : 'dark'
}

export function initializeTheme() {
  const preference = readPreference()
  applyPreference(preference, preference === 'system' ? systemAppearance() : undefined)
  return preference
}
