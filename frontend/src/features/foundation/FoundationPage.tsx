import { PagePanel } from '../../components/PagePanel'
import { ThemeSelect } from '../../components/theme/ThemeSelect'

export function FoundationPage() {
  return (
    <PagePanel title="CodeCommit AI">
      <p className="mt-3 text-base leading-relaxed text-muted">The frontend foundation is ready.</p>
      <ThemeSelect />
    </PagePanel>
  )
}
