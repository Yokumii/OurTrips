import { and, asc, eq, inArray } from 'drizzle-orm'
import { Hono, type Context } from 'hono'
import { slugify } from '../../shared/geo.ts'
import {
  billInputSchema,
  momentInputSchema,
  momentUpdateSchema,
  placeInputSchema,
  placeUpdateSchema,
  tripInputSchema,
  tripUpdateSchema,
  type MomentDTO,
  type PlaceDTO,
  type StationPoint,
} from '../../shared/types.ts'
import { bills, media, moments, places, trips, users } from '../db/schema.ts'
import type { AppEnv } from '../env.ts'
import { requireSpaceMember } from '../middleware/auth.ts'
import { generateId } from '../services/crypto.ts'
import { lookupDivision } from '../services/divisions.ts'
import { syncMissingRoutes } from '../services/routes.ts'

export const contentRoutes = new Hono<AppEnv>()

contentRoutes.use('/:slug/*', requireSpaceMember)

async function triggerRouteSync(c: Context<AppEnv>) {
  const db = c.get('db')
  const space = c.get('space')!
  const task = async () => {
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
        .where(eq(moments.spaceId, space.id))
        .orderBy(asc(moments.occurredAt)),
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
    return syncMissingRoutes(db, tripRows, momentDTOs, placesById, 8)
  }

  try {
    c.executionCtx?.waitUntil(task())
  } catch {
    // In unit tests without executionCtx, skip async waitUntil
  }
}

async function ensureTripInSpace(
  db: AppEnv['Variables']['db'],
  spaceId: string,
  tripId: string | null | undefined,
): Promise<boolean> {
  if (!tripId) return true
  const rows = await db
    .select({ id: trips.id })
    .from(trips)
    .where(and(eq(trips.id, tripId), eq(trips.spaceId, spaceId)))
    .limit(1)
  return rows.length > 0
}

async function ensurePlaceInSpace(
  db: AppEnv['Variables']['db'],
  spaceId: string,
  placeId: string | null | undefined,
): Promise<boolean> {
  if (!placeId) return true
  const rows = await db
    .select({ id: places.id })
    .from(places)
    .where(and(eq(places.id, placeId), eq(places.spaceId, spaceId)))
    .limit(1)
  return rows.length > 0
}

async function ensurePlacesInSpace(
  db: AppEnv['Variables']['db'],
  spaceId: string,
  placeIds: string[],
): Promise<boolean> {
  const unique = [...new Set(placeIds.filter(Boolean))]
  if (unique.length === 0) return true
  const rows = await db
    .select({ id: places.id })
    .from(places)
    .where(and(eq(places.spaceId, spaceId), inArray(places.id, unique)))
  return rows.length === unique.length
}

async function ensureMomentInSpace(
  db: AppEnv['Variables']['db'],
  spaceId: string,
  momentId: string | null | undefined,
): Promise<boolean> {
  if (!momentId) return true
  const rows = await db
    .select({ id: moments.id })
    .from(moments)
    .where(and(eq(moments.id, momentId), eq(moments.spaceId, spaceId)))
    .limit(1)
  return rows.length > 0
}

async function validateBindableMedia(
  db: AppEnv['Variables']['db'],
  space: NonNullable<AppEnv['Variables']['space']>,
  user: NonNullable<AppEnv['Variables']['user']>,
  mediaIds: string[],
  targetMomentId: string | null,
): Promise<{ ok: true; uniqueIds: string[] } | { ok: false; status: 400 | 403; error: string }> {
  const uniqueIds = [...new Set(mediaIds)]
  if (uniqueIds.length === 0) return { ok: true, uniqueIds: [] }

  const rows = await db
    .select({
      id: media.id,
      momentId: media.momentId,
      authorId: media.authorId,
    })
    .from(media)
    .where(and(eq(media.spaceId, space.id), inArray(media.id, uniqueIds)))

  if (rows.length !== uniqueIds.length) {
    return { ok: false, status: 400, error: '包含无效或不属于当前空间的媒体文件' }
  }

  const isAdmin = space.role === 'owner' || space.role === 'admin'
  for (const item of rows) {
    if (item.momentId !== null && item.momentId !== targetMomentId) {
      return { ok: false, status: 400, error: '媒体文件已绑定其他记录' }
    }
    if (item.momentId === null && item.authorId !== user.id && !isAdmin) {
      return { ok: false, status: 403, error: '无权绑定他人上传的未发布媒体' }
    }
  }

  return { ok: true, uniqueIds }
}

