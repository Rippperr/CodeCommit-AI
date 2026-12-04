import { z } from 'zod'

export const uuid = z.string().length(36).regex(/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i)
export const integer = z.int()
export const count = integer.min(0)
const positive = integer.min(1)
const timestamp = z.iso.datetime({ offset: true })
const optionalText = z.string().nullish()
const optionalLine = positive.nullish()

export const health = z.object({ status: z.string() })
export const user = z.object({
  id: uuid, displayName: z.string(), email: z.string(), role: z.literal('USER'), createdAt: timestamp,
})
export const bearerToken = z.string().regex(/^[A-Za-z0-9._~+/-]+=*$/)
  .refine(value => value.trim() === value)
export const loginToken = z.object({
  accessToken: bearerToken, tokenType: z.literal('Bearer'), expiresIn: positive,
})
export const repository = z.object({
  id: uuid, githubId: integer, owner: z.string(), name: z.string(), fullName: z.string(),
  defaultBranch: optionalText, description: optionalText, htmlUrl: optionalText,
  privateRepository: z.boolean(), createdAt: timestamp, updatedAt: timestamp,
})
export const upstreamRepository = z.object({
  id: integer, name: z.string(), full_name: z.string(), description: optionalText,
  html_url: optionalText, default_branch: optionalText, private: z.boolean(), owner: z.object({ login: z.string() }),
})
export const entry = z.object({
  name: z.string(), path: z.string(), sha: z.string(), type: z.enum(['dir', 'file']),
  size: count.nullish(), download_url: z.null(), html_url: z.null(),
})
export const tree = z.object({
  sha: z.string(), truncated: z.literal(false),
  tree: z.array(z.object({
    path: z.string(), mode: z.enum(['040000', '100644', '100755']), type: z.enum(['tree', 'blob']),
    size: count.nullish(), sha: z.string(), url: z.null(),
  })),
})
export const discovered = z.object({
  id: uuid.nullish(), repositoryId: uuid, path: z.string(), fileName: z.string(), extension: optionalText,
  language: optionalText, githubSha: optionalText, pendingGithubSha: optionalText, fileSizeBytes: count.nullish(),
})
export const job = z.object({
  id: uuid, repositoryId: uuid, status: z.enum(['PENDING', 'RUNNING', 'COMPLETED', 'FAILED']),
  totalFiles: count, processedFiles: count, totalChunks: count, processedChunks: count,
  errorMessage: z.literal('Indexing failed').nullish(), startedAt: timestamp.nullish(),
  completedAt: timestamp.nullish(), createdAt: timestamp,
})
export const preview = z.object({
  fileId: uuid, path: z.string(), sha: optionalText, candidateChunks: count,
  outcome: z.enum(['UNVERIFIED_SOURCE', 'EMPTY', 'FIXED', 'JAVA_FALLBACK', 'JAVA_SYNTAX']),
})

const hit = {
  filePath: z.string(), fileName: z.string(), chunkIndex: count, startLine: optionalLine,
  endLine: optionalLine, content: z.string(),
}
export const ranked = z.object({
  ...hit, score: z.number(), keywordScore: z.number().nullish(), semanticScore: z.number().nullish(),
})
export const vector = z.object({ ...hit, cosineDistance: z.number() })
export const chat = z.object({
  answer: z.string(),
  sources: z.array(z.object({ filePath: z.string(), startLine: optionalLine, endLine: optionalLine, sourceId: z.string() })),
})

export const selector = z.string().length(64).regex(/^[0-9a-f]+$/)
export const view = z.enum(['SYMBOL', 'FILE'])
export const direction = z.enum(['FORWARD', 'REVERSE'])
export const relation = z.enum(['IMPORTS', 'EXTENDS', 'IMPLEMENTS', 'CALLS', 'USES', 'DEPENDS_ON'])
const confidence = z.enum(['CONFIRMED', 'HEURISTIC'])
const span = z.object({ line: positive, column: positive, endLine: positive, endColumn: positive })
const node = z.object({
  id: selector, kind: z.enum(['FILE', 'CLASS', 'INTERFACE', 'RECORD', 'ENUM', 'ANNOTATION', 'METHOD', 'CONSTRUCTOR']),
  qualified: z.string(), path: z.string(), range: span,
})
const step = z.object({
  from: selector, to: selector, kind: relation, contribution: relation, confidence,
  reason: z.enum(['EXACT_TYPE', 'EXPLICIT_STATIC_IMPORT', 'EXACT_ZERO_ARGUMENT_CALL', 'UNCHECKED_ARGUMENT_TYPES']),
  path: z.string(), range: span,
})
const coverage = z.object({
  scope: z.literal('STORED_JAVA'), status: z.enum(['COMPLETE', 'EMPTY', 'INCOMPLETE']),
  bindingsAvailable: z.boolean(), declarations: count, resolved: count, unresolved: count,
  limitations: z.array(z.enum(['UNSUPPORTED_JAVA', 'STORED_INPUT_INCOMPLETE'])),
})
const dependent = z.object({ node, distance: positive, confidence, path: z.array(step) })
export const exploration = z.object({
  snapshot: selector, view, nodes: z.array(node), edges: z.array(step), coverage, limited: z.boolean(),
})
export const impact = z.object({
  snapshot: selector, seed: node, direct: z.array(dependent), indirect: z.array(dependent),
  relatedFiles: z.array(z.string()), coverage,
  status: z.enum(['EXHAUSTED', 'DEPTH_LIMIT', 'WORK_LIMIT', 'RESPONSE_LIMIT', 'INCOMPLETE']),
})
