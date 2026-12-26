import { useEffect, useRef } from 'react'
import { LoaderCircle, X } from 'lucide-react'

export function Spinner() {
  return <LoaderCircle size={18} className="spin" aria-label="Loading" />
}

export function Feedback({ query, children }) {
  if (query.isPending) return <div className="empty"><Spinner /></div>
  if (!query.data && query.isError) return <div className="empty" role="alert">{query.error.message}
    <button className="link" onClick={() => query.refetch()}>Try again</button></div>
  return children
}

export function Modal({ title, close, children }) {
  const ref = useRef(null)
  useEffect(() => {
    const modal = ref.current
    modal.showModal()
    return () => modal.close()
  }, [])
  return <dialog ref={ref} onCancel={close} aria-label={title}
    onClick={e => { if (e.target === ref.current) close() }}>
    <div className="modal-inner">
      <div className="heading"><h2>{title}</h2>
        <button className="icon-btn" aria-label="Close" onClick={close}><X size={20} /></button>
      </div>
      {children}
    </div>
  </dialog>
}

export function Bat({ size = 18 }) {
  return <svg aria-hidden="true" width={size} height={size} viewBox="0 0 24 24" fill="currentColor">
    <path d="M18.3 2.3a1.55 1.55 0 1 1 2.2 2.2l-5 5 1 1a2 2 0 0 1 0 2.8l-8.1 8.1a2 2 0 0 1-2.8 0l-3.2-3.2a2 2 0 0 1 0-2.8l8.1-8.1a2 2 0 0 1 2.8 0l.2.2z" />
    <circle cx="19.5" cy="19" r="2.9" />
  </svg>
}

export function CricketBall({ size = 18 }) {
  return <svg aria-hidden="true" width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.9">
    <circle cx="12" cy="12" r="9.6" /><path d="M4 17C11 17 17 11 17 4M7 20C14 20 20 14 20 7" />
  </svg>
}
