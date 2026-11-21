import { useEffect, useState, type CSSProperties } from 'react'
import {
  getQQAvatarProxyPath,
  isAvatarUrlFailed,
  isAvatarUrlLoaded,
  markAvatarUrlFailed,
  markAvatarUrlLoaded,
} from '../lib/avatar.ts'

interface UserAvatarProps {
  name: string
  color: string
  email?: string | null
  className?: string
  style?: CSSProperties
  uppercase?: boolean
}

/**
 * Circular avatar that automatically loads a cached QQ avatar when `email` is a numeric
 * QQ email address (`<qq>@qq.com`), falling back seamlessly to the colored initial circle.
 */
export function UserAvatar({
  name,
  color,
  email,
  className = 'author-dot',
  style,
  uppercase = false,
}: UserAvatarProps) {
  const avatarUrl = getQQAvatarProxyPath(email)
  const initialChar = (name.trim().slice(0, 1) || '?')
  const initial = uppercase ? initialChar.toUpperCase() : initialChar

  const [loaded, setLoaded] = useState<boolean>(() => Boolean(avatarUrl && isAvatarUrlLoaded(avatarUrl)))
  const [failed, setFailed] = useState<boolean>(() => Boolean(avatarUrl && isAvatarUrlFailed(avatarUrl)))

  useEffect(() => {
    setLoaded(Boolean(avatarUrl && isAvatarUrlLoaded(avatarUrl)))
    setFailed(Boolean(avatarUrl && isAvatarUrlFailed(avatarUrl)))
  }, [avatarUrl])

  return (
    <span
      className={className}
      style={{
        background: color,
        ...style,
      }}
    >
      <span aria-hidden={Boolean(avatarUrl && loaded)}>{initial}</span>
      {avatarUrl && !failed && (
        <img
          src={avatarUrl}
          alt={name}
          loading="lazy"
          decoding="async"
          className="author-dot__img"
          style={{ opacity: loaded ? 1 : 0 }}
          onLoad={() => {
            markAvatarUrlLoaded(avatarUrl)
            setLoaded(true)
          }}
          onError={() => {
            markAvatarUrlFailed(avatarUrl)
            setFailed(true)
          }}
        />
      )}
    </span>
  )
}
