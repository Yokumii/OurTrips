const QQ_EMAIL_RE = /^([1-9]\d{4,10})@qq\.com$/i

/**
 * Extract pure numeric QQ number from a QQ email address (e.g. `123456@qq.com` -> `'123456'`).
 * Returns `null` for non-QQ emails or non-numeric aliases (e.g. `foo@qq.com`, `bar@foxmail.com`).
 */
export function extractQQNumber(email?: string | null): string | null {
  if (!email) return null
  const match = email.trim().match(QQ_EMAIL_RE)
  return match ? match[1]! : null
}

/**
 * Build the same-origin cached QQ avatar proxy path for a numeric QQ email,
 * or `null` if the email does not map to a numeric QQ account.
 */
export function getQQAvatarProxyPath(email?: string | null): string | null {
  const qq = extractQQNumber(email)
  return qq ? `/api/avatar/qq/${qq}` : null
}
