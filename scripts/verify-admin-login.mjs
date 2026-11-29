/**
 * Playwright smoke test: admin login + dashboard visible.
 * Run: node scripts/verify-admin-login.mjs
 */
import { chromium } from 'playwright'
import { writeFileSync, mkdirSync } from 'fs'
import { join, dirname } from 'path'
import { fileURLToPath } from 'url'

const __dirname = dirname(fileURLToPath(import.meta.url))
const root = join(__dirname, '..')
const logDir = join(root, 'logs')
mkdirSync(logDir, { recursive: true })

const BASE = process.env.XIAOZHI_WEB_URL || 'http://localhost:8084'
const USER = process.env.XIAOZHI_ADMIN_USER || 'admin'
const PASS = process.env.XIAOZHI_ADMIN_PASS || '123456'

function log(msg) {
  const line = `[${new Date().toISOString()}] ${msg}`
  console.log(line)
}

async function main() {
  let browser
  try {
    browser = await chromium.launch({
      channel: 'chrome',
      headless: true,
    })
  } catch {
    browser = await chromium.launch({ headless: true })
  }

  const page = await browser.newPage()
  const shot = join(logDir, 'verify-admin-login.png')

  try {
    log(`Open ${BASE}/login`)
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle', timeout: 60000 })

    await page.getByPlaceholder('请输入用户名').fill(USER)
    await page.getByPlaceholder('请输入密码').fill(PASS)
    await page.locator('button.login-button').click()

    await page.waitForURL(/dashboard|device/, { timeout: 30000 })
    const url = page.url()
    log(`After login URL: ${url}`)

    await page.screenshot({ path: shot, fullPage: true })
    log(`Screenshot saved: ${shot}`)

    const bodyText = await page.locator('body').innerText()
    if (/403|无权限|forbidden/i.test(bodyText) && !/dashboard/i.test(url)) {
      throw new Error('Login landed on forbidden page')
    }

    log('PASS: admin login smoke test')
    process.exit(0)
  } catch (err) {
    try {
      await page.screenshot({ path: join(logDir, 'verify-admin-login-fail.png'), fullPage: true })
    } catch {}
    log(`FAIL: ${err.message}`)
    process.exit(1)
  } finally {
    await browser.close()
  }
}

main()
