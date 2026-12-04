# DB-PROJECT
TO-DO List is a little messy!! Note, we should have a list of what does or does not work.
Sorry for the over explanation, it helps me organize LOL

General idea though:

First:
1) Plan file layout
2) Compile/run starter in src, confirm current code works,
3) We should aim to keep class names consistent if we can !!

General plan (We can change this if need be):
1) PARSERS/INPUT! (input --> Lexer --> Parser --> I/O evaluator)

    Returns parsed commands that call the database. We should plan a command syntax

    This group should:
    - Break text into tokens (Lexer type stuff) 
    - Use Recursive Descent Parser (parser that cleans it)
    - Use our command syntax
    - Input/output Handling
    - Error/Recovery (If we have time!)

2) STORAGE/INDEXES/TABLES! 

    Essentially the db itself. Index insert, search, traversal, save/load, whole thing

    This group should:
    - Have the table/schema files (Obviously)
    - BST index files
    - Ensure data doesnt disappear if it crashes when we run it
    - Primary-key constraints

3) QUERY/DATABASE OPERATIONS

    Command behaviors based on the parser and the storage APIS. Pretty broad, might be difficult

    This group should:
    - Have like all the commands lol:
    - Insert
    - Select
    - Update
    - Delete
  

# ===================================================

**THIS IS AI GENERATED SORRY!!! I DID NOT WRITE THIS I WAS HAVING GITHUB TROUBLES HAHA 
Leaving it here though just in case it's helpful!!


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
    - Rename
    - Let
    - Describe
    - Where

We can start with INSERT and SELECT,  then UPDATE and DELETE, then the rest.
