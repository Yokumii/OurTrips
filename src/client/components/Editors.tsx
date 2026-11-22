import { useEffect, useRef, useState } from 'react'
import {
  Check,
  ChevronLeft,
  ChevronRight,
  Copy,
  Crosshair,
  ImagePlus,
  Link2,
  MapPin,
  Plus,
  Sparkles,
  Trash2,
  Users,
  X,
} from 'lucide-react'
import { normalizeCurrency, YEAR_COLORS } from '../../shared/geo.ts'
import { UserAvatar } from './UserAvatar.tsx'
import {
  BILL_CATEGORIES,
  PLACE_KINDS,
  type CostInfo,
  type MediaDTO,
  type MomentDTO,
  type PlaceDTO,
  type SpaceDTO,
  type SpaceInviteDTO,
  type SpaceMemberDTO,
  type StraightLeg,
  type TripDTO,
} from '../../shared/types.ts'
import { api, ApiError } from '../lib/api.ts'
import { preparePhotoForUpload } from '../lib/media.ts'

function nowLocalInput(): string {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}

function toIsoWithOffset(localDatetime: string, offset?: string): string {
  const d = new Date(localDatetime)
  const pad = (n: number) => String(n).padStart(2, '0')
  const tzMin = -d.getTimezoneOffset()
  const sign = tzMin >= 0 ? '+' : '-'
  const abs = Math.abs(tzMin)
  const tz = `${sign}${pad(Math.floor(abs / 60))}:${pad(abs % 60)}`
  return `${localDatetime.length === 16 ? `${localDatetime}:00` : localDatetime}${offset ?? tz}`
}

// ── Moment Editor Modal (Multi-photo EXIF + Place + Cost) ───────────────────

interface MomentEditorModalProps {
  hidden?: boolean
  spaceSlug: string
  places: PlaceDTO[]
  trips: TripDTO[]
  initialMoment?: MomentDTO | null
  defaultPlaceId?: string | null
  defaultTripId?: string | null
  defaultDateKey?: string | null
  pickedCoords?: { lat: number; lng: number } | null
  onRequestPickOnMap: () => void
  onClose: () => void
  onSaved: () => void
}

