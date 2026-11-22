/**
 * Geo, route math, palette & formatting utilities.
 * Portions adapted from @hyoban/trip-map (MIT License, Copyright (c) 2026 Stephen Zhou).
 */

import type { BillDTO, MomentDTO } from './types.ts'

export type Coordinates = readonly [number, number] // [longitude, latitude]

export const EARTH_RADIUS_KM = 6371

export const YEAR_COLORS = [
  '#3b82f6',
  '#8b5cf6',
  '#f59e0b',
  '#10b981',
  '#ef4444',
  '#06b6d4',
] as const

export const AVATAR_COLORS = [
  '#3b82f6',
  '#8b5cf6',
  '#10b981',
  '#f59e0b',
  '#ef4444',
  '#06b6d4',
  '#ec4899',
  '#6366f1',
] as const

export function createYearPalette(
  years: Iterable<number>,
  palette: readonly string[] = YEAR_COLORS,
): (year: number) => string {
  const sorted = [...new Set(years)].sort((a, b) => a - b)
  const map = new Map(sorted.map((year, idx) => [year, palette[idx % palette.length]!]))
  return (year: number) => map.get(year) ?? palette[0]!
}

export function getDistanceKm(from: Coordinates, to: Coordinates): number {
  const toRad = (deg: number) => (deg * Math.PI) / 180
  const dLat = toRad(to[1] - from[1])
  const dLng = toRad(to[0] - from[0])
  const lat1 = toRad(from[1])
  const lat2 = toRad(to[1])
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLng / 2) ** 2
  return EARTH_RADIUS_KM * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
}

export function getLineKm(line: readonly Coordinates[]): number {
  let km = 0
  for (let i = 1; i < line.length; i += 1) {
    km += getDistanceKm(line[i - 1]!, line[i]!)
  }
  return km
}

export function getLegKey(
  from: { latitude: number; longitude: number },
  to: { latitude: number; longitude: number },
  mode: 'car' | 'train' = 'car',
): string {
  const f = `${from.longitude.toFixed(4)},${from.latitude.toFixed(4)}`
  const t = `${to.longitude.toFixed(4)},${to.latitude.toFixed(4)}`
  return `${mode}:${f}->${t}`
}

/** Douglas-Peucker simplification to keep D1 route storage lean (~30m tolerance). */
export function simplifyLine(
  line: readonly Coordinates[],
  tolerance = 0.0003,
): [number, number][] {
  if (line.length <= 2) {
    return line.map(([lng, lat]) => [lng, lat])
  }
  const sqTol = tolerance * tolerance
  const keep = new Uint8Array(line.length)
  keep[0] = 1
  keep[line.length - 1] = 1
  const stack: [number, number][] = [[0, line.length - 1]]

  while (stack.length > 0) {
    const [first, last] = stack.pop()!
    let maxDist = 0
    let maxIdx = 0
    const [x1, y1] = line[first]!
    const [x2, y2] = line[last]!
    const dx = x2 - x1
    const dy = y2 - y1
    const lenSq = dx * dx + dy * dy

    for (let i = first + 1; i < last; i += 1) {
      const [px, py] = line[i]!
      let t = lenSq === 0 ? 0 : ((px - x1) * dx + (py - y1) * dy) / lenSq
      t = Math.max(0, Math.min(1, t))
      const projX = x1 + t * dx
      const projY = y1 + t * dy
      const distSq = (px - projX) ** 2 + (py - projY) ** 2
      if (distSq > maxDist) {
        maxDist = distSq
        maxIdx = i
      }
    }

    if (maxDist > sqTol) {
      keep[maxIdx] = 1
      stack.push([first, maxIdx], [maxIdx, last])
    }
  }

  const out: [number, number][] = []
  for (let i = 0; i < line.length; i += 1) {
    if (keep[i]) {
      out.push([line[i]![0], line[i]![1]])
    }
  }
  return out
}

const MAX_LATITUDE = 85.051129

function toMercator([lng, lat]: Coordinates): [number, number] {
  const clamped = Math.min(Math.max(lat, -MAX_LATITUDE), MAX_LATITUDE)
  const rad = (clamped * Math.PI) / 180
  return [lng, (Math.log(Math.tan(Math.PI / 4 + rad / 2)) * 180) / Math.PI]
}

export interface MeasuredLine {
  lengths: readonly number[]
  line: readonly Coordinates[]
  total: number
}

export function measureLine(line: readonly Coordinates[]): MeasuredLine {
  const projected = line.map(toMercator)
  const lengths = projected
    .slice(1)
    .map((pt, i) => Math.hypot(pt[0] - projected[i]![0], pt[1] - projected[i]![1]))
  return {
    lengths,
    line,
    total: lengths.reduce((sum, l) => sum + l, 0),
  }
}

