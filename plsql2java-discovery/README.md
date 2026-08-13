# plsql2java-discovery

Oracle schema discovery and dependency analysis library. Discovers PL/SQL objects from a live Oracle JDBC connection or DDL export files, builds a dependency graph, and persists results for downstream pipeline stages.

## Responsibilities

- Connect to Oracle via JDBC and enumerate all schema objects (procedures, functions, packages, triggers, views, sequences)
- Parse DDL/SQL export files to extract object definitions without a live database
- Normalize discovered objects into a consistent `OracleObject` model
- Analyse cross-object dependencies and detect circular references
- Produce a topologically sorted migration order
- Persist and reload discovery results as JSON

## Module Structure

```
plsql2java-discovery
└── src/main/java/com/plsql2java
    ├── common/                         # Shared config and progress contracts
    │   ├── JdbcConfig.java             # JDBC URL, username, password, schema
    │   ├── MigrationConfig.java        # Top-level migration job configuration
    │   ├── ProgressEvent.java          # Progress notification payload
    │   ├── ProgressListener.java       # Progress callback interface
    │   └── ProgressStage.java          # Enum: DISCOVERY, TRANSLATION, etc.
    ├── dependency/                     # Dependency graph analysis
    │   ├── CycleDetector.java          # DFS-based circular dependency detection
    │   ├── DependencyAnalyzerService.java  # Orchestrates graph build + analysis
    │   ├── DependencyGraphBuilder.java # Builds edges from object source text
    │   ├── DependencyPatterns.java     # Regex patterns for reference extraction
    │   └── TopologicalSorter.java      # Kahn's algorithm for migration order
    ├── discovery/
    │   ├── file/
    │   │   ├── DdlFileParser.java      # Parses CREATE OR REPLACE statements from files
    │   │   └── DdlPatterns.java        # Regex patterns for DDL parsing
    │   ├── jdbc/
    │   │   ├── JdbcConnectionManager.java          # Creates and validates JDBC connections
    │   │   ├── OracleDataDictionaryQueries.java    # ALL_OBJECTS / ALL_SOURCE SQL constants
    │   │   └── OracleDataDictionaryReader.java     # Reads object list and source from Oracle
    │   ├── DiscoveryAutoConfiguration.java  # Spring Boot auto-config
    │   ├── DiscoveryException.java          # Checked discovery errors
    │   ├── OracleDiscoveryService.java      # Main entry point: JDBC + file discovery
    │   ├── OracleObjectNormalizer.java      # Trims, uppercases, deduplicates objects
    │   └── ResultPersistenceService.java    # JSON serialise/deserialise discovery results
    └── model/                          # Domain model
        ├── OracleObject.java           # Name, type, schema, source, line count
        ├── OracleObjectType.java       # PROCEDURE, FUNCTION, PACKAGE, TRIGGER, VIEW, SEQUENCE…
        ├── DiscoveryResult.java        # Collection of objects + errors + metadata
        ├── DependencyGraph.java        # Edges, cycles, leaf objects, migration order
        ├── DependencyEdge.java         # Source → target reference
        ├── CircularDependency.java     # Cycle path representation
        ├── DiscoveryError.java         # Per-object error with type and message
        ├── DiscoveryErrorType.java     # PARSE_ERROR, CONNECTION_ERROR, etc.
        ├── DiscoveryMode.java          # JDBC or FILE
        └── ReferenceType.java          # CALL, TABLE_ACCESS, etc.
```

## Key Classes

### `OracleDiscoveryService`
Main entry point. Two discovery modes:

```java
// JDBC live connection
DiscoveryResult result = discoveryService.discoverFromJdbc(jdbcConfig, migrationId, listener);

// DDL file import
DiscoveryResult result = discoveryService.discoverFromFiles(ddlFiles, migrationId, schema, listener);
```

### `DependencyAnalyzerService`
Builds and analyses the dependency graph:

```java
DependencyGraph graph = dependencyAnalyzerService.analyze(discoveryResult.getObjects());
// graph.getMigrationOrder()       — topologically sorted list
// graph.getCircularDependencies() — detected cycles
// graph.getLeafObjects()          — objects with no dependencies
```

### `ResultPersistenceService`
Saves and loads discovery results between pipeline runs:

```java
persistenceService.saveDiscoveryResult(result, outputDir);
DiscoveryResult loaded = persistenceService.loadDiscoveryResult(outputDir);
```

## Supported Object Types

| Oracle Type    | Discovered Via       |
|----------------|----------------------|
| PROCEDURE      | JDBC + File          |
| FUNCTION       | JDBC + File          |
| PACKAGE        | JDBC + File          |
| PACKAGE BODY   | JDBC + File          |
| TRIGGER        | JDBC + File          |
| VIEW           | JDBC + File          |
| SEQUENCE       | JDBC                 |
| TYPE           | JDBC + File          |

## Configuration

```yaml
# application.yml (consumed by downstream modules via MigrationConfig)
migration:
  target-package: com.example.migrated
  confidence-threshold: 70
  output-dir: ./plsql2java-output
```

JDBC credentials are passed at runtime and never stored in configuration files.

## Dependencies

```xml
<dependency>
    <groupId>com.plsql2java</groupId>
    <artifactId>plsql2java-discovery</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

Requires `ojdbc11` on the classpath at runtime for JDBC discovery. File-based discovery has no Oracle driver dependency.

## Building

```bash
mvnw.cmd package -pl plsql2java-discovery -Djacoco.skip=true
```
