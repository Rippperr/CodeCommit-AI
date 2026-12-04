import { z } from 'zod'
import { describe, expect, it, vi } from 'vitest'
import { createApiClient } from '../../src/api/client'
import { createTransport, type FetchTransport } from '../../src/api/transport'
import { operationUrl } from '../../src/api/url'
import { chat, entry, exploration, hit, id, impact, job, repo, selector, snapshot, time, tree, upstream, user } from './api-fixtures'

const origin = 'https://api.example.test'
const auth = { accessToken: 'fixture.token' }
const repositoryId = { repositoryId: id }
const github = { owner: 'example', repositoryName: 'demo' }
const password = 'fictional passphrase'
const email = 'demo@example.test'

function setup() {
  const fetcher = vi.fn<FetchTransport>()
  return { fetcher, api: createApiClient({ origin }, fetcher) }
}

describe('operation contracts', () => {
  it('binds each of the 26 reachable operations to its method, path, status and response', async () => {
    const { fetcher, api } = setup()
    const githubPath = '/api/v1/github/repositories/example/demo'
    const repositoryPath = '/api/v1/repositories/' + id
    const indexRepository = '/api/v1/indexing/repositories/' + id
    const indexJob = '/api/v1/indexing/jobs/' + id
    const pendingFile = { repositoryId: id, path: 'Example.java', fileName: 'Example.java', pendingGithubSha: 'demo' }
    const token = { accessToken: 'synthetic.token', tokenType: 'Bearer', expiresIn: 900 }
    const preview = [{ fileId: id, path: 'Example.java', sha: null, outcome: 'FIXED', candidateChunks: 2 }]
    const ranked = [{ ...hit, score: 0.5, keywordScore: 0.5, semanticScore: null }]
    const createBody = { githubId: 42, owner: 'example', name: 'demo', fullName: 'example/demo' }
    const impactBody = { snapshot, node: selector, maxDepth: null }
    const publicPaths = new Set(['/actuator/health', '/api/v1/auth/register', '/api/v1/auth/login'])
    const cases = [
      ['GET', '/actuator/health', 200, { status: 'UP' }, () => api.health(undefined)],
      ['POST', '/api/v1/auth/register', 201, user, () => api.register({ displayName: 'Example', email, password }),
        { displayName: 'Example', email, password }],
      ['POST', '/api/v1/auth/login', 200, token, () => api.login({ email, password }), { email, password }],
      ['GET', '/api/v1/auth/me', 200, user, () => api.currentUser(undefined, auth)],
      ['POST', '/api/v1/repositories', 201, repo, () => api.createRepository(createBody, auth),
        { ...createBody, privateRepository: false }],
      ['GET', '/api/v1/repositories', 200, [repo], () => api.listRepositories(undefined, auth)],
      ['GET', repositoryPath, 200, repo, () => api.getRepository(repositoryId, auth)],
      ['POST', '/api/v1/github/repositories/import', 201, repo, () => api.importRepository(github, auth), github],
      ['GET', githubPath, 200, upstream, () => api.getGitHubRepository(github, auth)],
      ['GET', githubPath + '/contents', 200, [entry], () => api.listRootContents(github, auth)],
      ['GET', githubPath + '/contents/src/Example.java', 200, [entry],
        () => api.listPathContents({ ...github, path: 'src/Example.java' }, auth)],
      ['GET', githubPath + '/tree?branch=release%2Fv1', 200, tree,
        () => api.getGitHubTree({ ...github, branch: 'release/v1' }, auth)],
      ['POST', repositoryPath + '/files/discover', 200, [pendingFile], () => api.discoverFiles(repositoryId, auth)],
      ['POST', indexRepository, 202, job, () => api.startIndexing(repositoryId, auth)],
      ['POST', indexJob + '/execute', 200, { ...job, status: 'COMPLETED' }, () => api.executeIndexing({ jobId: id }, auth)],
      ['GET', indexJob, 200, job, () => api.getIndexingJob({ jobId: id }, auth)],
      ['GET', indexRepository + '/jobs', 200, [job], () => api.listIndexingJobs(repositoryId, auth)],
      ['POST', '/api/v1/files/' + id + '/chunks', 200, { repositoryFileId: id, chunksCreated: 2 },
        () => api.rebuildFileChunks({ repositoryFileId: id }, auth)],
      ['POST', repositoryPath + '/chunks', 200, { repositoryId: id, chunksCreated: 2 },
        () => api.rebuildRepositoryChunks(repositoryId, auth)],
      ['POST', repositoryPath + '/java-upgrade?dryRun=false', 200, preview,
        () => api.upgradeJava({ ...repositoryId, dryRun: false }, auth)],
      ['POST', '/api/v1/chunks/' + id + '/embedding', 200,
        { embeddingId: id, codeChunkId: id, model: 'test', dimensions: 3 },
        () => api.generateChunkEmbedding({ chunkId: id }, auth)],
      ['POST', repositoryPath + '/embeddings', 200, { repositoryId: id, embeddingsGenerated: 2 },
        () => api.generateRepositoryEmbeddings(repositoryId, auth)],
      ['POST', repositoryPath + '/search?query=a%2Bb+%26+c', 200, ranked,
        () => api.search({ ...repositoryId, query: 'a+b & c' }, auth)],
      ['POST', repositoryPath + '/chat', 200, chat, () => api.chat({ ...repositoryId, question: 'What is Example?' }, auth),
        { question: 'What is Example?' }],
      ['GET', repositoryPath + '/dependencies?node=' + selector + '&snapshot=' + snapshot, 200, exploration,
        () => api.dependencies({ ...repositoryId, node: selector, snapshot }, auth)],
      ['POST', repositoryPath + '/impact-analysis', 200, impact,
        () => api.impactAnalysis({ ...repositoryId, ...impactBody }, auth), impactBody],
    ] as const

    expect(Object.keys(api)).toHaveLength(cases.length)
    for (const [method, path, status, payload, invoke, body] of cases) {
      fetcher.mockClear().mockResolvedValueOnce(Response.json(payload, { status }))
      await expect(invoke(), path).resolves.toEqual(payload)
      expect(fetcher, path).toHaveBeenCalledExactlyOnceWith(new URL(path, origin), expect.objectContaining({ method }))
      const init = fetcher.mock.calls[0]?.[1]
      const headers = new Headers(init?.headers)
      expect(headers.get('Accept'), path).toBe('application/json')
      expect(headers.get('Authorization'), path).toBe(publicPaths.has(path) ? null : 'Bearer ' + auth.accessToken)
      expect(headers.get('Content-Type'), path).toBe(body === undefined ? null : 'application/json')
      if (body === undefined) {
        expect(init, path).not.toHaveProperty('body')
      } else {
        expect(typeof init?.body, path).toBe('string')
        expect(JSON.parse(String(init?.body)), path).toEqual(body)
      }

      const wrongStatus = status === 200 ? 201 : 200
      fetcher.mockClear().mockResolvedValueOnce(Response.json(payload, { status: wrongStatus }))
      await expect(invoke(), path).rejects.toMatchObject({ kind: 'status', status: wrongStatus })
      expect(fetcher, path).toHaveBeenCalledOnce()
    }
  })

  it('uses the selected search schema and strips additive fields', async () => {
    const { fetcher, api } = setup()
    const semantic = { ...hit, cosineDistance: 0.23 }
    fetcher.mockResolvedValueOnce(Response.json([{ ...semantic, futureField: 'ignored' }]))
    await expect(api.search({ ...repositoryId, query: 'x', type: 'SeMaNtIc' }, auth)).resolves.toEqual([semantic])
    expect(fetcher.mock.calls[0]?.[0].searchParams.get('type')).toBe('SeMaNtIc')
    fetcher.mockResolvedValueOnce(Response.json([semantic]))
    await expect(api.search({ ...repositoryId, query: 'x', type: 'hybrid' }, auth)).rejects.toMatchObject({ kind: 'contract' })
    fetcher.mockResolvedValueOnce(Response.json([{ ...hit, score: 0.5 }]))
    await expect(api.search({ ...repositoryId, query: 'x', type: 'semantic' }, auth)).rejects.toMatchObject({ kind: 'contract' })
  })

  it('rejects missing required fields, coercible values, invalid enums and malformed nested evidence', async () => {
    const { fetcher, api } = setup()
    for (const malformed of [
      { ...exploration, snapshot: undefined }, { ...exploration, limited: 'false' },
      { ...exploration, view: 'REVERSE' },
      { ...exploration, nodes: [{ ...exploration.nodes[0], range: { line: 1, column: '1' } }] },
    ]) {
      fetcher.mockResolvedValueOnce(Response.json(malformed))
      await expect(api.dependencies(repositoryId, auth)).rejects.toMatchObject({ kind: 'contract', status: 200 })
    }
    fetcher.mockResolvedValueOnce(Response.json({ ...repo, createdAt: '2026-02-30T00:00:00Z' }))
    await expect(api.getRepository(repositoryId, auth)).rejects.toMatchObject({ kind: 'contract', status: 200 })
  })
})

