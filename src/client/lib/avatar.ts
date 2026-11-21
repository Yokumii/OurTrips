import { extractQQNumber, getQQAvatarProxyPath } from '../../shared/avatar.ts'

export { extractQQNumber, getQQAvatarProxyPath }

const FAILED_TTL_MS = 30 * 60 * 1000 // 30 minutes negative cache for failed loads
const FAILED_STORAGE_KEY = 'ourtrips:avatar-failed:v1'

const loadedUrls = new Set<string>()
const failedAt = new Map<string, number>()
let hydrated = false

function hydrateFailures() {
  if (hydrated) return
  hydrated = true
  try {
    const raw = sessionStorage.getItem(FAILED_STORAGE_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, number>
    const now = Date.now()
    for (const [url, ts] of Object.entries(parsed)) {
      if (typeof ts === 'number' && now - ts < FAILED_TTL_MS) {
        failedAt.set(url, ts)
      }
    }
  } catch {
    // Ignore storage errors
  }
}

function persistFailures() {
  try {
    const now = Date.now()
    const payload: Record<string, number> = {}
    for (const [url, ts] of failedAt.entries()) {
      if (now - ts < FAILED_TTL_MS) payload[url] = ts
    }
    sessionStorage.setItem(FAILED_STORAGE_KEY, JSON.stringify(payload))
  } catch {
    // Ignore storage errors
  }
}

export function isAvatarUrlLoaded(url: string): boolean {
  return loadedUrls.has(url)
}

export function markAvatarUrlLoaded(url: string) {
  loadedUrls.add(url)
  failedAt.delete(url)
}

export function isAvatarUrlFailed(url: string): boolean {
  hydrateFailures()
  const ts = failedAt.get(url)
  if (!ts) return false
  if (Date.now() - ts >= FAILED_TTL_MS) {
    failedAt.delete(url)
    return false
  }
  return true
}

export function markAvatarUrlFailed(url: string) {
  hydrateFailures()
  loadedUrls.delete(url)
  failedAt.set(url, Date.now())
  persistFailures()
}
