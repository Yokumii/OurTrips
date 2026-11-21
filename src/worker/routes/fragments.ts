import { and, asc, eq } from 'drizzle-orm'
import { Hono } from 'hono'
import { getQQAvatarProxyPath } from '../../shared/avatar.ts'
import {
  countDaysInclusive,
  formatCurrency,
  formatDateZh,
  formatTimeHM,
  getDistanceKm,
  getLegKey,
} from '../../shared/geo.ts'
import type {
  BillDTO,
  CostInfo,
  MediaDTO,
  MomentDTO,
  PlaceDTO,
  StationPoint,
} from '../../shared/types.ts'
import { bills, media, moments, places, trips, users } from '../db/schema.ts'
import type { AppEnv } from '../env.ts'
import { requireSpaceMember } from '../middleware/auth.ts'
import {
  buildTripDTO,
  loadRoutesForTrips,
  resolveTripMoments,
} from '../services/routes.ts'

export const fragmentRoutes = new Hono<AppEnv>()

fragmentRoutes.use('/:slug/*', requireSpaceMember)

function esc(str: string): string {
  return str
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;')
}

function renderChatTail(sent: boolean): string {
  return sent
    ? `<svg class="chat-tail chat-tail--sent" viewBox="0 0 9 16" aria-hidden="true"><path d="M0 0H1C1 9 3.5 14.5 9 16H0Z" /></svg>`
    : `<svg class="chat-tail chat-tail--received" viewBox="0 0 9 16" aria-hidden="true"><path class="chat-tail__fill" d="M8.5 0C8.5 9 6 14.5 0.5 15.5H9V0Z" /><path class="chat-tail__line" d="M8.5 0C8.5 9 6 14.5 0.5 15.5H9" /></svg>`
}

function renderMomentGallery(items: MediaDTO[], maxShown = 9): string {
  if (items.length === 0) return ''
  const shown = items.slice(0, maxShown)
  const extra = items.length - shown.length
  const countClass =
    shown.length === 1
      ? 'moment-gallery--one'
      : shown.length === 2
        ? 'moment-gallery--two'
        : shown.length === 3
          ? 'moment-gallery--three'
          : 'moment-gallery--grid'

  const thumbs = shown
    .map((item, idx) => {
      const more = idx === shown.length - 1 && extra > 0 ? `<span class="moment-gallery__more">+${extra}</span>` : ''
      return `<a class="moment-gallery__item" href="${esc(item.url)}" data-trip-map-lightbox-item data-lightbox-src="${esc(item.url)}" data-lightbox-width="${item.width ?? 1200}" data-lightbox-height="${item.height ?? 900}">
        <img src="${esc(item.url)}" alt="" loading="lazy" decoding="async" />
        ${more}
      </a>`
    })
    .join('')

  return `<div class="moment-gallery ${countClass}" data-count="${shown.length}">${thumbs}</div>`
}

function renderCostRow(cost: CostInfo | null): string {
  if (!cost) return ''
  const isFood = cost.kind === 'food'
  const vMap = isFood
    ? { good: '好吃', ok: '还行', bad: '踩雷' }
    : { good: '值', ok: '还行', bad: '不值' }
  const verdict = cost.verdict ? vMap[cost.verdict] : ''
  const titleParts = [
    cost.items.join('、') || (isFood ? '美食' : '花费'),
    verdict,
    cost.people && cost.people > 1 ? `${cost.people} 人` : '',
  ].filter(Boolean)
  const amount =
    cost.amount !== undefined ? formatCurrency(cost.amount, cost.currency || 'CNY') : ''
  const icon = isFood ? 'i-lucide-utensils' : 'i-lucide-receipt'
  return `<div class="chat-row">
    <span class="${icon}" aria-hidden="true"></span>
    <span class="chat-row__title">${esc(titleParts.join(' · '))}</span>
    ${amount ? `<span class="chat-row__amount">${esc(amount)}</span>` : ''}
  </div>`
}

function renderAuthorHeader(m: MomentDTO, isOrg: boolean, authorEmail?: string): string {
  if (!isOrg) return ''
  const avatarUrl = getQQAvatarProxyPath(authorEmail)
  const avatarImg = avatarUrl
    ? `<img class="ourtrips-frag-dot__img" src="${esc(avatarUrl)}" alt="" loading="lazy" decoding="async" onerror="this.remove()" />`
    : ''
  return `<div class="ourtrips-frag-author">
    <span class="ourtrips-frag-dot" style="background:${esc(m.authorAvatarColor)}">${esc(m.authorName.slice(0, 1))}${avatarImg}</span>
    <span>${esc(m.authorName)}</span>
  </div>`
}

