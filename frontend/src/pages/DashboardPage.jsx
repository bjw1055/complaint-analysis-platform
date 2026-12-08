import { useEffect, useRef, useState } from 'react'
import { api } from '../api.js'
import { formatDateTime, formatPercent } from '../format.js'
import { ChevronDownIcon, RefreshIcon } from '../icons.jsx'

// 분석 실행 후 작업이 끝났는지 다시 묻는 간격과, 기다리는 최대 시간
const POLL_INTERVAL_MS = 1000
const POLL_TIMEOUT_MS = 90_000
const ANALYSIS_TYPES = ['TOPIC', 'CLUSTER']
const ANALYSIS_LABELS = { TOPIC: '토픽 분석', CLUSTER: '군집 분석' }

function errorText(err) {
  return err.displayMessage ?? err.message
}

/** 이 종류에서 가장 최근에 끝난 분석. 아직 없으면(404 ANALYSIS_NOT_FOUND) null */
async function fetchLatest(type) {
  try {
    return await api('/analysis/latest', { params: { type } })
  } catch (err) {
    if (err.code === 'ANALYSIS_NOT_FOUND') {
      return null
    }
    throw err
  }
}

/** 결과 불러오기 하나(Promise.allSettled의 결과)를 카드에 반영한다. 실패하면 이전 결과는 그대로 두고 이유만 남긴다. */
function applyLatest(outcome, setJob, setLoadError) {
  if (outcome.status === 'fulfilled') {
    setJob(outcome.value)
    setLoadError('')
  } else {
    setLoadError(errorText(outcome.reason))
  }
}

