import { useEffect, useMemo, useRef, useState } from 'react'
import { domToPng } from 'modern-screenshot'
import { Download, Users } from 'lucide-react'
import { aggregateSpending, formatCurrency, formatDateZh } from '../../shared/geo.ts'
import type { BillDTO, MomentDTO, PlaceDTO, SpaceMemberDTO, TripDTO } from '../../shared/types.ts'
import { UserAvatar } from './UserAvatar.tsx'
import { buildFogOfWar, type FogRegions } from '../../vendor/trip-map/index.ts'
import { buildRouteGlyph, buildYearMap, type TripLine } from '../lib/year-map.ts'

interface ReviewViewProps {
  spaceName: string
  isOrganization: boolean
  members: SpaceMemberDTO[]
  places: PlaceDTO[]
  trips: TripDTO[]
  moments: MomentDTO[]
  bills: BillDTO[]
  initialYear?: number | 'all'
  onSelectTripOnMap: (tripId: string) => void
  onOpenCalendarDate: (dateKey: string) => void
  onOpenLightbox: (urls: string[], index: number) => void
}

const numberFormat = new Intl.NumberFormat('zh-CN')
const fmt = (n: number) => numberFormat.format(n)

function stripCitySuffix(name: string): string {
  return name.replace(/(?:市|自治州|地区|盟|特别行政区)$/, '')
}

/** Draw a 2-row photo collage dataURL for the giant cutout year numeral (.year-hero h1.is-collage). */
function useCollageDataUrl(photoUrls: string[]): string | null {
  const [url, setUrl] = useState<string | null>(null)
  const key = photoUrls.slice(0, 12).join('|')

  useEffect(() => {
    const picks = photoUrls.slice(0, 12)
    if (picks.length === 0) {
      setUrl(null)
      return
    }
    let cancelled = false

    Promise.all(
      picks.map(
        (src) =>
          new Promise<HTMLImageElement | null>((resolve) => {
            const img = new Image()
            img.crossOrigin = 'anonymous'
            img.onload = () => resolve(img)
            img.onerror = () => resolve(null)
            img.src = src
          }),
      ),
    ).then((loaded) => {
      if (cancelled) return
      const valid = loaded.filter((i): i is HTMLImageElement => i !== null)
      if (valid.length === 0) {
        setUrl(null)
        return
      }
      const cols = Math.min(6, Math.max(3, Math.ceil(valid.length / 2)))
      const rows = 2
      const tile = 160
      const canvas = document.createElement('canvas')
      canvas.width = cols * tile
      canvas.height = rows * tile
      const ctx = canvas.getContext('2d')
      if (!ctx) return

      for (let i = 0; i < cols * rows; i += 1) {
        const img = valid[i % valid.length]!
        const c = i % cols
        const r = Math.floor(i / cols)
        const side = Math.min(img.naturalWidth || img.width || 1, img.naturalHeight || img.height || 1)
        const sx = ((img.naturalWidth || img.width) - side) / 2
        const sy = ((img.naturalHeight || img.height) - side) / 2
        ctx.drawImage(img, sx, sy, side, side, c * tile, r * tile, tile, tile)
      }
      try {
        setUrl(canvas.toDataURL('image/jpeg', 0.85))
      } catch {
        setUrl(null)
      }
    })

    return () => {
      cancelled = true
    }
  }, [key])

  return url
}

