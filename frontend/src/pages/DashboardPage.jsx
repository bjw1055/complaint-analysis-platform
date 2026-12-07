import { useEffect, useState } from 'react'
import { api } from '../api.js'
import { formatPercent } from '../format.js'

export default function DashboardPage() {
  const [stats, setStats] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    api('/dashboard/stats').then(setStats).catch((err) => setError(err.displayMessage ?? err.message))
  }, [])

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
    </>
  )
}
