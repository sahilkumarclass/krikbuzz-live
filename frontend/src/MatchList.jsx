import { useState } from 'react'
import { Link } from 'react-router-dom'
import { ChevronRight, Search } from 'lucide-react'
import { Badge } from './Scoreboard'
import { dateTime, filterMatches, matchLink, phase } from './cricket'

export function MatchList({ m, games, status, search, setSearch }) {
  const [limit, setLimit] = useState(12)
  const rows = filterMatches(games, status, search)
  return <section className="fixture-list">
    <div className="fixture-tools">
      <h2>{status === 'LIVE' ? 'Live now' : status === 'SCHEDULED' ? 'Upcoming matches' : 'Results'} <span>{rows.length}</span></h2>
      <label><Search size={16} /><input type="search" aria-label="Search matches" placeholder="Search teams or series" value={search}
        onChange={e => { setLimit(12); setSearch(e.target.value) }} /></label>
    </div>
    {!rows.length && <div className="card empty">
      {search ? <>No matching fixtures.<button className="link" onClick={() => setSearch('')}>Clear search</button></> :
        'No matches in this section right now.'}
    </div>}
    {rows.slice(0, limit).map(game => <Link to={matchLink(game.id)} key={game.id} className="card fixture"
      aria-current={game.id === m.id ? 'true' : undefined}>
      <div className="fixture-top"><span>{[game.format, game.series].filter(Boolean).join(' · ')}</span>
        <span className={game.status === 'LIVE' ? 'live-label' : ''}>{game.status === 'LIVE' ? phase.LIVE : dateTime(game.startsAt)}</span>
      </div>
      {[game.teamA, game.teamB].map((team, i) => <div className="fixture-team" key={i}>
        <Badge team={team} /><span>{team.name}</span><b>{team.score || '—'}</b>
      </div>)}
      <div className="fixture-status">{game.statusText || dateTime(game.startsAt)}<ChevronRight size={16} /></div>
    </Link>)}
    {limit < rows.length && <button className="secondary full" onClick={() => setLimit(limit + 12)}>Show more matches</button>}
  </section>
}