export function MomentEditorModal({
  hidden = false,
  spaceSlug,
  places,
  trips,
  initialMoment,
  defaultPlaceId,
  defaultTripId,
  defaultDateKey,
  pickedCoords,
  onRequestPickOnMap,
  onClose,
  onSaved,
}: MomentEditorModalProps) {
  const [occurredAt, setOccurredAt] = useState(() => {
    if (initialMoment) return initialMoment.occurredAt.slice(0, 16)
    if (defaultDateKey) return `${defaultDateKey}T12:00`
    return nowLocalInput()
  })
  const [timeModified, setTimeModified] = useState(false)
  const [timeOffset, setTimeOffset] = useState(() => initialMoment?.occurredAt.match(/(Z|[+-]\d{2}:?\d{2})$/i)?.[1])
  const timeWasEdited = useRef(false)
  const [text, setText] = useState(initialMoment?.text ?? '')
  const [kind, setKind] = useState<'moment' | 'checkin'>(initialMoment?.kind ?? 'moment')
  const [tripId, setTripId] = useState<string>(initialMoment?.tripId ?? defaultTripId ?? '')
  const [placeId, setPlaceId] = useState<string>(initialMoment?.placeId ?? defaultPlaceId ?? '')
  const [creatingPlace, setCreatingPlace] = useState(false)
  const [newPlaceName, setNewPlaceName] = useState('')
  const [newPlaceKind, setNewPlaceKind] = useState('spot')
  const [newPlaceLat, setNewPlaceLat] = useState('')
  const [newPlaceLng, setNewPlaceLng] = useState('')
  const [newPlaceNote, setNewPlaceNote] = useState('')
  const [createdPlace, setCreatedPlace] = useState<PlaceDTO | null>(null)

  // Cost / food verdict state
  const [hasCost, setHasCost] = useState(Boolean(initialMoment?.cost))
  const [costKind, setCostKind] = useState<'food' | 'general'>(initialMoment?.cost?.kind ?? 'food')
  const [costVerdict, setCostVerdict] = useState<'good' | 'ok' | 'bad' | ''>(
    initialMoment?.cost?.verdict ?? '',
  )
  const [costItems, setCostItems] = useState(initialMoment?.cost?.items.join('、') ?? '')
  const [costAmount, setCostAmount] = useState(
    initialMoment?.cost?.amount !== undefined ? String(initialMoment.cost.amount) : '',
  )
  const [costPeople, setCostPeople] = useState(
    initialMoment?.cost?.people !== undefined ? String(initialMoment.cost.people) : '',
  )
  const [costCurrency, setCostCurrency] = useState(initialMoment?.cost?.currency ?? 'CNY')
  const [costModified, setCostModified] = useState(false)
  const [mediaModified, setMediaModified] = useState(false)

  const [uploadedMedia, setUploadedMedia] = useState<MediaDTO[]>(initialMoment?.media ?? [])
  const [uploading, setUploading] = useState(false)
  const [exifHint, setExifHint] = useState('')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const draft = useRef({ active: true, uploading: false, saving: false, committing: false, uploadedIds: new Set<string>() })

  function deleteUnboundMedia(mediaId: string) {
    void api.deleteUnboundMedia(spaceSlug, mediaId).catch((err: unknown) => {
      console.error('清理未发布图片失败:', mediaId, err)
    })
  }

  function cleanupUploads() {
    for (const id of draft.current.uploadedIds) deleteUnboundMedia(id)
    draft.current.uploadedIds.clear()
  }

  useEffect(() => {
    const session = draft.current
    session.active = true
    return () => {
      session.active = false
      // A submitted request may already have bound the media. Resolve it before cleanup.
      if (!session.committing) cleanupUploads()
    }
  }, [])

  useEffect(() => {
    if (pickedCoords) {
      setCreatingPlace(true)
      setNewPlaceLat(String(pickedCoords.lat))
      setNewPlaceLng(String(pickedCoords.lng))
    }
  }, [pickedCoords])

  async function handleFiles(fileList: FileList | null) {
    if (!fileList || fileList.length === 0 || draft.current.uploading || draft.current.saving) return
    draft.current.uploading = true
    setUploading(true)
    setError('')
    try {
      let detectedExif = ''
      let detectedTime = false
      for (const file of Array.from(fileList)) {
        if (!draft.current.active) break
        const prepared = await preparePhotoForUpload(file)
        if (!draft.current.active) break
        if (prepared.takenAt && !initialMoment && !timeWasEdited.current && !detectedTime) {
          setOccurredAt(prepared.takenAt.slice(0, 16))
          setTimeOffset(prepared.takenAt.match(/(Z|[+-]\d{2}:?\d{2})$/i)?.[1])
          detectedTime = true
          detectedExif = '已从照片 EXIF 自动读取拍摄时间'
        }
        if (
          prepared.latitude !== undefined &&
          prepared.longitude !== undefined &&
          !placeId &&
          !newPlaceLat
        ) {
          setCreatingPlace(true)
          setNewPlaceLat(String(prepared.latitude))
          setNewPlaceLng(String(prepared.longitude))
          detectedExif = detectedExif
            ? `${detectedExif}与 GPS 坐标（上传原图已自动剥离隐私位置信息）`
            : '已从照片 EXIF 自动读取 GPS 坐标（上传原图已自动剥离隐私位置信息）'
        }

        const form = new FormData()
        form.append('file', prepared.cleanFile)
        if (prepared.thumbFile) form.append('thumb', prepared.thumbFile)
        form.append('width', String(prepared.width))
        form.append('height', String(prepared.height))

        const res = await api.uploadMedia(spaceSlug, form)
        if (!draft.current.active) {
          deleteUnboundMedia(res.media.id)
          break
        }
        draft.current.uploadedIds.add(res.media.id)
        setMediaModified(true)
        setUploadedMedia((prev) => [...prev, res.media])
      }
      if (detectedExif) setExifHint(detectedExif)
    } catch (err) {
      setError(err instanceof Error ? err.message : '图片上传失败')
    } finally {
      draft.current.uploading = false
      setUploading(false)
    }
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (draft.current.saving || draft.current.uploading) return
    draft.current.saving = true
    setError('')
    setSaving(true)
    try {
      let finalPlaceId: string | null = placeId || null
      if (creatingPlace) {
        const lat = Number(newPlaceLat)
        const lng = Number(newPlaceLng)
        if (!newPlaceName.trim() || !newPlaceLat.trim() || !newPlaceLng.trim() ||
          !Number.isFinite(lat) || !Number.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
          throw new Error('新建地点请填写名称以及有效的纬度、经度（或点击地图选点）')
        }
        const created = await api.createPlace(spaceSlug, {
          name: newPlaceName.trim(),
          latitude: lat,
          longitude: lng,
          kind: newPlaceKind,
          note: newPlaceNote.trim(),
        })
        if (!draft.current.active) return
        finalPlaceId = created.place.id
        // A failed record submission can retry without creating the same place again.
        setPlaceId(finalPlaceId)
        setCreatedPlace(created.place)
        setCreatingPlace(false)
      }

      let cost: CostInfo | null = null
      if (hasCost) {
        const items = costItems
          .split(/[、,，\n]/)
          .map((s) => s.trim())
          .filter(Boolean)
        const parsedAmt = costAmount.trim() ? Number(costAmount) : undefined
        const parsedPpl = costPeople.trim() ? Number(costPeople) : undefined
        cost = {
          kind: costKind,
          items,
          verdict: costVerdict || undefined,
          amount: parsedAmt !== undefined && Number.isFinite(parsedAmt) ? parsedAmt : undefined,
          currency: normalizeCurrency(costCurrency),
          people: parsedPpl !== undefined && parsedPpl > 0 ? parsedPpl : undefined,
        }
      }

      const payload = {
        tripId: tripId || null,
        placeId: finalPlaceId,
        kind,
        occurredAt: toIsoWithOffset(occurredAt, timeOffset),
        text,
        cost,
        mediaIds: uploadedMedia.map((m) => m.id),
      }

      draft.current.committing = true
      if (initialMoment) {
        await api.updateMoment(spaceSlug, initialMoment.id, {
          ...(payload.tripId !== initialMoment.tripId && { tripId: payload.tripId }),
          ...(payload.placeId !== initialMoment.placeId && { placeId: payload.placeId }),
          ...(kind !== initialMoment.kind && { kind }),
          ...(timeModified && { occurredAt: payload.occurredAt }),
          ...(text !== initialMoment.text && { text }),
          ...(costModified && { cost }),
          ...(mediaModified && { mediaIds: payload.mediaIds }),
        })
      } else {
        await api.createMoment(spaceSlug, payload)
      }
      draft.current.uploadedIds.clear()
      if (draft.current.active) onSaved()
    } catch (err) {
      setError(err instanceof Error ? err.message : '保存失败')
    } finally {
      draft.current.committing = false
      draft.current.saving = false
      if (!draft.current.active) cleanupUploads()
      setSaving(false)
    }
  }

  return (
    <div className="modal-backdrop" style={{ display: hidden ? 'none' : undefined }}
      onClick={() => { if (!saving) onClose() }}
      onKeyDown={(event) => { if (saving && event.key === 'Escape') event.stopPropagation() }}>
      <div className="modal-dialog" onClick={(e) => e.stopPropagation()}>
        <div className="modal-dialog__header">
          <h3>{initialMoment ? '编辑旅行记录' : '记一笔旅行记录'}</h3>
          <button type="button" className="icon-btn" onClick={onClose} disabled={saving}>
            <X size={15} />
          </button>
        </div>

        <form onSubmit={handleSubmit} style={{ display: 'contents' }}>
          <div className="modal-dialog__body">
            {error && <div className="form-error">{error}</div>}
            {exifHint && (
              <div className="invite-banner" style={{ marginBottom: '0.85rem' }}>
                {exifHint}
              </div>
            )}

            {/* Photo upload dropzone */}
            <div className="field">
              <label>照片（支持多图上传，自动提取 EXIF 时间与定位并压缩）</label>
              <label className="upload-dropzone">
                <input
                  type="file"
                  accept="image/*"
                  multiple
                  disabled={uploading || saving}
                  hidden
                  onChange={(e) => handleFiles(e.target.files)}
                />
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4 }}>
                  <ImagePlus size={20} style={{ color: 'var(--color-tx-2)' }} />
                  <span style={{ fontSize: '0.83rem', color: 'var(--color-tx-2)' }}>
                    {uploading ? '正在处理并上传图片…' : '点击选择照片或拖拽到此处'}
                  </span>
                </div>
              </label>

              {uploadedMedia.length > 0 && (
                <div className="upload-previews">
                  {uploadedMedia.map((m) => (
                    <div key={m.id} className="upload-thumb">
                      <img src={m.thumbUrl} alt="" />
                      <button
                        type="button"
                        className="upload-thumb__remove"
                        disabled={saving}
                        onClick={() => {
                          setUploadedMedia((prev) => prev.filter((x) => x.id !== m.id))
                          setMediaModified(true)
                          if (draft.current.uploadedIds.delete(m.id)) deleteUnboundMedia(m.id)
                        }}
                        aria-label="移除图片"
                      >
                        ×
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div className="field">
              <label htmlFor="mom-text">文字记录</label>
              <textarea
                id="mom-text"
                className="textarea"
                placeholder="写下这一刻的风景、感受或小插曲…"
                value={text}
                onChange={(e) => setText(e.target.value)}
              />
            </div>

            <div className="form-row">
              <div className="field">
                <label htmlFor="mom-time">时间</label>
                <input
                  id="mom-time"
                  className="input mono"
                  type="datetime-local"
                  value={occurredAt}
                  onChange={(e) => {
                    setOccurredAt(e.target.value)
                    setTimeModified(true)
                    timeWasEdited.current = true
                  }}
                  required
                />
                {timeOffset && <small>保留记录时区 {timeOffset === 'Z' ? 'UTC' : `UTC${timeOffset}`}</small>}
              </div>
              <div className="field">
                <label htmlFor="mom-trip">归属旅程</label>
                <select
                  id="mom-trip"
                  className="select"
                  value={tripId}
                  onChange={(e) => setTripId(e.target.value)}
                >
                  <option value="">按日期自动匹配旅程</option>
                  {trips.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.title} ({t.startDate})
                    </option>
                  ))}
                </select>
              </div>
            </div>

            {/* Place selection or creation */}
            <div className="field">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <label>地点</label>
                <button
                  type="button"
                  style={{
                    border: 0,
                    background: 'none',
                    fontSize: '0.78rem',
                    color: 'var(--color-tx)',
                    textDecoration: 'underline',
                  }}
                  onClick={() => setCreatingPlace((v) => !v)}
                >
                  {creatingPlace ? '改选已有地点' : '+ 新建地点'}
                </button>
              </div>

              {!creatingPlace ? (
                <select
                  className="select"
                  value={placeId}
                  onChange={(e) => setPlaceId(e.target.value)}
                >
                  <option value="">暂不关联地点</option>
                  {createdPlace && !places.some((place) => place.id === createdPlace.id) && (
                    <option value={createdPlace.id}>{createdPlace.name}</option>
                  )}
                  {places.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name} {p.city ? `(${p.city})` : ''}
                    </option>
                  ))}
                </select>
              ) : (
                <div
                  style={{
                    padding: '0.75rem',
                    borderRadius: '0.75rem',
                    border: '1px solid var(--color-border)',
                    background: 'var(--color-inline)',
                  }}
                >
                  <div className="form-row">
                    <div className="field" style={{ marginBottom: '0.6rem' }}>
                      <label>地点名称</label>
                      <input
                        className="input"
                        placeholder="如：大理洱海龙龛码头"
                        value={newPlaceName}
                        onChange={(e) => setNewPlaceName(e.target.value)}
                      />
                    </div>
                    <div className="field" style={{ marginBottom: '0.6rem' }}>
                      <label>类型</label>
                      <select
                        className="select"
                        value={newPlaceKind}
                        onChange={(e) => setNewPlaceKind(e.target.value)}
                      >
                        {PLACE_KINDS.map((k) => (
                          <option key={k.id} value={k.id}>
                            {k.label}
                          </option>
                        ))}
                      </select>
                    </div>
                  </div>
                  <div className="form-row">
                    <div className="field" style={{ marginBottom: '0.6rem' }}>
                      <label>纬度 (Lat)</label>
                      <input
                        className="input mono"
                        placeholder="例如 32.0603"
                        value={newPlaceLat}
                        onChange={(e) => setNewPlaceLat(e.target.value)}
                      />
                    </div>
                    <div className="field" style={{ marginBottom: '0.6rem' }}>
                      <label>经度 (Lng)</label>
                      <input
                        className="input mono"
                        placeholder="例如 118.7969"
                        value={newPlaceLng}
                        onChange={(e) => setNewPlaceLng(e.target.value)}
                      />
                    </div>
                  </div>
                  <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                    <button
                      type="button"
                      className="btn btn-sm"
                      disabled={uploading || saving}
                      onClick={onRequestPickOnMap}
                    >
                      <Crosshair size={13} />
                      在地图上点击选点
                    </button>
                    <input
                      className="input"
                      style={{ flex: 1, padding: '0.35rem 0.6rem', fontSize: '0.8rem' }}
                      placeholder="地点备注（可选）"
                      value={newPlaceNote}
                      onChange={(e) => setNewPlaceNote(e.target.value)}
                    />
                  </div>
                </div>
              )}
            </div>

            {/* Food / Cost evaluation toggle */}
            <div
              onChange={() => setCostModified(true)}
              style={{
                padding: '0.75rem',
                borderRadius: '0.75rem',
                border: '1px solid var(--color-border)',
                background: 'var(--color-inline)',
              }}
            >
              <label
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  fontSize: '0.84rem',
                  fontWeight: 500,
                  cursor: 'pointer',
                }}
              >
                <span>记录美食评价 / 消费花销</span>
                <input
                  type="checkbox"
                  checked={hasCost}
                  onChange={(e) => setHasCost(e.target.checked)}
                />
              </label>

              {hasCost && (
                <div style={{ marginTop: '0.75rem' }}>
                  <div className="form-row">
                    <div className="field" style={{ marginBottom: '0.6rem' }}>
                      <label>类型</label>
                      <select
                        className="select"
                        value={costKind}
                        onChange={(e) => setCostKind(e.target.value as 'food' | 'general')}
                      >
                        <option value="food">美食餐饮</option>
                        <option value="general">门票 / 体验 / 购物</option>
                      </select>
                    </div>
                    <div className="field" style={{ marginBottom: '0.6rem' }}>
                      <label>评价</label>
                      <select
                        className="select"
                        value={costVerdict}
                        onChange={(e) =>
                          setCostVerdict(e.target.value as 'good' | 'ok' | 'bad' | '')
                        }
                      >
                        <option value="">未评价</option>
                        <option value="good">{costKind === 'food' ? '好吃' : '值'}</option>
                        <option value="ok">还行</option>
                        <option value="bad">{costKind === 'food' ? '踩雷' : '不值'}</option>
                      </select>
                    </div>
                  </div>
                  <div className="field" style={{ marginBottom: '0.6rem' }}>
                    <label>{costKind === 'food' ? '菜品/饮品（顿号或逗号分隔）' : '消费项目'}</label>
                    <input
                      className="input"
                      placeholder={costKind === 'food' ? '如：小锅米线、烤饵块、冰美式' : '如：门票、单车租借'}
                      value={costItems}
                      onChange={(e) => setCostItems(e.target.value)}
                    />
                  </div>
                  <div className="form-row">
                    <div className="field" style={{ marginBottom: 0 }}>
                      <label>总金额 ({costCurrency})</label>
                      <input
                        className="input mono"
                        type="number"
                        step="0.01"
                        min="0"
                        placeholder="0"
                        value={costAmount}
                        onChange={(e) => setCostAmount(e.target.value)}
                      />
                    </div>
                    <div className="field" style={{ marginBottom: 0 }}>
                      <label>人数（用于算人均）</label>
                      <input
                        className="input mono"
                        type="number"
                        min="1"
                        value={costPeople}
                        onChange={(e) => setCostPeople(e.target.value)}
                      />
                    </div>
                  </div>
                  <div className="field" style={{ marginTop: '0.6rem', marginBottom: 0 }}>
                    <label>币种</label>
                    <select className="select mono" value={costCurrency} onChange={(e) => setCostCurrency(e.target.value)}>
                      {[...new Set([costCurrency, 'CNY', 'USD', 'EUR', 'JPY', 'HKD', 'GBP', 'KRW'])].map((currency) => (
                        <option key={currency} value={currency}>{currency}</option>
                      ))}
                    </select>
                  </div>
                </div>
              )}
            </div>

            <div style={{ marginTop: '0.75rem', display: 'flex', gap: 12, fontSize: '0.82rem' }}>
              <label style={{ display: 'inline-flex', alignItems: 'center', gap: 5, cursor: 'pointer' }}>
                <input
                  type="radio"
                  checked={kind === 'moment'}
                  onChange={() => setKind('moment')}
                />
                图文记录
              </label>
              <label style={{ display: 'inline-flex', alignItems: 'center', gap: 5, cursor: 'pointer' }}>
                <input
                  type="radio"
                  checked={kind === 'checkin'}
                  onChange={() => setKind('checkin')}
                />
                快速签到
              </label>
            </div>
          </div>

          <div className="modal-dialog__footer">
            <button type="button" className="btn" onClick={onClose} disabled={saving}>
              取消
            </button>
            <button type="submit" className="btn btn-primary" disabled={saving || uploading}>
              {saving ? '保存中…' : '保存记录'}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}