export default function DashboardPage() {
  const [stats, setStats] = useState(null)
  const [error, setError] = useState('')
  // 가장 최근에 끝난 분석 작업 (GET /api/analysis/latest). undefined: 불러오는 중, null: 아직 없음
  const [topicJob, setTopicJob] = useState(undefined)
  const [clusterJob, setClusterJob] = useState(undefined)
  // 최근 결과를 불러오지 못한 이유 (카드마다 따로). 불러오면 지운다.
  const [topicLoadError, setTopicLoadError] = useState('')
  const [clusterLoadError, setClusterLoadError] = useState('')
  const [running, setRunning] = useState(false)
  const [analysisMessage, setAnalysisMessage] = useState({ text: '', failed: false })
  // 화면을 떠나면 분석 상태 확인(폴링)을 멈춘다.
  const mounted = useRef(false)
  // 결과 불러오기가 겹치면(화면을 연 직후와 분석이 끝난 뒤) 마지막 요청의 응답만 쓴다.
  // 늦게 온 이전 결과가 새 결과를 덮어쓰지 않게 하기 위해서다.
  const latestRequest = useRef(0)

  useEffect(() => {
    mounted.current = true
    api('/dashboard/stats').then(setStats).catch((err) => setError(errorText(err)))
    loadLatest()
    return () => {
      mounted.current = false
    }
  }, [])

  // 두 결과를 따로 불러와 카드마다 따로 반영한다. 한쪽을 불러오지 못하면 그 카드만 이전 결과를 두고 이유를 보여 준다.
  // 실패를 '결과 없음'(null)으로 바꾸지 않는다. 결과가 있는데 없다고 보이게 되기 때문이다.
  async function loadLatest() {
    const request = ++latestRequest.current
    const [topic, cluster] = await Promise.allSettled([fetchLatest('TOPIC'), fetchLatest('CLUSTER')])
    if (!mounted.current || request !== latestRequest.current) {
      return
    }
    applyLatest(topic, setTopicJob, setTopicLoadError)
    applyLatest(cluster, setClusterJob, setClusterLoadError)
  }

  /**
   * 작업이 DONE 또는 FAILED가 될 때까지 기다린다.
   * 화면을 떠났으면(로그아웃 포함) 더 묻지 않고 null을 돌려준다. 요청을 보내기 전마다 확인해서,
   * 떠난 뒤에 토큰 없는 요청이 나가지 않게 한다.
   */
  async function waitForJob(jobId) {
    const deadline = Date.now() + POLL_TIMEOUT_MS
    for (;;) {
      if (!mounted.current) {
        return null
      }
      const job = await api(`/analysis/${jobId}`)
      if (job.status === 'DONE' || job.status === 'FAILED') {
        return job
      }
      if (Date.now() > deadline) {
        throw new Error('분석이 오래 걸리고 있습니다. 잠시 뒤 새로고침해 주세요.')
      }
      await new Promise((resolve) => setTimeout(resolve, POLL_INTERVAL_MS))
    }
  }

  /** 분석 한 종류를 요청하고 끝날 때까지 기다린다. */
  async function runJob(type) {
    const created = await api('/analysis', { method: 'POST', body: { type } })
    return waitForJob(created.jobId)
  }

  // 토픽(LDA)과 군집(KMeans)을 함께 요청한다. backend는 작업을 PENDING으로 저장하고 바로 jobId를 돌려주며,
  // 같은 종류의 분석이 이미 돌고 있으면 그 작업의 jobId를 돌려준다.
  // 두 종류를 따로 기다린다. 한쪽의 요청이나 상태 확인이 실패해도 다른 쪽은 끝까지 기다리고,
  // 끝나면 성공·실패와 관계없이 최근 결과를 다시 불러와서 끝난 분석은 화면에 보이게 한다.
  async function runAnalysis() {
    setRunning(true)
    setAnalysisMessage({ text: '', failed: false })
    try {
      const outcomes = await Promise.allSettled(ANALYSIS_TYPES.map(runJob))
      if (!mounted.current) {
        return
      }
      const problems = outcomes.flatMap((outcome, index) => {
        const label = ANALYSIS_LABELS[ANALYSIS_TYPES[index]]
        if (outcome.status === 'rejected') {
          return [`${label}: ${errorText(outcome.reason)}`]
        }
        return outcome.value?.status === 'FAILED' ? [`${label} 실패: ${outcome.value.message}`] : []
      })
      setAnalysisMessage(problems.length
        ? { text: problems.join(' '), failed: true }
        : { text: '분석이 끝났습니다.', failed: false })
      await loadLatest()
    } finally {
      if (mounted.current) {
        setRunning(false)
      }
    }
  }

  const now = new Date()
  const header = (
    <header className="page-head rise">
      <div>
        <div className="eyebrow">{now.getFullYear()}년 {now.getMonth() + 1}월</div>
        <h1 className="page-title">대시보드</h1>
      </div>
      <div className="head-actions">
        {lastFinishedAt(topicJob, clusterJob) && (
          <span className="card-meta num">마지막 분석 {formatDateTime(lastFinishedAt(topicJob, clusterJob))}</span>
        )}
        <button type="button" className="btn btn-primary" onClick={runAnalysis} disabled={running} aria-busy={running}>
          <RefreshIcon spinning={running} />
          {running ? '분석 중…' : topicJob || clusterJob ? '분석 다시 실행' : '분석 실행'}
        </button>
      </div>
    </header>
  )

  if (error) {
    return <>{header}<p className="message error">{error}</p></>
  }
  if (!stats) {
    return <>{header}<p className="message">불러오는 중...</p></>
  }

  // categoryCounts는 건수가 많은 순서로 온다.
  const top = stats.categoryCounts[0]
  const clusterResult = clusterJob?.result

  return (
    <>
      {header}
      {running && <p className="message" role="status">최근 민원으로 토픽과 유사 민원 묶음을 계산하고 있습니다.</p>}
      {analysisMessage.text && (
        <p className={`message ${analysisMessage.failed ? 'error' : ''}`} role="status">{analysisMessage.text}</p>
      )}
      <section className="tiles" aria-label="요약">
        <div className="tile rise" style={delay(0)}>
          <div className="tile-label">이번 달 민원</div>
          <div className="tile-value num">{stats.thisMonthCount.toLocaleString()}<span className="tile-unit">건</span></div>
          <div className="tile-note num">{now.getMonth() + 1}월 1일부터 · 전체 {stats.totalCount.toLocaleString()}건</div>
        </div>
        <div className="tile rise" style={delay(70)}>
          <div className="tile-label">분류 완료율</div>
          <div className="tile-value num">{Math.round(stats.classificationRate * 100)}<span className="tile-unit">%</span></div>
          <div className="track"><div className="fill fill-good" style={{ width: formatPercent(stats.classificationRate), ...delay(300) }} /></div>
          <div className="tile-note num">{stats.totalCount.toLocaleString()}건 중 {stats.classifiedCount.toLocaleString()}건 분류</div>
        </div>
        <div className="tile rise" style={delay(140)}>
          <div className="tile-label">최다 분야</div>
          <div className={`tile-value ${top && top.category.length > 5 ? 'compact' : ''}`}>{top ? top.category : '-'}</div>
          <div className="tile-note num">
            {top ? `${top.count.toLocaleString()}건 · 분류된 민원의 ${formatPercent(top.count / stats.classifiedCount)}` : '아직 분류된 민원이 없습니다'}
          </div>
        </div>
        <div className="tile rise" style={delay(210)}>
          <div className="tile-label">반복 이슈 묶음</div>
          <div className="tile-value num">{clusterResult ? <>{clusterResult.k}<span className="tile-unit">개</span></> : '-'}</div>
          <div className="tile-note num">
            {clusterResult
              ? `실루엣 ${clusterResult.silhouette.toFixed(2)}${clusterJob.params.k == null ? ' · 자동 선택' : ''}`
              : '분석을 실행하면 표시됩니다'}
          </div>
        </div>
      </section>
      <CategorySection counts={stats.categoryCounts} classifiedCount={stats.classifiedCount} />
      <div className="two-col">
        <TopicCard job={topicJob} loadError={topicLoadError} />
        <ClusterCard job={clusterJob} loadError={clusterLoadError} />
      </div>
    </>
  )
}

