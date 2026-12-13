import { useEffect, useMemo, useState } from 'react'
import { ArrowUpRight, BriefcaseBusiness, MapPin } from 'lucide-react'
import { applicationsApi, drivesApi, studentsApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { useToast } from '../context/useToast'
import {
  Button, EmptyState, InlineError,
  Modal, PageHeader, SearchField, Skeleton, StatusBadge,
} from '../components/UI'
import { formatDate, formatLpa, getCompanyName } from '../utils/format'

export default function DrivesPage() {
  const notify = useToast()
  const [drives, setDrives] = useState([])
  const [applications, setApplications] = useState([])
  const [profile, setProfile] = useState(null)
  const [selected, setSelected] = useState(null)
  const [query, setQuery] = useState('')
  const [loading, setLoading] = useState(true)
  const [applying, setApplying] = useState(false)
  const [error, setError] = useState('')

  async function load() {
    setLoading(true)
    setError('')
    const results = await Promise.allSettled([drivesApi.list(), applicationsApi.mine(), studentsApi.me()])
    setDrives(results[0].status === 'fulfilled' ? results[0].value : [])
    setApplications(results[1].status === 'fulfilled' ? results[1].value : [])
    setProfile(results[2].status === 'fulfilled' ? results[2].value : null)
    const failed = results.find((result) => result.status === 'rejected')
    if (failed) setError(getErrorMessage(failed.reason))
    setLoading(false)
  }

  useEffect(() => {
    let active = true
    Promise.allSettled([drivesApi.list(), applicationsApi.mine(), studentsApi.me()])
      .then((results) => {
        if (!active) return
        setDrives(results[0].status === 'fulfilled' ? results[0].value : [])
        setApplications(results[1].status === 'fulfilled' ? results[1].value : [])
        setProfile(results[2].status === 'fulfilled' ? results[2].value : null)
        const failed = results.find((result) => result.status === 'rejected')
        if (failed) setError(getErrorMessage(failed.reason))
      })
      .finally(() => active && setLoading(false))
    return () => { active = false }
  }, [])

  const appliedDriveIds = new Set(applications.map((application) => application.placementDrive?.id))
  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase()
    if (!needle) return drives
    return drives.filter((drive) => `${getCompanyName(drive)} ${drive.jobRole} ${drive.location || ''}`.toLowerCase().includes(needle))
  }, [drives, query])

  async function applyForDrive(drive) {
    if (!profile?.id) {
      setError('Your account is not linked to a student record, so an application cannot be submitted.')
      return
    }
    setApplying(true)
    setError('')
    try {
      await applicationsApi.apply({ studentId: profile.id, placementDriveId: drive.id })
      notify('Application submitted.')
      setSelected(null)
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally {
      setApplying(false)
    }
  }

  return (
    <div className="page-stack">
      <PageHeader eyebrow="OPPORTUNITIES" title="Placement drives" description="Explore opportunities published by your placement office. Final eligibility is checked by the backend when you apply." />
      <div className="toolbar">
        <SearchField value={query} onChange={setQuery} placeholder="Search company, role or location" />
        <span className="toolbar__count">{filtered.length} {filtered.length === 1 ? 'drive' : 'drives'}</span>
      </div>
      <InlineError>{error}</InlineError>
      {loading ? <div className="panel"><Skeleton rows={4} /></div> : filtered.length ? (
        <div className="drive-list">
          {filtered.map((drive) => (
            <article className="drive-row" key={drive.id}>
              <span className="company-mark company-mark--large">{getCompanyName(drive).slice(0, 1).toUpperCase()}</span>
              <div className="drive-row__company"><strong>{getCompanyName(drive)}</strong><span>{drive.jobRole}</span></div>
              <div className="drive-row__details">
                <span>{formatLpa(drive.packageLpa)}</span>
                <small><MapPin size={14} />{drive.location || 'Location not listed'}</small>
              </div>
              <div className="drive-row__deadline"><span>Application deadline</span><strong>{formatDate(drive.applicationDeadline)}</strong></div>
              <Button variant="secondary" size="small" onClick={() => setSelected(drive)}>View details <ArrowUpRight size={15} /></Button>
            </article>
          ))}
        </div>
      ) : error ? <EmptyState icon={BriefcaseBusiness} title="Placement drives unavailable">Drive data could not be loaded.</EmptyState> : <EmptyState icon={BriefcaseBusiness} title={query ? 'No matching drives' : 'No placement drives yet'}>{query ? 'Try another company, role or location.' : 'Published placement opportunities will appear here.'}</EmptyState>}
      {selected && (
        <Modal title="Placement drive details" onClose={() => setSelected(null)} wide footer={
          <>
            <Button variant="secondary" onClick={() => setSelected(null)}>Close</Button>
            {appliedDriveIds.has(selected.id)
              ? <Button variant="secondary" disabled><StatusBadge status="APPLIED" /></Button>
              : <Button onClick={() => applyForDrive(selected)} disabled={applying || !profile?.id}>{applying ? 'Submitting…' : 'Apply for this drive'}</Button>}
          </>
        }>
          <div className="drive-detail">
            <div className="drive-detail__heading"><span className="company-mark company-mark--large">{getCompanyName(selected).slice(0, 1).toUpperCase()}</span><div><h3>{selected.jobRole}</h3><p>{getCompanyName(selected)} · {selected.location || 'Location not listed'}</p></div></div>
            {selected.description && <p className="drive-detail__description">{selected.description}</p>}
            <div className="detail-grid">
              <div><span>Package</span><strong>{formatLpa(selected.packageLpa)}</strong></div>
              <div><span>Minimum CGPA</span><strong>{selected.minimumCgpa ?? 'Not specified'}</strong></div>
              <div><span>Eligible departments</span><strong>{selected.eligibleDepartments || 'Not specified'}</strong></div>
              <div><span>Graduation year</span><strong>{selected.graduationYear ?? 'Not specified'}</strong></div>
              <div><span>Application deadline</span><strong>{formatDate(selected.applicationDeadline)}</strong></div>
              <div><span>Drive ID</span><strong>#{selected.id}</strong></div>
            </div>
            <p className="field__hint">The placement service verifies eligibility and duplicate applications when you submit.</p>
          </div>
        </Modal>
      )}
    </div>
  )
}
