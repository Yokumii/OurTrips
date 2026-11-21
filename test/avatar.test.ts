import { DatabaseSync } from 'node:sqlite'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { extractQQNumber, getQQAvatarProxyPath } from '../src/shared/avatar.ts'
import type { WorkerEnv } from '../src/worker/env.ts'
import { createApp } from '../src/worker/index.ts'

function createTestEnv(): WorkerEnv {
  const sqlite = new DatabaseSync(':memory:')
  sqlite.exec('PRAGMA foreign_keys = ON;')

  const makeStmt = (sql: string, bound: unknown[] = []): D1PreparedStatement => {
    const runRaw = () => sqlite.prepare(sql).all(...(bound as never[]))
    const execRaw = () => sqlite.prepare(sql).run(...(bound as never[]))
    return {
      bind(...values: unknown[]) {
        return makeStmt(
          sql,
          values.map((v) => (v === undefined ? null : v)),
        )
      },
      async first<T = unknown>(col?: string): Promise<T | null> {
        const rows = runRaw() as Record<string, unknown>[]
        if (!rows[0]) return null
        return (col ? rows[0][col] : rows[0]) as T
      },
      async all<T = unknown>() {
        const results = runRaw() as T[]
        return {
          results,
          success: true,
          meta: {
            duration: 0,
            size_after: 0,
            rows_read: results.length,
            rows_written: 0,
            last_row_id: 0,
            changed_db: false,
            changes: 0,
          },
        }
      },
      async raw<T = unknown[]>() {
        const rows = runRaw() as Record<string, unknown>[]
        return rows.map((r) => Object.values(r)) as T
      },
      async run() {
        const info = execRaw()
        return {
          results: [],
          success: true,
          meta: {
            duration: 0,
            size_after: 0,
            rows_read: 0,
            rows_written: Number(info.changes ?? 0),
            last_row_id: Number(info.lastInsertRowid ?? 0),
            changed_db: Number(info.changes ?? 0) > 0,
            changes: Number(info.changes ?? 0),
          },
        }
      },
    } as unknown as D1PreparedStatement
  }

  return {
    DB: {
      prepare(sql: string) {
        return makeStmt(sql)
      },
      async batch(statements: D1PreparedStatement[]) {
        return Promise.all(statements.map((s) => s.run()))
      },
      async exec(sql: string) {
        sqlite.exec(sql)
        return { count: 1, duration: 0 }
      },
    } as unknown as D1Database,
    BUCKET: {} as unknown as R2Bucket,
    ALLOW_REGISTRATION: 'true',
  }
}

describe('QQ email avatar resolution', () => {
  it('extracts valid numeric QQ numbers and ignores aliases/non-QQ emails', () => {
    expect(extractQQNumber('123456@qq.com')).toBe('123456')
    expect(extractQQNumber('  987654321@QQ.COM ')).toBe('987654321')
    expect(extractQQNumber('10000@qq.com')).toBe('10000')
    expect(extractQQNumber('012345@qq.com')).toBeNull()
    expect(extractQQNumber('1234@qq.com')).toBeNull()
    expect(extractQQNumber('alice@qq.com')).toBeNull()
    expect(extractQQNumber('123456@foxmail.com')).toBeNull()
    expect(extractQQNumber('alice@gmail.com')).toBeNull()
    expect(extractQQNumber(null)).toBeNull()
    expect(extractQQNumber('')).toBeNull()

    expect(getQQAvatarProxyPath('123456@qq.com')).toBe('/api/avatar/qq/123456')
    expect(getQQAvatarProxyPath('alice@gmail.com')).toBeNull()
  })
})

describe('GET /api/avatar/qq/:qq', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('requires auth, validates QQ format, and proxies with 7-day cache headers', async () => {
    const app = createApp()
    const env = createTestEnv()
    const req = (path: string, init?: RequestInit) =>
      app.fetch(new Request(`http://localhost${path}`, init), env)

    // Unauthenticated request rejected
    expect((await req('/api/avatar/qq/123456')).status).toBe(401)

    // Register a user with QQ email (bearer mode)
    const regRes = await req('/api/auth/register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Auth-Mode': 'bearer' },
      body: JSON.stringify({
        email: '12345678@qq.com',
        password: 'password123',
        name: '阿明',
      }),
    })
    expect(regRes.status).toBe(201)
    const { token } = (await regRes.json()) as { token: string }
    const auth = { Authorization: `Bearer ${token}` }

    // Invalid QQ number rejected
    expect((await req('/api/avatar/qq/notanumber', { headers: auth })).status).toBe(400)
    expect((await req('/api/avatar/qq/012345', { headers: auth })).status).toBe(400)

    // Mock upstream qlogo.cn response
    const fakeJpeg = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10])
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(fakeJpeg, {
        status: 200,
        headers: { 'Content-Type': 'image/jpeg' },
      }),
    )

    const avatarRes = await req('/api/avatar/qq/12345678', { headers: auth })
    expect(avatarRes.status).toBe(200)
    expect(avatarRes.headers.get('Content-Type')).toBe('image/jpeg')
    expect(avatarRes.headers.get('Cache-Control')).toContain('max-age=604800')
    expect(avatarRes.headers.get('X-Content-Type-Options')).toBe('nosniff')
    expect(new Uint8Array(await avatarRes.arrayBuffer())).toEqual(fakeJpeg)
    expect(fetchSpy).toHaveBeenCalledWith(
      'https://q1.qlogo.cn/g?b=qq&nk=12345678&s=640',
      expect.objectContaining({ headers: { Accept: 'image/*' } }),
    )
  })
})