export function ReviewView({
  spaceName,
  isOrganization,
  members,
  places,
  trips,
  moments,
  bills,
  initialYear = 'all',
  onSelectTripOnMap,
  onOpenCalendarDate,
  onOpenLightbox,
}: ReviewViewProps) {
  const years = useMemo(() => {
    const set = new Set<number>()
    moments.forEach((m) => set.add(Number(m.dateKey.slice(0, 4))))
    trips.forEach((t) => set.add(Number(t.startDate.slice(0, 4))))
    return [...set].filter(Boolean).sort((a, b) => a - b)
  }, [moments, trips])

  const [selectedYear, setSelectedYear] = useState<number | 'all'>(initialYear)
  const [regions, setRegions] = useState<FogRegions | null>(null)
  const [hoveredCityId, setHoveredCityId] = useState<string | null>(null)
  const [exporting, setExporting] = useState(false)
  const exportRootRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    setSelectedYear(initialYear)
  }, [initialYear])

  // Load real 370-city boundary GeoJSON for YearFootprint
  useEffect(() => {
    let active = true
    fetch('/map/cities.json')
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (active && data) setRegions(data as FogRegions)
      })
      .catch(() => {})
    return () => {
      active = false
    }
  }, [])

  const life = selectedYear === 'all'
  const placesById = useMemo(() => new Map(places.map((p) => [p.id, p])), [places])
  const momentsById = useMemo(() => new Map(moments.map((m) => [m.id, m])), [moments])

  const filteredMoments = useMemo(
    () =>
      (life ? moments : moments.filter((m) => m.dateKey.startsWith(`${selectedYear}-`))).toSorted(
        (a, b) => a.occurredAt.localeCompare(b.occurredAt),
      ),
    [moments, life, selectedYear],
  )

  const filteredTrips = useMemo(
    () => (life ? trips : trips.filter((t) => t.startDate.startsWith(`${selectedYear}-`))),
    [trips, life, selectedYear],
  )

  const filteredBills = useMemo(
    () => (life ? bills : bills.filter((b) => b.dateKey.startsWith(`${selectedYear}-`))),
    [bills, life, selectedYear],
  )

  const allPhotos = useMemo(() => filteredMoments.flatMap((m) => m.media), [filteredMoments])
  const collageUrl = useCollageDataUrl(allPhotos.map((p) => p.thumbUrl))

  // Compute Fog of War & YearFootprint SVG map from real cities.json
  const cityNamesById = useMemo(() => {
    const map = new Map<string, string>()
    if (regions) {
      for (const f of regions.features) {
        if (!f.properties.fogged) map.set(f.properties.id, stripCitySuffix(f.properties.name))
      }
    }
    return map
  }, [regions])

  const footprintData = useMemo(() => {
    if (!regions) return null
    const weightedPlaces = filteredMoments
      .map((m) => (m.placeId ? placesById.get(m.placeId) : undefined))
      .filter((p): p is PlaceDTO => Boolean(p))
      .map((p) => ({ latitude: p.latitude, longitude: p.longitude, weight: 1 }))

    if (weightedPlaces.length === 0) return null
    const fog = buildFogOfWar(regions, weightedPlaces)

    const tripRoutes = filteredTrips.map((trip) => ({
      id: trip.id,
      lines: trip.segments.map(
        (seg): TripLine => ({
          by: seg.mode,
          points: seg.coordinates.map(([lng, lat]) => [lng, lat] as const),
        }),
      ),
    }))

    const pts = weightedPlaces.map((p) => [p.longitude, p.latitude] as const)
    const yearMap = buildYearMap(regions, fog.weights, tripRoutes, pts)

    const topCities = Object.entries(fog.weights)
      .map(([id, count]) => ({
        id,
        name: cityNamesById.get(id) ?? id,
        count,
      }))
      .sort((a, b) => b.count - a.count)
      .slice(0, 6)

    return { fog, yearMap, topCities }
  }, [regions, filteredMoments, filteredTrips, placesById, cityNamesById])

  // Stats
  const dayCount = useMemo(
    () => new Set(filteredMoments.map((m) => m.dateKey)).size,
    [filteredMoments],
  )
  const drivingKm = useMemo(
    () => filteredTrips.reduce((s, t) => s + t.drivingKm, 0),
    [filteredTrips],
  )
  const totalKm = useMemo(
    () => filteredTrips.reduce((s, t) => s + t.totalKm, 0),
    [filteredTrips],
  )
  const cityCount = useMemo(() => {
    if (footprintData) return footprintData.fog.cities
    return new Set(
      filteredMoments
        .map((m) => (m.placeId ? placesById.get(m.placeId)?.city : ''))
        .filter(Boolean),
    ).size
  }, [footprintData, filteredMoments, placesById])

  const spendingTotals = useMemo(
    () => aggregateSpending(filteredMoments, filteredBills).filter(([, total]) => total > 0.004),
    [filteredBills, filteredMoments],
  )

  const stats = [
    { value: filteredMoments.length, label: '个时刻' },
    { value: allPhotos.length, label: '张照片' },
    { value: dayCount, label: '天有记录' },
    { value: cityCount, label: '个城市' },
    ...(totalKm > 0 ? [{ value: drivingKm > 0 ? drivingKm : totalKm, label: drivingKm > 0 ? '公里自驾' : '公里旅程' }] : []),
    ...spendingTotals.map(([currency, total]) => ({
      value: currency === 'CNY' ? Math.round(total) : formatCurrency(total, currency),
      label: currency === 'CNY' ? '元累计花销' : `${currency} 花销`,
    })),
  ]

  // Life view: per-year summary rows
  const yearRows = useMemo(() => {
    if (!life) return []
    return [...years].reverse().map((y) => {
      const ym = moments.filter((m) => m.dateKey.startsWith(`${y}-`))
      const yt = trips.filter((t) => t.startDate.startsWith(`${y}-`))
      const days = new Set(ym.map((m) => m.dateKey)).size
      const cities = new Set(
        ym.map((m) => (m.placeId ? placesById.get(m.placeId)?.city : '')).filter(Boolean),
      ).size
      return { year: y, moments: ym.length, days, cities, trips: yt.length }
    })
  }, [life, years, moments, trips, placesById])

  // Single-year 365-day mosaic data
  const mosaicMonths = useMemo(() => {
    if (life || typeof selectedYear !== 'number') return []
    const byDay = new Map<string, MomentDTO[]>()
    for (const m of filteredMoments) {
      const list = byDay.get(m.dateKey) ?? []
      list.push(m)
      byDay.set(m.dateKey, list)
    }
    const tripOn = (dk: string) => filteredTrips.find((t) => t.startDate <= dk && dk <= t.endDate)

    return Array.from({ length: 12 }, (_, idx) => {
      const month = idx + 1
      const len = new Date(Date.UTC(selectedYear, month, 0)).getUTCDate()
      const days = Array.from({ length: len }, (_, dIdx) => {
        const dateKey = `${selectedYear}-${String(month).padStart(2, '0')}-${String(dIdx + 1).padStart(2, '0')}`
        const list = byDay.get(dateKey) ?? []
        const photo = list.flatMap((m) => m.media)[0]?.thumbUrl
        return {
          dateKey,
          day: dIdx + 1,
          count: list.length,
          photo,
          trip: tripOn(dateKey)?.title,
        }
      })
      return { month, days, count: days.reduce((s, d) => s + d.count, 0) }
    })
  }, [life, selectedYear, filteredMoments, filteredTrips])

  // Single-year highlights: first moment, busiest day, longest streak, latest moment
  const highlights = useMemo(() => {
    if (life || filteredMoments.length === 0) return []
    const byDay = new Map<string, MomentDTO[]>()
    for (const m of filteredMoments) {
      const list = byDay.get(m.dateKey) ?? []
      list.push(m)
      byDay.set(m.dateKey, list)
    }
    const sortedDayKeys = [...byDay.keys()].sort()
    let busiestDate = sortedDayKeys[0]!
    let busiestCount = 0
    for (const [dk, list] of byDay) {
      if (list.length > busiestCount) {
        busiestCount = list.length
        busiestDate = dk
      }
    }

    // Longest consecutive days streak
    let bestStart = sortedDayKeys[0]!
    let bestLen = 1
    let runStart = sortedDayKeys[0]!
    let runLen = 1
    for (let i = 1; i < sortedDayKeys.length; i += 1) {
      const prev = Date.parse(`${sortedDayKeys[i - 1]!}T00:00:00Z`)
      const curr = Date.parse(`${sortedDayKeys[i]!}T00:00:00Z`)
      if (curr - prev === 86_400_000) {
        runLen += 1
        if (runLen > bestLen) {
          bestLen = runLen
          bestStart = runStart
        }
      } else {
        runStart = sortedDayKeys[i]!
        runLen = 1
      }
    }

    const first = filteredMoments[0]!
    const last = filteredMoments[filteredMoments.length - 1]!

    const cards: Array<{
      kicker: string
      title: string
      date: string
      dateKey: string
      layout: 'single' | 'grid' | 'strips'
      photos: string[]
    }> = [
      {
        kicker: '第一条',
        title: first.text.slice(0, 22) || (first.placeId ? placesById.get(first.placeId)?.name ?? '一张照片' : '一张照片'),
        date: formatDateZh(first.dateKey),
        dateKey: first.dateKey,
        layout: 'single',
        photos: first.media.slice(0, 1).map((x) => x.thumbUrl),
      },
    ]

    if (busiestCount > 1) {
      cards.push({
        kicker: '最满的一天',
        title: `记了 ${busiestCount} 条`,
        date: formatDateZh(busiestDate),
        dateKey: busiestDate,
        layout: 'grid',
        photos: (byDay.get(busiestDate) ?? []).flatMap((m) => m.media).slice(0, 4).map((x) => x.thumbUrl),
      })
    }

    if (bestLen > 1) {
      const startMs = Date.parse(`${bestStart}T00:00:00Z`)
      const stripPhotos: string[] = []
      for (let i = 0; i < Math.min(bestLen, 7); i += 1) {
        const dk = new Date(startMs + i * 86_400_000).toISOString().slice(0, 10)
        const p = (byDay.get(dk) ?? []).flatMap((m) => m.media)[0]?.thumbUrl
        if (p) stripPhotos.push(p)
      }
      cards.push({
        kicker: '最长连续记录',
        title: `连续 ${bestLen} 天`,
        date: `${formatDateZh(bestStart)}起`,
        dateKey: bestStart,
        layout: 'strips',
        photos: stripPhotos,
      })
    }

    if (last.id !== first.id) {
      cards.push({
        kicker: '最近一条',
        title: last.text.slice(0, 22) || (last.placeId ? placesById.get(last.placeId)?.name ?? '一张照片' : '一张照片'),
        date: formatDateZh(last.dateKey),
        dateKey: last.dateKey,
        layout: 'single',
        photos: last.media.slice(0, 1).map((x) => x.thumbUrl),
      })
    }

    return cards
  }, [life, filteredMoments, placesById])

  // Featured trips with real Route Glyph SVG
  const tripCards = useMemo(() => {
    return filteredTrips.map((trip) => {
      const lines: TripLine[] = trip.segments.map((seg) => ({
        by: seg.mode,
        points: seg.coordinates.map(([lng, lat]) => [lng, lat] as const),
      }))
      const fallbackPts = trip.placeIds
        .map((id) => placesById.get(id))
        .filter((p): p is PlaceDTO => Boolean(p))
        .map((p) => [p.longitude, p.latitude] as const)
      const effectiveLines: TripLine[] =
        lines.length > 0
          ? lines
          : fallbackPts.length >= 2
            ? [{ by: 'car', points: fallbackPts }]
            : []
      const glyph = effectiveLines.length > 0 ? buildRouteGlyph(effectiveLines, 100) : null
      const cover = trip.momentIds
        .map((id) => momentsById.get(id))
        .flatMap((m) => m?.media ?? [])[0]
      return { trip, glyph, cover }
    })
  }, [filteredTrips, placesById, momentsById])

  // Editorial Menu (招牌 / 家常 / 避雷)
  const menuCourses = useMemo(() => {
    const meals = filteredMoments
      .filter((m) => m.cost && (m.cost.kind === 'food' || m.cost.verdict))
      .map((m) => {
        const place = m.placeId ? placesById.get(m.placeId) : undefined
        const c = m.cost!
        const name = c.items.join('、') || place?.name || '旅途美食'
        const city = place?.city ? stripCitySuffix(place.city) : undefined
        const perPerson =
          c.amount !== undefined
            ? `¥${fmt(Math.round((c.amount / (c.people ?? 1)) * 10) / 10)}${c.people && c.people > 1 ? '/人' : ''}`
            : undefined
        return {
          moment: m,
          name,
          verdict: c.verdict,
          city: city && !name.includes(city) ? city : undefined,
          fullCity: city,
          photo: m.media[0]?.thumbUrl,
          price: perPerson,
        }
      })

    const citiesCount = new Set(meals.map((x) => x.fullCity).filter(Boolean)).size
    const courses = [
      { title: '招牌', verdicts: ['good'] as Array<string | undefined> },
      { title: '家常', verdicts: ['ok', undefined] as Array<string | undefined> },
      { title: '避雷', verdicts: ['bad'] as Array<string | undefined> },
    ]
      .map((row) => ({
        title: row.title,
        meals: meals.filter((m) => row.verdicts.includes(m.verdict)),
      }))
      .filter((row) => row.meals.length > 0)

    return { total: meals.length, citiesCount, courses }
  }, [filteredMoments, placesById])

  // Organization Member Contributions
  const memberStats = useMemo(() => {
    if (!isOrganization) return []
    return members.map((member) => {
      const authoredMoments = filteredMoments.filter((moment) => moment.authorId === member.userId)
      const authoredBills = filteredBills.filter((bill) => bill.authorId === member.userId)
      return {
        id: member.userId,
        name: member.name,
        color: member.avatarColor,
        email: member.email,
        moments: authoredMoments.length,
        photos: authoredMoments.reduce((sum, moment) => sum + moment.media.length, 0),
        spending: aggregateSpending(authoredMoments, authoredBills)
          .filter(([, total]) => total > 0.004)
          .map(([currency, total]) => `${currency} ${formatCurrency(total, currency)}`)
          .join(' · '),
      }
    }).sort((a, b) => b.moments - a.moments)
  }, [isOrganization, members, filteredMoments, filteredBills])

  async function handleExportShare() {
    if (!exportRootRef.current) return
    setExporting(true)
    try {
      const dataUrl = await domToPng(exportRootRef.current, {
        scale: 2,
        backgroundColor: getComputedStyle(document.documentElement).getPropertyValue('--color-bg') || '#fdfdfc',
      })
      const a = document.createElement('a')
      a.download = `${spaceName}-${life ? 'life' : selectedYear}-review.png`
      a.href = dataUrl
      a.click()
    } finally {
      setExporting(false)
    }
  }

  return (
    <div style={{ maxWidth: '58rem', margin: '0 auto', padding: '5.2rem 1.25rem 4rem' }}>
      {/* Year selector & Export Share Card button */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.6rem', marginBottom: '1.25rem' }}>
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.35rem' }}>
          <button
            type="button"
            className={`btn btn-sm ${life ? 'btn-primary' : ''}`}
            onClick={() => setSelectedYear('all')}
          >
            人生
          </button>
          {[...years].reverse().map((y) => (
            <button
              key={y}
              type="button"
              className={`btn btn-sm mono ${selectedYear === y ? 'btn-primary' : ''}`}
              onClick={() => setSelectedYear(y)}
            >
              {y}
            </button>
          ))}
        </div>

        <button
          type="button"
          className="btn btn-sm"
          disabled={exporting}
          onClick={handleExportShare}
        >
          <Download size={13} />
          {exporting ? '正在生成长图…' : '导出回顾长图'}
        </button>
      </div>

      {/* Main Review Column */}
      <div ref={exportRootRef} style={{ maxWidth: '40rem', margin: '0 auto', padding: '0.5rem 0' }}>
        <header className="year-hero">
          <p style={{ margin: '0 0 0.5rem', fontSize: '0.82rem', color: 'var(--color-tx-3)' }}>
            {spaceName} · {isOrganization ? `${members.length} 人共建` : '个人旅行档案'}
          </p>
          <h1
            className={collageUrl ? 'is-collage' : undefined}
            style={collageUrl ? { backgroundImage: `url("${collageUrl}")` } : undefined}
          >
            {life ? '人生' : String(selectedYear)}
          </h1>
          <dl className="year-stats">
            {stats.map((stat, index) => (
              <div key={stat.label} style={{ '--index': index } as React.CSSProperties}>
                <dt>{stat.label}</dt>
                <dd>
                  <span className="year-stats__value">
                    <span className="year-stats__final" aria-hidden="true">
                      {typeof stat.value === 'number' ? fmt(stat.value) : stat.value}
                    </span>
                    <span>{typeof stat.value === 'number' ? fmt(stat.value) : stat.value}</span>
                  </span>
                </dd>
              </div>
            ))}
          </dl>
        </header>

        {/* Life mode: Every Year rows */}
        {life && yearRows.length > 0 && (
          <section className="year-section is-revealed">
            <h2>每一年</h2>
            <p className="year-lead">
              <span>
                {yearRows.length}
                <small>年</small>
              </span>
            </p>
            <ol className="year-years">
              {yearRows.map((row, index) => (
                <li key={row.year} style={{ '--index': index } as React.CSSProperties}>
                  <a
                    href={`#year-${row.year}`}
                    onClick={(e) => {
                      e.preventDefault()
                      setSelectedYear(row.year)
                    }}
                  >
                    <span className="year-years__year">{row.year}</span>
                    <span className="year-years__counts">
                      {row.moments} 个时刻 {row.days} 天 {row.cities} 个城市
                      {row.trips > 0 ? ` ${row.trips} 次出行` : ''}
                    </span>
                  </a>
                </li>
              ))}
            </ol>
          </section>
        )}

        {/* Single-year 365-day YearMosaic wall */}
        {!life && mosaicMonths.length > 0 && (
          <section className="year-section year-wide is-revealed">
            <h2>每一天</h2>
            <div className="year-mosaic is-shown" role="list" aria-label={`${selectedYear} 年的每一天`}>
              {mosaicMonths.map(({ month, days, count }) => (
                <div
                  key={month}
                  className="year-mosaic__row"
                  role="listitem"
                  style={{ '--month': month } as React.CSSProperties}
                >
                  <span className="year-mosaic__month">
                    {month}
                    <span className="year-mosaic__unit">月</span>
                  </span>
                  <ol className="year-mosaic__days">
                    {days.map((day) => {
                      const label = `${month} 月 ${day.day} 日${day.count > 0 ? `，${day.count} 条` : ''}${day.trip ? `，${day.trip}` : ''}`
                      return (
                        <li
                          key={day.dateKey}
                          className={`year-mosaic__day is-popped ${day.photo ? 'has-photo' : day.count > 0 ? 'has-words' : 'is-empty'} ${day.trip ? 'is-trip' : ''}`}
                          style={{ '--day': day.day } as React.CSSProperties}
                        >
                          {day.count > 0 ? (
                            <a
                              href={`#day-${day.dateKey}`}
                              aria-label={label}
                              title={label}
                              onClick={(e) => {
                                e.preventDefault()
                                onOpenCalendarDate(day.dateKey)
                              }}
                            >
                              {day.photo && <img src={day.photo} alt="" loading="lazy" decoding="async" />}
                            </a>
                          ) : (
                            <span title={label} />
                          )}
                        </li>
                      )
                    })}
                  </ol>
                  <span className="year-mosaic__count">{count || ''}</span>
                </div>
              ))}
            </div>
          </section>
        )}

        {/* Single-year Highlights */}
        {!life && highlights.length > 0 && (
          <section className="year-section is-revealed">
            <h2>一些瞬间</h2>
            <ul className="year-highlights">
              {highlights.map((h, index) => (
                <li key={h.kicker} style={{ '--index': index } as React.CSSProperties}>
                  <a
                    href={`#hl-${h.dateKey}`}
                    onClick={(e) => {
                      e.preventDefault()
                      onOpenCalendarDate(h.dateKey)
                    }}
                  >
                    <span
                      className={`year-highlights__art is-${h.layout}`}
                      style={{ '--count': Math.max(1, h.photos.length) } as React.CSSProperties}
                    >
                      {h.photos.map((src, i) => (
                        <img key={i} src={src} alt="" loading="lazy" decoding="async" />
                      ))}
                    </span>
                    <span className="year-highlights__kicker">{h.kicker}</span>
                    <span className="year-highlights__title">{h.title}</span>
                    <span className="year-highlights__date">{h.date}</span>
                  </a>
                </li>
              ))}
            </ul>
          </section>
        )}

        {/* True YearFootprint SVG map from cities.json */}
        {footprintData && footprintData.fog.cities > 0 && (
          <section className="year-section year-wide is-revealed">
            <h2>足迹</h2>
            <p className="year-lead">
              <span>
                {footprintData.fog.provinces}
                <small>个省</small>
              </span>
              <span>
                {footprintData.fog.cities}
                <small>座城市</small>
              </span>
            </p>

            <figure className="year-footprint">
              <svg
                viewBox={`0 0 ${footprintData.yearMap.width} ${footprintData.yearMap.height}`}
                role="img"
                aria-label="足迹地图"
              >
                <path className="year-footprint__outline" d={footprintData.yearMap.outline} />
                <g className="year-footprint__cities">
                  {footprintData.yearMap.lit.map((city) => (
                    <path
                      key={city.id}
                      className={`year-footprint__city ${hoveredCityId === city.id ? 'is-active' : ''}`}
                      d={city.d}
                      data-city={city.id}
                      style={{ '--weight': city.weight.toFixed(2) } as React.CSSProperties}
                      onMouseEnter={() => setHoveredCityId(city.id)}
                      onMouseLeave={() => setHoveredCityId(null)}
                    >
                      <title>{city.name}</title>
                    </path>
                  ))}
                </g>
                {footprintData.yearMap.routes.map((route, rIdx) =>
                  route.legs.map((leg, lIdx) => (
                    <path
                      key={`${route.id}-${lIdx}`}
                      className={`year-footprint__route is-${leg.by}`}
                      d={leg.d}
                      pathLength={1}
                      style={{ '--trip': rIdx } as React.CSSProperties}
                    />
                  )),
                )}
                <g className="year-footprint__dots">
                  {footprintData.yearMap.dots.map((dot, i) => (
                    <circle key={i} className="year-footprint__dot" cx={dot.x} cy={dot.y} r={3} />
                  ))}
                </g>
              </svg>
            </figure>

            <ol className="year-cities" aria-label="记下最多的城市">
              {footprintData.topCities.map((city, index) => (
                <li
                  key={city.id}
                  data-city={city.id}
                  className={hoveredCityId === city.id ? 'is-active' : undefined}
                  style={
                    {
                      '--share': city.count / footprintData.topCities[0]!.count,
                      '--index': index,
                    } as React.CSSProperties
                  }
                  onMouseEnter={() => setHoveredCityId(city.id)}
                  onMouseLeave={() => setHoveredCityId(null)}
                >
                  <span className="year-cities__name">{city.name}</span>
                  <span className="year-cities__bar" />
                  <span className="year-cities__count">{city.count}</span>
                </li>
              ))}
            </ol>
          </section>
        )}

        {/* Featured Trips with real Route Glyph SVG */}
        {tripCards.length > 0 && (
          <section className="year-section is-revealed">
            <h2>出行</h2>
            <p className="year-lead">
              <span>
                {tripCards.length}
                <small>次</small>
              </span>
              <span>
                {tripCards.reduce((s, x) => s + x.trip.dayCount, 0)}
                <small>天在路上</small>
              </span>
            </p>
            <ul className="year-trips">
              {tripCards.map(({ trip, glyph, cover }, index) => (
                <li key={trip.id} style={{ '--index': index } as React.CSSProperties}>
                  <a
                    href={`#trip-${trip.id}`}
                    title={trip.title}
                    onClick={(e) => {
                      e.preventDefault()
                      onSelectTripOnMap(trip.id)
                    }}
                  >
                    {cover && <img src={cover.thumbUrl} alt="" loading="lazy" decoding="async" />}
                    {glyph && (
                      <svg viewBox={`0 0 ${glyph.width} ${glyph.width}`} aria-hidden="true">
                        <path
                          d={glyph.d}
                          transform={`translate(0 ${(glyph.width - glyph.height) / 2})`}
                          pathLength={1}
                        />
                      </svg>
                    )}
                    <span className="year-trips__date">
                      {Number(trip.startDate.slice(5, 7))}.{Number(trip.startDate.slice(8, 10))}
                    </span>
                    <span className="year-trips__words">
                      <span className="year-trips__title">{trip.title}</span>
                      <span className="year-trips__meta">
                        {trip.dayCount} 天{trip.totalKm > 0 ? ` ${fmt(trip.totalKm)} km` : ''}
                      </span>
                    </span>
                  </a>
                </li>
              ))}
            </ul>
          </section>
        )}

        {/* Editorial Menu (招牌 / 家常 / 避雷) */}
        {menuCourses.courses.length > 0 && (
          <section className="year-section is-revealed">
            <div className="year-menu">
              <header className="year-menu__head">
                <span className="year-menu__year">
                  {life ? `${years[0] ?? ''}–${years[years.length - 1] ?? ''}` : selectedYear}
                </span>
                <span className="year-menu__title">{life ? '人生菜单' : '年度菜单'}</span>
                <span className="year-menu__count">
                  {menuCourses.total} 道
                  {menuCourses.citiesCount > 1 ? ` ${menuCourses.citiesCount} 城` : ''}
                </span>
              </header>
              {menuCourses.courses.map((course) => (
                <div key={course.title} className="year-menu__course">
                  <h3>
                    {course.title}
                    <span className="year-menu__rule" aria-hidden="true" />
                    <span className="year-menu__note">{course.meals.length} 道</span>
                  </h3>
                  <ul className={course.title === '避雷' ? 'is-struck' : undefined}>
                    {course.meals.map((meal, order) => (
                      <li key={meal.moment.id} style={{ '--order': order } as React.CSSProperties}>
                        <a
                          href={`#meal-${meal.moment.id}`}
                          onClick={(e) => {
                            e.preventDefault()
                            if (meal.moment.media.length > 0) {
                              onOpenLightbox(
                                meal.moment.media.map((x) => x.url),
                                0,
                              )
                            } else {
                              onOpenCalendarDate(meal.moment.dateKey)
                            }
                          }}
                        >
                          <span className="year-menu__plate">
                            {meal.photo ? (
                              <img src={meal.photo} alt="" loading="lazy" decoding="async" />
                            ) : (
                              <span className="i-lucide-utensils" aria-hidden="true" />
                            )}
                          </span>
                          <span className="year-menu__dish">
                            <span className="year-menu__name">{meal.name}</span>
                            <span className="year-menu__meta">
                              {[formatDateZh(meal.moment.dateKey, life), meal.price]
                                .filter(Boolean)
                                .join(' ')}
                            </span>
                          </span>
                          {meal.city && (
                            <>
                              <span className="year-menu__leader" aria-hidden="true" />
                              <span className="year-menu__city">{meal.city}</span>
                            </>
                          )}
                        </a>
                      </li>
                    ))}
                  </ul>
                </div>
              ))}
            </div>
          </section>
        )}

        {/* Organization Member Contributions */}
        {isOrganization && memberStats.length > 0 && (
          <section className="year-section is-revealed">
            <h2 style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
              <Users size={15} />
              同行成员贡献
            </h2>
            <ol className="year-cities">
              {memberStats.map((ms, index) => (
                <li
                  key={ms.id}
                  style={
                    {
                      '--share': Math.max(0.08, ms.moments / Math.max(1, memberStats[0]!.moments)),
                      '--index': index,
                    } as React.CSSProperties
                  }
                >
                  <span className="year-cities__name" style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                    <UserAvatar name={ms.name} color={ms.color} email={ms.email} />
                    {ms.name}
                  </span>
                  <span className="year-cities__bar" />
                  <span className="year-cities__count">
                    {ms.moments} 条 · {ms.photos} 图
                    {ms.spending && <small style={{ display: 'block' }}>{ms.spending}</small>}
                  </span>
                </li>
              ))}
            </ol>
          </section>
        )}
      </div>
    </div>
  )
}
