const SCHEMA_STATEMENTS = [
  `CREATE TABLE IF NOT EXISTS users (
    id TEXT PRIMARY KEY,
    email TEXT NOT NULL UNIQUE,
    name TEXT NOT NULL,
    avatar_color TEXT NOT NULL DEFAULT '#3b82f6',
    password_hash TEXT NOT NULL,
    created_at TEXT NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS sessions (
    token_hash TEXT PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expires_at TEXT NOT NULL,
    created_at TEXT NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions(user_id)`,
  `CREATE TABLE IF NOT EXISTS spaces (
    id TEXT PRIMARY KEY,
    slug TEXT NOT NULL UNIQUE,
    name TEXT NOT NULL,
    type TEXT NOT NULL CHECK(type IN ('personal', 'organization')),
    description TEXT NOT NULL DEFAULT '',
    mapbox_token TEXT,
    created_by TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TEXT NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS space_members (
    space_id TEXT NOT NULL REFERENCES spaces(id) ON DELETE CASCADE,
    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role TEXT NOT NULL CHECK(role IN ('owner', 'admin', 'member')),
    joined_at TEXT NOT NULL,
    PRIMARY KEY (space_id, user_id)
  )`,
  `CREATE INDEX IF NOT EXISTS idx_space_members_user ON space_members(user_id)`,
  `CREATE TABLE IF NOT EXISTS space_invites (
    id TEXT PRIMARY KEY,
    space_id TEXT NOT NULL REFERENCES spaces(id) ON DELETE CASCADE,
    code TEXT NOT NULL UNIQUE,
    role TEXT NOT NULL DEFAULT 'member' CHECK(role IN ('admin', 'member')),
    max_uses INTEGER,
    used_count INTEGER NOT NULL DEFAULT 0,
    expires_at TEXT,
    created_by TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TEXT NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_space_invites_space ON space_invites(space_id)`,
  `CREATE TABLE IF NOT EXISTS places (
    id TEXT PRIMARY KEY,
    space_id TEXT NOT NULL REFERENCES spaces(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    latitude REAL NOT NULL,
    longitude REAL NOT NULL,
    kind TEXT NOT NULL DEFAULT 'spot',
    province TEXT NOT NULL DEFAULT '',
    city TEXT NOT NULL DEFAULT '',
    district TEXT NOT NULL DEFAULT '',
    note TEXT NOT NULL DEFAULT '',
    station_json TEXT,
    created_by TEXT NOT NULL REFERENCES users(id),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_places_space ON places(space_id)`,
  `CREATE TABLE IF NOT EXISTS trips (
    id TEXT PRIMARY KEY,
    space_id TEXT NOT NULL REFERENCES spaces(id) ON DELETE CASCADE,
    slug TEXT NOT NULL,
    title TEXT NOT NULL,
    start_date TEXT NOT NULL,
    end_date TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    color TEXT,
    straight_legs_json TEXT NOT NULL DEFAULT '[]',
    waypoints_json TEXT NOT NULL DEFAULT '[]',
    created_by TEXT NOT NULL REFERENCES users(id),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    UNIQUE(space_id, slug)
  )`,
  `CREATE INDEX IF NOT EXISTS idx_trips_space_dates ON trips(space_id, start_date DESC)`,
  `CREATE TABLE IF NOT EXISTS moments (
    id TEXT PRIMARY KEY,
    space_id TEXT NOT NULL REFERENCES spaces(id) ON DELETE CASCADE,
    trip_id TEXT REFERENCES trips(id) ON DELETE SET NULL,
    place_id TEXT REFERENCES places(id) ON DELETE SET NULL,
    author_id TEXT NOT NULL REFERENCES users(id),
    kind TEXT NOT NULL DEFAULT 'moment' CHECK(kind IN ('moment', 'checkin')),
    occurred_at TEXT NOT NULL,
    date_key TEXT NOT NULL,
    text TEXT NOT NULL DEFAULT '',
    cost_json TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_moments_space_date ON moments(space_id, occurred_at ASC)`,
  `CREATE INDEX IF NOT EXISTS idx_moments_place ON moments(place_id)`,
  `CREATE INDEX IF NOT EXISTS idx_moments_trip ON moments(trip_id)`,
  `CREATE TABLE IF NOT EXISTS media (
    id TEXT PRIMARY KEY,
    space_id TEXT NOT NULL REFERENCES spaces(id) ON DELETE CASCADE,
    moment_id TEXT REFERENCES moments(id) ON DELETE CASCADE,
    author_id TEXT NOT NULL REFERENCES users(id),
    r2_key TEXT NOT NULL,
    thumb_r2_key TEXT,
    mime_type TEXT NOT NULL,
    width INTEGER,
    height INTEGER,
    size INTEGER NOT NULL DEFAULT 0,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at TEXT NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_media_moment ON media(moment_id)`,
  `CREATE INDEX IF NOT EXISTS idx_media_space ON media(space_id)`,
  `CREATE TABLE IF NOT EXISTS bills (
    id TEXT PRIMARY KEY,
    space_id TEXT NOT NULL REFERENCES spaces(id) ON DELETE CASCADE,
    trip_id TEXT REFERENCES trips(id) ON DELETE SET NULL,
    moment_id TEXT REFERENCES moments(id) ON DELETE SET NULL,
    author_id TEXT NOT NULL REFERENCES users(id),
    occurred_at TEXT NOT NULL,
    date_key TEXT NOT NULL,
    kind TEXT NOT NULL DEFAULT 'expense' CHECK(kind IN ('expense', 'refund')),
    amount REAL NOT NULL,
    currency TEXT NOT NULL DEFAULT 'CNY',
    category TEXT NOT NULL DEFAULT '其他',
    note TEXT NOT NULL DEFAULT '',
    created_at TEXT NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_bills_space_date ON bills(space_id, occurred_at ASC)`,
  `CREATE INDEX IF NOT EXISTS idx_bills_trip ON bills(trip_id)`,
  `CREATE TABLE IF NOT EXISTS routes (
    key TEXT PRIMARY KEY,
    coordinates_json TEXT NOT NULL,
    distance REAL NOT NULL DEFAULT 0,
    duration REAL NOT NULL DEFAULT 0,
    no_route INTEGER NOT NULL DEFAULT 0,
    updated_at TEXT NOT NULL
  )`,
]

const initializedDbs = new WeakSet<D1Database>()

export async function ensureSchema(db: D1Database): Promise<void> {
  if (initializedDbs.has(db)) return
  await db.batch(SCHEMA_STATEMENTS.map((sql) => db.prepare(sql)))
  initializedDbs.add(db)
}
