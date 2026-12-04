export const id = '00000000-0000-4000-8000-000000000001'
export const snapshot = 'a'.repeat(64)
export const selector = 'b'.repeat(64)
export const time = '2026-12-04T08:00:00.123456789Z'
const identity = { id, email: 'demo@example.test', displayName: 'Example', createdAt: time }
export const user = { ...identity, role: 'USER' }
export const repo = {
  id, githubId: 42, owner: 'example', name: 'demo', fullName: 'example/demo', defaultBranch: 'main',
  description: null, htmlUrl: null, privateRepository: false, createdAt: time, updatedAt: time,
}
export const upstream = {
  id: 42, name: 'demo', full_name: 'example/demo', owner: { login: 'example' }, private: false,
  default_branch: 'main', description: null,
}
export const entry = { name: 'Example.java', path: 'src/Example.java', sha: 'example-sha', type: 'file',
  size: 20, download_url: null, html_url: null }
export const tree = { sha: 'example-tree', truncated: false, tree: [
  { path: 'src/Example.java', mode: '100644', type: 'blob', size: 20, sha: 'example-sha', url: null },
] }
export const job = {
  id, repositoryId: id, status: 'PENDING', totalFiles: 0, processedFiles: 0, totalChunks: 0, processedChunks: 0,
  errorMessage: null, startedAt: null, completedAt: null, createdAt: time,
}
export const hit = { filePath: 'src/Example.java', fileName: 'Example.java', chunkIndex: 0, content: 'class Example {}',
  startLine: 1, endLine: null }
export const chat = { answer: 'Example [S1]', sources: [{ filePath: 'src/Example.java', startLine: 1, sourceId: 'S1' }] }
const node = { id: selector, kind: 'CLASS', qualified: 'Example', path: 'src/Example.java',
  range: { line: 1, column: 1, endLine: 1, endColumn: 16 } }
const coverage = { scope: 'STORED_JAVA', status: 'COMPLETE', bindingsAvailable: true,
  declarations: 1, resolved: 0, unresolved: 0, limitations: [] }
export const exploration = { snapshot, view: 'SYMBOL', nodes: [node], edges: [], coverage, limited: false }
export const impact = { snapshot, seed: node, direct: [], indirect: [], relatedFiles: [], coverage, status: 'EXHAUSTED' }
