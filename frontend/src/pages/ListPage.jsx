import { useEffect, useRef, useState } from 'react'
import { api } from '../api.js'
import { STATUS_LABELS, confidenceLevel, formatDateTime, formatPercent } from '../format.js'
import { PlusIcon, SearchIcon } from '../icons.jsx'
import Dropdown from '../Dropdown.jsx'

const PAGE_SIZE = 10

export default function ListPage() {
  const [categories, setCategories] = useState([])
  const [category, setCategory] = useState('')
  const [keywordInput, setKeywordInput] = useState('')
  const [keyword, setKeyword] = useState('')
  const [page, setPage] = useState(0)
  const [data, setData] = useState(null)
  const [selected, setSelected] = useState(null)
  const [error, setError] = useState('')
  // 상세를 열지 못했을 때의 오류. 목록 오류와 따로 두어, 다른 민원을 열면 지운다.
  const [detailError, setDetailError] = useState('')
  const lastDetailId = useRef(null)

  // 분야 이름은 하드코딩하지 않고 backend에서 받는다 (모델을 바꾸면 분야가 바뀐다).
  useEffect(() => {
    api('/complaints/categories').then(setCategories).catch(() => setCategories([]))
  }, [])

  useEffect(() => {
    // 조건이 빨리 바뀌면 늦게 온 이전 응답이 최신 결과를 덮어쓰지 않게 버린다.
    let ignore = false
    setError('')
    api('/complaints', { params: { category, keyword, page, size: PAGE_SIZE } })
      .then((result) => { if (!ignore) setData(result) })
      .catch((err) => { if (!ignore) setError(err.displayMessage ?? err.message) })
    return () => { ignore = true }
  }, [category, keyword, page])

  async function openDetail(id) {
    lastDetailId.current = id
    try {
      const detail = await api(`/complaints/${id}`)
      // 여러 행을 빨리 누르면 마지막에 누른 민원만 보여 준다.
      if (lastDetailId.current === id) {
        setSelected(detail)
        setDetailError('')
      }
    } catch (err) {
      if (lastDetailId.current === id) setDetailError(err.displayMessage ?? err.message)
    }
  }

  // 분야를 바꾸면 검색창에 보이는 글자도 함께 적용한다 (화면에 보이는 조건과 실제 조회 조건을 맞춘다).
  function changeCategory(value) {
    setCategory(value)
    setKeyword(keywordInput.trim())
    setPage(0)
  }

  function search(event) {
    event.preventDefault()
    setPage(0)
    setKeyword(keywordInput.trim())
  }

  function openOnKey(event, id) {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault()
      openDetail(id)
    }
  }

  const rows = data?.content ?? []
  const first = data ? data.page * data.size + 1 : 0

  return (
    <>
      <header className="page-head rise">
        <div>
          <h1 className="page-title">민원 목록</h1>
          <div className="page-sub num">
            {data ? `${category ? `${category} ` : '전체 '}${data.totalElements.toLocaleString()}건 · 최신순` : '불러오는 중...'}
          </div>
        </div>
        <a className="btn btn-primary" href="#register"><PlusIcon />새 민원 등록</a>
      </header>

      <form className="toolbar rise" style={delay(60)} onSubmit={search} role="search">
        <Dropdown label="분야" value={category} onChange={changeCategory}
                  options={[{ value: '', label: '전체' }, ...categories.map((name) => ({ value: name, label: name }))]} />
        <label className="search-field">
          <SearchIcon />
          <span className="visually-hidden">검색어</span>
          <input type="search" value={keywordInput} onChange={(e) => setKeywordInput(e.target.value)}
                 placeholder="제목·내용으로 검색" maxLength={100} />
        </label>
        <button className="btn btn-ghost">검색</button>
      </form>

      {error && <p className="message error">{error}</p>}

      <div className="list-layout">
        <section className="card list-panel rise" style={delay(120)} aria-label="민원 목록">
          <div className="table-scroll">
            <table className="complaint-table">
              <thead>
                <tr>
                  <th scope="col">제목</th>
                  <th scope="col" className="col-category">분야</th>
                  <th scope="col" className="col-confidence">신뢰도</th>
                  <th scope="col" className="col-date">등록일</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((item, index) => (
                  <tr key={item.id} className={`fade-in ${selected?.id === item.id ? 'selected' : ''}`} style={delay(160 + index * 35)}
                      tabIndex={0} onClick={() => openDetail(item.id)} onKeyDown={(e) => openOnKey(e, item.id)}>
                    <td className="title-cell">{item.title}</td>
                    <td>{item.category ? <span className="pill">{item.category}</span> : <span className="muted">-</span>}</td>
                    <td><Confidence item={item} delayMs={260 + index * 35} /></td>
                    <td className="muted num">{formatDateTime(item.createdAt).slice(2, 10)}</td>
                  </tr>
                ))}
                {data && rows.length === 0 && (
                  <tr className="empty-row"><td colSpan={4}>조건에 맞는 민원이 없습니다.</td></tr>
                )}
              </tbody>
            </table>
          </div>
          {data && data.totalElements > 0 && (
            <div className="table-foot">
              <span className="card-meta num">
                {first.toLocaleString()}–{(first + rows.length - 1).toLocaleString()} / {data.totalElements.toLocaleString()}건
              </span>
              {data.totalPages > 1 && <Pager page={page} totalPages={data.totalPages} onChange={setPage} />}
            </div>
          )}
        </section>

        <aside className={`card detail-panel rise ${selected ? '' : 'detail-empty'}`} style={delay(220)} aria-label="민원 상세">
          {detailError && <p className="message error">{detailError}</p>}
          {selected
            ? <ComplaintDetail key={selected.id} complaint={selected} onOpen={openDetail} />
            : !detailError && <p style={{ margin: 0 }}>목록에서 민원을 누르면<br />여기에 상세 내용과 비슷한 민원이 나옵니다.</p>}
        </aside>
      </div>
    </>
  )
}

