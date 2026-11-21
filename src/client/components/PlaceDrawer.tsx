import { Edit3, MapPin, Plus, Trash2, X } from 'lucide-react'
import { formatCurrency, formatDateZh, formatTimeHM } from '../../shared/geo.ts'
import { PLACE_KINDS, type MomentDTO, type PlaceDTO } from '../../shared/types.ts'
import { UserAvatar } from './UserAvatar.tsx'

interface PlaceDrawerProps {
  place: PlaceDTO
  moments: MomentDTO[]
  memberEmailsById?: Map<string, string>
  isOrganization: boolean
  currentUserId: string
  isAdmin: boolean
  onClose: () => void
  onAddMomentHere: (placeId: string) => void
  onEditMoment: (moment: MomentDTO) => void
  onDeleteMoment: (momentId: string) => void
  onDeletePlace: (placeId: string) => void
  onOpenLightbox: (urls: string[], index: number) => void
}

function verdictLabel(kind: 'food' | 'general', verdict?: 'good' | 'ok' | 'bad') {
  if (!verdict) return null
  if (kind === 'food') {
    return verdict === 'good' ? '好吃' : verdict === 'ok' ? '还行' : '踩雷'
  }
  return verdict === 'good' ? '值' : verdict === 'ok' ? '还行' : '不值'
}

export function PlaceDrawer({
  place,
  moments,
  memberEmailsById,
  isOrganization,
  currentUserId,
  isAdmin,
  onClose,
  onAddMomentHere,
  onEditMoment,
  onDeleteMoment,
  onDeletePlace,
  onOpenLightbox,
}: PlaceDrawerProps) {
  const kindLabel = PLACE_KINDS.find((k) => k.id === place.kind)?.label ?? '地点'
  const region = [place.province, place.city, place.district].filter(Boolean).join(' · ')
  const sorted = [...moments].sort((a, b) => b.occurredAt.localeCompare(a.occurredAt))
  const canDeletePlace = isAdmin || place.createdBy === currentUserId

  return (
    <aside className="side-drawer" aria-label={place.name}>
      <div className="side-drawer__header">
        <div style={{ minWidth: 0 }}>
          <p className="side-drawer__eyebrow">
            {kindLabel}
            {region ? ` · ${region}` : ''} · {sorted.length} 条记录
          </p>
          <h2 className="side-drawer__title">{place.name}</h2>
          {place.note && <p className="side-drawer__sub">{place.note}</p>}
          <p className="side-drawer__sub mono" style={{ opacity: 0.72, fontSize: '0.72rem' }}>
            {place.latitude.toFixed(4)}°N, {place.longitude.toFixed(4)}°E
          </p>
        </div>
        <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
          <X size={16} />
        </button>
      </div>

      <div className="side-drawer__body">
        <div style={{ display: 'flex', gap: '0.45rem', marginBottom: '1rem' }}>
          <button
            type="button"
            className="btn btn-primary btn-sm"
            style={{ flex: 1 }}
            onClick={() => onAddMomentHere(place.id)}
          >
            <Plus size={14} />
            在此记一笔
          </button>
          {canDeletePlace && (
            <button
              type="button"
              className="btn btn-danger btn-sm"
              onClick={() => {
                if (confirm(`确定删除地点「${place.name}」吗？（已有记录不会被删除，仅取消地点关联）`)) {
                  onDeletePlace(place.id)
                }
              }}
              title="删除地点"
            >
              <Trash2 size={14} />
            </button>
          )}
        </div>

        {sorted.length === 0 ? (
          <div style={{ textAlign: 'center', padding: '2rem 1rem', color: 'var(--color-tx-3)', fontSize: '0.86rem' }}>
            <MapPin size={22} style={{ marginBottom: 8, opacity: 0.5 }} />
            <div>这个地点还没有旅行记录</div>
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '0.85rem' }}>
            {sorted.map((m) => {
              const canModify = isAdmin || m.authorId === currentUserId
              const vLabel = m.cost ? verdictLabel(m.cost.kind, m.cost.verdict) : null
              return (
                <article
                  key={m.id}
                  style={{
                    padding: '0.8rem 0.9rem',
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
                      <span>{isOrganization ? m.authorName : formatDateZh(m.dateKey, true)}</span>
                      {isOrganization && (
                        <span className="mono" style={{ color: 'var(--color-tx-3)', fontWeight: 400 }}>
                          {formatDateZh(m.dateKey, true)}
                        </span>
                      )}
                    </span>
                    <span className="mono" style={{ fontSize: '0.72rem', color: 'var(--color-tx-3)' }}>
                      {formatTimeHM(m.occurredAt)}
                    </span>
                  </div>

                  {m.media.length > 0 && (
                    <div className="chat-bubble__media" data-count={m.media.length}>
                      {m.media.map((img, idx) => (
                        <img
                          key={img.id}
                          src={img.url}
                          alt=""
                          loading="lazy"
                          onClick={() =>
                            onOpenLightbox(
                              m.media.map((x) => x.url),
                              idx,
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
                            ? ` (人均 ${formatCurrency(m.cost.amount / m.cost.people, m.cost.currency)})`
                            : ''}
                        </span>
                      )}
                    </div>
                  )}

                  {canModify && (
                    <div
                      style={{
                        display: 'flex',
                        justifyContent: 'flex-end',
                        gap: '0.35rem',
                        marginTop: '0.5rem',
                      }}
                    >
                      <button
                        type="button"
                        className="btn btn-ghost btn-sm"
                        onClick={() => onEditMoment(m)}
                      >
                        <Edit3 size={12} />
                        编辑
                      </button>
                      <button
                        type="button"
                        className="btn btn-ghost btn-sm"
                        style={{ color: 'var(--color-danger)' }}
                        onClick={() => {
                          if (confirm('确定删除这条旅行记录吗？')) onDeleteMoment(m.id)
                        }}
                      >
                        <Trash2 size={12} />
                        删除
                      </button>
                    </div>
                  )}
                </article>
              )
            })}
          </div>
        )}
      </div>
    </aside>
  )
}
