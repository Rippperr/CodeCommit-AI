import { useLayoutEffect, useRef, useState } from 'react'
import { NavLink, Outlet, useLocation, useMatches } from 'react-router'
import { ChevronRight, GitBranch, Menu, PanelsTopLeft, X } from 'lucide-react'
import { ThemeSelect } from '../components/theme/ThemeSelect'

function Brand() {
  return <div className="brand"><span className="brand-mark"><GitBranch aria-hidden="true" /></span>CodeCommit AI</div>
}

function Navigation({ onNavigate }: { onNavigate?: () => void }) {
  return <nav aria-label="Workspace navigation">
    <p className="group-label">Workspace</p>
    <NavLink end to="/" tabIndex={0} onClick={onNavigate} className="nav-item">
      <PanelsTopLeft size={18} aria-hidden="true" />Overview
    </NavLink>
  </nav>
}

export function AppShell() {
  const { key } = useLocation()
  const matches = useMatches()
  const label = matches.at(-1)?.handle
  const current = typeof label === 'string' ? label : 'Page unavailable'
  const main = useRef<HTMLElement>(null)
  const dialog = useRef<HTMLDialogElement>(null)
  const previous = useRef(key)
  const [open, setOpen] = useState(false)

  useLayoutEffect(() => {
    document.title = current === 'Overview' ? 'CodeCommit AI' : current + ' · CodeCommit AI'
    if (previous.current !== key) {
      previous.current = key
      if (dialog.current?.open) dialog.current.close()
      main.current?.focus()
    }
  }, [key, current])

  useLayoutEffect(() => {
    if (!open) return
    const desktop = window.matchMedia('(min-width: 1024px)')
    const drawer = dialog.current
    const resize = () => {
      if (desktop.matches) {
        drawer?.close()
        main.current?.focus()
      }
    }
    desktop.addEventListener('change', resize)
    resize()
    return () => {
      desktop.removeEventListener('change', resize)
      if (drawer?.open) drawer.close()
    }
  }, [open])

  return <div className="app-shell">
    <a className="skip-link" href="#main-content" tabIndex={0}>Skip to main content</a>
    <aside className="side-rail"><Brand /><Navigation /></aside>
    <div className="shell-body">
      <header className="app-header">
        <button className="menu-toggle icon-button" aria-label="Open navigation" aria-expanded={open}
          aria-controls="workspace-drawer" onClick={event => {
            event.currentTarget.focus()
            dialog.current?.showModal()
            setOpen(true)
          }}>
          <Menu aria-hidden="true" />
        </button>
        <div className="header-context"><span className="mobile-brand">CodeCommit AI</span>
        <nav aria-label="Breadcrumb" className="breadcrumb">
          <span className="crumb-prefix">Workspace</span><ChevronRight className="crumb-prefix" size={14} aria-hidden="true" />
          <span aria-current="page">{current}</span>
        </nav></div>
        <ThemeSelect />
      </header>
      <main ref={main} tabIndex={-1} id="main-content" className="workspace bg-canvas text-primary"><Outlet /></main>
    </div>
    <dialog id="workspace-drawer" ref={dialog} aria-label="Workspace menu"
      onClose={event => setOpen(event.currentTarget.open)}>
      <div className="drawer-head"><Brand /><button className="icon-button" aria-label="Close navigation"
        onClick={() => dialog.current?.close()}><X aria-hidden="true" /></button></div>
      <Navigation onNavigate={() => { dialog.current?.close(); main.current?.focus() }} />
    </dialog>
  </div>
}
