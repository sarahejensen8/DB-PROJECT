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
    - Rename
    - Let
    - Describe
    - Where

We can start with INSERT and SELECT,  then UPDATE and DELETE, then the rest.


