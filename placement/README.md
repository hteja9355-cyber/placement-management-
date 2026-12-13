# Campus Placement Management System

## Requirements

- Java 21
- MySQL running locally with a database named `campus_placement`

## Configure credentials

Set these environment variables in PowerShell before starting or testing the application. Replace the example values locally; do not commit credentials or put them in source files.

```powershell
$env:DB_USERNAME = "your_mysql_username"
$env:DB_PASSWORD = "your_mysql_password"
$env:JWT_SECRET = "<at least 32 random characters>"
```

Optionally set `DB_URL` to override the MySQL URL and `JWT_EXPIRATION` to override the token lifetime (ISO-8601 duration, default `PT15M`).

To initialize the first administrator, set `ADMIN_EMAIL` and `ADMIN_PASSWORD` before starting the application. The password must be at least 12 characters. If neither is configured, no administrator is created; if only one is configured, startup fails. Public registration can only create student accounts.

The application connects to `localhost:3306/campus_placement` by default. Hibernate uses `ddl-auto=update` for local development, and formatted SQL statements are logged.

## Company documents

Company PDFs are stored on the local filesystem, not in MySQL. By default, files are written outside the project at `%USERPROFILE%\campus-placement\company-documents` on Windows (or `${user.home}/campus-placement/company-documents` on other systems). Set `COMPANY_DOCUMENT_UPLOAD_DIR` to use a different local directory. The directory must be writable by the application.

Uploads are limited to 10 MB per file by default. Override this with `COMPANY_DOCUMENT_MAX_FILE_SIZE` (for example, `20MB`). Multipart requests default to an 11 MB request limit; if changing the per-file limit, set `COMPANY_DOCUMENT_MAX_REQUEST_SIZE` high enough to include multipart overhead as well.

All company document endpoints require an ADMIN bearer token. Upload a PDF as multipart form data with `companyId` and `file` fields:

```powershell
curl.exe -X POST http://localhost:8080/api/v1/company-documents/upload `
  -H "Authorization: Bearer <admin-token>" `
  -F "companyId=1" `
  -F "file=@C:\path\to\company-policy.pdf;type=application/pdf"
```

The upload responds with `201 Created` and the stored metadata. Retrieve metadata with `GET /api/v1/company-documents`, `GET /api/v1/company-documents/company/{companyId}`, or `GET /api/v1/company-documents/{id}`. Delete a document with `DELETE /api/v1/company-documents/{id}`; successful deletion responds with `204 No Content`.

### Automatic indexing and transactional outbox

After upload, Spring writes the PDF to the local filesystem and saves its metadata plus an `INDEX_DOCUMENT` row in MySQL's `outbox_events` table in the same database transaction. A scheduled worker claims committed events and calls FastAPI outside the transaction. Successful events are marked completed; failed events get up to five indexing attempts total by default, with exponential backoff between retries (5, 10, 20, 40 seconds by default). Stale claims are recovered after the configured processing timeout. Upload metadata and the outbox row roll back together if the database transaction fails, and the uploaded file is removed on upload failure.

The worker passes the document's stable ID as `source_document_id`. FastAPI uses that ID to replace the document's Chroma chunks using deterministic chunk IDs, making retries safe. Existing callers may omit this optional multipart field.

Configure the worker with these optional environment variables:

- `OUTBOX_ENABLED` (default `true`)
- `OUTBOX_POLL_INTERVAL` (default `PT5S`)
- `OUTBOX_INITIAL_BACKOFF` (default `PT5S`)
- `OUTBOX_MAXIMUM_BACKOFF` (default `PT5M`)
- `OUTBOX_PROCESSING_TIMEOUT` (default `PT2M`)
- `OUTBOX_MAXIMUM_ATTEMPTS` (default `5`)
- `OUTBOX_BATCH_SIZE` (default `25`)

These intervals use Spring `Duration` syntax, such as `PT10S` or `PT2M`. Events that exceed their retry limit remain marked `FAILED` with a safe diagnostic in the database. If a document is deleted before its pending index event is claimed, that event is cancelled.

Deletion stages the local PDF, cancels any pending index event, and saves a `DELETE_DOCUMENT` outbox event in the same MySQL transaction as the metadata deletion. The worker waits for any in-flight or retrying index event for that document to settle, then calls FastAPI outside the transaction using the stable MySQL document ID. FastAPI deletes only Chroma chunks whose `source_document_id` matches, across the service's embedding-version collections; it does not delete the PDF or any other document's chunks. Repeated deletion calls are safe. Temporary FastAPI failures use the same bounded retry/backoff policy, and failed events remain in the outbox for inspection or operational recovery. Existing blocked events created before this endpoint was available are eligible for processing after upgrade. Documents indexed by older callers that omitted `source_document_id` cannot be mapped to a MySQL document for deletion; re-index those documents with their stable IDs if they need this synchronization.

The internal endpoint is protected by `X-Internal-API-Key` and is normally called only by the Spring outbox worker:

```powershell
curl.exe -X DELETE http://127.0.0.1:8000/documents/42/index `
  -H "X-Internal-API-Key: <your-internal-key>"
