import { useEffect, useState } from 'react'
import { Mail, UserRound } from 'lucide-react'
import { studentsApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { EmptyState, InlineError, LoadingState, PageHeader, Panel } from '../components/UI'

export default function ProfilePage() {
  const [profile, setProfile] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    studentsApi.me().then(setProfile).catch((requestError) => setError(getErrorMessage(requestError))).finally(() => setLoading(false))
  }, [])

  return (
    <div className="page-stack">
      <PageHeader eyebrow="STUDENT RECORD" title="My profile" description="Your student information as held by the placement system." />
      <InlineError>{error}</InlineError>
      {loading ? <LoadingState label="Loading your profile" /> : profile ? (
        <Panel className="profile-panel">
          <div className="profile-hero">
            <span className="avatar avatar--xl">{profile.fullName?.split(/\s+/).slice(0, 2).map((part) => part[0]).join('').toUpperCase()}</span>
            <div><h2>{profile.fullName || 'Student'}</h2><p><Mail size={15} />{profile.email || 'Email not provided'}</p></div>
          </div>
          <div className="profile-fields">
            <div><span>Roll number</span><strong>{profile.rollNumber || '—'}</strong></div>
            <div><span>Department</span><strong>{profile.department || '—'}</strong></div>
            <div><span>Graduation year</span><strong>{profile.graduationYear || '—'}</strong></div>
            <div><span>CGPA</span><strong>{profile.cgpa ?? '—'}</strong></div>
          </div>
          <div className="notice notice--info profile-note"><UserRound size={17} /><span>Profile editing is not available in the current backend API. Contact the placement office to update your student record.</span></div>
        </Panel>
      ) : !error ? <EmptyState title="No profile found">This account may not be linked to a student record.</EmptyState> : null}
    </div>
  )
}
