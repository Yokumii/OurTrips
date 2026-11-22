import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { MomentDTO, SpaceDTO, SpaceSnapshotDTO, TripDTO, UserDTO } from '../shared/types.ts'
import { AuthGate } from './components/AuthGate.tsx'
import { BrandIcon } from './components/BrandIcon.tsx'
import { CalendarView } from './components/CalendarView.tsx'
import {
  BillEditorModal,
  Lightbox,
  MomentEditorModal,
  SpaceSettingsModal,
  TripEditorModal,
} from './components/Editors.tsx'
import { TripMapHost } from './components/TripMapHost.tsx'
import { MapStage } from './components/MapStage.tsx'
import { PlaceDrawer } from './components/PlaceDrawer.tsx'
import { ReviewView } from './components/ReviewView.tsx'
import { TopBar, type AppView } from './components/TopBar.tsx'
import { TripDetailsDrawer, TripListDrawer } from './components/TripDrawers.tsx'
import { api, ApiError, invalidateApiSession, subscribeApiErrors } from './lib/api.ts'

function parseInitialRoute(): { inviteCode?: string; spaceSlug?: string; view: AppView } {
  const path = window.location.pathname
  const inviteMatch = path.match(/^\/invite\/([^/]+)\/?$/)
  if (inviteMatch) {
    return { inviteCode: decodeURIComponent(inviteMatch[1]!), view: 'map' }
  }
  const spaceMatch = path.match(/^\/s\/([^/]+)(?:\/(map|trips?|calendar|review))?/)
  if (spaceMatch) {
    const raw = spaceMatch[2]
    const view: AppView =
      raw === 'trip' || raw === 'trips'
        ? 'trips'
        : raw === 'calendar'
          ? 'calendar'
          : raw === 'review'
            ? 'review'
            : 'map'
    return {
      spaceSlug: decodeURIComponent(spaceMatch[1]!),
      view,
    }
  }
  return { view: 'map' }
}

