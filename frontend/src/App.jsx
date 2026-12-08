import { useEffect, useRef, useState } from 'react'
import { api, clearToken, getToken, setUnauthorizedHandler } from './api.js'
import LoginPage from './pages/LoginPage.jsx'
import RegisterPage from './pages/RegisterPage.jsx'
import ListPage from './pages/ListPage.jsx'
import DashboardPage from './pages/DashboardPage.jsx'
import { DashboardIcon, ListIcon, LogoIcon, LogoutIcon, PenIcon } from './icons.jsx'

// 화면 전환은 주소 뒤의 #dashboard, #list, #register로 한다 (라우터 라이브러리 없이, 새로고침해도 유지).
// 첫 번째가 처음 여는 화면이다.
const TABS = [
  { key: 'dashboard', label: '대시보드', Icon: DashboardIcon },
  { key: 'list', label: '민원 목록', Icon: ListIcon },
  { key: 'register', label: '민원 등록', Icon: PenIcon },
]

// 작성 중인 민원. userId는 그 초안을 쓴 사람이다.
const EMPTY_DRAFT = { title: '', content: '', userId: null }

function tabFromHash() {
  const key = window.location.hash.slice(1)
  return TABS.some((tab) => tab.key === key) ? key : TABS[0].key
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
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <LogoIcon />
          <div>
            <div className="brand-name">MinLens</div>
            <div className="brand-sub">민원 분석 플랫폼</div>
          </div>
        </div>
        <nav className="nav" aria-label="주요 메뉴">
          {TABS.map(({ key, label, Icon }) => (
            <a key={key} href={`#${key}`} className="nav-link" aria-current={tab === key ? 'page' : undefined}>
              <Icon />
              {label}
            </a>
          ))}
        </nav>
        <div className="account">
          <div>
            <div className="account-name">{me ? `${me.name}님` : ''}</div>
            <div className="account-email" title={me?.email}>{me?.email}</div>
          </div>
          <button type="button" className="icon-button" onClick={logout} aria-label="로그아웃" title="로그아웃">
            <LogoutIcon />
          </button>
        </div>
      </aside>
      <main className="main">
        {/* 화면마다 key를 달리해서, 메뉴를 옮길 때마다 등장 애니메이션이 다시 나오게 한다 */}
        <div className="page" key={tab}>
          {tab === 'register' && (
            <RegisterPage draft={shownDraft} onDraftChange={(next) => setDraft({ ...next, userId: myId })} />
          )}
          {tab === 'list' && <ListPage />}
          {tab === 'dashboard' && <DashboardPage />}
        </div>
      </main>
    </div>
  )
}
