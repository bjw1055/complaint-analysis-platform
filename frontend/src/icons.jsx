// 화면에 쓰는 작은 아이콘들 (SVG). 모두 장식이라 스크린리더에는 읽히지 않게 한다.
const base = { fill: 'none', stroke: 'currentColor', strokeWidth: 2, 'aria-hidden': true }

export function LogoIcon({ size = 28 }) {
  return (
    <svg width={size} height={size} viewBox="0 0 28 28" aria-hidden="true">
      <circle cx="12" cy="12" r="8.5" fill="none" stroke="#7FA6FF" strokeWidth="2.4" />
      <path d="M18.5 18.5 25 25" stroke="#7FA6FF" strokeWidth="2.4" strokeLinecap="round" />
      <path d="M8 13.5 10.5 11l2 2 3.5-4" fill="none" stroke="#FFFFFF" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

/** 로그인 카드의 로고: 남색 바탕 위에 돋보기 */
export function LogoTile({ size = 44 }) {
  return (
    <svg width={size} height={size} viewBox="0 0 28 28" aria-hidden="true">
      <rect width="28" height="28" rx="8" fill="#0E1A2B" />
      <circle cx="12.5" cy="12.5" r="6" fill="none" stroke="#7FA6FF" strokeWidth="2" />
      <path d="M17 17l5 5" stroke="#7FA6FF" strokeWidth="2" strokeLinecap="round" />
      <path d="M9.5 13 11.5 11l1.5 1.5 2.5-3" fill="none" stroke="#FFFFFF" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

export function DashboardIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" {...base}>
      <rect x="3" y="3" width="7" height="9" rx="1.5" />
      <rect x="14" y="3" width="7" height="5" rx="1.5" />
      <rect x="14" y="12" width="7" height="9" rx="1.5" />
      <rect x="3" y="16" width="7" height="5" rx="1.5" />
    </svg>
  )
}

export function ListIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" {...base}>
      <path d="M8 6h13M8 12h13M8 18h13M3.5 6h.01M3.5 12h.01M3.5 18h.01" strokeLinecap="round" />
    </svg>
  )
}

export function PenIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" {...base}>
      <path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z" strokeLinejoin="round" />
    </svg>
  )
}

export function LogoutIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" {...base}>
      <path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3M10 17l-5-5 5-5M5 12h11" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

export function RefreshIcon({ spinning = false }) {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" {...base} strokeWidth="2.2" className={spinning ? 'spin' : undefined}>
      <path d="M21 12a9 9 0 1 1-3-6.7L21 8M21 3v5h-5" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

export function SpinnerIcon() {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" {...base} strokeWidth="2.4" className="spin">
      <path d="M21 12a9 9 0 1 1-6.2-8.6" strokeLinecap="round" />
    </svg>
  )
}

export function PlusIcon() {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" {...base} strokeWidth="2.2">
      <path d="M12 5v14M5 12h14" strokeLinecap="round" />
    </svg>
  )
}

export function SearchIcon() {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" {...base} stroke="#5F6B7A">
      <circle cx="11" cy="11" r="7" />
      <path d="m20 20-3.5-3.5" strokeLinecap="round" />
    </svg>
  )
}

export function ShieldIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" {...base} stroke="#2457D6">
      <path d="M12 3 4 6v6c0 4.5 3.4 8.3 8 9 4.6-.7 8-4.5 8-9V6Z" strokeLinejoin="round" />
      <path d="m9 12 2 2 4-4" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

/** 체크 표시. 나타날 때 선이 그려진다 (.check) */
export function CheckIcon() {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" {...base} strokeWidth="2.4">
      <path className="check" d="m5 12 5 5 9-10" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

/** 선택 상자에서 고른 항목 표시 (움직임 없음) */
export function CheckMarkIcon() {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" {...base} strokeWidth="2.4">
      <path d="m5 12 5 5 9-10" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

export function AlertIcon() {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" {...base} strokeWidth="2.2">
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7.5v5.5M12 16.5h.01" strokeLinecap="round" />
    </svg>
  )
}

export function ChevronDownIcon() {
  return (
    <svg width="14" height="14" viewBox="0 0 24 24" {...base} strokeWidth="2.4">
      <path d="m6 9 6 6 6-6" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}
