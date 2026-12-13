import { useEffect } from 'react'
import { AlertCircle, LoaderCircle, Search, X } from 'lucide-react'

export function Button({ children, variant = 'primary', size = 'normal', className = '', ...props }) {
  return (
    <button className={`button button--${variant} button--${size} ${className}`.trim()} {...props}>
      {children}
    </button>
  )
}

export function PageHeader({ eyebrow, title, description, actions }) {
  return (
    <div className="page-header">
      <div>
        {eyebrow && <p className="eyebrow">{eyebrow}</p>}
        <h1>{title}</h1>
        {description && <p className="page-description">{description}</p>}
      </div>
      {actions && <div className="page-header__actions">{actions}</div>}
    </div>
  )
}

export function Panel({ title, action, children, className = '' }) {
  return (
    <section className={`panel ${className}`.trim()}>
      {(title || action) && (
        <div className="panel__header">
          {title && <h2>{title}</h2>}
          {action}
        </div>
      )}
      {children}
    </section>
  )
}

export function LoadingState({ label = 'Loading data' }) {
  return (
    <div className="loading-state" role="status">
      <LoaderCircle className="spin" size={22} />
      <span>{label}</span>
    </div>
  )
}

export function Skeleton({ rows = 3 }) {
  return (
    <div className="skeleton-list" aria-label="Loading">
      {Array.from({ length: rows }, (_, index) => (
        <div className="skeleton-row" key={index} />
      ))}
    </div>
  )
}

export function InlineError({ children, onRetry }) {
  if (!children) return null
  return (
    <div className="notice notice--error" role="alert">
      <AlertCircle size={18} />
      <span>{children}</span>
      {onRetry && <button className="text-button" type="button" onClick={onRetry}>Retry</button>}
    </div>
  )
}

export function EmptyState({ icon: Icon, title, children, action }) {
  return (
    <div className="empty-state">
      {Icon && <div className="empty-state__icon"><Icon size={22} /></div>}
      <h3>{title}</h3>
      {children && <p>{children}</p>}
      {action}
    </div>
  )
}

export function SearchField({ value, onChange, placeholder = 'Search' }) {
  return (
    <label className="search-field">
      <Search size={17} aria-hidden="true" />
      <input value={value} onChange={(event) => onChange(event.target.value)} placeholder={placeholder} />
    </label>
  )
}

export function Field({ label, hint, error, className = '', as = 'input', children, ...props }) {
  const Element = as
  const id = props.id || props.name
  return (
    <label className={`field ${className}`.trim()} htmlFor={id}>
      <span className="field__label">{label}</span>
      {as === 'input'
        ? <input className={`input ${error ? 'input--error' : ''}`} id={id} {...props} />
        : <Element className={`input ${error ? 'input--error' : ''}`} id={id} {...props}>{children}</Element>}
      {hint && <span className="field__hint">{hint}</span>}
      {error && <span className="field__error">{error}</span>}
    </label>
  )
}

export function StatusBadge({ status }) {
  const normalized = String(status || 'Unknown').toLowerCase().replaceAll(/[^a-z0-9]+/g, '-')
  return <span className={`status-badge status-badge--${normalized}`}>{status || 'Unknown'}</span>
}

export function Modal({ title, onClose, children, footer, wide = false }) {
  useEffect(() => {
    const closeOnEscape = (event) => {
      if (event.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', closeOnEscape)
    return () => window.removeEventListener('keydown', closeOnEscape)
  }, [onClose])

  return (
    <div className="modal-backdrop" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
      <section className={`modal ${wide ? 'modal--wide' : ''}`} role="dialog" aria-modal="true" aria-label={title}>
        <div className="modal__header">
          <h2>{title}</h2>
          <button className="icon-button" type="button" aria-label="Close dialog" onClick={onClose}><X size={19} /></button>
        </div>
        <div className="modal__body">{children}</div>
        {footer && <div className="modal__footer">{footer}</div>}
      </section>
    </div>
  )
}

export function ConfirmDialog({ title = 'Confirm action', message, confirmLabel = 'Delete', onCancel, onConfirm, busy = false }) {
  return (
    <Modal title={title} onClose={onCancel} footer={
      <>
        <Button variant="secondary" onClick={onCancel} disabled={busy}>Cancel</Button>
        <Button variant="danger" onClick={onConfirm} disabled={busy}>
          {busy ? 'Working…' : confirmLabel}
        </Button>
      </>
    }>
      <p className="modal-copy">{message}</p>
    </Modal>
  )
}

