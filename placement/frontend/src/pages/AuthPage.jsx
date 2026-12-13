import { useState } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { Eye, EyeOff, GraduationCap, ShieldCheck } from 'lucide-react'
import { authApi } from '../api/services'
import { getErrorMessage } from '../api/client'
import { useAuth } from '../context/useAuth'
import { Button, Field, InlineError } from '../components/UI'

export default function AuthPage({ mode }) {
  const isRegister = mode === 'register'
  const { session, login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [showPassword, setShowPassword] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState(location.state?.registered ? 'Your account is ready. Sign in to continue.' : '')

  if (session?.user) return <Navigate to={session.user.role === 'ADMIN' ? '/admin' : '/student'} replace />

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')
    setNotice('')
    setBusy(true)
    const form = new FormData(event.currentTarget)
    const payload = Object.fromEntries(form.entries())

    try {
      if (isRegister) {
        await authApi.register({
          studentId: Number(payload.studentId),
          email: payload.email.trim(),
          rollNumber: payload.rollNumber.trim(),
          password: payload.password,
        })
        navigate('/login', { replace: true, state: { registered: true } })
      } else {
        const user = await login({ email: payload.email.trim(), password: payload.password })
        const destination = user.role === 'ADMIN' ? '/admin' : '/student'
        navigate(location.state?.from?.pathname || destination, { replace: true })
      }
    } catch (requestError) {
      setError(getErrorMessage(requestError))
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="auth-page">
      <section className="auth-story">
        <Link className="brand brand--auth" to="/login">
          <div className="brand__mark"><GraduationCap size={21} /></div>
          <div><strong>Campus</strong><span>Placement portal</span></div>
        </Link>
        <div className="auth-story__content">
          <span className="eyebrow eyebrow--light">CAREER SERVICES, CONNECTED</span>
          <h1>Your next opportunity starts here.</h1>
          <p>Find placement drives, track applications and get clear answers about company opportunities in one focused workspace.</p>
          <div className="auth-story__assurance"><ShieldCheck size={18} /><span>Secure access for students and placement administrators</span></div>
        </div>
        <span className="auth-story__footer">Campus Placement Management System</span>
      </section>
      <section className="auth-form-wrap">
        <div className="auth-form-card">
          <p className="eyebrow">{isRegister ? 'STUDENT ACCESS' : 'WELCOME BACK'}</p>
          <h2>{isRegister ? 'Create your account' : 'Sign in to your workspace'}</h2>
          <p className="auth-subtitle">
            {isRegister
              ? 'Use the student record details provided by your placement office.'
              : 'Use your registered email and password to continue.'}
          </p>
          {notice && <div className="notice notice--success">{notice}</div>}
          {location.state?.expired && <div className="notice notice--info">Your session expired. Please sign in again.</div>}
          <InlineError>{error}</InlineError>
          <form className="form-stack" onSubmit={handleSubmit}>
            {isRegister && (
              <>
                <Field label="Student record ID" name="studentId" type="number" min="1" required autoComplete="off" hint="Your student record must already exist in the placement system." />
                <Field label="Roll number" name="rollNumber" autoComplete="username" required />
              </>
            )}
            <Field label="Email address" name="email" type="email" autoComplete="email" required />
            <label className="field">
              <span className="field__label">Password</span>
              <span className="password-field">
                <input className="input" name="password" type={showPassword ? 'text' : 'password'} minLength={isRegister ? 8 : undefined} maxLength={isRegister ? 72 : undefined} autoComplete={isRegister ? 'new-password' : 'current-password'} required />
                <button className="icon-button password-field__toggle" type="button" onClick={() => setShowPassword((value) => !value)} aria-label={showPassword ? 'Hide password' : 'Show password'}>
                  {showPassword ? <EyeOff size={17} /> : <Eye size={17} />}
                </button>
              </span>
              {isRegister && <span className="field__hint">At least 8 characters. Passwords are never stored in this browser.</span>}
            </label>
            <Button type="submit" className="auth-submit" disabled={busy}>
              {busy ? 'Please wait…' : isRegister ? 'Create student account' : 'Sign in'}
            </Button>
          </form>
          <p className="auth-switch">
            {isRegister ? 'Already have an account?' : 'New to the portal?'}{' '}
            <Link to={isRegister ? '/login' : '/register'}>{isRegister ? 'Sign in' : 'Create a student account'}</Link>
          </p>
          <p className="auth-footnote">Administrators sign in with credentials provisioned by the system operator.</p>
        </div>
      </section>
    </main>
  )
}
