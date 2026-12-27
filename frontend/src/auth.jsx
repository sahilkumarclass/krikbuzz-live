import { createContext, useContext, useEffect, useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowRight, Eye, EyeOff, LogOut, MailCheck } from 'lucide-react'
import { toast } from 'sonner'
import { api } from './api'
import { passwordProblem } from './password'
import { Modal, Spinner } from './common'

const Session = createContext(null)
const legacyKey = 'krikbuzz.session'
const sessionQuery = { queryKey: ['session'] }
const challengeKey = 'krikbuzz.emailChallenge'

function savedChallenge() {
  try {
    const pending = JSON.parse(sessionStorage.getItem(challengeKey))
    if (pending?.expiresAt > Date.now()) return pending
  } catch { /* Ignore incomplete browser storage. */ }
  return null
}
export const useSession = () => useContext(Session)

export function SessionProvider({ children }) {
  const client = useQueryClient()
  const channel = useRef(null)
  const [challenge, setChallenge] = useState(savedChallenge)
  const [modal, setModal] = useState(() => challenge ? 'verify' : null)
  function requestCode(data, signup) {
    const pending = { email: data.email, verificationId: data.verificationId, signup,
      expiresAt: Date.now() + data.expiresInSeconds * 1000, resendAt: Date.now() + data.resendAfterSeconds * 1000 }
    sessionStorage.setItem(challengeKey, JSON.stringify(pending))
    setChallenge(pending)
    setModal('verify')
  }
  function clearChallenge() {
    setChallenge(null)
    sessionStorage.removeItem(challengeKey)
  }
  const { data: session, isPending: restoring } = useQuery({
    ...sessionQuery,
    queryFn: async ({ signal }) => {
      // Upgrade the previous tab-only session once. New tokens stay in the HttpOnly cookie.
      const legacyToken = sessionStorage.getItem(legacyKey)
      try {
        const current = await api('/api/auth/session', { method: 'POST', session: 'use', legacyToken, signal })
        if (legacyToken) {
          sessionStorage.removeItem(legacyKey)
          if (current) channel.current?.postMessage('changed')
        }
        return current ?? null
      } catch (error) {
        if (error.status !== 401) throw error
        sessionStorage.removeItem(legacyKey)
        return null
      }
    },
    retry: false,
    refetchOnWindowFocus: 'always',
  })
  const user = session?.user
  useEffect(() => {
    if (user) {
      clearChallenge()
      setModal(open => open === 'account' ? open : null)
    } else {
      setModal(open => open === 'account' ? null : open)
    }
  }, [user])
  useEffect(() => {
    // Share only a change notification. Each tab fetches the authenticated user itself.
    const bus = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('krikbuzz.auth')
    channel.current = bus
    function refresh() {
      client.cancelQueries(sessionQuery)
      client.invalidateQueries(sessionQuery)
    }
    bus?.addEventListener('message', refresh)
    window.addEventListener('session-expired', refresh)
    return () => {
      window.removeEventListener('session-expired', refresh)
      bus?.close()
      channel.current = null
    }
  }, [client])
  useEffect(() => {
    if (!session?.expiresAt) return
    const remaining = Date.parse(session.expiresAt) - Date.now()
    const timer = setTimeout(() => client.invalidateQueries(sessionQuery), Math.min(Math.max(remaining, 0) + 500, 2147483647))
    return () => clearTimeout(timer)
  }, [client, session?.expiresAt])
  function updateSession(next) {
    client.cancelQueries(sessionQuery)
    client.setQueryData(sessionQuery.queryKey, next)
    client.removeQueries({ queryKey: ['mine'] })
    sessionStorage.removeItem(legacyKey)
    clearChallenge()
    setModal(null)
    channel.current?.postMessage('changed')
  }
  function start(session) {
    updateSession(session)
    toast.success('Signed in as ' + session.user.name)
  }
  const logout = useMutation({
    mutationFn: () => api('/api/auth/logout', { method: 'POST', session: 'use' }),
    onSuccess: () => updateSession(null),
    onError: err => {
      if (err.status === 401) updateSession(null)
      else toast.error('Could not sign out. Please try again.')
    },
  })
  const close = () => setModal(null)
  return <Session.Provider value={{ user, restoring, signIn: () => setModal(challenge ? 'verify' : 'login'), account: () => setModal('account') }}>
    {children}
    {(modal === 'login' || modal === 'signup') &&
      <AuthForm key={modal} signup={modal === 'signup'} change={setModal} close={close} start={start} requestCode={requestCode} />}
    {modal === 'verify' && challenge && <VerifyEmail key={challenge.verificationId} challenge={challenge} close={close}
      start={start} requestCode={requestCode} edit={() => {
        clearChallenge()
        setModal(challenge.signup ? 'signup' : 'login')
      }} />}
    {modal === 'account' && user && <Modal title="My account" close={close}>
      <h3>{user.name}</h3><p className="muted">{user.email}{user.emailVerified && <small className="verified"><MailCheck size={15} /> Verified</small>}</p>
      <button className="secondary full" onClick={() => logout.mutate()} disabled={logout.isPending}>
        <LogOut size={17} /> Sign out
      </button>
    </Modal>}
  </Session.Provider>
}

