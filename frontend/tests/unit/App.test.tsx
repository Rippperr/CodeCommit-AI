import { render, screen, within } from '@testing-library/react'
import { expect, test } from 'vitest'
import { createMemoryRouter } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { routes } from '../../src/app/routes'
import { ThemeProvider } from '../../src/components/theme/ThemeProvider'

test('presents a named foundation region with appearance as its only control', () => {
  const previousTheme = document.documentElement.dataset.theme
  const view = render(
    <ThemeProvider initialPreference="dark">
      <RouterProvider router={createMemoryRouter(routes)} />
    </ThemeProvider>,
  )
  try {
    const main = screen.getByRole('main')
    const section = within(main).getByRole('region', { name: 'CodeCommit AI' })
    const heading = within(section).getByRole('heading', { level: 1, name: 'CodeCommit AI' })
    expect(section).toHaveAttribute('aria-labelledby', heading.id)
    expect(within(section).getByText('The frontend foundation is ready.')).toBeVisible()
    expect(main).toHaveTextContent(/^CodeCommit AI\s*The frontend foundation is ready\.AppearanceDarkLightSystem$/)
    expect(screen.getByRole('combobox', { name: 'Appearance' })).toHaveValue('dark')
    for (const role of ['button', 'link', 'textbox', 'checkbox']) {
      expect(screen.queryByRole(role)).not.toBeInTheDocument()
    }
  } finally {
    view.unmount()
    if (previousTheme === undefined) delete document.documentElement.dataset.theme
    else document.documentElement.dataset.theme = previousTheme
  }
})
