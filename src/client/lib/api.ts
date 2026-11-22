import type {
  BillDTO,
  CostInfo,
  MediaDTO,
  PlaceDTO,
  SpaceDTO,
  SpaceInviteDTO,
  SpaceSnapshotDTO,
  StraightLeg,
  UserDTO,
} from '../../shared/types.ts'

export class ApiError extends Error {
  status: number
  constructor(message: string, status: number) {
    super(message)
    this.status = status
  }
}

type ApiErrorListener = (error: ApiError, url: string) => void
const errorListeners = new Set<ApiErrorListener>()
let sessionRevision = 0

export function invalidateApiSession() {
  sessionRevision += 1
}

export function subscribeApiErrors(listener: ApiErrorListener) {
  errorListeners.add(listener)
  return () => { errorListeners.delete(listener) }
}

// HTML fragments and JSON requests share authentication failure handling.
export async function fetchApi(url: string, init?: RequestInit): Promise<Response> {
  const revision = sessionRevision
  const notify = (error: ApiError) => {
    if (revision === sessionRevision && url.startsWith('/api/spaces')) {
      for (const listener of errorListeners) listener(error, url)
    }
  }
  let res: Response
  try {
    res = await fetch(url, { credentials: 'include', ...init })
  } catch (cause) {
    if (!init?.signal?.aborted) {
      notify(new ApiError(cause instanceof Error ? cause.message : '网络请求失败', 0))
    }
    throw cause
  }
  if (!res.ok) {
    const data = await res.clone().json().catch(() => ({})) as { error?: string }
    const error = new ApiError(data.error || `请求失败 (${res.status})`, res.status)
    notify(error)
    throw error
  }
  return res
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetchApi(url, {
    ...init,
    headers:
      init?.body instanceof FormData
        ? init.headers
        : {
            'Content-Type': 'application/json',
            ...(init?.headers ?? {}),
          },
  })
  return await res.json() as T
}

export interface AuthMeResponse {
  user: UserDTO | null
  spaces: SpaceDTO[]
  allowRegistration: boolean
  hasUsers: boolean
  hasGlobalMapboxToken: boolean
}

export interface InvitePreview {
  code: string
  role: 'admin' | 'member'
  spaceName: string
  spaceSlug: string
  spaceDescription: string
}

