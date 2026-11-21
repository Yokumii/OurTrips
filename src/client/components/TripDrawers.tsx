import {
  ArrowLeft,
  Edit3,
  MapPin,
  Play,
  Plus,
  Receipt,
  RefreshCw,
  Route,
  Sparkles,
  Trash2,
  X,
} from 'lucide-react'
import {
  formatCurrency,
  formatDateRangeZh,
  formatDateZh,
  formatTimeHM,
} from '../../shared/geo.ts'
import type { BillDTO, MomentDTO, PlaceDTO, TripDTO } from '../../shared/types.ts'
import { UserAvatar } from './UserAvatar.tsx'

// ── Trip List Drawer ────────────────────────────────────────────────────────

interface TripListDrawerProps {
  trips: TripDTO[]
  moments: MomentDTO[]
  selectedYear: number | null
  onClose: () => void
  onSelectTrip: (tripId: string) => void
  onHoverTrip: (tripId: string | null) => void
  onNewTrip: () => void
  onSeedDemo?: () => void
  seeding?: boolean
}

export function TripListDrawer({
  trips,
  moments,
  selectedYear,
  onClose,
  onSelectTrip,
  onHoverTrip,
  onNewTrip,
  onSeedDemo,
  seeding,
}: TripListDrawerProps) {
  const momentsById = new Map(moments.map((m) => [m.id, m]))
  const filtered = selectedYear
    ? trips.filter(
        (t) =>
          Number(t.startDate.slice(0, 4)) <= selectedYear &&
          Number(t.endDate.slice(0, 4)) >= selectedYear,
      )
    : trips

  const grouped = new Map<string, TripDTO[]>()
  for (const trip of filtered) {
    const year = trip.startDate.slice(0, 4)
    const list = grouped.get(year) ?? []
    list.push(trip)
    grouped.set(year, list)
  }

  const totalDays = filtered.reduce((s, t) => s + t.dayCount, 0)
  const totalKm = filtered.reduce((s, t) => s + t.totalKm, 0)

  return (
    <aside className="side-drawer" aria-label="旅程列表">
      <div className="side-drawer__header">
        <div>
          <p className="side-drawer__eyebrow mono">
            {filtered.length} 段旅程 · {totalDays} 天
            {totalKm > 0 ? ` · ${totalKm.toLocaleString('zh-CN')} km` : ''}
          </p>
          <h2 className="side-drawer__title">
            {selectedYear ? `${selectedYear} 年旅程` : '全部旅程'}
          </h2>
        </div>
        <div style={{ display: 'flex', gap: '0.35rem' }}>
          <button type="button" className="btn btn-primary btn-sm" onClick={onNewTrip}>
            <Plus size={14} />
            新旅程
          </button>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <X size={16} />
          </button>
        </div>
      </div>

      <div className="side-drawer__body">
        {filtered.length === 0 ? (
          <div style={{ textAlign: 'center', padding: '2.5rem 1rem', color: 'var(--color-tx-2)' }}>
            <Route size={28} style={{ opacity: 0.4, marginBottom: 10 }} />
            <p style={{ margin: '0 0 1rem', fontSize: '0.88rem' }}>
              这个空间还没有旅程记录。你可以创建第一段旅程，或导入演示数据快速体验。
            </p>
            <div style={{ display: 'flex', gap: '0.5rem', justifyContent: 'center', flexWrap: 'wrap' }}>
              <button type="button" className="btn btn-primary btn-sm" onClick={onNewTrip}>
                <Plus size={14} />
                创建旅程
              </button>
              {onSeedDemo && (
                <button
                  type="button"
                  className="btn btn-sm"
                  disabled={seeding}
                  onClick={onSeedDemo}
                >
                  <Sparkles size={14} />
                  {seeding ? '导入中…' : '一键导入演示旅程'}
                </button>
              )}
            </div>
          </div>
        ) : (
          [...grouped.entries()].map(([year, yearTrips]) => (
            <section key={year} style={{ marginBottom: '1.25rem' }}>
              <h3
                className="mono"
                style={{
                  margin: '0 0 0.45rem 0.5rem',
                  fontSize: '0.78rem',
                  color: 'var(--color-tx-3)',
                  fontWeight: 600,
                }}
              >
                {year}
              </h3>
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.25rem' }}>
                {yearTrips.map((trip) => {
                  const firstPhoto = trip.momentIds
                    .map((id) => momentsById.get(id))
                    .flatMap((m) => m?.media ?? [])[0]
                  return (
                    <button
                      key={trip.id}
                      type="button"
                      className="trip-row"
                      onClick={() => onSelectTrip(trip.id)}
                      onMouseEnter={() => onHoverTrip(trip.id)}
                      onMouseLeave={() => onHoverTrip(null)}
                    >
                      {firstPhoto ? (
                        <img src={firstPhoto.thumbUrl} alt="" className="trip-row__thumb" />
                      ) : (
                        <div className="trip-row__thumb">
                          <Route size={18} />
                        </div>
                      )}
                      <div className="trip-row__info">
                        <div className="trip-row__title">{trip.title}</div>
                        <div className="trip-row__meta mono">
                          {formatDateRangeZh(trip.startDate, trip.endDate)} · {trip.dayCount} 天
                          {trip.placeIds.length > 0 ? ` · ${trip.placeIds.length} 站` : ''}
                          {trip.totalKm > 0 ? ` · ${trip.totalKm} km` : ''}
                        </div>
                      </div>
                    </button>
                  )
                })}
              </div>
            </section>
          ))
        )}
      </div>
    </aside>
  )
}