function renderMomentEntryHtml(
  m: MomentDTO,
  opts: {
    spaceSlug: string
    place?: PlaceDTO
    trip?: { id: string; title: string }
    isOrg: boolean
    canEdit: boolean
    showPlaceLink?: boolean
    authorEmail?: string
  },
): string {
  const time = formatTimeHM(m.occurredAt)
  const dateLabel = formatDateZh(m.dateKey, true)
  const mapBase = `/s/${encodeURIComponent(opts.spaceSlug)}/map`
  const placeLink =
    opts.showPlaceLink && opts.place
      ? `<a class="moment-entry__place" href="${mapBase}/place/${encodeURIComponent(opts.place.id)}/" data-trip-map-place-link="${esc(opts.place.id)}"><span class="i-lucide-map-pin" aria-hidden="true"></span>${esc(opts.place.name)}</a>`
      : ''
  const tripLink = opts.trip
    ? `<a class="moment-entry__trip" href="/s/${encodeURIComponent(opts.spaceSlug)}/trip/${encodeURIComponent(opts.trip.id)}/" data-trip-map-trip-pick="${esc(opts.trip.id)}"><span class="i-lucide-route" aria-hidden="true"></span>${esc(opts.trip.title)}</a>`
    : ''
  const costHtml = m.cost ? `<div class="chat-bills" style="margin-top:0.45rem">${renderCostRow(m.cost)}</div>` : ''
  const editBtns = opts.canEdit
    ? `<span class="ourtrips-frag-actions">
        <button type="button" data-ourtrips-edit-moment="${esc(m.id)}">编辑</button>
        <button type="button" class="is-danger" data-ourtrips-delete-moment="${esc(m.id)}">删除</button>
      </span>`
    : ''

  return `<article class="moment-entry">
    <header class="moment-entry__meta">
      ${renderAuthorHeader(m, opts.isOrg, opts.authorEmail)}
      <time datetime="${esc(m.occurredAt)}">${esc(dateLabel)}${time ? ` ${esc(time)}` : ''}</time>
      ${placeLink}
      ${tripLink}
      ${editBtns}
    </header>
    ${renderMomentGallery(m.media, 9)}
    ${m.text ? `<p class="moment-entry__text">${esc(m.text).replaceAll('\n', '<br />')}</p>` : ''}
    ${costHtml}
  </article>`
}

async function loadSpaceCore(db: AppEnv['Variables']['db'], spaceId: string, spaceSlug: string) {
  const [placeRows, tripRows, momentRows, mediaRows, billRows] = await Promise.all([
    db.select().from(places).where(eq(places.spaceId, spaceId)),
    db.select().from(trips).where(eq(trips.spaceId, spaceId)),
    db
      .select({
        moment: moments,
        authorName: users.name,
        authorAvatarColor: users.avatarColor,
        authorEmail: users.email,
      })
      .from(moments)
      .innerJoin(users, eq(moments.authorId, users.id))
      .where(eq(moments.spaceId, spaceId))
      .orderBy(asc(moments.occurredAt)),
    db
      .select()
      .from(media)
      .where(eq(media.spaceId, spaceId))
      .orderBy(asc(media.sortOrder), asc(media.createdAt)),
    db
      .select({
        bill: bills,
        authorName: users.name,
        authorAvatarColor: users.avatarColor,
      })
      .from(bills)
      .innerJoin(users, eq(bills.authorId, users.id))
      .where(eq(bills.spaceId, spaceId))
      .orderBy(asc(bills.occurredAt)),
  ])

  const placeDTOs: PlaceDTO[] = placeRows.map((p) => ({
    ...p,
    station: p.stationJson ? (JSON.parse(p.stationJson) as StationPoint) : null,
  }))
  const placesById = new Map(placeDTOs.map((p) => [p.id, p]))

  const mediaByMoment = new Map<string, MediaDTO[]>()
  for (const m of mediaRows) {
    if (!m.momentId) continue
    const list = mediaByMoment.get(m.momentId) ?? []
    list.push({
      id: m.id,
      momentId: m.momentId,
      url: `/api/spaces/${encodeURIComponent(spaceSlug)}/media/${m.id}`,
      thumbUrl: `/api/spaces/${encodeURIComponent(spaceSlug)}/media/${m.id}?variant=thumb`,
      mimeType: m.mimeType,
      width: m.width,
      height: m.height,
      sortOrder: m.sortOrder,
    })
    mediaByMoment.set(m.momentId, list)
  }

  const authorEmailByUserId = new Map<string, string>()
  const momentDTOs: MomentDTO[] = momentRows.map(
    ({ moment, authorName, authorAvatarColor, authorEmail }) => {
      authorEmailByUserId.set(moment.authorId, authorEmail)
      return {
        ...moment,
        authorName,
        authorAvatarColor,
        cost: moment.costJson ? (JSON.parse(moment.costJson) as CostInfo) : null,
        media: mediaByMoment.get(moment.id) ?? [],
      }
    },
  )

  const billDTOs: BillDTO[] = billRows.map(({ bill, authorName, authorAvatarColor }) => ({
    ...bill,
    authorName,
    authorAvatarColor,
  }))

  return { placeDTOs, placesById, tripRows, momentDTOs, billDTOs, authorEmailByUserId }
}

