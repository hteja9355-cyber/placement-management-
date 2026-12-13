import { useEffect, useMemo, useState } from 'react'
import { BriefcaseBusiness, Plus } from 'lucide-react'
import { companiesApi, drivesApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { useToast } from '../context/useToast'
import {
  Button, ConfirmDialog, EmptyState, Field,
  InlineError, Modal, PageHeader, SearchField, Skeleton,
} from '../components/UI'
import { formatDate, formatLpa, getCompanyName } from '../utils/format'

const blankDrive = {
  companyId: '', jobRole: '', description: '', location: '', packageLpa: '',
  minimumCgpa: '', eligibleDepartments: '', graduationYear: '', applicationDeadline: '',
}

export default function AdminDrivesPage() {
  const notify = useToast()
  const [drives, setDrives] = useState([])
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
    const [driveResult, companyResult] = await Promise.allSettled([drivesApi.list(), companiesApi.list()])
    setDrives(driveResult.status === 'fulfilled' ? driveResult.value : [])
    setCompanies(companyResult.status === 'fulfilled' ? companyResult.value : [])
    const failed = [driveResult, companyResult].find((result) => result.status === 'rejected')
    if (failed) setError(getErrorMessage(failed.reason))
    setLoading(false)
  }
  useEffect(() => {
    let active = true
    Promise.allSettled([drivesApi.list(), companiesApi.list()]).then((results) => {
      if (!active) return
      setDrives(results[0].status === 'fulfilled' ? results[0].value : [])
      setCompanies(results[1].status === 'fulfilled' ? results[1].value : [])
      const failed = results.find((result) => result.status === 'rejected')
      if (failed) setError(getErrorMessage(failed.reason))
    }).finally(() => active && setLoading(false))
    return () => { active = false }
  }, [])

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase()
    return needle ? drives.filter((drive) => `${getCompanyName(drive)} ${drive.jobRole} ${drive.location || ''}`.toLowerCase().includes(needle)) : drives
  }, [drives, query])

  function openForm(drive = null) {
    setError('')
    setEditing(drive ? {
      ...drive,
      companyId: drive.company?.id ?? drive.companyId ?? '',
      packageLpa: drive.packageLpa ?? '',
      minimumCgpa: drive.minimumCgpa ?? '',
      graduationYear: drive.graduationYear ?? '',
      applicationDeadline: drive.applicationDeadline ?? '',
    } : { ...blankDrive })
  }

  async function saveDrive(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    const form = new FormData(event.currentTarget)
    const numberOrNull = (value) => value === '' ? null : Number(value)
    const payload = {
      companyId: Number(form.get('companyId')),
      jobRole: form.get('jobRole').trim(),
      description: form.get('description').trim() || null,
      location: form.get('location').trim() || null,
      packageLpa: numberOrNull(form.get('packageLpa')),
      minimumCgpa: numberOrNull(form.get('minimumCgpa')),
      eligibleDepartments: form.get('eligibleDepartments').trim() || null,
      graduationYear: numberOrNull(form.get('graduationYear')),
      applicationDeadline: form.get('applicationDeadline') || null,
    }
    try {
      if (editing.id) await drivesApi.update(editing.id, payload)
      else await drivesApi.create(payload)
      notify(editing.id ? 'Placement drive updated.' : 'Placement drive created.')
      setEditing(null)
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally { setBusy(false) }
  }

  async function removeDrive() {
    setBusy(true)
    try {
      await drivesApi.remove(deleting.id)
      notify('Placement drive deleted.')
      setDeleting(null)
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally { setBusy(false) }
  }

  return (
    <div className="page-stack">
      <PageHeader eyebrow="OPPORTUNITY SETUP" title="Placement drives" description="Configure the job details and eligibility data enforced by the placement service." actions={<Button onClick={() => openForm()} disabled={!companies.length}><Plus size={17} /> Add drive</Button>} />
      {!companies.length && !loading && <div className="notice notice--info">Create a company record before adding a placement drive.</div>}
      <div className="toolbar"><SearchField value={query} onChange={setQuery} placeholder="Search role, company or location" /><span className="toolbar__count">{filtered.length} drives</span></div>
      <InlineError>{error}</InlineError>
      {loading ? <div className="panel"><Skeleton rows={5} /></div> : filtered.length ? (
        <div className="panel table-panel"><div className="table-wrap"><table className="data-table">
          <thead><tr><th>Company & role</th><th>Package</th><th>Minimum CGPA</th><th>Graduation year</th><th>Deadline</th><th>Actions</th></tr></thead>
          <tbody>{filtered.map((drive) => (
            <tr key={drive.id}><td><strong>{getCompanyName(drive)}</strong><small>{drive.jobRole}{drive.location ? ` · ${drive.location}` : ''}</small></td>
              <td>{formatLpa(drive.packageLpa)}</td><td>{drive.minimumCgpa ?? '—'}</td><td>{drive.graduationYear ?? '—'}</td><td>{formatDate(drive.applicationDeadline)}</td>
              <td><div className="table-actions"><Button size="small" variant="ghost" onClick={() => openForm(drive)}>Edit</Button><Button size="small" variant="ghost-danger" onClick={() => setDeleting(drive)}>Delete</Button></div></td>
            </tr>
          ))}</tbody>
        </table></div></div>
      ) : error ? <EmptyState icon={BriefcaseBusiness} title="Placement drives unavailable">Drive or company data could not be loaded.</EmptyState> : <EmptyState icon={BriefcaseBusiness} title={query ? 'No matching drives' : 'No placement drives'}>{query ? 'Try another search.' : 'Create a drive to make an opportunity available to students.'}</EmptyState>}
      {editing && (
        <Modal title={editing.id ? 'Edit placement drive' : 'Create placement drive'} onClose={() => setEditing(null)} wide>
          <form className="form-stack" onSubmit={saveDrive}>
            <Field as="select" label="Company" name="companyId" defaultValue={editing.companyId} required>
              <option value="" disabled>Select a company</option>
              {companies.map((company) => <option value={company.id} key={company.id}>{company.companyName}</option>)}
            </Field>
            <Field label="Job role" name="jobRole" defaultValue={editing.jobRole} required />
            <Field as="textarea" label="Description" name="description" rows="3" defaultValue={editing.description} />
            <div className="form-grid"><Field label="Location" name="location" defaultValue={editing.location} /><Field label="Package (LPA)" name="packageLpa" type="number" step="any" min="0" defaultValue={editing.packageLpa} /></div>
            <div className="form-grid"><Field label="Minimum CGPA" name="minimumCgpa" type="number" step="any" min="0" defaultValue={editing.minimumCgpa} /><Field label="Eligible departments" name="eligibleDepartments" defaultValue={editing.eligibleDepartments} hint="Use the comma-separated format accepted by the backend." /></div>
            <div className="form-grid"><Field label="Graduation year" name="graduationYear" type="number" step="1" defaultValue={editing.graduationYear} /><Field label="Application deadline" name="applicationDeadline" type="date" defaultValue={editing.applicationDeadline} /></div>
            <InlineError>{error}</InlineError>
            <div className="form-actions"><Button variant="secondary" type="button" onClick={() => setEditing(null)}>Cancel</Button><Button type="submit" disabled={busy}>{busy ? 'Saving…' : 'Save drive'}</Button></div>
          </form>
        </Modal>
      )}
      {deleting && <ConfirmDialog title="Delete placement drive?" message={`Delete ${getCompanyName(deleting)} — ${deleting.jobRole}? Existing applications may prevent deletion.`} onCancel={() => setDeleting(null)} onConfirm={removeDrive} busy={busy} />}
    </div>
  )
}
