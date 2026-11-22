import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, fetchApi, invalidateApiSession, subscribeApiErrors } from '../src/client/lib/api.ts'

const subscriptions: Array<() => void> = []

afterEach(() => {
  for (const unsubscribe of subscriptions.splice(0)) unsubscribe()
  invalidateApiSession()
  vi.unstubAllGlobals()
})

function listen() {
  const listener = vi.fn()
  subscriptions.push(subscribeApiErrors(listener))
  return listener
}

describe('Web API session handling', () => {
  it('notifies authentication failures for both JSON requests and HTML fragments', async () => {
    const listener = listen()
    vi.stubGlobal('fetch', vi.fn().mockImplementation(async () => Response.json({ error: '登录已过期' }, { status: 401 })))
    await expect(api.getSnapshot('space')).rejects.toMatchObject({ status: 401, message: '登录已过期' })
    await expect(fetchApi('/api/spaces/space/fragments/trip/trip')).rejects.toBeInstanceOf(ApiError)
    expect(listener.mock.calls.map(([error, url]) => [error.status, url])).toEqual([
      [401, '/api/spaces/space/snapshot'],
      [401, '/api/spaces/space/fragments/trip/trip'],
    ])
  })

  it('does not treat incorrect login credentials as an expired active session', async () => {
    const listener = listen()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ error: '密码错误' }, { status: 401 })))
    await expect(api.login({ email: 'user@example.com', password: 'wrong' })).rejects.toMatchObject({ status: 401 })
    expect(listener).not.toHaveBeenCalled()
  })

  it('does not let an old request expire a newly authenticated session', async () => {
    const listener = listen()
    let finish!: (response: Response) => void
    vi.stubGlobal('fetch', vi.fn().mockImplementation(() => new Promise<Response>((resolve) => { finish = resolve })))
    const pending = api.getSnapshot('old-space')
    const rejected = expect(pending).rejects.toMatchObject({ status: 401 })
    invalidateApiSession()
    finish(Response.json({ error: '旧登录失效' }, { status: 401 }))
    await rejected
    expect(listener).not.toHaveBeenCalled()
  })

  it('reports permission failures without converting them into authentication failures', async () => {
    const listener = listen()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ error: '没有空间权限' }, { status: 403 })))
    await expect(api.getSnapshot('space')).rejects.toMatchObject({ status: 403 })
    expect(listener).toHaveBeenCalledWith(expect.objectContaining({ status: 403 }), '/api/spaces/space/snapshot')
  })

  it('surfaces network errors and leaves aborted requests out of global error handling', async () => {
    const listener = listen()
    const failure = new TypeError('Network unavailable')
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(failure))
    await expect(api.getSnapshot('space')).rejects.toBe(failure)
    expect(listener).toHaveBeenCalledWith(expect.objectContaining({ status: 0 }), '/api/spaces/space/snapshot')
    listener.mockClear()
    const controller = new AbortController()
    controller.abort()
    await expect(fetchApi('/api/spaces/space/snapshot', { signal: controller.signal })).rejects.toBe(failure)
    expect(listener).not.toHaveBeenCalled()
  })

  it('keeps omitted PATCH fields absent and includes the session cookie', async () => {
    const fetch = vi.fn().mockResolvedValue(Response.json({ ok: true }))
    vi.stubGlobal('fetch', fetch)
    await api.updateMoment('space/a', 'moment/b', { text: '只改正文' })
    const [url, init] = fetch.mock.calls[0]!
    expect(url).toBe('/api/spaces/space%2Fa/moments/moment%2Fb')
    expect(init.credentials).toBe('include')
    expect(init.method).toBe('PATCH')
    expect(JSON.parse(init.body)).toEqual({ text: '只改正文' })
  })

  it('preserves multipart boundaries and deletes unbound media using encoded resource paths', async () => {
    const fetch = vi.fn().mockImplementation(async () => Response.json({ ok: true }))
    vi.stubGlobal('fetch', fetch)
    const form = new FormData()
    form.append('file', new Blob(['photo']), 'photo.jpg')
    await api.uploadMedia('space', form)
    expect(fetch.mock.calls[0]![1]).toMatchObject({ body: form, credentials: 'include' })
    expect(fetch.mock.calls[0]![1].headers).toBeUndefined()
    await api.deleteUnboundMedia('space/a', 'media/b')
    expect(fetch.mock.calls[1]).toEqual([
      '/api/spaces/space%2Fa/media/media%2Fb', expect.objectContaining({ method: 'DELETE' }),
    ])
  })

  it('rejects malformed successful JSON responses instead of returning an empty result', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('not JSON')))
    await expect(api.listSpaces()).rejects.toBeInstanceOf(SyntaxError)
  })

  it('stops notifying unsubscribed listeners', async () => {
    const listener = vi.fn()
    subscribeApiErrors(listener)()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({}, { status: 401 })))
    await expect(api.listSpaces()).rejects.toMatchObject({ status: 401 })
    expect(listener).not.toHaveBeenCalled()
  })
})
