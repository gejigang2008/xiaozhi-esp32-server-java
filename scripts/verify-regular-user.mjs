/**
 * Browser verification for 普通用户 (authRoleId=2).
 * Prerequisite: node scripts/ensure-test-user.mjs
 * Run: node scripts/verify-regular-user.mjs
 */
import { chromium } from 'playwright'
import { mkdirSync, writeFileSync } from 'fs'
import { join, dirname } from 'path'
import { fileURLToPath } from 'url'

const __dirname = dirname(fileURLToPath(import.meta.url))
const root = join(__dirname, '..')
const logDir = join(root, 'logs')
const shotDir = join(logDir, 'screenshots')
mkdirSync(shotDir, { recursive: true })

const BASE = process.env.XIAOZHI_WEB_URL || 'http://localhost:8084'
const USER = process.env.XIAOZHI_TEST_USER || 'browser_test'
const PASS = process.env.XIAOZHI_TEST_PASS || '123456'

/** 普通用户默认仅有 setting/config/chat 等权限，多数管理页应 403 或重定向 */
const PAGES = [
  { path: '/dashboard', name: 'Dashboard', expect: 'forbidden', note: '无 system:dashboard' },
  { path: '/user', name: '用户管理', expect: 'forbidden' },
  { path: '/device', name: '设备管理', expect: 'forbidden', note: '登录后默认跳转此页，应 403' },
  { path: '/role', name: '角色配置', expect: 'forbidden' },
  { path: '/memory/chat', name: '短期记忆', expect: 'forbidden' },
  { path: '/config/model', name: '模型配置', expect: 'allowed', note: '有 system:config 父权限，可进入子路由' },
  { path: '/chat', name: '聊天', expect: 'allowed', note: '默认授予 system:chat' },
  { path: '/auth-role', name: '权限角色', expect: 'forbidden' },
  { path: '/setting/account', name: '个人中心', expect: 'allowed', note: '默认授予 system:setting' },
]

function log(msg) {
  console.log(`[${new Date().toISOString()}] ${msg}`)
}

async function launchBrowser() {
  try {
    return await chromium.launch({ channel: 'chrome', headless: true })
  } catch {
    return await chromium.launch({ headless: true })
  }
}

async function login(page) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle', timeout: 60000 })
  await page.getByPlaceholder('请输入用户名').fill(USER)
  await page.getByPlaceholder('请输入密码').fill(PASS)
  await page.locator('button.login-button').click()
  await page.waitForTimeout(2000)
}

function classifyPage(url, body, path) {
  if (/\/403(?:\?|$)/.test(url)) return 'forbidden'
  const pathNorm = path.replace(/\/$/, '')
  if (url.replace(/\/$/, '').endsWith(pathNorm)) return 'allowed'
  if (/403|无权限访问|抱歉，您没有权限/.test(body) && !url.includes(pathNorm)) return 'forbidden'
  if (/\/login/.test(url)) return 'login'
  return 'allowed'
}

async function getSidebarMenus(page) {
  await page.waitForTimeout(500)
  return (await page.locator('.ant-menu-root .ant-menu-title-content').allTextContents())
    .map((t) => t.trim())
    .filter(Boolean)
}

async function main() {
  const report = {
    verifiedAt: new Date().toISOString(),
    baseUrl: BASE,
    testUser: USER,
    role: '普通用户 (authRoleId=2)',
    login: { ok: false, landingUrl: '' },
    sidebarMenus: [],
    pages: [],
    apiPermissions: null,
    summary: {},
  }

  // API: fetch permissions for documentation
  try {
    const res = await fetch(`${BASE.replace('8084', '8091')}/api/user/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: USER, password: PASS }),
    })
    const data = await res.json()
    if (data.code === 200) {
      report.apiPermissions = {
        isAdmin: data.data?.user?.isAdmin,
        authRoleId: data.data?.user?.authRoleId,
        authRoleName: data.data?.authRole?.authRoleName,
        menuPermissions: (data.data?.permissions || [])
          .filter((p) => p.permissionType === 'menu' && p.visible === '1')
          .map((p) => ({ name: p.name, key: p.permissionKey, path: p.path }))
          .sort((a, b) => (a.name || '').localeCompare(b.name || '')),
      }
    }
  } catch (e) {
    report.apiPermissions = { error: e.message }
  }

  const browser = await launchBrowser()
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 } })
  const page = await context.newPage()

  try {
    log(`Login as ${USER}...`)
    await login(page)
    report.login.landingUrl = page.url()
    report.login.ok = !/\/login/.test(report.login.landingUrl)
    report.sidebarMenus = await getSidebarMenus(page)

    // 从可访问页再采一次菜单（登录落 403 时侧栏为空）
    await page.goto(`${BASE}/setting/account`, { waitUntil: 'networkidle', timeout: 60000 })
    report.sidebarMenusFromAccount = await getSidebarMenus(page)
    await page.screenshot({
      path: join(shotDir, 'user-after-login.png'),
      fullPage: false,
    })
    log(`Landing: ${report.login.landingUrl}`)
    log(`Menus: ${report.sidebarMenus.join(' | ') || '(empty)'}`)

    for (const p of PAGES) {
      log(`Check ${p.name} (${p.path}) expect=${p.expect}`)
      const row = { ...p, url: '', actual: '', ok: false, error: '' }
      try {
        await page.goto(`${BASE}${p.path}`, { waitUntil: 'networkidle', timeout: 60000 })
        row.url = page.url()
        const body = await page.locator('body').innerText()
        row.actual = classifyPage(row.url, body, p.path)
        row.ok = row.actual === row.expect
        if (!row.ok) {
          row.error = `expected ${row.expect}, got ${row.actual}`
        }
        const safe = p.name.replace(/[^\w\u4e00-\u9fa5]+/g, '_')
        await page.screenshot({ path: join(shotDir, `user-${safe}.png`), fullPage: false })
      } catch (err) {
        row.error = err.message
      }
      report.pages.push(row)
      log(`  => ${row.ok ? 'PASS' : 'FAIL'} ${row.error || row.url}`)
    }
  } finally {
    await browser.close()
  }

  const passed = report.pages.filter((p) => p.ok).length
  report.summary = {
    loginOk: report.login.ok,
    pagesPassed: passed,
    pagesTotal: report.pages.length,
    allPassed: report.login.ok && passed === report.pages.length,
    landingIs403: /403/.test(report.login.landingUrl) || report.login.landingUrl.includes('403'),
  }

  const reportPath = join(logDir, 'browser-verify-regular-user.json')
  writeFileSync(reportPath, JSON.stringify(report, null, 2), 'utf8')
  log(`Report: ${reportPath}`)
  log(`Summary: ${passed}/${report.pages.length} pages match expected access`)

  process.exit(report.summary.allPassed ? 0 : 1)
}

main().catch((e) => {
  console.error(e)
  process.exit(1)
})
