import { useEffect, useState } from 'react'
import { ArrowRight, BriefcaseBusiness, Building2, FileText, GraduationCap, Users } from 'lucide-react'
import { Link } from 'react-router-dom'
import { applicationsApi, companyDocumentsApi, companiesApi, drivesApi, studentsApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { useAuth } from '../context/useAuth'
import {
  EmptyState, InlineError, LoadingState, PageHeader, Panel, StatusBadge,
} from '../components/UI'
import { formatDate, getCompanyName } from '../utils/format'

function Metric({ label, value, note, icon: Icon }) {
  return (
    <div className="metric">
      <div className="metric__top"><span>{label}</span><Icon size={18} /></div>
      <strong>{value}</strong>
      <small>{note}</small>
    </div>
  )
}

export function StudentDashboard() {
  const { user } = useAuth()
  const [data, setData] = useState({ profile: null, drives: null, applications: null })
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    let active = true
    Promise.allSettled([studentsApi.me(), drivesApi.list(), applicationsApi.mine()])
      .then(([profileResult, drivesResult, applicationsResult]) => {
        if (!active) return
        const failures = [profileResult, drivesResult, applicationsResult].filter((item) => item.status === 'rejected')
        setData({
          profile: profileResult.status === 'fulfilled' ? profileResult.value : null,
          drives: drivesResult.status === 'fulfilled' ? drivesResult.value : null,
          applications: applicationsResult.status === 'fulfilled' ? applicationsResult.value : null,
        })
        if (failures.length) setError(getErrorMessage(failures[0].reason))
      })
      .finally(() => active && setLoading(false))
    return () => { active = false }
  }, [])

  const latestApplications = [...(data.applications || [])].sort((a, b) => String(b.applicationDate).localeCompare(String(a.applicationDate))).slice(0, 5)
  const openDrives = (data.drives || []).filter((drive) => !drive.applicationDeadline || drive.applicationDeadline >= new Date().toISOString().slice(0, 10))

  return (
    <div className="page-stack">
      <PageHeader eyebrow="STUDENT WORKSPACE" title={`Good to see you${data.profile?.fullName ? `, ${data.profile.fullName.split(' ')[0]}` : ''}.`} description="A clear view of your placement activity and upcoming opportunities." />
      {error && <InlineError>{error}</InlineError>}
      {loading ? <LoadingState label="Loading your placement overview" /> : (
        <>
          <section className="welcome-strip">
            <div className="welcome-strip__copy">
              <span className="eyebrow eyebrow--light">YOUR PLACEMENT JOURNEY</span>
              <h2>{data.profile?.department || 'Student'} · Class of {data.profile?.graduationYear || '—'}</h2>
              <p>{data.profile?.cgpa != null ? `CGPA ${data.profile.cgpa} · ` : ''}Explore current drives and keep track of every application in one place.</p>
            </div>
            <Link className="welcome-strip__link" to="/student/drives">Explore drives <ArrowRight size={17} /></Link>
          </section>
          <div className="metrics-grid">
            <Metric label="Available drives" value={data.drives ? openDrives.length : '—'} note="Based on published deadlines" icon={BriefcaseBusiness} />
            <Metric label="Applications" value={data.applications ? data.applications.length : '—'} note="Your submitted applications" icon={FileText} />
            <Metric label="In review" value={data.applications ? data.applications.filter((application) => /review|pending/i.test(application.status || '')).length : '—'} note="Status reported by placement team" icon={GraduationCap} />
          </div>
          <div className="dashboard-grid">
            <Panel title="Recent applications" action={<Link className="subtle-link" to="/student/applications">View all <ArrowRight size={15} /></Link>}>
              {data.applications === null ? <EmptyState title="Applications unavailable">Application data could not be loaded.</EmptyState> : latestApplications.length ? (
                <div className="table-wrap">
                  <table className="data-table">
                    <thead><tr><th>Company & role</th><th>Applied</th><th>Status</th></tr></thead>
                    <tbody>{latestApplications.map((application) => (
                      <tr key={application.id}>
                        <td><strong>{getCompanyName(application.placementDrive)}</strong><small>{application.placementDrive?.jobRole || 'Placement drive'}</small></td>
                        <td>{formatDate(application.applicationDate)}</td>
                        <td><StatusBadge status={application.status} /></td>
                      </tr>
                    ))}</tbody>
                  </table>
                </div>
              ) : <EmptyState icon={FileText} title="No applications yet">When you apply to a drive, your application status will appear here.</EmptyState>}
            </Panel>
            <Panel title="Profile snapshot" className="profile-snapshot">
              {data.profile ? (
                <>
                  <div className="snapshot-name"><span className="avatar avatar--large">{data.profile.fullName?.split(/\s+/).slice(0, 2).map((part) => part[0]).join('').toUpperCase()}</span><div><strong>{data.profile.fullName}</strong><span>{data.profile.email}</span></div></div>
                  <dl className="detail-list">
                    <div><dt>Roll number</dt><dd>{data.profile.rollNumber || '—'}</dd></div>
                    <div><dt>Department</dt><dd>{data.profile.department || '—'}</dd></div>
                    <div><dt>Graduation year</dt><dd>{data.profile.graduationYear || '—'}</dd></div>
                    <div><dt>CGPA</dt><dd>{data.profile.cgpa ?? '—'}</dd></div>
                  </dl>
                  <Link className="subtle-link" to="/student/profile">View profile <ArrowRight size={15} /></Link>
                </>
              ) : <EmptyState title="Profile unavailable">The backend did not return your student record.</EmptyState>}
            </Panel>
          </div>
          <Panel title="Upcoming placement opportunities" action={<Link className="subtle-link" to="/student/drives">Browse drives <ArrowRight size={15} /></Link>}>
            {data.drives === null ? <EmptyState title="Placement drives unavailable">Drive data could not be loaded.</EmptyState> : openDrives.length ? (
              <div className="opportunity-list">
                {openDrives.slice(0, 4).map((drive) => (
                  <Link className="opportunity-row" to="/student/drives" key={drive.id}>
                    <span className="company-mark">{getCompanyName(drive).slice(0, 1).toUpperCase()}</span>
                    <span className="opportunity-row__main"><strong>{getCompanyName(drive)}</strong><small>{drive.jobRole}</small></span>
                    <span className="opportunity-row__meta">{drive.packageLpa != null ? `${drive.packageLpa} LPA` : 'Package not listed'}</span>
                    <span className="opportunity-row__date">{drive.applicationDeadline ? `Deadline ${formatDate(drive.applicationDeadline)}` : 'No deadline listed'}</span>
                    <ArrowRight size={16} />
                  </Link>
                ))}
              </div>
            ) : <EmptyState icon={BriefcaseBusiness} title="No drives available">Published placement drives will appear here when available.</EmptyState>}
          </Panel>
        </>
      )}
      {!data.profile && user?.studentId == null && !loading && <p className="field__hint">This account is not linked to a student record.</p>}
    </div>
  )
}