export function walkLine(measured: MeasuredLine, fraction: number): {
  passed: [number, number][]
  tip: [number, number]
} {
  const { lengths, line, total } = measured
  if (line.length === 0) {
    return { passed: [], tip: [0, 0] }
  }
  if (line.length === 1 || total === 0) {
    const pt: [number, number] = [line[0]![0], line[0]![1]]
    return { passed: [pt], tip: pt }
  }
  const share = Math.min(Math.max(fraction, 0), 1)
  let remaining = share * total
  let segment = 0
  while (segment < lengths.length - 1 && remaining > lengths[segment]!) {
    remaining -= lengths[segment]!
    segment += 1
  }
  if (share >= 1) {
    segment = Math.max(lengths.length - 1, 0)
  }
  const start = line[segment]!
  const end = line[segment + 1] ?? start
  const ratio = share >= 1 || !lengths[segment] ? 1 : remaining / lengths[segment]!
  const tip: [number, number] = [
    start[0] + (end[0] - start[0]) * ratio,
    start[1] + (end[1] - start[1]) * ratio,
  ]
  const passed: [number, number][] = [
    ...line.slice(0, segment + 1).map(([x, y]) => [x, y] as [number, number]),
    tip,
  ]
  return { passed, tip }
}

export function easeInOut(t: number): number {
  return t < 0.5 ? 2 * t * t : 1 - (-2 * t + 2) ** 2 / 2
}

/** Generate curved arc coordinates for flights/ferries. */
export function buildGreatCircleArc(
  from: Coordinates,
  to: Coordinates,
  steps = 32,
): [number, number][] {
  const out: [number, number][] = []
  const dist = getDistanceKm(from, to)
  const arch = Math.min(dist / 2000, 1) * 2.2
  for (let i = 0; i <= steps; i += 1) {
    const t = i / steps
    const lng = from[0] + (to[0] - from[0]) * t
    const lat = from[1] + (to[1] - from[1]) * t + Math.sin(t * Math.PI) * arch
    out.push([lng, lat])
  }
  return out
}

export function countDaysInclusive(startDate: string, endDate: string): number {
  const s = Date.parse(`${startDate}T00:00:00Z`)
  const e = Date.parse(`${endDate}T00:00:00Z`)
  if (Number.isNaN(s) || Number.isNaN(e)) return 1
  return Math.max(1, Math.round((e - s) / 86_400_000) + 1)
}

export function formatDateRangeZh(startDate: string, endDate: string): string {
  const [sy, sm, sd] = startDate.split('-').map(Number)
  const [ey, em, ed] = endDate.split('-').map(Number)
  if (!sy || !sm || !sd) return startDate
  if (startDate === endDate) return `${sy} 年 ${sm} 月 ${sd} 日`
  if (sy === ey && sm === em) return `${sy} 年 ${sm} 月 ${sd}–${ed} 日`
  if (sy === ey) return `${sy} 年 ${sm} 月 ${sd} 日 – ${em} 月 ${ed} 日`
  return `${sy}.${sm}.${sd} – ${ey}.${em}.${ed}`
}

export function formatDateZh(dateKey: string, includeYear = false): string {
  const [y, m, d] = dateKey.split('-').map(Number)
  if (!y || !m || !d) return dateKey
  return includeYear ? `${y} 年 ${m} 月 ${d} 日` : `${m} 月 ${d} 日`
}

export function formatTimeHM(occurredAt: string): string {
  const match = occurredAt.match(/T(\d{2}:\d{2})/)
  return match ? match[1]! : ''
}

export function normalizeCurrency(currency?: string): string {
  const code = (currency ?? '').trim().toUpperCase()
  return !code || code === 'RMB' || code === '¥' || code === '￥' ? 'CNY' : code
}

export function aggregateSpending(
  moments: readonly MomentDTO[],
  bills: readonly BillDTO[],
): [string, number][] {
  const totals = new Map<string, number>()
  const add = (currency: string, amount: number) => {
    const code = normalizeCurrency(currency)
    totals.set(code, (totals.get(code) ?? 0) + amount)
  }
  for (const bill of bills) add(bill.currency, bill.kind === 'refund' ? -bill.amount : bill.amount)
  for (const moment of moments) {
    if (moment.cost?.amount) add(moment.cost.currency, moment.cost.amount)
  }
  return [...totals].sort(([a, av], [b, bv]) => {
    if (a === 'CNY' && av > 0 && b !== 'CNY') return -1
    if (b === 'CNY' && bv > 0 && a !== 'CNY') return 1
    return bv - av || a.localeCompare(b)
  })
}

export function formatCurrency(amount: number, currency = 'CNY'): string {
  currency = normalizeCurrency(currency)
  const symbols: Record<string, string> = {
    CNY: '¥',
    RMB: '¥',
    USD: '$',
    EUR: '€',
    JPY: '¥',
    HKD: 'HK$',
    GBP: '£',
    KRW: '₩',
  }
  const sym = symbols[currency.toUpperCase()] ?? `${currency} `
  const formatted = Number.isInteger(amount)
    ? amount.toLocaleString('zh-CN')
    : amount.toLocaleString('zh-CN', { minimumFractionDigits: 1, maximumFractionDigits: 2 })
  return `${sym}${formatted}`
}

export function slugify(input: string, fallbackPrefix = 'item'): string {
  const ascii = input
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 32)
  const suffix = Math.random().toString(36).slice(2, 8)
  return ascii ? `${ascii}-${suffix}` : `${fallbackPrefix}-${suffix}`
}
