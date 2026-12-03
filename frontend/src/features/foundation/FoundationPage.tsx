import { GitBranch, Search, Waypoints, Terminal } from 'lucide-react'

export function FoundationPage() {
  return <>
    <span className="eyebrow">Developer intelligence</span>
    <h1 className="workspace-title">Workspace overview</h1>
    <p className="intro">A workspace for exploring code, its dependencies and the impact of change.</p>
    <section aria-labelledby="foundation-title" className="foundation-banner bg-surface border-outline">
      <span className="terminal-mark"><Terminal aria-hidden="true" /></span>
      <div><h2 id="foundation-title">Application foundation</h2><p>The frontend foundation is ready.</p></div>
    </section>
    <section aria-labelledby="planned-title" className="planned">
      <h2 id="planned-title">Planned capabilities</h2>
      <div className="capabilities">
        <article><GitBranch aria-hidden="true" /><h3>Repository indexing</h3><p>Prepare repository files for exploration.</p></article>
        <article><Search aria-hidden="true" /><h3>Code search</h3><p>Find relevant code and inspect the source evidence.</p></article>
        <article><Waypoints aria-hidden="true" /><h3>Dependency analysis</h3><p>Trace relationships and examine the impact of changes.</p></article>
      </div>
    </section>
  </>
}