export function AdminDashboard() {
  const [data, setData] = useState({ students: null, companies: null, drives: null, applications: null, documents: null })
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    let active = true
    Promise.allSettled([
      studentsApi.list(), companiesApi.list(), drivesApi.list(),
      applicationsApi.list(), companyDocumentsApi.list(),
    ]).then((results) => {
      if (!active) return
      const keys = ['students', 'companies', 'drives', 'applications', 'documents']
      const next = {}
      results.forEach((result, index) => { next[keys[index]] = result.status === 'fulfilled' ? result.value : null })
      setData(next)
      const firstFailure = results.find((result) => result.status === 'rejected')
      if (firstFailure) setError(getErrorMessage(firstFailure.reason))
    }).finally(() => active && setLoading(false))
    return () => { active = false }
  }, [])

  return (
    <div className="page-stack">
      <PageHeader eyebrow="ADMINISTRATION" title="Placement overview" description="A live snapshot of records currently managed by the placement office." />
      {error && <InlineError>{error}</InlineError>}
      {loading ? <LoadingState label="Loading management overview" /> : (
        <>
          <div className="metrics-grid metrics-grid--four">
            <Metric label="Students" value={data.students?.length ?? '—'} note="Student records" icon={Users} />
            <Metric label="Companies" value={data.companies?.length ?? '—'} note="Company records" icon={Building2} />
            <Metric label="Placement drives" value={data.drives?.length ?? '—'} note="Published drive records" icon={BriefcaseBusiness} />
            <Metric label="Applications" value={data.applications?.length ?? '—'} note="Submitted applications" icon={FileText} />
          </div>
          <div className="dashboard-grid dashboard-grid--admin">
            <Panel title="Recent applications" action={<Link className="subtle-link" to="/admin/applications">Manage applications <ArrowRight size={15} /></Link>}>
              {data.applications === null ? <EmptyState title="Applications unavailable">Application data could not be loaded.</EmptyState> : data.applications.length ? (
                <div className="table-wrap"><table className="data-table">
                  <thead><tr><th>Student</th><th>Company & role</th><th>Applied</th><th>Status</th></tr></thead>
                  <tbody>{[...data.applications].slice(-6).reverse().map((application) => (
                    <tr key={application.id}>
                      <td><strong>{application.student?.fullName || `Student #${application.student?.id ?? '—'}`}</strong><small>{application.student?.rollNumber || '—'}</small></td>
                      <td><strong>{getCompanyName(application.placementDrive)}</strong><small>{application.placementDrive?.jobRole || '—'}</small></td>
                      <td>{formatDate(application.applicationDate)}</td>
                      <td><StatusBadge status={application.status} /></td>
                    </tr>
                  ))}</tbody>
                </table></div>
              ) : <EmptyState icon={FileText} title="No application records">Applications will be listed here as students submit them.</EmptyState>}
            </Panel>
            <Panel title="Management shortcuts">
              <div className="shortcut-list">
                <Link to="/admin/students"><span className="shortcut-icon"><Users size={18} /></span><span><strong>Manage students</strong><small>Review student records</small></span><ArrowRight size={16} /></Link>
                <Link to="/admin/companies"><span className="shortcut-icon"><Building2 size={18} /></span><span><strong>Manage companies</strong><small>Maintain the employer directory</small></span><ArrowRight size={16} /></Link>
                <Link to="/admin/drives"><span className="shortcut-icon"><BriefcaseBusiness size={18} /></span><span><strong>Manage placement drives</strong><small>Publish eligibility and deadlines</small></span><ArrowRight size={16} /></Link>
                <Link to="/admin/documents"><span className="shortcut-icon"><FileText size={18} /></span><span><strong>Company documents</strong><small>{data.documents?.length ?? '—'} document records</small></span><ArrowRight size={16} /></Link>
              </div>
            </Panel>
          </div>
        </>
      )}
    </div>
  )
}