// ── Trip Details Drawer (TripChat layout) ───────────────────────────────────

interface TripDetailsDrawerProps {
  trip: TripDTO
  moments: MomentDTO[]
  bills: BillDTO[]
  placesById: Map<string, PlaceDTO>
  memberEmailsById?: Map<string, string>
  isOrganization: boolean
  currentUserId: string
  isAdmin: boolean
  syncingRoutes: boolean
  onBack: () => void
  onClose: () => void
  onPlay: (tripId: string, startStopIdx?: number) => void
  onSyncRoutes: () => void
  onSelectPlace: (placeId: string) => void
  onAddMoment: (tripId: string) => void
  onAddBill: (tripId: string) => void
  onEditTrip: (trip: TripDTO) => void
  onDeleteTrip: (tripId: string) => void
  onEditMoment: (moment: MomentDTO) => void
  onDeleteMoment: (momentId: string) => void
  onDeleteBill: (billId: string) => void
  onOpenLightbox: (urls: string[], index: number) => void
}

function verdictText(kind: 'food' | 'general', verdict?: 'good' | 'ok' | 'bad') {
  if (!verdict) return null
  if (kind === 'food') return verdict === 'good' ? '好吃' : verdict === 'ok' ? '还行' : '踩雷'
  return verdict === 'good' ? '值' : verdict === 'ok' ? '还行' : '不值'
}

