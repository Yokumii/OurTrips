import { DatabaseSync } from 'node:sqlite'
import { describe, expect, it } from 'vitest'
import {
  buildGreatCircleArc,
  getDistanceKm,
  measureLine,
  simplifyLine,
  walkLine,
} from '../src/shared/geo.ts'
import { createApp } from '../src/worker/index.ts'
import type { WorkerEnv } from '../src/worker/env.ts'
import { decodePolyline6 } from '../src/worker/services/routes.ts'

/** Lightweight D1 adapter over Node 26 built-in node:sqlite for fast, deterministic tests. */
function createTestD1(): D1Database {
  const sqlite = new DatabaseSync(':memory:')
  sqlite.exec('PRAGMA foreign_keys = ON;')

  const makeStmt = (sql: string, bound: unknown[] = []): D1PreparedStatement => {
    const runRaw = () => {
      const stmt = sqlite.prepare(sql)
      return stmt.all(...(bound as never[]))
    }
    const execRaw = () => {
      const stmt = sqlite.prepare(sql)
      return stmt.run(...(bound as never[]))
    }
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
        const stmt = sqlite.prepare(sql)
        const rows = stmt.all(...(bound as never[])) as Record<string, unknown>[]
        return rows.map((r) => Object.values(r)) as T[]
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
    prepare(sql: string) {
      return makeStmt(sql)
    },
    async batch(stmts: D1PreparedStatement[]) {
      const results = []
      for (const s of stmts) {
        results.push(await s.run())
      }
      return results
    },
    async exec(sql: string) {
      sqlite.exec(sql)
      return { count: 1, duration: 0 }
    },
  } as unknown as D1Database
}

/** In-memory R2 Bucket mock for private media tests. */
function createTestR2(): R2Bucket {
  const store = new Map<string, { body: Uint8Array; contentType?: string }>()
  return {
    async put(key: string, value: string | ArrayBuffer | ArrayBufferView, opts?: R2PutOptions) {
      let bytes: Uint8Array
      if (typeof value === 'string') {
        bytes = new TextEncoder().encode(value)
      } else if (value instanceof ArrayBuffer) {
        bytes = new Uint8Array(value)
      } else {
        bytes = new Uint8Array(value.buffer, value.byteOffset, value.byteLength)
      }
      const httpMeta = opts?.httpMetadata as R2HTTPMetadata | undefined
      store.set(key, { body: bytes, contentType: httpMeta?.contentType })
      return {} as R2Object
    },
    async get(key: string) {
      const item = store.get(key)
      if (!item) return null
      return {
        body: new ReadableStream({
          start(controller) {
            controller.enqueue(item.body)
            controller.close()
          },
        }),
        httpMetadata: { contentType: item.contentType },
      } as unknown as R2ObjectBody
    },
    async delete(key: string | string[]) {
      const keys = Array.isArray(key) ? key : [key]
      for (const k of keys) store.delete(k)
    },
  } as unknown as R2Bucket
}

function extractCookie(res: Response): string {
  const setCookie = res.headers.get('set-cookie') ?? ''
  return setCookie.split(';')[0] ?? ''
}

describe('Geo & Route utilities', () => {
  it('computes distances, simplifies polylines, walks measured lines, and decodes Valhalla polyline6', () => {
    const km = getDistanceKm([118.7969, 32.0603], [120.1551, 30.2741]) // Nanjing -> Hangzhou
    expect(km).toBeGreaterThan(220)
    expect(km).toBeLessThan(260)

    const arc = buildGreatCircleArc([120.15, 30.27], [102.71, 25.04], 16)
    expect(arc.length).toBe(17)

    const simplified = simplifyLine(
      [
        [100, 30],
        [100.5, 30.00001],
        [101, 30],
      ],
      0.001,
    )
    expect(simplified.length).toBe(2)

    const measured = measureLine([
      [100, 30],
      [102, 30],
    ])
    const mid = walkLine(measured, 0.5)
    expect(mid.tip[0]).toBeCloseTo(101, 4)

    const decoded = decodePolyline6('_p~iF~ps|U_ulLnnqC_mqNvxq`@')
    expect(decoded.length).toBe(3)
  })
})

