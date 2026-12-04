import { test, expect, type Page } from '@playwright/test'
import { build } from 'vite'
import { fileURLToPath } from 'node:url'

const deep = '/repositories/00000000-0000-4000-8000-000000000001/jobs'
const discarded = 'synthetic-return-marker'
const navigationQuery = '?discard=' + discarded

async function visitSessionFixture(page: Page, baseURL: string | undefined) {
  const context = page.context()
  const bundle = await build({
    root: fileURLToPath(new URL('./session-fixture/', import.meta.url)),
    configFile: fileURLToPath(new URL('../../vite.config.ts', import.meta.url)),
    logLevel: 'error',
    build: { write: false },
  })
  if (!('output' in bundle)) throw new Error('Expected one session fixture bundle')
  const assets = new Map(bundle.output.map(file => ['/' + file.fileName, file]))
  const issues: string[] = []
  const consoleOutput: string[] = []
  const rejected = new WeakSet()
  page.on('pageerror', error => issues.push(error.message))
  page.on('console', message => {
    consoleOutput.push(message.text())
    if (message.type() === 'error') issues.push(message.text())
  })
  context.on('requestfailed', request => { if (!rejected.has(request)) issues.push(request.url()) })
  context.on('response', response => { if (!response.ok()) issues.push(response.url()) })
  await context.routeWebSocket('**/*', socket => { issues.push(socket.url()); socket.close() })
  await context.route('**/*', async route => {
    const request = route.request()
    const url = new URL(request.url())
    const fixtureDocument = request.resourceType() === 'document' && (
      (url.pathname === deep && url.search === navigationQuery) ||
      (['/', '/login', deep].includes(url.pathname) && !url.search)
    )
    const asset = assets.get(fixtureDocument ? '/index.html' : url.pathname)
    if (url.origin !== baseURL || request.method() !== 'GET' || !asset || (!fixtureDocument && url.search) ||
        (!fixtureDocument && !['script', 'stylesheet'].includes(request.resourceType()))) {
      rejected.add(request)
      issues.push(url.href)
      return route.abort()
    }
    const contentType = asset.type === 'chunk' ? 'text/javascript' : fixtureDocument ? 'text/html' : 'text/css'
    const data = asset.type === 'chunk' ? asset.code : asset.source
    return route.fulfill({ contentType, body: typeof data === 'string' ? data : Buffer.from(data) })
  })

  await page.setViewportSize({ width: 360, height: 700 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.clock.install({ time: new Date('2026-12-04T08:00:00Z') })
  return { issues, consoleOutput }
}

test('session routing, expiry, reload and persistence use an isolated fixture', async ({ page, context, baseURL }) => {
  const { issues, consoleOutput } = await visitSessionFixture(page, baseURL)
  await page.goto(deep + navigationQuery + '#' + discarded)
  await expect(page).toHaveURL(baseURL + '/login')
  const main = page.getByRole('main')
  const protectedHeading = main.getByRole('heading', { name: 'Protected session fixture' })
  const evidence = 'synthetic-fixture-private-record'

  async function authenticate(destination: string) {
    await page.getByRole('button', { name: 'Start fixture sign-in' }).click()
    await expect(page.getByText('Verifying identity')).toBeVisible()
    await expect(protectedHeading).toHaveCount(0)
    await expect(page).toHaveURL(baseURL + '/login')
    await page.getByRole('button', { name: 'Complete fixture verification' }).click()
    await expect(page).toHaveURL(baseURL + destination)
    await expect(protectedHeading).toBeVisible()
    await expect(main).toBeFocused()
  }

  await expect(main).toHaveCSS('background-color', 'rgb(12, 14, 19)')
  await authenticate(deep)
  await page.getByRole('combobox', { name: 'Appearance' }).selectOption('light')
  await expect(main).toHaveCSS('background-color', 'rgb(246, 247, 251)')
  await page.getByRole('button', { name: 'Read private fixture' }).click()
  await expect(page.getByText(evidence)).toBeVisible()

  const markers = ['session-fixture@example.test', 'synthetic-fixture-password', 'synthetic.fixture.bearer', evidence, discarded]
  const storage = await page.locator('html').evaluate(async el => {
    const win = el.ownerDocument.defaultView!
    return {
      local: Object.entries(win.localStorage), session: Object.entries(win.sessionStorage),
      databases: await win.indexedDB.databases?.(), caches: await win.caches?.keys(),
      navigation: JSON.stringify(win.history.state), url: win.location.href,
    }
  })
  expect(storage.local).toEqual([['codecommit-ai.theme', 'light']])
  expect(storage.session).toEqual([])
  expect(storage.databases ?? []).toEqual([])
  expect(storage.caches ?? []).toEqual([])
  expect(await context.cookies()).toEqual([])
  for (const marker of markers) expect(JSON.stringify(storage)).not.toContain(marker)

  await page.getByRole('button', { name: 'Sign out fixture' }).click()
  await expect(page).toHaveURL(baseURL + '/login')
  await expect(page.getByText(evidence)).toHaveCount(0)
  await authenticate('/')
  await expect(page.getByText(evidence)).toHaveCount(0)
  await page.reload()
  await expect(page).toHaveURL(baseURL + '/login')
  await expect(page.getByRole('heading', { name: 'Session fixture sign-in' })).toBeVisible()
  await expect(main).toHaveCSS('background-color', 'rgb(246, 247, 251)')

  await authenticate('/')
  await page.clock.fastForward(900_000)
  await expect(page).toHaveURL(baseURL + '/login')
  await expect(protectedHeading).toHaveCount(0)
  await expect(main).toBeFocused()
  await expect(page.getByRole('alert')).toHaveCount(0)
  expect(issues).toEqual([])
  for (const marker of markers) expect(consoleOutput.join('\n')).not.toContain(marker)
})

test('operation admission requires a fresh action and suppresses duplicate and obsolete work', async ({ page, context, baseURL }) => {
  const { issues } = await visitSessionFixture(page, baseURL)
  await page.goto('/login')
  async function signIn() {
    await page.getByRole('button', { name: 'Start fixture sign-in' }).click()
    await page.getByRole('button', { name: 'Complete fixture verification' }).click()
    await expect(page.getByRole('heading', { name: 'Protected session fixture' })).toBeVisible()
  }
  await signIn()
  const action = page.getByRole('button', { name: 'Start fixture operation' })
  const outcome = page.getByRole('status')
  await context.setOffline(true)
  await action.click()
  await expect(outcome).toHaveText('offline')
  await expect(page.getByText('Fixture dispatches 0')).toBeVisible()
  await context.setOffline(false)
  await expect(outcome).toHaveText('offline')
  await expect(page.getByText('Fixture dispatches 0')).toBeVisible()

  await action.evaluate(button => { if ('click' in button) { button.click(); button.click() } })
  await expect(action).toBeDisabled()
  await expect(outcome).toHaveText('duplicate')
  await expect(page.getByText('Fixture dispatches 1')).toBeVisible()
  await page.getByRole('button', { name: 'Finish fixture operation' }).click()
  await expect(outcome).toHaveText('succeeded')

  await action.click()
  await expect(page.getByText('Fixture dispatches 2')).toBeVisible()
  await page.getByRole('button', { name: 'Sign out fixture' }).click()
  await expect(page.getByRole('heading', { name: 'Session fixture sign-in' })).toBeVisible()
  await signIn()
  await page.getByRole('button', { name: 'Finish fixture operation' }).click()
  await expect(outcome).toBeEmpty()
  await expect(page.getByText('Fixture dispatches 2')).toBeVisible()
  await action.click()
  await expect(page.getByText('Fixture dispatches 3')).toBeVisible()
  await page.getByRole('button', { name: 'Interrupt fixture operation' }).click()
  await expect(outcome).toHaveText('ambiguous')
  await action.click()
  await expect(outcome).toHaveText('reconciliation-required')
  await expect(page.getByText('Fixture dispatches 3')).toBeVisible()
  expect(issues).toEqual([])
})
