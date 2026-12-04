package input;

import model.ColumnDefinition;
import model.TableSchema;
import operations.Command;
import operations.CreateDatabaseCommand;
import operations.CreateTableCommand;
import operations.DescribeCommand;
import operations.ExitCommand;
import operations.UseDatabaseCommand;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Hand-written recursive-descent parser for the supported starter commands. */
public class Parser {
    private final List<Token> tokens;
    private int current;

    public Parser(String source) { tokens = new Lexer(source).scanTokens(); }

    public Command parseCommand() {
        Command command;
        if (match("CREATE")) {
            if (match("DATABASE")) {
                command = new CreateDatabaseCommand(expectIdentifier("database name"));
            } else if (match("TABLE")) {
                command = new CreateTableCommand(parseTableDefinition());
            } else {
                throw error("Expected DATABASE or TABLE after CREATE");
            }
        } else if (match("USE")) {
            command = new UseDatabaseCommand(expectIdentifier("database name"));
        } else if (match("DESCRIBE")) {
            command = new DescribeCommand(expectIdentifier("table name"));
        } else if (match("EXIT")) {
            command = new ExitCommand();
        } else {
            throw error("Unsupported command: " + peek().text);
        }
        expect(";");
        if (!isAtEnd()) throw error("Unexpected text after semicolon");
        return command;
    }

    private TableSchema parseTableDefinition() {
        String tableName = expectIdentifier("table name");
        expect("(");
        List<ColumnDefinition> columns = new ArrayList<ColumnDefinition>();
        do {
            String columnName = expectIdentifier("column name");
            String type = expectIdentifier("column type").toUpperCase(Locale.ROOT);
            if (!type.equals("INTEGER") && !type.equals("TEXT") && !type.equals("FLOAT")) {
                throw error("Unsupported column type: " + type);
            }
            boolean primary = false;
            if (match("PRIMARY")) { expectKeyword("KEY"); primary = true; }
            if (primary && !columns.isEmpty()) {
                throw error("The assignment allows the primary key on the first column only");
            }
            columns.add(new ColumnDefinition(columnName, type, primary));
        } while (match(","));
        expect(")");
        if (columns.isEmpty()) throw error("A table must have at least one column");
        return new TableSchema(tableName, columns);
    }

    private String expectIdentifier(String description) {
        Token token = advance();
        if (token.kind != Token.Kind.WORD) throw error("Expected " + description);
        return token.text;
    }
    private void expectKeyword(String word) { if (!match(word)) throw error("Expected " + word); }
    private boolean match(String text) { if (check(text)) { advance(); return true; } return false; }
    private void expect(String text) { if (!match(text)) throw error("Expected '" + text + "'"); }
    private boolean check(String text) { return !isAtEnd() && peek().text.equalsIgnoreCase(text); }
    private Token advance() { if (!isAtEnd()) current++; return tokens.get(current - 1); }
    private Token peek() { return tokens.get(current); }
    private boolean isAtEnd() { return peek().kind == Token.Kind.END; }
    private IllegalArgumentException error(String message) { return new IllegalArgumentException(message); }
}
