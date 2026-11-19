import { inArray } from 'drizzle-orm'
import type { DrizzleD1Database } from 'drizzle-orm/d1'
import {
  buildGreatCircleArc,
  countDaysInclusive,
  getDistanceKm,
  getLegKey,
  getLineKm,
  simplifyLine,
} from '../../shared/geo.ts'
import type {
  MomentDTO,
  PlaceDTO,
  RouteMode,
  RouteSegment,
  StraightLeg,
  TripDTO,
} from '../../shared/types.ts'
import type * as schema from '../db/schema.ts'
import { routes } from '../db/schema.ts'

/** Decode Valhalla precision-6 encoded polyline into [lng, lat][] pairs. */
export function decodePolyline6(encoded: string): [number, number][] {
  const coords: [number, number][] = []
  let index = 0
  let lat = 0
  let lng = 0
  while (index < encoded.length) {
    let shift = 0
    let result = 0
    let byte: number
    do {
      byte = encoded.charCodeAt(index++) - 63
      result |= (byte & 0x1f) << shift
      shift += 5
    } while (byte >= 0x20)
    const dLat = result & 1 ? ~(result >> 1) : result >> 1
    lat += dLat

    shift = 0
    result = 0
    do {
      byte = encoded.charCodeAt(index++) - 63
      result |= (byte & 0x1f) << shift
      shift += 5
    } while (byte >= 0x20)
    const dLng = result & 1 ? ~(result >> 1) : result >> 1
    lng += dLng

    coords.push([lng / 1e6, lat / 1e6])
  }
  return coords
}

async function fetchValhallaDrive(
  from: PlaceDTO,
  to: PlaceDTO,
): Promise<{ coordinates: [number, number][]; distance: number; duration: number } | null> {
  try {
    const res = await fetch('https://valhalla1.openstreetmap.de/route', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'User-Agent': 'OurTrips/0.1 (collaborative travel map)',
      },
      body: JSON.stringify({
        locations: [
          { lon: from.longitude, lat: from.latitude },
          { lon: to.longitude, lat: to.latitude },
        ],
        costing: 'auto',
        units: 'kilometers',
      }),
    })
    if (!res.ok) return null
    const data = (await res.json()) as {
      trip?: {
        summary?: { length?: number; time?: number }
        legs?: Array<{ shape?: string }>
      }
    }
    const shape = data.trip?.legs?.[0]?.shape
    if (!shape) return null
    const decoded = decodePolyline6(shape)
    if (decoded.length < 2) return null
    const simplified = simplifyLine(decoded, 0.0003)
    return {
      coordinates: simplified,
      distance: (data.trip?.summary?.length ?? getLineKm(simplified)) * 1000,
      duration: data.trip?.summary?.time ?? 0,
    }
  } catch {
    return null
  }
}

async function fetchTrainRoute(
  from: PlaceDTO,
  to: PlaceDTO,
): Promise<{ coordinates: [number, number][]; distance: number; duration: number } | null> {
  const f = from.station ?? { latitude: from.latitude, longitude: from.longitude }
  const t = to.station ?? { latitude: to.latitude, longitude: to.longitude }
  try {
    const url = `https://routing.openrailrouting.org/route?point=${f.latitude},${f.longitude}&point=${t.latitude},${t.longitude}&profile=all&points_encoded=false`
    const res = await fetch(url, {
      headers: { 'User-Agent': 'OurTrips/0.1 (collaborative travel map)' },
    })
    if (!res.ok) return null
    const data = (await res.json()) as {
      paths?: Array<{
        distance?: number
        time?: number
        points?: { coordinates?: [number, number][] }
      }>
    }
    const path = data.paths?.[0]
    const coords = path?.points?.coordinates
    if (!coords || coords.length < 2) return null
    const simplified = simplifyLine(coords, 0.0004)
    return {
      coordinates: simplified,
      distance: path?.distance ?? getLineKm(simplified) * 1000,
      duration: Math.round((path?.time ?? 0) / 1000),
    }
  } catch {
    return null
  }
}

export interface RawTripRow {
  id: string
  spaceId: string
  slug: string
  title: string
  startDate: string
  endDate: string
  description: string
  color: string | null
  straightLegsJson: string
  waypointsJson: string
  createdBy: string
}

export interface CachedRouteRow {
  key: string
  coordinatesJson: string
  distance: number
  duration: number
  noRoute: number
}

