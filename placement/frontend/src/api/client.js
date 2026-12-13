import axios from 'axios'

const SESSION_KEY = 'campus-placement-session'

export const api = axios.create({
  baseURL: '/api/v1',
  timeout: 20000,
})

api.interceptors.request.use((config) => {
  const rawSession = sessionStorage.getItem(SESSION_KEY)
  if (!rawSession) return config

  try {
    const session = JSON.parse(rawSession)
    if (session?.token && session.expiresAt > Date.now()) {
      config.headers.Authorization = `Bearer ${session.token}`
    }
  } catch {
    sessionStorage.removeItem(SESSION_KEY)
  }
  return config
})

api.interceptors.response.use(
  (response) => response,
  (error) => {
    const requestUrl = error.config?.url || ''
    if (error.response?.status === 401 && !requestUrl.startsWith('/auth/')) {
      sessionStorage.removeItem(SESSION_KEY)
      window.dispatchEvent(new Event('campus:session-expired'))
    }
    return Promise.reject(error)
  },
)

export function getErrorMessage(error) {
  if (error?.code === 'ECONNABORTED') {
    return 'The request took too long. Please try again.'
  }
  if (error?.response?.status >= 500) {
    return 'The service could not complete this request. Try again shortly.'
  }
  if (!error?.response) {
    return 'Unable to reach the placement service. Check that the backend is running.'
  }
  const body = error?.response?.data
  if (typeof body === 'string' && body.trim()) return body
  if (body?.message) return body.message
  if (body?.errors && typeof body.errors === 'object') {
    const firstError = Object.values(body.errors).flat().find(Boolean)
    if (firstError) return firstError
  }
  if (error.response.status === 403) return 'You do not have permission to do that.'
  if (error.response.status === 404) return 'The requested record could not be found.'
  return 'The request could not be completed. Review the details and try again.'
}

export { SESSION_KEY }
