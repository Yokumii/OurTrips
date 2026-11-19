import { and, asc, desc, eq } from 'drizzle-orm'
import { Hono } from 'hono'
import { slugify } from '../../shared/geo.ts'
import {
  createInviteSchema,
  createSpaceSchema,
  updateSpaceSchema,
  type BillDTO,
  type CostInfo,
  type MediaDTO,
  type MomentDTO,
  type PlaceDTO,
  type SpaceMemberDTO,
  type SpaceSnapshotDTO,
  type StationPoint,
} from '../../shared/types.ts'
import {
  bills,
  media,
  moments,
  places,
  spaceInvites,
  spaceMembers,
  spaces,
  trips,
  users,
} from '../db/schema.ts'
import type { AppEnv } from '../env.ts'
import { requireAuth, requireSpaceAdmin, requireSpaceMember } from '../middleware/auth.ts'
import { generateId, generateInviteCode } from '../services/crypto.ts'
import { seedDemoTrips } from '../services/demo.ts'
import { buildTripDTO, loadRoutesForTrips, syncMissingRoutes } from '../services/routes.ts'
import { listUserSpaces } from './auth.ts'

export const spaceRoutes = new Hono<AppEnv>()

spaceRoutes.use('*', requireAuth)

spaceRoutes.get('/', async (c) => {
  const user = c.get('user')!
  const userSpaces = await listUserSpaces(c.get('db'), user.id)
  return c.json({ spaces: userSpaces })
})

spaceRoutes.post('/', async (c) => {
  const user = c.get('user')!
  const body = await c.req.json().catch(() => null)
  const parsed = createSpaceSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '参数有误' }, 400)
  }

  const db = c.get('db')
  const now = new Date().toISOString()
  const spaceId = generateId('spc')
  const slug = slugify(parsed.data.name, 'org')

  await db.insert(spaces).values({
    id: spaceId,
    slug,
    name: parsed.data.name,
    type: 'organization',
    description: parsed.data.description,
    createdBy: user.id,
    createdAt: now,
  })
  await db.insert(spaceMembers).values({
    spaceId,
    userId: user.id,
    role: 'owner',
    joinedAt: now,
  })

  const userSpaces = await listUserSpaces(db, user.id)
  return c.json(
    {
      space: userSpaces.find((s) => s.id === spaceId),
      spaces: userSpaces,
    },
    201,
  )
})

