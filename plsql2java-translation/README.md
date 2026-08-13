# plsql2java-translation

Oracle PL/SQL to Java translation engine. Parses PL/SQL source using an ANTLR4 grammar, walks the AST, applies construct-level translation rules, and produces a `JavaIR` (Java Intermediate Representation) ready for code generation.

## Responsibilities

- Lex and parse PL/SQL source text using a custom ANTLR4 grammar
- Walk the parse tree and emit typed `AstNode` objects per construct
- Apply pluggable `TranslationRule` implementations per construct type
- Assemble translated constructs into a `JavaIR` method/class model
- Map Oracle built-in functions and exceptions to Java equivalents
- Route structural objects (VIEW, SEQUENCE, TRIGGER) through dedicated rules without PL/SQL parsing
- Report flagged constructs with penalty scores for confidence scoring

## Module Structure

```
plsql2java-translation
└── src/main/
    ├── antlr4/com/plsql2java/translation/
    │   ├── PlSqlLexer.g4               # Token definitions (keywords, literals, operators)
    │   └── PlSqlParser.g4              # Grammar rules (statements, expressions, blocks)
    └── java/com/plsql2java/translation/
        ├── ast/
        │   ├── AstBuilder.java         # ANTLR ParseTreeListener → AstNode list
        │   └── PlSqlErrorListener.java # Captures parse errors without throwing
        ├── engine/
        │   ├── PlSqlTranslationEngine.java         # Main translate() entry point
        │   ├── JavaIRAssembler.java                # Builds JavaIR from TranslationContext
        │   ├── TranslationRule.java                # Rule interface: getConstructType() + apply()
        │   ├── TranslationRuleRegistry.java        # Map<ConstructType, List<TranslationRule>>
        │   ├── TranslationRuleRegistryInitializer.java  # @PostConstruct Spring wiring
        │   └── TranslationMappingLoader.java       # Loads JSON mapping files from classpath
        ├── model/
        │   ├── ConstructType.java          # Enum of all supported PL/SQL constructs
        │   ├── AstNode.java                # Typed node with attributes map
        │   ├── TranslationContext.java     # Per-object state during translation
        │   ├── TranslationResult.java      # JavaIR + construct results + flagged list
        │   ├── TranslationOutcome.java     # translated(snippet) or flagged(reason, penalty)
        │   ├── TranslationStatus.java      # TRANSLATED, PARTIAL, FLAGGED
        │   ├── JavaIR.java                 # Class-level IR: imports, fields, methods
        │   ├── JavaMethodIR.java           # Method-level IR: name, params, body, annotations
        │   ├── ConstructTranslationResult.java  # Per-construct outcome + penalty
        │   ├── FlaggedConstruct.java       # Flagged item for report
        │   ├── BuiltinFunctionMapping.java # Oracle fn → Java equivalent
        │   └── OracleExceptionMapping.java # Oracle exception → Java exception
        ├── rules/                          # One @Component per ConstructType
        │   ├── ProcedureDefRule.java       # PROCEDURE → @Service method
        │   ├── FunctionDefRule.java        # FUNCTION → return-typed method
        │   ├── IfElseRule.java             # IF/ELSIF/ELSE → if/else if/else
        │   ├── CaseStatementRule.java      # CASE → switch expression
        │   ├── LoopRule.java               # LOOP → while(true)
        │   ├── ExplicitCursorRule.java     # CURSOR → JdbcTemplate query
        │   ├── ImplicitCursorForRule.java  # FOR rec IN cursor → jdbcTemplate.query()
        │   ├── RefCursorRule.java          # SYS_REFCURSOR → List<Map<String,Object>>
        │   ├── BulkCollectRule.java        # BULK COLLECT → List + jdbcTemplate
        │   ├── ForallRule.java             # FORALL → jdbcTemplate.batchUpdate()
        │   ├── ExceptionHandlerRule.java   # WHEN → catch block
        │   ├── RaiseRule.java              # RAISE → throw
        │   ├── GotoRule.java               # GOTO → flagged (unsupported)
        │   ├── BuiltinFunctionRule.java    # NVL/DECODE/TO_CHAR/etc. → Java equivalents
        │   ├── DbmsOutputRule.java         # DBMS_OUTPUT.PUT_LINE → log.debug()
        │   ├── VariableDeclarationRule.java # Variable decls → local variable comments
        │   ├── SelectIntoRule.java         # SELECT INTO → jdbcTemplate.queryForObject()
        │   ├── InsertStmtRule.java         # INSERT → jdbcTemplate.update()
        │   ├── UpdateStmtRule.java         # UPDATE → jdbcTemplate.update()
        │   ├── ViewDefRule.java            # VIEW → @Immutable @Entity + @Query
        │   ├── SequenceDefRule.java        # SEQUENCE → @SequenceGenerator + @GeneratedValue
        │   └── TriggerDefRule.java         # TRIGGER → @PrePersist/@PreUpdate/@PostPersist/@PostUpdate
        └── TranslationAutoConfiguration.java  # Spring Boot auto-config
```

