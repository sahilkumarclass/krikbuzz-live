import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CalendarDays, Clock3, Info, ListOrdered, MapPin, Trophy } from 'lucide-react'
import { api, matchPath } from './api'
import { useSession } from './auth'
import { Bat, CricketBall, Spinner } from './common'
import { dateTime, phase, total } from './cricket'
import { Badge } from './Scoreboard'

export function useScorecard(id) {
  return useQuery({
    queryKey: ['scorecard', id],
    queryFn: ({ signal }) => api(matchPath(id) + '/scorecard', { signal }),
    staleTime: 60000,
  })
}

function Load({ m, players = false, existing }) {
  const client = useQueryClient()
  const { user, signIn } = useSession()
  const load = useMutation({
    mutationFn: () => api(matchPath(m.id) + (players ? '/scorecard' : '/info'), { method: 'POST', session: 'use' }),
    onSuccess: detail => client.setQueryData(['scorecard', m.id], old => ({
      ...old, [players ? 'card' : 'info']: detail,
    })),
  })
  if (existing && (existing.data.matchEnded || new Date(existing.updatedAt) >= new Date(m.updatedAt))) return null
  return <>
    <button className="secondary full" disabled={load.isPending} onClick={() => user ? load.mutate() : signIn()}>
      {load.isPending && <Spinner />}
      {user ? existing ? 'Update' : 'Load' : 'Sign in to load'} {players ? 'player stats' : 'details'}
      <small>· {players ? '10 hits' : '1 hit'}</small>
    </button>
    {load.error && <p className="error" role="alert">{load.error.message}</p>}
  </>
}

export function MatchInfo({ m, query }) {
  const detail = query.data?.info || query.data?.card
  const info = detail?.data
  return <section className="card padded match-info">
    <h2><Info />Match details</h2>
    <dl>
      <div><dt><Trophy />Series</dt><dd>{m.series || '—'}</dd></div>
      <div><dt><CalendarDays />Start</dt><dd>{dateTime(m.startsAt)}</dd></div>
      <div><dt><Clock3 />Format</dt><dd>{m.format || 'Unspecified'} · {phase[m.status]}</dd></div>
      {info?.venue && <div><dt><MapPin />Venue</dt><dd>{info.venue}</dd></div>}
      {info?.tossWinner && <div><dt><CricketBall />Toss</dt><dd>{info.tossWinner} {info.tossChoice && 'chose to ' + info.tossChoice}</dd></div>}
    </dl>
    {query.isError ? <p className="error">{query.error.message}</p> : query.isPending ? <Spinner /> :
      !info?.venue || (!info.tossWinner && m.status === 'LIVE') ? <Load m={m} existing={detail} /> : null}
  </section>
}

function Players({ card }) {
  return <section className="card">
    <div className="heading"><h2>{card.inning || 'Innings'}</h2></div>
    <table className="players">
      <thead><tr><th><span><Bat />Batters</span></th><th>R</th><th>B</th><th>4s</th><th>6s</th><th>SR</th></tr></thead>
      <tbody>{card.batting?.map((b, i) => <tr key={i}>
        <td><div className="player"><div>{b.batsman?.name}<small>{b['dismissal-text'] || b.dismissal}</small></div></div></td>
        <td><strong>{b.r}</strong></td><td>{b.b}</td><td>{b['4s']}</td><td>{b['6s']}</td><td>{b.sr}</td>
      </tr>)}</tbody>
    </table>
    <table className="players bowling">
      <thead><tr><th><span><CricketBall />Bowlers</span></th><th>O</th><th>M</th><th>R</th><th>W</th><th>Econ</th></tr></thead>
      <tbody>{card.bowling?.map((b, i) => <tr key={i}>
        <td><div className="player">{b.bowler?.name}</div></td>
        <td>{b.o}</td><td>{b.m}</td><td>{b.r}</td><td><strong>{b.w}</strong></td><td>{b.eco}</td>
      </tr>)}</tbody>
    </table>
  </section>
}

export function Scorecard({ m, query }) {
  const card = query.data?.card
  return <>
    <section className="card">
      <div className="heading"><h2><ListOrdered />Scorecard</h2><small>{dateTime(m.updatedAt)}</small></div>
      <table className="results">
        <thead><tr><th>Team</th><th>Score</th><th>Overs</th><th>Run rate</th></tr></thead>
        <tbody>{[m.teamA, m.teamB].map((team, i) => {
          const line = total(team.score)
          return <tr key={i}>
            <td><div className="player"><Badge team={team} />{team.name}</div></td>
            <td><strong>{line.runs || '—'}</strong></td><td>{line.overs || '—'}</td><td>{line.rate || '—'}</td>
          </tr>
        })}</tbody>
      </table>
      <div className="padded player-details">
        {m.status === 'SCHEDULED' ? <p>Scores will appear when CricketData reports play.</p> :
          query.data?.info?.data?.fantasyEnabled === false && !card ? <p>Player stats are unavailable for this fixture.</p> : <>
            <p>{card ? 'Player stats updated ' + dateTime(card.updatedAt) :
              'Detailed batting and bowling figures use 10 CricketData hits when available. Loaded stats are shared with other viewers.'}</p>
            <Load m={m} players existing={card} />
          </>}
      </div>
    </section>
    {card?.data.scorecard?.map((innings, index) => <Players key={index} card={innings} />)}
  </>
}
