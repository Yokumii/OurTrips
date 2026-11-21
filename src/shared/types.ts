import { z } from 'zod'

export const PLACE_KINDS = [
  { id: 'spot', label: '景点' },
  { id: 'restaurant', label: '餐厅' },
  { id: 'cafe', label: '咖啡' },
  { id: 'hotel', label: '住宿' },
  { id: 'station', label: '车站' },
  { id: 'airport', label: '机场' },
  { id: 'park', label: '公园/自然' },
  { id: 'museum', label: '博物馆/展馆' },
  { id: 'shop', label: '购物' },
  { id: 'city', label: '城市' },
] as const

export type PlaceKind = (typeof PLACE_KINDS)[number]['id']

export const BILL_CATEGORIES = ['餐饮', '交通', '住宿', '门票', '购物', '体验', '其他'] as const

export const costInfoSchema = z.object({
  kind: z.enum(['food', 'general']).default('general'),
  items: z.array(z.string().min(1)).default([]),
  verdict: z.enum(['good', 'ok', 'bad']).optional(),
  amount: z.number().nonnegative().optional(),
  currency: z.string().min(1).max(8).default('CNY'),
  people: z.number().int().positive().optional(),
})
export type CostInfo = z.infer<typeof costInfoSchema>

export const straightLegSchema = z.object({
  from: z.string().min(1),
  to: z.string().min(1),
  mode: z.enum(['plane', 'ferry', 'train']),
})
export type StraightLeg = z.infer<typeof straightLegSchema>

export const stationPointSchema = z.object({
  name: z.string().min(1),
  latitude: z.number().min(-90).max(90),
  longitude: z.number().min(-180).max(180),
})
export type StationPoint = z.infer<typeof stationPointSchema>

export const registerSchema = z.object({
  email: z.string().email('请输入有效邮箱'),
  name: z.string().trim().min(1, '请输入昵称').max(32, '昵称过长'),
  password: z.string().min(6, '密码至少 6 位').max(128),
  inviteCode: z.string().trim().optional(),
})

export const loginSchema = z.object({
  email: z.string().email('请输入有效邮箱'),
  password: z.string().min(1, '请输入密码'),
})

export const createSpaceSchema = z.object({
  name: z.string().trim().min(1, '请输入组织名称').max(40),
  description: z.string().trim().max(200).optional().default(''),
})

export const updateSpaceSchema = z.object({
  name: z.string().trim().min(1).max(40).optional(),
  description: z.string().trim().max(200).optional(),
  mapboxToken: z.string().trim().max(256).nullable().optional(),
})

export const createInviteSchema = z.object({
  role: z.enum(['admin', 'member']).default('member'),
  maxUses: z.number().int().positive().max(100).nullable().optional(),
  expiresInDays: z.number().int().positive().max(365).nullable().optional(),
})

export const placeInputSchema = z.object({
  name: z.string().trim().min(1, '请输入地点名称').max(80),
  latitude: z.number().min(-90).max(90),
  longitude: z.number().min(-180).max(180),
  kind: z.string().default('spot'),
  province: z.string().trim().max(40).optional().default(''),
  city: z.string().trim().max(40).optional().default(''),
  district: z.string().trim().max(40).optional().default(''),
  note: z.string().trim().max(300).optional().default(''),
  station: stationPointSchema.nullable().optional(),
})

export const placeUpdateSchema = z.object({
  name: z.string().trim().min(1, '请输入地点名称').max(80).optional(),
  latitude: z.number().min(-90).max(90).optional(),
  longitude: z.number().min(-180).max(180).optional(),
  kind: z.string().min(1).optional(),
  province: z.string().trim().max(40).optional(),
  city: z.string().trim().max(40).optional(),
  district: z.string().trim().max(40).optional(),
  note: z.string().trim().max(300).optional(),
  station: stationPointSchema.nullable().optional(),
})

export const tripInputSchema = z.object({
  title: z.string().trim().min(1, '请输入旅程标题').max(80),
  startDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, '日期格式需为 YYYY-MM-DD'),
  endDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, '日期格式需为 YYYY-MM-DD'),
  description: z.string().trim().max(500).optional().default(''),
  color: z.string().trim().max(20).nullable().optional(),
  straightLegs: z.array(straightLegSchema).optional().default([]),
  waypoints: z.array(z.string()).optional().default([]),
})