// ── Places ──────────────────────────────────────────────────────────────────

contentRoutes.post('/:slug/places', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const body = await c.req.json().catch(() => null)
  const parsed = placeInputSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '地点参数有误' }, 400)
  }

  let { province, city, district } = parsed.data
  if (!province && !city) {
    const lookedUp = await lookupDivision(parsed.data.latitude, parsed.data.longitude)
    province = lookedUp.province
    city = lookedUp.city
    district = lookedUp.district
  }

  const db = c.get('db')
  const now = new Date().toISOString()
  const id = generateId('plc')
  await db.insert(places).values({
    id,
    spaceId: space.id,
    name: parsed.data.name,
    latitude: parsed.data.latitude,
    longitude: parsed.data.longitude,
    kind: parsed.data.kind,
    province,
    city,
    district,
    note: parsed.data.note,
    stationJson: parsed.data.station ? JSON.stringify(parsed.data.station) : null,
    createdBy: user.id,
    createdAt: now,
    updatedAt: now,
  })

  return c.json(
    {
      place: {
        id,
        spaceId: space.id,
        name: parsed.data.name,
        latitude: parsed.data.latitude,
        longitude: parsed.data.longitude,
        kind: parsed.data.kind,
        province,
        city,
        district,
        note: parsed.data.note,
        station: parsed.data.station ?? null,
        createdBy: user.id,
        updatedAt: now,
      },
    },
    201,
  )
})

contentRoutes.patch('/:slug/places/:placeId', async (c) => {
  const space = c.get('space')!
  const placeId = c.req.param('placeId')
  const body = await c.req.json().catch(() => null)
  const parsed = placeUpdateSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '地点参数有误' }, 400)
  }

  const db = c.get('db')
  const existing = await db
    .select()
    .from(places)
    .where(and(eq(places.id, placeId), eq(places.spaceId, space.id)))
    .limit(1)
  if (!existing[0]) {
    return c.json({ error: '地点不存在' }, 404)
  }

  const now = new Date().toISOString()
  await db
    .update(places)
    .set({
      ...(parsed.data.name !== undefined && { name: parsed.data.name }),
      ...(parsed.data.latitude !== undefined && { latitude: parsed.data.latitude }),
      ...(parsed.data.longitude !== undefined && { longitude: parsed.data.longitude }),
      ...(parsed.data.kind !== undefined && { kind: parsed.data.kind }),
      ...(parsed.data.province !== undefined && { province: parsed.data.province }),
      ...(parsed.data.city !== undefined && { city: parsed.data.city }),
      ...(parsed.data.district !== undefined && { district: parsed.data.district }),
      ...(parsed.data.note !== undefined && { note: parsed.data.note }),
      ...(parsed.data.station !== undefined && {
        stationJson: parsed.data.station ? JSON.stringify(parsed.data.station) : null,
      }),
      updatedAt: now,
    })
    .where(and(eq(places.id, placeId), eq(places.spaceId, space.id)))

  await triggerRouteSync(c)
  return c.json({ ok: true })
})

contentRoutes.delete('/:slug/places/:placeId', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const placeId = c.req.param('placeId')
  const db = c.get('db')
  const existing = await db
    .select()
    .from(places)
    .where(and(eq(places.id, placeId), eq(places.spaceId, space.id)))
    .limit(1)
  if (!existing[0]) return c.json({ error: '地点不存在' }, 404)
  if (existing[0].createdBy !== user.id && space.role === 'member') {
    return c.json({ error: '仅创建者或管理员可删除地点' }, 403)
  }
  await db.delete(places).where(and(eq(places.id, placeId), eq(places.spaceId, space.id)))
  return c.json({ ok: true })
})

// ── Trips ───────────────────────────────────────────────────────────────────