function getOrderedTripPlaces(
  trip: RawTripRow,
  tripMoments: MomentDTO[],
  placesById: Map<string, PlaceDTO>,
): string[] {
  const ordered: string[] = []
  const pushPlace = (placeId: string | null | undefined) => {
    if (!placeId || !placesById.has(placeId)) return
    if (ordered[ordered.length - 1] !== placeId) {
      ordered.push(placeId)
    }
  }
  const sorted = [...tripMoments].sort((a, b) => a.occurredAt.localeCompare(b.occurredAt))
  for (const m of sorted) {
    pushPlace(m.placeId)
  }
  // If trip has explicit waypoints and no moments yet (or extra waypoints), include them cleanly
  try {
    const waypoints = JSON.parse(trip.waypointsJson || '[]') as string[]
    if (ordered.length === 0 && waypoints.length > 0) {
      for (const wp of waypoints) pushPlace(wp)
    }
  } catch {
    // ignore malformed json
  }
  return ordered
}

export function resolveTripMoments(trip: RawTripRow, allMoments: MomentDTO[]): MomentDTO[] {
  return allMoments
    .filter((m) => {
      if (m.tripId) return m.tripId === trip.id
      return m.dateKey >= trip.startDate && m.dateKey <= trip.endDate
    })
    .sort((a, b) => a.occurredAt.localeCompare(b.occurredAt))
}

export function buildTripDTO(
  trip: RawTripRow,
  allMoments: MomentDTO[],
  placesById: Map<string, PlaceDTO>,
  routeCache: Map<string, CachedRouteRow>,
): TripDTO {
  let straightLegs: StraightLeg[] = []
  let waypoints: string[] = []
  try {
    straightLegs = JSON.parse(trip.straightLegsJson || '[]') as StraightLeg[]
  } catch {
    straightLegs = []
  }
  try {
    waypoints = JSON.parse(trip.waypointsJson || '[]') as string[]
  } catch {
    waypoints = []
  }

  const tripMoments = resolveTripMoments(trip, allMoments)
  const orderedPlaceIds = getOrderedTripPlaces(trip, tripMoments, placesById)
  const uniquePlaceIds = [...new Set(orderedPlaceIds)]

  const straightMap = new Map<string, StraightLeg['mode']>()
  for (const leg of straightLegs) {
    straightMap.set(`${leg.from}->${leg.to}`, leg.mode)
  }

  const segments: RouteSegment[] = []
  let drivingKm = 0
  let totalKm = 0

  for (let i = 1; i < orderedPlaceIds.length; i += 1) {
    const fromId = orderedPlaceIds[i - 1]!
    const toId = orderedPlaceIds[i]!
    const fromPlace = placesById.get(fromId)
    const toPlace = placesById.get(toId)
    if (!fromPlace || !toPlace) continue

    const straightMode = straightMap.get(`${fromId}->${toId}`)
    const straightDist = getDistanceKm(
      [fromPlace.longitude, fromPlace.latitude],
      [toPlace.longitude, toPlace.latitude],
    )

    // Auto-treat very long hops (> 1100km) without explicit mode as plane unless cached drive exists
    const mode: RouteMode = straightMode ?? (straightDist > 1100 ? 'plane' : 'car')

    if (mode === 'plane' || mode === 'ferry') {
      const coords = buildGreatCircleArc(
        [fromPlace.longitude, fromPlace.latitude],
        [toPlace.longitude, toPlace.latitude],
      )
      segments.push({
        fromPlaceId: fromId,
        toPlaceId: toId,
        mode,
        straight: true,
        coordinates: coords,
        distanceKm: Math.round(straightDist),
        durationSec: Math.round((straightDist / (mode === 'plane' ? 750 : 35)) * 3600),
      })
      totalKm += straightDist
      continue
    }

    const key = getLegKey(fromPlace, toPlace, mode)
    const cached = routeCache.get(key)
    if (cached && !cached.noRoute) {
      let coords: [number, number][] = []
      try {
        coords = JSON.parse(cached.coordinatesJson) as [number, number][]
      } catch {
        coords = []
      }
      if (coords.length >= 2) {
        const km = cached.distance > 0 ? cached.distance / 1000 : getLineKm(coords)
        segments.push({
          fromPlaceId: fromId,
          toPlaceId: toId,
          mode,
          straight: false,
          coordinates: coords,
          distanceKm: Math.round(km),
          durationSec: Math.round(cached.duration),
        })
        if (mode === 'car') drivingKm += km
        totalKm += km
        continue
      }
    }

    // Fallback: straight line until route is fetched/cached
    const fallbackCoords: [number, number][] = [
      [fromPlace.longitude, fromPlace.latitude],
      [toPlace.longitude, toPlace.latitude],
    ]
    segments.push({
      fromPlaceId: fromId,
      toPlaceId: toId,
      mode,
      straight: true,
      coordinates: fallbackCoords,
      distanceKm: Math.round(straightDist),
      durationSec: Math.round((straightDist / 75) * 3600),
    })
    if (mode === 'car') drivingKm += straightDist
    totalKm += straightDist
  }

  const photoCount = tripMoments.reduce((sum, m) => sum + m.media.length, 0)

  return {
    id: trip.id,
    spaceId: trip.spaceId,
    slug: trip.slug,
    title: trip.title,
    startDate: trip.startDate,
    endDate: trip.endDate,
    description: trip.description,
    color: trip.color,
    straightLegs,
    waypoints,
    createdBy: trip.createdBy,
    dayCount: countDaysInclusive(trip.startDate, trip.endDate),
    placeIds: uniquePlaceIds,
    momentIds: tripMoments.map((m) => m.id),
    photoCount,
    drivingKm: Math.round(drivingKm),
    totalKm: Math.round(totalKm),
    segments,
  }
}

