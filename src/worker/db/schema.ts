import { integer, primaryKey, real, sqliteTable, text } from 'drizzle-orm/sqlite-core'

export const users = sqliteTable('users', {
  id: text('id').primaryKey(),
  email: text('email').notNull().unique(),
  name: text('name').notNull(),
  avatarColor: text('avatar_color').notNull().default('#3b82f6'),
  passwordHash: text('password_hash').notNull(),
  createdAt: text('created_at').notNull(),
})

export const sessions = sqliteTable('sessions', {
  tokenHash: text('token_hash').primaryKey(),
  userId: text('user_id')
    .notNull()
    .references(() => users.id, { onDelete: 'cascade' }),
  expiresAt: text('expires_at').notNull(),
  createdAt: text('created_at').notNull(),
})

export const spaces = sqliteTable('spaces', {
  id: text('id').primaryKey(),
  slug: text('slug').notNull().unique(),
  name: text('name').notNull(),
  type: text('type', { enum: ['personal', 'organization'] }).notNull(),
  description: text('description').notNull().default(''),
  mapboxToken: text('mapbox_token'),
  createdBy: text('created_by')
    .notNull()
    .references(() => users.id, { onDelete: 'cascade' }),
  createdAt: text('created_at').notNull(),
})

export const spaceMembers = sqliteTable(
  'space_members',
  {
    spaceId: text('space_id')
      .notNull()
      .references(() => spaces.id, { onDelete: 'cascade' }),
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    role: text('role', { enum: ['owner', 'admin', 'member'] }).notNull(),
    joinedAt: text('joined_at').notNull(),
  },
  (table) => [primaryKey({ columns: [table.spaceId, table.userId] })],
)

export const spaceInvites = sqliteTable('space_invites', {
  id: text('id').primaryKey(),
  spaceId: text('space_id')
    .notNull()
    .references(() => spaces.id, { onDelete: 'cascade' }),
  code: text('code').notNull().unique(),
  role: text('role', { enum: ['admin', 'member'] }).notNull().default('member'),
  maxUses: integer('max_uses'),
  usedCount: integer('used_count').notNull().default(0),
  expiresAt: text('expires_at'),
  createdBy: text('created_by')
    .notNull()
    .references(() => users.id, { onDelete: 'cascade' }),
  createdAt: text('created_at').notNull(),
})

export const places = sqliteTable('places', {
  id: text('id').primaryKey(),
  spaceId: text('space_id')
    .notNull()
    .references(() => spaces.id, { onDelete: 'cascade' }),
  name: text('name').notNull(),
  latitude: real('latitude').notNull(),
  longitude: real('longitude').notNull(),
  kind: text('kind').notNull().default('spot'),
  province: text('province').notNull().default(''),
  city: text('city').notNull().default(''),
  district: text('district').notNull().default(''),
  note: text('note').notNull().default(''),
  stationJson: text('station_json'),
  createdBy: text('created_by')
    .notNull()
    .references(() => users.id),
  createdAt: text('created_at').notNull(),
  updatedAt: text('updated_at').notNull(),
})

export const trips = sqliteTable('trips', {
  id: text('id').primaryKey(),
  spaceId: text('space_id')
    .notNull()
    .references(() => spaces.id, { onDelete: 'cascade' }),
  slug: text('slug').notNull(),
  title: text('title').notNull(),
  startDate: text('start_date').notNull(),
  endDate: text('end_date').notNull(),
  description: text('description').notNull().default(''),
  color: text('color'),
  straightLegsJson: text('straight_legs_json').notNull().default('[]'),
  waypointsJson: text('waypoints_json').notNull().default('[]'),
  createdBy: text('created_by')
    .notNull()
    .references(() => users.id),
  createdAt: text('created_at').notNull(),
  updatedAt: text('updated_at').notNull(),
})

export const moments = sqliteTable('moments', {
  id: text('id').primaryKey(),
  spaceId: text('space_id')
    .notNull()
    .references(() => spaces.id, { onDelete: 'cascade' }),
  tripId: text('trip_id').references(() => trips.id, { onDelete: 'set null' }),
  placeId: text('place_id').references(() => places.id, { onDelete: 'set null' }),
  authorId: text('author_id')
    .notNull()
    .references(() => users.id),
  kind: text('kind', { enum: ['moment', 'checkin'] }).notNull().default('moment'),
  occurredAt: text('occurred_at').notNull(),
  dateKey: text('date_key').notNull(),
  text: text('text').notNull().default(''),
  costJson: text('cost_json'),
  createdAt: text('created_at').notNull(),
  updatedAt: text('updated_at').notNull(),
})

export const media = sqliteTable('media', {
  id: text('id').primaryKey(),
  spaceId: text('space_id')
    .notNull()
    .references(() => spaces.id, { onDelete: 'cascade' }),
  momentId: text('moment_id').references(() => moments.id, { onDelete: 'cascade' }),
  authorId: text('author_id')
    .notNull()
    .references(() => users.id),
  r2Key: text('r2_key').notNull(),
  thumbR2Key: text('thumb_r2_key'),
  mimeType: text('mime_type').notNull(),
  width: integer('width'),
  height: integer('height'),
  size: integer('size').notNull().default(0),
  sortOrder: integer('sort_order').notNull().default(0),
  createdAt: text('created_at').notNull(),
})

export const bills = sqliteTable('bills', {
  id: text('id').primaryKey(),
  spaceId: text('space_id')
    .notNull()
    .references(() => spaces.id, { onDelete: 'cascade' }),
  tripId: text('trip_id').references(() => trips.id, { onDelete: 'set null' }),
  momentId: text('moment_id').references(() => moments.id, { onDelete: 'set null' }),
  authorId: text('author_id')
    .notNull()
    .references(() => users.id),
  occurredAt: text('occurred_at').notNull(),
  dateKey: text('date_key').notNull(),
  kind: text('kind', { enum: ['expense', 'refund'] }).notNull().default('expense'),
  amount: real('amount').notNull(),
  currency: text('currency').notNull().default('CNY'),
  category: text('category').notNull().default('其他'),
  note: text('note').notNull().default(''),
  createdAt: text('created_at').notNull(),
})

export const routes = sqliteTable('routes', {
  key: text('key').primaryKey(),
  coordinatesJson: text('coordinates_json').notNull(),
  distance: real('distance').notNull().default(0),
  duration: real('duration').notNull().default(0),
  noRoute: integer('no_route').notNull().default(0),
  updatedAt: text('updated_at').notNull(),
})