contentRoutes.post('/:slug/trips', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const body = await c.req.json().catch(() => null)
  const parsed = tripInputSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '旅程参数有误' }, 400)
  }
  if (parsed.data.endDate < parsed.data.startDate) {
    return c.json({ error: '结束日期不能早于开始日期' }, 400)
  }

  const db = c.get('db')
  const referencedPlaceIds = [
    ...parsed.data.waypoints,
    ...parsed.data.straightLegs.flatMap((leg) => [leg.from, leg.to]),
  ]
  if (!(await ensurePlacesInSpace(db, space.id, referencedPlaceIds))) {
    return c.json({ error: '旅程引用的地点不存在或不属于当前空间' }, 400)
  }

  const now = new Date().toISOString()
  const id = generateId('trp')
  const slug = slugify(parsed.data.title, 'trip')

  await db.insert(trips).values({
    id,
    spaceId: space.id,
    slug,
    title: parsed.data.title,
    startDate: parsed.data.startDate,
    endDate: parsed.data.endDate,
    description: parsed.data.description,
    color: parsed.data.color ?? null,
    straightLegsJson: JSON.stringify(parsed.data.straightLegs),
    waypointsJson: JSON.stringify(parsed.data.waypoints),
    createdBy: user.id,
    createdAt: now,
    updatedAt: now,
  })

  await triggerRouteSync(c)
  return c.json({ id, slug }, 201)
})

contentRoutes.patch('/:slug/trips/:tripId', async (c) => {
  const space = c.get('space')!
  const tripId = c.req.param('tripId')
  const body = await c.req.json().catch(() => null)
  const parsed = tripUpdateSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '旅程参数有误' }, 400)
  }

  const db = c.get('db')
  const existing = await db
    .select()
    .from(trips)
    .where(and(eq(trips.id, tripId), eq(trips.spaceId, space.id)))
    .limit(1)
  if (!existing[0]) return c.json({ error: '旅程不存在' }, 404)

  const startDate = parsed.data.startDate ?? existing[0].startDate
  const endDate = parsed.data.endDate ?? existing[0].endDate
  if (endDate < startDate) {
    return c.json({ error: '结束日期不能早于开始日期' }, 400)
  }

  const referencedPlaceIds = [
    ...(parsed.data.waypoints ?? []),
    ...(parsed.data.straightLegs ?? []).flatMap((leg) => [leg.from, leg.to]),
  ]
  if (!(await ensurePlacesInSpace(db, space.id, referencedPlaceIds))) {
    return c.json({ error: '旅程引用的地点不存在或不属于当前空间' }, 400)
  }

  await db
    .update(trips)
    .set({
      ...(parsed.data.title !== undefined && { title: parsed.data.title }),
      startDate,
      endDate,
      ...(parsed.data.description !== undefined && { description: parsed.data.description }),
      ...(parsed.data.color !== undefined && { color: parsed.data.color }),
      ...(parsed.data.straightLegs !== undefined && {
        straightLegsJson: JSON.stringify(parsed.data.straightLegs),
      }),
      ...(parsed.data.waypoints !== undefined && {
        waypointsJson: JSON.stringify(parsed.data.waypoints),
      }),
      updatedAt: new Date().toISOString(),
    })
    .where(and(eq(trips.id, tripId), eq(trips.spaceId, space.id)))

  await triggerRouteSync(c)
  return c.json({ ok: true })
})

contentRoutes.delete('/:slug/trips/:tripId', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const tripId = c.req.param('tripId')
  const db = c.get('db')
  const existing = await db
    .select()
    .from(trips)
    .where(and(eq(trips.id, tripId), eq(trips.spaceId, space.id)))
    .limit(1)
  if (!existing[0]) return c.json({ error: '旅程不存在' }, 404)
  if (existing[0].createdBy !== user.id && space.role === 'member') {
    return c.json({ error: '仅创建者或管理员可删除旅程' }, 403)
  }
  await db.delete(trips).where(and(eq(trips.id, tripId), eq(trips.spaceId, space.id)))
  return c.json({ ok: true })
})

// Manually trigger Valhalla / OpenRailRouting route calculation for this space
contentRoutes.post('/:slug/routes/sync', async (c) => {
  const space = c.get('space')!
  const db = c.get('db')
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
      .where(eq(moments.spaceId, space.id))
      .orderBy(asc(moments.occurredAt)),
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
  const res = await syncMissingRoutes(db, tripRows, momentDTOs, placesById, 16)
  return c.json(res)
})

// ── Moments ─────────────────────────────────────────────────────────────────