/** 애니메이션 지연 (styles.css의 --delay) */
function delay(ms) {
  return { '--delay': `${ms}ms` }
}

/** 두 분석 중 더 늦게 끝난 시각. 둘 다 없으면 null */
function lastFinishedAt(...jobs) {
  const times = jobs.map((job) => job?.finishedAt).filter(Boolean).sort()
  return times.length ? times[times.length - 1] : null
}

// 분야별 막대는 처음에 상위 몇 개만 보여 주고, 요약 카드는 분야가 충분히 많을 때만 보여 준다
// (분야가 3개 이하면 '상위 3개 분야 = 100%'라 의미가 없다).
const RANK_PREVIEW = 8
const SUMMARY_MIN_CATEGORIES = 4
const FEW_LIMIT = 5

function CategorySection({ counts, classifiedCount }) {
  const [expanded, setExpanded] = useState(false)
  const max = Math.max(1, ...counts.map((item) => item.count))
  const shown = expanded ? counts : counts.slice(0, RANK_PREVIEW)
  const share = (count) => (classifiedCount ? count / classifiedCount : 0)
  const top3 = counts.slice(0, 3)
  const top3Count = top3.reduce((sum, item) => sum + item.count, 0)
  const few = counts.filter((item) => item.count <= FEW_LIMIT)
  const showSummary = counts.length >= SUMMARY_MIN_CATEGORIES

  return (
    <section className="card rise" style={delay(260)}>
      <div className="card-head">
        <h2 className="card-title">분야별 민원</h2>
        <span className="card-meta num">BiLSTM 분류 · 분야 {counts.length}개 · 분류된 민원 {classifiedCount.toLocaleString()}건</span>
      </div>
      {counts.length === 0 ? (
        <p className="card-foot">아직 분류된 민원이 없습니다.</p>
      ) : (
        <div className="cat-layout">
          {showSummary && (
            <div className="cat-summary">
              <div className="summary-box accent">
                <div className="summary-label">상위 3개 분야가 차지하는 비율</div>
                <div className="summary-value num">{formatPercent(share(top3Count))}</div>
                <div className="track"><div className="fill" style={{ width: formatPercent(share(top3Count)), ...delay(420) }} /></div>
                <div className="summary-text num">{top3.map((item) => item.category).join(' · ')} · {top3Count.toLocaleString()}건</div>
              </div>
              {few.length > 0 && (
                <div className="summary-box">
                  <div className="summary-label">{FEW_LIMIT}건 이하인 분야</div>
                  <div className="summary-value num">{few.length}<span className="tile-unit">개</span></div>
                  <div className="chip-row">
                    {few.map((item) => (
                      <span key={item.category} className="pill pill-outline num">{item.category} {item.count}</span>
                    ))}
                  </div>
                  <div className="summary-note">건수가 적은 분야입니다. 분류가 맞는지 민원 목록에서 확인해 보세요.</div>
                </div>
              )}
            </div>
          )}
          <div className="cat-ranks">
            <ol className="rank-list">
              {shown.map((item, index) => (
                <li key={item.category} className="rank-row fade-in" style={delay(380 + (index % RANK_PREVIEW) * 45)}
                    title={`${item.category}: ${item.count.toLocaleString()}건`}>
                  <span className={`rank-badge num ${index < 3 ? 'top' : ''}`}>{index + 1}</span>
                  <span className="rank-name">{item.category}</span>
                  <div className="track">
                    <div className="fill" style={{
                      width: `${Math.max((item.count / max) * 100, item.count ? 1.5 : 0)}%`,
                      ...delay(440 + (index % RANK_PREVIEW) * 45),
                    }} />
                  </div>
                  <span className="rank-count num">{item.count.toLocaleString()}건</span>
                  <span className="rank-share num">{formatPercent(share(item.count))}</span>
                </li>
              ))}
            </ol>
            {counts.length > RANK_PREVIEW && (
              <button type="button" className="btn btn-ghost more-button" aria-expanded={expanded} onClick={() => setExpanded(!expanded)}>
                {expanded ? `상위 ${RANK_PREVIEW}개만 보기` : `나머지 ${counts.length - RANK_PREVIEW}개 분야 보기`}
                <ChevronDownIcon />
              </button>
            )}
          </div>
        </div>
      )}
    </section>
  )
}

