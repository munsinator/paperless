# Paperless

[![CI](https://github.com/munsinator/paperless/actions/workflows/ci.yml/badge.svg)](https://github.com/munsinator/paperless/actions/workflows/ci.yml)

A document-management study project built with Angular, Spring Boot, PostgreSQL, and RabbitMQ.
The current implementation supports user registration and login, document metadata management, search, and asynchronous notification of an OCR worker when a document is created.

## Components 

| Component | Technology |
| --- | --- |
| PaperlessWebUI | Angular 21, TypeScript, Tailwind CSS |
| Web server / reverse proxy | nginx |
| PaperlessREST | Java 25, Spring Boot 4.1.1 |
| Database | PostgreSQL 16, Spring Data JPA |
| Message broker | RabbitMQ |
| OCR worker | Java 25, Spring Boot AMQP |
| Object storage | Silo (`pgsty/silo`, MinIO-compatible fork), MinIO Java client |
| Search engine | Elasticsearch 9.4, `elasticsearch-java` client |
| Mobile app (`mobile/`) | Android, Java, `WebView` around the web UI, generated with an AI coding tool |
| GenAI worker / provider | Gemini integration |


## Architecture

### Document processing flow

```
Upload ─► REST: save metadata in PostgreSQL ─► store file in Silo ─► index title in Elasticsearch
            └─► after commit: DocumentSavedEvent ─► exchange document.events
                  └─► OCR worker: load file from Silo, run Tesseract (PDF pages or image)
                        └─► DocumentOcrCompletedEvent ─► exchange ocr.events
                              ├─► REST result listener: add OCR text to the Elasticsearch entry
                              └─► GenAI worker (queue genai.ocr.events): ask Gemini for a summary
                                    └─► DocumentSummarizedEvent ─► exchange genai.events
                                          └─► REST summary listener: add the summary to the Elasticsearch entry
Search ─► REST ─► Elasticsearch (ranked document IDs) ─► load documents from PostgreSQL
```

PostgreSQL is the source of truth; Elasticsearch is only the search view. The REST service owns the `title` in the index (upload, rename, delete); its OCR-result listener adds `text`.

Search index behavior of the REST service:
- On startup it creates the index `documents` with an explicit mapping (`title`: text + keyword sub-field, `text`: text, `dynamic: strict`) if it does not exist yet.
- Title changes (upload, rename) and deletions are written to Elasticsearch only **after** the database transaction has committed, so a rollback never leaves an orphaned entry. A failing Elasticsearch call is logged and does not block the database change.
- Renaming writes the title only when it actually changed.

### Shared names

All services use these names and the same `.env` variables:

| What | Name |
| --- | --- |
| Storage bucket / object key | `documents` / document ID (never the file name) |
| Storage variables | `MINIO_ENDPOINT`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, `MINIO_BUCKET` |
| Upload event | exchange `document.events` (fanout) → queue `ocr.document.events`, payload `{ documentId, documentName }` |
| OCR result event | exchange `ocr.events` (fanout) → queue `api.ocr.events`, payload `{ documentId, documentName, content }` |
| GenAI worker input | queue `genai.ocr.events`, bound to `ocr.events`, same payload as above |
| Summary event | exchange `genai.events` (fanout) → queue `api.genai.events`, payload `{ documentId, summary }` |
| Search index | `documents`, fields `title`, `text` and `summary`, Elasticsearch `_id` = document ID |

### Who owns which exchange and queue

An exchange belongs to the service that publishes to it, a queue to the service that reads from it. If two services declare the same thing, the arguments have to match (durable, fanout).

| Exchange | Published by | Queue | Read by | Why |
| --- | --- | --- | --- | --- |
| `document.events` | REST API | `ocr.document.events` | OCR worker | start OCR after an upload |
| `ocr.events` | OCR worker | `api.ocr.events` | REST API | save the OCR text in Elasticsearch |
| `ocr.events` | OCR worker | `genai.ocr.events` | GenAI worker | needs the same text for the summary |
| `genai.events` | GenAI worker | `api.genai.events` | REST API | save the summary in Elasticsearch |

A failed message is retried three times and then dropped, we have no dead-letter queue. So if Elasticsearch is down when a summary arrives, that summary is lost and the document keeps answering `204`.

### REST interface

The API declares `document.events` at startup via `RabbitAdmin.initialize()`. It also provisions the durable OCR job queue and binding so jobs can wait while the worker is offline. The worker does not declare this exchange. Docker Compose starts the worker after the API is ready; `/health` returns 503 until application startup has completed.

All paths below use the host prefix `http://localhost/api`. Document endpoints require `Authorization: Bearer <token>`.

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/users` | Register with `username` and `password` |
| POST | `/sessions` | Log in and receive a JWT |
| POST | `/document` | Create metadata and trigger a document-saved event |
| POST | `/document` (multipart) | Upload a file (`file`, `title`, `type`, `tags`): PDF, PNG, JPEG or TIFF, checked by its content. Saves metadata, then stores the file in Silo, then triggers the event |
| GET | `/document/file-types` | The allowed upload file types with their file headers. This is the only list of them, the frontend loads it |
| GET | `/document` | List documents; optional `?query=...` searches title and OCR text |
| GET | `/document/{id}` | Read document metadata |
| PUT | `/document/{id}` | Replace editable metadata |
| DELETE | `/document/{id}` | Delete the document and its stored file |
| GET | `/document/{id}/data` | Download the stored file with its own content type and extension (`404` if the document or its file does not exist) |
| GET | `/document/{id}/summary` | Read the generated summary: `200 { "summary": "..." }`, `204` while it does not exist yet, `404` for an unknown document, `503` if the search index is unavailable |

If the storage is unavailable, the upload fails with `503` and nothing is persisted (the database transaction is rolled back). Uploads are limited to 15 MB.

Allowed file types are PDF, PNG, JPEG and TIFF: the formats Tesseract can read, PDFs after PDFBox has rendered their pages. The API decides by the file header (magic bytes) and not by the file name, and stores the type on the document (`Document.fileType`) and as the content type of the object in Silo. Documents stored before that have no type and count as PDFs. The enum `FileType` is the single source: the frontend loads the list from `GET /document/file-types` and checks files against it before the upload, so there is no second list to keep in sync. The OCR worker recognizes PDFs by their header itself and reads everything else as an image, so the event between API and worker did not change.

Summaries live only in Elasticsearch (field `summary`, stored but not searchable), not in PostgreSQL: we do not know how long a summary gets. The API writes it when the summary event arrives and reads it through `GET /document/{id}/summary`. The detail page shows it in the AI tab and asks again every 3 seconds (at most 20 times) while the endpoint answers `204`; after that the user can check again manually.

Known limitation: the summary event only reports success. If the GenAI call fails for good, no event is sent, so the API cannot tell "still being generated" from "failed" and answers `204` in both cases. The UI therefore says "No summary available yet" after the waiting time. Telling these cases apart would need a failure event from the GenAI worker, which we deliberately did not add to the contract.

Both document creation endpoints return `201 Created` with a `Location` header. Listing documents returns `200` with results, or `204 No Content` when there are none (including searches without matches).

The API validates JSON and multipart document requests: titles must be nonblank and at most 200 characters; at most 20 tags are allowed, each nonblank, without whitespace, and at most 50 characters. Duplicate tags are rejected case-insensitively. Usernames must be 3–20 characters without whitespace; passwords must be at least 8 characters and nonblank. Validation failures return `400`. Handled client errors are logged at WARN; storage and search failures at ERROR.

Creation dates are stored as `LocalDate` and displayed as `dd.MM.yyyy`, without a time of day.

Example document request body:

```json
{
  "title": "Semester invoice",
  "type": "RECEIPT",
  "tags": ["university", "invoice"]
}
```

Supported document types are `RECEIPT`, `CONTRACT`, `BANK_STATEMENT`, `CERTIFICATE`, `NOTE`, `PASSPORT`, and `OTHER`.

### Batch import: file format

The batch worker imports documents from a folder. Every document is a pair of two files next to each other. The PDF belongs to the XML with the same file name (without extension), the XML does not contain a PDF name:

```
Rechnung1.xml   Rechnung1.pdf
Vertrag1.xml    Vertrag1.pdf
```

The XML describes the document with the same fields as the upload (`RequestDocumentDTO`). The rules are in [`document-import.xsd`](batch-worker/src/main/resources/document-import.xsd); the fields must appear in this order:

```xml
<document>
    <title>Rechnung Büromaterial Dezember 2026</title>  <!-- required, at most 200 characters -->
    <type>RECEIPT</type>                                 <!-- required, a document type from above -->
    <tags>                                               <!-- optional, at most 20 tags -->
        <tag>rechnung</tag>                              <!-- at most 50 characters, no whitespace -->
    </tags>
</document>
```

The batch sends each pair as one `POST /document` (multipart: `file`, `title`, `type`, `tags`). The API has no extra endpoint and no extra entity for this: validation and storage are the same as for a normal upload, so the imported document also goes through OCR, search indexing and the summary. Duplicate tags are only checked by the API, not by the XSD.

Sample files are in [`batch-worker/samples/`](batch-worker/samples): two valid pairs (`Rechnung1`, `Vertrag1`), one pair with an invalid XML (`Fehler1`, unknown type) and one XML without a PDF (`OhnePdf1`).

## How to run
Note: Host ports `80`, `5432`, `5672`, `15672`, `9000`, `9001`, and `9200` must be available!

### 1. Configure the environment (optional)

`docker compose up` works without any setup: every variable in `docker-compose.yml` has a default for local development. To override values, copy the template and edit it:

```powershell
Copy-Item .env.example .env
```

The `.env` file is git-ignored. The database credentials (`POSTGRES_USER`, `POSTGRES_PASSWORD`) are used by the PostgreSQL service and by the API, so they only exist in one place.

The default `JWT_SECRET` is public (it is in `docker-compose.yml`). Set your own one in `.env` for anything but local development.

**Changing credentials later:** PostgreSQL, RabbitMQ and Silo only read their credentials when their volume is created (the first start). If you create or change `.env` after a first start, the services keep the old credentials and the API cannot log in. Run `docker compose down -v` once to delete the volumes (this also deletes all documents) and start again.

#### Gemini key

The GenAI worker needs a Gemini API key. Create one at https://aistudio.google.com/app/apikey and put it into `.env` as `GEMINI_API_KEY`.

The free tier has rate limits (see AI Studio for the current numbers). On a `429` the worker waits and tries again.

Without a key everything else still works. The worker logs an error and no summary is created, so the AI tab just says there is none yet.

### 2. Build and start all services

Start the application with Docker Compose from project root:

```powershell
docker compose up --build
```

To run in the background, use `docker compose up -d --build`. View logs with `docker compose logs -f paperless-rest ocr-worker`.

### Rebuild the search index (optional)

If the index was lost or Elasticsearch calls failed earlier, set `SEARCH_REINDEX_ON_STARTUP=true` in `.env` and restart the REST service (`docker compose up -d paperless-rest`). On startup all titles are rewritten from PostgreSQL; the OCR `text` stays untouched (it lives only in Elasticsearch). Set it back to `false` afterwards. Orphaned index entries are not removed; the search ignores IDs that no longer exist in PostgreSQL.

The index is only created if it does not exist yet, and its mapping is `dynamic: strict`. If your Elasticsearch volume was created before the `summary` field was added to the mapping, saving a summary fails. Run `docker compose down -v` once (this also deletes the PostgreSQL and Silo volumes) so the index is created again with the new mapping.

### 3. Open and use the application

| Service | Address |
| --- | --- |
| Web application | http://localhost |
| REST API through nginx | http://localhost/api |
| RabbitMQ management UI | http://localhost:15672 |
| Silo web console (login: `MINIO_ACCESS_KEY` / `MINIO_SECRET_KEY`) | http://localhost:9001 |
| Elasticsearch REST API | http://localhost:9200 |

### 4. Try it: upload a PDF and search its content

The repository contains `hello-world.pdf` (text: "Hello World") for a quick end-to-end check of upload → Silo → RabbitMQ → OCR → Elasticsearch → search.

1. Open http://localhost, register a user and log in.
2. Upload `hello-world.pdf` with a title that does **not** contain "Hello", e.g. `Test document`.
3. Wait a few seconds for the OCR worker (`docker compose logs -f ocr-worker` shows `OCR completed for documentId=...`).
4. Search for `Hello` (or the typo `helo`, the search is fuzzy): the document appears, found by its OCR text and not by its title.
5. Open the document and go to the AI tab. The OCR text is there right away, the summary a few seconds later (needs the Gemini key).

Optional check of the index: `curl http://localhost:9200/documents/_search?q=text:hello`


### 5. Mobile app (optional)

The `mobile/` folder contains an Android app: a thin `WebView` shell that shows the web UI from step 3. Start the stack first, then open `mobile/` in Android Studio and run it on an emulator (the emulator reaches the host as `10.0.2.2`). Spec, the AI prompt, build steps for the command line and for a real phone are in [mobile/README.md](mobile/README.md).

Known limitation: the PDF preview on the detail page stays empty in the app, because the Android WebView cannot show PDFs inside an `<iframe>` (images are shown). The "Herunterladen" button works for PDFs and images and saves the file to the phone's Downloads folder. A real preview would need PDF.js in the frontend, which we decided against for now.

### Gemini request timeout

The GenAI worker limits each Gemini HTTP attempt to 60 seconds. Set `GEMINI_TIMEOUT=30s`
in `.env` to override this (duration units such as `ms`, `s`, or `m` are supported).
Rebuild/recreate the worker with `docker compose up -d --build genai` after changing it.
This is a per-attempt timeout; retries and backoff can increase total processing time.

### Gemini retries and failed summaries

The worker uses Spring's `RetryTemplate` for HTTP 429 and 500–599 only. HTTP 400/403,
timeouts, and other failures are not retried. SDK retries and RabbitMQ listener retries
are disabled to avoid multiplying attempts.

Defaults in `genai-worker/src/main/resources/application.properties`:

```properties
app.genai.retry.max-attempts=3
app.genai.retry.initial-interval=2s
app.genai.retry.multiplier=2
app.genai.retry.max-interval=30s
```

`max-attempts` includes the first call. On 429, a valid `Retry-After` (seconds or HTTP
date) extends the configured wait when necessary; missing or invalid headers use
the normal backoff. The backoff cap does not shorten a server-requested wait.
After the final failure, the listener logs the document ID and a safe reason, then
acknowledges the message. The fallback is no summary. It does not log the key,
prompt, vendor body, or exception stack trace.

Run the isolated timeout, retry, and exception tests without a real API key:

```powershell
.\api\mvnw.cmd -f genai-worker/pom.xml "-Dtest=GeminiTimeoutTest,GeminiRetryTest,GenAiSummaryServiceTest,DocumentOcrCompletedListenerTest" test
```

### How to stop the application

```powershell
docker compose down
```

## Testing

### CI

GitHub Actions runs on pushes and pull requests:

- API: `./mvnw test`; OCR and GenAI workers: `mvn test` (Java 25).
- Frontend: `npm ci`, `npm test -- --watch=false`, `npm run build` (Node.js 24).
- Maven and npm dependencies are cached. No secrets or running services are required:
  Gemini calls are mocked or answered by a local test HTTP server.

Each Maven module generates a JaCoCo report during `test`, at
`target/site/jacoco/index.html`. Download `reports-api`, `reports-ocr-worker`, or
`reports-genai-worker` from the Actions run, then open the report locally. It shows
the actual coverage to compare with the >70% target; there is no coverage gate.

JaCoCo line coverage results will be shown in the workflows summary section.

### Local commands

Run the API tests from the project root (Java 25 required):

```powershell
.\api\mvnw.cmd -f api/pom.xml test
```

Run the OCR worker tests from the project root using the same wrapper:

```powershell
.\api\mvnw.cmd -f ocr-worker/pom.xml test
```

Application-context tests may require environment variables and running infrastructure. RabbitMQ startup unit tests cover explicit initialization, failure propagation, and API readiness; a fresh-broker end-to-end test is still outstanding.

For frontend development/testing, install Node.js 24 and run from `frontend/`:

```powershell
npm ci
npm test -- --watch=false
```

## Lessons learned
- Think of logging messages early and design them in a way they are easily traceable.
- Think of tests early!
- Think of queue ownership!
