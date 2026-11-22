import { useEffect, useMemo, useRef, useState } from 'react'
import type { MomentDTO, PlaceDTO, TripDTO } from '../../shared/types.ts'
import { createTripMap, type TripMap } from '../../vendor/trip-map/client.ts'
import {
  buildFogOfWar,
  createYearPalette,
  formatDateRange,
  renderShortcuts,
  renderTripPanel,
  renderTripStage,
  resolveMessages,
  type FogRegions,
  type MapStats,
  type PlaceMarker,
  type TripSummary,
} from '../../vendor/trip-map/index.ts'
import { PLACE_KINDS } from '../../shared/types.ts'
import { Compass, Sparkles } from 'lucide-react'
import { fetchApi } from '../lib/api.ts'

const mapStyles = [
  { id: 'standard', label: '标准', hint: '3D 地形与建筑' },
  { id: 'faded', label: '淡雅', hint: '3D，颜色柔和' },
  { id: 'monochrome', label: '单色', hint: '3D，黑白灰' },
  { id: 'classic', label: '经典', hint: '2D，更流畅' },
] as const

const mapLights = [
  { id: 'auto', label: '跟随主题' },
  { id: 'time', label: '按时间' },
  { id: 'day', label: '白天' },
  { id: 'dawn', label: '黎明' },
  { id: 'dusk', label: '黄昏' },
  { id: 'night', label: '夜晚' },
] as const

const mapLayers = [
  { id: 'buildings', label: '3D 建筑与地标', hint: '楼房、树木和地标模型' },
  { id: 'roads', label: '道路名称', hint: '路名和道路编号' },
  { id: 'pois', label: '商铺与场所', hint: '餐厅、商店、景点等' },
  { id: 'transit', label: '交通站点', hint: '地铁、车站和机场' },
  { id: 'landmarks', label: '地标图标', hint: '著名建筑的插画图标' },
] as const

const mapProjections = [
  { id: 'globe', label: '地球', hint: '缩小时是球体' },
  { id: 'mercator', label: '平面', hint: '始终展开平铺' },
] as const

const messages = resolveMessages()

function buildSpaceUrls(spaceSlug: string, revision: number) {
  const esc = encodeURIComponent(spaceSlug)
  const prefix = `/s/${esc}`
  const escapedPrefix = prefix.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
  const mapPat = new RegExp(`^${escapedPrefix}\\/map\\/(?:(\\d{4})\\/(?:(\\d{2})\\/)?)?(?:place\\/([^/]+)\\/)?$`)
  const tripListPat = new RegExp(`^${escapedPrefix}\\/trips?\\/(?:(\\d{4})\\/(?:(\\d{2})\\/)?)?$`)
  const pickedTripPat = new RegExp(`^${escapedPrefix}\\/trip\\/([^/]+)\\/$`)
  const playingTripPat = new RegExp(`^${escapedPrefix}\\/trip\\/([^/]+)\\/play\\/(?:([^/]+)\\/)?$`)

  const withSlash = (p: string) => (p.endsWith('/') ? p : `${p}/`)
  const toPeriod = (y?: string, m?: string) => {
    if (!y) return undefined
    const month = m === undefined ? undefined : Number(m)
    if (month !== undefined && (month < 1 || month > 12)) return undefined
    return { year: Number(y), month }
  }
  const segPeriod = (period?: { year: number; month?: number }) =>
    period
      ? `${period.year}/${period.month === undefined ? '' : `${String(period.month).padStart(2, '0')}/`}`
      : ''
  const decode = (s?: string) => {
    if (s === undefined) return undefined
    try {
      return decodeURIComponent(s)
    } catch {
      return undefined
    }
  }

  return {
    getPlaceUrl: (id: string) =>
      `/api/spaces/${esc}/fragments/place/${encodeURIComponent(id)}?v=${revision}`,
    getTripDataUrl: (id: string) =>
      `/api/spaces/${esc}/trips/${encodeURIComponent(id)}/data.json?v=${revision}`,
    getTripMomentsUrl: (id: string) =>
      `/api/spaces/${esc}/fragments/trip/${encodeURIComponent(id)}?v=${revision}`,
    getMomentsUrl: (year: number) =>
      `/api/spaces/${esc}/fragments/moments/${year}?v=${revision}`,
    isMapPath: (pathname: string) => mapPat.test(withSlash(pathname)),
    getPeriod: (pathname: string) => {
      const m = withSlash(pathname).match(mapPat)
      return m ? toPeriod(m[1], m[2]) : undefined
    },
    getPlaceId: (pathname: string) => decode(withSlash(pathname).match(mapPat)?.[3]),
    getMapPath: (period?: { year: number; month?: number }, place?: string) =>
      `${prefix}/map/${segPeriod(period)}${place ? `place/${encodeURIComponent(place)}/` : ''}`,
    isTripListPath: (pathname: string) => tripListPat.test(withSlash(pathname)),
    getTripListPeriod: (pathname: string) => {
      const m = withSlash(pathname).match(tripListPat)
      return m ? toPeriod(m[1], m[2]) : undefined
    },
    getTripListPath: (period?: { year: number; month?: number }) =>
      `${prefix}/trip/${segPeriod(period)}`,
    getTripId: (pathname: string) => decode(withSlash(pathname).match(playingTripPat)?.[1]),
    getTripStop: (pathname: string) => decode(withSlash(pathname).match(playingTripPat)?.[2]),
    getTripPath: (id: string, stop?: string) =>
      `${prefix}/trip/${encodeURIComponent(id)}/play/${stop ? `${encodeURIComponent(stop)}/` : ''}`,
    getPickedTripId: (pathname: string) => decode(withSlash(pathname).match(pickedTripPat)?.[1]),
    getPickedTripPath: (id: string) => `${prefix}/trip/${encodeURIComponent(id)}/`,
  }
}

