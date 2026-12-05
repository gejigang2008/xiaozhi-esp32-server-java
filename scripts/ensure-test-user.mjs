/**
 * Ensure browser test user exists (普通用户, authRoleId=2).
 * Run: node scripts/ensure-test-user.mjs
 */
import mysql from 'mysql2/promise'
import crypto from 'crypto'

const USERNAME = process.env.XIAOZHI_TEST_USER || 'browser_test'
const PASSWORD = process.env.XIAOZHI_TEST_PASS || '123456'
const EMAIL = `${USERNAME}@example.com`

const DB = {
  host: process.env.MYSQL_HOST || 'localhost',
  port: Number(process.env.MYSQL_PORT || 3306),
  user: process.env.MYSQL_USER || 'xiaozhi',
  password: process.env.MYSQL_PASSWORD || '123456',
  database: process.env.MYSQL_DATABASE || 'xiaozhi',
}

function encryptPassword(raw) {
  return crypto.createHash('md5').update(raw + 'joey@zhou').digest('hex')
}

async function main() {
  const conn = await mysql.createConnection(DB)
  try {
    const [rows] = await conn.execute(
      'SELECT userId, username, isAdmin, authRoleId FROM sys_user WHERE username = ?',
      [USERNAME],
    )
    const hash = encryptPassword(PASSWORD)
    if (rows.length === 0) {
      await conn.execute(
        `INSERT INTO sys_user (username, password, email, state, isAdmin, authRoleId, name, createTime, updateTime)
         VALUES (?, ?, ?, '1', '0', 2, ?, NOW(), NOW())`,
        [USERNAME, hash, EMAIL, '浏览器测试用户'],
      )
      console.log(`Created test user: ${USERNAME} / ${PASSWORD} (普通用户, authRoleId=2)`)
    } else {
      await conn.execute(
        `UPDATE sys_user SET password = ?, isAdmin = '0', authRoleId = 2, state = '1', email = ? WHERE username = ?`,
        [hash, EMAIL, USERNAME],
      )
      console.log(`Updated test user: ${USERNAME} / ${PASSWORD} (普通用户, authRoleId=2)`)
    }
  } finally {
    await conn.end()
  }
}

main().catch((e) => {
  console.error('ensure-test-user failed:', e.message)
  process.exit(1)
})
