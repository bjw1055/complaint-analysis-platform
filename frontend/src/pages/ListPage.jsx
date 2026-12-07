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
      if (lastDetailId.current === id) setSelected(detail)
    } catch (err) {
      if (lastDetailId.current === id) setError(err.displayMessage ?? err.message)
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
      {selected && <ComplaintDetail complaint={selected} />}
    </section>
  )
}

function ComplaintDetail({ complaint }) {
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
    </div>
  )
}
