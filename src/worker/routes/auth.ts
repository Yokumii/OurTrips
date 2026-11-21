import { and, count, eq, sql } from 'drizzle-orm'
import { Hono } from 'hono'
import { AVATAR_COLORS, slugify } from '../../shared/geo.ts'
import { loginSchema, registerSchema } from '../../shared/types.ts'
import { spaceInvites, spaceMembers, spaces, users } from '../db/schema.ts'
import type { AppEnv } from '../env.ts'
import { clearSession, createSession, requireAuth, wantsBearerAuth } from '../middleware/auth.ts'
import { generateId, hashPassword, verifyPassword } from '../services/crypto.ts'

export const authRoutes = new Hono<AppEnv>()

authRoutes.get('/me', async (c) => {
  const user = c.get('user')
  const db = c.get('db')
  const [{ total }] = await db.select({ total: count() }).from(users)
  const allowRegistration =
    total === 0 || (c.env.ALLOW_REGISTRATION ?? 'true').toLowerCase() !== 'invite_only'

  if (!user) {
    return c.json({
      user: null,
      spaces: [],
      allowRegistration,
      hasUsers: total > 0,
      hasGlobalMapboxToken: Boolean(c.env.MAPBOX_TOKEN),
    })
  }

  const userSpaces = await listUserSpaces(db, user.id)
  return c.json({
    user,
    spaces: userSpaces,
    allowRegistration,
    hasUsers: total > 0,
    hasGlobalMapboxToken: Boolean(c.env.MAPBOX_TOKEN),
  })
})

export async function listUserSpaces(db: AppEnv['Variables']['db'], userId: string) {
  const rows = await db
    .select({
      id: spaces.id,
      slug: spaces.slug,
      name: spaces.name,
      type: spaces.type,
      description: spaces.description,
      mapboxToken: spaces.mapboxToken,
      createdAt: spaces.createdAt,
      role: spaceMembers.role,
    })
    .from(spaceMembers)
    .innerJoin(spaces, eq(spaceMembers.spaceId, spaces.id))
    .where(eq(spaceMembers.userId, userId))

  const result = []
  for (const row of rows) {
    const [{ memberCount }] = await db
      .select({ memberCount: count() })
      .from(spaceMembers)
      .where(eq(spaceMembers.spaceId, row.id))
    result.push({
      id: row.id,
      slug: row.slug,
      name: row.name,
      type: row.type,
      description: row.description,
      role: row.role,
      memberCount: Number(memberCount),
      hasMapboxToken: Boolean(row.mapboxToken),
      mapboxToken: row.role === 'owner' || row.role === 'admin' ? row.mapboxToken : undefined,
      createdAt: row.createdAt,
    })
  }
  return result.sort((a, b) => {
    if (a.type !== b.type) return a.type === 'personal' ? -1 : 1
    return a.createdAt.localeCompare(b.createdAt)
  })
}

async function findValidInvite(db: AppEnv['Variables']['db'], code: string) {
  const rows = await db
    .select({
      invite: spaceInvites,
      spaceName: spaces.name,
      spaceSlug: spaces.slug,
      spaceDescription: spaces.description,
    })
    .from(spaceInvites)
    .innerJoin(spaces, eq(spaceInvites.spaceId, spaces.id))
    .where(eq(spaceInvites.code, code.trim().toUpperCase()))
    .limit(1)

  const found = rows[0]
  if (!found) return { error: '邀请码无效或已失效' as const }
  if (found.invite.expiresAt && Date.parse(found.invite.expiresAt) < Date.now()) {
    return { error: '该邀请链接已过期' as const }
  }
  if (found.invite.maxUses !== null && found.invite.usedCount >= found.invite.maxUses) {
    return { error: '该邀请链接已达使用上限' as const }
  }
  return { found }
}