spaceRoutes.get('/:slug/snapshot', requireSpaceMember, async (c) => {
  const space = c.get('space')!
  const db = c.get('db')

  const [memberRows, placeRows, tripRows, momentRows, mediaRows, billRows] = await Promise.all([
    db
      .select({
        userId: users.id,
        name: users.name,
        email: users.email,
        avatarColor: users.avatarColor,
        role: spaceMembers.role,
        joinedAt: spaceMembers.joinedAt,
      })
      .from(spaceMembers)
      .innerJoin(users, eq(spaceMembers.userId, users.id))
      .where(eq(spaceMembers.spaceId, space.id))
      .orderBy(asc(spaceMembers.joinedAt)),
    db.select().from(places).where(eq(places.spaceId, space.id)).orderBy(asc(places.name)),
    db
      .select()
      .from(trips)
      .where(eq(trips.spaceId, space.id))
      .orderBy(desc(trips.startDate)),
    db
      .select({
        moment: moments,
        authorName: users.name,
        authorAvatarColor: users.avatarColor,
      })
      .from(moments)
      .innerJoin(users, eq(moments.authorId, users.id))
      .where(eq(moments.spaceId, space.id))
      .orderBy(asc(moments.occurredAt)),
    db
      .select()
      .from(media)
      .where(eq(media.spaceId, space.id))
      .orderBy(asc(media.sortOrder), asc(media.createdAt)),
    db
      .select({
        bill: bills,
        authorName: users.name,
        authorAvatarColor: users.avatarColor,
      })
      .from(bills)
      .innerJoin(users, eq(bills.authorId, users.id))
      .where(eq(bills.spaceId, space.id))
      .orderBy(asc(bills.occurredAt)),
  ])

  const members: SpaceMemberDTO[] = memberRows

  const placeDTOs: PlaceDTO[] = placeRows.map((p) => ({
    id: p.id,
    spaceId: p.spaceId,
    name: p.name,
    latitude: p.latitude,
    longitude: p.longitude,
    kind: p.kind,
    province: p.province,
    city: p.city,
    district: p.district,
    note: p.note,
    station: p.stationJson ? (JSON.parse(p.stationJson) as StationPoint) : null,
    createdBy: p.createdBy,
    updatedAt: p.updatedAt,
  }))
  const placesById = new Map(placeDTOs.map((p) => [p.id, p]))

  const mediaByMoment = new Map<string, MediaDTO[]>()
  for (const m of mediaRows) {
    if (!m.momentId) continue
    const list = mediaByMoment.get(m.momentId) ?? []
    list.push({
      id: m.id,
      momentId: m.momentId,
      url: `/api/spaces/${encodeURIComponent(space.slug)}/media/${m.id}`,
      thumbUrl: `/api/spaces/${encodeURIComponent(space.slug)}/media/${m.id}?variant=thumb`,
      mimeType: m.mimeType,
      width: m.width,
      height: m.height,
      sortOrder: m.sortOrder,
    })
    mediaByMoment.set(m.momentId, list)
  }

  const momentDTOs: MomentDTO[] = momentRows.map(({ moment, authorName, authorAvatarColor }) => ({
    id: moment.id,
    spaceId: moment.spaceId,
    tripId: moment.tripId,
    placeId: moment.placeId,
    authorId: moment.authorId,
    authorName,
    authorAvatarColor,
    kind: moment.kind,
    occurredAt: moment.occurredAt,
    dateKey: moment.dateKey,
    text: moment.text,
    cost: moment.costJson ? (JSON.parse(moment.costJson) as CostInfo) : null,
    media: mediaByMoment.get(moment.id) ?? [],
    createdAt: moment.createdAt,
    updatedAt: moment.updatedAt,
  }))

  const routeCache = await loadRoutesForTrips(db, tripRows, momentDTOs, placesById)
  const tripDTOs = tripRows.map((t) => buildTripDTO(t, momentDTOs, placesById, routeCache))

  const billDTOs: BillDTO[] = billRows.map(({ bill, authorName, authorAvatarColor }) => ({
    id: bill.id,
    spaceId: bill.spaceId,
    tripId: bill.tripId,
    momentId: bill.momentId,
    authorId: bill.authorId,
    authorName,
    authorAvatarColor,
    occurredAt: bill.occurredAt,
    dateKey: bill.dateKey,
    kind: bill.kind,
    amount: bill.amount,
    currency: bill.currency,
    category: bill.category,
    note: bill.note,
  }))

  const effectiveMapboxToken = space.mapboxToken || c.env.MAPBOX_TOKEN || ''

  const snapshot: SpaceSnapshotDTO = {
    space: {
      id: space.id,
      slug: space.slug,
      name: space.name,
      type: space.type,
      description: space.description,
      role: space.role,
      memberCount: members.length,
      hasMapboxToken: Boolean(space.mapboxToken),
      mapboxToken: space.role === 'owner' || space.role === 'admin' ? space.mapboxToken : undefined,
      createdAt: space.createdAt,
    },
    effectiveMapboxToken,
    members,
    places: placeDTOs,
    trips: tripDTOs,
    moments: momentDTOs,
    bills: billDTOs,
  }

  return c.json(snapshot)
})

spaceRoutes.patch('/:slug', requireSpaceMember, requireSpaceAdmin, async (c) => {
  const space = c.get('space')!
  const body = await c.req.json().catch(() => null)
  const parsed = updateSpaceSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '参数有误' }, 400)
  }

  const db = c.get('db')
  const updates: Partial<typeof spaces.$inferInsert> = {}
  if (parsed.data.name !== undefined) updates.name = parsed.data.name
  if (parsed.data.description !== undefined) updates.description = parsed.data.description
  if (parsed.data.mapboxToken !== undefined) {
    updates.mapboxToken = parsed.data.mapboxToken || null
  }

  if (Object.keys(updates).length > 0) {
    await db.update(spaces).set(updates).where(eq(spaces.id, space.id))
  }

  const userSpaces = await listUserSpaces(db, c.get('user')!.id)
  return c.json({ spaces: userSpaces })
})

