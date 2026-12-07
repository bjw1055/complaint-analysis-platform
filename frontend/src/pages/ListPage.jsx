import { useEffect, useRef, useState } from 'react'
import { api } from '../api.js'
import { STATUS_LABELS, formatDateTime } from '../format.js'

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

  return (
    <section className="card">
      <form className="toolbar" onSubmit={search}>
        <select value={category} onChange={(e) => changeCategory(e.target.value)} aria-label="분야">
          <option value="">분야: 전체</option>
          {categories.map((name) => <option key={name} value={name}>{name}</option>)}
        </select>
        <input className="search" value={keywordInput} onChange={(e) => setKeywordInput(e.target.value)}
               placeholder="검색어 (제목·내용)" maxLength={100} />
        <button className="secondary">검색</button>
      </form>
      {error && <p className="error">{error}</p>}
      {data && <p className="list-count">전체 {data.totalElements.toLocaleString()}건</p>}
      <table className="complaint-table">
        <thead>
          <tr>
            <th>제목</th>
            <th className="col-category">분야</th>
            <th className="col-status">상태</th>
            <th className="col-date">등록일</th>
          </tr>
        </thead>
        <tbody>
          {data?.content.map((item) => (
            <tr key={item.id} className={selected?.id === item.id ? 'selected' : ''} onClick={() => openDetail(item.id)}>
              <td className="title-cell">{item.title}</td>
              <td className={item.category ? 'category' : 'muted'}>{item.category ?? '-'}</td>
              <td><span className={`status status-${item.status.toLowerCase()}`}>{STATUS_LABELS[item.status]}</span></td>
              <td className="muted">{formatDateTime(item.createdAt).slice(0, 10)}</td>
            </tr>
          ))}
          {data && data.content.length === 0 && (
            <tr><td colSpan={4} className="empty">조건에 맞는 민원이 없습니다.</td></tr>
          )}
        </tbody>
      </table>
      {data && data.totalPages > 1 && (
        <div className="pagination">
          <button className="secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>이전</button>
          <span>{page + 1} / {data.totalPages}</span>
          <button className="secondary" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>다음</button>
        </div>
      )}
      {detailError && <p className="error">{detailError}</p>}
      {selected && <ComplaintDetail complaint={selected} onOpen={openDetail} />}
    </section>
  )
}

function ComplaintDetail({ complaint, onOpen }) {
  const classified = complaint.status === 'CLASSIFIED'
  return (
    <div className="detail">
      <h3>상세: {complaint.title}</h3>
      <p className="detail-meta">
        {classified
          ? <>분류: <strong>{complaint.category}</strong> · 신뢰도 {complaint.confidence.toFixed(2)} · 모델 {complaint.modelVersion}</>
          : <>분류: -</>}
      </p>
      <p className="detail-meta">상태: {STATUS_LABELS[complaint.status]} · {formatDateTime(complaint.createdAt)}</p>
      <p className="detail-content">{complaint.content}</p>
      {/* 민원이 바뀌면 key로 새로 만든다. 이전 민원의 유사 민원과 펼침 상태가 잠깐이라도 보이지 않게 한다. */}
      <SimilarComplaints key={complaint.id} complaintId={complaint.id} onOpen={onOpen} />
    </div>
  )
}

// 유사 민원은 가장 최근 군집 분석(대시보드의 분석 실행)에서 같은 묶음에 든 비슷한 민원이다.
function SimilarComplaints({ complaintId, onOpen }) {
  const [state, setState] = useState({ loading: true })
  const [open, setOpen] = useState(false)

  useEffect(() => {
    // 응답이 오기 전에 다른 민원을 열면 이 컴포넌트가 사라지므로(key), 늦게 온 응답은 버린다.
    let ignore = false
    api(`/analysis/similar/${complaintId}`)
      .then((data) => { if (!ignore) setState({ data }) })
      .catch((error) => { if (!ignore) setState({ error }) })
    return () => { ignore = true }
  }, [complaintId])

  if (state.loading) {
    return <p className="similar muted">유사 민원을 찾는 중...</p>
  }
  if (state.error) {
    return state.error.code === 'ANALYSIS_NOT_FOUND'
      ? <p className="similar muted">유사 민원: 아직 분석 결과가 없습니다. 대시보드에서 분석 실행을 눌러 주세요.</p>
      : <p className="similar error">{state.error.displayMessage ?? state.error.message}</p>
  }
  const { data } = state
  if (!data.analyzed) {
    // 분석에 없던 민원: 분석 뒤에 등록됐거나(REGISTERED_AFTER), 분석에 쓴 최근 민원보다 오래됐다(OUT_OF_RANGE).
    // 이유가 없거나 모르는 값이면 REGISTERED_AFTER로 본다.
    const analyzedAt = formatDateTime(data.analyzedAt)
    return (
      <p className="similar muted">
        {data.notAnalyzedReason === 'OUT_OF_RANGE'
          ? `유사 민원: 마지막 분석(${analyzedAt})에 쓴 최근 민원보다 오래된 민원이라 찾지 않았습니다.`
          : `유사 민원: 마지막 분석(${analyzedAt}) 뒤에 등록된 민원이라 아직 찾지 않았습니다.`}
      </p>
    )
  }
  if (data.cluster == null) {
    // 분석에는 들어 있었지만 다른 민원과 겹치는 명사가 없어 어느 묶음에도 들지 못한 민원
    return <p className="similar muted">유사 민원: 다른 민원과 겹치는 단어가 없어 묶음에 들지 않았습니다.</p>
  }
  if (data.similar.length === 0) {
    return <p className="similar muted">유사 민원: 같은 묶음에서 비슷한 민원을 찾지 못했습니다.</p>
  }
  return (
    <div className="similar">
      <button type="button" className="link-button" onClick={() => setOpen(!open)} aria-expanded={open}>
        유사 민원 {data.similar.length}건 {open ? '접기' : '보기'} ›
      </button>
      {open && (
        <ul className="similar-list">
          {data.similar.map((item) => (
            <li key={item.id}>
              <button type="button" className="similar-item" onClick={() => onOpen(item.id)}>
                <span className="similar-title">{item.title}</span>
                {/* 분야가 없으면 목록의 상태와 같은 말(접수·분류실패)을 쓴다 */}
                <span className="muted small">
                  {item.category ?? STATUS_LABELS[item.status] ?? '-'} · 유사도 {item.similarity.toFixed(2)}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
