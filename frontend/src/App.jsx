import { useEffect, useRef, useState } from 'react'
import { api, clearToken, getToken, setUnauthorizedHandler } from './api.js'
import LoginPage from './pages/LoginPage.jsx'
import RegisterPage from './pages/RegisterPage.jsx'
import ListPage from './pages/ListPage.jsx'
import DashboardPage from './pages/DashboardPage.jsx'

// 화면 전환은 주소 뒤의 #register, #list, #dashboard로 한다 (라우터 라이브러리 없이, 새로고침해도 유지).
const TABS = [
  { key: 'register', label: '민원 등록' },
  { key: 'list', label: '민원 목록' },
  { key: 'dashboard', label: '대시보드' },
]

// 작성 중인 민원. userId는 그 초안을 쓴 사람이다.
const EMPTY_DRAFT = { title: '', content: '', userId: null }

function tabFromHash() {
  const key = window.location.hash.slice(1)
  return TABS.some((tab) => tab.key === key) ? key : 'register'
}

export default function App() {
  const [loggedIn, setLoggedIn] = useState(Boolean(getToken()))
  // 401 처리가 지금 로그인 상태를 바로 알 수 있게 따로 둔다 (state는 다음 렌더링에야 바뀐다).
  const loggedInRef = useRef(loggedIn)
  const [me, setMe] = useState(null)
  const [tab, setTab] = useState(tabFromHash)
  const [notice, setNotice] = useState('')
  // 등록 화면의 초안은 여기서 들고 있는다. 로그인이 만료돼 로그인 화면으로 돌아가도 메모리에 남아 있다가,
  // 같은 사람이 다시 로그인하면 이어서 쓸 수 있다. 가리기 전의 전화번호·주민번호가 들어 있을 수 있어
  // 브라우저 저장소(localStorage 등)에는 두지 않는다.
  const [draft, setDraft] = useState(EMPTY_DRAFT)

  useEffect(() => {
    setUnauthorizedHandler((code) => {
      // 이미 로그인 화면이면(로그아웃했거나 앞의 401로 이미 돌아왔으면) 그 전에 보낸 요청의 401은 무시한다.
      // 늦게 온 401이 '로그인이 만료되었습니다' 안내를 덮어쓰거나, 스스로 로그아웃했는데 안내가 뜨지 않게 하기 위해서다.
      if (!loggedInRef.current) {
        return
      }
      loggedInRef.current = false
      clearToken()
      setMe(null)
      setLoggedIn(false)
      setNotice(code === 'INVALID_TOKEN' ? '로그인이 만료되었습니다. 다시 로그인해 주세요.' : '다시 로그인해 주세요.')
    })
    const onHashChange = () => setTab(tabFromHash())
    window.addEventListener('hashchange', onHashChange)
    return () => window.removeEventListener('hashchange', onHashChange)
  }, [])

  useEffect(() => {
    if (loggedIn) {
      api('/users/me').then(setMe).catch(() => setMe(null))
    }
  }, [loggedIn])

  // 내 정보(me)가 오기 전에 쓰기 시작한 초안은 지금 로그인한 사람의 것으로 정한다.
  useEffect(() => {
    if (me) {
      setDraft((current) => (current.userId === null && (current.title || current.content)
        ? { ...current, userId: me.id }
        : current))
    }
  }, [me])

  function login() {
    loggedInRef.current = true
    setNotice('')
    setLoggedIn(true)
  }

  function logout() {
    loggedInRef.current = false
    clearToken()
    setMe(null)
    setDraft(EMPTY_DRAFT)
    setNotice('')
    setLoggedIn(false)
  }

  if (!loggedIn) {
    const hasDraft = Boolean(draft.title || draft.content)
    return <LoginPage onLogin={login} notice={notice && hasDraft ? `${notice} 쓰던 민원은 다시 로그인하면 이어서 쓸 수 있습니다.` : notice} />
  }

  // 초안은 쓴 사람이 로그인했을 때만 보여 준다 (만료 뒤 다른 사람이 로그인하면 빈 화면).
  const myId = me?.id ?? null
  const shownDraft = draft.userId === myId ? draft : EMPTY_DRAFT

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true" />
          민원 분석 플랫폼
        </div>
        <div className="account">
          {me && <span>{me.name}님</span>}
          <button type="button" className="link-button" onClick={logout}>로그아웃</button>
        </div>
      </header>
      <nav className="tabs">
        {TABS.map((item) => (
          <a key={item.key} href={`#${item.key}`} className={`tab ${tab === item.key ? 'active' : ''}`}>
            {item.label}
          </a>
        ))}
      </nav>
      <main className="content">
        {tab === 'register' && (
          <RegisterPage draft={shownDraft} onDraftChange={(next) => setDraft({ ...next, userId: myId })} />
        )}
        {tab === 'list' && <ListPage />}
        {tab === 'dashboard' && <DashboardPage />}
      </main>
    </div>
  )
}
