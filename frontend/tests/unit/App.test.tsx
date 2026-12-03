import { render, screen, within } from '@testing-library/react'
import { expect, test } from 'vitest'
import { createMemoryRouter } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { routes } from '../../src/app/routes'

test('presents only the foundation identity and message in a named region', () => {
  render(<RouterProvider router={createMemoryRouter(routes)} />)
  const main = screen.getByRole('main')
  const section = within(main).getByRole('region', { name: 'CodeCommit AI' })
  const heading = within(section).getByRole('heading', { level: 1, name: 'CodeCommit AI' })
  expect(section).toHaveAttribute('aria-labelledby', heading.id)
  expect(within(section).getByText('The frontend foundation is ready.')).toBeVisible()
  expect(main).toHaveTextContent(/^CodeCommit AI\s*The frontend foundation is ready\.$/)
  for (const role of ['button', 'link', 'textbox', 'checkbox', 'combobox']) {
    expect(screen.queryByRole(role)).not.toBeInTheDocument()
  }
})
