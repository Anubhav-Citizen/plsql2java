# plsql2java-web

Spring Boot web application for the plsql2java migration platform. Provides a browser-based UI and REST API for uploading DDL files or connecting via JDBC, running migrations, streaming real-time progress, and downloading generated Java projects as ZIP archives.

## Responsibilities

- Accept DDL file uploads or JDBC connection configuration via REST endpoints
- Run migration jobs asynchronously with `@Async` thread pool isolation
- Stream real-time progress to the browser via Server-Sent Events (SSE)
- Serve Thymeleaf UI pages for job submission, progress monitoring, and report viewing
- Package generated output as a downloadable ZIP
- Enforce security: deny-by-default, CSRF protection, HTTP security headers, path traversal prevention
- Store JDBC credentials in memory only (never persisted to disk)

## Module Structure

```
plsql2java-web
└── src/main/
    ├── java/com/plsql2java/web/
    │   ├── controller/
    │   │   ├── MigrationController.java     # REST API endpoints
    │   │   ├── MigrationViewController.java # Thymeleaf page controllers
    │   │   └── GlobalExceptionHandler.java  # @ControllerAdvice error handling
    │   ├── model/
    │   │   ├── MigrationJobState.java       # PENDING, RUNNING, COMPLETED, FAILED
    │   │   ├── MigrationJobResponse.java    # Job ID + status + progress for API responses
    │   │   ├── JdbcConfigRequest.java       # JDBC URL, username, password, schema
    │   │   ├── GenerateRequest.java         # targetPackage, confidenceThreshold, jobId
    │   │   └── UploadedFile.java            # Filename + sandboxed path
    │   ├── packaging/
    │   │   └── ZipPackager.java             # Streams generated project as ZIP
    │   ├── progress/
    │   │   ├── SseEmitterRegistry.java      # Manages SSE emitters per job ID
    │   │   └── WebProgressListener.java     # Converts ProgressEvent → SSE data
    │   ├── security/
    │   │   └── SecurityConfig.java          # Spring Security configuration
    │   ├── service/
    │   │   ├── CredentialStore.java         # In-memory JDBC credential storage (char[])
    │   │   ├── FileUploadService.java       # Validates and saves uploaded DDL files
    │   │   ├── MigrationJobRegistry.java    # ConcurrentHashMap of active jobs + cleanup
    │   │   ├── MigrationJobRunner.java      # @Async pipeline execution
    │   │   └── MigrationJobService.java     # Orchestrates job lifecycle
    │   └── WebApplication.java             # @SpringBootApplication + @EnableAsync
    └── resources/
        ├── templates/
        │   ├── layout.html      # Thymeleaf layout fragment (nav, head)
        │   ├── index.html       # Home page — upload DDL or configure JDBC
        │   ├── progress.html    # Real-time progress page with SSE
        │   ├── report.html      # Migration report viewer
        │   └── login.html       # Login page
        └── static/
            ├── app.css          # UI styles
            └── app.js           # SSE client, progress bar, report rendering
```

## REST API

| Method | Path                              | Description                                      |
|--------|-----------------------------------|--------------------------------------------------|
| `POST` | `/api/migration/upload`           | Upload DDL file(s), returns `jobId`              |
| `POST` | `/api/migration/jdbc-config`      | Store JDBC credentials for a job                 |
| `POST` | `/api/migration/analyze`          | Start analysis-only job (no code generation)     |
| `POST` | `/api/migration/generate`         | Start full migration job                         |
| `GET`  | `/api/migration/{jobId}/status`   | Poll job status and progress                     |
| `GET`  | `/api/migration/{jobId}/progress` | SSE stream of real-time progress events          |
| `GET`  | `/api/migration/{jobId}/report`   | Retrieve migration report (Markdown or HTML)     |
| `GET`  | `/api/migration/{jobId}/download` | Download generated project as ZIP                |
| `DELETE` | `/api/migration/{jobId}`        | Cancel and clean up a job                        |

## UI Pages

| Path              | Description                                      |
|-------------------|--------------------------------------------------|
| `/`               | Home — DDL upload form + JDBC connection form    |
| `/progress/{jobId}` | Real-time progress with SSE-driven progress bar |
| `/report/{jobId}` | Rendered migration report                        |
| `/login`          | Login page                                       |

## Async Job Execution

Jobs run on a dedicated thread pool configured in `WebApplication`:

```java
@Bean
ThreadPoolTaskExecutor migrationExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(2);
    executor.setMaxPoolSize(4);
    executor.setQueueCapacity(10);
    executor.setThreadNamePrefix("migration-");
    return executor;
}
```

## Real-Time Progress (SSE)

The browser connects to `/api/migration/{jobId}/progress` and receives events:

```
data: {"stage":"TRANSLATION","percent":45,"message":"Translating: SP_PROCESS_TRANSACTION","objectName":"SP_PROCESS_TRANSACTION"}

data: {"stage":"COMPLETE","percent":99,"message":"Migration complete"}
```

`app.js` updates the progress bar and status text on each event, then redirects to the report page on completion.

## Security Configuration

```
- All endpoints require authentication (deny-by-default)
- CSRF protection enabled for all state-changing requests
- HTTP security headers: X-Frame-Options, X-Content-Type-Options, HSTS
- CORS restricted to same origin
- File upload sandbox: all files written to a controlled temp directory
- Path traversal prevention: resolved paths validated against sandbox root
- JDBC passwords stored as char[] and cleared after job completion
- No credentials written to logs or output files
```

## File Upload Constraints

- Max file size: 10 MB per file
- Max request size: 50 MB
- Accepted extensions: `.sql`, `.ddl`
- Files stored in a per-job sandbox directory under the system temp dir

## Configuration

```yaml
# application.yml
spring:
  application:
    name: plsql2java-web
  servlet:
    multipart:
      max-file-size: 10MB
      max-request-size: 50MB
  async:
    executor:
      core-pool-size: 2
      max-pool-size: 4

server:
  port: 8080

migration:
  output-base-dir: ./plsql2java-output
  job-ttl-minutes: 60
```

## Docker

```bash
# Build image
docker build -t plsql2java-web:1.0.0 .

# Run with Docker Compose (app + PostgreSQL)
docker-compose up
```

The `Dockerfile` uses a pinned base image and runs as a non-root `appuser` for security.

## Building

```bash
set "JAVA_HOME=C:\Program Files\Java\jdk-17"
mvnw.cmd package -pl plsql2java-web -am -Djacoco.skip=true
```

Produces: `plsql2java-web/target/plsql2java-web-1.0.0-SNAPSHOT.jar`

## Running

```bash
set "JAVA_HOME=C:\Program Files\Java\jdk-17"
java -jar plsql2java-web\target\plsql2java-web-1.0.0-SNAPSHOT.jar
```

Open `http://localhost:8080` in a browser.

Default credentials (development only — change before production use):

| Username | Password  |
|----------|-----------|
| `admin`  | `admin`   |
