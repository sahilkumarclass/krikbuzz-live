export const matchPath = id => '/api/matches/' + encodeURIComponent(id)

export async function api(path, { method, body, token, signal } = {}) {
  const headers = { Accept: 'application/json' }
  if (body) headers['Content-Type'] = 'application/json'
  if (token) headers.Authorization = 'Bearer ' + token
  let res
  try {
    res = await fetch(path, {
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
    if (token && res.status === 401) window.dispatchEvent(new CustomEvent('session-expired', { detail: token }))
    throw Object.assign(new Error(data?.message || 'The match server is unavailable. Please try again.'), {
      status: res.status, code: data?.code, retryAfter: Number(res.headers.get('Retry-After')) || 0,
    })
  }
  return data
}
