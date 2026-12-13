import { useEffect, useMemo, useRef, useState } from 'react'
import { Bot, MessageSquareText, Plus, Send, Sparkles, Trash2, UserRound } from 'lucide-react'
import { assistantApi, drivesApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { useAuth } from '../context/useAuth'
import { useToast } from '../context/useToast'
import { Button, ConfirmDialog, Field, InlineError, LoadingState } from '../components/UI'
import { formatDate } from '../utils/format'

const suggestions = [
  'What are the eligibility requirements?',
  'Summarize the placement process.',
  'What package information is available?',
]

function historyKey(userId) {
  return `campus-assistant-active:${userId}`
}

export default function AssistantPage() {
  const { user } = useAuth()
  const notify = useToast()
  const tailRef = useRef(null)
  const [drives, setDrives] = useState([])
  const [companyId, setCompanyId] = useState('')
  const [conversationId, setConversationId] = useState('')
  const [messages, setMessages] = useState([])
  const [question, setQuestion] = useState('')
  const [loadingHistory, setLoadingHistory] = useState(true)
  const [creating, setCreating] = useState(false)
  const [sending, setSending] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [confirmNew, setConfirmNew] = useState(false)
  const [error, setError] = useState('')

  const companies = useMemo(() => {
    const unique = new Map()
    drives.forEach((drive) => {
      if (drive.company?.id != null) unique.set(String(drive.company.id), drive.company.companyName || `Company ${drive.company.id}`)
    })
    return [...unique.entries()].map(([id, name]) => ({ id, name }))
  }, [drives])

  useEffect(() => {
    let active = true
    const savedId = sessionStorage.getItem(historyKey(user?.id))
    const loadDrives = drivesApi.list().then((items) => {
      if (active) setDrives(items)
    }).catch((requestError) => {
      if (active) setError(getErrorMessage(requestError))
    })
    const loadHistory = savedId
      ? assistantApi.history(savedId).then((history) => {
        if (!active) return
        setConversationId(history.conversation_id)
        setMessages(history.messages || [])
      }).catch((requestError) => {
        if (!active) return
        sessionStorage.removeItem(historyKey(user?.id))
        if (requestError?.response?.status !== 404) setError(getErrorMessage(requestError))
      })
      : Promise.resolve()
    Promise.all([loadDrives, loadHistory]).finally(() => active && setLoadingHistory(false))
    return () => { active = false }
  }, [user?.id])

  useEffect(() => {
    tailRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' })
  }, [messages, sending])

  async function startConversation() {
    setCreating(true)
    setError('')
    try {
      const response = await assistantApi.createConversation()
      if (!response.conversation_id) {
        setError('The service returned an invalid conversation response. Please try again.')
        return
      }

      setConversationId(response.conversation_id)
      setMessages([])
      sessionStorage.setItem(historyKey(user?.id), response.conversation_id)
      notify('New conversation started.')
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally { setCreating(false) }
  }

  function requestNewConversation() {
    if (conversationId) setConfirmNew(true)
    else startConversation()
  }

  async function sendQuestion(text = question) {
    const trimmed = text.trim()
    if (!trimmed || sending) return
    if (!conversationId) {
      setError('Start a conversation before sending a question.')
      return
    }
    if (!companyId) {
      setError('Select a company from a published placement drive first.')
      return
    }
    setError('')
    setQuestion('')
    setSending(true)
    const localUserMessage = { role: 'user', content: trimmed, timestamp: new Date().toISOString(), pending: true }
    setMessages((current) => [...current, localUserMessage])
    try {
      const response = await assistantApi.ask({ question: trimmed, companyId, conversationId })
      setMessages((current) => [
        ...current.filter((message) => message !== localUserMessage),
        { role: 'user', content: trimmed, timestamp: localUserMessage.timestamp },
        { role: 'assistant', content: response.answer, timestamp: new Date().toISOString() },
      ])
    } catch (requestError) {
      setMessages((current) => current.map((message) => message === localUserMessage ? { ...message, failed: true } : message))
      setError(getErrorMessage(requestError))
    } finally { setSending(false) }
  }

  async function deleteConversation() {
    if (!conversationId) return
    setDeleting(true)
    setError('')
    try {
      await assistantApi.removeConversation(conversationId)
      sessionStorage.removeItem(historyKey(user?.id))
      setConversationId('')
      setMessages([])
      notify('Conversation deleted.')
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally { setDeleting(false) }
  }

  function handleComposerKeyDown(event) {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault()
      sendQuestion()
    }
  }

  return (
    <div className="assistant-page">
      <header className="assistant-heading">
        <div><p className="eyebrow">COMPANY DOCUMENT Q&A</p><h1>Placement assistant</h1><p>Ask about company placement documents. Answers are grounded in retrieved documents.</p></div>
        <div className="assistant-actions">
          {conversationId && <Button variant="ghost-danger" size="small" onClick={deleteConversation} disabled={deleting}><Trash2 size={16} />{deleting ? 'Deleting…' : 'Delete'}</Button>}
          <Button onClick={requestNewConversation} disabled={creating}><Plus size={17} />{creating ? 'Starting…' : 'New conversation'}</Button>
        </div>
      </header>
      <div className="assistant-controls">
        <label className="field assistant-company">
          <span className="field__label">Company context</span>
          <select className="input" value={companyId} onChange={(event) => setCompanyId(event.target.value)} disabled={!companies.length}>
            <option value="">{companies.length ? 'Select a company' : 'No companies available from drives'}</option>
            {companies.map((company) => <option value={company.id} key={company.id}>{company.name}</option>)}
          </select>
        </label>
        <span className="assistant-security"><Sparkles size={15} />Document-grounded responses</span>
      </div>
      <InlineError>{error}</InlineError>
      <section className="chat-panel" aria-label="Conversation">
        <div className="chat-messages">
          {loadingHistory ? <LoadingState label="Loading conversation history" /> : messages.length ? messages.map((message, index) => {
            const isAssistant = String(message.role).toLowerCase() === 'assistant'
            return (
              <article className={`chat-message ${isAssistant ? 'chat-message--assistant' : 'chat-message--user'} ${message.failed ? 'chat-message--failed' : ''}`} key={`${message.timestamp}-${index}`}>
                <span className={`chat-message__avatar ${isAssistant ? 'chat-message__avatar--assistant' : ''}`}>{isAssistant ? <Bot size={17} /> : <UserRound size={17} />}</span>
                <div className="chat-message__body">
                  <div className="chat-message__meta"><strong>{isAssistant ? 'Placement assistant' : 'You'}</strong><time>{formatDate(message.timestamp, { hour: 'numeric', minute: '2-digit' })}</time>{message.pending && <span>Sending…</span>}{message.failed && <span>Not saved</span>}</div>
                  <p>{message.content}</p>
                </div>
              </article>
            )
          }) : (
            <div className="chat-empty">
              <div className="chat-empty__icon"><MessageSquareText size={23} /></div>
              <h2>{conversationId ? 'Ask your first question' : 'Start a conversation'}</h2>
              <p>Choose a company context, then ask a question about its indexed placement documents.</p>
              {!conversationId && <Button onClick={requestNewConversation} disabled={creating}><Plus size={16} />{creating ? 'Starting…' : 'Create conversation'}</Button>}
              <div className="suggestion-list">
                {suggestions.map((suggestion) => <button key={suggestion} type="button" disabled={!conversationId || !companyId || sending} onClick={() => sendQuestion(suggestion)}>{suggestion}</button>)}
              </div>
              {!companies.length && <span className="field__hint">Company choices are sourced from placement drives. The backend does not provide students with a company-list endpoint.</span>}
            </div>
          )}
          {sending && <div className="chat-thinking"><span className="thinking-dots"><i /><i /><i /></span><span>Reviewing company documents…</span></div>}
          <div ref={tailRef} />
        </div>
        <form className="chat-composer" onSubmit={(event) => { event.preventDefault(); sendQuestion() }}>
          <Field as="textarea" label="Ask a question" name="question" rows="2" value={question} onChange={(event) => setQuestion(event.target.value)} onKeyDown={handleComposerKeyDown} placeholder={conversationId ? 'Ask a follow-up about this company…' : 'Start a conversation to ask a question…'} maxLength="4000" disabled={!conversationId || sending || !companyId} />
          <div className="chat-composer__footer"><span>Enter to send · Shift + Enter for a new line</span><Button type="submit" disabled={!conversationId || !companyId || !question.trim() || sending}><Send size={16} />Send</Button></div>
        </form>
      </section>
      <p className="assistant-disclaimer">Conversation history is private to your student account. The backend does not currently offer a conversation-list endpoint, so only the active conversation in this browser session can be reopened here.</p>
      {confirmNew && <ConfirmDialog title="Start a new conversation?" confirmLabel="Start new" message="Your current conversation remains saved, but the backend does not provide a list for reopening older conversations in this interface." onCancel={() => setConfirmNew(false)} onConfirm={() => { setConfirmNew(false); startConversation() }} />}
    </div>
  )
}