// ── 1. Place Drawer HTML Fragment ───────────────────────────────────────────

fragmentRoutes.get('/:slug/fragments/place/:placeId', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const placeId = c.req.param('placeId')
  const { placesById, tripRows, momentDTOs, authorEmailByUserId } = await loadSpaceCore(c.get('db'), space.id, space.slug)
  const place = placesById.get(placeId)
  if (!place) return c.html('<p class="trip-map-drawer__message">找不到该地点。</p>', 404)

  const isOrg = space.type === 'organization'
  const isAdmin = space.role === 'owner' || space.role === 'admin'
  const canDeletePlace = isAdmin || place.createdBy === user.id

  const placeMoments = momentDTOs
    .filter((m) => m.placeId === placeId)
    .sort((a, b) => b.occurredAt.localeCompare(a.occurredAt))

  // Map each moment to its trip
  const tripByMoment = new Map<string, { id: string; title: string }>()
  for (const t of tripRows) {
    for (const m of resolveTripMoments(t, momentDTOs)) {
      tripByMoment.set(m.id, { id: t.id, title: t.title })
    }
  }

  const actionsBar = `<div class="ourtrips-drawer-toolbar">
    <button type="button" class="ourtrips-pill-btn is-primary" data-ourtrips-add-moment-place="${esc(placeId)}">+ 在此记一笔</button>
    ${canDeletePlace ? `<button type="button" class="ourtrips-pill-btn is-danger" data-ourtrips-delete-place="${esc(placeId)}">删除地点</button>` : ''}
  </div>`

  const body =
    placeMoments.length === 0
      ? '<p class="trip-map-drawer__message">这个地点还没有记录，点击上方按钮添加第一条。</p>'
      : placeMoments
          .map((m) =>
            renderMomentEntryHtml(m, {
              spaceSlug: space.slug,
              place,
              trip: tripByMoment.get(m.id),
              isOrg,
              canEdit: isAdmin || m.authorId === user.id,
              showPlaceLink: false,
              authorEmail: authorEmailByUserId.get(m.authorId),
            }),
          )
          .join('')

  return c.html(`${actionsBar}<div class="ourtrips-moment-list">${body}</div>`)
})

// ── 2. Trip Details + TripChat HTML Fragment ────────────────────────────────

