import js from '@eslint/js'
import { defineConfig, globalIgnores } from 'eslint/config'
import reactHooks from 'eslint-plugin-react-hooks'
import { reactRefresh } from 'eslint-plugin-react-refresh'
import globals from 'globals'
import tseslint from 'typescript-eslint'

const internalApiModules = '(?:transport|url|boundedResponseReader|responseBudgets)'
const internalApi = {
  regex: `(?:^|/)api/${internalApiModules}(?:\\.[cm]?[jt]sx?)?$`,
  message: 'Use the named operations in api/client instead.',
}
function restrictedDynamic(path, message) {
  const pattern = `/(?:^|\\u002F)${path}(?:\\.[cm]?[jt]sx?)?$/`
  return {
    selector: `ImportExpression[source.value=${pattern}], ImportExpression > TemplateLiteral[expressions.length=0] > TemplateElement[value.cooked=${pattern}]`,
    message,
  }
}
const internalApiDynamic = restrictedDynamic(`api\\u002F${internalApiModules}`, internalApi.message)
const privateCapabilityDynamic = restrictedDynamic(
  '(?:session\\u002F(?:sessionContext|sessionStore)|operations\\u002Fmanager|api\\u002FdispatchAttempt)',
  'Use static imports of the feature hooks for session and operation capabilities.',
)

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
      'no-restricted-syntax': ['error', internalApiDynamic],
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
      'no-restricted-syntax': ['error', internalApiDynamic, privateCapabilityDynamic],
    },
  },
  {
    files: ['*.config.js', '*.config.ts', 'tests/browser/**/*.ts'],
    extends: [js.configs.recommended],
    languageOptions: { globals: globals.nodeBuiltin },
  },
])
