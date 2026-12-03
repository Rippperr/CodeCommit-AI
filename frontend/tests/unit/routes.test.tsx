import { fireEvent, render, screen } from '@testing-library/react'
import { createMemoryRouter } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { expect, test } from 'vitest'
import { routes } from '../../src/app/routes'

const repository = '/repositories/00000000-0000-4000-8000-000000000001'

test.each(['/login', '/register', repository,
  ...['jobs', 'files', 'search', 'chat', 'dependencies', 'impact'].map(name => repository + '/' + name),
])('%s is reserved and exposes only an unavailable message', path => {
  render(<RouterProvider router={createMemoryRouter(routes, { initialEntries: [path] })} />)
  expect(screen.getByRole('main')).toHaveTextContent(
    'Page unavailableThis part of CodeCommit AI is not available yet.Return to CodeCommit AI',
  )
  expect(screen.getByRole('link')).toHaveAttribute('href', '/')
  expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
})

test('an unknown nested path offers a working internal link home', async () => {
  render(<RouterProvider router={createMemoryRouter(routes, { initialEntries: [repository + '/unknown'] })} />)
  expect(screen.getByRole('heading', { name: 'Page not found' })).toBeVisible()
  fireEvent.click(screen.getByRole('link', { name: 'Return to CodeCommit AI' }))
  expect(await screen.findByRole('heading', { name: 'CodeCommit AI' })).toBeVisible()
})

test('the route error boundary conceals internal error details', () => {
  const router = createMemoryRouter(routes, {
    hydrationData: { errors: { root: new Error('internal diagnostic') } },
  })
  render(<RouterProvider router={router} />)
  expect(screen.getByRole('heading', { name: 'This page could not be displayed' })).toBeVisible()
  expect(screen.getByRole('main')).not.toHaveTextContent('internal diagnostic')
})