contentRoutes.post('/:slug/moments', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const body = await c.req.json().catch(() => null)
  const parsed = momentInputSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '记录参数有误' }, 400)
  }

  const db = c.get('db')
  if (!(await ensureTripInSpace(db, space.id, parsed.data.tripId))) {
    return c.json({ error: '关联的旅程不存在或不属于当前空间' }, 400)
  }
  if (!(await ensurePlaceInSpace(db, space.id, parsed.data.placeId))) {
    return c.json({ error: '关联的地点不存在或不属于当前空间' }, 400)
  }
  const mediaCheck = await validateBindableMedia(db, space, user, parsed.data.mediaIds, null)
  if (!mediaCheck.ok) {
    return c.json({ error: mediaCheck.error }, mediaCheck.status)
  }

  const now = new Date().toISOString()
  const id = generateId('mom')
  const dateKey = parsed.data.occurredAt.slice(0, 10)

  await db.insert(moments).values({
    id,
    spaceId: space.id,
    tripId: parsed.data.tripId ?? null,
    placeId: parsed.data.placeId ?? null,
    authorId: user.id,
    kind: parsed.data.kind,
    occurredAt: parsed.data.occurredAt,
    dateKey,
    text: parsed.data.text,
    costJson: parsed.data.cost ? JSON.stringify(parsed.data.cost) : null,
    createdAt: now,
    updatedAt: now,
  })

  if (mediaCheck.uniqueIds.length > 0) {
    for (let i = 0; i < mediaCheck.uniqueIds.length; i += 1) {
      const mediaId = mediaCheck.uniqueIds[i]!
      await db
        .update(media)
        .set({ momentId: id, sortOrder: i })
        .where(and(eq(media.id, mediaId), eq(media.spaceId, space.id)))
    }
  }

  await triggerRouteSync(c)
  return c.json({ id }, 201)
})

contentRoutes.patch('/:slug/moments/:momentId', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const momentId = c.req.param('momentId')
  const body = await c.req.json().catch(() => null)
  const parsed = momentUpdateSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '记录参数有误' }, 400)
  }

  const db = c.get('db')
  const existing = await db
    .select()
    .from(moments)
    .where(and(eq(moments.id, momentId), eq(moments.spaceId, space.id)))
    .limit(1)
  if (!existing[0]) return c.json({ error: '记录不存在' }, 404)
  if (existing[0].authorId !== user.id && space.role === 'member') {
    return c.json({ error: '仅作者或空间管理员可编辑该记录' }, 403)
  }

  if (parsed.data.tripId !== undefined && !(await ensureTripInSpace(db, space.id, parsed.data.tripId))) {
    return c.json({ error: '关联的旅程不存在或不属于当前空间' }, 400)
  }
  if (parsed.data.placeId !== undefined && !(await ensurePlaceInSpace(db, space.id, parsed.data.placeId))) {
    return c.json({ error: '关联的地点不存在或不属于当前空间' }, 400)
  }

  let validatedMediaIds: string[] | undefined
  if (parsed.data.mediaIds !== undefined) {
    const mediaCheck = await validateBindableMedia(db, space, user, parsed.data.mediaIds, momentId)
    if (!mediaCheck.ok) {
      return c.json({ error: mediaCheck.error }, mediaCheck.status)
    }
    validatedMediaIds = mediaCheck.uniqueIds
  }

  const occurredAt = parsed.data.occurredAt ?? existing[0].occurredAt
  await db
    .update(moments)
    .set({
      ...(parsed.data.tripId !== undefined && { tripId: parsed.data.tripId }),
      ...(parsed.data.placeId !== undefined && { placeId: parsed.data.placeId }),
      ...(parsed.data.kind !== undefined && { kind: parsed.data.kind }),
      occurredAt,
      dateKey: occurredAt.slice(0, 10),
      ...(parsed.data.text !== undefined && { text: parsed.data.text }),
      ...(parsed.data.cost !== undefined && {
        costJson: parsed.data.cost ? JSON.stringify(parsed.data.cost) : null,
      }),
      updatedAt: new Date().toISOString(),
    })
    .where(and(eq(moments.id, momentId), eq(moments.spaceId, space.id)))

  if (validatedMediaIds !== undefined) {
    // Detach media no longer listed, attach/reorder listed media
    const currentMedia = await db
      .select()
      .from(media)
      .where(and(eq(media.momentId, momentId), eq(media.spaceId, space.id)))
    const keep = new Set(validatedMediaIds)
    const toRemove = currentMedia.filter((m) => !keep.has(m.id))
    for (const rm of toRemove) {
      await c.env.BUCKET.delete(rm.r2Key)
      if (rm.thumbR2Key && rm.thumbR2Key !== rm.r2Key) {
        await c.env.BUCKET.delete(rm.thumbR2Key)
      }
    }
    if (toRemove.length > 0) {
      await db
        .delete(media)
        .where(
          inArray(
            media.id,
            toRemove.map((r) => r.id),
          ),
        )
    }
    for (let i = 0; i < validatedMediaIds.length; i += 1) {
      await db
        .update(media)
        .set({ momentId, sortOrder: i })
        .where(and(eq(media.id, validatedMediaIds[i]!), eq(media.spaceId, space.id)))
    }
  }

  await triggerRouteSync(c)
  return c.json({ ok: true })
})

