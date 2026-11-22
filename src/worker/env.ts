import type { DrizzleD1Database } from 'drizzle-orm/d1'
import type * as schema from './db/schema.ts'
import type { SpaceMemberDTO, UserDTO } from '../shared/types.ts'

export interface WorkerEnv {
  DB: D1Database
  BUCKET: R2Bucket
  MAPBOX_TOKEN?: string
  ALLOW_REGISTRATION?: string
  DIVISIONS_URL?: string
  APPLE_APP_ID?: string
  APPLE_TEAM_ID?: string
}

export interface SpaceContext {
  id: string
  slug: string
  name: string
  type: 'personal' | 'organization'
  description: string
  mapboxToken: string | null
  createdBy: string
  createdAt: string
  role: 'owner' | 'admin' | 'member'
}

export interface AppVariables {
  db: DrizzleD1Database<typeof schema>
  user: UserDTO | null
  space?: SpaceContext
  spaceMembers?: SpaceMemberDTO[]
}

export type AppEnv = {
  Bindings: WorkerEnv
  Variables: AppVariables
}
