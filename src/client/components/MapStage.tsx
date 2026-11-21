import { useEffect, useMemo, useRef, useState } from 'react'
import type { Feature, FeatureCollection } from 'geojson'
import mapboxgl from 'mapbox-gl'
import {
  Camera,
  CloudFog,
  Compass,
  FastForward,
  LocateFixed,
  Pause,
  Play,
  RotateCcw,
  Settings2,
  SkipBack,
  SkipForward,
  SlidersHorizontal,
  Sparkles,
  X,
} from 'lucide-react'
import {
  createYearPalette,
  easeInOut,
  formatCurrency,
  formatDateZh,
  formatTimeHM,
  measureLine,
  walkLine,
} from '../../shared/geo.ts'
import type { MomentDTO, PlaceDTO, TripDTO } from '../../shared/types.ts'
import { UserAvatar } from './UserAvatar.tsx'

export interface MapSettingsState {
  style: 'standard' | 'faded' | 'monochrome' | 'classic'
  light: 'auto' | 'time' | 'day' | 'dawn' | 'dusk' | 'night'
  projection: 'globe' | 'mercator'
  buildings: boolean
  roads: boolean
  pois: boolean
  routes: boolean
  tilt: boolean
}

const DEFAULT_SETTINGS: MapSettingsState = {
  style: 'standard',
  light: 'auto',
  projection: 'globe',
  buildings: true,
  roads: true,
  pois: true,
  routes: true,
  tilt: true,
}

const SETTINGS_KEY = 'ourtrips-map-settings'

function loadSettings(): MapSettingsState {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY)
    if (raw) return { ...DEFAULT_SETTINGS, ...(JSON.parse(raw) as Partial<MapSettingsState>) }
  } catch {
    // ignore storage errors
  }
  return DEFAULT_SETTINGS
}

function resolveLightPreset(light: MapSettingsState['light'], systemDark: boolean) {
  if (light === 'auto') return systemDark ? 'night' : 'day'
  if (light === 'time') {
    const h = new Date().getHours()
    if (h >= 5 && h < 7) return 'dawn'
    if (h >= 7 && h < 18) return 'day'
    if (h >= 18 && h < 20) return 'dusk'
    return 'night'
  }
  return light
}

const KIND_EMOJI: Record<string, string> = {
  spot: '📍',
  restaurant: '🍜',
  cafe: '☕',
  hotel: '🛏',
  station: '🚄',
  airport: '✈️',
  park: '🌿',
  museum: '🏛',
  shop: '🛍',
  city: '🏙',
}

interface PlaceSummary {
  place: PlaceDTO
  count: number
  years: number[]
  firstYear: number
  color: string
  photoUrl?: string
}

interface MapStageProps {
  spaceName: string
  mapboxToken: string
  places: PlaceDTO[]
  trips: TripDTO[]
  moments: MomentDTO[]
  memberEmailsById?: Map<string, string>
  selectedPlaceId: string | null
  selectedTripId: string | null
  hoveredTripId: string | null
  playingTripId: string | null
  playingStartIdx: number
  selectedYear: number | null
  drawerOpen: boolean
  pickingCoordinate: boolean
  onPickCoordinate: (lat: number, lng: number) => void
  onCancelPickCoordinate: () => void
  onSelectPlace: (placeId: string) => void
  onSelectTrip: (tripId: string) => void
  onSelectYear: (year: number | null) => void
  onStopPlayback: () => void
  onOpenSettings: () => void
  onOpenLightbox: (urls: string[], index: number) => void
  onSeedDemo?: () => void
  seeding?: boolean
}