export async function loadRoutesForTrips(
  db: DrizzleD1Database<typeof schema>,
  rawTrips: RawTripRow[],
  allMoments: MomentDTO[],
  placesById: Map<string, PlaceDTO>,
): Promise<Map<string, CachedRouteRow>> {
  const keys = new Set<string>()
  for (const trip of rawTrips) {
    let straightLegs: StraightLeg[] = []
    try {
      straightLegs = JSON.parse(trip.straightLegsJson || '[]') as StraightLeg[]
    } catch {
      straightLegs = []
    }
    const straightMap = new Map(straightLegs.map((l) => [`${l.from}->${l.to}`, l.mode]))
    const ordered = getOrderedTripPlaces(trip, resolveTripMoments(trip, allMoments), placesById)
    for (let i = 1; i < ordered.length; i += 1) {
      const from = placesById.get(ordered[i - 1]!)
      const to = placesById.get(ordered[i]!)
      if (!from || !to) continue
      const m = straightMap.get(`${from.id}->${to.id}`)
      if (m === 'plane' || m === 'ferry') continue
      keys.add(getLegKey(from, to, m === 'train' ? 'train' : 'car'))
    }
  }
  const map = new Map<string, CachedRouteRow>()
  if (keys.size === 0) return map
  const keyList = [...keys]
  for (let i = 0; i < keyList.length; i += 80) {
    const batch = keyList.slice(i, i + 80)
    const rows = await db.select().from(routes).where(inArray(routes.key, batch))
    for (const row of rows) {
      map.set(row.key, row)
    }
  }
  return map
}

export async function syncMissingRoutes(
  db: DrizzleD1Database<typeof schema>,
  rawTrips: RawTripRow[],
  allMoments: MomentDTO[],
  placesById: Map<string, PlaceDTO>,
  maxFetch = 12,
): Promise<{ fetched: number; failed: number }> {
  const existing = await loadRoutesForTrips(db, rawTrips, allMoments, placesById)
  const pending: Array<{ key: string; from: PlaceDTO; to: PlaceDTO; mode: 'car' | 'train' }> = []
  const seen = new Set<string>()

  for (const trip of rawTrips) {
    let straightLegs: StraightLeg[] = []
    try {
      straightLegs = JSON.parse(trip.straightLegsJson || '[]') as StraightLeg[]
    } catch {
      straightLegs = []
    }
    const straightMap = new Map(straightLegs.map((l) => [`${l.from}->${l.to}`, l.mode]))
    const ordered = getOrderedTripPlaces(trip, resolveTripMoments(trip, allMoments), placesById)
    for (let i = 1; i < ordered.length; i += 1) {
      const from = placesById.get(ordered[i - 1]!)
      const to = placesById.get(ordered[i]!)
      if (!from || !to) continue
      const m = straightMap.get(`${from.id}->${to.id}`)
      if (m === 'plane' || m === 'ferry') continue
      const dist = getDistanceKm([from.longitude, from.latitude], [to.longitude, to.latitude])
      if (!m && dist > 1100) continue
      const mode: 'car' | 'train' = m === 'train' ? 'train' : 'car'
      const key = getLegKey(from, to, mode)
      if (!existing.has(key) && !seen.has(key)) {
        seen.add(key)
        pending.push({ key, from, to, mode })
      }
    }
  }

  let fetched = 0
  let failed = 0
  const slice = pending.slice(0, maxFetch)
  const now = new Date().toISOString()

  for (const item of slice) {
    const result =
      item.mode === 'train'
        ? await fetchTrainRoute(item.from, item.to)
        : await fetchValhallaDrive(item.from, item.to)

    if (result) {
      await db
        .insert(routes)
        .values({
          key: item.key,
          coordinatesJson: JSON.stringify(result.coordinates),
          distance: result.distance,
          duration: result.duration,
          noRoute: 0,
          updatedAt: now,
        })
        .onConflictDoUpdate({
          target: routes.key,
          set: {
            coordinatesJson: JSON.stringify(result.coordinates),
            distance: result.distance,
            duration: result.duration,
            noRoute: 0,
            updatedAt: now,
          },
        })
      fetched += 1
    } else {
      failed += 1
    }
  }

  return { fetched, failed }
}
