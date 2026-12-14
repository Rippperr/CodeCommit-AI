import { execFileSync } from 'node:child_process'
import { expect, it } from 'vitest'

it('enforces static and literal dynamic infrastructure boundaries while allowing supported hooks', () => {
  const feature = 'src/features/foundation/acceptance-probe.ts'
  const probes = [
    [feature, "import '../../api/transport'", 'no-restricted-imports'],
    [feature, "void import('../../api/transport')", 'no-restricted-syntax'],
    [feature, "void import('../../api/url.ts')", 'no-restricted-syntax'],
    [feature, 'void import(`../../api/transport`)', 'no-restricted-syntax'],
    [feature, "import '../../api/boundedResponseReader'", 'no-restricted-imports'],
    [feature, "export * from '../../api/boundedResponseReader'", 'no-restricted-imports'],
    [feature, "void import('../../api/boundedResponseReader.ts')", 'no-restricted-syntax'],
    [feature, 'void import(`../../api/boundedResponseReader`)', 'no-restricted-syntax'],
    [feature, "import { responseBudgets } from '../../api/responseBudgets'; void responseBudgets", 'no-restricted-imports'],
    [feature, "export { responseBudgets } from '../../api/responseBudgets.ts'", 'no-restricted-imports'],
    [feature, "void import('../../api/responseBudgets.ts')", 'no-restricted-syntax'],
    [feature, 'void import(`../../api/responseBudgets`)', 'no-restricted-syntax'],
    [feature, "export * from '../../session/sessionContext'", 'no-restricted-imports'],
    [feature, "import { operationsFor } from '../../operations/manager'; void operationsFor", 'no-restricted-imports'],
    [feature, "void import('../../api/dispatchAttempt')", 'no-restricted-syntax'],
    [feature, "void import('../../session/sessionStore')", 'no-restricted-syntax'],
    [feature, 'void import(`../../session/sessionContext`)', 'no-restricted-syntax'],
    ['src/session/acceptance-probe.ts', "void import('../api/url')", 'no-restricted-syntax'],
    ['src/session/acceptance-probe.ts', "import '../api/responseBudgets'", 'no-restricted-imports'],
    [feature, "import { useSession, usePrivateRequest } from '../../session/sessionContext'; void [useSession, usePrivateRequest]", null],
    [feature, "import { useOperationContext, useOperations } from '../../operations/useOperations'; void [useOperationContext, useOperations]", null],
    ['src/api/acceptance-probe.ts', "import './transport'; void import('./url')", null],
    ['src/api/acceptance-probe.ts', "import './boundedResponseReader'; void import('./boundedResponseReader')", null],
    ['src/api/acceptance-probe.ts', "import { responseBudgets } from './responseBudgets'; void responseBudgets", null],
    ['src/operations/acceptance-probe.ts', "import { usePrivateSession } from '../session/sessionContext'; void usePrivateSession", null],
    ['src/session/acceptance-probe.ts', "import { PrivateSessionContext } from './sessionContext'; void PrivateSessionContext", null],
  ] as const

  // Run ESLint in its native Node environment without changing the jsdom transport guard.
  const output = execFileSync(process.execPath, ['--input-type=module', '--eval', `
    import { readFileSync } from 'node:fs'
    import { ESLint } from 'eslint'
    const lint = new ESLint()
    const rules = []
    for (const [filePath, source] of JSON.parse(readFileSync(0, 'utf8'))) {
      const [result] = await lint.lintText(source, { filePath })
      rules.push(result.messages.map(message => message.ruleId))
    }
    process.stdout.write(JSON.stringify(rules))
  `], { input: JSON.stringify(probes), encoding: 'utf8', timeout: 12_000 })
  expect(JSON.parse(output)).toEqual(probes.map(([, , rule]) => rule ? [rule] : []))
}, 15_000)
