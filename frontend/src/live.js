import { useEffect } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api, matchPath } from './api'
import { mergeChat } from './cricket'

export function useChat(id) {
  const client = useQueryClient()
  const query = useQuery({
    queryKey: ['chat', id],
    queryFn: ({ signal }) => api(matchPath(id) + '/chat', { signal }),
    refetchInterval: 15000,
  })
  useEffect(() => {
    let stopped = false, timer, socket, failures = 0
    function connect() {
      if (stopped) return
      const url = new URL('/ws', location.href)
      url.protocol = location.protocol === 'https:' ? 'wss:' : 'ws:'
      url.search = new URLSearchParams({ matchId: id })
      socket = new WebSocket(url)
      socket.onmessage = message => {
        if (stopped) return
        const event = JSON.parse(message.data)
        if (event.matchId !== id) return
        if (event.type === 'connected') {
          if (failures) client.invalidateQueries({ queryKey: ['chat', id] })
          failures = 0
        }
        if (event.type === 'chat') {
          client.setQueryData(['chat', id], old => old && ({ messages: mergeChat(old.messages, [event]) }))
        }
      }
      socket.onclose = ({ code }) => {
        if (!stopped && code !== 4400 && code !== 4404) {
          timer = setTimeout(connect, Math.min(15000, 1000 * 2 ** failures++))
        }
      }
    }
    connect()
    return () => {
      stopped = true
      clearTimeout(timer)
      socket?.close()
    }
  }, [id, client])
  return query
}
