import { expect, test } from '@playwright/test'
import { readdirSync } from 'node:fs'

const assetPaths = new Set(readdirSync(new URL('../../dist/assets/', import.meta.url))
  .filter(name => /\.(js|css)$/.test(name))
  .map(name => '/assets/' + name))

const deepLink = '/repositories/00000000-0000-4000-8000-000000000001/jobs'
const documentPaths = new Set(['/', deepLink, '/missing-page'])

for (const width of [360, 768, 1024, 1440]) {
  test(`production foundation at ${width}px`, async ({ page, context, baseURL, browser }, info) => {
    info.annotations.push({ type: 'browser version', description: browser.version() })
    const issues: string[] = []
    const loaded = new Set<string>()
    page.on('pageerror', error => issues.push(error.message))
    page.on('console', message => {
      if (message.type() === 'error') issues.push(message.text())
    })
    context.on('requestfailed', request => issues.push('Failed: ' + request.url()))
    context.on('response', response => {
      if (!response.ok()) issues.push('HTTP ' + response.status() + ' ' + response.url())
      if (response.ok()) loaded.add(response.request().resourceType())
    })
    await context.routeWebSocket('**/*', socket => {
      issues.push('WebSocket: ' + socket.url())
      socket.close()
    })
    await context.route('**/*', async route => {
      const request = route.request()
      const url = new URL(request.url())
      const validPath = request.resourceType() === 'document'
        ? documentPaths.has(url.pathname)
        : assetPaths.has(url.pathname)
      if (url.origin === baseURL && request.method() === 'GET' && validPath && !url.search) {
        await route.continue()
      } else {
        issues.push('Unexpected request: ' + url.href)
        await route.abort()
      }
    })

    await page.setViewportSize({ width, height: 800 })
    await page.goto('/', { waitUntil: 'load' })
    await expect(page).toHaveTitle('CodeCommit AI')
    const main = page.getByRole('main')
    const region = main.getByRole('region', { name: 'CodeCommit AI' })
    const heading = region.getByRole('heading', { name: 'CodeCommit AI', level: 1 })
    await expect(heading).toBeInViewport({ ratio: 1 })
    await expect(heading).toBeVisible()
    const message = region.getByText('The frontend foundation is ready.')
    await expect(message).toBeVisible()
    await expect(message).toBeInViewport({ ratio: 1 })
    await expect(main).toHaveCSS('background-color', 'rgb(12, 14, 19)')
    await expect(region).toHaveCSS('background-color', 'rgb(20, 23, 32)')
    expect(await page.locator('html').evaluate(root => root.scrollWidth <= root.clientWidth)).toBe(true)
    await page.goto(deepLink)
    await expect(page.getByRole('heading', { name: 'Page unavailable' })).toBeVisible()
    await page.getByRole('link', { name: 'Return to CodeCommit AI' }).click()
    await expect(heading).toBeVisible()
    await page.goBack()
    await expect(page.getByRole('heading', { name: 'Page unavailable' })).toBeVisible()
    await page.goForward()
    await expect(heading).toBeVisible()
    await page.goto('/missing-page')
    await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible()
    expect(loaded).toEqual(new Set(['document', 'script', 'stylesheet']))
    expect(issues).toEqual([])
  })
}
