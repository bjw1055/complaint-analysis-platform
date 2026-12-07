import { useState } from 'react'
import { api, saveToken } from '../api.js'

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
      <form className="card login-card" onSubmit={submit}>
        <div className="brand login-brand">
          <span className="brand-mark" aria-hidden="true" />
          민원 분석 플랫폼
        </div>
        <p className="subtitle">AI가 민원 분야를 자동으로 분류합니다</p>
        {notice && <p className="notice" role="status">{notice}</p>}
        <label>
          이메일
          <input type="email" value={form.email} onChange={update('email')} required maxLength={255} />
        </label>
        <label>
          비밀번호
          <input type="password" value={form.password} onChange={update('password')} required minLength={8} maxLength={64} />
        </label>
        {mode === 'signup' && (
          <label>
            이름
            <input value={form.name} onChange={update('name')} required maxLength={50} />
          </label>
        )}
        {error && <p className="error">{error}</p>}
        <button className="primary" disabled={busy}>{mode === 'login' ? '로그인' : '가입하고 로그인'}</button>
        <button type="button" className="link-button" onClick={switchMode}>
          {mode === 'login' ? '처음이신가요? 회원가입' : '이미 계정이 있나요? 로그인'}
        </button>
      </form>
    </div>
  )
}