contentRoutes.delete('/:slug/moments/:momentId', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const momentId = c.req.param('momentId')
  const db = c.get('db')
  const existing = await db
    .select()
    .from(moments)
    .where(and(eq(moments.id, momentId), eq(moments.spaceId, space.id)))
    .limit(1)
  if (!existing[0]) return c.json({ error: '记录不存在' }, 404)
  if (existing[0].authorId !== user.id && space.role === 'member') {
    return c.json({ error: '仅作者或空间管理员可删除该记录' }, 403)
  }

  const attachedMedia = await db
    .select()
    .from(media)
    .where(and(eq(media.momentId, momentId), eq(media.spaceId, space.id)))
  for (const item of attachedMedia) {
    await c.env.BUCKET.delete(item.r2Key)
    if (item.thumbR2Key && item.thumbR2Key !== item.r2Key) {
      await c.env.BUCKET.delete(item.thumbR2Key)
    }
  }

  await db.delete(moments).where(and(eq(moments.id, momentId), eq(moments.spaceId, space.id)))
  return c.json({ ok: true })
})

// ── Bills ───────────────────────────────────────────────────────────────────

contentRoutes.post('/:slug/bills', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const body = await c.req.json().catch(() => null)
  const parsed = billInputSchema.safeParse(body)
  if (!parsed.success) {
    return c.json({ error: parsed.error.issues[0]?.message ?? '账单参数有误' }, 400)
  }

  const db = c.get('db')
  if (!(await ensureTripInSpace(db, space.id, parsed.data.tripId))) {
    return c.json({ error: '关联的旅程不存在或不属于当前空间' }, 400)
  }
  if (!(await ensureMomentInSpace(db, space.id, parsed.data.momentId))) {
    return c.json({ error: '关联的记录不存在或不属于当前空间' }, 400)
  }
  const id = generateId('bil')
  await db.insert(bills).values({
    id,
    spaceId: space.id,
    tripId: parsed.data.tripId ?? null,
    momentId: parsed.data.momentId ?? null,
    authorId: user.id,
    occurredAt: parsed.data.occurredAt,
    dateKey: parsed.data.occurredAt.slice(0, 10),
    kind: parsed.data.kind,
    amount: parsed.data.amount,
    currency: parsed.data.currency,
    category: parsed.data.category,
    note: parsed.data.note,
    createdAt: new Date().toISOString(),
  })
  return c.json({ id }, 201)
})

contentRoutes.delete('/:slug/bills/:billId', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const billId = c.req.param('billId')
  const db = c.get('db')
  const existing = await db
    .select()
    .from(bills)
    .where(and(eq(bills.id, billId), eq(bills.spaceId, space.id)))
    .limit(1)
  if (!existing[0]) return c.json({ error: '账单不存在' }, 404)
  if (existing[0].authorId !== user.id && space.role === 'member') {
    return c.json({ error: '仅记账人或管理员可删除账单' }, 403)
  }
  await db.delete(bills).where(and(eq(bills.id, billId), eq(bills.spaceId, space.id)))
  return c.json({ ok: true })
})

// ── Private Media Upload & Auth-Protected Serving ───────────────────────────

const ALLOWED_MEDIA_TYPES = new Set([
  'image/jpeg',
  'image/png',
  'image/webp',
  'image/gif',
  'image/avif',
  'image/svg+xml',
])

const MEDIA_EXT_BY_MIME: Record<string, string> = {
  'image/jpeg': 'jpg',
  'image/png': 'png',
  'image/webp': 'webp',
  'image/gif': 'gif',
  'image/avif': 'avif',
  'image/svg+xml': 'svg',
}

const MAX_UPLOAD_BYTES = 15 * 1024 * 1024 // 15 MB