/** 애니메이션 지연 (styles.css의 --delay) */
function delay(ms) {
  return { '--delay': `${ms}ms` }
}

/** 목록의 신뢰도 칸. 분류되지 않은 민원은 상태(접수·분류실패)를 보여 준다. */
function Confidence({ item, delayMs }) {
  if (item.status !== 'CLASSIFIED' || item.confidence == null) {
    return <span className={`status-text ${item.status === 'FAILED' ? 'failed' : ''}`}>{STATUS_LABELS[item.status]}</span>
  }
  const level = confidenceLevel(item.confidence)
  return (
    <div className="conf">
      <div className="track"><div className={`fill fill-${level}`} style={{ width: formatPercent(item.confidence), ...delay(delayMs) }} /></div>
      <span className={`conf-value num ${level === 'low' ? 'low' : ''}`}>{formatPercent(item.confidence)}</span>
      {level === 'low' && <span className="conf-flag">확인 필요</span>}
    </div>
  )
}

/** 페이지 번호. 지금 페이지 주변으로 최대 5개를 보여 준다. */
function Pager({ page, totalPages, onChange }) {
  const start = Math.max(0, Math.min(page - 2, totalPages - 5))
  const pages = Array.from({ length: Math.min(5, totalPages) }, (_, i) => start + i)
  return (
    <nav className="pager" aria-label="페이지">
      <button type="button" className="page-btn" disabled={page === 0} onClick={() => onChange(page - 1)} aria-label="이전 페이지">‹</button>
      {pages.map((number) => (
        <button key={number} type="button" className="page-btn num" aria-current={number === page ? 'page' : undefined}
                onClick={() => onChange(number)}>
          {number + 1}
        </button>
      ))}
      <button type="button" className="page-btn" disabled={page + 1 >= totalPages} onClick={() => onChange(page + 1)} aria-label="다음 페이지">›</button>
    </nav>
  )
}