export function MapStage({
  spaceName,
  mapboxToken,
  places,
  trips,
  moments,
  memberEmailsById,
  selectedPlaceId,
  selectedTripId,
  hoveredTripId,
  playingTripId,
  playingStartIdx,
  selectedYear,
  drawerOpen,
  pickingCoordinate,
  onPickCoordinate,
  onCancelPickCoordinate,
  onSelectPlace,
  onSelectTrip,
  onSelectYear,
  onStopPlayback,
  onOpenSettings,
  onOpenLightbox,
  onSeedDemo,
  seeding,
}: MapStageProps) {
  const [settings, setSettings] = useState<MapSettingsState>(loadSettings)
  const [settingsDrawerOpen, setSettingsDrawerOpen] = useState(false)
  const [fogOn, setFogOn] = useState(false)
  const [mapboxFailed, setMapboxFailed] = useState(false)

  // Playback state
  const [playIdx, setPlayIdx] = useState(0)
  const [isPlaying, setIsPlaying] = useState(true)
  const [playSpeed, setPlaySpeed] = useState<1 | 2 | 4>(1)
  const [playProgress, setPlayProgress] = useState(0) // 0..1 within current leg

  // Derived year palette & place markers
  const allYears = useMemo(() => {
    const set = new Set<number>()
    for (const m of moments) {
      const y = Number(m.dateKey.slice(0, 4))
      if (y) set.add(y)
    }
    for (const t of trips) {
      const y = Number(t.startDate.slice(0, 4))
      if (y) set.add(y)
    }
    return [...set].sort((a, b) => a - b)
  }, [moments, trips])

  const yearColor = useMemo(() => createYearPalette(allYears), [allYears])

  const placeSummaries = useMemo<PlaceSummary[]>(() => {
    const byPlace = new Map<string, MomentDTO[]>()
    for (const m of moments) {
      if (!m.placeId) continue
      const list = byPlace.get(m.placeId) ?? []
      list.push(m)
      byPlace.set(m.placeId, list)
    }

    return places.map((place) => {
      const list = (byPlace.get(place.id) ?? []).sort((a, b) =>
        b.occurredAt.localeCompare(a.occurredAt),
      )
      const years = [...new Set(list.map((m) => Number(m.dateKey.slice(0, 4))).filter(Boolean))]
      const firstYear = years[0] ?? allYears[allYears.length - 1] ?? new Date().getFullYear()
      const photoUrl = list.flatMap((m) => m.media)[0]?.thumbUrl
      return {
        place,
        count: list.length,
        years,
        firstYear,
        color: yearColor(firstYear),
        photoUrl,
      }
    })
  }, [places, moments, allYears, yearColor])

  const placesById = useMemo(() => new Map(places.map((p) => [p.id, p])), [places])

  // Active playback stops
  const playingTrip = useMemo(
    () => (playingTripId ? trips.find((t) => t.id === playingTripId) ?? null : null),
    [playingTripId, trips],
  )
  const playingStops = useMemo(() => {
    if (!playingTrip) return []
    const idSet = new Set(playingTrip.momentIds)
    return moments
      .filter((m) => idSet.has(m.id))
      .sort((a, b) => a.occurredAt.localeCompare(b.occurredAt))
  }, [playingTrip, moments])

  useEffect(() => {
    if (playingTripId) {
      setPlayIdx(Math.min(playingStartIdx, Math.max(0, playingStops.length - 1)))
      setIsPlaying(true)
      setPlayProgress(0)
    }
  }, [playingTripId, playingStartIdx, playingStops.length])

  // Step-by-step playback animation loop
  useEffect(() => {
    if (!playingTrip || !isPlaying || playingStops.length === 0) return
    const stopDurationMs = Math.round(4200 / playSpeed)
    let rafId = 0
    const start = performance.now()

    const tick = (now: number) => {
      const elapsed = now - start
      const frac = Math.min(1, elapsed / stopDurationMs)
      setPlayProgress(frac)
      if (frac < 1) {
        rafId = requestAnimationFrame(tick)
      } else if (playIdx < playingStops.length - 1) {
        setPlayIdx((i) => i + 1)
        setPlayProgress(0)
      } else {
        setIsPlaying(false)
      }
    }
    rafId = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(rafId)
  }, [playingTrip, isPlaying, playIdx, playSpeed, playingStops.length])

  // Persist map settings & sync page light/dark scheme when set to clock/explicit preset
  useEffect(() => {
    try {
      localStorage.setItem(SETTINGS_KEY, JSON.stringify(settings))
    } catch {
      // ignore
    }
    if (settings.light === 'auto') {
      delete document.documentElement.dataset.scheme
    } else {
      const preset = resolveLightPreset(settings.light, false)
      document.documentElement.dataset.scheme =
        preset === 'night' || preset === 'dusk' ? 'dark' : 'light'
    }
  }, [settings])

  const useMapbox = Boolean(mapboxToken.trim()) && !mapboxFailed

  // Lit cities/provinces stats for Fog of War
  const fogStats = useMemo(() => {
    const cities = new Set(places.map((p) => p.city || p.name).filter(Boolean))
    const provinces = new Set(places.map((p) => p.province).filter(Boolean))
    return { cities: cities.size, provinces: provinces.size }
  }, [places])

  // Active playback route tip for smooth route animation
  const playbackRouteGeo = useMemo(() => {
    if (!playingTrip || playingStops.length === 0) return null
    const allCoords: [number, number][] = []
    for (const seg of playingTrip.segments) {
      for (const pt of seg.coordinates) allCoords.push(pt)
    }
    if (allCoords.length < 2) {
      for (const st of playingStops) {
        const p = st.placeId ? placesById.get(st.placeId) : undefined
        if (p) allCoords.push([p.longitude, p.latitude])
      }
    }
    if (allCoords.length < 2) return null
    const measured = measureLine(allCoords)
    const overallFrac =
      playingStops.length <= 1
        ? 1
        : (playIdx + easeInOut(playProgress)) / Math.max(1, playingStops.length - 1)
    return walkLine(measured, Math.min(1, overallFrac))
  }, [playingTrip, playingStops, placesById, playIdx, playProgress])

  const currentStop = playingStops[playIdx]
  const currentStopPlace = currentStop?.placeId ? placesById.get(currentStop.placeId) : undefined

  // ── Mapbox GL JS integration ─────────────────────────────────────────────
  const mapContainerRef = useRef<HTMLDivElement>(null)
  const mapRef = useRef<mapboxgl.Map | null>(null)
  const markersRef = useRef<mapboxgl.Marker[]>([])
  const [mapReady, setMapReady] = useState(false)

  useEffect(() => {
    setMapboxFailed(false)
  }, [mapboxToken])

  useEffect(() => {
    if (!useMapbox || !mapContainerRef.current) return

    mapboxgl.accessToken = mapboxToken.trim()
    const systemDark = window.matchMedia('(prefers-color-scheme: dark)').matches
    const lightPreset = resolveLightPreset(settings.light, systemDark)
    const styleUrl =
      settings.style === 'classic'
        ? lightPreset === 'night' || lightPreset === 'dusk'
          ? 'mapbox://styles/mapbox/dark-v11'
          : 'mapbox://styles/mapbox/light-v11'
        : 'mapbox://styles/mapbox/standard'

    const map = new mapboxgl.Map({
      container: mapContainerRef.current,
      style: styleUrl,
      center: [108.9, 32.5],
      zoom: 4.1,
      pitch: settings.tilt && settings.style !== 'classic' ? 28 : 0,
      projection: settings.projection,
      preserveDrawingBuffer: true,
    })

    map.on('error', (ev) => {
      const status = (ev.error as { status?: number } | undefined)?.status
      if (status === 401 || status === 403) {
        setMapboxFailed(true)
      }
    })

    map.on('style.load', () => {
      if (settings.style !== 'classic') {
        try {
          map.setConfigProperty('basemap', 'lightPreset', lightPreset)
          map.setConfigProperty(
            'basemap',
            'theme',
            settings.style === 'standard' ? 'default' : settings.style,
          )
          map.setConfigProperty('basemap', 'show3dObjects', settings.buildings)
          map.setConfigProperty('basemap', 'showRoadLabels', settings.roads)
          map.setConfigProperty('basemap', 'showPointOfInterestLabels', settings.pois)
        } catch {
          // ignore unsupported config properties
        }
      }
      setMapReady(true)
    })

    mapRef.current = map
    return () => {
      setMapReady(false)
      markersRef.current.forEach((m) => m.remove())
      markersRef.current = []
      map.remove()
      mapRef.current = null
    }
  }, [
    useMapbox,
    mapboxToken,
    settings.style,
    settings.light,
    settings.projection,
    settings.buildings,
    settings.roads,
    settings.pois,
    settings.tilt,
  ])

  // Coordinate picking listener on Mapbox
  useEffect(() => {
    const map = mapRef.current
    if (!map || !pickingCoordinate) return
    map.getCanvas().style.cursor = 'crosshair'
    const onClick = (e: mapboxgl.MapMouseEvent) => {
      onPickCoordinate(Number(e.lngLat.lat.toFixed(6)), Number(e.lngLat.lng.toFixed(6)))
    }
    map.on('click', onClick)
    return () => {
      map.getCanvas().style.cursor = ''
      map.off('click', onClick)
    }
  }, [pickingCoordinate, onPickCoordinate, mapReady])

  // Sync routes & Fog of War & Playback line onto Mapbox layers
  useEffect(() => {
    const map = mapRef.current
    if (!map || !mapReady) return

    const visibleTrips = trips.filter((t) => {
      if (playingTripId) return t.id === playingTripId
      if (selectedTripId) return t.id === selectedTripId
      if (!settings.routes && !hoveredTripId) return false
      if (selectedYear) {
        return (
          Number(t.startDate.slice(0, 4)) <= selectedYear &&
          Number(t.endDate.slice(0, 4)) >= selectedYear
        )
      }
      return true
    })

    const features: Feature[] = []
    for (const trip of visibleTrips) {
      const tripColor = trip.color || yearColor(Number(trip.startDate.slice(0, 4)))
      const isHighlighted = trip.id === selectedTripId || trip.id === hoveredTripId
      for (const seg of trip.segments) {
        if (seg.coordinates.length < 2) continue
        features.push({
          type: 'Feature',
          properties: {
            tripId: trip.id,
            color: tripColor,
            straight: seg.straight ? 1 : 0,
            highlighted: isHighlighted ? 1 : 0,
          },
          geometry: {
            type: 'LineString',
            coordinates: seg.coordinates,
          },
        })
      }
    }

    const fc: FeatureCollection = { type: 'FeatureCollection', features }
    const existing = map.getSource('ourtrips-routes') as mapboxgl.GeoJSONSource | undefined
    if (existing) {
      existing.setData(fc)
    } else {
      map.addSource('ourtrips-routes', { type: 'geojson', data: fc })
      map.addLayer({
        id: 'ourtrips-routes-solid',
        type: 'line',
        source: 'ourtrips-routes',
        filter: ['==', ['get', 'straight'], 0],
        layout: { 'line-cap': 'round', 'line-join': 'round' },
        paint: {
          'line-color': ['get', 'color'],
          'line-width': ['case', ['==', ['get', 'highlighted'], 1], 4.5, 2.8],
          'line-opacity': playingTripId ? 0.25 : 0.85,
        },
      })
      map.addLayer({
        id: 'ourtrips-routes-dashed',
        type: 'line',
        source: 'ourtrips-routes',
        filter: ['==', ['get', 'straight'], 1],
        layout: { 'line-cap': 'round', 'line-join': 'round' },
        paint: {
          'line-color': ['get', 'color'],
          'line-width': ['case', ['==', ['get', 'highlighted'], 1], 3.5, 2.2],
          'line-dasharray': [2.5, 2.5],
          'line-opacity': playingTripId ? 0.25 : 0.75,
        },
      })
      map.on('click', 'ourtrips-routes-solid', (e) => {
        const props = (e.features?.[0] as { properties?: Record<string, unknown> } | undefined)?.properties
        const id = props?.tripId as string | undefined
        if (id) onSelectTrip(id)
      })
      map.on('click', 'ourtrips-routes-dashed', (e) => {
        const props = (e.features?.[0] as { properties?: Record<string, unknown> } | undefined)?.properties
        const id = props?.tripId as string | undefined
        if (id) onSelectTrip(id)
      })
    }

    // Playback active drawn route
    const playFc: FeatureCollection = {
      type: 'FeatureCollection',
      features:
        playbackRouteGeo && playbackRouteGeo.passed.length >= 2
          ? [
              {
                type: 'Feature',
                properties: {},
                geometry: { type: 'LineString', coordinates: playbackRouteGeo.passed },
              },
            ]
          : [],
    }
    const playSrc = map.getSource('ourtrips-playback') as mapboxgl.GeoJSONSource | undefined
    if (playSrc) {
      playSrc.setData(playFc)
    } else {
      map.addSource('ourtrips-playback', { type: 'geojson', data: playFc })
      map.addLayer({
        id: 'ourtrips-playback-line',
        type: 'line',
        source: 'ourtrips-playback',
        layout: { 'line-cap': 'round', 'line-join': 'round' },
        paint: {
          'line-color': '#21201c',
          'line-width': 4.5,
          'line-opacity': 0.95,
        },
      })
    }

    // Fog of war glowing visited-city overlay
    const fogFc: FeatureCollection = {
      type: 'FeatureCollection',
      features: fogOn
        ? placeSummaries.map((ps) => ({
            type: 'Feature',
            properties: { weight: Math.min(ps.count, 10) },
            geometry: {
              type: 'Point',
              coordinates: [ps.place.longitude, ps.place.latitude],
            },
          }))
        : [],
    }
    const fogSrc = map.getSource('ourtrips-fog') as mapboxgl.GeoJSONSource | undefined
    if (fogSrc) {
      fogSrc.setData(fogFc)
    } else {
      map.addSource('ourtrips-fog', { type: 'geojson', data: fogFc })
      map.addLayer({
        id: 'ourtrips-fog-halo',
        type: 'circle',
        source: 'ourtrips-fog',
        paint: {
          'circle-radius': ['interpolate', ['linear'], ['zoom'], 3, 28, 8, 65],
          'circle-color': '#38bdf8',
          'circle-opacity': 0.22,
          'circle-blur': 0.85,
        },
      })
    }
  }, [
    mapReady,
    trips,
    selectedTripId,
    hoveredTripId,
    playingTripId,
    selectedYear,
    settings.routes,
    yearColor,
    playbackRouteGeo,
    fogOn,
    placeSummaries,
    onSelectTrip,
  ])

  // Render photo-framed & icon balloon markers onto Mapbox
  useEffect(() => {
    const map = mapRef.current
    if (!map || !mapReady) return

    markersRef.current.forEach((m) => m.remove())
    markersRef.current = []

    const activeTripPlaceSet = selectedTripId
      ? new Set(trips.find((t) => t.id === selectedTripId)?.placeIds ?? [])
      : playingTrip
        ? new Set(playingTrip.placeIds)
        : null

    for (const item of placeSummaries) {
      if (activeTripPlaceSet && !activeTripPlaceSet.has(item.place.id)) continue
      const dimmed = Boolean(selectedYear && !item.years.includes(selectedYear))

      const el = document.createElement('div')
      el.className = 'map-pin'
      el.dataset.selected = String(item.place.id === selectedPlaceId)
      el.dataset.dimmed = String(dimmed)

      if (item.photoUrl) {
        el.innerHTML = `
          <div class="map-pin__photo-frame">
            <img class="map-pin__photo" src="${item.photoUrl}" alt="" />
            <span class="map-pin__dot" style="background:${item.color}"></span>
            ${item.count > 1 ? `<span class="map-pin__count">${item.count}</span>` : ''}
          </div>
          <span class="map-pin__label">${item.place.name.replace(/</g, '&lt;')}</span>
        `
      } else {
        const emoji = KIND_EMOJI[item.place.kind] ?? '📍'
        el.innerHTML = `
          <div style="position:relative">
            <div class="map-pin__balloon" style="background:${item.color}">${emoji}</div>
            ${item.count > 1 ? `<span class="map-pin__count">${item.count}</span>` : ''}
          </div>
          <span class="map-pin__label">${item.place.name.replace(/</g, '&lt;')}</span>
        `
      }

      el.addEventListener('click', (e) => {
        e.stopPropagation()
        onSelectPlace(item.place.id)
      })

      const marker = new mapboxgl.Marker({ element: el, anchor: 'bottom' })
        .setLngLat([item.place.longitude, item.place.latitude])
        .addTo(map)
      markersRef.current.push(marker)
    }
  }, [
    mapReady,
    placeSummaries,
    selectedPlaceId,
    selectedTripId,
    playingTrip,
    selectedYear,
    trips,
    onSelectPlace,
  ])

  // Fly camera to selected place, selected trip, or current playback stop
  useEffect(() => {
    const map = mapRef.current
    if (!map || !mapReady) return

    if (playingTrip && currentStopPlace) {
      map.flyTo({
        center: [currentStopPlace.longitude, currentStopPlace.latitude],
        zoom: 9.2,
        pitch: settings.tilt && settings.style !== 'classic' ? 45 : 0,
        duration: 1300,
      })
      return
    }

    if (selectedPlaceId) {
      const p = placesById.get(selectedPlaceId)
      if (p) {
        map.flyTo({
          center: [p.longitude, p.latitude],
          zoom: Math.max(map.getZoom(), 9.5),
          padding: { right: drawerOpen ? 380 : 40, left: 40, top: 80, bottom: 60 },
          duration: 900,
        })
      }
      return
    }

    const focusTripId = selectedTripId || hoveredTripId
    if (focusTripId) {
      const trip = trips.find((t) => t.id === focusTripId)
      if (trip) {
        const coords: [number, number][] = []
        for (const seg of trip.segments) coords.push(...seg.coordinates)
        for (const pid of trip.placeIds) {
          const p = placesById.get(pid)
          if (p) coords.push([p.longitude, p.latitude])
        }
        if (coords.length >= 2) {
          const bounds = new mapboxgl.LngLatBounds(coords[0]!, coords[0]!)
          coords.forEach((c) => bounds.extend(c))
          map.fitBounds(bounds, {
            padding: { right: drawerOpen ? 420 : 80, left: 80, top: 96, bottom: 96 },
            maxZoom: 10,
            duration: 950,
          })
        } else if (coords.length === 1) {
          map.flyTo({ center: coords[0]!, zoom: 9, duration: 850 })
        }
      }
    }
  }, [
    mapReady,
    selectedPlaceId,
    selectedTripId,
    hoveredTripId,
    playingTrip,
    currentStopPlace,
    placesById,
    trips,
    drawerOpen,
    settings.tilt,
    settings.style,
  ])

  function handleResetView() {
    const map = mapRef.current
    if (!map) return
    if (places.length >= 2) {
      const bounds = new mapboxgl.LngLatBounds(
        [places[0]!.longitude, places[0]!.latitude],
        [places[0]!.longitude, places[0]!.latitude],
      )
      places.forEach((p) => bounds.extend([p.longitude, p.latitude]))
      map.fitBounds(bounds, { padding: 90, maxZoom: 10, duration: 850 })
    } else if (places.length === 1) {
      map.flyTo({ center: [places[0]!.longitude, places[0]!.latitude], zoom: 9, duration: 850 })
    } else {
      map.flyTo({ center: [108.9, 32.5], zoom: 4.1, pitch: 0, bearing: 0, duration: 850 })
    }
  }

  function handleLocate() {
    if (!navigator.geolocation) return
    navigator.geolocation.getCurrentPosition((pos) => {
      mapRef.current?.flyTo({
        center: [pos.coords.longitude, pos.coords.latitude],
        zoom: 11,
        duration: 900,
      })
    })
  }

  function handleScreenshot() {
    const map = mapRef.current
    if (!map) {
      alert('截图功能需在 Mapbox 地图模式下使用。')
      return
    }
    const srcCanvas = map.getCanvas()
    const out = document.createElement('canvas')
    out.width = srcCanvas.width
    out.height = srcCanvas.height + 90
    const ctx = out.getContext('2d')
    if (!ctx) return
    ctx.fillStyle = '#fdfdfc'
    ctx.fillRect(0, 0, out.width, out.height)
    ctx.drawImage(srcCanvas, 0, 0)
    ctx.fillStyle = '#21201c'
    ctx.font = '600 28px -apple-system, BlinkMacSystemFont, sans-serif'
    ctx.fillText(spaceName, 36, srcCanvas.height + 54)
    ctx.fillStyle = '#63635e'
    ctx.font = '400 20px ui-monospace, monospace'
    const statsText = `${places.length} 个地点 · ${trips.length} 段旅程 · ${moments.length} 条记录`
    ctx.fillText(statsText, out.width - ctx.measureText(statsText).width - 36, srcCanvas.height + 54)

    const link = document.createElement('a')
    link.download = `${spaceName}-travel-map.png`
    link.href = out.toDataURL('image/png')
    link.click()
  }

  return (
    <div className="map-stage">
      {/* Main Canvas: Mapbox GL JS or Interactive Vector Fallback */}
      {useMapbox ? (
        <div ref={mapContainerRef} className="map-canvas" />
      ) : (
        <VectorFallbackMap
          places={placeSummaries}
          trips={trips}
          selectedPlaceId={selectedPlaceId}
          selectedTripId={selectedTripId}
          hoveredTripId={hoveredTripId}
          playingTripId={playingTripId}
          playbackPassed={playbackRouteGeo?.passed ?? null}
          selectedYear={selectedYear}
          fogOn={fogOn}
          showRoutes={settings.routes}
          pickingCoordinate={pickingCoordinate}
          yearColor={yearColor}
          onPickCoordinate={onPickCoordinate}
          onSelectPlace={onSelectPlace}
          onSelectTrip={onSelectTrip}
          onSeedDemo={onSeedDemo}
          seeding={seeding}
        />
      )}

      {/* Coordinate picking banner */}
      {pickingCoordinate && (
        <div className="glass-pill pick-coord-banner">
          <Compass size={15} />
          <span>请在地图上点击想要标记的位置</span>
          <button type="button" className="btn btn-sm" onClick={onCancelPickCoordinate}>
            取消
          </button>
        </div>
      )}

      {/* Bottom-left: Year Filter Legend & Fallback Notice */}
      {!playingTrip && (
        <div className="map-bottom-left">
          {fogOn && (
            <div className="glass-pill fallback-notice mono">
              <CloudFog size={14} />
              已点亮 {fogStats.provinces} 个省/区 · {fogStats.cities} 座城市
            </div>
          )}

          {allYears.length > 0 && (
            <div className="glass-pill year-legend" role="group" aria-label="按年份筛选">
              <button
                type="button"
                className="year-chip"
                data-active={selectedYear === null}
                onClick={() => onSelectYear(null)}
              >
                全部
              </button>
              {allYears.map((y) => (
                <button
                  key={y}
                  type="button"
                  className="year-chip"
                  data-active={selectedYear === y}
                  onClick={() => onSelectYear(selectedYear === y ? null : y)}
                >
                  <span className="year-dot" style={{ background: yearColor(y) }} />
                  {y}
                </button>
              ))}
            </div>
          )}

          {!useMapbox && (
            <div className="glass-pill fallback-notice">
              <Sparkles size={13} />
              <span>
                {mapboxFailed
                  ? 'Mapbox Token 校验失败，已切换至矢量足迹预览 · '
                  : '当前为免 Token 矢量足迹预览 · '}
                <button type="button" onClick={onOpenSettings}>
                  配置 Mapbox Token 解锁 3D 地图
                </button>
              </span>
            </div>
          )}
        </div>
      )}

      {/* Bottom-right: Quick Map Controls */}
      {!playingTrip && (
        <div className="map-bottom-right" data-shifted={drawerOpen}>
          <button
            type="button"
            className="icon-btn"
            aria-pressed={fogOn}
            onClick={() => setFogOn((v) => !v)}
            title="探索迷雾模式"
          >
            <CloudFog size={16} />
          </button>
          {useMapbox && (
            <>
              <button
                type="button"
                className="icon-btn"
                onClick={handleResetView}
                title="重置视角"
              >
                <RotateCcw size={16} />
              </button>
              <button
                type="button"
                className="icon-btn"
                onClick={handleLocate}
                title="定位到我"
              >
                <LocateFixed size={16} />
              </button>
              <button
                type="button"
                className="icon-btn"
                onClick={handleScreenshot}
                title="保存地图截图"
              >
                <Camera size={16} />
              </button>
              <button
                type="button"
                className="icon-btn"
                aria-pressed={settingsDrawerOpen}
                onClick={() => setSettingsDrawerOpen((v) => !v)}
                title="地图样式与光影设置"
              >
                <SlidersHorizontal size={16} />
              </button>
            </>
          )}
        </div>
      )}

      {/* Map Style & Lighting Settings Drawer */}
      {settingsDrawerOpen && (
        <aside className="side-drawer" style={{ width: '21rem', zIndex: 42 }}>
          <div className="side-drawer__header">
            <div>
              <p className="side-drawer__eyebrow">Mapbox Standard 3D</p>
              <h2 className="side-drawer__title">地图外观与光影</h2>
            </div>
            <button
              type="button"
              className="icon-btn"
              onClick={() => setSettingsDrawerOpen(false)}
            >
              <X size={15} />
            </button>
          </div>
          <div className="side-drawer__body">
            <div className="field">
              <label>地图风格</label>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2,1fr)', gap: 6 }}>
                {(
                  [
                    ['standard', '标准 3D'],
                    ['faded', '淡雅 3D'],
                    ['monochrome', '单色 3D'],
                    ['classic', '经典 2D'],
                  ] as const
                ).map(([id, label]) => (
                  <button
                    key={id}
                    type="button"
                    className={`btn btn-sm ${settings.style === id ? 'btn-primary' : ''}`}
                    onClick={() => setSettings((s) => ({ ...s, style: id }))}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>

            <div className="field">
              <label>光照预设</label>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3,1fr)', gap: 6 }}>
                {(
                  [
                    ['auto', '跟随系统'],
                    ['time', '按时间'],
                    ['day', '白天'],
                    ['dawn', '黎明'],
                    ['dusk', '黄昏'],
                    ['night', '夜晚'],
                  ] as const
                ).map(([id, label]) => (
                  <button
                    key={id}
                    type="button"
                    className={`btn btn-sm ${settings.light === id ? 'btn-primary' : ''}`}
                    onClick={() => setSettings((s) => ({ ...s, light: id }))}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>

            <div className="field">
              <label>投影方式</label>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2,1fr)', gap: 6 }}>
                <button
                  type="button"
                  className={`btn btn-sm ${settings.projection === 'globe' ? 'btn-primary' : ''}`}
                  onClick={() => setSettings((s) => ({ ...s, projection: 'globe' }))}
                >
                  地球仪
                </button>
                <button
                  type="button"
                  className={`btn btn-sm ${settings.projection === 'mercator' ? 'btn-primary' : ''}`}
                  onClick={() => setSettings((s) => ({ ...s, projection: 'mercator' }))}
                >
                  平面展开
                </button>
              </div>
            </div>

            <div className="field" style={{ gap: 8 }}>
              <label>图层与显示</label>
              {(
                [
                  ['routes', '在总览地图显示所有旅程路线'],
                  ['buildings', '3D 建筑与地标'],
                  ['roads', '道路名称'],
                  ['pois', '商铺与兴趣点'],
                  ['tilt', '3D 倾斜俯瞰视角'],
                ] as const
              ).map(([key, label]) => (
                <label
                  key={key}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    fontSize: '0.84rem',
                    color: 'var(--color-tx)',
                    cursor: 'pointer',
                  }}
                >
                  <span>{label}</span>
                  <input
                    type="checkbox"
                    checked={settings[key]}
                    onChange={(e) => setSettings((s) => ({ ...s, [key]: e.target.checked }))}
                  />
                </label>
              ))}
            </div>

            <button
              type="button"
              className="btn btn-sm"
              style={{ width: '100%' }}
              onClick={() => setSettings(DEFAULT_SETTINGS)}
            >
              <Settings2 size={13} />
              恢复默认设置
            </button>
          </div>
        </aside>
      )}

      {/* Step-by-step Trip Playback Card */}
      {playingTrip && currentStop && (
        <section className="player-card" aria-label="旅程回放播放器">
          <div className="player-progress">
            <div
              className="player-progress__fill"
              style={{
                width: `${(((playIdx + playProgress) / Math.max(1, playingStops.length)) * 100).toFixed(1)}%`,
              }}
            />
          </div>

          {currentStop.media[0] && (
            <img
              src={currentStop.media[0].url}
              alt=""
              className="player-card__media"
              onClick={() =>
                onOpenLightbox(
                  currentStop.media.map((m) => m.url),
                  0,
                )
              }
            />
          )}

          <div className="player-card__body">
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                fontSize: '0.75rem',
                color: 'var(--color-tx-3)',
                marginBottom: 4,
              }}
            >
              <span className="mono">
                {playingTrip.title} · 第 {playIdx + 1}/{playingStops.length} 站
              </span>
              <span className="mono">
                {formatDateZh(currentStop.dateKey)} {formatTimeHM(currentStop.occurredAt)}
              </span>
            </div>

            <div style={{ fontWeight: 600, fontSize: '0.98rem', marginBottom: 4 }}>
              {currentStopPlace?.name ?? '旅途中'}
            </div>

            {currentStop.text && (
              <p
                style={{
                  margin: '0 0 0.5rem',
                  fontSize: '0.84rem',
                  color: 'var(--color-tx-2)',
                  lineHeight: 1.55,
                  display: '-webkit-box',
                  WebkitLineClamp: 3,
                  WebkitBoxOrient: 'vertical',
                  overflow: 'hidden',
                }}
              >
                {currentStop.text}
              </p>
            )}

            <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
              <span className="author-pill" style={{ fontSize: '0.75rem', color: 'var(--color-tx-2)' }}>
                <UserAvatar
                  name={currentStop.authorName}
                  color={currentStop.authorAvatarColor}
                  email={memberEmailsById?.get(currentStop.authorId)}
                />
                {currentStop.authorName}
              </span>
              {currentStop.cost?.amount && (
                <span className="cost-chip mono">
                  {formatCurrency(currentStop.cost.amount, currentStop.cost.currency)}
                </span>
              )}
            </div>
          </div>

          <div className="player-card__controls">
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <button
                type="button"
                className="btn btn-sm"
                disabled={playIdx <= 0}
                onClick={() => {
                  setPlayIdx((i) => Math.max(0, i - 1))
                  setPlayProgress(0)
                }}
                aria-label="上一站"
              >
                <SkipBack size={14} />
              </button>
              <button
                type="button"
                className="btn btn-primary btn-sm"
                onClick={() => {
                  if (!isPlaying && playIdx >= playingStops.length - 1) {
                    setPlayIdx(0)
                    setPlayProgress(0)
                  }
                  setIsPlaying((v) => !v)
                }}
              >
                {isPlaying ? <Pause size={14} /> : <Play size={14} />}
                {isPlaying ? '暂停' : '继续'}
              </button>
              <button
                type="button"
                className="btn btn-sm"
                disabled={playIdx >= playingStops.length - 1}
                onClick={() => {
                  setPlayIdx((i) => Math.min(playingStops.length - 1, i + 1))
                  setPlayProgress(0)
                }}
                aria-label="下一站"
              >
                <SkipForward size={14} />
              </button>
            </div>

            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <button
                type="button"
                className="btn btn-sm mono"
                onClick={() => setPlaySpeed((s) => (s === 1 ? 2 : s === 2 ? 4 : 1))}
                title="切换回放倍速"
              >
                <FastForward size={12} />
                {playSpeed}x
              </button>
              <button
                type="button"
                className="btn btn-sm"
                onClick={onStopPlayback}
                aria-label="退出回放"
              >
                <X size={14} />
              </button>
            </div>
          </div>
        </section>
      )}
    </div>
  )
}

