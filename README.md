# DB Project starter map

This source tree separates the project into the same areas as the team plan.

```text
src/
  app/         Program entry point
  input/       CommandReader, Lexer, Parser, and Token
  model/       TableSchema and ColumnDefinition data structures
  operations/  Parsed command interface and command handlers
  storage/     DatabaseEngine and persistent-file operations
```

## Current status

**Implemented in this starter**
- [x] Read commands that end in semicolons, including multi-line commands.
- [x] Tokenize words, numeric literals, quoted strings, punctuation, and comparison operators.
- [x] Parse and run `CREATE DATABASE`, `USE`, `CREATE TABLE`, `DESCRIBE table`, and `EXIT`.
- [x] Save a simple table schema and create placeholder `.data` and `.index` files.
- [x] Report syntax and I/O errors and continue reading commands.

**Still to implement**
- [ ] `INSERT` and record encoding/decoding.
- [ ] Persistent BST index with record offsets, search, in-order traversal, and reload.
- [ ] Type/domain, primary-key uniqueness, and entity-integrity checks.
- [ ] `SELECT`, `WHERE`, comparisons, joins, and result formatting.
- [ ] `UPDATE`, `DELETE`, `RENAME`, and `LET`.
- [ ] `DESCRIBE ALL`, `INPUT` command/file output, and aggregates if required.
- [ ] Full run against the supplied test data and submission output files.

## Build and run

From the project folder, compile all sources with a JDK:

```text
javac -d out src\app\*.java src\input\*.java src\model\*.java src\operations\*.java src\storage\*.java
java -cp out app.Main
```

The program creates its `data` directory relative to the process working directory.

## Team ownership suggestion

- **Parser/input:** `src/input/`
- **Storage/indexes:** `src/storage/` and the table structures in `src/model/`
- **Query/database operations:** `src/operations/` plus query execution methods coordinated with `DatabaseEngine`

Before adding features, agree on shared method signatures and the record format with the other two contributors. Keep this status list updated as commands are implemented and checked against the assignment test data.
