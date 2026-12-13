import { api } from './client'

const data = (promise) => promise.then((response) => response.data)

export const authApi = {
  login: (payload) => data(api.post('/auth/login', payload)),
  register: (payload) => data(api.post('/auth/register', payload)),
}

export const studentsApi = {
  list: () => data(api.get('/students')),
  get: (id) => data(api.get(`/students/${id}`)),
  me: () => data(api.get('/students/me')),
  create: (payload) => data(api.post('/students', payload)),
  update: (id, payload) => data(api.put(`/students/${id}`, payload)),
  remove: (id) => data(api.delete(`/students/${id}`)),
}

export const companiesApi = {
  list: () => data(api.get('/companies')),
  get: (id) => data(api.get(`/companies/${id}`)),
  create: (payload) => data(api.post('/companies', payload)),
  update: (id, payload) => data(api.put(`/companies/${id}`, payload)),
  remove: (id) => data(api.delete(`/companies/${id}`)),
}

export const drivesApi = {
  list: () => data(api.get('/placement-drives')),
  get: (id) => data(api.get(`/placement-drives/${id}`)),
  create: (payload) => data(api.post('/placement-drives', payload)),
  update: (id, payload) => data(api.put(`/placement-drives/${id}`, payload)),
  remove: (id) => data(api.delete(`/placement-drives/${id}`)),
}

export const applicationsApi = {
  list: () => data(api.get('/applications')),
  mine: () => data(api.get('/applications/mine')),
  byDrive: (id) => data(api.get(`/applications/drive/${id}`)),
  apply: (payload) => data(api.post('/applications', payload)),
  updateStatus: (id, status) => data(api.patch(`/applications/${id}/status`, { status })),
  remove: (id) => data(api.delete(`/applications/${id}`)),
}

export const companyDocumentsApi = {
  list: () => data(api.get('/company-documents')),
  byCompany: (companyId) => data(api.get(`/company-documents/company/${companyId}`)),
  upload: (companyId, file, onUploadProgress) => {
    const formData = new FormData()
    formData.append('companyId', companyId)
    formData.append('file', file)
    return data(api.post('/company-documents/upload', formData, { onUploadProgress }))
  },
  remove: (id) => data(api.delete(`/company-documents/${id}`)),
}

export const assistantApi = {
  createConversation: () => data(api.post('/assistant/conversations')),
  ask: (payload) => data(api.post('/assistant/ask', payload)),
  history: (conversationId) =>
    data(api.get(`/assistant/conversations/${conversationId}/history`)),
  removeConversation: (conversationId) =>
    data(api.delete(`/assistant/conversations/${conversationId}`)),
}