// ── Interactive Vector Fallback Map (zero external dependencies, crisp SVG) ─

interface VectorFallbackMapProps {
  places: PlaceSummary[]
  trips: TripDTO[]
  selectedPlaceId: string | null
  selectedTripId: string | null
  hoveredTripId: string | null
  playingTripId: string | null
  playbackPassed: [number, number][] | null
  selectedYear: number | null
  fogOn: boolean
  showRoutes: boolean
  pickingCoordinate: boolean
  yearColor: (year: number) => string
  onPickCoordinate: (lat: number, lng: number) => void
  onSelectPlace: (placeId: string) => void
  onSelectTrip: (tripId: string) => void
  onSeedDemo?: () => void
  seeding?: boolean
}

function VectorFallbackMap({
  places,
  trips,
  selectedPlaceId,
  selectedTripId,
  hoveredTripId,
  playingTripId,
  playbackPassed,
  selectedYear,
  fogOn,
  showRoutes,
  pickingCoordinate,
  yearColor,
  onPickCoordinate,
  onSelectPlace,
  onSelectTrip,
  onSeedDemo,
  seeding,
}: VectorFallbackMapProps) {
  const svgRef = useRef<SVGSVGElement>(null)
  const [zoom, setZoom] = useState(1)
  const [pan, setPan] = useState({ x: 0, y: 0 })
  const dragging = useRef<{ x: number; y: number; px: number; py: number } | null>(null)

  // Compute bounding box from places (default China extent)
  const extent = useMemo(() => {
    if (places.length === 0) {
      return { minLng: 82, maxLng: 132, minLat: 18, maxLat: 48 }
    }
    let minLng = Infinity
    let maxLng = -Infinity
    let minLat = Infinity
    let maxLat = -Infinity
    for (const p of places) {
      minLng = Math.min(minLng, p.place.longitude)
      maxLng = Math.max(maxLng, p.place.longitude)
      minLat = Math.min(minLat, p.place.latitude)
      maxLat = Math.max(maxLat, p.place.latitude)
    }
    const padLng = Math.max(3.5, (maxLng - minLng) * 0.35)
    const padLat = Math.max(2.5, (maxLat - minLat) * 0.35)
    return {
      minLng: minLng - padLng,
      maxLng: maxLng + padLng,
      minLat: minLat - padLat,
      maxLat: maxLat + padLat,
    }
  }, [places])

  const W = 1200
  const H = 760

  const project = (lng: number, lat: number): [number, number] => {
    const x = ((lng - extent.minLng) / Math.max(0.01, extent.maxLng - extent.minLng)) * W
    const y = ((extent.maxLat - lat) / Math.max(0.01, extent.maxLat - extent.minLat)) * H
    return [x, y]
  }

  const unproject = (clientX: number, clientY: number): [number, number] | null => {
    const svg = svgRef.current
    if (!svg) return null
    const rect = svg.getBoundingClientRect()
    const nx = (clientX - rect.left - rect.width / 2 - pan.x) / zoom + rect.width / 2
    const ny = (clientY - rect.top - rect.height / 2 - pan.y) / zoom + rect.height / 2
    const vx = (nx / rect.width) * W
    const vy = (ny / rect.height) * H
    const lng = extent.minLng + (vx / W) * (extent.maxLng - extent.minLng)
    const lat = extent.maxLat - (vy / H) * (extent.maxLat - extent.minLat)
    return [Number(lat.toFixed(6)), Number(lng.toFixed(6))]
  }

  const activeTripPlaceSet = selectedTripId
    ? new Set(trips.find((t) => t.id === selectedTripId)?.placeIds ?? [])
    : playingTripId
      ? new Set(trips.find((t) => t.id === playingTripId)?.placeIds ?? [])
      : null

  const visibleTrips = trips.filter((t) => {
    if (playingTripId) return t.id === playingTripId
    if (selectedTripId) return t.id === selectedTripId
    if (!showRoutes && !hoveredTripId) return false
    if (selectedYear) {
      return (
        Number(t.startDate.slice(0, 4)) <= selectedYear &&
        Number(t.endDate.slice(0, 4)) >= selectedYear
      )
    }
    return true
  })

  return (
    <div
      className="map-canvas"
      style={{
        cursor: pickingCoordinate ? 'crosshair' : 'grab',
        background:
          'radial-gradient(circle at 50% 45%, color-mix(in srgb, var(--color-inline) 90%, transparent), var(--color-bg))',
      }}
      onWheel={(e) => {
        setZoom((z) => Math.max(0.6, Math.min(4, z * (e.deltaY > 0 ? 0.92 : 1.09))))
      }}
      onPointerDown={(e) => {
        if (pickingCoordinate) {
          const coords = unproject(e.clientX, e.clientY)
          if (coords) onPickCoordinate(coords[0], coords[1])
          return
        }
        dragging.current = { x: e.clientX, y: e.clientY, px: pan.x, py: pan.y }
      }}
      onPointerMove={(e) => {
        if (!dragging.current) return
        setPan({
          x: dragging.current.px + (e.clientX - dragging.current.x),
          y: dragging.current.py + (e.clientY - dragging.current.y),
        })
      }}
      onPointerUp={() => {
        dragging.current = null
      }}
    >
      <svg
        ref={svgRef}
        viewBox={`0 0 ${W} ${H}`}
        preserveAspectRatio="xMidYMid slice"
        style={{
          width: '100%',
          height: '100%',
          transform: `translate(${pan.x}px, ${pan.y}px) scale(${zoom})`,
          transformOrigin: 'center',
          transition: dragging.current ? 'none' : 'transform 120ms ease-out',
        }}
      >
        <defs>
          <pattern id="dot-grid" width="32" height="32" patternUnits="userSpaceOnUse">
            <circle cx="16" cy="16" r="1.15" fill="var(--color-border)" />
          </pattern>
        </defs>
        <rect width={W} height={H} fill="url(#dot-grid)" />

        {/* Subtle lat/lng graticule lines */}
        {[0.2, 0.4, 0.6, 0.8].map((t) => (
          <g key={t} opacity="0.45">
            <line
              x1={0}
              y1={H * t}
              x2={W}
              y2={H * t}
              stroke="var(--color-border)"
              strokeDasharray="4 6"
            />
            <line
              x1={W * t}
              y1={0}
              x2={W * t}
              y2={H}
              stroke="var(--color-border)"
              strokeDasharray="4 6"
            />
          </g>
        ))}

        {/* Fog of war mist + glowing visited city halos */}
        {fogOn && (
          <g>
            <rect width={W} height={H} fill="var(--color-tx)" opacity="0.16" />
            {places.map((item) => {
              const [cx, cy] = project(item.place.longitude, item.place.latitude)
              return (
                <circle
                  key={`fog-${item.place.id}`}
                  cx={cx}
                  cy={cy}
                  r={34 + Math.min(item.count * 6, 36)}
                  fill="var(--color-bg)"
                  opacity="0.72"
                />
              )
            })}
          </g>
        )}

        {/* Trip route segments */}
        {visibleTrips.map((trip) => {
          const stroke = trip.color || yearColor(Number(trip.startDate.slice(0, 4)))
          const active = trip.id === selectedTripId || trip.id === hoveredTripId
          return (
            <g key={trip.id} style={{ cursor: 'pointer' }} onClick={() => onSelectTrip(trip.id)}>
              {trip.segments.map((seg, idx) => {
                const pts = seg.coordinates
                  .map(([lng, lat]) => project(lng, lat).join(','))
                  .join(' ')
                return (
                  <polyline
                    key={`${trip.id}-${idx}`}
                    points={pts}
                    fill="none"
                    stroke={stroke}
                    strokeWidth={active ? 4 : 2.5}
                    strokeDasharray={seg.straight ? '7 6' : undefined}
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    opacity={playingTripId ? 0.25 : active ? 1 : 0.78}
                  />
                )
              })}
            </g>
          )
        })}

        {/* Active playback animated route */}
        {playbackPassed && playbackPassed.length >= 2 && (
          <polyline
            points={playbackPassed.map(([lng, lat]) => project(lng, lat).join(',')).join(' ')}
            fill="none"
            stroke="var(--color-tx)"
            strokeWidth={4.5}
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        )}

        {/* Place pins (photo-framed or year-colored balloon) */}
        {places.map((item) => {
          if (activeTripPlaceSet && !activeTripPlaceSet.has(item.place.id)) return null
          const [cx, cy] = project(item.place.longitude, item.place.latitude)
          const selected = item.place.id === selectedPlaceId
          const dimmed = Boolean(selectedYear && !item.years.includes(selectedYear))

          return (
            <g
              key={item.place.id}
              transform={`translate(${cx}, ${cy})`}
              opacity={dimmed ? 0.28 : 1}
              style={{ cursor: 'pointer' }}
              onClick={(e) => {
                e.stopPropagation()
                onSelectPlace(item.place.id)
              }}
            >
              <circle
                cx={0}
                cy={0}
                r={selected ? 7 : 4.5}
                fill={item.color}
                stroke="#ffffff"
                strokeWidth={2}
              />
              {item.photoUrl ? (
                <g transform={`translate(-22, ${selected ? -58 : -52})`}>
                  <rect
                    width={44}
                    height={44}
                    rx={10}
                    fill="#ffffff"
                    stroke={selected ? item.color : 'rgba(0,0,0,0.12)'}
                    strokeWidth={selected ? 2.5 : 1}
                  />
                  <clipPath id={`clip-${item.place.id}`}>
                    <rect x={2.5} y={2.5} width={39} height={39} rx={8} />
                  </clipPath>
                  <image
                    href={item.photoUrl}
                    x={2.5}
                    y={2.5}
                    width={39}
                    height={39}
                    preserveAspectRatio="xMidYMid slice"
                    clipPath={`url(#clip-${item.place.id})`}
                  />
                  <circle cx={42} cy={2} r={5} fill={item.color} stroke="#ffffff" strokeWidth={1.8} />
                </g>
              ) : (
                <g transform="translate(0, -24)">
                  <circle r={13} fill={item.color} stroke="#ffffff" strokeWidth={2} />
                  <text textAnchor="middle" dy="0.36em" fontSize={12}>
                    {KIND_EMOJI[item.place.kind] ?? '📍'}
                  </text>
                </g>
              )}

              <text
                y={18}
                textAnchor="middle"
                fontSize={12}
                fontWeight={selected ? 700 : 500}
                fill="var(--color-tx)"
                stroke="var(--color-bg)"
                strokeWidth={3.5}
                paintOrder="stroke"
              >
                {item.place.name.slice(0, 12)}
              </text>
            </g>
          )
        })}
      </svg>

      {/* Empty Space Welcome Overlay */}
      {places.length === 0 && (
        <div
          style={{
            position: 'absolute',
            inset: 0,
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
            <p style={{ margin: '0 0 1.2rem', fontSize: '0.84rem', color: 'var(--color-tx-2)', lineHeight: 1.55 }}>
              点击右上角「记一笔」上传带定位的照片，或先一键导入示例旅程体验地图、迷雾与逐站回放。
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
    </div>
  )
}
