import type { OperationInput, PrivateOperation } from '../session/sessionStore'

export type Reconciliation = 'owned-repositories' | 'repository-jobs' | 'job-detail' | 'verified-state'
type Effect = 'persisted-read' | 'provider-read' | 'analysis' | 'write'
type Scope = 'account' | 'repositoryId' | 'jobId' | 'repositoryFileId' | 'chunkId' | 'githubId' | 'github'
interface Policy {
  effect: Effect
  scope: Scope
  reconcile?: Reconciliation
  definitive?: readonly number[]
}

export const policies = {
  currentUser: { effect: 'persisted-read', scope: 'account' },
  createRepository: { effect: 'write', scope: 'githubId', reconcile: 'owned-repositories', definitive: [400, 409] },
  listRepositories: { effect: 'persisted-read', scope: 'account' },
  getRepository: { effect: 'persisted-read', scope: 'repositoryId' },
  importRepository: { effect: 'write', scope: 'github', reconcile: 'owned-repositories', definitive: [409] },
  getGitHubRepository: { effect: 'provider-read', scope: 'github' },
  listRootContents: { effect: 'provider-read', scope: 'github' },
  listPathContents: { effect: 'provider-read', scope: 'github' },
  getGitHubTree: { effect: 'provider-read', scope: 'github' },
  discoverFiles: { effect: 'provider-read', scope: 'repositoryId' },
  startIndexing: { effect: 'write', scope: 'repositoryId', reconcile: 'repository-jobs' },
  executeIndexing: { effect: 'write', scope: 'jobId', reconcile: 'job-detail', definitive: [409] },
  getIndexingJob: { effect: 'persisted-read', scope: 'jobId' },
  listIndexingJobs: { effect: 'persisted-read', scope: 'repositoryId' },
  rebuildFileChunks: { effect: 'write', scope: 'repositoryFileId', reconcile: 'verified-state' },
  rebuildRepositoryChunks: { effect: 'write', scope: 'repositoryId', reconcile: 'verified-state' },
  upgradeJava: { effect: 'provider-read', scope: 'repositoryId' },
  generateChunkEmbedding: { effect: 'write', scope: 'chunkId', reconcile: 'verified-state' },
  generateRepositoryEmbeddings: { effect: 'write', scope: 'repositoryId', reconcile: 'verified-state' },
  search: { effect: 'provider-read', scope: 'repositoryId' },
  chat: { effect: 'provider-read', scope: 'repositoryId' },
  dependencies: { effect: 'analysis', scope: 'repositoryId' },
  impactAnalysis: { effect: 'analysis', scope: 'repositoryId' },
} as const satisfies Record<PrivateOperation, Policy>

export type PersistedRead = {
  [K in PrivateOperation]: typeof policies[K]['effect'] extends 'persisted-read' ? K : never
}[PrivateOperation]

const uuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i
const githubName = /^[a-z0-9_.-]{1,255}$/i

export function identifyOperation<K extends PrivateOperation>(name: K, input: OperationInput<K>) {
  if (!Object.hasOwn(policies, name)) return undefined
  const fields = (input ?? {}) as Record<string, unknown>
  const base = policies[name]
  const apply = name === 'upgradeJava' && fields.dryRun === false
  const policy: Policy = apply ? { ...base, effect: 'write', reconcile: 'verified-state' } : base
  const parts: (string | number | boolean)[] = [name]
  if (name === 'upgradeJava') parts.push(apply)

  if (policy.scope === 'github') {
    const { owner, repositoryName } = fields
    if (typeof owner !== 'string' || typeof repositoryName !== 'string' ||
        !githubName.test(owner) || !githubName.test(repositoryName) ||
        owner.trim() !== owner || repositoryName.trim() !== repositoryName) return undefined
    parts.push(owner.toLowerCase(), repositoryName.toLowerCase())
  } else if (policy.scope === 'githubId') {
    const value = fields.githubId
    if (typeof value !== 'number' || !Number.isSafeInteger(value)) return undefined
    parts.push(value)
  } else if (policy.scope !== 'account') {
    const value = fields[policy.scope]
    if (typeof value !== 'string' || value.length !== 36 || !uuid.test(value)) return undefined
    parts.push(value.toLowerCase())
  }

  return { key: JSON.stringify(parts), policy }
}
