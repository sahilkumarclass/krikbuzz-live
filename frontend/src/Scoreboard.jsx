import { useState } from 'react'
import { Check, Clock3, RefreshCw, Share2, WifiOff } from 'lucide-react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { api } from './api'
import { useSession } from './auth'
import { dateTime, matchLink, phase, total } from './cricket'

export function Badge({ team, large = false }) {
  const [failed, setFailed] = useState(false)
  return team.image && !failed ?
    <img className="badge" src={large ? team.image.replace('w=48', 'w=180') : team.image} alt="" loading="lazy" referrerPolicy="no-referrer" onError={() => setFailed(true)} />
    : <span className="badge initials" aria-hidden="true">{team.shortName.slice(0, 4)}</span>
}

function Team({ game, team }) {
  const { runs, overs } = total(team.score)
  return <div className="team">
    <Badge team={team} large />
    <div className="team-line">
      <h2>{team.name}</h2>
      {runs ? <div className={'total' + (runs.length > 7 ? ' long-score' : '')}>
        <strong>{runs}</strong>{overs && <span>({overs})</span>}
      </div> : <div className="pending-bat">{game.status === 'LIVE' && (game.teamA.score || game.teamB.score)
        ? 'Yet to bat' : game.status === 'SCHEDULED' ? team.shortName : '—'}</div>}
    </div>
  </div>
}

export default function Scoreboard({ m, offline }) {
  const [copied, setCopied] = useState(false)
  const { user, signIn } = useSession()
  const client = useQueryClient()
  const refresh = useMutation({
    mutationFn: () => api('/api/matches/refresh', { method: 'POST', session: 'use' }),
    onSuccess: games => {
      client.setQueryData(['matches'], games)
      toast.success('Scores refreshed from CricketData')
    },
    onError: err => toast.error(err.message),
  })
  async function share() {
    const url = location.origin + matchLink(m.id)
    try {
      if (navigator.share) await navigator.share({ title: document.title, url })
      else {
        await navigator.clipboard.writeText(url)
        setCopied(true)
        setTimeout(() => setCopied(false), 2000)
        toast.success('Match link copied')
      }
    } catch (e) {
      if (e.name !== 'AbortError') toast.error('Unable to share. Copy this link: ' + url)
    }
  }
  return <section className="scoreboard" aria-label="Match scoreboard">
    <div className="stadium">
      <div className="meta">
        <span className={'status ' + (m.status === 'LIVE' && !m.stale && !offline ? 'live' : '')}>
          <i />{m.stale || offline ? 'Cached' : phase[m.status]}
        </span>
        {m.format && <><span>{m.format}</span><i /></>}
        <span>{m.series || 'Cricket'}</span>
      </div>
      <button className="share icon-btn" aria-label="Share match" onClick={share} title="Share match">
        {copied ? <Check size={17} /> : <Share2 size={17} />}
      </button>
      <div className="teams">
        <Team game={m} team={m.teamA} /><div className="versus">VS</div><Team game={m} team={m.teamB} />
      </div>
      <div className="status-line">{m.status === 'SCHEDULED' && /^match (starts|not started)/i.test(m.statusText)
        ? 'Starts ' + dateTime(m.startsAt) : m.statusText || dateTime(m.startsAt)}</div>
    </div>
    <div className="over-strip">
      <div className="source"><Clock3 size={16} />Updated {dateTime(m.updatedAt, true)}
        <span>via <a href="https://cricketdata.org/" target="_blank" rel="noreferrer">CricketData</a></span>
      </div>
      <div className="source"><span>Next check {dateTime(m.refreshAt, true)}</span>
        <button className="link" disabled={refresh.isPending} onClick={() => user ? refresh.mutate() : signIn()}
          title="Refresh the shared feed using one CricketData hit">
          <RefreshCw size={15} className={refresh.isPending ? 'spin' : ''} />Refresh
        </button>
      </div>
    </div>
    {(m.stale || offline) && <div role="status" className="connection"><WifiOff size={16} />Showing the last saved scores. Updates are temporarily unavailable.</div>}
  </section>
}