describe('request and transport boundaries', () => {
  it('accepts only explicit well-formed origins and restricts HTTP to development loopback', () => {
    const fetcher = vi.fn<FetchTransport>()
    for (const valid of ['http://localhost:8080', 'http://127.0.0.1:8080', 'http://[::1]:8080', origin + '/']) {
      expect(() => createApiClient({ origin: valid, development: true }, fetcher)).not.toThrow()
    }
    for (const bad of [undefined, 'ftp://api.example.test', 'https://user:pw@api.example.test',
      origin + '/api', origin + '/./', origin + '?', origin + '#', origin + '\\other', 'http://127.1:8080',
      '//api.example.test', 'http://api.example.test', ' ' + origin, 'http://2130706433',
      'http://localhost.:8080', origin + ':', origin + '\n', origin + '/%2e']) {
      expect(() => createApiClient({ origin: bad, development: true }, fetcher)).toThrowError(expect.objectContaining({ kind: 'configuration' }))
    }
    expect(() => createApiClient({ origin: 'http://localhost:8080' }, fetcher)).toThrow()
    expect(fetcher).not.toHaveBeenCalled()
  })

  it('refuses absolute, normalized and prefix-lookalike internal request paths', () => {
    for (const path of [origin + '/api/v1/repositories', '//other.example.test/api/v1/repositories',
      '/api/v10/repositories', '/actuator/health/extra', '/api/v1/../v1/repositories',
      '/api/v1/%2e/repositories', '/api/v1//repositories', '/api/v1/repositories?x', '/api/v1/repositories#x']) {
      expect(() => operationUrl(origin, path)).toThrowError(expect.objectContaining({ kind: 'request' }))
    }
  })

  it('encodes raw path segments once and rejects traversal, absolute and pre-encoded inputs', async () => {
    const { fetcher, api } = setup()
    fetcher.mockResolvedValueOnce(Response.json([]))
    await api.listPathContents({ ...github, path: 'src/café #?.java' }, auth)
    expect(fetcher.mock.calls[0]?.[0].href)
      .toBe(origin + '/api/v1/github/repositories/example/demo/contents/src/caf%C3%A9%20%23%3F.java')
    fetcher.mockClear()
    for (const path of ['../x', 'a/./x', 'a//x', '/x', '//evil.test/x', 'https://evil.test/x',
      'a\\x', '%2e%2e/x', '%252e/x', 'a/100%.java', 'a/file;data', 'a/ ', 'a/filename ', 'a/\u0000x', 'a/\ud800']) {
      await expect(api.listPathContents({ ...github, path }, auth)).rejects.toMatchObject({ kind: 'request' })
    }
    await expect(api.getRepository({ repositoryId: id + '/files' }, auth)).rejects.toMatchObject({ kind: 'request' })
    await expect(api.getGitHubTree({ ...github, branch: '../main' }, auth)).rejects.toMatchObject({ kind: 'request' })
    expect(fetcher).not.toHaveBeenCalled()
  })

  it('preserves original request text, sends only operation headers and never inherits a bearer', async () => {
    const { fetcher, api } = setup()
    const input = Object.freeze({ email: ' DEMO@example.test ', password: ' x ' })
    fetcher.mockResolvedValueOnce(Response.json({ accessToken: 'fake.token', tokenType: 'Bearer', expiresIn: 900 }))
    await api.login(input, { ...auth, signal: new AbortController().signal })
    const login = fetcher.mock.calls[0]?.[1]
    expect(login).toMatchObject({ body: JSON.stringify(input), redirect: 'error', credentials: 'omit', cache: 'no-store', mode: 'cors' })
    expect(Object.fromEntries(new Headers(login?.headers))).toEqual({ accept: 'application/json', 'content-type': 'application/json' })
    fetcher.mockResolvedValueOnce(Response.json(user))
    await api.currentUser(undefined, auth)
    const me = fetcher.mock.calls[1]?.[1]
    expect(me).not.toHaveProperty('body')
    expect(Object.fromEntries(new Headers(me?.headers))).toEqual({ accept: 'application/json', authorization: 'Bearer fixture.token' })
    await expect(api.currentUser(undefined, { accessToken: '' })).rejects.toMatchObject({ kind: 'request' })
    await expect(api.currentUser(undefined, { accessToken: 'invalid\r\nheader' })).rejects.toMatchObject({ kind: 'request' })
    expect(fetcher).toHaveBeenCalledTimes(2)
  })

  it('checks limits in Java units, rejects unknown inputs and leaves optional defaults to the server', async () => {
    const { fetcher, api } = setup()
    const registration = { displayName: 'Example', email, password }
    for (const rejected of [
      api.register({ ...registration, displayName: '😀'.repeat(51) }),
      api.register({ ...registration, password: '😀'.repeat(19) }),
      api.register({ ...registration, password: 'a'.repeat(14) }),
      api.login({ email, password: '\ud800' }), api.login({ email: 'demo@localhost', password }),
      api.login({ email } as { email: string; password: string }),
      api.createRepository({ githubId: Number.MAX_SAFE_INTEGER + 1, owner: 'example', name: 'demo',
        fullName: 'example/demo' }, auth),
      api.search({ ...repositoryId, query: '😀'.repeat(251) }, auth),
      api.search({ ...repositoryId, query: 'x', limit: 51 }, auth),
      api.chat({ ...repositoryId, question: 'x'.repeat(4001) }, auth),
      api.dependencies({ ...repositoryId, node: selector }, auth),
      api.dependencies({ ...repositoryId, snapshot, node: selector, limit: 257 }, auth),
      api.impactAnalysis({ ...repositoryId, snapshot, node: selector, maxDepth: 13 }, auth),
      api.impactAnalysis({ ...repositoryId, snapshot, node: selector, ...{ extra: true } }, auth),
    ]) {
      await expect(rejected).rejects.toMatchObject({ kind: 'request' })
    }
    expect(fetcher).not.toHaveBeenCalled()
    fetcher.mockResolvedValueOnce(Response.json([]))
    await api.search({ ...repositoryId, query: ' x ' }, auth)
    const call = fetcher.mock.calls[0]
    expect(call?.[0].search).toBe('?query=+x+')
    expect(call?.[1]).not.toHaveProperty('body')
    expect(new Headers(call?.[1].headers).has('content-type')).toBe(false)
  })

  it('validates the Java-trimmed search boundary while sending the original well-formed text', async () => {
    const { fetcher, api } = setup()
    for (const query of ['', ' \t\r\n ', '\u001b\u001f', '\0\0', '\0valid', 'broken\ud800',
      'x'.repeat(501), '😀'.repeat(250) + '!', 'x'.repeat(500) + '\u00a0']) {
      await expect(api.search({ ...repositoryId, query }, auth)).rejects.toMatchObject({ kind: 'request' })
    }
    expect(fetcher).not.toHaveBeenCalled()
    for (const query of ['x'.repeat(500), ' \t' + '😀'.repeat(250) + '\r\n',
      '\u0001' + 'x'.repeat(499) + '!\u0020']) {
      fetcher.mockResolvedValueOnce(Response.json([]))
      await expect(api.search({ ...repositoryId, query }, auth)).resolves.toEqual([])
      expect(fetcher.mock.lastCall?.[0].searchParams.get('query')).toBe(query)
    }
  })

  it('enforces one bearer representation in login responses and authenticated requests', async () => {
    const { fetcher, api } = setup()
    const token = { accessToken: 'synthetic.header.signature', tokenType: 'Bearer', expiresIn: 900 }
    fetcher.mockResolvedValueOnce(Response.json(token))
    const login = await api.login({ email, password })
    fetcher.mockResolvedValueOnce(Response.json(user))
    await api.currentUser(undefined, { accessToken: login.accessToken })
    expect(new Headers(fetcher.mock.lastCall?.[1].headers).get('Authorization')).toBe('Bearer ' + token.accessToken)

    for (const candidate of ['', 'first second', 'first\tsecond', 'first\n', 'first\0second', 'first:second']) {
      fetcher.mockClear().mockResolvedValueOnce(Response.json({ ...token, accessToken: candidate }))
      await expect(api.login({ email, password })).rejects.toMatchObject({
        kind: 'contract', status: 200, message: 'The response did not match the API contract.',
      })
      await expect(api.currentUser(undefined, { accessToken: candidate })).rejects.toMatchObject({
        kind: 'request', message: 'The request is invalid.',
      })
      expect(fetcher).toHaveBeenCalledOnce()
    }
  })

  it('accepts 204 only for a declared bodyless contract and rejects malformed success responses', async () => {
    const { fetcher, api } = setup()
    const transport = createTransport(origin, fetcher)
    fetcher.mockResolvedValueOnce(new Response(null, { status: 204 }))
    await expect(transport({ method: 'GET', path: '/actuator/health' },
      { status: 204, schema: z.undefined() }, false, {})).resolves.toBeUndefined()
    const responses = [
      [new Response(null, { status: 204 }), 'status'],
      [Response.json({ status: 'UP' }, { status: 202 }), 'status'],
      [new Response('<h1>Example</h1>', { headers: { 'Content-Type': 'text/html' } }), 'encoding'],
      [new Response('broken', { headers: { 'Content-Type': 'application/json' } }), 'encoding'],
      [new Response('', { headers: { 'Content-Type': 'application/json' } }), 'encoding'],
      [new Response(new Uint8Array([255]), { headers: { 'Content-Type': 'application/json' } }), 'encoding'],
      [new Response(new ReadableStream({ start(controller) { controller.error(new Error('private read detail')) } }),
        { headers: { 'Content-Type': 'application/json' } }), 'network'],
    ] as const
    for (const [response, kind] of responses) {
      fetcher.mockResolvedValueOnce(response)
      await expect(api.health(undefined)).rejects.toMatchObject({ kind, status: response.status })
    }
  })

  it('normalizes failures without reflecting arbitrary fields, messages or credential data', async () => {
    const { fetcher, api } = setup()
    const data = {
      timestamp: time, status: 400, error: 'private text', message: password,
      validationErrors: { email: 'raw input', password: 'raw password', ['__proto__']: 'unsafe', unrelated: 'ignored' },
    }
    fetcher.mockResolvedValueOnce(Response.json(data, { status: 400 }))
    const error: unknown = await api.login({ email, password }).catch((reason: unknown) => reason)
    expect(error).toMatchObject({ message: 'The request is invalid.', kind: 'request', status: 400, fields: ['email', 'password'] })
    expect(JSON.stringify(error)).not.toContain('raw password')
    expect(JSON.stringify(error)).not.toContain(password)
    for (const invalid of [{ ...data, status: 401 }, { ...data, timestamp: 'yesterday' },
      { ...data, validationErrors: { email: 123 } },
      { ...data, validationErrors: { unrelated: 'ignore' } }]) {
      fetcher.mockResolvedValueOnce(Response.json(invalid, { status: 400 }))
      await expect(api.login({ email, password })).rejects.toMatchObject({ kind: 'request', status: 400, fields: [] })
    }
    for (const [status, kind] of [[302, 'status'], [401, 'authentication'], [403, 'authorization'], [404, 'not-found'],
      [409, 'conflict'], [413, 'status'], [422, 'status'], [429, 'rate-limit'], [503, 'server']] as const) {
      fetcher.mockResolvedValueOnce(new Response('untrusted server text', { status }))
      await expect(api.getRepository(repositoryId, auth)).rejects.toMatchObject({ kind, status })
    }
    fetcher.mockRejectedValueOnce(new Error('transport exposed fixture.token'))
    await expect(api.startIndexing(repositoryId, auth)).rejects.toMatchObject({
      kind: 'network', message: 'The API request could not be completed.',
    })
    expect(fetcher.mock.calls.filter(([url]) => url.pathname.includes('/indexing'))).toHaveLength(1)
  })

  it('preserves caller cancellation before dispatch, in Fetch and while reading a body', async () => {
    const { fetcher, api } = setup()
    const controller = new AbortController()
    controller.abort('private reason')
    await expect(api.startIndexing(repositoryId, { ...auth, signal: controller.signal })).rejects.toMatchObject({ kind: 'cancelled' })
    expect(fetcher).not.toHaveBeenCalled()
    const duringFetch = new AbortController()
    fetcher.mockImplementationOnce(async () => {
      duringFetch.abort('private reason')
      throw new Error('fetch rejected')
    })
    await expect(api.startIndexing(repositoryId, { ...auth, signal: duringFetch.signal })).rejects.toMatchObject({ kind: 'cancelled' })
    expect(fetcher.mock.calls[0]?.[1].signal).toBe(duringFetch.signal)
    const duringRead = new AbortController()
    const response = Response.json(job, { status: 202 })
    const read = response.arrayBuffer.bind(response)
    vi.spyOn(response, 'arrayBuffer').mockImplementationOnce(async () => {
      duringRead.abort('private reason')
      return read()
    })
    fetcher.mockResolvedValueOnce(response)
    await expect(api.startIndexing(repositoryId, { ...auth, signal: duringRead.signal }))
      .rejects.toMatchObject({ kind: 'cancelled', status: 202 })
    expect(fetcher).toHaveBeenCalledTimes(2)
  })

  it('preserves cancellation while reading a 400 validation body', async () => {
    const { fetcher, api } = setup()
    const controller = new AbortController()
    const response = new Response(new ReadableStream({
      pull(stream) {
        controller.abort('private reason')
        stream.error(new Error('private response detail'))
      },
    }, { highWaterMark: 0 }), { status: 400, headers: { 'Content-Type': 'application/json' } })
    fetcher.mockResolvedValueOnce(response)
    await expect(api.login({ email, password }, { signal: controller.signal })).rejects.toMatchObject({
      kind: 'cancelled', status: 400, message: 'The request was cancelled.',
    })
    expect(response.bodyUsed).toBe(true)
    expect(fetcher).toHaveBeenCalledOnce()
  })
})
