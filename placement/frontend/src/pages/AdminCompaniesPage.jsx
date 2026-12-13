import { useEffect, useMemo, useState } from 'react'
import { Building2, Plus } from 'lucide-react'
import { companiesApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { useToast } from '../context/useToast'
import {
  Button, ConfirmDialog, EmptyState, Field, InlineError,
  Modal, PageHeader, SearchField, Skeleton,
} from '../components/UI'

const blankCompany = { companyName: '', industry: '', website: '', location: '', description: '' }

export default function AdminCompaniesPage() {
  const notify = useToast()
  const [companies, setCompanies] = useState([])
  const [query, setQuery] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [editing, setEditing] = useState(null)
  const [deleting, setDeleting] = useState(null)
  const [busy, setBusy] = useState(false)

  async function load() {
    setLoading(true)
    setError('')
    try { setCompanies(await companiesApi.list()) } catch (requestError) { setError(getErrorMessage(requestError)) } finally { setLoading(false) }
  }
  useEffect(() => {
    let active = true
    companiesApi.list().then((items) => {
      if (active) setCompanies(items)
    }).catch((requestError) => {
      if (active) setError(getErrorMessage(requestError))
    }).finally(() => active && setLoading(false))
    return () => { active = false }
  }, [])

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase()
    return needle ? companies.filter((company) => `${company.companyName} ${company.industry || ''} ${company.location || ''}`.toLowerCase().includes(needle)) : companies
  }, [companies, query])

  async function saveCompany(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    const form = new FormData(event.currentTarget)
    const payload = Object.fromEntries(['companyName', 'industry', 'website', 'location', 'description'].map((key) => [key, form.get(key).trim()]))
    try {
      if (editing.id) await companiesApi.update(editing.id, payload)
      else await companiesApi.create(payload)
      notify(editing.id ? 'Company updated.' : 'Company added.')
      setEditing(null)
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally { setBusy(false) }
  }

  async function removeCompany() {
    setBusy(true)
    try {
      await companiesApi.remove(deleting.id)
      notify('Company deleted.')
      setDeleting(null)
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally { setBusy(false) }
  }

  return (
    <div className="page-stack">
      <PageHeader eyebrow="EMPLOYER DIRECTORY" title="Companies" description="Maintain company records used by placement drives and document indexing." actions={<Button onClick={() => setEditing({ ...blankCompany })}><Plus size={17} /> Add company</Button>} />
      <div className="toolbar"><SearchField value={query} onChange={setQuery} placeholder="Search company, industry or location" /><span className="toolbar__count">{filtered.length} companies</span></div>
      <InlineError>{error}</InlineError>
      {loading ? <div className="panel"><Skeleton rows={4} /></div> : filtered.length ? (
        <div className="company-grid">
          {filtered.map((company) => (
            <article className="company-card" key={company.id}>
              <div className="company-card__top"><span className="company-mark company-mark--large">{company.companyName?.slice(0, 1).toUpperCase()}</span><span className="record-id">#{company.id}</span></div>
              <h2>{company.companyName}</h2>
              <p>{company.industry || 'Industry not listed'}{company.location ? ` · ${company.location}` : ''}</p>
              {company.description && <p className="company-card__description">{company.description}</p>}
              {company.website && <a className="company-website" href={company.website.startsWith('http') ? company.website : `https://${company.website}`} target="_blank" rel="noreferrer">{company.website}</a>}
              <div className="company-card__actions"><Button size="small" variant="secondary" onClick={() => setEditing(company)}>Edit details</Button><Button size="small" variant="ghost-danger" onClick={() => setDeleting(company)}>Delete</Button></div>
            </article>
          ))}
        </div>
      ) : error ? <EmptyState icon={Building2} title="Companies unavailable">Company data could not be loaded.</EmptyState> : <EmptyState icon={Building2} title={query ? 'No matching companies' : 'No companies yet'}>{query ? 'Try a different search.' : 'Add a company to start managing drives and documents.'}</EmptyState>}
      {editing && (
        <Modal title={editing.id ? 'Edit company' : 'Add company'} onClose={() => setEditing(null)} wide>
          <form className="form-stack" onSubmit={saveCompany}>
            <Field label="Company name" name="companyName" defaultValue={editing.companyName} required />
            <div className="form-grid"><Field label="Industry" name="industry" defaultValue={editing.industry} /><Field label="Location" name="location" defaultValue={editing.location} /></div>
            <Field label="Website" name="website" type="url" defaultValue={editing.website} placeholder="https://example.com" />
            <Field as="textarea" label="Description" name="description" rows="4" defaultValue={editing.description} />
            <InlineError>{error}</InlineError>
            <div className="form-actions"><Button variant="secondary" type="button" onClick={() => setEditing(null)}>Cancel</Button><Button type="submit" disabled={busy}>{busy ? 'Saving…' : 'Save company'}</Button></div>
          </form>
        </Modal>
      )}
      {deleting && <ConfirmDialog title="Delete company?" message={`Delete ${deleting.companyName}? The backend may reject deletion if placement drives or documents still reference this company.`} onCancel={() => setDeleting(null)} onConfirm={removeCompany} busy={busy} />}
    </div>
  )
}