interface TripMapHostProps {
  spaceSlug: string
  spaceName: string
  mapboxToken: string
  revision: number
  openTripListInitially: boolean
  initialPickedTripId?: string | null
  places: PlaceDTO[]
  trips: TripDTO[]
  moments: MomentDTO[]
  onAddMomentForPlace: (placeId: string) => void
  onDeletePlace: (placeId: string) => void
  onAddMomentForTrip: (tripId: string) => void
  onAddBillForTrip: (tripId: string) => void
  onSyncRoutes: () => void
  onEditTrip: (tripId: string) => void
  onDeleteTrip: (tripId: string) => void
  onEditMoment: (momentId: string) => void
  onDeleteMoment: (momentId: string) => void
  onDeleteBill: (billId: string) => void
  onSeedDemo?: () => void
  seeding?: boolean
}

export function TripMapHost({
  spaceSlug,
  spaceName,
  mapboxToken,
  revision,
  openTripListInitially,
  initialPickedTripId,
  places,
  trips,
  moments,
  onAddMomentForPlace,
  onDeletePlace,
  onAddMomentForTrip,
  onAddBillForTrip,
  onSyncRoutes,
  onEditTrip,
  onDeleteTrip,
  onEditMoment,
  onDeleteMoment,
  onDeleteBill,
  onSeedDemo,
  seeding,
}: TripMapHostProps) {
  const pageRef = useRef<HTMLElement>(null)
  const [fogBlobUrl, setFogBlobUrl] = useState<string | null>(null)

  const years = useMemo(() => {
    const set = new Set<number>()
    moments.forEach((m) => {
      const y = Number(m.dateKey.slice(0, 4))
      if (y) set.add(y)
    })
    trips.forEach((t) => {
      const y = Number(t.startDate.slice(0, 4))
      if (y) set.add(y)
    })
    return [...set].sort((a, b) => a - b)
  }, [moments, trips])

  const yearColor = useMemo(() => createYearPalette(years), [years])

  // Build PlaceMarker[] for the map engine
  const placeMarkers = useMemo<PlaceMarker[]>(() => {
    const byPlace = new Map<string, MomentDTO[]>()
    for (const m of moments) {
      if (!m.placeId) continue
      const list = byPlace.get(m.placeId) ?? []
      list.push(m)
      byPlace.set(m.placeId, list)
    }

    return places.map((p) => {
      const list = (byPlace.get(p.id) ?? []).toSorted((a, b) =>
        b.occurredAt.localeCompare(a.occurredAt),
      )
      const pYears = [...new Set(list.map((m) => Number(m.dateKey.slice(0, 4))).filter(Boolean))].sort(
        (a, b) => b - a,
      )
      const pMonths = [...new Set(list.map((m) => m.dateKey.slice(0, 7)))].sort((a, b) =>
        b.localeCompare(a),
      )
      const firstYear = pYears[pYears.length - 1] ?? years[0] ?? new Date().getFullYear()
      const kindLabel = PLACE_KINDS.find((k) => k.id === p.kind)?.label ?? ''
      const detail = [kindLabel, p.province, p.city, p.district].filter(Boolean).join(' ')
      const photo = list.flatMap((m) => m.media)[0]?.thumbUrl

      return {
        id: p.id,
        name: p.name,
        latitude: p.latitude,
        longitude: p.longitude,
        count: Math.max(list.length, 0),
        firstYear,
        years: pYears,
        months: pMonths,
        color: yearColor(firstYear),
        detail: detail || undefined,
        kind: p.kind,
        photo,
      }
    })
  }, [places, moments, years, yearColor])

  // Build TripSummary[] for the map engine
  const tripSummaries = useMemo<TripSummary[]>(() => {
    return trips.map((t) => ({
      id: t.id,
      title: t.title,
      start: t.startDate,
      end: t.endDate,
      color: t.color || yearColor(Number(t.startDate.slice(0, 4))),
      places: t.placeIds,
      segments: t.segments.map((seg) => ({
        line: seg.coordinates,
        straight: seg.straight,
      })),
    }))
  }, [trips, yearColor])

  const stats = useMemo<MapStats>(() => {
    const firstYear = years[0] ?? new Date().getFullYear()
    const lastYear = years[years.length - 1] ?? firstYear
    return {
      drivingKm: trips.reduce((s, t) => s + t.drivingKm, 0),
      firstYear,
      lastYear,
      moments: moments.length,
      places: places.length,
      trips: trips.length,
    }
  }, [years, trips, moments.length, places.length])

  // Precompute true FogOfWar JSON Blob URL from real /map/cities.json polygons
  useEffect(() => {
    let active = true
    let createdUrl: string | null = null

    fetch('/map/cities.json')
      .then((r) => (r.ok ? (r.json() as Promise<FogRegions>) : null))
      .then((regions) => {
        if (!active || !regions) return
        const weighted = placeMarkers.map((p) => ({
          latitude: p.latitude,
          longitude: p.longitude,
          weight: Math.max(1, p.count),
        }))
        const fog = buildFogOfWar(regions, weighted)
        createdUrl = URL.createObjectURL(
          new Blob([JSON.stringify(fog)], { type: 'application/json' }),
        )
        setFogBlobUrl(createdUrl)
      })
      .catch(() => {})

    return () => {
      active = false
      if (createdUrl) URL.revokeObjectURL(createdUrl)
    }
  }, [placeMarkers])

  // Mount createTripMap instance
  useEffect(() => {
    const page = pageRef.current
    if (!page || !mapboxToken) return

    const urls = buildSpaceUrls(spaceSlug, revision)

    // Ensure initial browser pathname matches expected trip-list or picked-trip state
    if (initialPickedTripId) {
      window.history.replaceState(null, '', urls.getPickedTripPath(initialPickedTripId))
    } else if (openTripListInitially) {
      window.history.replaceState(null, '', urls.getTripListPath())
    } else if (
      !urls.isMapPath(window.location.pathname) &&
      !urls.isTripListPath(window.location.pathname) &&
      !urls.getPickedTripId(window.location.pathname) &&
      !urls.getTripId(window.location.pathname)
    ) {
      window.history.replaceState(null, '', urls.getMapPath())
    }

    const tripMap: TripMap = createTripMap({
      fetchContent: fetchApi,
      page,
      mapboxToken,
      places: placeMarkers,
      trips: tripSummaries,
      stats,
      urls,
      messages,
      fogUrl: fogBlobUrl ?? undefined,
      fogRegionsUrl: '/map/cities.json',
      brand: { name: spaceName },
      screenshotTitle: `${spaceName} · 旅行足迹`,
      siteLine: `${window.location.host}/s/${spaceSlug}`,
      createLightboxMedia: (dialog) => {
        const img = dialog.querySelector<HTMLImageElement>('[data-ourtrips-lightbox-img]')
        return {
          show(item) {
            const src =
              item.dataset.lightboxSrc ||
              item.getAttribute('href') ||
              item.querySelector('img')?.getAttribute('src') ||
              ''
            if (img) img.src = src
          },
        }
      },
    })

    return () => {
      tripMap.destroy()
    }
  }, [
    spaceSlug,
    spaceName,
    mapboxToken,
    revision,
    placeMarkers,
    tripSummaries,
    stats,
    fogBlobUrl,
    openTripListInitially,
    initialPickedTripId,
  ])

  // Intercept collaborative action buttons inside server-rendered drawers
  useEffect(() => {
    const page = pageRef.current
    if (!page) return

    const onClick = (e: MouseEvent) => {
      const target = (e.target as HTMLElement | null)?.closest<HTMLElement>(
        '[data-ourtrips-add-moment-place],[data-ourtrips-delete-place],[data-ourtrips-add-moment-trip],[data-ourtrips-add-bill-trip],[data-ourtrips-sync-routes],[data-ourtrips-edit-trip],[data-ourtrips-delete-trip],[data-ourtrips-edit-moment],[data-ourtrips-delete-moment],[data-ourtrips-delete-bill]',
      )
      if (!target) return
      e.preventDefault()
      e.stopPropagation()

      if (target.dataset.ourtripsAddMomentPlace) {
        onAddMomentForPlace(target.dataset.ourtripsAddMomentPlace)
      } else if (target.dataset.ourtripsDeletePlace) {
        if (confirm('确定删除这个地点吗？（已有记录不会被删除）')) {
          onDeletePlace(target.dataset.ourtripsDeletePlace)
        }
      } else if (target.dataset.ourtripsAddMomentTrip) {
        onAddMomentForTrip(target.dataset.ourtripsAddMomentTrip)
      } else if (target.dataset.ourtripsAddBillTrip) {
        onAddBillForTrip(target.dataset.ourtripsAddBillTrip)
      } else if (target.dataset.ourtripsSyncRoutes) {
        onSyncRoutes()
      } else if (target.dataset.ourtripsEditTrip) {
        onEditTrip(target.dataset.ourtripsEditTrip)
      } else if (target.dataset.ourtripsDeleteTrip) {
        if (confirm('确定删除这段旅程吗？（记录不会被删除）')) {
          onDeleteTrip(target.dataset.ourtripsDeleteTrip)
        }
      } else if (target.dataset.ourtripsEditMoment) {
        onEditMoment(target.dataset.ourtripsEditMoment)
      } else if (target.dataset.ourtripsDeleteMoment) {
        if (confirm('确定删除这条旅行记录吗？')) {
          onDeleteMoment(target.dataset.ourtripsDeleteMoment)
        }
      } else if (target.dataset.ourtripsDeleteBill) {
        if (confirm('确定删除这笔账单吗？')) {
          onDeleteBill(target.dataset.ourtripsDeleteBill)
        }
      }
    }

    page.addEventListener('click', onClick)
    return () => page.removeEventListener('click', onClick)
  }, [
    onAddMomentForPlace,
    onDeletePlace,
    onAddMomentForTrip,
    onAddBillForTrip,
    onSyncRoutes,
    onEditTrip,
    onDeleteTrip,
    onEditMoment,
    onDeleteMoment,
    onDeleteBill,
  ])

  const urls = useMemo(() => buildSpaceUrls(spaceSlug, revision), [spaceSlug, revision])
  const momentsById = useMemo(() => new Map(moments.map((m) => [m.id, m])), [moments])
  const tripsByYear = useMemo(() => {
    const map = new Map<string, TripDTO[]>()
    for (const t of trips) {
      const y = t.startDate.slice(0, 4)
      const list = map.get(y) ?? []
      list.push(t)
      map.set(y, list)
    }
    return [...map.entries()].sort((a, b) => b[0].localeCompare(a[0]))
  }, [trips])

  const tripTotals = [
    `${trips.length} 段旅程`,
    `${trips.reduce((s, t) => s + t.dayCount, 0)} 天`,
    trips.reduce((s, t) => s + t.drivingKm, 0) > 0
      ? `${trips.reduce((s, t) => s + t.drivingKm, 0).toLocaleString('zh-CN')} 公里自驾`
      : '',
  ]
    .filter(Boolean)
    .join(' ')

  const stageHtml = useMemo(
    () => renderTripStage({ brand: { name: spaceName }, messages }),
    [spaceName],
  )
  const panelHtml = useMemo(() => renderTripPanel({ messages }), [])
  const shortcutsHtml = useMemo(() => renderShortcuts(messages), [])

  return (
    <main
      ref={pageRef}
      className="trip-map-page ourtrips-trip-map"
      data-trip-map
      data-trip-map-token={mapboxToken}
    >
      <div className="trip-map-canvas" data-trip-map-canvas role="region" aria-label="地点地图" />

      {/* Map utility toolbar (Reset View, Locate, Settings) positioned below TopBar on the right */}
      <header className="trip-map-toolbar ourtrips-map-subtoolbar" data-trip-map-toolbar>
        <div className="trip-map-toolbar__actions">
          <button
            className="trip-map-tool"
            type="button"
            data-trip-map-reset-view
            aria-label="回到初始视图"
            title="回到初始视图"
            disabled
          >
            <span className="i-lucide-house" aria-hidden="true" />
          </button>
          <button
            className="trip-map-tool trip-map-locate"
            type="button"
            data-trip-map-locate
            aria-label="定位到我的位置"
            title="定位到我的位置"
            disabled
          >
            <span className="i-lucide-locate-fixed" aria-hidden="true" />
          </button>
          <button
            className="trip-map-tool"
            type="button"
            data-trip-map-settings-open
            aria-haspopup="dialog"
            aria-label="地图设置"
            title="地图设置（样式 / 光影 / 迷雾 / 截图）"
          >
            <span className="i-lucide-layers" aria-hidden="true" />
          </button>
        </div>
      </header>

      {/* Year Legend, Fog Area Counter & Trip List Opener */}
      <ol className="trip-map-legend" aria-label="图例：地点按首次记录年份着色" data-trip-map-legend>
        {years.map((year) => (
          <li key={year}>
            <a
              className="trip-map-legend__year"
              href={urls.getMapPath({ year })}
              data-trip-map-year={year}
              aria-label={String(year)}
              title={`只看 ${year} 年的记录`}
            >
              <span
                className="trip-map-year-dot"
                style={{ '--year-color': yearColor(year) } as React.CSSProperties}
                aria-hidden="true"
              />
              <span className="trip-map-legend__label">
                <span className="trip-map-legend__century">{String(year).slice(0, 2)}</span>
                {String(year).slice(2)}
              </span>
            </a>
          </li>
        ))}
        <li hidden>
          <button
            className="trip-map-legend__clear"
            type="button"
            data-trip-map-year-clear
            aria-label="显示全部年份"
            title="显示全部年份"
          >
            <span className="i-lucide-x" aria-hidden="true" />
          </button>
        </li>
        <li className="trip-map-legend__fog-area" data-trip-map-fog-area hidden />
        {trips.length > 0 && (
          <li className="trip-map-legend__trips">
            <a
              href={urls.getTripListPath()}
              data-trip-map-trip-list-open
              aria-controls="trip-map-trip-list"
            >
              <span aria-hidden="true" />
              旅程
            </a>
          </li>
        )}
      </ol>

      <p className="trip-map-loading" data-trip-map-loading>
        正在加载 {places.length} 个地点的 3D 地图…
      </p>

      <section className="trip-map-fallback" data-trip-map-fallback aria-live="polite" hidden>
        <p className="trip-map-fallback__message" data-trip-map-fallback-message>
          地图暂时无法加载。
        </p>
        <button
          className="trip-map-fallback__retry"
          type="button"
          data-trip-map-fallback-retry
          hidden
        >
          <span className="i-lucide-rotate-ccw" aria-hidden="true" />
          重新加载
        </button>
        <div className="trip-map-fallback__places">
          {placeMarkers.map((p) => (
            <a key={p.id} href={urls.getMapPath(undefined, p.id)} data-trip-map-place={p.id}>
              <span
                className="trip-map-year-dot"
                style={{ '--year-color': p.color } as React.CSSProperties}
                aria-hidden="true"
              />
              <strong>{p.name}</strong>
              <small>{p.count} 条</small>
            </a>
          ))}
        </div>
      </section>

      {/* Full-screen Presentation Stage & Video Recording */}
      <div
        className="trip-map-stage"
        data-trip-map-stage
        dangerouslySetInnerHTML={{ __html: stageHtml }}
      />

      {/* Trip Player Side Card */}
      <section
        className="trip-map-panel"
        data-trip-map-panel
        aria-labelledby="trip-map-panel-title"
        hidden
        dangerouslySetInnerHTML={{ __html: panelHtml }}
      />

      {/* Map Settings Dialog (3D Style / Light / Layers / Tilt / Projection / Routes / Fog / Screenshot) */}
      <dialog
        className="trip-map-side trip-map-settings"
        data-trip-map-settings
        aria-labelledby="trip-map-settings-title"
      >
        <header className="trip-map-side__header">
          <div>
            <p>保存在此浏览器</p>
            <h1 id="trip-map-settings-title">地图设置</h1>
          </div>
          <button
            className="trip-map-side__close"
            type="button"
            data-trip-map-settings-close
            aria-label="关闭地图设置"
          >
            <span className="i-lucide-x" aria-hidden="true" />
          </button>
        </header>
        <form className="trip-map-side__content trip-map-settings__form" data-drawer-content>
          <fieldset>
            <legend>样式</legend>
            <div className="trip-map-settings__choices">
              {mapStyles.map((style) => (
                <label key={style.id} className="trip-map-settings__choice">
                  <input className="sr-only" type="radio" name="style" value={style.id} />
                  <span>{style.label}</span>
                  <small>{style.hint}</small>
                </label>
              ))}
            </div>
          </fieldset>
          <fieldset data-trip-map-standard>
            <legend>光照</legend>
            <div className="trip-map-settings__chips">
              {mapLights.map((light) => (
                <label key={light.id} className="trip-map-settings__choice">
                  <input className="sr-only" type="radio" name="light" value={light.id} />
                  <span>{light.label}</span>
                </label>
              ))}
            </div>
            <p className="trip-map-settings__note">经典样式没有这项设置</p>
          </fieldset>
          <fieldset data-trip-map-standard>
            <legend>显示</legend>
            {mapLayers.map((layer) => (
              <label key={layer.id} className="trip-map-settings__switch">
                <span>
                  {layer.label}
                  <small>{layer.hint}</small>
                </span>
                <input type="checkbox" role="switch" name={layer.id} />
              </label>
            ))}
            <p className="trip-map-settings__note">经典样式没有这些设置</p>
          </fieldset>
          <fieldset data-trip-map-standard>
            <legend>视角</legend>
            <label className="trip-map-settings__switch">
              <span>
                随缩放倾斜
                <small>看全国时平视，靠近街道时倾斜</small>
              </span>
              <input type="checkbox" role="switch" name="tilt" />
            </label>
            <p className="trip-map-settings__note">经典样式始终平视</p>
          </fieldset>
          <fieldset>
            <legend>投影</legend>
            <div className="trip-map-settings__choices">
              {mapProjections.map((proj) => (
                <label key={proj.id} className="trip-map-settings__choice">
                  <input className="sr-only" type="radio" name="projection" value={proj.id} />
                  <span>{proj.label}</span>
                  <small>{proj.hint}</small>
                </label>
              ))}
            </div>
          </fieldset>
          <fieldset>
            <legend>旅程</legend>
            <label className="trip-map-settings__switch">
              <span>
                旅程路线
                <small>关闭后只显示选中的旅程</small>
              </span>
              <input type="checkbox" role="switch" name="routes" />
            </label>
          </fieldset>
          <fieldset>
            <legend>迷雾</legend>
            <label className="trip-map-settings__switch">
              <span>
                迷雾地图
                <small>去过的城市拨开迷雾，记录越多越清晰</small>
              </span>
              <input type="checkbox" role="switch" data-trip-map-fog autoComplete="off" />
            </label>
          </fieldset>
          <div className="trip-map-settings__actions">
            <button
              className="trip-map-settings__reset"
              type="button"
              data-trip-map-settings-reset
            >
              恢复默认
            </button>
            <button
              className="trip-map-settings__reset trip-map-screenshot"
              type="button"
              data-trip-map-screenshot
              disabled
            >
              <span className="i-lucide-camera" aria-hidden="true" />
              保存截图
            </button>
          </div>
        </form>
      </dialog>

      {/* Keyboard Shortcuts Dialog */}
      <dialog
        className="trip-map-shortcuts"
        data-trip-map-shortcuts
        aria-labelledby="trip-map-shortcuts-title"
        dangerouslySetInnerHTML={{ __html: shortcutsHtml }}
      />

      {/* Period Moments Drawer (Year / Month) */}
      <aside
        className="trip-map-side trip-map-moments"
        data-trip-map-moments
        aria-labelledby="trip-map-moments-title"
        hidden
      >
        <header className="trip-map-side__header">
          <div>
            <p data-trip-map-moments-eyebrow />
            <h1 id="trip-map-moments-title" data-trip-map-moments-title />
          </div>
          <button
            className="trip-map-side__close"
            type="button"
            data-trip-map-moments-close
            aria-label="关闭记录，显示全部年份"
          >
            <span className="i-lucide-x" aria-hidden="true" />
          </button>
        </header>
        <div
          className="trip-map-side__content"
          data-drawer-content
          data-trip-map-moments-content
        />
      </aside>

      {/* Place Drawer */}
      <aside
        className="trip-map-side trip-map-drawer"
        data-trip-map-drawer
        role="dialog"
        aria-labelledby="trip-map-drawer-title"
        hidden
      >
        <header className="trip-map-side__header">
          <div>
            <p data-trip-map-drawer-eyebrow />
            <h1 id="trip-map-drawer-title" data-trip-map-drawer-title />
            <p data-trip-map-drawer-detail hidden />
          </div>
          <button
            className="trip-map-side__close"
            type="button"
            data-trip-map-drawer-close
            aria-label="关闭地点详情"
          >
            <span className="i-lucide-x" aria-hidden="true" />
          </button>
        </header>
        <div
          className="trip-map-side__content trip-map-drawer__content"
          data-drawer-content
          data-trip-map-drawer-content
        />
      </aside>

      {/* Trip Details (TripChat) Drawer */}
      <aside
        className="trip-map-side trip-map-trip-details"
        data-trip-map-trip-details
        aria-labelledby="trip-map-trip-details-title"
        hidden
      >
        <header className="trip-map-side__header">
          <div>
            <p data-trip-map-trip-details-eyebrow />
            <h1 id="trip-map-trip-details-title" data-trip-map-trip-details-title />
          </div>
          <button
            className="trip-map-side__close"
            type="button"
            data-trip-map-trip-details-close
            aria-label="关闭旅程"
          >
            <span className="i-lucide-x" aria-hidden="true" />
          </button>
        </header>
        <div
          className="trip-map-side__content"
          data-drawer-content
          data-trip-map-trip-details-content
        />
      </aside>

      {/* Trip List Drawer */}
      {trips.length > 0 && (
        <aside
          className="trip-map-side trip-map-trip-list"
          id="trip-map-trip-list"
          data-trip-map-trip-list
          aria-labelledby="trip-map-trip-list-title"
          hidden={!openTripListInitially}
        >
          <header className="trip-map-side__header">
            <div>
              <p>{tripTotals}</p>
              <h1 id="trip-map-trip-list-title">旅程</h1>
            </div>
            <button
              className="trip-map-side__close"
              type="button"
              data-trip-map-trip-list-close
              aria-label="关闭旅程列表"
            >
              <span className="i-lucide-x" aria-hidden="true" />
            </button>
          </header>
          <div className="trip-map-side__content trip-map-trip-list__content" data-drawer-content>
            {tripsByYear.map(([year, yearTrips]) => (
              <section key={year} data-trip-map-trip-year={year}>
                <h2 className="trip-map-trip-list__year">{year}</h2>
                <ul>
                  {yearTrips.map((trip) => {
                    const covers = trip.momentIds
                      .map((id) => momentsById.get(id))
                      .flatMap((m) => m?.media ?? [])
                      .slice(0, 3)
                    return (
                      <li key={trip.id}>
                        <a
                          className="trip-map-trip-list__trip"
                          href={urls.getPickedTripPath(trip.id)}
                          data-trip-map-trip-link={trip.id}
                        >
                          {covers.length > 0 && (
                            <div className="trip-cover-collage" data-count={covers.length}>
                              {covers.map((c) => (
                                <img key={c.id} src={c.thumbUrl} alt="" loading="lazy" />
                              ))}
                            </div>
                          )}
                          <span className="trip-map-trip-list__text">
                            <span className="trip-map-trip-list__title">{trip.title}</span>
                            <span className="trip-map-trip-list__dates">
                              {formatDateRange(trip.startDate, trip.endDate, 'zh-CN')}
                            </span>
                            <span className="trip-map-trip-list__totals">
                              {trip.dayCount} 天 {trip.placeIds.length} 个地点
                              {trip.drivingKm > 0
                                ? ` 自驾 ${trip.drivingKm.toLocaleString('zh-CN')} 公里`
                                : trip.totalKm > 0
                                  ? ` ${trip.totalKm.toLocaleString('zh-CN')} 公里`
                                  : ''}
                            </span>
                          </span>
                        </a>
                      </li>
                    )
                  })}
                </ul>
              </section>
            ))}
          </div>
        </aside>
      )}

      {/* Photo Lightbox */}
      <dialog className="trip-map-lightbox" data-trip-map-lightbox aria-label="图片查看器">
        <button
          type="button"
          className="trip-map-lightbox__close"
          data-trip-map-lightbox-close
          aria-label="关闭图片"
        >
          <span className="i-lucide-x" aria-hidden="true" />
        </button>
        <button
          type="button"
          className="trip-map-lightbox__previous"
          data-trip-map-lightbox-previous
          aria-label="上一张图片"
        >
          <span className="i-lucide-chevron-left" aria-hidden="true" />
        </button>
        <img
          data-ourtrips-lightbox-img
          alt=""
          style={{ maxWidth: '90vw', maxHeight: '85dvh', objectFit: 'contain', borderRadius: '0.5rem' }}
        />
        <button
          type="button"
          className="trip-map-lightbox__next"
          data-trip-map-lightbox-next
          aria-label="下一张图片"
        >
          <span className="i-lucide-chevron-right" aria-hidden="true" />
        </button>
      </dialog>

      {/* Empty Space Welcome Card over Mapbox */}
      {places.length === 0 && (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 20,
            display: 'grid',
            placeItems: 'center',
            pointerEvents: 'none',
          }}
        >
          <div
            className="auth-card"
            style={{ textAlign: 'center', pointerEvents: 'auto', maxWidth: '22rem' }}
          >
            <Compass size={28} style={{ opacity: 0.65, marginBottom: 8 }} />
            <h3 style={{ margin: '0 0 0.4rem', fontSize: '1.05rem' }}>开启你的第一段旅程</h3>
            <p
              style={{
                margin: '0 0 1.2rem',
                fontSize: '0.84rem',
                color: 'var(--color-tx-2)',
                lineHeight: 1.55,
              }}
            >
              点击右上角「记一笔」上传带定位的照片，或先一键导入示例旅程体验 3D 地图、真实城市迷雾与逐站回放。
            </p>
            {onSeedDemo && (
              <button
                type="button"
                className="btn btn-primary"
                disabled={seeding}
                onClick={onSeedDemo}
              >
                <Sparkles size={14} />
                {seeding ? '正在生成示例旅程…' : '一键导入演示旅程'}
              </button>
            )}
          </div>
        </div>
      )}
    </main>
  )
}