export function TripDetailsDrawer({
  trip,
  moments,
  bills,
  placesById,
  memberEmailsById,
  isOrganization,
  currentUserId,
  isAdmin,
  syncingRoutes,
  onBack,
  onClose,
  onPlay,
  onSyncRoutes,
  onSelectPlace,
  onAddMoment,
  onAddBill,
  onEditTrip,
  onDeleteTrip,
  onEditMoment,
  onDeleteMoment,
  onDeleteBill,
  onOpenLightbox,
}: TripDetailsDrawerProps) {
  const tripMomentSet = new Set(trip.momentIds)
  const tripMoments = moments
    .filter((m) => tripMomentSet.has(m.id))
    .sort((a, b) => a.occurredAt.localeCompare(b.occurredAt))

  const tripBills = bills
    .filter(
      (b) =>
        b.tripId === trip.id ||
        (!b.tripId && b.dateKey >= trip.startDate && b.dateKey <= trip.endDate),
    )
    .sort((a, b) => a.occurredAt.localeCompare(b.occurredAt))

  // Compute total spending (bills + moment inline costs without duplicate bill)
  const spendByCurrency = new Map<string, number>()
  for (const b of tripBills) {
    const cur = b.currency || 'CNY'
    const delta = b.kind === 'refund' ? -b.amount : b.amount
    spendByCurrency.set(cur, (spendByCurrency.get(cur) ?? 0) + delta)
  }
  for (const m of tripMoments) {
    if (m.cost?.amount) {
      const cur = m.cost.currency || 'CNY'
      spendByCurrency.set(cur, (spendByCurrency.get(cur) ?? 0) + m.cost.amount)
    }
  }
  const primarySpend = [...spendByCurrency.entries()].sort((a, b) => b[1] - a[1])[0]

  const collagePhotos = tripMoments.flatMap((m) => m.media).slice(0, 6)

  // Group moments & bills by day for chat-style timeline
  type TimelineItem =
    | { kind: 'moment'; occurredAt: string; moment: MomentDTO; stopIdx: number }
    | { kind: 'bill'; occurredAt: string; bill: BillDTO }

  const byDay = new Map<string, TimelineItem[]>()
  tripMoments.forEach((m, idx) => {
    const list = byDay.get(m.dateKey) ?? []
    list.push({ kind: 'moment', occurredAt: m.occurredAt, moment: m, stopIdx: idx })
    byDay.set(m.dateKey, list)
  })
  tripBills.forEach((b) => {
    const list = byDay.get(b.dateKey) ?? []
    list.push({ kind: 'bill', occurredAt: b.occurredAt, bill: b })
    byDay.set(b.dateKey, list)
  })

  const sortedDays = [...byDay.entries()]
    .sort((a, b) => a[0].localeCompare(b[0]))
    .map(([dateKey, items]) => ({
      dateKey,
      items: items.sort((a, b) => a.occurredAt.localeCompare(b.occurredAt)),
    }))

  const canDeleteTrip = isAdmin || trip.createdBy === currentUserId

  return (
    <aside className="side-drawer" aria-label={trip.title}>
      <div className="side-drawer__header">
        <div style={{ display: 'flex', alignItems: 'flex-start', gap: '0.5rem', minWidth: 0 }}>
          <button
            type="button"
            className="icon-btn"
            style={{ width: '1.85rem', height: '1.85rem', flexShrink: 0 }}
            onClick={onBack}
            title="返回旅程列表"
          >
            <ArrowLeft size={15} />
          </button>
          <div style={{ minWidth: 0 }}>
            <p className="side-drawer__eyebrow mono">
              {formatDateRangeZh(trip.startDate, trip.endDate)}
            </p>
            <h2 className="side-drawer__title">{trip.title}</h2>
            {trip.description && <p className="side-drawer__sub">{trip.description}</p>}
          </div>
        </div>
        <div style={{ display: 'flex', gap: '0.25rem', flexShrink: 0 }}>
          <button
            type="button"
            className="icon-btn"
            style={{ width: '1.85rem', height: '1.85rem' }}
            onClick={() => onEditTrip(trip)}
            title="编辑旅程"
          >
            <Edit3 size={14} />
          </button>
          {canDeleteTrip && (
            <button
              type="button"
              className="icon-btn"
              style={{ width: '1.85rem', height: '1.85rem', color: 'var(--color-danger)' }}
              onClick={() => {
                if (confirm(`确定删除旅程「${trip.title}」吗？（记录不会被删除）`)) {
                  onDeleteTrip(trip.id)
                }
              }}
              title="删除旅程"
            >
              <Trash2 size={14} />
            </button>
          )}
          <button
            type="button"
            className="icon-btn"
            style={{ width: '1.85rem', height: '1.85rem' }}
            onClick={onClose}
            aria-label="关闭"
          >
            <X size={15} />
          </button>
        </div>
      </div>

      <div className="side-drawer__body">
        {collagePhotos.length > 0 && (
          <div className="trip-collage" data-count={Math.min(collagePhotos.length, 3)}>
            {collagePhotos.map((img, i) => (
              <img
                key={img.id}
                src={img.url}
                alt=""
                loading="lazy"
                onClick={() =>
                  onOpenLightbox(
                    collagePhotos.map((p) => p.url),
                    i,
                  )
                }
              />
            ))}
          </div>
        )}

        <ul className="trip-figures">
          <li>
            <span className="trip-figures__val">
              {trip.dayCount}
              <small>天</small>
            </span>
            <span className="trip-figures__note">{trip.placeIds.length} 个地点</span>
          </li>
          {trip.totalKm > 0 && (
            <li>
              <span className="trip-figures__val">
                {trip.totalKm.toLocaleString('zh-CN')}
                <small>km</small>
              </span>
              <span className="trip-figures__note">
                {trip.drivingKm > 0 ? `驾车 ${trip.drivingKm} km` : '总里程'}
              </span>
            </li>
          )}
          <li>
            <span className="trip-figures__val">
              {tripMoments.length}
              <small>条</small>
            </span>
            <span className="trip-figures__note">{trip.photoCount} 张照片</span>
          </li>
          {primarySpend && primarySpend[1] > 0 && (
            <li>
              <span className="trip-figures__val">
                {formatCurrency(primarySpend[1], primarySpend[0])}
              </span>
              <span className="trip-figures__note">累计花销</span>
            </li>
          )}
        </ul>

        <div className="trip-actions-row">
          <button
            type="button"
            className="btn btn-primary"
            style={{ flex: 1 }}
            disabled={tripMoments.length === 0}
            onClick={() => onPlay(trip.id, 0)}
          >
            <Play size={14} />
            回放旅程
          </button>
          <button
            type="button"
            className="btn"
            onClick={onSyncRoutes}
            disabled={syncingRoutes}
            title="调用 Valhalla / OpenRailRouting 自动规划真实道路与铁路轨迹"
          >
            <RefreshCw size={14} className={syncingRoutes ? 'spin' : ''} />
            {syncingRoutes ? '规划中…' : '规划路线'}
          </button>
        </div>

        <div style={{ display: 'flex', gap: '0.45rem', marginBottom: '1.15rem' }}>
          <button
            type="button"
            className="btn btn-sm"
            style={{ flex: 1 }}
            onClick={() => onAddMoment(trip.id)}
          >
            <Plus size={13} />
            追加记录/照片
          </button>
          <button
            type="button"
            className="btn btn-sm"
            style={{ flex: 1 }}
            onClick={() => onAddBill(trip.id)}
          >
            <Receipt size={13} />
            记一笔花销
          </button>
        </div>

        {/* Chat-style day-by-day stream */}
        {sortedDays.length === 0 ? (
          <div style={{ textAlign: 'center', padding: '1.5rem 1rem', color: 'var(--color-tx-3)', fontSize: '0.85rem' }}>
            这段旅程还没有记录，点击上方「追加记录/照片」开始共同记录吧。
          </div>
        ) : (
          <div className="trip-chat">
            {sortedDays.map((day) => (
              <section key={day.dateKey}>
                <h3 className="chat-day__date">
                  <span>{formatDateZh(day.dateKey)}</span>
                </h3>
                <div className="chat-stack">
                  {day.items.map((item) => {
                    if (item.kind === 'bill') {
                      const b = item.bill
                      const canDel = isAdmin || b.authorId === currentUserId
                      return (
                        <div key={b.id} className="chat-bubble chat-bubble--bill">
                          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: '0.82rem' }}>
                              <Receipt size={13} style={{ color: 'var(--color-tx-3)' }} />
                              <strong>{b.category}</strong>
                              {b.note && <span style={{ color: 'var(--color-tx-2)' }}>{b.note}</span>}
                            </span>
                            <span
                              className="mono"
                              style={{
                                fontWeight: 600,
                                color: b.kind === 'refund' ? 'var(--color-good)' : 'var(--color-tx)',
                              }}
                            >
                              {b.kind === 'refund' ? '+' : '-'}
                              {formatCurrency(b.amount, b.currency)}
                            </span>
                          </div>
                          <div className="chat-bubble__meta" style={{ justifyContent: 'space-between' }}>
                            <span>
                              {isOrganization ? `${b.authorName} · ` : ''}
                              {formatTimeHM(b.occurredAt)}
                            </span>
                            {canDel && (
                              <button
                                type="button"
                                style={{ border: 0, background: 'none', color: 'var(--color-tx-3)', padding: 0, fontSize: '0.72rem' }}
                                onClick={() => onDeleteBill(b.id)}
                              >
                                删除
                              </button>
                            )}
                          </div>
                        </div>
                      )
                    }

                    const m = item.moment
                    const place = m.placeId ? placesById.get(m.placeId) : undefined
                    const vLabel = m.cost ? verdictText(m.cost.kind, m.cost.verdict) : null
                    const canMod = isAdmin || m.authorId === currentUserId

                    return (
                      <article key={m.id} className="chat-bubble chat-bubble--moment">
                        {isOrganization && (
                          <div className="chat-bubble__author">
                            <span className="author-pill">
                              <UserAvatar
                                name={m.authorName}
                                color={m.authorAvatarColor}
                                email={memberEmailsById?.get(m.authorId)}
                              />
                              {m.authorName}
                            </span>
                            <span className="mono" style={{ fontSize: '0.72rem', color: 'var(--color-tx-3)' }}>
                              {formatTimeHM(m.occurredAt)}
                            </span>
                          </div>
                        )}

                        {m.media.length > 0 && (
                          <div className="chat-bubble__media" data-count={m.media.length}>
                            {m.media.map((img, i) => (
                              <img
                                key={img.id}
                                src={img.url}
                                alt=""
                                loading="lazy"
                                onClick={() =>
                                  onOpenLightbox(
                                    m.media.map((x) => x.url),
                                    i,
                                  )
                                }
                              />
                            ))}
                          </div>
                        )}

                        {m.text && <p className="chat-bubble__text">{m.text}</p>}

                        {m.cost && (
                          <div className="chat-bubble__meta">
                            {vLabel && (
                              <span className="cost-chip" data-verdict={m.cost.verdict}>
                                {vLabel}
                              </span>
                            )}
                            {m.cost.items.length > 0 && (
                              <span className="cost-chip">{m.cost.items.join(' · ')}</span>
                            )}
                            {m.cost.amount !== undefined && (
                              <span className="cost-chip mono">
                                {formatCurrency(m.cost.amount, m.cost.currency)}
                                {m.cost.people && m.cost.people > 1
                                  ? ` / ${m.cost.people}人`
                                  : ''}
                              </span>
                            )}
                          </div>
                        )}

                        <div className="chat-bubble__meta" style={{ justifyContent: 'space-between' }}>
                          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
                            {place && (
                              <button
                                type="button"
                                style={{
                                  border: 0,
                                  background: 'none',
                                  padding: 0,
                                  color: 'var(--color-tx-2)',
                                  display: 'inline-flex',
                                  alignItems: 'center',
                                  gap: 3,
                                  fontSize: '0.75rem',
                                }}
                                onClick={() => onSelectPlace(place.id)}
                              >
                                <MapPin size={11} />
                                {place.name}
                              </button>
                            )}
                            {!isOrganization && (
                              <span className="mono">{formatTimeHM(m.occurredAt)}</span>
                            )}
                          </span>

                          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}>
                            <button
                              type="button"
                              style={{
                                border: 0,
                                background: 'none',
                                padding: 0,
                                color: 'var(--color-tx-2)',
                                fontSize: '0.73rem',
                                display: 'inline-flex',
                                alignItems: 'center',
                                gap: 3,
                              }}
                              onClick={() => onPlay(trip.id, item.stopIdx)}
                              title="从这一站开始回放"
                            >
                              <Play size={11} />
                              从此回放
                            </button>
                            {canMod && (
                              <>
                                <button
                                  type="button"
                                  style={{ border: 0, background: 'none', padding: 0, color: 'var(--color-tx-3)', fontSize: '0.73rem' }}
                                  onClick={() => onEditMoment(m)}
                                >
                                  编辑
                                </button>
                                <button
                                  type="button"
                                  style={{ border: 0, background: 'none', padding: 0, color: 'var(--color-danger)', fontSize: '0.73rem' }}
                                  onClick={() => {
                                    if (confirm('确定删除这条记录吗？')) onDeleteMoment(m.id)
                                  }}
                                >
                                  删除
                                </button>
                              </>
                            )}
                          </span>
                        </div>
                      </article>
                    )
                  })}
                </div>
              </section>
            ))}
          </div>
        )}
      </div>
    </aside>
  )
}
