import { useEffect, useMemo, useRef, useState } from 'react'
import { ChevronDown, ChevronLeft, ChevronRight, MapPin, Plus, Receipt, X } from 'lucide-react'
import { formatCurrency, formatDateZh, formatTimeHM } from '../../shared/geo.ts'
import type { BillDTO, MomentDTO, PlaceDTO, TripDTO } from '../../shared/types.ts'
import { UserAvatar } from './UserAvatar.tsx'
import { createDrawer, createScrollArea, type Drawer } from '../../vendor/drawer/index.ts'
import {
  getChinaCalendarDay,
  getChinaCalendarDayDescription,
  type ChinaCalendarDay,
} from '../lib/china-calendar.ts'

interface CalendarViewProps {
  moments: MomentDTO[]
  bills: BillDTO[]
  trips: TripDTO[]
  placesById: Map<string, PlaceDTO>
  memberEmailsById?: Map<string, string>
  isOrganization: boolean
  initialDateKey?: string | null
  onAddMomentForDate: (dateKey: string) => void
  onEditMoment: (moment: MomentDTO) => void
  onSelectPlaceOnMap: (placeId: string) => void
  onSelectTripOnMap: (tripId: string) => void
  onSelectYearReview: (year: number) => void
  onOpenLightbox: (urls: string[], index: number) => void
}

interface CalendarDay {
  chinaCalendarDay: ChinaCalendarDay | undefined
  dateKey: string
  day: number
  mediaCount: number
  moments: MomentDTO[]
  bills: BillDTO[]
  thumbUrl?: string
}

const WEEKDAYS = ['一', '二', '三', '四', '五', '六', '日']
const weekdayFmt = new Intl.DateTimeFormat('zh-CN', { weekday: 'short' })

function getWeekdayShort(dateKey: string) {
  const [y, m, d] = dateKey.split('-').map(Number)
  if (!y || !m || !d) return ''
  return weekdayFmt.format(new Date(Date.UTC(y, m - 1, d)))
}

function formatShortDate(dateKey: string) {
  return `${Number.parseInt(dateKey.slice(5, 7), 10)}/${Number.parseInt(dateKey.slice(8, 10), 10)}`
}