fragmentRoutes.get('/:slug/fragments/trip/:tripId', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const tripId = c.req.param('tripId')
  const db = c.get('db')
  const { placesById, tripRows, momentDTOs, billDTOs, authorEmailByUserId } = await loadSpaceCore(
    db,
    space.id,
    space.slug,
  )
  const rawTrip = tripRows.find((t) => t.id === tripId || t.slug === tripId)
  if (!rawTrip) return c.html('<p class="trip-map-drawer__message">找不到该旅程。</p>', 404)

  const routeCache = await loadRoutesForTrips(db, [rawTrip], momentDTOs, placesById)
  const trip = buildTripDTO(rawTrip, momentDTOs, placesById, routeCache)
  const tripMoments = resolveTripMoments(rawTrip, momentDTOs)
  const tripBills = billDTOs
    .filter(
      (b) =>
        b.tripId === trip.id ||
        (!b.tripId && b.dateKey >= trip.startDate && b.dateKey <= trip.endDate),
    )
    .sort((a, b) => a.occurredAt.localeCompare(b.occurredAt))

  const isOrg = space.type === 'organization'
  const isAdmin = space.role === 'owner' || space.role === 'admin'
  const canDeleteTrip = isAdmin || trip.createdBy === user.id

  // Total spending
  const spendMap = new Map<string, number>()
  for (const b of tripBills) {
    const cur = b.currency || 'CNY'
    spendMap.set(cur, (spendMap.get(cur) ?? 0) + (b.kind === 'refund' ? -b.amount : b.amount))
  }
  for (const m of tripMoments) {
    if (m.cost?.amount) {
      const cur = m.cost.currency || 'CNY'
      spendMap.set(cur, (spendMap.get(cur) ?? 0) + m.cost.amount)
    }
  }
  const primarySpend = [...spendMap.entries()].sort((a, b) => b[1] - a[1])[0]

  // Cover collage
  const covers = tripMoments.flatMap((m) => m.media).slice(0, 3)
  const collageHtml =
    covers.length > 0
      ? `<div class="trip-cover-collage" data-count="${covers.length}">
          ${covers
            .map(
              (img) => `<a class="trip-cover-collage__item" href="${esc(img.url)}" data-trip-map-lightbox-item data-lightbox-src="${esc(img.url)}">
                <img src="${esc(img.url)}" alt="" loading="lazy" />
              </a>`,
            )
            .join('')}
        </div>`
      : ''

  const figures: Array<{ value: string; unit?: string; note: string }> = [
    { value: String(trip.dayCount), unit: '天', note: `${trip.placeIds.length} 个地点` },
  ]
  if (trip.totalKm > 0) {
    figures.push({
      value: trip.totalKm.toLocaleString('zh-CN'),
      unit: '公里',
      note: trip.drivingKm > 0 ? `自驾 ${trip.drivingKm} km` : '总里程',
    })
  }
  figures.push({
    value: String(tripMoments.length),
    unit: '条',
    note: `${trip.photoCount} 张照片`,
  })
  if (primarySpend && primarySpend[1] > 0) {
    figures.push({
      value: formatCurrency(primarySpend[1], primarySpend[0]),
      note: `${tripBills.length} 笔账单`,
    })
  }

  const playHref = `/s/${encodeURIComponent(space.slug)}/trip/${encodeURIComponent(trip.id)}/play/`
  const mapBase = `/s/${encodeURIComponent(space.slug)}/map`

  // Group into days for TripChat
  type DayItem =
    | { kind: 'moment'; occurredAt: string; moment: MomentDTO }
    | { kind: 'bill'; occurredAt: string; bill: BillDTO }

  const byDay = new Map<string, DayItem[]>()
  for (const m of tripMoments) {
    const list = byDay.get(m.dateKey) ?? []
    list.push({ kind: 'moment', occurredAt: m.occurredAt, moment: m })
    byDay.set(m.dateKey, list)
  }
  for (const b of tripBills) {
    const list = byDay.get(b.dateKey) ?? []
    list.push({ kind: 'bill', occurredAt: b.occurredAt, bill: b })
    byDay.set(b.dateKey, list)
  }

  const daysHtml = [...byDay.entries()]
    .sort((a, b) => a[0].localeCompare(b[0]))
    .map(([dateKey, items]) => {
      items.sort((a, b) => a.occurredAt.localeCompare(b.occurredAt))
      const bubblesHtml = items
        .map((item, idx) => {
          if (item.kind === 'bill') {
            const b = item.bill
            const canDel = isAdmin || b.authorId === user.id
            return `<div class="chat-received">
              <div class="chat-bubble chat-bubble--received">
                <div class="chat-bubble__body">
                  <div class="chat-bubble__content">
                    <div class="chat-row">
                      <span class="i-lucide-receipt" aria-hidden="true"></span>
                      <span class="chat-row__title">${esc(b.category)}${b.note ? ` · ${esc(b.note)}` : ''}${isOrg ? ` (${esc(b.authorName)})` : ''}</span>
                      <span class="chat-row__amount">${b.kind === 'refund' ? '+' : ''}${esc(formatCurrency(b.amount, b.currency))}</span>
                    </div>
                    ${canDel ? `<div class="ourtrips-bubble-ops"><button type="button" class="is-danger" data-ourtrips-delete-bill="${esc(b.id)}">删除</button></div>` : ''}
                  </div>
                </div>
                ${renderChatTail(false)}
              </div>
            </div>`
          }

          const m = item.moment
          const prevIsSent = idx > 0 && items[idx - 1]!.kind === 'moment'
          const nextIsSent = idx < items.length - 1 && items[idx + 1]!.kind === 'moment'
          const place = m.placeId ? placesById.get(m.placeId) : undefined
          const time = formatTimeHM(m.occurredAt)
          const hasMedia = m.media.length > 0
          const hasFoot = Boolean(m.cost)
          const canMod = isAdmin || m.authorId === user.id
          const footText = [place?.name, time].filter(Boolean).join(' ')
          const footSpace = `"${footText.replaceAll('\\', '\\\\').replaceAll('"', '\\"')}"`

          return `<article class="chat-sent ${prevIsSent ? 'chat-sent--joined-above' : ''}" data-trip-map-stop-entry="${esc(m.id)}">
            <div class="chat-actions">
              <a class="chat-action" href="${playHref}${encodeURIComponent(m.id)}/" data-trip-map-stop-play="${esc(trip.id)}" data-trip-map-stop="${esc(m.id)}" aria-label="从这里回放" title="从这里回放">
                <span class="i-lucide-play" aria-hidden="true"></span>
              </a>
              ${
                canMod
                  ? `<button type="button" class="chat-action" data-ourtrips-edit-moment="${esc(m.id)}" aria-label="编辑" title="编辑"><span class="i-lucide-pencil" aria-hidden="true"></span></button>`
                  : ''
              }
            </div>
            <div class="chat-bubble chat-bubble--sent ${hasMedia || hasFoot ? 'chat-bubble--fill' : ''} ${prevIsSent ? 'chat-bubble--joined-above' : ''} ${nextIsSent ? 'chat-bubble--joined-below' : ''}">
              <div class="chat-bubble__body">
                ${renderMomentGallery(m.media, 3)}
                <div class="chat-bubble__content">
                  ${renderAuthorHeader(m, isOrg, authorEmailByUserId.get(m.authorId))}
                  <div class="chat-moment__words ${!m.text.trim() ? 'chat-moment__words--empty' : ''}" style="--chat-foot: ${esc(footSpace)}">
                    ${m.text ? `<p>${esc(m.text).replaceAll('\n', '<br />')}</p>` : ''}
                    <div class="chat-moment__foot">
                      ${place ? `<a href="${mapBase}/place/${encodeURIComponent(place.id)}/" data-trip-map-place-link="${esc(place.id)}">${esc(place.name)}</a>` : ''}
                      ${time ? `<time datetime="${esc(m.occurredAt)}">${esc(time)}</time>` : ''}
                    </div>
                  </div>
                  ${hasFoot ? `<div class="chat-bills">${renderCostRow(m.cost)}</div>` : ''}
                  ${
                    canMod
                      ? `<div class="ourtrips-bubble-ops">
                          <button type="button" data-ourtrips-edit-moment="${esc(m.id)}">编辑</button>
                          <button type="button" class="is-danger" data-ourtrips-delete-moment="${esc(m.id)}">删除</button>
                        </div>`
                      : ''
                  }
                </div>
              </div>
              ${!nextIsSent ? renderChatTail(true) : ''}
            </div>
          </article>`
        })
        .join('')

      return `<section class="chat-day" aria-label="${esc(formatDateZh(dateKey))}">
        <h2 class="chat-date"><span>${esc(formatDateZh(dateKey))}</span></h2>
        ${bubblesHtml}
      </section>`
    })
    .join('')

  return c.html(`<div class="trip-details">
    ${collageHtml}
    ${trip.description ? `<p style="margin:0 0 0.75rem;font-size:0.85rem;color:var(--color-tx-2)">${esc(trip.description)}</p>` : ''}
    <ul class="trip-details__figures" data-figures="${figures.length}" style="--figure-columns: ${Math.max(3, figures.length)}">
      ${figures
        .map(
          (f) => `<li>
            <span class="trip-details__figure">${esc(f.value)}${f.unit ? `<small>${esc(f.unit)}</small>` : ''}</span>
            <span class="trip-details__note">${esc(f.note)}</span>
          </li>`,
        )
        .join('')}
    </ul>
    <a class="trip-details__play" href="${playHref}" data-trip-map-stop-play="${esc(trip.id)}">
      <span class="i-lucide-play" aria-hidden="true"></span>
      回放旅程
    </a>
    <div class="ourtrips-drawer-toolbar" style="margin-top:0.65rem">
      <button type="button" class="ourtrips-pill-btn" data-ourtrips-add-moment-trip="${esc(trip.id)}">+ 记录</button>
      <button type="button" class="ourtrips-pill-btn" data-ourtrips-add-bill-trip="${esc(trip.id)}">+ 记账</button>
      <button type="button" class="ourtrips-pill-btn" data-ourtrips-sync-routes="1">规划路线</button>
      <button type="button" class="ourtrips-pill-btn" data-ourtrips-edit-trip="${esc(trip.id)}">编辑</button>
      ${canDeleteTrip ? `<button type="button" class="ourtrips-pill-btn is-danger" data-ourtrips-delete-trip="${esc(trip.id)}">删除</button>` : ''}
    </div>
  </div>
  <div class="trip-chat">${daysHtml || '<p class="trip-map-drawer__message">这段旅程还没有记录，点击上方「+ 记录」开始记录。</p>'}</div>`)
})

