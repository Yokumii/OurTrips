import { useEffect, useRef, useState } from 'react'
import {
  Calendar,
  ChevronDown,
  Compass,
  LogOut,
  Map as MapIcon,
  Plus,
  Route,
  Settings,
  Sparkles,
  User,
  Users,
} from 'lucide-react'
import type { SpaceDTO, UserDTO } from '../../shared/types.ts'
import { UserAvatar } from './UserAvatar.tsx'

export type AppView = 'map' | 'trips' | 'calendar' | 'review'

interface TopBarProps {
  user: UserDTO
  spaces: SpaceDTO[]
  currentSpace: SpaceDTO
  view: AppView
  onChangeView: (view: AppView) => void
  onSelectSpace: (slug: string) => void
  onOpenNewMoment: () => void
  onOpenNewTrip: () => void
  onOpenSpaceSettings: (tab?: 'general' | 'members' | 'create') => void
  onLogout: () => void
}

export function TopBar({
  user,
  spaces,
  currentSpace,
  view,
  onChangeView,
  onSelectSpace,
  onOpenNewMoment,
  onOpenNewTrip,
  onOpenSpaceSettings,
  onLogout,
}: TopBarProps) {
  const [spaceMenuOpen, setSpaceMenuOpen] = useState(false)
  const [userMenuOpen, setUserMenuOpen] = useState(false)
  const menuRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const onDocClick = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setSpaceMenuOpen(false)
        setUserMenuOpen(false)
      }
    }
    document.addEventListener('mousedown', onDocClick)
    return () => document.removeEventListener('mousedown', onDocClick)
  }, [])

  const personalSpaces = spaces.filter((s) => s.type === 'personal')
  const orgSpaces = spaces.filter((s) => s.type === 'organization')

  return (
    <header className="topbar" ref={menuRef}>
      {/* Left: Space switcher (Personal / Organizations) */}
      <div className="topbar-group">
        <div className="dropdown-anchor">
          <button
            type="button"
            className="glass-pill space-trigger"
            onClick={() => {
              setSpaceMenuOpen((v) => !v)
              setUserMenuOpen(false)
            }}
            aria-expanded={spaceMenuOpen}
          >
            <span className="space-badge">
              {currentSpace.type === 'organization' ? <Users size={12} /> : <User size={12} />}
            </span>
            <span className="space-trigger__name">{currentSpace.name}</span>
            <ChevronDown size={14} style={{ opacity: 0.65, flexShrink: 0 }} />
          </button>

          {spaceMenuOpen && (
            <div className="dropdown-menu">
              <div className="dropdown-label">个人空间</div>
              {personalSpaces.map((s) => (
                <button
                  key={s.id}
                  type="button"
                  className="dropdown-item"
                  data-active={s.slug === currentSpace.slug}
                  onClick={() => {
                    onSelectSpace(s.slug)
                    setSpaceMenuOpen(false)
                  }}
                >
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                    <User size={14} />
                    {s.name}
                  </span>
                  <span style={{ fontSize: '0.72rem', color: 'var(--color-tx-3)' }}>私有</span>
                </button>
              ))}

              <div className="dropdown-sep" />
              <div className="dropdown-label">组织空间（多人协作）</div>
              {orgSpaces.length === 0 ? (
                <div style={{ padding: '0.4rem 0.6rem', fontSize: '0.78rem', color: 'var(--color-tx-3)' }}>
                  暂无组织，可新建并与好友共建
                </div>
              ) : (
                orgSpaces.map((s) => (
                  <button
                    key={s.id}
                    type="button"
                    className="dropdown-item"
                    data-active={s.slug === currentSpace.slug}
                    onClick={() => {
                      onSelectSpace(s.slug)
                      setSpaceMenuOpen(false)
                    }}
                  >
                    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                      <Users size={14} />
                      {s.name}
                    </span>
                    <span className="mono" style={{ fontSize: '0.72rem', color: 'var(--color-tx-3)' }}>
                      {s.memberCount} 人
                    </span>
                  </button>
                ))
              )}

              <div className="dropdown-sep" />
              <button
                type="button"
                className="dropdown-item"
                onClick={() => {
                  setSpaceMenuOpen(false)
                  onOpenSpaceSettings('create')
                }}
              >
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                  <Plus size={14} />
                  新建组织空间
                </span>
              </button>
              <button
                type="button"
                className="dropdown-item"
                onClick={() => {
                  setSpaceMenuOpen(false)
                  onOpenSpaceSettings('general')
                }}
              >
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                  <Settings size={14} />
                  空间设置 / 成员邀请
                </span>
              </button>
            </div>
          )}
        </div>
      </div>

      {/* Center: Mode switcher */}
      <nav className="glass-pill mode-switch" aria-label="视图切换">
        <button
          type="button"
          data-active={view === 'map'}
          onClick={() => onChangeView('map')}
        >
          <MapIcon size={14} />
          地图
        </button>
        <button
          type="button"
          data-active={view === 'trips'}
          onClick={() => onChangeView('trips')}
        >
          <Route size={14} />
          旅程
        </button>
        <button
          type="button"
          data-active={view === 'calendar'}
          onClick={() => onChangeView('calendar')}
        >
          <Calendar size={14} />
          日历
        </button>
        <button
          type="button"
          data-active={view === 'review'}
          onClick={() => onChangeView('review')}
        >
          <Sparkles size={14} />
          回顾
        </button>
      </nav>

      {/* Right: Quick write & user menu */}
      <div className="topbar-group">
        <button
          type="button"
          className="btn btn-primary btn-sm"
          onClick={onOpenNewMoment}
          title="上传照片、打卡或记录花销 (快捷键 N)"
        >
          <Plus size={14} />
          记一笔
        </button>
        <button
          type="button"
          className="glass-pill btn btn-sm"
          onClick={onOpenNewTrip}
          title="创建新旅程"
        >
          <Compass size={14} />
          新旅程
        </button>

        <div className="dropdown-anchor">
          <button
            type="button"
            className="icon-btn"
            onClick={() => {
              setUserMenuOpen((v) => !v)
              setSpaceMenuOpen(false)
            }}
            title={user.name}
            style={{
              background: 'transparent',
              borderColor: 'rgba(255,255,255,0.65)',
              overflow: 'hidden',
              padding: 0,
            }}
          >
            <UserAvatar
              name={user.name}
              color={user.avatarColor}
              email={user.email}
              uppercase
              style={{
                width: '100%',
                height: '100%',
                fontSize: '0.8rem',
              }}
            />
          </button>

          {userMenuOpen && (
            <div className="dropdown-menu dropdown-menu--right">
              <div style={{ padding: '0.5rem 0.65rem' }}>
                <div style={{ fontWeight: 600, fontSize: '0.875rem' }}>{user.name}</div>
                <div style={{ fontSize: '0.75rem', color: 'var(--color-tx-3)' }}>{user.email}</div>
              </div>
              <div className="dropdown-sep" />
              <button
                type="button"
                className="dropdown-item"
                onClick={() => {
                  setUserMenuOpen(false)
                  onOpenSpaceSettings('members')
                }}
              >
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                  <Settings size={14} />
                  当前空间设置
                </span>
              </button>
              <button
                type="button"
                className="dropdown-item"
                style={{ color: 'var(--color-danger)' }}
                onClick={() => {
                  setUserMenuOpen(false)
                  onLogout()
                }}
              >
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                  <LogOut size={14} />
                  退出登录
                </span>
              </button>
            </div>
          )}
        </div>
      </div>
    </header>
  )
}
