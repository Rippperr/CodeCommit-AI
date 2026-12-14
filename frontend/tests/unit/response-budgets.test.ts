import { expect, expectTypeOf, it } from 'vitest'
import type { createApiClient } from '../../src/api/client'
import { responseBudgets } from '../../src/api/responseBudgets'

const approved = {
  register: 1280,
  currentUser: 4608,
  startIndexing: 1280,
  executeIndexing: 1280,
  getIndexingJob: 1280,
  rebuildFileChunks: 128,
  rebuildRepositoryChunks: 128,
  generateChunkEmbedding: 1792,
  generateRepositoryEmbeddings: 128,
}

const provisional = {
  search: 2097152,
  chat: 524288,
  dependencies: 786432,
  impactAnalysis: 1048576,
}

const unresolved = [
  'health', 'login', 'createRepository', 'listRepositories', 'getRepository',
  'importRepository', 'getGitHubRepository', 'listRootContents', 'listPathContents',
  'getGitHubTree', 'discoverFiles', 'listIndexingJobs', 'upgradeJava',
] as const

const diagnosticFields = {
  register: ['displayName', 'email', 'password'],
  login: ['email', 'password'],
  createRepository: ['githubId', 'owner', 'name', 'fullName', 'defaultBranch'],
  importRepository: ['owner', 'repositoryName'],
  chat: ['question'],
}

it('covers exactly the named client operations', () => {
  expectTypeOf<keyof typeof responseBudgets>().toEqualTypeOf<keyof ReturnType<typeof createApiClient>>()
  expect(Object.keys(responseBudgets).sort()).toEqual([
    ...Object.keys(approved), ...Object.keys(provisional), ...unresolved,
  ].sort())
  expect(Object.keys(responseBudgets)).toHaveLength(26)
})

it.each([
  { kind: 'approved-offline', values: approved, count: 9 },
  { kind: 'provisional-offline', values: provisional, count: 4 },
] as const)('records $count exact $kind budgets', ({ kind, values, count }) => {
  const entries = Object.entries(responseBudgets).filter(([, { success }]) => success.kind === kind)
  expect(entries).toHaveLength(count)
  expect(Object.fromEntries(entries.map(([operation, { success }]) => [operation, success])))
    .toStrictEqual(Object.fromEntries(Object.entries(values).map(([operation, bytes]) => [
      operation, { kind, bytes },
    ])))
  for (const [, { success }] of entries) {
    expect('bytes' in success && Number.isSafeInteger(success.bytes) && success.bytes > 0).toBe(true)
  }
})

it('assigns no success budget to the 13 unresolved operations', () => {
  const entries = Object.entries(responseBudgets).filter(([, { success }]) => success.kind === 'unresolved')
  expect(entries).toHaveLength(13)
  expect(entries.map(([operation]) => operation).sort()).toEqual([...unresolved].sort())
  for (const [, { success }] of entries) {
    expect(success).toStrictEqual({ kind: 'unresolved' })
    expect('bytes' in success).toBe(false)
  }
})

it('records five independent validation allowances and 21 status-only policies', () => {
  const entries = Object.entries(responseBudgets)
  const eligible = entries.filter(([, { diagnostic }]) => diagnostic.kind === 'validation-400')
  expect(eligible).toHaveLength(5)
  expect(Object.fromEntries(eligible.map(([operation, { diagnostic }]) => [operation, diagnostic])))
    .toStrictEqual(Object.fromEntries(Object.entries(diagnosticFields).map(([operation, fields]) => [
      operation, { kind: 'validation-400', bytes: 1280, fields },
    ])))
  const statusOnly = entries.filter(([, { diagnostic }]) => diagnostic.kind === 'status-only')
  expect(statusOnly).toHaveLength(21)
  for (const [, { diagnostic }] of statusOnly) {
    expect(diagnostic).toStrictEqual({ kind: 'status-only' })
  }
  expect(Object.fromEntries(eligible.map(([operation, { success }]) => [operation, success.kind])))
    .toStrictEqual({
      register: 'approved-offline', login: 'unresolved', createRepository: 'unresolved',
      importRepository: 'unresolved', chat: 'provisional-offline',
    })
})

it('freezes all registry layers and prevents mutation across policies', () => {
  expect(Object.isFrozen(responseBudgets)).toBe(true)
  expect(Reflect.set(responseBudgets, 'health', responseBudgets.register)).toBe(false)
  for (const entry of Object.values(responseBudgets)) {
    expect(Object.isFrozen(entry)).toBe(true)
    expect(Object.isFrozen(entry.success)).toBe(true)
    expect(Object.isFrozen(entry.diagnostic)).toBe(true)
    expect(Reflect.set(entry, 'success', responseBudgets.register.success)).toBe(false)
    expect(Reflect.set(entry.success, 'bytes', 0)).toBe(false)
    expect(Reflect.set(entry.diagnostic, 'kind', 'unresolved')).toBe(false)
    if (entry.diagnostic.kind === 'validation-400') {
      expect(Object.isFrozen(entry.diagnostic.fields)).toBe(true)
      expect(Reflect.set(entry.diagnostic.fields, '0', 'other')).toBe(false)
    }
  }
  expect(responseBudgets.health.success).toStrictEqual({ kind: 'unresolved' })
  expect(responseBudgets.login.success).toStrictEqual({ kind: 'unresolved' })
  expect(responseBudgets.health.diagnostic).toStrictEqual({ kind: 'status-only' })
  expect(responseBudgets.currentUser.diagnostic).toStrictEqual({ kind: 'status-only' })
  expect(responseBudgets.login.diagnostic).toStrictEqual({
    kind: 'validation-400', bytes: 1280, fields: ['email', 'password'],
  })
})
