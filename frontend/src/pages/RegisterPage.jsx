import { useState } from 'react'
import { api } from '../api.js'
import { formatPercent } from '../format.js'

// 제목·내용(draft)은 App이 들고 있다. 로그인이 만료돼 이 화면이 사라져도 다시 로그인하면 이어서 쓸 수 있다.
export default function RegisterPage({ draft, onDraftChange }) {
  const { title, content } = draft
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event) {
    event.preventDefault()
    setError('')
    setBusy(true)
    setResult(null)
    try {
      const saved = await api('/complaints', { method: 'POST', body: { title, content } })
      setResult(saved)
      onDraftChange({ title: '', content: '' })
    } catch (err) {
      setError(err.displayMessage ?? err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card">
      <form onSubmit={submit} className="register-form">
        <label>
          제목
          <input value={title} onChange={(e) => onDraftChange({ title: e.target.value, content })} maxLength={200}
                 placeholder="예: 주민등록등본 발급 방법" required />
        </label>
        <label>
          내용
          <textarea value={content} onChange={(e) => onDraftChange({ title, content: e.target.value })} maxLength={5000} rows={7}
                    placeholder="민원 내용을 입력하세요" required />
        </label>
        <p className="hint">※ 전화번호·주민번호는 자동 마스킹 후 저장</p>
        {error && <p className="error">{error}</p>}
        <button className="primary" disabled={busy}>{busy ? '분류 중...' : '등록하기'}</button>
      </form>
      {result && <ClassificationResult complaint={result} />}
    </section>
  )
}

function ClassificationResult({ complaint }) {
  const classified = complaint.status === 'CLASSIFIED'
  return (
    <div className={`result ${classified ? '' : 'result-failed'}`}>
      {classified ? (
        <div className="result-main">
          분류 결과: <strong>{complaint.category}</strong> (신뢰도 {formatPercent(complaint.confidence)})
        </div>
      ) : (
        <div className="result-main">
          <strong>분류 실패</strong>: 분류 서버가 응답하지 않아 분야를 정하지 못했습니다. 민원은 정상 접수되었습니다.
        </div>
      )}
      <div className="result-meta">
        민원 번호 {complaint.id}{classified && ` · 모델 ${complaint.modelVersion}`}
      </div>
      <dl className="saved-text">
        <dt>저장된 제목</dt>
        <dd>{complaint.title}</dd>
        <dt>저장된 내용</dt>
        <dd>{complaint.content}</dd>
      </dl>
    </div>
  )
}
