import { useEffect, useMemo, useState } from 'react'
import { FileText, UploadCloud } from 'lucide-react'
import { companiesApi, companyDocumentsApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { useToast } from '../context/useToast'
import {
  Button, ConfirmDialog, EmptyState, InlineError,
  PageHeader, Skeleton,
} from '../components/UI'
import { formatDate } from '../utils/format'

const MAX_FILE_BYTES = 10 * 1024 * 1024

function formatBytes(bytes) {
  if (bytes == null) return '—'
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

export default function AdminDocumentsPage() {
  const notify = useToast()
  const [documents, setDocuments] = useState([])
  const [companies, setCompanies] = useState([])
  const [selectedCompany, setSelectedCompany] = useState('')
  const [file, setFile] = useState(null)
  const [loading, setLoading] = useState(true)
  const [uploading, setUploading] = useState(false)
  const [progress, setProgress] = useState(0)
  const [error, setError] = useState('')
  const [deleting, setDeleting] = useState(null)
  const [busy, setBusy] = useState(false)

  async function load() {
    setLoading(true)
    setError('')
    const [documentsResult, companiesResult] = await Promise.allSettled([companyDocumentsApi.list(), companiesApi.list()])
    setDocuments(documentsResult.status === 'fulfilled' ? documentsResult.value : [])
    setCompanies(companiesResult.status === 'fulfilled' ? companiesResult.value : [])
    const failed = [documentsResult, companiesResult].find((result) => result.status === 'rejected')
    if (failed) setError(getErrorMessage(failed.reason))
    setLoading(false)
  }
  useEffect(() => {
    let active = true
    Promise.allSettled([companyDocumentsApi.list(), companiesApi.list()]).then((results) => {
      if (!active) return
      setDocuments(results[0].status === 'fulfilled' ? results[0].value : [])
      setCompanies(results[1].status === 'fulfilled' ? results[1].value : [])
      const failed = results.find((result) => result.status === 'rejected')
      if (failed) setError(getErrorMessage(failed.reason))
    }).finally(() => active && setLoading(false))
    return () => { active = false }
  }, [])

  const companyNames = useMemo(() => new Map(companies.map((company) => [company.id, company.companyName])), [companies])

  async function upload(event) {
    event.preventDefault()
    const formElement = event.currentTarget
    setError('')
    if (!selectedCompany) return setError('Select a company for this document.')
    if (!file) return setError('Choose a PDF to upload.')
    if (!file.name.toLowerCase().endsWith('.pdf') || (file.type && file.type !== 'application/pdf')) {
      return setError('Choose a PDF file.')
    }
    if (file.size > MAX_FILE_BYTES) return setError('The PDF exceeds the default 10 MB upload limit.')

    setUploading(true)
    setProgress(0)
    try {
      await companyDocumentsApi.upload(selectedCompany, file, (eventProgress) => {
        if (eventProgress.total) setProgress(Math.round((eventProgress.loaded * 100) / eventProgress.total))
      })
      notify('PDF uploaded. Indexing is handled asynchronously by the backend.')
      setFile(null)
      formElement.reset()
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally {
      setUploading(false)
      setProgress(0)
    }
  }

  async function removeDocument() {
    setBusy(true)
    try {
      await companyDocumentsApi.remove(deleting.id)
      notify('Document deletion accepted by the backend.')
      setDeleting(null)
      await load()
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally { setBusy(false) }
  }

  return (
    <div className="page-stack">
      <PageHeader eyebrow="DOCUMENT LIBRARY" title="Company documents" description="Upload placement PDFs through Spring Boot. The indexing and deletion status is not exposed by the current API." />
      <InlineError>{error}</InlineError>
      <form className="upload-panel" onSubmit={upload}>
        <div className="upload-panel__intro"><span className="upload-icon"><UploadCloud size={21} /></span><div><h2>Upload a company PDF</h2><p>PDF only · Up to 10 MB by default. Spring Boot stores the file and queues indexing.</p></div></div>
        <div className="upload-controls">
          <label className="field upload-company">
            <span className="field__label">Company</span>
            <select className="input" value={selectedCompany} onChange={(event) => setSelectedCompany(event.target.value)} required>
              <option value="">Select a company</option>
              {companies.map((company) => <option key={company.id} value={company.id}>{company.companyName}</option>)}
            </select>
          </label>
          <label className="file-picker">
            <span className="field__label">PDF file</span>
            <input type="file" accept="application/pdf,.pdf" onChange={(event) => setFile(event.target.files?.[0] || null)} />
            {file && <span className="file-picker__name">{file.name} · {formatBytes(file.size)}</span>}
          </label>
          <Button type="submit" disabled={uploading || !companies.length}>{uploading ? `Uploading ${progress}%` : 'Upload PDF'}</Button>
        </div>
        {uploading && <div className="progress-track"><span style={{ width: `${progress}%` }} /></div>}
      </form>
      {loading ? <div className="panel"><Skeleton rows={4} /></div> : documents.length ? (
        <div className="panel table-panel"><div className="table-wrap"><table className="data-table">
          <thead><tr><th>Document</th><th>Company</th><th>Size</th><th>Uploaded</th><th>Actions</th></tr></thead>
          <tbody>{documents.map((document) => (
            <tr key={document.id}><td><span className="document-cell"><span className="file-icon"><FileText size={17} /></span><span><strong>{document.originalFileName}</strong><small>PDF · #{document.id}</small></span></span></td>
              <td>{companyNames.get(document.companyId) || `Company #${document.companyId}`}</td><td>{formatBytes(document.fileSize)}</td><td>{formatDate(document.uploadedAt)}</td>
              <td><Button size="small" variant="ghost-danger" onClick={() => setDeleting(document)}>Delete</Button></td>
            </tr>
          ))}</tbody>
        </table></div></div>
      ) : error ? <EmptyState icon={FileText} title="Document records unavailable">Document or company data could not be loaded.</EmptyState> : <EmptyState icon={FileText} title="No documents uploaded">Upload a company PDF to make it available for indexing.</EmptyState>}
      <p className="field__hint">Document metadata does not include an indexing status, so this page does not imply that background indexing has completed.</p>
      {deleting && <ConfirmDialog title="Delete company document?" message={`Delete "${deleting.originalFileName}"? Spring Boot coordinates filesystem cleanup and queues ChromaDB deletion; completion status is not available here.`} onCancel={() => setDeleting(null)} onConfirm={removeDocument} busy={busy} />}
    </div>
  )
}
