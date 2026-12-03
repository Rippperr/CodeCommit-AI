import { expect, test, type BrowserContext, type Page } from '@playwright/test'
import { mkdirSync, readdirSync } from 'node:fs'

const assetPaths = new Set(readdirSync(new URL('../../dist/assets/', import.meta.url))
  .filter(name => /\.(js|css)$/.test(name))
  .map(name => '/assets/' + name))

const deepLink = '/repositories/00000000-0000-4000-8000-000000000001/jobs'
const documentPaths = new Set(['/', deepLink, '/missing-page'])

async function monitorTraffic(page: Page, context: BrowserContext, baseURL: string | undefined) {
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
  return () => {
    expect(loaded).toEqual(new Set(['document', 'script', 'stylesheet']))
    expect(issues).toEqual([])
  }
}

for (const width of [360, 768, 1024, 1440]) {
  test(`production foundation at ${width}px`, async ({ page, context, baseURL, browser }, info) => {
    info.annotations.push({ type: 'browser version', description: browser.version() })
    const verifyTraffic = await monitorTraffic(page, context, baseURL)

    await page.setViewportSize({ width, height: 800 })
    await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce' })
    await page.goto('/', { waitUntil: 'load' })
    await expect(page).toHaveTitle('CodeCommit AI')
    const main = page.getByRole('main')
    const region = main.getByRole('region', { name: 'Application foundation' })
    const heading = main.getByRole('heading', { name: 'Workspace overview', level: 1 })
    await expect(heading).toBeInViewport({ ratio: 1 })
    await expect(heading).toBeVisible()
    const message = region.getByText('The frontend foundation is ready.')
    await expect(message).toBeVisible()
    await expect(message).toBeInViewport({ ratio: 1 })
    await expect(main).toHaveCSS('background-color', 'rgb(12, 14, 19)')
    await expect(region).toHaveCSS('background-color', 'rgb(20, 23, 32)')
    await expect(heading).toHaveCSS('color', 'rgb(241, 242, 247)')
    const appearance = page.getByRole('combobox', { name: 'Appearance' })
    await expect(appearance).toHaveValue('dark')
    const menu = page.getByRole('button', { name: 'Open navigation' })
    const drawer = page.getByRole('dialog', { name: 'Workspace menu' })
    const navigation = page.getByRole('navigation', { name: 'Workspace navigation' })
    async function capture(name: string) {
      if (info.project.name !== 'chromium' || ![360, 1440].includes(width)) return
      mkdirSync('test-results/shell', { recursive: true })
      await page.screenshot({ path: 'test-results/shell/' + name + '.png' })
    }
    await capture(width < 1024 ? 'mobile-dark' : 'desktop-dark')
    await page.keyboard.press('Tab')
    const skip = page.getByRole('link', { name: 'Skip to main content' })
    await expect(skip).toBeFocused()
    await skip.press('Enter')
    await expect(main).toBeFocused()
    if (width < 1024) {
      await expect(menu).toBeVisible()
      await expect(navigation).toHaveCount(0)
      await menu.click()
      await expect(drawer).toBeVisible()
      const close = drawer.getByRole('button', { name: 'Close navigation' })
      await expect(close).toBeFocused()
      await page.keyboard.press('Tab')
      await expect(drawer.getByRole('link', { name: 'Overview' })).toBeFocused()
      await appearance.evaluate(el => el.focus())
      await expect(appearance).not.toBeFocused()
      await capture('mobile-drawer')
      await page.keyboard.press('Escape')
      await expect(menu).toBeFocused()
      await expect(drawer).toHaveCount(0)
      await menu.click()
      await close.click()
      await expect(menu).toBeFocused()
      await menu.click()
      await page.setViewportSize({ width: 1024, height: 800 })
      await expect(drawer).toHaveCount(0)
      await expect(main).toBeFocused()
      await expect(page.locator('html')).not.toHaveCSS('overflow', 'hidden')
      await page.setViewportSize({ width, height: 800 })
    } else {
      await expect(menu).toHaveCount(0)
      await expect(navigation.getByRole('link', { name: 'Overview' })).toHaveAttribute('aria-current', 'page')
    }
    await appearance.focus()
    await page.keyboard.press('Shift+Tab')
    await page.keyboard.press('Tab')
    await expect(appearance).toBeFocused()
    await expect(appearance).toHaveCSS('outline-style', 'solid')
    await expect(appearance).toHaveCSS('outline-width', '3px')
    await appearance.hover()
    await expect(appearance).toHaveCSS('transition-duration', '0s')
    await appearance.selectOption('light')
    await page.reload()
    await expect(appearance).toHaveValue('light')
    await expect(main).toHaveCSS('background-color', 'rgb(246, 247, 251)')
    await expect(region).toHaveCSS('background-color', 'rgb(255, 255, 255)')
    await expect(heading).toHaveCSS('color', 'rgb(32, 35, 45)')
    await expect(page.locator('html')).toHaveCSS('color-scheme', 'light')
    await capture(width < 1024 ? 'mobile-light' : 'desktop-light')
    await appearance.selectOption('dark')
    await expect(main).toHaveCSS('background-color', 'rgb(12, 14, 19)')
    await appearance.selectOption('system')
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'light')
    await page.emulateMedia({ colorScheme: 'dark' })
    await expect(page.locator('html')).toHaveCSS('color-scheme', 'dark')
    await page.emulateMedia({ colorScheme: 'light' })
    await expect(main).toHaveCSS('background-color', 'rgb(246, 247, 251)')
    expect(await page.locator('html').evaluate(root => root.scrollWidth <= root.clientWidth)).toBe(true)
    await page.goto(deepLink)
    await expect(main).toHaveCSS('background-color', 'rgb(246, 247, 251)')
    await expect(page.getByRole('heading', { name: 'Page unavailable' })).toBeVisible()
    await expect(page).toHaveTitle('Page unavailable · CodeCommit AI')
    expect(await page.locator('html').evaluate(root => root.scrollWidth <= root.clientWidth)).toBe(true)
    if (width < 1024) {
      await menu.click()
      await drawer.getByRole('link', { name: 'Overview' }).click()
      await expect(drawer).toHaveCount(0)
    } else {
      await page.getByRole('link', { name: 'Return to CodeCommit AI' }).click()
    }
    await expect(main).toBeFocused()
    await expect(heading).toBeVisible()
    await page.goBack()
    await expect(page.getByRole('heading', { name: 'Page unavailable' })).toBeVisible()
    await page.goForward()
    await expect(heading).toBeVisible()
    await page.goto('/missing-page')
    await expect(main).toHaveCSS('background-color', 'rgb(246, 247, 251)')
    await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible()
    await expect(page).toHaveTitle('Page not found · CodeCommit AI')
    expect(await page.locator('html').evaluate(root => root.scrollWidth <= root.clientWidth)).toBe(true)
    await page.getByRole('link', { name: 'Return to CodeCommit AI' }).click()
    await expect(heading).toBeVisible()
    verifyTraffic()
  })
}

