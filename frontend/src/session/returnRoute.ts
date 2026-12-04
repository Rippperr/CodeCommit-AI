const sections = ['jobs', 'files', 'search', 'chat', 'dependencies', 'impact'] as const
type Section = typeof sections[number]
export type ReturnRoute = { kind: 'overview' } | { kind: 'repository'; id: string; section?: Section }
const uuid = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i

export function readReturnRoute(location: unknown): ReturnRoute | undefined {
  if (typeof location !== 'string') return undefined
  const path = location.split(/[?#]/, 1)[0]
  if (path === '/') return { kind: 'overview' }
  if (!path) return undefined
  const [root, repositories, id, section, ...rest] = path.split('/')
  if (root !== '' || repositories !== 'repositories' || !id || id.length !== 36 || !uuid.test(id) || rest.length) return undefined
  if (section === undefined) return { kind: 'repository', id }
  const match = sections.find(value => value === section)
  return match ? { kind: 'repository', id, section: match } : undefined
}

export function returnPath(route?: ReturnRoute) {
  if (route?.kind !== 'repository') return '/'
  // Revalidate the reconstructed path before passing it to a router.
  const path = '/repositories/' + route.id + (route.section === undefined ? '' : '/' + route.section)
  const parsed = readReturnRoute(path)
  if (parsed?.kind !== 'repository' || parsed.id !== route.id || parsed.section !== route.section) return '/'
  return path
}
