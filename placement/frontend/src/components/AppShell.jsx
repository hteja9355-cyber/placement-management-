import { useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router-dom'
import {
  Activity, BriefcaseBusiness, Building2, ChevronDown, FileText, GraduationCap,
  LayoutDashboard, LogOut, Menu, MessageSquareText, Users, X,
} from 'lucide-react'
import { useAuth } from '../context/useAuth'
import { initials } from '../utils/format'

const studentLinks = [
  { to: '/student', label: 'Overview', icon: LayoutDashboard, end: true },
  { to: '/student/profile', label: 'My profile', icon: Users },
  { to: '/student/drives', label: 'Placement drives', icon: BriefcaseBusiness },
  { to: '/student/applications', label: 'My applications', icon: FileText },
  { to: '/student/assistant', label: 'Placement assistant', icon: MessageSquareText },
]

const adminLinks = [
  { to: '/admin', label: 'Overview', icon: LayoutDashboard, end: true },
  { to: '/admin/students', label: 'Students', icon: Users },
  { to: '/admin/companies', label: 'Companies', icon: Building2 },
  { to: '/admin/drives', label: 'Placement drives', icon: BriefcaseBusiness },
  { to: '/admin/applications', label: 'Applications', icon: FileText },
  { to: '/admin/documents', label: 'Company documents', icon: Activity },
]

const titles = {
  '/student': 'Student overview',
  '/student/profile': 'My profile',
  '/student/drives': 'Placement drives',
  '/student/applications': 'My applications',
  '/student/assistant': 'Placement assistant',
  '/admin': 'Admin overview',
  '/admin/students': 'Student management',
  '/admin/companies': 'Company directory',
  '/admin/drives': 'Placement drives',
  '/admin/applications': 'Application management',
  '/admin/documents': 'Company documents',
}

export default function AppShell() {
  const { user, logout } = useAuth()
  const [mobileOpen, setMobileOpen] = useState(false)
  const location = useLocation()
  const isAdmin = user?.role === 'ADMIN'
  const links = isAdmin ? adminLinks : studentLinks
  const title = titles[location.pathname] || 'Campus placement'

  return (
    <div className="app-shell">
      <aside className={`sidebar ${mobileOpen ? 'sidebar--open' : ''}`}>
        <div className="brand">
          <div className="brand__mark"><GraduationCap size={21} /></div>
          <div>
            <strong>Campus</strong>
            <span>Placement portal</span>
          </div>
          <button className="icon-button sidebar__close" type="button" aria-label="Close navigation" onClick={() => setMobileOpen(false)}>
            <X size={18} />
          </button>
        </div>
        <div className="sidebar__section-label">{isAdmin ? 'WORKSPACE' : 'STUDENT SPACE'}</div>
        <nav className="sidebar__nav" aria-label="Main navigation">
          {links.map(({ to, label, icon: Icon, end }) => (
            <NavLink key={to} to={to} end={end} className={({ isActive }) => `nav-link ${isActive ? 'nav-link--active' : ''}`} onClick={() => setMobileOpen(false)}>
              <Icon size={18} strokeWidth={1.8} />
              <span>{label}</span>
            </NavLink>
          ))}
        </nav>
        <div className="sidebar__footer">
          <div className="sidebar-note">
            <span className="sidebar-note__dot" />
            <div><strong>Placement season</strong><span>Stay ready for what’s next</span></div>
          </div>
          <button className="profile-menu" type="button" onClick={logout}>
            <span className="avatar">{initials(user?.email)}</span>
            <span className="profile-menu__identity">
              <strong>{user?.email}</strong>
              <small>{isAdmin ? 'Administrator' : 'Student account'}</small>
            </span>
            <LogOut size={16} />
          </button>
        </div>
      </aside>
      {mobileOpen && <button className="sidebar-scrim" aria-label="Close navigation" onClick={() => setMobileOpen(false)} />}
      <div className="main-column">
        <header className="topbar">
          <button className="icon-button topbar__menu" type="button" aria-label="Open navigation" onClick={() => setMobileOpen(true)}>
            <Menu size={20} />
          </button>
          <div className="breadcrumb"><span>Campus</span><ChevronDown size={13} /><strong>{title}</strong></div>
          <div className="topbar__right">
            <span className="role-pill">{isAdmin ? 'ADMIN' : 'STUDENT'}</span>
            <span className="avatar avatar--small">{initials(user?.email)}</span>
          </div>
        </header>
        <main className="main-content"><Outlet /></main>
      </div>
    </div>
  )
}
