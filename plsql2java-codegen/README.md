# plsql2java-codegen

Java source code generator, confidence scorer, and migration report generator. Takes `JavaIR` output from the translation engine and produces a complete, compilable Spring Boot project with entities, repositories, services, controllers, DTOs, tests, and Docker artifacts.

## Responsibilities

- Generate a full Spring Boot project structure from translated `JavaIR` objects
- Produce service interfaces, service implementations, REST controllers, DTOs, JPA entities, and repositories
- Render all Java source files using FreeMarker templates
- Score translation confidence per method and per object using penalty-based scoring
- Generate Markdown and HTML migration reports with traceability matrix, flagged constructs, and confidence scores
- Write generated files to disk with path traversal protection

## Module Structure

```
plsql2java-codegen
└── src/main/
    ├── java/com/plsql2java/
    │   ├── codegen/
    │   │   ├── model/
    │   │   │   ├── ArtifactType.java        # SERVICE, CONTROLLER, ENTITY, REPOSITORY, DTO, TEST, POM_XML…
    │   │   │   ├── GeneratedProject.java    # Collection of JavaSourceFile + skipped objects
    │   │   │   ├── GenerationContext.java   # migrationId, targetPackage, springBootVersion, outputDir…
    │   │   │   └── JavaSourceFile.java      # relativePath + content + artifactType
    │   │   ├── CodegenAutoConfiguration.java
    │   │   └── JavaCodeGeneratorService.java   # Main code generation entry point
    │   ├── reporting/
    │   │   ├── model/
    │   │   │   ├── MigrationReport.java         # Markdown + HTML content
    │   │   │   ├── ReportInput.java              # Discovery + translation + confidence inputs
    │   │   │   ├── TraceabilityMatrix.java       # Coverage % + entry list
    │   │   │   ├── TraceabilityEntry.java        # Per-object: name, type, javaClass, status, score
    │   │   │   ├── TraceabilityStatus.java       # MIGRATED, PARTIAL, FLAGGED, SKIPPED
    │   │   │   └── FlaggedConstructsSummary.java # Grouped flagged constructs by type
    │   │   └── MigrationReportGeneratorService.java
    │   └── scoring/
    │       ├── model/
    │       │   ├── ConfidenceReport.java        # Overall score + per-object scores
    │       │   ├── ObjectConfidenceScore.java   # Score, threshold flag, method scores
    │       │   └── MethodConfidenceScore.java   # Score, penalty reasons
    │       └── ConfidenceScorerService.java
    └── resources/templates/
        ├── java/
        │   ├── service-interface.ftl    # public interface XxxService { ... }
        │   ├── service-impl.ftl         # @Service public class XxxServiceImpl implements XxxService
        │   ├── controller.ftl           # @RestController with @Operation annotations
        │   ├── entity.ftl               # @Entity with @Column mappings
        │   ├── repository.ftl           # JpaRepository<Xxx, Long>
        │   ├── dto-request.ftl          # @Valid request DTO
        │   ├── dto-response.ftl         # Response DTO
        │   ├── test.ftl                 # @ExtendWith(MockitoExtension) service test
        │   ├── application.ftl          # @SpringBootApplication main class
        │   ├── database-config.ftl      # DataSource + JdbcTemplate @Configuration
        │   ├── transaction-config.ftl   # @EnableTransactionManagement
        │   ├── customer-not-found.ftl   # Custom exception
        │   ├── global-exception-handler.ftl  # @ControllerAdvice
        │   ├── cursor-mapper.ftl        # SYS_REFCURSOR → RowMapper
        │   ├── bulk-updater.ftl         # BULK COLLECT → batchUpdate
        │   └── dynamic-executor.ftl     # EXECUTE IMMEDIATE → JdbcTemplate
        ├── maven/
        │   ├── pom.ftl                  # Spring Boot parent POM with driver dependency
        │   └── application-yml.ftl      # application.yml with ${DB_URL} env var placeholders
        └── docker/
            ├── Dockerfile.ftl           # Multi-stage build, non-root user, pinned base image
            └── docker-compose.ftl       # App + PostgreSQL with pinned tags
```

