export const matchPath = id => '/api/matches/' + encodeURIComponent(id)

export async function api(path, { method, body, session, legacyToken, signal } = {}) {
  const headers = { Accept: 'application/json' }
  if (body) headers['Content-Type'] = 'application/json'
  if (session) headers['X-Krikbuzz-Session'] = session
  if (legacyToken) headers.Authorization = 'Bearer ' + legacyToken
  let res
  try {
    res = await fetch(path, {
      credentials: session ? 'same-origin' : 'omit',
      method: method ?? (body ? 'POST' : 'GET'), headers, body: JSON.stringify(body),
      signal: signal ? AbortSignal.any([signal, AbortSignal.timeout(15000)]) : AbortSignal.timeout(15000),
    })
  } catch (e) {
    if (signal?.aborted) throw e
    throw new Error('Could not reach Krikbuzz. Check your connection and try again.', { cause: e })
  }
  if (res.status === 204) return
  const data = await res.json().catch(() => null)
  if (!res.ok || data === null) {
    if (session === 'use' && res.status === 401 && path !== '/api/auth/session') {
      window.dispatchEvent(new Event('session-expired'))
    }
    throw Object.assign(new Error(data?.message || 'The match server is unavailable. Please try again.'), {
      status: res.status, code: data?.code, retryAfter: Number(res.headers.get('Retry-After')) || 0,
    })
  }
  return data
}
