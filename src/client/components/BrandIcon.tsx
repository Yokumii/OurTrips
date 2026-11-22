import { useId, type CSSProperties } from 'react'

export type BrandIconVariant = 'badge' | 'mark' | 'mono'

interface BrandIconProps {
  size?: number
  variant?: BrandIconVariant
  animated?: boolean
  loop?: boolean
  className?: string
  style?: CSSProperties
  title?: string
}

/**
 * OurTrips "Orbit" brand mark:
 * Twin broken orbital arcs forming an "O", bridged by a sweeping emerald-to-cobalt
 * journey arc connecting two companion waypoints.
 */
export function BrandIcon({
  size = 32,
  variant = 'badge',
  animated = false,
  loop = false,
  className,
  style,
  title,
}: BrandIconProps) {
  const uid = useId().replace(/:/g, '')
  const isMono = variant === 'mono'
  const showBadge = variant === 'badge'
  const showGuide = !isMono && size >= 22

  const animClass = animated
    ? loop
      ? 'brand-icon--loop'
      : 'brand-icon--intro'
    : ''

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 128 128"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      className={['brand-icon', animClass, className].filter(Boolean).join(' ')}
      style={style}
      role={title ? 'img' : undefined}
      aria-label={title}
      aria-hidden={title ? undefined : true}
    >
      {!isMono && (
        <defs>
          {showBadge && (
            <>
              <linearGradient id={`${uid}-bg`} x1="16" y1="0" x2="112" y2="128" gradientUnits="userSpaceOnUse">
                <stop offset="0%" stopColor="#2A2824" />
                <stop offset="100%" stopColor="#161513" />
              </linearGradient>
              <radialGradient id={`${uid}-g1`} cx="80%" cy="22%" r="58%">
                <stop offset="0%" stopColor="#3B82F6" stopOpacity="0.24" />
                <stop offset="100%" stopColor="#3B82F6" stopOpacity="0" />
              </radialGradient>
              <radialGradient id={`${uid}-g2`} cx="22%" cy="82%" r="56%">
                <stop offset="0%" stopColor="#10B981" stopOpacity="0.20" />
                <stop offset="100%" stopColor="#10B981" stopOpacity="0" />
              </radialGradient>
            </>
          )}
          <linearGradient id={`${uid}-route`} x1="40" y1="88" x2="88" y2="40" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#10B981" />
            <stop offset="50%" stopColor="#38BDF8" />
            <stop offset="100%" stopColor="#3B82F6" />
          </linearGradient>
        </defs>
      )}

      {showBadge && (
        <>
          <rect width="128" height="128" rx="28" fill={`url(#${uid}-bg)`} />
          <rect width="128" height="128" rx="28" fill={`url(#${uid}-g1)`} />
          <rect width="128" height="128" rx="28" fill={`url(#${uid}-g2)`} />
          <rect
            x="0.75"
            y="0.75"
            width="126.5"
            height="126.5"
            rx="27.25"
            stroke="#FFFFFF"
            strokeOpacity="0.09"
            strokeWidth="1.5"
          />
        </>
      )}

      <g className="brand-icon__rotor">
        {showGuide && (
          <circle
            cx="64"
            cy="64"
            r="34"
            stroke={showBadge ? '#F6F5F0' : 'currentColor'}
            strokeOpacity={showBadge ? 0.14 : 0.16}
            strokeWidth="2"
            strokeDasharray="3.2 5.2"
          />
        )}

        {/* Twin orbital arcs forming stylized "O" */}
        <path
          d="M 30.7 71.1 A 34 34 0 0 1 71.1 30.7"
          stroke={isMono ? 'currentColor' : showBadge ? '#F6F5F0' : 'currentColor'}
          strokeOpacity={isMono ? 1 : showBadge ? 0.96 : 0.92}
          strokeWidth={isMono ? 10.5 : 9.6}
          strokeLinecap="round"
        />
        <path
          d="M 97.3 56.9 A 34 34 0 0 1 56.9 97.3"
          stroke={isMono ? 'currentColor' : showBadge ? '#F6F5F0' : 'currentColor'}
          strokeOpacity={isMono ? 1 : showBadge ? 0.96 : 0.92}
          strokeWidth={isMono ? 10.5 : 9.6}
          strokeLinecap="round"
        />

        {/* Sweeping shared journey S-curve */}
        <path
          className="brand-icon__route"
          d="M 40 88 C 44 55, 84 73, 88 40"
          stroke={isMono ? 'currentColor' : `url(#${uid}-route)`}
          strokeWidth={isMono ? 8.8 : 8.2}
          strokeLinecap="round"
          pathLength={100}
        />

        {/* Origin companion waypoint */}
        <g className="brand-icon__node brand-icon__node--origin">
          <circle cx="40" cy="88" r={isMono ? 10.5 : 10.6} fill={isMono ? 'currentColor' : '#10B981'} />
          {!isMono && <circle cx="40" cy="88" r="4" fill={showBadge ? '#1A1916' : 'var(--color-bg, #fdfdfc)'} />}
        </g>

        {/* Destination companion waypoint */}
        <g className="brand-icon__node brand-icon__node--dest">
          <circle cx="88" cy="40" r={isMono ? 11.2 : 11.6} fill={isMono ? 'currentColor' : '#3B82F6'} />
          {!isMono && <circle cx="88" cy="40" r="4.4" fill={showBadge ? '#1A1916' : 'var(--color-bg, #fdfdfc)'} />}
        </g>
      </g>
    </svg>
  )
}
