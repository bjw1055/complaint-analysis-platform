import { useState } from 'react'
import { api, saveToken } from '../api.js'
import { LogoTile } from '../icons.jsx'

// 배경의 점 묶음: 비슷한 민원이 모이는 군집을 추상적으로 그린 장식이다. 위치는 고정 공식으로 계산한다.
const DOT_GROUPS = [
  { cx: 16, cy: 26, color: '#2457D6', count: 26, spread: 2.1 },
  { cx: 84, cy: 20, color: '#E08A1E', count: 20, spread: 1.9 },
  { cx: 78, cy: 78, color: '#13897B', count: 22, spread: 2.0 },
  { cx: 20, cy: 80, color: '#7C8BA1', count: 14, spread: 1.7 },
]

const DOTS = DOT_GROUPS.flatMap((group, g) => Array.from({ length: group.count }, (_, index) => {
  const i = index + 1
  const angle = i * 2.39996 + g
  const radius = group.spread * Math.sqrt(i)
  return {
    key: `${g}-${i}`,
    left: `${(group.cx + Math.cos(angle) * radius * 0.62).toFixed(2)}%`,
    top: `${(group.cy + Math.sin(angle) * radius).toFixed(2)}%`,
    size: `${6 + ((i * 7 + g * 3) % 9)}px`,
    color: group.color,
    opacity: (0.85 - (i / group.count) * 0.55).toFixed(2),
    dx: `${((i * 13 + g * 5) % 11) - 5}px`,
    dy: `${((i * 7 + g * 3) % 13) - 6}px`,
    fadeDelay: `${g * 120 + i * 18}ms`,
    duration: `${6 + ((i * 5 + g) % 5)}s`,
    driftDelay: `${-((i * 3 + g * 2) % 7)}s`,
  }
}))

// notice: 로그인 화면으로 돌아온 이유 (예: 로그인 만료). 없으면 빈 문자열.
export default function LoginPage({ onLogin, notice = '' }) {
  const [mode, setMode] = useState('login')
  const [form, setForm] = useState({ email: '', password: '', name: '' })
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const update = (field) => (event) => setForm({ ...form, [field]: event.target.value })

  async function submit(event) {
    event.preventDefault()
    setError('')
    setBusy(true)
    try {
      if (mode === 'signup') {
        await api('/auth/signup', { method: 'POST', body: form })
      }
      const token = await api('/auth/login', { method: 'POST', body: { email: form.email, password: form.password } })
      saveToken(token.accessToken)
      onLogin()
    } catch (err) {
      setError(err.displayMessage ?? err.message)
    } finally {
      setBusy(false)
    }
  }

  function switchMode() {
    setMode(mode === 'login' ? 'signup' : 'login')
    setError('')
  }

  return (
    <div className="login-page">
      <div className="dots" aria-hidden="true">
        {DOTS.map((dot) => (
          <span key={dot.key} className="dot" style={{
            left: dot.left, top: dot.top, width: dot.size, height: dot.size,
            '--dx': dot.dx, '--dy': dot.dy, '--fade-delay': dot.fadeDelay, '--duration': dot.duration, '--drift-delay': dot.driftDelay,
          }}>
            <span style={{ background: dot.color, opacity: dot.opacity }} />
          </span>
        ))}
      </div>

      <form className="login-card pop" style={{ '--delay': '150ms' }} onSubmit={submit}>
        <div className="login-brand">
          <LogoTile />
          <h1>MinLens</h1>
          <span>민원 분석 플랫폼</span>
        </div>
        {notice && <p className="notice" role="status">{notice}</p>}
        <label className="form-label">
          이메일
          <input className="input" type="email" autoComplete="email" placeholder="name@example.com"
                 value={form.email} onChange={update('email')} required maxLength={255} />
        </label>
        <label className="form-label">
          비밀번호
          <input className="input" type="password" autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
                 placeholder="8자 이상" value={form.password} onChange={update('password')} required minLength={8} maxLength={64} />
        </label>
        {mode === 'signup' && (
          <label className="form-label">
            이름
            <input className="input" autoComplete="name" value={form.name} onChange={update('name')} required maxLength={50} />
          </label>
        )}
        {error && <p className="message error">{error}</p>}
        <button className="btn btn-primary btn-lg" disabled={busy} aria-busy={busy}>
          {mode === 'login' ? '로그인' : '가입하고 로그인'}
        </button>
        <div className="login-switch">
          {mode === 'login' ? '처음이신가요?' : '이미 계정이 있나요?'}
          <button type="button" className="link-button" onClick={switchMode}>
            {mode === 'login' ? '회원가입' : '로그인'}
          </button>
        </div>
      </form>
    </div>
  )
}
