import { Hono } from 'hono'
import type { AppEnv } from '../env.ts'
import { requireAuth } from '../middleware/auth.ts'

const QQ_NUMBER_RE = /^[1-9]\d{4,10}$/
const AVATAR_CACHE_MAX_AGE = 60 * 60 * 24 * 7 // 7 days
const AVATAR_STALE_WHILE_REVALIDATE = 60 * 60 * 24 // 1 day

export const avatarRoutes = new Hono<AppEnv>()

avatarRoutes.use('*', requireAuth)

function getEdgeCache(): Cache | null {
  try {
    if (typeof caches !== 'undefined' && 'default' in caches) {
      return (caches as unknown as { default: Cache }).default
    }
  } catch {
    // Ignore in environments without Cloudflare Cache API (e.g. vitest)
  }
  return null
}

/**
 * GET /api/avatar/qq/:qq
 * Authenticated same-origin proxy for numeric QQ avatars with 7-day edge + browser caching.
 * Keeps external QQ CDN requests off repeated page reloads and avoids CORS issues during
 * Review share-card canvas exports.
 */
avatarRoutes.get('/qq/:qq', async (c) => {
  const qq = c.req.param('qq').trim()
  if (!QQ_NUMBER_RE.test(qq)) {
    return c.json({ error: '无效的 QQ 号' }, 400)
  }

  const edgeCache = getEdgeCache()
  const cacheKey = new Request(`https://ourtrips-avatar-cache.internal/qq/${qq}?s=640`, {
    method: 'GET',
  })

  if (edgeCache) {
    try {
      const cached = await edgeCache.match(cacheKey)
      if (cached) {
        const headers = new Headers(cached.headers)
        headers.set(
          'Cache-Control',
          `private, max-age=${AVATAR_CACHE_MAX_AGE}, stale-while-revalidate=${AVATAR_STALE_WHILE_REVALIDATE}`,
        )
        return new Response(cached.body, { status: 200, headers })
      }
    } catch {
      // Ignore edge cache read failures and fall through to upstream fetch
    }
  }

  let upstream: Response
  try {
    upstream = await fetch(`https://q1.qlogo.cn/g?b=qq&nk=${encodeURIComponent(qq)}&s=640`, {
      headers: { Accept: 'image/*' },
    })
  } catch {
    return c.json({ error: '头像拉取失败' }, 502)
  }

  const contentType = upstream.headers.get('Content-Type') || ''
  if (!upstream.ok || !contentType.toLowerCase().startsWith('image/')) {
    return c.json({ error: '未找到头像' }, 404)
  }

  const body = await upstream.arrayBuffer()
  if (body.byteLength === 0) {
    return c.json({ error: '头像内容为空' }, 404)
  }

  const responseHeaders = new Headers({
    'Content-Type': contentType,
    'Cache-Control': `private, max-age=${AVATAR_CACHE_MAX_AGE}, stale-while-revalidate=${AVATAR_STALE_WHILE_REVALIDATE}`,
    'X-Content-Type-Options': 'nosniff',
  })

  if (edgeCache) {
    const cacheHeaders = new Headers({
      'Content-Type': contentType,
      'Cache-Control': `public, max-age=${AVATAR_CACHE_MAX_AGE}`,
      'X-Content-Type-Options': 'nosniff',
    })
    const toStore = new Response(body.slice(0), { status: 200, headers: cacheHeaders })
    try {
      c.executionCtx.waitUntil(edgeCache.put(cacheKey, toStore))
    } catch {
      await edgeCache.put(cacheKey, toStore).catch(() => {})
    }
  }

  return new Response(body, { status: 200, headers: responseHeaders })
})