// ── Trip Editor Modal ───────────────────────────────────────────────────────

interface TripEditorModalProps {
  spaceSlug: string
  places: PlaceDTO[]
  initialTrip?: TripDTO | null
  onClose: () => void
  onSaved: () => void
}

export function TripEditorModal({
  spaceSlug,
  places,
  initialTrip,
  onClose,
  onSaved,
}: TripEditorModalProps) {
  const today = new Date().toISOString().slice(0, 10)
  const [title, setTitle] = useState(initialTrip?.title ?? '')
  const [startDate, setStartDate] = useState(initialTrip?.startDate ?? today)
  const [endDate, setEndDate] = useState(initialTrip?.endDate ?? today)
  const [description, setDescription] = useState(initialTrip?.description ?? '')
  const [color, setColor] = useState(initialTrip?.color ?? YEAR_COLORS[0])
  const [straightLegs, setStraightLegs] = useState<StraightLeg[]>(initialTrip?.straightLegs ?? [])
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError('')
    setSaving(true)
    try {
      const payload = { title, startDate, endDate, description, color, straightLegs }
      if (initialTrip) {
        await api.updateTrip(spaceSlug, initialTrip.id, payload)
      } else {
        await api.createTrip(spaceSlug, payload)
      }
      onSaved()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : '保存失败')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-dialog" onClick={(e) => e.stopPropagation()}>
        <div className="modal-dialog__header">
          <h3>{initialTrip ? '编辑旅程' : '创建新旅程'}</h3>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={15} />
          </button>
        </div>

        <form onSubmit={handleSubmit} style={{ display: 'contents' }}>
          <div className="modal-dialog__body">
            {error && <div className="form-error">{error}</div>}

            <div className="field">
              <label>旅程名称</label>
              <input
                className="input"
                placeholder="例如：国庆东北自驾、京都赏枫五日"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                required
              />
            </div>

            <div className="form-row">
              <div className="field">
                <label>开始日期</label>
                <input
                  className="input mono"
                  type="date"
                  value={startDate}
                  onChange={(e) => setStartDate(e.target.value)}
                  required
                />
              </div>
              <div className="field">
                <label>结束日期</label>
                <input
                  className="input mono"
                  type="date"
                  value={endDate}
                  onChange={(e) => setEndDate(e.target.value)}
                  required
                />
              </div>
            </div>

            <div className="field">
              <label>简介（可选）</label>
              <textarea
                className="textarea"
                style={{ minHeight: '4rem' }}
                placeholder="记录一下这趟旅程的主题或同行人…"
                value={description}
                onChange={(e) => setDescription(e.target.value)}
              />
            </div>

            <div className="field">
              <label>路线颜色</label>
              <div style={{ display: 'flex', gap: 8 }}>
                {YEAR_COLORS.map((c) => (
                  <button
                    key={c}
                    type="button"
                    onClick={() => setColor(c)}
                    style={{
                      width: 26,
                      height: 26,
                      borderRadius: 999,
                      border: color === c ? '2.5px solid var(--color-tx)' : '2px solid transparent',
                      background: c,
                    }}
                    aria-label={c}
                  />
                ))}
              </div>
            </div>

            {places.length >= 2 && (
              <div className="field">
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <label>特殊交通段（飞机/轮渡虚线、火车铁路）</label>
                  <button
                    type="button"
                    className="btn btn-sm"
                    onClick={() =>
                      setStraightLegs((prev) => [
                        ...prev,
                        { from: places[0]!.id, to: places[1]!.id, mode: 'plane' },
                      ])
                    }
                  >
                    <Plus size={12} />
                    添加路段
                  </button>
                </div>
                {straightLegs.map((leg, idx) => (
                  <div
                    key={idx}
                    style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 5.5rem auto', gap: 6, marginTop: 6 }}
                  >
                    <select
                      className="select"
                      value={leg.from}
                      onChange={(e) =>
                        setStraightLegs((prev) =>
                          prev.map((x, i) => (i === idx ? { ...x, from: e.target.value } : x)),
                        )
                      }
                    >
                      {places.map((p) => (
                        <option key={p.id} value={p.id}>
                          {p.name}
                        </option>
                      ))}
                    </select>
                    <select
                      className="select"
                      value={leg.to}
                      onChange={(e) =>
                        setStraightLegs((prev) =>
                          prev.map((x, i) => (i === idx ? { ...x, to: e.target.value } : x)),
                        )
                      }
                    >
                      {places.map((p) => (
                        <option key={p.id} value={p.id}>
                          {p.name}
                        </option>
                      ))}
                    </select>
                    <select
                      className="select"
                      value={leg.mode}
                      onChange={(e) =>
                        setStraightLegs((prev) =>
                          prev.map((x, i) =>
                            i === idx ? { ...x, mode: e.target.value as StraightLeg['mode'] } : x,
                          ),
                        )
                      }
                    >
                      <option value="plane">飞机</option>
                      <option value="train">铁路</option>
                      <option value="ferry">轮渡</option>
                    </select>
                    <button
                      type="button"
                      className="icon-btn"
                      onClick={() => setStraightLegs((prev) => prev.filter((_, i) => i !== idx))}
                    >
                      <X size={13} />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="modal-dialog__footer">
            <button type="button" className="btn" onClick={onClose}>
              取消
            </button>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? '保存中…' : '保存旅程'}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}

// ── Bill Editor Modal ───────────────────────────────────────────────────────

interface BillEditorModalProps {
  spaceSlug: string
  trips: TripDTO[]
  defaultTripId?: string | null
  onClose: () => void
  onSaved: () => void
}

export function BillEditorModal({
  spaceSlug,
  trips,
  defaultTripId,
  onClose,
  onSaved,
}: BillEditorModalProps) {
  const [tripId, setTripId] = useState(defaultTripId ?? '')
  const [kind, setKind] = useState<'expense' | 'refund'>('expense')
  const [amount, setAmount] = useState('')
  const [currency, setCurrency] = useState('CNY')
  const [category, setCategory] = useState<string>(BILL_CATEGORIES[0])
  const [occurredAt, setOccurredAt] = useState(nowLocalInput())
  const [note, setNote] = useState('')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError('')
    const num = Number(amount)
    if (!Number.isFinite(num) || num <= 0) {
      setError('请输入大于 0 的金额')
      return
    }
    setSaving(true)
    try {
      await api.createBill(spaceSlug, {
        tripId: tripId || null,
        kind,
        amount: num,
        currency,
        category,
        occurredAt: toIsoWithOffset(occurredAt),
        note,
      })
      onSaved()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : '保存失败')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-dialog" style={{ maxWidth: '28rem' }} onClick={(e) => e.stopPropagation()}>
        <div className="modal-dialog__header">
          <h3>记一笔旅行花销</h3>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={15} />
          </button>
        </div>

        <form onSubmit={handleSubmit} style={{ display: 'contents' }}>
          <div className="modal-dialog__body">
            {error && <div className="form-error">{error}</div>}
            <div className="form-row">
              <div className="field">
                <label>收支类型</label>
                <select
                  className="select"
                  value={kind}
                  onChange={(e) => setKind(e.target.value as 'expense' | 'refund')}
                >
                  <option value="expense">支出</option>
                  <option value="refund">退款/AA返还</option>
                </select>
              </div>
              <div className="field">
                <label>分类</label>
                <select className="select" value={category} onChange={(e) => setCategory(e.target.value)}>
                  {BILL_CATEGORIES.map((c) => (
                    <option key={c} value={c}>
                      {c}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div className="form-row">
              <div className="field">
                <label>金额</label>
                <input
                  className="input mono"
                  type="number"
                  step="0.01"
                  min="0.01"
                  placeholder="0.00"
                  value={amount}
                  onChange={(e) => setAmount(e.target.value)}
                  required
                />
              </div>
              <div className="field">
                <label>币种</label>
                <select className="select mono" value={currency} onChange={(e) => setCurrency(e.target.value)}>
                  <option value="CNY">CNY ¥</option>
                  <option value="USD">USD $</option>
                  <option value="JPY">JPY ¥</option>
                  <option value="EUR">EUR €</option>
                  <option value="HKD">HKD HK$</option>
                </select>
              </div>
            </div>

            <div className="form-row">
              <div className="field">
                <label>时间</label>
                <input
                  className="input mono"
                  type="datetime-local"
                  value={occurredAt}
                  onChange={(e) => setOccurredAt(e.target.value)}
                  required
                />
              </div>
              <div className="field">
                <label>关联旅程</label>
                <select className="select" value={tripId} onChange={(e) => setTripId(e.target.value)}>
                  <option value="">按日期自动匹配</option>
                  {trips.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.title}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div className="field" style={{ marginBottom: 0 }}>
              <label>备注</label>
              <input
                className="input"
                placeholder="例如：高铁二等座、西湖民宿两晚"
                value={note}
                onChange={(e) => setNote(e.target.value)}
              />
            </div>
          </div>

          <div className="modal-dialog__footer">
            <button type="button" className="btn" onClick={onClose}>
              取消
            </button>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? '保存中…' : '保存账单'}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}

// ── Space Settings, Organization Creation & Invites Modal ───────────────────

interface SpaceSettingsModalProps {
  currentSpace: SpaceDTO
  members: SpaceMemberDTO[]
  initialTab?: 'general' | 'members' | 'create'
  onClose: () => void
  onSpacesChanged: (spaces: SpaceDTO[], switchToSlug?: string) => void
  onSnapshotChanged: () => void
}

export function SpaceSettingsModal({
  currentSpace,
  members,
  initialTab = 'general',
  onClose,
  onSpacesChanged,
  onSnapshotChanged,
}: SpaceSettingsModalProps) {
  const isAdmin = currentSpace.role === 'owner' || currentSpace.role === 'admin'
  const [tab, setTab] = useState<'general' | 'members' | 'create'>(initialTab)

  // General settings
  const [name, setName] = useState(currentSpace.name)
  const [description, setDescription] = useState(currentSpace.description)
  const [mapboxToken, setMapboxToken] = useState(currentSpace.mapboxToken ?? '')

  // Create org
  const [orgName, setOrgName] = useState('')
  const [orgDesc, setOrgDesc] = useState('')

  // Invites
  const [invites, setInvites] = useState<SpaceInviteDTO[]>([])
  const [copiedId, setCopiedId] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  useEffect(() => {
    if (tab === 'members' && isAdmin && currentSpace.type === 'organization') {
      api
        .listInvites(currentSpace.slug)
        .then((res) => setInvites(res.invites))
        .catch(() => {})
    }
  }, [tab, isAdmin, currentSpace.slug, currentSpace.type])

  async function handleSaveGeneral(e: React.FormEvent) {
    e.preventDefault()
    setError('')
    setNotice('')
    setBusy(true)
    try {
      const res = await api.updateSpace(currentSpace.slug, {
        name,
        description,
        mapboxToken: mapboxToken.trim() || null,
      })
      onSpacesChanged(res.spaces)
      onSnapshotChanged()
      setNotice('空间设置已保存')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : '保存失败')
    } finally {
      setBusy(false)
    }
  }

  async function handleCreateOrg(e: React.FormEvent) {
    e.preventDefault()
    setError('')
    setBusy(true)
    try {
      const res = await api.createSpace({ name: orgName, description: orgDesc })
      onSpacesChanged(res.spaces, res.space.slug)
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : '创建失败')
    } finally {
      setBusy(false)
    }
  }

  async function handleCreateInvite() {
    setError('')
    setBusy(true)
    try {
      const res = await api.createInvite(currentSpace.slug, { role: 'member', expiresInDays: 30 })
      setInvites((prev) => [res.invite, ...prev])
    } catch (err) {
      setError(err instanceof ApiError ? err.message : '生成邀请链接失败')
    } finally {
      setBusy(false)
    }
  }

  async function handleSeedDemo() {
    setBusy(true)
    setError('')
    try {
      await api.seedDemo(currentSpace.slug)
      onSnapshotChanged()
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : '导入失败')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-dialog" onClick={(e) => e.stopPropagation()}>
        <div className="modal-dialog__header">
          <div style={{ display: 'flex', gap: '0.35rem' }}>
            <button
              type="button"
              className={`btn btn-sm ${tab === 'general' ? 'btn-primary' : ''}`}
              onClick={() => setTab('general')}
            >
              空间设置
            </button>
            <button
              type="button"
              className={`btn btn-sm ${tab === 'members' ? 'btn-primary' : ''}`}
              onClick={() => setTab('members')}
            >
              <Users size={13} />
              成员与邀请
            </button>
            <button
              type="button"
              className={`btn btn-sm ${tab === 'create' ? 'btn-primary' : ''}`}
              onClick={() => setTab('create')}
            >
              <Plus size={13} />
              新建组织
            </button>
          </div>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={15} />
          </button>
        </div>

        <div className="modal-dialog__body">
          {error && <div className="form-error">{error}</div>}
          {notice && <div className="invite-banner">{notice}</div>}

          {tab === 'general' && (
            <form onSubmit={handleSaveGeneral}>
              <div className="field">
                <label>空间名称</label>
                <input
                  className="input"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  disabled={!isAdmin}
                  required
                />
              </div>
              <div className="field">
                <label>空间简介</label>
                <textarea
                  className="textarea"
                  style={{ minHeight: '4rem' }}
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  disabled={!isAdmin}
                />
              </div>
              <div className="field">
                <label>Mapbox Access Token（配置后解锁 3D 地形、地球仪与昼夜光影）</label>
                <input
                  className="input mono"
                  placeholder="pk.eyJ1..."
                  value={mapboxToken}
                  onChange={(e) => setMapboxToken(e.target.value)}
                  disabled={!isAdmin}
                />
                <span style={{ fontSize: '0.75rem', color: 'var(--color-tx-3)' }}>
                  可在 mapbox.com 免费申请 Public Token（每月 5 万次免费地图加载），留空则使用全局环境变量或内置矢量足迹模式。
                </span>
              </div>

              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: '1rem' }}>
                <button type="button" className="btn btn-sm" onClick={handleSeedDemo} disabled={busy}>
                  <Sparkles size={13} />
                  导入演示旅程数据
                </button>
                {isAdmin && (
                  <button type="submit" className="btn btn-primary btn-sm" disabled={busy}>
                    保存设置
                  </button>
                )}
              </div>
            </form>
          )}

          {tab === 'members' && (
            <div>
              <div style={{ marginBottom: '1rem' }}>
                <div style={{ fontSize: '0.82rem', fontWeight: 600, marginBottom: '0.5rem' }}>
                  空间成员（{members.length} 人）
                </div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: '0.45rem' }}>
                  {members.map((m) => (
                    <div
                      key={m.userId}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        padding: '0.55rem 0.75rem',
                        borderRadius: '0.75rem',
                        background: 'var(--color-inline)',
                        border: '1px solid var(--color-border)',
                      }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem' }}>
                        <UserAvatar
                          name={m.name}
                          color={m.avatarColor}
                          email={m.email}
                          style={{ width: '1.7rem', height: '1.7rem' }}
                        />
                        <div>
                          <div style={{ fontSize: '0.86rem', fontWeight: 500 }}>{m.name}</div>
                          <div style={{ fontSize: '0.74rem', color: 'var(--color-tx-3)' }}>{m.email}</div>
                        </div>
                      </div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                        <span className="cost-chip">
                          {m.role === 'owner' ? '创建者' : m.role === 'admin' ? '管理员' : '成员'}
                        </span>
                        {isAdmin && m.role !== 'owner' && (
                          <button
                            type="button"
                            className="icon-btn"
                            style={{ width: '1.7rem', height: '1.7rem', color: 'var(--color-danger)' }}
                            onClick={async () => {
                              if (!confirm(`确定移除成员 ${m.name} 吗？`)) return
                              await api.removeMember(currentSpace.slug, m.userId)
                              onSnapshotChanged()
                            }}
                            title="移除成员"
                          >
                            <Trash2 size={12} />
                          </button>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              {currentSpace.type === 'personal' ? (
                <div className="invite-banner">
                  当前是<strong>个人私有空间</strong>，仅自己可见。如需多人共同上传与编辑旅行记录，请点击上方「新建组织」并生成邀请链接。
                </div>
              ) : isAdmin ? (
                <div>
                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      marginBottom: '0.55rem',
                    }}
                  >
                    <span style={{ fontSize: '0.82rem', fontWeight: 600 }}>组织邀请链接</span>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      onClick={handleCreateInvite}
                      disabled={busy}
                    >
                      <Link2 size={13} />
                      生成邀请链接
                    </button>
                  </div>

                  {invites.length === 0 ? (
                    <div style={{ fontSize: '0.8rem', color: 'var(--color-tx-3)' }}>
                      暂无有效邀请链接，点击右上角生成后发给好友即可一键加入本组织。
                    </div>
                  ) : (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '0.45rem' }}>
                      {invites.map((inv) => {
                        const inviteUrl = `${window.location.origin}/invite/${inv.code}`
                        return (
                          <div
                            key={inv.id}
                            style={{
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'space-between',
                              gap: 8,
                              padding: '0.55rem 0.75rem',
                              borderRadius: '0.75rem',
                              border: '1px solid var(--color-border)',
                              background: 'var(--color-inline)',
                            }}
                          >
                            <div style={{ minWidth: 0 }}>
                              <div className="mono" style={{ fontSize: '0.84rem', fontWeight: 600 }}>
                                {inv.code}
                              </div>
                              <div style={{ fontSize: '0.72rem', color: 'var(--color-tx-3)' }}>
                                已使用 {inv.usedCount} 次
                                {inv.expiresAt ? ` · 有效期至 ${inv.expiresAt.slice(0, 10)}` : ''}
                              </div>
                            </div>
                            <div style={{ display: 'flex', gap: 4 }}>
                              <button
                                type="button"
                                className="btn btn-sm"
                                onClick={() => {
                                  navigator.clipboard.writeText(inviteUrl)
                                  setCopiedId(inv.id)
                                  setTimeout(() => setCopiedId(null), 1800)
                                }}
                              >
                                {copiedId === inv.id ? <Check size={13} /> : <Copy size={13} />}
                                {copiedId === inv.id ? '已复制' : '复制链接'}
                              </button>
                              <button
                                type="button"
                                className="icon-btn"
                                style={{ width: '1.85rem', height: '1.85rem', color: 'var(--color-danger)' }}
                                onClick={async () => {
                                  await api.deleteInvite(currentSpace.slug, inv.id)
                                  setInvites((prev) => prev.filter((x) => x.id !== inv.id))
                                }}
                                title="吊销邀请"
                              >
                                <Trash2 size={13} />
                              </button>
                            </div>
                          </div>
                        )
                      })}
                    </div>
                  )}
                </div>
              ) : null}
            </div>
          )}

          {tab === 'create' && (
            <form onSubmit={handleCreateOrg}>
              <div className="invite-banner">
                创建一个私密组织空间（例如情侣二人世界、家庭相册、死党自驾团），成员加入后可共同上传照片、编辑同一段旅程与查看合并后的地图足迹。
              </div>
              <div className="field">
                <label>组织名称</label>
                <input
                  className="input"
                  placeholder="例如：我们一家、周末自驾小分队"
                  value={orgName}
                  onChange={(e) => setOrgName(e.target.value)}
                  required
                />
              </div>
              <div className="field">
                <label>组织简介（可选）</label>
                <textarea
                  className="textarea"
                  style={{ minHeight: '4rem' }}
                  placeholder="写一句关于这个小圈子的介绍…"
                  value={orgDesc}
                  onChange={(e) => setOrgDesc(e.target.value)}
                />
              </div>
              <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
                <button type="submit" className="btn btn-primary" disabled={busy}>
                  <MapPin size={14} />
                  {busy ? '创建中…' : '创建组织空间'}
                </button>
              </div>
            </form>
          )}
        </div>
      </div>
    </div>
  )
}

