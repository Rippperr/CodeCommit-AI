import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { PagePanel } from '../components/PagePanel'

function BackToHome() {
  return <Link to="/" className="home-link mt-4 inline-flex items-center underline">Return to CodeCommit AI</Link>
}

export function PageLayout({ children }: { children: ReactNode }) {
  return (
    <main className="grid min-h-screen place-items-center bg-canvas px-5 py-12 font-sans text-primary">
      {children}
    </main>
  )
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
  return (
    <PageLayout>
      <PagePanel title="This page could not be displayed">
        <BackToHome />
      </PagePanel>
    </PageLayout>
  )
}