// ── 3. Period Moments HTML Fragment (Year + Months) ─────────────────────────

fragmentRoutes.get('/:slug/fragments/moments/:year', async (c) => {
  const space = c.get('space')!
  const user = c.get('user')!
  const year = Number(c.req.param('year'))
  if (!Number.isFinite(year)) return c.html('', 400)

  const { placesById, tripRows, momentDTOs, authorEmailByUserId } = await loadSpaceCore(c.get('db'), space.id, space.slug)
  const isOrg = space.type === 'organization'
  const isAdmin = space.role === 'owner' || space.role === 'admin'
  const mapBase = `/s/${encodeURIComponent(space.slug)}/map`

  const yearMoments = momentDTOs.filter((m) => m.dateKey.startsWith(`${year}-`))
  const tripByMoment = new Map<string, { id: string; title: string }>()
  for (const t of tripRows) {
    for (const m of resolveTripMoments(t, momentDTOs)) {
      tripByMoment.set(m.id, { id: t.id, title: t.title })
    }
  }

  const byMonth = new Map<number, MomentDTO[]>()
  for (const m of yearMoments) {
    const mon = Number.parseInt(m.dateKey.slice(5, 7), 10)
    const list = byMonth.get(mon) ?? []
    list.push(m)
    byMonth.set(mon, list)
  }
  const months = [...byMonth.entries()]
    .sort((a, b) => b[0] - a[0])
    .map(([month, list]) => ({ month, list: [...list].reverse() }))

  const navHtml = `<nav class="map-moments__months" aria-label="${year} 年按月份查看">
    <a class="map-moments__month" href="${mapBase}/${year}/" data-trip-map-month-all aria-current="true">全年</a>
    ${[...months]
      .reverse()
      .map(
        ({ month, list }) =>
          `<a class="map-moments__month map-moments__month--number" href="${mapBase}/${year}/${String(month).padStart(2, '0')}/" data-trip-map-month="${month}" aria-label="${month} 月" title="${month} 月 ${list.length} 条记录">${month}</a>`,
      )
      .join('')}
  </nav>`

  const sectionsHtml = months
    .map(
      ({ month, list }) => `<section data-trip-map-moments-month="${month}" data-trip-map-count="${list.length}">
        <h2 class="map-moments__heading" data-trip-map-moments-heading>
          <span>${month} 月</span>
          <small>${list.length} 条记录</small>
        </h2>
        <div class="ourtrips-moment-list">
          ${list
            .map((m) =>
              renderMomentEntryHtml(m, {
                spaceSlug: space.slug,
                place: m.placeId ? placesById.get(m.placeId) : undefined,
                trip: tripByMoment.get(m.id),
                isOrg,
                canEdit: isAdmin || m.authorId === user.id,
                showPlaceLink: true,
                authorEmail: authorEmailByUserId.get(m.authorId),
              }),
            )
            .join('')}
        </div>
      </section>`,
    )
    .join('')

  return c.html(`${navHtml}${sectionsHtml}`)
})