contentRoutes.post('/:slug/media', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const form = await c.req.formData().catch(() => null)
  if (!form) {
    return c.json({ error: '请使用 multipart/form-data 上传文件' }, 400)
  }

  const file = form.get('file')
  if (!file || typeof file === 'string') {
    return c.json({ error: '缺少上传文件 file' }, 400)
  }
  const uploadedFile = file as File
  if (!ALLOWED_MEDIA_TYPES.has(uploadedFile.type)) {
    return c.json({ error: `不支持的文件格式：${uploadedFile.type || '未知'}` }, 400)
  }
  if (uploadedFile.size > MAX_UPLOAD_BYTES) {
    return c.json({ error: '单张图片不能超过 15 MB' }, 400)
  }

  const thumb = form.get('thumb')
  const width = Number(form.get('width')) || null
  const height = Number(form.get('height')) || null

  const id = generateId('med')
  const ext = MEDIA_EXT_BY_MIME[uploadedFile.type] ?? 'bin'
  const r2Key = `spaces/${space.id}/media/${id}.${ext}`

  const mainBuf = await uploadedFile.arrayBuffer()
  await c.env.BUCKET.put(r2Key, mainBuf, {
    httpMetadata: { contentType: uploadedFile.type },
  })

  let thumbR2Key = r2Key
  const thumbFile = thumb && typeof thumb !== 'string' ? (thumb as File) : null
  if (thumbFile && ALLOWED_MEDIA_TYPES.has(thumbFile.type) && thumbFile.size <= 2 * 1024 * 1024) {
    const thumbExt = MEDIA_EXT_BY_MIME[thumbFile.type] ?? 'bin'
    thumbR2Key = `spaces/${space.id}/media/${id}_thumb.${thumbExt}`
    await c.env.BUCKET.put(thumbR2Key, await thumbFile.arrayBuffer(), {
      httpMetadata: { contentType: thumbFile.type },
    })
  }

  const db = c.get('db')
  await db.insert(media).values({
    id,
    spaceId: space.id,
    momentId: null,
    authorId: user.id,
    r2Key,
    thumbR2Key,
    mimeType: uploadedFile.type,
    width,
    height,
    size: uploadedFile.size,
    sortOrder: 0,
    createdAt: new Date().toISOString(),
  })

  return c.json(
    {
      media: {
        id,
        momentId: null,
        url: `/api/spaces/${encodeURIComponent(space.slug)}/media/${id}`,
        thumbUrl: `/api/spaces/${encodeURIComponent(space.slug)}/media/${id}?variant=thumb`,
        mimeType: uploadedFile.type,
        width,
        height,
        sortOrder: 0,
      },
    },
    201,
  )
})

contentRoutes.get('/:slug/media/:mediaId', async (c) => {
  const space = c.get('space')!
  const mediaId = c.req.param('mediaId')
  const variant = c.req.query('variant')
  const db = c.get('db')

  const rows = await db
    .select()
    .from(media)
    .where(and(eq(media.id, mediaId), eq(media.spaceId, space.id)))
    .limit(1)
  const item = rows[0]
  if (!item) {
    return c.json({ error: '媒体文件不存在' }, 404)
  }

  const key = variant === 'thumb' && item.thumbR2Key ? item.thumbR2Key : item.r2Key
  const obj = await c.env.BUCKET.get(key)
  if (!obj) {
    return c.json({ error: '文件内容丢失' }, 404)
  }

  const headers = new Headers()
  headers.set('Content-Type', obj.httpMetadata?.contentType ?? item.mimeType)
  headers.set('Cache-Control', 'private, max-age=31536000, immutable')
  headers.set('X-Content-Type-Options', 'nosniff')
  return new Response(obj.body, { headers })
})

contentRoutes.delete('/:slug/media/:mediaId', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const mediaId = c.req.param('mediaId')
  const db = c.get('db')

  const rows = await db
    .select()
    .from(media)
    .where(and(eq(media.id, mediaId), eq(media.spaceId, space.id)))
    .limit(1)
  const item = rows[0]
  if (!item) {
    return c.json({ error: '媒体文件不存在' }, 404)
  }
  if (item.momentId !== null) {
    return c.json({ error: '该媒体已绑定记录，请通过编辑记录移除' }, 400)
  }
  if (item.authorId !== user.id && space.role === 'member') {
    return c.json({ error: '仅上传者或管理员可删除未绑定媒体' }, 403)
  }

  await c.env.BUCKET.delete(item.r2Key)
  if (item.thumbR2Key && item.thumbR2Key !== item.r2Key) {
    await c.env.BUCKET.delete(item.thumbR2Key)
  }
  await db.delete(media).where(and(eq(media.id, mediaId), eq(media.spaceId, space.id)))
  return c.json({ ok: true })
})