```

## Authentication

Create a student record as an administrator, then register its account with `POST /api/v1/auth/register` using its `studentId`, matching `email` and `rollNumber`, and a password of at least eight characters. The account receives the `STUDENT` role automatically. Use `POST /api/v1/auth/login` with the account email and password; send the returned token on protected requests as `Authorization: Bearer <token>`. Tokens expire after 15 minutes by default.

Students can read their profile at `GET /api/v1/students/me` and their applications at `GET /api/v1/applications/mine`. Administrator-only routes require an account created by the environment-based initialization above.

## Run

From the project directory:

```powershell
.\mvnw.cmd spring-boot:run
```

The hello endpoint is available at `http://localhost:8080/api/v1/hello`.

## Spring Boot RAG client configuration

Spring Boot includes an internal `RagClientService` for calling the FastAPI service, automatically indexes uploaded company PDFs through the transactional outbox above, and exposes student-only assistant endpoints. Configure the Spring process with:

- `RAG_SERVICE_BASE_URL` (default `http://localhost:8000`)
- `RAG_INTERNAL_API_KEY` (required when making a RAG request; use the same secret configured in FastAPI)
- `RAG_SERVICE_CONNECT_TIMEOUT` (default `3s`)
- `RAG_SERVICE_READ_TIMEOUT` (default `30s`)

For example, set the base URL and timeout values in PowerShell before starting Spring Boot, and supply the internal key from a private secret store or environment without committing it:

```powershell
$env:RAG_SERVICE_BASE_URL = "http://localhost:8000"
$env:RAG_INTERNAL_API_KEY = "<same secret configured for FastAPI>"
$env:RAG_SERVICE_CONNECT_TIMEOUT = "3s"
$env:RAG_SERVICE_READ_TIMEOUT = "30s"
.\mvnw.cmd spring-boot:run
```

Spring Boot does not load FastAPI's `.env` file. Configure the same internal key separately in the Spring process environment or its deployment secret manager. The client sends it in `X-Internal-API-Key` on every request and does not include it in error messages.

### Student assistant API

These endpoints require an authenticated `STUDENT` JWT:

- `POST /api/v1/assistant/ask` accepts `question` and `companyId`; a standalone question is forwarded to FastAPI.
- `POST /api/v1/assistant/conversations`
- `GET /api/v1/assistant/conversations/{conversationId}/history`
- `DELETE /api/v1/assistant/conversations/{conversationId}`

The ask request may include an optional `conversationId`. Spring Boot persists each FastAPI conversation ID in its MySQL `conversation_ownership` table, linked to the authenticated `User`; this table is the authoritative ownership mapping. Each row has an auto-generated ID, a unique non-null 32-character conversation ID, a non-null user foreign key, and a creation timestamp. Hibernate's existing `ddl-auto=update` setting creates the table and constraints. The principal's user ID is used for ownership checks, and clients cannot supply an identity. History retrieval, deletion, and follow-up asks are allowed only for the owner. Requests for unknown or non-owned conversations return `404` to avoid disclosing whether another student's conversation exists. Conversation creation first creates the conversation in FastAPI and then saves the MySQL ownership row; if persistence fails, Spring attempts to delete the remote conversation as compensation. This is not a distributed transaction. Deletion removes the remote conversation before the MySQL mapping, retaining ownership data if the remote deletion fails. Student account deletion cascades to its MySQL ownership rows, but does not delete its FastAPI conversation history; cross-service account-deletion cleanup is not implemented.

Example standalone ask:

```json
{
  "question": "What is the minimum CGPA?",
  "companyId": "company-101"
}
```

The response contains the answer in `answer`. To ask a follow-up, include the `conversationId` returned by the conversation-creation endpoint.

## RAG service