## Key Classes

### `JavaCodeGeneratorService`

Generates a complete `GeneratedProject` from a list of `TranslationResult` objects:

```java
GeneratedProject project = generatorService.generateProject(translationResults, context);
generatorService.writeProject(project, outputDir);
```

Per-object artifacts generated:
- `XxxService.java` — service interface
- `XxxServiceImpl.java` — `@Service` implementation with `@Transactional` methods
- `XxxController.java` — `@RestController` with Springdoc `@Operation` annotations
- `XxxRequest.java` / `XxxResponse.java` — DTOs
- `XxxServiceTest.java` — Mockito unit test skeleton

Project-wide artifacts always generated:
- `pom.xml`, `application.yml`, `logback.xml`
- `Plsql2JavaApplication.java`
- `DatabaseConfig.java`, `TransactionConfig.java`
- `GlobalExceptionHandler.java`, `CustomerNotFoundException.java`
- `Dockerfile`, `docker-compose.yml`
- JPA entities and repositories per domain name

Pattern-detected artifacts (generated only when source contains the pattern):
- `CustomerCursorMapper.java` — when `SYS_REFCURSOR` detected
- `BulkCustomerUpdater.java` — when `BULK COLLECT` / `FORALL` detected
- `DynamicSqlExecutor.java` — when `EXECUTE IMMEDIATE` detected

### `ConfidenceScorerService`

Scores translation quality using a penalty model:

```java
ConfidenceReport report = scorerService.scoreAll(translationResults, threshold);
// report.getOverallScore()    — weighted by source line count
// report.getObjectScores()    — per-object scores with method breakdown
```

Scoring rules:
- Each flagged construct carries a `confidencePenalty` (0–100)
- Method score = `100 - (totalPenalty / constructCount)`, clamped to [0, 100]
- Object score = average of method scores; capped at 50 if source had compilation errors
- Structural objects (VIEW/SEQUENCE/TRIGGER) with null JavaIR score 100
- Overall score = line-count-weighted average across all objects

### `MigrationReportGeneratorService`

Generates Markdown and HTML reports:

```java
MigrationReport report = reportService.generateReport(reportInput);
reportService.writeReport(report, outputDir);
// Writes: report.md, report.html
```

Report sections:
1. Executive Summary — object counts, coverage %, overall confidence
2. Traceability Matrix — per-object status, Java class name, method count, confidence
3. Flagged Constructs — grouped by construct type with line numbers and recommendations
4. Dependency Graph Summary — circular dependencies, leaf objects, migration order
5. Confidence Scores — per-object score with threshold status

## Domain Name Derivation

Oracle object names are mapped to clean Java class names by stripping standard prefixes:

| Oracle Name            | Java Class Name         |
|------------------------|-------------------------|
| `SP_PROCESS_TRANSACTION` | `ProcessTransactionService` |
| `FN_CALCULATE_EMI`     | `CalculateEmiService`   |
| `PKG_CUSTOMER_SERVICE` | `CustomerServiceService` |
| `TRG_ACCOUNTS_UPDATED_AT` | `AccountsUpdatedAtService` |
| `SEQ_LOAN_ID`          | `LoanIdService`         |
| `VW_ACTIVE_LOANS`      | `ActiveLoansService`    |

Prefixes stripped: `SP_`, `FN_`, `PKG_`, `TRG_`, `SEQ_`, `VW_`

## Coverage Calculation

`TraceabilityMatrix.getCoveragePct()` counts MIGRATED + PARTIAL + SKIPPED as covered:

```
Coverage % = (MIGRATED + PARTIAL + SKIPPED) / total × 100
```

SKIPPED objects (structural types handled via annotation guidance) count as covered because they have a defined Java migration path.

## Dependencies

```xml
<dependency>
    <groupId>com.plsql2java</groupId>
    <artifactId>plsql2java-codegen</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

Depends on `plsql2java-translation` (for `JavaIR`, `TranslationResult`) and `plsql2java-discovery` (for `OracleObject`, `DependencyGraph`).

## Building

```bash
mvnw.cmd package -pl plsql2java-codegen -am -Djacoco.skip=true
```
