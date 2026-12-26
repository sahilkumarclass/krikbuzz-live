import { expect, it } from 'vitest'
import { filterMatches, mergeChat, total } from './cricket'

it('reads overs as six-ball groups rather than decimals', () => {
  expect(total('80/3 (10.4)')).toEqual({ runs: '80/3', overs: '10.4', rate: '7.50' })
  expect(total('0/0 (0)').rate).toBeNull()
})

it('preserves multiple innings and absent scores without inventing an innings', () => {
  expect(total('214/10 & 86/4 (24)')).toEqual({ runs: '214/10 & 86/4 (24)' })
  expect(total('')).toEqual({ runs: '' })
})

it('searches team names, abbreviations and series within each match status', () => {
  const fixture = { status: 'LIVE', series: 'Summer series', format: 'T20',
    teamA: { name: 'South Africa', shortName: 'RSA' }, teamB: { name: 'England', shortName: 'ENG' } }
  const list = [fixture, { ...fixture, status: 'COMPLETED' }]
  expect(filterMatches(list, 'LIVE', ' england   rsa summer ')).toEqual([fixture])
  expect(filterMatches(list, 'SCHEDULED', '')).toEqual([])
})

it('deduplicates messages after a live broadcast', () => {
  const messages = [{ id: 3 }, { id: 4 }, { id: 5 }]
  expect(mergeChat(messages.slice(1), messages.slice(0, 2))).toEqual(messages)
})