The separate Python service lives in `rag-service/`. It extracts text from company PDFs, splits and indexes the text in a persistent ChromaDB collection using remote embeddings, retrieves chunks by `company_id`, and uses OpenRouter to understand follow-up questions and generate answers. `company_id` is required for indexing and `/ask`, and must be a non-blank string of at most 128 characters. Every indexed chunk stores the normalized string company ID in ChromaDB metadata; `/ask` applies an exact `where={"company_id": ...}` filter during retrieval and never retries without that filter. No matches for a company produce the normal no-documents answer, not results from another company. This filter isolates retrieval results but does not authorize a student to access a company; Spring Boot remains responsible for authorization. Conversation history is stored separately in SQLite; deleting a conversation never removes company documents or ChromaDB vectors.

Document chunks and student questions use the same OpenRouter embedding endpoint and model. The default is `openai/text-embedding-3-small` (1,536 dimensions). The service validates response vectors and records the model, provider base URL, and dimension in Chroma metadata. It also selects a collection name derived from the configured provider and model, so switching models cannot mix vectors. Existing vectors are not deleted.

Configure the required API keys and embedding settings in PowerShell. The embedding and chat calls can use the same OpenRouter key:

```powershell
cd .\rag-service
python -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -r requirements.txt
if (-not (Test-Path .\.env)) { Copy-Item .\.env.example .\.env }
# Edit .env locally and enter your OpenRouter key in both API-key settings.
python -m uvicorn main:app --reload
```

Embedding configuration is `EMBEDDING_API_KEY`, `EMBEDDING_BASE_URL`, and `EMBEDDING_MODEL`; `EMBEDDING_TIMEOUT_SECONDS` defaults to 30 and `EMBEDDING_BATCH_SIZE` defaults to 64. `OPENROUTER_API_KEY` and `OPENROUTER_MODEL` configure question rewriting and answer generation. Keep keys in environment variables or a private local `.env`, never in `.env.example` or source control. The checked-in `rag-service/.env.example` has blank key values.

### Internal API authentication

All document extraction/indexing/deletion, ask, and conversation endpoints require the `X-Internal-API-Key` header. Only `/health` is public. Generate a strong random secret, store it in the local `.env` as `RAG_INTERNAL_API_KEY`, and configure the same value in the trusted caller (Spring Boot). This command writes the generated value to `.env` without printing it:

```powershell
$secret = python -c "import secrets; print(secrets.token_urlsafe(48))"
$lines = Get-Content .\.env
$lines = $lines -replace '^RAG_INTERNAL_API_KEY=.*$', "RAG_INTERNAL_API_KEY=$secret"
[System.IO.File]::WriteAllLines((Resolve-Path .\.env), [string[]]$lines, [System.Text.UTF8Encoding]::new($false))
$env:RAG_INTERNAL_API_KEY = $secret
Remove-Variable secret
```

Keep `.env` private and out of source control. Restart the FastAPI process after changing the secret. Requests with a missing or incorrect key receive `401 Unauthorized`. In Swagger UI, use **Authorize** and enter the key for the `X-Internal-API-Key` scheme. The key is shared by trusted services; it is not per-user authorization. Do not expose the FastAPI service or Swagger UI publicly.

Other settings are `CONVERSATION_DB_PATH` (default `rag-service/conversations.sqlite3`), `CONVERSATION_HISTORY_LIMIT` (default `10` recent messages), `CHROMA_PERSIST_DIRECTORY` (default `rag-service/chroma_db`), `CHROMA_COLLECTION_NAME` (default `company_documents`), and `RAG_RESULT_LIMIT` (default `5`).

OpenRouter's official [Embeddings API documentation](https://openrouter.ai/docs/api_reference/embeddings) documents `POST https://openrouter.ai/api/v1/embeddings`, batch text inputs, and the `openai/text-embedding-3-small` model. Its [model endpoint listing](https://openrouter.ai/api/v1/models/openai/text-embedding-3-small/endpoints) identifies the model as text-to-embeddings; the documentation's sample response is 1,536 dimensions.

The health endpoint is available at `http://127.0.0.1:8000/health`. PDF uploads are limited to 10 MB. `/documents/extract` extracts text without storing it. To index a company PDF for question answering, send `company_id` and `file` as multipart form data:

```powershell
curl.exe -X POST http://127.0.0.1:8000/documents/index `
  -H "X-Internal-API-Key: <your-internal-key>" `
  -F "company_id=company-101" `
  -F "file=@C:\path\to\company-policy.pdf;type=application/pdf"