describe('OurTrips private multi-user & organization API', () => {
  it('enforces auth, isolates personal spaces, and supports collaborative org editing & private media', async () => {
    const app = createApp()
    const env: WorkerEnv = {
      DB: createTestD1(),
      BUCKET: createTestR2(),
      ALLOW_REGISTRATION: 'true',
    }

    const req = (path: string, init?: RequestInit) =>
      app.request(`http://localhost${path}`, init, env)

    // 1. Unauthenticated requests to protected endpoints are rejected
    const unauthRes = await req('/api/spaces')
    expect(unauthRes.status).toBe(401)

    // 2. Register Alice -> automatically gets personal space
    const regAlice = await req('/api/auth/register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        email: 'alice@example.com',
        name: 'Alice',
        password: 'password123',
      }),
    })
    expect(regAlice.status).toBe(201)
    const aliceCookie = extractCookie(regAlice)
    const aliceData = (await regAlice.json()) as {
      user: { id: string }
      spaces: Array<{ slug: string; type: string }>
    }
    expect(aliceData.spaces).toHaveLength(1)
    expect(aliceData.spaces[0]!.type).toBe('personal')
    const alicePersonalSlug = aliceData.spaces[0]!.slug

    // Seed demo data into Alice's personal space (includes private R2 SVG media)
    const seedRes = await req(`/api/spaces/${alicePersonalSlug}/seed-demo`, {
      method: 'POST',
      headers: { Cookie: aliceCookie },
    })
    expect(seedRes.status).toBe(201)

    const aliceSnapRes = await req(`/api/spaces/${alicePersonalSlug}/snapshot`, {
      headers: { Cookie: aliceCookie },
    })
    expect(aliceSnapRes.status).toBe(200)
    const aliceSnap = (await aliceSnapRes.json()) as {
      trips: unknown[]
      moments: Array<{ media: Array<{ url: string }> }>
    }
    expect(aliceSnap.trips.length).toBe(2)
    const privateMediaUrl = aliceSnap.moments[0]!.media[0]!.url

    // Alice can read her own private media
    const aliceMediaRes = await req(privateMediaUrl, { headers: { Cookie: aliceCookie } })
    expect(aliceMediaRes.status).toBe(200)

    // 3. Register Bob -> Bob CANNOT read Alice's personal space or her private media (403)
    const regBob = await req('/api/auth/register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        email: 'bob@example.com',
        name: 'Bob',
        password: 'password123',
      }),
    })
    expect(regBob.status).toBe(201)
    const bobCookie = extractCookie(regBob)

    const bobSneakSnap = await req(`/api/spaces/${alicePersonalSlug}/snapshot`, {
      headers: { Cookie: bobCookie },
    })
    expect(bobSneakSnap.status).toBe(403)

    const bobSneakMedia = await req(privateMediaUrl, { headers: { Cookie: bobCookie } })
    expect(bobSneakMedia.status).toBe(403)

    // 4. Alice creates an Organization space & generates an invite code
    const createOrg = await req('/api/spaces', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Cookie: aliceCookie },
      body: JSON.stringify({ name: '周末自驾小分队', description: '一起去探索世界' }),
    })
    expect(createOrg.status).toBe(201)
    const orgData = (await createOrg.json()) as { space: { slug: string } }
    const orgSlug = orgData.space.slug

    const createInv = await req(`/api/spaces/${orgSlug}/invites`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Cookie: aliceCookie },
      body: JSON.stringify({ role: 'member' }),
    })
    expect(createInv.status).toBe(201)
    const { invite } = (await createInv.json()) as { invite: { code: string } }

    // 5. Bob accepts the invite and joins the organization
    const acceptRes = await req(`/api/auth/invites/${invite.code}/accept`, {
      method: 'POST',
      headers: { Cookie: bobCookie },
    })
    expect(acceptRes.status).toBe(200)

    // 6. Collaborative editing: Alice creates a place & trip, Bob posts a moment & bill in the same org
    const placeRes = await req(`/api/spaces/${orgSlug}/places`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Cookie: aliceCookie },
      body: JSON.stringify({
        name: '杭州西湖',
        latitude: 30.2517,
        longitude: 120.1322,
        kind: 'park',
      }),
    })
    expect(placeRes.status).toBe(201)
    const { place } = (await placeRes.json()) as { place: { id: string; city: string } }
    expect(place.city).toBe('杭州市')

    const tripRes = await req(`/api/spaces/${orgSlug}/trips`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Cookie: aliceCookie },
      body: JSON.stringify({
        title: '西湖春游',
        startDate: '2026-04-01',
        endDate: '2026-04-03',
      }),
    })
    expect(tripRes.status).toBe(201)
    const { id: tripId } = (await tripRes.json()) as { id: string }

    const bobMomentRes = await req(`/api/spaces/${orgSlug}/moments`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Cookie: bobCookie },
      body: JSON.stringify({
        tripId,
        placeId: place.id,
        occurredAt: '2026-04-02T10:30:00+08:00',
        text: '清晨湖面超级安静',
        cost: { kind: 'food', items: ['龙井茶', '片儿川'], verdict: 'good', amount: 88, people: 2 },
      }),
    })
    expect(bobMomentRes.status).toBe(201)

    const orgSnapRes = await req(`/api/spaces/${orgSlug}/snapshot`, {
      headers: { Cookie: aliceCookie },
    })
    expect(orgSnapRes.status).toBe(200)
    const orgSnap = (await orgSnapRes.json()) as {
      members: unknown[]
      moments: Array<{ authorName: string; cost: { verdict: string } }>
      trips: Array<{ momentIds: string[] }>
    }
    expect(orgSnap.members).toHaveLength(2)
    expect(orgSnap.moments).toHaveLength(1)
    expect(orgSnap.moments[0]!.authorName).toBe('Bob')
    expect(orgSnap.moments[0]!.cost.verdict).toBe('good')
    expect(orgSnap.trips[0]!.momentIds).toHaveLength(1)

    // 7. Verify dynamic fragment & TripData JSON endpoints enforce private space auth
    const placeFrag = await req(`/api/spaces/${orgSlug}/fragments/place/${place.id}`, {
      headers: { Cookie: aliceCookie },
    })
    expect(placeFrag.status).toBe(200)
    const placeFragHtml = await placeFrag.text()
    expect(placeFragHtml).toContain('清晨湖面超级安静')
    expect(placeFragHtml).toContain('Bob')

    const tripFrag = await req(`/api/spaces/${orgSlug}/fragments/trip/${tripId}`, {
      headers: { Cookie: bobCookie },
    })
    expect(tripFrag.status).toBe(200)
    const tripFragHtml = await tripFrag.text()
    expect(tripFragHtml).toContain('data-trip-map-stop-play')
    expect(tripFragHtml).toContain('data-trip-map-stop-entry')

    const yearFrag = await req(`/api/spaces/${orgSlug}/fragments/moments/2026`, {
      headers: { Cookie: aliceCookie },
    })
    expect(yearFrag.status).toBe(200)
    expect(await yearFrag.text()).toContain('data-trip-map-moments-month="4"')

    const tripDataRes = await req(`/api/spaces/${orgSlug}/trips/${tripId}/data.json`, {
      headers: { Cookie: bobCookie },
    })
    expect(tripDataRes.status).toBe(200)
    const tripData = (await tripDataRes.json()) as { title: string; stops: unknown[] }
    expect(tripData.title).toBe('西湖春游')
    expect(tripData.stops).toHaveLength(1)

    // Unauthenticated fragment access must be blocked
    const unauthFrag = await req(`/api/spaces/${orgSlug}/fragments/trip/${tripId}`)
    expect(unauthFrag.status).toBe(401)
  })

  it('supports Bearer token auth, safe partial PATCH, media ownership checks, and unbound media deletion', async () => {
    const app = createApp()
    const env: WorkerEnv = {
      DB: createTestD1(),
      BUCKET: createTestR2(),
      ALLOW_REGISTRATION: 'true',
    }

    const req = (path: string, init?: RequestInit) =>
      app.request(`http://localhost${path}`, init, env)

    // 1. Register Alice with Bearer mode (no Set-Cookie, returns token + expiresAt)
    const regAlice = await req('/api/auth/register', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Auth-Mode': 'bearer',
      },
      body: JSON.stringify({
        email: 'alice-mobile@example.com',
        name: 'AliceMobile',
        password: 'password123',
      }),
    })
    expect(regAlice.status).toBe(201)
    expect(regAlice.headers.get('set-cookie')).toBeNull()
    const aliceReg = (await regAlice.json()) as {
      token: string
      expiresAt: string
      spaces: Array<{ slug: string }>
    }
    expect(aliceReg.token).toBeTruthy()
    expect(Date.parse(aliceReg.expiresAt)).toBeGreaterThan(Date.now())
    const aliceAuth = { Authorization: `Bearer ${aliceReg.token}` }
    const alicePersonalSlug = aliceReg.spaces[0]!.slug

    // Bearer works on /api/auth/me
    const meRes = await req('/api/auth/me', { headers: aliceAuth })
    expect(meRes.status).toBe(200)
    const meData = (await meRes.json()) as { user: { email: string } | null }
    expect(meData.user?.email).toBe('alice-mobile@example.com')

    // Create an org space and invite Bob
    const orgRes = await req('/api/spaces', {
      method: 'POST',
      headers: { ...aliceAuth, 'Content-Type': 'application/json' },
      body: JSON.stringify({ name: '原生端测试团' }),
    })
    expect(orgRes.status).toBe(201)
    const orgSlug = ((await orgRes.json()) as { space: { slug: string } }).space.slug

    const invRes = await req(`/api/spaces/${orgSlug}/invites`, {
      method: 'POST',
      headers: { ...aliceAuth, 'Content-Type': 'application/json' },
      body: JSON.stringify({ role: 'member' }),
    })
    const inviteCode = ((await invRes.json()) as { invite: { code: string } }).invite.code

    const regBob = await req('/api/auth/register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Auth-Mode': 'bearer' },
      body: JSON.stringify({
        email: 'bob-mobile@example.com',
        name: 'BobMobile',
        password: 'password123',
        inviteCode,
      }),
    })
    expect(regBob.status).toBe(201)
    const bobToken = ((await regBob.json()) as { token: string }).token
    const bobAuth = { Authorization: `Bearer ${bobToken}` }

    // 2. Upload two JPEG files as Alice via Bearer auth
    const uploadJpeg = async (authHeaders: Record<string, string>) => {
      const form = new FormData()
      form.append('file', new File([new Uint8Array([0xff, 0xd8, 0xff, 0xd9])], 'p.jpg', { type: 'image/jpeg' }))
      form.append('thumb', new File([new Uint8Array([0xff, 0xd8, 0xff, 0xd9])], 't.jpg', { type: 'image/jpeg' }))
      form.append('width', '1200')
      form.append('height', '900')
      const res = await req(`/api/spaces/${orgSlug}/media`, {
        method: 'POST',
        headers: authHeaders,
        body: form,
      })
      expect(res.status).toBe(201)
      return ((await res.json()) as { media: { id: string; url: string; thumbUrl: string } }).media
    }

    const media1 = await uploadJpeg(aliceAuth)
    const media2 = await uploadJpeg(aliceAuth)

    // Bearer works for reading private media + thumb
    const mediaGet = await req(media1.thumbUrl, { headers: aliceAuth })
    expect(mediaGet.status).toBe(200)
    expect(mediaGet.headers.get('content-type')).toBe('image/jpeg')

    // Bob (regular member) cannot delete or bind Alice's unbound media
    const bobDelUnbound = await req(`/api/spaces/${orgSlug}/media/${media2.id}`, {
      method: 'DELETE',
      headers: bobAuth,
    })
    expect(bobDelUnbound.status).toBe(403)

    const bobStealUnbound = await req(`/api/spaces/${orgSlug}/moments`, {
      method: 'POST',
      headers: { ...bobAuth, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        occurredAt: '2026-05-01T10:00:00+08:00',
        text: 'steal attempt',
        mediaIds: [media2.id],
      }),
    })
    expect(bobStealUnbound.status).toBe(403)

    // Alice deletes her own unbound media2 -> succeeds, then 404 on GET
    const aliceDelUnbound = await req(`/api/spaces/${orgSlug}/media/${media2.id}`, {
      method: 'DELETE',
      headers: aliceAuth,
    })
    expect(aliceDelUnbound.status).toBe(200)
    expect((await req(media2.url, { headers: aliceAuth })).status).toBe(404)

    // 3. Create place, trip, and checkin moment with media1
    const placeRes = await req(`/api/spaces/${orgSlug}/places`, {
      method: 'POST',
      headers: { ...aliceAuth, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        name: '老门东',
        latitude: 32.012,
        longitude: 118.786,
        kind: 'restaurant',
        province: '江苏省',
        city: '南京市',
        note: '晚饭很好吃',
      }),
    })
    const placeId = ((await placeRes.json()) as { place: { id: string } }).place.id

    // Cross-space place reference must be rejected (400)
    const personalPlaceRes = await req(`/api/spaces/${alicePersonalSlug}/places`, {
      method: 'POST',
      headers: { ...aliceAuth, 'Content-Type': 'application/json' },
      body: JSON.stringify({ name: '私密地点', latitude: 31.2, longitude: 121.4 }),
    })
    const personalPlaceId = ((await personalPlaceRes.json()) as { place: { id: string } }).place.id
    const crossSpaceMoment = await req(`/api/spaces/${orgSlug}/moments`, {
      method: 'POST',
      headers: { ...aliceAuth, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        placeId: personalPlaceId,
        occurredAt: '2026-05-01T11:00:00+08:00',
      }),
    })
    expect(crossSpaceMoment.status).toBe(400)

    const tripRes = await req(`/api/spaces/${orgSlug}/trips`, {
      method: 'POST',
      headers: { ...aliceAuth, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        title: '南京两日',
        startDate: '2026-05-01',
        endDate: '2026-05-02',
        description: '五一出行',
        waypoints: [placeId],
      }),
    })
    const tripId = ((await tripRes.json()) as { id: string }).id

    const momentRes = await req(`/api/spaces/${orgSlug}/moments`, {
      method: 'POST',
      headers: { ...aliceAuth, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        tripId,
        placeId,
        kind: 'checkin',
        occurredAt: '2026-05-01T18:00:35+09:00',
        text: '初始文案',
        cost: { kind: 'food', items: ['晚饭'], amount: 100, currency: 'USD' },
        mediaIds: [media1.id],
      }),
    })
    expect(momentRes.status).toBe(201)
    const momentId = ((await momentRes.json()) as { id: string }).id

    // Cannot DELETE bound media directly
    const delBoundRes = await req(`/api/spaces/${orgSlug}/media/${media1.id}`, {
      method: 'DELETE',
      headers: aliceAuth,
    })
    expect(delBoundRes.status).toBe(400)

    // Bob cannot steal already-bound media1 into his own moment
    const bobStealBound = await req(`/api/spaces/${orgSlug}/moments`, {
      method: 'POST',
      headers: { ...bobAuth, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        occurredAt: '2026-05-01T19:00:00+08:00',
        mediaIds: [media1.id],
      }),
    })
    expect(bobStealBound.status).toBe(400)

    // 4. Partial PATCH must preserve omitted fields (especially mediaIds, kind, note, waypoints!)
    expect(
      (
        await req(`/api/spaces/${orgSlug}/moments/${momentId}`, {
          method: 'PATCH',
          headers: { ...aliceAuth, 'Content-Type': 'application/json' },
          body: JSON.stringify({ text: '修改后的文案' }),
        })
      ).status,
    ).toBe(200)

    expect(
      (
        await req(`/api/spaces/${orgSlug}/places/${placeId}`, {
          method: 'PATCH',
          headers: { ...aliceAuth, 'Content-Type': 'application/json' },
          body: JSON.stringify({ name: '老门东历史街区' }),
        })
      ).status,
    ).toBe(200)

    expect(
      (
        await req(`/api/spaces/${orgSlug}/trips/${tripId}`, {
          method: 'PATCH',
          headers: { ...aliceAuth, 'Content-Type': 'application/json' },
          body: JSON.stringify({ title: '南京五一' }),
        })
      ).status,
    ).toBe(200)

    const snapAfterPatch = (await (
      await req(`/api/spaces/${orgSlug}/snapshot`, { headers: aliceAuth })
    ).json()) as {
      places: Array<{ id: string; name: string; kind: string; province: string; note: string }>
      trips: Array<{ id: string; title: string; description: string; waypoints: string[] }>
      moments: Array<{
        id: string; kind: string; text: string; occurredAt: string; dateKey: string
        cost: { currency: string; amount: number; verdict?: string; people?: number }
        media: Array<{ id: string }>
      }>
    }

    const patchedMoment = snapAfterPatch.moments.find((m) => m.id === momentId)!
    expect(patchedMoment.text).toBe('修改后的文案')
    expect(patchedMoment.kind).toBe('checkin')
    expect(patchedMoment.media.map((m) => m.id)).toEqual([media1.id])
    expect(patchedMoment.occurredAt).toBe('2026-05-01T18:00:35+09:00')
    expect(patchedMoment.dateKey).toBe('2026-05-01')
    expect(patchedMoment.cost).toEqual({ kind: 'food', items: ['晚饭'], amount: 100, currency: 'USD' })

    for (const data of [
      { amount: 20, currency: 'RMB', kind: 'expense' },
      { amount: 5, currency: 'CNY', kind: 'refund' },
    ]) {
      const billRes = await req(`/api/spaces/${orgSlug}/bills`, {
        method: 'POST', headers: { ...aliceAuth, 'Content-Type': 'application/json' },
        body: JSON.stringify({ ...data, tripId, occurredAt: '2026-05-01T19:00:00+09:00' }),
      })
      expect(billRes.status).toBe(201)
    }
    const tripFragment = await req(`/api/spaces/${orgSlug}/fragments/trip/${tripId}`, { headers: aliceAuth })
    expect(tripFragment.status).toBe(200)
    const tripHtml = await tripFragment.text()
    expect(tripHtml).toContain('¥15')
    expect(tripHtml).toContain('2 币种')
    expect(tripHtml).toContain('$100')

    const patchedPlace = snapAfterPatch.places.find((p) => p.id === placeId)!
    expect(patchedPlace.name).toBe('老门东历史街区')
    expect(patchedPlace.kind).toBe('restaurant')
    expect(patchedPlace.province).toBe('江苏省')
    expect(patchedPlace.note).toBe('晚饭很好吃')

    const patchedTrip = snapAfterPatch.trips.find((t) => t.id === tripId)!
    expect(patchedTrip.title).toBe('南京五一')
    expect(patchedTrip.description).toBe('五一出行')
    expect(patchedTrip.waypoints).toEqual([placeId])

    // Explicit mediaIds: [] deletes media from DB & R2
    expect(
      (
        await req(`/api/spaces/${orgSlug}/moments/${momentId}`, {
          method: 'PATCH',
          headers: { ...aliceAuth, 'Content-Type': 'application/json' },
          body: JSON.stringify({ mediaIds: [] }),
        })
      ).status,
    ).toBe(200)
    expect((await req(media1.url, { headers: aliceAuth })).status).toBe(404)

    // 5. Logout revokes Bearer token
    const logoutRes = await req('/api/auth/logout', { method: 'POST', headers: aliceAuth })
    expect(logoutRes.status).toBe(200)
    const afterLogout = await req('/api/spaces', { headers: aliceAuth })
    expect(afterLogout.status).toBe(401)
  })

  it('serves Apple App Site Association when APPLE_TEAM_ID or APPLE_APP_ID is configured', async () => {
    const app = createApp()
    const baseEnv: WorkerEnv = {
      DB: createTestD1(),
      BUCKET: createTestR2(),
    }

    const unconfigured = await app.request('http://localhost/.well-known/apple-app-site-association', {}, baseEnv)
    expect(unconfigured.status).toBe(404)

    const configured = await app.request(
      'http://localhost/.well-known/apple-app-site-association',
      {},
      { ...baseEnv, APPLE_TEAM_ID: 'TEAM123456' },
    )
    expect(configured.status).toBe(200)
    const body = (await configured.json()) as {
      applinks: { details: Array<{ appIDs: string[]; components: Array<{ '/': string }> }> }
    }
    expect(body.applinks.details[0]?.appIDs).toEqual(['TEAM123456.cn.yokumi.ourtrips'])
    expect(body.applinks.details[0]?.components.map((c) => c['/'])).toContain('/invite/*')
  })
})
