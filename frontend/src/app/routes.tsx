import { Outlet, type RouteObject } from 'react-router'
import { FoundationPage } from '../features/foundation/FoundationPage'
import { NotFoundPage, PageLayout, RouteFailure, UnavailablePage } from './RouteViews'

export const routes: RouteObject[] = [{
  id: 'root',
  element: <PageLayout><Outlet /></PageLayout>,
  ErrorBoundary: RouteFailure,
  children: [
    { index: true, Component: FoundationPage },
    { path: 'login', Component: UnavailablePage },
    { path: 'register', Component: UnavailablePage },
    {
      path: 'repositories/:id',
      children: [
        { index: true, Component: UnavailablePage },
        ...['jobs', 'files', 'search', 'chat', 'dependencies', 'impact'].map(path => ({
          path, Component: UnavailablePage,
        })),
      ],
    },
    { path: '*', Component: NotFoundPage },
  ],
}]
