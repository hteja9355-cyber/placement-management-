import { useEffect, useMemo, useState } from 'react'
import { Plus, Users } from 'lucide-react'
import { studentsApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { useToast } from '../context/useToast'
import {
  Button, ConfirmDialog, EmptyState, Field, InlineError,
  Modal, PageHeader, SearchField, Skeleton,
} from '../components/UI'

const blankStudent = { fullName: '', email: '', rollNumber: '', department: '', cgpa: '', graduationYear: '' }

export default function AdminStudentsPage() {
  const notify = useToast()
  const [students, setStudents] = useState([])
  const [query, setQuery] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [editing, setEditing] = useState(null)
  const [deleting, setDeleting] = useState(null)
  const [busy, setBusy] = useState(false)

  async function load() {
    setLoading(true)
    setError('')
    try { setStudents(await studentsApi.list()) } catch (requestError) { setError(getErrorMessage(requestError)) } finally { setLoading(false) }
  }

  useEffect(() => {
    let active = true
    studentsApi.list().then((items) => {
      if (active) setStudents(items)
    }).catch((requestError) => {
      if (active) setError(getErrorMessage(requestError))
    }).finally(() => active && setLoading(false))
    return () => { active = false }
  }, [])

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase()
    return needle ? students.filter((student) => `${student.fullName} ${student.email} ${student.rollNumber} ${student.department}`.toLowerCase().includes(needle)) : students
  }, [students, query])

  function openForm(student = null) {
    setError('')
    setEditing(student || { ...blankStudent })
  }

  async function saveStudent(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    const form = new FormData(event.currentTarget)
    const cgpa = form.get('cgpa')
    const payload = {
      fullName: form.get('fullName').trim(),
      email: form.get('email').trim(),
      rollNumber: form.get('rollNumber').trim(),
      department: form.get('department').trim(),
      cgpa: cgpa === '' ? null : Number(cgpa),
      graduationYear: Number(form.get('graduationYear')),
    }
    try {
      if (editing.id) await studentsApi.update(editing.id, payload)
      else await studentsApi.create(payload)
      notify(editing.id ? 'Student record updated.' : 'Student record created.')
      setEditing(null)
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally {
      setBusy(false)
    }
  }

  async function removeStudent() {
    setBusy(true)
    try {
      await studentsApi.remove(deleting.id)
      notify('Student record deleted.')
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
      <PageHeader eyebrow="ADMINISTRATION" title="Students" description="Create and maintain student records used for placement eligibility and account registration." actions={<Button onClick={() => openForm()}><Plus size={17} /> Add student</Button>} />
      <div className="toolbar"><SearchField value={query} onChange={setQuery} placeholder="Search name, email, roll number" /><span className="toolbar__count">{filtered.length} students</span></div>
      <InlineError>{error}</InlineError>
      {loading ? <div className="panel"><Skeleton rows={5} /></div> : filtered.length ? (
        <div className="panel table-panel"><div className="table-wrap"><table className="data-table">
          <thead><tr><th>Student</th><th>Roll number</th><th>Department</th><th>Graduation</th><th>CGPA</th><th>Actions</th></tr></thead>
          <tbody>{filtered.map((student) => (
            <tr key={student.id}>
              <td><strong>{student.fullName}</strong><small>{student.email}</small></td>
              <td>{student.rollNumber}</td><td>{student.department}</td>
              <td>{student.graduationYear}</td><td>{student.cgpa ?? '—'}</td>
              <td><div className="table-actions"><Button size="small" variant="ghost" onClick={() => openForm(student)}>Edit</Button><Button size="small" variant="ghost-danger" onClick={() => setDeleting(student)}>Delete</Button></div></td>
            </tr>
          ))}</tbody>
        </table></div></div>
      ) : error ? <EmptyState icon={Users} title="Student records unavailable">Student data could not be loaded.</EmptyState> : <EmptyState icon={Users} title={query ? 'No matching students' : 'No student records'}>{query ? 'Try another search.' : 'Create a student record before the student account is registered.'}</EmptyState>}
      {editing && (
        <Modal title={editing.id ? 'Edit student record' : 'Add student record'} onClose={() => setEditing(null)}>
          <form className="form-stack" onSubmit={saveStudent}>
            <Field label="Full name" name="fullName" defaultValue={editing.fullName} required />
            <Field label="Email address" name="email" type="email" defaultValue={editing.email} required />
            <Field label="Roll number" name="rollNumber" defaultValue={editing.rollNumber} required />
            <Field label="Department" name="department" defaultValue={editing.department} required />
            <div className="form-grid">
              <Field label="CGPA" name="cgpa" type="number" step="any" min="0" defaultValue={editing.cgpa ?? ''} />
              <Field label="Graduation year" name="graduationYear" type="number" step="1" defaultValue={editing.graduationYear ?? ''} required />
            </div>
            <InlineError>{error}</InlineError>
            <div className="form-actions"><Button variant="secondary" type="button" onClick={() => setEditing(null)}>Cancel</Button><Button type="submit" disabled={busy}>{busy ? 'Saving…' : 'Save student'}</Button></div>
          </form>
        </Modal>
      )}
      {deleting && <ConfirmDialog title="Delete student record?" message={`Delete ${deleting.fullName} and its linked login account, if present? The backend may reject deletion while dependent placement records exist.`} onCancel={() => setDeleting(null)} onConfirm={removeStudent} busy={busy} />}
    </div>
  )
}
