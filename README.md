Project by Douaa Goumdi, Amya Reeves, Sarah Jensen


# DB Project Start

Source tree separates the project into groups

```text
src/
  app/         Program entry point
  input/       CommandReader, Lexer, Parser, and Token
  model/       TableSchema and ColumnDefinition data structures
  operations/  Parsed command interface and command handlers
  storage/     DatabaseEngine and persistent-file operations
```

## Current status

**Implemented**
- Read semicolon-terminated commands, including multi-line input.
- Tokenize and recursively parse the supported command grammar.
- Create/use databases and create, describe, rename, and delete tables.
- Insert, update, and delete rows with domain and primary-key checks.
- Select columns from one or more tables with `WHERE`, comparisons, `AND`, and `OR`.
- Persist each table and its separate BST primary-key index.
- Build tables from query results with `LET`.
- Run `INPUT` scripts with optional `OUTPUT` redirection.
- Run the graduate aggregates `COUNT(*)`, `MIN`, `MAX`, and `AVERAGE`.

The project has been compiled and exercised with representative command scripts.
It still needs validation against the instructor's complete test data before it
can be claimed to meet every rubric case.

**Current grammar limits**
- Identifiers begin with a letter and contain up to 20 letters/digits.
- Stored `TEXT` values support up to 100 characters. String constants in
  conditions and `UPDATE` assignments are limited to 30 characters.
- `CREATE TABLE` allows a primary key only on its first attribute. `LET` may
  designate any selected attribute as the result table's key.

## Build and run

From the project folder, compile all sources with a JDK:

```text
javac -d out src\app\*.java src\input\*.java src\model\*.java src\operations\*.java src\storage\*.java
java -cp out app.Main
```

The program creates its `data` directory relative to the process working directory.

## Team ownership 

- **Parser/input:** `src/input/`
- **Storage/indexes:** `src/storage/` and the table structures in `src/model/`
- **Query/database operations:** `src/operations/` plus query execution methods coordinated with `DatabaseEngine`

