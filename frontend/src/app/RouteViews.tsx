import { useLayoutEffect, useRef } from 'react'
import { Link } from 'react-router'
import { PagePanel } from '../components/PagePanel'

function BackToHome() {
  return <Link to="/" tabIndex={0} className="home-link mt-4 inline-flex items-center underline">Return to CodeCommit AI</Link>
}


export function UnavailablePage() {
  return (
    <PagePanel title="Page unavailable">
      <p className="mt-3 text-muted">This part of CodeCommit AI is not available yet.</p>
      <BackToHome />
    </PagePanel>
  )
}

export function NotFoundPage() {
  return (
    <PagePanel title="Page not found">
      <BackToHome />
    </PagePanel>
  )
}

export function RouteFailure() {
  const main = useRef<HTMLElement>(null)
  useLayoutEffect(() => {
    document.title = 'Page error · CodeCommit AI'
    main.current?.focus()
  }, [])
  return (
    <main ref={main} tabIndex={-1} className="workspace bg-canvas text-primary">
      <PagePanel title="This page could not be displayed">
        <BackToHome />
      </PagePanel>
    </main>
  )
}
