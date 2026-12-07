import { useEffect, useRef, useState } from 'react'
import { api } from '../api.js'
import { formatDateTime, formatPercent } from '../format.js'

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

  if (error) {
    return <section className="card"><p className="error">{error}</p></section>
  }
  if (!stats) {
    return <section className="card"><p className="muted">불러오는 중...</p></section>
  }

  // categoryCounts는 건수가 많은 순서로 온다.
  const max = Math.max(1, ...stats.categoryCounts.map((item) => item.count))
  const top = stats.categoryCounts[0]

  return (
    <>
      <div className="tiles">
        <div className="tile">
          <div className="tile-label">이번 달 민원</div>
          <div className="tile-value">{stats.thisMonthCount.toLocaleString()}</div>
        </div>
        <div className="tile">
          <div className="tile-label">분류 완료율</div>
          <div className="tile-value">{formatPercent(stats.classificationRate)}</div>
        </div>
        <div className="tile">
          <div className="tile-label">최다 분야</div>
          <div className="tile-value">{top ? top.category : '-'}</div>
        </div>
      </div>
      <section className="card">
        <h3 className="section-title">분야별 민원 건수</h3>
        {stats.categoryCounts.length === 0 && <p className="muted">아직 분류된 민원이 없습니다.</p>}
        <div className="bars">
          {stats.categoryCounts.map((item, index) => (
            <div className="bar-row" key={item.category} title={`${item.category}: ${item.count}건`}>
              <span className="bar-label">{item.category}</span>
              <div className="bar-track">
                <div className={`bar ${index === 0 ? 'bar-top' : ''}`} style={{ width: `${(item.count / max) * 100}%` }} />
              </div>
              <span className="bar-value">{item.count.toLocaleString()}건</span>
            </div>
          ))}
        </div>
        <p className="muted small">
          전체 {stats.totalCount.toLocaleString()}건 중 분류 완료 {stats.classifiedCount.toLocaleString()}건
        </p>
      </section>
      <section className="card">
        <div className="section-head">
          <h3 className="section-title">주요 토픽 (LDA)</h3>
          <button type="button" className="secondary" onClick={runAnalysis} disabled={running}>
            {running ? '분석 중...' : '분석 실행'}
          </button>
        </div>
        <TopicChips job={topicJob} loadError={topicLoadError} />
        {running && <p className="analysis-message">최근 민원으로 토픽과 유사 민원 묶음을 계산하고 있습니다.</p>}
        {analysisMessage.text && (
          <p className={`analysis-message ${analysisMessage.failed ? 'error' : ''}`}>{analysisMessage.text}</p>
        )}
      </section>
      <section className="card">
        <h3 className="section-title">유사 민원 묶음 (KMeans)</h3>
        <ClusterBars job={clusterJob} loadError={clusterLoadError} />
      </section>
    </>
  )
}

/**
 * 최근 결과를 불러오지 못했을 때 그 카드에 보여 줄 문장.
 * 이전에 받은 결과가 있으면 그 결과는 그대로 보여 주고 이 문장을 아래에 덧붙인다.
 */
function LoadError({ message, hasPrevious }) {
  return (
    <p className="analysis-message error">
      {hasPrevious ? '최근 분석 결과를 다시 불러오지 못해 이전 결과를 보여 줍니다. ' : '분석 결과를 불러오지 못했습니다. '}
      {message}
    </p>
  )
}

function TopicChips({ job, loadError }) {
  if (!job && loadError) {
    // 결과가 있는지 모르므로 '불러오는 중'이나 '결과 없음' 대신 이유만 보여 준다
    return <LoadError message={loadError} hasPrevious={false} />
  }
  if (job === undefined) {
    return <p className="muted">불러오는 중...</p>
  }
  if (job === null) {
    return <p className="muted">아직 분석 결과가 없습니다. 분석 실행을 누르면 최근 민원으로 토픽을 뽑습니다.</p>
  }
  // complaintCount는 분석에 보낸 민원 수, documents는 그중 단어가 남아 실제로 분석된 민원 수다.
  // 칩의 건수를 더하면 documents가 된다.
  const { topics, complaintCount, documents } = job.result
  return (
    <>
      <div className="chips">
        {/* 토픽마다 비중이 큰 단어 두 개를 이름처럼 보여 주고, 나머지 단어는 마우스를 올리면 보인다. */}
        {topics.map((topic) => (
          <span className="chip" key={topic.topic} title={`${topic.keywords.join(', ')} (민원 ${topic.count}건)`}>
            {topic.keywords.slice(0, 2).join('·')}
            <span className="chip-count">{topic.count}건</span>
          </span>
        ))}
      </div>
      <p className="muted small">
        민원 {complaintCount.toLocaleString()}건 중 {documents.toLocaleString()}건을 {formatDateTime(job.finishedAt)}에 분석
        {' '}· 건수는 그 토픽의 비중이 가장 큰 민원 수
      </p>
      {loadError && <LoadError message={loadError} hasPrevious />}
    </>
  )
}

function ClusterBars({ job, loadError }) {
  if (!job && loadError) {
    return <LoadError message={loadError} hasPrevious={false} />
  }
  if (job === undefined) {
    return <p className="muted">불러오는 중...</p>
  }
  if (job === null) {
    return <p className="muted">아직 분석 결과가 없습니다. 주요 토픽의 분석 실행을 누르면 함께 계산합니다.</p>
  }
  // documents는 다른 민원과 겹치는 단어가 있어 묶음에 든 민원 수다. 막대의 건수를 더하면 documents가 된다.
  const { clusters, k, silhouette, complaintCount, documents } = job.result
  const max = Math.max(1, ...clusters.map((cluster) => cluster.count))
  return (
    <>
      <div className="bars bars-wide">
        {clusters.map((cluster) => (
          <div className="bar-row" key={cluster.cluster} title={cluster.keywords.join(', ')}>
            <span className="bar-label">{cluster.keywords.slice(0, 3).join(' · ')}</span>
            <div className="bar-track">
              <div className="bar" style={{ width: `${(cluster.count / max) * 100}%` }} />
            </div>
            <span className="bar-value">{cluster.count.toLocaleString()}건</span>
          </div>
        ))}
      </div>
      <p className="muted small">
        민원 {complaintCount.toLocaleString()}건 중 {documents.toLocaleString()}건을 {k}개 묶음으로 나눔{job.params.k == null ? ' (실루엣 점수로 자동 선택)' : ''}
        {' '}· 실루엣 계수 {silhouette.toFixed(2)} · {formatDateTime(job.finishedAt)} 분석.
        {' '}민원 목록의 상세에서 같은 묶음의 비슷한 민원을 볼 수 있습니다.
      </p>
      {loadError && <LoadError message={loadError} hasPrevious />}
    </>
  )
}