spaceRoutes.get('/:slug/invites', requireSpaceMember, requireSpaceAdmin, async (c) => {
  const space = c.get('space')!
  const db = c.get('db')
  const list = await db
    .select()
    .from(spaceInvites)
    .where(eq(spaceInvites.spaceId, space.id))
    .orderBy(desc(spaceInvites.createdAt))
  return c.json({ invites: list })
})

spaceRoutes.post('/:slug/invites', requireSpaceMember, requireSpaceAdmin, async (c) => {
  const space = c.get('space')!
  if (space.type !== 'organization') {
    return c.json({ error: '个人空间不支持邀请其他成员，请新建组织空间' }, 400)
  }

  const body = await c.req.json().catch(() => ({}))
  const parsed = createInviteSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '参数有误' }, 400)
  }

  const db = c.get('db')
  const now = new Date()
  const expiresAt = parsed.data.expiresInDays
    ? new Date(now.getTime() + parsed.data.expiresInDays * 86_400_000).toISOString()
    : null

  const invite = {
    id: generateId('inv'),
    spaceId: space.id,
    code: generateInviteCode(8),
    role: parsed.data.role,
    maxUses: parsed.data.maxUses ?? null,
    usedCount: 0,
    expiresAt,
    createdBy: c.get('user')!.id,
    createdAt: now.toISOString(),
  }

  await db.insert(spaceInvites).values(invite)
  return c.json({ invite }, 201)
})

spaceRoutes.delete('/:slug/invites/:inviteId', requireSpaceMember, requireSpaceAdmin, async (c) => {
  const space = c.get('space')!
  const inviteId = c.req.param('inviteId')
  const db = c.get('db')
  await db
    .delete(spaceInvites)
    .where(and(eq(spaceInvites.id, inviteId), eq(spaceInvites.spaceId, space.id)))
  return c.json({ ok: true })
})

spaceRoutes.delete('/:slug/members/:userId', requireSpaceMember, requireSpaceAdmin, async (c) => {
  const space = c.get('space')!
  const targetUserId = c.req.param('userId')
  const db = c.get('db')
  const target = await db
    .select()
    .from(spaceMembers)
    .where(and(eq(spaceMembers.spaceId, space.id), eq(spaceMembers.userId, targetUserId)))
    .limit(1)

  if (!target[0]) {
    return c.json({ error: '成员不存在' }, 404)
  }
  if (target[0].role === 'owner') {
    return c.json({ error: '不能移除空间创建者' }, 400)
  }
  await db
    .delete(spaceMembers)
    .where(and(eq(spaceMembers.spaceId, space.id), eq(spaceMembers.userId, targetUserId)))
  return c.json({ ok: true })
})

spaceRoutes.post('/:slug/seed-demo', requireSpaceMember, async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const db = c.get('db')
  const result = await seedDemoTrips(db, c.env.BUCKET, space.id, user.id)

  // Attempt background route calculation for seeded trips
  const [placeRows, tripRows, momentRows] = await Promise.all([
    db.select().from(places).where(eq(places.spaceId, space.id)),
    db.select().from(trips).where(eq(trips.spaceId, space.id)),
    db
      .select({
        moment: moments,
        authorName: users.name,
        authorAvatarColor: users.avatarColor,
      })
      .from(moments)
      .innerJoin(users, eq(moments.authorId, users.id))
      .where(eq(moments.spaceId, space.id)),
  ])
  const placesById = new Map<string, PlaceDTO>(
    placeRows.map((p) => [
      p.id,
      {
        ...p,
        station: p.stationJson ? (JSON.parse(p.stationJson) as StationPoint) : null,
      },
    ]),
  )
  const momentDTOs: MomentDTO[] = momentRows.map(({ moment, authorName, authorAvatarColor }) => ({
    ...moment,
    authorName,
    authorAvatarColor,
    cost: null,
    media: [],
  }))
  try {
    c.executionCtx.waitUntil(syncMissingRoutes(db, tripRows, momentDTOs, placesById, 6))
  } catch {
    // No ExecutionContext in unit test runtime
  }

  return c.json({ ok: true, ...result }, 201)
})
