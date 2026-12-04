import { test, expect, type Page } from '@playwright/test'
import { build } from 'vite'
import { fileURLToPath } from 'node:url'

async function visitFixture(page: Page, baseURL: string | undefined) {
  const context = page.context()
  const root = fileURLToPath(new URL('./fixture/', import.meta.url))
  const result = await build({ root, configFile: fileURLToPath(new URL('../../vite.config.ts', import.meta.url)),
    logLevel: 'error', build: { write: false } })
  if (!('output' in result)) throw new Error('Expected a single fixture bundle')
  const assets = new Map(result.output.map(file => ['/' + file.fileName, file]))
  const issues: string[] = []
  page.on('pageerror', e => issues.push(e.message))
  page.on('console', m => { if (m.type() === 'error') issues.push(m.text()) })
  await context.routeWebSocket('**/*', socket => { issues.push(socket.url()); socket.close() })
  const rejected = new WeakSet()
  context.on('requestfailed', request => { if (!rejected.has(request)) issues.push('Failed: ' + request.url()) })
  context.on('response', response => { if (!response.ok()) issues.push('HTTP ' + response.status() + ' ' + response.url()) })
  await context.route('**/*', async route => {
    const request = route.request()
    const url = new URL(request.url())
    const asset = assets.get(url.pathname)
    if (!asset || url.origin !== baseURL || url.search || request.method() !== 'GET') {
      issues.push(url.href)
      rejected.add(request)
      return route.abort()
    }
    const contentType = asset.type === 'chunk' ? 'text/javascript' : url.pathname.endsWith('.css') ? 'text/css' : 'text/html'
    const data = asset.type === 'chunk' ? asset.code : asset.source
    return route.fulfill({ contentType, body: typeof data === 'string' ? data : Buffer.from(data) })
  })
  await page.setViewportSize({ width: 360, height: 640 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.goto('/index.html')
  return () => expect(issues).toEqual([])
}

test('native controls and modal lifecycle on a narrow viewport', async ({ page, baseURL }) => {
  const verifyTraffic = await visitFixture(page, baseURL)
  const opener = page.getByRole('button', { name: 'Open sample' })
  const dialog = page.getByRole('dialog', { name: 'Sample' })
  const cancel = page.getByRole('button', { name: 'Cancel' })
  await expect(page.getByRole('button', { name: /Pending/ })).toBeDisabled()
  await expect(page.locator('.ui-spinner')).toHaveCSS('animation-name', 'none')
  await page.keyboard.press('Tab')
  await expect(opener).toBeFocused()
  await expect(opener).toHaveCSS('outline-style', 'solid')
  for (const theme of ['dark', 'light']) {
    await page.locator('html').evaluate((root, value) => { root.setAttribute('data-theme', value) }, theme)
    const background = theme === 'dark' ? 'rgb(36, 40, 51)' : 'rgb(236, 238, 242)'
    const foreground = theme === 'dark' ? 'rgb(163, 168, 182)' : 'rgb(96, 103, 119)'
    for (const name of ['Disabled action', 'Pending action in progress']) {
      const control = page.getByRole('button', { name, exact: true })
      await expect(control).toBeDisabled()
      await expect(control).toHaveCSS('background-color', background)
      await expect(control).toHaveCSS('color', foreground)
      await control.hover()
      await expect(control).toHaveCSS('background-color', background)
      await expect(control).toHaveCSS('color', foreground)
      await page.mouse.down()
      await expect(control).toHaveCSS('background-color', background)
      await page.mouse.up()
    }
    await expect(page.getByText('Activations: 0')).toBeVisible()
    expect(await page.locator('html').evaluate(el => el.scrollWidth)).toBe(360)
    await opener.press('Enter')
    await expect(dialog).toBeInViewport({ ratio: 1 })
    await expect(dialog).toHaveAccessibleDescription('Review sample.')
    await expect(cancel).toBeFocused()
    await page.keyboard.press('Tab')
    await expect(page.getByLabel('Value')).toBeFocused()
    await page.keyboard.press('Shift+Tab')
    await expect(cancel).toBeFocused()
    for (const key of ['Shift+Tab', 'Tab']) {
      const visited = new Set<string>()
      for (let step = 0; step < 14; step++) {
        await page.keyboard.press(key)
        const target = await dialog.evaluate(el => {
          const active = el.ownerDocument.activeElement
          if (active === el.ownerDocument.body) return 'chrome'
          return el.contains(active) ? active?.tagName : 'background'
        })
        expect(target).not.toBe('background')
        if (target) visited.add(target)
      }
      expect(visited).toContain('INPUT')
      expect(visited).toContain('BUTTON')
    }
    await opener.evaluate(el => el.focus())
    await expect(opener).not.toBeFocused()
    const last = dialog.getByRole('button', { name: 'Close with trigger removed' })
    await last.focus()
    await expect(last).toBeFocused()
    expect(await dialog.evaluate(el => el.scrollTop)).toBeGreaterThan(0)
    await page.keyboard.press('Escape')
    await page.keyboard.press('Enter')
    await expect(cancel).toBeFocused()
    const field = page.getByLabel('Value')
    await field.fill('')
    await page.getByRole('button', { name: 'Accept' }).click()
    await expect(dialog).toBeVisible()
    expect(await field.evaluate(el => el.matches(':invalid'))).toBe(true)
    await field.fill('ok')
    await page.getByRole('button', { name: 'Accept' }).click()
    await expect(dialog).toBeHidden()
    await expect(opener).toBeFocused()
  }
  await page.emulateMedia({ reducedMotion: 'no-preference' })
  await expect(page.locator('.ui-spinner')).toHaveCSS('animation-name', 'ui-spin')
  verifyTraffic()
})

test('controlled closure, unmount and confirmation preserve focus ownership', async ({ page, baseURL }) => {
  const verifyTraffic = await visitFixture(page, baseURL)
  const open = page.getByRole('button', { name: 'Open sample' })
  const fallback = page.getByRole('button', { name: 'Restore sample trigger' })
  const dialog = page.getByRole('dialog', { name: 'Sample' })
  await open.press('Enter')
  const changeFocus = dialog.getByRole('button', { name: 'Change initial focus' })
  await changeFocus.press('Enter')
  await expect(changeFocus).toBeFocused()
  await dialog.getByRole('button', { name: 'Cancel' }).press('Enter')
  await expect(open).toBeFocused()
  for (const state of ['hidden', 'disabled', 'removed']) {
    await open.press('Enter')
    await expect(dialog.getByLabel('Value')).toBeFocused()
    await dialog.getByRole('button', { name: 'Close with trigger ' + state }).press('Enter')
    await expect(dialog).toBeHidden()
    await expect(fallback).toBeFocused()
    await fallback.press('Enter')
  }

  const mount = page.getByRole('button', { name: 'Mount open dialog' })
  await mount.press('Enter')
  const mounted = page.getByRole('dialog', { name: 'Mounted open' })
  await expect(mounted.getByRole('button', { name: 'Close', exact: true })).toBeFocused()
  await mounted.getByRole('button', { name: 'Unmount dialog' }).press('Enter')
  await expect(mounted).toHaveCount(0)
  await expect(mount).toBeFocused()

  const trigger = page.getByRole('button', { name: 'Open confirmation' })
  const confirmation = page.getByRole('dialog', { name: 'Discard sample?' })
  await trigger.press('Enter')
  const cancel = confirmation.getByRole('button', { name: 'Cancel' })
  await expect(cancel).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(trigger).toBeFocused()
  await expect(page.getByText('Confirmations: 0')).toBeVisible()
  await expect(page.getByText('Cancellations: 1')).toBeVisible()
  await trigger.press('Enter')
  const discard = confirmation.getByRole('button', { name: 'Discard' })
  await discard.press('Enter')
  await expect(confirmation).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.getByText('Confirmations: 1')).toBeVisible()
  await expect(page.getByText('Cancellations: 2')).toBeVisible()
  await page.getByRole('checkbox', { name: 'Close after confirmation' }).check()
  await trigger.press('Enter')
  await discard.press('Enter')
  await expect(confirmation).toBeHidden()
  await expect(trigger).toBeFocused()
  await expect(page.getByText('Confirmations: 2')).toBeVisible()
  await expect(page.getByText('Cancellations: 2')).toBeVisible()
  verifyTraffic()
})
