import { createContext, useContext, useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowRight, Eye, EyeOff, LogOut } from 'lucide-react'
import { toast } from 'sonner'
import { api } from './api'
import { Modal, Spinner } from './common'

const Session = createContext(null)
const key = 'krikbuzz.session'
export const useSession = () => useContext(Session)

export function SessionProvider({ children }) {
  const client = useQueryClient()
  const [token, setToken] = useState(() => sessionStorage.getItem(key))
  const [modal, setModal] = useState(null)
  const { data: user } = useQuery({
    queryKey: ['user'], enabled: Boolean(token),
    queryFn: ({ signal }) => api('/api/auth/me', { token, signal }),
    retry: false,
  })
  function clear() {
    sessionStorage.removeItem(key)
    setToken(null)
    setModal(null)
    client.removeQueries({ queryKey: ['user'] })
    client.removeQueries({ queryKey: ['mine'] })
  }
  useEffect(() => {
    const expired = e => {
      if (e.detail === sessionStorage.getItem(key)) {
        clear()
        toast.error('Your session expired. Please sign in again.')
      }
    }
    window.addEventListener('session-expired', expired)
    return () => window.removeEventListener('session-expired', expired)
  })
  function start(session) {
    sessionStorage.setItem(key, session.token)
    client.setQueryData(['user'], session.user)
    setToken(session.token)
    setModal(null)
    toast.success('Signed in as ' + session.user.name)
  }
  const logout = useMutation({
    mutationFn: () => api('/api/auth/logout', { method: 'POST', token }),
    onSettled: clear,
    onError: err => { if (err.status !== 401) toast.error('Signed out locally. Server logout could not be confirmed.') },
  })
  const close = () => setModal(null)
  return <Session.Provider value={{ user: token ? user : null, token, signIn: () => setModal('login'), account: () => setModal('account') }}>
    {children}
    {(modal === 'login' || modal === 'signup') &&
      <AuthForm key={modal} signup={modal === 'signup'} change={setModal} close={close} start={start} />}
    {modal === 'account' && user && <Modal title="My account" close={close}>
      <h3>{user.name}</h3><p className="muted">{user.email}</p>
      <button className="secondary full" onClick={() => logout.mutate()} disabled={logout.isPending}>
        <LogOut size={17} /> Sign out
      </button>
    </Modal>}
  </Session.Provider>
}

function AuthForm({ signup, change, start, close }) {
  const [show, setShow] = useState(false)
  const auth = useMutation({
    mutationFn: body => api('/api/auth/' + (signup ? 'signup' : 'login'), { body }),
    onSuccess: start,
  })
  function submit(e) {
    e.preventDefault()
    auth.mutate(Object.fromEntries(new FormData(e.currentTarget)))
  }
  return <Modal title={signup ? 'Create your account' : 'Sign in to Krikbuzz'} close={close}>
    <form className="auth" onSubmit={submit}>
      {signup && <label>Display name<input required name="name" maxLength={60} autoComplete="name" /></label>}
      <label>Email<input type="email" required name="email" maxLength={254} autoComplete="email" /></label>
      <label>Password
        <span className="password">
          <input type={show ? 'text' : 'password'} required name="password" minLength={signup ? 8 : 1}
            maxLength={signup ? 72 : 200} autoComplete={signup ? 'new-password' : 'current-password'}
            placeholder={signup ? 'At least 8 characters' : ''} />
          <button type="button" className="icon-btn" onClick={() => setShow(!show)} aria-label={show ? 'Hide password' : 'Show password'}>
            {show ? <EyeOff size={18} /> : <Eye size={18} />}
          </button>
        </span>
      </label>
      {auth.error && <p className="error" role="alert">{auth.error.message}</p>}
      <button className="primary" disabled={auth.isPending}>{signup ? 'Create account' : 'Sign in'}
        {auth.isPending ? <Spinner /> : <ArrowRight size={17} />}
      </button>
    </form>
    <div className="switch-auth">{signup ? 'Already registered?' : 'New to Krikbuzz?'}{' '}
      <button className="link" onClick={() => change(signup ? 'login' : 'signup')}>{signup ? 'Sign in' : 'Create account'}</button>
    </div>
  </Modal>
}
