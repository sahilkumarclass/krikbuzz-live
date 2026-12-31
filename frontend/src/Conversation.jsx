import { useEffect, useRef, useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ArrowUp, MessageCircle, Send, Sparkles } from 'lucide-react'
import { api, matchPath } from './api'
import { useSession } from './auth'
import { Feedback, Spinner } from './common'
import { dateTime, mergeChat } from './cricket'
import { useChat } from './live'

const prompts = ['What’s the score?', 'Which series?', 'When does it start?']

export function Ask({ m }) {
  const { user, signIn } = useSession()
  const [question, setQuestion] = useState('')
  const ask = useMutation({
    mutationFn: question => api(matchPath(m.id) + '/ask', { body: { question }, session: 'use' }),
    onSuccess: () => setQuestion(''),
  })
  function send(text) {
    setQuestion(text)
    if (!user) return signIn()
    if (text.trim()) ask.mutate(text.trim())
  }
  return <section className="card ask padded">
    <h2><Sparkles />Ask the match</h2>
    {ask.data && user && <div className="answer" aria-live="polite">
      <strong>{ask.variables}</strong>
      <p>{ask.data.answer}</p>
      <small>CricketData · {dateTime(ask.data.updatedAt)}</small>
    </div>}
    <div className="prompts">
      {prompts.map(p => <button key={p} disabled={ask.isPending} onClick={() => send(p)}>{p}</button>)}
    </div>
    <form className="compose" onSubmit={e => { e.preventDefault(); send(question) }}>
      <input aria-label="Ask a question" required placeholder="Ask about this match…" maxLength={300}
        value={question} onChange={e => setQuestion(e.target.value)} disabled={ask.isPending} />
      <button aria-label="Ask" disabled={ask.isPending || !question.trim()}>{ask.isPending ? <Spinner /> : <ArrowUp size={19} />}</button>
    </form>
    {ask.error && <p className="error" role="alert">{ask.error.message}</p>}
  </section>
}

export function Chat({ m }) {
  const { user, signIn } = useSession()
  const client = useQueryClient()
  const [text, setText] = useState('')
  const [older, setOlder] = useState([])
  const feed = useRef(null)
  const follow = useRef(true)
  const query = useChat(m.id)
  const messages = mergeChat(older, query.data?.messages ?? [])
  const last = messages.at(-1)?.id
  const previous = useMutation({
    mutationFn: before => api(matchPath(m.id) + '/chat?before=' + before),
    onSuccess: data => setOlder(mergeChat(data.messages, messages)),
  })
  const send = useMutation({
    mutationFn: body => api(matchPath(m.id) + '/chat', { session: 'use', body }),
    onSuccess: message => {
      setText('')
      follow.current = true
      client.setQueryData(['chat', m.id], old => ({ messages: mergeChat(old?.messages ?? [], [message]) }))
    },
  })
  useEffect(() => {
    if (follow.current && feed.current) feed.current.scrollTop = feed.current.scrollHeight
  }, [last])
  return <section className="card chat">
    <div className="heading"><h2><MessageCircle />Live chat</h2><small>Moderated</small></div>
    <Feedback query={query}>
      <div ref={feed} className="chat-feed" role="log" onScroll={e => {
        const el = e.currentTarget
        follow.current = el.scrollHeight - el.scrollTop - el.clientHeight < 50
      }}>
        {messages.length >= 50 && (!previous.data || previous.data.messages.length === 50) &&
          <button className="link" disabled={previous.isPending} onClick={() => previous.mutate(messages[0].id)}>Load earlier messages</button>}
        {previous.error && <p className="error">{previous.error.message}</p>}
        {!messages.length && <div className="empty"><MessageCircle size={28} />No messages yet. Start the conversation.</div>}
        {messages.map(msg => <article key={msg.id}>
          <span className="avatar">{msg.userName.slice(0, 1)}</span>
          <div><strong>{msg.userId === user?.id ? 'You' : msg.userName}</strong>
            <small>{new Date(msg.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</small>
            <p>{msg.text}</p>
          </div>
        </article>)}
      </div>
    </Feedback>
    <div className="chat-input">
      {user ? <form className="compose" onSubmit={e => {
        e.preventDefault()
        if (text.trim()) send.mutate({ text: text.trim() })
      }}>
        <input aria-label="Message" required placeholder="Join the conversation…" maxLength={280} value={text}
          onChange={e => setText(e.target.value)} disabled={send.isPending} />
        <button aria-label="Send message" disabled={!text.trim() || send.isPending}>
          {send.isPending ? <Spinner /> : <Send size={16} />}
        </button>
      </form> : <button className="primary" onClick={signIn}>Sign in to chat</button>}
      {send.error && <p className="error" role="alert">{send.error.status === 503
        ? 'Chat moderation is unavailable. Your message was not sent.' : send.error.message}</p>}
    </div>
  </section>
}
