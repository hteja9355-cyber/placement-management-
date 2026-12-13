import { useCallback, useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { authApi } from '../api/services'
import { SESSION_KEY } from '../api/client'
import { AuthContext } from './AuthContextValue'

function readSession() {
  try {
    const saved = sessionStorage.getItem(SESSION_KEY)
    if (!saved) return null
    const session = JSON.parse(saved)
    if (!session?.token || !session?.user || session.expiresAt <= Date.now()) {
      sessionStorage.removeItem(SESSION_KEY)
      return null
    }
    return session
  } catch {
    sessionStorage.removeItem(SESSION_KEY)
    return null
  }
}

export function AuthProvider({ children }) {
  const [session, setSession] = useState(readSession)
  const navigate = useNavigate()

  const logout = useCallback(() => {
    sessionStorage.removeItem(SESSION_KEY)
    setSession(null)
    navigate('/login', { replace: true })
  }, [navigate])

  const login = useCallback(async (credentials) => {
    const response = await authApi.login(credentials)
    const nextSession = {
      token: response.token,
      expiresAt: Date.now() + response.expiresIn * 1000,
      user: response.user,
    }
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(nextSession))
    setSession(nextSession)
    return response.user
  }, [])

  useEffect(() => {
    const handleExpired = () => {
      sessionStorage.removeItem(SESSION_KEY)
      setSession(null)
      navigate('/login', { replace: true, state: { expired: true } })
    }
    window.addEventListener('campus:session-expired', handleExpired)
    return () => window.removeEventListener('campus:session-expired', handleExpired)
  }, [navigate])

  useEffect(() => {
    if (!session) return undefined
    const delay = Math.max(0, session.expiresAt - Date.now())
    const timeout = window.setTimeout(() => {
      window.dispatchEvent(new Event('campus:session-expired'))
    }, Math.min(delay, 2147483000))
    return () => window.clearTimeout(timeout)
  }, [session])

  const value = useMemo(
    () => ({ session, user: session?.user ?? null, login, logout }),
    [session, login, logout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