export const tripUpdateSchema = z.object({
  title: z.string().trim().min(1, '请输入旅程标题').max(80).optional(),
  startDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, '日期格式需为 YYYY-MM-DD').optional(),
  endDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, '日期格式需为 YYYY-MM-DD').optional(),
  description: z.string().trim().max(500).optional(),
  color: z.string().trim().max(20).nullable().optional(),
  straightLegs: z.array(straightLegSchema).optional(),
  waypoints: z.array(z.string()).optional(),
})

export const momentInputSchema = z.object({
  tripId: z.string().nullable().optional(),
  placeId: z.string().nullable().optional(),
  kind: z.enum(['moment', 'checkin']).default('moment'),
  occurredAt: z.string().min(10),
  text: z.string().max(4000).optional().default(''),
  cost: costInfoSchema.nullable().optional(),
  mediaIds: z.array(z.string()).optional().default([]),
})

export const momentUpdateSchema = z.object({
  tripId: z.string().nullable().optional(),
  placeId: z.string().nullable().optional(),
  kind: z.enum(['moment', 'checkin']).optional(),
  occurredAt: z.string().min(10).optional(),
  text: z.string().max(4000).optional(),
  cost: costInfoSchema.nullable().optional(),
  mediaIds: z.array(z.string()).optional(),
})

export const billInputSchema = z.object({
  tripId: z.string().nullable().optional(),
  momentId: z.string().nullable().optional(),
  occurredAt: z.string().min(10),
  kind: z.enum(['expense', 'refund']).default('expense'),
  amount: z.number().positive('金额需大于 0'),
  currency: z.string().min(1).max(8).default('CNY'),
  category: z.string().trim().min(1).max(32).default('其他'),
  note: z.string().trim().max(200).optional().default(''),
})

// API DTOs
export interface UserDTO {
  id: string
  email: string
  name: string
  avatarColor: string
  createdAt: string
}

export interface SpaceDTO {
  id: string
  slug: string
  name: string
  type: 'personal' | 'organization'
  description: string
  role: 'owner' | 'admin' | 'member'
  memberCount: number
  hasMapboxToken: boolean
  mapboxToken?: string | null
  createdAt: string
}

export interface SpaceMemberDTO {
  userId: string
  name: string
  email: string
  avatarColor: string
  role: 'owner' | 'admin' | 'member'
  joinedAt: string
}

export interface SpaceInviteDTO {
  id: string
  code: string
  role: 'admin' | 'member'
  maxUses: number | null
  usedCount: number
  expiresAt: string | null
  createdAt: string
}

export interface PlaceDTO {
  id: string
  spaceId: string
  name: string
  latitude: number
  longitude: number
  kind: string
  province: string
  city: string
  district: string
  note: string
  station: StationPoint | null
  createdBy: string
  updatedAt: string
}

export interface MediaDTO {
  id: string
  momentId: string | null
  url: string
  thumbUrl: string
  mimeType: string
  width: number | null
  height: number | null
  sortOrder: number
}

export interface MomentDTO {
  id: string
  spaceId: string
  tripId: string | null
  placeId: string | null
  authorId: string
  authorName: string
  authorAvatarColor: string
  kind: 'moment' | 'checkin'
  occurredAt: string
  dateKey: string
  text: string
  cost: CostInfo | null
  media: MediaDTO[]
  createdAt: string
  updatedAt: string
}

export interface BillDTO {
  id: string
  spaceId: string
  tripId: string | null
  momentId: string | null
  authorId: string
  authorName: string
  authorAvatarColor: string
  occurredAt: string
  dateKey: string
  kind: 'expense' | 'refund'
  amount: number
  currency: string
  category: string
  note: string
}

export type RouteMode = 'car' | 'train' | 'plane' | 'ferry'

export interface RouteSegment {
  fromPlaceId: string
  toPlaceId: string
  mode: RouteMode
  straight: boolean
  coordinates: [number, number][]
  distanceKm: number
  durationSec: number
}

export interface TripDTO {
  id: string
  spaceId: string
  slug: string
  title: string
  startDate: string
  endDate: string
  description: string
  color: string | null
  straightLegs: StraightLeg[]
  waypoints: string[]
  createdBy: string
  dayCount: number
  placeIds: string[]
  momentIds: string[]
  photoCount: number
  drivingKm: number
  totalKm: number
  segments: RouteSegment[]
}

export interface SpaceSnapshotDTO {
  space: SpaceDTO
  effectiveMapboxToken: string
  members: SpaceMemberDTO[]
  places: PlaceDTO[]
  trips: TripDTO[]
  moments: MomentDTO[]
  bills: BillDTO[]
}