// ── 4. TripData JSON for Trip Player ────────────────────────────────────────

fragmentRoutes.get('/:slug/trips/:tripId/data.json', async (c) => {
  const space = c.get('space')!
  const tripId = c.req.param('tripId')
  const db = c.get('db')
  const { placesById, tripRows, momentDTOs } = await loadSpaceCore(db, space.id, space.slug)
  const rawTrip = tripRows.find((t) => t.id === tripId || t.slug === tripId)
  if (!rawTrip) return c.json({ error: '旅程不存在' }, 404)

  const routeCache = await loadRoutesForTrips(db, [rawTrip], momentDTOs, placesById)
  const tripMoments = resolveTripMoments(rawTrip, momentDTOs).filter(
    (m) => m.placeId && placesById.has(m.placeId),
  )

  let straightLegs: Array<{ from: string; to: string; mode: 'plane' | 'ferry' | 'train' }> = []
  try {
    straightLegs = JSON.parse(rawTrip.straightLegsJson || '[]')
  } catch {}
  const straightMap = new Map(straightLegs.map((l) => [`${l.from}->${l.to}`, l.mode]))

  const startMs = Date.parse(`${rawTrip.startDate}T00:00:00Z`)
  const toDay = (dateKey: string) =>
    Math.max(1, Math.round((Date.parse(`${dateKey}T00:00:00Z`) - startMs) / 86_400_000) + 1)

  const stops = tripMoments.map((m) => {
    const place = placesById.get(m.placeId!)!
    return {
      anchor: m.id,
      dateKey: m.dateKey,
      day: toDay(m.dateKey),
      href: `/s/${encodeURIComponent(space.slug)}/calendar`,
      images: m.media.map((img) => ({
        alt: m.text.slice(0, 60) || place.name,
        height: img.height ?? 900,
        src: img.url,
        srcset: img.url,
        thumbnail: img.thumbUrl,
        width: img.width ?? 1200,
      })),
      places: [{ latitude: place.latitude, longitude: place.longitude, name: place.name }],
      text: space.type === 'organization' && m.text ? `${m.authorName}：${m.text}` : m.text,
      time: formatTimeHM(m.occurredAt) || undefined,
      waypoints: [],
    }
  })

  // Build legs between consecutive stop places
  const allStopPlaces = stops.map((s) => ({
    id: tripMoments.find((m) => m.id === s.anchor)!.placeId!,
    place: placesById.get(tripMoments.find((m) => m.id === s.anchor)!.placeId!)!,
  }))

  const legs: Array<{ line: [number, number][] | null; mode: 'car' | 'train' | 'plane' | 'ferry' }> = []
  let drivingKm = 0
  let drivingSec = 0

  for (let i = 1; i < allStopPlaces.length; i += 1) {
    const from = allStopPlaces[i - 1]!
    const to = allStopPlaces[i]!
    const dist = getDistanceKm(
      [from.place.longitude, from.place.latitude],
      [to.place.longitude, to.place.latitude],
    )
    const explicit = straightMap.get(`${from.id}->${to.id}`)
    const mode = explicit ?? (dist > 1100 ? 'plane' : 'car')

    if (mode === 'plane' || mode === 'ferry' || from.id === to.id) {
      legs.push({ line: null, mode })
      continue
    }

    const key = getLegKey(from.place, to.place, mode)
    const cached = routeCache.get(key)
    let line: [number, number][] | null = null
    if (cached && !cached.noRoute) {
      try {
        const parsed = JSON.parse(cached.coordinatesJson) as [number, number][]
        if (parsed.length >= 2) line = parsed
      } catch {}
    }
    legs.push({ line, mode })
    if (mode === 'car') {
      drivingKm += cached?.distance ? cached.distance / 1000 : dist
      drivingSec += cached?.duration ? cached.duration : (dist / 75) * 3600
    }
  }

  const covers = stops.flatMap((s) => s.images).slice(0, 6)
  const uniquePlaceCount = new Set(allStopPlaces.map((x) => x.id)).size

  return c.json({
    covers,
    dayCount: countDaysInclusive(rawTrip.startDate, rawTrip.endDate),
    drivingHours: Math.round((drivingSec / 3600) * 10) / 10,
    drivingKm: Math.round(drivingKm),
    end: rawTrip.endDate,
    id: rawTrip.id,
    legs,
    photoCount: stops.reduce((s, st) => s + st.images.length, 0),
    placeCount: uniquePlaceCount,
    start: rawTrip.startDate,
    stops,
    title: rawTrip.title,
    trailingWaypoints: [],
    weather: {},
  })
})
