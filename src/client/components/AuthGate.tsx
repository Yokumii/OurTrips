import { useEffect, useState } from 'react'
import { Lock, Users } from 'lucide-react'
import type { SpaceDTO, UserDTO } from '../../shared/types.ts'
import { api, ApiError, type InvitePreview } from '../lib/api.ts'
import { BrandIcon } from './BrandIcon.tsx'

interface AuthGateProps {
  allowRegistration: boolean
  hasUsers: boolean
  inviteCode?: string
  onAuthenticated: (user: UserDTO, spaces: SpaceDTO[], defaultSpaceSlug?: string) => void
}

export function AuthGate({
  allowRegistration,
  hasUsers,
  inviteCode,
  onAuthenticated,
}: AuthGateProps) {
  const [mode, setMode] = useState<'login' | 'register'>(!hasUsers || inviteCode ? 'register' : 'login')
  const [email, setEmail] = useState('')
  const [name, setName] = useState('')
  const [password, setPassword] = useState('')
  const [codeInput, setCodeInput] = useState(inviteCode ?? '')
  const [inviteInfo, setInviteInfo] = useState<InvitePreview | null>(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    if (!inviteCode) return
    api
      .getInvite(inviteCode)
      .then((info) => setInviteInfo(info))
      .catch((err) => {
        setError(err instanceof Error ? err.message : '邀请链接无效')
      })
  }, [inviteCode])

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError('')
    setBusy(true)
    try {
      if (mode === 'register') {
        const res = await api.register({
          email,
          name,
          password,
          inviteCode: codeInput.trim() || undefined,
        })
        onAuthenticated(res.user, res.spaces, res.defaultSpaceSlug)
      } else {
        const res = await api.login({ email, password })
        if (codeInput.trim()) {
          try {
            const joined = await api.acceptInvite(codeInput.trim())
            onAuthenticated(res.user, joined.spaces, joined.spaceSlug)
            return
          } catch {
            // Fall through to normal spaces if invite already consumed
          }
        }
        onAuthenticated(res.user, res.spaces)
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : '操作失败，请重试')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="auth-shell">
      <div className="auth-card">
        <div className="auth-brand">
          <div className="auth-logo">
            <BrandIcon size={34} variant="badge" animated />
          </div>
          <h1 className="auth-title">OurTrips</h1>
        </div>
        <p className="auth-sub">
          私密多人共享旅行地图。记录个人足迹，或与家人、朋友共建专属组织的旅程与回忆。
        </p>

        {inviteInfo && (
          <div className="invite-banner">
            <div style={{ display: 'flex', alignItems: 'center', gap: 6, marginBottom: 4 }}>
              <Users size={14} />
              <strong>受邀加入「{inviteInfo.spaceName}」</strong>
            </div>
            <div>
              {inviteInfo.spaceDescription || '登录或注册后将自动加入该组织空间，共同查看与编辑旅程。'}
            </div>
          </div>
        )}

        {!hasUsers && (
          <div className="invite-banner">
            <strong>首次初始化</strong>：创建第一个账号后将自动生成你的个人旅行空间，随后可随时新建多人组织并邀请成员。
          </div>
        )}

        {error && <div className="form-error">{error}</div>}

        <form onSubmit={handleSubmit}>
          {mode === 'register' && (
            <div className="field">
              <label htmlFor="auth-name">昵称</label>
              <input
                id="auth-name"
                className="input"
                type="text"
                placeholder="例如：阿明"
                value={name}
                onChange={(e) => setName(e.target.value)}
                required
              />
            </div>
          )}

          <div className="field">
            <label htmlFor="auth-email">邮箱</label>
            <input
              id="auth-email"
              className="input"
              type="email"
              placeholder="you@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
          </div>

          <div className="field">
            <label htmlFor="auth-password">密码</label>
            <input
              id="auth-password"
              className="input"
              type="password"
              placeholder={mode === 'register' ? '至少 6 位密码' : '输入密码'}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
              minLength={mode === 'register' ? 6 : 1}
            />
          </div>

          {mode === 'register' && (
            <div className="field">
              <label htmlFor="auth-invite">组织邀请码（可选）</label>
              <input
                id="auth-invite"
                className="input mono"
                type="text"
                placeholder="如有邀请码可填写，注册后自动加入"
                value={codeInput}
                onChange={(e) => setCodeInput(e.target.value.toUpperCase())}
              />
            </div>
          )}

          <button
            type="submit"
            className="btn btn-primary"
            style={{ width: '100%', height: '2.5rem', marginTop: '0.25rem' }}
            disabled={busy}
          >
            <Lock size={14} />
            {busy ? '处理中…' : mode === 'register' ? '注册并进入空间' : '登录'}
          </button>
        </form>

        <div
          style={{
            marginTop: '1.15rem',
            textAlign: 'center',
            fontSize: '0.82rem',
            color: 'var(--color-tx-2)',
          }}
        >
          {mode === 'login' ? (
            allowRegistration || inviteCode ? (
              <>
                还没有账号？{' '}
                <button
                  type="button"
                  style={{
                    border: 0,
                    background: 'none',
                    color: 'var(--color-tx)',
                    fontWeight: 600,
                    textDecoration: 'underline',
                  }}
                  onClick={() => {
                    setMode('register')
                    setError('')
                  }}
                >
                  注册账号
                </button>
              </>
            ) : (
              <span>当前站点仅限受邀注册，请向组织管理员获取邀请链接</span>
            )
          ) : (
            <>
              已有账号？{' '}
              <button
                type="button"
                style={{
                  border: 0,
                  background: 'none',
                  color: 'var(--color-tx)',
                  fontWeight: 600,
                  textDecoration: 'underline',
                }}
                onClick={() => {
                  setMode('login')
                  setError('')
                }}
              >
                直接登录
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  )
}