function AuthForm({ signup, change, start, close, requestCode }) {
  const [show, setShow] = useState(false)
  const [problem, setProblem] = useState('')
  const auth = useMutation({
    gcTime: 0,
    mutationFn: body => signup ? api('/api/auth/signup', { body }) : api('/api/auth/login', { body, session: 'start' }),
    onSuccess: result => result.verificationId ? requestCode(result, signup) : start(result),
  })
  function submit(e) {
    e.preventDefault()
    const { email, name, password, confirm } = Object.fromEntries(new FormData(e.currentTarget))
    if (signup) {
      const error = passwordProblem(password, email)
      if (error) return setProblem(error)
      if (password !== confirm) return setProblem('Passwords do not match.')
    }
    auth.mutate({ email, password, name })
  }
  return <Modal title={signup ? 'Create your account' : 'Sign in to Krikbuzz'} close={close}>
    <form className="auth" onSubmit={submit} onChange={() => {
      setProblem('')
      if (auth.error) auth.reset()
    }}>
      {signup && <label>Display name<input required name="name" maxLength={60} autoComplete="name" /></label>}
      <label>Email<input type="email" required name="email" maxLength={254} autoComplete="email"
        pattern={signup ? '.+@.+[.].{2,}' : undefined} title="Enter a full email address" /></label>
      <div className="password-field">
        <label htmlFor="auth-password">Password</label>
        <div className="password">
          <input id="auth-password" type={show ? 'text' : 'password'} required name="password"
            maxLength={200} autoComplete={signup ? 'new-password' : 'current-password'}
            aria-describedby={signup ? 'password-hint' : undefined} />
          <button type="button" className="icon-btn" onClick={() => setShow(!show)} aria-label={show ? 'Hide password' : 'Show password'}>
            {show ? <EyeOff size={18} /> : <Eye size={18} />}
          </button>
        </div>
        {signup && <small id="password-hint">Use a unique passphrase of at least 15 characters, up to 72 bytes.</small>}
      </div>
      {signup && <label>Confirm password<input type={show ? 'text' : 'password'} name="confirm" required maxLength={200}
        autoComplete="new-password" /></label>}
      {(problem || auth.error) && <p className="error" role="alert">{problem || auth.error.message}
        {auth.error?.status === 429 && auth.error.retryAfter > 0 && ' Try again in ' + auth.error.retryAfter + 's.'}</p>}
      <button className="primary" disabled={auth.isPending}>{signup ? 'Send verification code' : 'Sign in'}
        {auth.isPending ? <Spinner /> : <ArrowRight size={17} />}
      </button>
    </form>
    <div className="switch-auth">{signup ? 'Already registered?' : 'New to Krikbuzz?'}{' '}
      <button className="link" disabled={auth.isPending} onClick={() => change(signup ? 'login' : 'signup')}>{signup ? 'Sign in' : 'Create account'}</button>
    </div>
  </Modal>
}

function VerifyEmail({ challenge, start, requestCode, close, edit }) {
  const { email, verificationId, expiresAt, signup } = challenge
  const [code, setCode] = useState('')
  const [now, setNow] = useState(Date.now)
  const [resendAt, setResendAt] = useState(challenge.resendAt)
  const wait = Math.max(0, Math.ceil((resendAt - now) / 1000))
  const expired = now >= expiresAt
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])
  const verify = useMutation({
    gcTime: 0,
    mutationFn: () => api('/api/auth/verify-email', { session: 'start', body: { email, verificationId, code } }),
    onSuccess: start,
  })
  const resend = useMutation({
    mutationFn: () => api('/api/auth/resend-verification', { body: { email, verificationId } }),
    onSuccess: data => {
      requestCode(data, signup)
      toast.success('A new code is on its way.')
    },
    onError: error => {
      if (error.retryAfter) setResendAt(Date.now() + 1000 * error.retryAfter)
    },
  })
  const busy = verify.isPending || resend.isPending
  return <Modal title="Verify your email" close={close}>
    <p>Enter the six-digit code we sent to <strong>{email}</strong>. It expires in 10 minutes.</p>
    <form className="auth" onSubmit={event => {
      event.preventDefault()
      if (!busy && !expired && code.length === 6) verify.mutate()
    }}>
      <label>Verification code
        <input className="otp" type="text" name="code" autoComplete="one-time-code" inputMode="numeric" pattern="[0-9]{6}"
          required autoFocus value={code} disabled={expired || busy} placeholder="000000"
          onChange={event => {
            setCode(event.target.value.replace(/[^0-9]/g, '').slice(0, 6))
            verify.reset()
            resend.reset()
          }} />
      </label>
      {(expired || verify.error || resend.error) && <p className="error" role="alert">
        {expired ? 'This code expired. Start again to get another code.' : (resend.error || verify.error).message}
      </p>}
      <button className="primary" disabled={busy || expired || code.length !== 6}>
        {verify.isPending ? <Spinner /> : <MailCheck size={18} />}Verify and sign in
      </button>
    </form>
    <div className="verification-actions">
      <button className="link" disabled={busy} onClick={edit}>{expired ? 'Start again' : 'Change email'}</button>
      {!expired && <button className="link" disabled={busy || wait > 0} onClick={() => {
        verify.reset()
        resend.mutate()
      }}>{resend.isPending ? 'Sending…' : wait ? 'Resend in ' + wait + 's' : 'Resend code'}</button>}
    </div>
  </Modal>
}