export function App() {
  const initialRoute = useMemo(parseInitialRoute, [])

  const [booting, setBooting] = useState(true)
  const [user, setUser] = useState<UserDTO | null>(null)
  const [spaces, setSpaces] = useState<SpaceDTO[]>([])
  const [allowRegistration, setAllowRegistration] = useState(true)
  const [hasUsers, setHasUsers] = useState(true)
  const [inviteCode, setInviteCode] = useState<string | undefined>(initialRoute.inviteCode)

  const [activeSlug, setActiveSlug] = useState<string | null>(initialRoute.spaceSlug ?? null)
  const [view, setView] = useState<AppView>(initialRoute.view)
  const [snapshot, setSnapshot] = useState<SpaceSnapshotDTO | null>(null)
  const [revision, setRevision] = useState(1)
  const activeSpaceRef = useRef(activeSlug)
  const spaceGeneration = useRef(0)
  const snapshotRequest = useRef(0)
  const [spaceRevision, setSpaceRevision] = useState(0)
  const [snapshotError, setSnapshotError] = useState('')
  const [sessionMessage, setSessionMessage] = useState('')
  const [bootError, setBootError] = useState('')
  const [bootAttempt, setBootAttempt] = useState(0)

  // Cross-view deep links (Review -> Calendar day, Calendar -> Year review, Review -> Map trip)
  const [calendarFocusDate, setCalendarFocusDate] = useState<string | null>(null)
  const [reviewFocusYear, setReviewFocusYear] = useState<number | 'all'>('all')

  // Fallback map selection & playback state (also tracks initial picked trip for TripMapHost)
  const [selectedPlaceId, setSelectedPlaceId] = useState<string | null>(null)
  const [selectedTripId, setSelectedTripId] = useState<string | null>(null)
  const [hoveredTripId, setHoveredTripId] = useState<string | null>(null)
  const [playingTripId, setPlayingTripId] = useState<string | null>(null)
  const [playingStartIdx, setPlayingStartIdx] = useState(0)
  const [selectedYear, setSelectedYear] = useState<number | null>(null)

  // Modals & editors
  const [momentEditor, setMomentEditor] = useState<{
    open: boolean
    moment?: MomentDTO | null
    defaultPlaceId?: string | null
    defaultTripId?: string | null
    defaultDateKey?: string | null
  }>({ open: false })
  const [pickingCoordinate, setPickingCoordinate] = useState(false)
  const [pickedCoords, setPickedCoords] = useState<{ lat: number; lng: number } | null>(null)

  const [tripEditor, setTripEditor] = useState<{ open: boolean; trip?: TripDTO | null }>({
    open: false,
  })
  const [billEditor, setBillEditor] = useState<{ open: boolean; tripId?: string | null }>({
    open: false,
  })
  const [spaceSettings, setSpaceSettings] = useState<{
    open: boolean
    tab: 'general' | 'members' | 'create'
  }>({ open: false, tab: 'general' })
  const [lightbox, setLightbox] = useState<{ urls: string[]; index: number } | null>(null)

  const [syncingRoutes, setSyncingRoutes] = useState(false)
  const [seeding, setSeeding] = useState(false)

  const selectSpace = useCallback((slug: string | null) => {
    activeSpaceRef.current = slug
    spaceGeneration.current += 1
    snapshotRequest.current += 1
    setActiveSlug(slug)
    setSpaceRevision((value) => value + 1)
    setSnapshot(null)
    setSnapshotError('')
    setSessionMessage('')
    setSelectedPlaceId(null)
    setSelectedTripId(null)
    setHoveredTripId(null)
    setPlayingTripId(null)
    setSelectedYear(null)
    setCalendarFocusDate(null)
    setReviewFocusYear('all')
    setMomentEditor({ open: false })
    setTripEditor({ open: false })
    setBillEditor({ open: false })
    setSpaceSettings({ open: false, tab: 'general' })
    setPickingCoordinate(false)
    setPickedCoords(null)
    setLightbox(null)
    setSyncingRoutes(false)
    setSeeding(false)
  }, [])

  const clearSession = useCallback(() => {
    invalidateApiSession()
    selectSpace(null)
    setUser(null)
    setSpaces([])
    setView('map')
    window.history.replaceState(null, '', '/')
  }, [selectSpace])

  useEffect(() => {
    let disposed = false
    const recovering = new Set<string>()
    const unsubscribe = subscribeApiErrors((error, url) => {
      if (error.status === 401) {
        clearSession()
        setSessionMessage('登录状态已过期，请重新登录')
        return
      }
      const match = url.match(/^\/api\/spaces\/([^/]+)\//)
      const slug = match ? decodeURIComponent(match[1]!) : null
      if (slug && slug !== activeSpaceRef.current) return
      setSessionMessage(error.message)
      if (error.status !== 403 || !slug || slug !== activeSpaceRef.current || recovering.has(slug)) return
      recovering.add(slug)
      const generation = spaceGeneration.current
      void api.listSpaces().then(({ spaces: available }) => {
        if (disposed || generation !== spaceGeneration.current) return
        setSpaces(available)
        if (available.some((space) => space.slug === slug)) return
        const fallback = available[0]
        selectSpace(fallback?.slug ?? null)
        setSessionMessage(fallback ? `已失去原空间访问权限，已切换至「${fallback.name}」` : '当前没有可访问的空间')
      }).catch((err: unknown) => {
        if (!disposed && generation === spaceGeneration.current) {
          setSessionMessage(err instanceof Error ? err.message : '无法刷新空间列表')
        }
      }).finally(() => recovering.delete(slug))
    })
    return () => { disposed = true; unsubscribe() }
  }, [clearSession, selectSpace])

  // Boot session check
  useEffect(() => {
    let cancelled = false
    setBooting(true)
    setBootError('')
    api
      .me()
      .then(async (res) => {
        if (cancelled) return
        setAllowRegistration(res.allowRegistration)
        setHasUsers(res.hasUsers)
        if (res.user) {
          setUser(res.user)
          let nextSpaces = res.spaces
          let targetSlug = initialRoute.spaceSlug

          if (initialRoute.inviteCode) {
            try {
              const joined = await api.acceptInvite(initialRoute.inviteCode)
              if (cancelled) return
              nextSpaces = joined.spaces
              targetSlug = joined.spaceSlug
              setInviteCode(undefined)
            } catch {
              // ignore invalid/expired invite
            }
          }

          if (cancelled) return
          setSpaces(nextSpaces)
          const resolved =
            nextSpaces.find((s) => s.slug === targetSlug)?.slug ?? nextSpaces[0]?.slug ?? null
          if (cancelled) return
          selectSpace(resolved)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) setBootError(err instanceof Error ? err.message : '无法加载登录状态')
      })
      .finally(() => { if (!cancelled) setBooting(false) })
    return () => { cancelled = true }
  }, [initialRoute.inviteCode, initialRoute.spaceSlug, bootAttempt, selectSpace])

  const refreshSnapshot = useCallback(async (slug: string) => {
    if (slug !== activeSpaceRef.current) return
    const generation = spaceGeneration.current
    const request = ++snapshotRequest.current
    const isCurrent = () => generation === spaceGeneration.current &&
      slug === activeSpaceRef.current && request === snapshotRequest.current
    try {
      const data = await api.getSnapshot(slug)
      if (!isCurrent()) return
      setSnapshot(data)
      setSnapshotError('')
      setSpaces((current) => current.map((space) => space.slug === slug ? data.space : space))
      setRevision((r) => r + 1)
    } catch (err) {
      if (!isCurrent()) return
      if (err instanceof ApiError && err.status === 403) setSnapshot(null)
      setSnapshotError(err instanceof Error ? err.message : '空间数据加载失败')
    }
  }, [])

  useEffect(() => {
    if (!user || !activeSlug) return
    void refreshSnapshot(activeSlug)
  }, [user, activeSlug, spaceRevision, refreshSnapshot])

  // Sync non-map routes into browser URL (Map view URL is managed by trip-map when active)
  useEffect(() => {
    if (!user || !activeSlug) return
    if (view === 'calendar' || view === 'review') {
      const nextPath = `/s/${encodeURIComponent(activeSlug)}/${view}`
      if (window.location.pathname !== nextPath) {
        window.history.replaceState(null, '', nextPath)
      }
    }
  }, [user, activeSlug, view])

  // Global keyboard shortcuts
  useEffect(() => {
    if (!user || !snapshot || snapshot.space.slug !== activeSlug) return
    const onKey = (e: KeyboardEvent) => {
      const tag = (e.target as HTMLElement | null)?.tagName
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return
      if (e.key === 'Escape') {
        if (pickingCoordinate) setPickingCoordinate(false)
        else if (lightbox) setLightbox(null)
        else if (momentEditor.open) setMomentEditor({ open: false })
        else if (tripEditor.open) setTripEditor({ open: false })
        else if (billEditor.open) setBillEditor({ open: false })
        else if (spaceSettings.open) setSpaceSettings((s) => ({ ...s, open: false }))
      } else if (
        (e.key === 'n' || e.key === 'N') &&
        !e.metaKey &&
        !e.ctrlKey &&
        !momentEditor.open &&
        !tripEditor.open
      ) {
        e.preventDefault()
        setMomentEditor({ open: true })
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [
    user,
    snapshot,
    activeSlug,
    pickingCoordinate,
    lightbox,
    momentEditor.open,
    tripEditor.open,
    billEditor.open,
    spaceSettings.open,
  ])

  const currentSpace = spaces.find((s) => s.slug === activeSlug) ?? null
  const placesById = useMemo(
    () => new Map((snapshot?.places ?? []).map((p) => [p.id, p])),
    [snapshot?.places],
  )
  const momentsById = useMemo(
    () => new Map((snapshot?.moments ?? []).map((m) => [m.id, m])),
    [snapshot?.moments],
  )
  const tripsById = useMemo(
    () => new Map((snapshot?.trips ?? []).map((t) => [t.id, t])),
    [snapshot?.trips],
  )
  const memberEmailsById = useMemo(() => {
    const map = new Map<string, string>()
    for (const m of snapshot?.members ?? []) {
      map.set(m.userId, m.email)
    }
    if (user) {
      map.set(user.id, user.email)
    }
    return map
  }, [snapshot?.members, user])

  async function handleSeedDemo() {
    if (!activeSlug) return
    const generation = spaceGeneration.current
    setSeeding(true)
    try {
      await api.seedDemo(activeSlug)
      await refreshSnapshot(activeSlug)
    } catch (err) {
      if (generation === spaceGeneration.current) setSessionMessage(err instanceof Error ? err.message : '导入示例旅程失败')
    } finally {
      if (generation === spaceGeneration.current) setSeeding(false)
    }
  }

  async function handleSyncRoutes() {
    if (!activeSlug) return
    const generation = spaceGeneration.current
    setSyncingRoutes(true)
    try {
      await api.syncRoutes(activeSlug)
      await refreshSnapshot(activeSlug)
    } catch (err) {
      if (generation === spaceGeneration.current) setSessionMessage(err instanceof Error ? err.message : '同步路线失败')
    } finally {
      if (generation === spaceGeneration.current) setSyncingRoutes(false)
    }
  }

  async function handleLogout() {
    const pendingLogout = api.logout()
    clearSession()
    const generation = spaceGeneration.current
    try {
      await pendingLogout
    } catch (err) {
      if (generation === spaceGeneration.current) {
        setSessionMessage(err instanceof Error ? `已退出本地登录，服务端退出失败：${err.message}` : '已退出本地登录，服务端退出失败')
      }
    }
  }

  if (booting) {
    return (
      <div className="auth-shell">
        <div className="boot-splash">
          <BrandIcon size={60} variant="badge" animated loop title="OurTrips" />
          <div className="boot-splash__title">OurTrips</div>
          <div className="boot-splash__caption">正在加载旅行空间…</div>
        </div>
      </div>
    )
  }

  if (!user) {
    return (
      <>
      {(bootError || sessionMessage) && <div className="app-notice" role="alert">
        {bootError || sessionMessage}
        {bootError && <button type="button" className="btn" onClick={() => setBootAttempt((attempt) => attempt + 1)}>重试连接</button>}
      </div>}
      <AuthGate
        allowRegistration={allowRegistration}
        hasUsers={hasUsers}
        inviteCode={inviteCode}
        onAuthenticated={(u, userSpaces, preferredSlug) => {
          invalidateApiSession()
          setSessionMessage('')
          setBootError('')
          setUser(u)
          setSpaces(userSpaces)
          selectSpace(preferredSlug ?? userSpaces[0]?.slug ?? null)
          setInviteCode(undefined)
        }}
      />
      </>
    )
  }

  if (!currentSpace || !snapshot || snapshot.space.slug !== activeSlug) {
    return (
      <div className="auth-shell">
        <div className="boot-splash">
          <BrandIcon size={60} variant="badge" animated loop title="OurTrips" />
          <div className="boot-splash__title">OurTrips</div>
          <div className="boot-splash__caption" role={snapshotError || !currentSpace ? 'alert' : undefined}>
            {snapshotError || (!currentSpace ? sessionMessage || '当前没有可访问的空间' : '正在同步地图与旅程数据…')}
          </div>
          {activeSlug && snapshotError && <button type="button" className="btn" onClick={() => void refreshSnapshot(activeSlug)}>重试加载</button>}
          {!currentSpace && spaces.length > 0 && <button type="button" className="btn" onClick={() => selectSpace(spaces[0]!.slug)}>进入可用空间</button>}
          {(snapshotError || !currentSpace) && <button type="button" className="btn" onClick={handleLogout}>退出登录</button>}
        </div>
      </div>
    )
  }

  const isOrganization = currentSpace.type === 'organization'
  const isAdmin = currentSpace.role === 'owner' || currentSpace.role === 'admin'
  const useTripMapEngine = Boolean(snapshot.effectiveMapboxToken.trim()) && !pickingCoordinate

  const selectedPlace = selectedPlaceId ? placesById.get(selectedPlaceId) ?? null : null
  const selectedTrip = selectedTripId ? tripsById.get(selectedTripId) ?? null : null
  const drawerOpen =
    (view === 'map' || view === 'trips') &&
    Boolean(selectedPlace || selectedTrip || view === 'trips') &&
    !playingTripId
  const renderedSpaceGeneration = spaceGeneration.current

  return (
    <>
      {(snapshotError || sessionMessage) && <div className="app-notice" role="alert">
        {snapshotError || sessionMessage}
        {snapshotError && <button type="button" className="btn" onClick={() => void refreshSnapshot(currentSpace.slug)}>重试加载</button>}
        <button type="button" className="btn" onClick={() => { setSnapshotError(''); setSessionMessage('') }}>关闭</button>
      </div>}
      <TopBar
        user={user}
        spaces={spaces}
        currentSpace={currentSpace}
        view={view}
        onChangeView={(nextView) => {
          setView(nextView)
          setPlayingTripId(null)
          if (nextView === 'map') {
            setSelectedTripId(null)
          }
        }}
        onSelectSpace={selectSpace}
        onOpenNewMoment={() => {
          setPickedCoords(null)
          setMomentEditor({
            open: true,
            defaultTripId: selectedTripId,
            defaultPlaceId: selectedPlaceId,
          })
        }}
        onOpenNewTrip={() => setTripEditor({ open: true, trip: null })}
        onOpenSpaceSettings={(tab = 'general') => setSpaceSettings({ open: true, tab })}
        onLogout={handleLogout}
      />

      {/* Map & Trips View */}
      {(view === 'map' || view === 'trips') &&
        (useTripMapEngine ? (
          <TripMapHost
            key={`${currentSpace.slug}-${view}-${selectedTripId ?? ''}-${revision}`}
            spaceSlug={currentSpace.slug}
            spaceName={currentSpace.name}
            mapboxToken={snapshot.effectiveMapboxToken}
            revision={revision}
            openTripListInitially={view === 'trips' && !selectedTripId}
            initialPickedTripId={selectedTripId}
            places={snapshot.places}
            trips={snapshot.trips}
            moments={snapshot.moments}
            onAddMomentForPlace={(pid) => setMomentEditor({ open: true, defaultPlaceId: pid })}
            onDeletePlace={async (pid) => {
              await api.deletePlace(currentSpace.slug, pid)
              await refreshSnapshot(currentSpace.slug)
            }}
            onAddMomentForTrip={(tid) => setMomentEditor({ open: true, defaultTripId: tid })}
            onAddBillForTrip={(tid) => setBillEditor({ open: true, tripId: tid })}
            onSyncRoutes={handleSyncRoutes}
            onEditTrip={(tid) => {
              const t = tripsById.get(tid)
              if (t) setTripEditor({ open: true, trip: t })
            }}
            onDeleteTrip={async (tid) => {
              await api.deleteTrip(currentSpace.slug, tid)
              setSelectedTripId(null)
              await refreshSnapshot(currentSpace.slug)
            }}
            onEditMoment={(mid) => {
              const m = momentsById.get(mid)
              if (m) setMomentEditor({ open: true, moment: m })
            }}
            onDeleteMoment={async (mid) => {
              await api.deleteMoment(currentSpace.slug, mid)
              await refreshSnapshot(currentSpace.slug)
            }}
            onDeleteBill={async (bid) => {
              await api.deleteBill(currentSpace.slug, bid)
              await refreshSnapshot(currentSpace.slug)
            }}
            onSeedDemo={handleSeedDemo}
            seeding={seeding}
          />
        ) : (
          <>
            <MapStage
              spaceName={currentSpace.name}
              mapboxToken={snapshot.effectiveMapboxToken}
              places={snapshot.places}
              trips={snapshot.trips}
              moments={snapshot.moments}
              memberEmailsById={memberEmailsById}
              selectedPlaceId={selectedPlaceId}
              selectedTripId={selectedTripId}
              hoveredTripId={hoveredTripId}
              playingTripId={playingTripId}
              playingStartIdx={playingStartIdx}
              selectedYear={selectedYear}
              drawerOpen={drawerOpen}
              pickingCoordinate={pickingCoordinate}
              onPickCoordinate={(lat, lng) => {
                setPickedCoords({ lat, lng })
                setPickingCoordinate(false)
                setMomentEditor((prev) => ({ ...prev, open: true }))
              }}
              onCancelPickCoordinate={() => {
                setPickingCoordinate(false)
                setMomentEditor((prev) => ({ ...prev, open: true }))
              }}
              onSelectPlace={(id) => {
                setSelectedPlaceId(id)
                setPlayingTripId(null)
              }}
              onSelectTrip={(id) => {
                setSelectedTripId(id)
                setSelectedPlaceId(null)
                setView('trips')
              }}
              onSelectYear={setSelectedYear}
              onStopPlayback={() => setPlayingTripId(null)}
              onOpenSettings={() => setSpaceSettings({ open: true, tab: 'general' })}
              onOpenLightbox={(urls, index) => setLightbox({ urls, index })}
              onSeedDemo={handleSeedDemo}
              seeding={seeding}
            />

            {view === 'trips' && !selectedTrip && !selectedPlace && !playingTripId && (
              <TripListDrawer
                trips={snapshot.trips}
                moments={snapshot.moments}
                selectedYear={selectedYear}
                onClose={() => setView('map')}
                onSelectTrip={(id) => setSelectedTripId(id)}
                onHoverTrip={setHoveredTripId}
                onNewTrip={() => setTripEditor({ open: true, trip: null })}
                onSeedDemo={handleSeedDemo}
                seeding={seeding}
              />
            )}

            {selectedTrip && !selectedPlace && !playingTripId && (
              <TripDetailsDrawer
                trip={selectedTrip}
                moments={snapshot.moments}
                bills={snapshot.bills}
                placesById={placesById}
                memberEmailsById={memberEmailsById}
                isOrganization={isOrganization}
                currentUserId={user.id}
                isAdmin={isAdmin}
                syncingRoutes={syncingRoutes}
                onBack={() => {
                  setSelectedTripId(null)
                  setView('trips')
                }}
                onClose={() => {
                  setSelectedTripId(null)
                  setView('map')
                }}
                onPlay={(id, idx = 0) => {
                  setPlayingTripId(id)
                  setPlayingStartIdx(idx)
                }}
                onSyncRoutes={handleSyncRoutes}
                onSelectPlace={(pid) => setSelectedPlaceId(pid)}
                onAddMoment={(tid) => setMomentEditor({ open: true, defaultTripId: tid })}
                onAddBill={(tid) => setBillEditor({ open: true, tripId: tid })}
                onEditTrip={(t) => setTripEditor({ open: true, trip: t })}
                onDeleteTrip={async (tid) => {
                  await api.deleteTrip(currentSpace.slug, tid)
                  setSelectedTripId(null)
                  await refreshSnapshot(currentSpace.slug)
                }}
                onEditMoment={(m) => setMomentEditor({ open: true, moment: m })}
                onDeleteMoment={async (mid) => {
                  await api.deleteMoment(currentSpace.slug, mid)
                  await refreshSnapshot(currentSpace.slug)
                }}
                onDeleteBill={async (bid) => {
                  await api.deleteBill(currentSpace.slug, bid)
                  await refreshSnapshot(currentSpace.slug)
                }}
                onOpenLightbox={(urls, index) => setLightbox({ urls, index })}
              />
            )}

            {selectedPlace && !playingTripId && (
              <PlaceDrawer
                place={selectedPlace}
                moments={snapshot.moments.filter((m) => m.placeId === selectedPlace.id)}
                memberEmailsById={memberEmailsById}
                isOrganization={isOrganization}
                currentUserId={user.id}
                isAdmin={isAdmin}
                onClose={() => setSelectedPlaceId(null)}
                onAddMomentHere={(pid) => setMomentEditor({ open: true, defaultPlaceId: pid })}
                onEditMoment={(m) => setMomentEditor({ open: true, moment: m })}
                onDeleteMoment={async (mid) => {
                  await api.deleteMoment(currentSpace.slug, mid)
                  await refreshSnapshot(currentSpace.slug)
                }}
                onDeletePlace={async (pid) => {
                  await api.deletePlace(currentSpace.slug, pid)
                  setSelectedPlaceId(null)
                  await refreshSnapshot(currentSpace.slug)
                }}
                onOpenLightbox={(urls, index) => setLightbox({ urls, index })}
              />
            )}
          </>
        ))}

      {/* Calendar View */}
      {view === 'calendar' && (
        <CalendarView
          moments={snapshot.moments}
          bills={snapshot.bills}
          trips={snapshot.trips}
          placesById={placesById}
          memberEmailsById={memberEmailsById}
          isOrganization={isOrganization}
          initialDateKey={calendarFocusDate}
          onAddMomentForDate={(dateKey) => setMomentEditor({ open: true, defaultDateKey: dateKey })}
          onEditMoment={(m) => setMomentEditor({ open: true, moment: m })}
          onSelectPlaceOnMap={(pid) => {
            setSelectedPlaceId(pid)
            setView('map')
          }}
          onSelectTripOnMap={(tid) => {
            setSelectedTripId(tid)
            setView('trips')
          }}
          onSelectYearReview={(yr) => {
            setReviewFocusYear(yr)
            setView('review')
          }}
          onOpenLightbox={(urls, index) => setLightbox({ urls, index })}
        />
      )}

      {/* Year / All-time Review View */}
      {view === 'review' && (
        <ReviewView
          spaceName={currentSpace.name}
          isOrganization={isOrganization}
          members={snapshot.members}
          places={snapshot.places}
          trips={snapshot.trips}
          moments={snapshot.moments}
          bills={snapshot.bills}
          initialYear={reviewFocusYear}
          onSelectTripOnMap={(tid) => {
            setSelectedTripId(tid)
            setView('trips')
          }}
          onOpenCalendarDate={(dateKey) => {
            setCalendarFocusDate(dateKey)
            setView('calendar')
          }}
          onOpenLightbox={(urls, index) => setLightbox({ urls, index })}
        />
      )}

      {/* Modals */}
      {momentEditor.open && (
        <MomentEditorModal
          key={`${currentSpace.slug}:${momentEditor.moment?.id ?? 'new'}`}
          hidden={pickingCoordinate}
          spaceSlug={currentSpace.slug}
          places={snapshot.places}
          trips={snapshot.trips}
          initialMoment={momentEditor.moment}
          defaultPlaceId={momentEditor.defaultPlaceId}
          defaultTripId={momentEditor.defaultTripId}
          defaultDateKey={momentEditor.defaultDateKey}
          pickedCoords={pickedCoords}
          onRequestPickOnMap={() => {
            setView('map')
            setPickingCoordinate(true)
          }}
          onClose={() => {
            setMomentEditor({ open: false })
            setPickedCoords(null)
          }}
          onSaved={async () => {
            if (renderedSpaceGeneration !== spaceGeneration.current) return
            setMomentEditor({ open: false })
            setPickedCoords(null)
            await refreshSnapshot(currentSpace.slug)
          }}
        />
      )}

      {tripEditor.open && (
        <TripEditorModal
          spaceSlug={currentSpace.slug}
          places={snapshot.places}
          initialTrip={tripEditor.trip}
          onClose={() => setTripEditor({ open: false })}
          onSaved={async () => {
            if (renderedSpaceGeneration !== spaceGeneration.current) return
            setTripEditor({ open: false })
            await refreshSnapshot(currentSpace.slug)
          }}
        />
      )}

      {billEditor.open && (
        <BillEditorModal
          spaceSlug={currentSpace.slug}
          trips={snapshot.trips}
          defaultTripId={billEditor.tripId}
          onClose={() => setBillEditor({ open: false })}
          onSaved={async () => {
            if (renderedSpaceGeneration !== spaceGeneration.current) return
            setBillEditor({ open: false })
            await refreshSnapshot(currentSpace.slug)
          }}
        />
      )}

      {spaceSettings.open && (
        <SpaceSettingsModal
          currentSpace={currentSpace}
          members={snapshot.members}
          initialTab={spaceSettings.tab}
          onClose={() => setSpaceSettings((s) => ({ ...s, open: false }))}
          onSpacesChanged={(nextSpaces, switchToSlug) => {
            if (renderedSpaceGeneration !== spaceGeneration.current) return
            setSpaces(nextSpaces)
            if (switchToSlug) {
              selectSpace(switchToSlug)
              setView('map')
            }
          }}
          onSnapshotChanged={() => refreshSnapshot(currentSpace.slug)}
        />
      )}

      {lightbox && (
        <Lightbox
          urls={lightbox.urls}
          index={lightbox.index}
          onClose={() => setLightbox(null)}
          onChangeIndex={(index) => setLightbox((prev) => (prev ? { ...prev, index } : null))}
        />
      )}
    </>
  )
}
