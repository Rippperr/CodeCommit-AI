import { render, screen, within } from '@testing-library/react'
import { expect, test } from 'vitest'
import { createMemoryRouter } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { routes } from '../../src/app/routes'
import { ThemeProvider } from '../../src/components/theme/ThemeProvider'

test('separates overview content, shell navigation and appearance', () => {
  const previousTitle = document.title
  const previousTheme = document.documentElement.dataset.theme
  const view = render(
    <ThemeProvider initialPreference="dark">
      <RouterProvider router={createMemoryRouter(routes)} />
    </ThemeProvider>,
  )
  try {
    const main = screen.getByRole('main')
    const section = within(main).getByRole('region', { name: 'Application foundation' })
    const heading = within(section).getByRole('heading', { level: 2, name: 'Application foundation' })
    expect(section).toHaveAttribute('aria-labelledby', heading.id)
    expect(within(section).getByText('The frontend foundation is ready.')).toBeVisible()
    expect(within(main).getByRole('heading', { level: 1, name: 'Workspace overview' })).toBeVisible()
    expect(screen.getByRole('link', { name: 'Skip to main content' })).toHaveAttribute('href', '#main-content')
    expect(screen.getByRole('navigation', { name: 'Breadcrumb' })).toHaveTextContent('Overview')
    expect(screen.getByRole('link', { name: 'Overview' })).toHaveAttribute('aria-current', 'page')
    expect(within(main).getByRole('heading', { name: 'Planned capabilities' })).toBeVisible()
    expect(screen.getByRole('combobox', { name: 'Appearance' })).toHaveValue('dark')
    for (const role of ['button', 'link', 'textbox', 'checkbox']) {
      expect(within(main).queryByRole(role)).not.toBeInTheDocument()
    }
  } finally {
    view.unmount()
    document.title = previousTitle
    if (previousTheme === undefined) delete document.documentElement.dataset.theme
    else document.documentElement.dataset.theme = previousTheme
  }
})
