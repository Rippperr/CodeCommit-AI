import { useQueryClient } from '@tanstack/react-query'
import { StrictMode, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { createBrowserRouter } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { createApiClient } from '../../../src/api/client'
import { AppShell } from '../../../src/app/AppShell'
import { NotFoundPage, RouteFailure } from '../../../src/app/RouteViews'
import { ThemeProvider } from '../../../src/components/theme/ThemeProvider'
import { initializeTheme } from '../../../src/components/theme/preference'
import { Button } from '../../../src/components/ui/Button'
import { SessionProvider } from '../../../src/session/SessionProvider'
import { AnonymousSessionRoute, RequireSession } from '../../../src/session/SessionRoutes'
import { usePrivateRequest, useSession } from '../../../src/session/sessionContext'
import { createSessionStore } from '../../../src/session/sessionStore'
import { repo, user } from '../../unit/api-fixtures'
import '../../../src/styles.css'

const credentials = { email: 'session-fixture@example.test', password: 'synthetic-fixture-password' }
const token = 'synthetic.fixture.bearer'
const evidence = 'synthetic-fixture-private-record'
let finishVerification: (() => void) | undefined

const store = createSessionStore(createApiClient({ origin: 'https://synthetic-session.example.test' }, async (url, init) => {
  const authorization = new Headers(init.headers).get('Authorization')
  if (url.pathname === '/api/v1/auth/login' && init.method === 'POST' && authorization === null) {
    if (init.body !== JSON.stringify(credentials)) throw new Error('Unexpected fixture input')
    return Response.json({ accessToken: token, tokenType: 'Bearer', expiresIn: 900 })
  }
  if (authorization !== 'Bearer ' + token) throw new Error('Unexpected fixture authorization')
  if (url.pathname === '/api/v1/auth/me' && init.method === 'GET') {
    const signal = init.signal
    return new Promise((resolve, reject) => {
      const abort = () => { finishVerification = undefined; reject(new Error('Fixture cancelled')) }
      finishVerification = () => {
        signal?.removeEventListener('abort', abort)
        finishVerification = undefined
        resolve(Response.json(user))
      }
      signal?.addEventListener('abort', abort, { once: true })
    })
  }
  if (url.pathname === '/api/v1/repositories' && init.method === 'GET') {
    return Response.json([{ ...repo, description: evidence }])
  }
  throw new Error('Unexpected fixture operation')
}))

function SignInFixture() {
  const { login, state } = useSession()
  const [failed, setFailed] = useState(false)
  return <section>
    <h1>Session fixture sign-in</h1>
    <Button onClick={() => void login(credentials).catch(() => setFailed(true))}>Start fixture sign-in</Button>
    {state.phase === 'verifying' && <><p>Verifying identity</p>
      <Button onClick={() => finishVerification?.()}>Complete fixture verification</Button></>}
    {failed && <p role="alert">Fixture request failed</p>}
  </section>
}

function PrivateFixture() {
  const { logout } = useSession()
  const request = usePrivateRequest()
  const client = useQueryClient()
  const [description, setDescription] = useState<string>()
  const [failed, setFailed] = useState(false)
  return <section>
    <h1>Protected session fixture</h1>
    <Button onClick={() => {
      void client.fetchQuery({
        queryKey: ['fixture-record'],
        queryFn: ({ signal }) => request('listRepositories', undefined, signal),
      }).then(result => setDescription(result[0]?.description ?? undefined), () => setFailed(true))
    }}>Read private fixture</Button>
    <Button variant="secondary" onClick={logout}>Sign out fixture</Button>
    {description && <p>{description}</p>}
    {failed && <p role="alert">Fixture request failed</p>}
  </section>
}

const router = createBrowserRouter([{
  Component: AppShell, ErrorBoundary: RouteFailure,
  children: [
    { Component: AnonymousSessionRoute, children: [{ path: 'login', handle: 'Sign-in', Component: SignInFixture }] },
    { Component: RequireSession, children: [
      { index: true, handle: 'Overview', Component: PrivateFixture },
      { path: 'repositories/:id/jobs', handle: 'Protected workspace', Component: PrivateFixture },
    ] },
    { path: '*', handle: 'Page not found', Component: NotFoundPage },
  ],
}])

createRoot(document.getElementById('root')!).render(
  <StrictMode><ThemeProvider initialPreference={initializeTheme()}>
    <SessionProvider store={store}><RouterProvider router={router} /></SessionProvider>
  </ThemeProvider></StrictMode>,
)
