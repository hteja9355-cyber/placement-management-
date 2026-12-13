export function formatDate(value, options = { dateStyle: 'medium' }) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : new Intl.DateTimeFormat(undefined, options).format(date)
}

export function formatLpa(value) {
  if (value === null || value === undefined || value === '') return 'Not specified'
  return `₹${Number(value).toLocaleString('en-IN')} LPA`
}

export function getCompanyName(drive) {
  return drive?.company?.companyName || drive?.companyName || `Company ${drive?.company?.id ?? drive?.companyId ?? ''}`.trim()
}

export function initials(name = '') {
  return name.split(/\s+/).filter(Boolean).slice(0, 2).map((part) => part[0].toUpperCase()).join('') || 'U'
}