export function CalendarView({
  moments,
  bills,
  trips,
  placesById,
  memberEmailsById,
  isOrganization,
  initialDateKey,
  onAddMomentForDate,
  onEditMoment,
  onSelectPlaceOnMap,
  onSelectTripOnMap,
  onSelectYearReview,
  onOpenLightbox,
}: CalendarViewProps) {
  const latestMonth = useMemo(() => {
    if (initialDateKey) {
      return {
        year: Number(initialDateKey.slice(0, 4)),
        month: Number(initialDateKey.slice(5, 7)),
      }
    }
    const latest = [...moments].sort((a, b) => b.dateKey.localeCompare(a.dateKey))[0]
    if (latest) {
      return {
        year: Number(latest.dateKey.slice(0, 4)),
        month: Number(latest.dateKey.slice(5, 7)),
      }
    }
    const now = new Date()
    return { year: now.getFullYear(), month: now.getMonth() + 1 }
  }, [moments, initialDateKey])

  const [cursor, setCursor] = useState(latestMonth)
  const [selectedDate, setSelectedDate] = useState<string | null>(initialDateKey ?? null)
  const [pickerOpen, setPickerOpen] = useState(false)

  useEffect(() => {
    if (initialDateKey) {
      setCursor({
        year: Number(initialDateKey.slice(0, 4)),
        month: Number(initialDateKey.slice(5, 7)),
      })
      setSelectedDate(initialDateKey)
    }
  }, [initialDateKey])

  const monthKey = `${cursor.year}-${String(cursor.month).padStart(2, '0')}`
  const today = new Date().toISOString().slice(0, 10)

  const momentsByDate = useMemo(() => {
    const map = new Map<string, MomentDTO[]>()
    for (const m of moments) {
      const list = map.get(m.dateKey) ?? []
      list.push(m)
      map.set(m.dateKey, list)
    }
    return map
  }, [moments])

  const billsByDate = useMemo(() => {
    const map = new Map<string, BillDTO[]>()
    for (const b of bills) {
      const list = map.get(b.dateKey) ?? []
      list.push(b)
      map.set(b.dateKey, list)
    }
    return map
  }, [bills])

  // Active month keys & grouped years for the month picker dropdown
  const activeMonthKeys = useMemo(() => {
    const set = new Set<string>()
    moments.forEach((m) => set.add(m.dateKey.slice(0, 7)))
    bills.forEach((b) => set.add(b.dateKey.slice(0, 7)))
    return set
  }, [moments, bills])

  const pickerYears = useMemo(() => {
    const years = new Set<number>([cursor.year, new Date().getFullYear()])
    activeMonthKeys.forEach((k) => years.add(Number(k.slice(0, 4))))
    return [...years].sort((a, b) => b - a)
  }, [activeMonthKeys, cursor.year])

  const calendarDays = useMemo(() => {
    const daysInMonth = new Date(Date.UTC(cursor.year, cursor.month, 0)).getUTCDate()
    const firstWeekday = (new Date(Date.UTC(cursor.year, cursor.month - 1, 1)).getUTCDay() + 6) % 7
    const list: Array<CalendarDay | undefined> = Array.from({ length: firstWeekday })

    for (let day = 1; day <= daysInMonth; day += 1) {
      const dateKey = `${monthKey}-${String(day).padStart(2, '0')}`
      const dayMoments = momentsByDate.get(dateKey) ?? []
      const dayBills = billsByDate.get(dateKey) ?? []
      const allMedia = dayMoments.flatMap((m) => m.media)
      list.push({
        chinaCalendarDay: getChinaCalendarDay(dateKey),
        dateKey,
        day,
        mediaCount: allMedia.length,
        moments: dayMoments,
        bills: dayBills,
        thumbUrl: allMedia[0]?.thumbUrl,
      })
    }
    while (list.length % 7 !== 0) list.push(undefined)
    return list
  }, [cursor.year, cursor.month, monthKey, momentsByDate, billsByDate])

  // 6th-row folding on desktop when 42 cells: fold row 6 into empty slots of row 1
  const desktopCalendarDays = useMemo(() => {
    if (calendarDays.length !== 42) return calendarDays
    const foldedFirstRow = calendarDays.slice(0, 7).map((d, i) => d ?? calendarDays[35 + i])
    const overflowLeft = calendarDays.slice(35).some((d, i) => d && calendarDays[i])
    if (overflowLeft) return calendarDays
    return [...foldedFirstRow, ...calendarDays.slice(7, 35)]
  }, [calendarDays])

  const activeCalendarDays = useMemo(
    () =>
      calendarDays.filter(
        (d): d is CalendarDay => Boolean(d && (d.moments.length > 0 || d.bills.length > 0)),
      ),
    [calendarDays],
  )

  const agendaDays = useMemo(() => [...activeCalendarDays].reverse(), [activeCalendarDays])

  const activeDateKeys = useMemo(
    () => [...new Set(moments.map((m) => m.dateKey))].sort(),
    [moments],
  )
  const selectedIdx = selectedDate ? activeDateKeys.indexOf(selectedDate) : -1
  const prevActiveDate = selectedIdx > 0 ? activeDateKeys[selectedIdx - 1] : undefined
  const nextActiveDate =
    selectedIdx >= 0 && selectedIdx < activeDateKeys.length - 1
      ? activeDateKeys[selectedIdx + 1]
      : undefined

  const selectedDayMoments = selectedDate ? momentsByDate.get(selectedDate) ?? [] : []
  const selectedDayBills = selectedDate ? billsByDate.get(selectedDate) ?? [] : []
  const selectedTrip = selectedDate
    ? trips.find((t) => t.startDate <= selectedDate && selectedDate <= t.endDate)
    : undefined

  // Gesture drawer & scroll area for the day drawer
  const drawerPopupRef = useRef<HTMLElement>(null)
  const drawerBackdropRef = useRef<HTMLDivElement>(null)
  const drawerScrollRef = useRef<HTMLDivElement>(null)
  const drawerApiRef = useRef<Drawer | null>(null)

  useEffect(() => {
    const popup = drawerPopupRef.current
    if (!popup || !selectedDate) return

    const narrow = window.matchMedia('(max-width: 55.9375rem)')
    const drawer = createDrawer({
      popup,
      backdrop: drawerBackdropRef.current,
      swipeDirection: narrow.matches ? 'down' : 'right',
      modal: narrow.matches,
      disablePointerDismissal: !narrow.matches,
      onOpenChange(open) {
        if (!open) {
          // Wait for drawer exit animation before clearing selectedDate
          setTimeout(() => setSelectedDate(null), 220)
        }
      },
    })
    drawerApiRef.current = drawer
    drawer.open()

    let scrollArea: ReturnType<typeof createScrollArea> | undefined
    if (drawerScrollRef.current && window.matchMedia('(pointer: fine)').matches) {
      scrollArea = createScrollArea({ viewport: drawerScrollRef.current, root: popup })
    }

    const onMediaChange = () => {
      drawer.setSwipeDirection(narrow.matches ? 'down' : 'right')
    }
    narrow.addEventListener('change', onMediaChange)

    return () => {
      narrow.removeEventListener('change', onMediaChange)
      scrollArea?.destroy()
      drawer.destroy()
      drawerApiRef.current = null
    }
  }, [selectedDate])

  const stepMonth = (delta: number) => {
    const d = new Date(Date.UTC(cursor.year, cursor.month - 1 + delta, 1))
    setCursor({ year: d.getUTCFullYear(), month: d.getUTCMonth() + 1 })
  }

  return (
    <main
      className={`calendar-page ${selectedDate ? 'calendar-page--with-drawer' : ''}`}
      style={
        {
          '--calendar-weeks': desktopCalendarDays.length / 7,
          paddingTop: '4.6rem',
          paddingInline: '1.25rem',
          paddingBottom: '2.5rem',
          transition: 'padding-right 450ms var(--ease-out)',
          paddingRight: selectedDate ? 'calc(27rem + 1.5rem)' : '1.25rem',
        } as React.CSSProperties
      }
    >
      <header className="calendar-toolbar" style={{ marginBottom: '1rem' }}>
        <div style={{ width: '4rem' }} />

        <nav className="month-navigation" aria-label="月份导航">
          <button
            type="button"
            className="month-navigation__arrow"
            onClick={() => stepMonth(-1)}
            aria-label="上一个月"
            style={{ background: 'none', border: 0 }}
          >
            <ChevronLeft size={16} />
          </button>

          <details
            className="month-picker"
            open={pickerOpen}
            onToggle={(e) => setPickerOpen((e.target as HTMLDetailsElement).open)}
          >
            <summary>
              {cursor.year} 年 {cursor.month} 月 <ChevronDown size={14} />
            </summary>
            <div className="month-picker__panel">
              {pickerYears.map((y) => (
                <section key={y} className="month-picker__year">
                  <h2>
                    <button
                      type="button"
                      style={{ border: 0, background: 'none', padding: 0, display: 'inline-flex', alignItems: 'center', gap: 2 }}
                      onClick={() => {
                        setPickerOpen(false)
                        onSelectYearReview(y)
                      }}
                    >
                      {y}
                      <ChevronRight size={12} />
                    </button>
                  </h2>
                  <div className="month-picker__months">
                    {Array.from({ length: 12 }, (_, idx) => {
                      const m = idx + 1
                      const key = `${y}-${String(m).padStart(2, '0')}`
                      const isCurrent = key === monthKey
                      const isActive = activeMonthKeys.has(key)
                      return (
                        <button
                          key={key}
                          type="button"
                          className={`month-picker__month ${isCurrent ? 'month-picker__month--current' : ''} ${isActive ? 'month-picker__month--active' : ''}`}
                          style={{ border: 0, background: isCurrent ? 'var(--color-tx)' : 'transparent' }}
                          onClick={() => {
                            setCursor({ year: y, month: m })
                            setPickerOpen(false)
                          }}
                        >
                          {m}
                        </button>
                      )
                    })}
                  </div>
                </section>
              ))}
            </div>
          </details>

          <button
            type="button"
            className="month-navigation__arrow"
            onClick={() => stepMonth(1)}
            aria-label="下一个月"
            style={{ background: 'none', border: 0 }}
          >
            <ChevronRight size={16} />
          </button>
        </nav>

        <div style={{ width: '4rem', textAlign: 'right' }}>
          <button
            type="button"
            className="btn btn-sm"
            onClick={() => {
              const now = new Date()
              setCursor({ year: now.getFullYear(), month: now.getMonth() + 1 })
            }}
          >
            今天
          </button>
        </div>
      </header>

      {/* Desktop 7-column rounded photo grid */}
      <div className="desktop-calendar">
        <div className="weekday-row" aria-hidden="true">
          {WEEKDAYS.map((w) => (
            <span key={w}>{w}</span>
          ))}
        </div>

        <section className="calendar-grid" aria-label={`${cursor.year} 年 ${cursor.month} 月`}>
          {desktopCalendarDays.map((day, idx) => {
            if (!day) {
              return <div key={`empty-${idx}`} className="calendar-day calendar-day--empty" aria-hidden="true" />
            }
            const isSelected = day.dateKey === selectedDate
            const isToday = day.dateKey === today
            const hasActivity = day.moments.length > 0 || day.bills.length > 0
            const chinaDesc = day.chinaCalendarDay
              ? getChinaCalendarDayDescription(day.chinaCalendarDay)
              : undefined

            return (
              <button
                key={day.dateKey}
                type="button"
                className={`calendar-day ${hasActivity ? 'calendar-day--active' : ''} ${isSelected ? 'calendar-day--selected' : ''} ${isToday ? 'calendar-day--today' : ''} ${day.thumbUrl ? 'calendar-day--with-media' : ''}`}
                style={{ textAlign: 'left', padding: undefined }}
                aria-label={`${day.dateKey}${chinaDesc ? `，${chinaDesc}` : ''}`}
                onClick={() => setSelectedDate(day.dateKey)}
              >
                {day.thumbUrl && (
                  <picture className="calendar-day__picture">
                    <img src={day.thumbUrl} alt="" loading="lazy" decoding="async" />
                  </picture>
                )}

                <span className="calendar-day__number">{String(day.day).padStart(2, '0')}</span>

                {day.chinaCalendarDay && (
                  <div className="calendar-day__statuses">
                    <span
                      className={`day-status day-status--${day.chinaCalendarDay.kind}`}
                      style={{
                        fontSize: '0.68rem',
                        padding: '0.1rem 0.35rem',
                        borderRadius: '9999px',
                        background:
                          day.chinaCalendarDay.kind === 'day-off'
                            ? 'rgba(16, 185, 129, 0.16)'
                            : 'rgba(245, 158, 11, 0.16)',
                        color: day.thumbUrl ? '#fff' : 'var(--color-tx-2)',
                      }}
                    >
                      {day.chinaCalendarDay.kind === 'day-off' ? `${day.chinaCalendarDay.name}休` : '班'}
                    </span>
                  </div>
                )}

                {hasActivity && (
                  <div className="calendar-day__summary">
                    {day.moments.length > 0 && (
                      <span className="calendar-day__count mono">{day.moments.length} 条</span>
                    )}
                    {day.mediaCount > 0 && (
                      <span className="calendar-day__media mono">{day.mediaCount} 图</span>
                    )}
                  </div>
                )}
              </button>
            )
          })}
        </section>
      </div>

      {/* Mobile < 56rem Agenda timeline stream */}
      <section className="calendar-agenda" aria-label={`${cursor.year} 年 ${cursor.month} 月日程`}>
        {activeCalendarDays.length > 0 ? (
          <>
            <nav className="calendar-agenda__index" aria-label="本月有记录的日期">
              {activeCalendarDays.map((day) => (
                <button
                  key={day.dateKey}
                  type="button"
                  onClick={() => {
                    document
                      .getElementById(`agenda-${day.dateKey}`)
                      ?.scrollIntoView({ behavior: 'smooth', block: 'start' })
                  }}
                >
                  <span>{String(day.day).padStart(2, '0')}</span>
                </button>
              ))}
            </nav>

            <div className="calendar-agenda__days">
              {agendaDays.map((day) => (
                <section key={day.dateKey} className="calendar-agenda__day" id={`agenda-${day.dateKey}`}>
                  <span className="calendar-agenda__dot" aria-hidden="true" />
                  <h2>
                    <span className="calendar-agenda__date">
                      <time dateTime={day.dateKey}>{formatShortDate(day.dateKey)}</time>
                      <span>{getWeekdayShort(day.dateKey)}</span>
                    </span>
                  </h2>
                  <div className="calendar-agenda__moments">
                    {day.chinaCalendarDay && (
                      <div className="calendar-agenda__statuses">
                        <span className="cost-chip">
                          {getChinaCalendarDayDescription(day.chinaCalendarDay)}
                        </span>
                      </div>
                    )}
                    {day.moments.map((m) => {
                      const place = m.placeId ? placesById.get(m.placeId) : undefined
                      return (
                        <article key={m.id} className="moment-entry">
                          <header className="moment-entry__meta">
                            {isOrganization && (
                              <span className="author-pill">
                                <UserAvatar
                                  name={m.authorName}
                                  color={m.authorAvatarColor}
                                  email={memberEmailsById?.get(m.authorId)}
                                />
                                {m.authorName}
                              </span>
                            )}
                            <time dateTime={m.occurredAt}>{formatTimeHM(m.occurredAt)}</time>
                            {place && (
                              <button
                                type="button"
                                style={{ border: 0, background: 'none', padding: 0, color: 'var(--color-tx-2)', display: 'inline-flex', alignItems: 'center', gap: 3 }}
                                onClick={() => onSelectPlaceOnMap(place.id)}
                              >
                                <MapPin size={12} />
                                {place.name}
                              </button>
                            )}
                          </header>
                          {m.media.length > 0 && (
                            <div className="chat-bubble__media" data-count={m.media.length}>
                              {m.media.map((img, i) => (
                                <img
                                  key={img.id}
                                  src={img.url}
                                  alt=""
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
                          {m.text && <p className="moment-entry__text">{m.text}</p>}
                        </article>
                      )
                    })}
                    {day.bills.length > 0 && (
                      <div className="calendar-agenda__car">
                        {day.bills.map((b) => (
                          <div key={b.id} className="chat-row">
                            <Receipt size={13} />
                            <span className="chat-row__title">
                              {b.category} {b.note}
                            </span>
                            <span className="chat-row__amount">
                              {b.kind === 'refund' ? '+' : ''}
                              {formatCurrency(b.amount, b.currency)}
                            </span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                </section>
              ))}
            </div>
          </>
        ) : (
          <p className="calendar-agenda__empty">本月没有记录。</p>
        )}
      </section>

      {/* Day Drawer */}
      {selectedDate && (
        <>
          <div ref={drawerBackdropRef} className="day-drawer-backdrop" />
          <aside
            ref={drawerPopupRef}
            className="day-drawer"
            aria-label={selectedDate}
            style={{
              position: 'fixed',
              zIndex: 55,
              background: 'var(--color-bg)',
              borderColor: 'var(--color-border)',
            }}
          >
            <div data-drawer-handle />
            <div className="day-drawer__header" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '1rem 1.25rem', borderBottom: '1px solid var(--color-border)' }}>
              <div>
                <div className="mono" style={{ fontSize: '0.75rem', color: 'var(--color-tx-3)' }}>
                  {selectedDate} · {getWeekdayShort(selectedDate)}
                </div>
                <h2 style={{ margin: '0.1rem 0 0', fontSize: '1.05rem', fontWeight: 600 }}>
                  {formatDateZh(selectedDate, true)}
                </h2>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.35rem' }}>
                {prevActiveDate && (
                  <button
                    type="button"
                    className="icon-btn"
                    style={{ width: '1.85rem', height: '1.85rem' }}
                    onClick={() => {
                      setSelectedDate(prevActiveDate)
                      setCursor({
                        year: Number(prevActiveDate.slice(0, 4)),
                        month: Number(prevActiveDate.slice(5, 7)),
                      })
                    }}
                    title="上一个有记录的日子"
                  >
                    <ChevronLeft size={14} />
                  </button>
                )}
                {nextActiveDate && (
                  <button
                    type="button"
                    className="icon-btn"
                    style={{ width: '1.85rem', height: '1.85rem' }}
                    onClick={() => {
                      setSelectedDate(nextActiveDate)
                      setCursor({
                        year: Number(nextActiveDate.slice(0, 4)),
                        month: Number(nextActiveDate.slice(5, 7)),
                      })
                    }}
                    title="下一个有记录的日子"
                  >
                    <ChevronRight size={14} />
                  </button>
                )}
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  onClick={() => onAddMomentForDate(selectedDate)}
                >
                  <Plus size={13} />
                  补记
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  style={{ width: '1.85rem', height: '1.85rem' }}
                  data-drawer-close
                  onClick={() => drawerApiRef.current?.close()}
                >
                  <X size={15} />
                </button>
              </div>
            </div>

            <div
              ref={drawerScrollRef}
              data-drawer-content
              style={{ flex: 1, overflowY: 'auto', padding: '1rem 1.25rem 1.5rem' }}
            >
              {selectedTrip && (
                <button
                  type="button"
                  className="invite-banner"
                  style={{ width: '100%', textAlign: 'left', cursor: 'pointer', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}
                  onClick={() => onSelectTripOnMap(selectedTrip.id)}
                >
                  <span>
                    在旅程 <strong>{selectedTrip.title}</strong> 中
                  </span>
                  <span style={{ fontSize: '0.78rem' }}>查看地图回放 →</span>
                </button>
              )}

              {selectedDayMoments.length === 0 && selectedDayBills.length === 0 ? (
                <div style={{ textAlign: 'center', padding: '2.5rem 1rem', color: 'var(--color-tx-3)', fontSize: '0.86rem' }}>
                  这一天暂无记录，点击右上角「补记」添加照片与回忆。
                </div>
              ) : (
                <div style={{ display: 'flex', flexDirection: 'column', gap: '0.9rem' }}>
                  {selectedDayMoments.map((m) => {
                    const place = m.placeId ? placesById.get(m.placeId) : undefined
                    return (
                      <article
                        key={m.id}
                        style={{
                          padding: '0.85rem 0.95rem',
                          borderRadius: '0.85rem',
                          background: 'var(--color-inline)',
                          border: '1px solid var(--color-border)',
                        }}
                      >
                        <div className="chat-bubble__author">
                          <span className="author-pill">
                            {isOrganization && (
                              <UserAvatar
                                name={m.authorName}
                                color={m.authorAvatarColor}
                                email={memberEmailsById?.get(m.authorId)}
                              />
                            )}
                            <span>{isOrganization ? m.authorName : formatTimeHM(m.occurredAt)}</span>
                            {isOrganization && (
                              <span className="mono" style={{ color: 'var(--color-tx-3)', fontWeight: 400 }}>
                                {formatTimeHM(m.occurredAt)}
                              </span>
                            )}
                          </span>
                          <button
                            type="button"
                            className="btn btn-ghost btn-sm"
                            onClick={() => onEditMoment(m)}
                          >
                            编辑
                          </button>
                        </div>

                        {m.media.length > 0 && (
                          <div className="chat-bubble__media" data-count={m.media.length}>
                            {m.media.map((img, i) => (
                              <img
                                key={img.id}
                                src={img.url}
                                alt=""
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

                        <div className="chat-bubble__meta">
                          {place && (
                            <button
                              type="button"
                              style={{ border: 0, background: 'none', padding: 0, color: 'var(--color-tx-2)', display: 'inline-flex', alignItems: 'center', gap: 3 }}
                              onClick={() => onSelectPlaceOnMap(place.id)}
                            >
                              <MapPin size={12} />
                              {place.name}
                            </button>
                          )}
                          {m.cost?.amount && (
                            <span className="cost-chip mono">
                              {formatCurrency(m.cost.amount, m.cost.currency)}
                            </span>
                          )}
                        </div>
                      </article>
                    )
                  })}

                  {selectedDayBills.map((b) => (
                    <div key={b.id} className="chat-bubble chat-bubble--bill" style={{ marginRight: 0 }}>
                      <div className="chat-row">
                        <Receipt size={13} />
                        <span className="chat-row__title">
                          {b.category} {b.note}
                        </span>
                        <span className="chat-row__amount">
                          {b.kind === 'refund' ? '+' : '-'}
                          {formatCurrency(b.amount, b.currency)}
                        </span>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </aside>
        </>
      )}
    </main>
  )
}