/**
 * 최근 결과를 불러오지 못했을 때 그 카드에 보여 줄 문장.
 * 이전에 받은 결과가 있으면 그 결과는 그대로 보여 주고 이 문장을 아래에 덧붙인다.
 */
function LoadError({ message, hasPrevious }) {
  return (
    <p className="message error" style={{ marginTop: 12 }}>
      {hasPrevious ? '최근 분석 결과를 다시 불러오지 못해 이전 결과를 보여 줍니다. ' : '분석 결과를 불러오지 못했습니다. '}
      {message}
    </p>
  )
}

/** 분석 결과가 아직 없거나 불러오는 중일 때의 문장. 보여 줄 결과가 있으면 null */
function pendingText(job, loadError, emptyText) {
  if (!job && loadError) {
    // 결과가 있는지 모르므로 '불러오는 중'이나 '결과 없음' 대신 이유만 보여 준다
    return <LoadError message={loadError} hasPrevious={false} />
  }
  if (job === undefined) {
    return <p className="card-foot">불러오는 중...</p>
  }
  if (job === null) {
    return <p className="card-foot">{emptyText}</p>
  }
  return null
}

function TopicCard({ job, loadError }) {
  const pending = pendingText(job, loadError, '아직 분석 결과가 없습니다. 분석 실행을 누르면 최근 민원으로 토픽을 뽑습니다.')
  // complaintCount는 분석에 보낸 민원 수, documents는 그중 단어가 남아 실제로 분석된 민원 수다.
  // 토픽 건수를 더하면 documents가 된다.
  const result = pending ? null : job.result
  const topics = result ? [...result.topics].sort((a, b) => b.count - a.count) : []
  const max = Math.max(1, ...topics.map((topic) => topic.count))
  return (
    <section className="card rise" style={delay(360)}>
      <div className="card-head">
        <h2 className="card-title">주요 토픽 <small>LDA</small></h2>
        {result && (
          <span className="card-meta num">민원 {result.complaintCount.toLocaleString()}건 중 {result.documents.toLocaleString()}건 분석</span>
        )}
      </div>
      {pending ?? (
        <>
          <ol className="topic-list">
            {/* 토픽마다 비중이 큰 단어 두 개를 이름처럼 보여 주고, 다음 단어들을 아래에 적는다. */}
            {topics.map((topic, index) => (
              <li className="topic-row" key={topic.topic} title={topic.keywords.join(', ')}>
                <span className="topic-rank num">{String(index + 1).padStart(2, '0')}</span>
                <div style={{ minWidth: 0 }}>
                  <div className="topic-name">{topic.keywords.slice(0, 2).join(' · ')}</div>
                  <div className="topic-rest">{topic.keywords.slice(2, 5).join(', ')}</div>
                </div>
                <div className="bar-with-value">
                  <div className="track"><div className="fill" style={{ width: `${(topic.count / max) * 100}%`, ...delay(560 + index * 60) }} /></div>
                  <span className="value num">{topic.count}건</span>
                </div>
              </li>
            ))}
          </ol>
          <p className="card-foot num">{formatDateTime(job.finishedAt)} 분석 · 건수는 그 토픽의 비중이 가장 큰 민원 수</p>
        </>
      )}
      {job && loadError && <LoadError message={loadError} hasPrevious />}
    </section>
  )
}

