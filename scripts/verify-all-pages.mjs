/**
 * Browser verification: admin menus + optional regular-user 403 check.
 * Run: node scripts/verify-all-pages.mjs
 * Output: logs/browser-verify-report.json, logs/screenshots/*.png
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
const ADMIN_USER = process.env.XIAOZHI_ADMIN_USER || 'admin'
const ADMIN_PASS = process.env.XIAOZHI_ADMIN_PASS || '123456'

const ADMIN_PAGES = [
  { path: '/dashboard', name: 'Dashboard', expectText: /Dashboard|对话管理|设备管理/ },
  { path: '/user', name: '用户管理', expectText: /用户|导出/ },
  { path: '/device', name: '设备管理', expectText: /设备|添加/ },
  { path: '/role', name: '角色配置', expectText: /角色|创建/ },
  { path: '/memory/chat', name: '短期记忆', expectText: /记忆|对话|导出/ },
  { path: '/memory/summary', name: '记忆总结', expectText: /记忆|总结|导出/ },
  { path: '/config/model', name: '模型配置', expectText: /模型|LLM|配置/ },
  { path: '/config/agent', name: '智能体管理', expectText: /智能体|平台/ },
  { path: '/config/stt', name: '语音识别配置', expectText: /语音|识别|STT|配置/ },
  { path: '/config/tts', name: '语音合成配置', expectText: /语音|合成|TTS|配置/ },
  { path: '/config/oss', name: '存储配置', expectText: /存储|OSS|配置/ },
  { path: '/chat', name: 'Web聊天', expectText: /聊天|消息|探索|角色/ },
  { path: '/auth-role', name: '权限角色', expectText: /权限|角色|保存授权/ },
  { path: '/setting/account', name: '个人中心', expectText: /个人|保存|密码|姓名/ },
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

async function adminLogin(page) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle', timeout: 60000 })
  await page.getByPlaceholder('请输入用户名').fill(ADMIN_USER)
  await page.getByPlaceholder('请输入密码').fill(ADMIN_PASS)
  await page.locator('button.login-button').click()
  await page.waitForURL(/dashboard|device/, { timeout: 30000 })
}

async function getSidebarMenus(page) {
  await page.waitForTimeout(800)
  const items = await page.locator('.ant-menu-root .ant-menu-title-content').allTextContents()
  return items.map((t) => t.trim()).filter(Boolean)
}

async function verifyPage(page, { path, name, expectText }) {
  const result = { path, name, ok: false, url: '', error: '', menus: [] }
  try {
    await page.goto(`${BASE}${path}`, { waitUntil: 'networkidle', timeout: 60000 })
    result.url = page.url()

    if (/\/403/.test(result.url)) {
      result.error = '403 forbidden'
      return result
    }

    const body = await page.locator('body').innerText()
    if (/403|无权限访问/.test(body) && !expectText.test(body)) {
      result.error = '403 page content'
      return result
    }

    if (!expectText.test(body)) {
      result.error = `expected text not found: ${expectText}`
    } else {
      result.ok = true
    }

    const safeName = name.replace(/[^\w\u4e00-\u9fa5]+/g, '_')
    await page.screenshot({ path: join(shotDir, `admin-${safeName}.png`), fullPage: false })
    result.menus = await getSidebarMenus(page)
  } catch (err) {
    result.error = err.message
  }
  return result
}

async function verifyLoginPage(page) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle', timeout: 60000 })
  const body = await page.locator('body').innerText()
  const ok = /登录/.test(body) && /用户名/.test(body)
  await page.screenshot({ path: join(shotDir, 'login-page.png'), fullPage: false })
  return { path: '/login', name: '登录页', ok, error: ok ? '' : 'login UI missing' }
}

async function main() {
  const report = {
    verifiedAt: new Date().toISOString(),
    baseUrl: BASE,
    admin: { login: false, sidebarMenus: [], pages: [] },
    notes: [],
  }

  const browser = await launchBrowser()
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 } })
  const page = await context.newPage()

  try {
    report.admin.pages.push(await verifyLoginPage(page))

    log('Admin login...')
    await adminLogin(page)
    report.admin.login = true
    await page.screenshot({ path: join(shotDir, 'admin-dashboard-after-login.png'), fullPage: false })
    report.admin.sidebarMenus = await getSidebarMenus(page)
    log(`Sidebar menus: ${report.admin.sidebarMenus.join(' | ')}`)

    for (const p of ADMIN_PAGES) {
      log(`Verify: ${p.name} (${p.path})`)
      const r = await verifyPage(page, p)
      report.admin.pages.push(r)
      log(`  => ${r.ok ? 'PASS' : 'FAIL'} ${r.error || r.url}`)
    }

    // Header: language + user menu
    await page.goto(`${BASE}/dashboard`, { waitUntil: 'networkidle' })
    const headerText = await page.locator('.ant-layout-header, header').first().innerText().catch(() => '')
    report.admin.header = {
      hasLanguage: /简体中文|English/.test(headerText),
      hasUser: /小智|admin|个人中心/.test(headerText) || /小智|admin/.test(await page.locator('body').innerText()),
    }

    // Floating chat button
    const floatChat = await page.locator('.floating-chat, [class*="floating"], .chat-fab').count()
    report.admin.floatingChatVisible = floatChat > 0 || (await page.locator('body').innerText()).includes('聊天')

    const passed = report.admin.pages.filter((p) => p.ok).length
    const total = report.admin.pages.length
    report.summary = {
      adminLogin: report.admin.login,
      pagesPassed: passed,
      pagesTotal: total,
      allPassed: report.admin.login && passed === total,
    }

    if (!report.summary.allPassed) {
      report.notes.push('部分页面未通过文案检测，请查看 screenshots 与 error 字段')
    }
  } finally {
    await browser.close()
  }

  const reportPath = join(logDir, 'browser-verify-report.json')
  writeFileSync(reportPath, JSON.stringify(report, null, 2), 'utf8')
  log(`Report: ${reportPath}`)
  log(`Summary: login=${report.summary?.adminLogin} pages=${report.summary?.pagesPassed}/${report.summary?.pagesTotal}`)

  process.exit(report.summary?.allPassed ? 0 : 1)
}

main().catch((e) => {
  console.error(e)
  process.exit(1)
})
