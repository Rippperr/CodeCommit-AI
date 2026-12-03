import { fireEvent, render, screen } from '@testing-library/react'
import { createMemoryRouter } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { routes } from '../../src/app/routes'

let previousTitle: string
beforeEach(() => { previousTitle = document.title })
afterEach(() => { document.title = previousTitle })

const repository = '/repositories/00000000-0000-4000-8000-000000000001'

test.each(['/login', '/register', repository,
  ...['jobs', 'files', 'search', 'chat', 'dependencies', 'impact'].map(name => repository + '/' + name),
])('%s is reserved and exposes only an unavailable message', path => {
  render(<RouterProvider router={createMemoryRouter(routes, { initialEntries: [path] })} />)
  expect(screen.getByRole('main')).toHaveTextContent(
    'Page unavailableThis part of CodeCommit AI is not available yet.Return to CodeCommit AI',
  )
  expect(screen.getByRole('link', { name: 'Return to CodeCommit AI' })).toHaveAttribute('href', '/')
  expect(document.title).toBe('Page unavailable · CodeCommit AI')
  expect(screen.getByRole('navigation', { name: 'Breadcrumb' })).not.toHaveTextContent(repository)
  expect(document.querySelector('a[href^="/repositories"]')).toBeNull()
  expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
})

test('an unknown nested path offers a working internal link home', async () => {
  render(<RouterProvider router={createMemoryRouter(routes, { initialEntries: [repository + '/unknown'] })} />)
  expect(screen.getByRole('heading', { name: 'Page not found' })).toBeVisible()
  fireEvent.click(screen.getByRole('link', { name: 'Return to CodeCommit AI' }))
  expect(await screen.findByRole('heading', { name: 'Workspace overview' })).toBeVisible()
  expect(screen.getByRole('main')).toHaveFocus()
  expect(document.title).toBe('CodeCommit AI')
})

test('the route error boundary conceals internal error details', () => {
  const router = createMemoryRouter(routes, {
    hydrationData: { errors: { root: new Error('internal diagnostic') } },
  })
  render(<RouterProvider router={router} />)
  expect(screen.getByRole('heading', { name: 'This page could not be displayed' })).toBeVisible()
  expect(document.title).toBe('Page error · CodeCommit AI')
  expect(screen.getByRole('main')).toHaveFocus()
  expect(screen.getByRole('main')).not.toHaveTextContent('internal diagnostic')
})


test('menu state reflects native open and close notifications', () => {
  vi.stubGlobal('matchMedia', () => ({ matches: false, addEventListener: vi.fn(), removeEventListener: vi.fn() }))
  render(<RouterProvider router={createMemoryRouter(routes)} />)
  const trigger = screen.getByRole('button', { name: 'Open navigation' })
  const drawer = document.querySelector('dialog')!
  drawer.showModal = () => drawer.setAttribute('open', '')
  drawer.close = () => {
    drawer.removeAttribute('open')
    fireEvent(drawer, new Event('close'))
  }
  expect(trigger).toHaveAttribute('aria-expanded', 'false')
  fireEvent.click(trigger)
  expect(trigger).toHaveAttribute('aria-expanded', 'true')
  fireEvent.click(screen.getByRole('button', { name: 'Close navigation' }))
  expect(trigger).toHaveAttribute('aria-expanded', 'false')
})