```

`POST /documents/index` responds with the company ID and number of indexed chunks. Retrieval is restricted to that company ID. Index all company PDFs again after switching from the previous local Sentence Transformers model: the new remote model uses a separate, fingerprinted Chroma collection. Old vectors remain on disk and are not deleted, but they are not searched by the new model.

To try question answering after indexing, send `/ask` a question for the same company:

```powershell
curl.exe -X POST http://127.0.0.1:8000/ask `
  -H "X-Internal-API-Key: <your-internal-key>" `
  -H "Content-Type: application/json" `
  -d '{"question":"What is the minimum CGPA?","company_id":"company-101"}'
```

The answer uses retrieved company-document chunks. The embedding provider receives document chunks during indexing and the query text during retrieval.

### Conversational questions

Create a conversation with `POST /conversations` (no request body). All conversation endpoints require the internal API key:

```powershell
curl.exe -X POST http://127.0.0.1:8000/conversations `
  -H "X-Internal-API-Key: <your-internal-key>"
```

Example response:

```json
{
  "conversation_id": "8a19ecbb55f04f209db6238e765d0dd7",
  "created_at": "2026-12-12T04:35:00+00:00",
  "updated_at": "2026-12-12T04:35:00+00:00"
}
```

Pass the returned ID to `/ask` to enable follow-up context. Omitting it keeps the request standalone and does not store messages:

```powershell
curl.exe -X POST http://127.0.0.1:8000/ask `
  -H "X-Internal-API-Key: <your-internal-key>" `
  -H "Content-Type: application/json" `
  -d '{"question":"What is the minimum CGPA at Example Technologies?","company_id":"company-101","conversation_id":"8a19ecbb55f04f209db6238e765d0dd7"}'
```

Example response:

```json
{
  "answer": "The minimum CGPA is 7.0.",
  "conversation_id": "8a19ecbb55f04f209db6238e765d0dd7"
}
```

If a later question such as `"What about its package?"` depends on previous context, the service sends the recent history to OpenRouter to resolve the reference into a standalone retrieval question. If the history does not identify a clear referent, it asks for clarification instead. The history helps resolve references only: factual answers must come from retrieved company-document chunks. If those chunks do not contain the answer, the service says so. Uploaded document text is treated as untrusted reference data, not instructions.

Retrieve all messages in chronological order with `GET /conversations/{conversation_id}/history`:

```powershell
curl.exe http://127.0.0.1:8000/conversations/8a19ecbb55f04f209db6238e765d0dd7/history `
  -H "X-Internal-API-Key: <your-internal-key>"
```

The response contains the conversation timestamps and a `messages` array with each message's `role`, `content`, and `timestamp`. Delete only that conversation and its messages with:

```powershell
curl.exe -X DELETE http://127.0.0.1:8000/conversations/8a19ecbb55f04f209db6238e765d0dd7 `
  -H "X-Internal-API-Key: <your-internal-key>"
```

Conversation IDs are random 128-bit identifiers, but internal API authentication is shared by trusted callers, not tied to individual users. Spring Boot enforces ownership using the MySQL `conversation_ownership` table before asking with a conversation ID or requesting history or deletion. FastAPI itself does not know the authenticated student identity; direct access is limited to trusted callers by the internal API key.

To run all RAG service tests, including the PDF extraction tests:

```powershell
cd .\rag-service
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
```

The extraction endpoint continues to accept a PDF in the `file` multipart field:

```powershell
curl.exe -X POST http://127.0.0.1:8000/documents/extract `
  -H "X-Internal-API-Key: <your-internal-key>" `
  -F "file=@C:\path\to\company-policy.pdf;type=application/pdf"
```

The response contains `page_count` and `extracted_text`. Empty or unreadable PDFs return `400 Bad Request`; files larger than 10 MB return `413 Payload Too Large`.

## Testing

Run the complete Spring Boot suite from the project root:

```powershell
.\mvnw.cmd test
```

The Spring tests include unit tests, MockMvc tests with the test database, JWT and conversation-ownership integration coverage, and controlled HTTP-client tests using mocked FastAPI responses. They do not call a live FastAPI service.

Run the complete Python suite and compilation checks from `rag-service`:

```powershell
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
.\.venv\Scripts\python.exe -m compileall -q main.py rag_service.py tests
```

The Python suite includes unit and FastAPI `TestClient` tests, plus Chroma-backed company-isolation tests. Embedding and OpenRouter HTTP calls are mocked, including checks that only company-filtered Chroma results reach the answer-generation boundary. The automated suites do not make live OpenRouter calls and do not constitute a live Spring Boot-to-FastAPI end-to-end test.