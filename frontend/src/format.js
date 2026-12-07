export const STATUS_LABELS = {
  RECEIVED: '접수',
  CLASSIFIED: '분류완료',
  FAILED: '분류실패',
}

/** "2026-12-03T09:12:00" → "2026.12.03 09:12" */
export function formatDateTime(value) {
  if (!value) {
    return ''
  }
  const [date, time = ''] = value.split('T')
  return `${date.replaceAll('-', '.')} ${time.slice(0, 5)}`.trim()
}

/** 0.9168 → "92%" */
export function formatPercent(ratio) {
  return `${Math.round(ratio * 100)}%`
}
