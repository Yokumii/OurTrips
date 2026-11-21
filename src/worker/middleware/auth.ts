import { and, eq } from 'drizzle-orm'
import { getCookie, setCookie, deleteCookie } from 'hono/cookie'
import { createMiddleware } from 'hono/factory'
import type { Context } from 'hono'
import { sessions, spaceMembers, spaces, users } from '../db/schema.ts'
import type { AppEnv } from '../env.ts'
import { generateToken, sha256Hex } from '../services/crypto.ts'

export const SESSION_COOKIE = 'ourtrips_session'
const SESSION_TTL_MS = 30 * 24 * 60 * 60 * 1000 // 30 days
const SESSION_RENEW_THRESHOLD_MS = 15 * 24 * 60 * 60 * 1000 // renew when < 15 days left

export function wantsBearerAuth(c: Context<AppEnv>): boolean {
  return (c.req.header('x-auth-mode') ?? '').trim().toLowerCase() === 'bearer'
}

function extractSessionToken(c: Context<AppEnv>): { token: string; source: 'bearer' | 'cookie' } | null {
  const authHeader = c.req.header('authorization')
  if (authHeader) {
    const match = /^Bearer\s+(\S+)$/i.exec(authHeader.trim())
    if (match?.[1]) {
      return { token: match[1], source: 'bearer' }
    }
  }
  const cookieToken = getCookie(c, SESSION_COOKIE)
  if (cookieToken) {
    return { token: cookieToken, source: 'cookie' }
  }
  return null
}

function setSessionCookie(c: Context<AppEnv>, rawToken: string): void {
  const isSecure = new URL(c.req.url).protocol === 'https:'
  setCookie(c, SESSION_COOKIE, rawToken, {
    httpOnly: true,
    sameSite: 'Lax',
    secure: isSecure,
    path: '/',
    maxAge: Math.floor(SESSION_TTL_MS / 1000),
  })
}

export async function createSession(
  c: Context<AppEnv>,
  userId: string,
): Promise<{ token: string; expiresAt: string }> {
  const db = c.get('db')
  const rawToken = generateToken()
  const tokenHash = await sha256Hex(rawToken)
  const now = new Date()
  const expires = new Date(now.getTime() + SESSION_TTL_MS)
  const expiresAt = expires.toISOString()

  await db.insert(sessions).values({
    tokenHash,
    userId,
    createdAt: now.toISOString(),
    expiresAt,
  })

  if (!wantsBearerAuth(c)) {
    setSessionCookie(c, rawToken)
  }

  return { token: rawToken, expiresAt }
}

export async function clearSession(c: Context<AppEnv>): Promise<void> {
  const extracted = extractSessionToken(c)
  if (extracted) {
    const db = c.get('db')
    const tokenHash = await sha256Hex(extracted.token)
    await db.delete(sessions).where(eq(sessions.tokenHash, tokenHash))
  }
  if (getCookie(c, SESSION_COOKIE)) {
    deleteCookie(c, SESSION_COOKIE, { path: '/' })
  }
}

export const attachUser = createMiddleware<AppEnv>(async (c, next) => {
  const extracted = extractSessionToken(c)
  if (!extracted) {
    c.set('user', null)
    return next()
  }

  const db = c.get('db')
  const tokenHash = await sha256Hex(extracted.token)
  const rows = await db
    .select({
      expiresAt: sessions.expiresAt,
      id: users.id,
      email: users.email,
      name: users.name,
      avatarColor: users.avatarColor,
      createdAt: users.createdAt,
    })
    .from(sessions)
    .innerJoin(users, eq(sessions.userId, users.id))
    .where(eq(sessions.tokenHash, tokenHash))
    .limit(1)

  const row = rows[0]
  const nowMs = Date.now()
  const expiresMs = row ? Date.parse(row.expiresAt) : 0
  if (!row || expiresMs < nowMs) {
    if (row) {
      await db.delete(sessions).where(eq(sessions.tokenHash, tokenHash))
    }
    c.set('user', null)
    return next()
  }

  // Sliding renewal: extend session when less than half TTL remains
  if (expiresMs - nowMs < SESSION_RENEW_THRESHOLD_MS) {
    const newExpiresAt = new Date(nowMs + SESSION_TTL_MS).toISOString()
    await db
      .update(sessions)
      .set({ expiresAt: newExpiresAt })
      .where(eq(sessions.tokenHash, tokenHash))
    if (extracted.source === 'cookie') {
      setSessionCookie(c, extracted.token)
    }
  }

  c.set('user', {
    id: row.id,
    email: row.email,
    name: row.name,
    avatarColor: row.avatarColor,
    createdAt: row.createdAt,
  })
  return next()
})

export const requireAuth = createMiddleware<AppEnv>(async (c, next) => {
  if (!c.get('user')) {
    return c.json({ error: '请先登录' }, 401)
  }
  return next()
})

export const requireSpaceMember = createMiddleware<AppEnv>(async (c, next) => {
  const user = c.get('user')
  if (!user) {
    return c.json({ error: '请先登录' }, 401)
  }
  const slug = c.req.param('slug')
  if (!slug) {
    return c.json({ error: '缺少空间标识' }, 400)
  }

  const db = c.get('db')
  const rows = await db
    .select({
      id: spaces.id,
      slug: spaces.slug,
      name: spaces.name,
      type: spaces.type,
      description: spaces.description,
      mapboxToken: spaces.mapboxToken,
      createdBy: spaces.createdBy,
      createdAt: spaces.createdAt,
      role: spaceMembers.role,
    })
    .from(spaces)
    .innerJoin(
      spaceMembers,
      and(eq(spaceMembers.spaceId, spaces.id), eq(spaceMembers.userId, user.id)),
    )
    .where(eq(spaces.slug, slug))
    .limit(1)

  const space = rows[0]
  if (!space) {
    return c.json({ error: '无权访问该空间或空间不存在' }, 403)
  }

  c.set('space', space)
  return next()
})

export const requireSpaceAdmin = createMiddleware<AppEnv>(async (c, next) => {
  const space = c.get('space')
  if (!space || (space.role !== 'owner' && space.role !== 'admin')) {
    return c.json({ error: '需要管理员权限' }, 403)
  }
  return next()
})
