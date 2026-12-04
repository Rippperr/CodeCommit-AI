import { z } from 'zod'
import { direction, integer, relation, selector, uuid, view } from './wire'

// Java Character.isWhitespace excludes the nonbreaking spaces and includes the file separators.
/* eslint-disable no-control-regex -- Match the exact Java whitespace and String.trim character ranges. */
const javaWhitespace = /^[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]*$/u
const javaStrip = /^[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+|[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+$/gu
const javaTrim = /^[\u0000-\u0020]+|[\u0000-\u0020]+$/gu
/* eslint-enable no-control-regex */
const nonblank = z.string().refine(value => !javaWhitespace.test(value))
const maxUnits = (limit: number) => z.string().refine(value => value.length <= limit)
const nonblankMax = (limit: number) => nonblank.refine(value => value.length <= limit)

const atom = "[a-z0-9!#$%&'*+/=?^`{|}~-]+"
const domainLabel = '[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?'
const emailFormat = new RegExp('^(?=[^@]{1,64}@)' + atom + '(?:\\.' + atom + ')*@' +
  domainLabel + '(?:\\.' + domainLabel + '){1,126}$')
const email = z.string().refine(value => {
  const candidate = value.replace(/^\p{White_Space}+|\p{White_Space}+$/gu, '')
  return candidate.length <= 254 && !/\P{ASCII}/u.test(candidate) && emailFormat.test(candidate.toLowerCase())
})
const credential = z.string().refine(value => value.length > 0 && value.length <= 72 &&
  !value.includes('\0') && !/\p{Surrogate}/u.test(value) && new TextEncoder().encode(value).length <= 72)
export const register = z.strictObject({
  displayName: nonblank.refine(value => value.replace(javaStrip, '').length <= 100),
  email,
  password: credential.refine(value => [...value].length >= 15 &&
    [...value].some(point => !javaWhitespace.test(point) && !/\p{Separator}/u.test(point))),
})
export const login = z.strictObject({ email, password: credential })
export const create = z.strictObject({
  githubId: integer, owner: nonblankMax(255), name: nonblankMax(255), fullName: nonblankMax(511),
  defaultBranch: maxUnits(255).nullish(), description: z.string().nullish(), htmlUrl: z.string().nullish(),
  privateRepository: z.literal(false).optional(),
})
export const importRepository = z.strictObject({ owner: nonblank, repositoryName: nonblank })
export const repositoryId = z.strictObject({ repositoryId: uuid })
export const jobId = z.strictObject({ jobId: uuid })
const github = { owner: nonblank, repositoryName: nonblank }
export const githubRepo = z.strictObject(github)
const repositoryPath = maxUnits(1_048_576).refine(path =>
  !/^[a-z][a-z0-9+.-]*:/i.test(path) && !/[\\\p{Cc}\p{Surrogate}]|%[a-f0-9]{2}/iu.test(path) &&
  path.split('/').every(segment =>
    segment !== '.' && segment !== '..' && !javaWhitespace.test(segment.at(-1) ?? '')))
export const contents = z.strictObject({ ...github, path: repositoryPath })
export const tree = z.strictObject({ ...github, branch: z.union([z.literal(''), repositoryPath]).optional() })
export const javaUpgrade = z.strictObject({ repositoryId: uuid, dryRun: z.boolean().optional() })
export const search = z.strictObject({
  repositoryId: uuid,
  query: nonblank.refine(value => {
    const trimmed = value.replace(javaTrim, '')
    return trimmed.length > 0 && trimmed.length <= 500 && !value.includes('\0') && !/\p{Surrogate}/u.test(value)
  }),
  type: z.string().regex(/^(?:keyword|semantic|hybrid)$/i).refine(value => value === value.trim()).optional(),
  limit: integer.min(1).max(50).optional(),
})
export const chat = z.strictObject({
  repositoryId: uuid, question: nonblankMax(4000),
})
export const dependencies = z.strictObject({
  repositoryId: uuid, view: view.optional(), direction: direction.optional(), node: selector.optional(),
  snapshot: selector.optional(), kind: relation.optional(), includeHeuristic: z.boolean().optional(),
  limit: integer.min(1).max(256).optional(),
}).refine(value => (value.node === undefined) === (value.snapshot === undefined))
export const impact = z.strictObject({
  repositoryId: uuid, snapshot: selector, node: selector,
  maxDepth: integer.min(1).max(12).nullish(), includeHeuristic: z.boolean().nullish(),
})