test('normal-motion drawer preserves keyboard boundaries and releases the workspace', async ({ page, context, baseURL }) => {
  const verifyTraffic = await monitorTraffic(page, context, baseURL)
  await page.setViewportSize({ width: 360, height: 800 })
  await page.emulateMedia({ reducedMotion: 'no-preference' })
  await page.goto(deepLink)
  const menu = page.getByRole('button', { name: 'Open navigation' })
  const drawer = page.locator('#workspace-drawer')
  const close = drawer.getByRole('button', { name: 'Close navigation' })
  const overview = drawer.getByRole('link', { name: 'Overview' })
  const main = page.getByRole('main')
  const appearance = page.getByRole('combobox', { name: 'Appearance' })

  // Keyboard activation avoids waiting for pointer-action animation stability.
  await menu.focus()
  for (let cycle = 0; cycle < 3; cycle++) {
    await page.keyboard.press('Enter')
    await expect(close).toBeFocused()
    await expect(drawer).toHaveCSS('transition-duration', /0\.18s/)
    await page.keyboard.press('Escape')
    await expect(menu).toBeFocused()
    await expect(menu).toHaveAttribute('aria-expanded', 'false')
    await expect(page.locator('dialog:modal')).toHaveCount(0)
  }

  await page.keyboard.press('Enter')
  await expect(close).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(overview).toBeFocused()
  await page.keyboard.press('Shift+Tab')
  await expect(close).toBeFocused()
  for (const key of ['Shift+Tab', 'Tab']) {
    const visited = new Set<string>()
    for (let step = 0; step < 6; step++) {
      await page.keyboard.press(key)
      // Some engines include browser chrome (body is then the reported active element).
      const target = await drawer.evaluate(el => {
        const active = el.ownerDocument.activeElement
        if (active === el.ownerDocument.body) return 'chrome'
        return el.contains(active) ? active?.tagName : 'background'
      })
      expect(target).not.toBe('background')
      if (target) visited.add(target)
    }
    expect(visited.has('BUTTON') && visited.has('A')).toBe(true)
  }
  await appearance.evaluate(el => el.focus())
  await expect(appearance).not.toBeFocused()
  await page.keyboard.press('Escape')
  await expect(menu).toBeFocused()
  await menu.press('Enter')
  await expect(close).toBeFocused()
  await page.setViewportSize({ width: 1024, height: 800 })
  await expect(main).toBeFocused()
  await expect(page.locator('dialog:modal')).toHaveCount(0)
  await expect(page.locator('html')).not.toHaveCSS('overflow', 'hidden')
  await appearance.focus()
  await expect(appearance).toBeFocused()
  await page.setViewportSize({ width: 360, height: 800 })
  await menu.press('Enter')
  await overview.press('Enter')
  await expect(main).toBeFocused()
  await expect(page.getByRole('heading', { name: 'Workspace overview' })).toBeVisible()
  await expect(menu).toHaveAttribute('aria-expanded', 'false')
  verifyTraffic()
})
