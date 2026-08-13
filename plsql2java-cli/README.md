# plsql2java-cli

Command-line interface for the plsql2java migration platform. A self-contained executable JAR built with Picocli and Spring Boot that exposes three subcommands: `analyze`, `generate`, and `report`.

## Responsibilities

- Parse CLI arguments and YAML configuration files
- Merge configuration from file, environment variables, and CLI flags (CLI flags win)
- Execute the migration pipeline via `MigrationOrchestratorService`
- Print real-time progress to stdout (verbose) or a single summary line (default)
- Validate inputs and emit structured error messages with non-zero exit codes
- Clear passwords from memory after use

## Module Structure

```
plsql2java-cli
└── src/main/java/com/plsql2java/cli/
    ├── command/
    │   ├── AnalyzeCommand.java     # `analyze` subcommand — discovery + dependency analysis only
    │   ├── GenerateCommand.java    # `generate` subcommand — full migration pipeline
    │   └── ReportCommand.java      # `report` subcommand — regenerate report from prior output
    ├── config/
    │   ├── CliConfig.java          # Parsed CLI flags (jdbcUrl, ddlFile, targetPackage, etc.)
    │   ├── ConfigLoader.java       # Loads and merges YAML config + env vars + CLI flags
    │   └── MigrationConfigMapper.java  # Maps CliConfig → MigrationConfig with validation
    ├── progress/
    │   └── CliProgressListener.java    # Prints progress to stdout
    ├── ExitCode.java               # SUCCESS=0, ERROR=1, VALIDATION_ERROR=2, IO_ERROR=3
    └── PlSql2JavaCli.java          # @SpringBootApplication + Picocli entry point
```

## Commands

### `analyze`

Discovers PL/SQL objects and analyses dependencies. Does not generate Java code.

```bash
java -jar plsql2java-cli.jar analyze \
  --jdbc-url jdbc:oracle:thin:@localhost:1521/XEPDB1 \
  --username BANKING \
  --password secret \
  --schema BANKING \
  --output-dir ./output
```

Output written to `./output/analysis/discovery-result.json`.

### `generate`

Runs the full migration pipeline: discover → translate → generate → score → report.

```bash
java -jar plsql2java-cli.jar generate \
  --jdbc-url jdbc:oracle:thin:@localhost:1521/XEPDB1 \
  --username BANKING \
  --password secret \
  --schema BANKING \
  --target-package com.example.migrated \
  --confidence-threshold 0.70 \
  --output-dir ./output \
  --verbose
```

Or using a DDL file:

```bash
java -jar plsql2java-cli.jar generate \
  --ddl-file ./schema-export.sql \
  --schema BANKING \
  --target-package com.example.migrated \
  --output-dir ./output
```

### `report`

Regenerates the migration report from a previous `generate` or `analyze` run.

```bash
java -jar plsql2java-cli.jar report \
  --output-dir ./output \
  --format both
```

`--format` accepts: `md`, `html`, `both` (default: `both`)

## Configuration File

Create `migration-config.yml` (template at `src/main/resources/migration-config-template.yml`):

```yaml
jdbc-url: jdbc:oracle:thin:@localhost:1521/XEPDB1
username: BANKING
schema: BANKING
target-package: com.example.migrated
confidence-threshold: 0.70
output-dir: ./plsql2java-output
verbose: false
```

Pass with `--config migration-config.yml`. CLI flags override file values.

## Environment Variables

Passwords can be supplied via environment variable to avoid shell history exposure:

```bash
export PLSQL2JAVA_PASSWORD=secret
java -jar plsql2java-cli.jar generate --jdbc-url ... --username BANKING
```

Supported env vars: `PLSQL2JAVA_PASSWORD`, `PLSQL2JAVA_JDBC_URL`, `PLSQL2JAVA_USERNAME`, `PLSQL2JAVA_SCHEMA`

## Configuration Merge Order (lowest → highest priority)

```
Defaults → YAML file → Environment variables → CLI flags
```

## Exit Codes

| Code | Constant           | Meaning                                      |
|------|--------------------|----------------------------------------------|
| 0    | `SUCCESS`          | Migration completed successfully             |
| 1    | `ERROR`            | Pipeline error (connection failure, etc.)    |
| 2    | `VALIDATION_ERROR` | Invalid arguments or configuration           |
| 3    | `IO_ERROR`         | File read/write failure                      |

## Progress Output

Default (non-verbose):
```
[INFO] Starting migration pipeline...
[INFO] Translation: 19 translated, 1 skipped
[INFO] Overall confidence score: 100%
[INFO] Output: ./output/generated
[INFO] Report: ./output/reports
```

Verbose (`--verbose`):
```
[DISCOVERY   5%] Starting discovery
[DISCOVERY  40%] Discovered: SP_PROCESS_TRANSACTION
[TRANSLATION 20%] Translating: FN_CALCULATE_EMI
...
```

## Security

- Passwords are stored as `char[]` and zeroed after use
- `--password` flag is marked as interactive (not echoed in help output)
- No credentials are written to log files or output directories

## Building

```bash
set "JAVA_HOME=C:\Program Files\Java\jdk-17"
mvnw.cmd package -pl plsql2java-cli -am -Djacoco.skip=true
```

Produces a self-contained fat JAR: `plsql2java-cli/target/plsql2java-cli-1.0.0-SNAPSHOT.jar`

## Running

```bash
set "JAVA_HOME=C:\Program Files\Java\jdk-17"
java -jar plsql2java-cli\target\plsql2java-cli-1.0.0-SNAPSHOT.jar --help
```
