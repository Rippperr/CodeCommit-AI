import { z } from 'zod'
import { ApiError } from './errors'
import * as input from './requests'
import { createTransport, type BearerOptions, type FetchTransport, type OperationRequest, type Options } from './transport'
import { encodeRepositoryPath, encodeSegment, validateOrigin, type ApiConfig } from './url'
import * as wire from './wire'

function githubPath({ owner, repositoryName }: { owner: string; repositoryName: string }) {
  return '/api/v1/github/repositories/' + encodeSegment(owner) + '/' + encodeSegment(repositoryName)
}

function repoPath(id: string) {
  return '/api/v1/repositories/' + encodeSegment(id)
}

type SearchHits = z.output<typeof wire.ranked>[] | z.output<typeof wire.vector>[]
type Status = 200 | 201 | 202

export function createApiClient(
  config: ApiConfig = { origin: import.meta.env.VITE_API_ORIGIN, development: import.meta.env.DEV },
  fetcher: FetchTransport = (url, init) => fetch(url, init),
) {
  const send = createTransport(validateOrigin(config), fetcher)

  function operation<S extends z.ZodType, T, Auth extends boolean>(
    authenticated: Auth, requestSchema: S, request: (data: z.output<S>) => OperationRequest,
    response: z.ZodType<T> | ((data: z.output<S>) => z.ZodType<T>), status: Status = 200,
  ) {
    return async (data: z.input<S>, ...args: Auth extends true ? [options: BearerOptions] : [options?: Options]): Promise<T> => {
      const options = args[0] ?? {}
      if (options.signal?.aborted) throw new ApiError('cancelled')
      const result = requestSchema.safeParse(data)
      if (!result.success) throw new ApiError('request')
      const fields = result.data
      const schema = typeof response === 'function' ? response(fields) : response
      return send(request(fields), { status, schema }, authenticated, options)
    }
  }

  return {
    health: operation(false, z.undefined(), () => ({ method: 'GET', path: '/actuator/health' }), wire.health),
    register: operation(false, input.register, body => ({
      method: 'POST', path: '/api/v1/auth/register', body, validationFields: ['displayName', 'email', 'password'],
    }), wire.user, 201),
    login: operation(false, input.login, body => ({
      method: 'POST', path: '/api/v1/auth/login', body, validationFields: ['email', 'password'],
    }), wire.loginToken),
    currentUser: operation(true, z.undefined(), () => ({ method: 'GET', path: '/api/v1/auth/me' }), wire.user),
    createRepository: operation(true, input.create, body => ({
      method: 'POST', path: '/api/v1/repositories', body: { ...body, privateRepository: false },
      validationFields: ['githubId', 'owner', 'name', 'fullName', 'defaultBranch'],
    }), wire.repository, 201),
    listRepositories: operation(true, z.undefined(), () => ({
      method: 'GET', path: '/api/v1/repositories',
    }), z.array(wire.repository)),
    getRepository: operation(true, input.repositoryId, data => ({
      method: 'GET', path: repoPath(data.repositoryId),
    }), wire.repository),
    importRepository: operation(true, input.importRepository, body => ({
      method: 'POST', path: '/api/v1/github/repositories/import', body, validationFields: ['owner', 'repositoryName'],
    }), wire.repository, 201),
    getGitHubRepository: operation(true, input.githubRepo, data => ({ method: 'GET', path: githubPath(data) }), wire.upstreamRepository),
    listRootContents: operation(true, input.githubRepo, data => ({
      method: 'GET', path: githubPath(data) + '/contents',
    }), z.array(wire.entry)),
    listPathContents: operation(true, input.contents, data => ({
      method: 'GET', path: githubPath(data) + '/contents/' + encodeRepositoryPath(data.path),
    }), z.array(wire.entry)),
    getGitHubTree: operation(true, input.tree, data => ({
      method: 'GET', path: githubPath(data) + '/tree', query: { branch: data.branch },
    }), wire.tree),
    discoverFiles: operation(true, input.repositoryId, data => ({
      method: 'POST', path: repoPath(data.repositoryId) + '/files/discover',
    }), z.array(wire.discovered)),
    startIndexing: operation(true, input.repositoryId, data => ({
      method: 'POST', path: '/api/v1/indexing/repositories/' + encodeSegment(data.repositoryId),
    }), wire.job, 202),
    executeIndexing: operation(true, input.jobId, data => ({
      method: 'POST', path: '/api/v1/indexing/jobs/' + encodeSegment(data.jobId) + '/execute',
    }), wire.job),
    getIndexingJob: operation(true, input.jobId, data => ({
      method: 'GET', path: '/api/v1/indexing/jobs/' + encodeSegment(data.jobId),
    }), wire.job),
    listIndexingJobs: operation(true, input.repositoryId, data => ({
      method: 'GET', path: '/api/v1/indexing/repositories/' + encodeSegment(data.repositoryId) + '/jobs',
    }), z.array(wire.job)),
    rebuildFileChunks: operation(true, z.strictObject({ repositoryFileId: wire.uuid }), data => ({
      method: 'POST', path: '/api/v1/files/' + encodeSegment(data.repositoryFileId) + '/chunks',
    }), z.object({ repositoryFileId: wire.uuid, chunksCreated: wire.count })),
    rebuildRepositoryChunks: operation(true, input.repositoryId, data => ({
      method: 'POST', path: repoPath(data.repositoryId) + '/chunks',
    }), z.object({ repositoryId: wire.uuid, chunksCreated: wire.count })),
    upgradeJava: operation(true, input.javaUpgrade, data => ({
      method: 'POST', path: repoPath(data.repositoryId) + '/java-upgrade', query: { dryRun: data.dryRun },
    }), z.array(wire.preview)),
    generateChunkEmbedding: operation(true, z.strictObject({ chunkId: wire.uuid }), data => ({
      method: 'POST', path: '/api/v1/chunks/' + encodeSegment(data.chunkId) + '/embedding',
    }), z.object({ embeddingId: wire.uuid, codeChunkId: wire.uuid, model: z.string(), dimensions: wire.count.min(1) })),
    generateRepositoryEmbeddings: operation(true, input.repositoryId, data => ({
      method: 'POST', path: repoPath(data.repositoryId) + '/embeddings',
    }), z.object({ repositoryId: wire.uuid, embeddingsGenerated: wire.count })),
    search: operation(true, input.search, ({ repositoryId, ...query }) => ({
      method: 'POST', path: repoPath(repositoryId) + '/search', query,
    }), (data): z.ZodType<SearchHits> => data.type?.toLowerCase() === 'semantic' ? z.array(wire.vector) : z.array(wire.ranked)),
    chat: operation(true, input.chat, ({ repositoryId, question }) => ({
      method: 'POST', path: repoPath(repositoryId) + '/chat', body: { question }, validationFields: ['question'],
    }), wire.chat),
    dependencies: operation(true, input.dependencies, ({ repositoryId, ...query }) => ({
      method: 'GET', path: repoPath(repositoryId) + '/dependencies', query,
    }), wire.exploration),
    impactAnalysis: operation(true, input.impact, ({ repositoryId, ...body }) => ({
      method: 'POST', path: repoPath(repositoryId) + '/impact-analysis', body,
    }), wire.impact),
  }
}
