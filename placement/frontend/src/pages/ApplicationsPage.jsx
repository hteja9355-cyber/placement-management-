import { useEffect, useMemo, useState } from 'react'
import { FileText } from 'lucide-react'
import { applicationsApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { useAuth } from '../context/useAuth'
import { useToast } from '../context/useToast'
import {
  Button, ConfirmDialog, EmptyState, Field,
  InlineError, Modal, PageHeader, SearchField, Skeleton, StatusBadge,
} from '../components/UI'
import { formatDate, getCompanyName } from '../utils/format'

export default function ApplicationsPage() {
  const { user } = useAuth()
  const notify = useToast()
  const isAdmin = user?.role === 'ADMIN'
  const [items, setItems] = useState([])
  const [query, setQuery] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [editing, setEditing] = useState(null)
  const [deleting, setDeleting] = useState(null)
  const [busy, setBusy] = useState(false)

  async function load() {
    setLoading(true)
    setError('')
    try {
      setItems(isAdmin ? await applicationsApi.list() : await applicationsApi.mine())
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    let active = true
    const request = isAdmin ? applicationsApi.list() : applicationsApi.mine()
    request.then((results) => {
      if (active) setItems(results)
    }).catch((requestError) => {
      if (active) setError(getErrorMessage(requestError))
    }).finally(() => active && setLoading(false))
    return () => { active = false }
  }, [isAdmin])

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase()
    if (!needle) return items
    return items.filter((application) => [
      application.student?.fullName, application.student?.rollNumber,
      getCompanyName(application.placementDrive), application.placementDrive?.jobRole,
      application.status,
    ].join(' ').toLowerCase().includes(needle))
  }, [items, query])

  async function saveStatus(event) {
    event.preventDefault()
    setBusy(true)
    try {
      const form = new FormData(event.currentTarget)
      await applicationsApi.updateStatus(editing.id, form.get('status').trim())
      notify('Application status updated.')
      setEditing(null)
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally {
      setBusy(false)
    }
  }

  async function removeApplication() {
    setBusy(true)
    try {
      await applicationsApi.remove(deleting.id)
      notify('Application removed.')
      setDeleting(null)
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="page-stack">
      <PageHeader eyebrow={isAdmin ? 'PLACEMENT OFFICE' : 'YOUR ACTIVITY'} title={isAdmin ? 'Applications' : 'My applications'} description={isAdmin ? 'Review submitted applications and update their status.' : 'Track the status of your placement applications.'} />
      <div className="toolbar">
        <SearchField value={query} onChange={setQuery} placeholder={isAdmin ? 'Search student, company or status' : 'Search company, role or status'} />
        <span className="toolbar__count">{filtered.length} records</span>
      </div>
      <InlineError>{error}</InlineError>
      {loading ? <div className="panel"><Skeleton rows={5} /></div> : filtered.length ? (
        <div className="panel table-panel">
          <div className="table-wrap">
            <table className="data-table">
              <thead><tr>{isAdmin && <th>Student</th>}<th>Company & role</th><th>Application date</th><th>Status</th>{isAdmin && <th>Actions</th>}</tr></thead>
              <tbody>{filtered.map((application) => (
                <tr key={application.id}>
                  {isAdmin && <td><strong>{application.student?.fullName || `Student #${application.student?.id ?? '—'}`}</strong><small>{application.student?.rollNumber || application.student?.email || '—'}</small></td>}
                  <td><strong>{getCompanyName(application.placementDrive)}</strong><small>{application.placementDrive?.jobRole || 'Placement drive'}</small></td>
                  <td>{formatDate(application.applicationDate)}</td>
                  <td><StatusBadge status={application.status} /></td>
                  {isAdmin && <td><div className="table-actions"><Button size="small" variant="ghost" onClick={() => setEditing(application)}>Update status</Button><Button size="small" variant="ghost-danger" onClick={() => setDeleting(application)}>Delete</Button></div></td>}
                </tr>
              ))}</tbody>
            </table>
          </div>
        </div>
      ) : error ? <EmptyState icon={FileText} title="Applications unavailable">Application data could not be loaded.</EmptyState> : <EmptyState icon={FileText} title={query ? 'No matching applications' : 'No applications yet'}>{query ? 'Try another search.' : isAdmin ? 'Student applications will appear here after they apply to a drive.' : 'Applications you submit will be tracked here.'}</EmptyState>}
      {editing && (
        <Modal title="Update application status" onClose={() => setEditing(null)} footer={null}>
          <form className="form-stack" onSubmit={saveStatus}>
            <p className="modal-copy">Set the status for {editing.student?.fullName || 'this application'} — {getCompanyName(editing.placementDrive)}.</p>
            <Field label="Status" name="status" defaultValue={editing.status} required hint="The backend accepts a status string and remains authoritative." />
            <div className="form-actions"><Button variant="secondary" type="button" onClick={() => setEditing(null)}>Cancel</Button><Button type="submit" disabled={busy}>{busy ? 'Saving…' : 'Save status'}</Button></div>
          </form>
        </Modal>
      )}
      {deleting && <ConfirmDialog title="Delete application?" message={`This permanently removes the application for ${getCompanyName(deleting.placementDrive)}. This action cannot be undone.`} onCancel={() => setDeleting(null)} onConfirm={removeApplication} busy={busy} />}
    </div>
  )
}
