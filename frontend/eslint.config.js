import js from '@eslint/js'
import { defineConfig, globalIgnores } from 'eslint/config'
import reactHooks from 'eslint-plugin-react-hooks'
import { reactRefresh } from 'eslint-plugin-react-refresh'
import globals from 'globals'
import tseslint from 'typescript-eslint'

const internalApi = {
  regex: '(?:^|/)api/(?:transport|url)(?:\\.[cm]?[jt]sx?)?$',
  message: 'Use the named operations in api/client instead.',
}

export default defineConfig([
  globalIgnores(['dist/**', 'coverage/**', 'playwright-report/**', 'test-results/**', 'blob-report/**']),
  {
    files: ['src/**/*.{ts,tsx}', 'tests/**/*.{ts,tsx}', '*.config.ts'],
    extends: [js.configs.recommended, tseslint.configs.recommended],
  },
  {
    files: ['src/**/*.{ts,tsx}'],
    extends: [reactHooks.configs.flat.recommended, reactRefresh.configs.vite()],
    languageOptions: { globals: globals.browser },
  },
  {
    files: ['tests/unit/**/*.{ts,tsx}'],
    languageOptions: { globals: globals.browser },
  },
  {
    files: ['src/**/*.{ts,tsx}'],
    ignores: ['src/api/**'],
    rules: {
      'no-restricted-imports': ['error', {
        patterns: [internalApi],
      }],
    },
  },
  {
    files: ['src/**/*.{ts,tsx}'],
    ignores: ['src/api/**', 'src/session/**', 'src/operations/**'],
    rules: {
      'no-restricted-imports': ['error', {
        patterns: [
          internalApi,
          {
            regex: '(?:^|/)session/sessionContext(?:\\.[cm]?[jt]sx?)?$',
            importNames: ['SessionContext', 'PrivateSessionContext', 'useSessionBoundary', 'usePrivateSession'],
            message: 'Use useSession, usePrivateRequest or useOperations.',
          },
          {
            regex: '(?:^|/)(?:session/sessionStore|operations/manager|api/dispatchAttempt)(?:\\.[cm]?[jt]sx?)?$',
            allowTypeImports: true,
            message: 'Use the feature hooks for session and operation capabilities.',
          },
        ],
      }],
      'no-restricted-syntax': ['error', {
        selector: 'ImportExpression[source.value=/(?:^|\\u002F)(?:session\\u002F(?:sessionContext|sessionStore)|operations\\u002Fmanager|api\\u002FdispatchAttempt)(?:\\.[cm]?[jt]sx?)?$/]',
        message: 'Use static imports of the feature hooks for session and operation capabilities.',
      }],
    },
  },
  {
    files: ['*.config.js', '*.config.ts', 'tests/browser/**/*.ts'],
    extends: [js.configs.recommended],
    languageOptions: { globals: globals.nodeBuiltin },
  },
])
