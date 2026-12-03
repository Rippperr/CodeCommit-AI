import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { createBrowserRouter } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { routes } from './app/routes'
import { initializeTheme } from './components/theme/preference'
import { ThemeProvider } from './components/theme/ThemeProvider'
import './styles.css'

const root = document.getElementById('root')
if (!root) throw new Error('Missing application root')
const initialPreference = initializeTheme()
const router = createBrowserRouter(routes)

createRoot(root).render(
  <StrictMode>
    <ThemeProvider initialPreference={initialPreference}>
      <RouterProvider router={router} />
    </ThemeProvider>
  </StrictMode>,
)