authRoutes.post('/register', async (c) => {
  const body = await c.req.json().catch(() => null)
  const parsed = registerSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '参数有误' }, 400)
  }

  const db = c.get('db')
  const [{ total }] = await db.select({ total: count() }).from(users)
  const inviteOnly =
    total > 0 && (c.env.ALLOW_REGISTRATION ?? 'true').toLowerCase() === 'invite_only'

  let inviteTarget: Awaited<ReturnType<typeof findValidInvite>>['found'] | undefined
  if (parsed.data.inviteCode) {
    const check = await findValidInvite(db, parsed.data.inviteCode)
    if ('error' in check) {
      return c.json({ error: check.error }, 400)
    }
    inviteTarget = check.found
  } else if (inviteOnly) {
    return c.json({ error: '当前站点仅限受邀注册，请通过组织邀请链接加入' }, 403)
  }

  const email = parsed.data.email.trim().toLowerCase()
  const existing = await db.select({ id: users.id }).from(users).where(eq(users.email, email)).limit(1)
  if (existing.length > 0) {
    return c.json({ error: '该邮箱已被注册，请直接登录' }, 409)
  }

  const now = new Date().toISOString()
  const userId = generateId('usr')
  const avatarColor = AVATAR_COLORS[Math.floor(Math.random() * AVATAR_COLORS.length)]!
  const passwordHash = await hashPassword(parsed.data.password)

  await db.insert(users).values({
    id: userId,
    email,
    name: parsed.data.name,
    avatarColor,
    passwordHash,
    createdAt: now,
  })

  // Create default personal space for every new user
  const personalSpaceId = generateId('spc')
  const personalSlug = slugify(parsed.data.name, 'me')
  await db.insert(spaces).values({
    id: personalSpaceId,
    slug: personalSlug,
    name: `${parsed.data.name}的旅行`,
    type: 'personal',
    description: '个人私密旅行记录空间',
    createdBy: userId,
    createdAt: now,
  })
  await db.insert(spaceMembers).values({
    spaceId: personalSpaceId,
    userId,
    role: 'owner',
    joinedAt: now,
  })

  // If registered via invite link, join the invited organization too
  let joinedSpaceSlug = personalSlug
  if (inviteTarget) {
    await db.insert(spaceMembers).values({
      spaceId: inviteTarget.invite.spaceId,
      userId,
      role: inviteTarget.invite.role,
      joinedAt: now,
    })
    await db
      .update(spaceInvites)
      .set({ usedCount: sql`${spaceInvites.usedCount} + 1` })
      .where(eq(spaceInvites.id, inviteTarget.invite.id))
    joinedSpaceSlug = inviteTarget.spaceSlug
  }

  const session = await createSession(c, userId)
  const userSpaces = await listUserSpaces(db, userId)
  return c.json(
    {
      user: { id: userId, email, name: parsed.data.name, avatarColor, createdAt: now },
      spaces: userSpaces,
      defaultSpaceSlug: joinedSpaceSlug,
      ...(wantsBearerAuth(c) && { token: session.token, expiresAt: session.expiresAt }),
    },
    201,
  )
})

authRoutes.post('/login', async (c) => {
  const body = await c.req.json().catch(() => null)
  const parsed = loginSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '参数有误' }, 400)
  }

  const db = c.get('db')
  const email = parsed.data.email.trim().toLowerCase()
  const rows = await db.select().from(users).where(eq(users.email, email)).limit(1)
  const user = rows[0]
  if (!user) {
    return c.json({ error: '邮箱或密码不正确' }, 401)
  }

  const valid = await verifyPassword(parsed.data.password, user.passwordHash)
  if (!valid) {
    return c.json({ error: '邮箱或密码不正确' }, 401)
  }

  const session = await createSession(c, user.id)
  const userSpaces = await listUserSpaces(db, user.id)
  return c.json({
    user: {
      id: user.id,
      email: user.email,
      name: user.name,
      avatarColor: user.avatarColor,
      createdAt: user.createdAt,
    },
    spaces: userSpaces,
    ...(wantsBearerAuth(c) && { token: session.token, expiresAt: session.expiresAt }),
  })
})

authRoutes.post('/logout', async (c) => {
  await clearSession(c)
  return c.json({ ok: true })
})

authRoutes.get('/invites/:code', async (c) => {
  const code = c.req.param('code')
  const db = c.get('db')
  const check = await findValidInvite(db, code)
  if ('error' in check) {
    return c.json({ error: check.error }, 404)
  }
  const { found } = check
  return c.json({
    code: found.invite.code,
    role: found.invite.role,
    spaceName: found.spaceName,
    spaceSlug: found.spaceSlug,
    spaceDescription: found.spaceDescription,
  })
})

authRoutes.post('/invites/:code/accept', requireAuth, async (c) => {
  const user = c.get('user')!
  const code = c.req.param('code')
  const db = c.get('db')
  const check = await findValidInvite(db, code)
  if ('error' in check) {
    return c.json({ error: check.error }, 400)
  }

  const { found } = check
  const existing = await db
    .select()
    .from(spaceMembers)
    .where(and(eq(spaceMembers.spaceId, found.invite.spaceId), eq(spaceMembers.userId, user.id)))
    .limit(1)

  if (existing.length === 0) {
    await db.insert(spaceMembers).values({
      spaceId: found.invite.spaceId,
      userId: user.id,
      role: found.invite.role,
      joinedAt: new Date().toISOString(),
    })
    await db
      .update(spaceInvites)
      .set({ usedCount: sql`${spaceInvites.usedCount} + 1` })
      .where(eq(spaceInvites.id, found.invite.id))
  }

  const userSpaces = await listUserSpaces(db, user.id)
  return c.json({ spaceSlug: found.spaceSlug, spaces: userSpaces })
})
