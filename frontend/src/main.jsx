import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Link, Navigate, Route, Routes, useParams, useSearchParams } from 'react-router-dom'
import { QueryClient, QueryClientProvider, useQuery } from '@tanstack/react-query'
import { Toaster } from 'sonner'
import { CalendarDays, ChevronDown, LayoutGrid, ListOrdered, MessageCircle, Radio, Trophy, UserRound } from 'lucide-react'
import '@fontsource-variable/plus-jakarta-sans'
import '@fontsource/barlow-condensed/latin-700.css'
import '@fontsource/barlow-condensed/latin-800-italic.css'
import { api } from './api'
import { matchLink } from './cricket'
import { SessionProvider, useSession } from './auth'
import { Spinner } from './common'
import Scoreboard from './Scoreboard'
import { Scorecard, MatchInfo, useScorecard } from './Scorecard'
import { MatchList } from './MatchList'
import { Ask, Chat } from './Conversation'
import './styles.css'

const client = new QueryClient({
  defaultOptions: { queries: {
    retry: (attempt, e) => attempt < 1 && !(e.status >= 400 && e.status < 500),
    staleTime: 30000,
  } },
})
const groups = [
  ['LIVE', 'Live matches', Radio], ['SCHEDULED', 'Upcoming', CalendarDays], ['COMPLETED', 'Results', Trophy],
]
const tabs = [
  ['matches', 'Matches', LayoutGrid], ['scorecard', 'Scorecard', ListOrdered], ['chat', 'Live chat', MessageCircle],
]

function Header({ games, status }) {
  const { user, restoring, signIn, account } = useSession()
  return <header>
    <div className="wrap top">
      <Link to="/" className="brand" aria-label="Krikbuzz home">
        <img src="/ball.svg" alt="" width="44" height="34" />Krik<span>buzz</span>
      </Link>
      <nav aria-label="Main">
        {groups.map(([key, name, Icon]) => {
          const first = games.find(m => m.status === key)
          return <Link key={key} to={first ? matchLink(first.id) : '/?group=' + key}
            aria-current={key === status ? 'page' : undefined}><Icon size={17} />{name}</Link>
        })}
      </nav>
      <div className="actions">
        {restoring ? <Spinner /> : user ? <button className="profile" aria-label="My account" onClick={account}>
          <span className="avatar">{user.name.slice(0, 1)}</span><b>{user.name.split(' ')[0]}</b><ChevronDown size={15} />
        </button> : <button className="primary login" onClick={signIn}><UserRound size={16} />Sign in</button>}
      </div>
    </div>
  </header>
}

function Match({ m, games, page, offline }) {
  const details = useScorecard(m.id)
  const [search, setSearch] = useState('')
  useEffect(() => { window.scrollTo(0, 0) }, [m.id, page])
  useEffect(() => {
    document.title = [m.teamA.shortName + ' v ' + m.teamB.shortName, m.format, 'Krikbuzz'].filter(Boolean).join(' · ')
  }, [m])
  const link = matchLink(m.id)
  return <main className="wrap">
    <Scoreboard key={m.id} m={m} offline={offline} />
    <div className="layout">
      <div className="column center">
        <nav aria-label="Match sections">
          {tabs.map(([key, name, Icon]) => <Link key={key} aria-current={page === key ? 'page' : undefined}
            to={key === 'matches' ? link : link + '/' + key}><Icon size={17} />{name}</Link>)}
        </nav>
        {page === 'matches' && <MatchList m={m} status={m.status} games={games} search={search} setSearch={setSearch} />}
        {page === 'scorecard' && <Scorecard key={m.id} m={m} query={details} />}
        {page === 'chat' && <Chat key={m.id} m={m} />}
      </div>
      <aside className="column">
        <MatchInfo key={m.id} m={m} query={details} />
        <Ask m={m} key={'ask-' + m.id} />
      </aside>
    </div>
  </main>
}

function Home() {
  const { id, page = 'matches' } = useParams()
  const [params] = useSearchParams()
  const group = params.get('group')
  // All tabs share a single backend feed. Only Spring contacts CricketData.
  const query = useQuery({
    queryKey: ['matches'], queryFn: ({ signal }) => api('/api/matches', { signal }), refetchInterval: 60000,
  })
  const games = query.data ?? []
  const selected = games.find(m => m.id === id)
  const first = group ? games.find(m => m.status === group) : games[0]
  if (first && (!id || id === 'demo')) return <Navigate to={matchLink(first.id)} replace />
  if (selected && !tabs.some(([key]) => key === page)) return <Navigate to={matchLink(selected.id)} replace />
  return <>
    <Header games={games} status={selected?.status ?? group} />
    {selected ? <Match key={selected.status} m={selected} games={games} page={page} offline={query.isError} /> :
      <div className="wrap waiting">
        {query.isPending ? <><Spinner /> Loading CricketData matches…</> : <>
          <h2>{query.error ? 'Scores unavailable' : id ? 'This match is outside the current feed' : 'No matches in this section'}</h2>
          {query.error && <p role="alert">{query.error.message}</p>}
          {games.length ? <Link className="primary" to="/">Browse matches</Link> :
            <button className="primary" onClick={() => query.refetch()}>Try again</button>}
        </>}
      </div>}
  </>
}

createRoot(document.getElementById('root')).render(
  <QueryClientProvider client={client}>
    <SessionProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/match/:id/:page?" element={<Home />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </BrowserRouter>
      <Toaster theme="dark" position="bottom-center" closeButton />
    </SessionProvider>
  </QueryClientProvider>,
)
