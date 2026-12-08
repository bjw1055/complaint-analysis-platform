export const STATUS_LABELS = {
  RECEIVED: '접수',
  CLASSIFIED: '분류완료',
  FAILED: '분류실패',
}

// 신뢰도가 이보다 낮으면 화면에 '확인 필요'를 붙인다 (분야가 많을수록 애매한 분류가 늘어난다).
export const LOW_CONFIDENCE = 0.5

/** 신뢰도 막대의 색 단계: 낮음(확인 필요) · 보통 · 높음 */
export function confidenceLevel(ratio) {
  if (ratio < LOW_CONFIDENCE) {
    return 'low'
  }
  return ratio >= 0.8 ? 'good' : 'mid'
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
