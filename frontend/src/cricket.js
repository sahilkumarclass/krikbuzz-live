export const phase = { LIVE: 'Live', SCHEDULED: 'Upcoming', COMPLETED: 'Result' }
export const matchLink = id => '/match/' + encodeURIComponent(id)

export function dateTime(time, onlyTime = false) {
  return new Date(time).toLocaleString('en-IN', {
    ...(onlyTime ? {} : { day: 'numeric', month: 'short' }),
    hour: 'numeric', minute: '2-digit',
  })
}

// Keep multiple innings and declarations intact when the score isn't a single total.
export function total(score) {
  const parts = /^(\d+(?:\/\d+)?[d*]?)\s*\(([\d.]+)\)$/.exec(score)
  if (!parts) return { runs: score }
  const [overs, balls = 0] = parts[2].split('.').map(Number)
  const count = overs * 6 + balls
  return { runs: parts[1], overs: parts[2],
    rate: count && balls < 6 ? (parseInt(parts[1], 10) * 6 / count).toFixed(2) : null }
}

export function filterMatches(games, status, search) {
  const terms = search.trim().toLowerCase().split(/\s+/)
  return games.filter(m => {
    if (status && m.status !== status) return false
    const values = [m.teamA.name, m.teamA.shortName, m.teamB.name, m.teamB.shortName, m.series, m.format]
      .join(' ').toLowerCase()
    return terms.every(term => values.includes(term))
  })
}

export function mergeChat(messages, incoming) {
  const byId = new Map([...messages, ...incoming].map(m => [m.id, m]))
  return [...byId.values()].sort((a, b) => a.id - b.id)
}