function ComplaintDetail({ complaint, onOpen }) {
  const classified = complaint.status === 'CLASSIFIED'
  const statusClass = { CLASSIFIED: 'good', FAILED: 'failed' }[complaint.status] ?? ''
  return (
    <div className="detail-body fade-in">
      <div>
        <div className="detail-meta num">민원 #{complaint.id} · {formatDateTime(complaint.createdAt)}</div>
        <h2 className="detail-title">{complaint.title}</h2>
      </div>
      <p className="detail-content">{complaint.content}</p>
      <div className="facts">
        <div className="fact">
          <div className="fact-label">분류</div>
          <div className="fact-value">{classified ? complaint.category : '-'}</div>
        </div>
        <div className="fact">
          <div className="fact-label">신뢰도</div>
          <div className="fact-value num">{classified ? formatPercent(complaint.confidence) : '-'}</div>
        </div>
        <div className="fact">
          <div className="fact-label">상태</div>
          <div className={`fact-value ${statusClass}`}>{STATUS_LABELS[complaint.status]}</div>
        </div>
      </div>
      {classified && (
        <div className="model-line">
          모델 {complaint.modelVersion}
          {confidenceLevel(complaint.confidence) === 'low' && ' · 신뢰도가 낮아 담당자 확인이 필요합니다'}
        </div>
      )}
      {/* 민원이 바뀌면 key로 새로 만든다. 이전 민원의 유사 민원이 잠깐이라도 보이지 않게 한다. */}
      <SimilarComplaints key={complaint.id} complaintId={complaint.id} onOpen={onOpen} />
    </div>
  )
}

// 유사 민원은 가장 최근 군집 분석(대시보드의 분석 실행)에서 같은 묶음에 든 비슷한 민원이다.
function SimilarComplaints({ complaintId, onOpen }) {
  return (
    <div className="similar-block">
      <SimilarBody complaintId={complaintId} onOpen={onOpen} />
    </div>
  )
}

function SimilarBody({ complaintId, onOpen }) {
  const [state, setState] = useState({ loading: true })

  useEffect(() => {
    // 응답이 오기 전에 다른 민원을 열면 이 컴포넌트가 사라지므로(key), 늦게 온 응답은 버린다.
    let ignore = false
    api(`/analysis/similar/${complaintId}`)
      .then((data) => { if (!ignore) setState({ data }) })
      .catch((error) => { if (!ignore) setState({ error }) })
    return () => { ignore = true }
  }, [complaintId])

  if (state.loading) {
    return <p className="similar-note">유사 민원을 찾는 중...</p>
  }
  if (state.error) {
    return state.error.code === 'ANALYSIS_NOT_FOUND'
      ? <p className="similar-note">유사 민원: 아직 분석 결과가 없습니다. 대시보드에서 분석 실행을 눌러 주세요.</p>
      : <p className="similar-note error">{state.error.displayMessage ?? state.error.message}</p>
  }
  const { data } = state
  if (!data.analyzed) {
    // 분석에 없던 민원: 분석 뒤에 등록됐거나(REGISTERED_AFTER), 분석에 쓴 최근 민원보다 오래됐다(OUT_OF_RANGE).
    // 이유가 없거나 모르는 값이면 REGISTERED_AFTER로 본다.
    const analyzedAt = formatDateTime(data.analyzedAt)
    return (
      <p className="similar-note">
        {data.notAnalyzedReason === 'OUT_OF_RANGE'
          ? `유사 민원: 마지막 분석(${analyzedAt})에 쓴 최근 민원보다 오래된 민원이라 찾지 않았습니다.`
          : `유사 민원: 마지막 분석(${analyzedAt}) 뒤에 등록된 민원이라 아직 찾지 않았습니다.`}
      </p>
    )
  }
  if (data.cluster == null) {
    // 분석에는 들어 있었지만 다른 민원과 겹치는 명사가 없어 어느 묶음에도 들지 못한 민원
    return <p className="similar-note">유사 민원: 다른 민원과 겹치는 단어가 없어 묶음에 들지 않았습니다.</p>
  }
  if (data.similar.length === 0) {
    return <p className="similar-note">유사 민원: 같은 묶음에서 비슷한 민원을 찾지 못했습니다.</p>
  }
  return (
    <>
      <div className="similar-head">
        <h3>비슷한 민원 {data.similar.length}건</h3>
        <span className="card-meta">같은 묶음에서 유사도 순</span>
      </div>
      <ul className="similar-list">
        {data.similar.map((item, index) => (
          <li key={item.id} className="fade-in" style={delay(index * 50)}>
            <button type="button" className="similar-item" onClick={() => onOpen(item.id)}>
              <span className="similar-title">{item.title}</span>
              {/* 분야가 없으면 목록의 상태와 같은 말(접수·분류실패)을 쓴다 */}
              <span className="pill pill-outline">{item.category ?? STATUS_LABELS[item.status] ?? '-'}</span>
              <span className="similar-sim num">유사도 {item.similarity.toFixed(2)}</span>
            </button>
          </li>
        ))}
      </ul>
    </>
  )
}