## Supported Constructs

| PL/SQL Construct         | Java Output                                      |
|--------------------------|--------------------------------------------------|
| PROCEDURE / FUNCTION     | `@Service` class with `@Transactional` method    |
| IF / ELSIF / ELSE        | `if / else if / else`                            |
| CASE                     | `switch` expression                              |
| LOOP / WHILE / FOR       | `while(true)` / `while` / `for`                  |
| Explicit CURSOR          | `JdbcTemplate.query()` with `RowMapper`          |
| FOR rec IN cursor        | `jdbcTemplate.query()` iteration                 |
| SYS_REFCURSOR            | `List<Map<String, Object>>`                      |
| BULK COLLECT             | `List<T>` + `jdbcTemplate.query()`               |
| FORALL                   | `jdbcTemplate.batchUpdate()`                     |
| SELECT INTO              | `jdbcTemplate.queryForObject()`                  |
| INSERT / UPDATE / DELETE | `jdbcTemplate.update()`                          |
| EXCEPTION WHEN           | `catch` block with mapped Java exception         |
| RAISE                    | `throw new ...Exception()`                       |
| DBMS_OUTPUT.PUT_LINE     | `log.debug()`                                    |
| NVL / DECODE / TO_CHAR   | Java equivalents via mapping JSON                |
| GOTO                     | Flagged — manual refactor required               |
| VIEW                     | `@Immutable @Entity` + `@Query(nativeQuery=true)`|
| SEQUENCE                 | `@SequenceGenerator` + `@GeneratedValue`         |
| TRIGGER                  | `@PrePersist` / `@PreUpdate` / `@PostPersist` / `@PostUpdate` |

## Grammar Coverage

The ANTLR4 grammar (`PlSqlParser.g4`) covers:

- Procedure and function declarations with full parameter lists (`IN`, `OUT`, `IN OUT`)
- `DECLARE` sections with variable and cursor declarations
- All DML statements including `FOR UPDATE`, `RETURNING INTO`
- `COMMIT` / `ROLLBACK`
- Negative number literals (`-4`, `-0.5`)
- `CHAR(n)` and `TIMESTAMP` data types
- Nested `BEGIN...EXCEPTION...END` blocks
- `DBMS_OUTPUT.PUT_LINE` with complex concatenation expressions

## Translation Pipeline

```
OracleObject (source text)
    │
    ▼
PlSqlTranslationEngine.translate()
    │
    ├─ SEQUENCE/TRIGGER/VIEW ──► translateStructural() ──► dedicated rule ──► JavaIR
    │
    └─ PROCEDURE/FUNCTION/PACKAGE
           │
           ▼
        parse() ──► ANTLR4 ──► AstBuilder ──► List<AstNode>
           │
           ▼
        applyRule() per node ──► TranslationOutcome (snippet or flagged)
           │
           ▼
        JavaIRAssembler.assemble() ──► JavaIR
```

## Built-in Mappings

Loaded from classpath JSON at startup:

- `builtin-function-mappings.json` — 23 Oracle functions mapped to Java (NVL, DECODE, SUBSTR, TO_CHAR, SYSDATE, etc.)
- `oracle-exception-mappings.json` — 6 Oracle exceptions mapped to Java (NO_DATA_FOUND → ResourceNotFoundException, etc.)

## Usage

```java
// Injected via Spring
PlSqlTranslationEngine engine;

TranslationResult result = engine.translate(oracleObject, "com.example.migrated");
JavaIR ir = result.getJavaIR();
List<FlaggedConstruct> flagged = result.getFlaggedConstructs();

// Translate all objects with progress reporting
List<TranslationResult> results = engine.translateAll(objects, progressListener);
```

## Adding a New Translation Rule

1. Create a `@Component` class implementing `TranslationRule`
2. Return the target `ConstructType` from `getConstructType()`
3. Add the `ConstructType` value to the `ConstructType` enum if new
4. The `TranslationRuleRegistryInitializer` auto-registers it on startup

```java
@Component
public class MyNewRule implements TranslationRule {
    @Override
    public ConstructType getConstructType() { return ConstructType.MY_CONSTRUCT; }

    @Override
    public TranslationOutcome apply(AstNode node, TranslationContext context) {
        return TranslationOutcome.translated("// Java equivalent");
    }
}
```

## Dependencies

```xml
<dependency>
    <groupId>com.plsql2java</groupId>
    <artifactId>plsql2java-translation</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

Depends on `plsql2java-discovery` for `OracleObject` and common models.

## Building

```bash
mvnw.cmd package -pl plsql2java-translation -am -Djacoco.skip=true
```