function ClusterCard({ job, loadError }) {
  const pending = pendingText(job, loadError, '아직 분석 결과가 없습니다. 분석 실행을 누르면 토픽과 함께 계산합니다.')
  // documents는 다른 민원과 겹치는 단어가 있어 묶음에 든 민원 수다. 막대의 건수를 더하면 documents가 된다.
  const result = pending ? null : job.result
  const clusters = result ? [...result.clusters].sort((a, b) => b.count - a.count) : []
  const max = Math.max(1, ...clusters.map((cluster) => cluster.count))
  return (
    <section className="card rise" style={delay(440)}>
      <div className="card-head">
        <h2 className="card-title">유사 민원 묶음 <small>KMeans</small></h2>
        {result && (
          <span className="card-meta num">{result.documents.toLocaleString()}건 · {result.k}개 묶음</span>
        )}
      </div>
      {pending ?? (
        <>
          <div className="cluster-list">
            {clusters.map((cluster, index) => (
              <div className="cluster-row" key={cluster.cluster} title={cluster.keywords.join(', ')}>
                <span className="cluster-label">{cluster.keywords.slice(0, 3).join(' · ')}</span>
                <div className="track">
                  <div className="fill fill-cluster" style={{ width: `${(cluster.count / max) * 100}%`, ...delay(640 + index * 50) }} />
                </div>
                <span className="cluster-count num">{cluster.count.toLocaleString()}건</span>
              </div>
            ))}
          </div>
          <p className="card-foot num">
            민원 {result.complaintCount.toLocaleString()}건 중 {result.documents.toLocaleString()}건을 {result.k}개 묶음으로 나눔
            {job.params.k == null ? ' (실루엣 점수로 자동 선택)' : ''} · 실루엣 계수 {result.silhouette.toFixed(2)}
            {' '}· {formatDateTime(job.finishedAt)} 분석. 같은 묶음의 비슷한 민원은 <a href="#list">민원 목록</a>의 상세에서 볼 수 있습니다.
          </p>
        </>
      )}
      {job && loadError && <LoadError message={loadError} hasPrevious />}
    </section>
  )
}
