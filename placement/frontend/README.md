# Campus placement frontend

React 19 and Vite frontend for the existing Spring Boot placement API. The browser calls Spring Boot only; it does not connect to FastAPI, MySQL, ChromaDB, or OpenRouter.

## Requirements and setup

- Node.js 20.19+ or 22.12+
- Spring Boot available at `http://localhost:8081`

From this directory:

```powershell
npm install
Copy-Item .env.example .env
npm run dev
```

The frontend's Axios instance uses `/api/v1` paths. During development, Vite proxies those requests to `VITE_API_BASE_URL` (default `http://localhost:8081`), so the browser uses the Vite origin while the proxy forwards API traffic to Spring Boot. The variable is the backend origin only; do not append `/api/v1`. For production, serve the frontend behind a reverse proxy that forwards `/api/*` to Spring Boot, or configure an appropriate production API origin and backend CORS policy.

Build the static frontend with `npm run build`; preview the output with `npm run preview`. `npm run lint` runs Oxlint.

## Pages

Student routes:

- `/student` — live placement overview, profile summary, drives and applications.
- `/student/profile` — authenticated student's read-only profile.
- `/student/drives` — searchable placement drives, details and application submission.
- `/student/applications` — the authenticated student's applications and status.
- `/student/assistant` — document-grounded assistant conversations.

Administrator routes:

- `/admin` — current student, company, drive, application and document totals.
- `/admin/students` — student record create, edit, search and delete.
- `/admin/companies` — company record management.
- `/admin/drives` — placement drive and eligibility-criteria management.
- `/admin/applications` — review, update status and delete applications.
- `/admin/documents` — PDF upload and document deletion.

The UI displays backend data and uses explicit empty, loading and error states. It does not substitute sample records or generated assistant answers.

## Authentication and authorization

The API provides `POST /api/v1/auth/login` and `POST /api/v1/auth/register`. Public registration creates only `STUDENT` accounts and requires an already provisioned `studentId`, matching email, roll number, and an 8–72 character password. An administrator must create the student record first. Admin credentials are provisioned by the backend operator; the UI has no role selector or admin registration.

The backend returns a short-lived JWT in its login response. The frontend stores only the token, expiry time and user identity in `sessionStorage` (never the password), centralizes the bearer header in Axios, and clears the session on expiry or a protected API `401`. `sessionStorage` is still accessible to JavaScript in the page and is not equivalent to an HttpOnly cookie; protect the site against XSS and serve it over HTTPS. The backend currently does not issue browser HttpOnly cookies.

Student and administrator routes are protected in React for navigation and in Spring Security for authorization. The frontend role check is not a security boundary. Students can only use the backend's own-profile and own-applications endpoints, and the assistant calls Spring Boot's ownership-enforcing endpoints.

## API integration

Axios services are separated by API domain under `src/api/services.js` and use `src/api/client.js` for base URL, bearer authorization, timeout and safe error messages. Multipart uploads use the Spring Boot `companyId` and `file` fields. The UI applies a client-side PDF/10 MB check; Spring Boot remains authoritative.

Integrated Spring routes:

- Auth: `POST /auth/register`, `POST /auth/login`
- Students: `GET /students/me`; admin CRUD on `/students` and `/students/{id}`
- Companies: admin CRUD on `/companies` and `/companies/{id}`
- Drives: `GET /placement-drives` for students and admins; admin CRUD on `/placement-drives` and `/placement-drives/{id}`
- Applications: `POST /applications`, student `GET /applications/mine`, admin `GET /applications`, `PATCH /applications/{id}/status`, admin `DELETE /applications/{id}`
- Documents: admin `GET /company-documents`, `POST /company-documents/upload` (multipart), and `DELETE /company-documents/{id}`
- Assistant: student-only `POST /assistant/conversations`, `POST /assistant/ask`, `GET /assistant/conversations/{conversationId}/history`, and `DELETE /assistant/conversations/{conversationId}`

## Current backend limitations reflected in the UI

- Student profile update is not exposed to students; the profile page is read-only and directs students to the placement office.
- Student registration requires an existing student record. The registration page requests its ID and matching record details; it does not create records or select a role.
- The backend has no conversation-list endpoint. The assistant restores only the active conversation ID saved in the current browser session; it cannot browse older conversations.
- Students have no company-list endpoint. Assistant company choices are drawn from companies present in published placement drives. If no drives expose a company, the UI explains why the assistant cannot be used yet.
- Document DTOs do not expose indexing/deletion status. The document page does not claim that asynchronous indexing or ChromaDB deletion has completed.
- Placement drive eligibility is checked by Spring Boot at application time. Frontend display is informational and does not determine final eligibility.

No internal RAG API key, database credentials, OpenRouter key, or JWT signing secret belongs in this frontend or in its Vite environment variables.
