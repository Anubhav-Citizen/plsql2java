# plsql2java-orchestrator

Migration pipeline orchestrator. Wires together discovery, dependency analysis, translation, code generation, confidence scoring, and report generation into a single end-to-end pipeline with progress tracking and structured result models.

## Responsibilities

- Execute the full migration pipeline in the correct stage order
- Emit real-time progress events at each pipeline stage
- Support two operation modes: `ANALYZE_ONLY` and `FULL_MIGRATION`
- Propagate errors with structured `OrchestratorException` wrapping root causes
- Return typed `AnalysisResult` and `MigrationResult` for CLI and web consumers
- Track per-job state via `MigrationJob` and `MigrationProgress` models

## Module Structure

```
plsql2java-orchestrator
└── src/main/java/com/plsql2java/orchestration/
    ├── event/
    │   └── ProgressEventBus.java           # Fan-out progress events to registered listeners
    ├── model/
    │   ├── MigrationJob.java               # Job ID, config, status, timestamps
    │   ├── MigrationJobStatus.java         # PENDING, RUNNING, COMPLETED, FAILED
    │   ├── MigrationProgress.java          # Stage, percent, current object name
    │   ├── MigrationResult.java            # Generated project + report + confidence
    │   ├── AnalysisResult.java             # Discovery result + dependency graph
    │   ├── OperationMode.java              # ANALYZE_ONLY, FULL_MIGRATION
    │   └── PipelineStage.java              # DISCOVERY, DEPENDENCY_ANALYSIS, TRANSLATION…
    ├── MigrationOrchestratorService.java   # Main pipeline entry point
    ├── OrchestratorAutoConfiguration.java  # Spring Boot auto-config
    └── OrchestratorException.java          # Wraps pipeline failures with stage context
```

## Pipeline Stages

```
DISCOVERY (5% → 40%)
    │  OracleDiscoveryService.discoverFromJdbc() or discoverFromFiles()
    ▼
DEPENDENCY_ANALYSIS (50% → 90%)
    │  DependencyAnalyzerService.analyze()
    ▼
[persist analysis to outputDir/analysis/]
    │
    ▼  ── ANALYZE_ONLY stops here ──
    │
TRANSLATION (20% → 60%)
    │  PlSqlTranslationEngine.translateAll()
    ▼
CODE_GENERATION (68% → 78%)
    │  JavaCodeGeneratorService.generateProject() + writeProject()
    ▼
CONFIDENCE_SCORING (83%)
    │  ConfidenceScorerService.scoreAll()
    ▼
REPORT_GENERATION (90%)
    │  MigrationReportGeneratorService.generateReport() + writeReport()
    ▼
COMPLETE (99%)
```

## Key Classes

### `MigrationOrchestratorService`

Two public methods:

```java
// Discover and analyse only — no code generation
AnalysisResult result = orchestrator.analyze(config, outputDir, listener);

// Full pipeline — discovery through report generation
MigrationResult result = orchestrator.migrate(config, outputDir, listener);
```

### `ProgressEventBus`

Broadcasts progress to multiple listeners (CLI output, SSE web stream, etc.):

```java
eventBus.register(listener);
eventBus.publish(ProgressEvent.builder(migrationId, ProgressStage.TRANSLATION)
    .objectName("SP_PROCESS_TRANSACTION")
    .processed(7, 20)
    .message("Translating: SP_PROCESS_TRANSACTION")
    .build());
```

### `OrchestratorException`

Wraps all pipeline failures with stage context:

```java
try {
    orchestrator.migrate(config, outputDir, listener);
} catch (OrchestratorException e) {
    System.err.println("Failed at stage: " + e.getStage());
    System.err.println("Cause: " + e.getMessage());
}
```

## Progress Event Format

Each `ProgressEvent` carries:

| Field        | Description                                      |
|--------------|--------------------------------------------------|
| `migrationId`| Job identifier                                   |
| `stage`      | `ProgressStage` enum value                       |
| `percent`    | 0–100 completion percentage                      |
| `objectName` | Current object being processed (nullable)        |
| `processed`  | Count of objects processed so far                |
| `total`      | Total object count                               |
| `message`    | Human-readable status message                    |

## Output Directory Layout

```
{outputDir}/
├── analysis/
│   └── discovery-result.json       # Persisted DiscoveryResult
├── generated/                      # Full Spring Boot project
│   ├── src/
│   ├── pom.xml
│   ├── Dockerfile
│   └── docker-compose.yml
└── reports/
    ├── report.md
    └── report.html
```

## Usage

```java
@Autowired MigrationOrchestratorService orchestrator;

MigrationConfig config = MigrationConfig.builder()
    .migrationId(UUID.randomUUID().toString())
    .jdbcConfig(jdbcConfig)
    .targetPackage("com.example.migrated")
    .confidenceThreshold(70)
    .build();

MigrationResult result = orchestrator.migrate(config, outputDir, progressListener);
System.out.println("Generated: " + result.getGeneratedProject().getFiles().size() + " files");
System.out.println("Coverage:  " + result.getReport().getCoveragePct() + "%");
```

## Dependencies

```xml
<dependency>
    <groupId>com.plsql2java</groupId>
    <artifactId>plsql2java-orchestrator</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

Depends on all three library modules: `plsql2java-discovery`, `plsql2java-translation`, `plsql2java-codegen`.

## Building

```bash
mvnw.cmd package -pl plsql2java-orchestrator -am -Djacoco.skip=true
```
