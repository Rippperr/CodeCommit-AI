import { type RouteObject } from 'react-router'
import { FoundationPage } from '../features/foundation/FoundationPage'
import { NotFoundPage, RouteFailure, UnavailablePage } from './RouteViews'

import { AppShell } from './AppShell'

export const routes: RouteObject[] = [{
  id: 'root',
  Component: AppShell,
  ErrorBoundary: RouteFailure,
  children: [
    { index: true, handle: 'Overview', Component: FoundationPage },
    { path: 'login', handle: 'Page unavailable', Component: UnavailablePage },
    { path: 'register', handle: 'Page unavailable', Component: UnavailablePage },
    {
      path: 'repositories/:id',
      children: [
        { index: true, handle: 'Page unavailable', Component: UnavailablePage },
        ...['jobs', 'files', 'search', 'chat', 'dependencies', 'impact'].map(path => ({
          path, handle: 'Page unavailable', Component: UnavailablePage,
        })),
      ],
    },
    { path: '*', handle: 'Page not found', Component: NotFoundPage },
  ],
}]