// ── Fullscreen Photo Lightbox ───────────────────────────────────────────────

export function Lightbox({
  urls,
  index,
  onClose,
  onChangeIndex,
}: {
  urls: string[]
  index: number
  onClose: () => void
  onChangeIndex: (idx: number) => void
}) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
      if (e.key === 'ArrowLeft' && index > 0) onChangeIndex(index - 1)
      if (e.key === 'ArrowRight' && index < urls.length - 1) onChangeIndex(index + 1)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [index, urls.length, onClose, onChangeIndex])

  return (
    <div className="lightbox" onClick={onClose}>
      <button
        type="button"
        className="icon-btn"
        style={{ position: 'fixed', top: 20, right: 20, background: 'rgba(0,0,0,0.6)', color: '#fff', borderColor: 'rgba(255,255,255,0.2)' }}
        onClick={onClose}
        aria-label="关闭大图"
      >
        <X size={18} />
      </button>

      {index > 0 && (
        <button
          type="button"
          className="icon-btn"
          style={{ position: 'fixed', left: 20, top: '50%', transform: 'translateY(-50%)', background: 'rgba(0,0,0,0.6)', color: '#fff', borderColor: 'rgba(255,255,255,0.2)' }}
          onClick={(e) => {
            e.stopPropagation()
            onChangeIndex(index - 1)
          }}
        >
          <ChevronLeft size={18} />
        </button>
      )}

      <img src={urls[index]} alt="" onClick={(e) => e.stopPropagation()} />

      {index < urls.length - 1 && (
        <button
          type="button"
          className="icon-btn"
          style={{ position: 'fixed', right: 20, top: '50%', transform: 'translateY(-50%)', background: 'rgba(0,0,0,0.6)', color: '#fff', borderColor: 'rgba(255,255,255,0.2)' }}
          onClick={(e) => {
            e.stopPropagation()
            onChangeIndex(index + 1)
          }}
        >
          <ChevronRight size={18} />
        </button>
      )}

      {urls.length > 1 && (
        <div
          className="mono"
          style={{
            position: 'fixed',
            bottom: 20,
            color: 'rgba(255,255,255,0.8)',
            fontSize: '0.82rem',
          }}
        >
          {index + 1} / {urls.length}
        </div>
      )}
    </div>
  )
}
