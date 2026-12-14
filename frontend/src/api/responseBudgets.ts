type SuccessPolicy =
  | Readonly<{ kind: 'approved-offline'; bytes: number }>
  | Readonly<{ kind: 'provisional-offline'; bytes: number }>
  | Readonly<{ kind: 'unresolved' }>

type DiagnosticPolicy =
  | Readonly<{ kind: 'status-only' }>
  | Readonly<{ kind: 'validation-400'; bytes: 1280; fields: readonly string[] }>

type ResponsePolicy = Readonly<{
  success: SuccessPolicy
  diagnostic: DiagnosticPolicy
}>

const unresolved = Object.freeze({ kind: 'unresolved' } as const)
const statusOnly = Object.freeze({ kind: 'status-only' } as const)

function approved(bytes: number) {
  return Object.freeze({ kind: 'approved-offline', bytes } as const)
}

function provisional(bytes: number) {
  return Object.freeze({ kind: 'provisional-offline', bytes } as const)
}

function validation400(...fields: string[]) {
  return Object.freeze({ kind: 'validation-400', bytes: 1280, fields: Object.freeze(fields) } as const)
}

function policy(success: SuccessPolicy, diagnostic: DiagnosticPolicy = statusOnly): ResponsePolicy {
  return Object.freeze({ success, diagnostic })
}

// Offline policy inventory. The client and transport do not consume it at this stage.
export const responseBudgets = Object.freeze({
  health: policy(unresolved),
  register: policy(approved(1280), validation400('displayName', 'email', 'password')),
  login: policy(unresolved, validation400('email', 'password')),
  currentUser: policy(approved(4608)),
  createRepository: policy(unresolved, validation400('githubId', 'owner', 'name', 'fullName', 'defaultBranch')),
  listRepositories: policy(unresolved),
  getRepository: policy(unresolved),
  importRepository: policy(unresolved, validation400('owner', 'repositoryName')),
  getGitHubRepository: policy(unresolved),
  listRootContents: policy(unresolved),
  listPathContents: policy(unresolved),
  getGitHubTree: policy(unresolved),
  discoverFiles: policy(unresolved),
  startIndexing: policy(approved(1280)),
  executeIndexing: policy(approved(1280)),
  getIndexingJob: policy(approved(1280)),
  listIndexingJobs: policy(unresolved),
  rebuildFileChunks: policy(approved(128)),
  rebuildRepositoryChunks: policy(approved(128)),
  upgradeJava: policy(unresolved),
  generateChunkEmbedding: policy(approved(1792)),
  generateRepositoryEmbeddings: policy(approved(128)),
  search: policy(provisional(2097152)),
  chat: policy(provisional(524288), validation400('question')),
  dependencies: policy(provisional(786432)),
  impactAnalysis: policy(provisional(1048576)),
} satisfies Record<string, ResponsePolicy>)