export const api = {
  // Auth
  me: () => request<AuthMeResponse>('/api/auth/me'),
  register: (payload: { email: string; name: string; password: string; inviteCode?: string }) =>
    request<{ user: UserDTO; spaces: SpaceDTO[]; defaultSpaceSlug: string }>('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  login: (payload: { email: string; password: string }) =>
    request<{ user: UserDTO; spaces: SpaceDTO[] }>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  logout: () => request<{ ok: boolean }>('/api/auth/logout', { method: 'POST' }),
  getInvite: (code: string) => request<InvitePreview>(`/api/auth/invites/${encodeURIComponent(code)}`),
  acceptInvite: (code: string) =>
    request<{ spaceSlug: string; spaces: SpaceDTO[] }>(
      `/api/auth/invites/${encodeURIComponent(code)}/accept`,
      { method: 'POST' },
    ),

  // Spaces
  listSpaces: () => request<{ spaces: SpaceDTO[] }>('/api/spaces'),
  createSpace: (payload: { name: string; description?: string }) =>
    request<{ space: SpaceDTO; spaces: SpaceDTO[] }>('/api/spaces', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  getSnapshot: (slug: string) =>
    request<SpaceSnapshotDTO>(`/api/spaces/${encodeURIComponent(slug)}/snapshot`),
  updateSpace: (
    slug: string,
    payload: { name?: string; description?: string; mapboxToken?: string | null },
  ) =>
    request<{ spaces: SpaceDTO[] }>(`/api/spaces/${encodeURIComponent(slug)}`, {
      method: 'PATCH',
      body: JSON.stringify(payload),
    }),
  listInvites: (slug: string) =>
    request<{ invites: SpaceInviteDTO[] }>(`/api/spaces/${encodeURIComponent(slug)}/invites`),
  createInvite: (
    slug: string,
    payload: { role?: 'admin' | 'member'; maxUses?: number | null; expiresInDays?: number | null },
  ) =>
    request<{ invite: SpaceInviteDTO }>(`/api/spaces/${encodeURIComponent(slug)}/invites`, {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  deleteInvite: (slug: string, inviteId: string) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/invites/${encodeURIComponent(inviteId)}`,
      { method: 'DELETE' },
    ),
  removeMember: (slug: string, userId: string) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/members/${encodeURIComponent(userId)}`,
      { method: 'DELETE' },
    ),
  seedDemo: (slug: string) =>
    request<{ ok: boolean; trips: number; places: number; moments: number }>(
      `/api/spaces/${encodeURIComponent(slug)}/seed-demo`,
      { method: 'POST' },
    ),

  // Places
  createPlace: (
    slug: string,
    payload: {
      name: string
      latitude: number
      longitude: number
      kind?: string
      province?: string
      city?: string
      district?: string
      note?: string
    },
  ) =>
    request<{ place: PlaceDTO }>(`/api/spaces/${encodeURIComponent(slug)}/places`, {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  updatePlace: (
    slug: string,
    placeId: string,
    payload: Partial<{
      name: string
      latitude: number
      longitude: number
      kind: string
      province: string
      city: string
      district: string
      note: string
    }>,
  ) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/places/${encodeURIComponent(placeId)}`,
      { method: 'PATCH', body: JSON.stringify(payload) },
    ),
  deletePlace: (slug: string, placeId: string) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/places/${encodeURIComponent(placeId)}`,
      { method: 'DELETE' },
    ),

  // Trips
  createTrip: (
    slug: string,
    payload: {
      title: string
      startDate: string
      endDate: string
      description?: string
      color?: string | null
      straightLegs?: StraightLeg[]
      waypoints?: string[]
    },
  ) =>
    request<{ id: string; slug: string }>(`/api/spaces/${encodeURIComponent(slug)}/trips`, {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  updateTrip: (
    slug: string,
    tripId: string,
    payload: Partial<{
      title: string
      startDate: string
      endDate: string
      description: string
      color: string | null
      straightLegs: StraightLeg[]
      waypoints: string[]
    }>,
  ) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/trips/${encodeURIComponent(tripId)}`,
      { method: 'PATCH', body: JSON.stringify(payload) },
    ),
  deleteTrip: (slug: string, tripId: string) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/trips/${encodeURIComponent(tripId)}`,
      { method: 'DELETE' },
    ),
  syncRoutes: (slug: string) =>
    request<{ fetched: number; failed: number }>(
      `/api/spaces/${encodeURIComponent(slug)}/routes/sync`,
      { method: 'POST' },
    ),

  // Moments
  createMoment: (
    slug: string,
    payload: {
      tripId?: string | null
      placeId?: string | null
      kind?: 'moment' | 'checkin'
      occurredAt: string
      text?: string
      cost?: CostInfo | null
      mediaIds?: string[]
    },
  ) =>
    request<{ id: string }>(`/api/spaces/${encodeURIComponent(slug)}/moments`, {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  updateMoment: (
    slug: string,
    momentId: string,
    payload: Partial<{
      tripId: string | null
      placeId: string | null
      kind: 'moment' | 'checkin'
      occurredAt: string
      text: string
      cost: CostInfo | null
      mediaIds: string[]
    }>,
  ) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/moments/${encodeURIComponent(momentId)}`,
      { method: 'PATCH', body: JSON.stringify(payload) },
    ),
  deleteMoment: (slug: string, momentId: string) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/moments/${encodeURIComponent(momentId)}`,
      { method: 'DELETE' },
    ),

  // Bills
  createBill: (
    slug: string,
    payload: {
      tripId?: string | null
      momentId?: string | null
      occurredAt: string
      kind?: 'expense' | 'refund'
      amount: number
      currency?: string
      category?: string
      note?: string
    },
  ) =>
    request<{ id: string; bill?: BillDTO }>(`/api/spaces/${encodeURIComponent(slug)}/bills`, {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  deleteBill: (slug: string, billId: string) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/bills/${encodeURIComponent(billId)}`,
      { method: 'DELETE' },
    ),

  // Private Media Upload
  uploadMedia: (slug: string, formData: FormData) =>
    request<{ media: MediaDTO }>(`/api/spaces/${encodeURIComponent(slug)}/media`, {
      method: 'POST',
      body: formData,
    }),
  deleteUnboundMedia: (slug: string, mediaId: string) =>
    request<{ ok: boolean }>(
      `/api/spaces/${encodeURIComponent(slug)}/media/${encodeURIComponent(mediaId)}`,
      { method: 'DELETE' },
    ),
}
