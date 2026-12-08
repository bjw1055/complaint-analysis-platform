import { useState } from 'react'
import { api } from '../api.js'
import { confidenceLevel, formatPercent } from '../format.js'
import { AlertIcon, CheckIcon, ShieldIcon, SpinnerIcon } from '../icons.jsx'

const TITLE_MAX = 200
const CONTENT_MAX = 5000

/** 애니메이션 지연 (styles.css의 --delay) */
function delay(ms) {
  return { '--delay': `${ms}ms` }
}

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
    <>
      <header className="page-head rise">
        <div>
          <h1 className="page-title">민원 등록</h1>
          <p className="page-sub">내용을 적으면 AI가 담당 분야를 바로 분류합니다.</p>
        </div>
      </header>

      <div className="register-layout">
        <form onSubmit={submit} className="card register-form rise" style={delay(60)}>
          <label className="form-label">
            제목
            <input className="input" value={title} onChange={(e) => onDraftChange({ title: e.target.value, content })}
                   maxLength={TITLE_MAX} placeholder="예: 주민등록등본 발급 방법" required />
          </label>
          <label className="form-label">
            내용
            <textarea className="input" value={content} onChange={(e) => onDraftChange({ title, content: e.target.value })}
                      maxLength={CONTENT_MAX} rows={9} placeholder="언제, 어디서, 무엇이 불편했는지 적어 주세요." required />
            <span className="char-count num">{content.length.toLocaleString()} / {CONTENT_MAX.toLocaleString()}자</span>
          </label>
          <div className="mask-hint">
            <ShieldIcon />
            <div>
              <strong>개인정보는 자동으로 가려서 저장합니다.</strong><br />
              <span className="num">휴대전화 010-1234-5678 → 010-****-**** · 주민번호 900101-1234567 → 900101-*******</span>
            </div>
          </div>
          {error && <p className="message error">{error}</p>}
          <div className="form-foot">
            <span>분류 서버가 응답하지 않아도 민원은 접수됩니다.</span>
            <button className="btn btn-primary btn-lg" disabled={busy} aria-busy={busy}>
              {busy && <SpinnerIcon />}
              {busy ? '분류 중…' : '등록하고 분류하기'}
            </button>
          </div>
        </form>

        <section className={`result-col ${busy ? 'busy' : ''}`} aria-label="분류 결과" aria-live="polite">
          {/* 새 결과마다 key를 바꿔 등장 애니메이션이 다시 나오게 한다 */}
          {result
            ? <ClassificationResult key={result.id} complaint={result} />
            : (
              <div className="card result-empty rise" style={delay(160)}>
                {busy ? '분류하는 중입니다…' : '등록하면 여기에 분류 결과가 나옵니다.'}
              </div>
            )}
          <ol className="steps rise" style={delay(240)} aria-label="처리 과정">
            <li><span className="step-num num">1</span>개인정보를 가리고 저장 · 상태 접수</li>
            <li><span className="step-num num">2</span>BiLSTM 모델이 제목과 내용으로 분야 분류</li>
            <li><span className="step-num num">3</span>결과 저장 · 상태 분류완료 (실패해도 접수는 유지)</li>
          </ol>
        </section>
      </div>
    </>
  )
}

function ClassificationResult({ complaint }) {
  const classified = complaint.status === 'CLASSIFIED'
  const level = classified ? confidenceLevel(complaint.confidence) : null
  return (
    <div className="card pop">
      {classified ? (
        <>
          <div className="result-status"><CheckIcon />접수 완료 · 민원 #{complaint.id}</div>
          <div className="result-label">담당 분야</div>
          <div className="result-category">
            <strong>{complaint.category}</strong>
            {level === 'low' && <span className="pill pill-warn">확인 필요</span>}
          </div>
          <div className="result-conf">
            <span className="muted">신뢰도</span>
            <span className="num" style={{ fontWeight: 700 }}>{formatPercent(complaint.confidence)}</span>
          </div>
          <div className="track">
            <div className={`fill fill-${level}`} style={{ width: formatPercent(complaint.confidence), ...delay(300) }} />
          </div>
        </>
      ) : (
        <>
          <div className="result-status failed"><AlertIcon />접수 완료 · 민원 #{complaint.id} · 분류 실패</div>
          <p className="result-failed-text">
            분류 서버가 응답하지 않아 분야를 정하지 못했습니다. 민원은 정상 접수되었습니다.
          </p>
        </>
      )}
      <dl className="saved-text">
        <dt>제목</dt>
        <dd>{complaint.title}</dd>
        <dt>내용</dt>
        <dd>{complaint.content}</dd>
        {classified && (
          <>
            <dt>모델</dt>
            <dd className="num">{complaint.modelVersion}</dd>
          </>
        )}
      </dl>
      <p className="card-foot">저장된 그대로 보여 줍니다. <a href="#list">민원 목록에서 보기 →</a></p>
    </div>
  )
}
